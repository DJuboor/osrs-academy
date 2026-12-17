package tests

import TestUtils
import core.ServerConstants
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.ge.PriceIndex
import core.game.node.item.Item
import core.plugin.ClassScanner
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rs09.consts.Items
import platform.market.BotMarket
import platform.market.CoinFlow
import platform.market.OsrsExchange
import platform.market.Values
import java.io.File

/**
 * The exchange over every item the server defines once its content has loaded (the cache, item_configs.json and the items
 * code sets up at startup: Nex's gear, the defenders, the dragon pickaxe): what a Grand Exchange priced is priced here and
 * listed, and a values version resets only the guides it moved.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class MarketAuditTest {
    companion object {
        private const val DB = "market_audit_test.db"
        private const val GE = "market_audit_ge/"
        init {
            TestUtils.preTestSetup()
            ClassScanner.scanClasspath(); ClassScanner.loadPureInterfaces(); ClassScanner.loadSideEffectfulPlugins()
            File(DB).delete(); GEDB.init(DB)
            // GrandExchange.startup's steps, on a new world (no values version yet)
            File(GE).deleteRecursively(); ServerConstants.GRAND_EXCHANGE_DATA_PATH = GE
            Values.apply(); content.skill.herblore.Overload.price(); Values.ensureGuides(); Values.resetGuides()
        }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete(); File(GE).deleteRecursively() }
        private val file = (File(ServerConstants.DATA_PATH, "academy/item-values.json").reader().use { JSONParser().parse(it) } as JSONObject)
        /** What a Grand Exchange priced (2009's or today's OSRS's: server/tools/market/values.py). */
        val exchange: List<Int> = (file["exchange"] as List<*>?).orEmpty().map { (it as Number).toInt() }
        /** The cache tool's first new obj (Edits.kt's NEW_OBJS, the rune pouch): 530's own end at 14658. */
        const val FIRST_ADDED = 14659
    }

    @Test fun theHouseTabletIsPricedAsOsrsTradesIt() {
        // OSRS calls it "Teleport to house (tablet)": the remap missed it, and its 1 gp engine value was its guide
        val tab = ItemDefinition.forId(Items.TELEPORT_TO_HOUSE_8013)
        assertTrue(tab.value >= 100, "value ${tab.value}")
        assertEquals(tab.value, PriceIndex.getValue(tab.id))
        assertTrue(tab.id in OsrsExchange.listed())
    }

    @Test fun nexsGearAndTheSpiritShieldsTradeAtTheirExchangePrices() {
        val listed = OsrsExchange.listed()
        for (id in listOf(13736, 13738, 13740, 13742, 13744, content.boss.nex.NexIds.TORVA_BODY, content.boss.nex.NexIds.ZARYTE_CROSSBOW, content.boss.nex.NexIds.ANCIENT_HILT)) {
            assertTrue(id in listed, "${ItemDefinition.forId(id).name} listed")
            if (id != Items.BLESSED_SPIRIT_SHIELD_13736) assertTrue(PriceIndex.getValue(id) > 1_000_000, "${ItemDefinition.forId(id).name}: ${PriceIndex.getValue(id)}")
        }
        // the blessed shield is worth its parts, the holy elixir and spirit shield blessed together (values.py's TIED)
        assertEquals(PriceIndex.getValue(Items.HOLY_ELIXIR_13754) + PriceIndex.getValue(Items.SPIRIT_SHIELD_13734), PriceIndex.getValue(Items.BLESSED_SPIRIT_SHIELD_13736))
    }

    /** A worn-out Barrows piece bought from the bots and mended by Bob is never sold back to them for a gain. */
    @Test fun noWornBarrowsPieceIsWorthMendingToSell() {
        val gains = content.item.BarrowsEquipment.getAllEquipmentSets().mapNotNull { set ->
            val (whole, worn) = set.first() to set.last()
            if (!BotMarket.alwaysSells(worn)) return@mapNotNull null
            val bid = BotMarket.bid(whole); val gain = bid - CoinFlow.geTax(bid, 1) - BotMarket.ask(worn) - content.item.BarrowsEquipment.getRepairCost(Item(worn)) / 2 // an armour stand's least
            "${ItemDefinition.forId(worn).name}: $gain".takeIf { gain > 0 }
        }
        assertEquals(emptyList<String>(), gains)
    }

    /** Every item a Grand Exchange priced that a player can trade here is on this one: a guide, a buy limit, the cache's flag for the search. */
    @Test fun everyItemAnExchangePricedIsListedAndSearchable() {
        val listed = OsrsExchange.listed()
        val defs = ItemDefinition.getDefinitions().values.filter { it.isUnnoted && it.isTradeable && it.name != null && it.name != "null" && it.id != Items.COINS_995 }
        val priced = exchange.toSet()
        val faults = linkedMapOf<String, List<String>>(
            "no guide" to defs.filter { PriceIndex.getValue(it.id) < 1 || !PriceIndex.canTrade(it.id) }.map { "${it.name} (${it.id})" },
            "an exchange priced it, not listed" to defs.filter { it.id in priced && it.id !in listed }.map { "${it.name} (${it.id})" },
            "listed, no cache flag for the search" to defs.filter { it.id in listed && !it.stockMarket }.map { "${it.name} (${it.id})" },
        )
        println("market audit: ${defs.size} tradeable items, ${priced.size} exchange-priced, ${listed.size} listed; " + faults.entries.joinToString { "${it.key}: ${it.value.size}" })
        faults.forEach { (k, v) -> if (v.isNotEmpty()) println("  $k: ${v.take(60).joinToString()}") }
        assertEquals(emptyList<String>(), faults["an exchange priced it, not listed"]!! + faults["listed, no cache flag for the search"]!!)
    }

    /**
     * An item added past 530's own is on the exchange exactly when the source game traded it there, which its cache's
     * Grand Exchange flag says (opcode 65: the 575 and 601 objs carry their own; a hand-built obj is given it where
     * the source game listed it). Such an item is tradeable, listed (a guide and a buy limit), bought by the bots, and
     * sold by them unless its guide is over their limit (the tier-90 gear) or it is a Barrows totem, Rise of the Six's way in.
     * One without the flag (2010's extremes and super prayer,
     * Dungeoneering's rewards, quest items) stays off the exchange.
     */
    @Test fun anAddedItemIsOnTheExchangeExactlyWhenTheSourceGameTradedIt() {
        val listed = OsrsExchange.listed()
        val faults = ItemDefinition.getDefinitions().values.filter { it.id >= FIRST_ADDED && it.isUnnoted && it.name != null && it.name != "null" }.mapNotNull { d ->
            val guide = PriceIndex.getValue(d.id)
            val limit = d.getConfiguration(core.game.system.config.ItemConfigParser.GE_LIMIT, 0)
            println("added: ${d.name} (${d.id}) flag ${d.stockMarket} tradeable ${d.isTradeable} limit $limit guide $guide, bots buy ${BotMarket.bid(d.id)}, sell ${BotMarket.sells(d.id, guide, true, 0)}")
            val f = if (d.stockMarket) listOfNotNull(
                "untradeable".takeIf { !d.isTradeable },
                "not listed (guide $guide, buy limit $limit)".takeIf { d.id !in listed },
                "the bots don't buy it".takeIf { BotMarket.bid(d.id) < 1 },
                "the bots don't sell it".takeIf { d.id != content.item.tier90.Tier90.TOTEM && guide <= BotMarket.MAX_GUIDE && BotMarket.sells(d.id, guide, true, 0) == null },
            ) else listOfNotNull("listed, though the source game never traded it there".takeIf { d.id in listed })
            f.takeIf { it.isNotEmpty() }?.let { "${d.name} (${d.id}): ${it.joinToString()}" }
        }
        assertEquals(emptyList<String>(), faults)
    }

    /**
     * The exchange takes only a tradeable item with a buy limit, as RuneScape's own listed: off it, though tradeable, go
     * what 530's cache never flagged for the exchange (clue caskets, Stealing Creation's class items, quest and display
     * copies, holiday eggs), what it flagged but no exchange priced (a part-charged glory), and the archery ticket.
     * A row an older world kept for an untradeable (tokkul) goes at startup, and an open offer for any of
     * them comes back to its owner as an abort does.
     */
    @Test fun theExchangeTakesOnlyWhatRuneScapesOwnListed() {
        fun offer(item: Int, amount: Int, price: Int, sell: Boolean) = core.game.ge.GrandExchangeOffer().also {
            it.offerState = core.game.ge.OfferState.REGISTERED; it.itemID = item; it.offeredValue = price; it.amount = amount
            it.index = 0; it.playerUID = 4242; it.sell = sell; it.writeNew()
        }
        PriceIndex.allowItem(Items.TOKKUL_6529)
        val sold = offer(Items.ARCHERY_TICKET_1464, 100, 11, true)
        val bought = offer(Items.CASKET_2714, 2, 500, false)
        Values.ensureGuides()
        val guides = PriceIndex.allValues()
        val listed = OsrsExchange.listed(guides)
        // the casket, the class hatchet, the duplicate whip, the Phoenix crossbow, the display Infinity top, the Easter egg
        for (id in listOf(Items.ARCHERY_TICKET_1464, Items.TRADING_STICKS_6306, Items.CASKET_2714, Items.HATCHET_CLASS_1_14132, 4178, 767, Items.AMULET_OF_GLORY3_1710,
                Items.INFINITY_TOP_10605, 7928, Items.TOKKUL_6529)) {
            val n = "${ItemDefinition.forId(id).name} ($id)"
            assertFalse(PriceIndex.canTrade(id), "$n: the exchange takes it")
            assertFalse(id in guides || id in listed, "$n: priced or listed")
            assertEquals(0, BotMarket.bid(id), "$n: the bots buy it")
            assertEquals(null, BotMarket.sells(id, PriceIndex.getValue(id), PriceIndex.canTrade(id), 10), "$n: the bots sell it")
        }
        assertTrue(PriceIndex.canTrade(Items.ABYSSAL_WHIP_4151) && Items.ABYSSAL_WHIP_4151 in listed)
        assertTrue(sold.refresh() && bought.refresh())
        assertEquals(core.game.ge.OfferState.ABORTED, sold.offerState)
        assertEquals(listOf(Items.ARCHERY_TICKET_1464 to 100), sold.withdraw.filterNotNull().map { it.id to it.amount })
        assertEquals(core.game.ge.OfferState.ABORTED, bought.offerState)
        assertEquals(listOf(Items.COINS_995 to 1000), bought.withdraw.filterNotNull().map { it.id to it.amount })
    }

    /**
     * Variants a cheap conversion links trade in order (server/tools/market/values.py's ordered()): a charge used turns
     * an (n) into its (n-1) and the Fountain of Heroes charges an amulet for nothing, so among the listed forms of an
     * "X(n)" (or "X(tn)") family more charges never trade under fewer and the uncharged "X" never over a charged one;
     * a potion's or a drink's doses trade at one price a dose (Values.evenDoses), to the coin.
     */
    @Test fun variantsArePricedInOrder() {
        val listed = OsrsExchange.listed()
        val form = Regex("""^(.+?) ?\((t?)(\d+)\)$""")
        val defs = ItemDefinition.getDefinitions().values.filter { it.isUnnoted && it.id in listed && it.name != null }
        val byName = defs.associateBy { it.name!!.lowercase() }
        // by family (its name before the count, and whether it is the trimmed "(tn)" kind): each form's count
        val families = defs.mapNotNull { d -> form.find(d.name!!)?.let { m -> (m.groupValues[1].lowercase() to m.groupValues[2]) to (m.groupValues[3].toInt() to d) } }
            .groupBy({ it.first }, { it.second })
        val faults = ArrayList<String>()
        for ((key, forms) in families) {
            val sorted = forms.sortedBy { it.first }
            fun g(d: ItemDefinition) = PriceIndex.getValue(d.id)
            fun n(d: ItemDefinition) = "${d.name} (${d.id}) at ${g(d)}"
            if (forms.all { content.data.consumables.Consumables.getConsumableById(it.second.id) != null }) {
                val (top, d) = sorted.last()
                for ((k, e) in sorted) if (Math.abs(g(e) - k.toDouble() * g(d) / top) > k) faults.add("${n(e)}: not its doses' share of ${n(d)}")
                continue
            }
            sorted.zipWithNext().forEach { (a, b) -> if (g(b.second) < g(a.second)) faults.add("${n(b.second)} under ${n(a.second)}") }
            val uncharged = byName[if (key.second == "t") "${key.first}(t)" else key.first]
            if (uncharged != null && forms.none { it.second.id == uncharged.id } && g(uncharged) > g(sorted.first().second))
                faults.add("${n(uncharged)} uncharged over ${n(sorted.first().second)}")
        }
        println("variants: ${families.size} families, ${faults.size} out of order\n" + faults.joinToString("\n"))
        assertEquals(emptyList<String>(), faults)
    }

    @Test fun aWorldOnThePreviousVersionResetsOnlyTheGuidesItMoved() {
        val dir = File("market_audit_ge2/").apply { deleteRecursively(); mkdirs() }
        val was = ServerConstants.GRAND_EXCHANGE_DATA_PATH
        try {
            ServerConstants.GRAND_EXCHANGE_DATA_PATH = dir.path + "/"
            File(dir, "academy-values-version").writeText(Values.previous!!)
            val kept = Values.changed.keys.first { it !in Values.moved && PriceIndex.canTrade(it) }
            val moved = Values.moved.first { PriceIndex.canTrade(it) } // whatever this version moved
            for (id in listOf(kept, moved)) GEDB.run { it.createStatement().executeUpdate("UPDATE price_index SET value = 7, unique_trades = 5 WHERE item_id = $id") }
            Values.resetGuides()
            assertEquals(7, PriceIndex.getValue(kept), "a traded guide the version didn't move")
            assertEquals(ItemDefinition.forId(moved).value, PriceIndex.getValue(moved))
        } finally { ServerConstants.GRAND_EXCHANGE_DATA_PATH = was; dir.deleteRecursively() }
    }
}
