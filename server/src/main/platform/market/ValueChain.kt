package platform.market

import core.cache.def.impl.ItemDefinition
import core.game.node.entity.skill.Skills
import org.rs09.consts.Items
import platform.scaling.Preset
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * The value chain (rule E1): the bots never fund a chain. For every recipe (platform.market.Recipes) whose inputs the
 * bots sell and whose outputs they buy, what they pay for one action's outputs (their bid, after the tax) is at most
 * what they charge for its inputs plus a labour margin: [rate], the OSRS Wiki's money-making rate for the skill's
 * processing at the recipe's level, earned over the actions an hour at this world's tick. A chain bought entirely from
 * the bots then earns no more an hour than OSRS's processing does at OSRS's speed; the world's batch and tick are what
 * gathering earns more from.
 *
 * Where a recipe is richer, its inputs are priced up, never its outputs down: the inputs' least guide ([floor]) makes
 * up what the outputs pay less the margin, spread over the inputs in proportion to their price: over those no coin
 * shop has in stock where there are any (a shop's vial of water stays a shop's price and the herb carries the potion),
 * else over all of them; coins and a spell's runes are left as they are. A raw that feeds several recipes takes the highest any of them needs. An uncut gem's
 * price is its cut gem's at the OSRS Grand Exchange's ratio ([UNCUT]), whatever the cache's store price or 2009's said.
 *
 * What the bots pay for an output is read from its guide now (their book's bid sits under it), a shop's good's at most
 * [BotMarket.BID] of its store price, less the tax; so a product whose guide climbs raises its inputs with it, each
 * game hour. An input's price is its value (a shop's good's held at its store price, GuideGuard.ceiling) or its floor:
 * never its own guide, which the floor holds. The hand-made steps between the skills' recipes ([Conversions]) are held the
 * same way, but for what new players live on ([held]). The floors hold every guide from
 * below (BotMarket.correctOutliers, GuideGuard.bounded) and the bots' asks (BotMarket.ask, the books' caps).
 */
object ValueChain {
    data class Method(val level: Int, val gpPerHour: Int, val name: String)

    /**
     * The OSRS Wiki's Money making guide (https://oldschool.runescape.wiki/w/Money_making_guide, captured 2026-12-16):
     * for each skill, its Processing and Skilling methods that need that skill and no other, as (level, gp an hour,
     * method), each one a step up in profit from those below it. OSRS's numbers: its 600 ms tick, one product an action.
     */
    val GUIDE = mapOf(
        Skills.SMITHING to listOf(Method(1, 22_000, "Smelting bronze bars"), Method(4, 338_000, "Smithing bronze dart tips"),
            Method(19, 372_000, "Smithing iron dart tips"), Method(30, 1_693_000, "Smelting steel bars at Blast Furnace"),
            Method(70, 1_906_000, "Smelting adamantite bars at Blast Furnace"), Method(85, 2_480_000, "Smelting runite bars at Blast Furnace (Player-to-player trading)")),
        Skills.CRAFTING to listOf(Method(1, 275_000, "Stringing amulets"), Method(12, 350_000, "Crafting limestone bricks"), Method(16, 647_000, "Crafting opal jewellery")),
        Skills.FLETCHING to listOf(Method(55, 166_000, "Stringing maple longbows"), Method(62, 576_000, "Fletching sunlight antler bolts"),
            Method(63, 823_000, "Cutting ruby bolt tips"), Method(65, 1_176_000, "Cutting diamond bolt tips"), Method(84, 2_295_000, "Fletching gem-tipped dragon bolts")),
        Skills.COOKING to listOf(Method(1, 39_000, "Cooking raw chicken"), Method(30, 44_000, "Making uncooked apple pies"),
            Method(32, 55_000, "Making dough at Cooks' Guild"), Method(35, 119_000, "Cooking plain pizzas"), Method(65, 705_000, "Making pineapple pizzas"),
            Method(70, 706_000, "Making raw admiral pies"), Method(85, 1_154_000, "Making raw wild pies"), Method(95, 1_526_000, "Making raw summer pies")),
        Skills.HERBLORE to listOf(Method(3, 460_000, "Making guam potions"), Method(11, 630_000, "Cleaning grimy tarromin"),
            Method(18, 1_027_000, "Making Guthix rests"), Method(45, 1_484_000, "Making irit potions")),
        Skills.MAGIC to listOf(Method(7, 517_000, "Enchanting sapphire rings"), Method(27, 587_000, "Enchanting jade amulets"),
            Method(55, 946_000, "Charging and alchemising bracelets of ethereum"), Method(77, 1_402_000, "Casting Superglass Make"), Method(78, 2_221_000, "Casting Tan Leather")),
    )

    /** The skill of a conversion that needs none (Conversions). */
    const val NO_SKILL = -1

