import content.interfaces.StockMarket
import core.game.ge.OfferState
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.fail
import core.game.ge.GEDB
import core.game.ge.GrandExchange
import core.game.ge.GrandExchangeOffer
import core.game.ge.GrandExchangeRecords
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import platform.market.OsrsExchange
import core.game.ge.PriceIndex
import core.game.node.item.Item
import org.rs09.consts.Items
import java.io.File

@TestInstance(TestInstance.Lifecycle.PER_CLASS) class ExchangeTests {
    companion object {
        private const val TEST_DB_PATH = "ge_test.db"
        init {
            TestUtils.preTestSetup()
            GEDB.init(TEST_DB_PATH)
        }

        fun generateOffer(itemId: Int, amount: Int, price: Int, sale: Boolean, username: String = "test ${System.nanoTime()}", offerState: OfferState = OfferState.REGISTERED) : GrandExchangeOffer {
            val offer = GrandExchangeOffer()
            val uid = username.hashCode()  // normally this would be the account's uid but in the test we don't have an account
            offer.offerState = offerState
            offer.itemID = itemId
            offer.offeredValue = price
            offer.amount = amount
            offer.timeStamp = platform.clock.GameClock.millis()
            offer.index = 0
            offer.isBot = false
            offer.playerUID = uid
            offer.sell = sale
            offer.writeNew()
            return offer
        }

        fun generateUnsentOffer (itemId: Int, amount: Int, price: Int, sale: Boolean, username: String, offerState: OfferState = OfferState.PENDING) : GrandExchangeOffer {
            val offer = GrandExchangeOffer()
            val uid = username.hashCode()  // normally this would be the account's uid but in the test we don't have an account
            offer.offerState = offerState
            offer.itemID = itemId
            offer.offeredValue = price
            offer.amount = amount
            offer.timeStamp = platform.clock.GameClock.millis()
            offer.index = 0
            offer.isBot = false
            offer.playerUID = uid
            offer.sell = sale
            offer.uid = 0L
            return offer
        }

        @AfterAll @JvmStatic fun cleanup() {
            File(TEST_DB_PATH).delete()
        }
    }

    @Test fun testPlaceOffer() {
        val offer = generateOffer(4151, 1, 100000, true)
        val uid = offer.playerUID

        GEDB.run { conn ->
            val stmt = conn.createStatement()
            val result = stmt.executeQuery("select * from player_offers where player_uid = $uid")
            val thisOffer = if(result.next()) GrandExchangeOffer.fromQuery(result) else fail("Offer did not exist!")
            Assertions.assertEquals(offer.itemID, thisOffer.itemID)
        }
    }

    @Test fun testBuyFirstSellAfterFavorsSell() {
        val buyOffer = generateOffer(4151, 1, 100000, false)
        val sellOffer = generateOffer(4151, 1, 85000, true)
        GrandExchange.exchange(buyOffer, sellOffer)
        Assertions.assertEquals(null, buyOffer.withdraw[1], "Buyer got coins back on sell bias") //should get no coins back
    }

    @Test fun testSellFirstBuyAfterFavorsBuy() {
        val sellOffer = generateOffer(4151, 1, 85000, true)
        val buyOffer = generateOffer(4151, 1, 100000, false)
        GrandExchange.exchange(sellOffer,buyOffer)
        Assertions.assertNotEquals(null, buyOffer.withdraw[1], "Buyer did not get coins back on buy bias") //should get coins back
    }

    @Test fun buyerCannotBuyHigherSellOffer() {
        val sellOffer = generateOffer(4151, 1, 125000, true)
        val buyOffer = generateOffer(4151, 1, 100000, false)
        GrandExchange.exchange(sellOffer,buyOffer)
        Assertions.assertEquals(null, buyOffer.withdraw[0]) //Buyer should not get any items, sell offer is higher
    }

    @Test fun manyCompletedOffersAboveDefaultPriceShouldInfluencePriceUpwards() {
        val defaultPrice = GrandExchange.getRecommendedPrice(4151)
        val modifiedPrice = defaultPrice * 1.15
        // academy: accounts with an hour of play, at a price inside the band; of these hundred trades between one pair the
        // first counts, and the guide ends within the day's step (platform.market.GuideGuard)
        platform.market.GuideGuard.season("test1".hashCode()); platform.market.GuideGuard.season("test2".hashCode())

        for(i in 0 until 100) {
            val sellOffer = generateOffer(4151, 1, modifiedPrice.toInt(), true, "test1")
            val buyOffer = generateOffer(4151, 1, modifiedPrice.toInt(), false, "test2")
            GrandExchange.exchange(sellOffer,buyOffer)
        }

        val newPrice = GrandExchange.getRecommendedPrice(4151)

        Assertions.assertEquals(true, newPrice > defaultPrice, "Price was not influenced in the expected way! New Price: $newPrice, default: $defaultPrice")
        Assertions.assertEquals(true, newPrice <= defaultPrice * 1.05 + 1, "the guide moved past a day's step: $newPrice from $defaultPrice")
    }

