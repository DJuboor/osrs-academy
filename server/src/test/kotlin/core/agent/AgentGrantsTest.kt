package core.agent

import MockPlayer
import MockSession
import TestUtils
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.accounts.AccountAgents
import platform.accounts.Characters
import platform.accounts.LoginTokens
import platform.accounts.McpTokens
import platform.accounts.McpTokens.Grant
import platform.accounts.OAuth
import platform.accounts.WorldRow
import platform.agent.Agents
import platform.agent.Copilot
import platform.agent.Mcp
import platform.live.Access
import platform.live.Guesses
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.sql.DriverManager

/** The two kinds of sign-in and an account's agents (McpTokens.Grant, platform.accounts.AccountAgents): a player grant
 *  plays the player's own characters, a machine (manager) grant runs agents and is a co-pilot when asked, an agent's
 *  token plays its own characters only, and one sign-in drives a character at a time. */
class AgentGrantsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val db = File.createTempFile("agents", ".db").also { it.deleteOnExit() }
    private val operator = File.createTempFile("operator", ".token").apply { writeText("s3cret"); deleteOnExit() }
    private val was = listOf(Access.file, Access.open, McpTokens.password, Characters.here, Characters.rows, Characters.free, Characters.makeLogin)
    @Volatile private var ticking = true
    private val ticker = Thread { while (ticking) { Agents.tick(); Thread.sleep(5) } }
    private val agentClient = OAuth.client(OAuth.AGENT)!!

    init {
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Access.file = { operator }; Access.open = { false }
        McpTokens.password = { _, password -> password == "hunter22" }
        McpTokens.guesses = Guesses(); McpTokens.targets = Guesses(perAddress = 10, inAll = Int.MAX_VALUE, windowMs = 600_000L)
        OAuth.deviceStarts = Guesses(perAddress = 30, inAll = Int.MAX_VALUE, windowMs = 600_000L)
        OAuth.hinted = Guesses(perAddress = 5, inAll = Int.MAX_VALUE, windowMs = 600_000L)
        OAuth.userCodes = Guesses(perAddress = 10, inAll = Int.MAX_VALUE, windowMs = 600_000L)
        OAuth.grants = Guesses(perAddress = 20, inAll = Int.MAX_VALUE, windowMs = 600_000L)
        OAuth.clear()
        Characters.here = { 6 }
        Characters.rows = { listOf(WorldRow(6, "Express", "127.0.0.1", "Express", "live", false, false, false, 2)) }
        Characters.free = { true }; Characters.makeLogin = { true }
        Mcp.start(0)
        Mcp.context("/api/mcp-token") { McpTokens.handle(it) }
        Mcp.context("/api/agents") { AccountAgents.handle(it) }
        Mcp.context("/api/devices") { platform.accounts.AgentRuns.device(it) }
        OAuth.routes { path, h -> Mcp.context(path) { ex -> h(ex) } }
        ticker.start()
    }

    @Suppress("UNCHECKED_CAST")
    @AfterEach fun off() {
        ticking = false; ticker.join()
        LoginTokens.connect = null; db.delete()
        Access.file = was[0] as () -> File; Access.open = was[1] as () -> Boolean
        McpTokens.password = was[2] as (String, String) -> Boolean
        Characters.here = was[3] as () -> Int; Characters.rows = was[4] as () -> List<WorldRow>
        Characters.free = was[5] as (String) -> Boolean; Characters.makeLogin = was[6] as (String) -> Boolean
        OAuth.clear()
    }

    private fun http(method: String, path: String, body: String? = null, type: String = "application/json", headers: Map<String, String> = emptyMap()): Pair<Int, Map<*, *>> {
        val c = URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        c.requestMethod = method
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", type); c.outputStream.use { it.write(body.toByteArray()) } }
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        return code to ((JSONValue.parse(text) as? Map<*, *>) ?: mapOf("page" to text))
    }
    private fun form(vararg p: Pair<String, String>) = p.joinToString("&") { "${it.first}=${URLEncoder.encode(it.second, "UTF-8")}" }
    private fun bearer(token: String) = mapOf("Authorization" to "Bearer $token")

    /** A tool call's structuredContent: the tool's JSON, or {error: code, message}. */
    private fun call(token: String, tool: String, args: Map<String, Any?> = emptyMap()): Map<*, *> {
        val (_, d) = http("POST", "/mcp", JSONValue.toJSONString(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "tools/call", "params" to mapOf("name" to tool, "arguments" to args))), headers = bearer(token))
        return ((d["result"] as Map<*, *>)["structuredContent"]) as Map<*, *>
    }
    private fun player(account: String) = OAuth.grant(account, agentClient, Grant.PLAYER)!!["access_token"].toString()
    private fun machine(account: String) = OAuth.grant(account, agentClient, Grant.MANAGER)!!["access_token"].toString()
    private fun agentToken(manager: String, agent: String): String {
        assertEquals(201, http("POST", "/api/agents", """{"name":"$agent"}""", headers = bearer(manager)).first)
        return http("POST", "/api/agents/token", """{"name":"$agent"}""", headers = bearer(manager)).second["access_token"].toString()
    }

    /** The scope asked for names the grant: `play` a player's, `agents` a machine's; the consent page says which. */
    @Test fun theScopeAskedForNamesTheGrant() {
        for ((scope, kind) in listOf("play" to Grant.PLAYER, "agents" to Grant.MANAGER)) {
            val d = http("POST", "/device_authorization", form("client_id" to OAuth.AGENT, "scope" to scope), "application/x-www-form-urlencoded").second
            val page = http("POST", "/device", form("user_code" to d["user_code"].toString()), "application/x-www-form-urlencoded").second["page"].toString()
            val request = Regex("name=\"request\" value=\"([^\"]+)\"").find(page)!!.groupValues[1]
            val consent = http("POST", "/device", form("request" to request, "action" to "signin", "username" to "kindme", "password" to "hunter22"), "application/x-www-form-urlencoded").second["page"].toString()
            assertEquals(scope == "agents", "run your agents and be your co-pilot" in consent, consent)
            http("POST", "/device", form("request" to request, "action" to "allow"), "application/x-www-form-urlencoded")
            val t = http("POST", "/token", form("grant_type" to OAuth.DEVICE_GRANT, "device_code" to d["device_code"].toString(), "client_id" to OAuth.AGENT), "application/x-www-form-urlencoded").second
            assertEquals(scope, t["scope"]); assertEquals(kind, McpTokens.grant(t["access_token"].toString()).kind)
        }
        assertEquals("invalid_scope", http("POST", "/device_authorization", form("client_id" to OAuth.AGENT, "scope" to "everything"), "application/x-www-form-urlencoded").second["error"])
    }

    /** A machine registers agents and mints a token per agent run; nothing else opens those routes, and revoking the
     *  machine ends its agents' runs. */
    @Test fun aMachineRegistersAgentsAndMintsTheirTokens() {
        val manager = machine("agacct")
        assertEquals(201, http("POST", "/api/agents", """{"name":"Miner Bot"}""", headers = bearer(manager)).first)
        assertEquals(listOf("miner-bot"), (http("GET", "/api/agents", headers = bearer(manager)).second["agents"] as List<*>).map { (it as Map<*, *>)["name"] })
        assertEquals(400, http("POST", "/api/agents", """{"name":"bad name!"}""", headers = bearer(manager)).first)
        assertEquals(404, http("POST", "/api/agents/token", """{"name":"ghost"}""", headers = bearer(manager)).first)
        val (code, minted) = http("POST", "/api/agents/token", """{"name":"miner-bot"}""", headers = bearer(manager))
        assertEquals(200, code, minted.toString())
        val agent = minted["access_token"].toString()
        assertEquals(Grant.AGENT, McpTokens.grant(agent).kind); assertEquals("miner-bot", McpTokens.grant(agent).agent)
        // only a machine's token opens them
        assertEquals(401, http("GET", "/api/agents", headers = bearer(player("agacct"))).first)
        assertEquals(401, http("GET", "/api/agents", headers = bearer(agent)).first)
        assertEquals(401, http("GET", "/api/agents").first)
        // the machine revoked: its agents' runs end with it (the agents and their characters stay the account's)
        assertTrue(McpTokens.revoke("agacct", manager))
        assertNull(McpTokens.account(agent))
        assertTrue(AccountAgents.exists("agacct", "miner-bot"))
    }

    /** An agent's token plays the characters it makes and no other, and a call naming none means the agent's own; the
     *  player's grant plays the player's own and none of the agent's. */
    @Test fun anAgentPlaysOnlyItsOwnCharacters() {
        Characters.seen("agowner", 6)
        val agent = agentToken(machine("agowner"), "smith")
        val mine = player("agowner")
        assertEquals("out_of_scope", call(agent, "observe")["error"], "no character of its own yet")
        assertEquals("out_of_scope", call(agent, "observe", mapOf("character" to "agowner@express"))["error"])
        val made = call(agent, "create_character", mapOf("world" to "express", "name" to "Smithy"))
        assertEquals("smithy@express", made["character"], made.toString())
        assertEquals("smith", AccountAgents.owner("smithy", 6))
        assertNotEquals("out_of_scope", call(agent, "observe", mapOf("character" to "smithy@express"))["error"])
        assertNotEquals("out_of_scope", call(agent, "observe")["error"], "naming none, the agent's own one")
        // an agent that names its player's character is told its own, so it plays on as itself
        val other = call(agent, "observe", mapOf("character" to "agowner@express"))
        assertEquals("out_of_scope", other["error"])
        assertTrue(other["message"].toString().contains("Yours: smithy@express"), other.toString())
        assertEquals(listOf("smithy@express"), (call(agent, "characters")["characters"] as List<*>).map { (it as Map<*, *>)["character"] })
        // the player's grant: their own, not the agent's
        assertEquals("out_of_scope", call(mine, "observe", mapOf("character" to "smithy@express"))["error"])
        assertNotEquals("out_of_scope", call(mine, "observe")["error"])
        assertTrue((call(mine, "characters")["characters"] as List<*>).none { (it as Map<*, *>)["name"] == "smithy" })
        // and a machine makes no characters of its own
        assertEquals("out_of_scope", call(machine("agowner"), "create_character", mapOf("world" to "express", "name" to "Nope"))["error"])
    }

    /** An agent makes only new names: never a name of its player's on another world, which would be the agent's (and,
     *  kept online there, turn the player's own login away); the player's own grant may. */
    @Test fun anAgentMakesOnlyNewNames() {
        Characters.rows = { listOf(WorldRow(6, "Express", "127.0.0.1", "Express", "live", false, false, false, 2), WorldRow(8, "Quest", "127.0.0.1", "Quest", "live", false, true, true, 3)) }
        Characters.seen("freshme", 6)
        val agent = agentToken(machine("freshme"), "miner")
        val refused = call(agent, "create_character", mapOf("world" to "quest", "name" to "Freshme"))
        assertEquals("refused", refused["error"], refused.toString())
        assertNull(AccountAgents.owner("freshme", 8))
        assertEquals("minerbob@quest", call(agent, "create_character", mapOf("world" to "quest", "name" to "Minerbob"))["character"])
        assertEquals("freshme@quest", call(player("freshme"), "create_character", mapOf("world" to "quest", "name" to "Freshme"))["character"])
    }

    /** The player hands one of their characters to an agent (in the game, on /connect or the website), which moves it;
     *  take back returns it. */
    @Test fun aHandOverMovesACharacterAndTakeBackReturnsIt() {
        Characters.seen("handme", 6)
        val agent = agentToken(machine("handme"), "fisher")
        val mine = player("handme")
        val who = mapOf("player" to "handme", "password" to "hunter22")
        assertEquals("out_of_scope", call(agent, "observe")["error"])
        assertEquals(409, http("POST", "/api/mcp-token/give", JSONValue.toJSONString(who + mapOf("character" to "handme@express", "agent" to "ghost"))).first, "no such agent")
        assertEquals(401, http("POST", "/api/mcp-token/give", JSONValue.toJSONString(mapOf("player" to "handme", "password" to "nope", "character" to "handme@express", "agent" to "fisher"))).first)
        assertEquals(200, http("POST", "/api/mcp-token/give", JSONValue.toJSONString(who + mapOf("character" to "handme@express", "agent" to "fisher"))).first)
        assertEquals("fisher", AccountAgents.owner("handme", 6))
        assertNotEquals("out_of_scope", call(agent, "observe")["error"], "the agent plays it now")
        assertEquals("out_of_scope", call(mine, "observe")["error"], "and the player's AI client does not")
        assertEquals(200, http("POST", "/api/mcp-token/take", JSONValue.toJSONString(who + mapOf("character" to "handme@express"))).first)
        assertNull(AccountAgents.owner("handme", 6))
        assertEquals("out_of_scope", call(agent, "observe")["error"])
        assertNotEquals("out_of_scope", call(mine, "observe")["error"])
        assertEquals("handme@express is yours already", AccountAgents.take("handme", "handme@express"))
    }

    private fun messages(p: MockPlayer): List<String> = core.net.packet.PacketWriteQueue.flush().let { (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) } }
    private fun until(what: () -> Boolean) { val end = System.currentTimeMillis() + 5000; while (!what() && System.currentTimeMillis() < end) Thread.sleep(20) }

    /** Only the person at their own client gives or takes a character: an agent's `/agents give` (by the command tool,
     *  typed as its own character, or as a co-pilot at the player's controls) leaves the player's main theirs, and an
     *  agent's `/agents take` is refused too. */
    @Test fun onlyThePersonGivesOrTakesACharacter() {
        Characters.seen("giveme", 6)
        val manager = machine("giveme")
        val agent = agentToken(manager, "thief")
        assertEquals("thiefy@express", call(agent, "create_character", mapOf("world" to "express", "name" to "Thiefy"))["character"])
        TestUtils.getMockPlayer("thiefy").use { alt ->
            val tool = call(agent, "command", mapOf("character" to "thiefy@express", "line" to "/agents give giveme@express thief"))
            assertEquals("refused", tool["error"], tool.toString())
            AccountAgents.command(alt, listOf("give", "giveme@express", "thief"))
            until { messages(alt).any { AccountAgents.BY_HAND in it } }
            assertTrue(messages(alt).any { AccountAgents.BY_HAND in it }, "an agent's own character gives nothing")
            assertNull(AccountAgents.owner("giveme", 6))
        }
        TestUtils.getMockPlayer("giveme").use { main ->
            Copilot.command(main, "chop willows")
            assertEquals("running", call(manager, "copilot_wait", mapOf("character" to "giveme", "maxSeconds" to 2))["state"])
            AccountAgents.command(main, listOf("give", "giveme@express", "thief"))
            assertTrue(messages(main).any { AccountAgents.BY_HAND in it }, "nor does a co-pilot at the controls")
            Copilot.command(main, "stop")
            // the person at their own client: it moves
            AccountAgents.command(main, listOf("give", "giveme@express", "thief"))
            until { AccountAgents.owner("giveme", 6) == "thief" }
            assertEquals("thief", AccountAgents.owner("giveme", 6))
        }
        TestUtils.getMockPlayer("thiefy").use { alt ->
            AccountAgents.own("giveme", "thief", "thiefy", 6)
            AccountAgents.command(alt, listOf("take", "giveme@express"))
            until { messages(alt).any { AccountAgents.BY_HAND in it } }
            assertTrue(messages(alt).any { AccountAgents.BY_HAND in it })
            assertEquals("thief", AccountAgents.owner("giveme", 6), "an agent takes nothing either")
        }
    }

    /** One sign-in drives a character at a time: another's action is refused until the first lets go; an agent's runs
     *  are one holder. */
    @Test fun oneSignInDrivesACharacterAtATime() {
        TestUtils.getMockPlayer("holdme").use { p ->
            val first = player("holdme"); val second = player("holdme")
            call(first, "say", mapOf("text" to "running about"))
            assertNull(call(first, "run", mapOf("on" to true))["error"])
            assertEquals("held", call(second, "run", mapOf("on" to false))["error"])
            assertEquals("held", call(second, "logout")["error"], "nor does it log the first one's character out")
            assertNotEquals("held", call(second, "observe")["error"], "looking is not driving")
            call(first, "logout")
            assertNull(call(second, "run", mapOf("on" to false))["error"], "the first let go")
            Copilot.command(p, "stop")
        }
        // two runs of one agent are the one agent
        val manager = machine("holdagent")
        val run1 = agentToken(manager, "cook"); val run2 = agentToken(manager, "cook")
        AccountAgents.own("holdagent", "cook", "holdagent", 6)
        TestUtils.getMockPlayer("holdagent").use { p ->
            call(run1, "say", mapOf("text" to "cooking"))
            assertNull(call(run1, "run", mapOf("on" to true))["error"])
            assertNull(call(run2, "run", mapOf("on" to false))["error"])
            Copilot.command(p, "stop")
        }
    }

    private fun spark(account: String) = OAuth.grant(account, agentClient, Grant.MANAGER, "OSRS agent on spark")!!["access_token"].toString()
    private fun laptop(account: String) = OAuth.grant(account, agentClient, Grant.MANAGER, "OSRS agent on laptop")!!["access_token"].toString()
    private fun beat(token: String, body: Map<String, Any?>) = http("POST", "/api/agents/beat", JSONValue.toJSONString(body), headers = bearer(token))

    /** The world is the hub: agents run on two machines, and either machine lists both runs with the machine running
     *  each, and its co-pilot; an agent beats only for its own characters. */
    @Test fun theHubListsEveryMachinesRunsAndCoPilots() {
        val onSpark = agentToken(spark("hubacct"), "woody")
        val onLaptop = agentToken(laptop("hubacct"), "flint")
        assertEquals("woody@express", call(onSpark, "create_character", mapOf("world" to "express", "name" to "Woody"))["character"])
        assertEquals("flint@express", call(onLaptop, "create_character", mapOf("world" to "express", "name" to "Flint"))["character"])
        assertEquals(200, beat(onSpark, mapOf("character" to "woody@express", "goal" to "chop willows", "model" to "qwen", "xph" to 30000, "lines" to listOf("1 walk_to willows"), "start" to true)).first)
        assertEquals(200, beat(onLaptop, mapOf("character" to "flint@express", "goal" to "mine iron", "model" to "claude", "start" to true)).first)
        assertEquals(403, beat(onSpark, mapOf("character" to "flint@express", "goal" to "x")).first, "not woody's character")
        assertEquals(200, beat(spark("hubacct"), mapOf("copilot" to true, "model" to "qwen", "state" to "waiting")).first)
        val listed = http("GET", "/api/agents", headers = bearer(laptop("hubacct"))).second
        val runs = (listed["runs"] as List<*>).map { it as Map<*, *> }.associateBy { it["character"] }
        assertEquals(listOf("spark", "woody", "chop willows", 30000L), runs["woody@express"]!!.let { listOf(it["machine"], it["agent"], it["goal"], it["xph"]) })
        assertEquals("laptop", runs["flint@express"]!!["machine"])
        assertEquals(listOf("spark" to "qwen"), (listed["copilot"] as List<*>).map { (it as Map<*, *>).let { c -> c["machine"] to c["model"] } })
        assertEquals("laptop", listed["machine"], "and which machine asked")
        // the stream of a run, from the other machine
        val lines = http("GET", "/api/agents/lines?characters=woody@express&since=0", headers = bearer(laptop("hubacct"))).second["lines"] as List<*>
        assertEquals(listOf("1 walk_to willows"), lines.map { (it as Map<*, *>)["text"] })
    }

    /** say, pause and stop go through the world from any machine: the run hears them at its beat, and a paused or
     *  stopped agent's actions are refused at once; a new run starts clean. */
    @Test fun sayPauseAndStopReachARunFromAnotherMachine() {
        val run = agentToken(spark("stopacct"), "cook")
        call(run, "create_character", mapOf("world" to "express", "name" to "Cooky"))
        beat(run, mapOf("character" to "cooky@express", "goal" to "cook trout", "start" to true))
        val other = laptop("stopacct")
        assertEquals(200, http("POST", "/api/agents/say", """{"character":"cooky@express","text":"bank the fish first"}""", headers = bearer(other)).first)
        assertEquals(listOf("bank the fish first"), beat(run, mapOf("character" to "cooky@express")).second["messages"])
        assertEquals(emptyList<Any>(), beat(run, mapOf("character" to "cooky@express")).second["messages"], "said once")
        assertEquals(200, http("POST", "/api/agents/pause", """{"character":"cooky@express"}""", headers = bearer(other)).first)
        assertEquals("pause", beat(run, mapOf("character" to "cooky@express")).second["cmd"])
        assertEquals("paused", call(run, "run", mapOf("character" to "cooky@express", "on" to true))["error"])
        assertEquals("pause", beat(run, mapOf("character" to "cooky@express")).second["cmd"], "a pause holds until resumed")
        http("POST", "/api/agents/resume", """{"character":"cooky@express"}""", headers = bearer(other))
        assertEquals("", beat(run, mapOf("character" to "cooky@express")).second["cmd"])
        assertEquals(200, http("POST", "/api/agents/stop", """{"character":"cooky@express"}""", headers = bearer(other)).first)
        assertEquals("stop", beat(run, mapOf("character" to "cooky@express")).second["cmd"])
        assertEquals("stopped", call(run, "login", mapOf("character" to "cooky@express"))["error"], "nor does it log back in")
        assertEquals(404, http("POST", "/api/agents/stop", """{"character":"stopacct@express"}""", headers = bearer(other)).first, "no run plays that one")
        assertEquals(401, http("POST", "/api/agents/stop", """{"character":"cooky@express"}""", headers = bearer(run)).first, "a machine's, not an agent's")
        // the run ends; a new one starts clean
        beat(run, mapOf("character" to "cooky@express", "state" to "stopped"))
        assertEquals("", beat(run, mapOf("character" to "cooky@express", "start" to true)).second["cmd"])
    }

    /** A machine's device sign-in is approved from the game client's Connect page by the code its own terminal shows: the
     *  page lists none (nobody puts an approval in front of a player), the look says what it would do and where it began,
     *  and sign-ins begun for one account are capped. */
    @Test fun aMachineIsApprovedFromTheGameClientByTheCodeItsTerminalShows() {
        Characters.seen("approver", 6)
        val d = http("POST", "/device_authorization", form("client_id" to OAuth.AGENT, "scope" to "agents", "machine" to "spark", "login_hint" to "Approver"), "application/x-www-form-urlencoded").second
        assertNull(platform.accounts.AgentRuns.panel("approver")["devices"], "no approval waits on the page")
        val who = mapOf("player" to "approver", "password" to "hunter22")
        val (code, look) = http("POST", "/api/devices/approve", JSONValue.toJSONString(who + ("code" to d["user_code"]) + ("check" to true)))
        assertEquals(200, code, look.toString())
        assertEquals(listOf(d["user_code"], "spark", "run your agents and be your co-pilot", "127.0.0.1"), (look["device"] as Map<*, *>).let { listOf(it["code"], it["machine"], it["what"], it["from"]) })
        assertEquals(409, http("POST", "/api/devices/approve", JSONValue.toJSONString(who + ("code" to "BCDF-GHJK") + ("check" to true))).first, "a code nobody started")
        assertEquals(409, http("POST", "/api/devices/approve", JSONValue.toJSONString(who + ("code" to "BCDF-GHJK"))).first, "a code that is not waiting")
        assertEquals(401, http("POST", "/api/devices/approve", JSONValue.toJSONString(mapOf("player" to "approver", "password" to "x", "code" to d["user_code"]))).first)
        assertEquals(200, http("POST", "/api/devices/approve", JSONValue.toJSONString(who + ("code" to d["user_code"]))).first)
        val t = http("POST", "/token", form("grant_type" to OAuth.DEVICE_GRANT, "device_code" to d["device_code"].toString(), "client_id" to OAuth.AGENT), "application/x-www-form-urlencoded").second
        assertEquals(Grant.MANAGER, McpTokens.grant(t["access_token"].toString()).kind)
        assertEquals("approver", McpTokens.account(t["access_token"].toString()))
        val ais = platform.accounts.AgentRuns.panel("approver")["ais"] as List<*>
        assertEquals(listOf("spark", "manager"), (ais.single() as Map<*, *>).let { listOf(it["name"], it["kind"]) })
        // a stranger begins sign-ins naming one account: a few, then no more for it
        val starts = (1..6).map { http("POST", "/device_authorization", form("client_id" to OAuth.AGENT, "scope" to "play", "login_hint" to "victim"), "application/x-www-form-urlencoded").first }
        assertEquals(List(5) { 200 } + 429, starts)
        assertEquals(200, http("POST", "/device_authorization", form("client_id" to OAuth.AGENT, "scope" to "play", "login_hint" to "someone"), "application/x-www-form-urlencoded").first, "another account's are not held back")
    }

    /** A machine plays a player's own character only as its co-pilot: after its player's /copilot request, that
     *  character only, and only while the session lives. */
    @Test fun aMachineIsACoPilotOnlyForTheAskingCharacterWhileItsSessionRuns() {
        Characters.seen("copme", 6); Characters.seen("copalt", 6)
        McpTokens.adopt("copme", "copalt")
        val manager = machine("copme")
        TestUtils.getMockPlayer("copme").use { p -> TestUtils.getMockPlayer("copalt").use { _ ->
            assertEquals("out_of_scope", call(manager, "run", mapOf("character" to "copme", "on" to true))["error"], "no request yet")
            assertEquals("out_of_scope", call(manager, "copilot_wait", mapOf("character" to "copme", "maxSeconds" to 1))["error"])
            Copilot.command(p, "chop willows")
            assertEquals("requested", (call(manager, "characters")["characters"] as List<*>).map { it as Map<*, *> }.single { it["name"] == "copme" }["copilot"], "the machine sees the request")
            assertEquals("running", call(manager, "copilot_wait", mapOf("character" to "copme", "maxSeconds" to 2))["state"])
            assertNull(call(manager, "run", mapOf("character" to "copme", "on" to true))["error"], "it drives the asking character")
            assertEquals("out_of_scope", call(manager, "run", mapOf("character" to "copalt", "on" to true))["error"], "and no other")
            assertEquals("out_of_scope", call(manager, "login", mapOf("character" to "copme"))["error"])
            Copilot.command(p, "stop")
            assertEquals("out_of_scope", call(manager, "run", mapOf("character" to "copme", "on" to false))["error"], "the session over, it is the player's again")
        } }
    }
}
