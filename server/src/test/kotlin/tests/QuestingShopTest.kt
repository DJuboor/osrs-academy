package tests

import TestUtils
import com.moandjiezana.toml.Toml
import content.data.Quests
import content.event.holiday.Holiday
import content.item.DiangoReclaimInterface
import content.minigame.questing.Kits
import content.minigame.questing.Questing
import content.minigame.questing.QuestingBuilds
import content.minigame.questing.QuestingShop
import content.minigame.questing.QuestingStore
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import org.rs09.consts.Items
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File
import java.sql.DriverManager

/** The Questing world's reward shop, its points ledger, Diango's reclaim of what it sells, saved builds, and bug reports
 *  filed during a run (content.minigame.questing, content.event.holiday). */
class QuestingShopTest {
    companion object { init {
        TestUtils.preTestSetup()
        core.game.ge.GEDB.init(File.createTempFile("questing-shop-ge", ".db").also { it.deleteOnExit() }.path)
    } }

    private val conf = ServerConfigParser.tomlData
    private val db = File.createTempFile("questing-shop", ".db").also { it.deleteOnExit() }
    private fun sql() = DriverManager.getConnection("jdbc:sqlite:${db.path}")

    @BeforeEach fun store() {
        QuestingStore.connect = ::sql
    }

    @AfterEach fun back() {
        ServerConfigParser.tomlData = conf
        QuestingStore.connect = null
        QuestRepository.stageListener = null
        Questing.runs.clear()
        Questing.lastRun.clear()
        db.delete()
    }

    private fun questing(on: Boolean) {
        ServerConfigParser.tomlData = if (on) Toml(conf).read("[world]\nquesting = true") else conf
        if (on) Questing.install()
    }

    private fun player(tag: String): Player = TestUtils.getMockPlayer("s$tag" + System.nanoTime().toString(36).takeLast(5))
    private fun key(p: Player) = p.username.lowercase().replace(' ', '_')

    /** Points earned on Questing, as a run's awards would leave them. */
    private fun give(p: Player, points: Int) {
        QuestingStore.balance(key(p)) // the tables
        sql().use { it.createStatement().executeUpdate("INSERT INTO ${QuestingStore.POINTS} (account, earned, spent) VALUES ('${key(p)}', $points, 0)") }
    }

    @Test fun aBuySpendsItsPriceFromTheLedgerOnceAndFillsThePackOnTheMainWorld() {
        questing(false)
        val p = player("buy")
        give(p, 700)
        val t2 = QuestingShop.entry("adventurer-t2")
        assertNotNull(QuestingShop.buy(p, QuestingShop.entry("adventurer-t3")), "1,800 is more than 700")
        assertEquals(700, QuestingStore.balance(key(p)))
        assertNull(QuestingShop.buy(p, t2))
        assertEquals(100, QuestingStore.balance(key(p)))
        for (id in t2.items) {
            assertEquals(1, p.inventory.getAmount(id), "bought on the main world, it goes in the pack")
            assertTrue(id in Holiday.earned(p), "and Diango keeps it")
        }
        assertEquals(t2.items.toSet(), QuestingStore.unlocks(key(p)).toSet())
        assertNotNull(QuestingShop.buy(p, t2), "owned: not sold twice")
        assertEquals(100, QuestingStore.balance(key(p)))
    }

    /** The credit shop's list: what a clue gives stays off the shop; Jangles, which nothing
     *  else gives, sells once an account and Diango keeps it. */
    @Test fun ofTheCreditShopListOnlyJanglesIsSoldAndTheClueRaresAreNot() {
        assertEquals(listOf(14648), QuestingShop.RARE_ENTRIES.map { it.items.single() })
        val clue = core.game.system.config.ClueRewardParser.discontinuedTable.map { it.id }.toSet()
        for (id in listOf(1038, 1040, 1042, 1044, 1046, 1048, 1053, 1055, 1057, 962, 1050)) {
            assertTrue(id in clue, "$id comes from a hard clue")
            assertTrue(QuestingShop.ENTRIES.none { id in it.items }, "$id isn't sold")
        }
        questing(false)
        val p = player("jangles")
        give(p, 1500)
        assertNull(QuestingShop.buy(p, QuestingShop.RARE_ENTRIES.single()))
        assertNotNull(QuestingShop.buy(p, QuestingShop.RARE_ENTRIES.single()), "one each")
        p.inventory.clear()
        assertEquals(listOf(14648), Holiday.reclaimable(p))
    }

