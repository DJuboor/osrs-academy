package tests

import MockPlayer
import TestUtils
import com.moandjiezana.toml.Toml
import content.data.Quests
import content.minigame.questing.Kits
import content.minigame.questing.Questing
import content.minigame.questing.QuestingStore
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.sql.DriverManager

/** The Questing world (content.minigame.questing): kits, the timed run, its records and points, the boards. */
class QuestingTest {
    companion object { init {
        TestUtils.preTestSetup()
        core.game.ge.GEDB.init(File.createTempFile("questing-ge", ".db").also { it.deleteOnExit() }.path) // the kits' guide prices
        // the wiki's guides as it serves them (/api/guide/<slug>), from the shipped pages, read once as the world does
        val guides = File("../wiki/pages").listFiles().orEmpty().mapNotNull { dir ->
            val text = File(dir, "Quick guide.wikitext").takeIf { it.exists() }?.readText()?.substringAfter("<questhelper>", "")?.substringBefore("</questhelper>")
            val g = text?.takeIf { it.isNotBlank() }?.let { org.json.simple.JSONValue.parse(it) as? org.json.simple.JSONObject } ?: return@mapNotNull null
            Quests.values().firstOrNull { it.questName == g["name"] }?.let { platform.agent.QuestHelper.slug(it) to g }
        }.toMap()
        // Cook's Assistant's left out: aRunIsTimedInTicksAndSplitAtItsStages times a run with no guide
        val served = guides - platform.agent.QuestHelper.slug(Quests.COOKS_ASSISTANT)
        platform.agent.WikiClient.fetch = { path -> served[path.substringAfter("/api/guide/").substringBefore("?")] }
        Kits.warm()
    } }

    private val conf = ServerConfigParser.tomlData
    private val db = File.createTempFile("questing", ".db").also { it.deleteOnExit() }

    @BeforeEach fun questingWorld() {
        ServerConfigParser.tomlData = Toml(conf).read("[world]\nquesting = true")
        QuestingStore.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Questing.install()
    }

    @AfterEach fun back() {
        ServerConfigParser.tomlData = conf
        QuestingStore.connect = null
        QuestRepository.stageListener = null
        Questing.runs.clear()
        Questing.forgetPrices()
        db.delete()
    }

    private fun player(tag: String): MockPlayer = TestUtils.getMockPlayer("q$tag" + System.nanoTime().toString(36).takeLast(5))
    private fun key(p: Player) = p.username.lowercase().replace(' ', '_')
    private fun stage(p: Player, q: Quests) = p.questRepository.getStage(q)
    private fun quest(q: Quests) = QuestRepository.getQuests()[q]!!
    private fun finish(p: Player, q: Quests): QuestingStore.Result {
        p.questRepository.setStage(quest(q), 100)
        Questing.tick()
        return Questing.last[key(p)]!!.get()
    }

    @Test fun theQuestingWorldLeavesEveryQuestToDoAtLogin() {
        player("login").use { p ->
            p.setAttribute("tutorial:complete", true)
            platform.scaling.Preset.apply(Toml().read("[world]\npreset = \"express\""))
            try {
                content.quest.QuestsComplete().login(p)
                assertEquals(0, stage(p, Quests.COOKS_ASSISTANT))
                ServerConfigParser.tomlData = conf
                content.quest.QuestsComplete().login(p)
                assertEquals(100, stage(p, Quests.COOKS_ASSISTANT), "Express completes them elsewhere")
            } finally { platform.scaling.Preset.apply(conf!!) }
        }
    }

    /** A new character's first login here skips Tutorial Island and stands in Lumbridge, as OSRS's speedrunning worlds. */
    @Test fun aNewQuestingCharacterStartsInLumbridge() {
        player("new").use { p ->
            p.flagTutComplete(false)
            p.inventory.clear(); p.bank.clear()
            content.area.tutisland.TutorialLoginCheck().login(p)
            TestUtils.advanceTicks(3, false)
            assertTrue(platform.agent.Tutorial.done(p))
            assertEquals(platform.agent.Tutorial.LUMBRIDGE, p.properties.teleportLocation ?: p.location)
        }
    }

    @Test fun aStandardRunStartsFromTheKitAtTheStartTile() {
        player("std").use { p ->
            p.skills.setStaticLevel(Skills.ATTACK, 70)
            p.inventory.add(core.game.node.item.Item(4151))
            val run = Questing.start(p, "Cook's Assistant", Kits.STANDARD, null, null, null)
            assertEquals(10, p.skills.getStaticLevel(Skills.AGILITY))
            assertEquals(1, p.skills.getStaticLevel(Skills.ATTACK))
            assertEquals(10, p.skills.getStaticLevel(Skills.HITPOINTS))
            assertEquals(100, p.inventory.getAmount(995))
            assertEquals(1, p.inventory.getAmount(3008))
            assertEquals(0, p.inventory.getAmount(4151))
            assertEquals(Location(3208, 3213, 0), p.properties.teleportLocation)
            assertEquals("player", run.source)
            assertEquals(GameWorld.ticks, run.startTick)
        }
    }

