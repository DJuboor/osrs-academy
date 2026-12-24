package platform.market

import content.item.tier90.Tier90
import content.skill.cooking.CookableItems
import content.skill.crafting.BattlestaffListener
import content.skill.crafting.GlassProduct
import content.skill.crafting.Gems
import content.skill.crafting.JewelleryCrafting
import content.skill.crafting.LeatherCrafting
import content.skill.crafting.SilverProduct
import content.skill.crafting.SnakeSkin
import content.skill.crafting.SpinningItem
import content.skill.crafting.TanningProduct
import content.skill.fletching.ArrowCraftInfo
import content.skill.fletching.BoltCraftInfo
import content.skill.fletching.DartCraftInfo
import content.skill.fletching.GemBoltsCraftInfo
import content.skill.fletching.LogCraftInfo
import content.skill.fletching.StringableCraftInfo
import content.skill.fletching.UnfinishedCrossbowCraftInfo
import content.skill.herblore.FinishedPotion
import content.skill.herblore.GrindingItem
import content.skill.herblore.Herbs
import content.skill.herblore.Tars
import content.skill.herblore.UnfinishedPotion
import content.skill.smithing.Bar
import content.skill.smithing.Bars
import content.skill.summoning.SummoningPouch
import content.skill.summoning.SummoningScroll
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items
import platform.scaling.Batching
import platform.scaling.Preset

/**
 * Every way the game turns items into other items that a player can repeat, read from the skills' own tables: Fletching
 * (bolts, tips and enchanting them too), Crafting, Smithing and smelting, superheating, Herblore, Cooking, Summoning's
 * pouches and scrolls, enchanting jewellery, blessing a spirit shield and the tier-90 smithing. Each with the ticks one
 * action takes on its script (the loop check's rates, EconomyLoopsTest) and the level it needs. A batched recipe's action
 * turns a batch of sets of its inputs into a batch of its outputs (Batching.process).
 */
object Recipes {
    /** How a recipe grows with the batch dial: not at all, a batch of sets an action (Batching.process), or that at the preset's doses. */
    enum class Batch { NONE, PROCESS, POTION }
    /** [amount] of item [id] a time; a spell's [rune] is used up only at the rune_saving dial's share. */
    class Stack(val id: Int, val amount: Int, val rune: Boolean = false)
    /** [level] in [skill] (core.game.node.entity.skill.Skills) to make it, and the [xp] a set gives there before the world's rate. The first input is what it is made from. */
    class Recipe(val name: String, val inputs: List<Stack>, val outputs: List<Stack>, private val ticks: () -> Double, val level: Int, val batch: Batch, val skill: Int, val xp: Double = 0.0) {
        /** The ticks one action takes at the preset. */
        fun ticks() = ticks.invoke()
        /** The sets one action takes and makes at the preset's batch. */
        fun sets() = if (batch == Batch.NONE) 1 else maxOf(1, Batching.batch)
        /** What one action uses up, at the preset: a batch of sets, a spell's runes once a cast and at the share a cast keeps. */
        fun used(): List<Pair<Int, Double>> = inputs.map { it.id to if (it.rune) it.amount * (1 - Preset.double("rune_saving")) else it.amount * sets().toDouble() }
        /** What one action makes, at the preset's batch and doses. */
        fun made(): List<Pair<Int, Double>> = outputs.map { o -> (if (batch == Batch.POTION) Batching.dose(o.id) else o.id) to o.amount * sets().toDouble() }
    }

    private var cached: List<Recipe>? = null
    /** Counts the tables' changes: the enchant spells register with the plugins, after the first ask (Batching rebuilds on a new one). */
    var version = 0; private set

    /** Every recipe. */
    val all: List<Recipe> get() = cached ?: build().also { cached = it }

    /** The conversions ([Conversions]). */
    val conversions: List<Recipe> by lazy { Conversions.build() }

    /** A table changed (the enchant spells registered): built again when next asked. */
    fun changed() { cached = null; version++ }

