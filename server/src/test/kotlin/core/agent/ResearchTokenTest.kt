package core.agent

import TestUtils
import org.json.simple.JSONValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.AgentKeys
import platform.agent.Mcp
import platform.live.Access
import platform.live.Live

/** The research token (the RL fight server's and the arena's) reaches the environment's tools and nothing else of the operator's. */
class ResearchTokenTest {
    companion object {
        init { TestUtils.preTestSetup() }
        val served: Unit by lazy { Live.register(); Mcp.start(0) }
    }

    private fun post(path: String, token: String?, body: String): Pair<Int, String> {
        val c = java.net.URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as java.net.HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json")
        token?.let { c.setRequestProperty(Access.TOKEN_HEADER, it) }
        c.outputStream.use { it.write(body.toByteArray()) }
        return c.responseCode to ((if (c.responseCode < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "")
    }

    /** A tools/call: its HTTP status, and the tool's text or the JSON-RPC error's message. */
    private fun call(token: String?, tool: String, args: Map<String, Any?> = emptyMap()): Pair<Int, String> {
        val (status, text) = post("/mcp", token, JSONValue.toJSONString(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "tools/call", "params" to mapOf("name" to tool, "arguments" to args))))
        val out = JSONValue.parse(text) as? Map<*, *> ?: return status to text
        val said = (out["error"] as? Map<*, *>)?.get("message") ?: (((out["result"] as? Map<*, *>)?.get("content") as? List<*>)?.single() as? Map<*, *>)?.get("text")
        return status to said.toString()
    }

    private fun get(path: String, token: String): Int {
        val c = java.net.URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as java.net.HttpURLConnection
        c.setRequestProperty(Access.TOKEN_HEADER, token)
        return c.responseCode
    }

    @Test fun theResearchTokenReachesOnlyTheEnvironmentsTools() {
        served
        val dir = java.nio.file.Files.createTempDirectory("research-token").toFile()
        val (op, re) = java.io.File(dir, "operator.token").apply { writeText("op-s3cret\n") } to java.io.File(dir, "research.token").apply { writeText("re-s3cret\n") }
        val was = Triple(Access.file, Access.researchFile, Access.open)
        val key = AgentKeys.issue("research_other")
        // work the routes hand the game thread is run meanwhile, as the tick would
        val done = java.util.concurrent.atomic.AtomicBoolean()
        val ticks = Thread { while (!done.get()) { platform.agent.Agents.tick(); Thread.sleep(10) } }.apply { isDaemon = true; start() }
        try {
            Access.file = { op }; Access.researchFile = { re }; Access.open = { false }
            assertEquals("re-s3cret", Access.research())

            // Given the research token: env_info answers, and /env/step lets it through to the step (which asks for its player)
            val (infoStatus, info) = call("re-s3cret", "env_info")
            assertEquals(200, infoStatus)
            assertTrue((JSONValue.parse(info) as Map<*, *>)["mode"] == "realtime", info)
            assertEquals(400 to "act needs a player", post("/env/step", "re-s3cret", "{}"))

            // Then a fixture, a login, reading a player and every other tool are refused, as is listing them
            for ((tool, args) in listOf("setup" to mapOf("player" to "research_other"), "login" to mapOf("username" to "research_other", "password" to "x"),
                                        "observe" to mapOf("player" to "research_other"), "bank" to mapOf("key" to key), "env_fork" to emptyMap())) {
                val (status, said) = call("re-s3cret", tool, args)
                assertEquals(403, status, tool)
                assertTrue(said.startsWith("the research token reaches only env_info"), "$tool: $said")
            }
            assertEquals(403, post("/mcp", "re-s3cret", """{"jsonrpc":"2.0","id":1,"method":"tools/list"}""").first)
            // env_step's action form (any tool, on a lockstep world) and env_reset of a character not the arena's
            assertEquals(403, call("re-s3cret", "env_step", mapOf("player" to "research_other", "action" to mapOf("name" to "setup"))).first)
            assertTrue(call("re-s3cret", "env_reset", mapOf("player" to "research_other", "task" to "duel_macro_mixed")).second.contains("arena's own duellists"))
            // a walking tool only with the character's own key: then the key decides whom it acts as, as for the operator
            assertEquals("this key acts as research_other, not someone", call("re-s3cret", "observe", mapOf("player" to "someone", "key" to key)).second)
            // and no operator route answers it
            assertEquals(401, get("/api/chat", "re-s3cret"))

            // While the operator token still reaches all of it: the tools (their own answers, not a refusal) and the routes
            assertEquals(200, call("op-s3cret", "env_info").first)
            for (tool in listOf("setup", "observe")) {
                val (status, said) = call("op-s3cret", tool, mapOf("player" to "research_other", "key" to key))
                assertEquals(200, status, tool)
                assertFalse(said.startsWith("the research token"), "$tool: $said")
            }
            assertEquals(200, get("/api/chat", "op-s3cret"))
            assertEquals(400 to "act needs a player", post("/env/step", "op-s3cret", "{}"))
            // and a stranger reaches neither
            assertEquals(401, post("/env/step", "guess", "{}").first)
            assertEquals(401, call("guess", "env_info").first)
        } finally {
            Access.file = was.first; Access.researchFile = was.second; Access.open = was.third
            done.set(true); ticks.join()
            AgentKeys.revoke("research_other"); dir.deleteRecursively()
        }
    }
}
