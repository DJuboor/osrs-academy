package core.agent

import TestUtils
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.accounts.LoginTokens
import platform.accounts.McpTokens
import platform.agent.Agents
import platform.agent.Mcp
import platform.agent.Waits
import platform.live.Access
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.sql.DriverManager
import java.time.Duration
import java.util.concurrent.CompletableFuture

/** Players' AIs waiting on the game hold no HTTP thread (platform.agent.Waits): far more wait at once than the layer has
 *  threads, and other calls still answer meanwhile. */
class PlayerMcpScaleTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val db = File.createTempFile("mcpscale", ".db").also { it.deleteOnExit() }
    private val operator = File.createTempFile("operator", ".token").apply { writeText("s3cret"); deleteOnExit() }
    @Volatile private var ticking = true
    private val ticker = Thread { while (ticking) { Agents.tick(); Thread.sleep(20) } }
    private val http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(10)).build()

    init {
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Access.file = { operator }; Access.open = { false }
        // a request has two seconds to arrive: a parked answer comes later than that and must still arrive
        System.setProperty("sun.net.httpserver.maxReqTime", "2")
        Mcp.start(0, threads = 8)
        ticker.start()
    }

    @AfterEach fun off() { ticking = false; ticker.join(); LoginTokens.connect = null; db.delete() }

    private fun call(token: String, tool: String, args: Map<String, Any?> = emptyMap()): CompletableFuture<HttpResponse<String>> =
        http.sendAsync(HttpRequest.newBuilder(URI.create("http://127.0.0.1:${Mcp.port}/mcp")).timeout(Duration.ofSeconds(30))
            .header("Authorization", "Bearer $token").header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(JSONValue.toJSONString(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "tools/call",
                "params" to mapOf("name" to tool, "arguments" to args))))).build(), HttpResponse.BodyHandlers.ofString())

    private fun structured(r: HttpResponse<String>) = ((JSONValue.parse(r.body()) as Map<*, *>)["result"] as Map<*, *>)["structuredContent"] as Map<*, *>

    @Test fun farMoreWaitersThanThreadsAndCallsStillAnswer() {
        // Given 100 accounts' AIs, each with its two calls a character waiting for its player (copilot_wait, 15 s) on 8 threads.
        // A wait outlasts parking all 200: on a loaded test host a batch of 20 took up to 0.6 s to park, and 4 s waits
        // ended before the last batch parked (the gate, 2026-12-10)
        val tokens = (0 until 100).map { McpTokens.issue("scale$it", "")!! }
        val waits = ArrayList<CompletableFuture<HttpResponse<String>>>()
        val started = System.currentTimeMillis()
        val parked = ArrayList<String>()
        for (batch in tokens.chunked(10)) {
            for (t in batch) repeat(2) { waits.add(call(t, "copilot_wait", mapOf("maxSeconds" to 15))) }
            val until = System.currentTimeMillis() + 5000
            while (Waits.size() < waits.size && System.currentTimeMillis() < until) Thread.sleep(10)
            parked.add("${Waits.size()}/${waits.size} at ${System.currentTimeMillis() - started} ms")
        }
        assertEquals(200, Waits.size(), "every wait parked: $parked; answered already ${waits.count { it.isDone }}, the first: " +
            waits.firstOrNull { it.isDone }?.handle { r, e -> r?.let { "${it.statusCode()} ${it.body().take(300)}" } ?: "$e" }?.get())
        // When another AI calls while they all wait
        val t0 = System.currentTimeMillis()
        val tasks = call(McpTokens.issue("scaleother", "")!!, "fight_tasks").get()
        val answered = System.currentTimeMillis() - t0
        // Then it answers at once, and every waiter answers when its wait ends (later than a request may take to arrive)
        assertEquals(200, tasks.statusCode())
        assertTrue("tasks" in structured(tasks), tasks.body())
        assertTrue(answered < 2000, "answered in $answered ms")
        val done = waits.map { it.get() }
        assertTrue(done.all { it.statusCode() == 200 && structured(it)["state"] == "none" }, done.firstOrNull { it.statusCode() != 200 }?.body())
        assertTrue(System.currentTimeMillis() - started >= 15_000)
        assertEquals(0, Waits.size())
    }
}
