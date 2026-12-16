package tests

import TestUtils
import content.skill.summoning.SummoningScroll
import content.area.feldip.BogrogPouchSwapper
import com.moandjiezana.toml.Toml
import content.skill.herblore.FinishedPotion
import content.skill.smithing.Bar
import content.skill.summoning.SummoningPouch
import core.cache.def.impl.ItemDefinition
import core.game.node.item.Item
import core.game.shops.Shops
import core.game.system.config.ServerConfigParser
import platform.scaling.Batching
import platform.scaling.Preset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import java.io.File
import kotlin.math.max

/**
 * The loop check (server/data/academy/presets.json, phase 2): batching adds no coin loop, a recipe whose inputs bought at fixed
 * prices sell for more once made. Inputs cost a coin shop's price when one stocks them, else the bots' 1.25x of the
 * value; a product pays the best of high alchemy (the most a shop pays) and the bots' 0.8x bid, times its batch. Loops the
 * unbatched world already has (the bots' 1.25x/0.8x spread against item values) are the market's, not batching's.
 * Every chain is walked one step past the batched product too (rule E6): bars to everything smithed, cast or
 * crafted from them and on to arrows, darts, bolts and crossbows, pouches to scrolls, and pouches back to Bogrog's shards.
 */
class LoopCheckTest {
    companion object { init { TestUtils.preTestSetup(); if (Shops.shopsById.isEmpty()) Shops().startup() } }

    private fun gains(conf: String): Map<String, Double> {
        val defs = ItemDefinition.getDefinitions().values.map { Triple(it, it.value, HashMap(it.handlers)) }
        try {
            Preset.apply(Toml().read(conf))
            platform.market.Values.apply()
            Batching.apply()
            val stocked = platform.market.Classes.shopPrice.keys // coin shops a player can open
            fun cost(i: Item) = i.amount * ItemDefinition.forId(i.id).value * (if (i.id in stocked) 1.0 else 1.25)
            fun pays(id: Int) = ItemDefinition.forId(id).let { max(it.getAlchemyValue(true).toDouble(), 0.8 * it.value) }
            val recipes = Bar.values().map { it.name to (it.ores.toList() to it.product.id) } +
                SummoningPouch.values().map { it.name to (it.items.toList() to it.pouchId) } +
                FinishedPotion.values().map { it.name to (listOf(it.unfinished, it.ingredient) to Batching.dose(it.potion.id)) }
            // a recipe's coin gain per action; above 0 it is a loop
            return recipes.associate { (name, r) -> name to Batching.per(r.second) * pays(r.second) - r.first.sumOf { cost(it) } } +
                Batching.chain.associate { s -> "made ${s.name}" to s.made * pays(s.product) - s.inputs.sumOf { cost(it) } }
        } finally {
            for ((d, v, h) in defs) { d.value = v; d.handlers.clear(); d.handlers.putAll(h) }
            platform.market.Classes.valuesChanged() // the shop prices worked out from this preset's values go with them
            Preset.apply(ServerConfigParser.tomlData!!)
        }
    }

    @Test fun batchingAddsNoCoinLoop() {
        val unbatched = gains("[world]\npreset = \"express\"\nbatch = 1")
        val batched = gains("[world]\npreset = \"express\"")
        // a step's products are worth at least 1 coin each and prices are whole coins: that much slack per unit handled
        val slack = Batching.chain.associate { s -> "made ${s.name}" to 2.0 * (s.made + s.inputs.sumOf { it.amount }) }
        val worse = batched.filter { (name, gain) -> gain > max(0.0, unbatched[name]!!) + (slack[name] ?: 1.0) }.map { (n, g) -> "$n +${g.toInt()}" }
        assertEquals(emptyList<String>(), worse)
    }