    /** "Sells once per account": a second character of the account can't buy the rare again; each
     *  character's points stay its own, and Diango keeps it for the character that bought it. */
    @Test fun aRareSellsOnceToAnAccountNotOnceToEachOfItsCharacters() {
        val tokens = File.createTempFile("questing-shop-tokens", ".db").also { it.deleteOnExit() }
        platform.accounts.LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${tokens.path}") }
        try {
            questing(false)
            val main = player("main"); val alt = player("alt")
            platform.accounts.McpTokens.adopt(key(main), key(alt))
            give(main, 1500); give(alt, 1500)
            val rare = QuestingShop.RARE_ENTRIES.single()
            assertNull(QuestingShop.buy(main, rare))
            assertNotNull(QuestingShop.buy(alt, rare), "the account has it already")
            assertEquals(1500, QuestingStore.balance(key(alt)), "nothing spent")
            assertTrue(14648 !in Holiday.earned(alt) && 14648 in Holiday.earned(main), "Diango keeps it for the buyer only")
            // another account's character still can
            val other = player("other"); give(other, 1500)
            assertNull(QuestingShop.buy(other, rare))
        } finally {
            platform.accounts.LoginTokens.connect = null; tokens.delete()
        }
    }

    /** Diango's free reclaim: an earned item comes back once per loss; one still held, dropped on
     *  the floor or a clue's (or any tradeable) never does. */
    @Test fun diangoHandsBackAnEarnedItemOncePerLossAndNothingElse() {
        val p = player("diango")
        Holiday.earn(p, Items.YO_YO_4079)
        p.inventory.add(Item(Items.YO_YO_4079))
        assertTrue(Items.YO_YO_4079 !in Holiday.reclaimable(p), "still held")
        p.inventory.clear()
        assertEquals(listOf(Items.YO_YO_4079), Holiday.reclaimable(p), "lost (destroyed)")
        assertTrue(DiangoReclaimInterface.take(p, DiangoReclaimInterface.rows(p).indexOfFirst { it.first == Items.YO_YO_4079 }))
        assertTrue(Items.YO_YO_4079 !in Holiday.reclaimable(p), "handed back once: held again")
        p.inventory.clear()
        val floor = core.game.node.item.GroundItemManager.create(Item(Items.YO_YO_4079), p.location, p)
        assertTrue(Items.YO_YO_4079 !in Holiday.reclaimable(p), "dropped: on the floor, not handed back too")
        core.game.node.item.GroundItemManager.destroy(floor) // it despawns with nobody taking it
        assertEquals(listOf(Items.YO_YO_4079), Holiday.reclaimable(p), "despawned: handed back")
        assertTrue(DiangoReclaimInterface.take(p, DiangoReclaimInterface.rows(p).indexOfFirst { it.first == Items.YO_YO_4079 }))
        assertTrue(Items.YO_YO_4079 !in Holiday.reclaimable(p), "once")
        p.inventory.clear()
        // a clue's partyhat: never earned, and a tradeable is never handed back even if it were
        Holiday.earned(p).add(Items.BLUE_PARTYHAT_1042)
        assertTrue(Items.BLUE_PARTYHAT_1042 !in Holiday.reclaimable(p))
        // every item he keeps is one that can't be traded, sold to the GE or a shop, or alched: it never leaves for value
        for (id in Holiday.KEPT) {
            val d = core.cache.def.impl.ItemDefinition.forId(id)
            assertFalse(d.isTradeable || d.isAlchemizable, "$id ${d.name}")
        }
    }

    @Test fun boughtOnQuestingItReachesTheMainCharacterThroughDiangoAtTheNextLogin() {
        questing(true)
        val q = player("cross")
        give(q, 250)
        assertNull(QuestingShop.buy(q, QuestingShop.holidayEntry(12645))) // the chocatrice cape: 2008, 100 points
        assertEquals(0, q.inventory.getAmount(12645), "bought on Questing, nothing goes in the Questing pack")
        assertEquals(150, QuestingStore.balance(key(q)))
        // the same account's main character, at its next login on the main world
        questing(false)
        val main = TestUtils.getMockPlayer(q.username)
        Holiday.earn(main, 4079) // a season's gift on the main world
        QuestingShop.sync(main)
        assertTrue(12645 in Holiday.reclaimable(main), "Diango hands the bought item back")
        assertTrue(4079 in QuestingStore.unlocks(key(q)), "and Questing's shop knows the gift is owned")
        assertEquals("Owned", QuestingShop.status(QuestingStore.unlocks(key(q)).toSet(), QuestingShop.holidayEntry(4079), 150))
    }

