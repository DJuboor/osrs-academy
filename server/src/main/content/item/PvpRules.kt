package content.item

import content.minigame.castlewars.CastleWarsGame
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.world.map.zone.ZoneType

/**
 * Risk stays in PvP (rule Q3): where players fight each other, 2009's rules decide and the academy's perks
 * that are escapes or power stand down. One place says where that is, for every perk and for the kept-on-death rule.
 */
object PvpRules {
    /** When the player last fought another player (GameClock ms). */
    const val FOUGHT = "academy:pvp-fought"

    /**
     * Where players can attack [player]: the open Wilderness and every minigame that flags its fighters as in it
     * (Duel Arena, Bounty Hunter, Clan Wars, Fight Pits, Fist of Guthix, Stealing Creation, a house's combat ring and
     * PvP dungeon), and a Castle Wars game, which fights under its own area's rule without the flag.
     */
    @JvmStatic fun inPvpZone(player: Player): Boolean = player.skullManager.isWilderness || CastleWarsGame.teamOf(player) != null

    /** [inPvpZone], or any minigame: an activity (Pest Control, the Duel Arena...) or a minigame's zone type. */
    @JvmStatic fun inPvpZoneOrMinigame(player: Player): Boolean = inPvpZone(player) ||
        player.getAttribute<Any?>("activity", null) != null || player.zoneMonitor.type >= ZoneType.CASTLE_WARS.id

    /** A death under the PvP rule: in a PvP zone, or to another player's blow anywhere. */
    @JvmStatic fun pvpDeath(player: Player, killer: Entity?): Boolean = inPvpZone(player) || (killer is Player && killer !== player)

    /** CombatPulse: [attacker] swung at [victim], both players. */
    @JvmStatic fun fought(attacker: Player, victim: Player) {
        val now = platform.clock.GameClock.millis()
        attacker.setAttribute(FOUGHT, now)
        victim.setAttribute(FOUGHT, now)
    }

    /** Whether [player] fought another player in the last [seconds]. */
    @JvmStatic fun foughtWithin(player: Player, seconds: Int): Boolean =
        platform.clock.GameClock.millis() - player.getAttribute(FOUGHT, 0L) < seconds * 1000L
}
