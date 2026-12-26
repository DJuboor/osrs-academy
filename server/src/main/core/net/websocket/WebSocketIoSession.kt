package core.net.websocket

import core.net.IoEventHandler
import core.net.IoSession
import core.net.JS5Queue
import org.java_websocket.WebSocketImpl
import org.java_websocket.exceptions.WebsocketNotConnectedException
import java.nio.ByteBuffer
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * A browser's connection as the game's session. The library writes the frames and keeps those not yet taken in its own
 * queue, so the game port's limits on what a peer may leave there (IoSession, JS5Queue, IoEventHandler.sweep) are counted
 * off that queue here: [settle] on each write and each sweep. A peer past one is [cut].
 */
class WebSocketIoSession(
    private val socket: WebSocketImpl,
    service: ExecutorService,
    address: String
) : IoSession(null, service, "$address:0") { // it takes a port off the end
    private var held = 0L // the bytes in the queue at the last look, or since it and still counted as there
    private var counted = 0L // of them, those in JS5Queue.QUEUED
    @Volatile private var moved = System.currentTimeMillis() // when the peer last took some
    private val unread = AtomicInteger()
    private val unreadBytes = AtomicLong()

    /** Looks at what the peer has left untaken, having just queued [added]. */
    @Synchronized private fun settle(added: Long): Long {
        val now = if (isActive) socket.outQueue.sumOf { it.remaining().toLong() } else 0
        if (now == 0L || now < held + added) moved = System.currentTimeMillis()
        held = now
        val js5 = if (isJs5) now else 0
        JS5Queue.QUEUED.addAndGet(js5 - counted)
        counted = js5
        return now
    }

    override fun getQueuedBytes(): Long = settle(0)

    override fun getLastWritten(): Long = moved

    override fun queue(buffer: ByteBuffer?) {
        if (buffer == null || !socket.isOpen) {
            return
        }
        val copy = buffer.slice()
        val data = ByteArray(copy.remaining())
        copy.get(data)
        try {
            socket.send(data)
        } catch (e: WebsocketNotConnectedException) {
            disconnect("its connection had ended")
            return
        }
        // the queue is walked when what was added since the last look could be past the limit, not at each of a tick's packets
        val past = synchronized(this) { held += data.size; held > MAX_QUEUED_BYTES }
        if (isJs5 || past || socket.outQueue.size > MAX_WAITING) {
            if (settle(0) > MAX_QUEUED_BYTES || socket.outQueue.size > MAX_WAITING) cut()
        }
    }

    override fun write() {
        // WebSocket sessions bypass the SelectionKey-backed TCP write queue.
    }

    /** A message of [size] bytes waits for the pool: false once too many do. */
    fun waits(size: Int): Boolean = unread.incrementAndGet() <= MAX_UNREAD && unreadBytes.addAndGet(size.toLong()) <= MAX_UNREAD_BYTES

    fun read(size: Int) {
        unread.decrementAndGet()
        unreadBytes.addAndGet(-size.toLong())
    }

    /** Files that waited for room go on once there is some. */
    fun unpark() {
        if (isJs5 && js5Queue.hasParked()) js5Queue.unpark()
    }

    /** Whether it is a cache connection that takes nothing of what it asked for, as IoEventHandler.sweep has it. */
    fun stalled(now: Long, full: Boolean): Boolean {
        if (!isJs5 || queuedBytes == 0L) return false
        val still = now - lastWritten
        return still > IoEventHandler.JS5_STALLED_MS || full && still > 5_000L
    }

    override fun disconnect() {
        if (!isActive) {
            return
        }
        super.disconnect()
        settle(0) // nothing of it counts now
        if (socket.isOpen) {
            socket.close()
        }
    }

    /** Closed at once: a goodbye waits behind all that the peer has not taken. */
    fun cut() {
        disconnect("the world closed it: too much waited in it")
        socket.closeConnection(1008, "too much waiting")
    }

    companion object {
        const val MAX_WAITING = 8192 // frames
        const val MAX_UNREAD = 500 // messages: a client sends a few a tick
        const val MAX_UNREAD_BYTES = 1L shl 20
    }
}
