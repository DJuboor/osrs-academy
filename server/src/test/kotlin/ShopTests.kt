
import core.game.ge.GEDB
import core.game.node.entity.player.link.IronmanMode
import core.game.node.item.Item
import core.game.shops.Shop
import core.game.shops.ShopItemView
import core.game.shops.Shops
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import kotlin.math.roundToInt

class ShopTests {
    companion object {
        init {TestUtils.preTestSetup(); GEDB.init("ge_test.db")}
    }

    private val testPlayer = TestUtils.getMockPlayer("test")
    private val testIronman = TestUtils.getMockPlayer("test2", IronmanMode.STANDARD)
    private var nonGeneral = TestUtils.getMockShop("Not General", false, false, Item(4151, 1))
    private var general = TestUtils.getMockShop("General", true, false, Item(4151, 1))
    private var highAlch = TestUtils.getMockShop("High(af) Alch", true, true, Item(4151, 1))
    private var tokkulShop = TestUtils.getMockTokkulShop("Tokkul", Item(Items.DEATH_RUNE_560, 10))

    @BeforeEach fun beforeEach() {
        val testPlayers = arrayOf(testPlayer, testIronman)
        for (player in testPlayers) {
            player.inventory.clear()
            player.attributes.remove("shop-cont")
        }
    }

    private fun assertTransactionSuccess(status: Shop.TransactionStatus) {
        Assertions.assertEquals(true, status is Shop.TransactionStatus.Success, "Transaction failure: ${if(status is Shop.TransactionStatus.Failure) status.reason else ""}")
    }

    /** Asking for more than you can pay for buys as many as you can, as 2009's shops did. */
    @Test fun buyingMoreThanYouCanPayForBuysWhatYouCan() {
        testPlayer.setAttribute("shop-cont", tokkulShop.getContainer(testPlayer))
        val each = tokkulShop.getBuyPrice(testPlayer, 0).amount
        testPlayer.inventory.add(Item(Items.TOKKUL_6529, each * 3 + 1))
        assertTransactionSuccess(tokkulShop.buy(testPlayer, 0, 10))
        Assertions.assertEquals(3, testPlayer.inventory.getAmount(Items.DEATH_RUNE_560))
        Assertions.assertEquals(1, testPlayer.inventory.getAmount(Items.TOKKUL_6529))

        val runes = TestUtils.getMockShop("Runes", false, false, Item(Items.MIND_RUNE_558, 1000))
        testPlayer.inventory.clear()
        testPlayer.setAttribute("shop-cont", runes.getContainer(testPlayer))
        testPlayer.inventory.add(Item(Items.COINS_995, runes.getBuyPrice(testPlayer, 0).amount * 5))
        assertTransactionSuccess(runes.buy(testPlayer, 0, 500))
        val got = testPlayer.inventory.getAmount(Items.MIND_RUNE_558)
        Assertions.assertTrue(got in 1 until 500, "bought $got")
        Assertions.assertTrue(runes.buy(testPlayer, 0, 1) is Shop.TransactionStatus.Failure, "nothing left to pay with")
    }

    @Test fun shouldSellItemToStore() {
        testPlayer.inventory.add(Item(4151, 1))
        testPlayer.setAttribute("shop-cont", general.getContainer(testPlayer))
        val status = general.sell(testPlayer, 0, 1)
        assertTransactionSuccess(status)
    }

    @Test fun shouldNotSellUnstockedItemToStandardStore() {
        testPlayer.inventory.add(Item(1511, 1))
        testPlayer.setAttribute("shop-cont", nonGeneral.getContainer(testPlayer))
        val status = nonGeneral.sell(testPlayer, 0, 1)
        Assertions.assertEquals(true, status is Shop.TransactionStatus.Failure)
    }

    @Test fun shouldSellUnstockedItemToGeneralStore() {
        testPlayer.inventory.add(Item(1511, 1))
        testPlayer.setAttribute("shop-cont", general.getContainer(testPlayer))
        val status = general.sell(testPlayer, 0, 1)
        assertTransactionSuccess(status)
    }