    @Test fun playerTradingWithThemselvesShouldNotBeAbleToInfluencePrices() {
        val defaultPrice = GrandExchange.getRecommendedPrice(4151)
        val modifiedPrice = defaultPrice * 1.15

        for(i in 0 until 100) {
            val sellOffer = generateOffer(4151, 1, modifiedPrice.toInt(), true, "test")
            val buyOffer = generateOffer(4151, 1, modifiedPrice.toInt(), false, "test")
            GrandExchange.exchange(sellOffer,buyOffer)
        }

        Assertions.assertEquals(defaultPrice, GrandExchange.getRecommendedPrice(4151))
    }

    @Test fun concurrentlySubmittedOffersShouldNotThrowExceptions(){
        runBlocking {
            val a = GlobalScope.launch { for(i in 0 until 5) {
                PriceIndex.allowItem(i); GrandExchange.addBotOffer(i, 1)} }
            val b = GlobalScope.launch { for(i in 0 until 5) {
                PriceIndex.allowItem(i); GrandExchange.addBotOffer(i, 1)} }
            a.join()
            b.join()
            Assertions.assertEquals(false, a.isCancelled)
            Assertions.assertEquals(false, b.isCancelled)
        }
    }

    @Test fun anOfferForNoSlotOrATakenOneIsRefusedWithItsCoinsKept() {
        TestUtils.getMockPlayer("noslotExcTest").use { p ->
            val mkt = StockMarket()
            p.inventory.add(Item(995, 5000))
            p.setAttribute("ge-records", core.game.ge.GrandExchangeRecords()) // a login gives a player theirs; a mock has none to keep
            // 530's confirm with no slot open (-1): the coins went, and writing the offer ended the exchange's thread
            Assertions.assertEquals(StockMarket.OfferConfirmResult.OfferPlacementError, mkt.confirmOffer(p, generateUnsentOffer(4151, 1, 1500, false, p.name), -1))
            Assertions.assertEquals(StockMarket.OfferConfirmResult.OfferPlacementError, mkt.confirmOffer(p, generateUnsentOffer(4151, 1, 1500, false, p.name), 99))
            Assertions.assertEquals(5000, p.inventory.getAmount(995))
            // and a slot that holds an offer takes no second one over it
            Assertions.assertEquals(StockMarket.OfferConfirmResult.Success, mkt.confirmOffer(p, generateUnsentOffer(4151, 1, 1500, false, p.name), 0))
            core.game.ge.GrandExchangeRecords.getInstance(p).offerRecords[0] = core.game.ge.GrandExchangeRecords.OfferRecord(1L, 0)
            Assertions.assertEquals(StockMarket.OfferConfirmResult.OfferPlacementError, mkt.confirmOffer(p, generateUnsentOffer(4151, 1, 1500, false, p.name), 0))
            Assertions.assertEquals(3500, p.inventory.getAmount(995))
        }
    }

    /** A buy offer the exchange will not take is answered as an error with its coins back, never Success with the offer
     *  missing; and the coins come out before the offer stands, never after it. */
    @Test fun aBuyOfferTheExchangeRefusesKeepsItsCoinsAndSaysSo() {
        TestUtils.getMockPlayer("refusedBuyExcTest").use { p ->
            val mkt = StockMarket()
            p.inventory.add(Item(995, 5000))
            p.setAttribute("ge-records", core.game.ge.GrandExchangeRecords())
            val refused = generateUnsentOffer(4151, 1, 1500, false, p.name, OfferState.REGISTERED) // dispatch takes PENDING only
            Assertions.assertEquals(StockMarket.OfferConfirmResult.OfferPlacementError, mkt.confirmOffer(p, refused, 0))
            Assertions.assertEquals(5000, p.inventory.getAmount(995))
            Assertions.assertEquals(StockMarket.OfferConfirmResult.Success, mkt.confirmOffer(p, generateUnsentOffer(4151, 2, 1500, false, p.name), 0))
            Assertions.assertEquals(2000, p.inventory.getAmount(995))
        }
    }

