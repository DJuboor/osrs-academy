package core.net

import core.net.websocket.GameWebSocketServer
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.Access
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The browser transport refuses another site's page, a frame past its cap and an address's connections past the game port's limit. */
class GameWebSocketServerTest {
    private class Client(port: Int, origin: String?, visitor: String? = null) :
        WebSocketClient(URI("ws://127.0.0.1:$port/"), listOfNotNull(origin?.let { "Origin" to it }, visitor?.let { "X-Forwarded-For" to it }).toMap()) {
        val closed = CountDownLatch(1)
        @Volatile var code = 0
        override fun onOpen(handshakedata: ServerHandshake?) {}
        override fun onMessage(message: String?) {}
        override fun onClose(code: Int, reason: String?, remote: Boolean) { this.code = code; closed.countDown() }
        override fun onError(ex: Exception?) {}
    }

    /** Back once the listener on [port] takes connections: a busy machine starts it late. */
    private fun listening(port: Int) {
        val until = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < until) try { return Socket("127.0.0.1", port).close() } catch (_: IOException) { Thread.sleep(20) }
    }

    @Test fun anOriginNotListedIsRefusedAndABigFrameClosesTheConnection() {
        val port = ServerSocket(0).use { it.localPort }
        val server = GameWebSocketServer(port, 1, setOf("https://osrs-academy.org"))
        server.start()
        try {
            listening(port)
            // Given another site's page, Then the handshake is refused
            assertFalse(Client(port, "https://evil.example").connectBlocking(5, TimeUnit.SECONDS), "another site's origin")
            // Given the listed origin and a client that sends none, Then each is let in
            assertTrue(Client(port, "https://osrs-academy.org").also { it.connectBlocking(5, TimeUnit.SECONDS) }.isOpen)
            val c = Client(port, null)
            assertTrue(c.connectBlocking(5, TimeUnit.SECONDS))
            // When it sends a frame past the cap, Then it is closed as too big
            c.send(ByteArray(GameWebSocketServer.MAX_FRAME + 1))
            assertTrue(c.closed.await(30, TimeUnit.SECONDS))
            assertEquals(1009, c.code)
        } finally {
            server.stop(1000)
        }
    }

    @Test fun anAddressBehindTheProxyHoldsSoManyConnectionsAndNoMore() {
        val was = IoEventHandler.maxPerAddress
        val proxies = Access.trustedProxies
        val port = ServerSocket(0).use { it.localPort }
        val server = GameWebSocketServer(port, 1, emptySet())
        server.start()
        try {
            listening(port)
            IoEventHandler.maxPerAddress = 2
            Access.trustedProxies = { "127.0.0.1" }
            // When a visitor the proxy names opens twelve at once, Then as many as an address may hold stay, whichever
            // the server took first, and the rest are closed
            val all = List(12) { Client(port, null, "203.0.113.7") }
            all.forEach { it.connect() }
            val until = System.currentTimeMillis() + 10_000
            while (all.count { it.closed.count == 0L } < 10 && System.currentTimeMillis() < until) Thread.sleep(20)
            Thread.sleep(300)
            val (past, held) = all.partition { it.closed.count == 0L }
            assertEquals(2, held.size)
            assertTrue(past.all { it.code == 1013 })
            // and another visitor is let in
            val other = Client(port, null, "203.0.113.8").also { it.connectBlocking(5, TimeUnit.SECONDS) }
            assertFalse(other.closed.await(1, TimeUnit.SECONDS), "another visitor behind the same proxy")
            assertTrue(held.all { it.isOpen })
        } finally {
            IoEventHandler.maxPerAddress = was
            Access.trustedProxies = proxies
            server.stop(1000)
        }
    }

    /** A browser's connection that reads nothing past its handshake, writing [frames] until the world cuts it: whether it did, in ten seconds. */
    private fun cut(port: Int, first: ByteArray, frames: ByteArray): Boolean = java.net.Socket("127.0.0.1", port).use { s ->
        s.soTimeout = 5000
        s.getOutputStream().write("GET / HTTP/1.1\r\nHost: x\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n".toByteArray())
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) head.append(s.getInputStream().read().toChar())
        val done = CountDownLatch(1)
        Thread {
            try {
                s.getOutputStream().write(first)
                while (true) s.getOutputStream().write(frames)
            } catch (e: java.io.IOException) { done.countDown() }
        }.start()
        done.await(10, TimeUnit.SECONDS)
    }

    private fun frame(opcode: Int, size: Int, fin: Boolean = true): ByteArray {
        val head = if (size < 126) byteArrayOf((opcode or if (fin) 0x80 else 0).toByte(), (0x80 or size).toByte())
            else byteArrayOf((opcode or if (fin) 0x80 else 0).toByte(), 0xfe.toByte(), (size shr 8).toByte(), size.toByte())
        return head + ByteArray(4 + size) // masked with zeroes
    }

    private fun many(f: ByteArray, n: Int) = ByteArray(f.size * n) { f[it % f.size] }

    @Test fun aClientThatReadsNothingCanFillNoMemory() {
        val port = ServerSocket(0).use { it.localPort }
        val server = GameWebSocketServer(port, 1, emptySet())
        server.start()
        try {
            listening(port)
            // Given pings whose answers nobody reads, When they do not stop, Then the connection is cut
            assertTrue(cut(port, ByteArray(0), many(frame(9, 0), 5000)), "a flood of pings")
            // and so is one message in fragments without end, whatever their size
            assertTrue(cut(port, frame(2, 1000, fin = false), many(frame(0, 1000, fin = false), 50)), "endless fragments")
            assertTrue(cut(port, frame(2, 0, fin = false), many(frame(0, 0, fin = false), 5000)), "endless empty fragments")
        } finally {
            server.stop(1000)
        }
    }

    @Test fun aSessionsUnsentBytesHaveALimit() {
        val port = ServerSocket(0).use { it.localPort }
        val server = GameWebSocketServer(port, 1, emptySet())
        server.start()
        try {
            listening(port)
            // Given a browser that stopped reading
            java.net.Socket("127.0.0.1", port).use { s ->
                s.getOutputStream().write("GET / HTTP/1.1\r\nHost: x\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n".toByteArray())
                while (server.sessions.isEmpty()) Thread.sleep(10)
                val session = server.sessions.values.single()
                // When files are queued for it, Then what it has not taken is counted, and past the limit it is cut
                repeat(8) { session.queue(java.nio.ByteBuffer.allocate(1 shl 20)) }
                assertTrue(session.queuedBytes > JS5Queue.SESSION_BYTES, "${session.queuedBytes} bytes waiting")
                repeat(20) { session.queue(java.nio.ByteBuffer.allocate(1 shl 20)) }
                assertFalse(session.isActive)
                assertEquals(0L, session.queuedBytes)
            }
        } finally {
            server.stop(1000)
        }
    }
}
