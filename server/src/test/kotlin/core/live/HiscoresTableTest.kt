package core.live

import TestUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import core.game.node.entity.player.info.login.PlayerSaveParser
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.item.Item
import core.game.system.command.PlayerCommands
import core.game.world.repository.Repository
import platform.live.HiscoresPrivacyCommands
import core.game.node.entity.skill.Skills
import platform.live.Actor
import platform.live.Hiscores
import platform.live.Profiles
import content.data.BossKillCounter
import content.system.CollectionLog
import java.io.File
import java.nio.file.Files

/** The website's hiscores (platform.live.Hiscores): rankings from a table built from the saves, never a save per request. */
class HiscoresTableTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun save(dir: File, name: String, vararg xp: Pair<Int, Int>): File = File(dir, "$name.json").apply {
        writeText("""{"skills":[${xp.joinToString(",") { (id, x) -> """{"id":"$id","static":"${1 + x / 1000}","experience":"$x.0"}""" }}]}""")
    }

    private fun names(view: Map<String, Any?>) = (view["rows"] as List<*>).map { (it as Map<*, *>)["name"] }

    @Test fun aSkillRanksByXpAndOverallByTotalLevelAmongOneKindOnly() {
        // Given three people's saves and an RL arena fighter's
        val dir = Files.createTempDirectory("hs").toFile()
        save(dir, "alice", 0 to 5000, 8 to 9000)
        save(dir, "bob", 0 to 7000)
        save(dir, "carol", 8 to 20000)
        save(dir, "rl_fighter", 0 to 99000)
        // When the table is built
        val t = Hiscores.build(dir, emptyList(), emptyMap())
        // Then Attack ranks those with Attack XP, most first, and the fighter only among the bots
        val attack = Hiscores.view(t, 0, Actor.PERSON, 1, 25, null)
        assertEquals(listOf("bob", "alice"), names(attack))
        assertEquals(mapOf("rank" to 1, "name" to "bob", "level" to 8, "xp" to 7000L, "time" to 0L, "ai" to 0, "bot" to 0), (attack["rows"] as List<*>)[0])
        assertEquals(listOf("rl_fighter"), names(Hiscores.view(t, 0, Actor.BOT, 1, 25, null)))
        // And overall ranks everyone by total level
        assertEquals(listOf("carol", "alice", "bob"), names(Hiscores.view(t, -1, Actor.PERSON, 1, 25, null)))
        // And the everyone view (the default) ranks the fighter among the people, its % AI the signal
        val all = Hiscores.view(t, 0, Hiscores.EVERYONE, 1, 25, null)
        assertEquals(listOf("rl_fighter", "bob", "alice"), names(all))
        assertEquals(listOf(100, 0, 0), (all["rows"] as List<*>).map { (it as Map<*, *>)["ai"] })
    }

    @Test fun dungeoneeringIsRankedAndCountsInTheTotals() {
        // Given a save with XP in the 25th skill
        val dir = Files.createTempDirectory("hs").toFile()
        save(dir, "delver", 0 to 2000, Skills.DUNGEONEERING to 50000)
        val t = Hiscores.build(dir, emptyList(), emptyMap())
        // Then Dungeoneering has its ranking, and overall counts its level and XP
        val view = Hiscores.view(t, Hiscores.skill("dungeoneering")!!, Actor.PERSON, 1, 25, null)
        assertEquals(mapOf("rank" to 1, "name" to "delver", "level" to 51, "xp" to 50000L, "time" to 0L, "ai" to 0, "bot" to 0), (view["rows"] as List<*>).single())
        assertEquals(25, (view["skills"] as List<*>).size - 1)
        val overall = (Hiscores.view(t, -1, Actor.PERSON, 1, 25, null)["rows"] as List<*>).single() as Map<*, *>
        assertEquals(23 + 3 + 51, overall["level"]); assertEquals(52000L, overall["xp"])
    }

    @Test fun aRowSaysTheShareOfItsXpAnAiGained() {
        // Given a person with 8,000 Attack and 2,000 Woodcutting XP of which an AI gained 2,000 and 2,000 and their own
        // script 1,000 Attack, and a resident
        val dir = Files.createTempDirectory("hs").toFile()
        save(dir, "pat", 0 to 8000, 8 to 2000)
        save(dir, "old", 0 to 500)
        val t = Hiscores.build(dir, emptyList(), emptyMap())
        val resident = Hiscores.Row("resi", Actor.RESIDENT, t.rows[0].levels, t.rows[0].xp, 0)
        val ai = { name: String -> if (name == "pat") DoubleArray(Skills.NUM_SKILLS).also { it[0] = 2000.0; it[8] = 2000.0 } else null }
        val script = { name: String -> if (name == "pat") DoubleArray(Skills.NUM_SKILLS).also { it[0] = 1000.0 } else null }
        fun row(skill: Int, name: String) = (Hiscores.view(t, skill, Actor.PERSON, 1, 25, name, ai, script)["rows"] as List<*>).map { it as Map<*, *> }.single { it["name"] == name }
        fun share(skill: Int, name: String) = row(skill, name)["ai"]
        // Then each skill and the whole say their own share, and XP nobody counted is the person's
        assertEquals(25, share(0, "pat")); assertEquals(100, share(8, "pat")); assertEquals(40, share(-1, "pat"))
        assertEquals(0, share(0, "old"))
        // And the share a script played (a bot's, not a model's) beside it
        assertEquals(12, row(0, "pat")["bot"]); assertEquals(0, row(8, "pat")["bot"]); assertEquals(10, row(-1, "pat")["bot"])
        // And a resident's is all of it by definition, a model's
        assertEquals(100, Hiscores.share(resident, 0, null)); assertEquals(0, Hiscores.botShare(resident, 0, null))
        // And a scripted bot's is none at all, and its time is not counted: it is no AI and has no player
        val bot = Hiscores.Row("old_miner", Actor.BOT, t.rows[0].levels, t.rows[0].xp, 0)
        assertNull(Hiscores.share(bot, 0, null)); assertNull(Hiscores.botShare(bot, 0, null)); assertNull(Hiscores.time(bot, -1))
    }

    /** The owner's character, once logged in by the agent layer for a test, stayed a resident and read 100% AI. */
    @Test fun aCharacterSeenAtTheClientIsNeverAResident() {
        TestUtils.getMockPlayer("clientpat").use { p ->
            platform.live.Academy.live(p)
            platform.live.Academy.sawAgent("clientpat")
            assertEquals("person", platform.live.Academy.kind("clientpat"))
            assertEquals(Actor.PERSON, Hiscores.who("clientpat", Actor.RESIDENT))
        }
    }

    @Test fun aRowSaysTheTimePlayedAndTheTimeInEachSkill() {
        // Given a save that has played an hour, 20 minutes of it in Attack
        val dir = Files.createTempDirectory("hs").toFile()
        File(dir, "timed.json").writeText("""{"skills":[{"id":"0","static":"10","experience":"1200.0"}],"attributes":[""" +
            """{"type":"int","key":"academy:played-s","value":"3600"},{"type":"long","key":"academy:skill-ms:0","value":"1200000"}]}""")
        val t = Hiscores.build(dir, emptyList(), emptyMap())
        fun time(skill: Int) = ((Hiscores.view(t, skill, Actor.PERSON, 1, 25, null)["rows"] as List<*>).single() as Map<*, *>)["time"]
        // Then overall says the hour and Attack its 20 minutes
        assertEquals(3600L, time(-1)); assertEquals(1200L, time(0))
        // And the cache file keeps both
        val cache = File(dir, "cache/hiscores.tsv")
        Hiscores.write(cache, t.rows)
        val read = Hiscores.read(cache)["timed"]!!
        assertEquals(3600L, read.played); assertEquals(1200L, read.skillSeconds[0])
    }

    @Test fun anXpDropCreditsTheTimeSinceTheLastToEverySkillGainingOnThatTick() {
        TestUtils.getMockPlayer("timepat").use { p ->
            p.setAttribute("tutorial:complete", true)
            val tick = core.ServerConstants.TICK_MS
            fun at(ticks: Int) = core.api.setAttribute(p, "/save:academy:played-ticks", ticks)
            fun ms(skill: Int) = platform.scaling.Telemetry.skillMs(p, skill)
            // Given a session's first drop, which has nothing before it to count
            at(100); p.skills.addExperience(Skills.ATTACK, 10.0)
            assertEquals(0L, ms(Skills.ATTACK))
            // When ten ticks later a hit gives Attack and Hitpoints XP together
            at(110); p.skills.addExperience(Skills.ATTACK, 10.0); p.skills.addExperience(Skills.HITPOINTS, 10.0)
            // Then each gets the ten ticks
            assertEquals(10 * tick, ms(Skills.ATTACK)); assertEquals(10 * tick, ms(Skills.HITPOINTS))
            // And a drop after a long idle counts only up to the cap
            at(110 + (10 * platform.scaling.Telemetry.GAP_CAP_MS / tick).toInt()); p.skills.addExperience(Skills.ATTACK, 10.0)
            assertEquals(10 * tick + platform.scaling.Telemetry.GAP_CAP_MS, ms(Skills.ATTACK))
        }
    }

    /** A player's own AI playing their character with no client made them a resident, all their XP the AI's. */
    @Test fun aPersonsOwnAiKeepsTheirCharacterAPerson() {
        assertEquals(Actor.RESIDENT, Hiscores.who("resi", Actor.RESIDENT))
        platform.agent.PlayerMcp.clientless.add("player_a")
        try { assertEquals(Actor.PERSON, Hiscores.who("player_a", Actor.RESIDENT)) } finally { platform.agent.PlayerMcp.clientless.remove("player_a") }
    }

    /** The owner's agents played their own characters through the player MCP with no client, so the roster never
     *  learned them as agents: they and their alts were ranked as people. */
    @Test fun theOwnersAgentsCharactersAndTheirAltsAreResidentsThoughPlayedWithNoClient() {
        val db = File.createTempFile("hsagents", ".db").also { it.deleteOnExit() }
        val wasHere = platform.accounts.Characters.here
        val wasToml = core.game.system.config.ServerConfigParser.tomlData
        platform.accounts.LoginTokens.connect = { java.sql.DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        platform.accounts.Characters.here = { 6 }
        core.game.system.config.ServerConfigParser.tomlData = com.moandjiezana.toml.Toml().read("[world]\nowners = [\"hsowner\"]")
        try {
            // Given the owner's agent "wrenny" playing its own character, another account's agent its own, and a player's own AI
            platform.accounts.AccountAgents.own("hsowner", "wrenny", "wrenny", 6)
            platform.accounts.AccountAgents.own("hsplayer", "helper", "botpal", 6)
            for (n in listOf("wrenny", "botpal", "player_b")) platform.agent.PlayerMcp.clientless.add(n)
            val dir = Files.createTempDirectory("hs").toFile()
            for (n in listOf("wrenny", "wrenny_fetch1", "botpal", "player_b")) save(dir, n, 0 to 5000)
            // When the table is built
            val t = Hiscores.build(dir, emptyList(), emptyMap())
            // Then the owner's agent's character and its alt are residents
            assertEquals(listOf("wrenny", "wrenny_fetch1"), names(Hiscores.view(t, 0, Actor.RESIDENT, 1, 25, null)))
            // And a player's own AI, or their own agent, keeps their character a person
            assertEquals(listOf("botpal", "player_b"), names(Hiscores.view(t, 0, Actor.PERSON, 1, 25, null)))
        } finally {
            for (n in listOf("wrenny", "botpal", "player_b")) platform.agent.PlayerMcp.clientless.remove(n)
            platform.accounts.LoginTokens.connect = null; db.delete()
            platform.accounts.Characters.here = wasHere
            core.game.system.config.ServerConfigParser.tomlData = wasToml
        }
    }

    /** The Ladder's anchors and the Bench bots' fighters were ranked among the residents. */
    @Test fun theLaddersHouseCharactersAreOnNoBoard() {
        // Given saves of an anchor's bodies, a Bench bot's fighter and a person
        platform.live.Ladder.benched("hsbench_5_5")
        val dir = Files.createTempDirectory("hs").toFile()
        for (n in listOf("anchor_bot", "anchor_bot2", "anchor_model", "anchor_mdl2", "hsbench_5_5", "trained")) save(dir, n, 0 to 5000)
        // When the table is built
        val t = Hiscores.build(dir, emptyList(), emptyMap())
        // Then no board lists the house's characters, and their page is not found
        for (who in Hiscores.WHO) assertEquals(if (who == Actor.PERSON || who == Hiscores.EVERYONE) listOf("trained") else emptyList<String>(), names(Hiscores.view(t, -1, who, 1, 25, null)), who)
        assertNull(Profiles.view(t, "anchor_bot", null))
        // And a Bench bot's fighter is known after a restart: it is kept in a file
        assertTrue(File("data/logs/live/ladder-bench.txt").readLines().contains("hsbench_5_5"))
    }

    @Test fun theRichestAreRankedByWhatTheyHoldAndWhatStandsOnTheExchange() {
        // Given three saves: coins carried; an item banked and one worn; and nothing but an offer on the exchange
        val dir = Files.createTempDirectory("hs").toFile()
        fun rich(name: String, inv: String = "", bank: String = "", worn: String = "") = File(dir, "$name.json").writeText(
            """{"skills":[],"core_data":{"inventory":[$inv],"bank":[$bank],"equipment":[$worn]}}""")
        rich("coins", inv = """{"id":"995","amount":"5000"}""")
        rich("gear", bank = """{"id":"1333","amount":"2"}""", worn = """{"id":"892","amount":"100"}""")
        rich("trader")
        rich("poor", inv = """{"id":"1","amount":"3"}""") // an item the exchange does not list
        val guides = mapOf(1333 to 30_000, 892 to 200)
        // When the table is built with the exchange holding 90,000 for trader's account
        val t = Hiscores.build(dir, emptyList(), emptyMap(), guides = guides, held = mapOf(7 to 90_000L), uid = { if (it == "trader") 7 else 0 })
        // Then they rank by wealth at the guide price, and someone with none is not ranked
        val view = Hiscores.view(t, Hiscores.skill("Wealth")!!, Actor.PERSON, 1, 25, null)
        assertEquals(listOf(mapOf("rank" to 1, "name" to "trader", "wealth" to 90_000L, "ai" to 0, "bot" to 0), mapOf("rank" to 2, "name" to "gear", "wealth" to 80_000L, "ai" to 0, "bot" to 0),
            mapOf("rank" to 3, "name" to "coins", "wealth" to 5000L, "ai" to 0, "bot" to 0)), (view["rows"] as List<*>).map { (it as Map<*, *>) - "top" })
        assertEquals("Wealth", view["skill"])
        // And a row shows its most valuable stacks, most first, with what each is worth
        val top = ((view["rows"] as List<*>)[1] as Map<*, *>)["top"] as List<*>
        assertEquals(listOf(1333 to 60_000L, 892 to 20_000L), top.map { (it as Map<*, *>).let { s -> s["id"] to s["value"] } })
        assertEquals(2, (top[0] as Map<*, *>)["count"])
        // And a row's wealth and top stacks are kept in the cache file
        val cache = File(dir, "cache/hiscores.tsv")
        Hiscores.write(cache, t.rows)
        assertEquals(60_000L + 20_000L, Hiscores.read(cache)["gear"]!!.wealth)
        assertEquals(listOf(1333 to 2, 892 to 100), Hiscores.read(cache)["gear"]!!.top)
    }

    @Test fun aPlayersPageSaysItsRanksWealthKillsLogAndRuns() {
        // Given a save that wears a rune scimitar, banks two and 500 coins, has killed the King Black Dragon 3 times, Zulrah 4,
        // opened 2 Barrows chests and logged one collection log item; and someone with more Attack XP
        val dir = Files.createTempDirectory("hs").toFile()
        val logged = CollectionLog.CATEGORIES.first { it.items.isNotEmpty() }.items.first()
        val counters = (0 until 25).joinToString(",") { "\"${if (it == BossKillCounter.KING_BLACK_DRAGON.ordinal) 3 else 0}\"" }
        File(dir, "hero.json").writeText("""{"skills":[{"id":"0","static":"6","experience":"5000.0"}],
            "core_data":{"inventory":[],"bank":[{"id":"1333","amount":"2"},{"id":"995","amount":"500"}],"equipment":[{"id":"1333","amount":"1"}]},
            "globalData":{"bossCounters":[$counters],"barrowsLoots":"2"},"attributes":[{"type":"int","key":"academy:zulrah:kc","value":"4"}],
            "academyCollectionLog":{"$logged":1}}""")
        save(dir, "other", 0 to 9000)
        val t = Hiscores.build(dir, emptyList(), emptyMap(), guides = mapOf(1333 to 15_000))
        // When its page is made from the table and its save
        val page = Profiles.view(t, "Hero", Profiles.saved(File(dir, "hero.json")), listOf(mapOf("quest" to "Cook's Assistant", "ticks" to 90)))!!
        assertFalse("online" in page, "whether a player is online is never on their page")
        // Then each skill says its rank among everyone, and its wealth its rank, top stacks, what it wears and its bank's best
        val attack = (page["skills"] as List<*>).map { it as Map<*, *> }.single { it["skill"] == "Attack" }
        assertEquals(2, attack["rank"]); assertEquals(5000L, attack["xp"])
        val wealth = page["wealth"] as Map<*, *>
        assertEquals(45_500L, wealth["value"]); assertEquals(1, wealth["rank"])
        assertEquals(listOf(1333 to 3), (wealth["top"] as List<*>).map { (it as Map<*, *>).let { s -> s["id"] to s["count"] } }.take(1))
        assertEquals(listOf("weapon"), (wealth["worn"] as List<*>).map { (it as Map<*, *>)["slot"] })
        assertEquals(listOf(1333, 995), (wealth["bank"] as List<*>).map { (it as Map<*, *>)["id"] })
        // And its kill counts are the bosses it has killed, and its log the items it has obtained
        assertEquals(mapOf("King Black Dragon" to 3, "Zulrah" to 4, "Barrows chests" to 2), (page["kills"] as List<*>).associate { (it as Map<*, *>).let { k -> k["boss"] to k["count"] } })
        val log = page["log"] as Map<*, *>
        assertEquals(1, log["have"])
        assertEquals(listOf(logged), (((log["categories"] as List<*>).single() as Map<*, *>)["items"] as List<*>).map { (it as Map<*, *>)["id"] })
        assertEquals("Cook's Assistant", ((page["speedruns"] as List<*>).single() as Map<*, *>)["quest"])
        // And someone the table does not hold has no page
        assertNull(Profiles.view(t, "nobody", null))
        assertEquals(false, wealth["bankPrivate"])
    }

    /** "13% of XP with an AI" read wrong; the page says what an AI did as amounts, per skill,
     *  boss and collection log item, each with the day its count began. */
    @Test fun aPlayersPageSaysWhatAnAiDidAndSinceWhen() {
        val logged = CollectionLog.CATEGORIES.first { it.items.isNotEmpty() }.items.first()
        val kbd = org.rs09.consts.NPCs.KING_BLACK_DRAGON_50
        TestUtils.getMockPlayer("aipat").use { p ->
            platform.agent.Copilot.forget("aipat")
            val was = p.details.session
            // Given a person who killed the King Black Dragon and gained Attack XP and a log item themselves, then the same
            // twice more with an AI at the controls
            fun xp() = p.skills.getExperience(Skills.ATTACK)
            p.skills.addExperience(Skills.ATTACK, 100.0); BossKillCounter.addToBossKillCount(p, kbd); CollectionLog.obtain(p, logged)
            val before = xp()
            p.details.session = platform.agent.AgentSession(p.username)
            p.skills.addExperience(Skills.ATTACK, 200.0); BossKillCounter.addToBossKillCount(p, kbd); BossKillCounter.addToBossKillCount(p, kbd)
            CollectionLog.obtain(p, logged, 2)
            val ai = xp() - before
            p.details.session = was
            val t = Hiscores.build(Files.createTempDirectory("hs").toFile(), listOf(platform.live.Academy.live(p)), emptyMap())
            // When its page is made
            val page = Profiles.view(t, "aipat", Profiles.live(p))!!
            // Then each skill says the AI's XP and its share, and a skill it never trained none
            val skills = (page["skills"] as List<*>).map { it as Map<*, *> }.associateBy { it["skill"] }
            assertEquals(ai.toLong(), skills["Attack"]!!["aiXp"]); assertEquals((100 * ai / (skills["Attack"]!!["xp"] as Long)).toInt(), skills["Attack"]!!["ai"])
            assertEquals(0L, skills["Defence"]!!["aiXp"]); assertEquals(0, skills["Defence"]!!["ai"])
            // And the whole says its AI XP as an amount and since when it is counted
            assertEquals(ai.toLong(), page["aiXp"]); assertEquals(platform.agent.Copilot.xpSince, page["aiSince"])
            // And each boss its kills with an AI, since the kills' own count began
            assertEquals(mapOf("boss" to "King Black Dragon", "count" to 3, "ai" to 2), (page["kills"] as List<*>).single())
            assertEquals(platform.agent.Copilot.kills.since, page["aiKillsSince"])
            // And the log how many of its slots an AI filled, by category and item, since the log's count began
            val log = page["log"] as Map<*, *>
            assertEquals(1, log["ai"]); assertEquals(platform.agent.Copilot.items.since, log["aiSince"])
            val cat = (log["categories"] as List<*>).single() as Map<*, *>
            assertEquals(1, cat["ai"]); assertEquals(2, ((cat["items"] as List<*>).single() as Map<*, *>)["ai"])
            platform.agent.Copilot.forget("aipat")
        }
    }

    @Test fun aPlayerWhoKeepsTheirBankPrivateShowsOnlyWhatTheyWear() {
        // Given a player carrying 100 rune arrows and banking two rune scimitars and 500 coins, who types /bankprivacy
        HiscoresPrivacyCommands().defineCommands()
        val p = TestUtils.getMockPlayer("privy")
        p.inventory.add(Item(892, 100)); p.bank.add(Item(1333, 2)); p.bank.add(Item(995, 500))
        PlayerCommands.run(p, "/bankprivacy")
        // When the character is saved, and loaded again
        val save = PlayerSaver(p).populate()
        val again = TestUtils.getMockPlayer("privyload")
        PlayerSaveParser(again).also { it.saveFile = save; it.parseData() }
        Repository.removePlayer(p); Repository.removePlayer(again)
        // Then the choice is kept with the character
        assertTrue(Profiles.bankPrivate(again))
        val dir = Files.createTempDirectory("hs").toFile()
        File(dir, "privy.json").writeText(save.toJSONString())
        val t = Hiscores.build(dir, emptyList(), emptyMap(), guides = mapOf(1333 to 15_000, 892 to 200))
        // And the richest board still ranks by everything, but shows none of its most valuable stacks
        val row = (Hiscores.view(t, Hiscores.BY_WEALTH, Hiscores.EVERYONE, 1, 25, null)["rows"] as List<*>).single() as Map<*, *>
        assertEquals(50_500L, row["wealth"]); assertEquals(1, row["rank"])
        assertEquals(emptyList<Any>(), row["top"])
        // And the page has no top stacks and no bank's best, and says the bank is private
        val wealth = Profiles.view(t, "privy", Profiles.saved(File(dir, "privy.json")))!!["wealth"] as Map<*, *>
        assertEquals(50_500L, wealth["value"]); assertEquals(1, wealth["rank"])
        assertEquals(emptyList<Any>(), wealth["top"])
        assertNull(wealth["bank"]); assertEquals(true, wealth["bankPrivate"])
        // And typing it again shows the bank again
        PlayerCommands.run(again, "/bankprivacy")
        assertFalse(Profiles.bankPrivate(again))
    }

    @Test fun aCharacterWhoseLevelsStaffSetLeavesTheBoardsAndItsPageSaysSo() {
        // Given a character an administrator maxed with ::max, and one who trained
        core.game.system.command.sets.DevelopmentCommandSet().defineCommands()
        val p = TestUtils.getMockPlayer("maxed")
        core.game.system.command.CommandMapping.get("max")!!.attemptHandling(p, arrayOf("max"))
        val dir = Files.createTempDirectory("hs").toFile()
        File(dir, "maxed.json").writeText(PlayerSaver(p).populate().toJSONString())
        Repository.removePlayer(p)
        save(dir, "trained", 0 to 5000)
        // When the table is built from their saves
        val t = Hiscores.build(dir, emptyList(), emptyMap())
        // Then no board ranks the maxed character, however its levels compare
        for (who in Hiscores.WHO) assertFalse("maxed" in names(Hiscores.view(t, 0, who, 1, 25, null)), who)
        assertEquals(listOf("trained"), names(Hiscores.view(t, 0, Actor.PERSON, 1, 25, null)))
        assertEquals(listOf("trained"), names(Hiscores.view(t, -1, Hiscores.EVERYONE, 1, 25, null)))
        // And its own page still shows, marked, with no ranks
        val page = Profiles.view(t, "maxed", null)!!
        assertEquals(true, page["staffSet"])
        assertEquals(99, ((page["skills"] as List<*>)[1] as Map<*, *>)["level"])
        assertNull(((page["skills"] as List<*>)[1] as Map<*, *>)["rank"])
        // And the mark outlives the cache file
        val cache = File(dir, "cache/hiscores.tsv")
        Hiscores.write(cache, t.rows)
        assertTrue(Hiscores.read(cache)["maxed"]!!.staffSet)
    }

    @Test fun theIronmanBoardListsOnlyIronmen() {
        // Given an ironman's save, a hardcore ironman online and a regular player
        val dir = Files.createTempDirectory("hs").toFile()
        File(dir, "iron.json").writeText("""{"skills":[{"id":"0","static":"6","experience":"5000.0"}],"ironManMode":"1"}""")
        save(dir, "regular", 0 to 9000)
        val hc = TestUtils.getMockPlayer("hciron", core.game.node.entity.player.link.IronmanMode.HARDCORE)
        hc.skills.addExperience(0, 3000.0)
        val t = Hiscores.build(dir, listOf(platform.live.Academy.live(hc)), emptyMap())
        Repository.removePlayer(hc)
        // Then the ironman board ranks the ironmen alone, and everyone's board all three
        assertEquals(listOf("iron", "hciron"), names(Hiscores.view(t, 0, Hiscores.IRONMAN, 1, 25, null)))
        assertEquals(listOf("regular", "iron", "hciron"), names(Hiscores.view(t, 0, Hiscores.EVERYONE, 1, 25, null)))
        // And the cache file keeps who is an ironman
        val cache = File(dir, "cache/hiscores.tsv")
        Hiscores.write(cache, t.rows)
        assertTrue(Hiscores.read(cache)["iron"]!!.ironman)
    }

    @Test fun theGroupBoardListsOnlyGroupIronmen() {
        // Given a Group Iron Man's save, one online, a Standard ironman and a regular player
        val dir = Files.createTempDirectory("hs").toFile()
        File(dir, "grouped.json").writeText("""{"skills":[{"id":"0","static":"6","experience":"5000.0"}],"ironManMode":"4"}""")
        File(dir, "iron.json").writeText("""{"skills":[{"id":"0","static":"7","experience":"6000.0"}],"ironManMode":"1"}""")
        save(dir, "regular", 0 to 9000)
        val g = TestUtils.getMockPlayer("gimonline", core.game.node.entity.player.link.IronmanMode.GROUP)
        g.skills.addExperience(0, 3000.0)
        val t = Hiscores.build(dir, listOf(platform.live.Academy.live(g)), emptyMap())
        Repository.removePlayer(g)
        // Then the group board ranks the Group Iron Men alone, and the ironman board them among the ironmen
        assertEquals(listOf("grouped", "gimonline"), names(Hiscores.view(t, 0, Hiscores.GROUP, 1, 25, null)))
        assertEquals(listOf("iron", "grouped", "gimonline"), names(Hiscores.view(t, 0, Hiscores.IRONMAN, 1, 25, null)))
        // And the cache file keeps who is in a group
        val cache = File(dir, "cache/hiscores.tsv")
        Hiscores.write(cache, t.rows)
        assertTrue(Hiscores.read(cache)["grouped"]!!.group)
        assertFalse(Hiscores.read(cache)["iron"]!!.group)
    }

    @Test fun aRankingIsPagedAndANameFindsItsPage() {
        // Given five people ranked in Attack
        val dir = Files.createTempDirectory("hs").toFile()
        for (i in 1..5) save(dir, "p$i", 0 to i * 1000)
        val t = Hiscores.build(dir, emptyList(), emptyMap())
        // When the second page of two is asked for, Then it holds ranks 3 and 4 of 3 pages
        val page = Hiscores.view(t, 0, Actor.PERSON, 2, 2, null)
        assertEquals(listOf("p3", "p2"), names(page))
        assertEquals(3, page["pages"]); assertEquals(5, page["total"])
        // When a name is searched as a player types it, Then the page is the one it is on, with its rank
        val found = Hiscores.view(t, 0, Actor.PERSON, 1, 2, "P1")
        assertEquals(mapOf("rank" to 5, "page" to 3), found["found"])
        assertEquals(listOf("p1"), names(found))
        assertNull(Hiscores.view(t, 0, Actor.PERSON, 1, 2, "nobody")["found"])
        assertEquals(50, Hiscores.view(t, 0, Actor.PERSON, 1, 100000, null)["size"], "a page is never the whole table")
    }

    @Test fun aRebuildReadsOnlyTheSavesThatChangedAndARestartReadsItsFile() {
        // Given a table built from two saves
        val dir = Files.createTempDirectory("hs").toFile()
        save(dir, "alice", 0 to 5000)
        val bob = save(dir, "bob", 0 to 7000)
        val first = Hiscores.build(dir, emptyList(), emptyMap())
        val kept = first.rows.associateBy { it.name }
        // When one save changes and the table is built again
        save(dir, "bob", 0 to 9000).setLastModified(bob.lastModified() + 5000)
        val second = Hiscores.build(dir, emptyList(), kept).rows.associateBy { it.name }
        // Then the unchanged save's row is the same object (not parsed again) and the changed one is new
        assertSame(kept["alice"], second["alice"])
        assertNotSame(kept["bob"], second["bob"])
        assertEquals(9000, second["bob"]!!.xp[0])
        // And the rows written to the cache file come back as they were
        val cache = File(dir, "cache/hiscores.tsv")
        Hiscores.write(cache, second.values)
        val read = Hiscores.read(cache)
        assertEquals(setOf("alice", "bob"), read.keys)
        assertEquals(9000, read["bob"]!!.xp[0]); assertEquals(second["bob"]!!.stamp, read["bob"]!!.stamp)
    }
}
