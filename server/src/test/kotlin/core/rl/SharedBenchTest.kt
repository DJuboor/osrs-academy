package core.rl

import core.game.system.config.ServerConfigParser
import core.game.world.repository.Repository
import core.game.world.update.UpdateSequence
import platform.agent.Mcp
import platform.agent.Tools
import org.junit.jupiter.api.Test
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

import platform.rl.Env
import platform.rl.Lean
import platform.rl.Lockstep
import platform.rl.Space
/**
 * Agent-steps a second with N agents in one lean lockstep world, a masked random policy for each acting
 * through env_step's batched form (ticks 2), each agent's episode started over in place as it ends; in process (the
 * batched step and its binary reply, Env.packAll) and over the agent layer's HTTP on loopback. Beside each, what the
 * world's own ticks cost with those N players standing in it, and how many NPCs tick. Printed as BENCH lines and
 * appended to `server/target/bench.txt`; run it alone: `deploy/ship/host-test.sh SharedBenchTest`.
 */
@Suppress("UNCHECKED_CAST")
class SharedBenchTest {
    companion object {
        init {
            if (LockstepBenchTest.askedFor("SharedBenchTest")) {
                LockstepTest // its setup: the harness world and the agent layer's tick
                core.ServerConstants.USE_AUTH = false; core.ServerConstants.PERSIST_ACCOUNTS = false; core.ServerConstants.NOAUTH_DEFAULT_ADMIN = false
                core.ServerConstants.DAILY_ACCOUNT_LIMIT = 100_000; core.ServerConstants.DAILY_RESTART = false; core.ServerConstants.RANDOM_EVENTS = false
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
    private val policy = EnvBenchTest()

    /** Each agent's masks from a batched step's binary reply (Env.packAll). */
    private fun masks(body: ByteArray, layout: List<Pair<String, Int>>, floats: Int): Pair<List<Map<String, Any?>>, List<Map<String, List<Int>>>> {
        val b = java.nio.ByteBuffer.wrap(body).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val n = b.int; val len = b.int
        val meta = org.json.simple.JSONValue.parse(String(body, 8, len)) as List<Map<String, Any?>>
        var at = 8 + len + 4 * floats * n
        return meta to (0 until n).map { layout.associate { (name, k) -> name to (0 until k).map { body[at + it].toInt() }.also { at += k } } }
    }

    /** [seconds] of batched steps for [n] agents at [task] through [send]; returns agent-steps a second (acting ones). */
    private fun run(label: String, task: String, n: Int, seconds: Double, send: (List<String>, List<List<Int>?>) -> Pair<List<Map<String, Any?>>, List<Map<String, List<Int>>?>>): Double {
        val players = (0 until n).map { "rlsb${task.take(4)}$it" }
        val rng = java.util.Random(1)
        val s0 = System.nanoTime()
        val r = tool("env_reset", mapOf("players" to players, "task" to task, "seed" to 1L))
        val resetS = (System.nanoTime() - s0) / 1e9
        var masks: List<Map<String, List<Int>>?> = (r["agents"] as List<Map<String, Any?>>).map { it["mask"] as Map<String, List<Int>> }
        var done = BooleanArray(n)
        var acted = 0L; var restarts = 0; var batches = 0
        fun one(count: Boolean) {
            val acts = (0 until n).map { i -> if (done[i]) null else policy.random(rng, masks[i]!!) }
            val (meta, m) = send(players, acts)
            if (count) { acted += acts.count { it != null }; restarts += acts.count { it == null }; batches++ }
            done = BooleanArray(n) { meta[it]["terminated"] == true || meta[it]["truncated"] == true }
            masks = m
        }
        repeat(30) { one(false) } // warm-up
        val start = System.nanoTime()
        while ((System.nanoTime() - start) / 1e9 < seconds) one(true)
        val s = (System.nanoTime() - start) / 1e9
        // the world's own ticks with these players in it, no acts and no observations
        val t0 = System.nanoTime(); repeat(200) { Lockstep.step(2) }; val stepUs = (System.nanoTime() - t0) / 200 / 1e3
        val ticking = Lockstep.onGame { val ps = UpdateSequence.renderablePlayers.toList(); Repository.renderableNpcs.count { Lean.ticks(it, ps) } }.get()
        val rate = acted / s
        say("shared world, $label, $task, N=$n: ${rate.toInt()} agent-steps/s (${batches} batched steps in ${"%.2f".format(s)} s, ${"%.0f".format(s / batches * 1e6)} us a batch, " +
            "${"%.1f".format(s / batches * 1e6 / n)} us an agent; $restarts in-place restarts; set reset ${"%.2f".format(resetS)} s; Lockstep.step(2) alone ${"%.0f".format(stepUs)} us; " +
            "npcs ticking $ticking of ${Repository.renderableNpcs.size}, players ${UpdateSequence.renderablePlayers.size})")
        return rate
    }

    private fun out(players: List<String>) {
        for (p in players) Env.call(Tools.all.first { it.name == "logout" }, mapOf("player" to p))
        repeat(40) { if (players.any { Repository.getPlayerByName(it) != null }) Lockstep.step(1) }
    }

    private fun profile(block: () -> Unit): String {
        val markers = listOf("awaitTick", "Space.act", "Env.restart", "Env.settle", "Env.begin", "Space.tables", "Space.observe", "Space.masks", "Space.privileged",
            "UpdateSequence.tickNpcs", "Lean.ticks", "NPC.tick", "Player.tick", "Player.update", "UpdateSequence.end", "PacketProcessor.processQueue",
            "Pulser.updateAll", "Agents.tick", "Pathfinder", "RegionManager.getLocal", "PacketRepository.send", "Repository.getPlayerByName")
        val counts = IntArray(markers.size); var total = 0
        val leaves = HashMap<String, Int>()
        val game = Thread.getAllStackTraces().keys.first { it.name == "Major Update Worker" }
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val sampler = Thread {
            while (!stop.get()) {
                val st = game.stackTrace.map { "${it.className.substringAfterLast('.')}.${it.methodName}" }
                total++
                for ((i, m) in markers.withIndex()) if (st.any { it.contains(m) }) counts[i]++
                if (st.none { it.contains("awaitTick") && st.indexOf(it) < 3 }) {
                    val k = game.stackTrace.filter { it.className.startsWith("core.") || it.className.startsWith("platform.") || it.className.startsWith("content.") }
                        .take(3).joinToString(" <- ") { "${it.className.substringAfterLast('.')}.${it.methodName}" }
                    leaves[k] = (leaves[k] ?: 0) + 1
                }
                Thread.sleep(1)
            }
        }.also { it.isDaemon = true; it.start() }
        try { block() } finally { stop.set(true); sampler.join() }
        return markers.indices.joinToString(", ") { "${markers[it]} ${100 * counts[it] / maxOf(1, total)}%" } + " ($total samples); innermost: " +
            leaves.entries.sortedByDescending { it.value }.take(15).joinToString(" | ") { "${100 * it.value / maxOf(1, total)}% ${it.key}" }
    }

    @Test fun bench() {
        org.junit.jupiter.api.Assumptions.assumeTrue(LockstepBenchTest.askedFor("SharedBenchTest"), "run alone, by name")
        LockstepTest.lockstep {
            Mcp.start(0)
            val http = HttpClient.newHttpClient()
            val c = Space.contract()
            val floats = (c["observation"] as List<Map<String, Any?>>).sumOf { (it["shape"] as List<Int>).reduce(Int::times) } +
                (c["privileged"] as List<Map<String, Any?>>).sumOf { (it["shape"] as List<Int>).reduce(Int::times) }
            val layout = (c["masks"] as List<Map<String, Any?>>).map { it["name"].toString() to (it["shape"] as List<Int>).reduce(Int::times) }
            val sizes = (System.getProperty("sharedN") ?: System.getenv("SHARED_N") ?: "1,8,32,64,128,256").split(',').map { it.trim().toInt() }
            val inProcess = { players: List<String>, acts: List<List<Int>?> ->
                val rs = tool("env_step", mapOf("players" to players, "acts" to acts, "ticks" to 2))["agents"] as List<Map<String, Any?>>
                Env.packAll(rs)
                rs to rs.map { it["mask"] as Map<String, List<Int>>? }
            }
            // where the game thread's time goes at N agents (-DsharedProfile=N): the share of 1 ms samples with each frame on
            // the stack (inclusive), and the innermost game frames
            (System.getProperty("sharedProfile") ?: System.getenv("SHARED_PROFILE"))?.toInt()?.let { n ->
                for (task in listOf("cow", "woodcutting")) {
                    say("game thread at N=$n, $task: " + profile { run("in process, sampled", task, n, 8.0, inProcess) })
                    out((0 until n).map { "rlsb${task.take(4)}$it" })
                }
                return@lockstep
            }
            for (task in listOf("cow", "woodcutting")) {
                for (n in sizes) {
                    run("in process (batched step + its binary reply)", task, n, 4.0) { players, acts ->
                        val rs = tool("env_step", mapOf("players" to players, "acts" to acts, "ticks" to 2))["agents"] as List<Map<String, Any?>>
                        Env.packAll(rs)
                        rs to rs.map { it["mask"] as Map<String, List<Int>>? }
                    }
                    run("over HTTP on loopback (/env/step, binary)", task, n, 4.0) { players, acts ->
                        val req = HttpRequest.newBuilder(URI("http://127.0.0.1:${Mcp.port}/env/step"))
                            .POST(HttpRequest.BodyPublishers.ofString(org.json.simple.JSONValue.toJSONString(mapOf("players" to players, "acts" to acts, "ticks" to 2)))).build()
                        val res = http.send(req, HttpResponse.BodyHandlers.ofByteArray())
                        if (res.statusCode() != 200) throw IllegalStateException(String(res.body()))
                        masks(res.body(), layout, floats)
                    }
                    out((0 until n).map { "rlsb${task.take(4)}$it" })
                }
            }
        }
    }
}
