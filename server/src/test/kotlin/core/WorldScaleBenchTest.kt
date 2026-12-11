package core

import MockPlayer
import MockSession
import TestUtils
import core.game.bots.AIPlayer
import core.game.bots.GeneralBotCreator
import core.game.bots.Script
import core.game.interaction.MovementPulse
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ConfigParser
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.ImmerseWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.repository.Repository
import core.net.packet.IoBuffer
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import core.plugin.ClassScanner
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import platform.agent.Agent
import platform.agent.Agents
import platform.agent.Parked
import platform.agent.PlayerMcp
import platform.live.TickTimes
import java.lang.management.ManagementFactory
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import kotlin.random.Random

/**
 * One world's whole tick (MajorUpdateWorker.tick: every part, the render with it) with N characters online, N from
 * `-Dbench.n` (default 2,000, 5,000 and 10,000), on a world booted with its content and spawns. The N are a public world's
 * mix, stood at deploy/loadtest/loadtest.py's places:
 *  - 60% people, each with a connection as a world has it up to the socket (Counting): of every 18, 6 skilling (a click on a tree
 *    or rock near them every 6-16 s, else a walk), 3 at the hubs (the Grand Exchange busiest; a walk every 3-8 s, a
 *    third of them opening a bank booth, a tenth chatting), 5 bossing (each in a room of its own, a copy of the King
 *    Black Dragon's lair with its dragon, as an instanced boss room is, and a new one every two minutes or so), 3 in the
 *    minigames' lobbies (walking and chatting; no game is played) and 1 idle;
 *  - 15% RL party members: bots that fight beside the first of the bossing people in their rooms (the seat server's
 *    inference is another process and is not here: they swing as a bot does);
 *  - 15% the world's bots: upstream's area scripts, adventurers, and strollers in the towns;
 *  - 10% players' AIs: characters with no client, each calling observe, then walk_to or bank, every 2-5 s through
 *    PlayerMcp as deploy/loadtest/loadtest.py's `mcp` does.
 * For each N, after 150 ticks of warm-up, 200 ticks back to back: the tick's mean, p95 and worst ms; the tick thread's
 * CPU; every part's mean and worst (TickTimes); bytes allocated a tick (all threads) and the collections' pauses; the
 * heap after a collection; bytes written a person a second at Express's 400 ms tick; then where the tick thread spends
 * its time (a stack sample a millisecond over 100 more ticks). BENCH lines, appended to `server/target/bench.txt`.
 * Out of the gate, alone on its host (10,000 characters fill most of a 10 GB heap):
 * `MVN_ARGS="-Dbench=1 -Dbench.heap=10g" deploy/ship/host-test.sh WorldScaleBenchTest`.
 */
@EnabledIfSystemProperty(named = "bench", matches = ".+")
class WorldScaleBenchTest {
    companion object {
        init { if (System.getProperty("bench") != null) boot() }

        /** A world as a server boots it: content, timers, plugins, then the spawns. */
        private fun boot() {
            if (ServerConstants.DATA_PATH != null) return
            ServerConfigParser.parse(TestUtils::class.java.getResource("test.conf"))
            System.getProperty("test.saves")?.let { ServerConstants.PLAYER_SAVE_PATH = it }
            System.getProperty("test.logs")?.let { ServerConstants.LOGS_PATH = it }
            core.cache.Cache.init(ServerConstants.CACHE_PATH)
            core.game.world.map.RegionChunk.dirtyListener = core.game.world.update.ChunkUpdateTracker
            ConfigParser().prePlugin()
            ClassScanner.scanClasspath()
            ClassScanner.loadPureInterfaces()
            ClassScanner.loadTimers()
            ClassScanner.loadSideEffectfulPlugins()
            ConfigParser().postPlugin()
            TestUtils.registerQuests()
            ServerConstants.RANDOM_EVENTS = false // a random event takes a person out of what the bench has them do
            core.game.node.entity.player.info.PlayerMonitor.init() // as GameWorld.prompt does at a world's start
            core.game.node.entity.player.info.login.PlayerSaver.dry = true // the autosaves' texts are built each tick; thousands of files a second are not written
        }

        /** deploy/loadtest/loadtest.py's PLACES: a tile and its share. */
        private fun places(vararg p: Pair<Pair<Int, Int>, Int>) = p.flatMap { (t, share) -> List(share) { Location(t.first, t.second, 0) } }
        val TOWNS = places(3165 to 3487 to 5, 3212 to 3428 to 3, 3222 to 3218 to 3, 2965 to 3380 to 2, 3093 to 3244 to 2, 3093 to 3494 to 1,
            3293 to 3180 to 1, 2662 to 3305 to 1, 2725 to 3485 to 1, 2809 to 3436 to 1)
        val SKILLING = places(3087 to 3235 to 2, 3228 to 3148 to 1, 3286 to 3365 to 2, 3180 to 3370 to 1, 2837 to 3433 to 2, 2727 to 3499 to 2,
            2600 to 3410 to 2, 3104 to 3433 to 1, 3300 to 3300 to 1, 3087 to 3480 to 1, 2605 to 3093 to 1, 2977 to 3240 to 1,
            2925 to 3176 to 1, 2474 to 3437 to 2, 2552 to 3557 to 1, 3480 to 3490 to 1, 3302 to 3488 to 1, 2330 to 3690 to 1,
            2899 to 3544 to 1, 2895 to 3445 to 1, 3109 to 3162 to 1, 2660 to 3660 to 1, 2810 to 3191 to 1, 2611 to 3393 to 1)
        val HUBS = places(3165 to 3487 to 6, 3185 to 3436 to 2, 3253 to 3420 to 1, 3013 to 3356 to 1, 3094 to 3492 to 2, 2725 to 3491 to 1,
            2809 to 3440 to 1, 3093 to 3244 to 1, 3270 to 3167 to 1, 3222 to 3218 to 1)
        val MINIGAMES = places(3383 to 3268 to 4, 2442 to 3090 to 3, 2655 to 2660 to 2, 1890 to 3170 to 2, 2535 to 3570 to 1)

        private val NET = Executors.newFixedThreadPool(1) { r -> Thread(r, "bench-net").also { it.isDaemon = true } }
        private val GAME = core.net.producer.GameEventProducer()

        private const val LAIR = 9033 // the King Black Dragon's lair: one region, its dragon at 33,26 from the corner
        private const val DRAGON = 50
        private val TOOLS = intArrayOf(1359, 1275) // a rune axe and a rune pickaxe
        private val SKILL_OPTIONS = setOf("Chop down", "Chop-down", "Mine")
    }