    /** What an abandoned attempt did to the quest (Horror's bridge mended, its lamp lit) is gone at the next run's start. */
    @Test fun aRestartedRunStartsItsQuestsVarpClear() {
        player("restart").use { p ->
            Questing.start(p, "Horror from the Deep", Kits.STANDARD, null, null, null)
            core.api.setVarp(p, 351, 0x7ff, true)
            Questing.start(p, "Horror from the Deep", Kits.STANDARD, null, null, null)
            assertEquals(0, core.api.getVarp(p, 351))
            assertEquals(50, p.skills.getStaticLevel(Skills.RANGE))
            assertEquals(59, p.skills.getStaticLevel(Skills.MAGIC))
        }
    }

    /** OSRS's speedrunning world rules: every account an ironman, no PvP, no experience off a run but on one, a shop that
     *  never sells out, and a floor spawn each player's own. */
    @Test fun theWorldsRulesHold() {
        player("rule").use { p ->
            player("other").use { o ->
                assertTrue(p.ironmanManager.isIronman, "no trade, no GE")
                assertFalse(p.isAttackable(o, core.game.node.entity.combat.CombatStyle.MELEE, false), "no PvP")
                val xp = p.skills.getExperience(Skills.COOKING)
                p.skills.addExperience(Skills.COOKING, 100.0)
                assertEquals(xp, p.skills.getExperience(Skills.COOKING), "no experience off a run")
                Questing.start(p, "Cook's Assistant", Kits.STANDARD, null, null, null)
                p.skills.addExperience(Skills.COOKING, 100.0)
                assertTrue(p.skills.getExperience(Skills.COOKING) > 0.0, "experience on a run")
                // a floor spawn: each player takes their own, and the spawn stays
                val spawn = core.game.system.config.GroundSpawnLoader.GroundSpawn(100, core.game.node.item.Item(1944), Location(3208, 3213, 0))
                spawn.init()
                for (who in listOf(p, o)) {
                    assertTrue(core.game.global.action.PickupHandler.take(who, spawn))
                    assertEquals(1, who.inventory.getAmount(1944))
                }
                assertTrue(core.game.node.item.GroundItemManager.getItems().contains(spawn))
                core.game.global.action.PickupHandler.take(p, spawn)
                assertEquals(1, p.inventory.getAmount(1944), "not again before it respawns")
                // the general store's stock never runs out
                val shop = TestUtils.getMockShop("Questing store", false, false, core.game.node.item.Item(1931, 5))
                val before = shop.getContainer(p)[0].amount
                p.inventory.add(core.game.node.item.Item(995, 1_000_000))
                p.setAttribute("shop-cont", shop.getContainer(p))
                shop.buy(p, 0, 1)
                assertEquals(before, shop.getContainer(p)[0].amount)
            }
        }
    }

    /** A quest with prerequisites starts on a fresh Questing character, its prerequisites done for the run. */
    @Test fun aQuestWithPrerequisitesStartsOnAFreshCharacter() {
        player("pre").use { p ->
            assertEquals(0, stage(p, Quests.PLAGUE_CITY))
            Questing.start(p, "Biohazard", Kits.STANDARD, null, null, null)
            assertEquals(100, stage(p, Quests.PLAGUE_CITY))
            assertTrue(quest(Quests.BIOHAZARD).hasRequirements(p))
            assertTrue(p.equipment.containsItem(core.game.node.item.Item(1506)), "Plague City's gas mask is worn")
        }
    }

    /** Completing it records only that quest: one run row, points for it alone. */
    @Test fun completingItRecordsOnlyThatQuest() {
        player("only").use { p ->
            Questing.start(p, "Biohazard", Kits.STANDARD, null, null, null)
            val r = finish(p, Quests.BIOHAZARD)
            val rows = QuestingStore.runs(key(p))
            assertEquals(listOf("Biohazard"), rows.map { it["quest"] })
            assertEquals(listOf("Biohazard"), QuestingStore.awards(key(p)).map { it["quest"] }.distinct())
            assertEquals(listOf("first" to 5), r.awards) // Biohazard has no trophy times yet
            assertEquals(5, QuestingStore.balance(key(p)))
        }
    }

    /** After the run (finished or abandoned) the quest state is the pre-run Questing state again. */
    @Test fun afterTheRunThePrerequisitesAreBackToNotDone() {
        player("reset").use { p ->
            p.questRepository.setStageNonmonotonic(quest(Quests.RUNE_MYSTERIES), 100) // done on Questing outside any run
            Questing.start(p, "Biohazard", Kits.STANDARD, null, null, null)
            assertEquals(0, stage(p, Quests.RUNE_MYSTERIES), "a run starts from no quest done but the kit's")
            finish(p, Quests.BIOHAZARD)
            assertEquals(0, stage(p, Quests.PLAGUE_CITY))
            assertEquals(0, stage(p, Quests.BIOHAZARD))
            assertEquals(100, stage(p, Quests.RUNE_MYSTERIES))
            assertNull(Questing.runs[key(p)])
            // abandoned
            Questing.start(p, "Dragon Slayer", Kits.STANDARD, null, null, null)
            assertTrue(p.questRepository.points >= 32, "the Guildmaster's 32 quest points, for the run")
            Questing.abandon(p)
            assertEquals(0, stage(p, Quests.COOKS_ASSISTANT))
            assertEquals(100, stage(p, Quests.RUNE_MYSTERIES))
            assertNull(Questing.runs[key(p)])
            assertEquals(1, QuestingStore.runs(key(p)).size, "an abandoned run is no record")
        }
    }

