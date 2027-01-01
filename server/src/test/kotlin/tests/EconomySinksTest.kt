package tests

import TestUtils
import com.moandjiezana.toml.Toml
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.ge.GrandExchange
import core.game.ge.GrandExchangeOffer
import core.game.ge.OfferState
import core.game.system.config.ServerConfigParser
import platform.market.CoinFlow
import platform.scaling.Preset
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rs09.consts.Items
import java.io.File

/**
 * E-9: the coins-in/out counter `/api/world` shows, the GE tax and Barrows repairs as its
 * graceful sinks, and potion doses priced alike.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class EconomySinksTest {
    companion object {
        private const val DB = "economy_sinks_test.db"
        init { TestUtils.preTestSetup(); File(DB).delete(); GEDB.init(DB) }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete() }
    }

    private fun <T> with(conf: String, block: () -> T): T =
        try { Preset.apply(Toml().read(conf)); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    private fun offer(item: Int, amount: Int, price: Int, sell: Boolean, uid: Int) = GrandExchangeOffer().also {
        it.offerState = OfferState.REGISTERED; it.itemID = item; it.offeredValue = price; it.amount = amount
        it.timeStamp = platform.clock.GameClock.millis(); it.index = 0; it.isBot = false; it.playerUID = uid; it.sell = sell
        it.writeNew()
    }

    private fun coinsTo(o: GrandExchangeOffer) = o.withdraw.filterNotNull().filter { it.id == Items.COINS_995 }.sumOf { it.amount }

    @Suppress("UNCHECKED_CAST")
    private fun hour() = (CoinFlow.view()["coins"] as Map<String, Any>)["hour"] as Map<String, Any>

    @Test fun aSaleBetweenTwoPeopleLosesTheTaxAndTheCounterShowsIt() = with("[world]\npreset = \"authentic\"\nge_bot_bid = 0.8\nge_tax = 0.02") {
        CoinFlow.reset()
        val buy = offer(Items.YEW_LOGS_1515, 10, 500, false, uid = 7101)
        val sell = offer(Items.YEW_LOGS_1515, 10, 500, true, uid = 7102)
        GrandExchange.exchange(sell, buy)
        assertEquals(10 * 500 - 10 * 10, coinsTo(sell), "the seller is paid less 2%")
        assertEquals(mapOf("ge_tax" to 100L), hour()["outBy"])
        assertEquals(0L, hour()["in"], "a trade between people brings no coins in")
        // OSRS's limits: nothing under 50 coins, at most 5M an item
        assertEquals(0, CoinFlow.geTax(49, 1_000))
        assertEquals(5_000_000, CoinFlow.geTax(2_000_000_000, 1))
    }

    @Test fun twoThousandAndNineHasNoTax() {
        CoinFlow.reset()
        assertEquals(0, CoinFlow.geTax(10_000, 10)) // the tests' world is Authentic
        val buy = offer(Items.YEW_LOGS_1515, 5, 400, false, uid = 7201)
        val sell = offer(Items.YEW_LOGS_1515, 5, 400, true, uid = 7202)
        GrandExchange.exchange(sell, buy)
        assertEquals(2_000, coinsTo(sell))
    }

    @Test fun theCounterKeepsEachHourBySourceAndRollsOver() {
        val p = TestUtils.getMockPlayer("coinflow")
        val real = CoinFlow.now
        var clock = 10 * 3_600_000L + 5
        try {
            CoinFlow.now = { clock }
            CoinFlow.reset()
            CoinFlow.into(p, "kill_coins", 3_000); CoinFlow.into(p, "alchemy", 700); CoinFlow.outOf(p, "shops", 1_200)
            CoinFlow.into(TestUtils.getMockPlayer("coinflow-bot", isBot = true), "drops", 9_999) // a scripted bot's coins are not the people's
            assertEquals(3_700L, hour()["in"]); assertEquals(1_200L, hour()["out"]); assertEquals(2_500L, hour()["net"])
            clock += 3_600_000L
            @Suppress("UNCHECKED_CAST") val coins = CoinFlow.view()["coins"] as Map<String, Any>
            assertEquals(0L, (coins["hour"] as Map<*, *>)["in"])
            assertEquals(mapOf("alchemy" to 700L, "kill_coins" to 3_000L), (coins["lastHour"] as Map<*, *>)["inBy"])
            assertEquals(3_700L, (coins["day"] as Map<*, *>)["in"])
            // the closed hour is in the file that outlives the world's container
            val line = File("data/logs/live/coins.jsonl").readLines().last()
            assertTrue(line.contains("\"start\":${10 * 3_600_000L}") && line.contains("\"inBy\":{\"alchemy\":700,\"kill_coins\":3000}"), line)
        } finally { CoinFlow.now = real; CoinFlow.reset(); p.close() }
    }

    @Test fun aPotionsDosesAreWorthTheSameEach() {
        val values = ItemDefinition.getDefinitions().values.map { it to it.value }
        try {
            platform.market.Values.apply()
            for ((four, three) in listOf(Items.ATTACK_POTION4_2428 to Items.ATTACK_POTION3_121, Items.SUPER_ATTACK4_2436 to Items.SUPER_ATTACK3_145,
                    Items.PRAYER_POTION4_2434 to Items.PRAYER_POTION3_139)) {
                val each4 = ItemDefinition.forId(four).value / 4.0; val each3 = ItemDefinition.forId(three).value / 3.0
                assertTrue(Math.abs(each4 - each3) <= 1.0, "${ItemDefinition.forId(four).name}: $each4 a dose beside $each3")
            }
        } finally { for ((d, v) in values) d.value = v }
    }

    @Test fun aMonstersCoinsCountAsTheyLandOnTheFloor() = with("[world]\npreset = \"authentic\"\ncoin_drops = 10\nkill_coins = true") {
        val p = TestUtils.getMockPlayer("coinflow-drop")
        val def = core.cache.def.impl.NPCDefinition.forId(1160)
        val real = def.dropTables.table
        try {
            CoinFlow.reset()
            core.game.node.item.GroundItemManager.getItems().clear()
            def.dropTables.table = core.api.utils.NPCDropTable().apply { add(core.api.utils.WeightedItem(Items.COINS_995, 100, 100, 1.0, true)) }
            def.dropTables.drop(core.game.node.entity.npc.NPC(1160, core.game.world.map.Location.create(3480, 9490, 0)), p)
            val landed = core.game.node.item.GroundItemManager.getItems().filter { it.id == Items.COINS_995 }.sumOf { it.amount.toLong() }
            @Suppress("UNCHECKED_CAST") val by = hour()["inBy"] as Map<String, Long>
            assertEquals(1_000L, by["drops"], "the table's 100 coins land as 1,000 at coin_drops 10")
            assertEquals(landed, by.values.sum(), "the counter is what landed, the kill_coins pile included")
            assertTrue((by["kill_coins"] ?: 0L) >= 2_000L)
        } finally { def.dropTables.table = real; core.game.node.item.GroundItemManager.getItems().clear(); p.close(); CoinFlow.reset() }
    }

    @Test fun noKillCoinsInADungeon() = with("[world]\npreset = \"authentic\"\nkill_coins = true") {
        content.minigame.dungeoneering.DungeonListeners().defineListeners()
        val p = TestUtils.getMockPlayer("coinflow-dg")
        val npc = core.game.node.entity.npc.NPC(1160, core.game.world.map.Location.create(3480, 9490, 0))
        try {
            assertTrue(platform.scaling.Drops.killCoins(npc, p) > 0, "outside, a kill pays")
            val settings = content.minigame.dungeoneering.DungeonSettings(1, 1, content.minigame.dungeoneering.DungeonSize.SMALL, 1)
            content.minigame.dungeoneering.Dungeon(settings, listOf(p), 7L).start()
            assertEquals(0, platform.scaling.Drops.killCoins(npc, p), "a dungeon's kills pay none")
        } finally { content.minigame.dungeoneering.Dungeon.of(p)?.leave(p, false); p.close() }
    }

    /** Pest Control's pests dropped kill_coins piles. A minigame's monsters drop what the source game's did. */
    @Test fun aPestControlKillDropsNoCoins() = with("[world]\npreset = \"authentic\"\ncoin_drops = 10\nkill_coins = true") {
        val p = TestUtils.getMockPlayer("coinflow-pc")
        val at = core.game.world.map.Location.create(2656, 2592, 0)
        val session = content.minigame.pestcontrol.PestControlSession(null, null)
        try {
            for (id in listOf(3742, 6142)) { // a ravager, a portal
                core.game.node.item.GroundItemManager.getItems().clear()
                val npc = core.game.node.entity.npc.NPC(id, at).also { it.addExtension(content.minigame.pestcontrol.PestControlSession::class.java, session) }
                npc.definition.dropTables.drop(npc, p)
                assertEquals(0, core.game.node.item.GroundItemManager.getItems().count { it.id == Items.COINS_995 }, "${npc.name}: no coins")
            }
        } finally { core.game.node.item.GroundItemManager.getItems().clear(); p.close() }
    }

    /** Every other minigame's own monster: none dropped anything in the source game (no table here), so no kill_coins either. */
    @Test fun noKillCoinsFromAMinigamesMonsters() = with("[world]\npreset = \"authentic\"\nkill_coins = true") {
        val p = TestUtils.getMockPlayer("coinflow-minigames")
        val at = core.game.world.map.Location.create(3222, 3218, 0)
        val ba = core.game.node.entity.npc.NPC(content.minigame.barbassault.BarbAssault.FIGHTERS[8], at)
        val tbw = core.game.node.entity.npc.NPC(2497, at).also { it.setAttribute(content.minigame.tbwcleanup.TbwThreats.ATTR_SPAWNED, true) }
        val monsters = mapOf(
            "Barbarian Assault" to ba,
            "Soul Wars avatar" to content.minigame.soulwars.SoulWarsAvatar(content.minigame.soulwars.SoulWars.AVATAR_OF_CREATION, at),
            "Soul Wars creature" to content.minigame.soulwars.SoulWarsCreature(content.minigame.soulwars.SoulWars.JELLY, at),
            "Fight Caves" to content.area.tzhaar.TzhaarFightCaveNPC(2743, at, null),
            "Inferno" to core.game.node.entity.npc.NPC(content.minigame.inferno.Inferno.ZEK, at),
            "Barrows" to content.minigame.barrows.BarrowBrother(p, 2026, at),
            "Rise of the Six" to core.game.node.entity.npc.NPC(content.minigame.riseofthesix.RiseOfTheSix.DHAROK, at),
            "Mage Arena" to content.minigame.magearena.KolodionNPC(911, at, null),
            "Pyramid Plunder" to content.minigame.pyramidplunder.PyramidPlunderMummyNPC(at, p),
            "Vinesweeper" to content.minigame.vinesweeper.VinesweeperNPC().construct(content.minigame.vinesweeper.Vinesweeper.RABBITS[0], at),
            "Tai Bwo Wannai cleanup" to tbw,
            "Theatre of Blood" to core.game.node.entity.npc.NPC(content.minigame.theatreofblood.Bloat.BLOAT, at))
        try {
            assertTrue(platform.scaling.Drops.killCoins(core.game.node.entity.npc.NPC(2497, at), p) > 0, "a tribesman outside the cleanup pays")
            for ((game, npc) in monsters) assertEquals(0, platform.scaling.Drops.killCoins(npc, p), "$game: ${npc.name} (level ${npc.definition.combatLevel})")
        } finally { p.close() }
    }

    @Test fun coinsTradedWithABotAreFlowAndBetweenPeopleAreNot() {
        val a = TestUtils.getMockPlayer("coinflow-a"); val b = TestUtils.getMockPlayer("coinflow-b")
        val bot = TestUtils.getMockPlayer("coinflow-trader", isBot = true)
        fun coins(n: Int) = core.game.container.Container(28).also { it.add(core.game.node.item.Item(Items.COINS_995, n)) }
        val none = core.game.container.Container(28)
        try {
            CoinFlow.reset()
            CoinFlow.traded(a, b, coins(50_000), none)
            assertEquals(0L, hour()["in"]); assertEquals(0L, hour()["out"])
            CoinFlow.traded(a, bot, coins(30_000), none) // a buys from the bot
            CoinFlow.traded(bot, b, coins(12_000), none) // b sells to the bot
            CoinFlow.passed(bot, a, 4_000, "bot_stakes") // a wins a stake off a bot
            assertEquals(mapOf("bot_trades" to 30_000L), hour()["outBy"])
            assertEquals(mapOf("bot_stakes" to 4_000L, "bot_trades" to 12_000L), hour()["inBy"])
        } finally { a.close(); b.close(); bot.close(); CoinFlow.reset() }
    }

    /** A bot's account uid is below every person's: its GE trades settling while it is offline are no flow. They counted as
     *  a person's, and waited for a login that never comes in Progress's pending map. */
    @Test fun anOfflineBotsExchangeTradesAreNoFlow() {
        CoinFlow.reset()
        CoinFlow.intoUid(-42, "ge_bots", 9_000)
        CoinFlow.outOfUid(-42, "ge_bots", 7_000)
        assertEquals(0L, hour()["in"]); assertEquals(0L, hour()["out"])
        CoinFlow.intoUid(424_242, "ge_bots", 9_000) // an offline person's: counted, and booked at its next login
        assertEquals(9_000L, hour()["in"])
        CoinFlow.reset()
    }

    @Test fun barrowsRepairsTakeTwoThousandAndNinesBiteOfTheCoinDial() {
        val broken = core.game.node.item.Item(Items.DHAROKS_HELM_0_4884)
        val base = with("[world]\npreset = \"authentic\"") { content.item.BarrowsEquipment.getRepairCost(broken) }
        assertEquals(60_000, base, "2009's price for a broken helm")
        assertEquals(600_000, with("[world]\npreset = \"authentic\"\ncoin_drops = 10") { content.item.BarrowsEquipment.getRepairCost(broken) })
    }

}
