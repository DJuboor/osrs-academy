package platform.live

import core.game.world.GameWorld
import core.tools.Log
import java.lang.management.ManagementFactory
import java.lang.management.MemoryType
import kotlin.system.exitProcess

/**
 * Whether the game is alive, read without the game thread: the live world once sat with a dead tick thread for 27 hours
 * while `/api/world` kept answering from an HTTP thread. [ticked] stamps each completed tick; `/api/world`
 * and `/metrics` carry the tick count, that stamp and the numbers in [metrics] (deploy/host/health.sh reads the first
 * two); and a watchdog thread ends the process when the tick loop is running and no tick has completed for
 * ACADEMY_WATCHDOG_S seconds (default 30; 0 turns it off), so Docker's `restart: unless-stopped` brings the world back.
 */
object Health {
    /** Epoch ms of the last completed tick; 0 until the first. */
    @Volatile var tickAt = 0L; private set

    /** GameWorld.pulse, on the game thread: a tick has completed. */
    @JvmStatic fun ticked() { tickAt = System.currentTimeMillis(); if (firstTickAt == 0L) firstTickAt = tickAt }

    /** Epoch ms of the first completed tick: the watchdog leaves a world's first [GRACE_MS] alone (boot, login storms). */
    @Volatile var firstTickAt = 0L; private set
    const val GRACE_MS = 300_000L

    private const val CHECK_MS = 5_000L
    private val limitMs = (System.getenv("ACADEMY_WATCHDOG_S")?.toLongOrNull() ?: 30L) * 1000

    /**
     * Whether the watchdog fires at [now]: a tick has completed before, none within [limit] ms, and the watchdog's own
     * last round was recent. A round that came late means the whole process was held (a laptop asleep, a paused
     * container), not the tick alone, so that round passes and the tick gets its chance to run.
     */
    fun stalled(now: Long, tickAt: Long, lastCheck: Long, limit: Long, firstTick: Long = tickAt - GRACE_MS): Boolean =
        limit > 0 && tickAt > 0 && now - tickAt > limit && now - lastCheck < 3 * CHECK_MS && now - firstTick >= GRACE_MS

    /** Starts the watchdog (LiveLayer.startup). It looks only while the tick loop runs: not in tests, not in a shutdown, not in a lockstep world. */
    fun watch() {
        if (limitMs <= 0 || platform.rl.Lockstep.on) return // a lockstep world ticks only when stepped: a quiet minute is no stall
        Thread({
            var last = System.currentTimeMillis()
            while (true) {
                Thread.sleep(CHECK_MS)
                val now = System.currentTimeMillis()
                if (GameWorld.majorUpdateWorker.running && stalled(now, tickAt, last, limitMs, firstTickAt)) {
                    val tick = Thread.getAllStackTraces().entries.firstOrNull { it.key.name == "Major Update Worker" }
                    core.api.log(this::class.java, Log.ERR, "no tick for ${(now - tickAt) / 1000} s (tick ${GameWorld.ticks}); exiting so the world restarts. The tick thread: " +
                        (tick?.let { "${it.key.state}\n\tat " + it.value.joinToString("\n\tat ") } ?: "gone"))
                    // the shutdown hook saves whoever is online; if it hangs on what hung the tick, stop anyway
                    Thread({ exitProcess(1) }, "academy-watchdog-exit").apply { isDaemon = true }.start()
                    Thread.sleep(20_000)
                    Runtime.getRuntime().halt(1)
                }
                last = now
            }
        }, "academy-watchdog").apply { isDaemon = true }.start()
    }

    /**
     * The numbers `/api/world` and `/metrics` add, each read from a field or a JVM bean on the asking thread:
     * the tick and its age; ticks lost to slow ticks in the last minute; the game thread's queue (closures run and the
     * ms they took since start, how many wait and how long the oldest has); the heap left after the last collection;
     * the route planner's queue and the 95th percentile of its last plans.
     */
    fun metrics(now: Long = System.currentTimeMillis()): Map<String, Number> {
        val at = tickAt
        val heap = ManagementFactory.getMemoryPoolMXBeans().filter { it.type == MemoryType.HEAP }
        return linkedMapOf(
            "tick" to GameWorld.ticks,
            "tickAt" to at,
            "tickAgeMs" to if (at == 0L) 0L else now - at,
            "tickLagTicks" to TickTimes.lag(),
            "gameTasks" to platform.agent.Agents.tasksRun,
            "gameTaskMs" to platform.agent.Agents.tasksNanos / 1_000_000,
            "gameQueue" to platform.agent.Agents.queued(),
            "gameQueueOldestMs" to platform.agent.Agents.oldestWaitMs(now),
            "heapUsedMb" to heap.sumOf { it.usage?.used ?: 0L } / (1 shl 20),
            "heapAfterGcMb" to heap.sumOf { it.collectionUsage?.used ?: 0L } / (1 shl 20),
            "plannerQueue" to platform.agent.nav.Nav.plannerQueue(),
            "planP95Ms" to platform.agent.nav.Nav.planP95(),
        ) + platform.rl.Seats.metrics() // the bots seated with the seat server
    }

    /** [metrics] and the tick-time readout in Prometheus' text format, each as `rs_world_<name>{world="<id>"}`, and each
     *  tick phase's mean ms over the last minute as `rs_world_tick_phase_mean_ms{world="<id>",phase="<phase>"}`. */
    fun prometheus(): String {
        val world = GameWorld.settings?.worldId ?: 0
        val all = metrics() + TickTimes.view() + mapOf("players" to core.game.world.repository.Repository.players.count { it != null && it.isActive })
        return all.entries.joinToString("") { (k, v) ->
            val name = "rs_world_" + k.replace(Regex("[A-Z]")) { "_" + it.value.lowercase() }
            "# TYPE $name ${if (k == "tick" || k == "gameTasks" || k == "gameTaskMs") "counter" else "gauge"}\n$name{world=\"$world\"} $v\n"
        } + "# TYPE rs_world_tick_phase_mean_ms gauge\n" +
            TickTimes.phaseMeans().entries.joinToString("") { (phase, ms) -> "rs_world_tick_phase_mean_ms{world=\"$world\",phase=\"$phase\"} $ms\n" } +
            "# TYPE rs_world_tick_cpu_mean_ms gauge\nrs_world_tick_cpu_mean_ms{world=\"$world\"} ${TickTimes.cpuMean()}\n" +
            "# TYPE rs_world_tick_part_mean_ms gauge\n" +
            TickTimes.partMeans(top = 40).joinToString("") { (part, ms) -> "rs_world_tick_part_mean_ms{world=\"$world\",part=\"$part\"} $ms\n" } +
            "# TYPE rs_world_tick_part_worst_ms gauge\n" +
            TickTimes.partWorsts(top = 40).joinToString("") { (part, ms) -> "rs_world_tick_part_worst_ms{world=\"$world\",part=\"$part\"} $ms\n" }
    }
}
