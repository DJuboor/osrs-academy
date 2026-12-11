package tests

import MockPlayer
import TestUtils
import content.interfaces.GrandExchangeInterface
import content.interfaces.StockMarket
import core.api.getVarp
import core.api.itemDefinition
import core.api.setVarp
import core.game.ge.GEDB
import core.game.ge.GrandExchangeOffer
import core.game.ge.GrandExchangeRecords
import core.game.ge.OfferState
import core.game.node.entity.player.Player
import core.game.node.item.Item
import platform.market.OsrsExchange
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rs09.consts.Items
import java.io.File

/**
 * OSRS's Grand Exchange window (OsrsExchange): Collect to inventory and to bank, the inventory's sell slot, +/-5% and +/-X%;
 * the collection box's eight slots; Modify offer; the examine text; Repeat Offer; the trade history's Buy-offer.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class OsrsExchangeTest {
    companion object {
        private const val DB = "osrs_exchange_test.db"
        init { TestUtils.preTestSetup(); File(DB).delete(); GEDB.init(DB) }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete() }
    }

    private fun player(name: String): MockPlayer {
        val p = TestUtils.getMockPlayer(name)
        p.setAttribute("ge-records", GrandExchangeRecords(p))
        p.inventory.clear()
        p.bank.clear()
        return p
    }

    /** A finished buy in [slot]: [bought] lobsters and [change] coins waiting. */
    private fun finished(p: Player, slot: Int, bought: Int, change: Int): GrandExchangeOffer = GrandExchangeOffer().also {
        it.player = p; it.playerUID = p.details.uid; it.index = slot; it.itemID = Items.LOBSTER_379; it.amount = bought
        it.offeredValue = 100; it.sell = false; it.offerState = OfferState.REGISTERED; it.timeStamp = platform.clock.GameClock.millis()
        it.writeNew()
        it.completedAmount = bought
        it.offerState = OfferState.COMPLETED
        it.addWithdrawItem(Items.LOBSTER_379, bought)
        it.addWithdrawItem(Items.COINS_995, change)
        it.update()
    }

    @Test fun collectToInventoryNotesMoreThanOneAndFreesTheSlots() {
        player("ge-collect-inv").use { p ->
            finished(p, 0, 5, 50)
            finished(p, 7, 1, 0)
            assertEquals(true, OsrsExchange.collectAll(p, false))
            assertEquals(5, p.inventory.getAmount(Items.LOBSTER_380), "five come noted")
            assertEquals(1, p.inventory.getAmount(Items.LOBSTER_379), "one comes as the item")
            assertEquals(50, p.inventory.getAmount(Items.COINS_995))
            val records = GrandExchangeRecords.getInstance(p).offerRecords
            assertNull(records[0])
            assertNull(records[7])
        }
    }

    @Test fun collectToBank() {
        player("ge-collect-bank").use { p ->
            finished(p, 3, 5, 50)
            assertEquals(true, OsrsExchange.collectAll(p, true))
            assertEquals(5, p.bank.getAmount(Items.LOBSTER_379))
            assertEquals(50, p.bank.getAmount(Items.COINS_995))
            assertNull(GrandExchangeRecords.getInstance(p).offerRecords[3])
        }
    }

    @Test fun collectStopsWhenTheInventoryIsFull() {
        player("ge-collect-full").use { p ->
            finished(p, 0, 1, 0)
            p.inventory.add(Item(Items.BONES_526, 28))
            assertEquals(false, OsrsExchange.collectAll(p, false))
            assertEquals(Items.LOBSTER_379, GrandExchangeRecords.getInstance(p).getOffer(0)?.withdraw?.get(0)?.id, "the lobster still waits")
        }
    }

    @Test fun anInventoryItemSellsInTheOpenSlotOrTheFirstFreeOne() {
        player("ge-sell-slot").use { p ->
            assertEquals(0, OsrsExchange.sellSlot(p, -1))
            finished(p, 0, 5, 0)
            assertEquals(1, OsrsExchange.sellSlot(p, -1))
            assertEquals(1, OsrsExchange.sellSlot(p, 0), "slot 0 has an offer")
            assertEquals(6, OsrsExchange.sellSlot(p, 6))
        }
    }

    @Test fun collectionBoxCollectsFromAllEightSlots() {
        player("ge-collection-box").use { p ->
            finished(p, 7, 1, 30)
            assertEquals(listOf(0, 3, 5, 6, 7, -1), listOf(18, 36, 52, 60, 65, 62).map { OsrsExchange.collectionBoxSlot(it) })
            val box = GrandExchangeInterface()
            box.handleCollectionBox(p, OsrsExchange.OP2, 65, 0, Items.LOBSTER_379)
            box.handleCollectionBox(p, OsrsExchange.OP2, 65, 2, Items.COINS_995)
            assertEquals(1, p.inventory.getAmount(Items.LOBSTER_379))
            assertEquals(30, p.inventory.getAmount(Items.COINS_995))
        }
    }

    @Test fun collectionBoxButtonsCollectEverySlotOrOneBox() {
        player("ge-box-all").use { p ->
            finished(p, 0, 5, 50)
            finished(p, 6, 1, 0)
            assertEquals(true, OsrsExchange.collectionBox(p, OsrsExchange.BOX_BANK, OsrsExchange.OP1))
            assertEquals(listOf(6, 50), listOf(p.bank.getAmount(Items.LOBSTER_379), p.bank.getAmount(Items.COINS_995)))
            assertNull(GrandExchangeRecords.getInstance(p).offerRecords[6])
        }
        player("ge-box-one").use { p ->
            finished(p, 2, 5, 50)
            OsrsExchange.collectionBox(p, OsrsExchange.BOX_SQUARE + 2 * 2 + 1, OsrsExchange.OP2) // slot 2's coins, to the bank
            assertEquals(50, p.bank.getAmount(Items.COINS_995))
            assertEquals(0, p.inventory.getAmount(Items.LOBSTER_380), "the lobsters wait")
            OsrsExchange.collectionBox(p, OsrsExchange.BOX_SQUARE + 2 * 2, OsrsExchange.OP1) // its lobsters, to the inventory
            assertEquals(5, p.inventory.getAmount(Items.LOBSTER_380))
            assertEquals(false, OsrsExchange.collectionBox(p, 18, OsrsExchange.OP1), "530's own item layers stay 530's")
        }
    }

    /** A live offer in [slot] for 10 lobsters at 100 each, 4 of them traded (their items or coins in the box). */
    private fun live(p: Player, slot: Int, sell: Boolean): GrandExchangeOffer = GrandExchangeOffer().also {
        it.player = p; it.playerUID = p.details.uid; it.index = slot; it.itemID = Items.LOBSTER_379; it.amount = 10
        it.offeredValue = 100; it.sell = sell; it.offerState = OfferState.REGISTERED; it.timeStamp = platform.clock.GameClock.millis()
        it.writeNew()
        it.completedAmount = 4
        it.totalCoinExchange = 400
        it.addWithdrawItem(if (sell) Items.COINS_995 else Items.LOBSTER_379, if (sell) 400 else 4)
        it.update()
    }

    @Test fun modifyChangesAnOfferThatHasNotTradedYet() {
        player("ge-modify-new").use { p ->
            GrandExchangeOffer().also { // as placed: nothing traded, so the row's amount_complete is NULL
                it.player = p; it.playerUID = p.details.uid; it.index = 3; it.itemID = Items.LOBSTER_379; it.amount = 1
                it.offeredValue = 150; it.sell = false; it.offerState = OfferState.REGISTERED; it.timeStamp = platform.clock.GameClock.millis()
                it.writeNew()
            }
            p.inventory.add(Item(Items.COINS_995, 500))
            assertEquals(null, OsrsExchange.modify(p, 3, 1, 275))
            assertEquals(375, p.inventory.getAmount(Items.COINS_995)) // the 125 more for the new price
            assertEquals(275, GrandExchangeRecords.getInstance(p).getOffer(3)!!.offeredValue)
        }
    }

    @Test fun modifyKeepsWhatTradedAndSettlesTheDifference() {
        player("ge-modify-buy").use { p ->
            live(p, 2, sell = false) // holds 6 x 100 coins
            p.inventory.add(Item(Items.COINS_995, 1000))
            assertEquals(null, OsrsExchange.modify(p, 2, 8, 200)) // holds 4 x 200: 200 more from the inventory
            assertEquals(800, p.inventory.getAmount(Items.COINS_995))
            val o = GrandExchangeRecords.getInstance(p).getOffer(2)!!
            assertEquals(listOf(8, 200, 4, 4), listOf(o.amount, o.offeredValue, o.completedAmount, o.withdraw[0]?.amount))
            assertEquals(null, OsrsExchange.modify(p, 2, 5, 100)) // holds 1 x 100: 700 back to the box
            assertEquals(700, GrandExchangeRecords.getInstance(p).getOffer(2)!!.withdraw[1]?.amount)
            assertEquals("You have already bought 4; the quantity must be more than that.", OsrsExchange.modify(p, 2, 4, 100))
        }
        player("ge-modify-sell").use { p ->
            live(p, 5, sell = true) // holds 6 lobsters
            p.inventory.add(Item(Items.LOBSTER_379, 1), Item(Items.LOBSTER_380, 5))
            assertEquals(null, OsrsExchange.modify(p, 5, 13, 90)) // holds 9: 3 more, unnoted first
            assertEquals(listOf(0, 3), listOf(p.inventory.getAmount(Items.LOBSTER_379), p.inventory.getAmount(Items.LOBSTER_380)))
            assertEquals(null, OsrsExchange.modify(p, 5, 6, 90)) // holds 2: 7 back to the box
            assertEquals(7, GrandExchangeRecords.getInstance(p).getOffer(5)!!.withdraw[1]?.amount)
            assertEquals("You do not have enough of this item in your inventory to cover the offer.", OsrsExchange.modify(p, 5, 20, 90))
        }
    }

    /** A modify while the exchange's thread trades the offer waits for it, so neither write is lost. */
    @Test fun aModifyDuringATradeLosesNoCoins() {
        player("ge-modify-race").use { p ->
            core.game.ge.PriceIndex.allowItem(Items.LOBSTER_379)
            val offer = GrandExchangeOffer().also { // 10 lobsters at 10,000: the bots fill it whole
                it.player = p; it.playerUID = p.details.uid; it.index = 4; it.itemID = Items.LOBSTER_379; it.amount = 10
                it.offeredValue = 10_000; it.sell = false; it.offerState = OfferState.REGISTERED; it.timeStamp = platform.clock.GameClock.millis()
                it.writeNew()
            }
            p.inventory.add(Item(Items.COINS_995, 100_000))
            // When the player asks for 20 (100,000 more from the inventory) while the exchange's thread trades the offer
            var answer: String? = "not run"
            var t: Thread? = null
            core.game.ge.GrandExchange.onMatched = { t = Thread { answer = OsrsExchange.modify(p, 4, 20, 10_000) }.apply { start(); join(500) } }
            try { core.game.ge.GrandExchange.match(offer.uid) } finally { core.game.ge.GrandExchange.onMatched = null }
            t!!.join(10_000)
            // Then every coin is somewhere: the inventory, the box, or paid for the lobsters
            val o = GrandExchangeRecords.getInstance(p).getOffer(4)!!.also { it.refresh() }
            val box = o.withdraw.filterNotNull().filter { it.id == Items.COINS_995 }.sumOf { it.amount.toLong() }
            assertEquals(200_000L, p.inventory.getAmount(Items.COINS_995) + box + o.totalCoinExchange, "modify said: $answer; offer ${o.amount} x ${o.offeredValue}, ${o.completedAmount} traded")
        }
    }

    @Test fun fivePercentStepsFromThePriceByAtLeastOneCoin() {
        assertEquals(950, OsrsExchange.nudge(1000, -1))
        assertEquals(1050, OsrsExchange.nudge(1000, 1))
        assertEquals(9, OsrsExchange.nudge(10, -1))
        assertEquals(1, OsrsExchange.nudge(1, -1))
        assertEquals(Int.MAX_VALUE, OsrsExchange.nudge(Int.MAX_VALUE, 1))
        assertEquals(880, OsrsExchange.nudge(1000, -1, 12))
        assertEquals(1120, OsrsExchange.nudge(1000, 1, 12))
    }

    @Test fun theLabWindowShowsTheExamineTextUnderTheName() {
        player("ge-examine").use { p ->
            setVarp(p, OsrsExchange.VARP, 1)
            assertEquals(itemDefinition(Items.LOBSTER_379).examine, OsrsExchange.itemText(p, Items.LOBSTER_379, true))
            assertEquals("${itemDefinition(Items.LOBSTER_379).examine}<br>Buy limit: 10000 of 10000 left", OsrsExchange.itemText(p, Items.LOBSTER_379, false), "a buy says its limit")
        }
    }

    @Test fun repeatOfferSetsUpTheLastOfferInTheFirstFreeSlot() {
        player("ge-repeat").use { p ->
            finished(p, 0, 1, 0)
            p.setAttribute("/save:academy:ge-last", "${Items.LOBSTER_379}:1:10:120")
            p.inventory.add(Item(Items.LOBSTER_379, 3))
            OsrsExchange.lastVarps(p)
            assertEquals((Items.LOBSTER_379 + 1) or (1 shl 16), getVarp(p, OsrsExchange.VARP_LAST))
            OsrsExchange.button(StockMarket(), p, OsrsExchange.OP1, OsrsExchange.REPEAT)
            val temp = p.getAttribute<GrandExchangeOffer>("ge-temp")
            assertEquals(listOf(1, Items.LOBSTER_379, 3, 120), listOf(p.getAttribute("ge-index", -1), temp.itemID, temp.amount, temp.offeredValue), "a sell asks for no more than the inventory holds")
            assertEquals(true, temp.sell)
        }
    }

    @Test fun theHistorysBuyOfferSetsUpABuyForTheTradesItem() {
        player("ge-history").use { p ->
            val records = GrandExchangeRecords.getInstance(p)
            assertEquals(40, records.history.size)
            records.history[0] = GrandExchangeOffer().also { it.itemID = Items.LOBSTER_379; it.sell = true; it.completedAmount = 5 }
            OsrsExchange.button(StockMarket(), p, OsrsExchange.OP1, OsrsExchange.HISTORY_ROW)
            val temp = p.getAttribute<GrandExchangeOffer>("ge-temp")
            assertEquals(listOf(0, Items.LOBSTER_379, 1), listOf(p.getAttribute("ge-index", -1), temp.itemID, temp.amount))
            assertEquals(false, temp.sell)
        }
    }

    @Test fun aSecondConfirmDoesNotPlaceTheOfferAgain() {
        player("ge-double").use { p ->
            p.inventory.add(Item(Items.COINS_995, 10_000))
            OsrsExchange.setUp(StockMarket(), p, Items.LOBSTER_379, false, 1, 300)
            OsrsExchange.button(StockMarket(), p, OsrsExchange.OP1, OsrsExchange.CONFIRM)
            assertEquals(null, p.getAttribute<GrandExchangeOffer?>("ge-temp", null), "the placed offer is no longer being set up")
            val coins = p.inventory.getAmount(Items.COINS_995)
            OsrsExchange.button(StockMarket(), p, OsrsExchange.OP1, OsrsExchange.CONFIRM)
            assertEquals(coins, p.inventory.getAmount(Items.COINS_995), "a second Confirm takes nothing")
        }
    }

    @Test fun theItemSearchListsOnlyWhatTheExchangeTrades() {
        // the index holds every item flagged tradeable; the search keeps to the ones with a guide and a buy limit
        val guides = listOf(Items.RUNE_PICKAXE_1275, Items.RUNE_PICKAXE_1276, Items.RUNE_AXE_1359, Items.BROKEN_PICKAXE_468,
            Items.PICKAXE_HANDLE_466, Items.BROKEN_AXE_495, Items.BRONZE_PICKAXE_1265).associateWith { 100 } + (Items.BRONZE_PICKAXE_1265 to 0)
        assertEquals(setOf(Items.RUNE_PICKAXE_1275, Items.RUNE_AXE_1359), OsrsExchange.listed(guides))
        val bits = java.util.BitSet.valueOf(java.util.Base64.getDecoder().decode(OsrsExchange.listedText(guides)))
        assertEquals(listOf(Items.RUNE_PICKAXE_1275, Items.RUNE_AXE_1359), bits.stream().toArray().toList())
    }
}
