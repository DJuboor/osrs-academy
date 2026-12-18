package content.minigame.dungeoneering

import core.api.*
import core.game.interaction.Clocks
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.system.timer.impl.Disease
import core.game.system.timer.impl.DragonFireImmunity
import core.game.system.timer.impl.PoisonImmunity
import core.game.world.map.Location
import core.game.world.map.RegionManager
import kotlin.random.Random

/**
 * A floor's food and drink: fires and ranges lit from branches (Firemaking page, 2010-04), fish and potatoes cooked on
 * them and dishes put together (Cooking page, 2010-04), farming patches grown from seeds (Farming page, 2010-04), and
 * eating and drinking what is made. Heals are the pages' life points over ten, this world's hitpoints. All ids are 601's.
 */
object Provisions {
    const val TINDERBOX = 17678; const val BRANCHES = 17682
    const val FIRE = 49940; const val RANGE = 49971; const val RANGE_LOGS = 49972; const val RANGE_LIT = 49982
    const val RAW_FISH = 17797; const val COOKED_FISH = 18159; const val BURNT_FISH = 18179
    const val RAW_POTATO = 17817; const val GISSEL = 17819; const val EDICAP = 17821
    const val BAKED_POTATO = 18093; const val GISSEL_POTATO = 18095; const val EDICAP_POTATO = 18097
    const val FISH_POTATO = 18099; const val FISH_GISSEL = 18119; const val FISH_EDICAP = 18139
    /** The empty patch, and Occult's and Warped's own; a crop is every theme's. */
    const val PATCH = 50076; val PATCHES = mapOf(Theme.OCCULT to 53845, Theme.WARPED to 55567)
    const val CROPS = 50078; const val SEEDS = 17823; const val GRIMY_HERBS = 17494
    const val VIAL = 17490
    const val LIGHT_TICKS = 3 // the tinderbox works this long before branches catch (the surface's first try)
    const val LIGHT_ANIM = 733; const val COOK_ANIM = 897; const val RANGE_ANIM = 896; const val EAT_ANIM = 829; const val DRINK_ANIM = 829
    const val PLANT_ANIM = 2291; const val HARVEST_ANIM = 2282

    /** The branches' Firemaking level and XP by tier. */
    val FIRE_XP = listOf(25.0, 44.5, 65.6, 88.3, 112.6, 138.5, 166.0, 195.1, 225.8, 258.1)
    fun fireLevel(t: Int) = maxOf(1, 10 * t)

    /** The fish's Cooking level and XP, and the XP of each of its potatoes (plain, gissel, edicap). */
    val FISH_XP = listOf(22.0, 41.0, 61.0, 82.0, 103.0, 124.0, 146.0, 168.0, 191.0, 215.0)
    val DISH_XP = listOf(
        listOf(31.0, 50.0, 70.0, 91.0, 112.0, 133.0, 155.0, 177.0, 200.0, 224.0),
        listOf(41.1, 65.8, 91.8, 119.1, 146.4, 173.7, 202.3, 230.9, 260.8, 292.0),
        listOf(51.9, 82.3, 114.3, 147.9, 181.5, 215.1, 250.3, 285.5, 322.3, 360.7))
    fun fishLevel(t: Int) = maxOf(1, 10 * t)

    /** What each food heals, by our obj: fish and dishes (life points 20 to 370, over ten), mushrooms (the main page's). */
    val HEALS: Map<Int, Int> = HashMap<Int, Int>().apply {
        val fish = listOf(20, 50, 70, 100, 120, 150, 170, 200, 220, 250)
        val dishes = listOf(listOf(50, 80, 100, 130, 150, 180, 200, 230, 250, 280), listOf(80, 110, 130, 160, 180, 210, 230, 260, 280, 310),
            listOf(140, 170, 190, 220, 240, 270, 290, 320, 340, 370))
        for (t in 0..9) {
            put(Dg.obj(COOKED_FISH + 2 * t), fish[t] / 10)
            for ((i, base) in listOf(FISH_POTATO, FISH_GISSEL, FISH_EDICAP).withIndex()) put(Dg.obj(base + 2 * t), dishes[i][t] / 10)
        }
        put(Dg.obj(BAKED_POTATO), 2); put(Dg.obj(GISSEL_POTATO), 6); put(Dg.obj(EDICAP_POTATO), 12)
        put(Dg.obj(GISSEL), 3); put(Dg.obj(EDICAP), 9)
    }