    private fun say(line: String) { println("BENCH $line"); java.io.File("target/bench.txt").appendText("BENCH $line\n") }

    /** A person's connection as a world has it up to the socket: what is written to it is handed to the network pool (one
     *  thread, as NioReactor.configure makes it) and encoded there (GameWriteEvent); what would go to the socket is counted. */
    class Counting(private val from: String? = null) : core.net.IoSession(null, NET, from) {
        @Volatile var bytes = 0L
        init { producer = GAME; isaacPair = core.cache.crypto.ISAACPair(core.cache.crypto.ISAACCipher(intArrayOf(0)), core.cache.crypto.ISAACCipher(intArrayOf(0))) }
        override fun write(context: Any, instant: Boolean) { if (context is IoBuffer || context is java.nio.ByteBuffer) super.write(context, instant) } // a login's answer is the login producer's
        override fun queue(buffer: java.nio.ByteBuffer) { bytes += buffer.remaining() }
        override fun holdsTickWrites() = true // the tick's packets held and handed over at its end, as a socket's are
        override fun write() {} // no socket to write them to
        override fun getRemoteAddress(): String = from ?: "127.0.0.1"
    }

    private enum class Kind { SKILLING, HUB, BOSSING, MINIGAME, IDLE }
    private class Person(val p: MockPlayer, val kind: Kind, val home: Location) {
        var actAt = 0; var chatAt = Int.MAX_VALUE
        var targets: List<Location> = emptyList() // a skiller's trees and rocks, a hub's bank booths
        var room: Room? = null
        var member: Member? = null
    }

    /** A boss room of one's own: a copy of the lair, its dragon, and where its fighters stand. */
    private class Room(val base: Location) {
        val dragon: NPC = NPC.create(DRAGON, base.transform(33, 26, 0)).also { it.isRespawn = true; it.init() }
        fun spot(rnd: Random): Location = base.transform(30 + rnd.nextInt(0, 7), 20 + rnd.nextInt(0, 4), 0)
        fun fightable() = dragon.isActive && !dragon.isRespawning && dragon.skills.lifepoints > 0
    }

    /** A town's bot: walks within 8 tiles of its town every 8-20 ticks, as a crowd bot (WorldBots' Crowd) does. */
    class Stroller(val home: Location, val rnd: Random) : Script() {
        var next = 0
        override fun tick() {
            if (GameWorld.ticks < next) return
            next = GameWorld.ticks + rnd.nextInt(8, 21)
            bot.pulseManager.run(object : MovementPulse(bot, home.transform(rnd.nextInt(-8, 9), rnd.nextInt(-8, 9), 0)) { override fun pulse() = true })
        }
        override fun newInstance(): Script = this
    }

    /** An RL party member's stand-in: fights the room's dragon whenever it can, eats as its person does. */
    private class Member(var room: Room, val rnd: Random) : Script() {
        override fun tick() {
            if (GameWorld.ticks % 8 == 0) bot.skills.heal(99)
            if (bot.location.regionId != room.base.regionId) { bot.properties.teleportLocation = room.spot(rnd); return }
            if (!bot.properties.combatPulse.isAttacking && room.fightable()) bot.attack(room.dragon)
        }
        override fun newInstance(): Script = this
    }

    private val rnd = Random(11)
    private val people = ArrayList<Person>()
    private var members = 0
    private var immersed = false
    private val ais = ArrayList<MockPlayer>()
    private val http = Executors.newFixedThreadPool(64) { r -> Thread(r, "bench-http").also { it.isDaemon = true } }
    private var aiPending = arrayOfNulls<CompletableFuture<Any?>>(0)
    private var aiNext = IntArray(0)
    private var aiObserved = BooleanArray(0)
    private var aiCalls = 0

