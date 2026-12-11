package platform.live

import core.ServerConstants
import core.game.world.repository.Repository

/**
 * The last minute's tick times: the world's tick loop hands each tick's working time to [record],
 * which keeps them in a ring a minute long (150 ticks at 400 ms), and `/api/world` reports their mean and worst with the
 * bot count, so what a bot population costs is read, not guessed. One array write a tick; the sums are done per request.
 */
object TickTimes {
    private const val MINUTE_MS = 60_000
    /** A tick this long is named in the log, so a spike is found by its tick, not only as the minute's worst. */
    private const val SLOW_MS = 500
    /** The tick's phases as the tick loop times them (MajorUpdateWorker, PulseRunner, UpdateSequence); `other` is the rest. */
    val PHASES = listOf("packets", "bot_pulses", "other_pulses", "npcs", "players", "render", "other")
    private var ring = LongArray(0)
    private var phases = Array(PHASES.size) { LongArray(0) }
    private var next = 0
    private var filled = 0

    /** One tick's working time in ms (the sleep that pads it to the tick length is not counted), and the ms of each of
     *  [PHASES] but the last, which is what the others leave of [ms]. */
    @JvmStatic
    @Synchronized
    fun record(ms: Long, phase: LongArray = LongArray(0)) {
        if (ms >= SLOW_MS) core.api.log(this::class.java, core.tools.Log.WARN, "tick ${core.game.world.GameWorld.ticks} took $ms ms: " +
            pending.entries.sortedByDescending { it.value }.take(6).joinToString(", ") { "${it.key} ${it.value / 1_000_000}" }) // academy: and where it went (the collections' pauses in it as gc_pause)
        val size = (MINUTE_MS / ServerConstants.TICK_MS.coerceAtLeast(1)).toInt().coerceIn(1, 6_000)
        if (ring.size != size) { ring = LongArray(size); phases = Array(PHASES.size) { LongArray(size) }; parts.clear(); next = 0; filled = 0 }
        ring[next] = ms
        for (i in 0 until PHASES.size - 1) phases[i][next] = phase.getOrElse(i) { 0L }
        phases[PHASES.size - 1][next] = (ms - phase.sum()).coerceAtLeast(0)
        for (ring in parts.values) ring[next] = 0L
        for ((k, ns) in pending) parts.getOrPut(k) { LongArray(size) }[next] = ns
        pending.clear()
        next = (next + 1) % size
        if (filled < size) filled++
    }

    // the tick's named parts (each tick listener, the managers, the disconnect queue, ...): this tick's ns so far, and
    // a ring a minute long per part, written by [record] at the tick's slot
    private val pending = HashMap<String, Long>()
    private val parts = HashMap<String, LongArray>()

    /** Times [block] as part [name] of this tick (its share of what the phases leave as `other`). */
    @JvmStatic
    inline fun <T> part(name: String, block: () -> T): T {
        val start = System.nanoTime()
        try { return block() } finally { addPart(name, System.nanoTime() - start) }
    }

    @JvmStatic
    @Synchronized
    fun addPart(name: String, ns: Long) { pending[name] = (pending[name] ?: 0L) + ns; totals[name] = (totals[name] ?: 0L) + ns }

    // every part's ns since [totals] last cleared them, and the ticks since: a lockstep world's ticks run back to back
    // in well under a millisecond, which the minute's ms rings above cannot resolve (env_info)
    private val totals = HashMap<String, Long>()
    private var totalTicks = 0L
    private var totalsSince = System.nanoTime()

    /** Adds [ns] to part [name]'s running total only (game-thread work between ticks, such as a lockstep step's jobs). */
    @JvmStatic
    @Synchronized
    fun addTotal(name: String, ns: Long) { totals[name] = (totals[name] ?: 0L) + ns }

    /** One tick's whole working time in ns, for the running totals. */
    @JvmStatic
    @Synchronized
    fun tickDone(ns: Long) { totalTicks++; totals["tick"] = (totals["tick"] ?: 0L) + ns }