    @Test fun whatIsMadeFromBatchedGoodsIsPricedWithThem() {
        fun values(conf: String): List<Int> {
            val defs = ItemDefinition.getDefinitions().values.map { Triple(it, it.value, HashMap(it.handlers)) }
            try {
                Preset.apply(Toml().read(conf))
                platform.market.Values.apply()
                Batching.apply()
                return listOf(org.rs09.consts.Items.RUNITE_BAR_2363, org.rs09.consts.Items.RUNE_2H_SWORD_1319, org.rs09.consts.Items.STEEL_OF_LEGENDS_SCROLL_12825)
                    .map { ItemDefinition.forId(it).value }
            } finally {
                for ((d, v, h) in defs) { d.value = v; d.handlers.clear(); d.handlers.putAll(h) }
            platform.market.Classes.valuesChanged() // the shop prices worked out from this preset's values go with them
                Preset.apply(ServerConfigParser.tomlData!!)
            }
        }
        val (bar, sword, scroll) = values("[world]\npreset = \"express\"\nbatch = 1")
        // a rune 2h is three bars and worth less than they cost from the bots, so it goes with them; so do a pouch's scrolls
        assertEquals(listOf(bar / 5, sword / 5, scroll / 5), values("[world]\npreset = \"express\""))
        assertTrue(org.rs09.consts.Items.RUNE_2H_SWORD_1319 in Batching.priced) // the bots' guide is capped at it (BotMarket.capped)
    }

    /**
     * The bots sell without limit, so nothing they sell high-alchs for more than it costs with a nature rune, at the
     * item's own guide or at any guide down to 1 (a guide falls with trade); and no coin shop sells an item for less than a
     * shop pays for it (a general store low alchemy, a shop that buys its own stock at high alchemy).
     */
    @Test fun nothingTheBotsOrAShopSellsAlchsOrSellsBackForMore() {
        val defs = ItemDefinition.getDefinitions().values.map { Triple(it, it.value, HashMap(it.handlers)) }
        val db = File("loop_check_alch.db").also { it.delete() }
        core.game.ge.GEDB.init(db.path)
        try {
            Preset.apply(Toml().read("[world]\npreset = \"express\""))
            platform.market.Values.apply()
            Batching.apply()
            val bots = platform.market.BotMarket
            val nature = minOf(bots.ask(Items.NATURE_RUNE_561), platform.market.Classes.shopPrice[Items.NATURE_RUNE_561] ?: Int.MAX_VALUE).toLong()
            val loops = ArrayList<String>()
            for (d in ItemDefinition.getDefinitions().values) {
                if (!d.isUnnoted || !d.isTradeable || d.id == Items.COINS_995) continue
                for (guide in listOf(maxOf(1, d.value), 1)) {
                    if (bots.cls(d.id, guide, true) == platform.market.Classes.Kind.NEVER) continue
                    val gain = d.getAlchemyValue(true) - nature - bots.ask(d.id, guide, true)
                    if (gain > 0) { loops.add("${d.name} (${d.id}) at guide $guide: +$gain"); break }
                }
            }
            assertEquals(emptyList<String>(), loops.take(40), "${loops.size} items alch for more than the bots' ask and a nature rune")
            val resold = ArrayList<String>()
            val open = Shops.shopsById.filter { (id, s) -> s.currency == Items.COINS_995 && id !in platform.market.Classes.UNOPENED_SHOPS }
            val general = open.values.first { it.general } // any general store: one it does not stock, it buys at its base rate
            for (shop in open.values) {
                for (si in shop.stock) {
                    val d = ItemDefinition.forId(si.itemId) ?: continue
                    if (si.itemId in core.game.shops.Shop.fixedPriceItems) continue // the same price both ways
                    val price = maxOf(1, d.cost) // the least it sells one for: its store price, at full stock
                    // what this shop pays for the one just bought from it, and what a general store pays
                    val pays = maxOf(shop.getGPSell(Item(si.itemId, 1), si.amount, si.amount - 1), general.getGPSell(Item(si.itemId, 1), 0, 0))
                    if (pays > price) resold.add("${d.name} (${d.id}) at ${shop.title}: sells $price, a shop pays $pays")
                }
            }
            assertEquals(emptyList<String>(), resold.distinct().take(40), "${resold.distinct().size} shop items sell back for more")
        } finally {
            for ((d, v, h) in defs) { d.value = v; d.handlers.clear(); d.handlers.putAll(h) }
            platform.market.Classes.valuesChanged()
            Preset.apply(ServerConfigParser.tomlData!!)
            db.delete()
        }
    }

