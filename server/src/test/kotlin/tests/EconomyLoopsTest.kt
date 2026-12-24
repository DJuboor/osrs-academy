package tests

import TestUtils
import com.moandjiezana.toml.Toml
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.ge.PriceIndex
import core.game.node.entity.skill.Skills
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
import platform.market.ValueChain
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
 * Rule: no repeatable recipe a player can do from inputs they can buy beats what the OSRS Wiki's Money making guide says
 * that skill's processing earns an hour at the recipe's level ([cap], ValueChain.GUIDE), scaled to the world's rates. Exempt are a recipe at
 * level 90 or more, and one that needs an input no shop or bot sells (a boss's drop, such as the holy elixir): that one
 * may earn what its rare input is worth, but its outputs never pay out (to the bots, alchemy or a shop) more than its
 * inputs' Grand Exchange guide. One with an input nobody can trade (charms) is the drop's own value and not checked.
 * The shops' own loops are ShopPricesTest's.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class EconomyLoopsTest {
    companion object {
        private const val GE = "economy_loops_ge/"
        /** The level from which a recipe may beat its [cap]. */
        const val HIGH_LEVEL = ValueChain.HIGH_LEVEL
        init {
            TestUtils.preTestSetup()
            ClassScanner.scanClasspath(); ClassScanner.loadPureInterfaces(); ClassScanner.loadSideEffectfulPlugins()
            if (Shops.shopsById.isEmpty()) Shops().startup()
        }
        private val worlds = HashMap<String, World>()
        private fun db(preset: String) = File("economy_loops_test_$preset.db")
        /** A new world of [preset], its exchange's database its own, put in place of the last one asked for: GrandExchange.startup's steps. */
        private fun world(preset: String): World {
            val new = preset !in worlds
            if (new) { db(preset).delete(); File(GE).deleteRecursively(); core.ServerConstants.GRAND_EXCHANGE_DATA_PATH = GE }
            GEDB.init(db(preset).path)
            Preset.apply(Toml().read("[world]\npreset = \"$preset\""))
            if (new) {
                platform.market.Values.apply(); content.skill.herblore.Overload.price(); platform.market.Values.ensureGuides(); platform.market.Values.resetGuides()
                BotMarket.correctOutliers()
            }
            Classes.valuesChanged()
            return worlds.getOrPut(preset) { World(preset) }
        }
        @AfterAll @JvmStatic fun cleanup() { worlds.keys.forEach { db(it).delete() }; File(GE).deleteRecursively() }
    }

    /** [amount] of item [id]: a spell's runes count at the share a cast uses up, a fraction. */
    data class Stack(val id: Int, val amount: Double)
    class Recipe(val name: String, val inputs: List<Stack>, val outputs: List<Stack>, val ticks: Double, val level: Int, val skill: Int)

    sealed class Verdict { class Profit(val gp: Double, val actions: Double, val how: String) : Verdict(); class Faucet(val over: Double) : Verdict(); object Skip : Verdict() }

    /** The prices of a new world of [preset]. */
    private class World(val preset: String) {
        /**
         * The most a recipe of [skill] at [level] may earn an hour: the guide's best method of that skill at that level or
         * under (its lowest, under them all), times the world's batch and its ticks' speed over OSRS's 600 ms (an action
         * makes a batch, and the world takes that many more actions an hour). A skill the guide has no method of
         * (Summoning, Prayer) is held to the best of the others at that level.
         */
        fun cap(skill: Int, level: Int): Double = rate(skill, level) * maxOf(1, Batching.batch) * 600.0 / Preset.long("tick_ms")
        fun rate(skill: Int, level: Int): Double = ValueChain.rate(skill, level)

        val ticksPerHour = 3_600_000.0 / Preset.long("tick_ms")

        fun def(id: Int) = ItemDefinition.forId(id)
        fun name(id: Int) = "${def(id)?.name} ($id)"

        /** Every coin shop a player can open, and what each sells and pays: the prices a player meets at full stock, no diary worn. */
        val open by lazy { Shops.shopsById.filter { (id, s) -> s.currency == Items.COINS_995 && id !in Classes.UNOPENED_SHOPS }.values.toList() }
        val buyer by lazy { TestUtils.getMockPlayer("economy-loops") }
        fun sells(shop: Shop, slot: Int): Int {
            buyer.setAttribute("shop-cont", shop.getContainer(buyer))
            return shop.getBuyPrice(buyer, slot).amount
        }
        /** The least any coin shop sells one for, by item. */
        val shopSells: Map<Int, Int> by lazy {
            val out = HashMap<Int, Int>()
            for (shop in open) for ((slot, si) in shop.stock.withIndex()) {
                if (si.amount < 1) continue
                val p = sells(shop, slot).takeIf { it > 0 } ?: continue
                out[si.itemId] = min(out[si.itemId] ?: p, p)
            }
            out
        }
        /** How many an hour the coin shops sell of an item: each one's stock, and what it restocks in an hour kept bought out (Shop.restock: a tenth of its stock, at least one, every restock rate's ticks). */
        val shopSupply: Map<Int, Double> by lazy {
            val out = HashMap<Int, Double>()
            for (shop in open) for (si in shop.stock) if (si.amount > 0)
                out[si.itemId] = (out[si.itemId] ?: 0.0) + si.amount + (if (si.restockRate > 0) ticksPerHour / si.restockRate * max(1, si.amount / 10) else 0.0)
            out
        }
        val nature by lazy { min(shopSells[Items.NATURE_RUNE_561] ?: Int.MAX_VALUE, BotMarket.ask(Items.NATURE_RUNE_561)).toDouble() }

        /** Where an input comes from: [cost] a unit, at most [perHour] units an hour, [ticks] of making a unit. */
        class Src(val cost: Double, val perHour: Double, val ticks: Double, val how: String)
        val boughtMemo = HashMap<Int, Src?>()
        fun bought(id: Int): Src? = boughtMemo.getOrPut(id) { buy(id) }
        fun buy(id: Int): Src? {
            if (id == Items.COINS_995) return Src(1.0, Double.MAX_VALUE, 0.0, "coins")
            val shop = shopSells[id]?.let { Src(it.toDouble(), shopSupply[id] ?: 0.0, 0.0, "shop") }
            val limit = def(id).getConfiguration(ItemConfigParser.GE_LIMIT, 0)
            val bots = if (limit > 0 && BotMarket.alwaysSells(id)) Src(BotMarket.ask(id).toDouble(), limit / 4.0, 0.0, "bots") else null
            return listOfNotNull(shop, bots).minByOrNull { it.cost }
        }

        fun of(r: platform.market.Recipes.Recipe) = Recipe(r.name, r.used().map { Stack(it.first, it.second) }, r.made().map { Stack(it.first, it.second) }, r.ticks(), r.level, r.skill)
        /** What the exchange's clerk and Bob turn into other items for nothing but a fee: a set packed or opened, a worn-out Barrows piece mended at an armour stand. */
        val trades: List<Recipe> by lazy {
            fun one(id: Int) = Stack(id, 1.0)
            core.game.ge.GEItemSet.values().filter { it.itemId > 0 }.flatMap { s ->
                val parts = s.components.map { one(it) }
                listOf(Recipe("open ${s.name}", listOf(one(s.itemId)), parts, 1.0, 1, ValueChain.NO_SKILL), Recipe("pack ${s.name}", parts, listOf(one(s.itemId)), 1.0, 1, ValueChain.NO_SKILL))
            } + content.item.BarrowsEquipment.getAllEquipmentSets().map { s ->
                Recipe("mend ${name(s.first())}", listOf(one(s.last()), Stack(Items.COINS_995, content.item.BarrowsEquipment.getRepairCost(Item(s.last())) / 2.0)), listOf(one(s.first())), 1.0, 1, ValueChain.NO_SKILL)
            }
        }

        /** Every repeatable recipe (platform.market.Recipes, read from the skills' tables) at the preset's batch, doses and rune saving. */
        val recipes: List<Recipe> by lazy {
            platform.market.Recipes.all.map { of(it) }
        }
        /** The conversions made one set at a time (platform.market.Conversions). */
        val conversions: List<Recipe> by lazy { platform.market.Recipes.conversions.map { of(it) } }
        val byOutput by lazy { recipes.groupBy { it.outputs.first().id } }

        /** The cheapest way to have one [id]: bought, or made from what is cheapest in turn (a few steps deep). */
        fun best(id: Int, depth: Int = 0, seen: Set<Int> = emptySet()): Src? {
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
        fun unlimited(id: Int): Double {
            val d = def(id)
            if (!d.isTradeable && !d.isAlchemizable) return 0.0
            val alch = d.getAlchemyValue(true) - nature
            val shop = if (!d.isTradeable) 0 else open.maxOf { s ->
                val slot = s.getStockSlot(id)
                if (slot < 0 && !s.general) 0 else { val stock = if (slot < 0) 0 else s.stock[slot].amount; s.getGPSell(Item(id, 1), stock, stock + 10) }
            }
            return max(0.0, max(alch, shop.toDouble()))
        }
        fun bidNet(id: Int): Double = BotMarket.bid(id).let { it - CoinFlow.geTax(it, 1) }.toDouble().coerceAtLeast(0.0)

        /** [r]'s profit an hour at [actions] an hour. */
        fun profit(r: Recipe, srcs: List<Src>, actions: Double): Double {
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
        fun fromDrop(id: Int) = byOutput[id].orEmpty().any { r -> r.inputs.any { untradeable(it.id) && bought(it.id) == null } }
        /** Nobody can trade it, or it is a minigame's own (Classes.Kind.NEVER): no player sells it. */
        fun untradeable(id: Int) = !def(id).isTradeable || Classes.kind(id) == Classes.Kind.NEVER

        fun judge(r: Recipe): Verdict {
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

        /** What the bots pay for one [id] now, after the tax: their book's bid or the backstop's; 0 where they don't buy it. */
        fun botsPay(id: Int): Double = payMemo.getOrPut(id) { pay(id) }
        val payMemo = HashMap<Int, Double>()
        fun pay(id: Int): Double {
            val g = PriceIndex.getValue(id)
            val bid = BotMarket.buys(id, g, PriceIndex.canTrade(id)) ?: return 0.0
            return (bid - CoinFlow.geTax(bid, 1)).toDouble()
        }
        /** What the bots charge for one [id] now: their book's ask or the backstop's; null where they don't sell it. */
        fun botsCharge(id: Int): Double? = askMemo.getOrPut(id) { charge(id) }
        val askMemo = HashMap<Int, Double?>()
        fun charge(id: Int): Double? {
            if (id == Items.COINS_995) return 1.0
            if (def(id).getConfiguration(ItemConfigParser.GE_LIMIT, 0) < 1) return null
            val g = PriceIndex.getValue(id)
            return BotMarket.sells(id, g, PriceIndex.canTrade(id), 0)?.toDouble()
        }

        /**
         * One unit of an item had with every input bought: its [cost], the [ticks] its making took and what the guide lets
         * those ticks earn ([allowed], each step at its skill's rate); [perHour], the most an hour of it the coin shops'
         * stock and the exchange's buy limits give; [shop], whether a shop sold any of it.
         */
        class Way(val cost: Double, val ticks: Double, val allowed: Double, val perHour: Double, val shop: Boolean, val how: String)
        /** The cheapest way to each item: bought from the bots or a shop, or made of what is, as many steps deep as it takes. */
        val ways: Map<Int, Way> by lazy {
            val out = HashMap<Int, Way>()
            for (id in (recipes + conversions + trades).flatMap { r -> r.inputs.map { it.id } }.toSet()) {
                if (def(id) == null) continue
                val limit = if (id == Items.COINS_995) 1e18 else def(id).getConfiguration(ItemConfigParser.GE_LIMIT, 0) / 4.0
                val bots = botsCharge(id)?.let { Way(it, 0.0, 0.0, limit, false, "bots") }
                val shop = shopSells[id]?.let { Way(it.toDouble(), 0.0, 0.0, shopSupply[id] ?: 0.0, true, "shop") }
                listOfNotNull(shop, bots).minByOrNull { it.cost }?.let { out[id] = it }
            }
            for (round in 0 until 12) {
                var moved = false
                for (r in recipes + conversions + trades) {
                    val (main, n) = r.outputs.first().let { it.id to it.amount }
                    val w = make(r, out) ?: continue
                    val cost = (w.cost - r.outputs.drop(1).sumOf { it.amount * botsPay(it.id) }) / n
                    if (cost <= 0 || cost >= (out[main]?.cost ?: Double.MAX_VALUE) - 0.01) continue
                    out[main] = Way(cost, w.ticks / n, w.allowed / n, w.perHour * n, w.shop, r.name); moved = true
                }
                if (!moved) break
            }
            out
        }
        /** One action of [r] from the cheapest of [from]: null where an input can't be bought, or the level is the exempt one's. */
        fun make(r: Recipe, from: Map<Int, Way>): Way? {
            if (r.level >= HIGH_LEVEL) return null
            val ins = r.inputs.map { i -> i.amount to (from[i.id] ?: return null) }
            return Way(ins.sumOf { (n, w) -> n * w.cost }, r.ticks + ins.sumOf { (n, w) -> n * w.ticks },
                r.ticks * rate(r.skill, r.level) / ticksPerHour + ins.sumOf { (n, w) -> n * w.allowed }, ins.minOf { (n, w) -> w.perHour / n }, ins.any { it.second.shop }, "")
        }
        val held by lazy { ValueChain.held() }
        /** A chain that earns more than the guide lets it, with what an hour of it does. */
        class Over(val gp: Double, val left: Boolean, val line: String)
        /**
         * [r] where it earns more than the guide lets it; null where it doesn't. A shop's stock is finite, so a chain fed
         * from one is held to an hour of it. One [left] is made of nothing but what no conversion prices up (ValueChain.held).
         */
        fun over(r: Recipe): Over? {
            val w = make(r, ways) ?: return null
            // each output to the bots, or alchemised (three ticks a cast, Magic's rate at 55)
            var ticks = w.ticks; var allowed = w.allowed; var paid = 0.0; var sold = Double.MAX_VALUE
            for (o in r.outputs) {
                val bots = botsPay(o.id); val alch = unlimited(o.id)
                if (alch > bots) { ticks += 3 * o.amount; allowed += 3 * o.amount * rate(Skills.MAGIC, 55) / ticksPerHour }
                else if (o === r.outputs.first()) sold = BotMarket.capPerHour(o.id) / o.amount
                paid += o.amount * max(bots, alch)
            }
            val gain = paid - w.cost
            if (gain <= allowed + 1) return null
            val hour = minOf(ticksPerHour / ticks, w.perHour, sold)
            if (w.shop && gain * hour <= allowed * ticksPerHour / ticks) return null
            return Over(gain * hour, r.inputs.all { it.id in held }, "${r.name}: ${"%,.0f".format(gain)} an action (the guide ${"%,.0f".format(allowed)}), ${"%,.0f".format(gain * hour)} gp/hr at ${"%,.0f".format(hour)} an hour${if (w.shop) ", shop-fed" else ""}: " +
                r.inputs.joinToString { i -> "${i.amount} ${name(i.id)} at ${"%.1f".format(ways[i.id]!!.cost)} (${ways[i.id]!!.how})" } + " -> " + r.outputs.joinToString { "${it.amount} ${name(it.id)} at ${"%.0f".format(max(botsPay(it.id), unlimited(it.id)))}" })
        }
    }

    /**
     * No chain whose every input is bought, from the bots or a shop, earns more than the guide's processing does, on
     * Express and Classic: every recipe, every conversion and the exchange's and Bob's own, each input had the cheapest
     * way there is, made in turn where that is cheaper, its output sold to the bots or alchemised. One made of nothing
     * but staples and a shop's stock (ValueChain.held) may, since a floor there would price out new players; the bots'
     * hourly cap and the shop's stock hold what it earns, under one item's cap an hour.
     */
    @Test fun noBoughtChainBeatsTheGuide() {
        val faults = ArrayList<String>()
        for (preset in listOf("express", "classic")) with(world(preset)) {
            val t = System.currentTimeMillis()
            val all = recipes + conversions + trades
            val over = all.mapNotNull { over(it) }.sortedByDescending { it.gp }
            val (left, open) = over.partition { it.left && it.gp <= Preset.double("ge_bot_hourly_cap") }
            println("bought chains on $preset: ${all.size}, ${open.size} over the guide, ${left.size} left to the caps, ${System.currentTimeMillis() - t} ms\n" +
                open.joinToString("") { "OPEN ${it.line}\n" } + left.joinToString("") { "LEFT ${it.line}\n" })
            faults.addAll(open.map { "$preset: ${it.line}" })
        }
        assertEquals(emptyList<String>(), faults.take(60), "${faults.size} chains of bought inputs earn more than their skill's money-making rate")
    }

    @Test fun noRepeatableRecipeBeatsTheCapFromBoughtInputs() = with(world("express")) {
        val over = ArrayList<Pair<Double, String>>()
        for (r in recipes) {
            val v = judge(r)
            if (v is Verdict.Faucet) over.add(v.over * 1e6 to "${r.name}: its outputs pay out ${"%,.0f".format(v.over)} gp more than its rare inputs' guide, each time")
            if (v is Verdict.Profit && v.gp > cap(r.skill, r.level) && r.level < HIGH_LEVEL)
                over.add(v.gp to "${r.name}: ${"%,.0f".format(v.gp)} gp/hr (cap ${"%,.0f".format(cap(r.skill, r.level))}) at ${"%,.0f".format(v.actions)} actions/hr from ${v.how} -> " +
                    r.outputs.joinToString { "${it.amount} ${name(it.id)} (the bots pay ${"%.0f".format(bidNet(it.id))}, ${BotMarket.capPerHour(it.id)} an hour; past that ${"%.0f".format(unlimited(it.id))})" })
        }
        val lines = over.sortedByDescending { it.first }.map { it.second }
        println("economy loops: ${recipes.size} recipes, ${lines.size} over their cap\n" + lines.joinToString("\n"))
        assertEquals(emptyList<String>(), lines.take(60), "${lines.size} recipes beat their skill's money-making rate")
    }

    /**
     * The bots never fund a chain (rule E1): a recipe whose inputs are all bought at the bots' ask and whose outputs all
     * go to their bid earns, at the recipe's ticks and Express's batch and tick, no more an hour than the OSRS Wiki's
     * guide says that skill's processing earns at OSRS's own speed (ValueChain.GUIDE, no batch or tick scaling), caps and buy limits aside.
     */
    @Test fun theBotsNeverFundAChain() = with(world("express")) {
        val over = ArrayList<Pair<Double, String>>()
        for (r in recipes) {
            if (r.level >= HIGH_LEVEL) continue
            val costs = r.inputs.map { botsCharge(it.id) ?: return@map null }
            if (costs.any { it == null } || r.outputs.any { botsPay(it.id) <= 0 }) continue
            val margin = r.outputs.sumOf { it.amount * botsPay(it.id) } - r.inputs.zip(costs).sumOf { (i, c) -> i.amount * c!! }
            val gp = margin * ticksPerHour / r.ticks
            val most = rate(r.skill, r.level)
            if (gp > most) over.add(gp to "${r.name}: ${"%,.0f".format(gp)} gp/hr (cap ${"%,.0f".format(most)}), ${"%,.0f".format(margin)} an action: " +
                r.inputs.zip(costs).joinToString { (i, c) -> "${i.amount} ${name(i.id)} at ${"%.0f".format(c)}" } + " -> " +
                r.outputs.joinToString { "${it.amount} ${name(it.id)} at ${"%.0f".format(botsPay(it.id))}" })
        }
        val lines = over.sortedByDescending { it.first }.map { it.second }
        println("value chain floors: " + recipes.flatMap { r -> r.inputs.map { it.id } }.distinct().filter { ValueChain.floor(it) > 0 }
            .joinToString { "${name(it)} ${ValueChain.floor(it)}" })
        println("bot-funded chains: ${lines.size} over their skill's rate\n" + lines.joinToString("\n"))
        assertEquals(emptyList<String>(), lines.take(80), "${lines.size} recipes earn more from the bots' own prices than their skill's money-making rate")
    }

    /** An uncut gem's guide is its cut gem's at the OSRS exchange's ratio (ValueChain.UNCUT), not the cache's store price. */
    @Test fun uncutGemsFollowTheirCutGem() = with(world("express")) {
        for ((uncut, cut) in ValueChain.UNCUT) {
            val want = cut.second * PriceIndex.getValue(cut.first)
            assertEquals(want, PriceIndex.getValue(uncut).toDouble(), want * 0.01 + 1, "${name(uncut)} beside ${name(cut.first)} at ${PriceIndex.getValue(cut.first)}")
        }
    }
}