    /** A logout pauses the run: the save keeps it and the next login goes on with the ticks it had, so a client taking
     *  over from its AI and a server restart keep it, and the time logged out is not counted (OSRS's rule). */
    @Test fun aLoggedOutRunGoesOnFromItsSaveWithTheTicksItHad() {
        player("pause").use { p ->
            p.questRepository.setStageNonmonotonic(quest(Quests.RUNE_MYSTERIES), 100)
            val run = Questing.start(p, "Cook's Assistant", Kits.STANDARD, null, null, null)
            TestUtils.advanceTicks(3)
            p.questRepository.setStage(quest(Quests.COOKS_ASSISTANT), 10)
            TestUtils.advanceTicks(2)
            Questing.logout(p)
            assertNull(Questing.runs[key(p)])
            assertEquals(10, stage(p, Quests.COOKS_ASSISTANT), "the save keeps the run's quest state")
            val save = org.json.simple.JSONObject()
            content.minigame.questing.QuestingSave().savePlayer(p, save)
            TestUtils.advanceTicks(20) // logged out, or the server down
            // read back as a save file is
            content.minigame.questing.QuestingSave().parsePlayer(p, org.json.simple.parser.JSONParser().parse(save.toJSONString()) as org.json.simple.JSONObject)
            val back = Questing.runs[key(p)]!!
            assertEquals(run.id, back.id)
            assertEquals(5, back.ticks())
            TestUtils.advanceTicks(4)
            finish(p, Quests.COOKS_ASSISTANT)
            assertEquals(listOf("stage-10" to 3, "stage-100" to 9), back.splits.map { it.id to it.ticks })
            assertEquals(9, QuestingStore.runs(key(p)).single()["ticks"])
            assertEquals(100, stage(p, Quests.RUNE_MYSTERIES), "the pre-run state is back once it ends")
            assertEquals(0, stage(p, Quests.COOKS_ASSISTANT))
        }
    }

    /** A kit's quests done may name a miniquest the quest list lacks: Horror from the Deep's and Scorpion Catcher's
     *  Barcrawl, Devious Minds' Enter the Abyss. Each starts, the miniquest done for the run. */
    @Test fun aKitNamingAMiniquestStarts() {
        player("mini").use { p ->
            content.area.barcrawl.BarcrawlManager().login(p) // the card a login gives
            for (q in listOf("Horror from the Deep", "Scorpion Catcher", "Devious Minds")) {
                assertEquals(q, Questing.start(p, q, Kits.STANDARD, null, null, null).kit.quest.questName)
            }
            assertEquals(4, core.api.getVarp(p, platform.scaling.Errands.ABYSS_VARP), "Enter the Abyss done")
            assertTrue(content.area.barcrawl.BarcrawlManager.getInstance(p).isFinished)
        }
    }

    /** The timer counts server ticks from the setup to stage 100; without a guide it splits at each stage. */
    @Test fun aRunIsTimedInTicksAndSplitAtItsStages() {
        player("time").use { p ->
            val run = Questing.start(p, "Cook's Assistant", Kits.STANDARD, null, null, null)
            TestUtils.advanceTicks(3)
            p.questRepository.setStage(quest(Quests.COOKS_ASSISTANT), 10)
            TestUtils.advanceTicks(7)
            val r = finish(p, Quests.COOKS_ASSISTANT)
            val row = QuestingStore.runs(key(p)).single()
            assertEquals(10, row["ticks"])
            assertEquals(listOf("stage-10" to 3, "stage-100" to 10), run.splits.map { it.id to it.ticks })
            assertEquals(Kits.STANDARD, row["category"])
            // ten ticks beat every tier: the first clear and every tier once (diamond pays nothing)
            assertEquals(listOf("first" to 5, "bronze" to 10, "silver" to 30, "gold" to 80, "platinum" to 200, "diamond" to 0), r.awards)
            assertEquals(325, r.balance)
            // a repeat under bronze pays 1, a personal best nothing more
            Questing.start(p, "Cook's Assistant", Kits.STANDARD, null, null, null)
            TestUtils.advanceTicks(5)
            assertEquals(listOf("repeat" to 1), finish(p, Quests.COOKS_ASSISTANT).awards)
            assertEquals(326, QuestingStore.balance(key(p)))
        }
    }

    @Test fun repeatsPayAtMostTenADay() {
        player("cap").use { p ->
            repeat(13) { Questing.start(p, "Cook's Assistant", Kits.STANDARD, null, null, null); finish(p, Quests.COOKS_ASSISTANT) }
            assertEquals(325 + 10, QuestingStore.balance(key(p)))
        }
    }

