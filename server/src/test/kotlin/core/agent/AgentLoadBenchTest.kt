package core.agent

import MockPlayer
import TestUtils
import core.game.world.map.Location
import core.game.world.update.RenderPass
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import platform.agent.Agent
import platform.agent.AgentSession
import platform.agent.Agents
import platform.agent.Parked
import platform.agent.PlayerMcp
import platform.agent.Waits
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import kotlin.random.Random

/**
 * The game thread's cost of players' AIs (100 AIs on Express raised the tick from 120 to 172 ms, the
 * agent layer 18 ms of it): N clientless characters at Lumbridge, each calling as deploy/loadtest/loadtest.py's AI does (observe,
 * then a walk_to within 6 tiles 75%, bank 25%; its chat is left out, as each line is written to the players' log
 * database, whose disk slowed the classes beside it) through PlayerMcp.call on HTTP-like threads, a call every 2-3 ticks
 * once the last has answered; and N parked wait_events. Each tick's agent layer (Agents.tick) and the AIs'
 * own render (RenderPass, one thread) are timed in the game thread's CPU (a busy host's waits for a core left out): ms a
 * tick for each AI, printed as BENCH lines. Run by name it also samples where the agent layer's time goes. Out of the
 * gate (it takes 30-45 s): `MVN_ARGS=-Dbench=1 deploy/ship/host-test.sh AgentLoadBenchTest`.
 */