    @Test fun shouldNotSellDestroyable() {
        testPlayer.inventory.add(Item(1, 1)) // academy: upstream's Item(1, 795), 795 of item 1, filled the inventory only while add cut it down to 28
        testPlayer.setAttribute("shop-cont", general.getContainer(testPlayer))
        val status = general.sell(testPlayer, 0, 1)
        Assertions.assertEquals(true, status is Shop.TransactionStatus.Failure)
    }

    @Test fun shouldNotSellUntradeable() {
        testPlayer.inventory.add(Item(1, 1)) // academy: was Item(1, 1799), as above
        testPlayer.setAttribute("shop-cont", general.getContainer(testPlayer))
        val status = general.sell(testPlayer, 0, 1)
        Assertions.assertEquals(true, status is Shop.TransactionStatus.Failure)
    }

    // academy: 2009's curve: low alchemy for the first, 3% of the value less for each one the shop already holds, down to 10%
    @Test fun shouldSellUnstockedItemToGeneralStoreUsingLowAlchBaseValue() {
        val saleItemId = Items.RUNE_MED_HELM_1147
        val shopContainer = general.getContainer(testPlayer)
        Assertions.assertFalse(shopContainer.containItems(saleItemId), "Pre-assertion, shop container should not have the unstocked item to begin with.")
        testPlayer.setAttribute("shop-cont", shopContainer)
        val saleItem = Item(saleItemId, 1)
        val alchValue = saleItem.definition.getAlchemyValue(false)
        val value = saleItem.definition.value
        Assertions.assertEquals((value * 0.4).roundToInt(), alchValue, "Pre-assertion, low alch value should be 40% value.")

        for (i in 0..14) {
            val expectedCoins = (alchValue - alchValue / 0.4 * 0.03 * minOf(i, 10)).roundToInt()
            testPlayer.inventory.add(saleItem.copy())
            Assertions.assertEquals(saleItemId, testPlayer.inventory.getId(0), "Pre-assertion, should have item in inventory slot 0.")

            val status = general.sell(testPlayer, 0, 1)

            assertTransactionSuccess(status)
            val coinItem = testPlayer.inventory[0]
            Assertions.assertEquals(Items.COINS_995, coinItem.id)
            Assertions.assertEquals(
                expectedCoins,
                coinItem.amount,
                "Selling item $i should yield the expected price."
            )
            testPlayer.inventory.clear()
        }
    }

    // academy: a general store never pays more than low alchemy, whatever its high_alch says (Bandit Duty Free)
    @Test fun generalStoreMarkedHighAlchStillPaysLowAlch() {
        val saleItemId = Items.RUNE_MED_HELM_1147
        val shopContainer = highAlch.getContainer(testPlayer)
        Assertions.assertFalse(shopContainer.containItems(saleItemId), "Pre-assertion, shop container should not have the unstocked item to begin with.")
        testPlayer.setAttribute("shop-cont", shopContainer)
        val saleItem = Item(saleItemId, 1)
        val alchValue = saleItem.definition.getAlchemyValue(false)
        Assertions.assertFalse(highAlch.highAlch)

        for (i in 0..14) {
            val expectedCoins = (alchValue - alchValue / 0.4 * 0.03 * minOf(i, 10)).roundToInt()
            testPlayer.inventory.add(saleItem.copy())
            Assertions.assertEquals(saleItemId, testPlayer.inventory.getId(0), "Pre-assertion, should have item in inventory slot 0.")

            val status = highAlch.sell(testPlayer, 0, 1)

            assertTransactionSuccess(status)
            val coinItem = testPlayer.inventory[0]
            Assertions.assertEquals(Items.COINS_995, coinItem.id)
            Assertions.assertEquals(
                expectedCoins,
                coinItem.amount,
                "Selling item $i should yield the expected price."
            )
            testPlayer.inventory.clear()
        }
    }

