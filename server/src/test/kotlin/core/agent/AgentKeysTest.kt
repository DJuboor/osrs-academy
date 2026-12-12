package core.agent

import TestUtils
import platform.live.Access
import org.json.simple.JSONValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import platform.agent.AgentKeys
import platform.agent.Mcp
import platform.agent.ToolError
import platform.agent.Tools
class AgentKeysTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** A key acts as its own character: the player argument is filled from it, and naming anyone else is refused. */
    @Test fun keyActsOnlyAsItsCharacter() {
        val key = AgentKeys.issue("Key Tester")
        assertEquals("key_tester", AgentKeys.bind(mapOf("key" to key, "item" to "Logs"), null, true, enforced = false)["player"])
        assertEquals("key_tester", AgentKeys.bind(mapOf("player" to "Key Tester"), key, true, enforced = true)["player"], "the header's key with the same name")
        assertFalse(AgentKeys.bind(mapOf("key" to key), null, true, enforced = false).containsKey("key"), "the key is not passed on to the tool")
        assertThrows(ToolError::class.java) { AgentKeys.bind(mapOf("key" to key, "player" to "someone_else"), null, true, enforced = false) }
        assertThrows(ToolError::class.java) { AgentKeys.bind(mapOf("player" to "someone_else"), key, true, enforced = true) }
        AgentKeys.revoke("key_tester")
    }

    /** A key ends at logout; a second login of the character gets the key it has, and a co-pilot's claim replaces it. */
    @Test fun keyEndsAtLogoutOrReplacement() {
        val first = AgentKeys.forLogin("keyends")
        assertEquals(first, AgentKeys.forLogin("keyends"), "the agent's other session keeps its key")
        val second = AgentKeys.issue("keyends")
        assertNull(AgentKeys.nameFor(first))
        assertEquals("keyends", AgentKeys.nameFor(second))
        assertThrows(ToolError::class.java) { AgentKeys.bind(mapOf("key" to first), null, true, enforced = false) }
        AgentKeys.revoke("keyends")
        assertNull(AgentKeys.nameFor(second))
        // refused as a logged-out player is, so a caller that logs in again on that does so
        val ended = assertThrows(ToolError::class.java) { AgentKeys.bind(mapOf("key" to second, "player" to "keyends"), null, true, enforced = false) }
        assertTrue(ended.message!!.startsWith("keyends is not online; call login first"), ended.message)
    }

    /** A session that ended without a logout (its client gone, its character out of the world) leaves no key behind: the
     *  login that brings the character back gets a new one, and the old key acts as nobody. */
    @Test fun aKeyFromASessionThatEndedWithoutALogoutDiesAtTheNextLogin() {
        val stale = AgentKeys.forLogin("keystale", online = false)
        val fresh = AgentKeys.forLogin("keystale", online = false)
        assertNotEquals(stale, fresh)
        assertNull(AgentKeys.nameFor(stale))
        assertThrows(ToolError::class.java) { AgentKeys.bind(mapOf("key" to stale, "player" to "keystale"), null, true, enforced = true) }
        assertEquals("keystale", AgentKeys.bind(mapOf("key" to fresh), null, true, enforced = true)["player"])
        AgentKeys.revoke("keystale")
    }

    /** Where keys are not required, a call without one answers as before; where they are, a player tool refuses it. Tools that take no
     *  player (prices, world_info, copilot_requests) never need one. */
    @Test fun keyRequiredOnlyWhenSwitchedOn() {
        assertEquals("anyone", AgentKeys.bind(mapOf("player" to "anyone"), null, true, enforced = false)["player"])
        assertThrows(ToolError::class.java) { AgentKeys.bind(mapOf("player" to "anyone"), null, true, enforced = true) }
        assertEquals(mapOf("item" to "Logs"), AgentKeys.bind(mapOf("item" to "Logs"), null, false, enforced = true))
        // an optional player argument left out (lookup, nearest) is fine either way
        assertEquals(mapOf("query" to "logs"), AgentKeys.bind(mapOf("query" to "logs"), null, true, enforced = true))
    }

    /** Over the MCP on an enforcing world: a player tool needs a key, and a key acts as its own character only. On a
     *  world its config runs open, the same call without a key goes through to the tool. */
    @Test fun anAgentsKeyCannotActAsAnotherCharacter() {
        val file = java.io.File.createTempFile("operator", ".token").apply { writeText("s3cret") }
        val (wasFile, wasOpen) = Access.file to Access.open
        Mcp.start(0)
        fun call(tool: String, args: Map<String, Any?>, header: String? = null): String {
            val c = java.net.URL("http://127.0.0.1:${Mcp.port}/mcp").openConnection() as java.net.HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty(Access.TOKEN_HEADER, "s3cret")
            header?.let { c.setRequestProperty(AgentKeys.HEADER, it) }
            c.outputStream.use { it.write(JSONValue.toJSONString(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "tools/call", "params" to mapOf("name" to tool, "arguments" to args))).toByteArray()) }
            val result = (JSONValue.parse(c.inputStream.bufferedReader().readText()) as Map<*, *>)["result"] as Map<*, *>
            return ((result["content"] as List<*>).single() as Map<*, *>)["text"].toString()
        }
        val mine = AgentKeys.issue("keymine")
        AgentKeys.issue("keyother")
        try {
            Access.file = { file }; Access.open = { false }
            assertTrue(AgentKeys.enforced)
            assertTrue(call("bank", mapOf("player" to "keyother")).startsWith("this world takes the character from your login key"))
            assertEquals("this key acts as keymine, not keyother", call("bank", mapOf("player" to "keyother", "key" to mine)))
            assertEquals("this key acts as keymine, not keyother", call("bank", mapOf("player" to "keyother"), header = mine))
            assertTrue(call("bank", mapOf("key" to "0".repeat(48))).contains("is not online; call login first"))
            // its own character: the call reaches the tool (which finds no such player online in this test)
            assertEquals("keymine is not online; call login first", call("bank", mapOf("key" to mine)))
            Access.open = { true }
            assertFalse(AgentKeys.enforced)
            assertEquals("keyother is not online; call login first", call("bank", mapOf("player" to "keyother")), "an open world answers as before")
        } finally { Access.file = wasFile; Access.open = wasOpen; file.delete(); AgentKeys.revoke("keymine"); AgentKeys.revoke("keyother") }
    }
}
