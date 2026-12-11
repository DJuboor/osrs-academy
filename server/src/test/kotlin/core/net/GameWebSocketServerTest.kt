package core.net

import core.net.websocket.GameWebSocketServer
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.ServerSocket
import java.net.URI
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The browser transport refuses another site's page and a frame past its cap. */
class GameWebSocketServerTest {
    private class Client(port: Int, origin: String?) : WebSocketClient(URI("ws://127.0.0.1:$port/"), origin?.let { mapOf("Origin" to it) } ?: emptyMap()) {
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
}