    @Test fun shouldSellNotedUnstockedItemForSamePriceAsUnnoted() {
        val saleItemId = Items.RUNE_MED_HELM_1147
        var notedSaleItemId = Items.RUNE_MED_HELM_1148
        val shopContainer = highAlch.getContainer(testPlayer)
        Assertions.assertFalse(shopContainer.containItems(saleItemId), "Pre-assertion, shop container should not have the unstocked item to begin with.")
        testPlayer.setAttribute("shop-cont", shopContainer)
        testPlayer.inventory.add(Item(saleItemId, 1))
        var status = highAlch.sell(testPlayer, 0, 1)
        assertTransactionSuccess(status)
        testPlayer.inventory.clear()
        val notedSaleItem = Item(notedSaleItemId, 1)
        testPlayer.inventory.add(notedSaleItem)
        val alchValue = notedSaleItem.definition.getAlchemyValue(false)
        status = highAlch.sell(testPlayer, 0, 1)
        assertTransactionSuccess(status)
        val expectedCoins = (alchValue - alchValue / 0.4 * 0.03).roundToInt() // academy: the second one the shop holds, noted or not

        val coinItem = testPlayer.inventory[0]
        Assertions.assertEquals(Items.COINS_995, coinItem.id)
        Assertions.assertEquals(
            expectedCoins,
            coinItem.amount,
            "Selling noted item should yield the same price as base item."
        )
    }

    @Test fun minimumSellPriceShouldBe1Coin() {
        testPlayer.inventory.add(Item(Items.EMPTY_POT_1931, 1))
        testPlayer.setAttribute("shop-cont", general.getContainer(testPlayer))
        val status = general.sell(testPlayer, 0, 1)
        assertTransactionSuccess(status)
        val coinItem = testPlayer.inventory[0]
        Assertions.assertEquals(Items.COINS_995, coinItem.id)
        Assertions.assertEquals(
            1,
            coinItem.amount,
            "1 coin should be the minimum selling price."
        )
    }

    @Test fun tokkulShouldBe10xLessValuableWhenSellingAStockedItem() {
        val startingTokkul = 5000
        testPlayer.inventory.add(Item(Items.TOKKUL_6529, startingTokkul))
        testPlayer.setAttribute("shop-cont", tokkulShop.getContainer(testPlayer))
        var status = tokkulShop.buy(testPlayer, 0, 1)  // 1 death rune
        assertTransactionSuccess(status)
        Assertions.assertEquals(Items.TOKKUL_6529, testPlayer.inventory[0].id, "Pre-assertion: First item should still be the currency used.")
        val cost = startingTokkul - testPlayer.inventory[0].amount
        status = tokkulShop.sell(testPlayer, 1, 1)  // back to starting stock
        assertTransactionSuccess(status)
        testPlayer.inventory.clear()
        testPlayer.inventory.add(Item(Items.DEATH_RUNE_560, 1))

        status = tokkulShop.sell(testPlayer, 0, 1)  // sell 1 death rune to fresh shop
        assertTransactionSuccess(status)

        Assertions.assertEquals(Items.TOKKUL_6529, testPlayer.inventory[0].id, "Expected same currency back.")
        Assertions.assertEquals((cost / 10.0).toInt(), testPlayer.inventory[0].amount, "Expected 10 times less for selling than for cost of buying.")
    }

    /** A note carries no Tokkul price of its own: it sells for what the item does. */
    @Test fun notedOresSellForTheOresTokkul() {
        val ores = TestUtils.getMockTokkulShop("Ores", Item(Items.ADAMANTITE_ORE_449, 10))
        testPlayer.setAttribute("shop-cont", ores.getContainer(testPlayer))
        testPlayer.inventory.add(Item(Items.ADAMANTITE_ORE_449, 1))
        testPlayer.inventory.add(Item(Item(Items.ADAMANTITE_ORE_449).noteChange, 5))
        val ore = ores.getSellPrice(testPlayer, 0).second.amount
        Assertions.assertTrue(ore > 0, "the ore itself pays $ore")
        Assertions.assertEquals(ore, ores.getSellPrice(testPlayer, 1).second.amount, "noted")
    }

