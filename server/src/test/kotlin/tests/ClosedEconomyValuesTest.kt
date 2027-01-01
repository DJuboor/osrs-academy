package tests

import TestUtils
import com.moandjiezana.toml.Toml
import content.data.ChargedItem
import content.item.BarrowsEquipment
import content.item.PoisonedWeaponListeners
import content.skill.cooking.CalquatDecant
import content.skill.fletching.LogCraftInfo
import core.ServerConstants
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.ge.GrandExchangeOffer
import core.game.ge.OfferState
import core.game.ge.PriceIndex
import core.game.shops.Shops
import core.game.system.config.ServerConfigParser
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rs09.consts.Items
import platform.clock.GameClock
import platform.market.BotMarket
import platform.market.BuyLimit
import platform.market.ClosedEconomyValues
import platform.market.Recipes
import platform.market.ValueChain
import platform.market.Values
import platform.scaling.Preset
import java.io.File

/**
 * A closed economy's item values (world.closed_economy_values) (platform.market.ClosedEconomyValues) and the rules behind them: where the game turns one item
 * into another for little or nothing, buying the first from the exchange's bots and selling them the second gains no
 * coins. A later remap of the values that opens such a gap again fails here. Also the two limits on trade with the
 * bots: an account's buy limit holds against their endless supply, and their hourly buying cap holds for a sale.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class ClosedEconomyValuesTest {
    companion object {
        private const val DB = "closed_economy_values_test.db"
        private const val GE = "closed_economy_values_ge/"
        init {
            TestUtils.preTestSetup(); ServerConstants.CLOSED_ECONOMY_VALUES = true; ServerConstants.SHOP_PRICES_FROM_VALUE = true
            ClassScanner.scanClasspath(); ClassScanner.loadPureInterfaces(); ClassScanner.loadSideEffectfulPlugins()
            if (Shops.shopsById.isEmpty()) Shops().startup()
            File(DB).delete(); GEDB.init(DB)
            // GrandExchange.startup's steps, on a new world
            File(GE).deleteRecursively(); ServerConstants.GRAND_EXCHANGE_DATA_PATH = GE
            Values.apply(); ClosedEconomyValues.apply(); content.skill.herblore.Overload.price()
            Values.ensureGuides(); Values.resetGuides(); ClosedEconomyValues.resetGuides(); BotMarket.correctOutliers()
        }
        @AfterAll @JvmStatic fun cleanup() {
            File(DB).delete(); File(GE).deleteRecursively()
            ClosedEconomyValues.undo(); ServerConstants.CLOSED_ECONOMY_VALUES = false; ServerConstants.SHOP_PRICES_FROM_VALUE = false
        }
    }

    private class Turn(val what: String, val from: List<Pair<Int, Int>>, val to: List<Pair<Int, Int>>, val fee: Int = 0)

    private fun name(id: Int) = "${ItemDefinition.forId(id)?.name} ($id)"
    private fun listed(id: Int) = ItemDefinition.forId(id) != null && PriceIndex.canTrade(id)

    /** What the turn gains through the bots, or null when they don't sell a thing it needs or the exchange lacks an item of it. */
    private fun gain(t: Turn): Long? {
        if ((t.from + t.to).any { !listed(it.first) }) return null
        if (t.from.any { !BotMarket.alwaysSells(it.first) }) return null
        val cost = t.from.sumOf { (id, n) -> BotMarket.ask(id).toLong() * n } + t.fee
        val paid = t.to.sumOf { (id, n) -> BotMarket.bid(id).toLong() * n }
        return paid - cost
    }

    private fun turns(): List<Turn> {
        val out = ArrayList<Turn>()
        // Bob mends a worn-out Barrows piece for its full repair cost
        for (set in BarrowsEquipment.getAllEquipmentSets()) {
            val def = BarrowsEquipment.getDefinition(set.first()) ?: continue
            out.add(Turn("mend", listOf(def.brokenId to 1), listOf(def.repairedId to 1), def.baseRepairCost))
        }
        // a charged item's charges are used up; the Heroes' and Legends' Guilds restore three kinds for nothing
        val restored = setOf(ChargedItem.AMULET_OF_GLORY, ChargedItem.SKILLS_NECKLACE, ChargedItem.COMBAT_BRACELET)
        for (c in ChargedItem.values()) for (a in c.ids) for (b in c.ids) {
            if (a == b) continue
            val down = (ChargedItem.getCharge(a) ?: 0) > (ChargedItem.getCharge(b) ?: 0)
            if (down || c in restored) out.add(Turn(if (down) "use charges" else "restore charges", listOf(a to 1), listOf(b to 1)))
        }
        // enchanting jewellery (content.item.EnchantJewelleryTabListener's pairs): the runes only add to the cost
        for ((a, b) in listOf(1637 to 2550, 1656 to 3853, 1694 to 1727, 11072 to 11074, 1639 to 2552, 1658 to 5521, 1696 to 1729,
            11076 to 11079, 1641 to 2568, 1660 to 11194, 1698 to 1725, 11085 to 11088, 1643 to 2570, 1662 to 11090, 1700 to 1731,
            11092 to 11095, 1645 to 2572, 1664 to 11113, 1702 to 1704, 11115 to 11126, 6575 to 6583, 6577 to 11128, 6581 to 6585, 11130 to 11133))
            out.add(Turn("enchant", listOf(a to 1), listOf(b to 1)))
        // a cleaning cloth wipes the poison off
        for (p in PoisonedWeaponListeners.PoisonSets.values()) for (form in intArrayOf(p.p, p.pp, p.ppp))
            out.add(Turn("wipe poison", listOf(form to 1), listOf(p.base to 1)))
        // a keg pours into beer glasses
        for (k in CalquatDecant.calquatDrinks.values) {
            for ((i, keg) in listOf(k.oneDose, k.twoDose, k.threeDose, k.fourDose).withIndex())
                out.add(Turn("pour", listOf(keg to 1, Items.BEER_GLASS_1919 to i + 1), listOf(k.glass to i + 1)))
            for ((i, keg) in listOf(k.oneMature, k.twoMature, k.threeMature, k.fourMature).withIndex())
                out.add(Turn("pour", listOf(keg to 1, Items.BEER_GLASS_1919 to i + 1), listOf(k.matureGlass to i + 1)))
        }
        // a spirit shield is blessed with a holy elixir (content.item.SpiritShieldBlessListener)
        out.add(Turn("bless", listOf(13754 to 1, 13734 to 1), listOf(13736 to 1)))
        // granite splits by weight
        out.add(Turn("split", listOf(6981 to 1), listOf(6979 to 4)))
        out.add(Turn("split", listOf(6983 to 1), listOf(6981 to 2, 6979 to 2)))
        // a container fills at any fountain
        for ((a, b) in listOf(229 to 227, 1925 to 1929, 1935 to 1937, 1923 to 1921)) out.add(Turn("fill", listOf(a to 1), listOf(b to 1)))
        // three bars make a pair of platelegs
        out.add(Turn("smith", listOf(2359 to 3), listOf(1071 to 1)))
        return out
    }

    @Test fun everyValueInTheFileIsTheItemsValueAndItsGuide() {
        assertTrue(ClosedEconomyValues.items.size > 200, "the file loaded: ${ClosedEconomyValues.items.size} items")
        for ((id, value) in ClosedEconomyValues.items) {
            val def = ItemDefinition.forId(id) ?: continue
            assertEquals(value, def.value, "${name(id)}: value")
            if (def.noteId > -1) assertEquals(value, ItemDefinition.forId(def.noteId).value, "${name(id)}: its note's value")
            if (PriceIndex.canTrade(id)) assertEquals(value, PriceIndex.getValue(id), "${name(id)}: guide")
        }
    }

    @Test fun theGuidesAreSetOncePerVersionOfTheFile() {
        val id = 1702 // dragonstone amulet, one of the file's items (glory(4) left it: upstream orders charged forms now)
        val value = ItemDefinition.forId(id).value
        GEDB.run { conn -> conn.prepareStatement("UPDATE price_index SET value = ? WHERE item_id = ?").apply { setInt(1, value + 7); setInt(2, id); executeUpdate() } }
        ClosedEconomyValues.resetGuides()
        assertEquals(value + 7, PriceIndex.getValue(id), "a traded guide was reset on the same version")
        File(GE, "closed-economy-values-version").writeText("an older one")
        ClosedEconomyValues.resetGuides()
        assertEquals(value, PriceIndex.getValue(id), "a new version did not reset the guide")
    }

    @Test fun turningOneItemIntoAnotherThroughTheBotsGainsNothing() {
        val all = turns()
        val judged = all.mapNotNull { t -> gain(t)?.let { t to it } }
        assertTrue(judged.size > 100, "only ${judged.size} of ${all.size} turns could be judged")
        val loops = judged.filter { it.second > 0 }.map { (t, g) -> "${t.what}: ${t.from.joinToString(" + ") { "${it.second} x ${name(it.first)}" }} -> ${t.to.joinToString(" + ") { "${it.second} x ${name(it.first)}" }} gains $g" }
        assertEquals(emptyList<String>(), loops)
    }

    @Test fun theSameItemUnderTwoIdsHasOnePrice() {
        for ((a, b) in listOf(1702 to 1683, 6581 to 6579, 9050 to 9044, 10698 to 2607, 9419 to 9418, 11222 to 11217))
            if (ItemDefinition.forId(a) != null && ItemDefinition.forId(b) != null)
                assertEquals(ItemDefinition.forId(b).value, ItemDefinition.forId(a).value, "${name(a)} beside ${name(b)}")
    }

    @Test fun anEverydayToolCostsWhatTheGameItselfSetsIt() {
        for (id in listOf(Items.NEEDLE_1733, Items.TINDERBOX_590, Items.CHISEL_1755, Items.HAMMER_2347, Items.SHEARS_1735))
            assertEquals(1, ItemDefinition.forId(id).value, name(id))
        assertEquals(5, ItemDefinition.forId(Items.VIAL_229).value)
    }

    @Test fun arrowShaftsPriceNoLogUp() {
        // 30 to 90 shafts a log: the value chain holds a log's guide at what they pay, so shafts of 5 lifted willow, maple and more
        try {
            Preset.apply(Toml().read("[world]\npreset = \"authentic\"\nge_bot_bid = 0.8"))
            val shaft = maxOf(PriceIndex.getValue(Items.ARROW_SHAFT_52), ValueChain.floor(Items.ARROW_SHAFT_52))
            assertEquals(1, shaft, "an arrow shaft")
            // what the log's shafts pay, less the fletcher's margin, is within its value
            for (l in LogCraftInfo.values().filter { it.finishedItemId == Items.ARROW_SHAFT_52 }) {
                val value = ItemDefinition.forId(l.logItemId).value
                val margin = ValueChain.margin(Recipes.all.first { it.inputs[0].id == l.logItemId && it.outputs[0].id == l.finishedItemId })
                assertTrue(l.amount * shaft - margin <= value, "${name(l.logItemId)} is worth $value, its ${l.amount} shafts ${l.amount * shaft}")
            }
        } finally { Preset.apply(ServerConfigParser.tomlData!!) }
    }

    private fun offer(item: Int, amount: Int, sell: Boolean, uid: Int, price: Int) = GrandExchangeOffer().also {
        it.offerState = OfferState.REGISTERED; it.itemID = item; it.offeredValue = price; it.amount = amount
        it.timeStamp = GameClock.millis(); it.index = 0; it.isBot = false; it.playerUID = uid; it.sell = sell
        it.writeNew()
    }

    /** The bots' supply has no end, so the buy limit is what bounds a purchase from them: it holds, for four hours, per account. */
    @Test fun theBuyLimitHoldsAgainstTheBotsEndlessSupply() {
        val item = Items.AMULET_OF_GLORY4_1712
        val limit = BuyLimit.limit(item)
        assertTrue(limit in 1..1000, "limit $limit")
        val ask = BotMarket.ask(item)
        val first = offer(item, limit + 50, false, uid = 8101, price = ask)
        BotMarket.sellTo(first)
        assertEquals(limit, first.completedAmount, "bought past the limit")
        val second = offer(item, 5, false, uid = 8101, price = ask)
        BotMarket.sellTo(second)
        assertEquals(0, second.completedAmount, "a second offer bought past the limit")
        val other = offer(item, 5, false, uid = 8102, price = ask)
        BotMarket.sellTo(other)
        assertEquals(5, other.completedAmount, "another account has its own limit")
        GameClock.reset(GameClock.millis() + BuyLimit.WINDOW - 1)
        BotMarket.sellTo(second)
        assertEquals(0, second.completedAmount, "the window reset early")
        GameClock.reset(GameClock.millis() + 1)
        BotMarket.sellTo(second)
        assertEquals(5, second.completedAmount, "the window never reset")
    }

    /** The bots buy an account's sale only up to their hourly cap for the item, and no more until the hour has passed. */
    @Test fun theBotsHourlyBuyingCapHoldsForASale() {
        val item = Items.AMULET_OF_GLORY_1704
        val cap = BotMarket.capPerHour(item)
        assertTrue(cap in 1..100, "cap $cap")
        val bid = BotMarket.bid(item)
        val first = offer(item, cap + 20, true, uid = 8201, price = bid)
        assertEquals(cap, BotMarket.buyFrom(first), "sold past the cap")
        val second = offer(item, 3, true, uid = 8201, price = bid)
        assertEquals(0, BotMarket.buyFrom(second), "a second offer sold past the cap")
        assertEquals(0, BotMarket.capLeft(8201, item))
        GameClock.reset(GameClock.millis() + 3_600_000L - 1)
        assertEquals(0, BotMarket.buyFrom(second), "the hour reset early")
        GameClock.reset(GameClock.millis() + 1)
        assertTrue(BotMarket.buyFrom(second) > 0, "the hour never reset")
        // an offer priced over what the bots ever pay (their ask: upstream's market makers may bid above the backstop's
        // bid, never at their ask) is not bought at all
        assertEquals(0, BotMarket.buyFrom(offer(item, 1, true, uid = 8202, price = BotMarket.ask(item) + 1)))
    }

    /** A rare the guide puts over the bots' selling limit is bought one an hour and never sold by them. */
    @Test fun aRareOverTheSellingLimitIsBoughtOneAnHourAndNeverSold() {
        val item = Items.DHAROKS_HELM_4716
        assertTrue(PriceIndex.getValue(item) > BotMarket.MAX_GUIDE)
        assertEquals(false, BotMarket.alwaysSells(item))
        assertEquals(1, BotMarket.capPerHour(item))
        val sale = offer(item, 3, true, uid = 8301, price = BotMarket.bid(item))
        assertEquals(1, BotMarket.buyFrom(sale))
        assertEquals(0, BotMarket.buyFrom(sale))
        // its worn-out form is no cheaper way to one
        assertEquals(false, BotMarket.alwaysSells(Items.DHAROKS_HELM_0_4884))
    }
}
