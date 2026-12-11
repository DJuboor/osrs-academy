package core.net

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.util.concurrent.Executors

/** An address holds so many connections and no more, and one that never logs in is closed (IoEventHandler.accept, sweep). */
class ConnectionLimitTest {
    @Test fun anAddressPastItsConnectionsIsRefusedAndAnIdleHandshakeIsClosed() {
        val was = IoEventHandler.maxPerAddress
        val selector = Selector.open()
        val server = ServerSocketChannel.open().apply { bind(InetSocketAddress("127.0.0.1", 0)); configureBlocking(false) }
        val acceptKey = server.register(selector, SelectionKey.OP_ACCEPT)
        val handler = IoEventHandler(Executors.newSingleThreadExecutor())
        val peers = ArrayList<SocketChannel>()
        try {
            IoEventHandler.maxPerAddress = 3
            // Given five connections from one address
            repeat(5) { peers.add(SocketChannel.open(server.localAddress)); handler.accept(acceptKey, selector) }
            // Then three have sessions and the rest were closed
            val sessions = { selector.keys().mapNotNull { it.attachment() as? IoSession }.filter { it.isActive } }
            assertEquals(3, sessions().size)
            // When one goes and the sweep counts again, Then the address may connect once more
            sessions().first().disconnect()
            selector.selectNow()
            handler.sweep(selector, System.currentTimeMillis())
            peers.add(SocketChannel.open(server.localAddress)); handler.accept(acceptKey, selector)
            assertEquals(3, sessions().size)
            // And a connection still at its handshake long after it was made is closed
            assertFalse(sessions().any { it.loginOverdue(System.currentTimeMillis()) })
            handler.sweep(selector, System.currentTimeMillis() + IoEventHandler.LOGIN_WITHIN_MS + 1)
            assertTrue(sessions().isEmpty())
        } finally {
            IoEventHandler.maxPerAddress = was
            peers.forEach { it.close() }
            server.close(); selector.close()
        }
    }
}