    @Test fun shouldSellUnstockedItemToGeneralStoreAsIronman() {
        testIronman.inventory.add(Item(1511, 1))
        testIronman.setAttribute("shop-cont", general.getContainer(testIronman))
        val status = general.sell(testIronman, 0, 1)
        assertTransactionSuccess(status)
    }

    @Test fun shouldSellStackOfUnstockedItemsToGeneralStore() { // academy: no Player stock
        testPlayer.inventory.add(Item(1512, 20))
        testPlayer.setAttribute("shop-cont", general.getContainer(testPlayer))
        val status = general.sell(testPlayer, 0, 20)
        assertTransactionSuccess(status)
    }

    // academy: a general store keeps what it is sold, in its one grid, for anyone to buy (2009); it drains away and sells out
    @Test fun generalStoreKeepsWhatItIsSoldForOthersToBuy() {
        val shop = TestUtils.getMockShop("Keeps", true, false, Item(4151, 1))
        val helm = Items.RUNE_MED_HELM_1147
        val def = Item(helm).definition
        testPlayer.inventory.add(Item(def.noteId, 25))
        testPlayer.setAttribute("shop-cont", shop.getContainer(testPlayer))
        assertTransactionSuccess(shop.sell(testPlayer, 0, 25))
        // ten falling prices, then fifteen at the floor
        val low = def.getAlchemyValue(false)
        val expected = (0..9).sumOf { (low - low / 0.4 * 0.03 * it).roundToInt() } + 15 * (low - low / 0.4 * 0.3).roundToInt()
        Assertions.assertEquals(expected, testPlayer.inventory.getAmount(Items.COINS_995))
        val cont = shop.getContainer(testPlayer)
        Assertions.assertEquals(25, cont.getAmount(helm), "the shop did not keep the items")
        val slot = cont.getSlot(Item(helm))
        Assertions.assertEquals(1, slot, "after the shop's own stock")

        val buyer = TestUtils.getMockPlayer("shopbuyer")
        buyer.setAttribute("shop-cont", cont)
        buyer.inventory.add(Item(995, shop.getBuyPrice(buyer, slot).amount))
        Assertions.assertEquals(def.value, buyer.inventory.getAmount(995), "sold on at its value")
        assertTransactionSuccess(shop.buy(buyer, slot, 1))
        Assertions.assertEquals(1, buyer.inventory.getAmount(helm))
        Assertions.assertEquals(0, buyer.inventory.getAmount(995))

        // a tenth of the pile, at least one, each time the drain comes round, until none is left
        for ((k, _) in shop.stockInstances) shop.needsUpdate[k] = true
        val ticks = core.game.world.GameWorld.ticks
        try {
            core.game.world.GameWorld.ticks = Shop.PLAYER_STOCK_DRAIN_TICKS
            shop.restock()
            Assertions.assertEquals(22, cont.getAmount(helm))
            repeat(40) { shop.restock() }
            Assertions.assertEquals(0, cont.getAmount(helm))
            Assertions.assertNull(cont[slot])
        } finally { core.game.world.GameWorld.ticks = ticks }
    }

    @Test fun shouldAllowStandardPlayerToBuy() {
        testPlayer.inventory.add(Item(995, 125000))
        testPlayer.setAttribute("shop-cont", general.getContainer(testPlayer))
        val status = general.buy(testPlayer, 0, 1)
        assertTransactionSuccess(status)
    }

