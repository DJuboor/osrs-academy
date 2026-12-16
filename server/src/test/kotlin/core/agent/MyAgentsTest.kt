package core.agent

import MockPlayer
import MockSession
import TestUtils
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.accounts.AccountAgents
import platform.accounts.AgentRuns
import platform.accounts.Characters
import platform.accounts.LoginTokens
import platform.accounts.WorldRow
import platform.agent.Agents
import platform.agent.Mcp
import platform.live.Access
import platform.live.Guesses
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.sql.DriverManager

/** The client's Agents panel and title screen (AccountAgents.mine): the account's agents and characters on every world
 *  of its group, read from the group's shared tables, for its own session or Remember-me token only. */
class MyAgentsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val db = File.createTempFile("myagents", ".db").also { it.deleteOnExit() }
    private val operator = File.createTempFile("operator", ".token").apply { writeText("s3cret"); deleteOnExit() }
    private val was = listOf(Access.file, Access.open, Characters.here, Characters.rows, Characters.free, Characters.makeLogin, Characters.guesses)
    @Volatile private var ticking = true
    private val ticker = Thread { while (ticking) { Agents.tick(); Thread.sleep(5) } }

    init {
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Access.file = { operator }; Access.open = { false }
        Characters.guesses = Guesses(perAddress = 10, inAll = Int.MAX_VALUE)
        // this world is Express (6); Quest (8) shares its accounts: two worlds of one group
        Characters.here = { 6 }
        Characters.rows = { listOf(WorldRow(6, "Express", "127.0.0.1", "Express", "live", false, false, false, 2),
            WorldRow(8, "Quest", "127.0.0.1", "Quest", "live", false, true, true, 3)) }
        Characters.free = { true }; Characters.makeLogin = { true }
        AgentRuns.clear()
        Characters.of("nobody") // a new database: what the last test's recorded as seen is forgotten
        Mcp.start(0)
        Mcp.context("/api/agents") { AccountAgents.handle(it) }
        ticker.start()
        // the members table's online world, as the login lock keeps it
        DriverManager.getConnection("jdbc:sqlite:${db.path}").use { c ->
            c.createStatement().use { it.executeUpdate("CREATE TABLE members (username VARCHAR(12), online INT, lastWorld INT)") }
        }
    }

    @Suppress("UNCHECKED_CAST")
    @AfterEach fun off() {
        ticking = false; ticker.join()
        LoginTokens.connect = null; db.delete()
        Access.file = was[0] as () -> File; Access.open = was[1] as () -> Boolean
        Characters.here = was[2] as () -> Int; Characters.rows = was[3] as () -> List<WorldRow>
        Characters.free = was[4] as (String) -> Boolean; Characters.makeLogin = was[5] as (String) -> Boolean
        Characters.guesses = was[6] as Guesses
    }

    private fun http(method: String, path: String, body: Map<String, Any?>? = null, headers: Map<String, String> = emptyMap()): Pair<Int, Map<*, *>> {
        val c = URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as HttpURLConnection
        c.requestMethod = method
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(JSONValue.toJSONString(body).toByteArray()) } }
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
        return code to ((JSONValue.parse(text) as? Map<*, *>) ?: emptyMap<Any, Any>())
    }

    private fun online(name: String, world: Int) = DriverManager.getConnection("jdbc:sqlite:${db.path}").use { c ->
        c.prepareStatement("INSERT INTO members (username, online, lastWorld) VALUES (?, 1, ?)").use { it.setString(1, name); it.setInt(2, world); it.executeUpdate() }
    }

    /** zander: himself on Express and on Quest, his agent woody's alt on Quest; woox is another account. */
    private fun accounts(): String {
        Characters.seen("zander", 6, now = 1000L); Characters.seen("zander", 8, now = 2000L)
        assertEquals(null, AccountAgents.register("zander", "woody"))
        val alt = Characters.create("zander", 8, "Woody Alt", "198.51.100.7")
        AccountAgents.own("zander", "woody", alt.name, 8)
        Characters.seen("woox", 6); Characters.seen("woox", 8)
        assertEquals(null, AccountAgents.register("woox", "other"))
        return LoginTokens.issue("zander", "test")!!
    }

    @Suppress("UNCHECKED_CAST")
    private fun chars(m: Map<*, *>, group: String) = (m[group] as List<Map<String, Any?>>)

    /** Every world's characters of the account, its own and its agents', and nobody else's. */
    @Suppress("UNCHECKED_CAST")
    @Test fun listsOnlyTheAccountsOwnAcrossWorlds() {
        val token = accounts()
        val (code, m) = http("POST", "/api/agents/mine", mapOf("player" to "zander", "token" to token))
        assertEquals(200, code, m.toString())
        assertEquals("zander", m["account"])
        assertEquals(listOf("zander@express", "zander@quest"), chars(m, "own").map { it["character"] })
        val agents = m["agents"] as List<Map<String, Any?>>
        assertEquals(listOf("woody"), agents.map { it["name"] }, "woox's agent is not listed")
        assertEquals(listOf("woody_alt@quest"), (agents[0]["characters"] as List<Map<String, Any?>>).map { it["character"] })
        assertTrue("woox" !in m.toString(), m.toString())
    }

    /** No key and no token, a wrong token, or another account's token: refused. */
    @Test fun refusesAnonymousAndWrongTokens() {
        val token = accounts()
        assertEquals(401, http("GET", "/api/agents/mine?player=zander").first, "no session key")
        assertEquals(401, http("POST", "/api/agents/mine", mapOf("player" to "zander")).first, "no token")
        assertEquals(401, http("POST", "/api/agents/mine", mapOf("player" to "zander", "token" to "A".repeat(20))).first, "a wrong token")
        assertEquals(401, http("POST", "/api/agents/mine", mapOf("player" to "woox", "token" to token)).first, "zander's token for woox")
        assertEquals(401, http("POST", "/api/agents/mine/pause", mapOf("player" to "zander", "character" to "woody_alt@quest")).first, "a command with nothing")
        // the session key travels in the clear: alone it pauses, resumes or stops nothing; with this login's secret it does
        TestUtils.getMockPlayer("zander").use { p ->
            val secret = "0123456789abcdef0123456789abcdef"
            p.session.loginSecret = secret
            val key = Access.issue(p)
            val body = mapOf("player" to "zander", "character" to "woody_alt@quest")
            for (cmd in listOf("pause", "resume", "stop")) assertEquals(401, http("POST", "/api/agents/mine/$cmd", body, mapOf(Access.KEY_HEADER to key)).first, cmd)
            assertEquals(404, http("POST", "/api/agents/mine/pause", body, mapOf(Access.KEY_HEADER to key, Access.LOGIN_HEADER to secret)).first, "let through: no run plays it")
        }
    }

    /** Each character's world and status: an agent run's (and its pause), an AI-driven mark, the person online, offline. */
    @Suppress("UNCHECKED_CAST")
    @Test fun saysEachCharactersWorldAndStatus() {
        val token = accounts()
        AgentRuns.beat("zander", AgentRuns.id("woody_alt", 8), "woody", "spark", "train mining", "qwen", "running", 0L, listOf("mining copper at Lumbridge"), start = true)
        Characters.drive("zander", "zander", 8) // the player's own AI (a co-pilot) on Quest
        online("woody_alt", 8); online("zander", 8)
        fun read(): Map<*, *> = http("POST", "/api/agents/mine", mapOf("player" to "zander", "token" to token)).second
        var m = read()
        val own = chars(m, "own").associateBy { it["character"] }
        assertEquals("running", own["zander@quest"]!!["status"], "an AI plays it on Quest")
        assertEquals(8L, own["zander@quest"]!!["worldId"]); assertEquals("Quest", own["zander@quest"]!!["worldName"]); assertEquals(3L, own["zander@quest"]!!["number"])
        assertEquals("offline", own["zander@express"]!!["status"])
        val woody = (m["agents"] as List<Map<String, Any?>>)[0]
        assertEquals("running", woody["status"]); assertEquals("Quest", woody["worldName"]); assertEquals(3L, woody["number"]); assertEquals("spark", woody["machine"])
        val alt = (woody["characters"] as List<Map<String, Any?>>)[0]
        assertEquals("mining copper at Lumbridge", alt["line"]); assertEquals("train mining", alt["goal"])
        // paused from the panel, on this world, for a run on the other
        val (code, said) = http("POST", "/api/agents/mine/pause", mapOf("player" to "zander", "token" to token, "character" to "woody_alt@quest"))
        assertEquals(200, code, said.toString())
        m = read()
        assertEquals("paused", (m["agents"] as List<Map<String, Any?>>)[0]["status"])
        // the run gone and the AI's mark gone: the person online there, then nobody
        AgentRuns.beat("zander", AgentRuns.id("woody_alt", 8), "woody", "spark", "", "", "stopped", 0L, emptyList(), start = false)
        Characters.undrive("zander", 8)
        m = read()
        assertEquals("online", chars(m, "own").first { it["character"] == "zander@quest" }["status"])
        assertEquals("online", ((m["agents"] as List<Map<String, Any?>>)[0]["characters"] as List<Map<String, Any?>>)[0]["status"])
        assertEquals("offline", (m["agents"] as List<Map<String, Any?>>)[0]["status"], "an agent whose characters no AI plays is offline")
    }

    /** The Fleet panel's line: a character on this world in the Wilderness at low hitpoints says so, with the skill it
     *  trains now, its total level, and its overall rank now and at the end of yesterday. */
    @Test fun saysHitpointsWildernessSkillAndRank() {
        val token = accounts()
        val n = core.game.node.entity.skill.Skills.SKILL_NAME.size
        val dir = kotlin.io.path.createTempDirectory("myagents-ranks").toFile().also { it.deleteOnExit() }
        fun char(name: String, level: Int) = platform.live.Academy.Char(name, true, IntArray(n) { level }, DoubleArray(n) { level * 1e3 }, emptyList(), emptyList(), emptyList(), 0, 0, 0, 0, 0)
        val day = 86_400_000L * 20_000
        platform.live.Hiscores.refresh(File(dir, "none"), File(dir, "hiscores.tsv"), now = day - 1000) { listOf(char("rival", 50), char("zander", 40)) }
        platform.live.Hiscores.refresh(File(dir, "none"), File(dir, "hiscores.tsv"), now = day + 1000) { listOf(char("rival", 50), char("zander", 60)) }
        TestUtils.getMockPlayer("zander").use { p ->
            p.skullManager.isWilderness = true; p.skullManager.level = 28
            p.skills.lifepoints = 12
            p.skills.addExperience(core.game.node.entity.skill.Skills.WOODCUTTING, 50.0)
            val zander = chars(http("POST", "/api/agents/mine", mapOf("player" to "zander", "token" to token)).second, "own").first { it["character"] == "zander@express" }
            assertEquals(12L, zander["hp"]); assertEquals(p.skills.maximumLifepoints.toLong(), zander["maxHp"])
            assertEquals(28L, zander["wilderness"])
            assertEquals("Woodcutting", zander["skill"])
            assertTrue("total" in zander, zander.toString())
            assertEquals(1L, zander["rank"], "above rival now"); assertEquals(2L, zander["rankYesterday"], "below rival when yesterday ended")
            val quest = chars(http("POST", "/api/agents/mine", mapOf("player" to "zander", "token" to token)).second, "own").first { it["character"] == "zander@quest" }
            assertEquals(null, quest["hp"], "another world's live state is not this world's to say")
        }
    }

    private fun messages(p: MockPlayer): List<String> = core.net.packet.PacketWriteQueue.flush().let { (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) } }

    /** The account's other characters' level-ups and low hitpoints reach its own session as game messages; the character
     *  itself is not told. */
    @Test fun alertsReachTheOwnersSession() {
        accounts()
        TestUtils.getMockPlayer("zander").use { me -> TestUtils.getMockPlayer("woody_alt").use { alt ->
            platform.live.FleetAlerts.tick() // the first look: nothing to compare
            alt.skills.addExperience(core.game.node.entity.skill.Skills.WOODCUTTING, 2000.0)
            alt.skills.lifepoints = 2
            platform.live.FleetAlerts.tick()
            val said = messages(me)
            assertTrue(said.any { "Woody Alt advanced a Woodcutting level: ${alt.skills.getStaticLevel(core.game.node.entity.skill.Skills.WOODCUTTING)}." in it }, said.toString())
            assertTrue(said.any { "Woody Alt's hitpoints are low: 2/${alt.skills.maximumLifepoints}." in it }, said.toString())
            platform.live.FleetAlerts.tick()
            assertEquals(said.size, messages(me).size, "each told once")
            assertTrue(messages(alt).none { "Woody Alt" in it }, "the character itself is not told")
        } }
    }

    /** The Fleet view's feed: each of the account's characters in this world, live, with the players and NPCs about it
     *  and what it fights, as offsets from its tile; nobody else's characters. */
    @Suppress("UNCHECKED_CAST")
    @Test fun nearSaysWhereEachOwnCharacterIsAndWhatIsAbout() {
        val token = accounts()
        TestUtils.getMockPlayer("zander").use { me -> TestUtils.getMockPlayer("woody_alt").use { alt ->
        TestUtils.getMockPlayer("stranger").use { other -> TestUtils.getMockPlayer("woox").use { _ ->
            me.location = core.game.world.map.Location.create(3222, 3218, 0)
            alt.location = core.game.world.map.Location.create(3100, 3300, 0)
            other.location = core.game.world.map.Location.create(3103, 3298, 0)
            val cow = core.game.node.entity.npc.NPC(81, core.game.world.map.Location.create(3101, 3301, 0)).also { it.isWalks = false; it.init() }
            try {
                alt.properties.combatPulse.setVictim(cow)
                alt.skills.lifepoints = 3
                val (code, m) = http("POST", "/api/agents/mine/near", mapOf("player" to "zander", "token" to token))
                assertEquals(200, code, m.toString())
                val chars = m["characters"] as List<Map<String, Any?>>
                assertEquals(listOf("woody_alt@express", "zander@express"), chars.map { it["character"] as String }.sorted(), "the account's own here, nobody else's")
                val a = chars.first { it["character"] == "woody_alt@express" }
                assertEquals(listOf(3100L, 3300L, 0L), listOf(a["x"], a["y"], a["z"]))
                assertEquals(3L, a["hp"]); assertEquals(alt.skills.maximumLifepoints.toLong(), a["maxHp"])
                assertTrue("prayer" in a && "maxPrayer" in a, a.toString())
                assertEquals(listOf(listOf(3L, -2L)), a["players"], "the stranger, three east and two south")
                assertTrue(listOf(1L, 1L) in (a["npcs"] as List<*>), a.toString())
                assertEquals(mapOf("dx" to 1L, "dy" to 1L, "name" to cow.name), a["target"])
                assertEquals(401, http("POST", "/api/agents/mine/near", mapOf("player" to "zander", "token" to "wrong")).first)
            } finally { cow.clear() }
        } } } }
    }
    /** The swarm bank: every bank of the account's own characters in this world as one, each item's total with who holds
     *  it, an offline character's from its save and an online one's live, a private bank too (it is the owner's own);
     *  nobody else's. */
    @Suppress("UNCHECKED_CAST")
    @Test fun bankAddsUpTheAccountsOwnBanksLiveOrSaved() {
        val token = accounts()
        val saves = File(core.ServerConstants.PLAYER_SAVE_PATH ?: "data/players").also { it.mkdirs() }
        // woody_alt is offline: its save's bank, kept private from the hiscores
        val alt = File(saves, "woody_alt.json")
        alt.writeText("""{"skills":[],"core_data":{"inventory":[],"bank":[{"id":"995","amount":"500"},{"id":"1333","amount":"2"},{"id":"1","amount":"3"}],"equipment":[]},
            "attributes":[{"type":"bool","key":"academy:hiscores:bank-private","value":true}]}""")
        try {
            TestUtils.getMockPlayer("zander").use { me -> TestUtils.getMockPlayer("woox").use { other ->
                me.bank.add(core.game.node.item.Item(995, 1000)); me.bank.add(core.game.node.item.Item(1333, 1))
                other.bank.add(core.game.node.item.Item(4151, 1))
                val (code, m) = http("POST", "/api/agents/mine/bank", mapOf("player" to "zander", "token" to token))
                assertEquals(200, code, m.toString())
                val items = (m["items"] as List<Map<String, Any?>>).associateBy { (it["id"] as Long).toInt() }
                assertEquals(setOf(995, 1333, 1), items.keys, "the account's own banks, nobody else's")
                assertEquals(1500L, items[995]!!["total"]); assertEquals(3L, items[1333]!!["total"])
                fun who(id: Int) = (items[id]!!["holders"] as List<Map<String, Any?>>).map { it["character"] to it["count"] }
                assertEquals(listOf("zander@express" to 1L, "woody_alt@express" to 2L), who(1333))
                assertEquals(listOf("woody_alt@express" to 3L), who(1))
                val chars = (m["characters"] as List<Map<String, Any?>>).associateBy { it["character"] }
                assertEquals(true, chars["zander@express"]!!["live"]); assertEquals(false, chars["woody_alt@express"]!!["live"])
                assertEquals(3L, m["kinds"]); assertEquals(3L, chars["woody_alt@express"]!!["kinds"])
                // what everything is worth at the exchange's guide, and what the exchange does not price
                val priced = AccountAgents.bank(listOf(AccountAgents.Bank("zander", true, listOf(995 to 1000, 1333 to 1)),
                    AccountAgents.Bank("woody_alt", false, listOf(995 to 500, 1333 to 2, 1 to 3))), mapOf(1333 to 15_000))
                val by = (priced["items"] as List<Map<String, Any?>>).associateBy { it["id"] }
                assertEquals(45_000L, by[1333]!!["value"]); assertEquals(1500L, by[995]!!["value"]); assertEquals(0L, by[1]!!["value"])
                assertEquals(46_500L, priced["value"]); assertEquals(1, priced["unpriced"])
                assertEquals(listOf(1333, 995, 1), by.keys.toList(), "the most valuable first")
                assertEquals(listOf(16_000L, 30_500L), (priced["characters"] as List<Map<String, Any?>>).map { it["value"] })
                assertEquals(401, http("POST", "/api/agents/mine/bank", mapOf("player" to "zander", "token" to "wrong")).first)
            } }
        } finally { alt.delete() }
    }

    /** Each holder says where the item sits in that character's own bank, as the game lays it out: its tab (1-9 the
     *  player's tabs, 10 the main tab after them) and its slot; a live bank's and a save's alike. */
    @Suppress("UNCHECKED_CAST")
    @Test fun bankSaysWhereEachItemSitsInItsBank() {
        val token = accounts()
        val saves = File(core.ServerConstants.PLAYER_SAVE_PATH ?: "data/players").also { it.mkdirs() }
        // woody_alt's save: scimitars in slot 0, its tab 1; coins in slot 2, the main tab's
        val alt = File(saves, "woody_alt.json")
        val tabs = (0..10).joinToString(",") { """{"index":"$it","startSlot":"${if (it <= 1) 0 else 2}"}""" }
        alt.writeText("""{"skills":[],"core_data":{"inventory":[],"bank":[{"id":"1333","amount":"2","slot":"0"},{"id":"995","amount":"500","slot":"2"}],
            "bankTabs":[$tabs],"equipment":[]}}""")
        try {
            TestUtils.getMockPlayer("zander").use { me ->
                me.bank.add(core.game.node.item.Item(995, 1000)); me.bank.add(core.game.node.item.Item(1333, 1))
                // the first slot in tab 1, the rest in the main tab
                val starts = me.bank.tabStartSlot
                for (t in starts.indices) starts[t] = if (t <= 1) 0 else 1
                val first = me.bank.get(0).id
                val (code, m) = http("POST", "/api/agents/mine/bank", mapOf("player" to "zander", "token" to token))
                assertEquals(200, code, m.toString())
                val items = (m["items"] as List<Map<String, Any?>>).associateBy { (it["id"] as Long).toInt() }
                fun at(id: Int, who: String) = (items[id]!!["holders"] as List<Map<String, Any?>>).first { it["character"] == who }.let { it["tab"] to it["slot"] }
                assertEquals(1L to 0L, at(first, "zander@express"), "live: its first slot, in tab 1")
                assertEquals(10L to 1L, at(if (first == 995) 1333 else 995, "zander@express"), "live: the main tab's")
                assertEquals(1L to 0L, at(1333, "woody_alt@express"), "saved: slot 0, tab 1")
                assertEquals(10L to 2L, at(995, "woody_alt@express"), "saved: slot 2, the main tab")
            }
        } finally { alt.delete() }
    }

    /** The quest journal across characters: every quest the world has, each with how many of the account's characters
     *  in this world finished it and each one's stage (an online character's live, an offline one's from its save), the
     *  most finished first; nobody else's. */
    @Suppress("UNCHECKED_CAST")
    @Test fun questsSayWhichCharactersFinishedEachLiveOrSaved() {
        val token = accounts()
        val quests = core.game.node.entity.player.link.quest.QuestRepository.getQuests()
        val cook = quests[content.data.Quests.COOKS_ASSISTANT]!!
        val demon = quests[content.data.Quests.DEMON_SLAYER]!!
        val saves = File(core.ServerConstants.PLAYER_SAVE_PATH ?: "data/players").also { it.mkdirs() }
        // woody_alt is offline: its save's stages, Cook's Assistant done and Demon Slayer under way
        val alt = File(saves, "woody_alt.json")
        alt.writeText("""{"skills":[],"core_data":{"inventory":[],"bank":[],"equipment":[]},
            "quests":{"points":"1","questStages":[{"questId":"${cook.index}","questStage":"100"},{"questId":"${demon.index}","questStage":"2"}]}}""")
        try {
            TestUtils.getMockPlayer("zander").use { me -> TestUtils.getMockPlayer("woox").use { other ->
                me.questRepository.setStageNonmonotonic(cook, 100)
                other.questRepository.setStageNonmonotonic(demon, 100)
                val (code, m) = http("POST", "/api/agents/mine/quests", mapOf("player" to "zander", "token" to token))
                assertEquals(200, code, m.toString())
                val chars = (m["characters"] as List<Map<String, Any?>>).map { it["character"] }
                assertEquals(setOf("zander@express", "woody_alt@express"), chars.toSet(), "the account's own, nobody else's")
                assertEquals(listOf(true, false), listOf("zander@express", "woody_alt@express").map { c -> (m["characters"] as List<Map<String, Any?>>).first { it["character"] == c }["live"] })
                val list = m["quests"] as List<Map<String, Any?>>
                assertEquals(quests.size, list.size, "every quest the world has")
                val by = list.associateBy { it["quest"] }
                fun stage(q: String, c: String) = (by[q]!!["stages"] as List<*>)[chars.indexOf(c)]
                assertEquals(2L, by["Cook's Assistant"]!!["done"]); assertEquals(100L, stage("Cook's Assistant", "woody_alt@express"))
                assertEquals(0L, by["Demon Slayer"]!!["done"], "woox's is not the account's"); assertEquals(1L, by["Demon Slayer"]!!["started"])
                assertEquals(2L, stage("Demon Slayer", "woody_alt@express")); assertEquals(0L, stage("Demon Slayer", "zander@express"))
                assertEquals("Cook's Assistant", list[0]["quest"], "the most finished first")
                assertEquals(401, http("POST", "/api/agents/mine/quests", mapOf("player" to "zander", "token" to "wrong")).first)
            } }
        } finally { alt.delete() }
    }

    /** Idle ticks: each of the account's AI-driven characters in this world with the share of its ticks spent idle in
     *  the last hour and since login, its longest idle stretch and how long it has been idle now (seconds); a character
     *  no AI drives is not listed, nor anybody else's. */
    @Suppress("UNCHECKED_CAST")
    @Test fun idleSaysHowEachAiDrivenCharacterSpendsItsTicks() {
        val token = accounts()
        val now = System.currentTimeMillis()
        val alt = platform.agent.Agent("woody_alt", live = true).also { Agents.online["woody_alt"] = it }
        val other = platform.agent.Agent("woox", live = true).also { Agents.online["woox"] = it }
        try {
            repeat(20) { alt.idle.tick(true, now) }; repeat(30) { alt.idle.tick(false, now) }; repeat(10) { alt.idle.tick(true, now) }
            repeat(5) { other.idle.tick(true, now) }
            val (code, m) = http("POST", "/api/agents/mine/idle", mapOf("player" to "zander", "token" to token))
            assertEquals(200, code, m.toString())
            val chars = m["characters"] as List<Map<String, Any?>>
            assertEquals(listOf("woody_alt@express"), chars.map { it["character"] }, "zander has no AI here; woox is not the account's")
            val a = chars[0]
            assertEquals(60L, a["hourTicks"]); assertEquals(50L, a["hourIdle"], "percent idle in the last hour")
            assertEquals(60L, a["loginTicks"]); assertEquals(50L, a["loginIdle"])
            val tick = core.ServerConstants.TICK_MS
            assertEquals(20 * tick / 1000, a["longest"]); assertEquals(10 * tick / 1000, a["idleNow"])
            assertEquals(401, http("POST", "/api/agents/mine/idle", mapOf("player" to "zander", "token" to "wrong")).first)
        } finally { Agents.online.remove("woody_alt"); Agents.online.remove("woox") }
    }
}
