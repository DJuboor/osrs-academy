package content.minigame.dungeoneering

import core.cache.def.impl.ItemDefinition
import core.game.node.entity.skill.Skills
import kotlin.random.Random

/**
 * What the start room's tables hold beside [Supplies.table]'s weapons and armour, as Daemonheim laid them (the wiki's
 * Dungeoneering pages). Cooked fish on the middle table, nine at complexity 1 to 3 and seven from 4. At 1 to 3, one
 * tier-1 set of each style for the whole party on the side tables: a melee weapon of a random kind, a longbow or
 * shortbow with 75 arrows, an elemental staff with 150 air and 75 mind runes, and each style's body and legs. From 4, a pickaxe and a
 * hatchet only where the floor asks for them, and 490 to 510 rusty coins. At any, an anti-dragon shield
 * where a dragon can come. A fish or tool is of any tier up to the party's best level less 20 (at most tier 8).
 * With world.dg_start_one_set ([party]), from 4 the side tables also hold one set for the whole party, whatever its size:
 * an armour piece and a weapon roll of the party's best style at its top tier, and a lower-tier spare roll of any style.
 */
object StartRoom {
    private val M = Supplies.METALS; private val L = Supplies.LEATHERS; private val C = Supplies.CLOTHS; private val W = Supplies.WOODS

    /** The highest tier (0-7) a level of [level] finds: the level less 20, one tier a ten levels, at most tier 8 (Katagon). */
    fun cap(level: Int): Int = ((level - 20) / 10).coerceIn(0, 7)

    /** What a floor asks for: a pickaxe, a hatchet, an anti-dragon shield. */
    data class Needs(val pickaxe: Boolean = false, val hatchet: Boolean = false, val dragon: Boolean = false)

    val ELEMENTAL_STAVES = listOf("Air staff", "Water staff", "Earth staff", "Fire staff")
    val MELEE_WEAPONS = listOf("battleaxe", "dagger", "longsword", "maul", "rapier", "spear", "warhammer", "2h sword")
    val FISH = listOf("Heim crab", "Red-eye", "Dusk eel", "Giant flatfish", "Short-finned eel", "Web snipper", "Bouldabass", "Salve eel")
    const val COINS = "Coins"

    /** The side tables' piles: one tier-1 set of each style (complexity 1 to 3). */
    fun sets(rnd: Random): List<List<Pair<String, Int>>> = listOf(
        listOf("${M[0]} ${if (rnd.nextBoolean()) "platebody" else "chainbody"}" to 1, "${M[0]} platelegs" to 1, "${M[0]} ${MELEE_WEAPONS.random(rnd)}" to 1),
        listOf("${L[0]} body" to 1, "${L[0]} chaps" to 1, "${W[0]} ${if (rnd.nextBoolean()) "longbow" else "shortbow"}" to 1, "${M[0]} arrows" to 75),
        listOf("${C[0]} robe top" to 1, "${C[0]} robe bottom" to 1, ELEMENTAL_STAVES.random(rnd) to 1, "Air rune" to 150, "Mind rune" to 75))

    private fun shield(needs: Needs): List<Pair<String, Int>> = if (needs.dragon) listOf("Anti-dragon shield" to 1) else emptyList()

    /** The side table's tools, shield and coins (complexity 4 to 6), for a party whose best Mining and Woodcutting are given. */
    fun tools(needs: Needs, mining: Int, woodcutting: Int, rnd: Random): List<Pair<String, Int>> =
        (if (needs.pickaxe) listOf("${M[cap(mining)]} pickaxe" to 1) else emptyList()) +
            (if (needs.hatchet) listOf("${M[cap(woodcutting)]} hatchet" to 1) else emptyList()) +
            shield(needs) + listOf(COINS to (490..510).random(rnd))

    enum class Style { MELEE, RANGED, MAGIC }

    /** The party's one set (complexity 4 to 6, world.dg_start_one_set): an armour piece, a weapon roll, a spare roll. */
    data class PartySet(val armour: List<Pair<String, Int>>, val primary: List<Pair<String, Int>>, val secondary: List<Pair<String, Int>>)