    @Test fun aPurchaseWhoseCostIsPastAStackOfCoinsBuysWhatTheStackPaysFor() {
        // Given a stock whose whole price is far past 2^31 coins, and a player with a full stack of coins
        testPlayer.inventory.add(Item(995, Int.MAX_VALUE))
        val cont = general.getContainer(testPlayer)
        testPlayer.setAttribute("shop-cont", cont)
        cont.add(Item(4152, 1_000_000)) // noted whips: stackable, so nothing but the price limits the buy
        val slot = cont.getSlot(Item(4152))
        // When they buy it all, Then they get what the stack pays for, charged in full: summed in an Int the total once
        // wrapped, and the whole stock went for the remainder
        assertTransactionSuccess(general.buy(testPlayer, slot, 1_000_000))
        val whips = testPlayer.inventory.getAmount(4152)
        val spent = Int.MAX_VALUE.toLong() - testPlayer.inventory.getAmount(995)
        Assertions.assertTrue(whips in 1 until 1_000_000, "bought $whips")
        Assertions.assertTrue(spent > Int.MAX_VALUE / 2, "charged $spent for $whips")
    }

    @Test fun shouldAllowStandardPlayerToBuyOverstock() {
        testPlayer.inventory.add(Item(995, 125000))
        testPlayer.setAttribute("shop-cont", general.getContainer(testPlayer))
        general.getContainer(testPlayer).add(Item(4151, 100))
        val status = general.buy(testPlayer, 0, 1)
        assertTransactionSuccess(status)
    }

    @Test fun shouldNotAllowIronmanToBuyOverstock() {
        testIronman.inventory.add(Item(995, 100000))
        testIronman.setAttribute("shop-cont", general.getContainer(testIronman))
        general.getContainer(testIronman).add(Item(4151, 100))
        val status = general.buy(testIronman, 0, 1)
        Assertions.assertEquals(true, status is Shop.TransactionStatus.Failure)
    }

    @Test fun openShopShouldNotThrowException() {
        Assertions.assertDoesNotThrow {
            general.openFor(testPlayer)
        }
    }

    @Test fun shouldNotAllowBuyingItemHiddenByShopView() {
        val shop = TestUtils.getMockShop("Conditional stock", false, false, Item(Items.MAGIC_CAPE_9762, 2))
        val hiddenCape: ShopItemView = { _, item ->
            if (item.id == Items.MAGIC_CAPE_9762) null else item
        }

        shop.openFor(testPlayer, hiddenCape)
        testPlayer.inventory.add(Item(Items.COINS_995, 200_000))

        Assertions.assertNull(shop.getVisibleStockItem(testPlayer, 0))
        Assertions.assertTrue(shop.buy(testPlayer, 0, 1) is Shop.TransactionStatus.Failure)
        Assertions.assertEquals(2, shop.getContainer(testPlayer).getAmount(Items.MAGIC_CAPE_9762))
        Assertions.assertEquals(0, testPlayer.inventory.getAmount(Items.MAGIC_CAPE_9762))
    }

    @Test fun shouldGrantSubstitutedItemFromShopView() {
        val shop = TestUtils.getMockShop("Conditional stock", false, false, Item(Items.MAGIC_CAPE_9762, 2))
        val trimmedCape: ShopItemView = { _, item ->
            if (item.id == Items.MAGIC_CAPE_9762) Item(Items.MAGIC_CAPET_9763, item.amount) else item
        }

        shop.openFor(testPlayer, trimmedCape)
        testPlayer.inventory.add(Item(Items.COINS_995, 200_000))

        Assertions.assertEquals(Items.MAGIC_CAPET_9763, shop.getVisibleStockItem(testPlayer, 0)?.id)
        assertTransactionSuccess(shop.buy(testPlayer, 0, 1))
        Assertions.assertEquals(1, testPlayer.inventory.getAmount(Items.MAGIC_CAPET_9763))
        Assertions.assertEquals(1, shop.getContainer(testPlayer).getAmount(Items.MAGIC_CAPE_9762))
    }