    /**
     * A burn's chance when cooking at [level] food that needs [needed] (ours: the page gives only that ranges and
     * higher-tier branches burn less): half at the level, 2.5% less a level above, 5% less on a range, 1% a branch tier.
     */
    fun burnChance(level: Int, needed: Int, range: Boolean, heat: Int): Double =
        (0.5 - 0.025 * (level - needed) - (if (range) 0.05 else 0.0) - 0.01 * heat).coerceAtLeast(0.0)

    /** The heat at [s]: (range?, branch tier), or null if it isn't a lit fire or range. */
    fun heat(s: Scenery): Pair<Boolean, Int>? {
        val l = Dg.loc601(s.id) ?: return null
        return when (l) { in FIRE..FIRE + 9 -> false to l - FIRE; in RANGE_LIT..RANGE_LIT + 9 -> true to l - RANGE_LIT; else -> null }
    }

    /**
     * Whether a fire can stand on [l]: no object stands there (a fire, a table, a statue). Every theme's floor has its
     * decoration on the tiles (rugs, cracks, bones), which a fire goes over.
     */
    fun fireFits(l: Location): Boolean = listOf(10, 11).none { RegionManager.getObject(l.x, l.y, l.z, -1, it) != null }

    /** Lights the branches of tier [t] where [p] stands; true if a fire was lit. */
    fun light(p: Player, t: Int): Boolean {
        val l = p.location
        when {
            !Dg.hasTool(p, TINDERBOX) -> sendMessage(p, "You need a tinderbox to light a fire.")
            getDynLevel(p, Skills.FIREMAKING) < fireLevel(t) -> sendMessage(p, "You need a firemaking level of ${fireLevel(t)} to light these branches.")
            !fireFits(l) -> sendMessage(p, "You can't light a fire here.")
            !removeItem(p, Dg.obj(BRANCHES + 2 * t)) -> {}
            else -> {
                animate(p, LIGHT_ANIM)
                lock(p, LIGHT_TICKS) // the tinderbox works a moment before the fire catches
                submitWorldPulse(object : Pulse(LIGHT_TICKS) { override fun pulse(): Boolean { catches(p, t, l); return true } })
                return true
            }
        }
        return false
    }