    @Test fun offerWithCombinedNotedAndUnnotedAmountShouldSuceed() {
        TestUtils.getMockPlayer("combinedNotendAndUnnotedExcTest").use { p ->
            val offer = generateUnsentOffer(4151, 1000, 1500, true, p.name, OfferState.PENDING)
            val mkt = StockMarket()
            p.inventory.add(Item(Items.ABYSSAL_WHIP_4151, 10))
            p.inventory.add(Item(Items.ABYSSAL_WHIP_4152, 990))
            Assertions.assertEquals(StockMarket.OfferConfirmResult.Success, mkt.confirmOffer(p, offer, 0))
            Assertions.assertEquals(0, p.inventory.getAmount(4151))
            Assertions.assertEquals(0, p.inventory.getAmount(4152))
        }
    }

    @Test fun offerWithOnlyNotedAmountShouldSucceed() {
        TestUtils.getMockPlayer("onlyNotedOfferSucceed").use { p ->
            val offer = generateUnsentOffer(4151, 1000, 1500, true, p.name, OfferState.PENDING)
            val mkt = StockMarket()
            p.inventory.add(Item(Items.ABYSSAL_WHIP_4152, 1000))
            Assertions.assertEquals(StockMarket.OfferConfirmResult.Success, mkt.confirmOffer(p, offer, 0))
            Assertions.assertEquals(0, p.inventory.getAmount(4151))
            Assertions.assertEquals(0, p.inventory.getAmount(4152))
        }
    }

    @Test fun offerWithMoreUnnotedItemsThanOfferAmountShouldSucceed() {
        TestUtils.getMockPlayer("onlyUnnotedOfferWithExtraItemsSucceed").use { p ->
            val offer = generateUnsentOffer(4151, 10, 1500, true, p.name, OfferState.PENDING)
            val mkt = StockMarket()
            p.inventory.add(Item(Items.ABYSSAL_WHIP_4151, 20))
            Assertions.assertEquals(StockMarket.OfferConfirmResult.Success, mkt.confirmOffer(p, offer, 0))
            Assertions.assertEquals(10, p.inventory.getAmount(4151))
            Assertions.assertEquals(0, p.inventory.getAmount(4152))
        }
    }

    @Test fun offerWithOnlyUnnotedAmountShouldSucceed() {
        TestUtils.getMockPlayer("onlyUnnotedOfferSucceed").use { p ->
            val offer = generateUnsentOffer(4151, 10, 1500, true, p.name, OfferState.PENDING)
            val mkt = StockMarket()
            p.inventory.add(Item(Items.ABYSSAL_WHIP_4151, 10))
            Assertions.assertEquals(StockMarket.OfferConfirmResult.Success, mkt.confirmOffer(p, offer, 0))
            Assertions.assertEquals(0, p.inventory.getAmount(4151))
            Assertions.assertEquals(0, p.inventory.getAmount(4152))
        }
    }

    @Test fun offerWithNotEnoughNotedItemsShouldFail() {
        TestUtils.getMockPlayer("combinedNotedAndUnnotedFailure").use { p ->
            val offer = generateUnsentOffer(4151, 1000, 1500, true, p.name, OfferState.PENDING)
            val mkt = StockMarket()
            p.inventory.add(Item(Items.ABYSSAL_WHIP_4151, 10))
            p.inventory.add(Item(Items.ABYSSAL_WHIP_4152, 15))
            Assertions.assertEquals(StockMarket.OfferConfirmResult.NotEnoughItemsOrCoins, mkt.confirmOffer(p, offer, 0))
            Assertions.assertEquals(10, p.inventory.getAmount(4151))
            Assertions.assertEquals(15, p.inventory.getAmount(4152))
        }
    }

    @Test fun offerWithNotEnoughUnnotedItemsShouldFail() {
        TestUtils.getMockPlayer("combinedNotedAndUnnotedFailure2").use { p ->
            val offer = generateUnsentOffer(4151, 1000, 1500, true, p.name, OfferState.PENDING)
            val mkt = StockMarket()
            p.inventory.add(Item(Items.ABYSSAL_WHIP_4151, 10))
            p.inventory.add(Item(Items.ABYSSAL_WHIP_4152, 900))
            Assertions.assertEquals(StockMarket.OfferConfirmResult.NotEnoughItemsOrCoins, mkt.confirmOffer(p, offer, 0))
            Assertions.assertEquals(10, p.inventory.getAmount(4151))
            Assertions.assertEquals(900, p.inventory.getAmount(4152))
        }
    }

    // the exchange's thread reads an offer, trades it and writes it back; the game thread's collect or abort between
    // the read and the write was undone by the write (a collected box paid again, an abort lost)