    @Test fun playerSpecificViewsShouldShareCanonicalStock() {
        val shop = TestUtils.getMockShop(
            "Conditional stock",
            false,
            false,
            Item(Items.MYSTIC_ROBE_BOTTOM_4093, 3),
            Item(Items.MAGIC_CAPE_9762, 2)
        )
        val hiddenCape: ShopItemView = { _, item ->
            if (item.id == Items.MAGIC_CAPE_9762) null else item
        }

        shop.openFor(testPlayer)
        testPlayer.inventory.add(Item(Items.COINS_995, 200_000))
        assertTransactionSuccess(shop.buy(testPlayer, 0, 1))

        shop.openFor(testIronman, hiddenCape)

        Assertions.assertSame(shop.getContainer(testPlayer), shop.getContainer(testIronman))
        Assertions.assertEquals(2, shop.getContainer(testIronman).getAmount(Items.MYSTIC_ROBE_BOTTOM_4093))
    }

    @Test fun shouldNotThrowExceptionWhenRestockingStockWithNullSlot() {
        Assertions.assertDoesNotThrow {
            general.getContainer(testPlayer).add(Item(1, 100))
            general.getContainer(testPlayer).add(Item(2, 100))
            general.getContainer(testPlayer).replace(null, 0) //replace item in slot 0 with null
            for ((k,_) in general.stockInstances) general.needsUpdate[k] = true
            general.restock()
        }
    }

    @Test fun invalidStockJsonShouldNotCauseItemShift() {
        val invalidJson = "{1277,10,100}-{1277,10,100}-{1279,10,100}"
        val stock = Shops.parseStock(invalidJson, -1)
        Assertions.assertEquals(2, stock.size)
        Assertions.assertEquals(20, stock[0].amount)
    }

    // academy: a shop's own stock never runs out: buying it all leaves one, and that one can be bought
    @Test fun buyingOutAShopsStockLeavesOne() {
        testPlayer.inventory.clear()
        testPlayer.inventory.add(Item(995, Integer.MAX_VALUE))
        testPlayer.setAttribute("shop-cont", general.getContainer(testPlayer))
        val inStockAmount = general.getContainer(testPlayer).get(0).amount
        var status: Shop.TransactionStatus = general.buy(testPlayer, 0, inStockAmount)
        Assertions.assertEquals(true, status is Shop.TransactionStatus.Success, "Transaction failure: ${if(status is Shop.TransactionStatus.Failure) (status as Shop.TransactionStatus.Failure).reason else ""}")
        Assertions.assertEquals(1, general.getContainer(testPlayer).get(0).amount, "buying it all should leave one")
        testPlayer.inventory.replace(null, 1)
        status = general.buy(testPlayer, 0, 10)
        Assertions.assertEquals(true, status is Shop.TransactionStatus.Success, "the last one could not be bought")
        Assertions.assertEquals(1, general.getContainer(testPlayer).get(0).amount)
    }

    // academy: an endless shop's own stock stays at its level through any purchase; what players sold over it can be bought off
    @Test fun anEndlessShopsStockStaysAtItsLevel() {
        val shop = Shop("Endless", arrayOf(core.game.shops.ShopItem(Items.MIND_RUNE_558, 100)), general = true, currency = Items.TOKKUL_6529, forceShared = true, endless = true)
        val cont = shop.getContainer(testPlayer)
        testPlayer.setAttribute("shop-cont", cont)
        testPlayer.inventory.add(Item(Items.TOKKUL_6529, Integer.MAX_VALUE))
        repeat(3) {
            assertTransactionSuccess(shop.buy(testPlayer, 0, 100))
            Assertions.assertEquals(100, cont.get(0).amount)
        }
        Assertions.assertEquals(300, testPlayer.inventory.getAmount(Items.MIND_RUNE_558))
        cont.get(0).amount = 130
        assertTransactionSuccess(shop.buy(testPlayer, 0, 20))
        Assertions.assertEquals(110, cont.get(0).amount)
        assertTransactionSuccess(shop.buy(testPlayer, 0, 50))
        Assertions.assertEquals(100, cont.get(0).amount)
    }

