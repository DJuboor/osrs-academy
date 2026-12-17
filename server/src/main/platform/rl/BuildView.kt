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

    /** [styles]: melee, ranged and magic, each its hit chance and its max hit in hitpoints. */
    fun of(p: Player, styles: List<Pair<Double, Int>>, freeze: Boolean, heal: Boolean): List<Double> =
        LEVELS.map { p.skills.getStaticLevel(it) / 99.0 } + styles.flatMap { (chance, max) -> listOf(chance, max / 99.0) } +
            listOf(if (freeze) 1.0 else 0.0, if (heal) 1.0 else 0.0)
}
