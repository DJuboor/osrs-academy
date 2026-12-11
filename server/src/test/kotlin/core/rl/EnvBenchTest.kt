package core.rl

import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.game.world.update.UpdateSequence
import platform.agent.Mcp
import platform.agent.Tools
import org.junit.jupiter.api.Test
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

import platform.rl.Lean
import platform.rl.Lockstep
import platform.rl.Space
/**
 * Environment steps a second end to end on one lean lockstep world, a masked random policy acting through
 * env_step's `act` (ticks 2, as rs_rl.bench), episodes reset as they end; in process and over the agent layer's HTTP on
 * loopback. Then where a step's time goes: one tick's parts with the episode's player in the world, and the step's
 * observation. Printed as BENCH lines and appended to `server/target/bench.txt`; run it alone:
 * `deploy/ship/host-test.sh EnvBenchTest`.
 */
@Suppress("UNCHECKED_CAST")
class EnvBenchTest {
    companion object {
        init {
            if (LockstepBenchTest.askedFor("EnvBenchTest")) {
                LockstepTest // its setup: the harness world and the agent layer's tick
                core.ServerConstants.USE_AUTH = false; core.ServerConstants.PERSIST_ACCOUNTS = false; core.ServerConstants.NOAUTH_DEFAULT_ADMIN = false
                core.ServerConstants.DAILY_ACCOUNT_LIMIT = 1000; core.ServerConstants.DAILY_RESTART = false; core.ServerConstants.RANDOM_EVENTS = false
                core.auth.Auth.configure()
                content.npc.NPCTalkListener().defineListeners()
                content.skill.woodcutting.WoodcuttingListener().defineListeners()
                ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(ServerConfigParser.tomlData).read("[world]\nfixtures = true")
                Lean.forced = true
            }
        }
    }

    private fun say(line: String) { println("BENCH $line"); java.io.File("target/bench.txt").appendText("BENCH $line\n") }
    private fun tool(name: String, args: Map<String, Any?>) = Tools.all.first { it.name == name }.run(args) as Map<String, Any?>

    /** A masked random action, as rs_rl.policies.random_action draws it: a valid verb, then valid targets for its heads. */
    internal fun random(rng: java.util.Random, mask: Map<String, List<Int>>): List<Int> {
        fun pick(m: List<Int>) = m.indices.filter { m[it] == 1 }.let { if (it.isEmpty()) 0 else it[rng.nextInt(it.size)] }
        fun row(m: List<Int>, i: Int) = m.subList(i * Space.OPTIONS, (i + 1) * Space.OPTIONS)
        val verb = pick(mask["verb"]!!)
        val npc = pick(mask["npc"]!!); val obj = pick(mask["object"]!!); val slot = pick(mask["slot"]!!)
        val option = when (Space.VERBS[verb]) {
            "npc" -> pick(row(mask["npc_option"]!!, npc)); "object" -> pick(row(mask["object_option"]!!, obj))
            "inventory" -> pick(row(mask["slot_option"]!!, slot)); "dialogue_choose" -> pick(mask["choice"]!!); else -> 0
        }
        return listOf(verb, rng.nextInt(8), npc, obj, pick(mask["item"]!!), slot, option)
    }

    /** [n] steps of [task] through [send] (one env_step's arguments in, its result out), resetting as episodes end. */
    private fun run(label: String, task: String, n: Int, send: (Map<String, Any?>) -> Map<String, Any?>) {
        val player = "rlbench${task.take(4)}"
        val rng = java.util.Random(1)
        var mask = (tool("env_reset", mapOf("player" to player, "task" to task, "seed" to 1L))["mask"]) as Map<String, List<Int>>
        var episodes = 0; var resetNs = 0L
        repeat(200) { // warm-up
            val r = send(mapOf("player" to player, "act" to random(rng, mask), "ticks" to 2))
            mask = if (r["terminated"] == true || r["truncated"] == true) tool("env_reset", mapOf("player" to player, "task" to task, "seed" to 1L))["mask"] as Map<String, List<Int>> else r["mask"] as Map<String, List<Int>>
        }
        val start = System.nanoTime()
        repeat(n) {
            val r = send(mapOf("player" to player, "act" to random(rng, mask), "ticks" to 2))
            mask = if (r["terminated"] == true || r["truncated"] == true) {
                episodes++; val s = System.nanoTime()
                (tool("env_reset", mapOf("player" to player, "task" to task, "seed" to 1L + episodes))["mask"] as Map<String, List<Int>>).also { resetNs += System.nanoTime() - s }
            } else r["mask"] as Map<String, List<Int>>
        }
        val s = (System.nanoTime() - start) / 1e9
        say("env steps/s $label, $task, ticks=2: ${(n / s).toInt()} ($n steps in ${"%.2f".format(s)} s, ${"%.0f".format(s / n * 1e6)} us a step; $episodes resets took ${"%.2f".format(resetNs / 1e9)} s; renderable npcs ${Repository.renderableNpcs.size}, npcs ${Repository.npcs.size})")
    }

