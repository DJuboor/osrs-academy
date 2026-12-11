package core.net

import core.auth.AuthResponse
import core.net.event.LoginWriteEvent
import core.net.registry.AccountRegister
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.util.concurrent.Executors

/** A refused login and every registry reply end their connection once answered, as the client ends it: a connection
 *  kept open sent login blocks and name checks back to back, past the per-address connection cap and the login sweep. */
class OneTryAConnectionTest {
    private fun session(): Pair<IoSession, SocketChannel> {
        val server = ServerSocketChannel.open().apply { bind(InetSocketAddress("127.0.0.1", 0)) }
        val peer = SocketChannel.open(server.localAddress)
        val accepted = server.accept().apply { configureBlocking(false) }
        server.close()
        return IoSession(accepted.register(Selector.open(), SelectionKey.OP_READ), Executors.newSingleThreadExecutor()) to peer
    }

    /** What [peer] is sent until the server closes it (null if it stays open). */
    private fun answer(peer: SocketChannel): List<Int>? {
        peer.configureBlocking(false)
        val got = ArrayList<Int>()
        val buf = ByteBuffer.allocate(256)
        val until = System.currentTimeMillis() + 5000
        while (System.currentTimeMillis() < until) {
            buf.clear()
            if (peer.read(buf) == -1) return got
            buf.flip()
            while (buf.hasRemaining()) got.add(buf.get().toInt() and 0xFF)
            Thread.sleep(10)
        }
        return null
    }

    @Test fun aRefusedLoginIsAnsweredAndClosed() {
        val (session, peer) = session()
        peer.use {
            LoginWriteEvent(session, AuthResponse.InvalidCredentials).run()
            assertFalse(session.isActive)
            assertEquals(listOf(AuthResponse.InvalidCredentials.ordinal), answer(peer))
        }
    }

    @Test fun aRegistryReplyIsAnsweredAndClosed() {
        val (session, peer) = session()
        peer.use {
            AccountRegister.read(session, 147, ByteBuffer.wrap(byteArrayOf(1, 1, 7, -40, 0, 1))) // a birthday and a country
            assertEquals(listOf(2), answer(peer)) // RegistryResponse.SUCCESS
        }
    }
}