    /** The fire of tier [t] that [p] lit at [l] catches. */
    private fun catches(p: Player, t: Int, l: core.game.world.map.Location) {
        if (!p.isActive) return
        if (!fireFits(l)) { addItemOrDrop(p, Dg.obj(BRANCHES + 2 * t)); return } // another fire took the spot meanwhile
        content.skill.firemaking.FireCatch.caught(p)
        val fire = Scenery(Dg.loc(FIRE + t), l, 10, 0)
        SceneryBuilder.add(fire)
        SharedXp.reward(p, Skills.FIREMAKING, FIRE_XP[t], fireLevel(t))
        sendMessage(p, "The fire catches and the branches begin to burn.")
        // it burns out after a minute or two (ours, the overworld's)
        submitWorldPulse(object : Pulse(Random.nextInt(100, 200)) {
            override fun pulse(): Boolean { RegionManager.getObject(l.x, l.y, l.z, fire.id)?.let { SceneryBuilder.remove(it) }; return true }
        })
        for ((dx, dy) in listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)) {
            val to = l.transform(dx, dy, 0)
            if (RegionManager.getClippingFlag(to) == 0) { forceWalk(p, to, "smart"); break }
        }
    }

    /** Cooks [p]'s raw [raw601] on [s], one every four ticks, until none is left or [p] does something else. */
    fun cook(p: Player, raw601: Int, s: Scenery) {
        val (range, tier) = heat(s) ?: return
        val fishTier = (raw601 - RAW_FISH).takeIf { raw601 != RAW_POTATO && it in 0..18 && it % 2 == 0 }?.div(2)
        if (raw601 != RAW_POTATO && fishTier == null) return
        val level = if (fishTier == null) 1 else fishLevel(fishTier)
        if (getDynLevel(p, Skills.COOKING) < level) { sendMessage(p, "You need a cooking level of $level to cook this."); return }
        val one = {
            if (RegionManager.getObject(s.location.x, s.location.y, s.location.z, s.id) == null) { sendMessage(p, "The fire has gone out."); false }
            else if (!removeItem(p, Dg.obj(raw601))) false
            else {
                animate(p, if (range) RANGE_ANIM else COOK_ANIM)
                playAudio(p, org.rs09.consts.Sounds.FRY_2577) // cooking sizzles as it does on the surface (StandardCookingPulse)
                val name = itemDefinition(Dg.obj(raw601)).name.removePrefix("Raw ").lowercase()
                if (fishTier != null && Random.nextDouble() < burnChance(getDynLevel(p, Skills.COOKING), level, range, tier)) {
                    addItem(p, Dg.obj(BURNT_FISH + 2 * fishTier)); sendMessage(p, "You accidentally burn the $name.")
                } else {
                    addItem(p, Dg.obj(if (fishTier == null) BAKED_POTATO else COOKED_FISH + 2 * fishTier))
                    SharedXp.reward(p, Skills.COOKING, if (fishTier == null) 9.0 else FISH_XP[fishTier], level)
                    sendMessage(p, "You cook the $name.")
                    DaemonheimTasks.cooked(p, fishTier)
                }
                true
            }
        }
        if (!one()) return
        p.pulseManager.run(object : Pulse(4, p) {
            override fun pulse(): Boolean = !inInventory(p, Dg.obj(raw601)) || !one()
        })
    }

    /** A dish: [base] with [add] makes [makes] at a Cooking [level] for [xp]. */
    data class Dish(val base: Int, val add: Int, val makes: Int, val level: Int, val xp: Double)
    val DISHES: List<Dish> = buildList {
        add(Dish(BAKED_POTATO, GISSEL, GISSEL_POTATO, 1, 12.5)); add(Dish(BAKED_POTATO, EDICAP, EDICAP_POTATO, 1, 16.7))
        for (t in 0..9) {
            val fish = COOKED_FISH + 2 * t; val l = fishLevel(t)
            add(Dish(BAKED_POTATO, fish, FISH_POTATO + 2 * t, l + 3, DISH_XP[0][t]))
            add(Dish(FISH_POTATO + 2 * t, GISSEL, FISH_GISSEL + 2 * t, l + 6, DISH_XP[1][t]))
            add(Dish(FISH_POTATO + 2 * t, EDICAP, FISH_EDICAP + 2 * t, l + 9, DISH_XP[2][t]))
            // the fish last, onto a mushroom potato (ours: either order makes the dish)
            add(Dish(GISSEL_POTATO, fish, FISH_GISSEL + 2 * t, l + 6, DISH_XP[1][t]))
            add(Dish(EDICAP_POTATO, fish, FISH_EDICAP + 2 * t, l + 9, DISH_XP[2][t]))
        }
    }

    fun combine(p: Player, d: Dish) {
        if (getDynLevel(p, Skills.COOKING) < d.level) { sendMessage(p, "You need a cooking level of ${d.level} to make this."); return }
        if (!inInventory(p, Dg.obj(d.base)) || !inInventory(p, Dg.obj(d.add))) return
        removeItem(p, Dg.obj(d.base)); removeItem(p, Dg.obj(d.add))
        addItem(p, Dg.obj(d.makes))
        SharedXp.reward(p, Skills.COOKING, d.xp, d.level)
        DaemonheimTasks.made(p, Dg.obj(d.makes))
        sendMessage(p, "You make a ${itemDefinition(Dg.obj(d.makes)).name.lowercase()}.")
    }

    /**
     * The twelve crops (potato, gissel, edicap, then the nine herbs), each its Farming level and harvest XP. A crop's loc
     * at stage k is [CROPS] + 3i + k, the third grown (Harvest, Clear).
     */
    val CROP_LEVELS = listOf(1, 34, 68, 7, 18, 29, 40, 51, 62, 73, 84, 95)
    val CROP_XP = listOf(1.3, 3.5, 5.7, 15.0, 18.1, 21.9, 27.1, 34.4, 44.5, 58.1, 75.9, 98.6)
    fun produce(i: Int) = Dg.obj(when (i) { 0 -> RAW_POTATO; 1 -> GISSEL; 2 -> EDICAP; else -> GRIMY_HERBS + 2 * (i - 3) })

    /** Each stage takes [GROW] ticks (ours: "plants grow in minutes", "about 1 minute" for food). */
    const val GROW = 50

    /** Plants seed [i] in the empty patch [s]. */
    fun plant(p: Player, s: Scenery, i: Int, res: Resources) {
        if (getDynLevel(p, Skills.FARMING) < CROP_LEVELS[i]) { sendMessage(p, "You need a farming level of ${CROP_LEVELS[i]} to plant this."); return }
        if (!removeItem(p, Dg.obj(SEEDS + i))) return
        animate(p, PLANT_ANIM)
        val l = s.location
        SceneryBuilder.replace(s, s.transform(Dg.loc(CROPS + 3 * i)))
        res.left[l] = Random.nextInt(3, 7)
        sendMessage(p, "You plant the ${itemDefinition(Dg.obj(SEEDS + i)).name.lowercase()} in the patch.")
        submitWorldPulse(object : Pulse(GROW) {
            var stage = 0
            override fun pulse(): Boolean {
                val now = RegionManager.getObject(l.x, l.y, l.z, Dg.loc(CROPS + 3 * i + stage)) ?: return true
                stage++
                SceneryBuilder.replace(now, now.transform(Dg.loc(CROPS + 3 * i + stage)))
                return stage >= 2
            }
        })
    }

    /** The empty patch of [p]'s floor. */
    fun patch(p: Player): Int = Dg.loc(PATCHES[Dungeon.of(p)?.theme] ?: PATCH)

    /** Takes one crop from the grown patch [s]; the patch is empty again after its last. */
    fun harvest(p: Player, s: Scenery, i: Int, res: Resources) {
        if (freeSlots(p) == 0) { sendMessage(p, "Not enough space in your inventory."); return }
        animate(p, HARVEST_ANIM)
        addItem(p, produce(i))
        SharedXp.reward(p, Skills.FARMING, CROP_XP[i], CROP_LEVELS[i])
        if (res.take(s.location)) {
            SceneryBuilder.replace(s, s.transform(patch(p)))
            sendMessage(p, "The patch is empty.")
        }
    }

    /** A crop's (index, stage) for our loc [id], or null. */
    fun crop(id: Int): Pair<Int, Int>? = Dg.loc601(id)?.minus(CROPS)?.takeIf { it in 0 until 36 }?.let { it / 3 to it % 3 }
}