    /** The running totals as µs a tick by part (parts nest: npcs and player_tick are inside sequence_start), the ticks
     *  and the wall seconds they span; [clear] starts them again. */
    @Synchronized
    fun totals(clear: Boolean = false): Map<String, Any> {
        val out = linkedMapOf<String, Any>("ticks" to totalTicks, "seconds" to Math.round((System.nanoTime() - totalsSince) / 1e7) / 100.0,
            "us_per_tick" to totals.entries.sortedByDescending { it.value }.associate { (k, v) -> k to Math.round(v / 100.0 / maxOf(1L, totalTicks)) / 10.0 })
        if (clear) { totals.clear(); totalTicks = 0; totalsSince = System.nanoTime() }
        return out
    }

    /** The parts' worst ms in one tick over the last minute, the costliest [top] first: what a spike was made of. */
    @Synchronized
    fun partWorsts(top: Int = 20): List<Pair<String, Double>> = if (filled == 0) emptyList() else
        parts.map { (k, v) -> k to Math.round((v.take(filled).maxOrNull() ?: 0L) / 1e5) / 10.0 }.sortedByDescending { it.second }.take(top)

    private val collectors = java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()

    /** The JVM's collections' pause time so far, in ms (the tick loop reads it around each tick: part gc_pause). */
    @JvmStatic
    fun gcMs(): Long = collectors.sumOf { it.collectionTime.coerceAtLeast(0L) }

    /** The parts' mean ms a tick over the last minute, the costliest [top] first. */
    @Synchronized
    fun partMeans(top: Int = 20): List<Pair<String, Double>> = if (filled == 0) emptyList() else
        parts.map { (k, v) -> k to Math.round(v.take(filled).sum() / 1e5 / filled) / 10.0 }.sortedByDescending { it.second }.take(top)

    private val threads = java.lang.management.ManagementFactory.getThreadMXBean()
    private var cpu = LongArray(0)

    /** The calling thread's CPU time in ns (the tick loop reads it around each tick). */
    @JvmStatic
    fun threadCpuNs(): Long = threads.currentThreadCpuTime

    /** This tick's CPU time on the tick thread, in ns: the work itself, without the waits for a core a busy host adds to [record]'s wall time. Call before [record]. */
    @JvmStatic
    @Synchronized
    fun recordCpu(ns: Long) {
        if (cpu.size != ring.size || ring.isEmpty()) cpu = LongArray(ring.size.coerceAtLeast(1))
        cpu[next % cpu.size] = ns
    }

    /** The tick thread's mean CPU ms a tick over the last minute. */
    @Synchronized
    fun cpuMean(): Double = if (filled == 0 || cpu.size != ring.size) 0.0 else Math.round(cpu.take(filled).sum() / 1e5 / filled) / 10.0

    /** Each phase's mean ms a tick over the last minute. */
    @Synchronized
    fun phaseMeans(): Map<String, Double> = PHASES.indices.associate { i ->
        PHASES[i] to if (filled == 0) 0.0 else Math.round(phases[i].take(filled).sum() * 10.0 / filled) / 10.0
    }

    @Synchronized
    private fun stats(): Pair<Double, Long> {
        if (filled == 0) return 0.0 to 0L
        var sum = 0L; var worst = 0L
        for (i in 0 until filled) { sum += ring[i]; if (ring[i] > worst) worst = ring[i] }
        return sum.toDouble() / filled to worst
    }

    /** Whole ticks lost in the last minute: each tick's working time past the tick length, summed, in ticks. A mean hides
     *  this (40 ms mean, 700 ms worst on a 100 ms tick is a world that runs six ticks late). */
    @Synchronized
    fun lag(): Long {
        val tick = ServerConstants.TICK_MS.coerceAtLeast(1)
        var over = 0L
        for (i in 0 until filled) if (ring[i] > tick) over += ring[i] - tick
        return over / tick
    }

    /** The fields `/api/world` adds: mean and worst tick time over the last minute (ms), and the scripted players online. */
    fun view(): Map<String, Any> {
        val (mean, worst) = stats()
        return mapOf(
            "tickMeanMs" to Math.round(mean * 10) / 10.0,
            "tickWorstMs" to worst,
            "bots" to Repository.players.count { it != null && it.isActive && it.isArtificial },
        )
    }

    /** Tests: an empty minute. */
    @Synchronized
    fun reset() { cpu = LongArray(0); ring = LongArray(0); phases = Array(PHASES.size) { LongArray(0) }; parts.clear(); pending.clear(); next = 0; filled = 0 }
}