    @Test fun aCollectWhileTheExchangeTradesTheOfferPaysEachTradeOnce() {
        TestUtils.getMockPlayer("geRaceCollect").use { p ->
            bid(p, DAGGER, 2)
            GrandExchange.match(sell(DAGGER).uid) // the first dagger bought, in the collection box
            whileTrading(sell(DAGGER).uid) { click(p, OsrsExchange.COLLECT); click(p, OsrsExchange.COLLECT); PacketProcessor.processQueue() } // twice in one tick
            val paid = GrandExchangeRecords.getInstance(p).getOffer(0)!!.totalCoinExchange
            click(p, OsrsExchange.COLLECT); click(p, OsrsExchange.COLLECT + 1); PacketProcessor.processQueue() // whatever is left, and the change
            Assertions.assertEquals(2, p.inventory.getAmount(DAGGER), "two bought")
            Assertions.assertEquals(2 * BID - paid, p.inventory.getAmount(995), "the bid less what they cost")
            Assertions.assertNull(GrandExchangeRecords.getInstance(p).getOffer(0), "the offer collected and gone")
        }
    }

    @Test fun anAbortWhileTheExchangeTradesTheOfferRefundsWhatIsLeft() {
        TestUtils.getMockPlayer("geRaceAbort").use { p ->
            bid(p, SWORD, 2)
            whileTrading(sell(SWORD).uid) { click(p, OsrsExchange.ABORT); PacketProcessor.processQueue() }
            val offer = GrandExchangeRecords.getInstance(p).getOffer(0)!!
            Assertions.assertEquals(OfferState.ABORTED, offer.offerState)
            click(p, OsrsExchange.COLLECT); click(p, OsrsExchange.COLLECT + 1); PacketProcessor.processQueue()
            Assertions.assertEquals(1, p.inventory.getAmount(SWORD), "one bought")
            Assertions.assertEquals(2 * BID - offer.totalCoinExchange, p.inventory.getAmount(995), "the bid less what the one cost")
        }
    }

    // each test its own item, so neither sells into an offer the other left open
    private val DAGGER = Items.DRAGON_DAGGER_1215
    private val SWORD = Items.DRAGON_LONGSWORD_1305
    private val BID = 1_000_000 // over the bots' bid, so a sale meets this offer before the bots

    /** A prompt (an amount, a price) changes the offer being set up: one answered after the confirm changes nothing. */
    @Test fun anAnswerAfterTheConfirmLeavesThePlacedOfferAsItWas() {
        TestUtils.getMockPlayer("lateAnswerExcTest").use { p ->
            StockMarket().defineInterfaceListeners()
            PriceIndex.allowItem(Items.LOBSTER_379)
            p.setAttribute("ge-records", GrandExchangeRecords())
            p.inventory.add(Item(995, 1000))
            p.interfaceManager.openComponent(105)
            for ((prompt, confirm) in listOf(OsrsExchange.QTY_X to OsrsExchange.CONFIRM, OsrsExchange.PRICE_X to OsrsExchange.CONFIRM, 170 to 190, 185 to 190)) {
                OsrsExchange.setUp(StockMarket(), p, Items.LOBSTER_379, false, 1, 100)
                click(p, prompt)
                click(p, confirm)
                PacketProcessor.enqueue(Packet.InputPromptResponse(p, 500))
                PacketProcessor.processQueue()
                val placed = GrandExchange.pendingOffers.peekLast()
                Assertions.assertEquals(listOf(Items.LOBSTER_379, 1, 100), listOf(placed.itemID, placed.amount, placed.offeredValue), "prompt $prompt")
            }
            Assertions.assertEquals(600, p.inventory.getAmount(995))
        }
    }

    /** [p]'s buy offer for [amount] of [item] in slot 0, placed, and the exchange window open on it. */
    private fun bid(p: core.game.node.entity.player.Player, item: Int, amount: Int) {
        p.setAttribute("ge-records", GrandExchangeRecords(p))
        GrandExchangeOffer().apply {
            itemID = item; this.amount = amount; offeredValue = BID; sell = false; index = 0
            offerState = OfferState.REGISTERED; player = p; playerUID = p.details.uid; timeStamp = platform.clock.GameClock.millis()
        }.writeNew()
        StockMarket().defineInterfaceListeners()
        p.interfaceManager.openComponent(105)
        p.setAttribute("ge-index", 0)
    }

    private fun sell(item: Int) = generateOffer(item, 1, 1000, true)

    private fun click(p: core.game.node.entity.player.Player, button: Int) =
        PacketProcessor.enqueue(Packet.IfAction(p, OsrsExchange.OP2, 0, 105, button, -1))

    /** The exchange's thread matches [uid] while [game] runs on another thread between its read and its write. */
    private fun whileTrading(uid: Long, game: () -> Unit) {
        var t: Thread? = null
        GrandExchange.onMatched = { t = Thread(game).apply { start(); join(500) } } // fixed, it waits for the exchange
        try { GrandExchange.match(uid) } finally { GrandExchange.onMatched = null }
        t!!.join(10_000)
        Assertions.assertFalse(t!!.isAlive, "the game thread still waits")
    }
}
