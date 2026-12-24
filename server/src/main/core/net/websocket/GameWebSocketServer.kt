package core.net.websocket

import core.api.log
import core.net.IoEventHandler
import core.net.IoSession
import core.tools.Log
import org.java_websocket.WebSocket
import org.java_websocket.drafts.Draft
import org.java_websocket.drafts.Draft_6455
import org.java_websocket.exceptions.InvalidDataException
import org.java_websocket.framing.CloseFrame
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.handshake.ServerHandshakeBuilder
import org.java_websocket.server.WebSocketServer
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.util.Timer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.concurrent.schedule

/**
 * The browser transport (server.websocket_enabled: on where config.yaml's web.play is). academy: a frame is at most [MAX_FRAME] bytes (a game
 * packet is a few KB), and a handshake whose Origin is not in [origins] (server.websocket_origins) is refused, so another
 * site's page can't drive a visitor's browser into the game; a client that sends no Origin (not a browser) is let in.
 */
class GameWebSocketServer(port: Int, poolSize: Int, private val origins: Set<String> = emptySet()) :
    WebSocketServer(InetSocketAddress(port), listOf<Draft>(Draft_6455(emptyList(), MAX_FRAME))) {
    companion object {
        const val MAX_FRAME = 65_536
        fun allowed(origin: String?, origins: Set<String>): Boolean = origin.isNullOrEmpty() || origin in origins
    }

    private val service: ExecutorService = Executors.newFixedThreadPool(poolSize) { runnable ->
        Thread(runnable, "WebSocketIo").apply {
            isDaemon = true
        }
    }
    private val sessions = ConcurrentHashMap<WebSocket, WebSocketIoSession>()

    init {
        // This pool processes websocket frames; it is not a cap on connected webclients.
        setTcpNoDelay(true)
        setReuseAddr(true)
    }

    override fun onWebsocketHandshakeReceivedAsServer(conn: WebSocket, draft: Draft, request: ClientHandshake): ServerHandshakeBuilder {
        if (!allowed(request.getFieldValue("Origin"), origins)) throw InvalidDataException(CloseFrame.POLICY_VALIDATION, "origin not allowed")
        return super.onWebsocketHandshakeReceivedAsServer(conn, draft, request)
    }

    override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {
        val address = platform.live.Access.address(conn.remoteSocketAddress.address, handshake.getFieldValue("X-Forwarded-For"))
        // the game port's limits (IoEventHandler): so many connections an address, and so long to log in
        // counted and added in one step: connections open on several threads at once
        val added = synchronized(sessions) {
            (sessions.values.count { it.address == address } < IoEventHandler.maxPerAddress).also { if (it) sessions[conn] = WebSocketIoSession(conn, service, address) }
        }
        if (!added) conn.close(CloseFrame.TRY_AGAIN_LATER, "too many connections")
    }

    override fun onClose(conn: WebSocket, code: Int, reason: String, remote: Boolean) {
        val session = sessions.remove(conn)
        if (session != null && session.isActive) {
            session.disconnect()
        }
    }

    override fun onMessage(conn: WebSocket, message: String) {
        log(javaClass, Log.WARN, "Closing websocket client ${conn.remoteSocketAddress}: text frames are unsupported.")
        conn.close(1003, "Binary frames only")
    }

    override fun onMessage(conn: WebSocket, message: ByteBuffer) {
        val session: IoSession = sessions[conn] ?: run {
            conn.close(1011, "Session not initialized")
            return
        }
        val copy = ByteBuffer.allocate(message.remaining())
        copy.put(message)
        copy.flip()
        service.execute(session.producer.produceReader(session, copy))
    }

    override fun onError(conn: WebSocket?, ex: Exception?) {
        if (ex != null) {
            log(javaClass, Log.ERR, "WebSocket server error: ${ex.message}")
        }
        if (conn != null) {
            sessions.remove(conn)?.disconnect()
        }
    }

    private val sweeper = Timer("WebSocketSweep", true)

    override fun onStart() {
        sweeper.schedule(5_000L, 5_000L) {
            val now = System.currentTimeMillis()
            sessions.values.filter { it.loginOverdue(now) }.forEach { it.disconnect() }
        }
        log(javaClass, Log.INFO, "WebSocket listener started on port $port.")
    }

    override fun stop(timeout: Int, closeMessage: String) {
        sweeper.cancel()
        super.stop(timeout, closeMessage)
        service.shutdownNow()
    }
}
