package core

import MockPlayer
import MockSession
import TestUtils
import core.game.bots.GeneralBotCreator
import core.game.bots.Script
import core.game.interaction.MovementPulse
import core.game.interaction.PathPrefetch
import core.game.world.update.RenderPass
import core.game.system.config.ConfigParser
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.ImmerseWorld
import core.game.world.map.Location
import core.game.world.repository.Repository
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * The whole tick but the render (MockPlayer draws nothing) with 1,000, 2,000 and 3,000 people as the public load test
 * had them (deploy/loadtest/loadtest.py: stood in its ten towns, a walk within 8 tiles every 3-8 s, a tenth chatting every
 * 30-60 s) beside about 700 bots, on a world booted with its content and spawns: each part's µs a tick
 * (TickTimes.totals) and where the game thread spends them (a stack sample every millisecond), printed as BENCH lines.
 * Run it alone: `deploy/ship/host-test.sh TickBenchTest`; the lines are appended to `server/target/bench.txt` there.
 */
class TickBenchTest {
    companion object {
        init { if (askedFor()) boot() }
        fun askedFor() = core.rl.LockstepBenchTest.askedFor("TickBenchTest")

        /** A world as a server boots it (BootHeapProbeTest's stages): content, timers, plugins, then the spawns. */
        private fun boot() {
            if (ServerConstants.DATA_PATH != null) return
            ServerConfigParser.parse(TestUtils::class.java.getResource("test.conf"))
            System.getProperty("test.saves")?.let { ServerConstants.PLAYER_SAVE_PATH = it }
            System.getProperty("test.logs")?.let { ServerConstants.LOGS_PATH = it }
            core.cache.Cache.init(ServerConstants.CACHE_PATH)
            ConfigParser().prePlugin()
            ClassScanner.scanClasspath()
            ClassScanner.loadPureInterfaces()
            ClassScanner.loadTimers()
            ClassScanner.loadSideEffectfulPlugins()
            ConfigParser().postPlugin()
            TestUtils.registerQuests()
        }

        /** deploy/loadtest/loadtest.py's TOWNS and their shares. */
        val TOWNS = listOf(3165 to 3487 to 5, 3212 to 3428 to 3, 3222 to 3218 to 3, 2965 to 3380 to 2, 3093 to 3244 to 2, 3093 to 3494 to 1,
            3293 to 3180 to 1, 2662 to 3305 to 1, 2725 to 3485 to 1, 2809 to 3436 to 1).flatMap { (t, share) -> List(share) { Location(t.first, t.second, 0) } }
    }

    private fun say(line: String) { println("BENCH $line"); java.io.File("target/bench.txt").appendText("BENCH $line\n") }

    /** A bot of the bench: walks within 8 tiles of its town every 8-20 ticks, as a crowd bot (WorldBots' Crowd) does. */
    class Stroller(val home: Location, val rnd: Random) : Script() {
        var next = 0
        override fun tick() {
            if (GameWorld.ticks < next) return
            next = GameWorld.ticks + rnd.nextInt(8, 21)
            val to = home.transform(rnd.nextInt(-8, 9), rnd.nextInt(-8, 9), 0)
            bot.pulseManager.run(object : MovementPulse(bot, to) { override fun pulse() = true })
        }
        override fun newInstance(): Script = this
    }

    private class Person(val p: MockPlayer, val home: Location, var walkAt: Int, var chatAt: Int)

