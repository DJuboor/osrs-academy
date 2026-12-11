package content.minigame.fistofguthix

import kotlin.math.roundToInt

/**
 * The numbers of the game, from the 2009 wiki's Fist of Guthix, Stone of power, Bandages and token articles.
 * Distances are Chebyshev tiles from the Fist (the centre of the arena).
 */
object FogRules {
    /** A round ends when the hunted's stone holds this many charges. */
    const val MAX_CHARGES = 5000
    /**
     * The stone gathers a packet of charges every this many ticks ("about every three seconds" at 2009's 0.6 s tick).
     * Counted in ticks, like the attacks it races against; the round's length is in minutes of real time.
     */
    const val PACKET_TICKS = 5
    /** Every this many packets (18 seconds) the stone's energy hurts its holder. */
    const val PACKETS_PER_HURT = 6
    /** A bandage heals 15 hitpoints in this game. */
    const val BANDAGE_HEAL = 15
    /** Bandages, runes and the orb a player is given in the waiting room. */
    const val BANDAGES = 5
    const val ELEMENTAL_RUNES = 1000
    const val CATALYTIC_RUNES = 300
    /** Minutes in a round. */
    const val ROUND_MINUTES = 10
    /** The waiting room matches players within this many combat levels, widening by as much again every [MATCH_WIDEN_SECONDS] waited. */
    const val MATCH_LEVELS = 5
    const val MATCH_WIDEN_SECONDS = 15
    /** A round ends early when its hunter neither moves nor fights, or its hunted carries no stone, for this long. */
    const val STALL_MINUTES = 3
    /** The countdown before each round ("1 2 3 fight"), ticks. */
    const val COUNTDOWN_TICKS = 5
    /** A hunted needs this many charges to enter a house; entering costs this much damage. */
    const val HOUSE_MIN_CHARGES = 10
    const val HOUSE_DAMAGE = 3
    /** Ticks after leaving a house before another can be entered. */
    const val HOUSE_COOLDOWN = 10
    /** A warp between houses misfires one time in this many, and costs this fraction of the stone's charges. */
    const val WARP_MISFIRE = 5
    const val WARP_COST = 0.05
    /** Charges the hunter is credited with when the hunted gives up before their turn has earned anything. */
    const val FORFEIT_CREDIT = 40

    /**
     * Charges per packet by distance from the Fist: 28 at the centre, 21 near it, 15 by the houses, 10 where the
     * ground turns green, 6 between there and the edge, 3 at the edge (the Stone of power article).
     */
    fun packet(distance: Int): Int = when {
        distance <= 3 -> 28
        distance <= 8 -> 21
        distance <= 16 -> 15
        distance <= 24 -> 10
        distance <= 32 -> 6
        else -> 3
    }

    /** Damage the stone does every [PACKETS_PER_HURT] packets: 1 for a packet of up to 15 charges, else 2. */
    fun hurt(lastPacket: Int): Int = if (lastPacket > 15) 2 else 1

    /**
     * How far the hunted's attack and defence are drained, by packet size: "the closer to the centre the player is,
     * the weaker and easier to kill they will become", so a level 100+ hunted is vulnerable to a level 40 hunter.
     * A fraction of the level taken away.
     */
    fun drain(packet: Int): Double = when {
        packet >= 28 -> 0.6
        packet >= 21 -> 0.5
        packet >= 15 -> 0.4
        packet >= 10 -> 0.3
        packet >= 6 -> 0.25
        else -> 0.2
    }

    /**
     * Tokens for the winner: 2 to 25, more for more charges and, as "Guthix favours those players who are skilled in
     * many areas", scaled by total level (60% at total 0, 100% at 2,376).
     */
    fun winnerTokens(charges: Int, totalLevel: Int): Int {
        val base = 2 + charges.coerceIn(0, MAX_CHARGES) / 217.0
        val skill = 0.6 + 0.4 * totalLevel.coerceIn(0, 2376) / 2376.0
        return (base * skill).roundToInt().coerceIn(2, 25)
    }

    /** The loser's token: one, or two "for good effort" with 1,000 charges or more; none for a forfeit. */
    fun loserTokens(charges: Int): Int = if (charges >= 1000) 2 else 1

    /** Rating won: 10 plus one per 100 charges won by, at most 50. */
    fun ratingWon(margin: Int): Int = (10 + margin / 100).coerceAtMost(50)

    /** Rating lost: 5 plus one per 200 charges lost by, at most 30; a forfeit costs 40. */
    fun ratingLost(margin: Int): Int = (5 + margin / 200).coerceAtMost(30)
    const val FORFEIT_RATING = 40
    /** What a rating change [r] is worth when the opponent was a bot: a quarter, rounded toward zero, and a win at least 1. */
    fun againstBot(r: Int, won: Boolean): Int = if (won) (r / BOT_RATING_DIVISOR).coerceAtLeast(1) else r / BOT_RATING_DIVISOR
    const val BOT_RATING_DIVISOR = 4
    /** A tie costs both players 2 rating and pays one token. */
    const val TIE_RATING = 2
    /** The minigame hiscores list ratings of at least this. */
    const val HISCORE_MIN = 500
}