/**
 * The potions' effects (Herblore page, 2011-06): stat boosts of a + b% (weak, regular, strong), at most 125 in a combat
 * skill and 110 in another; stat restore and rejuvenation give back drained levels; cure clears poison and disease and
 * guards from them and dragonfire for 5, 10 or 20 minutes; weapon poison, used on a melee weapon, makes its hits poison.
 */
object Brews {
    private val BOOST = listOf(4 to 10, 5 to 14, 6 to 20)
    private val SKILL_BOOST = listOf(3 to 2, 4 to 4, 6 to 6)
    private val RESTORE = listOf(5 to 12, 7 to 17, 10 to 24)
    private val REJUVENATE = listOf(4 to 8, 7 to 15, 10 to 22)
    private val COMBAT = setOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)
    /** Weapon poison's first hit, in this world's hitpoints times five (the engine's severity): 48, 58, 68 life points. */
    val POISON = listOf(24, 29, 34)
    const val POISON_ATTR = "weapon-poison"; const val POISON_ITEM_ATTR = "weapon-poison:item"

    private fun boost(p: Player, skill: Int, ab: Pair<Int, Int>) {
        val base = getStatLevel(p, skill)
        val to = minOf(base + ab.first + base * ab.second / 100, if (skill in COMBAT) 125 else 110)
        if (getDynLevel(p, skill) < to) p.skills.setLevel(skill, to)
    }

    private fun restore(p: Player, skill: Int, ab: Pair<Int, Int>) {
        val base = getStatLevel(p, skill)
        if (getDynLevel(p, skill) < base) p.skills.setLevel(skill, minOf(base, getDynLevel(p, skill) + ab.first + base * ab.second / 100))
    }

    /** What potion [obj] (ours) does when drunk, or false if it isn't one that is drunk. */
    fun drink(p: Player, obj: Int): Boolean {
        val (pot, s) = Crafts.POTIONS.flatMap { q -> (0..2).map { q to it } }.firstOrNull { (q, k) -> Dg.obj(q.objs[k]) == obj } ?: return false
        when (pot.name) {
            "magic" -> boost(p, Skills.MAGIC, BOOST[s])
            "ranged" -> boost(p, Skills.RANGE, BOOST[s])
            "melee" -> { boost(p, Skills.ATTACK, BOOST[s]); boost(p, Skills.STRENGTH, BOOST[s]) }
            "defence" -> boost(p, Skills.DEFENCE, BOOST[s])
            "stat restore" -> (0 until Skills.NUM_SKILLS).filter { it != Skills.PRAYER && it != Skills.SUMMONING && it != Skills.HITPOINTS }.forEach { restore(p, it, RESTORE[s]) }
            "cure" -> {
                curePoison(p); removeTimer<Disease>(p)
                val ticks = listOf(500, 1000, 2000)[s]
                registerTimer(p, spawnTimer<PoisonImmunity>(ticks)); registerTimer(p, spawnTimer<DragonFireImmunity>(ticks))
            }
            "rejuvenation" -> {
                for (sk in listOf(Skills.PRAYER, Skills.SUMMONING)) {
                    val base = getStatLevel(p, sk)
                    p.skills.setLevel(sk, minOf(base, getDynLevel(p, sk) + REJUVENATE[s].first + base * REJUVENATE[s].second / 100))
                }
            }
            "gatherer's" -> listOf(Skills.WOODCUTTING, Skills.MINING, Skills.FISHING).forEach { boost(p, it, SKILL_BOOST[s]) }
            "artisan's" -> listOf(Skills.SMITHING, Skills.CRAFTING, Skills.FLETCHING, Skills.CONSTRUCTION, Skills.FIREMAKING).forEach { boost(p, it, SKILL_BOOST[s]) }
            "naturalist's" -> listOf(Skills.COOKING, Skills.FARMING, Skills.HERBLORE, Skills.RUNECRAFTING).forEach { boost(p, it, SKILL_BOOST[s]) }
            "survivalist's" -> listOf(Skills.AGILITY, Skills.HUNTER, Skills.THIEVING, Skills.SLAYER).forEach { boost(p, it, SKILL_BOOST[s]) }
            else -> return false
        }
        return true
    }

    /** The strength (0-2) of weapon poison [obj] (ours), or null. */
    fun poisonStrength(obj: Int): Int? = Crafts.POTIONS.first { it.name == "weapon poison" }.objs.indexOfFirst { Dg.obj(it) == obj }.takeIf { it >= 0 }
}