    /** One tick's parts on the game thread with the episode's player in the world, and the step's observation. */
    private fun parts(task: String) {
        val player = "rlbench${task.take(4)}"
        tool("env_reset", mapOf("player" to player, "task" to task, "seed" to 1L))
        val names = listOf("packets in", "pulses", "tick listeners", "npc tick", "player tick", "player update", "sequence end", "world pulse + managers", "packets out", "observation")
        val t = LongArray(names.size)
        val n = 5_000
        Lockstep.onGame {
            val w = GameWorld.majorUpdateWorker; val seq = w.sequence
            val p = Repository.getPlayerByName(player)!!
            val e = platform.rl.Env.episode(player)!!
            repeat(n + 500) { i ->
                val phases = listOf<() -> Unit>({ core.net.packet.PacketProcessor.processQueue(); Repository.disconnectionQueue.update() }, { GameWorld.Pulser.updateAll() },
                    { GameWorld.tickListeners.forEach { it.tick() } },
                    { seq.lobbyList = Repository.lobbyPlayers; seq.playersList = UpdateSequence.renderablePlayers; seq.npcList = Repository.renderableNpcs; seq.tickNpcs() },
                    { UpdateSequence.renderablePlayers.forEach { it.tick() } }, { seq.run() }, { seq.end() }, { GameWorld.pulse(); core.plugin.CorePluginTypes.Managers.tick() },
                    { core.net.packet.PacketWriteQueue.flush() },
                    { val tb = Space.tables(p); Space.observe(p, e, tb, DoubleArray(6), 2); Space.masks(p, tb); Space.privileged(p, e, tb) })
                for ((k, phase) in phases.withIndex()) { val s = System.nanoTime(); phase(); if (i >= 500) t[k] += System.nanoTime() - s }
            }
            // Player.update's renderers alone, on a world standing still
            val r = LongArray(3)
            repeat(n + 500) { i ->
                for ((k, f) in listOf<() -> Unit>({ core.game.world.update.PlayerRenderer.render(p) }, { core.game.world.update.NPCRenderer.render(p) }, { core.game.world.update.MapChunkRenderer.render(p) }).withIndex()) {
                    val s = System.nanoTime(); f(); if (i >= 500) r[k] += System.nanoTime() - s
                }
            }
            say("player update's renderers, $task, us a call: players ${"%.1f".format(r[0] / n / 1e3)}, npcs ${"%.1f".format(r[1] / n / 1e3)}, map chunks ${"%.1f".format(r[2] / n / 1e3)}")
        }.get()
        val tick = t.take(names.size - 1).sum()
        say("tick parts, $task, us a tick: " + names.indices.joinToString(", ") { "${names[it]} ${"%.1f".format(t[it] / n / 1e3)}" } +
            "; tick total ${"%.1f".format(tick / n / 1e3)} (npc tick ${100 * t[3] / tick}%, player update ${100 * t[5] / tick}%); renderable npcs ${Repository.renderableNpcs.size} (ticking ${Repository.renderableNpcs.count { !Lean.freeze || Lean.ticks(it, UpdateSequence.renderablePlayers.toList()) }}), players ${UpdateSequence.renderablePlayers.size}")
    }

    /** Where the game thread is while [block] runs: the share of 1 ms stack samples with each marker on the stack
     *  (inclusive), and idle (waiting for work). */
    private fun sampled(block: () -> Unit): String {
        val markers = listOf("awaitTick" to "idle", "NPC.tick" to "npc tick", "Player.tick" to "player tick", "Player.update" to "player update",
            "UpdateSequence.end" to "sequence end", "PacketProcessor.processQueue" to "packets in", "Pulser.updateAll" to "pulses",
            "Space.tables" to "tables", "Space.observe" to "observe", "Space.masks" to "masks", "Space.privileged" to "privileged", "Space.act" to "act",
            "Env.settle" to "settle", "Pathfinder" to "pathfinding", "TickTimes" to "tick times", "Agents.tick" to "agents tick")
        // and the caller's thread: its own work, or waiting on the game thread
        val callerMarkers = listOf("Env.reset" to "reset", "Thread.sleep" to "sleeping", "CompletableFuture" to "waiting on the game", "EnvBenchTest.random" to "policy")
        val counts = IntArray(markers.size); val callerCounts = IntArray(callerMarkers.size); var total = 0
        val paths = HashMap<String, Int>() // pathfinding samples by the running frame and who asked for the path
        val game = Thread.getAllStackTraces().keys.first { it.name == "Major Update Worker" }
        val caller = Thread.currentThread()
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val sampler = Thread {
            while (!stop.get()) {
                fun frames(t: Thread) = t.stackTrace.map { "${it.className.substringAfterLast('.')}.${it.methodName}" }
                val st = frames(game); val ct = frames(caller)
                total++
                for ((i, m) in markers.withIndex()) if (st.any { it.contains(m.first) }) counts[i]++
                val inPath = st.indexOfLast { it.contains("Pathfinder") }
                if (inPath >= 0) { val k = "${st[0]} <- ${st.drop(inPath + 1).take(3).joinToString(" <- ")}"; paths[k] = (paths[k] ?: 0) + 1 }
                for ((i, m) in callerMarkers.withIndex()) if (ct.any { it.contains(m.first) }) callerCounts[i]++
                Thread.sleep(1)
            }
        }.also { it.isDaemon = true; it.start() }
        try { block() } finally { stop.set(true); sampler.join() }
        return markers.indices.joinToString(", ") { "${markers[it].second} ${100 * counts[it] / maxOf(1, total)}%" } + " ($total samples); caller: " +
            callerMarkers.indices.joinToString(", ") { "${callerMarkers[it].second} ${100 * callerCounts[it] / maxOf(1, total)}%" } +
            "; pathfinding by frame and asker: " + paths.entries.sortedByDescending { it.value }.take(8).joinToString(" | ") { "${it.value} ${it.key}" }
    }