    /** [tier]'s armour piece [piece] of [style]: 601 names each "<material> <piece>", Ecto's run together (Ectorobe top). */
    fun armourName(style: Style, tier: Int, piece: String): String {
        val mat = when (style) { Style.MELEE -> M; Style.RANGED -> L; Style.MAGIC -> C }[tier]
        return if (mat == "Ecto") "$mat$piece" else "$mat $piece"
    }

    private fun pieces(style: Style, rnd: Random): List<String> = when (style) {
        Style.MELEE -> listOf("full helm", if (rnd.nextBoolean()) "platebody" else "chainbody", "platelegs", "gauntlets", "boots", "kiteshield")
        Style.RANGED -> listOf("coif", "body", "chaps", "vambraces", "boots")
        Style.MAGIC -> listOf("hood", "robe top", "robe bottom", "gloves", "shoes")
    }

    /** The combat runes a Magic level of [magic] casts with: mind for strikes, chaos for bolts, blood from waves. */
    fun combatRune(magic: Int): String = when { magic < 17 -> "Mind rune"; magic < 62 -> "Chaos rune"; else -> "Blood rune" }

    private fun runes(magic: Int, each: IntRange, rnd: Random): List<Pair<String, Int>> =
        (listOf("Air rune", combatRune(magic)) + listOf("Water rune", "Earth rune", "Fire rune").shuffled(rnd).take(1)).take(2 + rnd.nextInt(2)).map { it to each.random(rnd) }

    /** A weapon roll of [style] at [tier]: [arrows] with a longbow; [runes] of each kind, some essence and maybe a staff. */
    private fun roll(style: Style, tier: Int, magic: Int, arrows: IntRange, runes: IntRange, staff: Boolean, rnd: Random): List<Pair<String, Int>> = when (style) {
        Style.MELEE -> listOf("${M[tier]} ${MELEE_WEAPONS.random(rnd)}" to 1)
        Style.RANGED -> listOf("${W[tier]} longbow" to 1, "${M[tier]} arrows" to arrows.random(rnd))
        Style.MAGIC -> runes(magic, runes, rnd) + (0 until rnd.nextInt(3)).map { "Rune essence" to (20..40).random(rnd) } +
            (if (staff) listOf(ELEMENTAL_STAVES.random(rnd) to 1) else emptyList())
    }

    /** The party's one set for its best levels in [level] (a skill's best): the spare a lower tier than the party could use in ITS style. */
    fun party(level: (Int) -> Int, rnd: Random): PartySet {
        val melee = maxOf(level(Skills.ATTACK), level(Skills.STRENGTH)); val magic = level(Skills.MAGIC)
        val (style, best) = listOf(Style.MELEE to melee, Style.RANGED to level(Skills.RANGE), Style.MAGIC to magic).maxByOrNull { it.second }!!
        val top = cap(best)
        val second = Style.values().random(rnd)
        val secondLevel = when (second) { Style.MELEE -> level(Skills.ATTACK); Style.RANGED -> level(Skills.RANGE); Style.MAGIC -> magic }
        val low = cap(secondLevel).let { if (it == 0) 0 else rnd.nextInt(it) }
        return PartySet(listOf(armourName(style, top, pieces(style, rnd).random(rnd)) to 1),
            roll(style, top, magic, 100..110, 20..40, true, rnd),
            roll(second, low, minOf(secondLevel, magic), 30..39, 10..20, rnd.nextInt(5) == 0, rnd))
    }

    /** [n] fish for a party whose best Hitpoints is [hitpoints]. */
    fun fish(n: Int, hitpoints: Int, rnd: Random): List<String> = List(n) { FISH[rnd.nextInt(cap(hitpoints) + 1)] }

    /**
     * The tiles with a table's top in a start template (from its south-west, unturned; the same in all 100): the side
     * tables' two each, their ends (9 and 12 along the wall) being the carved pillars that hold them up, and the middle table's.
     */
    val SIDE = listOf(10 to 14, 11 to 14, 14 to 10, 14 to 11)
    val MIDDLE = listOf(9 to 10, 10 to 10, 11 to 10, 9 to 11, 10 to 11, 11 to 11)

