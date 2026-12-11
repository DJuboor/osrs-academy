package core.net

import core.game.world.repository.DisconnectionQueue
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** A mass disconnect added to the queue from network threads while the game thread read it, and a plain HashMap
 *  broke (NegativeArraySizeException each update, the world stalled). Many threads checking and removing at once must not. */
class DisconnectionQueueConcurrencyTest {
    @Test fun manyThreadsAtOnceLeaveTheQueueUsable() {
        val q = DisconnectionQueue()
        val pool = Executors.newFixedThreadPool(8)
        val start = CountDownLatch(1)
        val errors = java.util.concurrent.atomic.AtomicInteger()
        repeat(8) { t ->
            pool.submit {
                start.await()
                try { repeat(20_000) { i -> val n = "p$t-$i"; q.contains(n); q.remove(n); q.isEmpty(); q.contains(null); q.remove(null); q[null] } } catch (e: Throwable) { errors.incrementAndGet() }
            }
        }
        start.countDown(); pool.shutdown(); Assertions.assertTrue(pool.awaitTermination(60, TimeUnit.SECONDS))
        Assertions.assertEquals(0, errors.get())
        Assertions.assertTrue(q.isEmpty())
    }
}
