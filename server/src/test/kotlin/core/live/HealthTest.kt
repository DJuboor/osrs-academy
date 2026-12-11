package core.live

import TestUtils
import platform.agent.Agents
import platform.agent.Mcp
import org.json.simple.JSONValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.net.URL

import platform.live.Health
import platform.live.TickTimes
class HealthTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun get(path: String) = URL("http://127.0.0.1:${Mcp.port}$path").readText()
    private fun world() = JSONValue.parse(get("/api/world")) as Map<*, *>
    private fun num(m: Map<*, *>, k: String) = (m[k] as Number).toLong()

    /** /api/world carries the game's tick count and when the last tick completed, and both move only with ticks. */
    @Test fun theWorldReportsItsTickAndWhenItLastTicked() {
        LiveTests.served
        TestUtils.advanceTicks(1)
        val before = world()
        Thread.sleep(5)
        assertEquals(num(before, "tick"), num(world(), "tick"), "an answer without a tick between is the same tick")
        assertEquals(num(before, "tickAt"), num(world(), "tickAt"))
        TestUtils.advanceTicks(2)
        val after = world()
        assertEquals(num(before, "tick") + 2, num(after, "tick"))
        assertTrue(num(after, "tickAt") > num(before, "tickAt"), "tickAt is the last completed tick's time")
        assertTrue(num(after, "tickAt") <= System.currentTimeMillis() && num(after, "tickAgeMs") >= 0)
    }

    /** The queue, heap and planner numbers are in /api/world and, in Prometheus' text format, in /metrics. */
    @Test fun theWorldReportsItsQueueHeapAndPlanner() {
        LiveTests.served
        val ran = num(world(), "gameTasks")
        val waiting = Agents.onGame { 1 }
        assertTrue(num(world(), "gameQueue") >= 1L, "a closure waits for the tick")
        // other threads (the spectator roster) queue closures too: tick until this one has run, never wait for ever
        repeat(50) { if (!waiting.isDone) { Agents.tick(); TestUtils.advanceTicks(1) } } // the test tick does not run the agents' queue
        waiting.get(5, java.util.concurrent.TimeUnit.SECONDS)
        val w = world()
        assertTrue(num(w, "gameTasks") >= ran + 1)
        assertTrue(num(w, "heapUsedMb") > 0)
        for (k in listOf("tickLagTicks", "gameTaskMs", "gameQueueOldestMs", "heapAfterGcMb", "plannerQueue", "planP95Ms")) assertTrue(w.containsKey(k), k)
        val text = get("/metrics")
        assertTrue(Regex("""(?m)^rs_world_tick\{world="\d+"} ${num(w, "tick")}$""").containsMatchIn(text), text)
        assertTrue(text.contains("rs_world_heap_after_gc_mb{") && text.contains("# TYPE rs_world_game_tasks counter"), text)
    }

    /** /metrics is Prometheus' text format (one TYPE line a name, then its samples) and carries each tick phase's mean
     *  over the last minute, the rest of the tick as `other`, each timed part of that rest (a tick listener, the
     *  managers), and the players online. */
    @Test fun metricsCarryTheTickPhasesInPrometheusFormat() {
        TickTimes.reset()
        TickTimes.addPart("MinigameBotsTicker", 3_000_000); TickTimes.part("managers") { }
        TickTimes.record(20, longArrayOf(1, 2, 3, 4, 5, 2))
        TickTimes.addPart("MinigameBotsTicker", 1_000_000)
        TickTimes.recordCpu(12_000_000)
        TickTimes.record(40, longArrayOf(3, 2, 3, 4, 5, 6))
        val text = Health.prometheus()
        TickTimes.reset()
        val typed = mutableListOf<String>()
        for (line in text.lines().filter { it.isNotEmpty() }) {
            val type = Regex("""^# TYPE ([a-z_][a-z0-9_]*) (counter|gauge)$""").find(line)
            if (type != null) { assertFalse(type.groupValues[1] in typed, "one TYPE line for ${type.groupValues[1]}"); typed += type.groupValues[1]; continue }
            val sample = Regex("""^([a-z_][a-z0-9_]*)\{world="\d+"(,phase="[a-z_]+"|,part="[A-Za-z_]+")?} -?\d+(\.\d+)?$""").find(line)
            assertTrue(sample != null && sample.groupValues[1] == typed.last(), "a sample under its own TYPE line: '$line'")
        }
        for ((phase, ms) in listOf("packets" to 2.0, "bot_pulses" to 2.0, "npcs" to 4.0, "render" to 4.0, "other" to 10.0))
            assertTrue(Regex("""(?m)^rs_world_tick_phase_mean_ms\{world="\d+",phase="$phase"} $ms$""").containsMatchIn(text), "$phase $ms in\n$text")
        assertTrue(Regex("""(?m)^rs_world_tick_part_mean_ms\{world="\d+",part="MinigameBotsTicker"} 2.0$""").containsMatchIn(text), text)
        assertTrue(text.contains("part=\"managers\""), text)
        assertTrue(Regex("""(?m)^rs_world_tick_cpu_mean_ms\{world="\d+"} 6.0$""").containsMatchIn(text), text) // 0 and 12 ms over two ticks
        assertTrue(Regex("""(?m)^rs_world_players\{world="\d+"} \d+$""").containsMatchIn(text), text)
    }

    /** Ticks lost to slow ticks: a 400 ms tick that took 1,300 ms lost two whole ticks. */
    @Test fun slowTicksCountAsLag() {
        val tick = core.ServerConstants.TICK_MS
        TickTimes.reset(); TickTimes.record(10); TickTimes.record(tick * 3 + 100)
        assertEquals(2L, TickTimes.lag())
        TickTimes.reset()
    }

    /** The watchdog fires on a tick that stopped, not before the first tick, not when switched off, and not on the
     *  round after the whole process was held (a laptop that slept). */
    /** The agent layer's HTTP holds at most four calls a thread waiting: one more is refused, not queued. */
    @Test fun theAgentHttpQueueIsBounded() {
        val pool = Mcp.executor(threads = 8)
        val gate = java.util.concurrent.CountDownLatch(1)
        try {
            repeat(8 + 32) { pool.execute { gate.await() } }
            org.junit.jupiter.api.Assertions.assertThrows(java.util.concurrent.RejectedExecutionException::class.java) { pool.execute { } }
        } finally { gate.countDown(); pool.shutdown() }
    }

    @Test fun theWatchdogFiresOnlyOnAStalledTick() {
        val now = 1_000_000L
        assertTrue(Health.stalled(now, tickAt = now - 31_000, lastCheck = now - 5_000, limit = 30_000))
        assertFalse(Health.stalled(now, tickAt = now - 29_000, lastCheck = now - 5_000, limit = 30_000))
        assertFalse(Health.stalled(now, tickAt = 0, lastCheck = now - 5_000, limit = 30_000), "no tick yet: still starting")
        assertFalse(Health.stalled(now, tickAt = now - 31_000, lastCheck = now - 5_000, limit = 30_000, firstTick = now - 60_000), "a stall in the first five minutes after boot is left alone")
        assertTrue(Health.stalled(now, tickAt = now - 31_000, lastCheck = now - 5_000, limit = 30_000, firstTick = now - Health.GRACE_MS), "after the grace it fires")
        assertFalse(Health.stalled(now, tickAt = now - 31_000, lastCheck = now - 5_000, limit = 0), "off")
        assertFalse(Health.stalled(now, tickAt = now - 3_600_000, lastCheck = now - 3_600_000, limit = 30_000), "the process was held")
    }

    /** deploy/host/health.sh's check: silent, a stale tick or a tick that has not advanced fails; a fresh, advancing one passes. */
    @Test fun theHealthScriptFailsADeadTickThread() {
        val script = File("../deploy/host/health.sh")
        assertTrue(script.isFile, "deploy/host/health.sh beside server/")
        fun verdict(body: String, now: Long, last: String): String {
            val p = ProcessBuilder("bash", "-c", "source '${script.path}'; verdict \"\$1\" \"\$2\" 30 \"\$3\"", "verdict", body, now.toString(), last).redirectErrorStream(true).start()
            return p.inputStream.bufferedReader().readText().trim().also { p.waitFor() }
        }
        val body = """{"world":6,"tickMs":400,"tick":1200,"tickAt":1700000000000,"tickAgeMs":12}"""
        assertEquals("ok", verdict(body, 1700000005000, "1100"))
        assertEquals("ok", verdict(body, 1700000005000, ""), "the first check has no tick to compare")
        assertEquals("/api/world silent", verdict("", 1700000005000, "1100"))
        assertEquals("last tick 31 s ago", verdict(body, 1700000031000, "1100"), "an HTTP thread answering for a dead tick thread")
        assertEquals("tick 1200 has not advanced since the last check", verdict(body, 1700000005000, "1200"))
        assertEquals("/api/world answers without a tick", verdict("""{"world":6,"tickMs":400}""", 1700000005000, ""))
    }
}