    private fun build(): List<Recipe> {
        val out = ArrayList<Recipe>()
        var skill = Skills.FLETCHING // the skill of the recipes added next
        fun add(name: String, inputs: List<Item>, outputs: List<Item>, ticks: Number, level: Int = 1, batch: Batch = Batch.NONE, runes: Array<Item>? = null, xp: Double = 0.0) =
            addAt(out, name, inputs, outputs, { ticks.toDouble() }, level, batch, runes, skill, xp)
        // Fletching: the scripts make a set per action, a batch of sets an action (Batching.process)
        for (l in LogCraftInfo.values()) {
            val n = when (l) { LogCraftInfo.ARROW_SHAFT -> 15; LogCraftInfo.OGRE_ARROW_SHAFT -> 4; else -> 1 }
            add("fletch ${l.name}", listOf(Item(l.logItemId)) + (if (l == LogCraftInfo.OGRE_COMP_BOW) listOf(Item(Items.WOLF_BONES_2859)) else emptyList()),
                listOf(Item(l.finishedItemId, n)), 3, l.level, Batch.PROCESS, xp = l.experience)
        }
        for (s in StringableCraftInfo.values())
            add("string ${s.name}", listOf(Item(s.unstrungItemId), Item(if (s.isCrossbow) Items.CROSSBOW_STRING_9438 else Items.BOW_STRING_1777)), listOf(Item(s.strungItemId)), 2, s.level, Batch.PROCESS, xp = s.experience)
        add("HEADLESS_ARROW", listOf(Item(Items.ARROW_SHAFT_52, 15), Item(Items.FEATHER_314, 15)), listOf(Item(Items.HEADLESS_ARROW_53, 15)), 3, 1, Batch.PROCESS, xp = 15.0)
        for (a in ArrowCraftInfo.values())
            add(a.name, listOf(Item(a.tipItemId, 15), Item(Items.HEADLESS_ARROW_53, 15)), listOf(Item(a.arrowItemId, 15)), 3, a.level, Batch.PROCESS, xp = a.experience * 15)
        for (d in DartCraftInfo.values()) add(d.name, listOf(Item(d.tipItemId, 10), Item(Items.FEATHER_314, 10)), listOf(Item(d.dartItemId, 10)), 3, d.level, Batch.PROCESS, xp = d.experience * 10)
        for (b in BoltCraftInfo.values())
            add(b.name, listOf(Item(b.unfinishedBoltItemId, 10), Item(Items.FEATHER_314, 10)), listOf(Item(b.finishedItemId, 10)), 3, b.level, Batch.PROCESS, xp = b.experience * 10)
        for (g in GemBoltsCraftInfo.values()) {
            // a gem is cut by its own entry, not its dragon bolts' (CutGemsIntoBoltTipsScript)
            if (GemBoltsCraftInfo.forGemId(g.gemItemId) == g) add("${g.name} tips", listOf(Item(g.gemItemId)), listOf(Item(g.tipItemId, g.tipsPerGem)), 5, g.level, Batch.PROCESS, xp = g.experience)
            add("${g.name} bolts", listOf(Item(g.tipItemId, 10), Item(g.untippedBoltItemId, 10)), listOf(Item(g.tippedBoltItemId, 10)), 3, g.level, Batch.PROCESS, xp = g.experience * 10)
        }
        for (c in UnfinishedCrossbowCraftInfo.values()) add("${c.name} crossbow", listOf(Item(c.stockItemId), Item(c.limbItemId)), listOf(Item(c.unstrungCrossbowItemId)), 6, c.level, Batch.PROCESS, xp = c.experience)
        skill = Skills.MAGIC
        // Enchanting bolts: ten a cast, a batch of tens (BoltEnchantingInterface)
        for (b in content.interfaces.BoltEnchantingInterface.Bolts.values())
            for ((bolt, made) in listOf(b.bolt to b.enchanted, b.dragon to b.dragonEnchanted))
                add("enchant ${name(bolt)}", listOf(Item(bolt, 10)), listOf(Item(made, 10)), 3, b.level, Batch.PROCESS, b.runes)
        skill = Skills.CRAFTING
        // Crafting: a batch of sets an action; a tanner's hides one a coin price
        for (g in Gems.values()) add("cut ${g.name}", listOf(g.uncut), listOf(g.gem), 1, g.level, Batch.PROCESS, xp = g.exp)
        for (j in JewelleryCrafting.JewelleryItem.values()) add("craft ${j.name}", j.items.map { Item(it) }, listOf(Item(j.sendItem)), 5, j.level, Batch.PROCESS, xp = j.experience)
        for (j in JewelleryCrafting.JewelleryItem.values().filter { it.name.endsWith("AMULET") })
            add("string ${j.name}", listOf(Item(j.sendItem), Item(Items.BALL_OF_WOOL_1759)), listOf(Item(if (j == JewelleryCrafting.JewelleryItem.ONYX_AMULET) 6581 else j.sendItem + 19)), 2, 1, Batch.PROCESS) // AmuletStringingPlugin
        for (s in SilverProduct.values()) add("silver ${s.name}", listOf(Item(Items.SILVER_BAR_2355)), listOf(Item(s.producedItemId, s.amountProduced)), 5, s.minimumLevel, Batch.PROCESS, xp = s.xpReward)
        for (h in LeatherCrafting.DragonHide.values()) add("craft ${h.name}", listOf(Item(h.leather, h.amount)), listOf(Item(h.product)), 5, h.level, Batch.PROCESS, xp = h.experience)
        for (s in LeatherCrafting.SoftLeather.values()) add("craft ${s.name}", listOf(Item(LeatherCrafting.LEATHER)), listOf(s.product), 5, s.level, Batch.PROCESS, xp = s.experience)
        add("craft HARDLEATHER_BODY", listOf(Item(LeatherCrafting.HARD_LEATHER)), listOf(Item(Items.HARDLEATHER_BODY_1131)), 5, 28, Batch.PROCESS, xp = 35.0)
        for (s in SnakeSkin.values()) add("craft ${s.name}", listOf(Item(Items.SNAKESKIN_6289, s.requiredAmount)), listOf(s.product), 5, s.level, Batch.PROCESS, xp = s.experience)
        for (s in SpinningItem.values()) add("spin ${s.name}", listOf(Item(s.need)), listOf(Item(s.product)), 4, s.level, Batch.PROCESS, xp = s.exp)
        for (g in GlassProduct.values()) add("blow ${g.name}", listOf(Item(Items.MOLTEN_GLASS_1775)), listOf(Item(g.producedItemId, g.amount)), 3, g.minimumLevel, Batch.PROCESS, xp = g.experience)
        add("MOLTEN_GLASS", listOf(Item(Items.BUCKET_OF_SAND_1783), Item(Items.SODA_ASH_1781)), listOf(Item(Items.MOLTEN_GLASS_1775)), 2, 1, Batch.PROCESS, xp = 20.0)
        for (t in TanningProduct.values()) {
            val coins = when (t) { TanningProduct.SOFT_LEATHER -> 1; TanningProduct.HARD_LEATHER -> 3; TanningProduct.SNAKESKIN -> 15; else -> 20 } // TanningProduct.tan
            add("tan ${t.name}", listOf(Item(t.item), Item(Items.COINS_995, coins)), listOf(Item(t.product)), 1)
        }
        for (b in BattlestaffListener.BattlestaffProduct.values())
            add("craft ${b.name}", listOf(Item(b.requiredOrbItemId), Item(Items.BATTLESTAFF_1391)), listOf(Item(b.producedItemId, b.amountProduced)), 2, b.minimumLevel, Batch.PROCESS, xp = b.experience)
        skill = Skills.SMITHING
        // Smelting and smithing: a batch of sets an action, smithing_ticks a step, else 2009's 5 at a furnace (SmeltingPulse) and 4 at an anvil (SmithingPulse)
        val furnace = { platform.scaling.Scaling.smithingTicks(5).toDouble() }
        val smith = { platform.scaling.Scaling.smithingTicks(4).toDouble() }
        for (b in Bar.values()) {
            val ores = b.ores.sortedBy { it.id == Items.COAL_453 } // steel lists its coal first
            addAt(out, "smelt ${b.name}", ores, listOf(b.product), furnace, b.level, Batch.PROCESS, null, skill, b.experience)
            add("superheat ${b.name}", ores, listOf(b.product), 3, b.level, Batch.PROCESS, arrayOf(Item(Items.NATURE_RUNE_561, 1), Item(Items.FIRE_RUNE_554, 4)), b.experience)
        }
        for (b in Bars.values()) addAt(out, "smith ${b.name}", listOf(Item(b.barType.barType, b.smithingType.required)), listOf(Item(b.product, b.smithingType.productAmount)), smith, b.level, Batch.PROCESS, null, skill, b.barType.experience * b.smithingType.required)
        add("CANNONBALL", listOf(Item(Items.STEEL_BAR_2353)), listOf(Item(Items.CANNONBALL_2, 4)), 6, 35, Batch.PROCESS, xp = 25.6)
        skill = Skills.HERBLORE
        // Herblore: a batch of sets an action, potions at the preset's doses; grinding too, cleaning one herb an action (the clean_all dial cleans a whole pack at once)
        for (h in Herbs.values()) addAt(out, "clean ${h.name}", listOf(h.herb), listOf(h.product), { if (Preset.dials["clean_all"] == true) 0.1 else 1.0 }, h.level, Batch.NONE, null, skill, h.experience)
        for (u in UnfinishedPotion.values()) add("unf ${u.name}", listOf(u.ingredient, u.base), listOf(u.potion), 1, u.level, Batch.PROCESS)
        for (f in FinishedPotion.values()) add("mix ${f.name}", listOf(f.unfinished, f.ingredient), listOf(f.potion), 3, f.level, Batch.POTION, xp = f.experience)
        for (t in Tars.values()) add("tar ${t.name}", listOf(t.ingredient, Item(Items.SWAMP_TAR_1939, 15)), listOf(Item(t.tar.id, 15)), 4, t.level, Batch.PROCESS, xp = t.experience)
        for (g in GrindingItem.values()) add("grind ${g.name}", g.items.take(1), listOf(g.product), 2, batch = if (g == GrindingItem.FISHING_BAIT) Batch.NONE else Batch.PROCESS)
        skill = Skills.COOKING
        // Cooking: a batch of food a cook (CookableItems.batched)
        for (c in CookableItems.values()) {
            if (c.raw <= 0 || c.cooked <= 0 || c == CookableItems.SINEW) continue
            add("cook ${c.name}", listOf(Item(c.raw)), listOf(Item(c.cooked)), 4, c.level, if (CookableItems.batched(c.raw)) Batch.PROCESS else Batch.NONE, xp = c.experience)
        }
        skill = Skills.SUMMONING
        // Summoning: a batch of pouches or scrolls an action, ten scrolls a pouch
        for (p in SummoningPouch.values()) add("infuse ${p.name}", p.items.toList(), listOf(Item(p.pouchId)), 4, p.levelRequired, Batch.PROCESS)
        for (s in SummoningScroll.values()) add("scrolls ${s.name}", listOf(Item(s.pouch)), listOf(Item(s.itemId, 10)), 4, s.level, Batch.PROCESS)
        skill = Skills.MAGIC
        // Enchanting jewellery: the Modern spellbook's enchant spells (content.minigame.mta.EnchantSpell), not the Mage
        // Training Arena's shapes, which become orbs only there; a batch a cast
        for (button in 0..250) {
            val spell = SpellBook.MODERN.getSpell(button) as? content.minigame.mta.EnchantSpell ?: continue
            for ((from, to) in spell.jewellery.orEmpty()) if (to.id != Items.ORB_6902)
                add("enchant jewellery ${name(from)}", listOf(Item(from)), listOf(to), 3, spell.level, Batch.PROCESS, spell.spellRunes)
        }
        skill = Skills.PRAYER
        // Blessing a spirit shield and attaching a sigil (content.item.SpiritShieldBlessListener)
        add("bless SPIRIT_SHIELD", listOf(Item(Items.HOLY_ELIXIR_13754), Item(Items.SPIRIT_SHIELD_13734)), listOf(Item(Items.BLESSED_SPIRIT_SHIELD_13736)), 3, 85)
        for ((sigil, shield) in listOf(Items.ARCANE_SIGIL_13746 to Items.ARCANE_SPIRIT_SHIELD_13738, Items.DIVINE_SIGIL_13748 to Items.DIVINE_SPIRIT_SHIELD_13740,
                Items.ELYSIAN_SIGIL_13750 to Items.ELYSIAN_SPIRIT_SHIELD_13742, Items.SPECTRAL_SIGIL_13752 to Items.SPECTRAL_SPIRIT_SHIELD_13744))
            add("attach ${name(sigil)}", listOf(Item(sigil), Item(Items.BLESSED_SPIRIT_SHIELD_13736)), listOf(Item(shield)), 3, 90)
        skill = Skills.SMITHING
        // The tier-90 smithing: energy and plates into armour, and unstable energy settled against the totem
        for (t in Tier90.RECIPES) add("tier-90 ${name(t.id)}", listOf(Item(Tier90.ENERGY, t.energy), Item(Tier90.REINFORCING_PLATE, t.plates)), listOf(Item(t.id)), 5, t.level, xp = t.xp)
        add("settle unstable energy", listOf(Item(Tier90.UNSTABLE_ENERGY)), listOf(Item(Tier90.ENERGY)), 3)
        return out
    }

    private fun addAt(out: MutableList<Recipe>, name: String, inputs: List<Item>, outputs: List<Item>, ticks: () -> Double, level: Int, batch: Batch, runes: Array<Item>?, skill: Int, xp: Double = 0.0) {
        if (inputs.any { it.id <= 0 } || outputs.any { it.id <= 0 }) return
        out.add(Recipe(name, inputs.map { Stack(it.id, it.amount) } + runes.orEmpty().map { Stack(it.id, it.amount, rune = true) },
            outputs.map { Stack(it.id, it.amount) }, ticks, level, batch, skill, xp))
    }

    private fun name(id: Int) = "${ItemDefinition.forId(id)?.name} ($id)"
}