@EnabledIfSystemProperty(named = "bench", matches = ".+")
class AgentLoadBenchTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val pool = Executors.newFixedThreadPool(64) { r -> Thread(r, "bench-http").also { it.isDaemon = true } }
    private val ais = ArrayList<MockPlayer>()
    private fun say(line: String) { println("BENCH $line"); java.io.File("target/bench.txt").appendText("BENCH $line\n") }

    @AfterEach fun off() {
        Waits.clear()
        for (p in ais) { Agents.online.remove(p.name); PlayerMcp.clientless.remove(p.name); p.close() }
        ais.clear()
        pool.shutdownNow()
    }

    /** [n] more AIs' characters, each clientless (an AgentSession), stood within 8 tiles of Lumbridge's castle. */
    private fun spawn(n: Int, rnd: Random) {
        while (ais.size < n) {
            val name = "aibench${ais.size}"
            val p = TestUtils.getMockPlayer(name, rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER)
            val a = Agent(name).also { it.skipTutorial = false }
            p.details.session = a.session
            a.session.setObject(p)
            p.location = Location(3222 + rnd.nextInt(-8, 9), 3218 + rnd.nextInt(-8, 9), 0)
            Agents.online[name] = a
            PlayerMcp.clientless.add(name)
            ais += p
        }
    }

    private class Timed { var agentNs = 0L; var renderNs = 0L; var ticks = 0; var calls = 0 }

    /** One tick: the agent layer and the AIs' own render timed, then the rest of the world's tick. */
    private fun tick(t: Timed) {
        val a0 = platform.live.TickTimes.threadCpuNs()
        Agents.tick()
        val a1 = platform.live.TickTimes.threadCpuNs()
        RenderPass.begin()
        for (p in ais) RenderPass.add(p, platform.rl.Lean.undrawn(p))
        RenderPass.end()
        val a2 = platform.live.TickTimes.threadCpuNs()
        t.agentNs += a1 - a0; t.renderNs += a2 - a1; t.ticks++
        TestUtils.advanceTicks(1, false)
        Thread.sleep(3) // the calls' threads queue their next game work, as they would in a 400 ms tick
    }

    /** A call as PlayerMcp.handle makes it: its game work holds a thread, its parked wait none. */
    private fun call(name: String, tool: String, args: Map<String, Any?>): CompletableFuture<Any?> = CompletableFuture.supplyAsync({
        try { Agents.asPlayer { PlayerMcp.call(name, tool, args) } } catch (e: Exception) { e }
    }, pool).thenCompose { v -> if (v is Parked) v.future.handle { r, e -> e ?: r } else CompletableFuture.completedFuture(v) }

    /** The load test's AI loop for [ticks] ticks: observe, then an action; a call every 2-3 ticks once the last answered. */
    private fun mix(ticks: Int, rnd: Random): Timed {
        val t = Timed()
        val pending = arrayOfNulls<CompletableFuture<Any?>>(ais.size)
        val next = IntArray(ais.size) { rnd.nextInt(0, 3) }
        val observed = BooleanArray(ais.size)
        repeat(ticks) { tick ->
            for (i in ais.indices) {
                pending[i]?.let { if (it.isDone) { pending[i] = null; next[i] = tick + rnd.nextInt(2, 4); t.calls++ } }
                if (pending[i] != null || tick < next[i]) continue
                val p = ais[i]
                val roll = rnd.nextDouble()
                pending[i] = when {
                    !observed[i] -> call(p.name, "observe", emptyMap())
                    roll < 0.75 -> call(p.name, "walk_to", mapOf("x" to 3222 + rnd.nextInt(-8, 9), "y" to 3218 + rnd.nextInt(-8, 9)))
                    else -> call(p.name, "bank", emptyMap())
                }
                observed[i] = !observed[i]
            }
            tick(t)
        }
        while (pending.any { it != null && !it.isDone }) tick(Timed())
        return t
    }

    /** Every AI parked in a wait_event that nothing ends, for [ticks] ticks. */
    private fun parked(ticks: Int): Timed {
        val waits = ais.map { call(it.name, "wait_event", mapOf("kinds" to listOf("pm"), "maxTicks" to 3000)) }
        var guard = 0
        while (Waits.size() + waits.count { it.isDone } < ais.size && guard++ < 200) tick(Timed())
        waits.firstOrNull { it.isDone }?.let { say("a wait_event answered at once: ${it.get()}") }
        val t = Timed()
        repeat(ticks) { tick(t) }
        Waits.clear(); waits.forEach { try { it.get() } catch (_: Exception) {} }
        return t
    }

    private fun ms(ns: Long, t: Timed, n: Int) = ns / 1e6 / t.ticks / n

    @Test fun gameThreadCostOfPlayersAis() {
        val rnd = Random(11)
        val profile = core.rl.LockstepBenchTest.askedFor("AgentLoadBenchTest")
        RenderPass.threads = 1
        var worst = 0.0
        try {
            for (n in listOf(100, 300)) {
                spawn(n, rnd)
                mix(40, rnd) // the JIT warmed, the walks under way
                val t = if (profile) Sampler.sample { mix(200, rnd) }.also { s -> s.lines().forEach { say("$n AIs, mix: $it") } }.let { mix(200, rnd) } else mix(120, rnd) // in the gate: shorter, beside the other classes
                val perAi = ms(t.agentNs, t, n)
                // at a 400 ms tick: how often each AI called, and its cost scaled to one call a second; its render is a tick's
                val callsPerS = t.calls.toDouble() / n / (t.ticks * 0.4)
                val render = ms(t.renderNs, t, n)
                val total = perAi / callsPerS + render
                say("$n AIs, load test's mix: agent layer ${"%.2f".format(t.agentNs / 1e6 / t.ticks)} ms a tick, ${"%.3f".format(perAi)} ms an AI" +
                    " (${"%.2f".format(callsPerS)} calls/s an AI; ${"%.3f".format(perAi / callsPerS)} ms an AI at 1 call/s);" +
                    " the AIs' own render ${"%.3f".format(render)} ms an AI; game thread ${"%.3f".format(total)} ms an AI a tick at 1 call/s")
                worst = maxOf(worst, total)
                val w = if (profile) Sampler.sample { parked(100) }.also { s -> s.lines().forEach { say("$n AIs, parked: $it") } }.let { parked(100) } else parked(50)
                say("$n AIs, each parked in wait_event: agent layer ${"%.2f".format(w.agentNs / 1e6 / w.ticks)} ms a tick, ${"%.4f".format(ms(w.agentNs, w, n))} ms an AI")
            }
        } finally { RenderPass.threads = Runtime.getRuntime().availableProcessors() }
        // The target is 0.1 ms an AI a tick at a call a second; on the test host, before: 0.125 (100 AIs) and 0.232
        // (300); after: 0.040 and 0.036. The bound is loose for a busy host
        assertTrue(worst < 0.15, "game thread ${"%.3f".format(worst)} ms an AI a tick at 1 call/s")
    }

    /** Where the game thread's agent layer spends its time: a stack sample every millisecond inside Agents.tick. */
    private object Sampler {
        class Profile(val total: Int, val inclusive: Map<String, Int>, val self: Map<String, Int>, val lines: Map<String, Int>) {
            private fun top(m: Map<String, Int>, k: Int) = m.entries.sortedByDescending { it.value }.take(k).joinToString(" | ") { "${"%.1f%%".format(100.0 * it.value / maxOf(1, total))} ${it.key}" }
            fun lines() = listOf("samples $total", "inclusive: ${top(inclusive, 50)}", "self: ${top(self, 25)}", "agent lines: ${top(lines, 30)}")
        }

        fun sample(block: () -> Unit): Profile {
            val game = Thread.currentThread()
            val stop = java.util.concurrent.atomic.AtomicBoolean(false)
            var total = 0
            val inclusive = HashMap<String, Int>(); val self = HashMap<String, Int>(); val lines = HashMap<String, Int>()
            val sampler = Thread {
                while (!stop.get()) {
                    val st = game.stackTrace
                    val top = st.indexOfFirst { it.className == "platform.agent.Agents" && it.methodName == "tick" }
                    if (top < 0) { Thread.sleep(1); continue }
                    total++
                    val names = st.take(top + 1).map { "${it.className.substringAfterLast('.')}.${it.methodName}" }
                    for (n in names.toSet()) inclusive.merge(n, 1, Int::plus)
                    self.merge(names[0], 1, Int::plus)
                    // and the agent layer's own line it was under
                    st.firstOrNull { it.className.startsWith("platform.agent") }?.let { lines.merge("${it.className.substringAfterLast('.')}:${it.lineNumber}", 1, Int::plus) }
                    Thread.sleep(1)
                }
            }.also { it.isDaemon = true; it.start() }
            try { block() } finally { stop.set(true); sampler.join() }
            return Profile(total, inclusive, self, lines)
        }
    }
}