    @Test fun bench() {
        Assumptions.assumeTrue(askedFor(), "run alone, by name")
        val rnd = Random(7)
        say("tick bench: ${Runtime.getRuntime().availableProcessors()} cores, ${Repository.npcs.size} NPCs spawned")
        // the bots: upstream's area scripts (ImmerseWorld), 150 adventurers, and strollers in the towns to about 700
        ImmerseWorld.immerseSeersAndCatherby(); ImmerseWorld.immerseLumbridgeDraynor(); ImmerseWorld.immerseVarrock()
        ImmerseWorld.immerseWilderness(); ImmerseWorld.immerseFishingGuild(); ImmerseWorld.immerseFalador()
        repeat(150) { ImmerseWorld.spawn_adventurers() }
        while (Repository.players.count { it != null && it.isArtificial } < 700) {
            val home = TOWNS[rnd.nextInt(TOWNS.size)]
            GeneralBotCreator(Stroller(home, Random(rnd.nextLong())), core.game.bots.AIPlayer(home.transform(rnd.nextInt(-8, 9), rnd.nextInt(-8, 9), 0)))
        }
        val people = ArrayList<Person>()
        for (count in listOf(1_000, 2_000, 3_000)) {
            while (people.size < count) {
                val home = TOWNS[people.size % TOWNS.size]
                val p = TestUtils.getMockPlayer("tb${people.size}", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER)
                p.session.lastPing = Long.MAX_VALUE
                p.location = home.transform(rnd.nextInt(-8, 9), rnd.nextInt(-8, 9), 0)
                people += Person(p, home, GameWorld.ticks + rnd.nextInt(0, 20), if (rnd.nextInt(10) == 0) GameWorld.ticks + rnd.nextInt(75, 150) else Int.MAX_VALUE)
            }
            repeat(100) { tick(rnd, people) } // walks under way, the JIT warmed
            for ((name, mode, threads) in listOf(Triple("before (one thread)", PathPrefetch.Mode.OFF, 1), Triple("after, 4 threads", PathPrefetch.Mode.AUTO, 4),
                    Triple("after, every core", PathPrefetch.Mode.AUTO, Runtime.getRuntime().availableProcessors()))) {
                PathPrefetch.mode = mode; RenderPass.threads = threads
                repeat(20) { tick(rnd, people) }
                platform.live.TickTimes.totals(clear = true); PathPrefetch.counts()
                val ms = ArrayList<Double>()
                val profile = if (mode == PathPrefetch.Mode.OFF) Sampler.sample { repeat(100) { ms += tick(rnd, people) } } else { repeat(100) { ms += tick(rnd, people) }; null }
                @Suppress("UNCHECKED_CAST") val us = platform.live.TickTimes.totals()["us_per_tick"] as Map<String, Double>
                val parts = us.entries.filter { it.key != "tick" }.take(12).joinToString(", ") { "${it.key} ${"%.1f".format(it.value / 1000 / 100)}" } // TickTimes' totals: this run's µs (no tickDone here)
                val (taken, refused, _) = PathPrefetch.counts()
                ms.sort()
                say("$count people, $name: ${Repository.players.count { it != null && it.isArtificial }} bots, ${Repository.renderableNpcs.size} NPCs awake, ${GameWorld.Pulser.currentPulses.size} pulses queued;" +
                    " tick (no render) mean ${"%.1f".format(ms.average())} ms, median ${"%.1f".format(ms[ms.size / 2])}, worst ${"%.1f".format(ms.last())}; paths found ahead ${taken / 100.0}/tick, refused ${refused / 100.0}/tick")
                say("$count people, $name, ms a tick by part: $parts")
                profile?.lines()?.forEach { say("$count people, $it") }
            }
            // what is left on the game thread with the paths found ahead (sampled apart: a sample stops the JVM)
            Sampler.sample { repeat(100) { tick(rnd, people) } }.lines().forEach { say("$count people, after: $it") }
            PathPrefetch.mode = PathPrefetch.Mode.AUTO; RenderPass.threads = Runtime.getRuntime().availableProcessors()
        }
    }

