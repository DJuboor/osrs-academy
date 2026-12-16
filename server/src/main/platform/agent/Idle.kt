package platform.agent

/**
 * How an AI-driven character spends its game ticks (Agent.watch counts each): idle (no action, no movement, no walk
 * queued, no combat) or acting. Over the last hour in minute buckets, and since its login with the longest idle stretch
 * and the one it is in now, in ticks. Kept over a restart (Restart). Game thread.
 */
class Idle {
    /** Each bucket's minute (wall clock), and its ticks and idle ticks. */
    private val minute = LongArray(60) { -1 }
    private val all = LongArray(60)
    private val idle = LongArray(60)
    var ticks = 0L; private set
    var idleTicks = 0L; private set
    /** The idle stretch it is in now (0: acting), and the longest since login. */
    var stretch = 0L; private set
    var longest = 0L; private set

    fun tick(isIdle: Boolean, now: Long) {
        val i = bucket(now / 60_000)
        all[i]++; ticks++
        if (isIdle) { idle[i]++; idleTicks++; stretch++; longest = maxOf(longest, stretch) } else stretch = 0
    }

    private fun bucket(m: Long): Int {
        val i = (m % 60).toInt()
        if (minute[i] != m) { minute[i] = m; all[i] = 0; idle[i] = 0 }
        return i
    }

    /** Ticks and idle ticks in the hour up to [now]. */
    fun hour(now: Long): Pair<Long, Long> {
        val m = now / 60_000
        var a = 0L; var d = 0L
        for (i in 0 until 60) if (minute[i] in m - 59..m) { a += all[i]; d += idle[i] }
        return a to d
    }

    fun kept(): Map<String, Any?> = mapOf("ticks" to ticks, "idleTicks" to idleTicks, "stretch" to stretch, "longest" to longest,
        "minute" to minute.toList(), "all" to all.toList(), "idle" to idle.toList())

    /** Back after a restart: what was [kept] taken up into what this counter has counted since. A stretch that was
     *  running goes on if the character has been idle ever since. */
    fun restore(kept: Map<*, *>) {
        fun n(k: String) = (kept[k] as? Number)?.toLong() ?: 0L
        fun list(k: String) = (kept[k] as? List<*>).orEmpty().map { (it as? Number)?.toLong() ?: 0L }
        val m = list("minute"); val a = list("all"); val d = list("idle")
        for (i in 0 until minOf(60, m.size, a.size, d.size)) {
            if (m[i] < 0) continue
            if (minute[i] == m[i]) { all[i] += a[i]; idle[i] += d[i] }
            else if (minute[i] < m[i]) { minute[i] = m[i]; all[i] = a[i]; idle[i] = d[i] }
        }
        if (stretch == ticks) stretch += n("stretch")
        ticks += n("ticks"); idleTicks += n("idleTicks")
        longest = maxOf(longest, n("longest"), stretch)
    }

    /** The Fleet view's line for it (GET|POST /api/agents/mine/idle): the share of its ticks spent idle, in percent, in
     *  the last hour and since login, with their tick counts, and its longest idle stretch and the one now in seconds. */
    fun view(now: Long, tickMs: Long): Map<String, Any?> {
        val (h, hi) = hour(now)
        fun pct(of: Long, n: Long) = if (of == 0L) 0L else Math.round(n * 100.0 / of)
        return linkedMapOf("hourTicks" to h, "hourIdle" to pct(h, hi), "loginTicks" to ticks, "loginIdle" to pct(ticks, idleTicks),
            "longest" to longest * tickMs / 1000, "idleNow" to stretch * tickMs / 1000)
    }
}
