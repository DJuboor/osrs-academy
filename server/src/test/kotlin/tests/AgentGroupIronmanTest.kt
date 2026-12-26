package tests

import TestUtils
import content.interfaces.BankInterface
import content.system.groupironman.GroupIronman
import core.ServerConstants
import core.game.node.entity.player.link.IronmanMode
import core.game.node.entity.player.link.request.trade.TradeContainer
import core.game.node.entity.player.link.request.trade.TradeModule
import core.game.node.item.Item
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.accounts.AccountAgents
import platform.accounts.Characters
import platform.accounts.LoginTokens
import platform.accounts.McpTokens.Grant
import platform.accounts.OAuth
import platform.accounts.WorldRow
import platform.agent.Agent
import platform.agent.Agents
import platform.agent.Mcp
import platform.agent.Tools
import platform.agent.Tutorial
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.sql.DriverManager
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors

/**
 * Group Iron Man for a player's agents: create_character's mode group starts a group or joins one that invited the name,
 * as the Magic Tutor's choices do on Tutorial Island, or create_group makes a whole group of one account's at once; the
 * first login takes the mode, and the bank tools' side group moves items through the group's storage.
 */
@Suppress("UNCHECKED_CAST")
class AgentGroupIronmanTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            BankInterface().defineInterfaceListeners()
            val dir = Files.createTempDirectory("agim").toFile()
            GroupIronman.file = { File(dir, "groups/group-ironman.json") }
        }
        private val pool = Executors.newCachedThreadPool { r -> Thread(r).also { it.isDaemon = true } }
    }

    private val db = File.createTempFile("agim", ".db").also { it.deleteOnExit() }
    private val was = listOf(Characters.here, Characters.rows, Characters.free, Characters.makeLogin, ServerConstants.IRONMAN)
    @Volatile private var ticking = false
    private var ticker: Thread? = null

    init {
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Characters.here = { 6 }
        Characters.rows = { listOf(WorldRow(6, "Express", "127.0.0.1", "Express", "live", false, false, false, 2)) }
        Characters.free = { true }; Characters.makeLogin = { true }
        ServerConstants.IRONMAN = true
    }

    @AfterEach fun off() {
        ticking = false; ticker?.join()
        LoginTokens.connect = null; db.delete()
        Characters.here = was[0] as () -> Int; Characters.rows = was[1] as () -> List<WorldRow>
        Characters.free = was[2] as (String) -> Boolean; Characters.makeLogin = was[3] as (String) -> Boolean
        ServerConstants.IRONMAN = was[4] as Boolean
    }

    private fun http(path: String, body: String, bearer: String): Map<*, *> {
        val c = URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Authorization", "Bearer $bearer")
        c.outputStream.use { it.write(body.toByteArray()) }
        return JSONValue.parse((if (c.responseCode < 400) c.inputStream else c.errorStream).bufferedReader().readText()) as Map<*, *>
    }

    /** An agent of [account]'s machine, with its own token, as `just agent` makes one. */
    private fun agentToken(account: String, agent: String): String {
        val machine = OAuth.grant(account, OAuth.client(OAuth.AGENT)!!, Grant.MANAGER)!!["access_token"].toString()
        http("/api/agents", """{"name":"$agent"}""", machine)
        return http("/api/agents/token", """{"name":"$agent"}""", machine)["access_token"].toString()
    }

    /** create_character as an agent calls it: its structuredContent. */
    private fun create(token: String, vararg args: Pair<String, Any?>): Map<*, *> {
        val body = JSONValue.toJSONString(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "tools/call",
            "params" to mapOf("name" to "create_character", "arguments" to mapOf("world" to "express", *args))))
        return (http("/mcp", body, token)["result"] as Map<*, *>)["structuredContent"] as Map<*, *>
    }

    /** Calls an agent tool off the game thread, as the MCP does, while this thread runs the world's ticks. */
    private fun call(tool: String, player: String, vararg args: Pair<String, Any?>): Map<String, Any?> {
        val f = pool.submit<Any?> { Tools.all.first { it.name == tool }.run(mapOf("player" to player, *args)) }
        while (!f.isDone) { Agents.tick(); TestUtils.advanceTicks(1, false); Thread.sleep(5) }
        return try { f.get() as Map<String, Any?> } catch (e: ExecutionException) { throw e.cause!! }
    }

    /** The MCP endpoint, with the world's ticks run beside it; an agent's token of [account]. */
    private fun serve(account: String, agent: String): String {
        Mcp.start(0)
        Mcp.context("/api/agents") { AccountAgents.handle(it) }
        ticking = true
        ticker = Thread { while (ticking) { Agents.tick(); Thread.sleep(5) } }.also { it.start() }
        return agentToken(account, agent)
    }

    @Test fun charactersJoinAGroupOneByOneAsTheyAreMade() {
        val token = serve("agimowner", "crew")
        val made = create(token, "name" to "agimlead", "mode" to "group", "group" to "Agent Crew", "invite" to listOf("agimmate"))
        assertEquals("agimlead@express", made["character"], made.toString())
        assertEquals(listOf("agimlead"), ((made["group"] as Map<*, *>)["members"] as List<*>).map { (it as Map<*, *>)["name"] })
        assertEquals(listOf("You invite agimmate to Agent Crew. They accept with the Magic Tutor, before they leave Tutorial Island."), made["invited"])
        assertEquals("agimmate@express", create(token, "name" to "agimmate", "mode" to "group", "group" to "agent crew")["character"], "the invited name joins")
        // an uninvited name is refused, and no character is made for it
        val refused = create(token, "name" to "agimthird", "mode" to "group", "group" to "Agent Crew")
        assertEquals("refused", refused["error"])
        assertTrue("agimthird has no invitation to it" in refused["message"].toString(), refused.toString())
        assertTrue(Characters.worldsOf("agimthird").isEmpty())
        // nor for one whose group could not hold those it invites
        val many = create(token, "name" to "agimthird", "mode" to "group", "group" to "Too Many", "invite" to List(GroupIronman.MAX) { "agimmany$it" })
        assertEquals("bad_arguments", many["error"], many.toString())
        assertTrue(Characters.worldsOf("agimthird").isEmpty())
        assertEquals("mode group needs group: the name of the group to start, or of one that invited this name", create(token, "name" to "agimfour", "mode" to "group")["message"])
        // the first login takes the mode: two members of one group, under the group's rules
        val lead = TestUtils.getMockPlayer("agimlead"); val mate = TestUtils.getMockPlayer("agimmate"); val ironman = TestUtils.getMockPlayer("agimiron")
        assertEquals("agimiron@express", create(token, "name" to "agimiron", "mode" to "hardcore")["character"])
        try {
            listOf(lead, mate, ironman).forEach { Tutorial.arrive(it) }
            assertEquals(IronmanMode.GROUP to IronmanMode.GROUP, lead.ironmanManager.mode to mate.ironmanManager.mode)
            assertEquals(listOf("agimlead", "agimmate"), GroupIronman.of(lead)!!.members)
            assertTrue(GroupIronman.same(lead, mate))
            assertEquals(IronmanMode.HARDCORE, ironman.ironmanManager.mode)
            assertFalse(GroupIronman.same(lead, ironman))
        } finally { listOf(lead, mate, ironman).forEach { it.close() } }
        // a deleted character leaves its group: its name, made again, is nobody's member
        assertEquals(null, platform.live.Account.dropHere("agimmate"))
        assertEquals(listOf("agimlead"), GroupIronman.of("agimlead")!!.members)
        assertEquals(null, GroupIronman.of("agimmate"))
    }

    @Test fun oneAgentMakesAWholeGroupAndPlaysIt() {
        val token = serve("agsoloowner", "solo")
        fun group(vararg names: String): Map<*, *> {
            val body = JSONValue.toJSONString(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to "tools/call",
                "params" to mapOf("name" to "create_group", "arguments" to mapOf("world" to "express", "name" to "Solo Crew", "characters" to names.toList()))))
            return (http("/mcp", body, token)["result"] as Map<*, *>)["structuredContent"] as Map<*, *>
        }
        // all or nothing: one bad name, and none is made nor any group started
        val bad = group("agsolo1", "agsolo2", "bad name!")
        assertEquals("bad_name!: names are 1-12 letters, numbers and spaces", bad["message"], bad.toString())
        assertTrue(listOf("agsolo1", "agsolo2").all { Characters.worldsOf(it).isEmpty() })
        assertTrue(GroupIronman.all().none { it.name == "Solo Crew" })
        val made = group("agsolo1", "agsolo2", "agsolo3")
        assertEquals(listOf("agsolo1@express", "agsolo2@express", "agsolo3@express"), made["characters"], made.toString())
        ticking = false; ticker?.join() // the tools' calls below tick the world themselves
        val (a, b, c) = listOf("agsolo1", "agsolo2", "agsolo3").map { TestUtils.getMockPlayer(it).also { p -> Tutorial.arrive(p) } }
        try {
            assertTrue(listOf(a, b, c).all { it.ironmanManager.mode == IronmanMode.GROUP })
            assertEquals(listOf("agsolo1", "agsolo2", "agsolo3"), GroupIronman.of(c)!!.members)
            // a member trades another, under the group's rule
            TradeModule.extend(a, b)
            val offer = TradeModule.getExtension(a)!!.container!!
            assertTrue(TradeContainer::class.java.getDeclaredMethod("tradeable", Item::class.java).apply { isAccessible = true }.invoke(offer, Item(Items.LOBSTER_379)) as Boolean)
            // the storage is shared: one deposits by bank_deposit's group side, another sees it and takes it out
            val storage = GroupIronman.of(a)!!.storage
            for (p in listOf(a, b)) { Agents.online[p.name] = Agent(p.name, live = true); p.inventory.clear(); p.bank.clear(); p.bank.open() }
            a.inventory.add(Item(Items.LOBSTER_379, 5))
            call("bank_deposit", a.name, "item" to "Lobster", "amount" to 3, "side" to "group")
            assertEquals(3, storage.getAmount(Items.LOBSTER_379)); assertEquals(0, a.bank.getAmount(Items.LOBSTER_379), "not the own bank")
            assertEquals(listOf(mapOf("name" to "Lobster", "count" to 3)), call("group_ironman", b.name)["storage"])
            assertEquals(listOf(mapOf("name" to "Lobster", "count" to 3)), (call("bank", b.name)["group"] as Map<*, *>)["storage"])
            call("bank_withdraw", b.name, "item" to "Lobster", "amount" to 2, "side" to "group")
            assertEquals(2, b.inventory.getAmount(Items.LOBSTER_379)); assertEquals(1, storage.getAmount(Items.LOBSTER_379))
            // side bank, the default, is the own bank again
            call("bank_deposit", b.name, "item" to "Lobster")
            assertEquals(2, b.bank.getAmount(Items.LOBSTER_379)); assertEquals(1, storage.getAmount(Items.LOBSTER_379))
        } finally { listOf(a, b, c).forEach { Agents.online.remove(it.name); it.close() } }
    }
}