    /** Open: Standard's stats and quests with your own loadout, checked against the cache, bracketed by its value; it
     *  pays the first clear only. */
    @Test fun anOpenKitIsCheckedAndBracketed() {
        player("open").use { p ->
            fun open(worn: List<Any>, inv: List<Any>) = Questing.start(p, "Ernest the Chicken", Kits.OPEN, worn, inv, null)
            assertThrows(IllegalArgumentException::class.java) { open(emptyList(), listOf(mapOf("id" to 999_999))) } // no such item
            assertThrows(IllegalArgumentException::class.java) { open(emptyList(), listOf(mapOf("id" to 6570))) } // a fire cape: untradeable
            assertThrows(IllegalArgumentException::class.java) { open(emptyList(), List(29) { mapOf("id" to 1351) }) } // 29 slots
            assertThrows(IllegalArgumentException::class.java) { open(listOf(mapOf("id" to 1149)), emptyList()) } // a dragon med helm: Defence 60
            assertNull(Questing.runs[key(p)], "a refused kit starts nothing")
            val run = open(listOf(mapOf("id" to 1351)), listOf(mapOf("id" to 995, "count" to 50_000), mapOf("id" to 379, "count" to 3)))
            assertTrue(p.equipment.containsItem(core.game.node.item.Item(1351)))
            assertEquals(50_000, p.inventory.getAmount(995))
            assertEquals(10, p.skills.getStaticLevel(Skills.AGILITY)) // Ernest's Standard stats
            assertTrue(run.kit.value >= 50_000 && run.kit.bracket == "100k", "${run.kit.value} ${run.kit.bracket}")
            assertEquals(listOf("first" to 5), finish(p, Quests.ERNEST_THE_CHICKEN).awards)
            Questing.start(p, "Ernest the Chicken", Kits.STANDARD, null, null, null)
            assertEquals(listOf("bronze", "silver", "gold", "platinum", "diamond"), finish(p, Quests.ERNEST_THE_CHICKEN).awards.map { it.first }) // the first clear is spent
        }
    }

    /** Who ran it: a client's player; an agent says resident, rl or scripted, never player. */
    @Test fun theSourceIsWhatTheRunnerIs() {
        player("src").use { p ->
            assertEquals("player", Questing.source(p, "resident"))
            val own = p.details.session
            p.details.session = platform.agent.AgentSession(p.username)
            try {
                assertEquals("resident", Questing.source(p, null))
                assertEquals("scripted", Questing.source(p, "scripted"))
                assertThrows(IllegalArgumentException::class.java) { Questing.source(p, "player") }
                assertThrows(IllegalArgumentException::class.java, { Questing.source(p, "rl") }, "an RL run is an rl_ character's")
            } finally { p.details.session = own }
        }
        TestUtils.getMockPlayer("rl_" + System.nanoTime().toString(36).takeLast(5)).use { p ->
            p.details.session = platform.agent.AgentSession(p.username)
            assertThrows(IllegalArgumentException::class.java, { Questing.source(p, null) }, "only on a world with world.questing_rl")
            ServerConfigParser.tomlData = Toml(conf).read("[world]\nquesting = true\nquesting_rl = true")
            assertEquals("rl", Questing.source(p, null))
        }
    }

    /** A board is each account's best, fastest first, with its kit; scripted runs are on no board unless asked for. */
    @Test fun theBoardIsEachAccountsBestWithItsKit() {
        fun run(account: String, ticks: Int, source: String) =
            QuestingStore.record(QuestingStore.Record(account, "Cook's Assistant", Kits.STANDARD, source, Kits.standard(Quests.COOKS_ASSISTANT).json(), 0, "", ticks, emptyList(), null)).get()
        run("anna", 300, "player"); run("anna", 250, "player"); run("bot1", 200, "resident"); run("harn", 100, "scripted"); run("cara", 260, "rl")
        val board = QuestingStore.board("Cook's Assistant", Kits.STANDARD, null, null, 10)
        assertEquals(listOf("bot1" to 200, "anna" to 250, "cara" to 260), board.map { it["account"] to it["ticks"] })
        assertEquals(listOf("resident", "player", "rl"), board.map { it["source"] })
        assertTrue((board[0]["kit"] as Map<*, *>).containsKey("inventory"))
        assertEquals(listOf("harn"), QuestingStore.board("Cook's Assistant", Kits.STANDARD, null, "scripted", 10).map { it["account"] })
        assertEquals(1, QuestingStore.board("Cook's Assistant", Kits.STANDARD, null, null, 1).size)
    }

    /** A character a person plays at the game client, its run made by the agent layer, is the person's on the boards, as on the hiscores. */
    @Test fun aRunOfACharacterSeenAtTheClientIsNeverAResidents() {
        fun run(account: String, ticks: Int) = QuestingStore.record(QuestingStore.Record(account, "Cook's Assistant", Kits.STANDARD, "resident",
            Kits.standard(Quests.COOKS_ASSISTANT).json(), 0, "", ticks, emptyList(), null)).get()
        run("clientqueen", 200); run("resi", 250)
        TestUtils.getMockPlayer("clientqueen").use { p ->
            platform.live.Academy.live(p) // seen at a game client
            platform.live.Academy.sawAgent("clientqueen")
        }
        val board = QuestingStore.board("Cook's Assistant", Kits.STANDARD, null, null, 10)
        assertEquals(listOf("clientqueen" to "player", "resi" to "resident"), board.map { it["account"] to it["source"] })
        assertEquals("player", QuestingStore.recordRuns(Kits.STANDARD).single { it["quest"] == "Cook's Assistant" }["source"])
        assertEquals("player", QuestingStore.runs("clientqueen").single()["source"])
    }