    @Test fun aTrophyIsFreeOnceEveryTimedQuestMeetsItsTime() {
        questing(true)
        val p = player("tro")
        val timed = Kits.standard().values.filter { it.trophies != null }
        assertTrue(timed.size >= 7, "the seven quests OSRS timed: ${timed.map { it.quest.questName }}")
        fun run(kit: content.minigame.questing.Kit) = QuestingStore.record(QuestingStore.Record(key(p), kit.quest.questName, Kits.STANDARD, "player",
            kit.json(), 0, "", kit.trophies!![0], emptyList(), null)).get() // at bronze's time
        timed.drop(1).forEach(::run)
        val bronze = QuestingShop.trophies(key(p))[0]
        assertEquals(1, bronze.toGo)
        val balance = QuestingStore.balance(key(p))
        assertNotNull(QuestingShop.buy(p, QuestingShop.entry("trophy-bronze")), "one quest still to go")
        run(timed[0])
        val after = QuestingStore.balance(key(p))
        assertNull(QuestingShop.buy(p, QuestingShop.entry("trophy-bronze")))
        assertEquals(after, QuestingStore.balance(key(p)), "claimed free")
        assertTrue(after > balance)
        assertNotNull(QuestingShop.buy(p, QuestingShop.entry("trophy-silver")), "silver's times are not met")
    }

    @Test fun diangoListsTheWholeListAndHandsBackOnlyWhatIsYoursFree() {
        questing(false)
        val p = player("dia")
        Holiday.earn(p, 1419) // a scythe: earned
        Holiday.earn(p, Holiday.QUESTING.first()) // a Questing cosmetic bought earlier
        p.inventory.add(Item(995, 10_000_000))
        val rows = DiangoReclaimInterface.rows(p)
        assertEquals(Holiday.SOLD.toSet(), rows.map { it.first }.filter { it in Holiday.SOLD }.toSet(), "every holiday item")
        assertEquals(setOf(1419, Holiday.QUESTING.first()), rows.take(2).map { it.first }.toSet(), "yours first")
        assertEquals(setOf(1419, Holiday.QUESTING.first()), rows.filter { it.second }.map { it.first }.toSet(), "yours are the bright ones")
        assertFalse(DiangoReclaimInterface.take(p, rows.indexOfFirst { it.first == 1037 }), "the bunny ears aren't yours: no Take, no sale")
        assertEquals(0, p.inventory.getAmount(1037))
        assertTrue(DiangoReclaimInterface.take(p, rows.indexOfFirst { it.first == 1419 }))
        assertEquals(1, p.inventory.getAmount(1419))
        assertEquals(10_000_000, p.inventory.getAmount(995), "free")
        assertFalse(DiangoReclaimInterface.rows(p).first { it.first == 1419 }.second, "held now: dim until it's lost again")
        assertTrue(DiangoReclaimInterface.NO_COINS.joinToString(" ").startsWith("Not for coins no more, partner. Holiday items are earned in Questing now."))
    }

    /** Past the window's 64 cells (an account can earn 74), what he can hand back comes first, and each Take leaves the
     *  rest to take: the 65th comes back too. */
    @Test fun moreThanTheWindowsCellsOfLostItemsAllComeBack() {
        questing(false)
        val p = player("dia74")
        Holiday.KEPT.forEach { Holiday.earn(p, it) }
        val lost = Holiday.reclaimable(p).size
        assertTrue(lost > DiangoReclaimInterface.CELLS, "$lost earned and lost")
        var taken = 0
        while (true) {
            val i = DiangoReclaimInterface.rows(p).indexOfFirst { it.second }
            if (i < 0) break
            val id = DiangoReclaimInterface.rows(p)[i].first
            assertTrue(DiangoReclaimInterface.take(p, i))
            p.inventory.remove(Item(id)); p.bank.add(Item(id)) // banked: held, so dim
            taken++
        }
        assertEquals(DiangoReclaimInterface.getEligibleItems(p).size, 0)
        assertTrue(taken > DiangoReclaimInterface.CELLS, "took $taken")
    }

    /** The speedy teleport scroll sells at 600; its Read turns the speedy home teleport on, and again off, and it is kept. */
    @Test fun theSpeedyScrollSellsAt600AndItsReadTurnsTheSpeedyHomeTeleportOnAndOff() {
        questing(false)
        val p = player("speedy")
        give(p, 600)
        assertNull(QuestingShop.buy(p, QuestingShop.entry("speedy-scroll")))
        assertEquals(0, QuestingStore.balance(key(p)))
        val scroll = p.inventory[p.inventory.getSlot(Item(content.minigame.questing.QuestingItems.SCROLL))]
        assertNotNull(scroll)
        assertFalse(content.minigame.questing.QuestingItems.speedy(p))
        content.minigame.questing.QuestingItems.Listeners().defineListeners()
        assertTrue(core.game.interaction.InteractionListeners.run(scroll.id, core.game.interaction.IntType.ITEM, "read", p, scroll))
        assertTrue(content.minigame.questing.QuestingItems.speedy(p))
        assertTrue(core.game.interaction.InteractionListeners.run(scroll.id, core.game.interaction.IntType.ITEM, "read", p, scroll))
        assertFalse(content.minigame.questing.QuestingItems.speedy(p))
        assertEquals(1, p.inventory.getAmount(scroll.id))
    }