    /** A tile within [r] of [home] a person can stand on. */
    private fun near(home: Location, r: Int): Location {
        repeat(20) { home.transform(rnd.nextInt(-r, r + 1), rnd.nextInt(-r, r + 1), 0).let { if (!RegionManager.isClipped(it)) return it } }
        return home
    }

    private fun person(kind: Kind): Person {
        val home = when (kind) { Kind.SKILLING -> SKILLING; Kind.HUB -> HUBS; Kind.MINIGAME -> MINIGAMES; else -> TOWNS }.let { it[people.size % it.size] }
        val p = TestUtils.getMockPlayer("ws${people.size}", rights = Rights.REGULAR_PLAYER)
        for (s in 0 until 24) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        p.skills.lifepoints = 99
        for (i in 0 until 300) p.bank.add(Item(1000 + i * 2, 1 + rnd.nextInt(5000))) // a bank to save, as a late-game character has
        p.details.saveParsed = true // and it is autosaved, as a person who logged in is
        core.net.packet.PacketWriteQueue.flush(); (p.session as MockSession).clear() // what setting it up sent goes to no connection
        p.details.session = Counting().also { it.setObject(p); it.lastPing = Long.MAX_VALUE } // its connection once it is set up: the setting up is not a tick's traffic
        val x = Person(p, kind, home)
        when (kind) {
            Kind.BOSSING -> { x.room = Room(DynamicRegion.create(LAIR).baseLocation); p.location = x.room!!.spot(rnd) }
            else -> p.location = near(home, 8)
        }
        if (kind == Kind.SKILLING) {
            TOOLS.forEach { p.inventory.add(Item(it)) }
            x.targets = around(home, 12) { o -> o.interaction.options.any { it != null && it.name in SKILL_OPTIONS } }
        }
        if (kind == Kind.HUB && people.size % 3 == 0) x.targets = around(home, 12) { o -> (o.name ?: "").contains("Bank booth", true) }
        if (kind != Kind.IDLE && kind != Kind.BOSSING && kind != Kind.SKILLING && rnd.nextInt(10) == 0) x.chatAt = GameWorld.ticks + rnd.nextInt(75, 150)
        x.actAt = GameWorld.ticks + rnd.nextInt(0, 20)
        p.renders = true
        return x
    }

    private fun around(home: Location, r: Int, want: (core.game.node.scenery.Scenery) -> Boolean): List<Location> {
        val out = ArrayList<Location>()
        for (x in home.x - r..home.x + r) for (y in home.y - r..home.y + r) RegionManager.getObject(x, y, home.z)?.let { if (want(it)) out += it.location }
        return out
    }

