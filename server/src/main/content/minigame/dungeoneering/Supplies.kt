package content.minigame.dungeoneering

import content.data.skill.SkillingTool
import content.item.Toolbelt
import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills

/**
 * What a player is given as a floor starts, as the Complexity page has it (2010-04, 2011-08): "Armour and weapons are
 * provided (the type depends on your levels in Attack, Ranged and Magic)" at complexities 1 and 2, armour alone at 3
 * (whose players smith their weapons), neither from 4 (where they make armour too), where the start room's tables hold a
 * few instead ([table]); and food by the difficulty set (main
 * page, 2010-09) at every one. The type is the player's strongest style by level; the gear is the first tier, the pages
 * giving none higher (no full promethium at 99 Defence). The tools a complexity's skills need come in the pack,
 * but not one the toolbelt stands in for ([beltCovers]).
 */
object Supplies {
    val METALS = listOf("Novite", "Bathus", "Marmaros", "Kratonite", "Fractite", "Zephyrium", "Argonite", "Katagon", "Gorgonite", "Promethium", "Primal")
    val LEATHERS = listOf("Protoleather", "Subleather", "Paraleather", "Archleather", "Dromoleather", "Spinoleather", "Gallileather", "Stegoleather", "Megaleather", "Tyrannoleather", "Sagittarian")
    val CLOTHS = listOf("Salve", "Wildercress", "Blightleaf", "Roseblood", "Bryll", "Duskweed", "Soulbell", "Ecto", "Runic", "Spiritbloom", "Celestial")
    val WOODS = listOf("Tangle gum", "Seeping elm", "Blood spindle", "Utuku", "Spinebeam", "Bovistrangler", "Thigat", "Corpsethorn", "Entgallow", "Grave creeper", "Sagittarian")

    private val FISH = listOf("Heim crab", "Red-eye", "Dusk eel", "Giant flatfish", "Short-finned eel", "Web snipper", "Bouldabass", "Salve eel", "Blue crab", "Cave moray")
    private val TIER_WORDS: List<Pair<String, Int>> by lazy {
        (FISH.flatMap { listOf(it, "Raw $it", "Burnt $it") }.map { it to FISH.indexOf(it.removePrefix("Raw ").removePrefix("Burnt ")) } +
            listOf(METALS, LEATHERS, CLOTHS, WOODS, LEATHERS.dropLast(1).map { it.removeSuffix("leather") + "mastyx" }).flatMap { f -> f.mapIndexed { t, w -> w to t } })
            .sortedByDescending { it.first.length }
    }

    /** The cache writes the eighth cloth's pieces as one word (Ectoshoes). */
    private val ONE_WORD = Regex("^Ecto(?=[a-z])")

    /** A Daemonheim item's tier, 1 to 11, by the fish it is or the metal, hide, cloth or wood its name begins with. */
    fun tier(id: Int): Int? {
        if (id !in Dg.DUNGEON_OBJS) return null
        val name = ItemDefinition.forId(id)?.name?.replace(ONE_WORD, "Ecto ") ?: return null
        return TIER_WORDS.firstOrNull { (w, _) -> name == w || name.startsWith("$w ") }?.let { it.second + 1 }
    }

    /** A floor's rock, tree or other node named for a tiered material, examined with its tier. */
    @JvmStatic fun examineLoc(p: Player, id: Int): String? {
        if (Dungeon.of(p) == null) return null
        val def = core.cache.def.impl.SceneryDefinition.forId(id) ?: return null
        val name = def.name ?: return null
        val tier = TIER_WORDS.firstOrNull { (w, _) -> name == w || name.startsWith("$w ") }?.second ?: return null
        return "${def.examine} (Tier ${tier + 1})"
    }