    /** What [d] asks for: a pickaxe, a hatchet, an anti-dragon shield. */
    fun needs(d: Dungeon): Needs {
        val doors = d.layout.doors.values.filterIsInstance<Door.Skill>()
        val puzzles = d.map.plan.values.mapNotNull { Puzzle.of(it.template) }.toSet()
        return Needs(
            pickaxe = doors.any { it.skill == Skills.MINING } || puzzles.any { it in PICKAXE_PUZZLES } || d.boss in PICKAXE_BOSSES,
            hatchet = doors.any { it.skill == Skills.WOODCUTTING } || puzzles.any { it in HATCHET_PUZZLES },
            dragon = comes(d).any { "dragon" in it.lowercase() })
    }
    /** The puzzles a pickaxe or a hatchet is used in (their code asks Mining or Woodcutting), and the bosses a pickaxe is. */
    private val PICKAXE_PUZZLES = setOf(Puzzle.COLLAPSING_ROOM, Puzzle.KEYSTONE_BRIDGE, Puzzle.STATUE_BRIDGE, Puzzle.RETURN_THE_FLOW, Puzzle.THREE_STATUE_WEAPON, Puzzle.TEN_STATUE_WEAPON)
    private val HATCHET_PUZZLES = setOf(Puzzle.FLOWER_ROOTS, Puzzle.HUNTER_FERRET)
    private val PICKAXE_BOSSES = setOf(Boss.GLUTTONOUS_BEHEMOTH, Boss.BULWARK_BEAST)

    /** The kinds a room of [d] may hold alone (one monster: the most a room asks), as Monsters.room picks them. */
    private fun comes(d: Dungeon): List<String> {
        val names = Monsters.EVERY_FLOOR + Monsters.THEMED[d.theme].orEmpty()
        val each = (d.monsterLevel * 1.5).toInt().coerceAtLeast(1)
        val weakest = names.associateWith { n -> Monsters.pick(n, 1, d.theme)?.let { core.cache.def.impl.NPCDefinition.forId(it).combatLevel } ?: Int.MAX_VALUE }
        val most = maxOf(each * 3 / 2, weakest.values.minOrNull() ?: 0)
        return names.filter { weakest.getValue(it) <= most }
    }

    /** Lays [d]'s fish on the middle table, its sets or its tools, shield and coins on the side tables, and a set's shield and [more] on any of them. */
    fun lay(d: Dungeon, rnd: Random, more: List<Pair<String, Int>>) {
        val best = { skill: Int -> d.players.maxOf { core.api.getStatLevel(it, skill) } }
        val tools = { listOf(tools(needs(d), best(Skills.MINING), best(Skills.WOODCUTTING), rnd)) }
        val gear = if (d.settings.complexity <= 3) sets(rnd)
            else if (core.ServerConstants.DG_START_ONE_SET) party(best, rnd).let { listOf(it.armour, it.primary, it.secondary) } + tools()
            else tools()
        val laid = (SIDE + MIDDLE).associateWith { 0 }.toMutableMap()
        /** On whichever of [tops] has the least on it, so what lies there is spread over them. */
        fun lay(thing: Pair<String, Int>, tops: List<Pair<Int, Int>>) {
            val top = tops.shuffled(rnd).minByOrNull { laid.getValue(it) }!!
            laid[top] = laid.getValue(top) + 1
            put(thing.first, thing.second, d.map.tile(d.layout.start, top.first, top.second))
        }
        gear.flatten().forEach { lay(it, SIDE) }
        fish(if (d.settings.complexity <= 3) 9 else 7, best(Skills.HITPOINTS), rnd).forEach { lay(it to 1, MIDDLE) }
        // the three sets fill the side tables: below 4 the shield goes where there is room
        if (d.settings.complexity <= 3) shield(needs(d)).forEach { lay(it, SIDE + MIDDLE) }
        more.forEach { lay(it, SIDE + MIDDLE) }
    }

    /** [n] of [name] on [l]: a stack as one, anything else one by one. */
    private fun put(name: String, n: Int, l: core.game.world.map.Location) {
        val id = if (name == COINS) Smuggler.COINS else DungeonDrops.id(name)
        if (ItemDefinition.forId(id).isStackable) DungeonDrops.place(id, n, l) else repeat(n) { DungeonDrops.place(id, 1, l) }
    }
}
