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

        /** One for a foe made for a person: no beginner, and as often skilled as not. */
        fun rival(): Competence = maxOf(roll(), if (Random.nextBoolean()) SKILLED else AVERAGE)

        /** One for a side's [maxed] player, who is no beginner, or for anyone else. */
        fun roll(maxed: Boolean): Competence = roll().let { if (maxed) maxOf(it, SKILLED) else it }

        /**
         * How well the bot in [place] of a side plays, for a side built around people of about combat level [combat]: every
         * level of play has a few of each, more novices among low levels and more sharp players near the top. The same place
         * gives the same answer on both sides, and the maxed player's ([Levels.maxed]) is a sharp one.
         */
        fun at(place: Int, combat: Int): Competence {
            val t = ((combat - 3) / 123.0).coerceIn(0.0, 1.0)
            val shares = doubleArrayOf(0.40 - 0.32 * t, 0.45 - 0.13 * t, 0.12 + 0.26 * t)
            var f = ((place + 1) * 0.618034) % 1.0 // spread evenly however many places a side has
            var c = ELITE
            for ((i, share) in shares.withIndex()) { if (f < share) { c = values()[i]; break }; f -= share }
            return if (Levels.maxed(place)) maxOf(c, SKILLED) else c
        }
    }
}

/**
 * A bot's part in a game. [role] is the game's own role name, [levels] the skills that differ from 1 (hitpoints 10),
 * [gearTier] 0 (nothing) to 7 (Barrows, whip, godsword), [aggression] 0..1: how readily it picks a fight.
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

    /** The role of [place] (0, 1, 2, ...) on a side: dealt by weight, and the same on every side that asks. */
    fun at(place: Int): R {
        val total = weights.sumOf { it.second }.toDouble()
        while (dealt.size <= place) dealt.add(weights.maxByOrNull { (r, w) -> w / total * (dealt.size + 1) - dealt.count { it == r } }!!.first)
        return dealt[place]
    }
    private val dealt = ArrayList<R>()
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

    /**
     * [levels] with the fighting skills the build has trained moved together, a level at a time, until it comes out at
     * [combat]: a pure keeps its 1 Defence and a ranger stays a ranger.
     */
    fun tuned(levels: Map<Int, Int>, combat: Int): HashMap<Int, Int> {
        val m = HashMap(levels)
        val trained = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC, Skills.HITPOINTS, Skills.PRAYER).filter { (m[it] ?: 1) > 1 }
        for (i in 0 until 99) {
            val off = combat - combatOf(m)
            if (off == 0) break
            for (s in trained) m[s] = (m.getValue(s) + Integer.signum(off)).coerceIn(if (s == Skills.HITPOINTS) 10 else 1, 99)
        }
        return m
    }

    /** A maxed player's combat skills, combat level [MAXED]: every one at 99, Prayer too, which [combat] keeps at two thirds of the rest. */
    fun maxed(): Map<Int, Int> = combat(99, 0) + (Skills.PRAYER to 99)

    /** What a combat build's skills centre on for its combat level to come out about [combat]. */
    fun centreFor(combat: Int): Int = ((combat - 0.75) / 1.233).toInt().coerceIn(1, 99)

    /** Combat levels a side's places stand off the person each is built around: a bell curve (a spread of 15), the middle first. */
    private val OFFSETS = intArrayOf(2, -2, 5, -5, 8, -8, 12, -12, 17, -17, 26, -26)

    /** One place in this many is a maxed player's, whoever is playing: the tenth, so a full side has one and a handful none. */
    private const val MAXED_EVERY = 13
    private const val MAXED_PLACE = 9
    const val MAXED = 126

    /** Whether [place] of a side is the maxed player's. */
    fun maxed(place: Int): Boolean = place % MAXED_EVERY == MAXED_PLACE

    /**
     * A combat build of combat level [combat], or as near as levels go: each skill a few levels off the rest, and those of
     * [lean] that many levels over them (a ranger's Ranged), the whole then set so the combat level comes out right. A maxed
     * player's ([MAXED]) is 99 in everything.
     */
    fun build(combat: Int, lean: Map<Int, Int> = emptyMap(), spread: Int = 4): Map<Int, Int> {
        val skills = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC, Skills.HITPOINTS)
        if (combat >= MAXED) return (skills + Skills.PRAYER).associateWith { 99 }
        val off = skills.associateWith { Random.nextInt(-spread, spread + 1) + (lean[it] ?: 0) }
        fun of(c: Int) = HashMap(off.mapValues { (s, d) -> (c + d).coerceIn(if (s == Skills.HITPOINTS) 10 else 1, 99) }).also { it[Skills.PRAYER] = (c * 2 / 3).coerceAtLeast(1) + if (c > 90) (c - 90) * 3 else 0 }
        return (1..130).map { of(it) }.minByOrNull { Math.abs(combatOf(it) - combat) }!!.also { m -> m[Skills.PRAYER] = m.getValue(Skills.PRAYER).coerceAtMost(99) }
    }

    /**
     * The combat level of the bot in [place] (0, 1, 2, ...) of its side, for a game [people] are in: a bell curve around
     * each person in turn, most of a side near them and a few far off, with a maxed player on every full side
     * ([maxed]). Both sides ask with the same places, so they come out as strong as each other. Null with no person in
     * the game: the game's own mix of levels.
     */
    fun matched(people: Collection<Player>, place: Int): Int? {
        if (people.isEmpty()) return null
        if (maxed(place)) return MAXED
        // (a person's Summoning counts in their combat level and no bot's does: past MAXED the curve would lose its lower half)
        val levels = people.map { it.properties.currentCombatLevel.coerceAtMost(MAXED) }.sorted()
        val k = place - (place + MAXED_EVERY - 1 - MAXED_PLACE) / MAXED_EVERY // the places before this one that are not a maxed player's
        return (levels[k % levels.size] + OFFSETS[k / levels.size % OFFSETS.size]).coerceIn(3, MAXED)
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
