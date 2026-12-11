package platform.live

import java.util.concurrent.ConcurrentHashMap

/**
 * Where each agent has been, for the map's time scrubber (/api/positions): a sample every roster refresh (2 s) for
 * the last 24 hours, kept only when the agent moved or changed floor, so an idle character costs nothing.
 */
object Positions {
    private const val KEEP_MS = 24 * 60 * 60 * 1000L
    private val tracks = ConcurrentHashMap<String, ArrayDeque<LongArray>>() // [t, x, y, z]

    fun record(name: String, x: Int, y: Int, z: Int, now: Long = System.currentTimeMillis()) {
        val q = tracks.getOrPut(name) { ArrayDeque() }
        synchronized(q) {
            val last = q.lastOrNull()
            if (last == null || last[1].toInt() != x || last[2].toInt() != y || last[3].toInt() != z) q.addLast(longArrayOf(now, x.toLong(), y.toLong(), z.toLong()))
            while (q.isNotEmpty() && now - q.first()[0] > KEEP_MS) q.removeFirst()
        }
    }

    /** Every track's samples after [since] (ms), plus the last one before it so a track starts where it was. */
    fun since(since: Long): Map<String, List<List<Long>>> = tracks.mapValues { (_, q) ->
        synchronized(q) {
            val i = q.indexOfFirst { it[0] > since }
            val from = if (i <= 0) 0 else i - 1
            if (i == -1) listOfNotNull(q.lastOrNull()?.toList()) else q.drop(from).map { it.toList() }
        }
    }
}
