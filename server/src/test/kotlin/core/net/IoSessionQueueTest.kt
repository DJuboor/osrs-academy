package core.net

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.util.concurrent.Executors

/** A connection that asks for more and reads nothing is closed once it holds [IoSession.MAX_QUEUED_BYTES]. */
class IoSessionQueueTest {
    /** A session of this server on a loopback connection whose other end ([second]) never reads. */
    private fun session(): Pair<IoSession, SocketChannel> {
        val server = ServerSocketChannel.open().apply { bind(InetSocketAddress("127.0.0.1", 0)) }
        val peer = SocketChannel.open(server.localAddress)
        val accepted = server.accept().apply { configureBlocking(false) }
        server.close()
        return IoSession(accepted.register(Selector.open(), SelectionKey.OP_READ), Executors.newSingleThreadExecutor()) to peer
    }

    @Test fun aSessionWhosePeerReadsNothingIsClosedAtTheCapNotKeptInMemory() {
        val (session, peer) = session()
        peer.use {
            val file = 1 shl 20
            repeat(8) { session.queue(ByteBuffer.allocate(file)) }
            assertTrue(session.isActive, "eight megabytes waiting is a slow client")
            repeat((IoSession.MAX_QUEUED_BYTES / file).toInt() + 8) { if (session.isActive) session.queue(ByteBuffer.allocate(file)) }
            assertFalse(session.isActive, "past the cap the session is closed")
        }
    }
}