    /** A run made while another of the account's accounts was on the world (multi) is listed in Standard, unranked, and holds no record. */
    @Test fun aMultiRunIsListedButNotRankedInStandard() {
        fun run(account: String, ticks: Int, multi: Boolean) = QuestingStore.record(QuestingStore.Record(account, "Cook's Assistant", Kits.STANDARD, "player",
            Kits.standard(Quests.COOKS_ASSISTANT).json(), 0, "", ticks, emptyList(), null, multi = multi)).get()
        run("dana", 200, true); run("eric", 250, false)
        val board = QuestingStore.board("Cook's Assistant", Kits.STANDARD, null, null, 10)
        assertEquals(listOf("dana" to null, "eric" to 1), board.map { it["account"] to it["rank"] })
        assertEquals("eric" to 250, QuestingStore.records(Kits.STANDARD)["Cook's Assistant"])
        // the website's overall board is the same record, with who ran it and when
        val record = QuestingStore.recordRuns(Kits.STANDARD).single { it["quest"] == "Cook's Assistant" }
        assertEquals(listOf("eric", "player", 250), listOf(record["account"], record["source"], record["ticks"]))
        assertTrue((record["finished"] as Number).toLong() > 0)
        assertNull(QuestingStore.place("dana", "Cook's Assistant", Kits.STANDARD, null))
        assertEquals(1 to 1, QuestingStore.place("eric", "Cook's Assistant", Kits.STANDARD, null))
    }

    /** A runner's own list, the website's: its best of every quest with its place there, a multi run unranked, nothing of another's. */
    @Test fun aRunnersPlacesAreTheBoardsOwn() {
        fun run(account: String, quest: String, ticks: Int, multi: Boolean = false) = QuestingStore.record(QuestingStore.Record(account, quest, Kits.STANDARD, "player",
            Kits.standard(Quests.COOKS_ASSISTANT).json(), 0, "", ticks, emptyList(), null, multi = multi)).get()
        run("fara", "Sheep Shearer", 400); run("fara", "Sheep Shearer", 300); run("gils", "Sheep Shearer", 200)
        run("fara", "Cook's Assistant", 90, multi = true)
        val places = QuestingStore.places("fara")
        assertEquals(listOf("Cook's Assistant", "Sheep Shearer"), places.map { it["quest"] })
        assertEquals(listOf(300, 2, 2), places[1].let { listOf(it["ticks"], it["rank"], it["of"]) })
        assertNull(places[0]["rank"])
        assertTrue(places.all { (it["finished"] as Number).toLong() > 0 })
        assertEquals(emptyList<Any>(), QuestingStore.places("nobody"))
    }

    /** Open kits are valued at the season's price sheet, frozen by the first world to write it (live, at its start). */
    @Test fun openKitsAreValuedAtTheSeasonsFrozenSheet() {
        val season = QuestingStore.season()
        assertTrue(QuestingStore.freeze(season, mapOf(379 to 5000)))
        assertFalse(QuestingStore.freeze(season, mapOf(379 to 1)), "frozen: a second sheet is refused")
        assertEquals(mapOf(379 to 5000), QuestingStore.sheet(season))
        assertEquals(10_000L, Kits.open(Quests.COOKS_ASSISTANT, emptyList<Any>(), listOf(mapOf("id" to 379, "count" to 2))).value)
        assertEquals("2026-q4", QuestingStore.season(java.time.Instant.parse("2026-12-01T00:00:00Z").toEpochMilli()))
    }

    /** A quest OSRS never timed gets its trophy times from its first two weeks of Standard records. */
    @Test fun trophyTimesOfAnUntimedQuestComeFromItsFirstTwoWeeks() {
        val day = 86_400_000L
        val t0 = 1_800_000_000_000L
        fun run(ticks: Int, at: Long, source: String = "player") = QuestingStore.record(
            QuestingStore.Record("r$ticks", "Biohazard", Kits.STANDARD, source, emptyMap(), 0, "", ticks, emptyList(), null), at).get()
        run(2000, t0); run(1000, t0 + 13 * day); run(500, t0 + 3 * day, "scripted")
        assertNull(QuestingStore.derivedTrophies("Biohazard", t0 + 13 * day), "not before the two weeks are over")
        run(800, t0 + 15 * day) // after the window: no say
        assertEquals(listOf(2200, 1760, 1430, 1265, 1100), QuestingStore.derivedTrophies("Biohazard", t0 + 15 * day))
    }

    /** Every Standard kit names items the cache has, quests this world implements, and a tile one can stand on and walk off. */
    @Test fun everyStandardKitIsPlayable() {
        val kits = Kits.standard()
        assertTrue(kits.keys.containsAll(listOf(Quests.COOKS_ASSISTANT, Quests.DRAGON_SLAYER, Quests.ERNEST_THE_CHICKEN, Quests.DEMON_SLAYER, Quests.BIOHAZARD)))
        fun walkable(l: Location) = RegionManager.isTeleportPermitted(l) && (-1..1).flatMap { dx -> (-1..1).map { dy -> l.transform(dx, dy, 0) } }
            .filter { it != l }.any { val path = Pathfinder.find(l, it); path.isSuccessful && !path.isMoveNear }
        val bad = kits.filter { (q, kit) -> QuestRepository.getQuests()[q] == null || !walkable(kit.at) }.map { (q, kit) ->
            val near = (1..3).asSequence().flatMap { r -> (-r..r).asSequence().flatMap { dx -> (-r..r).asSequence().map { dy -> kit.at.transform(dx, dy, 0) } } }.firstOrNull(::walkable)
            "${q.questName} at ${kit.at} (walkable near: $near)"
        }
        assertEquals(emptyList<String>(), bad, "a kit's quest is implemented and its start is a tile one can stand on and walk off")
    }