    /**
     * The icefiend's daggers (their 2011 pages: "a 20% chance to deal an extra 50 magic damage with each hit", 100 with a
     * flameburst defender): 5 of our hitpoints, 10 with the defender, on a melee hit that lands.
     */
    @JvmStatic fun iceDagger(attacker: core.game.node.entity.Entity?, victim: core.game.node.entity.Entity?, hit: Int) {
        val p = attacker as? Player ?: return
        if (victim == null || hit <= 0) return
        val weapon = p.equipment[3]?.name ?: return
        if (!weapon.startsWith("Frostbite dagger") && !weapon.startsWith("Hailstorm dagger")) return
        if (core.tools.RandomFunction.random(5) != 0) return
        val extra = if (p.equipment[5]?.name?.startsWith("Flameburst defender") == true) 10 else 5
        victim.impactHandler.manualHit(p, extra, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
    }

    /** An item's examine with its tier after it, for one of Daemonheim's tiered items. */
    @JvmStatic fun examine(id: Int): String? = tier(id)?.let { "${ItemDefinition.forId(id).examine} (Tier $it)" }

    /** Our objs by name, unbound (601's Dungeoneering objs, shifted): the first of each name. */
    val byName: Map<String, Int> by lazy {
        Dg.DUNGEON_OBJS.mapNotNull { id -> ItemDefinition.forId(id)?.takeIf { it.isUnnoted }?.name?.let { it to id } }
            .filter { it.first != "null" }.distinctBy { it.first }.toMap()
    }

    /** A thing the start room's tables can hold, at a tier (0-10): it is used with every one of [skills]. */
    private class Laid(vararg val skills: Int, val at: (Int) -> List<Pair<String, Int>>)
    private val TABLE_WEAPONS = ResourceListeners.WEAPONS.map { w -> Laid(Skills.ATTACK) { t -> listOf("${METALS[t]} $w" to 1) } } +
        listOf("shortbow", "longbow").map { b -> Laid(Skills.RANGE) { t -> listOf("${WOODS[t]} $b" to 1, "${METALS[t]} arrows" to 100) } } +
        // the wind spell a caster of the staff's level has: strike, bolt (17), blast (41) or wave (62)
        Laid(Skills.MAGIC) { t -> listOf("${WOODS[t]} staff" to 1, "Air rune" to 100, (when { t < 2 -> "Mind"; t < 5 -> "Chaos"; t < 7 -> "Death"; else -> "Blood" } + " rune") to 75) }
    private val TABLE_ARMOUR = listOf("full helm", "platebody", "chainbody", "platelegs", "kiteshield", "gauntlets", "boots").map { a -> Laid(Skills.DEFENCE) { t -> listOf("${METALS[t]} $a" to 1) } } +
        listOf("coif", "body", "chaps", "vambraces").map { a -> Laid(Skills.DEFENCE, Skills.RANGE) { t -> listOf("${LEATHERS[t]} $a" to 1) } } +
        listOf("hood", "robe top", "robe bottom", "gloves", "shoes").map { a -> Laid(Skills.DEFENCE, Skills.MAGIC) { t -> listOf("${CLOTHS[t]} $a" to 1) } }

    /** The highest tier (0-7) the tables hold for [level]: "skill level-20", and "up to tier 8 equipment" (the Rooms page, fetched 2026-12-17; none of 2010 to 2013 names a tier). */
    private fun tableTier(level: Int): Int = (level / 10 - 2).coerceIn(0, 7)

    /**
     * What lies on the start room's tables, a list a table: from complexity 3 "a small selection of weapons", from 4 "of
     * weapons and armor" (RuneHQ's guide, 2012-02; the Rooms page, 2012-02, has the items there random). Ours: two of each for
     * every member of the [party], each of any tier up to its [tableTier] for the party's best [level] in what it is used with.
     */
    fun table(complexity: Int, party: Int, rnd: kotlin.random.Random, level: (Int) -> Int): List<List<Pair<String, Int>>> {
        fun some(of: List<Laid>) = List(2 * party) { of.random(rnd).let { l -> l.at(rnd.nextInt(tableTier(l.skills.minOf(level)) + 1)) } }
        return (if (complexity >= 3) some(TABLE_WEAPONS) else emptyList()) + (if (complexity >= 4) some(TABLE_ARMOUR) else emptyList())
    }

    /** Lays the start room's [table] on its tables, any table's tiles in turn, and [StartRoom]'s fish, sets, tools and coins. */
    fun lay(d: Dungeon) {
        val rnd = kotlin.random.Random(d.seed xor 0x7ab1e)
        StartRoom.lay(d, rnd)
        val base = d.map.roomBase(d.layout.start)
        val tiles = (0 until 16).flatMap { x -> (0 until 16).map { y -> base.transform(x, y, 0) } }
            .filter { l -> core.game.world.map.RegionManager.getObject(l.x, l.y, l.z, -1, 10)?.name == "Table" }.shuffled(rnd)
        if (tiles.isEmpty()) return
        for ((i, stack) in table(d.settings.complexity, d.partySize, rnd) { skill -> d.players.maxOf { getStatLevel(it, skill) } }.withIndex()) for ((name, n) in stack)
            DungeonDrops.place(DungeonDrops.id(name), n, tiles[i % tiles.size])
    }

    /** [p]'s kit for [s], as obj names and counts. */
    fun kit(p: Player, s: DungeonSettings): List<Pair<String, Int>> {
        val melee = maxOf(getStatLevel(p, Skills.ATTACK), getStatLevel(p, Skills.STRENGTH))
        val ranged = getStatLevel(p, Skills.RANGE); val magic = getStatLevel(p, Skills.MAGIC)
        val armour = s.complexity <= 3; val weapons = s.complexity <= 2
        val kit = ArrayList<Pair<String, Int>>()
        when {
            magic > melee && magic >= ranged -> {
                if (armour) kit += listOf("${CLOTHS[0]} hood" to 1, "${CLOTHS[0]} robe top" to 1, "${CLOTHS[0]} robe bottom" to 1)
                if (weapons) kit += listOf("${WOODS[0]} staff" to 1, "Air rune" to 150, "Mind rune" to 100, "Water rune" to 60, "Earth rune" to 60, "Fire rune" to 60)
            }
            ranged > melee -> {
                if (armour) kit += listOf("${LEATHERS[0]} coif" to 1, "${LEATHERS[0]} body" to 1, "${LEATHERS[0]} chaps" to 1)
                if (weapons) kit += listOf("${WOODS[0]} shortbow" to 1, "${METALS[0]} arrows" to 150)
            }
            else -> {
                if (armour) kit += listOf("${METALS[0]} full helm" to 1, "${METALS[0]} platebody" to 1, "${METALS[0]} platelegs" to 1, "${METALS[0]} kiteshield" to 1)
                // Frozen floors are weak to crush (Equipment page): the warhammer
                if (weapons) kit += "${METALS[0]} warhammer" to 1
            }
        }
        kit += "Heim crab" to (2 + 2 * s.difficulty)
        val tools = TOOLS.take(when (s.complexity) { 1 -> 0; 2 -> 2; else -> 4 })
        kit += tools.filter { t -> byName[t]?.let { !beltCovers(p, it) } ?: true }.map { it to 1 }
        return kit
    }

    /**
     * The floor's tools the toolbelt stands in for (the belt is this world's): its hammer,
     * tinderbox, knife, chisel, needle, thread and fly fishing rod for theirs ([Dg.BELT]), and a belt pickaxe or hatchet
     * for each tier whose level its own reaches (a rune hatchet, 41, for Novite to Fractite, 40); by floor obj, the belt's
     * objs and that level.
     */
    private val beltTwins: Map<Int, Pair<List<Int>, Int>> by lazy {
        val single = Dg.BELT.map { (tool601, belt) -> Dg.obj(tool601) to (listOf(belt) to 0) }
        val graded = GatherTool.values().flatMap { g ->
            (0..10).map { t -> Dg.obj(g.first601 + 2 * t) to ((if (g == GatherTool.PICKAXE) Toolbelt.PICKAXES else Toolbelt.AXES) to g.level(t)) }
        }
        (single + graded).toMap()
    }

    /** Whether [p]'s toolbelt holds a tool that stands for the floor's [id] (Toolbelt.holds asks, so every check finds it). */
    fun beltCovers(p: Player, id: Int): Boolean {
        if (id !in Dg.DUNGEON_OBJS) return false
        val (belt, level) = beltTwins[id] ?: return false
        return belt.any { (SkillingTool.forId(it)?.level ?: 0) >= level && Toolbelt.holds(p, it) }
    }

    private val TOOLS = listOf("Novite hatchet", "Tinderbox", "Novite pickaxe", "Hammer")

    /** Gives [p] the kit, its armour and weapon worn; a pickaxe in the weapon's place is no weapon. */
    fun give(p: Player, s: DungeonSettings) {
        for ((name, n) in kit(p, s)) {
            val id = byName[name] ?: continue
            if (n == 1 && name !in TOOLS && equipSlot(id) != null) equip(p, id) else addItemOrDrop(p, id, n)
        }
    }

    private fun equip(p: Player, id: Int) {
        val item = core.game.node.item.Item(id)
        if (!p.equipment.add(item, true, false)) addItemOrDrop(p, id)
    }
}
