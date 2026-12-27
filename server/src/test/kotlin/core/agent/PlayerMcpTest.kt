package core.agent

import MockPlayer
import MockSession
import TestUtils
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.accounts.Characters
import platform.accounts.LoginTokens
import platform.accounts.WorldRow
import platform.accounts.McpTokens
import platform.agent.Agent
import platform.agent.AgentSession
import platform.agent.Agents
import platform.agent.Copilot
import platform.agent.Driver
import platform.agent.Fights
import platform.agent.Mcp
import platform.agent.PlayerMcp
import platform.agent.Restart
import platform.live.Access
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.sql.DriverManager
import core.net.packet.PacketWriteQueue
import core.net.packet.`in`.Packet
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicInteger

/** A player's own AI on /mcp: its token plays its account's character and nothing else (platform.agent.PlayerMcp). */
class PlayerMcpTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val db = File.createTempFile("mcptokens", ".db").also { it.deleteOnExit() }
    private val operator = File.createTempFile("operator", ".token").apply { writeText("s3cret"); deleteOnExit() }
    private val was = Triple(Access.file, Access.open, McpTokens.password to McpTokens.staff)
    @Volatile private var ticking = true
    /** The game thread's part: the layer's tick, where the calls' work runs. */
    private val ticker = Thread { while (ticking) { Agents.tick(); Thread.sleep(5) } }

    init {
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Access.file = { operator }; Access.open = { false }
        McpTokens.password = { _, password -> password == "hunter22" }
        McpTokens.staff = { it == "pmstaff" }
        Access.trustedProxies = { "127.0.0.1" } // the tests' requests name their visitor as the TLS proxy does
        Mcp.start(0)
        Mcp.context("/api/mcp-token") { McpTokens.handle(it) }
        ticker.start()
    }

    @AfterEach fun off() {
        ticking = false; ticker.join()
        LoginTokens.connect = null; db.delete()
        Access.file = was.first; Access.open = was.second
        McpTokens.password = was.third.first; McpTokens.staff = was.third.second
        Access.trustedProxies = { "" }
    }

    private fun post(path: String, body: Map<String, Any?>, headers: Map<String, String> = emptyMap()): Pair<Int, Map<*, *>> {
        val c = URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("Content-Type", "application/json")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        c.outputStream.use { it.write(JSONValue.toJSONString(body).toByteArray()) }
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        return code to ((JSONValue.parse(text) as? Map<*, *>) ?: emptyMap<Any, Any>())
    }

    private fun rpc(token: String, method: String, params: Map<String, Any?> = emptyMap(), header: String = "Authorization") =
        post("/mcp", mapOf("jsonrpc" to "2.0", "id" to 1, "method" to method, "params" to params), mapOf(header to if (header == "Authorization") "Bearer $token" else token))

    private fun messages(p: MockPlayer): List<String> = PacketWriteQueue.flush().let { (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) } }
    private fun until(what: () -> Boolean) { val end = System.currentTimeMillis() + 5000; while (!what() && System.currentTimeMillis() < end) Thread.sleep(20) }
    private fun wait(token: String, seconds: Int = 2) = JSONValue.parse(call(token, "copilot_wait", mapOf("maxSeconds" to seconds))) as Map<*, *>
    /** [name] at their client with a running session their AI's action started, on what it said it is doing. */
    private fun driven(p: MockPlayer, token: String, doing: String) {
        call(token, "say", mapOf("text" to doing))
        call(token, "run", mapOf("on" to true))
        assertEquals("running", Copilot.session(p.username)?.state)
    }

    /** A tool call's text, as the MCP result carries it. */
    private fun call(token: String, tool: String, args: Map<String, Any?> = emptyMap()): String =
        (((rpc(token, "tools/call", mapOf("name" to tool, "arguments" to args)).second["result"] as Map<*, *>)["content"] as List<*>).single() as Map<*, *>)["text"].toString()

    /** F1: the client's session key travels in the clear, so it alone never manages the account's AIs: the login's
     *  secret must come with it, as for a login token. And no route makes a token to copy: an AI
     *  signs in (platform.accounts.OAuth), with the password or without. */
    @Test fun aSniffedSessionKeyAloneManagesNothingAndNoTokenIsMadeToCopy() {
        TestUtils.getMockPlayer("Pm Keyonly").use { p ->
            val secret = "0123456789abcdef0123456789abcdef"
            p.session.loginSecret = secret
            val key = Access.issue(p)
            val who = mapOf("player" to "Pm Keyonly")
            assertEquals(401, post("/api/mcp-token/list", who, mapOf(Access.KEY_HEADER to key)).first, "the key alone")
            assertEquals(401, post("/api/mcp-token/list", who, mapOf(Access.KEY_HEADER to key, Access.LOGIN_HEADER to "f".repeat(32))).first)
            assertEquals(200, post("/api/mcp-token/list", who, mapOf(Access.KEY_HEADER to key, Access.LOGIN_HEADER to secret)).first)
            assertEquals(410, post("/api/mcp-token", who + ("label" to "client"), mapOf(Access.KEY_HEADER to key, Access.LOGIN_HEADER to secret)).first)
        }
        assertEquals(410, post("/api/mcp-token", mapOf("player" to "pm_maker", "password" to "hunter22")).first)
        assertTrue(McpTokens.list("pm_maker").isEmpty())
    }

    /** A staff account has a token like any other, and its staff character is played too, with
     *  the safety net that no staff rights are in force while an AI has the controls: nothing it does reaches a
     *  command or a world setting. They are back when the person takes the controls; the saved rights never change. */
    @Test fun aStaffCharacterIsPlayedWithNoStaffRightsInForce() {
        val token = McpTokens.issue("pmstaff", "")!!
        TestUtils.getMockPlayer("pmstaff").use { staff ->
            staff.details.rights = core.game.node.entity.player.info.Rights.ADMINISTRATOR
            assertTrue(staff.isAdmin && staff.isStaff)
            driven(staff, token, "fishing")
            assertEquals(core.game.node.entity.player.info.Rights.REGULAR_PLAYER, staff.details.rights, "driven: a regular player")
            assertFalse(staff.isAdmin || staff.isStaff)
            assertEquals(2, staff.details.accountInfo.rights, "the saved rights are untouched")
            assertEquals("running", Copilot.session("pmstaff")?.state, "and the session is not ended for want of staff rights")
            Copilot.seen(Packet.WorldspaceWalk(staff, staff.location.x - 1, staff.location.y, false)) // their click
            assertTrue(staff.isAdmin, "the person has the controls: the rights are theirs again")
            Copilot.command(staff, "stop")
        }
    }

    /** A name's own tokens end when it joins an account: one made before the character was given away plays nothing of
     *  the account that took it in. (A sign-in as a character is its account's: OAuthTest.) */
    @Test fun aCharactersTokenEndsAsItJoinsAnAccount() {
        val early = McpTokens.issue("pmearly", "")!!
        assertEquals("pmearly", McpTokens.account(early))
        assertEquals(200, post("/api/mcp-token/link", mapOf("player" to "pmacct", "password" to "hunter22", "character" to "pmearly", "characterPassword" to "hunter22")).first)
        assertEquals(null, McpTokens.account(early), "the name's own token ended as it joined")
    }

    /** A fight the AI handed off stops when its person takes the controls, as its walk does: run on, it fought with the
     *  person's own rights back. */
    @Test fun thePersonsClickStopsTheAisFight() {
        val token = McpTokens.issue("pmfighter", "")!!
        TestUtils.getMockPlayer("pmfighter").use { p ->
            driven(p, token, "fighting cows")
            val fight = Fights.Session("pmfighter", "Cow", null, Fights.Until(5, null, null, false))
            Fights.sessions["pmfighter"] = fight
            Copilot.seen(Packet.WorldspaceWalk(p, p.location.x - 1, p.location.y, false)) // their click
            assertEquals("paused", Copilot.session("pmfighter")?.state)
            assertTrue(fight.stop, "the fight was told to stop")
            Fights.sessions.remove("pmfighter")
            Copilot.command(p, "stop")
        }
    }

    /** A policy fight's kills and damage show while its trip runs: the fight service tells a trip's counts only at its
     *  end, and a Kalphite Queen trip can take many kills. */
    @Test fun aPolicyTripsKillsShowWhileItRuns() {
        val token = McpTokens.issue("pmpolicy", "")!!
        TestUtils.getMockPlayer("pmpolicy").use { p -> try {
            driven(p, token, "at the Kalphite Queen")
            val log = Agents.get("pmpolicy")!!.log
            val s = Fights.Session("pmpolicy", "Kalphite Queen", "kq", Fights.Until(null, null, null, false))
            s.tripFrom = log.last
            log.add("kill", mapOf("npc" to "Kalphite Queen", "id" to 1160, "index" to 7))
            log.add("kill", mapOf("npc" to "Kalphite Guardian", "id" to 1157, "index" to 8))
            log.add("damage_dealt", mapOf("target" to "Kalphite Queen", "damage" to 255, "targetHp" to 0))
            assertEquals(1, s.view()["kills"], "the Queen's kill, not her guardian's")
            assertEquals(255, s.view()["damage_dealt"])
            // a drop of theirs the policy left lying is named with its tile; a cheap one is not
            val sword = core.game.node.item.GroundItemManager.create(core.game.node.item.Item(org.rs09.consts.Items.DRAGON_2H_SWORD_7158), p.location.transform(2, 0, 0), p)
            val bones = core.game.node.item.GroundItemManager.create(core.game.node.item.Item(org.rs09.consts.Items.BONES_526), p.location.transform(1, 0, 0), p)
            try {
                assertTrue(sword in core.game.node.item.GroundItemManager.getItems() && sword.isActive && sword.droppedBy(p), "the sword lies, active, as theirs: ${sword.isActive} ${sword.droppedBy(p)} ${sword in core.game.node.item.GroundItemManager.getItems()}")
                assertEquals(listOf("Dragon 2h sword x1 at ${p.location.x + 2},${p.location.y}"), s.view()["loot_on_floor"])
            } finally { core.game.node.item.GroundItemManager.destroy(sword); core.game.node.item.GroundItemManager.destroy(bones) }
        } finally { Copilot.command(p, "stop") } }
    }

    /** An account's AIs are listed with its password, by their client's name, and a token is kept as a hash. */
    @Test fun anAccountsAisAreListedWithItsPassword() {
        val token = McpTokens.issue("pm_maker", "laptop")!!
        assertEquals(401, post("/api/mcp-token/list", mapOf("player" to "Pm Maker", "password" to "wrong")).first)
        assertTrue(token.startsWith(McpTokens.PREFIX), token)
        assertEquals("pm_maker", McpTokens.account(token))
        val stored = DriverManager.getConnection("jdbc:sqlite:${db.path}").use { c ->
            c.createStatement().use { s -> s.executeQuery("SELECT hash FROM ${McpTokens.TABLE}").use { r -> generateSequence { if (r.next()) r.getString(1) else null }.toList() } }
        }
        assertEquals(1, stored.size); assertFalse(stored.contains(token), "the token itself is never stored")
        val listed = (post("/api/mcp-token/list", mapOf("player" to "pm_maker", "password" to "hunter22")).second["tokens"] as List<*>).single() as Map<*, *>
        assertEquals("laptop", listed["label"]); assertFalse(listed.values.contains(token))
    }

    /** Whatever `player` or `key` a call names, it plays the token's own character: nobody else's is touched. The
     *  person's goal hands the controls over, and the AI's own action while they are at the client takes them (as a
     *  co-pilot session, counted as the AI's) until they stop it; after their stop it waits for their next goal. */
    @Test fun anActionWhileThePlayerIsAtTheClientTakesTheControls() {
        TestUtils.getMockPlayer("pmmine").use { mine -> TestUtils.getMockPlayer("pmother").use { _ ->
            val token = McpTokens.issue("pmmine", "")!!
            val other = mapOf("player" to "pmother", "key" to "0".repeat(48))
            assertEquals("{\"ok\":true}", call(token, "advise", other + ("text" to "bank your logs")))
            assertEquals("{\"ok\":true}", call(token, "say", other + ("text" to "off to chop the oaks")))
            assertNull(Copilot.session("pmmine"), "talking takes no controls")
            call(token, "run", other + ("on" to true))
            val s = Copilot.session("pmmine")!!
            assertTrue(s.own); assertEquals("running", s.state); assertEquals("off to chop the oaks", s.goal)
            assertTrue(Agents.get("pmmine")!!.live, "the player's own character, on their connection")
            assertTrue(Driver.isAi(mine), "its time and XP are the AI's")
            assertTrue(messages(mine).any { "Co-pilot: your AI has the controls: off to chop the oaks. Click to take over." in it })
            assertFalse(Copilot.requests().any { it["player"] == "pmmine" }, "a dispatcher is never offered it")
            assertNull(Copilot.session("pmother")); assertNull(Agents.get("pmother"))
            // their stop takes the controls back, and the AI does not take them again until they give it a goal
            Copilot.command(mine, "stop")
            assertTrue(call(token, "run", mapOf("on" to false)).startsWith("your player stopped you"))
            assertEquals("stopped", Copilot.session("pmmine")!!.state)
            Copilot.command(mine, "mine copper")
            assertEquals("go: mine copper", wait(token)["next"])
            assertEquals("running", Copilot.session("pmmine")!!.state)
        } }
    }

    /** The player logs in with the client while their AI plays the character with no client: the AI goes on as their co-pilot. */
    @Test fun aClientLoginDuringTheAisPlayKeepsTheAiPlaying() {
        val token = McpTokens.issue("pmhand", "")!!
        TestUtils.getMockPlayer("pmhand").use { clientless ->
            clientless.details.session = AgentSession("pmhand")
            Agents.online["pmhand"] = Agent("pmhand")
            PlayerMcp.clientless.add("pmhand")
            assertEquals("{\"ok\":true}", call(token, "say", mapOf("text" to "fishing shrimp at Draynor")))
            assertTrue(PlayerMcp.yieldTo("pmhand"), "the AI's character logs out for the client")
            assertTrue(call(token, "login", emptyMap()).startsWith("your player is logging in at the game client"), "the AI does not log back in over them")
            until { Agents.get("pmhand") == null }
            core.game.world.repository.Repository.disconnectionQueue.remove("pmhand")
        }
        assertTrue(PlayerMcp.awaitGone("pmhand", 5_000), "the client's login goes on once the AI's character is gone")
        TestUtils.getMockPlayer("pmhand").use { client ->
            val told = { messages(client).any { "your AI has the controls: fishing shrimp at Draynor" in it } }
            until(told) // the last thing its AI's return does
            val s = Copilot.session("pmhand")!!
            assertTrue(s.own); assertEquals("fishing shrimp at Draynor", s.goal)
            assertTrue(Agents.get("pmhand")!!.live, "on the client's connection")
            assertTrue(told())
            assertFalse(call(token, "run", mapOf("on" to true)).startsWith("your"), "the AI's calls carry on")
            Copilot.command(client, "stop")
        }
    }

    /** A character its AI plays with no client leaves the world once the AI has gone quiet for five minutes (its client
     *  gone without a logout): a call within them keeps it in. */
    @Test fun aCharacterWhoseAiWentQuietLeavesTheWorld() {
        val token = McpTokens.issue("pmquiet", "")!!
        TestUtils.getMockPlayer("pmquiet").use { p ->
            try {
                p.details.session = AgentSession("pmquiet")
                Agents.online["pmquiet"] = Agent("pmquiet")
                PlayerMcp.clientless.add("pmquiet")
                assertEquals("{\"ok\":true}", call(token, "say", mapOf("text" to "mining copper at Lumbridge")))
                val now = System.currentTimeMillis()
                repeat(200) { PlayerMcp.tick(now + 4 * 60_000L) }
                assertTrue(Agents.get("pmquiet") != null && "pmquiet" in PlayerMcp.clientless, "four minutes quiet: still played")
                repeat(200) { PlayerMcp.tick(now + 5 * 60_000L + 1_000) }
                until { Agents.get("pmquiet") == null }
                assertNull(Agents.get("pmquiet"), "five minutes quiet: logged out")
                assertFalse("pmquiet" in PlayerMcp.clientless)
                assertTrue(p.name in core.game.world.repository.Repository.disconnectionQueue || !p.isActive, "on its way out of the world")
            } finally { core.game.world.repository.Repository.disconnectionQueue.remove("pmquiet") }
        }
    }

    /** The client's login landed as the AI logged back in after a drop, before it was marked clientless, and was
     *  turned away as already online. Any agent holding the character with no client gives way. */
    @Test fun aClientLoginTakesTheCharacterFromAnAgentNotYetMarkedClientless() {
        TestUtils.getMockPlayer("pmrace").use { held ->
            held.details.session = AgentSession("pmrace")
            Agents.online["pmrace"] = Agent("pmrace")
            assertFalse("pmrace" in PlayerMcp.clientless)
            assertTrue(PlayerMcp.yieldTo("pmrace"), "the agent's character logs out for the client")
            until { Agents.get("pmrace") == null }
            core.game.world.repository.Repository.disconnectionQueue.remove("pmrace")
        }
    }

    /** Their click pauses the AI: its actions say so and copilot_wait blocks; their resume, or a message, picks up the goal. */
    @Test fun theirClickPausesTheAiAndResumePicksUpWhereItLeftOff() {
        TestUtils.getMockPlayer("pmpause").use { p ->
            val token = McpTokens.issue("pmpause", "")!!
            driven(p, token, "mining copper")
            Copilot.seen(Packet.WorldspaceWalk(p, p.location.x - 1, p.location.y, false))
            assertEquals("paused", Copilot.session("pmpause")!!.state)
            assertEquals("paused by your player; call copilot_wait to wait for them", call(token, "run", mapOf("on" to false)))
            assertTrue(call(token, "find", mapOf("name" to "bank")).isNotEmpty(), "looking still works")
            var waiting = CompletableFuture.supplyAsync { wait(token, 10) }
            Thread.sleep(400); assertFalse(waiting.isDone, "it waits for them")
            Copilot.command(p, "resume")
            assertEquals(listOf("running", "resumed: continue mining copper", emptyList<String>()), waiting.get().let { listOf(it["state"], it["next"], it["instructions"]) })
            Copilot.seen(Packet.WorldspaceWalk(p, p.location.x + 1, p.location.y, false))
            waiting = CompletableFuture.supplyAsync { wait(token, 10) }
            Thread.sleep(400)
            Copilot.command(p, "use the iron pickaxe")
            assertEquals(listOf("running", "resumed: continue mining copper", listOf("use the iron pickaxe")), waiting.get().let { listOf(it["state"], it["next"], it["instructions"]) })
            Copilot.command(p, "stop")
        }
    }

    /** /copilot <message> to a running AI rides on its next tool result, once. */
    @Test fun aMessageReachesARunningAisNextResult() {
        TestUtils.getMockPlayer("pmtold").use { p ->
            val token = McpTokens.issue("pmtold", "")!!
            driven(p, token, "fishing")
            Copilot.command(p, "bank the fish first")
            assertTrue(messages(p).any { "sent to your AI" in it })
            // in a block of its own after the tool's text, never a line inside it
            val blocks = (rpc(token, "tools/call", mapOf("name" to "run", "arguments" to mapOf("on" to false))).second["result"] as Map<*, *>)["content"] as List<*>
            assertEquals(listOf("your player says: bank the fish first"), blocks.drop(1).map { (it as Map<*, *>)["text"] })
            assertFalse("your player says" in (blocks.first() as Map<*, *>)["text"].toString())
            assertFalse(call(token, "run", mapOf("on" to true)).contains("your player says"))
            Copilot.command(p, "stop")
        }
    }

    /** A character played with no game client: the Fleet view's pause refuses its AI's actions and parks its wait,
     *  Tell reaches it and lets it go on, and Stop keeps the AI from logging straight back in. */
    @Test fun theFleetViewsOrdersReachACharacterWithNoClient() {
        val token = McpTokens.issue("pmheld", "")!!
        fun order(what: String, text: String = "") = assertEquals(listOf("pmheld"), platform.live.FleetOrders.order("pmheld", listOf("pmheld"), what, text)["done"], what)
        TestUtils.getMockPlayer("pmheld").use { p ->
            try {
                p.details.session = AgentSession("pmheld")
                Agents.online["pmheld"] = Agent("pmheld")
                PlayerMcp.clientless.add("pmheld")
                order("pause")
                assertEquals("paused by your player; call copilot_wait to wait for them", call(token, "run", mapOf("on" to true)))
                assertTrue(call(token, "find", mapOf("name" to "bank")).isNotEmpty(), "looking still works")
                assertEquals("paused", wait(token, 1)["state"])
                var waiting = CompletableFuture.supplyAsync { wait(token, 10) }
                Thread.sleep(400); assertFalse(waiting.isDone, "it waits for them")
                order("resume")
                assertEquals("resumed: carry on from where your character stands", waiting.get()["next"])
                order("tell", "sell the ore")
                val blocks = (rpc(token, "tools/call", mapOf("name" to "run", "arguments" to mapOf("on" to true))).second["result"] as Map<*, *>)["content"] as List<*>
                assertEquals(listOf("your player says: sell the ore"), blocks.drop(1).map { (it as Map<*, *>)["text"] })
                call(token, "ask", mapOf("question" to "Keep the gems?"))
                fun row() = Agents.onGame { platform.live.FleetOrders.board(listOf("pmheld")) }.get().single()
                assertEquals(listOf("ask", "Keep the gems?"), row().let { listOf(it["need"], it["question"]) })
                order("pause")
                assertEquals(listOf(true, "Paused by you"), row().let { listOf(it["held"], it["line"]) })
                waiting = CompletableFuture.supplyAsync { wait(token, 10) }
                Thread.sleep(200)
                order("tell", "keep them")
                assertEquals(listOf("keep them"), waiting.get()["instructions"], "a message lets it go on")
                assertNull(row()["question"], "answered")
                // the same character run by a script that never waits for its player: nothing reads a message
                TestUtils.getMockPlayer("pmscript").use { s ->
                    s.details.session = AgentSession("pmscript")
                    PlayerMcp.scripted.add("pmscript")
                    try { assertEquals(mapOf("pmscript" to "its script reads no messages"), platform.live.FleetOrders.order("pmscript", listOf("pmscript"), "tell", "hello")["refused"]) }
                    finally { PlayerMcp.scripted.remove("pmscript") }
                }
                order("stop")
                until { Agents.get("pmheld") == null }
                assertEquals("stopped by your player: stop playing pmheld", call(token, "login"))
            } finally { platform.live.FleetOrders.clear(); core.game.world.repository.Repository.disconnectionQueue.remove("pmheld") }
        }
    }

    /** say is a Co-pilot line in their chat: a long one wraps into two lines between words, past its length it is cut,
     *  one a second, and the same line twice is skipped. */
    /** An argument a tool does not take is refused, naming the ones it does: count for amount withdrew 1 coin a call. */
    @Test fun anArgumentTheToolDoesNotTakeIsRefusedNamingItsOwn() {
        TestUtils.getMockPlayer("pmargs").use { _ ->
            val token = McpTokens.issue("pmargs", "")!!
            val said = call(token, "bank_withdraw", mapOf("item" to "Coins", "count" to 3135))
            assertTrue(said.contains("takes no \"count\"") && said.contains("amount"), said)
            // a harness's own read passes peek to observe, which leaves the player's words for the AI's next call
            val looked = call(token, "observe", mapOf("radius" to 0, "peek" to true))
            assertFalse(looked.contains("takes no"), looked)
        }
    }

    @Test fun sayWrapsALongLineAndSkipsARepeat() {
        TestUtils.getMockPlayer("pmsays").use { p ->
            val token = McpTokens.issue("pmsays", "")!!
            val long = (1..60).joinToString(" ") { "w$it" } // 230 characters
            assertEquals("{\"ok\":true}", call(token, "say", mapOf("text" to long)))
            val shown = messages(p).filter { it.contains("Co-pilot: ") }.map { it.substringAfter("Co-pilot: ").trimEnd(0.toChar()) }
            assertEquals(2, shown.size, "$shown")
            val said = shown.joinToString(" ")
            assertTrue(long.startsWith(said) && long[said.length] == ' ' && said.length in PlayerMcp.SAY_MAX - 5..PlayerMcp.SAY_MAX, "cut to its length between words: $said")
            assertTrue(shown.all { it.length <= PlayerMcp.SAY_LINE + 5 }, "split near the middle: $shown")
            assertTrue(call(token, "say", mapOf("text" to "and again")).contains("\"ok\":false"), "one a second")
            Thread.sleep(PlayerMcp.SAY_MS + 50)
            assertTrue(call(token, "say", mapOf("text" to long)).contains("said that already"))
            assertEquals("{\"ok\":true}", call(token, "say", mapOf("text" to "and now something new")))
        }
    }

    /** The server's instructions ask the AI to think out loud with say before it acts; an AI acting in silence while its
     *  player watches is reminded on its fifth action's result, and not before or after it speaks. */
    @Test fun aSilentAiIsRemindedToNarrate() {
        TestUtils.getMockPlayer("pmquiet").use { p ->
            val token = McpTokens.issue("pmquiet", "")!!
            val text = (rpc(token, "initialize").second["result"] as Map<*, *>)["instructions"].toString()
            assertTrue("think out loud with say: before each step that matters" in text, text)
            driven(p, token, "chopping oaks") // a say, then the first action
            val results = (2..PlayerMcp.QUIET_ACTIONS).map { call(token, "run", mapOf("on" to (it % 2 == 0))) }
            assertTrue(results.dropLast(1).none { PlayerMcp.REMINDER in it }, "$results")
            assertTrue(results.last().endsWith("\n\n" + PlayerMcp.REMINDER), results.last())
            assertFalse(call(token, "run", mapOf("on" to true)).contains(PlayerMcp.REMINDER), "once, then the count starts again")
            Thread.sleep(PlayerMcp.SAY_MS + 50)
            call(token, "say", mapOf("text" to "oaks are gone, walking to the willows"))
            assertTrue((1 until PlayerMcp.QUIET_ACTIONS).none { PlayerMcp.REMINDER in call(token, "run", mapOf("on" to (it % 2 == 0))) }, "a say starts the count again")
            Copilot.command(p, "stop")
        }
    }

    /** fight is listed with the model and its measured scores; fight_tasks names every trained task with its score, the
     *  weak ones said so. */
    @Test fun theFightToolSaysHowGoodThePolicyIs() {
        val token = McpTokens.issue("pmtasks", "")!!
        @Suppress("UNCHECKED_CAST")
        val tools = ((rpc(token, "tools/list").second["result"] as Map<*, *>)["tools"] as List<Map<*, *>>)
        val fight = tools.single { it["name"] == "fight" }["description"].toString()
        assertTrue(platform.agent.Fights.MODEL in fight && "a score of 11.2 a trip" in fight && "fight by hand, or write your own bot" in fight, fight)
        val tasks = (JSONValue.parse(call(token, "fight_tasks")) as Map<*, *>)["tasks"] as List<*>
        val ids = tasks.map { (it as Map<*, *>)["task"] }
        assertTrue(ids.containsAll(listOf("boss_seat", "caves", "duel_macro_mixed", "free", "gear", "wild", "bounty", "fog", "pit", "castlewars", "stealingcreation", "npc")), "$ids")
        assertTrue(tasks.all { (it as Map<*, *>)["score"].toString().isNotBlank() })
        assertEquals(true, (tasks.single { (it as Map<*, *>)["task"] == "castlewars" } as Map<*, *>)["weak"])
    }

    /** A boss session runs the fight service's trips until its end, its progress and end on the AI's results and in its
     *  record; past the world's cap of policy sessions a fight is refused as busy. */
    @Test fun aBossSessionReportsItsTripsAndTheCapRefusesPastIt() {
        val was = Fights.service to Fights.max
        val gate = java.util.concurrent.CountDownLatch(1)
        val trips = AtomicInteger()
        Fights.max = { 1 }
        Fights.service = { _, _ -> CompletableFuture.supplyAsync {
            gate.await(10, java.util.concurrent.TimeUnit.SECONDS)
            if (trips.incrementAndGet() == 1) mapOf<String, Any?>("result" to "killed", "kills" to 3, "ticks" to 900, "damage_dealt" to 760, "damage_taken" to 210, "food_used" to 4, "doses_used" to 2)
            else mapOf<String, Any?>("result" to "died", "kills" to 1, "ticks" to 400, "damage_dealt" to 250, "damage_taken" to 99, "food_used" to 6, "doses_used" to 0)
        } }
        try {
            TestUtils.getMockPlayer("pmboss").use { p -> TestUtils.getMockPlayer("pmboss2").use { _ ->
                val token = McpTokens.issue("pmboss", "")!!
                val started = JSONValue.parse(call(token, "fight", mapOf("target" to "general graardor"))) as Map<*, *>
                assertEquals("running", (started["fight"] as Map<*, *>)["state"])
                val other = McpTokens.issue("pmboss2", "")!!
                val busy = rpc(other, "tools/call", mapOf("name" to "fight", "arguments" to mapOf("target" to "Kree'arra"))).second["result"] as Map<*, *>
                assertEquals("busy", (busy["structuredContent"] as Map<*, *>)["error"], "$busy")
                gate.countDown()
                until { Fights.sessions["pmboss"]?.ended != null }
                Fights.sessions["pmboss"]!!.join(5000) // its record written
                val news = (rpc(token, "tools/call", mapOf("name" to "run", "arguments" to mapOf("on" to true))).second["result"] as Map<*, *>)["structuredContent"] as Map<*, *>
                val f = news["fight"] as Map<*, *>
                assertEquals(listOf("ended", "you died", 4L, 1L, 2L, 309L), listOf(f["state"], f["ended"], f["kills"], f["deaths"], f["trips"], f["damage_taken"]))
                assertEquals(mapOf("food" to 10L, "potion_doses" to 2L), f["supplies_used"])
                assertFalse(call(token, "run", mapOf("on" to false)).contains("your fight"), "its end is told once")
                val record = ((JSONValue.parse(call(token, "fight_stats")) as Map<*, *>)["record"] as List<*>).single { (it as Map<*, *>)["target"] == "General Graardor" } as Map<*, *>
                assertEquals(4L, (record["policy"] as Map<*, *>)["kills"])
                Copilot.command(p, "stop")
            } }
        } finally { Fights.service = was.first; Fights.max = was.second }
    }

    /** A target no NPC is named starts no session: the answer names the nearest that can be fought. */
    @Test fun aFightAtANameNothingHasIsAnsweredWithTheNearest() {
        TestUtils.getMockPlayer("pmcows").use { _ ->
            val token = McpTokens.issue("pmcows", "")!!
            for ((asked, meant) in listOf("Cows" to "Cow", "Steel dragn" to "Steel dragon", "General Grardor" to "General Graardor")) {
                val r = (rpc(token, "tools/call", mapOf("name" to "fight", "arguments" to mapOf("target" to asked))).second["result"] as Map<*, *>).toString()
                assertTrue("nearest: $meant" in r, "$asked: $r")
            }
            assertNull(Fights.sessions["pmcows"])
            assertTrue(call(token, "fight", mapOf("target" to "cow")).contains("running"))
            call(token, "fight", mapOf("stop" to true)); Fights.sessions.remove("pmcows")
        }
    }

    /** fight stop ends a boss session at once, its trip still under way (the fight service walking the character in): the
     *  answer says ended, the walk stops where the character stands, and the service's next call for it is refused until
     *  that trip answers; the player's own AI's calls never are. */
    @Test fun aStoppedBossFightEndsAtOnceAndItsWalkGoesNoFurther() {
        val was = Fights.service
        val trip = CompletableFuture<Map<String, Any?>>()
        Fights.service = { _, _ -> trip }
        try {
            TestUtils.getMockPlayer("pmstopwalk").use { p ->
                val token = McpTokens.issue("pmstopwalk", "")!!
                call(token, "fight", mapOf("target" to "Corporeal Beast"))
                p.walkingQueue.reset(); p.walkingQueue.addPath(p.location.x + 30, p.location.y)
                assertTrue(p.walkingQueue.queue.size > 1, "on its way")
                val stopped = (JSONValue.parse(call(token, "fight", mapOf("stop" to true))) as Map<*, *>)["fight"] as Map<*, *>
                assertEquals(listOf("ended", "stopped"), listOf(stopped["state"], stopped["ended"]), "$stopped")
                assertTrue(p.walkingQueue.queue.size <= 1, "the walk to the boss stops where it stands")
                assertNotNull(Fights.refused("pmstopwalk"), "the fight service's walk in is refused")
                assertNull(platform.agent.Agents.asPlayer { Fights.refused("pmstopwalk") }, "the player's own AI is not")
                trip.complete(mapOf("result" to "error: not seated: the fight was stopped"))
                until { Fights.refused("pmstopwalk") == null }
                assertNull(Fights.refused("pmstopwalk"), "once the trip answers, nothing is refused")
                assertEquals("stopped", Fights.sessions["pmstopwalk"]!!.ended)
            }
        } finally { Fights.service = was; Fights.sessions.remove("pmstopwalk") }
    }

    /** The fight service failing mid-trip leaves no one fighting on alone: a character still in combat takes its own
     *  teleport out (here a tab it carries), and the session ends with the service's error. */
    @Test fun aFightServiceErrorMidFightTeleportsTheCharacterOut() {
        val was = Fights.service
        Fights.service = { _, _ -> CompletableFuture.completedFuture(mapOf("result" to "error: Connection reset")) }
        try {
            content.item.TeleTabsListener().defineListeners()
            TestUtils.getMockPlayer("pmcrash").use { p ->
                p.inventory.add(core.game.node.item.Item(org.rs09.consts.Items.VARROCK_TELEPORT_8007, 1))
                p.setAttribute("combat-time", platform.clock.GameClock.millis() + 60_000L)
                val token = McpTokens.issue("pmcrash", "")!!
                call(token, "fight", mapOf("target" to "Corporeal Beast"))
                until { Fights.sessions["pmcrash"]?.ended != null }
                assertTrue(Fights.sessions["pmcrash"]!!.ended.toString().contains("fight service"), "${Fights.sessions["pmcrash"]!!.ended}")
                until { p.inventory.getAmount(org.rs09.consts.Items.VARROCK_TELEPORT_8007) == 0 }
                assertEquals(0, p.inventory.getAmount(org.rs09.consts.Items.VARROCK_TELEPORT_8007), "the tab broken: on its way out")
            }
        } finally { Fights.service = was; Fights.sessions.remove("pmcrash") }
    }

    /** A rare drop the pack has no room for, and nothing to spare for, stops the fight session and says so: it lies on the floor where the player
     *  stands, theirs to make room for and pick up, not fought past until it is gone. A common drop does not stop it. */
    @Test fun aRareDropAFullPackCannotTakeStopsTheFight() {
        val was = Fights.service
        val gate = java.util.concurrent.CountDownLatch(1)
        Fights.service = { _, _ -> CompletableFuture.supplyAsync {
            gate.await(10, java.util.concurrent.TimeUnit.SECONDS)
            mapOf<String, Any?>("result" to "killed", "kills" to 1, "ticks" to 300)
        } }
        try {
            TestUtils.getMockPlayer("pmvisage").use { p ->
                val token = McpTokens.issue("pmvisage", "")!!
                call(token, "fight", mapOf("target" to "King Black Dragon"))
                p.inventory.clear()
                repeat(28) { p.inventory.add(core.game.node.item.Item(1127)) } // rune platebodies: nothing to eat, nothing cheap
                val at = p.location
                val kbd = core.game.node.entity.npc.NPC(50, at)
                val table = kbd.definition.dropTables
                table.createDrop(core.game.node.item.Item(536), p, kbd, at)
                assertFalse(Fights.sessions["pmvisage"]!!.stop, "dragon bones on a full pack: the fight goes on")
                table.createDrop(core.game.node.item.Item(11286), p, kbd, at)
                assertTrue(Fights.sessions["pmvisage"]!!.stop, "a visage the pack has no room for stops it")
                gate.countDown()
                until { Fights.sessions["pmvisage"]?.ended != null }
                val ended = Fights.sessions["pmvisage"]!!.ended!!
                assertTrue("Draconic visage" in ended && "pick it up" in ended, ended)
                assertTrue(messages(p).any { "Draconic visage" in it }, "the game says so too")
                val g = core.game.node.item.GroundItemManager.get(11286, at, p)
                assertTrue(g != null && g.isActive, "it lies where the player stands")
                p.inventory.clear()
            }
        } finally { Fights.service = was; Fights.sessions.remove("pmvisage") }
    }

    /** A script reads every result as JSON (structuredContent) and branches on an error's code, whatever text rides below it. */
    @Test fun aResultCarriesItsJsonAndAnErrorItsCode() {
        TestUtils.getMockPlayer("pmscript").use { p ->
            val token = McpTokens.issue("pmscript", "")!!
            driven(p, token, "fishing")
            Copilot.command(p, "bank the fish first")
            val ok = rpc(token, "tools/call", mapOf("name" to "run", "arguments" to mapOf("on" to false))).second["result"] as Map<*, *>
            val json = ok["structuredContent"] as Map<*, *>
            assertTrue(json.containsKey("x") && json.containsKey("hitpoints"), "$json")
            assertEquals(listOf("bank the fish first"), json["heard"])
            Copilot.seen(Packet.WorldspaceWalk(p, p.location.x - 1, p.location.y, false)) // their click
            val paused = rpc(token, "tools/call", mapOf("name" to "run", "arguments" to mapOf("on" to true))).second["result"] as Map<*, *>
            assertEquals(true, paused["isError"])
            assertEquals("paused", (paused["structuredContent"] as Map<*, *>)["error"])
            val unknown = rpc(token, "tools/call", mapOf("name" to "setup", "arguments" to emptyMap<String, Any>())).second["result"] as Map<*, *>
            assertEquals("unknown_tool", (unknown["structuredContent"] as Map<*, *>)["error"])
            Copilot.command(p, "stop")
        }
    }

    /** A token also plays the accounts linked to its own, each linked with that account's password, and no other. */
    @Test fun aTokenPlaysItsLinkedCharactersOnly() {
        val who = mapOf("player" to "pmowner", "password" to "hunter22")
        val token = McpTokens.issue("pmowner", "")!!
        assertEquals(401, post("/api/mcp-token/link", who + mapOf("character" to "Pm Res", "characterPassword" to "guess")).first)
        assertEquals(403, post("/api/mcp-token/link", who + mapOf("character" to "pmstaff", "characterPassword" to "hunter22")).first)
        assertEquals(200, post("/api/mcp-token/link", who + mapOf("character" to "Pm Res", "characterPassword" to "hunter22")).first)
        assertEquals(409, post("/api/mcp-token/link", mapOf("player" to "pmthief", "password" to "hunter22", "character" to "pm_res", "characterPassword" to "hunter22")).first, "one owner an account")
        assertEquals(listOf("pm_res"), post("/api/mcp-token/list", who).second["characters"])
        TestUtils.getMockPlayer("pm_res").use { res -> TestUtils.getMockPlayer("pmstranger").use { _ ->
            assertEquals("{\"ok\":true}", call(token, "advise", mapOf("character" to "Pm Res", "text" to "hello")))
            assertTrue(call(token, "advise", mapOf("character" to "pmstranger", "text" to "hello")).startsWith("pmstranger is not one of your characters"))
            assertEquals(true, post("/api/mcp-token/unlink", who + mapOf("character" to "pm_res")).second["unlinked"])
            assertTrue(call(token, "advise", mapOf("character" to "pm_res", "text" to "hello")).startsWith("pm_res is not one of your characters"))
        } }
    }

    /** A player's token reaches no fixture and no operator tool, is not the operator token, and is shown no `player` argument. */
    @Test fun guessesAtALinkedAccountsPasswordAreCountedByAddressAndByAccount() {
        val was = McpTokens.guesses to McpTokens.targets
        try {
            McpTokens.guesses = platform.live.Guesses(); McpTokens.targets = platform.live.Guesses(perAddress = 10, inAll = Int.MAX_VALUE, windowMs = 600_000L)
            val who = mapOf("player" to "pmguesser", "password" to "hunter22")
            // five wrong passwords for another account from one address, and the sixth is refused before it is checked
            repeat(5) { assertEquals(401, post("/api/mcp-token/link", who + mapOf("character" to "pm_victim", "characterPassword" to "guess$it")).first) }
            assertEquals(429, post("/api/mcp-token/link", who + mapOf("character" to "pm_victim", "characterPassword" to "hunter22")).first)
            // and an account guessed at ten times from an address is refused from there, never to its person elsewhere
            McpTokens.guesses = platform.live.Guesses(perAddress = Int.MAX_VALUE, inAll = Int.MAX_VALUE)
            repeat(5) { assertEquals(401, post("/api/mcp-token/link", who + mapOf("character" to "pm_victim", "characterPassword" to "more$it")).first) }
            assertEquals(429, post("/api/mcp-token/link", who + mapOf("character" to "pm_victim", "characterPassword" to "hunter22")).first)
            assertEquals(429, post("/api/mcp-token/list", mapOf("player" to "pm_victim", "password" to "hunter22")).first)
            assertEquals(200, post("/api/mcp-token/list", mapOf("player" to "pm_victim", "password" to "hunter22"), mapOf("X-Forwarded-For" to "198.51.100.7")).first)
        } finally { McpTokens.guesses = was.first; McpTokens.targets = was.second }
    }

    /** By account too, as at the game's login: guesses from ever new addresses still run out, at the password routes and at a link. */
    @Test fun guessesAtAPasswordRunOutWhereverTheyComeFrom() {
        val was = platform.accounts.LoginGuard.tries
        platform.accounts.LoginGuard.tries = platform.live.Guesses(platform.accounts.LoginGuard.PER_ACCOUNT, Int.MAX_VALUE, platform.accounts.LoginGuard.WINDOW_MS)
        try {
            fun list(password: String, from: Int) = post("/api/mcp-token/list", mapOf("player" to "pm_spread", "password" to password), mapOf("X-Forwarded-For" to "198.51.100.$from")).first
            repeat(platform.accounts.LoginGuard.PER_ACCOUNT) { assertEquals(401, list("guess$it", it)) }
            assertEquals(429, list("hunter22", 99))
            val who = mapOf("player" to "pmguesser2", "password" to "hunter22")
            assertEquals(429, post("/api/mcp-token/link", who + mapOf("character" to "pm_spread", "characterPassword" to "hunter22")).first)
        } finally { platform.accounts.LoginGuard.tries = was }
    }

    @Test fun aVisitorNamesItsOwnAddressOnlyThroughAProxy() {
        val direct = java.net.InetAddress.getByName("203.0.113.9")
        val proxy = java.net.InetAddress.getByName("127.0.0.1")
        val gateway = java.net.InetAddress.getByName("172.18.0.1")
        // connecting directly, the header is the visitor's to write: it is not believed
        assertEquals("203.0.113.9", Access.address(direct, "198.51.100.1"))
        // a proxy the config names names the visitor as its last hop, whatever the visitor put before it
        assertEquals("203.0.113.9", Access.address(proxy, "1.2.3.4, 203.0.113.9"))
        assertEquals("127.0.0.1", Access.address(proxy, null))
        // a private-network peer the config does not name (a published port's Docker gateway, which every visitor is
        // seen as) is no proxy: it names nobody
        assertEquals("172.18.0.1", Access.address(gateway, "198.51.100.1"))
        Access.trustedProxies = { "" }
        assertEquals("127.0.0.1", Access.address(proxy, "198.51.100.1"), "none trusted by default")
        Access.trustedProxies = { "10.0.0.5, 172.16.0.0/12" }
        assertEquals("198.51.100.1", Access.address(gateway, "198.51.100.1"), "a CIDR block")
        assertEquals("127.0.0.1", Access.address(proxy, "198.51.100.1"))
    }

    @Test fun aTokenReachesNoFixtureOrOperatorTool() {
        val token = McpTokens.issue("pmtools", "")!!
        for (tool in listOf("setup", "state_save", "state_load", "vars", "world_dials", "guide_draft", "copilot_requests", "copilot_attach", "reach", "bot_scripts", "questing_start", "env_step", "env_reset"))
            assertEquals("no tool named $tool", call(token, tool, mapOf("player" to "pmtools", "id" to "x")), tool)
        @Suppress("UNCHECKED_CAST")
        val tools = (rpc(token, "tools/list").second["result"] as Map<*, *>)["tools"] as List<Map<*, *>>
        assertEquals(PlayerMcp.TOOLS - PlayerMcp.QUESTING - PlayerMcp.BETA + setOf("login", "logout", "copilot_wait", "ask", "advise", "say", "characters", "create_character", "create_group", "fight", "fight_tasks", "fight_stats", "ladder_enter", "ladder_standings"), tools.map { it["name"] }.toSet())
        assertTrue(tools.none { "delete" in it["name"].toString() || "remove" in it["name"].toString() }, "no AI deletes a character: a person does, on the website")
        assertTrue(PlayerMcp.TOOLS.containsAll(PlayerMcp.LOOKS + PlayerMcp.QUESTING + PlayerMcp.BETA))
        // the public catalogue (/mcp/tools, the website's list) names the same tools and the other kinds of world's, each by one sentence
        val listed = PlayerMcp.catalogue()
        assertEquals(tools.map { it["name"] }.toSet() + PlayerMcp.QUESTING + PlayerMcp.BETA, listed.map { it["name"] }.toSet())
        assertTrue(listed.all { (it["about"] as String).let { a -> a.length > 8 && a.endsWith(".") && ". " !in a } }, listed.toString())
        // with each one's arguments as tools/list has them, and the reference's example calls (web/api-examples.json) are calls it takes
        val input = listed.associate { it["name"] to it["input"] as Map<*, *> }
        tools.forEach { assertEquals(it["inputSchema"], JSONValue.parse(JSONValue.toJSONString(input[it["name"]])), it["name"].toString()) }
        val examples = (JSONValue.parse(java.io.File("../web/api-examples.json").readText()) as List<*>).flatMap { ((it as Map<*, *>)["tools"] as Map<*, *>).entries }
        for ((name, example) in examples) {
            val given = ((example as Map<*, *>)["args"] as Map<*, *>).keys
            val takes = input[name] ?: error("the example of $name is of no tool")
            assertTrue((takes["properties"] as Map<*, *>).keys.containsAll(given) && given.containsAll(takes["required"] as Collection<*>), "$name $given")
        }
        assertTrue(tools.none { ((it["inputSchema"] as Map<*, *>)["properties"] as Map<*, *>).let { p -> "player" in p || "key" in p } })
        // the players' list names nothing that sets state outright
        assertTrue(platform.agent.Tools.all.filter { it.name in PlayerMcp.TOOLS }.none { it.description.startsWith("Dev fixture") || it.description.startsWith("Harness") })
        assertEquals(401, rpc(token, "tools/list", header = Access.TOKEN_HEADER).first, "a player's token is not the operator's")
        assertEquals(401, rpc("rsmcp_" + "A".repeat(32), "tools/list").first)
        assertEquals(200, rpc("s3cret", "tools/list", header = Access.TOKEN_HEADER).first, "the operator's own way in is as it was")
    }

    /** A call for a character on another world of the group is carried to that world's /mcp with the caller's token,
     *  naming the character there by name@world, and its answer is the caller's; a call for one here is not carried. */
    @Test fun aCallForACharacterOnAnotherWorldIsRoutedThere() {
        val was = listOf(Characters.here, Characters.rows, Characters.forward)
        val carried = mutableListOf<Triple<Int, String, Pair<Map<*, *>, Map<String, String>>>>()
        try {
            Characters.here = { 6 }
            Characters.rows = { listOf(WorldRow(5, "Normal", "127.0.0.1", "Normal", "live", false, true, false, 1), WorldRow(6, "Express", "127.0.0.1", "Express", "live", false, false, false, 2)) }
            Characters.forward = { world, path, body, headers ->
                carried.add(Triple(world, path, (JSONValue.parse(body) as Map<*, *>) to headers))
                200 to JSONValue.toJSONString(mapOf("jsonrpc" to "2.0", "id" to 1, "result" to mapOf("content" to listOf(mapOf("type" to "text", "text" to "from normal")), "isError" to false)))
            }
            val token = McpTokens.issue("pmrouter", "")!!
            Characters.seen("pmrouter", 6, now = 1000L); Characters.seen("pmrouter", 5, now = 2000L)
            assertEquals("from normal", call(token, "observe", mapOf("character" to "pmrouter@normal")))
            val (world, path, sent) = carried.single()
            assertEquals(5 to "/mcp", world to path)
            assertEquals("Bearer $token", sent.second["Authorization"])
            assertEquals("pmrouter@normal", (((sent.first["params"] as Map<*, *>)["arguments"]) as Map<*, *>)["character"])
            assertTrue(call(token, "observe", mapOf("character" to "pmrouter")).startsWith("pmrouter is on 2 worlds"), "a bare name on two worlds asks")
            TestUtils.getMockPlayer("pmrouter").use { call(token, "observe", mapOf("character" to "pmrouter@express")) }
            assertEquals(1, carried.size, "one here is played here")
        } finally {
            @Suppress("UNCHECKED_CAST") run {
                Characters.here = was[0] as () -> Int; Characters.rows = was[1] as () -> List<WorldRow>
                Characters.forward = was[2] as (Int, String, String, Map<String, String>) -> Pair<Int, String>?
            }
        }
    }

    /** A player's AI is shown the tools of the kind of world it is on: the Quest world's speedrun
     *  tools there, Beta's tests on Beta, neither elsewhere; the instructions say which kind; a call for another kind's
     *  tool answers wrong_world, naming the world of the group that has it. */
    @Test fun theToolsFollowTheKindOfWorld() {
        val conf = core.game.system.config.ServerConfigParser.tomlData
        val was = Characters.here to Characters.rows
        val token = McpTokens.issue("pmkinds", "")!!
        @Suppress("UNCHECKED_CAST")
        fun listed() = ((rpc(token, "tools/list").second["result"] as Map<*, *>)["tools"] as List<Map<*, *>>).map { it["name"].toString() }.toSet()
        fun told() = (rpc(token, "initialize").second["result"] as Map<*, *>)["instructions"].toString()
        fun refused(tool: String) = (rpc(token, "tools/call", mapOf("name" to tool, "arguments" to emptyMap<String, Any>())).second["result"] as Map<*, *>)["structuredContent"] as Map<*, *>
        fun world(flags: String) { core.game.system.config.ServerConfigParser.tomlData = com.moandjiezana.toml.Toml(conf).read("[world]\n$flags") }
        try {
            Characters.here = { 6 }
            Characters.rows = { listOf(WorldRow(6, "Express", "127.0.0.1", "Express", "live", false, false, false, 2),
                WorldRow(8, "Quest", "127.0.0.1", "Quest", "live", false, true, true, 4), WorldRow(9, "Beta", "127.0.0.1", "Beta", "live", false, true, false, 5, beta = true)) }
            world("questing = true")
            assertTrue(listed().containsAll(PlayerMcp.QUESTING) && listed().none { it in PlayerMcp.BETA }, "${listed()}")
            assertTrue("This is the Quest world" in told())
            world("manual_tests = true")
            assertTrue(listed().containsAll(PlayerMcp.BETA) && listed().none { it in PlayerMcp.QUESTING }, "${listed()}")
            assertTrue("This is Beta" in told())
            world("questing = false")
            assertTrue(listed().none { it in PlayerMcp.QUESTING || it in PlayerMcp.BETA } && listed().containsAll(listOf("questing_shop", "rewards")), "${listed()}")
            assertTrue("This is express" in told(), told())
            for ((tool, there) in listOf("questing" to "quest", "beta_start" to "beta")) {
                val r = refused(tool)
                assertEquals("wrong_world", r["error"], "$r")
                assertTrue("name@$there" in r["message"].toString(), "$r")
            }
        } finally { core.game.system.config.ServerConfigParser.tomlData = conf; Characters.here = was.first; Characters.rows = was.second }
    }

    /** Only acting makes a character one of the account's AI-driven ones (Characters.AI_MAX): looking, talking and waiting never do. */
    @Test fun onlyActingCountsTowardTheAiCap() {
        for (t in listOf("observe", "lookup", "wiki", "quest_helper", "copilot_status", "say", "advise", "copilot_wait")) assertFalse(PlayerMcp.acts(t), t)
        for (t in listOf("walk_to", "interact", "login", "bank_withdraw")) assertTrue(PlayerMcp.acts(t), t)
        val token = McpTokens.issue("pmfleet", "")!!
        val most = Characters.AI_MAX
        for (i in 1..most) Characters.drive("pmfleet", "pmfleet$i", 99)
        TestUtils.getMockPlayer("pmfleet").use {
            assertFalse(call(token, "observe").startsWith("your AI plays"), "a look is not refused")
            assertTrue(call(token, "run", mapOf("on" to true)).startsWith("your AI plays $most characters already"))
        }
    }

    @Test fun eachActiveCharacterAddsItsOwnRequestsPerSecond() {
        val use = PlayerMcp.Use { 0L }
        assertEquals(5, use.rate())
        for (i in 1..3) use.played("nex$i")
        assertEquals(15, use.rate())
    }

    @Test fun aFleetCanSustainFiftyRequestsPerSecondWithoutIncreasingTheBurst() {
        var clock = 0L
        val use = PlayerMcp.Use { clock }
        repeat(60) { use.played("bot$it") }
        assertEquals(50, use.rate())
        repeat(PlayerMcp.BURST) { assertTrue(use.take()) }
        assertFalse(use.take())
        repeat(50) { clock += 20; assertTrue(use.take()); assertFalse(use.take()) }
        clock += 60_000
        repeat(50) { use.played("one") }
        assertEquals(PlayerMcp.PER_SECOND, use.rate())
    }

    /** Requests past the allowance are refused with 429, and so is a tool call past [PlayerMcp.CONCURRENT] in flight. */
    @Test fun aTokenIsRateLimited() {
        val token = McpTokens.issue("pmfast", "")!!
        var now = 0L
        val use = PlayerMcp.Use { now }
        assertTrue((1..PlayerMcp.BURST).all { use.take() }); assertFalse(use.take(), "the burst is spent")
        now += 1000
        assertEquals(PlayerMcp.PER_SECOND, (1..PlayerMcp.BURST).count { use.take() }, "a second's refill")
        val answers = (1..PlayerMcp.BURST * 3).map { rpc(token, "ping") }
        val codes = answers.map { it.first }
        assertEquals(200, codes.first())
        assertTrue(codes.any { it == 429 }, codes.toString())
        // a refusal is its request's JSON-RPC error, which an MCP client passes on to the caller with its code
        val refused = answers.first { it.first == 429 }.second
        assertEquals(1L, refused["id"], refused.toString())
        assertEquals("rate_limited", ((refused["error"] as Map<*, *>)["data"] as Map<*, *>)["code"], refused.toString())
        Thread.sleep(1500) // the allowance refills
        val waits = (1..PlayerMcp.CONCURRENT).map { CompletableFuture.supplyAsync { call(token, "copilot_wait", mapOf("maxSeconds" to 3)) } }
        Thread.sleep(500)
        assertTrue(call(token, "copilot_wait", mapOf("maxSeconds" to 1)).startsWith("too many calls at once"))
        waits.forEach { assertTrue(it.get().contains("\"state\":\"none\""), it.get()) }
    }

    /** However many players' calls queue work for the game thread, one tick runs its budget of them and all of the operator's. */
    @Test fun playersCallsCannotHoldATick() {
        ticking = false; ticker.join()
        val ran = AtomicInteger()
        Agents.asPlayer { repeat(40) { Agents.onGame { Thread.sleep(10); ran.incrementAndGet() } } }
        val operatorsRan = java.util.concurrent.atomic.AtomicBoolean()
        val operators = Agents.onGame { operatorsRan.set(true); "done" }
        val start = System.nanoTime()
        Agents.tick()
        assertTrue(operatorsRan.get(), "the operator's closure ran in the tick")
        assertEquals("done", operators.get(1, java.util.concurrent.TimeUnit.SECONDS)) // its answer given just after it
        assertTrue(ran.get() in 1..10, "ran ${ran.get()} of 40 in one tick")
        assertTrue((System.nanoTime() - start) / 1_000_000 < 150)
        while (Agents.queued() > 0) Agents.tick()
        assertEquals(40, ran.get(), "the rest ran in later ticks")
    }

    /** A revoked token is refused at once, and what its AI was doing ends. */
    @Test fun aRevokedTokenStopsWorking() {
        TestUtils.getMockPlayer("pmgone").use { p ->
            val token = McpTokens.issue("pmgone", "")!!
            Copilot.command(p, "chop willows")
            assertEquals("running", (JSONValue.parse(call(token, "copilot_wait", mapOf("maxSeconds" to 2))) as Map<*, *>)["state"])
            assertEquals(true, post("/api/mcp-token/revoke", mapOf("token" to token)).second["revoked"])
            assertEquals(401, rpc(token, "tools/list").first)
            val until = System.currentTimeMillis() + 5000
            while (Copilot.session("pmgone")?.state != "stopped" && System.currentTimeMillis() < until) Thread.sleep(20)
            assertEquals("stopped", Copilot.session("pmgone")?.state)
            assertNull(Agents.get("pmgone"))
        }
    }

    /** A call whose game work waits for a tick when the world stops (no tick will come) is told when to call again,
     *  not cut off, and so is the operator's next call. */
    @Test fun aCallWaitingForItsTickAtTheStopIsToldToComeBack() {
        ticking = false; ticker.join() // the world's last tick has run
        val queued = Agents.onGame { "never" }
        Restart.stopping()
        try {
            val e = org.junit.jupiter.api.Assertions.assertThrows(java.util.concurrent.ExecutionException::class.java) { queued.get(1, java.util.concurrent.TimeUnit.SECONDS) }
            assertTrue(e.cause is Restart.Stopped)
            assertEquals(JSONValue.toJSONString(Restart.ANSWER) to false, Mcp.outcome { queued.get() })
            val r = rpc("s3cret", "tools/call", mapOf("name" to "observe", "arguments" to mapOf("player" to "pmstopped")), Access.TOKEN_HEADER).second["result"] as Map<*, *>
            val text = ((r["content"] as List<*>).single() as Map<*, *>)["text"].toString()
            assertEquals(Restart.RETRY_S.toLong(), (JSONValue.parse(text) as Map<*, *>)["retry_after"])
            assertEquals(false, r["isError"])
        } finally { Restart.restore() }
    }

    /** The port opens a moment before the characters are back: a call in between is answered once its own is in. */
    @Test fun aCallJustAfterARestartWaitsForItsCharacter() {
        val token = McpTokens.issue("pmsoon", "")!!
        Restart.expect()
        val asked = CompletableFuture.supplyAsync { call(token, "observe") }
        Thread.sleep(300); assertFalse(asked.isDone, "not told to log in")
        TestUtils.getMockPlayer("pmsoon").use { _ ->
            Restart.restore()
            assertEquals("pmsoon", (JSONValue.parse(asked.get(5, java.util.concurrent.TimeUnit.SECONDS)) as Map<*, *>)["username"])
        }
    }

    /** A restart (an update's zero): an AI's parked wait is answered, not dropped, and its next call is told to come
     *  back; once the world is back, its player's client rejoining finds the co-pilot running again on the same goal. */
    @Test fun aCopilotSessionAndAParkedWaitRideARestart() {
        val token = McpTokens.issue("pmride", "")!!
        val other = McpTokens.issue("pmridew", "")!!
        TestUtils.getMockPlayer("pmride").use { p ->
            driven(p, token, "mining copper")
            TestUtils.getMockPlayer("pmridew").use { _ ->
                val parked = CompletableFuture.supplyAsync { wait(other, 30) }
                Thread.sleep(400); assertFalse(parked.isDone, "it waits for its player")
                Restart.stopping()
                assertEquals(Restart.MESSAGE, parked.get(5, java.util.concurrent.TimeUnit.SECONDS)["message"])
                assertEquals(Restart.MESSAGE, (JSONValue.parse(call(token, "observe")) as Map<*, *>)["message"])
            }
        }
        // the old world's client left with it: its session ended there
        until { Copilot.session("pmride")?.state == "stopped" }
        Restart.restore()
        assertFalse(Restart.file().exists(), "read once")
        TestUtils.getMockPlayer("pmride").use { p ->
            until { Copilot.session("pmride")?.state == "running" }
            val s = Copilot.session("pmride")!!
            assertTrue(s.own); assertEquals("mining copper", s.goal)
            assertEquals("resumed: continue mining copper", wait(token)["next"])
            Copilot.command(p, "stop")
        }
    }

    /** An operator's tool call (a dispatcher's), as the MCP result carries it. */
    private fun operatorCall(tool: String, args: Map<String, Any?>): Map<*, *> =
        rpc("s3cret", "tools/call", mapOf("name" to tool, "arguments" to args), Access.TOKEN_HEADER).second["result"] as Map<*, *>
    private fun text(result: Map<*, *>) = ((result["content"] as List<*>).single() as Map<*, *>)["text"].toString()

    /** A dispatcher's co-pilot session (copilot_attach) rides a restart: once its person's client is back it has the
     *  controls again, and the key the dispatcher was given works as before, so it carries on without attaching again. */
    @Test fun aDispatchersCopilotSessionRidesARestartWithItsKey() {
        var key = ""
        try {
            TestUtils.getMockPlayer("pmdisp").use { p ->
                Copilot.command(p, "chop willows")
                assertFalse(Copilot.session("pmdisp")!!.own, "no AI of theirs is connected: a dispatcher's")
                key = (JSONValue.parse(text(operatorCall("copilot_attach", mapOf("id" to Copilot.session("pmdisp")!!.id)))) as Map<*, *>)["key"].toString()
                assertEquals("running", Copilot.session("pmdisp")?.state)
                Restart.stopping()
            }
            // the old world's client left with it: its session and key ended there
            until { platform.agent.AgentKeys.nameFor(key) == null }
            assertEquals("stopped", Copilot.session("pmdisp")?.state)
        } finally { Restart.restore() }
        TestUtils.getMockPlayer("pmdisp").use { p ->
            until { Copilot.session("pmdisp")?.state == "running" }
            assertEquals("chop willows", Copilot.session("pmdisp")!!.goal)
            assertEquals("pmdisp", platform.agent.AgentKeys.nameFor(key), "its key works again")
            val seen = operatorCall("observe", mapOf("key" to key))
            assertEquals(false, seen["isError"], text(seen))
            assertTrue(Copilot.requests().none { it["state"] == "requested" }, "nothing for the dispatcher to attach again")
            Copilot.command(p, "stop")
        }
    }

    /** A boss fight its AI handed off rides a restart: once the character is back, its session starts again on the same
     *  boss and stop condition, its kills and trips counted on, and the AI's next result shows it going. */
    @Test fun aFightRidesARestart() {
        val was = Fights.service
        val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
        Fights.service = { player, target -> asked.add("$player $target")
            if (asked.size == 1) CompletableFuture.completedFuture(mapOf<String, Any?>("result" to "killed", "kills" to 3, "ticks" to 900, "food_used" to 4))
            else CompletableFuture() } // a trip under way
        val token = McpTokens.issue("pmfightr", "")!!
        try {
            try {
                TestUtils.getMockPlayer("pmfightr").use { p ->
                    driven(p, token, "killing Graardor")
                    call(token, "fight", mapOf("target" to "General Graardor", "until_kills" to 10))
                    until { asked.size == 2 }
                    Restart.stopping()
                }
                until { Copilot.session("pmfightr")?.state == "stopped" }
                Fights.sessions.remove("pmfightr") // the old world's sessions went with it
            } finally { Restart.restore() }
            TestUtils.getMockPlayer("pmfightr").use { p ->
                until { asked.size == 3 }
                assertEquals("pmfightr General Graardor", asked.last())
                val f = (JSONValue.parse(call(token, "fight")) as Map<*, *>)["fight"] as Map<*, *>
                assertEquals(listOf("running", 3L, 1L, "10 kills"), listOf(f["state"], f["kills"], f["trips"], f["until"]), "$f")
                assertEquals("carried on after the world's restart for an update", f["note"])
                Copilot.command(p, "stop")
            }
        } finally { Fights.service = was; Fights.sessions.remove("pmfightr") }
    }
}
