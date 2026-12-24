package core.net.websocket

import core.net.IoSession
import org.java_websocket.WebSocket
import org.java_websocket.WebSocketImpl
import org.java_websocket.exceptions.WebsocketNotConnectedException
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService

class WebSocketIoSession(
    private val socket: WebSocket,
    service: ExecutorService,
    address: String
) : IoSession(null, service, "$address:0") { // it takes a port off the end

    override fun queue(buffer: ByteBuffer?) {
        if (buffer == null || !socket.isOpen) {
            return
        }
        // a browser that stopped reading: its frames would pile up here (the game port's MAX_QUEUED_BYTES)
        if ((socket as? WebSocketImpl)?.outQueue.let { it != null && it.size > MAX_WAITING }) {
            disconnect()
            return
        }
        val copy = buffer.slice()
        val data = ByteArray(copy.remaining())
        copy.get(data)
        try {
            socket.send(data)
        } catch (e: WebsocketNotConnectedException) {
            disconnect()
        }
    }

    override fun write() {
        // WebSocket sessions bypass the SelectionKey-backed TCP write queue.
    }

    override fun disconnect() {
        if (!isActive) {
            return
        }
        super.disconnect()
        if (socket.isOpen) {
            socket.close()
        }
    }

    private companion object {
        const val MAX_WAITING = 8192 // frames
    }
}
