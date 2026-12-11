package platform.rl

import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

/**
 * Lockstep: a world whose config says `lockstep = true` under [world] has no clock of its own. Its tick loop
 * (MajorUpdateWorker) runs a tick only when a step asks for one, each the same tick a real-time world runs, and between
 * steps it runs the work the agent layer hands the game thread (Agents.onGame), so reads and clicks need no tick to
 * land. A world without the key never comes here: every caller checks [on] first.
 *
 * Gameplay reads the game clock (platform.clock.GameClock), which a tick moves on 600 ms whatever the stepping speed.
 */
object Lockstep {
    private val configured by lazy { ServerConfigParser.tomlData?.getBoolean("world.lockstep") == true }
    /** Tests switch the mode here; null leaves it to the config. */
    @Volatile var forced: Boolean? = null
    @JvmStatic val on: Boolean get() = forced ?: configured

    private val TICK = Runnable {}
    private val jobs = LinkedBlockingQueue<Runnable>()
    /** The tick loop's thread, once it has come to wait here. */
    @Volatile private var loop: Thread? = null
    /** One caller steps at a time: a step and the action applied in it are never interleaved with another's. */
    private val lock = ReentrantLock(true)
    /** The ticks the step running on this thread may still spend. */
    private val budget = ThreadLocal<IntArray>()

    /** A tool was still waiting for the game when its step's ticks ran out: what it started goes on in later steps. */
    class StillWaiting : RuntimeException("in_progress", null, false, false)

    /** The tick loop's wait: runs the work handed to the game thread until a tick is asked for (true), or for a second
     *  with nothing to do (false: the loop looks at whether it is still running, and comes back). */
    @JvmStatic fun awaitTick(): Boolean {
        loop = Thread.currentThread()
        while (true) {
            val job = try { jobs.poll(1, TimeUnit.SECONDS) } catch (e: InterruptedException) { null } ?: return false
            if (job === TICK) return true
            val t = System.nanoTime()
            job.run()
            platform.live.TickTimes.addTotal("env_jobs", System.nanoTime() - t) // the agent layer's work between ticks (acts, observations)
        }
    }

    /** Runs [block] on the game thread before the next tick. */
    fun <T> onGame(block: () -> T): CompletableFuture<T> {
        val f = CompletableFuture<T>()
        jobs.add(Runnable { try { f.complete(block()) } catch (e: Throwable) { f.completeExceptionally(e) } })
        return f
    }

    /** Runs exactly [ticks] ticks back to back and returns when the last has finished. */
    fun step(ticks: Int) {
        repeat(ticks) { jobs.add(TICK) }
        val done = onGame {}
        while (true) {
            try { done.get(5, TimeUnit.SECONDS); return } catch (e: java.util.concurrent.TimeoutException) {
                // a tick loop that died (an Error in a tick) never finishes the step: say so instead of waiting for ever
                if (loop?.isAlive == false) throw IllegalStateException("the world's tick loop has stopped; the step did not finish")
            }
        }
    }

    /** Holds the world for one caller: [block] alone steps it and acts in it until it returns. */
    fun <T> exclusive(block: () -> T): T {
        lock.lock()
        try { return block() } finally { lock.unlock() }
    }

    /**
     * Runs [block] with [ticks] ticks to spend, then spends what it left, so the world has advanced exactly [ticks]
     * when this returns. A wait inside ([pause]) is ticks of this step; one that outlasts them ends [block] with
     * [StillWaiting], which comes back as the second value.
     */
    fun <T> within(ticks: Int, block: () -> T): Pair<T?, Throwable?> {
        val left = intArrayOf(ticks)
        budget.set(left)
        try {
            return try { block() to null } catch (e: Throwable) { null to e }
        } finally {
            budget.remove()
            step(left[0])
        }
    }

    /** Runs [block] with up to [ticks] ticks to spend on its waits, and none after: a wait that outlasts them throws
     *  [StillWaiting]. */
    fun <T> upTo(ticks: Int, block: () -> T): T {
        budget.set(intArrayOf(ticks))
        try { return block() } finally { budget.remove() }
    }

    /** A tool's wait of [ticks] ticks: wall-clock time in a real-time world, ticks of the caller's step in lockstep. */
    fun pause(ticks: Int, tickMs: Long) {
        if (!on) return Thread.sleep(ticks * tickMs)
        val left = budget.get()
        val can = minOf(ticks, left?.get(0) ?: 0)
        if (left != null) left[0] -= can
        step(can)
        if (can < ticks) throw StillWaiting()
    }

    /** The clock a tool's deadline counts on: the world's ticks in lockstep, so a wait of 40 ticks is 40 ticks at any
     *  stepping speed. */
    fun now(tickMs: Long): Long = if (on) GameWorld.ticks * tickMs else System.currentTimeMillis()
}
