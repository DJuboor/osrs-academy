package platform.scaling

import content.data.consumables.Consumables
import content.skill.herblore.FinishedPotion
import content.skill.herblore.UnfinishedPotion
import content.skill.smithing.Bar
import content.skill.summoning.SummoningPouch
import content.skill.crafting.JewelleryCrafting
import content.skill.crafting.SilverProduct
import content.skill.fletching.ArrowCraftInfo
import content.skill.fletching.BoltCraftInfo
import content.skill.fletching.UnfinishedCrossbowCraftInfo
import content.skill.fletching.DartCraftInfo
import content.skill.smithing.Bars
import content.skill.summoning.SummoningScroll
import core.api.addItemOrDrop
import core.api.getAttribute
import core.api.log
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.tools.Log
import org.rs09.consts.Items
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Batching (server/data/academy/presets.json, phase 2): one making action yields [batch] products, for the products the gathered
 * input limits: Summoning pouches (per charm), finished potions (per herb) and bars (per ore). XP per action stays as
 * it is, so XP per product is divided by the batch. The extras arrive noted, so a full inventory of inputs still fits.
 * What shops and the bots pay for a batched product is divided by the batch too ([apply]), and alchemy pays a little
 * under what a unit's inputs cost ([alchemy]), so batching speeds up supply and adds no way to make coins. What is made from a batched product ([chain]: a rune 2h from bars
 * the bots sell at a fifth) is worth less by what its batched inputs lost, so no step of a chain turns cheap inputs
 * into full-priced goods.
 */
object Batching {
    val batch get() = Preset.long("batch").toInt()

    /** Every batched product, with each dose of a potion and the noted forms: potions made from a herb's unfinished potion. */
    val products: Set<Int> by lazy {
        val out = HashSet<Int>()
        SummoningPouch.values().forEach { out.add(it.pouchId) }
        Bar.values().forEach { out.add(it.product.id) }
        val unf = UnfinishedPotion.values().map { it.potion.id }.toSet()
        FinishedPotion.values().filter { it.unfinished.id in unf }.forEach { doses(it.potion.id, out) }
        content.skill.herblore.Overload.IDS.forEach { out.add(it) } // mixed into a torstol potion (unf)
        // fish, food, fletching, logs, ores and Hunter catches batch through [gathered], at their full price
        notes(out)
    }

    /**
     * What's priced per unit of a batch: the batched products, and the mixes made from batched potions (Sanfew serum,
     * Guthix balance), which come one per action but from inputs priced so.
     */
    val priced: Set<Int> by lazy {
        val out = HashSet(products)
        FinishedPotion.values().forEach { doses(it.potion.id, out) }
        chain.forEach { out.add(it.product) }
        notes(out)
    }

    /** A making step past the batched products: [inputs] make [made] of [product]. */
    class Step(val name: String, val inputs: List<Item>, val product: Int, val made: Int = 1)

    /**
     * What is made from batched products, and from those: everything smithed from bars, cannonballs, gold and silver
     * crafting, a pouch's scrolls, then arrows, darts, bolts and crossbows from the smithed parts.
     */
    val chain: List<Step> by lazy {
        val out = ArrayList<Step>()
        Bars.values().forEach { out.add(Step(it.name, listOf(Item(it.barType.barType, it.smithingType.required)), it.product, it.smithingType.productAmount)) }
        out.add(Step("CANNONBALL", listOf(Item(Items.STEEL_BAR_2353)), Items.CANNONBALL_2, 4))
        JewelleryCrafting.JewelleryItem.values().forEach { j -> out.add(Step(j.name, j.items.map { Item(it) }, j.sendItem)) }
        SilverProduct.values().forEach { out.add(Step("SILVER_${it.name}", listOf(Item(Items.SILVER_BAR_2355)), it.producedItemId, it.amountProduced)) }
        SummoningScroll.values().forEach { out.add(Step(it.name, listOf(Item(it.pouch)), it.itemId, 10)) }
        ArrowCraftInfo.values().forEach { out.add(Step(it.name, listOf(Item(it.tipItemId), Item(Items.HEADLESS_ARROW_53)), it.arrowItemId)) }
        DartCraftInfo.values().forEach { out.add(Step(it.name, listOf(Item(it.tipItemId), Item(Items.FEATHER_314)), it.dartItemId)) }
        BoltCraftInfo.values().forEach { out.add(Step(it.name, listOf(Item(it.unfinishedBoltItemId), Item(Items.FEATHER_314)), it.finishedItemId)) }
        UnfinishedCrossbowCraftInfo.values().forEach { out.add(Step("${it.name}_CROSSBOW", listOf(Item(it.stockItemId), Item(it.limbItemId)), it.unstrungCrossbowItemId)) }
        out
    }