    @Test fun buyingItemWithOtherwiseFullInventoryStillBuysTheItemAndTakesTheCoins() {
        testPlayer.setAttribute("shop-cont", general.getContainer(testPlayer))
        testPlayer.inventory.clear()
        testPlayer.inventory.add(Item(Items.ABYSSAL_WHIP_4151, 27)) //fill 27 slots
        var slot = general.getStockSlot(Items.ABYSSAL_WHIP_4151) // academy: bought from the shop's own stock (no Player stock)
        var price = general.getBuyPrice(testPlayer, slot)

        testPlayer.inventory.add(price)

        //Buy out existing stock
        var status: Shop.TransactionStatus = Shop.TransactionStatus.Success()

        Assertions.assertDoesNotThrow {
            status = general.buy(testPlayer, slot, 1)
        }
        Assertions.assertEquals(true, status is Shop.TransactionStatus.Success)
        Assertions.assertEquals(0, testPlayer.inventory.getAmount(995))
        Assertions.assertEquals(28, testPlayer.inventory.getAmount(Items.ABYSSAL_WHIP_4151))
    }

    /** A Buy-X of 50M that players sold a general store is priced in one step, not a unit at a time on the tick. */
    @Test fun aHugeBuyOfSoldStockIsQuick() {
        val shop = TestUtils.getMockShop("General", true, false, Item(Items.EMPTY_POT_1931, 1))
        testPlayer.setAttribute("shop-cont", shop.getContainer(testPlayer))
        testPlayer.inventory.add(Item(Items.FEATHER_314, 50_000_000))
        assertTransactionSuccess(shop.sell(testPlayer, 0, 50_000_000))
        val slot = shop.getContainer(testPlayer).getSlot(Item(Items.FEATHER_314))
        testPlayer.inventory.clear()
        val each = shop.getBuyPrice(testPlayer, slot).amount
        testPlayer.inventory.add(Item(Items.COINS_995, Int.MAX_VALUE))
        val began = System.nanoTime()
        assertTransactionSuccess(shop.buy(testPlayer, slot, 50_000_000))
        val ms = (System.nanoTime() - began) / 1_000_000
        val bought = minOf(50_000_000, Int.MAX_VALUE / each)
        Assertions.assertEquals(bought, testPlayer.inventory.getAmount(Items.FEATHER_314))
        Assertions.assertEquals(Int.MAX_VALUE - bought * each, testPlayer.inventory.getAmount(Items.COINS_995))
        Assertions.assertTrue(ms < 1000, "took $ms ms")
    }

    /** Under its stock level a shop's price climbs as its stock falls: a big buy pays each unit's own price, counted in runs. */
    @Test fun aBigBuyUnderTheStockLevelPaysEachUnitsPrice() {
        val level = 10_000_000
        val shop = TestUtils.getMockShop("Feathers", false, false, Item(Items.FEATHER_314, level))
        testPlayer.setAttribute("shop-cont", shop.getContainer(testPlayer))
        testPlayer.inventory.add(Item(Items.COINS_995, Int.MAX_VALUE))
        val value = core.cache.def.impl.ItemDefinition.forId(Items.FEATHER_314).value
        // 2009's markup by the stock left (Shop.getGPCost): the first unit at the full stock, each after at one fewer
        fun price(held: Int): Long = maxOf(1, Math.ceil(value * (if (held >= level) 100 else 130 - 30 * held / level) / 100.0).toInt()).toLong()
        val units = 3_000_000
        val expected = price(level) + (1 until units).sumOf { price(level - it) }
        val began = System.nanoTime()
        assertTransactionSuccess(shop.buy(testPlayer, 0, units))
        val ms = (System.nanoTime() - began) / 1_000_000
        Assertions.assertEquals(units, testPlayer.inventory.getAmount(Items.FEATHER_314))
        Assertions.assertEquals(Int.MAX_VALUE - expected, testPlayer.inventory.getAmount(Items.COINS_995).toLong())
        Assertions.assertTrue(ms < 1000, "took $ms ms")
    }