    /**
     * The diary shop perk (13.33% off buys, 13.33% onto sales) never loops: for every tradeable item, the most any coin
     * shop pays for one with the perk is no more than the least any coin shop anywhere sells one for with it, at full stock
     * (a general store resells what it is sold at the item's store price). Buying on Karamja and selling in Varrock included.
     */
    @Test fun noCoinShopPaysMoreThanTheCheapestDiscountedBuy() {
        for (preset in listOf("express", "authentic")) {
            val defs = ItemDefinition.getDefinitions().values.map { Triple(it, it.value, HashMap(it.handlers)) }
            try {
                Preset.apply(Toml().read("[world]\npreset = \"$preset\""))
                platform.market.Values.apply()
                Batching.apply()
                platform.market.Classes.valuesChanged()
                val open = Shops.shopsById.filter { (id, s) -> s.currency == Items.COINS_995 && id !in platform.market.Classes.UNOPENED_SHOPS }.values
                val fixed = core.game.shops.Shop.fixedPriceItems
                val cheapest = HashMap<Int, Int>()
                val stockedBy = HashMap<Int, MutableList<Pair<core.game.shops.Shop, Int>>>()
                for (shop in open) for (si in shop.stock) {
                    cheapest[si.itemId] = minOf(cheapest[si.itemId] ?: Int.MAX_VALUE, fixed[si.itemId] ?: maxOf(1, ItemDefinition.forId(si.itemId).cost))
                    stockedBy.getOrPut(si.itemId) { ArrayList() }.add(shop to si.amount)
                }
                val generals = open.filter { it.general }.map { it to 0 } // they buy anything, at their rate for no stock
                val loops = ArrayList<String>()
                for (d in ItemDefinition.getDefinitions().values) {
                    if (!d.isUnnoted || !d.isTradeable || d.id == Items.COINS_995) continue
                    val buy = content.diary.DiaryPerks.shopPrice(cheapest[d.id] ?: fixed[d.id] ?: maxOf(1, d.cost), true)
                    for ((shop, stock) in stockedBy[d.id].orEmpty() + generals) {
                        val pays = shop.pays(d.id, fixed[d.id] ?: shop.getGPSell(Item(d.id, 1), stock, 0), true)
                        if (pays > buy) { loops.add("${d.name} (${d.id}) at ${shop.title}: pays $pays, bought for $buy"); break }
                    }
                }
                assertEquals(emptyList<String>(), loops.take(40), "$preset: ${loops.size} items sell for more than they can be bought for")
            } finally {
                for ((d, v, h) in defs) { d.value = v; d.handlers.clear(); d.handlers.putAll(h) }
                platform.market.Classes.valuesChanged()
                Preset.apply(ServerConfigParser.tomlData!!)
            }
        }
    }

    /**
     * The exchange's bots never pay more for an item, less the exchange's tax, than a coin shop sells it for with the diary
     * discount: buying out a shop to sell to the bots never pays.
     */
    @Test fun noShopSellsForLessThanTheBotsPayOnTheExchange() {
        val db = File("loop_check_shop_bid.db").also { it.delete() }
        core.game.ge.GEDB.init(db.path)
        try {
            for (preset in listOf("express", "authentic")) {
                val defs = ItemDefinition.getDefinitions().values.map { Triple(it, it.value, HashMap(it.handlers)) }
                try {
                    Preset.apply(Toml().read("[world]\npreset = \"$preset\""))
                    platform.market.Values.apply()
                    Batching.apply()
                    platform.market.Classes.valuesChanged()
                    val kept = 1 - Preset.double("ge_tax")
                    val loops = platform.market.Classes.shopPrice.mapNotNull { (id, price) ->
                        val buy = content.diary.DiaryPerks.shopPrice(price, true)
                        val paid = platform.market.BotMarket.bid(id) * kept
                        if (paid > buy) "${ItemDefinition.forId(id).name} ($id): bought for $buy, the bots pay $paid" else null
                    }
                    assertEquals(emptyList<String>(), loops.take(40), "$preset: ${loops.size} shop items sell to the bots for more")
                } finally {
                    for ((d, v, h) in defs) { d.value = v; d.handlers.clear(); d.handlers.putAll(h) }
                    platform.market.Classes.valuesChanged()
                    Preset.apply(ServerConfigParser.tomlData!!)
                }
            }
        } finally { db.delete() }
    }

