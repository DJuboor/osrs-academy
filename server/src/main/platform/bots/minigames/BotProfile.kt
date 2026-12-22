package platform.bots.minigames

import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import kotlin.random.Random

/**
 * How well a bot plays: ticks between decisions, how often it does something pointless instead, and the hitpoint
 * fraction it eats at. The weights are the population's mix: most bots are ordinary, a few are sharp.
 */
enum class Competence(val reaction: IntRange, val mistakeRate: Double, val eatAt: Double, val weight: Int) {
    NOVICE(4..8, 0.15, 0.30, 25),
    AVERAGE(2..5, 0.07, 0.45, 45),
    SKILLED(1..3, 0.03, 0.50, 22),
    ELITE(1..2, 0.01, 0.55, 8);

    companion object {
        fun roll(): Competence = pick(values().toList()) { it.weight }
    }
}

/**
 * A bot's part in a game. [role] is the game's own role name, [levels] the skills that differ from 1 (hitpoints 10),
 * [gearTier] 0 (nothing) to 6 (dragon weapon, rune armour), [aggression] 0..1: how readily it picks a fight.
 */
data class BotProfile(
    val role: String,
    val levels: Map<Int, Int>,
    val gearTier: Int,
    val aggression: Double,
    val competence: Competence,
)

/** A game's roles and their weights; [roll] draws one. */
class RoleMix<R>(val weights: List<Pair<R, Int>>) {
    fun roll(): R = pick(weights) { it.second }.first
    /** The role the side is shortest of, by weight, so a side of five still gets one of each common role. */
    fun next(have: List<R>): R {
        val total = weights.sumOf { it.second }.toDouble()
        val n = have.size + 1
        return weights.maxByOrNull { (r, w) -> w / total * n - have.count { it == r } + Random.nextDouble(0.0, 0.01) }!!.first
    }
}

/** Level rolls: a centre and spread, clamped to 1..99 (hitpoints at least 10). */
object Levels {
    fun around(centre: Int, spread: Int): Int = (centre + (Random.nextDouble() + Random.nextDouble() - 1.0) * spread).toInt().coerceIn(1, 99)

    /** A combat build: attack, strength, defence, hitpoints, ranged, magic, prayer around [centre]. */
    fun combat(centre: Int, spread: Int = 10): Map<Int, Int> {
        val m = HashMap<Int, Int>()
        for (s in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)) m[s] = around(centre, spread)
        m[Skills.HITPOINTS] = around(centre + 3, spread).coerceAtLeast(10)
        m[Skills.PRAYER] = around(centre * 2 / 3, spread).coerceAtLeast(1)
        return m
    }

    /** The combat level [levels] give (Skills.calculateCombatLevel's, Summoning left out). */
    fun combatOf(levels: Map<Int, Int>): Int {
        fun l(s: Int) = levels[s] ?: if (s == Skills.HITPOINTS) 10 else 1
        val base = 0.25 * (l(Skills.DEFENCE) + l(Skills.HITPOINTS) + l(Skills.PRAYER) / 2)
        val melee = 0.325 * (l(Skills.ATTACK) + l(Skills.STRENGTH))
        val range = 0.325 * (l(Skills.RANGE) / 2 * 3)
        val magic = 0.325 * (l(Skills.MAGIC) / 2 * 3)
        return (base + maxOf(melee, range, magic)).toInt()
    }

    /** What a combat build's skills centre on for its combat level to come out about [combat]. */
    fun centreFor(combat: Int): Int = ((combat - 0.75) / 1.233).toInt().coerceIn(1, 99)

    /** Combat levels the places of a side stand off the person each is built around: some under, some over, even on the whole. */
    private val OFFSETS = intArrayOf(0, -6, 6, -12, 12, -3, 3, -9, 9)

    /**
     * The combat level of the bot in [place] (0, 1, 2, ...) of its side, for a game [people] are in: built around each person
     * in turn, a few levels either way. Both sides ask with the same places, so they come out as strong as each other and
     * neither is above what the people can fight. Null with no person in the game: the game's own mix of levels.
     */
    fun matched(people: Collection<Player>, place: Int): Int? {
        if (people.isEmpty()) return null
        val levels = people.map { it.properties.currentCombatLevel }.sorted()
        return (levels[place % levels.size] + OFFSETS[place / levels.size % OFFSETS.size]).coerceIn(3, 126)
    }

    /** Gear a bot of these attack and defence levels can wear: one tier per 10 levels, as the metals ask (1/5/20/30/40/60), and members' kit (Barrows, whip, godsword) from 70. */
    fun tierFor(attack: Int, defence: Int): Int {
        val lv = minOf(attack, defence)
        return when {
            lv >= 70 -> 7
            lv >= 60 -> 6
            lv >= 40 -> 5
            lv >= 30 -> 4
            lv >= 20 -> 3
            lv >= 5 -> 2
            else -> 1
        }
    }
}

fun <T> pick(items: List<T>, weight: (T) -> Int): T {
    var r = Random.nextInt(items.sumOf(weight).coerceAtLeast(1))
    for (i in items) { r -= weight(i); if (r < 0) return i }
    return items.last()
}
