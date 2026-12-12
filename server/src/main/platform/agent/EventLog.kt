package platform.agent

import core.game.world.GameWorld

/**
 * One agent's events and messages, numbered. Readers pass the last number they saw, so reading consumes nothing:
 * the daemon, a co-pilot and the live page can all read the same log, and what happened before anyone attached is
 * still there (up to [CAPACITY] entries).
 */
class EventLog {
    data class Event(val seq: Long, val tick: Int, val kind: String, val data: Map<String, Any?>)

    private val events = ArrayDeque<Event>()
    private var next = 1L
    private val lock = Object()

    fun add(kind: String, data: Map<String, Any?> = emptyMap()) {
        synchronized(lock) {
            events.addLast(Event(next++, GameWorld.ticks, kind, data))
            while (events.size > CAPACITY) events.removeFirst()
            lock.notifyAll()
        }
    }

    /** Events after [since], oldest first. */
    fun since(since: Long, kinds: Set<String>? = null): List<Event> = synchronized(lock) {
        // the log is in number order: walk back from the newest to the first after [since] (an RL step reads a handful of
        // a log up to CAPACITY long, and filtering it whole was 4% of a duel world's game thread)
        var i = events.size
        while (i > 0 && events[i - 1].seq > since) i--
        (i until events.size).map { events[it] }.filter { kinds == null || it.kind in kinds }
    }

    val last: Long get() = synchronized(lock) { next - 1 }

    /** The numbers go on from [after], as the log of the same character's agent before a restart left them: a reader's
     *  `since` from then still reads what comes next. What this log already holds is numbered after it. */
    fun resume(after: Long) = synchronized(lock) {
        val first = events.firstOrNull()?.seq ?: next
        if (after < first) return@synchronized
        val shift = after + 1 - first
        val moved = events.map { it.copy(seq = it.seq + shift) }
        events.clear(); events.addAll(moved)
        next += shift
    }

    /** Blocks the calling (non-game) thread until an event of [kinds] arrives after [since], or [timeoutMs] pass. */
    fun await(since: Long, kinds: Set<String>?, timeoutMs: Long): List<Event> {
        val until = System.currentTimeMillis() + timeoutMs
        synchronized(lock) {
            while (true) {
                val hit = events.filter { it.seq > since && (kinds == null || it.kind in kinds) }
                if (hit.isNotEmpty()) return hit
                val left = until - System.currentTimeMillis()
                if (left <= 0) return emptyList()
                lock.wait(left)
            }
        }
    }

    companion object { const val CAPACITY = 500 }
}
