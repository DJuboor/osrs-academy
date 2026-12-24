package core.net

import core.net.websocket.GameWebSocketServer
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.Access
import java.net.ServerSocket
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

    @Test fun anOriginNotListedIsRefusedAndABigFrameClosesTheConnection() {
        val port = ServerSocket(0).use { it.localPort }
        val server = GameWebSocketServer(port, 1, setOf("https://osrs-academy.org"))
        server.start()
        try {
            Thread.sleep(300)
            // Given another site's page, Then the handshake is refused
            assertFalse(Client(port, "https://evil.example").connectBlocking(5, TimeUnit.SECONDS), "another site's origin")
            // Given the listed origin and a client that sends none, Then each is let in
            assertTrue(Client(port, "https://osrs-academy.org").also { it.connectBlocking(5, TimeUnit.SECONDS) }.isOpen)
            val c = Client(port, null)
            assertTrue(c.connectBlocking(5, TimeUnit.SECONDS))
            // When it sends a frame past the cap, Then it is closed as too big
            c.send(ByteArray(GameWebSocketServer.MAX_FRAME + 1))
            assertTrue(c.closed.await(5, TimeUnit.SECONDS))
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
            Thread.sleep(300)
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
}