    /** OSRS's seven timed quests keep its kits and times; every other quest with a quick guide has a kit made from its
     *  requirements, marked derived, but Dream Mentor, whose guide starts nowhere; a quest with no
     *  row in kits.json is derived as the world runs, so a new quest is listed. */
    @Test fun everyQuestWithAGuideHasAStandardKit() {
        val kits = Kits.standard()
        assertEquals(setOf(Quests.COOKS_ASSISTANT, Quests.ERNEST_THE_CHICKEN, Quests.VAMPIRE_SLAYER, Quests.BLACK_KNIGHTS_FORTRESS, Quests.DEMON_SLAYER,
            Quests.PRINCE_ALI_RESCUE, Quests.DRAGON_SLAYER), kits.filterValues { it.trophies != null }.keys)
        val guides = File("../wiki/pages").listFiles()!!.mapNotNull { dir ->
            File(dir, "Quick guide.wikitext").takeIf { it.exists() }?.readText()?.substringAfter("<questhelper>", "")?.substringBefore("</questhelper>")
                ?.takeIf { it.isNotBlank() }?.let { org.json.simple.JSONValue.parse(it) as Map<*, *> }
        }.filter { it["quest"].toString().startsWith("quest/") && Quests.values().any { q -> q.questName == it["name"] } }.map { it["name"].toString() }
        assertEquals(listOf("Dream Mentor"), guides.filter { Kits.quest(it) !in kits }.sorted())
        assertTrue(kits.values.filter { it.trophies == null && it.quest != Quests.BIOHAZARD }.all { it.derived })
        val heroes = kits.getValue(Quests.HEROES_QUEST)
        assertTrue(heroes.runQuests.keys.sumOf { QuestRepository.getQuests()[Kits.quest(it)]!!.questPoints } >= 55, "Heroes' Quest's 55 quest points")
    }

    /** Every kit's pack fits 28 slots, so nothing it lists is dropped at the setup (Desert Treasure's waterskins
     *  were), and Desert Treasure starts where the quest does, at the Archaeologist in the desert, waterskins carried. */
    @Test fun everyKitFitsItsPackAndDesertTreasureCarriesWaterskins() {
        val kits = Kits.standard()
        val over = kits.values.filter { Kits.slots(it.inventory) > Kits.SLOTS }.map { it.quest.questName }
        assertEquals(emptyList<String>(), over)
        val dt = kits.getValue(Quests.DESERT_TREASURE)
        assertEquals(Location(3180, 3043, 0), dt.at)
        assertTrue(dt.inventory.any { it.id == 1823 && it.amount >= 2 }, "waterskins carried: ${dt.inventory.map { "${it.id}x${it.amount}" }}")
        assertTrue(dt.inventory.any { it.id == 1580 }, "the quest's own items stay carried")
        player("dt").use { p ->
            Questing.start(p, "Desert Treasure", Kits.STANDARD, null, null, null)
            assertTrue(p.inventory.contains(1823, 2), "the setup gives every item the kit carries")
            assertTrue(p.bank.contains(385, 1), "the rest of the food is banked")
        }
    }

    /** A kit whose quest fights carries what a 2009 player at its levels brings: Dragon Slayer's wears rune
     *  (Defence and Attack 50, a chainbody: the platebody needs the quest) and carries food, all of it wearable there. */
    @Test fun aFightingKitIsDressedAndFed() {
        val ds = Kits.standard(Quests.DRAGON_SLAYER)
        assertEquals(setOf(1333, 1163, 1113, 1079, 1201, 1725, 1059, 1061), ds.worn.map { it.id }.toSet())
        assertTrue(ds.inventory.any { it.id == 379 }, "lobsters")
        assertTrue(Kits.standard(Quests.MISSING_MY_MUMMY).worn.any { it.id == 1329 || it.id == 1331 || it.id == 1333 }, "a derived kit's weapon too")
        assertTrue(Kits.standard(Quests.COOKS_ASSISTANT).worn.isEmpty(), "no fight, no gear")
        player("ds").use { p ->
            Questing.start(p, "Dragon Slayer", Kits.STANDARD, null, null, null)
            assertEquals(1333, p.equipment.get(3)?.id)
        }
    }

