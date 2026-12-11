package platform.accounts

import core.ServerConstants
import core.game.world.GameWorld
import java.util.concurrent.atomic.AtomicInteger

/**
 * The tick's share for logins. A login's last step runs on the tick (LoginParser's pulse: the login listeners, the
 * saved content's hooks, the player's start), and its first ticks in the world cost more than the step: its first
 * scene, its interfaces and settings sent. [LOGIN_MS] of the tick thread in all, and a world back from an update has
 * everyone reconnect at once: 300 in one tick would be a second of it.
 * - Each tick takes [perTick] logins, as many as fit [TICK_SHARE] of its length at [LOGIN_MS] each (11 on Express's
 *   400 ms: 28 a second), always at least one, and none after their steps alone have used the share; the rest wait
 *   their turn, in the order they came ([take], [done]).
 * - A login that would wait longer than [MAX_WAIT_MS] is turned away at the door, before its password is checked or
 *   its save read ([full]; LoginReadEvent answers as it does when the check queue is full), and counts against
 *   nobody's tries.
 * The agent layer's logins (the operator's harness, residents and RL, a player's AI) are never made to wait: their
 * callers act on the next tick; they are counted, so clients give way to them. A lockstep world has no budget: its
 * ticks are not timed.
 */
object LoginBudget {
    const val TICK_SHARE = 0.10
    /** What a login costs the tick thread, ms, its step and its first ticks in the world: 3.2 to 3.9 beside 2,000
     *  characters with a full bank (WorldScaleBenchTest#logins), of which the step itself is 0.5. */
    const val LOGIN_MS = 3.5
    const val MAX_WAIT_MS = 20_000L

    private val waiting = AtomicInteger()
    private var tick = -1
    private var taken = 0
    private var spentNs = 0L

    /** The logins a tick takes. */
    fun perTick(): Int = maxOf(1, (ServerConstants.TICK_MS * TICK_SHARE / LOGIN_MS).toInt())

    /** The logins waiting for their tick step. */
    fun waiting(): Int = waiting.get()

    /** One more login would wait past [MAX_WAIT_MS] for its tick step. */
    fun full(): Boolean = !platform.rl.Lockstep.on && waiting.get().toLong() * ServerConstants.TICK_MS / perTick() > MAX_WAIT_MS

    /** A login is queued for its tick step. */
    fun queued() { waiting.incrementAndGet() }

    /** On the game thread: whether this tick takes one more login's step ([always]: an agent's). */
    fun take(always: Boolean): Boolean {
        if (GameWorld.ticks != tick) { tick = GameWorld.ticks; taken = 0; spentNs = 0 }
        return always || platform.rl.Lockstep.on || taken == 0 || (taken < perTick() && spentNs < ServerConstants.TICK_MS * 1_000_000L * TICK_SHARE)
    }

    /** A login's tick step ran, in [ns]. */
    fun done(ns: Long) {
        waiting.decrementAndGet()
        taken++
        spentNs += ns
    }

    /** For tests: as a world just started. */
    fun reset() { waiting.set(0); tick = -1; taken = 0; spentNs = 0 }
}