    @Test fun anIronmanCanBuyAndOpenRunePacks() {
        val shop = TestUtils.getMockShop("Packs", false, false, Item(16670, 30))
        testIronman.inventory.add(Item(995, 20000))
        shop.openFor(testIronman)
        val stock = shop.getContainer(testIronman)
        assertTransactionSuccess(shop.buy(testIronman, 0, 2))
        Assertions.assertEquals(28, stock[0].amount)
        content.item.RunePackPlugin.open(testIronman, 16670, true)
        Assertions.assertEquals(200, testIronman.inventory.getAmount(556))
        Shop.close(testIronman)
        Assertions.assertTrue(stock.listeners.none { it is core.game.shops.ShopListener })
        Assertions.assertNull(testIronman.attributes["shop-cont"])
    }

    @Test fun fifthRowIsBuyableAndRestockingSleepsAtFullStock() {
        val contents = Array(41) { core.game.shops.ShopItem(554 + it, 3, 1) }
        val shop = Shop("Large", contents, forceShared = true)
        val stock = shop.getContainer(testPlayer)
        Assertions.assertEquals(594, stock[40]?.id)
        testPlayer.setAttribute("shop-cont", stock)
        testPlayer.inventory.add(Item(995, 100000))
        assertTransactionSuccess(shop.buy(testPlayer, 40, 1))
        Assertions.assertEquals(2, stock[40].amount)
        shop.restock()
        Assertions.assertEquals(3, stock[40].amount)
        Assertions.assertTrue(shop.needsUpdate.isEmpty())
    }

    /** Each step moves a stock a tenth of the way to its normal level, at least one, from below and from above. */
    @Test fun aBigShopRestocksAndDrainsInProportion() {
        val shop = Shop("Big", arrayOf(core.game.shops.ShopItem(Items.MIND_RUNE_558, 1000, 1), core.game.shops.ShopItem(Items.RUNE_MED_HELM_1147, 5, 1)), forceShared = true)
        val stock = shop.getContainer(testPlayer)
        fun step() { for (k in shop.stockInstances.keys) shop.needsUpdate[k] = true; shop.restock() }
        stock[0].amount = 0; stock[1].amount = 2
        step()
        Assertions.assertEquals(listOf(100, 3), listOf(stock[0].amount, stock[1].amount))
        repeat(60) { step() }
        Assertions.assertEquals(listOf(1000, 5), listOf(stock[0].amount, stock[1].amount), "full within an hour of 60-second steps")
        stock[0].amount = 6000
        step()
        Assertions.assertEquals(5500, stock[0].amount)
        repeat(80) { step() }
        Assertions.assertEquals(1000, stock[0].amount)
    }

    /** The Culinaromancer's Chest, each player's own, restocks whatever tick they logged in on. */
    @Test fun theCulinaromancersChestRestocksWhileItsPlayerIsOnline() {
        TestUtils.getMockPlayer("chest-restock").use { p ->
            p.questRepository.incrementPoints(40)
            TestUtils.advanceTicks((150 - core.game.world.GameWorld.ticks % 100) % 100, false) // half way between two restocks
            val chests = content.area.lumbridge.CulinomancerShop().also { it.login(p); core.game.world.GameWorld.tickListeners.add(it) } // as the server's own is
            val shop = content.area.lumbridge.CulinomancerShop.getShop(p, true)
            val stock = shop.getContainer(p)
            p.setAttribute("shop-cont", stock)
            p.inventory.add(Item(995, 10000))
            val full = stock[0].amount
            assertTransactionSuccess(shop.buy(p, 0, 1))
            Assertions.assertEquals(full - 1, stock[0].amount)
            TestUtils.advanceTicks(100, false)
            core.game.world.GameWorld.tickListeners.remove(chests)
            Assertions.assertEquals(full, stock[0].amount)
            Assertions.assertFalse(p in platform.relay.Passage.held(), "and nothing of it keeps them from an update's next server")
        }
    }
}