    /**
     * No coin shop sells an item, at its cheapest (full stock, with the diary discount), for less than high alchemy pays
     * for it less a nature rune: buying out a shop and alching it never pays.
     */
    @Test fun nothingAShopSellsHighAlchsForMoreThanItCosts() {
        val db = File("loop_check_shop_alch.db").also { it.delete() }
        core.game.ge.GEDB.init(db.path)
        for (preset in listOf("express", "authentic")) {
            val defs = ItemDefinition.getDefinitions().values.map { Triple(it, it.value, HashMap(it.handlers)) }
            try {
                Preset.apply(Toml().read("[world]\npreset = \"$preset\""))
                platform.market.Values.apply()
                Batching.apply()
                platform.market.Classes.valuesChanged()
                val nature = minOf(platform.market.BotMarket.ask(Items.NATURE_RUNE_561), platform.market.Classes.shopPrice[Items.NATURE_RUNE_561] ?: Int.MAX_VALUE)
                val open = Shops.shopsById.filter { (id, s) -> s.currency == Items.COINS_995 && id !in platform.market.Classes.UNOPENED_SHOPS }.values
                val loops = ArrayList<String>()
                // a buyer wearing Varrock armour 1 in Varrock: the diary's discount on every price
                val p = TestUtils.getMockPlayer("shop-alch-$preset")
                p.equipment.replace(Item(core.game.node.entity.player.link.diary.DiaryType.VARROCK.rewards[0][0].id), core.game.container.impl.EquipmentContainer.SLOT_CHEST)
                p.location = core.game.world.map.Location(3229, 3437, 0)
                assertTrue(content.diary.DiaryPerks.shopPerk(p))
                for (shop in open) for ((slot, si) in shop.stock.withIndex()) {
                    val d = ItemDefinition.forId(si.itemId) ?: continue
                    if (!d.isTradeable && !d.isAlchemizable) continue // the spell refuses it
                    p.setAttribute("shop-cont", shop.getContainer(p))
                    val buy = shop.getBuyPrice(p, slot).amount
                    val gain = d.getAlchemyValue(true) - nature - buy
                    if (gain > 0) loops.add("${d.name} (${d.id}) at ${shop.title}: costs $buy, alchs for ${d.getAlchemyValue(true)}")
                }
                assertEquals(emptyList<String>(), loops.distinct().take(40), "$preset: ${loops.distinct().size} shop items alch for more than they cost")
            } finally {
                for ((d, v, h) in defs) { d.value = v; d.handlers.clear(); d.handlers.putAll(h) }
                platform.market.Classes.valuesChanged()
                Preset.apply(ServerConfigParser.tomlData!!)
            }
        }
        db.delete()
    }

    /** Varrock armour 1 worn in Horvik's shop: buying a mithril platebody and selling it back gains nothing. */
    @Test fun horvikMithrilPlatebodyLoopGainsNothing() {
        val defs = ItemDefinition.getDefinitions().values.map { Triple(it, it.value, HashMap(it.handlers)) }
        try {
            Preset.apply(Toml().read("[world]\npreset = \"express\""))
            platform.market.Values.apply()
            Batching.apply()
            platform.market.Classes.valuesChanged()
            val horvik = Shops.shopsById.values.first { it.title == "Horvik's Armour Shop" && it.stock.any { s -> s.itemId == Items.MITHRIL_PLATEBODY_1121 } }
            val p = TestUtils.getMockPlayer("horvik-loop")
            p.equipment.replace(Item(core.game.node.entity.player.link.diary.DiaryType.VARROCK.rewards[0][0].id), core.game.container.impl.EquipmentContainer.SLOT_CHEST)
            p.location = core.game.world.map.Location(3229, 3437, 0)
            assertTrue(content.diary.DiaryPerks.shopPerk(p))
            horvik.openFor(p)
            p.inventory.add(Item(Items.COINS_995, 1_000_000))
            val slot = horvik.getStockSlot(Items.MITHRIL_PLATEBODY_1121)
            repeat(5) {
                assertTrue(horvik.buy(p, slot, 1) is core.game.shops.Shop.TransactionStatus.Success)
                assertTrue(horvik.sell(p, p.inventory.getSlot(Item(Items.MITHRIL_PLATEBODY_1121)), 1) is core.game.shops.Shop.TransactionStatus.Success)
            }
            assertTrue(p.inventory.getAmount(Items.COINS_995) <= 1_000_000, "coins ${p.inventory.getAmount(Items.COINS_995)}")
        } finally {
            for ((d, v, h) in defs) { d.value = v; d.handlers.clear(); d.handlers.putAll(h) }
            platform.market.Classes.valuesChanged()
            Preset.apply(ServerConfigParser.tomlData!!)
        }
    }

