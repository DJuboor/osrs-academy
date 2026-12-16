package tests

import TestUtils
import com.moandjiezana.toml.Toml
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.node.item.Item
import core.game.shops.Shop
import core.game.shops.Shops
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rs09.consts.Items
import platform.market.BotMarket
import platform.market.Classes
import platform.scaling.Preset
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Coin shops on Express, with the market's values applied as at startup: every shop sells at the item's 2009 store
 * price, the cache's own value (ItemDefinition.cost), not the value the remap set (platform.market.Values), which drives
 * the GE guide; and no shop sells an item for less than a coin shop pays for it back, or than high alchemy pays less a
 * nature rune.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class ShopPricesTest {
    companion object {
        private const val DB = "shop_prices_test.db"
        private const val GE = "shop_prices_ge/"
        init {
            TestUtils.preTestSetup()
            if (Shops.shopsById.isEmpty()) Shops().startup()
            File(DB).delete(); GEDB.init(DB)
            File(GE).deleteRecursively(); core.ServerConstants.GRAND_EXCHANGE_DATA_PATH = GE
            Preset.apply(Toml().read("[world]\npreset = \"express\""))
            platform.market.Values.apply(); content.skill.herblore.Overload.price(); platform.market.Values.ensureGuides(); platform.market.Values.resetGuides()
            Classes.valuesChanged()
        }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete(); File(GE).deleteRecursively() }
    }

    private fun name(id: Int) = "${ItemDefinition.forId(id)?.name} ($id)"
    private val open by lazy { Shops.shopsById.filter { (id, s) -> s.currency == Items.COINS_995 && id !in Classes.UNOPENED_SHOPS }.values.toList() }
    private val buyer by lazy { TestUtils.getMockPlayer("shop-prices") }
    /** What a player wearing no diary reward pays [shop] for one from [slot] at full stock; under 1 where they can't buy it. */
    private fun sells(shop: Shop, slot: Int): Int {
        buyer.setAttribute("shop-cont", shop.getContainer(buyer))
        return shop.getBuyPrice(buyer, slot).amount
    }
    private val nature by lazy {
        val shop = open.flatMap { s -> s.stock.withIndex().filter { it.value.itemId == Items.NATURE_RUNE_561 }.map { sells(s, it.index) } }.filter { it > 0 }.minOrNull()
        min(shop ?: Int.MAX_VALUE, BotMarket.ask(Items.NATURE_RUNE_561)).toDouble()
    }

    /** A needle is 1 coin, a chisel and a hammer 1, feathers 6: the cache's value, as 2009's shops sold them. */
    @Test fun shopsSellAtTheItemsStorePrice() {
        val off = ArrayList<String>()
        for (shop in open) for ((slot, si) in shop.stock.withIndex()) {
            if (si.itemId in Shop.fixedPriceItems || si.amount < 1) continue
            val store = max(1, ItemDefinition.forId(si.itemId).cost)
            val price = sells(shop, slot).takeIf { it > 0 } ?: continue
            if (price != store) off.add("${name(si.itemId)} at ${shop.title}: $price, store price $store")
        }
        val distinct = off.distinct()
        println("shop prices off their store price: ${distinct.size}\n" + distinct.joinToString("\n"))
        assertEquals(emptyList<String>(), distinct.take(60), "${distinct.size} shop items sell off their store price")
    }

    /**
     * A shop's good has no guide over its store price once the exchange has started (BotMarket.correctOutliers), and no
     * trade lifts it there (GuideGuard.bounded): a needle a shop sells for 1 coin had a guide of 144. Only a value chain's
     * floor (ValueChain) holds one higher, at the floor (GuideGuard.ceiling).
     */
    @Test fun noShopsGoodHasAGuideOverItsStorePrice() {
        BotMarket.correctOutliers()
        val over = Classes.shopPrice.filter { (id, _) -> core.game.ge.PriceIndex.canTrade(id) && core.game.ge.PriceIndex.getValue(id) > platform.market.GuideGuard.ceiling(id) }
            .map { (id, store) -> "${name(id)}: guide ${core.game.ge.PriceIndex.getValue(id)}, store price $store, value chain floor ${platform.market.ValueChain.floor(id)}" }
        assertEquals(emptyList<String>(), over.take(40), "${over.size} shop goods have a guide over their store price")
        assertEquals(1, core.game.ge.PriceIndex.getValue(Items.NEEDLE_1733))
        // the Teleporter's Tabs (no NPC, nothing opens it) is no shop: a tablet keeps its exchange price
        assertEquals(false, Classes.isShopItem(Items.VARROCK_TELEPORT_8007))
        assertEquals(true, core.game.ge.PriceIndex.getValue(Items.VARROCK_TELEPORT_8007) >= 100, "a Varrock teleport's guide fell to ${core.game.ge.PriceIndex.getValue(Items.VARROCK_TELEPORT_8007)}")
        // a guide left far under the item's value (a tablet's held at a wrong store price of 1) comes back to the value
        GEDB.run { it.createStatement().executeUpdate("UPDATE price_index SET value = 1, total_value = 1000 WHERE item_id = ${Items.VARROCK_TELEPORT_8007}") }
        BotMarket.correctOutliers()
        assertEquals(ItemDefinition.forId(Items.VARROCK_TELEPORT_8007).value, core.game.ge.PriceIndex.getValue(Items.VARROCK_TELEPORT_8007))
        assertEquals(1, platform.market.GuideGuard.bounded(Items.NEEDLE_1733, 1, 5), "a trade lifted a needle's guide over its store price")
    }

    @Test fun noShopSellsUnderWhatAShopOrAlchemyPays() {
        val loops = ArrayList<String>()
        val general = open.first { it.general }
        for (shop in open) for ((slot, si) in shop.stock.withIndex()) {
            if (si.itemId in Shop.fixedPriceItems || si.amount < 1) continue
            val d = ItemDefinition.forId(si.itemId) ?: continue
            val price = sells(shop, slot).takeIf { it > 0 } ?: continue
            // what a shop stocking it pays for the one just bought there, and what a general store pays
            val pays = max(open.filter { it.getStockSlot(si.itemId) >= 0 }.maxOf { s -> s.getGPSell(Item(si.itemId, 1), s.stock[s.getStockSlot(si.itemId)].amount, 0) },
                general.getGPSell(Item(si.itemId, 1), 0, 0))
            if (pays > price) loops.add("${name(si.itemId)} at ${shop.title}: sells $price, a shop pays $pays")
            if ((d.isTradeable || d.isAlchemizable) && d.getAlchemyValue(true) - nature > price) loops.add("${name(si.itemId)} at ${shop.title}: sells $price, alchs for ${d.getAlchemyValue(true)}")
        }
        assertEquals(emptyList<String>(), loops.distinct().take(40), "${loops.distinct().size} shop items sell under what a shop or alchemy pays")
    }
}