    /** One tick: the people's packets for it (a walk every 3-8 s, a chat line every 30-60 s), then the tick; its ms. */
    private fun tick(rnd: Random, people: List<Person>): Double {
        val now = GameWorld.ticks
        for (x in people) {
            if (now >= x.walkAt) {
                PacketProcessor.enqueue(Packet.WorldspaceWalk(x.p, x.home.x + rnd.nextInt(-8, 9), x.home.y + rnd.nextInt(-8, 9), false))
                x.walkAt = now + rnd.nextInt(8, 21)
            } else if (now >= x.chatAt) {
                PacketProcessor.enqueue(Packet.ChatMessage(x.p, 0, "selling lobbies ${rnd.nextInt(1000)}"))
                x.chatAt = now + rnd.nextInt(75, 150)
            }
        }
        val start = System.nanoTime()
        GameWorld.majorUpdateWorker.handleTickActions()
        for (x in people) (x.p.session as MockSession).clear()
        return (System.nanoTime() - start) / 1e6
    }

    /** Where the game thread is, a sample a millisecond: by phase, by pulse class, and the costliest methods. */
    object Sampler {
        private val PHASES = listOf("PacketProcessor.processQueue" to "packets", "PulseRunner.updateAll" to "pulses", "UpdateSequence.tickNpcs" to "npcs",
            "UpdateSequence.start" to "player_tick", "RenderPass" to "render", "UpdateSequence.end" to "sequence_end", "PacketWriteQueue.flush" to "packet_flush",
            "Managers.tick" to "managers", "DisconnectionQueue" to "disconnects")

        private val SKIP = listOf("Node", "Hierarchical", "SameThread", "Engine", "TestMethod", "Invocation", "JUnit", "Forked", "Lazy", "Default", "Throwable",
            "ExecutableInvoker", "TimeoutExtension", "NativeMethod", "Delegating", "Method", "ArrayList.forEach", "TickBenchTest", "MajorUpdateWorker", "Thread.run")

        class Profile(val total: Int, val phases: Map<String, Int>, val pulses: Map<String, Int>, val inclusive: Map<String, Int>, val self: Map<String, Int>) {
            private fun pct(n: Int) = "%.1f%%".format(100.0 * n / maxOf(1, total))
            private fun top(m: Map<String, Int>, k: Int) = m.entries.sortedByDescending { it.value }.take(k).joinToString(" | ") { "${pct(it.value)} ${it.key}" }
            fun lines() = listOf(
                "samples $total; by phase: ${top(phases, 20)}",
                "pulses by class: ${top(pulses, 25)}",
                "inclusive: ${top(inclusive.filterKeys { k -> SKIP.none { k.startsWith(it) } }, 45)}",
                "self: ${top(self, 25)}",
            )
        }

        fun sample(block: () -> Unit): Profile {
            val game = Thread.currentThread()
            val stop = java.util.concurrent.atomic.AtomicBoolean(false)
            var total = 0
            val phases = HashMap<String, Int>(); val pulses = HashMap<String, Int>(); val inclusive = HashMap<String, Int>(); val self = HashMap<String, Int>()
            val sampler = Thread {
                while (!stop.get()) {
                    val st = game.stackTrace
                    if (st.none { it.methodName == "handleTickActions" }) { Thread.sleep(1); continue }
                    total++
                    val names = st.map { "${it.className.substringAfterLast('.')}.${it.methodName}" }
                    val phase = PHASES.firstOrNull { (m, _) -> names.any { it.contains(m) } }?.second ?: "other: ${names.getOrNull(names.indexOfFirst { it.endsWith("handleTickActions") } - 1) ?: "?"}"
                    phases.merge(phase, 1, Int::plus)
                    // the pulse: the first update or pulse frame above the runner's loop
                    val runner = names.indexOfFirst { it.endsWith("PulseRunner.updateAll") }
                    if (runner > 0) (runner - 1 downTo 0).firstOrNull { st[it].methodName == "update" || st[it].methodName == "pulse" || st[it].methodName == "prefetch" }
                        ?.let { pulses.merge(names[it], 1, Int::plus) }
                    for (n in names.toSet()) inclusive.merge(n, 1, Int::plus)
                    self.merge(names[0], 1, Int::plus)
                    Thread.sleep(1)
                }
            }.also { it.isDaemon = true; it.start() }
            try { block() } finally { stop.set(true); sampler.join() }
            return Profile(total, phases, pulses, inclusive, self)
        }
    }
}