class ProvisionListeners : InteractionListener {
    override fun defineListeners() {
        if (Dg.locs.isEmpty()) return
        val branches = (0..9).map { Dg.obj(Provisions.BRANCHES + 2 * it) }.toIntArray()
        fun tier(id: Int, first601: Int) = Crafts.tierOfItem(id, first601)!!

        // firemaking: a tinderbox lights branches where the player stands
        on(branches, IntType.ITEM, "light") { p, node -> Provisions.light(p, tier(node.id, Provisions.BRANCHES)); true }
        onUseWith(IntType.ITEM, Dg.obj(Provisions.TINDERBOX), *branches) { p, used, with ->
            Provisions.light(p, tier(if (used.id == Dg.obj(Provisions.TINDERBOX)) with.id else used.id, Provisions.BRANCHES)); true
        }

        // a range: branches in, then lit with a tinderbox (it stays lit, ours)
        val range = Dg.locs(Provisions.RANGE)
        onUseWith(IntType.SCENERY, branches, *range) { p, used, with ->
            val t = tier(used.id, Provisions.BRANCHES)
            if (removeItem(p, used.id)) { SceneryBuilder.replace(with as Scenery, with.transform(Dg.like(with.id, Provisions.RANGE_LOGS + t))); sendMessage(p, "You put the branches in the range.") }
            true
        }
        val stoked = Dg.locs((0..9).map { Provisions.RANGE_LOGS + it })
        onUseWith(IntType.SCENERY, Dg.obj(Provisions.TINDERBOX), *stoked) { p, _, with ->
            val s = with as Scenery
            val t = Dg.loc601(s.id)!! - Provisions.RANGE_LOGS
            if (getDynLevel(p, Skills.FIREMAKING) < Provisions.fireLevel(t)) { sendMessage(p, "You need a firemaking level of ${Provisions.fireLevel(t)} to light these branches."); return@onUseWith true }
            content.skill.firemaking.FireCatch.strike(p) // the tinderbox's loop stops once it is lit, with the fire's sound
            SceneryBuilder.replace(s, s.transform(Dg.like(s.id, Provisions.RANGE_LIT + t)))
            SharedXp.reward(p, Skills.FIREMAKING, Provisions.FIRE_XP[t], Provisions.fireLevel(t))
            sendMessage(p, "The range is lit.")
            true
        }

        // cooking: raw food on a fire or a lit range; dishes put together in the pack
        val heats = Dg.locs((0..9).flatMap { listOf(Provisions.FIRE + it, Provisions.RANGE_LIT + it) })
        val raw = ((0..9).map { Dg.obj(Provisions.RAW_FISH + 2 * it) } + Dg.obj(Provisions.RAW_POTATO)).toIntArray()
        for (h in heats) onUseWith(IntType.SCENERY, raw, h) { p, used, with -> Provisions.cook(p, used.id - Dg.obj(0), with as Scenery); true }
        for (d in Provisions.DISHES) onUseWith(IntType.ITEM, Dg.obj(d.add), Dg.obj(d.base)) { p, used, with ->
            // either way round; a pair that makes two dishes (a fish on a baked potato or a gissel one) finds its own
            val ids = setOf(used.id, with.id)
            Provisions.DISHES.firstOrNull { setOf(Dg.obj(it.base), Dg.obj(it.add)) == ids }?.let { Provisions.combine(p, it) }
            true
        }

        // eating
        on(Provisions.HEALS.keys.toIntArray(), IntType.ITEM, "eat") { p, node ->
            if (!clockReady(p, Clocks.NEXT_EAT)) return@on true
            val item = node as Item
            if (!removeItem(p, Item(item.id, 1))) return@on true
            delayClock(p, Clocks.NEXT_EAT, 3); delayAttack(p, 3)
            animate(p, Provisions.EAT_ANIM)
            playAudio(p, org.rs09.consts.Sounds.EAT_2393) // the surface's eating sound (core.game.consumable.Food)
            heal(p, Provisions.HEALS[item.id]!! + DgFamiliars.foodBonus(p))
            sendMessage(p, "You eat the ${item.name.lowercase()}.")
            DaemonheimTasks.ate(p, item.id)
            true
        }

        // drinking, and weapon poison on the wielded weapon
        val potions = Crafts.POTIONS.flatMap { q -> q.objs.map { Dg.obj(it) } }.toIntArray()
        on(potions, IntType.ITEM, "drink") { p, node ->
            if (!clockReady(p, Clocks.NEXT_DRINK)) return@on true
            val item = node as Item
            if (Brews.poisonStrength(item.id) != null) return@on true
            if (!removeItem(p, Item(item.id, 1))) return@on true
            delayClock(p, Clocks.NEXT_DRINK, 3)
            animate(p, Provisions.DRINK_ANIM)
            playAudio(p, org.rs09.consts.Sounds.LIQUID_2401) // the surface's drinking sound (core.game.consumable.Potion)
            Brews.drink(p, item.id)
            addItem(p, Dg.obj(Provisions.VIAL))
            sendMessage(p, "You drink the ${item.name.lowercase()}.")
            true
        }
        on(potions, IntType.ITEM, "empty") { p, node ->
            if (removeItem(p, Item(node.id, 1))) { addItem(p, Dg.obj(Provisions.VIAL)); sendMessage(p, "You empty the vial.") }
            true
        }
        val poisons = Crafts.POTIONS.first { it.name == "weapon poison" }.objs.map { Dg.obj(it) }.toIntArray()
        val melee = Supplies.byName.filterKeys { n -> ResourceListeners.WEAPONS.any { n.endsWith(" $it") } }.values.toIntArray()
        for (poison in poisons) onUseWith(IntType.ITEM, poison, *melee) { p, used, with ->
            if (used.id == poison) applyPoison(p, poison, with.id) else applyPoison(p, poison, used.id); true
        }

        // farming: seeds in an empty patch, a grown crop harvested or cleared
        val patches = Dg.locs(Provisions.PATCHES.values + Provisions.PATCH)
        onUseWith(IntType.SCENERY, (0..11).map { Dg.obj(Provisions.SEEDS + it) }.toIntArray(), *patches) { p, used, with ->
            val res = Resources.of(p) ?: return@onUseWith true
            Provisions.plant(p, with as Scenery, used.id - Dg.obj(Provisions.SEEDS), res); true
        }
        val crops = (0 until 36).map { Dg.loc(Provisions.CROPS + it) }.toIntArray()
        on(patches + crops, IntType.SCENERY, "inspect") { p, node ->
            val c = Provisions.crop(node.id)
            sendMessage(p, if (c == null) "The patch is empty: seeds can be planted here." else "Something is growing in the patch.")
            true
        }
        on(crops, IntType.SCENERY, "harvest") { p, node ->
            val (i, stage) = Provisions.crop(node.id) ?: return@on true
            val res = Resources.of(p) ?: return@on true
            if (stage == 2) Provisions.harvest(p, node as Scenery, i, res)
            true
        }
        on(crops, IntType.SCENERY, "clear") { p, node ->
            SceneryBuilder.replace(node as Scenery, node.transform(Provisions.patch(p)))
            sendMessage(p, "You clear the patch.")
            true
        }
    }

    /**
     * Coats melee weapon [weapon] (ours) with weapon poison [obj]: its hits poison while it is wielded, until another
     * is coated or the floor ends and takes it (ours: the page gives no duration).
     */
    private fun applyPoison(p: Player, obj: Int, weapon: Int) {
        val s = Brews.poisonStrength(obj) ?: return
        if (!removeItem(p, Item(obj, 1))) return
        addItem(p, Dg.obj(Provisions.VIAL))
        p.setAttribute(Brews.POISON_ATTR, Brews.POISON[s]); p.setAttribute(Brews.POISON_ITEM_ATTR, weapon)
        sendMessage(p, "You coat the ${itemDefinition(weapon).name.lowercase()} in poison.")
    }
}