    /** The least of the guide's processing that needs no skill, Filling water containers: what any click that turns one thing into another earns. */
    const val UNSKILLED = 56_000

    /** The guide's best Runecraft method that needs no other skill below level 90: Crafting cosmic runes, level 27. */
    const val RUNECRAFT = 981_000

    /** From this level a recipe is exempt (EconomyLoopsTest): the tier-90 smithing and the best of each skill earn what their level is worth. */
    const val HIGH_LEVEL = 90

    /**
     * Uncut gem to its cut gem and the uncut's price over the cut's: the OSRS Grand Exchange (prices.runescape.wiki's
     * 24-hour averages, captured 2026-12-16): sapphire 210 / 224, emerald 468 / 428, ruby 1,008 / 828, diamond 2,248 /
     * 1,678, dragonstone 12,722 / 10,708, onyx 2,157,112 / 2,204,494. An uncut never over its cut: OSRS's crafters
     * pay a premium for the uncut emerald, ruby, diamond and dragonstone that this world's batch would make a gain of.
     */
    val UNCUT = mapOf(
        Items.UNCUT_SAPPHIRE_1623 to (Items.SAPPHIRE_1607 to 0.935), Items.UNCUT_EMERALD_1621 to (Items.EMERALD_1605 to 1.0),
        Items.UNCUT_RUBY_1619 to (Items.RUBY_1603 to 1.0), Items.UNCUT_DIAMOND_1617 to (Items.DIAMOND_1601 to 1.0),
        Items.UNCUT_DRAGONSTONE_1631 to (Items.DRAGONSTONE_1615 to 1.0), Items.UNCUT_ONYX_6571 to (Items.ONYX_6573 to 0.979),
    )

    /** OSRS's processing rate of [skill] at [level]: the guide's best method at that level or under (its lowest, under them all); a skill it has none of (Summoning, Prayer), the best of the others'. */
    fun rate(skill: Int, level: Int): Double {
        fun best(methods: List<Method>) = (methods.lastOrNull { it.level <= level } ?: methods.first()).gpPerHour.toDouble()
        return when (skill) {
            NO_SKILL -> UNSKILLED.toDouble()
            Skills.RUNECRAFTING -> RUNECRAFT.toDouble()
            else -> GUIDE[skill]?.let { best(it) } ?: GUIDE.values.maxOf { best(it) }
        }
    }

    /** The most one action of [r] may earn from the bots' prices: its skill's [rate] over this world's actions an hour. */
    fun margin(r: Recipes.Recipe): Double = rate(r.skill, r.level) * r.ticks() * max(1L, Preset.long("tick_ms")) / 3_600_000.0

    /** The least [item]'s guide may be; 0 where no chain sets one. */
    fun floor(item: Int): Int = prices()[item] ?: 0

    /** The guide an uncut gem is held at, both ways ([UNCUT]); null for any other item. */
    fun fixed(item: Int): Int? = if (item in UNCUT) prices()[item] else null

    @Volatile private var cached: Pair<Any, Map<Int, Int>>? = null

    /**
     * What a player starting out buys to train on, which a conversion (Recipes.conversions) never prices up: at what a toy
     * or a flatpack pays for it, a plank would cost seven times its price. Every rune, both essences, swamp tar, the logs, planks, ores and
     * bars of the first levels, mithril bolts, and the low potions the barbarians mix with roe.
     */
    private val STAPLES = (Items.FIRE_RUNE_554..Items.SOUL_RUNE_566).toSet() + Items.ASTRAL_RUNE_9075 + setOf(Items.RUNE_ESSENCE_1436, Items.PURE_ESSENCE_7936, Items.SWAMP_TAR_1939,
        Items.LOGS_1511, Items.OAK_LOGS_1521, Items.WILLOW_LOGS_1519, Items.TEAK_LOGS_6333, Items.MAPLE_LOGS_1517, Items.MAHOGANY_LOGS_6332,
        Items.PLANK_960, Items.OAK_PLANK_8778, Items.TEAK_PLANK_8780, Items.MAHOGANY_PLANK_8782, Items.CLAY_434, Items.COPPER_ORE_436, Items.TIN_ORE_438,
        Items.IRON_ORE_440, Items.SILVER_ORE_442, Items.COAL_453, Items.BRONZE_BAR_2349, Items.IRON_BAR_2351, Items.STEEL_BAR_2353, Items.MITHRIL_BAR_2359,
        Items.MITHRIL_BOLTS_9142) + content.skill.herblore.BarbarianPotion.values().map { it.getItem() }

