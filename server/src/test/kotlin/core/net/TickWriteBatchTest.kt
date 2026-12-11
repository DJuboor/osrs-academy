package core.net

import core.auth.AuthResponse
import core.net.packet.IoBuffer
import core.net.packet.PacketHeader
import core.net.producer.GameEventProducer
import core.net.producer.LoginEventProducer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** A tick's game packets leave in one socket write a session, byte for byte as they did one write each (IoSession.holdTickWrites). */
class TickWriteBatchTest {
    private class Conn(val session: IoSession, val peer: SocketChannel, val pool: ExecutorService) {
        fun settle() = pool.submit {}.get(5, TimeUnit.SECONDS)
        fun read(n: Int): ByteArray {
            val out = ByteArrayOutputStream()
            val buf = ByteBuffer.allocate(n)
            while (out.size() < n) {
                buf.clear().limit(n - out.size())
                if (peer.read(buf) < 0) break
                out.write(buf.array(), 0, buf.position())
            }
            return out.toByteArray()
        }
    }

    private val opened = ArrayList<Conn>()

    private fun conn(producer: EventProducer = GameEventProducer()): Conn {
        val server = ServerSocketChannel.open().apply { bind(InetSocketAddress("127.0.0.1", 0)) }
        val peer = SocketChannel.open(server.localAddress)
        val accepted = server.accept().apply { configureBlocking(false) }
        server.close()
        val pool = Executors.newSingleThreadExecutor()
        val session = IoSession(accepted.register(Selector.open(), SelectionKey.OP_READ), pool)
        session.producer = producer
        return Conn(session, peer, pool).also { opened.add(it) }
    }

    @AfterEach fun close() {
        IoSession.releaseTickWrites()
        opened.forEach { it.peer.close(); it.pool.shutdownNow() }
    }

    /** A tick's worth of packets of each header kind. */
    private fun packets(): List<IoBuffer> = (0 until 12).map { i ->
        val header = PacketHeader.values()[i % 3]
        IoBuffer(10 + i, header).apply { repeat(3 + i) { put(i * 7 + it) } }
    }

    @Test fun aTicksPacketsLeaveInOneWriteWithTheSameBytes() {
        val each = conn()
        packets().forEach { each.session.write(it) }
        each.settle()
        assertEquals(12L, each.session.socketWrites, "outside a tick each packet is its own write")
        val expected = each.read((0 until 12).sumOf { 1 + it % 3 + 3 + it }) // opcode, its header's length, payload

        val held = conn()
        IoSession.holdTickWrites()
        packets().forEach { held.session.write(it) }
        held.settle()
        assertEquals(0L, held.session.socketWrites, "held until the tick ends")
        IoSession.releaseTickWrites()
        held.settle()
        assertEquals(1L, held.session.socketWrites)
        assertArrayEquals(expected, held.read(expected.size), "the same bytes in the same order")
    }

    @Test fun aLoginResponseAndAWriteFromAnotherThreadGoAtOnceDuringATick() {
        val login = conn(LoginEventProducer())
        val other = conn()
        IoSession.holdTickWrites()
        login.session.write(AuthResponse.InvalidCredentials)
        login.settle()
        assertEquals(1L, login.session.socketWrites, "a login response is not held")
        assertEquals(AuthResponse.InvalidCredentials.ordinal, login.read(1)[0].toInt())
        Executors.newSingleThreadExecutor().apply { submit { other.session.write(packets()[0]) }.get(); shutdown() }
        other.settle()
        assertEquals(1L, other.session.socketWrites, "only the tick's own thread holds")
    }

    @Test fun aHeldSessionPastTheCapIsClosed() {
        val c = conn()
        IoSession.holdTickWrites()
        repeat((IoSession.MAX_QUEUED_BYTES shr 20).toInt() + 2) { c.session.write(ByteBuffer.allocate(1 shl 20)) }
        c.settle()
        assertFalse(c.session.isActive, "held bytes count towards the cap")
    }

    @Test fun aSessionClosedInTheTickStillSendsWhatItHeld() {
        val c = conn()
        val logout = IoBuffer(86).apply { put(1) }
        IoSession.holdTickWrites()
        c.session.write(logout)
        c.session.disconnect()
        IoSession.releaseTickWrites()
        c.settle()
        assertArrayEquals(byteArrayOf(86, 1), c.read(3), "the logout, then the end of the stream")
    }
}
