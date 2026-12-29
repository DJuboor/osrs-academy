package tests

import MockPlayer
import MockSession
import TestUtils
import content.clue.ClueLevel
import content.event.holiday.Holiday
import content.event.holiday.Holiday.Season
import content.event.holiday.Presents
import content.event.holiday.SeasonListener
import content.event.holiday.Seasons
import content.item.DiangoReclaimInterface
import content.minigame.questing.QuestingShop
import content.system.CollectionLog
import core.ServerConstants
import core.api.amountInBank
import core.api.amountInInventory
import core.api.getAttribute
import core.api.setAttribute
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.NPCDefinition
import core.game.bots.AIPlayer
import core.game.bots.SkillingBotAssembler
import core.game.event.XPGainEvent
import core.game.ge.GEDB
import core.game.ge.GrandExchange
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.config.ClueRewardParser
import core.game.world.map.Location
import core.game.worldevents.holiday.HolidayRandomEventNPC
import core.game.worldevents.holiday.HolidayRandomEvents
import core.game.worldevents.holiday.HolidayRandoms
import core.game.worldevents.holiday.christmas.Giftmas
import core.game.worldevents.holiday.easter.EasterEvent
import core.net.packet.PacketWriteQueue
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.clock.GameClock
import platform.live.GameFeed
import platform.market.HolidayValues
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.sqrt

