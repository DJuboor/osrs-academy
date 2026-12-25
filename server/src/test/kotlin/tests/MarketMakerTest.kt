package tests

import TestUtils
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.ge.GrandExchangeOffer
import core.game.ge.OfferState
import core.game.ge.PriceIndex
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import platform.clock.GameClock
import platform.market.BotMarket
import platform.market.BuyLimit
import platform.market.Classes
import platform.market.CoinFlow
import platform.market.MarketMaker
import java.io.File
import java.util.Random

/**
 * The GE bots as market makers (platform.market.MarketMaker, BotMarket's books): a liquid item's spread is tight and a
 * thin one's wide; the stock and the purse stay in their bounds whatever people sell them or buy, and the quotes move
 * against the flow; a shock moves the price; and a flipper finds no riskless spread. Over half a simulated day on fifty liquid
 * items, buying from the bots and selling back to them loses while prices stand still, earns at most [CEILING] of what it
 * turned over when they move, and pays the bots more coins than they pay it (CoinFlow's ge_bots: round trips through the
 * bots never grow the money supply); offers between their bid and ask meet nothing from them.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class MarketMakerTest {
    companion object {
        private const val DB = "market_maker_test.db"
        /** The most a flipper may earn of what it turned over in a simulated day of moving prices. */
        const val CEILING = 0.005
        private const val HOUR = 3_600_000L
        init { TestUtils.preTestSetup(); File(DB).delete(); GEDB.init(DB) }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete() }
    }

    private val free = MarketMaker.Caps(Int.MAX_VALUE, 1, Int.MAX_VALUE)
    private fun book(rate: Double, mid: Double = 1_000.0) = MarketMaker.open(1, mid, rate, mid, 0)

    @Test fun aLiquidItemsSpreadIsTightAndAThinOnesWide() {
        val spreads = listOf(1.0, 30.0, 300.0, 3_000.0).map { r -> MarketMaker.quote(book(r), free).let { (it.ask - it.bid) / 1_000.0 } }
        assertEquals(spreads.sortedDescending(), spreads, "spreads by flow: $spreads")
        assertTrue(spreads.first() > 0.2 && spreads.last() < 0.05, "a thin item's spread over 20%, a liquid one's under 5%: $spreads")
    }

    private fun inBounds(b: MarketMaker.Book) {
        assertTrue(b.stock in 0..b.capacity, "stock ${b.stock} of ${b.capacity}")
        assertTrue(b.cash in 0..(MarketMaker.CASH_CAP * b.endowment).toLong(), "purse ${b.cash} of ${b.endowment}")
    }

    @Test fun stockAndPurseStayInBoundsAndTheQuotesMoveAgainstTheFlow() {
        val b = book(200.0)
        val start = MarketMaker.quote(b, free)
        // people sell to them hour after hour, as much as they take: the bid falls, the stock stops at its cap
        for (h in 1..48) {
            repeat(10) {
                val q = MarketMaker.quote(b, free)
                if (q.bid >= 1) minOf(b.lot.toLong(), b.cash / q.bid, (b.capacity - b.stock).toLong()).toInt().takeIf { it > 0 }?.let { MarketMaker.bought(b, it, q.bid) }
                inBounds(b)
            }
            MarketMaker.hour(b, Random(h.toLong())); inBounds(b)
        }
        val glut = MarketMaker.quote(b, free); val glutMid = b.mid
        assertTrue(glutMid < 950 && glut.ask < start.ask, "selling to them didn't lower their quotes: $start -> $glut, mid ${glutMid.toInt()}")
        // then people buy everything they have, hour after hour: the ask rises past where it began, the stock stops at 0
        for (h in 49..96) {
            repeat(10) {
                val q = MarketMaker.quote(b, free)
                if (q.ask >= 1) MarketMaker.sold(b, minOf(b.lot, b.stock), q.ask)
                inBounds(b)
            }
            MarketMaker.hour(b, Random(h.toLong())); inBounds(b)
        }
        val dearth = MarketMaker.quote(b, free)
        assertTrue(b.mid > glutMid && (dearth.ask == 0 || dearth.ask > start.ask), "buying them out didn't raise their ask: $start -> $dearth, mid ${b.mid.toInt()}")
    }

    @Test fun aShockMovesThePriceAndItSettlesBack() {
        val b = book(300.0)
        for (h in 1..24) MarketMaker.hour(b, Random(h.toLong()))
        val before = b.mid
        b.demand = 2.5; b.shockUntil = b.hour + 48 // an update makes it wanted for two days
        var high = before
        for (h in 25..72) { MarketMaker.hour(b, Random(h.toLong())); high = maxOf(high, MarketMaker.quote(b, free).ask.toDouble()) }
        assertTrue(high > before * 1.1, "a doubled demand moved the ask from ${before.toInt()} to at most ${high.toInt()}")
        for (h in 73..24 * 30) MarketMaker.hour(b, Random(h.toLong()))
        assertTrue(b.mid in b.value * 0.8..b.value * 1.25, "a month on the mid is ${b.mid.toInt()}, the item's value ${b.value.toInt()}")
    }

    @Test fun theMidDriftsWhereTheWorldsFlowsClear() {
        // the world making four times what it uses, or using four times what it makes: the flows clear at the
        // fundamental times balance^(1/4), about 0.71 and 1.41 of it
        fun settled(balance: Double) = MarketMaker.open(1, 1_000.0, 300.0, 1_000.0, 0, balance).also { b ->
            for (h in 1..24 * 90) MarketMaker.hour(b, Random(h.toLong()))
        }.let { it.mid / it.fundamental }
        val (glut, even, dearth) = listOf(0.25, 1.0, 4.0).map { settled(it) }
        assertTrue(glut in 0.6..0.85 && even in 0.9..1.1 && dearth in 1.2..1.6, "mid over fundamental: made more ${"%.2f".format(glut)}, even ${"%.2f".format(even)}, used more ${"%.2f".format(dearth)}")
    }

    private fun offer(item: Int, amount: Int, price: Int, sell: Boolean, uid: Int) = GrandExchangeOffer().also {
        it.offerState = OfferState.REGISTERED; it.itemID = item; it.offeredValue = price; it.amount = amount
        it.timeStamp = GameClock.millis(); it.index = 0; it.isBot = false; it.playerUID = uid; it.sell = sell
        it.writeNew()
    }

    /** Fifty liquid commodities the bots make a market in: large buy limits, worth 100 coins or more, no shop's or set's. */
    private val liquid: List<Int> by lazy {
        PriceIndex.allValues().filter { (id, g) ->
            g in 100..50_000 && BuyLimit.limit(id) >= 5_000 && Classes.kind(id) == Classes.Kind.COMMODITY && !Classes.isShopItem(id) &&
                core.game.ge.GEItemSet.forId(id) == null && BotMarket.makesMarket(id)
        }.keys.sorted().take(50)
    }

    /** [block] on one open connection without waiting for the disk: a simulated day is tens of thousands of small writes. */
    private fun <T> fast(block: () -> T): T {
        var out: T? = null
        GEDB.run { conn -> conn.createStatement().execute("PRAGMA synchronous = OFF"); out = block() }
        @Suppress("UNCHECKED_CAST") return out as T
    }

    /** What a flipper on [liquid] ends the day with over what it began with, and what it turned over: each hour it sells what it holds at the bots' bid and buys a lot at their ask. */
    private fun flip(uid: Int, moving: Boolean, hours: Int): Pair<Long, Long> = fast { day(uid, moving, hours) }

    private fun day(uid: Int, moving: Boolean, hours: Int): Pair<Long, Long> {
        val base = (GameClock.millis() / HOUR + 1_000) * HOUR
        var paid = 0L; var got = 0L
        val held = HashMap<Int, Int>()
        for (h in 0 until hours) {
            GameClock.reset(if (moving) base + h * HOUR else base)
            if (moving) BotMarket.hourly(GameClock.millis())
            for (id in liquid) {
                held[id]?.takeIf { it > 0 }?.let { n ->
                    val sale = offer(id, n, BotMarket.marketPrice(id, true), true, uid)
                    BotMarket.buyFrom(sale)
                    got += sale.withdraw.filterNotNull().filter { it.id == 995 }.sumOf { it.amount.toLong() }
                    held[id] = n - sale.completedAmount
                }
                val ask = BotMarket.marketPrice(id, false)
                val q = minOf(BotMarket.capPerHour(id), BuyLimit.limit(id) / 8).coerceAtLeast(1)
                val buy = offer(id, q, ask, false, uid)
                BotMarket.sellTo(buy)
                paid += buy.totalCoinExchange
                held[id] = (held[id] ?: 0) + buy.completedAmount
            }
        }
        // what is still held, at what the bots pay for it now
        val worth = held.entries.sumOf { (id, n) -> n.toLong() * BotMarket.marketPrice(id, true) }
        return (got + worth - paid) to (got + paid)
    }

    @Test fun aFlipperFindsNoRisklessSpread() {
        assertEquals(50, liquid.size, "fifty liquid items")
        val realNow = CoinFlow.now
        try {
            CoinFlow.now = { 5 * HOUR }
            CoinFlow.reset()
            val (still, stillTurnover) = flip(9101, moving = false, hours = 1) // one round trip shows the spread's cost
            assertTrue(stillTurnover > 0 && still < 0, "with prices standing still a flipper made $still on $stillTurnover")
            val (moved, turnover) = flip(9102, moving = true, hours = 12)
            println("flipper: still prices $still on $stillTurnover; moving prices $moved on $turnover (${"%.4f".format(moved.toDouble() / turnover)})")
            assertTrue(moved <= CEILING * turnover, "with prices moving a flipper made $moved on $turnover, over ${CEILING * 100}%")
            @Suppress("UNCHECKED_CAST") val hour = (CoinFlow.view()["coins"] as Map<String, Any>)["hour"] as Map<String, Map<String, Long>>
            val into = hour["inBy"]!!["ge_bots"] ?: 0L; val outOf = hour["outBy"]!!["ge_bots"] ?: 0L
            assertTrue(outOf > into, "the bots paid the flippers $into and took $outOf: round trips grew the money supply")
        } finally { CoinFlow.now = realNow; CoinFlow.reset() }
        // a bid between their bid and their ask, and a sale between them, meet nothing from the bots
        for (id in liquid.take(10)) {
            val bid = BotMarket.marketPrice(id, true); val ask = BotMarket.marketPrice(id, false)
            if (ask - bid < 3) continue
            val inside = offer(id, 10, bid + 1, false, 9103); BotMarket.sellTo(inside)
            val above = offer(id, 10, ask - 1, true, 9103); BotMarket.buyFrom(above)
            assertEquals(0, inside.completedAmount + above.completedAmount, "${ItemDefinition.forId(id).name}: an offer inside $bid..$ask filled")
        }
    }

    @Test fun theGuideFollowsTheMidABoundedStepADay() {
        val id = liquid.first()
        val day = (GameClock.millis() / 86_400_000L + 10) * 86_400_000L
        fast { BotMarket.hourly(day - HOUR) } // the book opens
        val g = PriceIndex.getValue(id)
        GEDB.run { it.createStatement().executeUpdate("UPDATE bot_books SET mid = ${g * 1.2} WHERE item_id = $id") }
        fast { BotMarket.hourly(day + HOUR) } // the next game day
        val moved = PriceIndex.getValue(id)
        assertTrue(moved > g && moved <= g + maxOf(1, (g * platform.market.GuideGuard.DAY_STEP).toInt()), "the guide went $g -> $moved toward a mid 20% over it")
    }

    /** The books' hour over every item leaves the database free between its parts: the game thread reads it meanwhile. A game day's first hour moves the guides too. */
    @Test fun theBooksHourDoesNotHoldTheDatabase() {
        val day = (GameClock.millis() / 86_400_000L + 40) * 86_400_000L
        BotMarket.hourly(day - HOUR) // opens the books
        val pass = kotlin.concurrent.thread(start = false) { BotMarket.hourly(day) }
        var worst = 0L; val start = System.nanoTime(); pass.start()
        while (pass.isAlive) { val t = System.nanoTime(); GEDB.run { }; worst = maxOf(worst, System.nanoTime() - t); Thread.sleep(1) }
        val took = System.nanoTime() - start
        assertTrue(worst < took / 5, "a caller waited ${worst / 1_000_000} ms of the ${took / 1_000_000}")
    }
}