    /**
     * Every Standard kit, set up, holds what its quest asks: the quest's own start check (Quest.hasRequirements: Smoking
     * Kills' combat level 85), the game's requirements (QuestRequirements: skills, quest points, each prerequisite done
     * with its own prerequisites, as an item or place that checks one sees it), its guide's skills and quests, a derived
     * kit's guide items carried or banked, and where the guide fights, a weapon worn, food carried and the combat skills for its
     * toughest foe. One list of everything a kit lacks.
     */
    @Test fun everyKitHoldsWhatItsQuestAsks() {
        val bad = ArrayList<String>()
        player("sweep").use { p ->
            content.area.barcrawl.BarcrawlManager().login(p)
            for ((q, kit) in Kits.standard()) {
                fun lack(what: String) { bad.add("${q.questName}: $what") }
                try { Questing.start(p, q.questName, Kits.STANDARD, null, null, null) } catch (e: Exception) { lack("setup fails: ${e.message}"); continue }
                val impl = QuestRepository.getQuests()[q]
                if (impl != null && !impl.hasRequirements(p)) lack("its start check (hasRequirements) fails")
                val code = core.game.requirement.QuestRequirements.values().firstOrNull { it.quest == q }
                fun done(r: core.game.requirement.QuestRequirements, seen: MutableSet<Quests> = HashSet()) {
                    if (!seen.add(r.quest)) return
                    for (each in r.requirements) when (each) {
                        is core.game.requirement.QuestReq -> {
                            if (!core.api.hasRequirement(p, each.questReq.quest, false)) lack("${each.questReq.quest.questName} not done (for ${r.quest.questName})")
                            done(each.questReq, seen)
                        }
                        is core.game.requirement.SkillReq -> if (r.quest == q && !each.evaluate(p).first) lack("${Skills.SKILL_NAME[each.skillId]} ${each.level}")
                        is core.game.requirement.QPReq -> if (r.quest == q && !each.evaluate(p).first) lack("${each.amount} quest points")
                    }
                }
                code?.let { done(it) }
                @Suppress("UNCHECKED_CAST")
                val g = platform.agent.QuestHelper.guide(platform.agent.QuestHelper.slug(q), null) as Map<String, Any?>?
                val req = g?.get("requirements") as? Map<*, *>
                (req?.get("skills") as? Map<*, *>).orEmpty().forEach { (s, l) ->
                    val i = Skills.SKILL_NAME.indexOfFirst { it.equals(s.toString(), true) }
                    if (i >= 0 && p.skills.getStaticLevel(i) < (l as Number).toInt()) lack("guide's $s $l")
                }
                (req?.get("quests") as? List<*>).orEmpty().forEach { n ->
                    if (platform.agent.QuestHelper.requiredQuest(p, n.toString())["state"] != "done") lack("guide's quest $n not done")
                }
                if (kit.derived) (req?.get("items") as? List<*>).orEmpty().forEach { e ->
                    val m = e as Map<*, *>
                    val id = (m["id"] as? Number)?.toInt() ?: return@forEach
                    val ids = listOf(id) + (m["alt"] as? List<*>).orEmpty().mapNotNull { ((it as? Map<*, *>)?.get("id") as? Number)?.toInt() }
                    val notes = ids.map { core.cache.def.impl.ItemDefinition.forId(it).noteId }.filter { it > 0 }
                    val held = (p.inventory.toArray() + p.equipment.toArray() + p.bank.toArray()).filterNotNull().filter { it.id in ids || it.id in notes }.sumOf { it.amount }
                    val need = (m["count"] as? Number)?.toInt() ?: 1
                    if (held < need) lack("guide's ${m["item"]} x$need held ($held)")
                }
                if (Kits.fights(g)) {
                    if (p.equipment.get(3) == null) lack("no weapon worn for its fights")
                    if (p.inventory.toArray().filterNotNull().none { it.definition.hasAction("eat") }) lack("no food for its fights")
                    val level = Kits.combat(Kits.foe(g))
                    for (s in Kits.COMBAT) if (p.skills.getStaticLevel(Skills.SKILL_NAME.indexOf(s)) < level) lack("$s below $level for its level ${Kits.foe(g)} foe")
                }
            }
            Questing.abandon(p)
        }
        assertEquals(emptyList<String>(), bad, "${bad.size} lacks:\n" + bad.joinToString("\n"))
    }

    /**
     * A level a guide's requirements notes state ("Level 46 Mining", "Magic 33") is one its Standard kit has: the kit
     * maker reads `requirements.skills`, so a level stated only in the notes (Swan Song's, Spirits of the Elid's) left
     * the kit short. Levels the notes give as optional are listed here with why.
     */
    @Test fun everyLevelAGuidesNotesStateIsInItsKit() {
        val optional = mapOf(
            "Animal Magnetism" to setOf("Ranged 50"), // picks the reward, the accumulator over the attractor
            "Heroes' Quest" to setOf("Agility 70"), // the pipe, instead of the dusty key the kit carries
            "Myths of the White Lands" to setOf("Crafting 30", "Agility 55", "Woodcutting 80"), // optional experience
            "Nature Spirit" to setOf("Crafting 18"), // to cast the silver sickle the kit carries
            "Shilo Village" to setOf("Smithing 4"), // to smith the bronze wire the kit carries
            "Tai Bwo Wannai Trio" to setOf("Fishing 65"), // Tiadeche hands over the karambwanji
            "The Knight's Sword" to setOf("Attack 50", "Defence 99", "Cooking 10", "Smithing 15"), // a test account's levels; the pie and bars the kit carries
            "Throne of Miscellania" to setOf("Farming 10", "Mining 30", "Fishing 35", "Woodcutting 45"), // any one helps win support; raking needs none
        )
        val skill = Skills.SKILL_NAME.joinToString("|")
        val stated = Regex("\\b(?:(?:level )?(\\d{1,2}) ($skill)\\b|($skill) (?:level )?(\\d{1,2})\\b)")
        val bad = ArrayList<String>()
        for ((q, kit) in Kits.standard()) {
            @Suppress("UNCHECKED_CAST")
            val g = platform.agent.QuestHelper.guide(platform.agent.QuestHelper.slug(q), null) as Map<String, Any?>? ?: continue
            val notes = (g["requirements"] as? Map<*, *>)?.get("notes") as? String ?: continue
            for (m in stated.findAll(notes)) {
                val s = m.groupValues[2].ifEmpty { m.groupValues[3] }
                val level = m.groupValues[1].ifEmpty { m.groupValues[4] }.toInt()
                val have = kit.stats.entries.firstOrNull { it.key.equals(s, true) }?.value ?: if (s == "Hitpoints") 10 else 1
                if (have < level && "$s $level" !in optional[q.questName].orEmpty()) bad.add("${q.questName}: $s $level (kit $have)")
            }
        }
        assertEquals(emptyList<String>(), bad, "levels stated in a guide's notes that its kit lacks")
    }