    @Test fun bench() {
        org.junit.jupiter.api.Assumptions.assumeTrue(LockstepBenchTest.askedFor("EnvBenchTest"), "run alone, by name")
        LockstepTest.lockstep {
            Mcp.start(0)
            val http = HttpClient.newHttpClient()
            for (task in listOf("cow", "woodcutting")) {
                run("in process (no HTTP, no JSON)", task, 5_000) { tool("env_step", it) }
                val samples = sampled { run("in process, sampled (slower: each sample stops the JVM)", task, 2_000) { tool("env_step", it) } }
                say("game thread, share of samples, $task: $samples")
                val layout = Space.contract().let { c -> ((c["observation"] as List<Map<String, Any?>>).sumOf { (it["shape"] as List<Int>).reduce(Int::times) } +
                    ((c["privileged"] as List<Map<String, Any?>>)[0]["shape"] as List<Int>)[0]) to (c["masks"] as List<Map<String, Any?>>).map { it["name"].toString() to (it["shape"] as List<Int>).reduce(Int::times) } }
                run("over HTTP, binary (/env/step)", task, 5_000) { args ->
                    val req = HttpRequest.newBuilder(URI("http://127.0.0.1:${Mcp.port}/env/step")).POST(HttpRequest.BodyPublishers.ofString(org.json.simple.JSONValue.toJSONString(args))).build()
                    val b = java.nio.ByteBuffer.wrap(http.send(req, HttpResponse.BodyHandlers.ofByteArray()).body()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                    val n = b.int
                    val meta = org.json.simple.JSONValue.parse(String(b.array(), 4, n)) as Map<String, Any?>
                    var at = 4 + n + 4 * layout.first
                    meta + ("mask" to layout.second.associate { (name, k) -> name to (0 until k).map { b.get(at + it).toInt() }.also { at += k } })
                }
                run("over HTTP", task, 5_000) { args ->
                    val body = org.json.simple.JSONValue.toJSONString(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "tools/call", "params" to mapOf("name" to "env_step", "arguments" to args)))
                    val req = HttpRequest.newBuilder(URI("http://127.0.0.1:${Mcp.port}/mcp")).POST(HttpRequest.BodyPublishers.ofString(body)).build()
                    val out = org.json.simple.JSONValue.parse(http.send(req, HttpResponse.BodyHandlers.ofString()).body()) as Map<String, Any?>
                    val text = ((out["result"] as Map<String, Any?>)["content"] as List<Map<String, Any?>>)[0]["text"].toString()
                    (org.json.simple.JSONValue.parse(text) as Map<String, Any?>).mapValues { (k, v) -> if (k == "mask") (v as Map<String, List<Number>>).mapValues { m -> m.value.map { it.toInt() } } else v }
                }
                parts(task)
                platform.rl.Env.call(Tools.all.first { it.name == "logout" }, mapOf("player" to "rlbench${task.take(4)}"))
                Lockstep.step(20) // gone before the next task's player comes
            }
            // the game thread's round trip, which every step pays a few of: a job handed over and its result waited for
            repeat(2_000) { Lockstep.onGame {}.get() }
            var start = System.nanoTime()
            repeat(20_000) { Lockstep.onGame {}.get() }
            say("game-thread round trip (Lockstep.onGame {}.get()): ${"%.1f".format((System.nanoTime() - start) / 20_000 / 1e3)} us")
            start = System.nanoTime()
            repeat(5_000) { Lockstep.step(2) }
            say("Lockstep.step(2), no players: ${"%.1f".format((System.nanoTime() - start) / 5_000 / 1e3)} us")
        }
    }
}
