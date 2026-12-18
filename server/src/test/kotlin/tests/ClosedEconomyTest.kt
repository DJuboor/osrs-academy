package tests

import TestUtils
import content.skill.cooking.CookableItems
import content.skill.crafting.BattlestaffListener
import content.skill.crafting.Gems
import content.skill.crafting.GlassProduct
import content.skill.crafting.SpinningItem
import content.skill.crafting.TanningProduct
import content.skill.fletching.GemBoltsCraftInfo
import content.skill.fletching.LogCraftInfo
import content.skill.fletching.StringableCraftInfo
import content.skill.herblore.FinishedPotion
import content.skill.herblore.Herbs
import content.skill.herblore.UnfinishedPotion
import content.skill.magic.PlankType
import content.skill.magic.StringJewelleryItems
import content.skill.smithing.Bar
import core.ServerConstants
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.ge.GEItemSet
import core.game.ge.PriceIndex
import core.game.node.item.Item
import core.game.shops.Shops
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rs09.consts.Items
import platform.market.BotMarket
import platform.market.Classes
import platform.market.ClosedEconomyValues
import platform.market.Values
import java.io.File

/**
 * A closed economy (world.closed_economy_values, with shop_prices_from_value): coins come into the world only for what a player gathered, was dropped or was rewarded.
 * Nothing a player can BUY (from the exchange's bots or a coin shop a player can open) turns into coins for more than
 * it cost: not sold straight back, not alched, and not after being made into something else, whether the making is
 * free (ClosedEconomyValuesTest's turns) or a skill's recipe (here, from the skills' own tables). A recipe that would pay
 * is closed by a value in closed-economy-values.json, never by a line here: [ALLOWED] is empty and stays empty unless
 * the world's operator decides a recipe may pay.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class ClosedEconomyTest {
    companion object {
        private const val DB = "closed_economy_test.db"
        private const val GE = "closed_economy_ge/"
        /**
         * Recipes the operator has decided may pay, by how their label here begins. Runecrafting (2026-12-16): essence bought
         * and carried to an altar may come back as runes worth more; it takes the level and the walk.
         */
        private val ALLOWED = setOf("runecraft ")
        private fun allowed(what: String) = ALLOWED.any { what.startsWith(it) }
        init {
            TestUtils.preTestSetup(); ServerConstants.CLOSED_ECONOMY_VALUES = true; ServerConstants.SHOP_PRICES_FROM_VALUE = true
            ClassScanner.scanClasspath(); ClassScanner.loadPureInterfaces(); ClassScanner.loadSideEffectfulPlugins()
            if (Shops.shopsById.isEmpty()) Shops().startup()
            File(DB).delete(); GEDB.init(DB)
            File(GE).deleteRecursively(); ServerConstants.GRAND_EXCHANGE_DATA_PATH = GE
            Values.apply(); ClosedEconomyValues.apply(); content.skill.herblore.Overload.price()
            Values.ensureGuides(); Values.resetGuides(); ClosedEconomyValues.resetGuides(); BotMarket.correctOutliers()
            Classes.valuesChanged()
        }
        @AfterAll @JvmStatic fun cleanup() {
            File(DB).delete(); File(GE).deleteRecursively()
            ClosedEconomyValues.undo(); ServerConstants.CLOSED_ECONOMY_VALUES = false; ServerConstants.SHOP_PRICES_FROM_VALUE = false
        }
    }

    /** [back] is what the making hands back beside its product: the empty bucket, pot or jug. */
    private class Make(val what: String, val from: List<Pair<Int, Int>>, val to: List<Pair<Int, Int>>, val fee: Int = 0, val back: List<Pair<Int, Int>> = emptyList())

    private fun def(id: Int): ItemDefinition? = ItemDefinition.forId(id)
    private fun name(id: Int) = "${def(id)?.name} ($id)"
    private fun listed(id: Int) = def(id) != null && PriceIndex.canTrade(id)

    /** The least a player pays for one: the bots' ask when they sell it, a coin shop's price when one stocks it; null when neither does. */
    private fun cost(id: Int): Long? {
        val bots = if (listed(id) && BotMarket.alwaysSells(id)) BotMarket.ask(id).toLong() else null
        return listOfNotNull(bots, shopCost[id]).minOrNull()
    }

    /**
     * What each item costs at the cheapest coin shop a player can open that has it in stock, at full stock. (The
     * diary's discount in its own town is upstream's LoopCheckTest's to guard.)
     */
    private val shopCost: Map<Int, Long> by lazy {
        val p = TestUtils.getMockPlayer("closed-economy")
        val out = HashMap<Int, Long>()
        for ((id, shop) in Shops.shopsById) {
            if (shop.currency != Items.COINS_995 || id in Classes.UNOPENED_SHOPS) continue
            for ((slot, si) in shop.stock.withIndex()) {
                if (si.amount < 1 || def(si.itemId) == null) continue
                p.setAttribute("shop-cont", shop.getContainer(p))
                val buy = shop.getBuyPrice(p, slot).amount.toLong()
                if (buy > 0) out[si.itemId] = minOf(out[si.itemId] ?: buy, buy)
            }
        }
        out
    }

    private val nature by lazy { cost(Items.NATURE_RUNE_561)!! }

    /** The most coins one turns into: the bots' bid, or high alchemy less its nature rune. */
    private fun pays(id: Int): Long {
        val d = def(id) ?: return 0
        val bots = if (listed(id)) BotMarket.bid(id).toLong() else 0L
        val alch = if (d.isTradeable || d.isAlchemizable) d.getAlchemyValue(true) - nature else 0L
        return maxOf(bots, alch, 0L)
    }

    /**
     * The least one costs a player who buys: bought as it is ([cost]), or made by any recipe from inputs that are
     * themselves bought or made so, however many steps back, less what the empties it hands back sell for. A recipe
     * with several products (a set opened) makes none of them cheaper here; it is judged whole. A recipe that may pay
     * ([ALLOWED]) makes nothing cheaper either: its gain is its own.
     */
    private val least: Map<Int, Double> by lazy {
        val out = HashMap<Int, Double>()
        for (d in ItemDefinition.getDefinitions().values) if (d.isUnnoted) cost(d.id)?.let { out[d.id] = it.toDouble() }
        val all = recipes().filter { it.to.size == 1 && !allowed(it.what) }
        var moved = true; var rounds = 0
        while (moved && rounds++ < 50) {
            moved = false
            for (m in all) {
                val spent = m.from.sumOf { (id, n) -> (out[id] ?: return@sumOf Double.NaN) * n } + m.fee - m.back.sumOf { (id, n) -> pays(id) * n }
                if (spent.isNaN()) continue
                val (id, n) = m.to[0]
                val each = spent / n
                if (each < (out[id] ?: Double.MAX_VALUE) - 0.001) { out[id] = each; moved = true }
            }
        }
        assertTrue(rounds < 50, "the costs never settled: a recipe chain makes something from nothing")
        out
    }

    /** What the recipe gains with every input bought or made at its least cost; null when an input can't be had so. */
    private fun gain(m: Make): Long? {
        val spent = m.from.sumOf { (id, n) -> (least[id] ?: return null) * n } + m.fee
        return Math.floor((m.to + m.back).sumOf { (id, n) -> pays(id) * n } - spent + 0.0001).toLong()
    }

    private fun recipes(): List<Make> {
        val out = ArrayList<Make>()
        fun add(what: String, from: List<Pair<Int, Int>>, to: List<Pair<Int, Int>>, fee: Int = 0, back: List<Pair<Int, Int>> = emptyList()) { out.add(Make(what, from, to, fee, back)) }
        fun items(l: Iterable<Item>) = l.map { it.id to it.amount }
        // every recipe upstream's market reads (platform.market.Recipes: smithing, smelting, fletching, bolts, crafting,
        // cooking, Herblore, Summoning, enchanting, superheat...; it replaced Batching.chain), runes counted whole
        for (r in platform.market.Recipes.all) add("make ${r.name}", r.inputs.map { it.id to it.amount }, r.outputs.map { it.id to it.amount })
        for (b in Bar.values()) add("smelt ${b.name}", items(b.ores.toList()), listOf(b.product.id to 1))
        // Herblore
        for (h in Herbs.values()) add("clean ${h.name}", listOf(h.herb.id to 1), listOf(h.product.id to 1))
        for (u in UnfinishedPotion.values()) add("mix ${u.name} (unf)", listOf(u.base.id to 1, u.ingredient.id to 1), listOf(u.potion.id to 1))
        for (f in FinishedPotion.values()) add("mix ${f.name}", listOf(f.unfinished.id to 1, f.ingredient.id to 1), listOf(f.potion.id to 1))
        // Crafting
        for (g in Gems.values()) add("cut ${g.name}", listOf(g.uncut.id to 1), listOf(g.gem.id to 1))
        for (t in TanningProduct.values()) add("tan ${t.name}", listOf(t.item to 1), listOf(t.product to 1))
        for (s in SpinningItem.values()) add("spin ${s.name}", listOf(s.need to 1), listOf(s.product to 1))
        for (g in GlassProduct.values()) add("blow ${g.name}", listOf(Items.MOLTEN_GLASS_1775 to 1), listOf(g.producedItemId to g.amount))
        for (b in BattlestaffListener.BattlestaffProduct.values()) add("staff ${b.name}", listOf(b.requiredOrbItemId to 1, Items.BATTLESTAFF_1391 to 1), listOf(b.producedItemId to b.amountProduced))
        for (s in StringJewelleryItems.values()) add("string ${s.name}", listOf(s.unstrung to 1, Items.BALL_OF_WOOL_1759 to 1), listOf(s.strung to 1))
        // Fletching
        for (s in StringableCraftInfo.values()) add("string ${s.name}", listOf(s.unstrungItemId to 1, (if (s.isCrossbow) Items.CROSSBOW_STRING_9438 else Items.BOW_STRING_1777) to 1), listOf(s.strungItemId to 1))
        for (l in LogCraftInfo.values()) if (!l.name.contains("SHAFT")) add("fletch ${l.name}", listOf(l.logItemId to 1), listOf(l.finishedItemId to 1))
        for (g in GemBoltsCraftInfo.values()) add("tip ${g.name}", listOf(g.untippedBoltItemId to 1, g.tipItemId to 1), listOf(g.tippedBoltItemId to 1))
        // Cooking, planks
        for (c in CookableItems.values()) add("cook ${c.name}", listOf(c.raw to 1), listOf(c.cooked to 1))
        for (p in PlankType.values()) add("plank ${p.name}", listOf(p.log.id to 1), listOf(p.plank.id to 1), p.price * 10 / 7) // the sawmill's fee; the Lunar spell's is 70% of it and its runes cost more than the rest
        // The exchange's clerks swap a set and its pieces for nothing
        for (s in GEItemSet.values()) {
            if (s.itemId < 0) continue
            add("open ${s.name}", listOf(s.itemId to 1), s.components.map { it to 1 })
            add("box ${s.name}", s.components.map { it to 1 }, listOf(s.itemId to 1))
        }
        // The turns that take no skill at all (ClosedEconomyValuesTest judges each alone; here they join the chains)
        for (set in content.item.BarrowsEquipment.getAllEquipmentSets()) {
            val d = content.item.BarrowsEquipment.getDefinition(set.first()) ?: continue
            add("mend ${d.repairedId}", listOf(d.brokenId to 1), listOf(d.repairedId to 1), d.baseRepairCost)
        }
        val restored = setOf(content.data.ChargedItem.AMULET_OF_GLORY, content.data.ChargedItem.SKILLS_NECKLACE, content.data.ChargedItem.COMBAT_BRACELET)
        for (c in content.data.ChargedItem.values()) for (a in c.ids) for (b in c.ids) {
            if (a == b) continue
            val down = (content.data.ChargedItem.getCharge(a) ?: 0) > (content.data.ChargedItem.getCharge(b) ?: 0)
            if (down || c in restored) add("charges $a", listOf(a to 1), listOf(b to 1))
        }
        for ((a, b) in listOf(1637 to 2550, 1656 to 3853, 1694 to 1727, 11072 to 11074, 1639 to 2552, 1658 to 5521, 1696 to 1729,
            11076 to 11079, 1641 to 2568, 1660 to 11194, 1698 to 1725, 11085 to 11088, 1643 to 2570, 1662 to 11090, 1700 to 1731,
            11092 to 11095, 1645 to 2572, 1664 to 11113, 1702 to 1704, 11115 to 11126, 6575 to 6583, 6577 to 11128, 6581 to 6585, 11130 to 11133))
            add("enchant $a", listOf(a to 1), listOf(b to 1))
        for (k in content.skill.cooking.CalquatDecant.calquatDrinks.values) {
            for ((i, keg) in listOf(k.oneDose, k.twoDose, k.threeDose, k.fourDose).withIndex()) add("pour $keg", listOf(keg to 1, Items.BEER_GLASS_1919 to i + 1), listOf(k.glass to i + 1))
            for ((i, keg) in listOf(k.oneMature, k.twoMature, k.threeMature, k.fourMature).withIndex()) add("pour $keg", listOf(keg to 1, Items.BEER_GLASS_1919 to i + 1), listOf(k.matureGlass to i + 1))
        }
        add("bless", listOf(13754 to 1, 13734 to 1), listOf(13736 to 1))
        add("split 2kg", listOf(6981 to 1), listOf(6979 to 4))
        for ((a, b) in listOf(229 to 227, 1925 to 1929, 1935 to 1937, 1923 to 1921)) add("fill $a", listOf(a to 1), listOf(b to 1))
        // Pieces put together by hand
        add("godsword blade", listOf(11710 to 1, 11712 to 1, 11714 to 1), listOf(11690 to 1))
        for ((hilt, sword) in listOf(11702 to 11694, 11704 to 11696, 11706 to 11698, 11708 to 11700)) add("godsword $sword", listOf(11690 to 1, hilt to 1), listOf(sword to 1))
        add("dragon sq shield", listOf(2366 to 1, 2368 to 1), listOf(1187 to 1))
        add("dragonfire shield", listOf(11286 to 1, 1540 to 1), listOf(11284 to 1))
        for ((sigil, shield) in listOf(13746 to 13738, 13748 to 13740, 13750 to 13742, 13752 to 13744)) add("spirit shield $shield", listOf(13736 to 1, sigil to 1), listOf(shield to 1))
        add("crystal key", listOf(985 to 1, 987 to 1), listOf(989 to 1))
        add("dragon platebody", listOf(14472 to 1, 14474 to 1, 14476 to 1), listOf(14479 to 1))
        // ---- the second pass (2026-12-16): the makings outside the skills' main tables ----
        // What a filled container leaves behind once its filling is used
        val empties = mapOf(Items.BUCKET_OF_WATER_1929 to Items.BUCKET_1925, Items.BOWL_OF_WATER_1921 to Items.BOWL_1923, Items.JUG_OF_WATER_1937 to Items.JUG_1935,
            Items.COMPOST_6032 to Items.BUCKET_1925, Items.FRIED_MUSHROOMS_7082 to Items.BOWL_1923, Items.BUCKET_OF_MILK_1927 to Items.BUCKET_1925)
        fun mixBack(vararg ids: Int): List<Pair<Int, Int>> = ids.toList().filter { it == Items.BUCKET_OF_WATER_1929 || it == Items.COMPOST_6032 || it == Items.FRIED_MUSHROOMS_7082 }.map { empties[it]!! to 1 } // MixScript.containerIngredient
        // Cooking: pies, pizzas, stews, toppings, potatoes, dough, the churn, fruit under a knife
        for (p in content.skill.cooking.PieListener.PieProduct.values()) add("pie ${p.name}", listOf(p.base to 1, p.added to 1), listOf(p.product to 1), 0, mixBack(p.base, p.added))
        for (p in content.skill.cooking.PizzaListener.PizzaProduct.values()) add("pizza ${p.name}", listOf(p.base to 1, p.added to 1), listOf(p.product to 1), 0, mixBack(p.base, p.added))
        for (p in content.skill.cooking.StewListener.StewProduct.values()) add("stew ${p.name}", listOf(p.base to 1, p.added to 1), listOf(p.product to 1), 0, mixBack(p.base, p.added))
        for (p in content.skill.cooking.ToppingListener.ToppingProduct.values()) add("topping ${p.name}", listOf(p.base to 1, p.added to 1), listOf(p.product to 1), 0, mixBack(p.base, p.added))
        for (p in content.skill.cooking.PotatoListener.PotatoProduct.values()) add("potato ${p.name}", listOf(Items.POTATO_WITH_BUTTER_6703 to 1, p.added to 1), listOf(p.product to 1))
        add("potato with butter", listOf(Items.BAKED_POTATO_6701 to 1, Items.PAT_OF_BUTTER_6697 to 1), listOf(Items.POTATO_WITH_BUTTER_6703 to 1))
        add("pie shell", listOf(Items.PIE_DISH_2313 to 1, Items.PASTRY_DOUGH_1953 to 1), listOf(Items.PIE_SHELL_2315 to 1))
        add("curry (spice)", listOf(Items.UNCOOKED_STEW_2001 to 1, Items.SPICE_2007 to 1), listOf(Items.UNCOOKED_CURRY_2009 to 1))
        add("curry (leaves)", listOf(Items.UNCOOKED_STEW_2001 to 1, Items.CURRY_LEAF_5970 to 3), listOf(Items.UNCOOKED_CURRY_2009 to 1))
        for (water in listOf(Items.BUCKET_OF_WATER_1929, Items.BOWL_OF_WATER_1921, Items.JUG_OF_WATER_1937)) {
            for (dough in listOf(Items.BREAD_DOUGH_2307, Items.PASTRY_DOUGH_1953, Items.PIZZA_BASE_2283, Items.PITTA_DOUGH_1863)) // DoughMakingListener
                add("dough $dough with $water", listOf(Items.POT_OF_FLOUR_1933 to 1, water to 1), listOf(dough to 1), 0, listOf(Items.EMPTY_POT_1931 to 1, empties[water]!! to 1))
            add("soften clay with $water", listOf(Items.CLAY_434 to 1, water to 1), listOf(Items.SOFT_CLAY_1761 to 1), 0, listOf(empties[water]!! to 1)) // SoftclayPlugin
        }
        for (d in content.skill.cooking.DairyProduct.values()) for (i in d.inputs)
            add("churn ${d.name} from ${i.id}", listOf(i.id to 1), listOf(d.product.id to 1), 0, if (i.id == Items.BUCKET_OF_MILK_1927) listOf(Items.BUCKET_1925 to 1) else emptyList())
        for (f in content.item.FruitCuttingListener.Fruit.values()) {
            if (f.chunk > 0) add("chunk ${f.name}", listOf(f.fruit to 1), listOf(f.chunk to 1))
            add("slice ${f.name}", listOf(f.fruit to 1), listOf(f.slice.id to f.slice.amount))
        }
        // Filled at any tap: every vessel the game fills
        for (v in content.item.WaterSourceListener.WaterVessel.values()) for (i in v.inputs) add("fill $i", listOf(i to 1), listOf(v.output to 1))
        // Crafting: pottery, leather, hides, snakeskin, lanterns, spiky vambraces
        for (p in content.skill.crafting.PotteryItem.values()) {
            add("shape ${p.name}", listOf(Items.SOFT_CLAY_1761 to 1), listOf(p.unfinished.id to 1))
            add("fire ${p.name}", listOf(p.unfinished.id to 1), listOf(p.product.id to 1))
        }
        for (d in content.skill.crafting.LeatherCrafting.DragonHide.values()) add("dhide ${d.name}", listOf(d.leather to d.amount), listOf(d.product to 1))
        for (d in content.skill.crafting.LeatherCrafting.SoftLeather.values()) add("leather ${d.name}", listOf(Items.LEATHER_1741 to 1), listOf(d.product.id to 1))
        for (d in content.skill.crafting.SnakeSkin.values()) add("snakeskin ${d.name}", listOf(Items.SNAKESKIN_6289 to d.requiredAmount), listOf(d.product.id to 1))
        add("candle lantern", listOf(4527 to 1, Items.CANDLE_36 to 1), listOf(4529 to 1)) // LanternCrafting
        add("black candle lantern", listOf(4527 to 1, Items.BLACK_CANDLE_38 to 1), listOf(4532 to 1))
        add("oil lantern", listOf(4525 to 1, 4540 to 1), listOf(4535 to 1))
        add("bullseye lantern", listOf(4544 to 1, 4542 to 1), listOf(4546 to 1))
        add("sapphire lantern", listOf(4544 to 1, Items.SAPPHIRE_1607 to 1), listOf(4700 to 1))
        for ((vamb, spiky) in listOf(Items.LEATHER_VAMBRACES_1063 to Items.SPIKY_VAMBRACES_10077, Items.GREEN_DHIDE_VAMB_1065 to Items.GREEN_SPIKY_VAMBS_10079, Items.BLUE_DHIDE_VAMB_2487 to Items.BLUE_SPIKY_VAMBS_10081,
            Items.RED_DHIDE_VAMB_2489 to Items.RED_SPIKY_VAMBS_10083, Items.BLACK_DHIDE_VAMB_2491 to Items.BLACK_SPIKY_VAMBS_10085)) add("spiky $spiky", listOf(vamb to 1, Items.KEBBIT_CLAWS_10113 to 1), listOf(spiky to 1))
        // Fletching: shafts (15 a log), kebbit bolts, the grapple
        add("fletch ARROW_SHAFT", listOf(Items.LOGS_1511 to 1), listOf(Items.ARROW_SHAFT_52 to 15))
        add("fletch OGRE_ARROW_SHAFT", listOf(Items.ACHEY_TREE_LOGS_2862 to 1), listOf(Items.OGRE_ARROW_SHAFT_2864 to 6))
        for (b in content.skill.fletching.KebbitBoltListener.HuntingBolt.values()) add("bolts ${b.name}", listOf(b.spike to 1), listOf(b.bolts to content.skill.fletching.KebbitBoltListener.PER_SPIKE))
        add("mith grapple", listOf(Items.MITHRIL_BOLTS_9142 to 1, Items.MITH_GRAPPLE_TIP_9416 to 1), listOf(Items.MITH_GRAPPLE_9418 to 1))
        add("mith grapple roped", listOf(Items.MITH_GRAPPLE_9418 to 1, Items.ROPE_954 to 1), listOf(Items.MITH_GRAPPLE_9419 to 1))
        // Herblore's side tables
        for (g in content.skill.herblore.GrindingItem.values()) for (i in g.items) add("grind ${g.name} from ${i.id}", listOf(i.id to i.amount), listOf(g.product.id to g.product.amount))
        for (t in content.skill.herblore.Tars.values()) add("tar ${t.name}", listOf(t.ingredient.id to 1, Items.SWAMP_TAR_1939 to 15), listOf(t.tar.id to 15))
        for (b in content.skill.herblore.BarbarianPotion.values()) {
            add("barbarian ${b.name} caviar", listOf(b.getItem() to 1, Items.CAVIAR_11326 to 1), listOf(b.getProduct() to 1))
            if (b.isBoth()) add("barbarian ${b.name} roe", listOf(b.getItem() to 1, Items.ROE_11324 to 1), listOf(b.getProduct() to 1))
        }
        // Magic and Construction: tablets at a lectern, orbs at an obelisk (a staff stands in for the elemental runes), flatpacks
        val elemental = setOf(Items.AIR_RUNE_556, Items.WATER_RUNE_555, Items.EARTH_RUNE_557, Items.FIRE_RUNE_554)
        for (t in content.skill.construction.LecternPlugin.TeleTabButton.values()) add("tablet ${t.name}", items(t.requiredItems).filter { it.first !in elemental }, listOf(t.tabItem.id to 1))
        for (orb in listOf(Items.WATER_ORB_571, Items.EARTH_ORB_575, Items.FIRE_ORB_569, Items.AIR_ORB_573)) add("charge orb $orb", listOf(Items.UNPOWERED_ORB_567 to 1, Items.COSMIC_RUNE_564 to 3), listOf(orb to 1))
        for (d in content.skill.construction.Decoration.values()) if (d.flatpackItemID != -1)
            add("flatpack ${d.name}", items(d.items.toList()) + (if (d.nailAmount > 0) listOf(Items.BRONZE_NAILS_4819 to d.nailAmount) else emptyList()), listOf(d.flatpackItemID to 1))
        // Made for a fee: Aggie's dyes, the Fancy Dress shop's furs, the splitbark wizard
        add("dye red", listOf(Items.REDBERRIES_1951 to 3), listOf(Items.RED_DYE_1763 to 1), 5)
        add("dye yellow", listOf(Items.ONION_1957 to 2), listOf(Items.YELLOW_DYE_1765 to 1), 5)
        add("dye blue", listOf(Items.WOAD_LEAF_1793 to 2), listOf(Items.BLUE_DYE_1767 to 1), 5)
        for (f in content.interfaces.FurClothingInterface.FUR_CLOTHING.values()) add("fur ${f.name}", listOf(f.requiredFur.id to f.requiredFur.amount), listOf(f.product.id to 1), f.price)
        for (s in content.area.wiztower.SplitbarkWizardDialogue.SplitBark.values()) add("splitbark ${s.name}", listOf(Items.BARK_3239 to s.amt, Items.FINE_CLOTH_3470 to s.amt), listOf(s.itemId to 1), s.cost)
        // The impling jar: anchovy oil and a flower make repellent, repellent and a butterfly jar make the jar (ImpJarCreatePlugin)
        for (flower in (2460..2476 step 2) + listOf(6010, 6012)) add("imp repellent $flower", listOf(11264 to 1, flower to 1), listOf(Items.IMP_REPELLENT_11262 to 1))
        add("impling jar", listOf(Items.IMP_REPELLENT_11262 to 1, 10012 to 1), listOf(Items.IMPLING_JAR_11260 to 1))
        // ---- the third pass (2026-12-16) ----
        // The lamp oil still: a dose of swamp tar fills a lamp or lantern (ImpJarCreatePlugin)
        for ((empty, full) in listOf(4525 to 4522, 4535 to 4537, 4546 to 4548)) add("oil $empty", listOf(empty to 1, Items.SWAMP_TAR_1939 to 1), listOf(full to 1))
        // Coconuts (CoconutListener), snelms (SnelmCraftPlugin), limestone, glass from sand, studs, the loom, the clockmaker's bench
        add("open coconut", listOf(Items.COCONUT_5974 to 1), listOf(Items.COCONUT_5976 to 1))
        add("coconut milk", listOf(Items.COCONUT_5976 to 1, Items.VIAL_229 to 1), listOf(Items.COCONUT_MILK_5935 to 1), 0, listOf(Items.COCONUT_SHELL_5978 to 1))
        for ((shell, snelm) in listOf(3345 to 3327, 3355 to 3337, 3349 to 3331, 3359 to 3341, 3347 to 3329, 3357 to 3339, 3351 to 3333, 3361 to 3343, 3353 to 3335)) add("snelm $snelm", listOf(shell to 1), listOf(snelm to 1))
        add("limestone brick", listOf(3211 to 1), listOf(3420 to 1))
        add("molten glass", listOf(Items.SODA_ASH_1781 to 1, Items.BUCKET_OF_SAND_1783 to 1), listOf(Items.MOLTEN_GLASS_1775 to 1), 0, listOf(Items.BUCKET_1925 to 1))
        add("studded chaps", listOf(1095 to 1, 2370 to 1), listOf(1097 to 1))
        add("studded body", listOf(1129 to 1, 2370 to 1), listOf(1133 to 1))
        add("weave sack", listOf(5931 to 4), listOf(5418 to 1))
        add("weave basket", listOf(5933 to 6), listOf(5376 to 1))
        add("weave cloth", listOf(Items.BALL_OF_WOOL_1759 to 4), listOf(3224 to 1))
        add("clockwork", listOf(Items.STEEL_BAR_2353 to 1), listOf(Items.CLOCKWORK_8792 to 1))
        for (toy in listOf(7759, 7763, 7767, 7771)) add("toy $toy", listOf(Items.PLANK_960 to 1, Items.CLOCKWORK_8792 to 1), listOf(toy to 1))
        add("watch", listOf(Items.CLOCKWORK_8792 to 1, Items.STEEL_BAR_2353 to 1), listOf(2575 to 1))
        add("sextant", listOf(Items.STEEL_BAR_2353 to 1), listOf(2574 to 1))
        for (h in content.skill.crafting.HeraldicProduct.values()) add("heraldic ${h.name}", listOfNotNull(h.primaryMaterialId to 1, h.secondaryMaterialId?.let { it to 1 }), listOf(h.baseProductId to 1))
        // Pyre logs: a log and its doses of sacred oil (MorttonPyres), bought by the four-dose vial
        for ((log, pyre, doses) in listOf(Triple(1511, 3438, 2), Triple(1521, 3440, 2), Triple(1519, 3442, 3), Triple(1517, 3444, 3), Triple(1515, 3446, 4), Triple(1513, 3448, 4)))
            add("pyre $pyre", listOf(log to 4, 3430 to doses), listOf(pyre to 4))
        // Barbarian fish under a knife (FishCuttingPulse): half the cuts give roe or caviar, so two fish a roe (as upstream's
        // Conversions has it since 2026-12-17: four fish, two roe)
        add("cut leaping trout", listOf(11328 to 2), listOf(Items.ROE_11324 to 1), 0, listOf(Items.FISH_OFFCUTS_11334 to 1))
        add("cut leaping salmon", listOf(11330 to 2), listOf(Items.ROE_11324 to 1), 0, listOf(Items.FISH_OFFCUTS_11334 to 1))
        add("cut leaping sturgeon", listOf(11332 to 2), listOf(Items.CAVIAR_11326 to 1), 0, listOf(Items.FISH_OFFCUTS_11334 to 1))
        // More of the kitchen: cakes, skewers, melon, oomlie, wine, the super kebab, tea, the hangover cure
        add("uncooked cake", listOf(Items.EGG_1944 to 1, Items.BUCKET_OF_MILK_1927 to 1, Items.POT_OF_FLOUR_1933 to 1, Items.CAKE_TIN_1887 to 1), listOf(Items.UNCOOKED_CAKE_1889 to 1), 0, listOf(Items.EMPTY_POT_1931 to 1, Items.BUCKET_1925 to 1))
        add("chocolate cake (bar)", listOf(Items.CAKE_1891 to 1, Items.CHOCOLATE_BAR_1973 to 1), listOf(Items.CHOCOLATE_CAKE_1897 to 1))
        add("chocolate cake (dust)", listOf(Items.CAKE_1891 to 1, Items.CHOCOLATE_DUST_1975 to 1), listOf(Items.CHOCOLATE_CAKE_1897 to 1))
        for ((raw, skewered) in listOf(Items.RAW_CHOMPY_2876 to Items.SKEWERED_CHOMPY_7230, Items.RAW_RABBIT_3226 to Items.SKEWERED_RABBIT_7224, Items.RAW_BIRD_MEAT_9978 to Items.SKEWERED_BIRD_MEAT_9984, Items.RAW_BEAST_MEAT_9986 to Items.SKEWERED_BEAST_9992))
            add("skewer $raw", listOf(raw to 1, Items.IRON_SPIT_7225 to 1), listOf(skewered to 1))
        add("slice watermelon", listOf(Items.WATERMELON_5982 to 1), listOf(Items.WATERMELON_SLICE_5984 to 3))
        add("wrap oomlie", listOf(Items.RAW_OOMLIE_2337 to 1, Items.PALM_LEAF_2339 to 1), listOf(Items.WRAPPED_OOMLIE_2341 to 1))
        add("wine", listOf(Items.GRAPES_1987 to 1, Items.JUG_OF_WATER_1937 to 1), listOf(Items.JUG_OF_WINE_1993 to 1))
        for (kebab in listOf(Items.KEBAB_1971, Items.UGTHANKI_KEBAB_1883, Items.UGTHANKI_KEBAB_1885)) add("super kebab from $kebab", listOf(kebab to 1, Items.RED_HOT_SAUCE_4610 to 1), listOf(Items.SUPER_KEBAB_4608 to 1))
        add("cup of tea", listOf(Items.EMPTY_CUP_1980 to 1, Items.NETTLE_TEA_4239 to 1), listOf(Items.CUP_OF_TEA_4242 to 1), 0, listOf(Items.BOWL_1923 to 1))
        add("chocolatey milk", listOf(Items.BUCKET_OF_MILK_1927 to 1, Items.CHOCOLATE_DUST_1975 to 1), listOf(Items.CHOCOLATEY_MILK_1977 to 1))
        add("hangover cure", listOf(Items.CHOCOLATEY_MILK_1977 to 1, Items.SNAPE_GRASS_231 to 1), listOf(Items.HANGOVER_CURE_1504 to 1))
        add("toad's legs", listOf(2150 to 1), listOf(2152 to 1))
        // A mithril seed's flower, by the game's own odds in 1001 (MithrilSeedsListener), six thousand and six seeds at a time
        add("mithril seeds", listOf(Items.MITHRIL_SEEDS_299 to 6006), listOf(2462 to 898, 2464 to 898, 2466 to 898, 2468 to 898, 2470 to 898, 2472 to 898, 2460 to 600, 2476 to 12, 2474 to 6))
        // Barbarian smithing: a bar and its log make a spear or a hasta (BarbSpearListener)
        for ((bar, log, spear, hasta) in listOf(listOf(2349, 1511, 1237, 11367), listOf(2351, 1521, 1239, 11369), listOf(2353, 1519, 1241, 11371), listOf(2359, 1517, 1243, 11373), listOf(2361, 1515, 1245, 11375), listOf(2363, 1513, 1247, 11377))) {
            add("barbarian spear $spear", listOf(bar to 1, log to 1), listOf(spear to 1))
            add("barbarian hasta $hasta", listOf(bar to 1, log to 1), listOf(hasta to 1))
        }
        // Runecrafting, at the most runes an essence makes at 99; the operator lets it pay ([ALLOWED])
        for (r in content.skill.runecrafting.Rune.values()) {
            val most = (r.multiple?.size ?: 0) + 1
            add("runecraft ${r.name}", listOf(Items.PURE_ESSENCE_7936 to 1), listOf(r.rune.id to most))
            if (r.isNormal) add("runecraft ${r.name} (rune essence)", listOf(Items.RUNE_ESSENCE_1436 to 1), listOf(r.rune.id to most))
        }
        for (c in content.skill.runecrafting.CombinationRune.values()) for (r in c.runes) add("runecraft ${c.name} with ${r.name}", listOf(Items.PURE_ESSENCE_7936 to 1, r.rune.id to 1), listOf(c.rune.id to 1))
        return out
    }

    private fun show(m: Make, g: Long) = "${m.what}: ${m.from.joinToString(" + ") { "${it.second} x ${name(it.first)} ${if ((least[it.first] ?: 0.0) < (cost(it.first) ?: Long.MAX_VALUE) - 0.001) "made at" else "at"} ${Math.ceil(least[it.first] ?: 0.0).toLong()}" }}${if (m.fee > 0) " + ${m.fee} coins" else ""} -> ${(m.to + m.back).joinToString(" + ") { "${it.second} x ${name(it.first)} at ${pays(it.first)}" }} gains $g"

    @Test fun nothingMadeFromBoughtGoodsTurnsIntoMoreCoinsThanTheyCost() {
        val all = recipes()
        val judged = all.mapNotNull { m -> gain(m)?.let { m to it } }
        assertTrue(judged.size > 400, "only ${judged.size} of ${all.size} recipes could be judged")
        val paying = judged.filter { it.second > 0 && !allowed(it.first.what) }.sortedByDescending { it.second }
        assertEquals(emptyList<String>(), paying.map { (m, g) -> show(m, g) }, "${paying.size} of ${judged.size} recipes pay")
    }

    @Test fun nothingBoughtAlchsOrSellsToTheBotsForMoreThanItCost() {
        val loops = ArrayList<String>()
        for (d in ItemDefinition.getDefinitions().values) {
            if (!d.isUnnoted || !d.isTradeable || d.id == Items.COINS_995) continue
            val c = cost(d.id) ?: continue
            val p = pays(d.id)
            if (p > c) loops.add("${name(d.id)}: bought for $c, turns into $p")
        }
        assertEquals(emptyList<String>(), loops)
    }

    @Test fun theBotsNeverPayMoreForAnItemThanTheySellItFor() {
        val wrong = ArrayList<String>()
        var seen = 0
        for (d in ItemDefinition.getDefinitions().values) {
            if (!d.isUnnoted || !listed(d.id)) continue
            seen++
            val bid = BotMarket.bid(d.id)
            if (BotMarket.alwaysSells(d.id) && bid >= BotMarket.ask(d.id) && bid > 1) wrong.add("${name(d.id)}: bid $bid, ask ${BotMarket.ask(d.id)}")
        }
        assertTrue(seen > 2500, "only $seen items on the exchange")
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun everyItemOnTheExchangeHasABuyLimitAndABoundedHourlySale() {
        val wrong = ArrayList<String>()
        for (d in ItemDefinition.getDefinitions().values) {
            if (!d.isUnnoted || !listed(d.id)) continue
            if (platform.market.BuyLimit.limit(d.id) < 1) wrong.add("${name(d.id)}: no buy limit")
            // what one account can sell the bots of one item in an hour is the cap dial, or a single item when one is dearer
            val hour = BotMarket.capPerHour(d.id).toLong() * BotMarket.bid(d.id)
            if (BotMarket.capPerHour(d.id) > 1 && hour > 2L * platform.scaling.Preset.long("ge_bot_hourly_cap")) wrong.add("${name(d.id)}: $hour coins an hour")
        }
        assertEquals(emptyList<String>(), wrong)
    }
}
