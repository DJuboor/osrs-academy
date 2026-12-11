package core.rl

import TestUtils
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.repository.Repository
import core.net.packet.PacketProcessor
import core.net.packet.PacketWriteQueue
import core.plugin.CorePluginTypes.Managers
import platform.agent.Mcp
import platform.bots.minigames.MinigameBots
import platform.bots.world.WorldBots
import org.junit.jupiter.api.Test
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

import platform.rl.Lockstep
/**
 * Lockstep's numbers, printed as BENCH lines (no assertion on speed): ticks a second in lockstep with one player
 * and 0, 10 and 100 of the world's scripted residents, agent-steps a second through env_step over HTTP on loopback, and
 * where a tick's time goes with no bots. Run it alone: `deploy/ship/host-test.sh LockstepBenchTest`; the lines are
 * appended to `server/target/bench.txt` there (`ssh <host> 'cat ~/rs09/compile/<worktree>/server/target/bench.txt'`).
 */
class LockstepBenchTest {
    companion object {
        private const val DB = "lockstep_bench_test.db"
        // the residents price what they carry from the exchange's database; no random event takes the player away mid-run
        init { if (askedFor("LockstepBenchTest")) { TestUtils.preTestSetup(); java.io.File(DB).delete(); core.game.ge.GEDB.init(DB); core.ServerConstants.RANDOM_EVENTS = false } }
        @org.junit.jupiter.api.AfterAll @JvmStatic fun cleanup() { java.io.File(DB).delete() }

        /** Whether the run named exactly this class (-Dtest, or the worlds' host runner's TESTS): a benchmark takes minutes and
         *  leaves the JVM in its own state, so it never runs as part of the gate. */
        fun askedFor(name: String) = System.getProperty("test") == name || System.getenv("TESTS") == name
    }

    private val GE = Location(3165, 3480, 0)
    private fun say(line: String) { println("BENCH $line"); java.io.File("target/bench.txt").appendText("BENCH $line\n") }

    private fun ticksPerSecond(label: String, ticks: Int = 10_000) {
        Lockstep.step(1_000) // warm-up
        val start = System.nanoTime()
        Lockstep.step(ticks)
        val s = (System.nanoTime() - start) / 1e9
        say("ticks/s $label: ${(ticks / s).toInt()} ($ticks ticks in ${"%.2f".format(s)} s, ${"%.1f".format(s / ticks * 1e6)} us a tick; players in the world ${Repository.players.count { it != null }})")
    }

    @Test fun bench() {
        org.junit.jupiter.api.Assumptions.assumeTrue(askedFor("LockstepBenchTest"), "run alone, by name")
        // the phases of a tick with one player and no bots, as MajorUpdateWorker.handleTickActions runs them
        LockstepTest.agent("benchphase").use { p ->
            p.location = GE
            val names = listOf("packets in", "disconnections", "pulses", "tick listeners", "update sequence", "world pulse", "managers", "packets out")
            val t = LongArray(names.size)
            val w = GameWorld.majorUpdateWorker
            repeat(11_000) { i ->
                val phases = listOf<() -> Unit>({ PacketProcessor.processQueue() }, { Repository.disconnectionQueue.update() }, { GameWorld.Pulser.updateAll() },
                    { GameWorld.tickListeners.forEach { it.tick() } }, { w.sequence.start(); w.sequence.run(); w.sequence.end() }, { GameWorld.pulse() }, { Managers.tick() }, { PacketWriteQueue.flush() })
                for ((k, phase) in phases.withIndex()) { val s = System.nanoTime(); phase(); if (i >= 1_000) t[k] += System.nanoTime() - s }
            }
            say("phases, 0 bots, us a tick: " + names.indices.joinToString(", ") { "${names[it]} ${"%.1f".format(t[it] / 10_000 / 1e3)}" } + "; total ${"%.1f".format(t.sum() / 10_000 / 1e3)}")
        }

        // the residents alone: the server's own ticker would fill every minigame's lobby too once bots are switched on
        val ticker = object : core.api.TickListener { override fun tick() { platform.bots.BotTalk.tick(); WorldBots.tick() } }
        GameWorld.tickListeners.add(ticker)
        try {
            LockstepTest.lockstep {
                LockstepTest.agent("benchone").use { p ->
                    p.location = GE
                    ticksPerSecond("0 bots, 1 player")
                    // the world's residents (platform.bots.world.WorldBots), at the Grand Exchange where the player stands
                    MinigameBots.enabledOverride = true
                    for (n in listOf(10, 100)) {
                        MinigameBots.countOverride["world"] = n
                        Lockstep.onGame { while (WorldBots.bots.size < n) WorldBots.spawn(GE) }.get()
                        ticksPerSecond("$n bots, 1 player")
                        say("  residents alive after it: ${WorldBots.bots.size}; bot failures logged: ${MinigameBots.failures.size}")
                    }
                    Lockstep.onGame { WorldBots.clear() }.get()
                    MinigameBots.enabledOverride = null; MinigameBots.countOverride.clear()

                    // env_step over real HTTP on loopback, one tick a call
                    Mcp.start(0)
                    val http = HttpClient.newHttpClient()
                    fun calls(label: String, observe: Boolean, n: Int = 3_000) {
                        val body = """{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"env_step","arguments":{"player":"benchone","ticks":1,"observe":$observe}}}"""
                        val req = HttpRequest.newBuilder(URI("http://127.0.0.1:${Mcp.port}/mcp")).POST(HttpRequest.BodyPublishers.ofString(body)).build()
                        var bytes = 0L
                        repeat(300) { http.send(req, HttpResponse.BodyHandlers.ofString()) }
                        val before = GameWorld.ticks
                        val start = System.nanoTime()
                        repeat(n) { bytes += http.send(req, HttpResponse.BodyHandlers.ofString()).body().length }
                        val s = (System.nanoTime() - start) / 1e9
                        say("agent-steps/s over HTTP, ticks=1, $label: ${(n / s).toInt()} ($n calls in ${"%.2f".format(s)} s, ${bytes / n} bytes a reply, ${GameWorld.ticks - before} ticks; players in the world ${Repository.players.count { it != null }})")
                    }
                    // the same step without HTTP or JSON: what the transport costs is the difference
                    for (observe in listOf(true, false)) {
                        repeat(300) { LockstepTest.step("player" to "benchone", "ticks" to 1, "observe" to observe) }
                        val start = System.nanoTime()
                        repeat(3_000) { LockstepTest.step("player" to "benchone", "ticks" to 1, "observe" to observe) }
                        say("agent-steps/s in process (no HTTP, no JSON), ticks=1, observe $observe: ${(3_000 / ((System.nanoTime() - start) / 1e9)).toInt()}")
                    }
                    calls("observe", true)
                    calls("status only (observe false)", false)
                }
            }
        } finally { GameWorld.tickListeners.remove(ticker); MinigameBots.enabledOverride = null; MinigameBots.countOverride.clear() }
    }
}