    /** The world grown to [n] characters in the mix. */
    private fun grow(n: Int) {
        val ai = n / 10; val bots = n * 15 / 100; val rl = n * 15 / 100; val persons = n - ai - bots - rl
        val shares = listOf(Kind.SKILLING to 6, Kind.HUB to 3, Kind.BOSSING to 5, Kind.MINIGAME to 3, Kind.IDLE to 1).flatMap { (k, s) -> List(s) { k } }
        while (people.size < persons) people += person(shares[people.size % shares.size])
        val bossing = people.filter { it.kind == Kind.BOSSING }
        while (members < rl && members < bossing.size) {
            val x = bossing[members++]
            val bot = AIPlayer(x.room!!.spot(rnd))
            for (s in 0 until 7) { bot.skills.setStaticLevel(s, 99); bot.skills.setLevel(s, 99) }
            bot.skills.lifepoints = 99
            x.member = Member(x.room!!, Random(rnd.nextLong())).also { GeneralBotCreator(it, bot) }
        }
        if (!immersed) {
            immersed = true
            ImmerseWorld.immerseSeersAndCatherby(); ImmerseWorld.immerseLumbridgeDraynor(); ImmerseWorld.immerseVarrock()
            ImmerseWorld.immerseWilderness(); ImmerseWorld.immerseFishingGuild(); ImmerseWorld.immerseFalador()
            repeat(minOf(150, bots / 4)) { ImmerseWorld.spawn_adventurers() }
        }
        while (Repository.players.count { it != null && it.isArtificial } - members < bots) {
            val home = TOWNS[rnd.nextInt(TOWNS.size)]
            GeneralBotCreator(Stroller(home, Random(rnd.nextLong())), AIPlayer(near(home, 8)))
        }
        while (ais.size < ai) {
            val name = "wsai${ais.size}"
            val p = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER)
            val a = Agent(name).also { it.skipTutorial = false }
            p.details.session = a.session
            a.session.setObject(p)
            p.location = near(TOWNS[ais.size % TOWNS.size], 8)
            p.renders = true
            Agents.online[name] = a
            PlayerMcp.clientless.add(name)
            ais += p
        }
        aiPending = aiPending.copyOf(ais.size); aiObserved = aiObserved.copyOf(ais.size)
        aiNext = IntArray(ais.size) { i -> aiNext.getOrElse(i) { GameWorld.ticks + rnd.nextInt(0, 13) } }
    }

    /** A call as PlayerMcp.handle makes it: its game work holds a thread, its parked wait none. */
    private fun call(name: String, tool: String, args: Map<String, Any?>): CompletableFuture<Any?> = CompletableFuture.supplyAsync({
        try { Agents.asPlayer { PlayerMcp.call(name, tool, args) } } catch (e: Exception) { e }
    }, http).thenCompose { v -> if (v is Parked) v.future.handle { r, e -> e ?: r } else CompletableFuture.completedFuture(v) }

    /** What the clients and the AIs send for the coming tick. */
    private fun inputs() {
        val now = GameWorld.ticks
        for (x in people) {
            val p = x.p
            if (now >= x.chatAt) { PacketProcessor.enqueue(Packet.ChatMessage(p, 0, "selling lobbies ${rnd.nextInt(1000)}")); x.chatAt = now + rnd.nextInt(75, 150) }
            if (now < x.actAt) continue
            when (x.kind) {
                Kind.IDLE -> x.actAt = Int.MAX_VALUE
                Kind.BOSSING -> {
                    var room = x.room!!
                    x.actAt = now + rnd.nextInt(4, 9)
                    p.skills.heal(99) // eats
                    if (rnd.nextInt(50) == 0) { // the next kill is in a new room, every two minutes or so
                        room.dragon.clear()
                        room = Room(DynamicRegion.create(LAIR).baseLocation)
                        x.room = room; x.member?.room = room
                    }
                    if (p.location.regionId != room.base.regionId) { p.properties.teleportLocation = room.spot(rnd); continue } // a new room, or died: in
                    if (p.properties.combatPulse.isAttacking || !room.fightable()) continue
                    val i = room.dragon.interaction.options.indexOfFirst { it != null && it.name == "Attack" }
                    if (i >= 0) PacketProcessor.enqueue(Packet.NpcAction(p, i, room.dragon.index))
                }
                Kind.SKILLING -> {
                    x.actAt = now + rnd.nextInt(15, 41)
                    if (p.inventory.freeSlots() == 0) { p.inventory.clear(); TOOLS.forEach { p.inventory.add(Item(it)) } } // drops the lot
                    val o = if (x.targets.isEmpty()) null else x.targets[rnd.nextInt(x.targets.size)].let { RegionManager.getObject(it.x, it.y, it.z) }
                    val i = o?.interaction?.options?.indexOfFirst { it != null && it.name in SKILL_OPTIONS } ?: -1
                    if (o != null && i >= 0) PacketProcessor.enqueue(Packet.SceneryAction(p, i, o.id, o.location.x, o.location.y)) else walk(x)
                }
                else -> {
                    x.actAt = now + rnd.nextInt(8, 21)
                    val o = if (x.targets.isEmpty() || rnd.nextInt(3) != 0) null else x.targets[rnd.nextInt(x.targets.size)].let { RegionManager.getObject(it.x, it.y, it.z) }
                    val i = o?.interaction?.options?.indexOfFirst { it != null && it.name == "Use-quickly" } ?: -1
                    if (o != null && i >= 0) PacketProcessor.enqueue(Packet.SceneryAction(p, i, o.id, o.location.x, o.location.y)) else walk(x)
                }
            }
        }
        for (i in ais.indices) {
            aiPending[i]?.let { if (it.isDone) { aiPending[i] = null; aiNext[i] = now + rnd.nextInt(5, 13); aiCalls++ } }
            if (aiPending[i] != null || now < aiNext[i]) continue
            val p = ais[i]
            val home = TOWNS[i % TOWNS.size]
            aiPending[i] = when {
                !aiObserved[i] -> call(p.name, "observe", emptyMap())
                rnd.nextInt(4) != 0 -> call(p.name, "walk_to", mapOf("x" to home.x + rnd.nextInt(-8, 9), "y" to home.y + rnd.nextInt(-8, 9)))
                else -> call(p.name, "bank", emptyMap())
            }
            aiObserved[i] = !aiObserved[i]
        }
    }

    private fun walk(x: Person) = PacketProcessor.enqueue(Packet.WorldspaceWalk(x.p, x.home.x + rnd.nextInt(-8, 9), x.home.y + rnd.nextInt(-8, 9), false))

    private class Sample(val ms: Double, val cpuMs: Double, val parts: Map<String, Double>)

    /** One tick with its inputs: its wall ms, the tick thread's CPU ms, and each part's µs. */
    private fun tick(): Sample {
        inputs()
        Thread.sleep(2) // the AIs' calls queue their game work, as they would between ticks
        TickTimes.totals(clear = true)
        val cpu = TickTimes.threadCpuNs(); val start = System.nanoTime()
        GameWorld.majorUpdateWorker.tick()
        val ms = (System.nanoTime() - start) / 1e6; val cpuMs = (TickTimes.threadCpuNs() - cpu) / 1e6
        @Suppress("UNCHECKED_CAST") return Sample(ms, cpuMs, TickTimes.totals()["us_per_tick"] as Map<String, Double>)
    }

    private val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean

    /** Every live thread's CPU ns and bytes allocated so far, by what the thread is for. */
    private fun byThread(): Map<String, Pair<Long, Long>> {
        val me = Thread.currentThread().id
        val out = HashMap<String, Pair<Long, Long>>()
        val ids = threads.allThreadIds
        val alloc = threads.getThreadAllocatedBytes(ids)
        for ((i, id) in ids.withIndex()) {
            val name = threads.getThreadInfo(id)?.threadName ?: continue
            val group = when { id == me -> "tick"; name.startsWith("render") -> "render"; name.startsWith("bench-net") -> "network"; name.startsWith("bench-http") -> "AIs' calls"; else -> "other" }
            out.merge(group, threads.getThreadCpuTime(id).coerceAtLeast(0L) to alloc[i].coerceAtLeast(0L)) { a, b -> a.first + b.first to a.second + b.second }
        }
        return out
    }

    /** The live heap by class, the largest first (jcmd's histogram of this JVM, which collects first; this JDK's own
     *  MBean server fails under cgroup v2). */
    private fun heapByClass(top: Int = 14): String = try {
        val jcmd = java.io.File(System.getProperty("java.home"), "bin/jcmd").path
        val text = ProcessBuilder(jcmd, ProcessHandle.current().pid().toString(), "GC.class_histogram").redirectErrorStream(true).start().inputStream.bufferedReader().readText()
        val rows = text.lines().mapNotNull { Regex("^\\s*\\d+:\\s+(\\d+)\\s+(\\d+)\\s+(\\S+)").find(it)?.destructured }
        "${rows.sumOf { it.component2().toLong() } shr 20} MB live; " + rows.take(top).joinToString(", ") { (n, bytes, name) -> "${name.substringAfterLast('.')} ${bytes.toLong() shr 20} MB ($n)" }
    } catch (e: Exception) { "no histogram: $e" }

    /** The process's CPU so far in ms, the collector's and compiler's threads with it (/proc: this JDK's own bean fails under cgroup v2). */
    private fun processCpuMs(): Double = try {
        java.io.File("/proc/self/stat").readText().substringAfterLast(')').trim().split(' ').let { (it[11].toLong() + it[12].toLong()) * 10.0 }
    } catch (e: Exception) { 0.0 }

    /** Flight Recorder over [block]: where the bytes are allocated (its allocation samples, one a new TLAB, summed by the
     *  class allocated and by the nearest frames of the server's own code), and where the tick thread's CPU goes (its
     *  execution samples, which no safepoint skews as the stack sampler's are: by the method running, by the server's
     *  methods on the stack, and by the server's own line nearest the top with its two callers), the largest first. */
    private fun recorded(block: () -> Unit): List<String> {
        val file = java.nio.file.Files.createTempFile("world-scale", ".jfr")
        val r = jdk.jfr.Recording()
        r.enable("jdk.ObjectAllocationInNewTLAB").withStackTrace()
        r.enable("jdk.ObjectAllocationOutsideTLAB").withStackTrace()
        r.enable("jdk.ExecutionSample").withPeriod(java.time.Duration.ofMillis(10))
        r.start()
        try { block() } finally { r.stop(); r.dump(file); r.close() }
        val me = Thread.currentThread().name
        val sites = HashMap<String, Long>(); val classes = HashMap<String, Long>(); var total = 0L
        val self = HashMap<String, Long>(); val inclusive = HashMap<String, Long>(); val nearest = HashMap<String, Long>(); var samples = 0L
        fun ours(type: String) = type.startsWith("core.") || type.startsWith("content.") || type.startsWith("platform.")
        jdk.jfr.consumer.RecordingFile(file).use { f ->
            while (f.hasMoreEvents()) {
                val e = f.readEvent()
                if (e.eventType.name == "jdk.ExecutionSample") {
                    if (e.getThread("sampledThread")?.javaName != me) continue
                    val frames = e.stackTrace?.frames ?: continue
                    if (frames.none { it.method.name == "handleTickActions" }) continue
                    samples++
                    frames.firstOrNull()?.let { self.merge("${it.method.type.name.substringAfterLast('.')}.${it.method.name}", 1L, Long::plus) }
                    nearest.merge(frames.filter { ours(it.method.type.name) }.take(3).joinToString(" < ") { "${it.method.type.name.substringAfterLast('.')}.${it.method.name}:${it.lineNumber}" }.ifEmpty { "?" }, 1L, Long::plus)
                    frames.filter { ours(it.method.type.name) }.map { "${it.method.type.name.substringAfterLast('.')}.${it.method.name}" }.toSet().forEach { inclusive.merge(it, 1L, Long::plus) }
                    continue
                }
                val size = if (e.eventType.name.endsWith("InNewTLAB")) e.getLong("tlabSize") else e.getLong("allocationSize")
                total += size
                classes.merge(e.getClass("objectClass").name.substringAfterLast('.'), size, Long::plus)
                val own = e.stackTrace?.frames?.filter { ours(it.method.type.name) }?.take(2).orEmpty()
                sites.merge(own.joinToString(" < ") { "${it.method.type.name.substringAfterLast('.')}.${it.method.name}:${it.lineNumber}" }.ifEmpty { "?" }, size, Long::plus)
            }
        }
        java.nio.file.Files.deleteIfExists(file)
        fun top(m: Map<String, Long>, of: Long, k: Int) = m.entries.sortedByDescending { it.value }.take(k).joinToString(" | ") { "${"%.1f%%".format(100.0 * it.value / maxOf(1L, of))} ${it.key}" }
        return listOf("allocated by class: ${top(classes, total, 20)}", "allocated by site: ${top(sites, total, 40)}",
            "tick thread, $samples samples, running: ${top(self, samples, 40)}", "tick thread, on the stack: ${top(inclusive, samples, 70)}",
            "tick thread, running in or under the server's line: ${top(nearest, samples, 50)}")
    }

    /** The collections since it was made: each one's pause (a concurrent cycle's own pauses are G1's to log). */
    private class Pauses : javax.management.NotificationListener {
        val ms = java.util.Collections.synchronizedList(ArrayList<Pair<String, Long>>())
        @Volatile var heapAfter = 0L
        init { ManagementFactory.getGarbageCollectorMXBeans().forEach { (it as javax.management.NotificationEmitter).addNotificationListener(this, null, null) } }
        override fun handleNotification(n: javax.management.Notification, handback: Any?) {
            if (n.type != com.sun.management.GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION) return
            val info = com.sun.management.GarbageCollectionNotificationInfo.from(n.userData as javax.management.openmbean.CompositeData)
            ms += info.gcName to info.gcInfo.duration
            heapAfter = info.gcInfo.memoryUsageAfterGc.values.sumOf { it.used }
        }
    }

    @Test fun wholeTick() {
        val sizes = (System.getProperty("bench.n") ?: "2000,5000,10000").split(",").map { it.trim().toInt() }
        val measured = (System.getProperty("bench.ticks") ?: "200").toInt()
        val pauses = Pauses()
        say("world scale: ${Runtime.getRuntime().availableProcessors()} cores, heap max ${Runtime.getRuntime().maxMemory() shr 20} MB," +
            " ${ManagementFactory.getGarbageCollectorMXBeans().joinToString("+") { it.name }}, ${Repository.npcs.size} NPCs spawned")
        for (n in sizes) {
            val t0 = System.nanoTime()
            grow(n)
            say("$n characters: ${people.size} people (${Kind.values().joinToString { k -> "${people.count { it.kind == k }} ${k.name.lowercase()}" }}), $members RL members," +
                " ${Repository.players.count { it != null && it.isArtificial } - members} bots, ${ais.size} AIs; made in ${(System.nanoTime() - t0) / 1_000_000_000} s")
            say("$n characters, heap once made: ${heapByClass(8)}")
            repeat(150) { tick() } // views fill, walks and fights under way, the JIT warmed
            say("$n characters, heap: ${heapByClass()}")
            pauses.ms.clear(); aiCalls = 0; core.game.interaction.PathPrefetch.counts(); core.game.interaction.PathPrefetch.takenToEntities = 0
            NET.submit { }.get() // what the ticks so far queued is encoded
            people.forEach { (it.p.session as Counting).bytes = 0 }
            val before = byThread()
            val cpu0 = processCpuMs(); val wall0 = System.nanoTime()
            val stacks = java.util.concurrent.ConcurrentLinkedQueue<Pair<Long, Array<StackTraceElement>>>()
            val watching = java.util.concurrent.atomic.AtomicBoolean(true)
            val me = Thread.currentThread()
            val watcher = Thread { while (watching.get()) { stacks += System.nanoTime() to me.stackTrace; Thread.sleep(10) } }.also { it.isDaemon = true; it.start() }
            val spans = ArrayList<Pair<Long, Long>>()
            val s = (0 until measured).map { val t = System.nanoTime(); tick().also { spans += t to System.nanoTime() } }
            watching.set(false); watcher.join()
            NET.submit { }.get()
            val (pathsTaken, pathsRefused, _) = core.game.interaction.PathPrefetch.counts()
            val wallMs = (System.nanoTime() - wall0) / 1e6 / measured; val cpuMs = (processCpuMs() - cpu0) / measured
            val used = byThread().mapValues { (k, v) -> (v.first - (before[k]?.first ?: 0L)) / 1e6 / measured to (v.second - (before[k]?.second ?: 0L)) / 1e6 / measured }
            val alloc = used.values.sumOf { it.second } * 1e6
            val gcs = pauses.ms.toList()
            val ms = s.map { it.ms }.sorted()
            val bytes = people.sumOf { (it.p.session as Counting).bytes }.toDouble() / people.size / measured
            say("$n characters: tick mean ${f(ms.average())} ms, p95 ${f(ms[ms.size * 95 / 100])}, worst ${f(ms.last())}; tick thread CPU mean ${f(s.map { it.cpuMs }.average())} ms;" +
                " ${Repository.renderableNpcs.size} NPCs awake, ${GameWorld.Pulser.currentPulses.size} pulses queued, ${f(aiCalls.toDouble() / measured)} AI calls a tick")
            val names = s.flatMap { it.parts.keys }.toSet() - "tick"
            val parts = names.map { k -> Triple(k, s.sumOf { it.parts[k] ?: 0.0 } / s.size / 1000, s.maxOf { it.parts[k] ?: 0.0 } / 1000) }.sortedByDescending { it.second }
            say("$n characters, parts mean/worst ms: " + parts.take(18).joinToString(", ") { "${it.first} ${f(it.second)}/${f(it.third)}" })
            // the worst tick: its own parts, and where the tick thread was seen in it (a stack every 10 ms)
            val worst = s.indices.maxByOrNull { s[it].ms }!!
            val seen = stacks.filter { it.first in spans[worst].first..spans[worst].second }.map { it.second }
            val frames = seen.flatMap { st -> st.filter { e -> e.className.startsWith("core.") || e.className.startsWith("content.") || e.className.startsWith("platform.") }
                .filter { !it.className.contains("WorldScaleBenchTest") }.map { "${it.className.substringAfterLast('.')}.${it.methodName}" }.toSet() }.groupingBy { it }.eachCount()
            say("$n characters, the worst tick (${f(s[worst].ms)} ms): " + s[worst].parts.entries.filter { it.key != "tick" }.sortedByDescending { it.value }.take(6).joinToString(", ") { "${it.key} ${f(it.value / 1000)}" } +
                "; seen in (${seen.size} stacks): " + frames.entries.sortedByDescending { it.value }.take(24).joinToString(" | ") { "${it.value} ${it.key}" })
            say("$n characters: paths found ahead and taken ${f(pathsTaken.toDouble() / measured)} a tick (${f(core.game.interaction.PathPrefetch.takenToEntities.toDouble() / measured)} up to an entity), refused ${f(pathsRefused.toDouble() / measured)}")
            say("$n characters: allocated ${f(alloc / 1e6)} MB a tick (${f(alloc / 1e6 * 2.5)} MB/s at 400 ms); ${gcs.size} collections in $measured ticks," +
                " pauses total ${gcs.sumOf { it.second }} ms, worst ${gcs.maxOfOrNull { it.second } ?: 0} ms (${gcs.groupingBy { it.first }.eachCount()}); heap after a collection ${pauses.heapAfter shr 20} MB;" +
                " written ${f(bytes)} B a person a tick (${f(bytes * 2.5)} B/s at 400 ms)")
            say("$n characters, by thread, CPU ms / MB allocated a tick: " + used.entries.sortedByDescending { it.value.first }.joinToString(", ") { "${it.key} ${f(it.value.first)}/${f(it.value.second)}" } +
                "; the process ${f(cpuMs)} ms CPU a tick of ${f(wallMs)} ms (its collector and compiler with it)")
            TickBenchTest.Sampler.sample { repeat(100) { tick() } }.lines().forEach { say("$n characters, $it") }
            recorded { repeat(60) { tick() } }.forEach { say("$n characters, $it") }
            say("$n characters, what they are doing: ${Repository.players.count { it != null && it.walkingQueue.isMoving }} walking;" +
                " of ${people.count { it.kind == Kind.SKILLING }} skilling, ${people.count { it.kind == Kind.SKILLING && it.p.pulseManager.hasPulseRunning() }} at a tree or rock (${people.count { it.kind == Kind.SKILLING && it.targets.isNotEmpty() }} have one near);" +
                " of ${people.count { it.room != null }} bossing, ${people.count { it.room != null && it.p.properties.combatPulse.isAttacking }} attacking," +
                " ${people.count { x -> x.room?.let { val d = it.dragon.location; x.p.location.x - d.x in -1..5 && x.p.location.y - d.y in -1..5 } == true }} beside their dragon," +
                " ${people.count { it.room?.fightable() == false }} dragons dead; ${people.count { it.kind == Kind.HUB && it.p.interfaceManager.isOpened }} with a bank open")
        }
    }

    /**
     * What a login costs beyond its password check, beside `bench.n`'s first size of characters (default 2,000): 300
     * accounts with a full bank saved, then logged in five a tick (12.5 a second at 400 ms) as LoginReadEvent does once
     * the password is right (Login.proceedWith: the player made and its save read, one at a time, off the tick), each
     * login's pulse then run by the tick. Printed: the BCrypt check, ms; the part off the tick, ms a login; the tick with
     * five logins in it against the ticks without; the bytes a login is sent in its first two ticks; and 300 more at
     * once, as after an update: how many ticks they take to come in under the tick's login budget, and those ticks.
     */
    @Test fun logins() {
        val n = (System.getProperty("bench.n") ?: "2000").split(",").first().trim().toInt()
        val accounts = 300
        val perTick = 5
        grow(n)
        repeat(150) { tick() }
        val names = (0 until accounts).map { "wslogin$it" }
        val burst = (0 until accounts).map { "wsburst$it" }
        for (name in names + burst) {
            val p = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER)
            p.location = near(TOWNS[rnd.nextInt(TOWNS.size)], 8)
            for (s in 0 until 24) { p.skills.setStaticLevel(s, 60 + rnd.nextInt(40)); p.skills.setLevel(s, p.skills.getStaticLevel(s)) }
            for (i in 0 until 300) p.bank.add(Item(1000 + i * 2, 1 + rnd.nextInt(5000)))
            for (i in 0 until 20) p.inventory.add(Item(1351 + i * 2))
            core.game.node.entity.player.info.login.PlayerSaver(p).save()
            p.close()
        }
        repeat(20) { tick() }
        val enc = core.game.system.SystemManager.getEncryption()
        val hash = enc.hashPassword("a-load-test-password")
        val bcrypt = (0 until 10).map { val t = System.nanoTime(); enc.checkPassword("a-load-test-password", hash); (System.nanoTime() - t) / 1e6 }.sorted()
        val base = (0 until 40).map { tick() }
        val off = ArrayList<Double>(); val busy = ArrayList<Sample>(); val sessions = ArrayList<Counting>()
        for (batch in names.chunked(perTick)) {
            for (name in batch) {
                val session = Counting("/203.0.${113 + sessions.size / 250}.${1 + sessions.size % 250}:50000")
                val details = core.game.node.entity.player.info.PlayerDetails(name)
                details.accountInfo = core.auth.UserAccountInfo.createDefault().also { it.username = name; it.uid = 900_000 + sessions.size }
                val t = System.nanoTime()
                synchronized(platform.accounts.LoginGuard) { core.net.packet.`in`.Login.proceedWith(session, details, 16) }
                off += (System.nanoTime() - t) / 1e6
                session.lastPing = Long.MAX_VALUE
                sessions += session
            }
            busy += tick()
        }
        val after = (0 until 2).map { tick() }
        val in0 = Repository.players.count { it != null && it.name.startsWith("wslogin") && it.isPlaying }
        off.sort()
        fun mean(s: List<Sample>, part: String) = s.sumOf { it.parts[part] ?: 0.0 } / s.size / 1000
        say("logins beside $n characters: $in0 of $accounts in; BCrypt check median ${f(bcrypt[bcrypt.size / 2])} ms;" +
            " off the tick (the player made, its save read) mean ${f(off.average())} ms a login, p95 ${f(off[off.size * 95 / 100])}, worst ${f(off.last())};" +
            " tick with $perTick logins mean ${f(busy.map { it.ms }.average())} ms (CPU ${f(busy.map { it.cpuMs }.average())}, pulses ${f(mean(busy, "pulses"))}, render ${f(mean(busy, "render"))})" +
            " against ${f(base.map { it.ms }.average())} (CPU ${f(base.map { it.cpuMs }.average())}, pulses ${f(mean(base, "pulses"))}, render ${f(mean(base, "render"))}) without:" +
            " ${f((busy.map { it.cpuMs }.average() - base.map { it.cpuMs }.average()) / perTick)} ms of the tick thread a login; worst tick with logins ${f(busy.maxOf { it.ms })} ms;" +
            " ${f(NET.submit<Double> { sessions.sumOf { it.bytes }.toDouble() / sessions.size / 1000 }.get())} kB written a login by ${after.size} ticks after the last")
        // a world back from an update: 300 at once, taken a tick's share at a time (platform.accounts.LoginBudget)
        val budget = platform.accounts.LoginBudget
        val tickMs = core.ServerConstants.TICK_MS
        core.ServerConstants.TICK_MS = 400
        try {
            for ((i, name) in burst.withIndex()) {
                val details = core.game.node.entity.player.info.PlayerDetails(name)
                details.accountInfo = core.auth.UserAccountInfo.createDefault().also { it.username = name; it.uid = 920_000 + i }
                synchronized(platform.accounts.LoginGuard) { core.net.packet.`in`.Login.proceedWith(Counting("/203.0.115.${1 + i % 250}:50000").also { it.lastPing = Long.MAX_VALUE }, details, 16) }
            }
            val queued = budget.waiting()
            val during = ArrayList<Sample>()
            while (budget.waiting() > 0 && during.size < 600) during += tick()
            say("logins beside $n characters, $accounts at once: $queued waited for the tick, all in after ${during.size} ticks" +
                " (a 400 ms tick takes ${budget.perTick()});" +
                " ticks while they came in mean ${f(during.map { it.ms }.average())} ms (CPU ${f(during.map { it.cpuMs }.average())}), worst ${f(during.maxOf { it.ms })}, against ${f(base.map { it.ms }.average())} (CPU ${f(base.map { it.cpuMs }.average())})")
        } finally { core.ServerConstants.TICK_MS = tickMs }
        TickBenchTest.Sampler.sample {
            for (batch in (0 until 100).map { "wslogin2x$it" }.chunked(perTick)) {
                for (name in batch) {
                    val details = core.game.node.entity.player.info.PlayerDetails(name)
                    details.accountInfo = core.auth.UserAccountInfo.createDefault().also { it.username = name; it.uid = 950_000 + name.hashCode() % 10_000 }
                    core.net.packet.`in`.Login.proceedWith(Counting("/198.51.100.${1 + name.hashCode().and(127)}:50000").also { it.lastPing = Long.MAX_VALUE }, details, 16)
                }
                tick()
            }
        }.lines().forEach { say("logins (new accounts), $it") }
    }

    private fun f(v: Double) = "%.1f".format(v)
}
