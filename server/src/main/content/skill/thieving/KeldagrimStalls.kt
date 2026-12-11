package content.skill.thieving

import core.game.node.entity.player.Player
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery

/**
 * Keldagrim's market stalls as 2009 had them: the gem and silver stalls come back twice as fast for half the XP, the
 * bakery stall twice as slow for twice the XP, and the Black Guards on the market floor step in when they catch a thief
 * (the clothes stall can't be stolen from). Called from StallThiefPulse.
 */
object KeldagrimStalls {
    val GUARDS = intArrayOf(NPCs.BLACK_GUARD_2130, NPCs.BLACK_GUARD_2131, NPCs.BLACK_GUARD_2132, NPCs.BLACK_GUARD_2133)
    private val FAST = intArrayOf(Scenery.GEM_STALL_6162, Scenery.SILVER_STALL_6164)

    @JvmStatic fun delay(stallId: Int, delay: Int): Int = when (stallId) {
        in FAST -> maxOf(1, delay / 2)
        Scenery.BAKERY_STALL_6163 -> delay * 2
        else -> delay
    }

    @JvmStatic fun experience(player: Player, stallId: Int, xp: Double): Double = when (stallId) {
        in FAST -> xp / 2
        Scenery.BAKERY_STALL_6163 -> xp * 2
        else -> xp
    }

    @JvmStatic fun watches(npcId: Int): Boolean = npcId in GUARDS
}