    /** Spirit shards (a fixed price both ways) bought and sold back with the perk gain nothing either. */
    @Test fun spiritShardLoopGainsNothing() {
        val shop = TestUtils.getMockShop("Varrock General Store", true, false, Item(Items.SPIRIT_SHARDS_12183, 1000))
        val p = TestUtils.getMockPlayer("shard-loop")
        p.equipment.replace(Item(core.game.node.entity.player.link.diary.DiaryType.VARROCK.rewards[0][0].id), core.game.container.impl.EquipmentContainer.SLOT_CHEST)
        p.location = core.game.world.map.Location(3217, 3415, 0)
        shop.openFor(p)
        p.inventory.add(Item(Items.COINS_995, 100_000))
        repeat(3) {
            assertTrue(shop.buy(p, 0, 100) is core.game.shops.Shop.TransactionStatus.Success)
            assertTrue(shop.sell(p, p.inventory.getSlot(Item(Items.SPIRIT_SHARDS_12183)), 100) is core.game.shops.Shop.TransactionStatus.Success)
        }
        assertTrue(p.inventory.getAmount(Items.COINS_995) <= 100_000, "coins ${p.inventory.getAmount(Items.COINS_995)}")
    }

    @Test fun bogrogReturnsNoMoreShardsThanTheBatchCost() {
        fun back(preset: String): List<Triple<SummoningPouch, Double, Double>> = try {
            Preset.apply(Toml().read("[world]\npreset = \"$preset\""))
            SummoningPouch.values().map { p ->
                val scroll = SummoningScroll.values().firstOrNull { it.pouch == p.pouchId }?.let { 10 * BogrogPouchSwapper.getValue(it.itemId) } ?: 0.0
                Triple(p, Batching.per(p.pouchId) * BogrogPouchSwapper.getValue(p.pouchId), Batching.per(p.pouchId) * scroll)
            }
        } finally { Preset.apply(ServerConfigParser.tomlData!!) }
        // one set of shards makes a batch of pouches: all of them swapped back, as pouches or as scrolls, return 70% at most
        for ((p, pouches, scrolls) in back("express")) {
            val shards = p.items.last().amount
            assertTrue(pouches <= shards * 0.7 + 1e-9 && scrolls <= shards * 0.7 + 1e-9, "${p.name}: $shards shards in, $pouches or $scrolls back")
        }
        for ((p, pouches, _) in back("authentic")) assertEquals(Math.ceil(p.items.last().amount * 0.7), pouches, p.name) // 2009's
    }

    /**
     * OSRS's dragon bolts (content.item.DragonBolts) bought from the bots and feathered, tipped or enchanted (runes left
     * out, which only add to the cost) sell for no more than they cost, at this world's item values: the bots sell them
     * as earned gear (rule E1).
     */
    @Test fun dragonBoltsAddNoCoinLoop() {
        val defs = ItemDefinition.getDefinitions().values.map { it to it.value }
        try {
            Preset.apply(Toml().read("[world]\npreset = \"express\""))
            platform.market.Values.apply()
            fun cost(id: Int) = ItemDefinition.forId(id).value *
                if (platform.market.Classes.kind(id) == platform.market.Classes.Kind.EARNED) platform.market.BotMarket.PREMIUM else 1.25
            fun pays(id: Int) = ItemDefinition.forId(id).let { max(it.getAlchemyValue(true).toDouble(), 0.8 * it.value) }
            val bolts = content.item.DragonBolts
            val tips = listOf(45, 9187, 46, 9188, 9189, 9190, 9191, 9192, 9193, 9194)
            val steps = listOf("feathered" to (listOf(bolts.UNF, org.rs09.consts.Items.FEATHER_314) to bolts.BOLTS)) +
                tips.mapIndexed { i, tip -> "tipped with $tip" to (listOf(bolts.BOLTS, tip) to bolts.TIPPED[i]) } +
                bolts.TIPPED.mapIndexed { i, t -> "enchanted $t" to (listOf(t) to bolts.ENCHANTED[i]) }
            val loops = steps.map { (name, r) -> name to pays(r.second) - r.first.sumOf { cost(it) } }.filter { it.second > 0 }
            assertEquals(emptyList<Pair<String, Double>>(), loops)
        } finally {
            for ((d, v) in defs) d.value = v
            platform.market.Classes.valuesChanged()
            Preset.apply(ServerConfigParser.tomlData!!)
        }
    }

