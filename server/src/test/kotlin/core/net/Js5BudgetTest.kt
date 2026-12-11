package core.net

import TestUtils
import core.cache.Cache
import core.net.producer.JS5EventProducer
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.net.StandardSocketOptions
import java.nio.ByteBuffer
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.util.concurrent.Executors

/** A cache connection that reads nothing holds its share of the cache's files and no more: its next files wait, unread,
 *  until it takes what it has (JS5Queue.SESSION_BYTES); then they come. */
class Js5BudgetTest {
    init { TestUtils.preTestSetup() }

    @Test fun aPeerReadingNothingHoldsItsShareNotEverythingItAsked() {
        val server = ServerSocketChannel.open().apply { bind(InetSocketAddress("127.0.0.1", 0)) }
        val peer = SocketChannel.open().apply { setOption(StandardSocketOptions.SO_RCVBUF, 4096); connect(server.localAddress) }
        val accepted = server.accept().apply { configureBlocking(false); setOption(StandardSocketOptions.SO_SNDBUF, 4096) }
        server.close()
        val session = IoSession(accepted.register(Selector.open(), SelectionKey.OP_READ), Executors.newSingleThreadExecutor())
        session.producer = JS5EventProducer()
        peer.use {
            // the cache's larger files, adding up to three shares
            var asked = 0L
            var largest = 0
            for (index in listOf(28, 23, 6, 0)) for (archive in 0 until Cache.getIndexes()[index].containersSize) {
                if (asked >= 3 * JS5Queue.SESSION_BYTES) break
                val size = Cache.getArchiveData(index, archive, true, 0)?.remaining() ?: 0
                if (size < 8_000) continue
                session.js5Queue.queue(index, archive, true)
                asked += size
                largest = maxOf(largest, size)
            }
            assertTrue(asked >= 3 * JS5Queue.SESSION_BYTES, "the cache has $asked bytes of such files")
            val until = System.currentTimeMillis() + 10_000
            while (!session.js5Queue.hasParked() && System.currentTimeMillis() < until) Thread.sleep(20)
            Thread.sleep(200)
            assertTrue(session.isActive, "a slow reader is waited for, not closed")
            assertTrue(session.js5Queue.hasParked(), "its next files wait")
            assertTrue(session.queuedBytes <= JS5Queue.SESSION_BYTES + largest, "${session.queuedBytes} bytes held")
            // once it reads, the rest come
            peer.configureBlocking(false)
            val buf = ByteBuffer.allocate(1 shl 16)
            var got = 0L
            val done = System.currentTimeMillis() + 20_000
            while (got < asked && System.currentTimeMillis() < done) {
                buf.clear()
                got += maxOf(0, peer.read(buf))
                session.write()
            }
            assertTrue(got >= asked, "$got of $asked bytes came")
        }
    }
}