    /** The bots sell at 1.25x and buy at 0.8x: an input [SPREAD] coins cheaper pays for 1 coin of product. */
    private const val SPREAD = 1.25 / 0.8

    /** The share of one unit's input cost that alchemy pays at most ([alchemy]). */
    const val ALCH_SHARE = 0.9

    /**
     * A way to make a priced product from [inputs]: [made] a time (0: the batch). For a potion, [doses] lists its items
     * from the fullest down and [potion] is the one 2009 made: the recipe's cost is shared by the dose.
     */
    private class Recipe(val inputs: List<Item>, val made: Int, val doses: IntArray? = null, val potion: Int = -1, val gathered: Boolean = false) {
        /** How many one action makes: the batch for a batched product, [made] times the batch for one the quick-making skills batch at full price. */
        fun yields() = if (made <= 0) max(1, batch) else if (gathered) made * max(1, batch) else made
    }

    /**
     * Every other product a player makes, by product (platform.market.Recipes; at level 90 and over, only what a batch
     * multiplies): crafting, fletching, smithing, cooking, enchanting, Herblore's unfinished potions and more,
     * and above all what the quick-making skills make a batch of at full price ([gathered]'s callers that process rather
     * than gather: cooked food, fletching, enchanted bolts). Ten onyx bolts enchanted make fifty, and three such steps
     * turn one set of inputs into 125; a battlestaff from Zaff's alched for more than it and its orb cost. What the bots
     * and alchemy pay for one is held to what its inputs cost ([faucet], [alchemy]: rule E1). A spell's runes are left
     * out, which only add to the cost. Built again when the recipes change (the enchant spells register with the plugins).
     */
    private var madeCache: Map<Int, List<Recipe>>? = null
    private var madeAt = -1
    private val made: Map<Int, List<Recipe>> get() = madeCache?.takeIf { madeAt == platform.market.Recipes.version } ?: run {
        val out = HashMap<Int, MutableList<Recipe>>()
        for (r in platform.market.Recipes.all) {
            // a batched product (bars, pouches, potions) is priced below, by the batch
            if (r.batch == platform.market.Recipes.Batch.PRODUCT || r.batch == platform.market.Recipes.Batch.POTION) continue
            // level 90 may earn more, but no batch multiplies what anyone is paid
            if (r.level >= 90 && r.batch != platform.market.Recipes.Batch.GATHERED) continue
            val inputs = r.inputs.filter { !it.rune }.map { Item(it.id, it.amount) }
            val product = r.outputs.first()
            out.getOrPut(product.id) { ArrayList() }.add(Recipe(inputs, product.amount, gathered = r.batch == platform.market.Recipes.Batch.GATHERED))
        }
        madeAt = platform.market.Recipes.version; madeIdsCache = null; recipesCache = null
        out.also { madeCache = it }
    }

    /** The [made] products and their noted forms. */
    private var madeIdsCache: Set<Int>? = null
    private val madeIds: Set<Int> get() = made.let { m -> madeIdsCache ?: notes(HashSet(m.keys)).also { madeIdsCache = it } }