    @Test fun theQuestingCapePlaysTheQuestPointCapesEmote() {
        val p = player("cape")
        assertTrue(content.skill.skillcapes.CapeEmote.play(p, content.minigame.questing.QuestingItems.CAPE))
        assertEquals(4945, p.animator.animation?.id)
        assertEquals(816, p.animator.graphics?.id)
        assertFalse(content.skill.skillcapes.CapeEmote.play(p, 9813), "the quest point cape keeps 530's own row")
    }

    @Test fun buildsAreTenAQuestPerAccountAndACopiedKitIsNamedForItsRun() {
        questing(true)
        val p = player("bld")
        val quest = "Dragon Slayer"
        fun kit(n: Int) = QuestingBuilds.Kit(listOf(Item(1351)), listOf(Item(995, n)))
        assertEquals(1, QuestingBuilds.save(key(p), quest, "Bow route", kit(1), null))
        for (i in 2..10) QuestingBuilds.save(key(p), quest, "Build $i", kit(i), null)
        assertThrows(QuestingBuilds.Full::class.java) { QuestingBuilds.save(key(p), quest, "Eleventh", kit(11), null) }
        assertEquals(10, QuestingBuilds.list(key(p), quest).size)
        assertEquals(emptyList<Any>(), QuestingBuilds.list(key(p), "Cook's Assistant"), "per quest")
        // a leaderboard row's kit, copied into a full list, replaces the build picked
        val run = QuestingStore.record(QuestingStore.Record("ardent", quest, Kits.OPEN, "player",
            mapOf("worn" to listOf(mapOf("id" to 853, "count" to 1)), "inventory" to listOf(mapOf("id" to 379, "count" to 5)), "value" to 0L, "bracket" to "100k"),
            0, "100k", 2201, emptyList(), null)).get().id
        assertThrows(QuestingBuilds.Full::class.java) { QuestingBuilds.copy(key(p), run, null) }
        assertEquals(4, QuestingBuilds.copy(key(p), run, 4))
        val copied = QuestingBuilds.list(key(p), quest).single { it.slot == 4 }
        assertTrue(Regex("""Ardent \d+:\d\d\.\d""").matches(copied.name), copied.name)
        assertEquals(listOf(853), copied.kit.worn.map { it.id })
        assertEquals(listOf(379 to 5), copied.kit.inventory.map { it.id to it.amount })
        // another world of the account sees the same builds
        assertEquals(10, QuestingBuilds.list(key(TestUtils.getMockPlayer(p.username)), quest).size)
    }

    @Test fun aBugReportMadeMidRunCarriesTheRunAndItsStep() {
        questing(true)
        val p = player("bug")
        // Cook's Assistant's quick guide, read as the wiki serves it
        val page = File("../wiki/pages/Cook's Assistant/Quick guide.wikitext").readText()
        val guide = page.substringAfter("<questhelper>").substringBefore("</questhelper>")
        val drafts = platform.agent.QuestHelper.draftDir(p.username)
        File(drafts, "cooks-assistant.json").apply { parentFile.mkdirs(); writeText(guide); deleteOnExit() }
        drafts.deleteOnExit()
        val run = Questing.start(p, "Cook's Assistant", Kits.STANDARD, null, null, null)
        Questing.tick()
        val block = Questing.report(p)!!
        assertEquals(run.id, block["run"])
        assertEquals("Cook's Assistant", block["quest"])
        assertEquals("Standard", block["category"])
        val step = block["step"] as Map<*, *>
        assertEquals("start", step["id"])
        assertEquals(1, step["n"])
        assertEquals(0, block["stage"])
        assertTrue((block["kit"] as Map<*, *>).containsKey("inventory"))
        assertNotNull((block["start"] as Map<*, *>)["stats"], "the run's start, in the setup form bug-stage hands a dev account")
        // the issue's body from this block is deploy/issues/bugs.py's (test_bugs.py)
        // the player wanders off the step's path: the block says so
        p.properties.teleportLocation = null
        p.location = core.game.world.map.Location(3093, 3493, 0) // Edgeville
        assertTrue(Questing.report(p)!!["off"].toString().contains("tiles from"), Questing.report(p)!!["off"].toString())
        // between runs: the last run, and the world
        Questing.end(p, run)
        val between = Questing.report(p)!!
        assertEquals(run.id, between["lastRun"])
        assertNull(between["step"])
    }
}
