package content.minigame.dungeoneering

import core.cache.def.impl.ItemDefinition
import core.game.node.entity.skill.Skills
import kotlin.random.Random

/**
 * What the start room's tables hold beside [Supplies.table]'s weapons and armour, as Daemonheim laid them (the wiki's
 * Dungeoneering pages). Cooked fish on the middle table, nine at complexity 1 to 3 and seven from 4, each on a tile of its
 * own picking. At 1 to 3, one tier-1 set of each style for the whole party on the side tables: a melee weapon of a random
 * kind, a longbow or shortbow with 75 arrows, an elemental staff with 150 air and 75 mind runes, and each style's body
 * and legs. From 4, a pickaxe and a hatchet only where the floor asks for them, an anti-dragon shield only where a dragon
 * can come, and 490 to 510 rusty coins. A fish or tool is of any tier up to the party's best level less 20 (at most tier 8).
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

    /** The side table's tools, shield and coins (complexity 4 to 6), for a party whose best Mining and Woodcutting are given. */
    fun tools(needs: Needs, mining: Int, woodcutting: Int, rnd: Random): List<Pair<String, Int>> =
        (if (needs.pickaxe) listOf("${M[cap(mining)]} pickaxe" to 1) else emptyList()) +
            (if (needs.hatchet) listOf("${M[cap(woodcutting)]} hatchet" to 1) else emptyList()) +
            (if (needs.dragon) listOf("Anti-dragon shield" to 1) else emptyList()) +
            listOf(COINS to (490..510).random(rnd))

    /** [n] fish for a party whose best Hitpoints is [hitpoints]. */
    fun fish(n: Int, hitpoints: Int, rnd: Random): List<String> = List(n) { FISH[rnd.nextInt(cap(hitpoints) + 1)] }

    /** The side tables' tiles in a start template (from its south-west, unturned; the same in all 100) and the middle table's. */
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

    /** Lays [d]'s fish, and its sets or its tools and coins, each pile on its own table tile. */
    fun lay(d: Dungeon, rnd: Random) {
        fun at(xy: Pair<Int, Int>) = d.map.tile(d.layout.start, xy.first, xy.second)
        val best = { skill: Int -> d.players.maxOf { core.api.getStatLevel(it, skill) } }
        val gear = if (d.settings.complexity <= 3) sets(rnd) else listOf(tools(needs(d), best(Skills.MINING), best(Skills.WOODCUTTING), rnd))
        for ((i, pile) in gear.withIndex()) for ((n, c) in pile) put(n, c, at(SIDE[i]))
        for (f in fish(if (d.settings.complexity <= 3) 9 else 7, best(Skills.HITPOINTS), rnd)) put(f, 1, at(MIDDLE.random(rnd)))
    }

    /** [n] of [name] on [l]: a stack as one, anything else one by one. */
    private fun put(name: String, n: Int, l: core.game.world.map.Location) {
        val id = (if (name == COINS) Smuggler.COINS else Supplies.byName[name]) ?: return
        if (ItemDefinition.forId(id).isStackable) DungeonDrops.place(id, n, l) else repeat(n) { DungeonDrops.place(id, 1, l) }
    }
}
