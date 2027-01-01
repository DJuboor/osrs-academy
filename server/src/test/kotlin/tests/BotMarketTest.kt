package tests

import TestUtils
import content.item.tier90.Tier90
import core.game.ge.GEDB
import core.game.ge.GrandExchange
import core.game.ge.GrandExchangeOffer
import core.game.ge.OfferState
import core.game.ge.PriceIndex
import platform.market.BotMarket
import platform.market.Classes
import platform.market.Classes.Kind
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rs09.consts.Items
import java.io.File

/**
 * The bots price an item by its class, their market makers (MarketMaker's books) in front of the backstop, buy up to the
 * account's and the world's hourly caps, and guides hold against steering; low guides are fixed.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class BotMarketTest {
    companion object {
        private const val DB = "bot_market_test.db"
        init { TestUtils.preTestSetup(); File(DB).delete(); GEDB.init(DB) }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete() }
    }

    private fun offer(item: Int, amount: Int, price: Int, sell: Boolean, uid: Int = 4242) = GrandExchangeOffer().also {
        it.offerState = OfferState.REGISTERED; it.itemID = item; it.offeredValue = price; it.amount = amount
        it.timeStamp = platform.clock.GameClock.millis(); it.index = 0; it.isBot = false; it.playerUID = uid; it.sell = sell
        it.writeNew()
    }

    @Test fun botsBuyAtTheirBidUpToTheCap() {
        // yew logs: a commodity no shop stocks; their book pays more than the backstop
        PriceIndex.allowItem(Items.YEW_LOGS_1515)
        val g = PriceIndex.getValue(Items.YEW_LOGS_1515)
        val bid = BotMarket.buys(Items.YEW_LOGS_1515, g, true)!!
        assertEquals(true, bid > BotMarket.bid(Items.YEW_LOGS_1515), "the book's bid $bid is no better than the backstop's")
        assertEquals(0, BotMarket.buyFrom(offer(Items.YEW_LOGS_1515, 10, bid + 1, true)), "bought above the bid")
        val stock = GrandExchange.getBotstockForId(Items.YEW_LOGS_1515)
        val o = offer(Items.YEW_LOGS_1515, 10, 1, true) // asks less: paid the bid
        assertEquals(10, BotMarket.buyFrom(o))
        assertEquals(10 * bid, o.totalCoinExchange)
        assertEquals(OfferState.COMPLETED, o.offerState)
        assertEquals(stock + 10, GrandExchange.getBotstockForId(Items.YEW_LOGS_1515), "not put in the bots' stock")

        // a valuable: a handful an hour
        PriceIndex.allowItem(Items.DRAGON_LONGSWORD_1305)
        val cap = BotMarket.capPerHour(Items.DRAGON_LONGSWORD_1305)
        assertEquals(true, cap in 1..5, "cap $cap")
        assertEquals(cap, BotMarket.buyFrom(offer(Items.DRAGON_LONGSWORD_1305, cap + 3, 1, true)))
        assertEquals(0, BotMarket.buyFrom(offer(Items.DRAGON_LONGSWORD_1305, 1, 1, true)), "bought past the hour's cap")
        assertEquals(1, BotMarket.buyFrom(offer(Items.DRAGON_LONGSWORD_1305, 1, 1, true, uid = 4343)), "another account has its own cap")
    }

    /** A host's margin: whatever the stock and the item's trade, bought at 20% over the guide or more, sold at 20% under it or less. */
    @Test fun aHostsMarginKeepsTheBotsOffTheGuide() {
        val items = listOf(Items.YEW_LOGS_1515, Items.SHARK_385, Items.NATURE_RUNE_561, Items.DRAGON_BONES_536, Items.RUNE_PLATEBODY_1127, Items.DRAGON_LONGSWORD_1305)
        items.forEach { PriceIndex.allowItem(it) }
        fun off(item: Int, stock: Int): Pair<Double, Double> {
            val g = PriceIndex.getValue(item)
            return BotMarket.sells(item, g, true, stock)!!.toDouble() / g to BotMarket.buys(item, g, true, stock)!!.toDouble() / g
        }
        assertEquals(true, items.any { off(it, 5_000).first < 1.19 }, "without one the book sells closer to the guide")
        core.ServerConstants.GE_BOT_MARGIN = 20
        try {
            for (item in items) for (stock in listOf(0, 1, 50, 5_000, 200_000)) {
                val (ask, bid) = off(item, stock)
                val g = PriceIndex.getValue(item).toDouble()
                assertEquals(true, ask >= 1.2 - 1 / g, "$item sold at $ask of its guide with $stock in stock")
                assertEquals(true, bid <= 0.8, "$item bought at $bid of its guide with $stock in stock")
            }
            // the trades themselves, not only the quotes
            val g = PriceIndex.getValue(Items.YEW_LOGS_1515)
            val sale = offer(Items.YEW_LOGS_1515, 10, 1, true, uid = 4501)
            assertEquals(10, BotMarket.buyFrom(sale))
            assertEquals(10 * (g * 0.8).toInt(), sale.totalCoinExchange)
            assertEquals(0, BotMarket.sellBook(offer(Items.YEW_LOGS_1515, 10, (g * 1.2).toInt() - 1, false, uid = 4502)), "sold under the margin")
            val q = platform.bots.BotTrade.quote(Items.YEW_LOGS_1515)
            assertEquals(true, q.sell >= g * 1.2 && q.buy <= g * 0.8, "a world bot's own trade: ${q.buy} and ${q.sell} about $g")
        } finally { core.ServerConstants.GE_BOT_MARGIN = 0 }
    }

    @Test fun aLoginsCharactersShareOneHourlyCap() {
        // one an hour of a dear rare, and a handful of a valuable, for the login, however many characters sell
        platform.market.LimitHolder.record(4402, 4401)
        platform.market.LimitHolder.record(4403, 4401)
        PriceIndex.allowItem(Items.RUNE_PLATEBODY_1127)
        val cap = BotMarket.capPerHour(Items.RUNE_PLATEBODY_1127)
        assertEquals(true, cap >= 1, "cap $cap")
        assertEquals(cap, BotMarket.buyFrom(offer(Items.RUNE_PLATEBODY_1127, cap + 3, 1, true, uid = 4402)))
        assertEquals(0, BotMarket.buyFrom(offer(Items.RUNE_PLATEBODY_1127, 1, 1, true, uid = 4403)), "a second character sold past the login's cap")
        assertEquals(0, BotMarket.capLeft(4401, Items.RUNE_PLATEBODY_1127), "the login's own character")
        assertEquals(1, BotMarket.buyFrom(offer(Items.RUNE_PLATEBODY_1127, 1, 1, true, uid = 4404)), "another login has its own cap")
    }

    @Test fun botsDontBuyRares() {
        PriceIndex.allowItem(Items.BLUE_PARTYHAT_1042)
        GEDB.run { it.createStatement().executeUpdate("UPDATE price_index SET value = 333300000 WHERE item_id = ${Items.BLUE_PARTYHAT_1042}") }
        assertEquals(0, BotMarket.buyFrom(offer(Items.BLUE_PARTYHAT_1042, 1, 1, true)))
    }

    @Test fun botStockFillsABidAtTheBooksAsk() {
        PriceIndex.allowItem(Items.STEEL_BAR_2353)
        val ask = BotMarket.marketPrice(Items.STEEL_BAR_2353, false)
        assertEquals(true, ask < BotMarket.ask(Items.STEEL_BAR_2353), "the book's ask $ask is no better than the backstop's")
        val low = offer(Items.STEEL_BAR_2353, 5, ask - 1, false)
        BotMarket.sellTo(low)
        assertEquals(0, low.completedAmount, "sold below the ask")
        val fair = offer(Items.STEEL_BAR_2353, 5, ask, false)
        BotMarket.sellTo(fair)
        val stock = GrandExchange.getBotstockForId(Items.STEEL_BAR_2353)
        assertEquals(5, fair.completedAmount); assertEquals(5 * ask, fair.totalCoinExchange)
        val more = offer(Items.STEEL_BAR_2353, 5, ask, false)
        BotMarket.sellTo(more)
        assertEquals(stock - more.completedAmount, GrandExchange.getBotstockForId(Items.STEEL_BAR_2353), "a sale from the book left its stock")
    }

    @Test fun lowGuidePricesAreReset() {
        PriceIndex.allowItem(Items.COWHIDE_1739) // starts at its alchemy value, 1 gp
        BotMarket.correctOutliers()
        assertEquals(250, PriceIndex.getValue(Items.COWHIDE_1739))
    }

    @Test fun aShopsStockTradesAroundTheShopPriceAndIsCapped() {
        // a shop stocking bronze arrows: the bots sell over its price with no stock, and buy under it up to the hour's cap like anything else
        core.game.shops.Shops.shopsById[90001] = core.game.shops.Shop("test arrows", arrayOf(core.game.shops.ShopItem(Items.BRONZE_ARROW_882, 100)))
        try {
            PriceIndex.allowItem(Items.BRONZE_ARROW_882)
            val value = core.cache.def.impl.ItemDefinition.forId(Items.BRONZE_ARROW_882).value
            assertEquals((value * BotMarket.ASK).toInt().coerceAtLeast(1), BotMarket.ask(Items.BRONZE_ARROW_882))
            assertEquals(true, BotMarket.bid(Items.BRONZE_ARROW_882) <= value * 0.8, "bought there, it sells to the bots at a loss")
            val buy = offer(Items.BRONZE_ARROW_882, 10_000, BotMarket.ask(Items.BRONZE_ARROW_882), false) // its buy limit
            BotMarket.sellTo(buy)
            assertEquals(10_000, buy.completedAmount, "the bots ran out of a shop item")
            val sell = offer(Items.BRONZE_ARROW_882, 20_000, 0, true, uid = 4901)
            assertEquals(BotMarket.capPerHour(Items.BRONZE_ARROW_882), BotMarket.buyFrom(sell), "a shop item has the hour's cap too")
        } finally { core.game.shops.Shops.shopsById.remove(90001) }
        // a shop nothing opens is no shop
        val had = core.game.shops.Shops.shopsById[183]
        core.game.shops.Shops.shopsById[183] = core.game.shops.Shop("no door", arrayOf(core.game.shops.ShopItem(Items.MAGIC_LOGS_1513, 100)))
        try { assertEquals(false, BotMarket.isShopItem(Items.MAGIC_LOGS_1513)) }
        finally { if (had == null) core.game.shops.Shops.shopsById.remove(183) else core.game.shops.Shops.shopsById[183] = had }
    }

    private fun guide(item: Int, value: Int) {
        PriceIndex.allowItem(item)
        GEDB.run { it.createStatement().executeUpdate("UPDATE price_index SET value = $value, total_value = ${value.toLong() * 1000}, unique_trades = 1000 WHERE item_id = $item") }
    }

    @Test fun theBotsBuyABarrowsTotemAndNeverSellOne() {
        guide(Tier90.TOTEM, 50_000)
        assertEquals(40_000, BotMarket.bid(Tier90.TOTEM))
        assertEquals(false, BotMarket.alwaysSells(Tier90.TOTEM))
    }

    @Test fun theBotsPriceAnItemByItsClass() {
        assertEquals(Kind.COMMODITY, Classes.kind(Items.SHARK_385))
        assertEquals(Kind.COMMODITY, Classes.kind(Items.RUNE_SCIMITAR_1333))
        assertEquals(Kind.EARNED, Classes.kind(Items.ABYSSAL_WHIP_4151))
        assertEquals(Kind.EARNED, Classes.kind(Items.DARK_BOW_11235))
        assertEquals(Kind.NEVER, Classes.kind(Items.FIRE_CAPE_6570), "an untradeable")
        assertEquals(Kind.NEVER, Classes.kind(7460), "untradeable gloves a shop lists")
        assertEquals(Kind.NEVER, Classes.kind(14122), "a Stealing Creation pickaxe")
        assertEquals(Kind.NEVER, Classes.kind(12934), "Fist of Guthix's rune berserker shield 0")
        assertEquals(Kind.EARNED, Classes.kind(4860), "Ahrim's hood 0 is a Barrows piece")
        assertEquals(Kind.EARNED, Classes.kind(10362), "a treasure trail reward: the trimmed amulet of glory")
        // a shark: the backstop at 1.25x and 0.8x of the guide, the book between them
        val shark = core.cache.def.impl.ItemDefinition.forId(Items.SHARK_385).value
        guide(Items.SHARK_385, shark)
        assertEquals((shark * 1.25).toInt(), BotMarket.ask(Items.SHARK_385, shark, true)); assertEquals((shark * 0.8).toInt(), BotMarket.bid(Items.SHARK_385, shark, true))
        val book = BotMarket.quote(Items.SHARK_385, shark, true)!!
        assertEquals(true, book.bid in (shark * 0.8).toInt() + 1 until shark && book.ask in shark + 1 until (shark * 1.25).toInt(), "the book's $book about a guide of $shark")
        assertEquals(book.bid, BotMarket.buys(Items.SHARK_385, shark, true))
        // a whip under the limit: three whips' worth to buy, with or without stock, and 0.8x to sell
        guide(Items.ABYSSAL_WHIP_4151, 900_000)
        assertEquals(Kind.EARNED, BotMarket.cls(Items.ABYSSAL_WHIP_4151))
        assertEquals(2_700_000, BotMarket.marketPrice(Items.ABYSSAL_WHIP_4151, false))
        assertEquals(true, BotMarket.sells(Items.ABYSSAL_WHIP_4151, 900_000, true, 5)!! in 900_001 until 2_700_000, "a whip a person sold them is sold on at the book's ask, under the premium")
        assertEquals(720_000, BotMarket.marketPrice(Items.ABYSSAL_WHIP_4151, true))
        val atGuide = offer(Items.ABYSSAL_WHIP_4151, 1, 1_125_000, false)
        BotMarket.sellTo(atGuide)
        assertEquals(0, atGuide.completedAmount, "a whip sold at a commodity's price")
        val atPremium = offer(Items.ABYSSAL_WHIP_4151, 1, 2_700_000, false)
        BotMarket.sellTo(atPremium)
        assertEquals(1, atPremium.completedAmount)
        // over the limit the bots sell none of their own, but still buy a duplicate drop at 0.8x, one an hour, and sell that one on; a party hat they never touch
        guide(Items.ABYSSAL_WHIP_4151, 1_480_000)
        assertEquals(Kind.NEVER, BotMarket.cls(Items.ABYSSAL_WHIP_4151))
        assertEquals(null, BotMarket.sells(Items.ABYSSAL_WHIP_4151, 1_480_000, true, 0)); assertEquals(true, BotMarket.sells(Items.ABYSSAL_WHIP_4151, 1_480_000, true, 5)!! > 1_480_000); assertEquals(1_184_000, BotMarket.buys(Items.ABYSSAL_WHIP_4151, 1_480_000, true))
        assertEquals(1, BotMarket.capPerHour(Items.ABYSSAL_WHIP_4151))
        guide(Items.YELLOW_PARTYHAT_1040, 100_000_000)
        assertEquals(Kind.NEVER, BotMarket.cls(Items.YELLOW_PARTYHAT_1040))
        val hat = offer(Items.YELLOW_PARTYHAT_1040, 1, Int.MAX_VALUE, false)
        BotMarket.sellTo(hat)
        assertEquals(0, hat.completedAmount); assertEquals(0, BotMarket.buyFrom(offer(Items.YELLOW_PARTYHAT_1040, 1, 1, true)))
        assertEquals(100_000_000, BotMarket.marketPrice(Items.YELLOW_PARTYHAT_1040, false), "the guide, for what waits on a player")
    }

    @Test fun aSetIsItsParts() {
        // third age melee: the set's own value is 20, its parts are far over the limit; the clerk unpacks it for nothing
        val thirdAge = 11858
        guide(thirdAge, 20)
        for (part in core.game.ge.GEItemSet.forId(thirdAge).components) guide(part, 40_000_000)
        assertEquals(Kind.NEVER, BotMarket.cls(thirdAge))
        // the bots buy earned gear over the limit (a duplicate drop, one an hour) and never sell it: a set is bought at its parts' bids summed
        assertEquals(null, BotMarket.sells(thirdAge, 20, true, 0)); assertEquals(4 * 32_000_000, BotMarket.buys(thirdAge, 20, true))
        assertEquals(1, BotMarket.capPerHour(thirdAge))
        val bid = offer(thirdAge, 1, 1_000_000, false)
        BotMarket.sellTo(bid)
        assertEquals(0, bid.completedAmount, "a third age set from the bots")
        // rune armour (l): sold at its parts' asks summed and bought at their bids summed
        val rune = 11838
        guide(rune, 20)
        val parts = core.game.ge.GEItemSet.forId(rune).components
        for (part in parts) guide(part, core.cache.def.impl.ItemDefinition.forId(part).value)
        assertEquals(parts.sumOf { BotMarket.ask(it) }, BotMarket.ask(rune))
        assertEquals(parts.sumOf { BotMarket.bid(it) }, BotMarket.bid(rune))
        val cheap = offer(rune, 1, 25, false)
        BotMarket.sellTo(cheap)
        assertEquals(0, cheap.completedAmount, "a rune set at 1.25x its own 20 gp")
        assertEquals(true, BotMarket.capPerHour(rune) <= 5, "the cap counts the parts' worth: ${BotMarket.capPerHour(rune)}")
    }

    @Test fun theWorldsBudgetStopsTheTwentyFirstAccount() {
        // 200k an hour for an account (test.conf): two battlestaves at a 70k guide, so forty for the world
        guide(Items.BATTLESTAFF_1391, 70_000)
        val cap = BotMarket.capPerHour(Items.BATTLESTAFF_1391)
        assertEquals(2, cap)
        for (account in 1..BotMarket.WORLD_CAPS) assertEquals(cap, BotMarket.buyFrom(offer(Items.BATTLESTAFF_1391, cap + 1, 1, true, uid = 5000 + account)), "account $account")
        assertEquals(0, BotMarket.buyFrom(offer(Items.BATTLESTAFF_1391, 1, 1, true, uid = 5021)), "the 21st account sold past the world's budget")
        assertEquals(0, BotMarket.capLeft(5001, Items.BATTLESTAFF_1391), "the count is in the database, not the process")
        // one an hour of a dearer item only while the bid for one is within the cap: 240k guide pays 192k, 300k would pay 240k
        guide(Items.MAGIC_SEED_5316, 240_000)
        assertEquals(1, BotMarket.capPerHour(Items.MAGIC_SEED_5316))
        guide(Items.MAGIC_SEED_5316, 300_000)
        assertEquals(0, BotMarket.capPerHour(Items.MAGIC_SEED_5316))
        assertEquals(0, BotMarket.buyFrom(offer(Items.MAGIC_SEED_5316, 1, 1, true, uid = 5030)))
    }

    @Test fun theWorldsBudgetGrowsWithPeopleUpToItsCeiling() {
        // 20 accounts' caps, one more for every ten people, at most 120
        assertEquals(listOf(20, 30, 120, 120), listOf(0, 100, 1_000, 5_000).map { BotMarket.worldCaps(it) })
    }

    @Test fun twoAccountsCantMoveAGuide() {
        guide(Items.YEW_LOGS_1515, 800) // over what the value chain holds the logs at for their arrow shafts
        val (a, b) = 6001 to 6002
        fun trade(price: Int, seller: Int = a, buyer: Int = b) {
            val buy = offer(Items.YEW_LOGS_1515, 1_000, price, false, uid = buyer)
            GrandExchange.exchange(offer(Items.YEW_LOGS_1515, 1_000, price, true, uid = seller), buy)
            assertEquals(1_000, buy.completedAmount, "the offer itself fills at any price")
        }
        trade(1_000) // new accounts: nothing, though the price is inside the band
        assertEquals(800, PriceIndex.getValue(Items.YEW_LOGS_1515))
        platform.market.GuideGuard.season(a); platform.market.GuideGuard.season(b)
        trade(1); trade(8_000) // outside 0.8x..1.25x
        assertEquals(800, PriceIndex.getValue(Items.YEW_LOGS_1515))
        trade(1_000) // inside: counted once, and held to 5% of where the day began
        val moved = PriceIndex.getValue(Items.YEW_LOGS_1515)
        assertEquals(true, moved in 801..840, "guide $moved")
        repeat(5) { trade(1_000); trade(1_000, seller = b, buyer = a) } // back and forth within the hour
        assertEquals(moved, PriceIndex.getValue(Items.YEW_LOGS_1515))
        // a crowd of seasoned accounts still can't take it past the day's step
        for (n in 1..40) { platform.market.GuideGuard.season(6100 + n); platform.market.GuideGuard.season(6200 + n); trade(1_000, seller = 6100 + n, buyer = 6200 + n) }
        assertEquals(840, PriceIndex.getValue(Items.YEW_LOGS_1515))
    }

    @Test fun remappedValuesAreTheItemsValue() {
        val dir = kotlin.io.path.createTempDirectory("values").toFile()
        val old = core.ServerConstants.DATA_PATH
        val coalDef = core.cache.def.impl.ItemDefinition.forId(Items.COAL_453)
        val coalValue = coalDef.value
        // Values.apply also evens every potion's doses: put every value back, not only coal's
        val values = core.cache.def.impl.ItemDefinition.getDefinitions().values.map { it to it.value }
        try {
            File(dir, "academy").mkdirs()
            File(dir, "academy/item-values.json").writeText("""{"version":"t","items":{"453":176}}""")
            core.ServerConstants.DATA_PATH = dir.path
            platform.market.Values.apply()
            val coal = core.cache.def.impl.ItemDefinition.forId(Items.COAL_453)
            assertEquals(176, coal.value)
            assertEquals(176, core.cache.def.impl.ItemDefinition.forId(coal.noteId).value)
            assertEquals(27, coal.getAlchemyValue(true)) // high alchemy stays on the cache's own 45: 60% (of 176 it was 106)
            assertEquals(45, coal.cost)
        } finally {
            core.ServerConstants.DATA_PATH = old; dir.deleteRecursively()
            for ((d, v) in values) d.value = v
            coalDef.value = coalValue; core.cache.def.impl.ItemDefinition.forId(coalDef.noteId).value = coalValue
        }
    }

    @Test fun everyTradeableItemGetsAGuideAtItsValue() {
        val ore = Items.IRON_ORE_440
        PriceIndex.banItem(ore) // a world whose table lacks the row
        assertEquals(false, PriceIndex.canTrade(ore))
        platform.market.Values.ensureGuides()
        assertEquals(true, PriceIndex.canTrade(ore))
        assertEquals(core.cache.def.impl.ItemDefinition.forId(ore).value, PriceIndex.getValue(ore))
    }

    @Test fun aSaleTakesTheBotsBetterBidBeforeALowball() {
        PriceIndex.allowItem(Items.IRON_ORE_440)
        val lowball = offer(Items.IRON_ORE_440, 5, 1, false)
        val sale = offer(Items.IRON_ORE_440, 5, 1, true)
        val bid = BotMarket.marketPrice(Items.IRON_ORE_440, true)
        BotMarket.fill(sale, listOf(lowball))
        assertEquals(5 * bid, sale.totalCoinExchange, "not sold to the bots first")
        assertEquals(0, lowball.completedAmount)
    }

    /** Rule Q1: a player's sale at the bots' ask fills a bid before the bots do. */
    @Test fun aBidTakesAPlayersSaleBeforeTheBotsSupply() {
        PriceIndex.allowItem(Items.IRON_ORE_440)
        val ask = BotMarket.marketPrice(Items.IRON_ORE_440, false)
        val sale = offer(Items.IRON_ORE_440, 5, ask, true, uid = 4343)
        val bid = offer(Items.IRON_ORE_440, 8, ask, false)
        BotMarket.fill(bid, listOf(sale))
        assertEquals(5, sale.completedAmount, "the player's ore wasn't bought first")
        assertEquals(8, bid.completedAmount, "the bots made up the rest")
    }

    /** The GE worker's part: what the bots bought goes from the queue into their stock. */
    private fun stockTheQueue() { while (true) (GrandExchange.pendingOffers.pollFirst() ?: break).let { if (it.isBot) it.writeNew() } }
    private fun unstock(vararg items: Int) = GEDB.run { c -> items.forEach { c.createStatement().executeUpdate("DELETE FROM bot_offers WHERE item_id = $it") } }

    /** People first: what the bots buy from a person is sold on at the guide, earned gear over the limit and a set too; nothing a person sold leaves the market. */
    @Test fun whatTheBotsBuyFromAPersonIsSoldOn() {
        GrandExchange.pendingOffers.clear()
        val bow = Items.DARK_BOW_11235
        guide(bow, 1_200_000)
        val bid = offer(bow, 1, 1_200_000, false, uid = 4401)
        BotMarket.sellTo(bid)
        assertEquals(0, bid.completedAmount, "the bots sold a dark bow of their own")
        assertEquals(1, BotMarket.buyFrom(offer(bow, 1, 1, true, uid = 4402)))
        stockTheQueue()
        assertEquals(1, GrandExchange.getBotstockForId(bow), "the bow a person sold was destroyed")
        val resale = BotMarket.marketPrice(bow, false)
        assertEquals(true, resale in 1_200_001 until 3_600_000, "the bow sold on at $resale, not between the guide and the premium")
        BotMarket.sellTo(bid) // the minute's pass: a bid at the guide is under the book's ask
        assertEquals(0, bid.completedAmount)
        val dearer = offer(bow, 1, resale, false, uid = 4401)
        BotMarket.sellTo(dearer)
        assertEquals(1, dearer.completedAmount); assertEquals(resale.toLong(), dearer.totalCoinExchange.toLong())
        val second = offer(bow, 1, resale, false, uid = 4403)
        BotMarket.sellTo(second)
        assertEquals(0, second.completedAmount, "one bow sold twice")
        // a set goes into the stock as its parts
        val rune = 11838
        val parts = core.game.ge.GEItemSet.forId(rune).components
        guide(rune, 20)
        for (part in parts) guide(part, core.cache.def.impl.ItemDefinition.forId(part).value)
        unstock(*parts)
        assertEquals(1, BotMarket.buyFrom(offer(rune, 1, 1, true, uid = 4404)))
        stockTheQueue()
        for (part in parts) assertEquals(1, GrandExchange.getBotstockForId(part), "part $part of a set a person sold")
        unstock(*parts)
    }

    /** At one price a person's bid is met before a resident's, whichever came first. */
    @Test fun aPersonsBidIsMetBeforeAResidentsAtOnePrice() {
        PriceIndex.allowItem(Items.WILLOW_LOGS_1519)
        val price = BotMarket.marketPrice(Items.WILLOW_LOGS_1519, true) + 1
        val resident = offer(Items.WILLOW_LOGS_1519, 5, price, false, uid = platform.bots.minigames.PopulationController.BOT_UID_BASE + 7)
        val person = offer(Items.WILLOW_LOGS_1519, 5, price, false, uid = 4405)
        BotMarket.fill(offer(Items.WILLOW_LOGS_1519, 5, price, true, uid = 4406), listOf(resident, person))
        assertEquals(5, person.completedAmount, "the resident's bid took the logs")
        assertEquals(0, resident.completedAmount)
    }

    /** A bid meets the book best price first: a person's sale at the bots' ask, the bots' book at it, not a dearer sale; and a stock over the offer limit keeps what is left. */
    @Test fun aBidTakesTheCheapestFirstAndAPersonAtOnePrice() {
        val item = Items.OAK_LOGS_1521
        guide(item, 100)
        unstock(item)
        // more than the book's target, so opening the book adds none
        GEDB.run { it.createStatement().executeUpdate("INSERT INTO bot_offers(item_id, amount) VALUES ($item, 100000)") }
        val ask = BotMarket.marketPrice(item, false)
        val dear = offer(item, 5, ask + 5, true, uid = 4407)
        val atAsk = offer(item, 5, ask, true, uid = 4408)
        val bid = offer(item, 20, ask + 5, false, uid = 4409)
        BotMarket.fill(bid, listOf(dear, atAsk))
        assertEquals(5, atAsk.completedAmount, "the bots' book went before a person's sale at the same price")
        assertEquals(100000 - 15, GrandExchange.getBotstockForId(item), "the stock left after a sale")
        assertEquals(0, dear.completedAmount)
        assertEquals(20 * ask, bid.totalCoinExchange)
        unstock(item)
    }

    /** Stock from before everything the bots hold was for sale: what never sold (a bot's own dragon dagger) is dropped, once. */
    @Test fun stockThatWasNeverForSaleIsDroppedOnce() {
        guide(Items.DRAGON_DAGGER_1215, 30_000); PriceIndex.allowItem(Items.YEW_LOGS_1515)
        fun put(item: Int) = GEDB.run { it.createStatement().executeUpdate("INSERT INTO bot_offers(item_id, amount) VALUES ($item, 3)") }
        GEDB.run { it.createStatement().execute("PRAGMA user_version = 0") }
        unstock(Items.DRAGON_DAGGER_1215, Items.YEW_LOGS_1515)
        put(Items.DRAGON_DAGGER_1215); put(Items.YEW_LOGS_1515)
        BotMarket.dropUnsoldStock()
        assertEquals(0, GrandExchange.getBotstockForId(Items.DRAGON_DAGGER_1215)); assertEquals(3, GrandExchange.getBotstockForId(Items.YEW_LOGS_1515))
        put(Items.DRAGON_DAGGER_1215)
        BotMarket.dropUnsoldStock()
        assertEquals(3, GrandExchange.getBotstockForId(Items.DRAGON_DAGGER_1215), "dropped again")
        unstock(Items.DRAGON_DAGGER_1215, Items.YEW_LOGS_1515)
    }

    @Test fun alchemyAndShopsPayAtMostTheCap() {
        val def = core.cache.def.impl.ItemDefinition.forId(Items.ARMADYL_GODSWORD_11694) // the cache's 1,250,000: 750,000 and 500,000
        val value = def.value
        try {
            def.value = 66_400_000
            assertEquals(BotMarket.PAYOUT_CAP, def.getAlchemyValue(true))
            assertEquals(BotMarket.PAYOUT_CAP, def.getAlchemyValue(false))
            def.value = 1_000
            assertEquals(BotMarket.PAYOUT_CAP, def.getAlchemyValue(true)) // the value here is never the base: 60% of the cache's 1,250,000, capped
            val whip = core.cache.def.impl.ItemDefinition.forId(Items.ABYSSAL_WHIP_4151)
            val was = whip.value
            try { whip.value = 1_480_000; assertEquals(72_001, whip.getAlchemyValue(true)) } finally { whip.value = was } // not 888,000
        } finally { def.value = value }
    }

    @Test fun theGeAlwaysSellsAt125PercentOfTheGuide() {
        // an item no shop stocks, with no bot stock: a bid at the guide waits, a bid at 1.25x fills at once, any amount
        PriceIndex.allowItem(Items.MAPLE_LOGS_1517)
        val guide = PriceIndex.getValue(Items.MAPLE_LOGS_1517)
        assertEquals(true, BotMarket.alwaysSells(Items.MAPLE_LOGS_1517))
        assertEquals((guide * 1.25).toInt(), BotMarket.ask(Items.MAPLE_LOGS_1517))
        assertEquals(true, BotMarket.marketPrice(Items.MAPLE_LOGS_1517, false) in guide + 1 until BotMarket.ask(Items.MAPLE_LOGS_1517), "the book sells between the guide and the backstop")
        assertEquals(true, BotMarket.marketPrice(Items.MAPLE_LOGS_1517, true) in BotMarket.bid(Items.MAPLE_LOGS_1517) + 1 until guide, "the book buys between the backstop and the guide")
        val atGuide = offer(Items.MAPLE_LOGS_1517, 3, guide, false)
        BotMarket.sellTo(atGuide)
        assertEquals(0, atGuide.completedAmount)
        val atAsk = offer(Items.MAPLE_LOGS_1517, 500, BotMarket.ask(Items.MAPLE_LOGS_1517), false)
        BotMarket.sellTo(atAsk)
        assertEquals(500, atAsk.completedAmount)
        // a rare over the cap isn't conjured
        PriceIndex.allowItem(Items.RED_PARTYHAT_1038)
        GEDB.run { it.createStatement().executeUpdate("UPDATE price_index SET value = 123100000 WHERE item_id = ${Items.RED_PARTYHAT_1038}") }
        assertEquals(false, BotMarket.alwaysSells(Items.RED_PARTYHAT_1038))
    }

    @Test fun aGuideFarUnderItsValueComesBackAndItsBookOpensThere() {
        // a war tortoise pouch's guide and its market maker's mid at a fifth of its value: the bots paid a fifth of it
        val pouch = Items.WAR_TORTOISE_POUCH_12031
        val value = core.cache.def.impl.ItemDefinition.forId(pouch).value
        PriceIndex.allowItem(pouch)
        GEDB.run {
            it.createStatement().executeUpdate("UPDATE price_index SET value = ${value / 5}, unique_trades = 1000 WHERE item_id = $pouch")
            it.createStatement().executeUpdate("INSERT OR REPLACE INTO bot_books VALUES ($pouch, $value, 10, ${value / 5}, ${value / 5}, 0, 0, 1, 1, 0)")
        }
        BotMarket.correctOutliers()
        assertEquals(value, PriceIndex.getValue(pouch))
        var books = -1
        GEDB.run { it.createStatement().executeQuery("SELECT COUNT(*) FROM bot_books WHERE item_id = $pouch").use { r -> r.next(); books = r.getInt(1) } }
        assertEquals(0, books, "the book opens again at the guide")
    }
}