    /** A boss's quest is armed for the boss:Contact!'s level 191 Giant Scarab gets combat skills 75 and sharks, Holy
     *  Grail's Black Knight Titan (an Attack step, no `fight`) the melee set; Troll Stronghold wears its climbing boots
     *  with Death Plateau done, and Troll Romance has both done. */
    @Test fun aBossQuestsKitIsArmedForItsBoss() {
        @Suppress("UNCHECKED_CAST")
        fun guide(q: Quests) = platform.agent.QuestHelper.guide(platform.agent.QuestHelper.slug(q), null) as Map<String, Any?>?
        assertEquals(191, Kits.foe(guide(Quests.CONTACT)))
        val contact = Kits.standard(Quests.CONTACT)
        assertEquals(75, contact.stats["Attack"])
        assertTrue(contact.inventory.filter { it.id == 385 }.sumOf { it.amount } >= 10, "sharks: ${contact.inventory.map { "${it.id}x${it.amount}" }}")
        val grail = Kits.standard(Quests.HOLY_GRAIL)
        assertTrue(grail.worn.any { it.id == 1163 } && grail.worn.any { it.id == 1201 }, "rune: ${grail.worn.map { it.id }}")
        assertEquals(50, grail.stats["Defence"], "the level 120 Titan")
        player("troll").use { p ->
            Questing.start(p, "Troll Stronghold", Kits.STANDARD, null, null, null)
            assertEquals(3105, p.equipment.get(10)?.id, "climbing boots worn")
            Questing.start(p, "Troll Romance", Kits.STANDARD, null, null, null)
            assertEquals(100, stage(p, Quests.DEATH_PLATEAU))
            assertEquals(100, stage(p, Quests.TROLL_STRONGHOLD))
            assertEquals(3105, p.equipment.get(10)?.id)
        }
    }

    /** A quest with no row in kits.json is derived from its guide as the world runs, and listed. */
    @Test fun aQuestWithNoRowIsDerivedAndListed() {
        for (q in listOf(Quests.THE_CURSE_OF_ARRAV, Quests.MISSING_MY_MUMMY, Quests.THE_TALE_OF_THE_MUSPAH)) {
            val kit = Kits.standard(q)
            assertTrue(kit.derived)
            assertTrue(content.minigame.questing.QuestingWindow.quests().any { it.quest == q }, "${q.questName} listed")
        }
        assertEquals(Location(2734, 3727, 0), Kits.standard(Quests.THE_TALE_OF_THE_MUSPAH).at, "its guide's start, Erjolf")
    }

    /** The agent layer starts a run on the Questing world only. */
    @Test fun theToolStartsARunOnTheQuestingWorldOnly() {
        player("tool").use { p ->
            ServerConfigParser.tomlData = conf
            assertThrows(IllegalStateException::class.java) { Questing.start(p, "Cook's Assistant", Kits.STANDARD, null, null, null) }
            assertFalse(Questing.runs.containsKey(key(p)))
        }
    }

    /** A player's AI's `questing` lists the quests and starts a run by the Questing window's own Set up and Start, so the
     *  run is the one a person's clicks start: the kit at the start tile, the clock running; abandon ends it unrecorded. */
    @Test fun theQuestingToolStartsARunAsTheWindowDoes() {
        val pool = java.util.concurrent.Executors.newCachedThreadPool { r -> Thread(r).also { it.isDaemon = true } }
        @Suppress("UNCHECKED_CAST")
        fun call(player: String, vararg args: Pair<String, Any?>): Map<String, Any?> {
            val f = pool.submit<Any?> { platform.agent.Tools.all.first { it.name == "questing" }.run(mapOf("player" to player, *args)) }
            while (!f.isDone) { platform.agent.Agents.tick(); TestUtils.advanceTicks(1, false); Thread.sleep(5) }
            return f.get() as Map<String, Any?>
        }
        val w = content.minigame.questing.QuestingWindow
        player("win").use { person -> player("ai").use { p ->
            w.state(person).quest = "Cook's Assistant"
            w.click(person, 155, w.SETUP); w.click(person, 155, w.START)
            val clicked = Questing.runs[key(person)]!!
            platform.agent.Agents.online[key(p)] = platform.agent.Agent(key(p), live = true)
            try {
                @Suppress("UNCHECKED_CAST")
                val quests = call(key(p))["quests"] as List<Map<String, Any?>>
                assertEquals(w.quests().size, quests.size)
                assertEquals("Very Short", quests.first()["length"])
                assertEquals("Cook's Assistant", (call(key(p), "start" to "cook's assistant")["run"] as Map<*, *>)["quest"])
                val run = Questing.runs[key(p)]!!
                assertEquals(clicked.kit.json(), run.kit.json(), "the kit the window's Start gives")
                assertEquals(clicked.kit.category, run.kit.category)
                assertEquals(100, p.inventory.getAmount(995)); assertEquals(1, p.inventory.getAmount(3008))
                assertEquals(person.properties.teleportLocation, p.properties.teleportLocation)
                assertTrue(run.ticks() > 0, "the clock is running")
                assertEquals(w.STANDARD, w.state(p).page, "the window left as Set up and Start leave it")
                assertNull(call(key(p), "abandon" to true)["run"])
                assertFalse(Questing.runs.containsKey(key(p)))
                assertNull(Questing.last[key(p)], "abandoned: no record")
            } finally { platform.agent.Agents.online.remove(key(p)); pool.shutdown() }
        } }
    }
}