    /**
     * Every recipe of a priced product, by product: the batched recipes (a bar's ores, a pouch's charm, shards and
     * tertiary, a potion's unfinished potion and ingredient) and the [chain]. The loop check (LoopCheckTest) walks the
     * same recipes.
     */
    private var recipesCache: Map<Int, List<Recipe>>? = null
    private val recipes: Map<Int, List<Recipe>> get() = made.let { m -> recipesCache ?: run {
        val out = HashMap<Int, MutableList<Recipe>>()
        fun add(product: Int, r: Recipe) = out.getOrPut(product) { ArrayList() }.add(r)
        Bar.values().forEach { add(it.product.id, Recipe(it.ores.toList(), 0)) }
        SummoningPouch.values().forEach { add(it.pouchId, Recipe(it.items.toList(), 0)) }
        FinishedPotion.values().forEach { f ->
            val ids = Consumables.getConsumableById(f.potion.id)?.consumable?.ids?.takeIf { f.potion.id in it } ?: intArrayOf(f.potion.id)
            val r = Recipe(listOf(f.unfinished, f.ingredient), if (f.potion.id in products) 0 else 1, ids, f.potion.id)
            ids.forEach { add(it, r) }
        }
        chain.forEach { add(it.product, Recipe(it.inputs, it.made)) }
        m.forEach { (product, rs) -> rs.forEach { add(product, it) } }
        out.also { recipesCache = it }
    } }

    /**
     * What the loop check charges for [i]: its value when a coin shop a player can open stocks it (or that shop's store
     * price, where less), else the bots' 1.25x of its value; or making it ([unitCost], a few steps deep) where cheaper.
     */
    private fun cost(i: Item, depth: Int): Double {
        val value = ItemDefinition.forId(i.id).value.toDouble()
        val buy = platform.market.Classes.shopPrice[i.id]?.let { min(it.toDouble(), value) } ?: value * platform.market.BotMarket.ASK
        return i.amount * min(buy, unitCost(i.id, depth + 1) ?: Double.MAX_VALUE)
    }

    /** The inputs of one unit of [id] by its cheapest recipe, in coins; null for an item with no recipe here. */
    @JvmStatic @JvmOverloads fun unitCost(id: Int, depth: Int = 0): Double? = if (depth > 3) null else recipes[id]?.minOf { unit(it, id, depth) }

    /** What one [id] made by [r] costs. */
    private fun unit(r: Recipe, id: Int, depth: Int): Double {
        val unit = r.inputs.sumOf { cost(it, depth) } / r.yields()
        val ids = r.doses ?: return unit
        val made = dose(r.potion).takeIf { it in ids } ?: r.potion
        return unit * (ids.size - ids.indexOf(id)) / (ids.size - ids.indexOf(made))
    }

    /**
     * What alchemy pays for [def] given [cache], 2009's 60% or 40% of the cache's value: on a world that batches, a
     * priced product ([priced]) pays that up to [ALCH_SHARE] of what one unit's inputs cost ([unitCost]), low alchemy
     * two thirds of the high figure when held there; never under 1. So making a batch and alching it returns less than
     * its inputs cost, and a product still alchs for most of what went into it. A priced item with
     * no recipe (a potion made outside Herblore's table) pays the cache figure divided by the batch. Everything else,
     * and every item on a world with batch 1, pays [cache].
     */
    @JvmStatic fun alchemy(def: ItemDefinition, cache: Int, high: Boolean): Int {
        if (batch <= 1 || (def.id !in priced && def.id !in madeIds)) return cache
        val unit = unitCost(def.id) ?: return max(1, cache / batch)
        val cap = max(1, (ALCH_SHARE * unit).toInt())
        val top = if (high) cache else Math.rint(def.cost * 0.6).toInt().let { def.getConfiguration(ItemConfigParser.HIGH_ALCHEMY, it) }
        return if (top <= cap) cache else if (high) cap else max(1, min(cache, cap * 2 / 3))
    }

    /**
     * The most the bots pay for one [made] or [priced] product, before their share ([platform.market.BotMarket.bid]): what alchemy
     * pays at most, [ALCH_SHARE] of a unit's inputs a player can buy; null for anything else, or on a world with batch 1.
     */
    @JvmStatic fun faucet(id: Int): Int? {
        if (batch <= 1 || (id !in madeIds && id !in priced)) return null
        val def = ItemDefinition.forId(id) ?: return null
        val of = if (!def.isUnnoted && def.noteId > -1) def.noteId else id
        // only a recipe whose inputs a player can trade or buy from a shop (the Slayer masters' unfinished broad bolts): a
        // pouch from a charm is the drop's own worth
        val bought = recipes[of].orEmpty().filter { r -> r.inputs.all { it.id == Items.COINS_995 || ItemDefinition.forId(it.id)?.isTradeable == true || it.id in platform.market.Classes.shopPrice } }
        return bought.minOfOrNull { unit(it, of, 0) }?.let { max(1, (ALCH_SHARE * it).toInt()) }
    }

