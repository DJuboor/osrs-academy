package platform.relay

import java.net.InetAddress
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64

/**
 * One browser's WebSocket (RFC 6455), from its handshake on, to and from the plain bytes a server takes: binary messages
 * only, their bytes passed on as they come, so nothing of a message waits here to be whole. A handshake whose Origin is not
 * one of [origins] is refused; one with none (not a browser) is let in.
 */
class WebSocketFrames(private val origins: Set<String>) {
    /** What reading gave: bytes for the server, answers for the browser, and whether to close after them. */
    class Read(val data: List<ByteBuffer>, val reply: List<ByteBuffer>, val close: Boolean)

    var opened = false; private set
    /** Who ended it and why, once a [Read] says to close. */
    var ended = "the relay refused its handshake"; private set
    private var pending = ByteBuffer.allocate(0) // a handshake, a header or a control frame not all here yet
    private var forwarded: String? = null
    private var left = 0L // of a data frame's payload
    private var mask = 0; private var maskAt = 0

    fun read(more: ByteBuffer): Read {
        val b = if (pending.hasRemaining()) ByteBuffer.allocate(pending.remaining() + more.remaining()).put(pending).put(more).flip() as ByteBuffer else more
        val data = ArrayList<ByteBuffer>(); val reply = ArrayList<ByteBuffer>()
        fun done(close: Boolean): Read { pending = b.slice(); return Read(data, reply, close) }
        if (!opened) {
            val end = endOfHeaders(b)
            if (end < 0) return done(b.remaining() > MAX_HANDSHAKE)
            val answer = accept(String(ByteArray(end - b.position()).also { b.get(it) }, Charsets.ISO_8859_1))
            if (answer == null) { reply += ByteBuffer.wrap("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return done(true) }
            reply += ByteBuffer.wrap(answer.toByteArray()); opened = true
        }
        reading@ while (b.hasRemaining()) {
            if (left > 0) {
                val n = minOf(left, b.remaining().toLong()).toInt()
                data += ByteBuffer.wrap(unmasked(b, n)); left -= n
                continue
            }
            val at = b.position()
            val head = header(b)
            if (head == null) { b.position(at); break@reading }
            val (opcode, length) = head
            when (opcode) {
                // a frame's bytes go on as they come
                0, 2 -> { if (length > MAX_FRAME) return close(done(true), 1009); left = length }
                8, 9, 10 -> {
                    if (length > 125) return close(done(true), 1002)
                    if (b.remaining() < length) { b.position(at); break@reading }
                    val payload = unmasked(b, length.toInt())
                    if (opcode == 8) {
                        ended = "the browser or the site's proxy closed it" + if (payload.size < 2) "" else " (code ${(payload[0].toInt() and 0xFF shl 8) or (payload[1].toInt() and 0xFF)})"
                        return close(done(true), 1000)
                    }
                    if (opcode == 9) reply += frame(10, ByteBuffer.wrap(payload))
                }
                else -> return close(done(true), 1003) // text, or nothing the protocol has
            }
        }
        return done(false)
    }

    private fun close(read: Read, code: Int): Read {
        if (code != 1000) ended = "the relay closed it: a frame it does not take (code $code)"
        return Read(read.data, read.reply + frame(8, ByteBuffer.wrap(byteArrayOf((code shr 8).toByte(), code.toByte()))), true)
    }

    /** The opcode and length of the frame at [b], its mask noted; null until its header is all here. A client's frames are masked. */
    private fun header(b: ByteBuffer): Pair<Int, Long>? {
        if (b.remaining() < 2) return null
        val first = b.get().toInt(); val second = b.get().toInt()
        if (first and 0x70 != 0 || second and 0x80 == 0) return 15 to 0L // an extension not agreed, or no mask: refused
        val short = second and 0x7F
        val more = when (short) { 126 -> 2; 127 -> 8; else -> 0 }
        if (b.remaining() < more + 4) return null
        val length = when (short) { 126 -> (b.short.toLong() and 0xFFFF); 127 -> b.long.let { if (it < 0) Long.MAX_VALUE else it }; else -> short.toLong() }
        mask = b.int; maskAt = 0
        return (first and 0x0F) to length
    }

    private fun unmasked(b: ByteBuffer, n: Int) = ByteArray(n).also { bytes ->
        b.get(bytes)
        for (i in bytes.indices) { bytes[i] = (bytes[i].toInt() xor (mask ushr (24 - 8 * maskAt))).toByte(); maskAt = (maskAt + 1) and 3 }
    }

    /** A server's bytes as one binary message. */
    fun wrap(b: ByteBuffer): List<ByteBuffer> = frame(2, b)

    private fun frame(opcode: Int, b: ByteBuffer): List<ByteBuffer> {
        val n = b.remaining()
        val head = ByteBuffer.allocate(10).put((0x80 or opcode).toByte())
        if (n < 126) head.put(n.toByte()) else if (n < 65536) head.put(126).putShort(n.toShort()) else head.put(127).putLong(n.toLong())
        return listOf(head.flip() as ByteBuffer, b)
    }

    private fun endOfHeaders(b: ByteBuffer): Int {
        for (i in b.position() + 3 until b.limit()) if (b.get(i) == LF && b.get(i - 1) == CR && b.get(i - 2) == LF && b.get(i - 3) == CR) return i + 1
        return -1
    }

    private fun accept(request: String): String? {
        val lines = request.split("\r\n")
        val headers = lines.drop(1).filter { ':' in it }.associate { it.substringBefore(':').trim().toLowerCase() to it.substringAfter(':').trim() }
        val key = headers["sec-websocket-key"]
        val origin = headers["origin"]
        if (!lines[0].startsWith("GET ") || key == null || !headers["upgrade"].equals("websocket", true) || !origin.isNullOrEmpty() && origin !in origins) return null
        forwarded = headers["x-forwarded-for"]
        val hash = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + GUID).toByteArray()))
        return "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $hash\r\n\r\n"
    }

    /** The browser's own address where the peer at [address] is the host's own proxy, as the server has it (platform.live.Access.address). */
    fun forwardedFor(address: String): String? = platform.live.Access.address(InetAddress.getByName(address), forwarded)

    companion object {
        const val MAX_FRAME = 65_536L
        private const val MAX_HANDSHAKE = 8_192
        private const val GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val CR: Byte = 13; private const val LF: Byte = 10
    }
}