/** The holiday seasons (world.holiday_seasons): the rares, the presents, Diango's sets, and that nothing else gives a rare. */
class HolidaySeasonsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val oct = LocalDate.of(2026, 10, 31)
    private val dec = LocalDate.of(2026, 12, 25)
    private val april = LocalDate.of(2027, 4, 10)
    private val june = LocalDate.of(2027, 6, 1)
    private val feed = ArrayList<Map<String, Any?>>()

    @BeforeEach fun on() {
        ServerConstants.HOLIDAY_SEASONS = true
        CollectionLog.load()
        Seasons.askBeforeDestroying()
        GameFeed.on = { true }
        GameFeed.tap = { feed.add(it) }
    }

    @AfterEach fun off() {
        ServerConstants.HOLIDAY_SEASONS = false
        ServerConstants.HOLIDAY_ZONE = ""
        HolidayRandoms.force(null)
        Seasons.day = null
        GameFeed.tap = null
        GameFeed.on = { false }
        CollectionLog.load()
    }

    private fun person(name: String, rights: Rights = Rights.REGULAR_PLAYER): MockPlayer =
        TestUtils.getMockPlayer(name, rights = rights).also { setAttribute(it, "tutorial:complete", true) }

    private fun messages(p: Player): String {
        PacketWriteQueue.flush()
        return (p.details.session as MockSession).getPacketsWithOpcode(70).joinToString("\n") { String(it, Charsets.ISO_8859_1) }
    }

    private fun xp(p: Player, skill: Int, amount: Double) = Seasons.xpHook.process(p, XPGainEvent(skill, amount))
    private fun nextMinute() = GameClock.reset(GameClock.millis() + 60_000)

    private fun seasonOn(d: LocalDate): Season? { Seasons.day = d; return Seasons.active() }

    @Test fun offByDefaultAndTheNumbersAreTheSpecs() {
        ServerConstants.HOLIDAY_SEASONS = false
        Seasons.day = dec
        assertNull(Seasons.active())
        assertFalse(Seasons.closed(1050))
        fun odds(s: Season, id: Int) = Math.round(Seasons.RARES[s]!!.odds(id))
        assertEquals(100_000, odds(Season.HALLOWEEN, 1959)); assertEquals(266_667, odds(Season.HALLOWEEN, 1419))
        assertEquals(200_001, odds(Season.CHRISTMAS, 1050)); assertEquals(1_000_005, odds(Season.CHRISTMAS, 1042)); assertEquals(500_003, odds(Season.CHRISTMAS, 11949))
        assertEquals(183_332, odds(Season.EASTER, 7927)); assertEquals(549_997, odds(Season.EASTER, 1037))
        assertEquals(listOf(11, 18, 5), Season.values().sortedBy { listOf(Season.HALLOWEEN, Season.CHRISTMAS, Season.EASTER).indexOf(it) }.map { Seasons.SETS[it]!!.size })
        for (id in Seasons.SETS.values.flatten()) { assertTrue(id in Holiday.KEPT, "$id"); assertFalse(ItemDefinition.forId(id).isTradeable, "$id") }
        for (id in Seasons.RARE_ITEMS) assertEquals(id !in listOf(1419, 4079, 11949, 7927, 4566, 1037), ItemDefinition.forId(id).isTradeable, "$id")
    }

    @Test fun theSeasonsAreTheirFirstToTheirLastDay() {
        for ((d, want) in listOf(
            LocalDate.of(2026, 10, 16) to null, LocalDate.of(2026, 10, 17) to Season.HALLOWEEN, LocalDate.of(2026, 11, 7) to Season.HALLOWEEN, LocalDate.of(2026, 11, 8) to null,
            LocalDate.of(2026, 11, 30) to null, LocalDate.of(2026, 12, 1) to Season.CHRISTMAS, LocalDate.of(2026, 12, 31) to Season.CHRISTMAS, LocalDate.of(2027, 1, 1) to null,
            LocalDate.of(2027, 3, 31) to null, LocalDate.of(2027, 4, 1) to Season.EASTER, LocalDate.of(2027, 4, 30) to Season.EASTER, LocalDate.of(2027, 5, 1) to null))
            assertEquals(want, seasonOn(d), "$d")
        Seasons.day = null
        ServerConstants.HOLIDAY_ZONE = "America/Detroit"
        assertEquals(GameClock.localDate(ZoneId.of("America/Detroit")), Seasons.today())
        ServerConstants.HOLIDAY_ZONE = "Nowhere/Atall"
        assertEquals(ZoneId.systemDefault(), Seasons.zone)
        // forced ones go first: Hallowe'en, Christmas, Easter
        Seasons.day = dec
        HolidayRandoms.force(Season.EASTER); assertEquals(Season.EASTER, Seasons.active())
        ServerConstants.FORCE_HALLOWEEN_EVENTS = true; assertEquals(Season.HALLOWEEN, Seasons.active())
    }

    @Test fun tensOfMillionsOfRollsMatchTheTables() {
        for ((season, r) in Seasons.RARES) {
            val n = 40_000_000
            var wins = 0
            repeat(n) { if (r.roll() != null) wins++ }
            val expected = n.toDouble() / r.oneIn
            println("$season: $wins wins in $n active minutes, expected ${expected.toInt()}")
            assertTrue(abs(wins - expected) < 5 * sqrt(expected), "$season: $wins of $expected")
            val picks = HashMap<Int, Int>()
            val m = 2_000_000
            repeat(m) { picks.merge(r.pick(), 1, Int::plus) }
            assertEquals(r.table.map { it.item }.toSet(), picks.keys)
            for (row in r.table) {
                val want = m.toDouble() * row.weight / r.total
                println("  ${ItemDefinition.forId(row.item).name}: ${picks[row.item]} of ${want.toInt()}")
                assertTrue(abs(picks[row.item]!! - want) < 5 * sqrt(want), "${row.item}")
            }
        }
    }

    @Test fun oneRollAnActiveMinuteEvenOverARelogAndNoneForBotsAndAdmins() {
        Seasons.day = dec
        person("hs-minute").use { p ->
            xp(p, Skills.COOKING, 0.0)
            assertEquals(-1, getAttribute(p, "holiday:rare-minute", -1), "no experience, no roll")
            xp(p, Skills.COOKING, 0.1)
            val first = getAttribute(p, "holiday:rare-minute", -1)
            assertEquals(Seasons.minute(), first)
            assertTrue(10508 in Holiday.earned(p), "gaining experience unlocks the set")
            assertTrue("holiday:rare-minute" in p.gameAttributes.savedAttributes, "saved, so a relog brings no second roll")
            nextMinute()
            xp(p, Skills.ATTACK, 500.0)
            assertEquals(first + 1, getAttribute(p, "holiday:rare-minute", -1))
        }
        person("hs-admin", Rights.ADMINISTRATOR).use { assertFalse(Seasons.rolls(it)); assertTrue(Seasons.person(it)) }
        person("hs-mod", Rights.PLAYER_MODERATOR).use { assertTrue(Seasons.rolls(it)) }
        assertFalse(Seasons.person(AIPlayer(Location(3222, 3218, 0))))
        person("hs-tutorial").use { setAttribute(it, "tutorial:complete", false); assertFalse(Seasons.rolls(it), "the tutorial's end takes the pack") }
    }

    @Test fun aRareGoesToThePackElseTheBankElseTheFloor() {
        Seasons.day = dec
        person("hs-award").use { p ->
            feed.clear()
            Seasons.award(p, Season.CHRISTMAS, 1050)
            assertEquals(1, amountInInventory(p, 1050))
            assertTrue(messages(p).contains("A very rare Christmas drop: you found a Santa hat!"))
            assertEquals(1, CollectionLog.count(p, 1050))
            assertFalse(1050 in Holiday.reclaimable(p), "a tradeable one is never handed back")
            feed.single { it["kind"] == "drop" }.let { assertEquals(200_001.0, it["odds"]); assertEquals("minute", it["per"]); assertEquals(true, it["first"]) }
            while (p.inventory.freeSlots() > 0) p.inventory.add(Item(Items.BRONZE_DAGGER_1205))
            Seasons.award(p, Season.CHRISTMAS, 1042)
            assertEquals(1, amountInBank(p, 1042))
            assertTrue(messages(p).contains("Your inventory was full, so it was sent to your bank."))
            var id = 1
            for (bank in listOf(p.bankPrimary, p.bankSecondary)) while (bank.freeSlots() > 0) { if (ItemDefinition.forId(id)?.isUnnoted == true && id !in Seasons.RARE_ITEMS && id != 6199) bank.replace(Item(id), bank.freeSlot()); id++ }
            feed.clear()
            Seasons.award(p, Season.CHRISTMAS, 4079)
            assertEquals(1, feed.count { it["kind"] == "drop" }, "an earned one is told of once")
            assertTrue(messages(p).contains("it's on the floor - pick it up!"))
            assertNotNull(GroundItemManager.get(4079, p.location, p))
            assertTrue(4079 in Holiday.earned(p))
            assertFalse(4079 in Holiday.reclaimable(p), "on the floor, so not lost yet")
            GroundItemManager.destroy(GroundItemManager.get(4079, p.location, p))
            assertEquals(listOf(4079), Holiday.reclaimable(p).filter { it in Seasons.RARE_ITEMS })
        }
    }

    @Test fun dropAsksToDestroyTheUntradeableRares() {
        for (id in listOf(1419, 4079, 7927, 4566, 1037, 11949))
            assertEquals(true, ItemDefinition.forId(id).getConfiguration(core.game.system.config.ItemConfigParser.DESTROY, false) || ItemDefinition.forId(id).hasDestroyAction(), "$id")
    }

    @Test fun diangoHasTheSetOnlyForWhoTookPartAndARareOnlyForWhoWonIt() {
        Seasons.day = june
        person("hs-diango").use { p ->
            assertTrue(DiangoReclaimInterface.rows(p).isEmpty())
            Seasons.day = oct
            assertTrue(Seasons.unlockSet(p, Season.HALLOWEEN))
            assertFalse(Seasons.unlockSet(p, Season.HALLOWEEN), "once")
            val said = messages(p)
            assertTrue(said.contains("You can now claim the Halloween holiday items from Diango in Draynor Village!"))
            assertFalse(said.contains(CollectionLog.MESSAGE), "no eleven lines of log")
            Seasons.day = june
            assertEquals(Seasons.SETS[Season.HALLOWEEN]!!.toSet(), DiangoReclaimInterface.rows(p).map { it.first }.toSet())
            assertTrue(DiangoReclaimInterface.rows(p).all { it.second })
            val hood = DiangoReclaimInterface.rows(p).indexOfFirst { it.first == 11789 }
            assertTrue(DiangoReclaimInterface.take(p, hood))
            assertFalse(DiangoReclaimInterface.rows(p).any { it.first == 11789 }, "held now")
            assertFalse(DiangoReclaimInterface.rows(p).any { it.first == 1419 }, "no scythe unless won")
            Holiday.earn(p, 14658)
            assertFalse(14658 in Holiday.reclaimable(p), "the 15th egg's ears are never handed back")
            assertNull(Holiday.seasonGift(p, Season.HALLOWEEN, oct), "the set stands in for the yearly gift")
        }
    }

    @Test fun presentsComeAtASteadyPaceUpToTheDaysLimit() {
        Seasons.day = dec
        person("hs-presents").use { p ->
            fun minute(vararg gains: Pair<Int, Double>) { for ((s, x) in gains) Presents.trained(p, s, x); Presents.settle(p) }
            repeat(200) { minute(Skills.COOKING to 19.9) }
            assertEquals(0, amountInInventory(p, 6199), "under 20 experience a minute")
            var minutes = 0
            while (Presents.state(p).today[0] < 15) { minute(Skills.COOKING to 20.0); minutes++ }
            assertTrue(minutes in 45..75, "$minutes minutes to 15 presents")
            assertEquals(15, amountInInventory(p, 6199))
            messages(p).let {
                assertTrue(it.contains("You find a present while training! (1 of 15 from skilling today)"), it)
                assertTrue(it.contains("(15 of 15 from skilling today)")); assertTrue(it.contains("You have reached your daily limit of presents from skilling!"))
            }
            repeat(100) { minute(Skills.FISHING to 500.0, Skills.MAGIC to 65.0) }
            assertEquals(15, amountInInventory(p, 6199), "alchemy is skilling, and the day's are gone")
            minutes = 0
            while (Presents.state(p).today[1] < 5) { minute(Skills.MAGIC to 19.0, Skills.HITPOINTS to 1.0); minutes++ }
            assertTrue(minutes in 50..70, "$minutes minutes to 5 presents: magic that hit is combat")
            assertEquals(20, amountInInventory(p, 6199))
            // the next day, saved and read back
            val save = JSONObject(); Presents.Save().savePlayer(p, save)
            person("hs-presents2").use { q ->
                Presents.Save().parsePlayer(q, JSONParser().parse(save.toJSONString()) as JSONObject)
                repeat(100) { Presents.trained(q, Skills.COOKING, 50.0); Presents.settle(q) }
                assertEquals(0, amountInInventory(q, 6199), "a restart brings no more")
                Seasons.day = dec.plusDays(1)
                repeat(100) { Presents.trained(q, Skills.COOKING, 50.0); Presents.settle(q) }
                assertEquals(15, amountInInventory(q, 6199))
                Seasons.day = LocalDate.of(2027, 1, 1)
                repeat(100) { Presents.trained(q, Skills.COOKING, 50.0); Presents.settle(q) }
                assertEquals(15, amountInInventory(q, 6199), "none in January")
            }
        }
        person("hs-presentadmin", Rights.ADMINISTRATOR).use { p ->
            Seasons.day = dec
            repeat(50) { Presents.trained(p, Skills.COOKING, 50.0); Presents.settle(p) }
            assertEquals(0, amountInInventory(p, 6199))
        }
    }

    @Test fun aPresentWithNoRoomWaits() {
        Seasons.day = dec
        person("hs-wait").use { p ->
            while (p.inventory.freeSlots() > 0) p.inventory.add(Item(Items.BRONZE_DAGGER_1205))
            var id = 1
            for (bank in listOf(p.bankPrimary, p.bankSecondary)) while (bank.freeSlots() > 0) { if (ItemDefinition.forId(id)?.isUnnoted == true && id != 6199) bank.replace(Item(id), bank.freeSlot()); id++ }
            repeat(12) { Presents.trained(p, Skills.COOKING, 50.0); Presents.settle(p) }
            val due = Presents.state(p).waiting[0]
            assertTrue(due in 2..4, "$due waiting")
            repeat(due) { p.inventory.remove(Item(Items.BRONZE_DAGGER_1205)) }
            Seasons.day = june
            Presents.trained(p, Skills.COOKING, 1.0); Presents.settle(p)
            assertEquals(due, amountInInventory(p, 6199))
        }
    }

    @Test fun aPresentIsNeverEmptyAndNeverARare() {
        assertEquals(2.875, Presents.LOOT.totalWeight, 1e-9)
        val seen = HashSet<Int>()
        repeat(300_000) { val i = Presents.loot(); assertTrue(i.amount > 0); seen.add(i.id) }
        assertTrue(seen.none { Seasons.closed(it) }, "${seen.filter { Seasons.closed(it) }}")
        assertFalse(Items.ABYSSAL_WHIP_4151 in seen)
        assertTrue(Giftmas.MBOX_LOOT.any { it.id == 1050 }, "the table without the seasons keeps its own")
    }

    @Test fun nothingElseGivesARare() {
        val never = Seasons.RARE_ITEMS + 962 + CollectionLog.REWARDS
        // drop tables
        for (id in 0 until NPCDefinition.getDefinitions().size) {
            val t = NPCDefinition.getDefinitions()[id]?.dropTables?.table ?: continue
            assertTrue((t + t.guaranteedItems).none { Seasons.closed(it.id) || it.id in never }, "npc $id")
        }
        // shops and what lies on the ground
        val config = File(ServerConstants.CONFIG_PATH!!)
        fun rows(f: String) = (JSONParser().parse(File(config, f).readText()) as JSONArray).map { it as JSONObject }
        for (s in rows("shops.json")) Regex("\\{(\\d+),").findAll(s["stock"].toString()).forEach { assertFalse(it.groupValues[1].toInt() in never, "shop ${s["title"]}") }
        for (g in rows("ground_spawns.json")) assertFalse(g["item_id"].toString().toInt() in never, "$g")
        // clues
        for (t in listOf(ClueRewardParser.easyTable, ClueRewardParser.medTable, ClueRewardParser.hardTable, ClueRewardParser.rareTable)) assertTrue(t.none { it.id in never })
        person("hs-clue").use { p ->
            repeat(30_000) { for (i in ClueLevel.rollLoot(p, ClueLevel.HARD)) assertFalse(Seasons.closed(i.id) || i.id in listOf(981, 1989), "a casket's ${i.id}") }
            ServerConstants.HOLIDAY_SEASONS = false
            assertTrue((1..30_000).any { ClueLevel.rollLoot(p, ClueLevel.HARD).any { i -> i.id in never } }, "caskets as before with the seasons off")
            ServerConstants.HOLIDAY_SEASONS = true
            // the collection log
            CollectionLog.ITEMS.take(250).forEach { CollectionLog.obtain(p, it) }
            assertTrue(CollectionLog.claimRewards(p).isEmpty()); assertTrue(CollectionLog.REWARDS.none { amountInInventory(p, it) > 0 })
        }
        // Eliza's shop keeps only what no holiday gives
        assertEquals(setOf(14078, 14079, 14080, 11955, 11956, 11957, 11958), QuestingShop.HOLIDAY_ENTRIES.flatMap { it.items }.toSet())
        assertTrue(QuestingShop.ENTRIES.none { e -> e.items.any { it in never } })
        // bots
        for (w in SkillingBotAssembler.Wealth.values()) repeat(300) {
            assertTrue(SkillingBotAssembler().produce(w, Location(3222, 3218, 0)).equipment.toArray().none { it != null && Seasons.closed(it.id) })
        }
    }

    @Test fun botsStockNoRareOnTheExchange() {
        GEDB.init("ge_test.db")
        assertTrue(core.game.ge.PriceIndex.canTrade(1050), "people may trade it there")
        GEDB.run { c -> c.createStatement().executeUpdate("DELETE FROM bot_offers"); c.createStatement().executeUpdate("INSERT INTO bot_offers(item_id, amount) VALUES (1050, 3), (1042, 1), (1962, 9), (453, 7)") }
        platform.market.BotMarket.dropHolidayStock()
        GEDB.run { c -> val r = c.createStatement().executeQuery("SELECT item_id FROM bot_offers"); val left = ArrayList<Int>(); while (r.next()) left.add(r.getInt(1)); assertEquals(listOf(453), left) }
        val ids = Seasons.RARE_ITEMS + listOf(962, 1961, 1962, 11027) + ItemDefinition.forId(1050).noteId
        for (id in ids) { assertTrue(Seasons.closed(id), "$id"); assertFalse(GrandExchange.addBotOffer(id, 1), "$id") }
        for (id in listOf(1420, 1039 + 1000, 4151, 995, 14659)) assertFalse(Seasons.closed(id), "$id")
    }

    @Test fun theTradeableRaresHaveTheirPricesAndAreAlchedForNoMore() {
        assertEquals(Seasons.RARE_ITEMS.filter { ItemDefinition.forId(it).isTradeable }.toSet(), HolidayValues.PRICES.keys)
        GEDB.init("ge_test.db")
        val before = HolidayValues.PRICES.keys.associateWith { ItemDefinition.forId(it).value }
        val alch = HolidayValues.PRICES.keys.associateWith { ItemDefinition.forId(it).getAlchemyValue(true) }
        try {
            HolidayValues.apply()
            HolidayValues.resetGuides()
            for ((id, price) in HolidayValues.PRICES) {
                assertEquals(price, core.game.ge.PriceIndex.getValue(id), "$id")
                assertEquals(alch[id], ItemDefinition.forId(id).getAlchemyValue(true), "$id")
                val shop = TestUtils.getMockShop("general", true, false).getGPSell(Item(id), 0, 0)
                assertTrue(shop < 1000, "a shop pays $shop for $id")
            }
        } finally {
            before.forEach { (id, v) -> ItemDefinition.forId(id).value = v; ItemDefinition.forId(ItemDefinition.forId(id).noteId).value = v }
            File(ServerConstants.GRAND_EXCHANGE_DATA_PATH!!, "holiday-values-version").delete()
        }
    }

    @Test fun aGeneralStoreRefusesARareAndTakesTheRest() {
        val shop = TestUtils.getMockShop("general", true, false, Item(Items.BUCKET_1925, 5))
        person("hs-store").use { p ->
            shop.openFor(p)
            p.inventory.add(Item(1048)); p.inventory.add(Item(Items.IRON_DAGGER_1203))
            assertEquals(-1, shop.getSellPrice(p, p.inventory.getSlot(Item(1048))).second.amount)
            shop.sell(p, p.inventory.getSlot(Item(1048)), 1)
            assertEquals(1, amountInInventory(p, 1048))
            assertEquals(Items.COINS_995, shop.getSellPrice(p, p.inventory.getSlot(Item(Items.IRON_DAGGER_1203))).second.id)
            ServerConstants.HOLIDAY_SEASONS = false
            assertEquals(Items.COINS_995, shop.getSellPrice(p, p.inventory.getSlot(Item(1048))).second.id, "as before with the seasons off")
        }
    }

    @Test fun theLogListsTheRaresUnderHoliday() {
        val clue = CollectionLog.CATEGORIES.single { it.name == "Hard Treasure Trails" }.items
        val holiday = CollectionLog.CATEGORIES.single { it.name == "Holiday" }.items
        assertTrue(clue.none { it in Seasons.RARE_ITEMS || it in listOf(962, 981, 1989, 1961) })
        assertTrue(holiday.containsAll(Seasons.RARE_ITEMS))
        assertEquals(87, clue.size); assertEquals(60, holiday.size)
        ServerConstants.HOLIDAY_SEASONS = false
        CollectionLog.load()
        assertEquals(102, CollectionLog.CATEGORIES.single { it.name == "Hard Treasure Trails" }.items.size)
    }

    @Test fun easterTurnsWithTheCalendarAndNoRestart() {
        assertTrue(EasterEvent().checkActive(Calendar.getInstance()))
        val e = EasterEvent()
        Seasons.day = june
        e.tick(); assertNull(EasterEvent.spotted)
        Seasons.day = april
        e.tick(); val town = EasterEvent.spotted
        assertNotNull(town)
        person("hs-easter").use { p -> Seasons.greet(p, Season.EASTER); assertTrue(messages(p).contains("Eggs were last spotted in $town!")) }
        val out = GroundItemManager.getItems().filter { it.id in EasterEvent.eggs }
        assertTrue(out.isNotEmpty())
        Seasons.day = june
        e.tick()
        assertNull(EasterEvent.spotted)
        assertTrue(GroundItemManager.getItems().none { it.id in EasterEvent.eggs && !it.isRemoved })
        assertTrue(EasterEvent.EGGS_BROKEN.contains("2027"))
    }

    @Test fun visitorsComeInTheirSeasonAndNotNearABank() {
        fun put(p: Player, l: Location) { core.game.world.map.Region.load(core.game.world.map.RegionManager.forId(l.regionId)); val was = p.location; p.location = l; p.zoneMonitor.updateLocation(was) }
        person("hs-visit").use { p ->
            val timer = HolidayRandoms()
            fun visited(): Boolean {
                timer.run(p)
                val npc = getAttribute<HolidayRandomEventNPC?>(p, HolidayRandoms.EVENT_NPC, null)
                npc?.terminate(); p.removeAttribute(HolidayRandoms.EVENT_NPC)
                return npc != null
            }
            put(p, Location(3255, 3290, 0))
            Seasons.day = june; assertFalse(visited(), "no season")
            Seasons.day = april; assertFalse(visited(), "Easter has none")
            Seasons.day = dec; assertTrue(visited()); assertEquals("christmas", timer.currentHoliday)
            Seasons.day = oct; assertTrue(visited()); assertEquals("halloween", timer.currentHoliday)
            put(p, Location(3185, 3440, 0)); assertFalse(visited(), "at a bank")
        }
    }

    @Test fun loggingInGreetsAndUnlocksOnceTheSaveIsRead() {
        Seasons.day = dec
        person("hs-login").use { p ->
            SeasonListener().login(p)
            Holiday.state(p).earned.addAll(Seasons.SETS[Season.CHRISTMAS]!!) // what the save says, read after the login listeners
            TestUtils.advanceTicks(3, false)
            messages(p).let {
                assertTrue(it.contains("Happy Holidays! Train any skill to earn presents until Dec 31."), it)
                assertFalse(it.contains("You can now claim"), "told once, not at every login")
            }
        }
        person("hs-login2").use { p ->
            SeasonListener().login(p)
            TestUtils.advanceTicks(3, false)
            assertTrue(messages(p).contains("You can now claim the Christmas holiday items"))
        }
    }

    @Test fun jackFrostLeavesTheSnowmanASnowball() {
        assertEquals(7, HolidayRandomEvents.christmasEventsList.size); assertEquals(7, HolidayRandomEvents.halloweenEventsList.size)
        Seasons.day = dec
        person("hs-frost").use { p ->
            val l = Location(3255, 3290, 0)
            core.game.world.map.Region.load(core.game.world.map.RegionManager.forId(l.regionId)); p.location = l
            val frost = HolidayRandomEvents.JACK_FROST.npc.create(p)
            frost.init()
            for (i in 1..90) { TestUtils.advanceTicks(1, false); if (amountInInventory(p, Items.SNOWBALL_11951) > 0) break }
            assertEquals(1, amountInInventory(p, Items.SNOWBALL_11951))
            frost.terminate()
        }
    }

    /** With no free tile found around the player, a visitor that looks for one stands on theirs. */
    @Test fun aVisitorComesWhereNoTileAroundIsFree() {
        Seasons.day = dec
        person("hs-cramped").use { p ->
            p.location = Location(3255, 3290, 0).transform(6400, 0, 0) // no map there: no path ends
            for (event in listOf(HolidayRandomEvents.SANTA, HolidayRandomEvents.JACK_FROST)) {
                val npc = event.npc.create(p)
                npc.init()
                assertEquals(p.location, npc.location, event.name)
                npc.terminate()
            }
        }
    }

    /** What the website's home page says: the event running with its last day and rares, or the next one; nothing with the setting off. */
    @Test fun theWebsiteIsToldTheEventItsRaresOrTheNextOne() {
        Seasons.day = dec
        val view = Seasons.view()!!
        assertEquals(listOf("christmas", true, "2026-12-31"), listOf(view["season"], view["on"], view["until"]))
        val rares = (view["rares"] as List<*>).map { it as Map<*, *> }
        assertEquals(Seasons.RARES[Season.CHRISTMAS]!!.table.map { it.item }, rares.map { it["id"] })
        assertEquals(200_001L, rares.first { it["id"] == Items.SANTA_HAT_1050 }["oneIn"])
        for ((day, next, starts) in listOf(Triple(june, "halloween", "2027-10-17"), Triple(LocalDate.of(2027, 11, 8), "christmas", "2027-12-01"), Triple(LocalDate.of(2027, 1, 1), "easter", "2027-04-01"))) {
            Seasons.day = day
            assertEquals(mapOf("season" to next, "title" to next.replaceFirstChar { it.uppercase() }, "on" to false, "starts" to starts), Seasons.view())
        }
        Seasons.day = oct
        assertEquals("2026-11-07", Seasons.view()!!["until"])
        ServerConstants.HOLIDAY_SEASONS = false
        assertNull(Seasons.view())
    }
}
