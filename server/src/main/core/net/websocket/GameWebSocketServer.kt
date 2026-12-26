package core.net.websocket

import core.api.log
import core.net.IoEventHandler
import core.net.JS5Queue
import core.tools.Log
import org.java_websocket.WebSocket
import org.java_websocket.WebSocketImpl
import org.java_websocket.drafts.Draft
import org.java_websocket.drafts.Draft_6455
import org.java_websocket.enums.Opcode
import org.java_websocket.exceptions.InvalidDataException
import org.java_websocket.exceptions.LimitExceededException
import org.java_websocket.framing.CloseFrame
import org.java_websocket.framing.Framedata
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
 * What a peer can leave in memory has the game port's limits: unsent bytes and unread messages (WebSocketIoSession), the
 * answers to its pings, and a message's fragments ([Frames]).
 */
class GameWebSocketServer(port: Int, poolSize: Int, private val origins: Set<String> = emptySet()) :
    WebSocketServer(InetSocketAddress(port), listOf<Draft>(Frames())) {
    companion object {
        const val MAX_FRAME = 65_536
        const val MAX_PONGS = 256
        fun allowed(origin: String?, origins: Set<String>): Boolean = origin.isNullOrEmpty() || origin in origins
    }

    /** The protocol with a message's fragments held to [MAX_FRAME] together: the library limits each alone, and keeps them all. */
    private class Frames : Draft_6455(emptyList(), MAX_FRAME) {
        private var parts = 0

        override fun processFrame(conn: WebSocketImpl, frame: Framedata) {
            if (frame.opcode == Opcode.CONTINUOUS || !frame.isFin) {
                parts += frame.payloadData.remaining() + 64 // an empty one is kept too
                if (parts > MAX_FRAME) throw LimitExceededException("fragments", MAX_FRAME)
                if (frame.isFin) parts = 0
            }
            super.processFrame(conn, frame)
        }

        override fun copyInstance(): Draft = Frames()
    }

    private val service: ExecutorService = Executors.newFixedThreadPool(poolSize) { runnable ->
        Thread(runnable, "WebSocketIo").apply {
            isDaemon = true
        }
    }
    internal val sessions = ConcurrentHashMap<WebSocket, WebSocketIoSession>()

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
            (sessions.values.count { it.address == address } < IoEventHandler.maxPerAddress).also { if (it) sessions[conn] = WebSocketIoSession(conn as WebSocketImpl, service, address) }
        }
        if (!added) conn.close(CloseFrame.TRY_AGAIN_LATER, "too many connections")
    }

    override fun onClose(conn: WebSocket, code: Int, reason: String, remote: Boolean) {
        val session = sessions.remove(conn)
        if (session != null && session.isActive) {
            session.disconnect("${if (remote) "the browser" else "the world"} closed it (code $code${if (reason.isEmpty()) "" else ", $reason"})")
        }
    }

    override fun onMessage(conn: WebSocket, message: String) {
        log(javaClass, Log.WARN, "Closing websocket client ${conn.remoteSocketAddress}: text frames are unsupported.")
        conn.close(1003, "Binary frames only")
    }

    override fun onMessage(conn: WebSocket, message: ByteBuffer) {
        val session = sessions[conn] ?: run {
            conn.close(1011, "Session not initialized")
            return
        }
        val copy = ByteBuffer.allocate(message.remaining())
        copy.put(message)
        copy.flip()
        val size = copy.remaining()
        if (!session.waits(size)) return session.cut()
        val reader = session.producer.produceReader(session, copy)
        service.execute { try { reader.run() } finally { session.read(size) } }
    }

    /** A browser sends no pings of its own; answers to a peer that takes none would pile up. */
    override fun onWebsocketPing(conn: WebSocket, f: Framedata) {
        if ((conn as WebSocketImpl).outQueue.size > MAX_PONGS) conn.closeConnection(CloseFrame.POLICY_VALIDATION, "too many pings")
        else super.onWebsocketPing(conn, f)
    }

    override fun onError(conn: WebSocket?, ex: Exception?) {
        if (ex != null) {
            log(javaClass, Log.ERR, "WebSocket server error: ${ex.message}")
        }
        if (conn != null) {
            sessions.remove(conn)?.disconnect("its connection failed: ${ex?.message}")
        }
    }

    private var closing: Set<WebSocket> = emptySet()
    private val sweeper = Timer("WebSocketSweep", true)

    override fun onStart() {
        sweeper.schedule(5_000L, 5_000L) {
            val now = System.currentTimeMillis()
            sessions.values.filter { it.loginOverdue(now) }.forEach { it.disconnect() }
            val full = JS5Queue.QUEUED.get() >= JS5Queue.TOTAL_BYTES
            sessions.values.filter { it.stalled(now, full) }.forEach { it.cut() }
            // one told goodbye that has not answered since the last look goes
            val leaving = connections.filter { it.isClosing }.toSet()
            leaving.filter { it in closing }.forEach { it.closeConnection(CloseFrame.NORMAL, "") }
            closing = leaving
        }
        sweeper.schedule(100L, 100L) { sessions.values.forEach { it.unpark() } }
        log(javaClass, Log.INFO, "WebSocket listener started on port $port.")
    }

    override fun stop(timeout: Int, closeMessage: String) {
        sweeper.cancel()
        super.stop(timeout, closeMessage)
        service.shutdownNow()
    }
}
