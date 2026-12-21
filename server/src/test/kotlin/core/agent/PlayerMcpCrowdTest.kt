package core.agent

import MockSession
import TestUtils
import core.ServerConstants
import core.auth.Auth
import core.auth.ProductionAuthenticator
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.storage.InMemoryStorageProvider
import core.worker.MajorUpdateWorker
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import platform.accounts.LoginTokens
import platform.accounts.McpTokens
import platform.agent.AgentLayer
import platform.agent.Mcp
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.sql.DriverManager
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * AI-driven characters at scale, end to end: [N] players' AIs, each on its own token, log their characters in
 * through /mcp's `login` (a real login: the account read, Login.proceedWith, the save parsed, the welcome screen) while
 * the others already play, then call as deploy/loadtest/loadtest.py's AI does (observe, then walk_to or bank) in a world ticking
 * at Express's 400 ms. Every login holds and every call is answered; none says the character is not in the world.
 */
class PlayerMcpCrowdTest {
    companion object {
        init { TestUtils.preTestSetup() }
        const val N = 300
    }

    private val db = File.createTempFile("mcpcrowd", ".db").also { it.deleteOnExit() }
    private val layer = AgentLayer()
    private val loop = MajorUpdateWorker()
    private val was = Triple(ServerConstants.TICK_MS, ServerConfigParser.tomlData, try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null })
    private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(10)).build()
    private val accounts = InMemoryStorageProvider()

    /** An account (as the website's sign-up makes it) and its AI's token. */
    private fun account(name: String): String {
        accounts.store(core.auth.UserAccountInfo.createDefault().also { it.username = name })
        return McpTokens.issue(name, "")!!
    }

    // JUnit can construct the test for a disabled method without invoking teardown.
    // Only an enabled test may install the login store and start a world tick loop.
    @BeforeEach fun startWorld() {
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Auth.authenticator = ProductionAuthenticator().also { it.configureFor(accounts) }
        world()
        ServerConstants.TICK_MS = 400
        GameWorld.tickListeners.add(layer)
        Mcp.start(0)
        loop.start()
    }

    /** The tests' world, whose players' AIs may play their characters (Express's copilot_for_all), with [more] under [world]. */
    private fun world(more: String = "") {
        ServerConfigParser.tomlData = com.moandjiezana.toml.Toml().read(File(this::class.java.getResource("/test.conf")!!.toURI()).readText()
            .replace("[world]\n", "[world]\ncopilot_for_all = true\n$more"))
    }

    @AfterEach fun off() {
        loop.stop(); loop.worker.join(5000)
        assertTrue(!loop.worker.isAlive, "The test world must stop before the next one starts")
        GameWorld.tickListeners.remove(layer)
        ServerConstants.TICK_MS = was.first; ServerConfigParser.tomlData = was.second; was.third?.let { Auth.authenticator = it }
        LoginTokens.connect = null; db.delete()
    }

    /** A tool call's (code, text): code "" when it answered, its error's code, or "http <status>" when the call failed. */
    private fun call(token: String, tool: String, args: Map<String, Any?> = emptyMap()): Pair<String, String> {
        val r = try {
            http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:${Mcp.port}/mcp")).timeout(Duration.ofSeconds(120))
                .header("Authorization", "Bearer $token").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSONValue.toJSONString(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "tools/call",
                    "params" to mapOf("name" to tool, "arguments" to args))))).build(), HttpResponse.BodyHandlers.ofString())
        } catch (e: Exception) { return "failed" to e.toString() }
        val result = (JSONValue.parse(r.body()) as? Map<*, *>)?.get("result") as? Map<*, *> ?: return "http ${r.statusCode()}" to r.body()
        val s = result["structuredContent"] as Map<*, *>
        return (if (result["isError"] == true) s["error"].toString() else "") to ((result["content"] as List<*>).single() as Map<*, *>)["text"].toString()
    }

    /** One player token and one address, using pre-existing characters. Opt in as for the crowd run below. */
    @EnabledIfSystemProperty(named = "fleet", matches = ".+")
    @Test fun oneAccountRunsFiftyCharacters() {
        val owner = "fleetowner"
        val token = account(owner)
        val names = listOf(owner) + (1..49).map { n ->
            "fleetbot$n".also { name ->
                accounts.store(core.auth.UserAccountInfo.createDefault().also { it.username = name })
                McpTokens.adopt(owner, name)
            }
        }
        val start = System.nanoTime()
        for (name in names) {
            val (code, text) = call(token, "login", mapOf("character" to name))
            assertEquals("", code, "$name login: ${text.take(100)}")
        }
        val logged = System.nanoTime()
        // One action per character per pass, staggered across the account at 40/s.
        // Wait for the whole pass so a slow tick cannot reverse a character's actions.
        val workers = java.util.concurrent.Executors.newFixedThreadPool(names.size)
        try {
            repeat(2) { turn ->
                val pass = System.nanoTime()
                names.mapIndexed { i, name ->
                    val ms = (pass - System.nanoTime()) / 1_000_000 + i * 25L
                    if (ms > 0) Thread.sleep(ms)
                    workers.submit {
                        val (code, text) = call(token, "run", mapOf("character" to name, "on" to (turn == 0)))
                        assertEquals("", code, "$name action: ${text.take(100)}")
                    }
                }.forEach { it.get() }
            }
        } finally {
            workers.shutdownNow()
        }
        assertTrue(names.all { platform.agent.Agents.get(it)?.player != null })
        println("fleet 50 logins in ${(logged - start) / 1_000_000} ms and 100 actions in ${(System.nanoTime() - logged) / 1_000_000} ms")
    }

    /** Before, on the test host: 4 of 300 logins answered; 171 busy (the logins held the in-flight slots), 125 timed
     *  out on the game thread's queue (one login a tick in the players' budget), and their AIs' calls said "not in the
     *  world" 2,497 times. After: 300 of 300 in, p50 1.5 s. Out of the gate (75 s): `MVN_ARGS=-Dbench=1
     *  deploy/ship/host-test.sh PlayerMcpCrowdTest`. */
    @EnabledIfSystemProperty(named = "bench", matches = ".+")
    @Test fun everyAisCharacterLogsInAndStaysInTheWorld() {
        val errors = ConcurrentHashMap<String, AtomicInteger>()
        val calls = AtomicInteger()
        val logins = ConcurrentHashMap<String, Long>()
        val loginsFailed = ConcurrentHashMap<String, String>()
        val tokens = (0 until N).map { account("crowd$it") }
        val start = System.currentTimeMillis()
        val rampMs = 20_000L; val playMs = 30_000L
        val ais = tokens.mapIndexed { i, token -> Thread {
            val rnd = Random(i)
            Thread.sleep(rnd.nextLong(rampMs))
            val t0 = System.currentTimeMillis()
            val (code, text) = call(token, "login")
            if (code.isEmpty()) logins["crowd$i"] = System.currentTimeMillis() - t0 else loginsFailed["crowd$i"] = "$code: ${text.take(100)}"
            while (System.currentTimeMillis() - start < rampMs + playMs) {
                val (c, seen) = call(token, "observe")
                calls.incrementAndGet()
                if (c.isNotEmpty()) errors.computeIfAbsent("observe $c: ${seen.take(60)}") { AtomicInteger() }.incrementAndGet()
                Thread.sleep(rnd.nextLong(500, 1500))
                val at = (if (c.isEmpty()) JSONValue.parse(seen) as? Map<*, *> else null)?.let { o -> (o.takeIf { "x" in it } ?: o["status"] as? Map<*, *>) }
                val walk = at != null && rnd.nextDouble() < 0.75
                val (c2, text2) = if (walk) call(token, "walk_to", mapOf("x" to (at!!["x"] as Number).toInt() + rnd.nextInt(-6, 7), "y" to (at["y"] as Number).toInt() + rnd.nextInt(-6, 7)))
                    else call(token, "bank")
                calls.incrementAndGet()
                if (c2.isNotEmpty() && c2 != "refused") errors.computeIfAbsent("${if (walk) "walk_to" else "bank"} $c2: ${text2.take(60)}") { AtomicInteger() }.incrementAndGet()
                Thread.sleep(rnd.nextLong(500, 1500))
            }
            if (logins.containsKey("crowd$i")) call(token, "logout")
        }.also { it.isDaemon = true; it.start() } }
        ais.forEach { it.join() }
        val sorted = logins.values.sorted()
        println("CROWD $N AIs: logins ok ${logins.size}, failed ${loginsFailed.size} ${loginsFailed.values.groupingBy { it.take(60) }.eachCount()}; " +
            "login ms p50 ${sorted.getOrNull(sorted.size / 2)} p95 ${sorted.getOrNull(sorted.size * 95 / 100)} max ${sorted.lastOrNull()}; " +
            "calls ${calls.get()}, errors ${errors.mapValues { it.value.get() }}")
        assertEquals(emptyMap<String, String>(), loginsFailed.toMap())
        assertEquals(emptyMap<String, Int>(), errors.filterKeys { "not_logged_in" in it || " failed" in it || " http" in it }.mapValues { it.value.get() }, "every call answered, none out of the world")
        // what is left is the players' game-thread budget at work (busy, a closure's 10 s), not the logins
        assertTrue(errors.values.sumOf { it.get() } < calls.get() / 20, "errors ${errors.values.sumOf { it.get() }} of ${calls.get()} calls")
    }

    /** One address has at most `characters_per_address` characters in the world at once, a client's and a player's own
     *  AI's together (the AI's counted at its MCP caller's address); one more is refused with the client's "too many
     *  connections" answer, in words, and logging one out makes room. */
    @Test fun oneAddressHasAtMostItsCharactersOnlineAtOnce() {
        world("characters_per_address = 3\n")
        val client = TestUtils.getMockPlayer("crowdclient") // a client at the AIs' address (this test's 127.0.0.1)
        client.details.session = MockSession("/127.0.0.1:50000")
        try {
            val tokens = (1..3).map { account("crowdhome$it") }
            assertEquals("", call(tokens[0], "login").first)
            assertEquals("", call(tokens[1], "login").first)
            assertEquals("127.0.0.1", platform.agent.Agents.get("crowdhome1")!!.player!!.details.ipAddress, "the AI's character is its caller's")
            val (code, text) = call(tokens[2], "login")
            assertEquals("refused", code)
            assertTrue(text.startsWith("too many characters are online from your address (at most 3"), text)
            assertTrue(core.net.packet.`in`.Login.crowded("agent", 1) == false, "the operator's agents are never counted")
            call(tokens[0], "logout")
            val until = System.currentTimeMillis() + 10_000
            while (core.game.world.repository.Repository.getPlayerByName("crowdhome1") != null && System.currentTimeMillis() < until) Thread.sleep(100)
            assertEquals("", call(tokens[2], "login").first, "one logged out makes room")
        } finally { core.game.world.repository.Repository.removePlayer(client) }
    }

    /** While the login lock is held (a client's login, a slow database), a few AI logins wait for it; one more is told
     *  the world is busy at once, holding no HTTP thread or in-flight slot, and the waiting ones get in once it is free. */
    @Test fun aFewAiLoginsWaitForTheLoginLockAndTheRestAreToldBusy() {
        world()
        val n = platform.agent.PlayerMcp.LOGINS_WAITING
        val tokens = (0..n).map { account("crowdq$it") }
        val held = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        Thread { synchronized(platform.accounts.LoginGuard) { held.countDown(); release.await(60, java.util.concurrent.TimeUnit.SECONDS) } }.apply { isDaemon = true; start() }
        held.await()
        val answers = ConcurrentHashMap<Int, Pair<String, String>>()
        val waiting = (0 until n).map { i -> Thread { answers[i] = call(tokens[i], "login") }.apply { isDaemon = true; start() } }
        try {
            val until = System.currentTimeMillis() + 20_000
            while (platform.agent.PlayerMcp.waitingToLogIn.get() < n && System.currentTimeMillis() < until) Thread.sleep(20)
            assertEquals(n, platform.agent.PlayerMcp.waitingToLogIn.get(), "$n waiting for the lock")
            val t0 = System.currentTimeMillis()
            assertEquals("busy", call(tokens[n], "login").first)
            assertTrue(System.currentTimeMillis() - t0 < 5000, "answered in ${System.currentTimeMillis() - t0} ms")
        } finally { release.countDown() }
        waiting.forEach { it.join(60_000) }
        assertEquals((0 until n).associateWith { "" }, answers.mapValues { it.value.first }, "the waiting ones are in")
        assertEquals("", call(tokens[n], "login").first, "and the one told busy, asked again")
        tokens.forEach { call(it, "logout") }
        val gone = System.currentTimeMillis() + 10_000
        while ((0..n).any { core.game.world.repository.Repository.getPlayerByName("crowdq$it") != null } && System.currentTimeMillis() < gone) Thread.sleep(100)
    }

    /** A login the engine turns away (here a full world) says why at once, and leaves nothing behind. */
    @Test fun aRefusedLoginSaysWhyAtOnce() {
        world("player_cap = 0\n")
        val token = account("crowdfull")
        val t0 = System.currentTimeMillis()
        assertEquals("refused" to "the world is full; try again later", call(token, "login"))
        assertTrue(System.currentTimeMillis() - t0 < 5000, "answered in ${System.currentTimeMillis() - t0} ms")
        assertNull(platform.agent.Agents.get("crowdfull"))
        assertEquals("not_logged_in", call(token, "observe").first)
    }

    /** A character its player's AI plays with no client is logged back in once the world is back from a restart, so
     *  the AI's next call finds it in the world. */
    @Test fun aClientlessCharacterIsBackInTheWorldAfterARestart() {
        world()
        Auth.storageProvider = accounts // where the old world's logout saves the character
        val token = account("crowdride")
        assertEquals("", call(token, "login").first)
        platform.agent.Restart.stopping()
        try {
        assertEquals("" to platform.agent.Restart.MESSAGE, call(token, "observe").let { (c, t) -> c to (JSONValue.parse(t) as Map<*, *>)["message"] })
        // the old world saves the character and goes
        platform.agent.Agents.onGame { platform.agent.Agents.get("crowdride")?.let { platform.agent.Agents.logout(it) } }.get(5, java.util.concurrent.TimeUnit.SECONDS)
        platform.agent.PlayerMcp.clientless.clear()
        val gone = System.currentTimeMillis() + 10_000
        while (!platform.agent.PlayerMcp.awaitGone("crowdride", 200) && System.currentTimeMillis() < gone) Unit
        } finally { platform.agent.Restart.restore() }
        val back = System.currentTimeMillis() + 20_000
        while (call(token, "observe").first.isNotEmpty() && System.currentTimeMillis() < back) Thread.sleep(200)
        assertEquals("", call(token, "observe").first, "in the world again")
        assertTrue(platform.agent.PlayerMcp.headless("crowdride"))
        call(token, "logout")
    }

    /** A character an operator's agent plays (a resident) is logged back in after a restart where it was saved, its key
     *  working again and its events numbered on from where they stopped; its agent's next login with the password is
     *  the same character and key, and a wrong password is still refused. */
    @Test fun anOperatorsAgentRidesARestartWithItsKey() {
        world()
        Auth.storageProvider = accounts
        Auth.authenticator.createAccountWith(core.auth.UserAccountInfo.createDefault().also { it.username = "crowdres"; it.password = "pw-res" })
        val agents = platform.agent.Agents
        fun <T> game(block: () -> T): T = agents.onGame(block).get(10, java.util.concurrent.TimeUnit.SECONDS)
        fun until(what: () -> Boolean) { val end = System.currentTimeMillis() + 20_000; while (!what() && System.currentTimeMillis() < end) Thread.sleep(100) }
        val creds = agents.credentials("crowdres", "pw-res")
        val a = game { agents.login("crowdres", "pw-res", true, creds) }
        val key = platform.agent.AgentKeys.forLogin("crowdres")
        until { a.player?.isPlaying == true }
        a.log.add("before")
        val seq = a.log.last
        platform.agent.Restart.stopping()
        try {
            // the old world saves the character and goes
            game { agents.logout(a) }
            platform.agent.AgentKeys.revoke("crowdres")
            until { platform.agent.PlayerMcp.awaitGone("crowdres", 200) }
        } finally { platform.agent.Restart.restore() }
        until { agents.get("crowdres")?.player?.isPlaying == true }
        val back = agents.get("crowdres")!!
        assertTrue(back !== a, "a new agent, in the world again")
        assertEquals("crowdres", platform.agent.AgentKeys.nameFor(key), "its key works again")
        back.log.add("after")
        assertEquals(listOf("after"), back.log.since(seq).map { it.kind }.filter { it == "before" || it == "after" }, "its since reads on")
        org.junit.jupiter.api.Assertions.assertThrows(java.util.concurrent.ExecutionException::class.java) {
            agents.onGame { agents.login("crowdres", "wrong", true, agents.credentials("crowdres", "wrong")) }.get(10, java.util.concurrent.TimeUnit.SECONDS)
        }
        assertTrue(back === game { agents.login("crowdres", "pw-res", true, agents.credentials("crowdres", "pw-res")) })
        assertEquals(key, platform.agent.AgentKeys.forLogin("crowdres"))
        game { agents.logout(back) }
        platform.agent.AgentKeys.revoke("crowdres")
    }
}
