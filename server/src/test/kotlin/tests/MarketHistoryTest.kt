package tests

import TestUtils
import core.game.ge.GEDB
import core.game.ge.GrandExchange
import core.game.ge.GrandExchangeOffer
import core.game.ge.OfferState
import core.game.ge.PriceIndex
import platform.market.History
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rs09.consts.Items
import java.io.File

/** Every exchange trade is kept as it happens, and a game day of prices is rolled up and read back. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class MarketHistoryTest {
    companion object {
        private const val DB = "market_history_test.db"
        init { TestUtils.preTestSetup(); File(DB).delete(); GEDB.init(DB) }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete() }
    }

    private fun offer(item: Int, amount: Int, price: Int, sell: Boolean, uid: Int) = GrandExchangeOffer().also {
        it.offerState = OfferState.REGISTERED; it.itemID = item; it.offeredValue = price; it.amount = amount
        it.timeStamp = platform.clock.GameClock.millis(); it.index = 0; it.isBot = false; it.playerUID = uid; it.sell = sell
        it.writeNew()
    }

    @Test fun aDayOfTradesIsRolledUpAndReadBack() {
        // Given two items on the exchange, and a game day with three trades of yew logs and none of magic logs
        PriceIndex.allowItem(Items.YEW_LOGS_1515)
        PriceIndex.allowItem(Items.MAGIC_LOGS_1513)
        val day = 20_000L
        History.trade(Items.YEW_LOGS_1515, 100, 300, sellerBot = false, buyerBot = true, now = day * History.DAY + 1_000)
        History.trade(Items.YEW_LOGS_1515, 50, 320, sellerBot = true, buyerBot = false, now = day * History.DAY + 50_000_000)
        History.trade(Items.YEW_LOGS_1515, 10, 310, sellerBot = false, buyerBot = false, now = day * History.DAY + 86_000_000)
        History.trade(Items.YEW_LOGS_1515, 999, 1, sellerBot = false, buyerBot = false, now = (day + 1) * History.DAY) // the next day's
        // When the next game day's tick rolls it up
        History.tick(now = (day + 1) * History.DAY + 5)
        // Then the day reads back: the trades, the units, the lowest and highest price, each item's guide
        val read = History.day(day)
        val yew = read.getValue(Items.YEW_LOGS_1515)
        assertEquals(3, yew["trades"]); assertEquals(160, yew["volume"]); assertEquals(300, yew["low"]); assertEquals(320, yew["high"])
        assertEquals(PriceIndex.getValue(Items.YEW_LOGS_1515), yew["guide"])
        val magic = read.getValue(Items.MAGIC_LOGS_1513)
        assertEquals(0, magic["trades"]); assertNull(magic["low"]); assertEquals(PriceIndex.getValue(Items.MAGIC_LOGS_1513), magic["guide"])
        // and rolling the same day again changes nothing
        History.roll(day)
        assertEquals(read, History.day(day))
    }

    @Test fun aTradeBetweenTwoPeopleIsKeptAsItIsFilled() {
        PriceIndex.allowItem(Items.COAL_453)
        val before = count()
        GrandExchange.exchange(offer(Items.COAL_453, 5, 200, true, 1), offer(Items.COAL_453, 5, 250, false, 2))
        assertEquals(before + 1, count())
    }

    private fun count(): Int {
        var n = 0
        GEDB.run { conn -> conn.createStatement().executeQuery("SELECT COUNT(*) FROM trades").use { r -> if (r.next()) n = r.getInt(1) } }
        return n
    }
}