    /**
     * What a step of fletching, cooking or bolt enchanting makes a batch of at full price (Batching.gathered), and the
     * blessed spirit shield, pay out (the bots' bid less the tax, or high alchemy) no more than their inputs cost a
     * player (a coin shop's price, else the bots' ask) on Express: ten onyx bolts enchanted make fifty, and at their
     * value the bots paid many times what went in (runes left out, which only add to the cost).
     */
    @Test fun batchedProcessingAndBlessingPayNoMoreThanTheirInputs() {
        val db = File("loop_check_processed.db").also { it.delete() }
        core.game.ge.GEDB.init(db.path)
        val ge = File("loop_check_processed_ge/").also { it.deleteRecursively() }
        val was = core.ServerConstants.GRAND_EXCHANGE_DATA_PATH
        core.ServerConstants.GRAND_EXCHANGE_DATA_PATH = ge.path + "/"
        val defs = ItemDefinition.getDefinitions().values.map { Triple(it, it.value, HashMap(it.handlers)) }
        try {
            Preset.apply(Toml().read("[world]\npreset = \"express\""))
            // GrandExchange.startup's steps: every guide at its value
            platform.market.Values.apply()
            Batching.apply()
            platform.market.Values.ensureGuides(); platform.market.Values.resetGuides()
            platform.market.Classes.valuesChanged()
            val bots = platform.market.BotMarket
            val batch = Batching.batch
            fun cost(id: Int) = minOf(platform.market.Classes.shopPrice[id] ?: Int.MAX_VALUE, if (bots.alwaysSells(id)) bots.ask(id) else Int.MAX_VALUE).toDouble()
            fun pays(id: Int) = maxOf(bots.bid(id).let { it - platform.market.CoinFlow.geTax(it, 1) }, ItemDefinition.forId(id).getAlchemyValue(true)).toDouble()
            val steps = ArrayList<Triple<String, List<Int>, Pair<Int, Int>>>() // inputs, one each, make (product, count)
            content.interfaces.BoltEnchantingInterface.Bolts.values().forEach { b ->
                steps.add(Triple("enchant ${b.name}", listOf(b.bolt), b.enchanted to batch))
                steps.add(Triple("enchant dragon ${b.name}", listOf(b.dragon), b.dragonEnchanted to batch))
            }
            content.skill.fletching.BoltCraftInfo.values().forEach { steps.add(Triple(it.name, listOf(it.unfinishedBoltItemId, Items.FEATHER_314), it.finishedItemId to batch)) }
            content.skill.fletching.GemBoltsCraftInfo.values().forEach { steps.add(Triple(it.name, listOf(it.untippedBoltItemId, it.tipItemId), it.tippedBoltItemId to batch)) }
            content.skill.fletching.ArrowCraftInfo.values().forEach { steps.add(Triple(it.name, listOf(it.tipItemId, Items.HEADLESS_ARROW_53), it.arrowItemId to batch)) }
            content.skill.cooking.CookableItems.values().filter { it.raw > 0 && it.cooked > 0 && !content.skill.cooking.CookableItems.inBowl(it.raw) && it != content.skill.cooking.CookableItems.SINEW }
                .forEach { steps.add(Triple("cook ${it.name}", listOf(it.raw), it.cooked to batch)) }
            steps.add(Triple("bless a spirit shield", listOf(Items.HOLY_ELIXIR_13754, Items.SPIRIT_SHIELD_13734), Items.BLESSED_SPIRIT_SHIELD_13736 to 1))
            val loops = steps.mapNotNull { (name, inputs, made) ->
                val spent = inputs.sumOf { cost(it) }
                val paid = made.second * pays(made.first)
                // alchemy pays at least 1 coin a unit: that much slack for a batch of things worth less
                if (spent < Int.MAX_VALUE && paid > spent + made.second) "$name: ${inputs.joinToString { "${ItemDefinition.forId(it).name} at ${cost(it).toInt()}" }} make ${made.second} ${ItemDefinition.forId(made.first).name}, paid ${paid.toInt()}" else null
            }
            assertEquals(emptyList<String>(), loops.take(40), "${loops.size} steps pay out more than their inputs cost")
        } finally {
            for ((d, v, h) in defs) { d.value = v; d.handlers.clear(); d.handlers.putAll(h) }
            platform.market.Classes.valuesChanged()
            Preset.apply(ServerConfigParser.tomlData!!)
            core.ServerConstants.GRAND_EXCHANGE_DATA_PATH = was
            db.delete(); ge.deleteRecursively()
        }
    }
}
