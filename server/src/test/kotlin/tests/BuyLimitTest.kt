package tests

import TestUtils
import core.game.ge.GEDB
import core.game.ge.GrandExchange
import core.game.ge.GrandExchangeOffer
import core.game.ge.OfferState
import platform.clock.GameClock
import platform.market.BuyLimit
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rs09.consts.Items
import java.io.File

/** An account buys at most an item's buy limit (item_configs.json's ge_buy_limit) in four hours from its first buy; the bots have no limit. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class BuyLimitTest {
    companion object {
        private const val DB = "buy_limit_test.db"
        init { TestUtils.preTestSetup(); File(DB).delete(); GEDB.init(DB) }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete() }
        private const val AGS = Items.ARMADYL_GODSWORD_11694 // a buy limit of 10
    }

    private fun offer(amount: Int, sell: Boolean, uid: Int, item: Int = AGS) = GrandExchangeOffer().also {
        it.offerState = OfferState.REGISTERED; it.itemID = item; it.offeredValue = 1000; it.amount = amount
        it.timeStamp = GameClock.millis(); it.index = 0; it.isBot = false; it.playerUID = uid; it.sell = sell
        it.writeNew()
    }

    @Test fun aSecondOfferPastTheLimitFillsOnlyTheRemainderUntilTheWindowResets() {
        assertEquals(10, BuyLimit.limit(AGS))
        val seller = offer(100, true, uid = 7001)
        val first = offer(6, false, uid = 7002)
        GrandExchange.exchange(first, seller)
        assertEquals(6, first.completedAmount)
        val second = offer(10, false, uid = 7002)
        GrandExchange.exchange(second, seller)
        assertEquals(4, second.completedAmount, "bought past the limit")
        assertEquals(OfferState.REGISTERED, second.offerState, "the rest waits")
        assertEquals(0, BuyLimit.left(7002, AGS))
        assertEquals(10, BuyLimit.left(7003, AGS), "another account has its own limit")

        GameClock.reset(GameClock.millis() + BuyLimit.WINDOW - 1)
        GrandExchange.exchange(second, seller)
        assertEquals(4, second.completedAmount, "the window reset early")
        GameClock.reset(GameClock.millis() + 1)
        assertEquals(10, BuyLimit.left(7002, AGS))
        GrandExchange.exchange(second, seller)
        assertEquals(10, second.completedAmount, "the window never reset")
        assertEquals(OfferState.COMPLETED, second.offerState)
    }

    @Test fun theBotsAndResidentsBuyPastTheLimit() {
        val seller = offer(100, true, uid = 7101)
        val resident = offer(30, false, uid = platform.bots.minigames.PopulationController.BOT_UID_BASE + 7)
        GrandExchange.exchange(resident, seller)
        assertEquals(30, resident.completedAmount)
        val bot = offer(30, false, uid = 7102).also { it.isBot = true }
        GrandExchange.exchange(bot, seller)
        assertEquals(30, bot.completedAmount)
    }
}
