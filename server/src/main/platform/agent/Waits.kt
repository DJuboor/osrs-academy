package platform.agent

import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** A tool's answer still to come: what a tool that waits ticks returns instead of holding its caller's thread ([Waits]). */
class Parked(val future: CompletableFuture<out Any?>) {
    /** The answer, for a caller that holds its thread anyway (Tool.run). */
    fun get(): Any? = try { future.get() } catch (e: ExecutionException) { throw e.cause ?: e }
}

/**
 * Parked waits: a call that waits for the game (wait_event, copilot_wait, an action until the player settles, a trip, a
 * fight session's every tick) holds no thread while it waits. Its check runs on the game thread once a tick, in the
 * layer's tick (Agents.tick) on the players' budget, and its answer completes a future that the HTTP layer writes from
 * [replies] (PlayerMcp, Mcp). So an AI-driven character costs a thread only for the tick or two its call's own game
 * work takes, and thousands can wait at once (about 128 could act at one instant if each wait held an
 * HTTP thread). A world in lockstep (platform.rl.Lockstep) never parks: its calls run inside a step's ticks.
 */
object Waits {
    private class W(val deadline: Long, val step: (Boolean) -> Any?, val f: CompletableFuture<Any?>)

    private val waiting = ConcurrentLinkedQueue<W>()
    private val count = AtomicInteger()
    /** Parked calls at once on this world (AGENT_PLAYER_WAITS): past it a player's call is refused as busy. */
    val MAX = System.getenv("AGENT_PLAYER_WAITS")?.toIntOrNull()?.coerceAtLeast(1) ?: 20_000
    /** The threads that write parked calls' answers (a write is a few kilobytes to a socket). */
    val replies = Executors.newFixedThreadPool(4) { r -> Thread(r, "agent-replies").also { it.isDaemon = true } }

    /** The threads that finish a parked call whose last part blocks (walk_to's read of what stopped it, travel_to's second
     *  try): a tick or two each; past them such work queues. */
    val after = Executors.newFixedThreadPool(32) { r -> Thread(r, "agent-after").also { it.isDaemon = true } }

    fun size(): Int = count.get()

    /** [block] on the game thread at the next tick, in the parked waits' turn (the players' budget). */
    fun game(block: () -> Any): CompletableFuture<Any?> = wait(Long.MAX_VALUE) { block() }

    /**
     * A wait whose [step] runs on the game thread once a tick, from the next one, with whether [deadlineMs] (the wall
     * clock) has passed: null waits on, anything else is the answer (a thrown error the call's). It must answer once the
     * deadline has passed.
     */
    fun park(deadlineMs: Long, step: (timedOut: Boolean) -> Any?): Parked = Parked(wait(deadlineMs, step))

    private fun wait(deadlineMs: Long, step: (Boolean) -> Any?): CompletableFuture<Any?> {
        val f = CompletableFuture<Any?>()
        count.incrementAndGet()
        f.whenComplete { _, _ -> count.decrementAndGet() }
        waiting.add(W(deadlineMs, step, f))
        return f
    }

    /** Each parked check once, until [untilNanos]; those left over go first next tick. On the game thread. */
    fun tick(untilNanos: Long) {
        val now = System.currentTimeMillis()
        var n = waiting.size
        while (n-- > 0) {
            val w = waiting.poll() ?: break
            if (w.f.isDone) continue
            // its answer is given at the end of the layer's tick, off the game thread (Agents.finished)
            val v = try { w.step(now >= w.deadline) } catch (e: Throwable) { Agents.finished.add { w.f.completeExceptionally(e) }; continue }
            if (v != null) Agents.finished.add { w.f.complete(v) } else waiting.add(w)
            if (System.nanoTime() > untilNanos) break
        }
    }

    /** Every parked call answered [answer] now, off the game thread: the world stops (Restart), and no tick will check them again. */
    fun answerAll(answer: Any) { while (true) (waiting.poll() ?: break).f.complete(answer) }

    /** Tests: nothing parked. */
    fun clear() { while (true) (waiting.poll() ?: break).f.cancel(false) }
}