    /**
     * What no conversion prices up: the [STAPLES], what a coin shop has in stock (a floor over a shop's price closes nothing
     * the shop sells), and whatever is made of those alone, which a floor would only make worth more to the maker. A conversion
     * of nothing else is left, held by the exchange's buy limits and the bots' hourly cap (EconomyLoopsTest).
     */
    fun held(): Set<Int> {
        val out = HashSet(STAPLES + stocked() + Items.COINS_995)
        do { val n = out.size
            for (r in Recipes.all + Recipes.conversions) if (r.inputs.all { it.id in out }) out.add(r.outputs.first().id)
        } while (out.size > n)
        return out
    }

    /** What a coin shop a player can open has in stock. */
    private fun stocked(): Set<Int> = core.game.shops.Shops.shopsById.filter { (id, s) -> s.currency == Items.COINS_995 && id !in Classes.UNOPENED_SHOPS }
        .values.flatMap { s -> s.stock.filter { it.amount > 0 }.map { it.itemId } }.toSet()

    /** The floors, worked out again each game hour and when the shops, the recipes, the preset or the values change. */
    private fun prices(): Map<Int, Int> {
        val key = listOf(Classes.shopPrice.size, Recipes.version, Preset.dials.hashCode(), Values.version, platform.clock.GameClock.millis() / 3_600_000L)
        cached?.takeIf { it.first == key }?.let { return it.second }
        return build().also { cached = key to it }
    }

    private fun build(): Map<Int, Int> {
        val bid = BotMarket.BID
        if (bid <= 0) return emptyMap()
        val shop = Classes.shopPrice
        // the guide an item starts at: its value, a shop's good's held at the store price
        val start = HashMap<Int, Double>()
        fun base(id: Int): Double = start.getOrPut(id) {
            val v = ItemDefinition.forId(id)?.value?.toDouble() ?: 0.0
            min(v, shop[id]?.toDouble() ?: v)
        }
        val floor = HashMap<Int, Double>()
        val live = core.game.ge.PriceIndex.allValues()
        // an output's guide now (a shop's good's no higher than its store price or floor, as GuideGuard.ceiling holds it); an input's start or floor
        fun now(id: Int): Double = max(min(live[id]?.toDouble() ?: base(id), shop[id]?.toDouble() ?: Double.MAX_VALUE), floor[id] ?: 0.0)
        fun guide(id: Int): Double = UNCUT[id]?.let { (cut, ratio) -> max(ratio * now(cut), floor[id] ?: 0.0) } ?: max(base(id), floor[id] ?: 0.0)
        fun traded(id: Int): Boolean {
            val def = ItemDefinition.forId(id) ?: return false
            return Values.onExchange(def) && Classes.kind(id) != Classes.Kind.NEVER && guide(id) in 1.0..BotMarket.MAX_GUIDE.toDouble()
        }
        val stocked = stocked()
        val held = held()
        // the most they pay: their book's bid, at most the guide and a shop's good at most the bid's share of the store price
        fun pays(id: Int): Double = if (!traded(id)) 0.0 else (if (id in UNCUT) guide(id) else now(id)).let { g -> shop[id]?.let { min(g, bid * it) } ?: g }.let { it - CoinFlow.geTax(it.toInt(), 1) }
        val conversions = Recipes.conversions.toSet()
        val chains = (Recipes.all + conversions).filter { r ->
            r.level < HIGH_LEVEL && r.inputs.all { it.id == Items.COINS_995 || traded(it.id) } && r.outputs.any { traded(it.id) }
        }
        for (pass in 0 until 50) {
            var moved = false
            for (r in chains) {
                val used = r.inputs.zip(r.used())
                val priced = used.filter { (s, _) -> s.id != Items.COINS_995 && !s.rune }
                if (priced.isEmpty()) continue
                // a conversion's: of those it may raise, the ones no exchange priced (their value is the engine's guess), where there are any
                val raised = if (r in conversions) priced.filter { (s, _) -> s.id !in held }.let { free -> free.filter { (s, _) -> s.id !in Values.priced }.ifEmpty { free } }
                    else priced.filter { (s, _) -> s.id !in stocked }.ifEmpty { priced }
                if (raised.isEmpty()) continue
                val fixedCost = (used - raised.toSet()).sumOf { (s, u) -> u.second * (if (s.id == Items.COINS_995) 1.0 else guide(s.id)) }
                val need = r.made().sumOf { (id, n) -> n * pays(id) } - margin(r) - fixedCost
                val have = raised.sumOf { (s, u) -> u.second * max(1.0, guide(s.id)) }
                if (need <= have + 0.5) continue
                val k = need / have
                for ((s, _) in raised) {
                    val to = ceil(max(1.0, guide(s.id)) * k)
                    if (to > (floor[s.id] ?: 0.0)) { floor[s.id] = to; moved = true }
                }
            }
            if (!moved) break
        }
        val out = HashMap<Int, Int>()
        for ((id, f) in floor) out[id] = f.toInt()
        for (id in UNCUT.keys) if (ItemDefinition.forId(id) != null) out[id] = Math.round(guide(id)).toInt()
        return out
    }
}