    private fun doses(potion: Int, out: MutableSet<Int>) {
        out.add(potion)
        Consumables.getConsumableById(potion)?.consumable?.ids?.forEach { out.add(it) }
    }

    private fun notes(out: MutableSet<Int>): Set<Int> {
        out.toList().forEach { id -> ItemDefinition.forId(id)?.noteId?.takeIf { it > -1 }?.let { out.add(it) } }
        return out
    }

    /** The potion Herblore makes in place of [product]: its 4-dose form when the preset's potion_doses is 4 (2009 made 3). */
    @JvmStatic fun dose(product: Int): Int {
        if (Preset.long("potion_doses") < 4 || product !in products) return product
        return Consumables.getConsumableById(product)?.consumable?.ids?.firstOrNull() ?: product
    }

    /** How many of [item] one making action yields: [batch] for a batched product, else 1. */
    @JvmStatic fun per(item: Int): Int = if (batch > 1 && item in products) batch else 1

    /** After [made] of [product] went to [player] as usual, the rest of its batch (none for a product not batched), noted where the item has a note. */
    /**
     * A batch of [made] x the batch dial for what gathering and the quick-making skills give (fish, food, fletching, logs,
     * ores, Hunter catches): the extras noted, and, unlike [products], at their full price.
     */
    @JvmStatic fun gathered(player: Player, product: Int, made: Int) {
        val n = made * (batch - 1)
        if (n < 1 || product <= 0 || onTutorial(player)) return
        val def = ItemDefinition.forId(product)
        addItemOrDrop(player, if (def.isUnnoted && def.noteId > -1) def.noteId else product, n)
    }

    @JvmStatic fun extra(player: Player, product: Int, made: Int) {
        val n = made * (per(product) - 1)
        if (n < 1 || onTutorial(player)) return
        val def = ItemDefinition.forId(product)
        addItemOrDrop(player, if (def.isUnnoted && def.noteId > -1) def.noteId else product, n)
    }

    /** A person still on Tutorial Island makes one at a time: the island teaches each step with what it hands out. */
    private fun onTutorial(player: Player) = !player.isArtificial && !getAttribute(player, "tutorial:complete", false)

    /**
     * At startup, after the item values are set: a batched product's value divided by the batch (alchemy: [alchemy]), and
     * a [chain] product's value lowered by what its batched inputs lost per unit made, times [SPREAD] (so buying the
     * inputs from the bots and selling the product gains nothing it didn't before), to no less than its own value
     * divided by the batch: a rune 2h goes with its bars, a diamond ring loses only its gold bar's share.
     */
    fun apply() {
        if (batch <= 1) return
        val made = chain.map { it.product }.toSet()
        fun unnoted(def: ItemDefinition) = if (!def.isUnnoted && def.noteId > -1) def.noteId else def.id
        val full = HashMap<Int, Int>()
        val cut = HashMap<Int, Double>() // per unit, how much less each is worth
        for (id in priced) {
            val def = ItemDefinition.forId(id) ?: continue
            if (!def.isUnnoted && def.noteId > -1) continue
            full[id] = def.value
            if (id !in made) cut[id] = (def.value - max(1, def.value / batch)).toDouble()
        }
        repeat(3) { // a chain is at most three steps long (bar, limbs, crossbow)
            for (s in chain) {
                val value = full[s.product] ?: continue
                val lost = SPREAD * s.inputs.sumOf { (cut[it.id] ?: 0.0) * it.amount } / s.made
                cut[s.product] = max(cut[s.product] ?: 0.0, min(lost, (value - max(1, value / batch)).toDouble()))
            }
        }
        var n = 0
        for (id in priced) {
            val def = ItemDefinition.forId(id) ?: continue
            val of = unnoted(def)
            def.value = max(1, (full[of] ?: continue) - ceil(cut[of] ?: 0.0).toInt())
            n++
        }
        log(Batching::class.java, Log.INFO, "batching x$batch: $n products' values lowered (${made.size} of them made from batched goods)")
    }
}
