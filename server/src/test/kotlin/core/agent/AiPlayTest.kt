package core.agent

import content.system.groupfinder.GroupFinder
import core.game.system.command.PlayerCommands
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.agent.AiPlay
import platform.agent.Mcp
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** With ai_play = false the world answers 404 to every way a player's AI comes in, and to nothing else, and players
 *  read of no AI play: the world's fighters are trained bots. */
class AiPlayTest {
    @AfterEach fun on() { AiPlay.off = { false } }

    /** What players must not read while AI play is off (the website's test has the same list). */
    private val words = Regex("""\bAIs?\b|co-?pilot|\bagents?\b|\bMCP\b|\bClaude\b|ChatGPT|language model""", RegexOption.IGNORE_CASE)

    private fun code(path: String, method: String = "GET", bearer: Boolean = false): Int {
        val c = URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        if (bearer) c.setRequestProperty("Authorization", "Bearer abc")
        if (method == "POST") { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write("{}".toByteArray()) } }
        return c.responseCode.also { c.disconnect() }
    }

    @Test fun theAiRoutesAreRefusedAndNothingElse() {
        // Given routes of this test's own under AI play's paths and beside them (Mcp is one server for the run)
        Mcp.start(0)
        val ai = listOf("/connect/aiplay-test", "/api/devices/aiplay-test", "/authorize/aiplay-test")
        for (p in ai + listOf("/api/login-token/aiplay-test", "/api/aiplay-test"))
            Mcp.context(p) { ex -> ex.sendResponseHeaders(200, -1); ex.close() }
        // When AI play is off, then only AI play's are refused, a player's bearer on /mcp too
        AiPlay.off = { true }
        for (p in ai) assertEquals(404, code(p), p)
        assertEquals(404, code("/mcp", "POST", bearer = true))
        assertEquals(200, code("/api/login-token/aiplay-test"))
        assertEquals(200, code("/api/aiplay-test"))
        assertTrue(code("/mcp", "POST") != 404) // the world's own services keep /mcp
        // When it is on again, everything answers as before
        AiPlay.off = { false }
        for (p in ai) assertEquals(200, code(p), p)
    }

    @Test fun thePathsCoverWhatIsUnderThem() {
        assertTrue(AiPlay.aiPath("/api/copilot/panel"))
        assertTrue(AiPlay.aiPath("/api/agents/mine/stop"))
        assertTrue(AiPlay.aiPath("/.well-known/oauth-protected-resource/mcp"))
        assertFalse(AiPlay.aiPath("/api/characters"))
        assertFalse(AiPlay.aiPath("/api/devicesx"))
        assertFalse(AiPlay.aiPath("/tokenx"))
    }

    @Test fun playersReadNoAiPlayWhileItIsOff() {
        AiPlay.off = { true }
        // the "Your AI" commands are never registered
        PlayerCommands.register("aiplay-test", "/aiplay-test", "a test's", AiPlay.GROUP) { _, _ -> }
        assertFalse(PlayerCommands.known("/aiplay-test"))
        // the Group Finder's kinds as the window shows them, but co-pilots (none can play here)
        val labels = GroupFinder.Kind.values().filter { it != GroupFinder.Kind.COPILOT }.map { it.label } + AiPlay.shown("RL agent")
        assertEquals(emptyList<String>(), labels.filter { words.containsMatchIn(it) })
        assertEquals("Trained bots", GroupFinder.Kind.RL.label)
        AiPlay.off = { false }
        assertEquals("RL agents", GroupFinder.Kind.RL.label)
    }

    /** The Group Finder's player-facing lines name the trained fighters only through AiPlay.shown: a new line that
     *  writes "RL agent" itself fails here. */
    @Test fun theGroupFinderSaysRlAgentOnlyThroughShown() {
        for (f in File("src/main/content/system/groupfinder").listFiles()!!.filter { it.extension == "kt" }) {
            f.readLines().forEachIndexed { i, line ->
                if (line.trim().let { it.startsWith("*") || it.startsWith("/**") }) return@forEachIndexed
                val code = line.substringBefore("//").replace(Regex("""/\*.*?\*/"""), "")
                val bare = code.replace("AiPlay.shown(\"RL agent\")", "").replace("RL(\"RL agents\")", "")
                assertFalse(bare.contains("\"RL agent") || bare.contains("RL agent,"), "${f.name}:${i + 1}: $line")
            }
        }
    }
}
