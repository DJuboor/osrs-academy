package tests

import TestUtils
import com.moandjiezana.toml.Toml
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.ge.PriceIndex
import core.game.node.item.Item
import core.game.shops.Shop
import core.game.shops.Shops
import core.game.system.config.ItemConfigParser
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rs09.consts.Items
import platform.market.BotMarket
import platform.market.Classes
import platform.market.CoinFlow
import platform.scaling.Batching
import platform.scaling.Preset
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * The economy's money loops on Express (rules E1 and E4), over every way the game turns items into other items that a
 * player can repeat: Crafting, Fletching (bolts and tips too), enchanting bolts and jewellery, Smithing and smelting,
 * superheating, Herblore, Cooking, Summoning's pouches and scrolls, blessing a spirit shield and the tier-90 smithing. The
 * recipes are the skills' own tables (platform.market.Recipes), the rates their scripts' delays at Express's tick and batch.
 *
 * A recipe's profit an hour is what its outputs sell for (the GE bots' bid less the tax, within their hourly cap for
 * one account; past it, the best of high alchemy less a nature rune and what a shop pays for one when it holds ten over
 * its stock) less what its inputs cost (a coin shop's price where one a player can open stocks it, within its stock and
 * an hour's restocking, else the bots' ask within the item's buy limit, else made by another recipe where that is
 * cheaper), at the most actions an hour the recipe's rate and its inputs' supply allow.
 *
 * Rule: no repeatable recipe a player can do from inputs they can buy beats [CAP] gp an hour. Exempt are a recipe at
 * level 90 or more, and one that needs an input no shop or bot sells (a boss's drop, such as the holy elixir): that one
 * may earn what its rare input is worth, but its outputs never pay out (to the bots, alchemy or a shop) more than its
 * inputs' Grand Exchange guide. One with an input nobody can trade (charms) is the drop's own value and not checked.
 * The shops' own loops are ShopPricesTest's.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class EconomyLoopsTest {
    companion object {
        const val CAP = 15_000.0
        private const val DB = "economy_loops_test.db"
        private const val GE = "economy_loops_ge/"
        /** The level from which a recipe may beat [CAP]. */
        const val HIGH_LEVEL = 90
        init {
            TestUtils.preTestSetup()
            ClassScanner.scanClasspath(); ClassScanner.loadPureInterfaces(); ClassScanner.loadSideEffectfulPlugins()
            if (Shops.shopsById.isEmpty()) Shops().startup()
            File(DB).delete(); GEDB.init(DB)
            File(GE).deleteRecursively(); core.ServerConstants.GRAND_EXCHANGE_DATA_PATH = GE
            Preset.apply(Toml().read("[world]\npreset = \"express\""))
            // GrandExchange.startup's steps on a new Express world
            platform.market.Values.apply(); content.skill.herblore.Overload.price(); Batching.apply(); platform.market.Values.ensureGuides(); platform.market.Values.resetGuides()
            Classes.valuesChanged()
        }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete(); File(GE).deleteRecursively() }
    }

    /** [amount] of item [id]: a spell's runes count at the share a cast uses up, a fraction. */
    data class Stack(val id: Int, val amount: Double)
    class Recipe(val name: String, val inputs: List<Stack>, val outputs: List<Stack>, val ticks: Double, val level: Int = 1)

    private val ticksPerHour = 3_600_000.0 / Preset.long("tick_ms")

    private fun def(id: Int) = ItemDefinition.forId(id)
    private fun name(id: Int) = "${def(id)?.name} ($id)"

    /** Every coin shop a player can open, and what each sells and pays: the prices a player meets at full stock, no diary worn. */
    private val open by lazy { Shops.shopsById.filter { (id, s) -> s.currency == Items.COINS_995 && id !in Classes.UNOPENED_SHOPS }.values.toList() }
    private val buyer by lazy { TestUtils.getMockPlayer("economy-loops") }
    private fun sells(shop: Shop, slot: Int): Int {
        buyer.setAttribute("shop-cont", shop.getContainer(buyer))
        return shop.getBuyPrice(buyer, slot).amount
    }
    /** The least any coin shop sells one for, by item. */
    private val shopSells: Map<Int, Int> by lazy {
        val out = HashMap<Int, Int>()
        for (shop in open) for ((slot, si) in shop.stock.withIndex()) {
            if (si.amount < 1) continue
            val p = sells(shop, slot).takeIf { it > 0 } ?: continue
            out[si.itemId] = min(out[si.itemId] ?: p, p)
        }
        out
    }
    /** How many an hour the coin shops sell of an item: each one's stock, and what it restocks in an hour (one every restock rate's ticks). */
    private val shopSupply: Map<Int, Double> by lazy {
        val out = HashMap<Int, Double>()
        for (shop in open) for (si in shop.stock) if (si.amount > 0)
            out[si.itemId] = (out[si.itemId] ?: 0.0) + si.amount + (if (si.restockRate > 0) ticksPerHour / si.restockRate else 0.0)
        out
    }
    private val nature by lazy { min(shopSells[Items.NATURE_RUNE_561] ?: Int.MAX_VALUE, BotMarket.ask(Items.NATURE_RUNE_561)).toDouble() }

    /** Where an input comes from: [cost] a unit, at most [perHour] units an hour, [ticks] of making a unit. */
    class Src(val cost: Double, val perHour: Double, val ticks: Double, val how: String)
    private val boughtMemo = HashMap<Int, Src?>()
    private fun bought(id: Int): Src? = boughtMemo.getOrPut(id) { buy(id) }
    private fun buy(id: Int): Src? {
        if (id == Items.COINS_995) return Src(1.0, Double.MAX_VALUE, 0.0, "coins")
        val shop = shopSells[id]?.let { Src(it.toDouble(), shopSupply[id] ?: 0.0, 0.0, "shop") }
        val limit = def(id).getConfiguration(ItemConfigParser.GE_LIMIT, 0)
        val bots = if (limit > 0 && BotMarket.alwaysSells(id)) Src(BotMarket.ask(id).toDouble(), limit / 4.0, 0.0, "bots") else null
        return listOfNotNull(shop, bots).minByOrNull { it.cost }
    }

    /** Every repeatable recipe (platform.market.Recipes, read from the skills' tables) at Express's batch, doses and rune saving. */
    private val recipes: List<Recipe> by lazy {
        platform.market.Recipes.all.map { r -> Recipe(r.name, r.used().map { Stack(it.first, it.second) }, r.made().map { Stack(it.first, it.second) }, r.ticks(), r.level) }
    }
    private val byOutput by lazy { recipes.groupBy { it.outputs.first().id } }

    /** The cheapest way to have one [id]: bought, or made from what is cheapest in turn (a few steps deep). */
    private fun best(id: Int, depth: Int = 0, seen: Set<Int> = emptySet()): Src? {
        val buy = bought(id)
        if (depth >= 3 || id in seen) return buy
        val made = byOutput[id].orEmpty().filter { it.level < HIGH_LEVEL }.mapNotNull { r ->
            val made = r.outputs.first().amount.toDouble()
            val srcs = r.inputs.map { best(it.id, depth + 1, seen + id) ?: return@mapNotNull null }
            val perHour = r.inputs.zip(srcs).minOfOrNull { (i, s) -> s.perHour / i.amount } ?: Double.MAX_VALUE
            Src(r.inputs.zip(srcs).sumOf { (i, s) -> i.amount * s.cost } / made, perHour * made,
                (r.ticks + r.inputs.zip(srcs).sumOf { (i, s) -> i.amount * s.ticks }) / made, "made by ${r.name}")
        }.minByOrNull { it.cost }
        return listOfNotNull(buy, made).minByOrNull { it.cost }
    }

    /** What one [id] fetches past the bots' cap, with no limit: high alchemy less a nature rune, or a shop holding ten over its stock. */
    private fun unlimited(id: Int): Double {
        val d = def(id)
        if (!d.isTradeable && !d.isAlchemizable) return 0.0
        val alch = d.getAlchemyValue(true) - nature
        val shop = if (!d.isTradeable) 0 else open.maxOf { s ->
            val slot = s.getStockSlot(id)
            if (slot < 0 && !s.general) 0 else { val stock = if (slot < 0) 0 else s.stock[slot].amount; s.getGPSell(Item(id, 1), stock, stock + 10) }
        }
        return max(0.0, max(alch, shop.toDouble()))
    }
    private fun bidNet(id: Int): Double = BotMarket.bid(id).let { it - CoinFlow.geTax(it, 1) }.toDouble().coerceAtLeast(0.0)

    /** [r]'s profit an hour at [actions] an hour. */
    private fun profit(r: Recipe, srcs: List<Src>, actions: Double): Double {
        val cost = actions * r.inputs.zip(srcs).sumOf { (i, s) -> i.amount * s.cost }
        val revenue = r.outputs.sumOf { o ->
            val n = actions * o.amount
            val cap = if (BotMarket.bid(o.id) >= 1) BotMarket.capPerHour(o.id).toDouble() else 0.0
            val unl = unlimited(o.id)
            min(n, cap) * max(bidNet(o.id), unl) + max(0.0, n - cap) * unl
        }
        return revenue - cost
    }

    /** Made only from something nobody can trade (a pouch from its charm): its worth is the drop's. */
    private fun fromDrop(id: Int) = byOutput[id].orEmpty().any { r -> r.inputs.any { untradeable(it.id) && bought(it.id) == null } }
    /** Nobody can trade it, or it is a minigame's own (Classes.Kind.NEVER): no player sells it. */
    private fun untradeable(id: Int) = !def(id).isTradeable || Classes.kind(id) == Classes.Kind.NEVER

    sealed class Verdict { class Profit(val gp: Double, val actions: Double, val how: String) : Verdict(); class Faucet(val over: Double) : Verdict(); object Skip : Verdict() }

    private fun judge(r: Recipe): Verdict {
        val srcs = r.inputs.map { i -> best(i.id) }
        if (srcs.any { it == null }) {
            // an input no one sells: nobody can trade it (a drop's own value), or only another player (a boss's drop)
            if (r.inputs.zip(srcs).any { (i, s) -> s == null && (untradeable(i.id) || fromDrop(i.id)) }) return Verdict.Skip
            val paid = r.outputs.sumOf { o -> o.amount * max(bidNet(o.id), unlimited(o.id)) }
            val worth = r.inputs.zip(srcs).sumOf { (i, s) -> i.amount * (s?.cost ?: PriceIndex.getValue(i.id).toDouble()) }
            return if (paid > worth) Verdict.Faucet(paid - worth) else Verdict.Skip
        }
        val s = srcs.filterNotNull()
        val rate = ticksPerHour / (r.ticks + r.inputs.zip(s).sumOf { (i, src) -> i.amount * src.ticks })
        val most = min(rate, r.inputs.zip(s).minOfOrNull { (i, src) -> src.perHour / i.amount } ?: rate)
        // selling only up to the bots' cap can pay better than making all one can
        val candidates = listOf(most) + r.outputs.filter { BotMarket.bid(it.id) >= 1 }.map { BotMarket.capPerHour(it.id).toDouble() / it.amount }.filter { it < most }
        val (gp, actions) = candidates.map { profit(r, s, it) to it }.maxByOrNull { it.first }!!
        return Verdict.Profit(gp, actions, r.inputs.zip(s).joinToString { (i, src) -> "${i.amount} ${name(i.id)} at ${"%.0f".format(src.cost)} (${src.how})" })
    }

    @Test fun noRepeatableRecipeBeatsTheCapFromBoughtInputs() {
        val over = ArrayList<Pair<Double, String>>()
        for (r in recipes) {
            val v = judge(r)
            if (v is Verdict.Faucet) over.add(v.over * 1e6 to "${r.name}: its outputs pay out ${"%,.0f".format(v.over)} gp more than its rare inputs' guide, each time")
            if (v is Verdict.Profit && v.gp > CAP && r.level < HIGH_LEVEL)
                over.add(v.gp to "${r.name}: ${"%,.0f".format(v.gp)} gp/hr at ${"%,.0f".format(v.actions)} actions/hr from ${v.how} -> " +
                    r.outputs.joinToString { "${it.amount} ${name(it.id)} (the bots pay ${"%.0f".format(bidNet(it.id))}, ${BotMarket.capPerHour(it.id)} an hour; past that ${"%.0f".format(unlimited(it.id))})" })
        }
        val lines = over.sortedByDescending { it.first }.map { it.second }
        println("economy loops: ${recipes.size} recipes, ${lines.size} over ${CAP.toInt()} gp/hr\n" + lines.joinToString("\n"))
        assertEquals(emptyList<String>(), lines.take(60), "${lines.size} recipes beat ${CAP.toInt()} gp/hr")
    }
}
