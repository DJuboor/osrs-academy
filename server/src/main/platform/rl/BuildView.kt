package platform.rl

import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills

/**
 * The `build` entry, the last of every task's view: the player's own build in one block, laid out alike in every task, so
 * one network reads any account the same way (research/rl/kernel's build.rs is its copy). Each task measures its styles with
 * its own fight's rolls and lays them here with [of].
 */
object BuildView {
    const val ENTRY = "build"
    val COLUMNS = listOf("attack", "defence", "strength", "hitpoints", "ranged", "prayer", "magic", "melee_hit_chance", "melee_max_hit",
        "ranged_hit_chance", "ranged_max_hit", "magic_hit_chance", "magic_max_hit", "can_freeze", "can_heal_others")
    const val DOC = "the player's own build, the same in every task: its seven levels / 99, untouched by potions and drains; for melee, " +
        "ranged and magic the hit chance (0-1) and the max hit / 99 of the gear it would attack with in that style, at its levels now, " +
        "against the one it attacks, else the nearest in its view (in a match, its focus), both 0 for a style it has no weapon or spell " +
        "for and with no one to read it against; whether it can cast a freeze now (the spell, its runes and level); whether it can heal " +
        "another player now"

    /** The `mates` entry of a boss's room: each of up to [MATES] teammates, [MATE] a teammate. */
    const val MATES = 3
    val MATE = listOf("present", "melee", "ranged", "magic", "attack", "defence", "strength", "hitpoints", "ranged_level", "prayer", "magic_level", "can_freeze", "can_heal_others")
    val MATE_COLUMNS = (1..MATES).flatMap { k -> MATE.map { "mate_${k}_$it" } }
    const val MATES_DOC = "what each of this player's teammates brings (a party's other players, the first $MATES in their order: as they came " +
        "into a team's fight, else the room's; zeros for none), thirteen each: there is one; it can attack in melee, ranged, magic now (the set " +
        "and what it shoots or casts still carried); its seven levels / 99, untouched by potions and drains (hitpoints: its most); whether it can " +
        "cast a freeze now; whether it can heal another player now"

    /** A teammate's columns: [styles] melee, ranged and magic, whether it can attack in each now. */
    fun mate(p: Player, styles: List<Boolean>): List<Double> = listOf(1.0) + styles.map { if (it) 1.0 else 0.0 } + LEVELS.map { p.skills.getStaticLevel(it) / 99.0 } + listOf(0.0, 0.0)

    /** The levels in a loadout text's order. */
    private val LEVELS = listOf(Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.HITPOINTS, Skills.RANGE, Skills.PRAYER, Skills.MAGIC)

    internal fun levels(p: Player) = LEVELS.map { p.skills.getStaticLevel(it) / 99.0 }

    /** [styles]: melee, ranged and magic, each its hit chance and its max hit in hitpoints. */
    fun of(p: Player, styles: List<Pair<Double, Int>>, freeze: Boolean, heal: Boolean): List<Double> =
        levels(p) + styles.flatMap { (chance, max) -> listOf(chance, max / 99.0) } +
            listOf(if (freeze) 1.0 else 0.0, if (heal) 1.0 else 0.0)
}

/**
 * The `player_builds` entry of the games that list the other players in view (the Fight Pit, Castle Wars, Clan Wars, Stealing
 * Creation), just before `build`: a short row for each slot of the task's own list, under its slot's name. One entry holds
 * teammates and enemies: Castle Wars' and Stealing Creation's lists mix them, and the same slot holds one, then the other.
 */
object PlayerBuilds {
    const val ENTRY = "player_builds"
    /** An enemy's columns, and a teammate's: its levels behind the styles, what a task adds after them. */
    val SHOWN = listOf("can_melee", "can_ranged", "can_magic")
    val MATE = SHOWN + BuildView.COLUMNS.take(7).map { "level_$it" }

    private const val ENEMY_DOC = "For an enemy, what a person sees: can_melee, can_ranged and can_magic are 1 for the style of the weapon in its hands and for each " +
        "style a piece of armour on it attacks best in (robes: magic, dragonhide: ranged), so an enemy in robes holding a whip shows both"
    private const val MATE_DOC = "For a teammate, what it can do: can_melee, can_ranged and can_magic are 1 for each style it has the gear to attack in (magic: and a spell it " +
        "has the level and runes for), then its seven levels / 99, untouched by potions and drains (its hitpoints level is its most hitpoints)"

    /** The entry for [list]'s slots, [columns] by name; [mates]: it may hold teammates; [more]: what its further columns say. */
    internal fun entry(list: String, columns: List<String>, mates: Boolean, more: String = "") = Duel.Entry(ENTRY, columns.size, "what the players in the $list entry's slots " +
        "can do, each slot's columns under the slot's name and in its order. $ENEMY_DOC. " + (if (mates) "$MATE_DOC. " else "") + more +
        (if (mates) "A column told of the other kind of player alone is 0, as an empty slot's all are" else "An empty slot's are 0"), columns)

    /** The styles what [o] wears shows: its weapon's, and each one a piece seen on it (no ring, no ammunition) attacks best in. */
    fun shown(o: Player): List<Double> {
        val on = Duel.style(o).toMutableList()
        for (slot in 0 until 12) if (slot != 3) o.equipment[slot]?.let { item ->
            val b = Duel.bonuses(item.id)
            val a = listOf(maxOf(b[0], b[1], b[2]), b[4], b[3])
            a.indices.firstOrNull { k -> a[k] > 0 && a.indices.all { it == k || a[it] < a[k] } }?.let { on[it] = 1.0 }
        }
        return on
    }

    /** A teammate's columns: the styles it [can] attack in, its levels. */
    fun mate(o: Player, can: List<Boolean>): List<Double> = can.map { if (it) 1.0 else 0.0 } + BuildView.levels(o)
}
