package core.agent

import TestUtils
import core.ServerConstants
import core.auth.Auth
import core.auth.ProductionAuthenticator
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.repository.Repository
import core.storage.InMemoryStorageProvider
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import platform.accounts.LoginTokens
import platform.accounts.McpTokens
import platform.agent.AgentLayer
import platform.agent.Agents
import platform.agent.Mcp
import platform.agent.nav.Nav
import platform.agent.nav.NavTicker
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.sql.DriverManager
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * The heap players' AIs hold: [N] of them log in over /mcp, stand in the load test's towns and call as
 * deploy/loadtest/loadtest.py's AIs do (observe, then a walk, a trip to another town, a click, a wait, the bank or a
 * line of chat) on a world ticking at the dev world's 100 ms with its trips and route planner running. The live heap
 * after a collection, less what the world held before they came, stays bounded for each AI and does not climb while
 * they play. With the planner's queue unbounded, 400 AIs on a 4-core world queue thousands of route searches, and with
 * each holding a copy of every safe tile (about 1 MB) they fill a 4 GB heap in minutes. Out of the gate (about 4
 * minutes), on the dev world's 4 cores: `MVN_ARGS='-Dbench=1 -Dbench.gc=-XX:ActiveProcessorCount=4'
 * deploy/ship/host-test.sh PlayerMcpHeapTest`.
 */
@EnabledIfSystemProperty(named = "bench", matches = ".+")
class PlayerMcpHeapTest {
    companion object {
        init { TestUtils.preTestSetup() }
        const val N = 400
        /** The load test's towns and their shares of the AIs (loadtest.py's PLACES["towns"]). */
        val TOWNS = listOf(3165 to 3487, 3212 to 3428, 3222 to 3218, 2965 to 3380, 3093 to 3244, 3093 to 3494, 3293 to 3180, 2662 to 3305, 2725 to 3485, 2809 to 3436)
        val SHARES = listOf(5, 3, 3, 2, 2, 1, 1, 1, 1, 1)
    }

    private val db = File.createTempFile("mcpheap", ".db").also { it.deleteOnExit() }
    private val layer = AgentLayer()
    private val trips = NavTicker()
    // the world's own worker: only while it runs do searches go to the planner's threads (Nav.stepped), as on a world
    private val loop = GameWorld.majorUpdateWorker
    private val was = Triple(ServerConstants.TICK_MS, ServerConfigParser.tomlData, try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null })
    private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(10)).build()
    private val accounts = InMemoryStorageProvider()

    init {
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Auth.authenticator = ProductionAuthenticator().also { it.configureFor(accounts) }
        // every AI calls from this test's one address: the per-address cap lifted, as the load test's own addresses do
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml().read(File(this::class.java.getResource("/test.conf")!!.toURI()).readText()
            .replace("[world]\n", "[world]\ncopilot_for_all = true\ncharacters_per_address = 0\n"))
        ServerConstants.TICK_MS = 100
        Nav.init()
        GameWorld.tickListeners.add(layer); GameWorld.tickListeners.add(trips)
        Mcp.start(0)
        loop.start()
    }

    @AfterEach fun off() {
        loop.stop(); loop.worker.join(5000)
        GameWorld.tickListeners.remove(layer); GameWorld.tickListeners.remove(trips)
        ServerConstants.TICK_MS = was.first; ServerConfigParser.tomlData = was.second; was.third?.let { Auth.authenticator = it }
        LoginTokens.connect = null; db.delete()
    }

    /** A tool call's (code, text): code "" when it answered, its error's code, or "failed" / "http <status>". */
    private fun call(token: String, tool: String, args: Map<String, Any?> = emptyMap()): Pair<String, String> {
        val r = try {
            http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:${Mcp.port}/mcp")).timeout(Duration.ofSeconds(120))
                .header("Authorization", "Bearer $token").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSONValue.toJSONString(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "tools/call",
                    "params" to mapOf("name" to tool, "arguments" to args))))).build(), HttpResponse.BodyHandlers.ofString())
        } catch (e: Exception) { return "failed" to e.toString() }
        val result = (JSONValue.parse(r.body()) as? Map<*, *>)?.get("result") as? Map<*, *> ?: return "http ${r.statusCode()}" to r.body()
        val s = result["structuredContent"] as? Map<*, *>
        return (if (result["isError"] == true) s?.get("error").toString() else "") to ((result["content"] as List<*>).single() as Map<*, *>)["text"].toString()
    }

    private fun say(line: String) { println("BENCH $line"); File("target/bench.txt").appendText("BENCH $line\n") }

    /** The live heap after a full collection, in MB. */
    private fun live(): Long { System.gc(); System.gc(); val r = Runtime.getRuntime(); return (r.totalMemory() - r.freeMemory()) / 1_000_000 }

    /** The class histogram's lines for the planner's searches and what they hold (jcmd: the platform MBean server fails
     *  to start in the test image's container, on its cgroup v2 read). */
    private fun planning(): String = ProcessBuilder("jcmd", ProcessHandle.current().pid().toString(), "GC.class_histogram").redirectErrorStream(true).start()
        .inputStream.bufferedReader().readLines().map { it.trim().split(Regex(" +")) }
        .filter { it.size > 3 && it[3] in setOf("platform.agent.nav.PlayerView", "java.util.concurrent.CompletableFuture\$AsyncSupply", "platform.agent.nav.Nav\$Trip", "java.lang.Integer") }
        .joinToString("; ") { c -> "${c[3].substringAfterLast('.')} ${c[1]} (${c[2].toLong() / 1_000_000} MB)" }

    @Test fun manyAisHoldASteadyHeap() {
        val base = live()
        val spread = TOWNS.zip(SHARES).flatMap { (t, n) -> List(n) { t } }
        val stop = AtomicBoolean(false)
        val calls = AtomicInteger()
        val errors = ConcurrentHashMap<String, AtomicInteger>()
        fun error(what: String) = errors.computeIfAbsent(what.take(70)) { AtomicInteger() }.incrementAndGet()
        val tokens = (0 until N).map { i -> accounts.store(core.auth.UserAccountInfo.createDefault().also { it.username = "heap$i" }); McpTokens.issue("heap$i", "")!! }
        val ais = tokens.mapIndexed { i, token -> Thread {
            val rnd = Random(i)
            fun login() { while (!stop.get()) { val (c, t) = call(token, "login"); if (c.isEmpty()) break; error("login $c $t"); Thread.sleep(2000) } }
            Thread.sleep(rnd.nextLong(20_000))
            login()
            // where loadtest.py's accounts stand: a town by its share, within 2 tiles
            val (hx, hy) = spread[i % spread.size]
            Agents.onGame { Repository.getPlayerByName("heap$i")?.properties?.teleportLocation = Location(hx + i % 5 - 2, hy + i / 5 % 5 - 2, 0) }.get()
            while (!stop.get()) {
                val (c, seen) = call(token, "observe"); calls.incrementAndGet()
                if (c.isNotEmpty()) { error("observe $c $seen"); if (c == "not_logged_in") login(); Thread.sleep(2000); continue }
                Thread.sleep(rnd.nextLong(500, 1500))
                val got = JSONValue.parse(seen) as? Map<*, *> ?: emptyMap<Any, Any>()
                val around = got["nearby"] as? Map<*, *> ?: emptyMap<Any, Any>()
                val near = ((around["npcs"] as? List<*>).orEmpty() + (around["objects"] as? List<*>).orEmpty()).mapNotNull { it as? Map<*, *> }
                    .mapNotNull { t -> (t["options"] as? List<*>)?.firstOrNull()?.toString()?.takeIf { it != "Attack" && it != "Examine" }?.let { t["name"].toString() to it } }
                val roll = rnd.nextDouble()
                val (tool, args) = when {
                    roll < 0.35 && got["x"] is Number -> "walk_to" to mapOf("x" to (got["x"] as Number).toInt() + rnd.nextInt(-6, 7), "y" to (got["y"] as Number).toInt() + rnd.nextInt(-6, 7))
                    roll < 0.5 -> TOWNS[rnd.nextInt(TOWNS.size)].let { (x, y) -> "travel_to" to mapOf("x" to x + rnd.nextInt(-2, 3), "y" to y + rnd.nextInt(-2, 3)) }
                    roll < 0.7 && near.isNotEmpty() -> near[rnd.nextInt(near.size)].let { (t, o) -> "interact" to mapOf("target" to t, "option" to o, "maxTicks" to 30) }
                    roll < 0.9 -> "wait_event" to mapOf("kinds" to listOf("chat", "idle", "under_attack", "dialogue"), "maxTicks" to 30)
                    roll < 0.95 -> "bank" to emptyMap()
                    else -> "chat" to mapOf("text" to "hello from my AI")
                }
                val (c2, t2) = call(token, tool, args); calls.incrementAndGet()
                if (c2.isNotEmpty() && c2 != "refused") error("$tool $c2 $t2")
                Thread.sleep(rnd.nextLong(500, 1500))
            }
        }.also { it.isDaemon = true; it.start() } }
        try {
            // every AI in and playing for half a minute, then the heap twice, 90 s apart
            val start = System.currentTimeMillis()
            while (Agents.online.size < N && System.currentTimeMillis() - start < 120_000) Thread.sleep(1000)
            Thread.sleep(30_000)
            // the least of three readings 5 s apart: a route search in progress holds up to ~100 MB until it ends, and
            // what is retained is what every reading holds
            fun sample(label: String): Long {
                val heap = List(3) { if (it > 0) Thread.sleep(5000); live() }.minOrNull()!!
                say("$label: ${Agents.online.size} AIs online, live heap $heap MB (${(heap - base) * 1000 / N} KB an AI over the ${base} MB before them), " +
                    "${calls.get()} calls, planner queue ${Nav.plannerQueue()} (${Nav.PLANNERS} threads, p95 ${Nav.planP95()} ms); ${planning()}")
                return heap
            }
            val first = sample("playing")
            Thread.sleep(90_000)
            val last = sample("90 s on")
            say("errors ${errors.mapValues { it.value.get() }}")
            val perAi = (last - base) * 1000 / N
            val grew = (last - first) * 1000 / N
            // an AI's own character, agent and event log are about 500 KB; route searches piling up in the planner's
            // queue, each holding its player's view, go past both bounds
            assertTrue(Agents.online.size >= N * 9 / 10, "${Agents.online.size} of $N AIs online")
            assertTrue(perAi < 1000, "$perAi KB an AI")
            assertTrue(grew < 150, "the heap grew $grew KB an AI in 90 s")
        } finally {
            stop.set(true)
            ais.forEach { it.join(30_000) }
            tokens.forEach { call(it, "logout") }
        }
    }
}
