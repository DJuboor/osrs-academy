package platform.scaling

import core.ServerConstants
import core.api.LoginListener
import core.api.setVarp
import core.game.node.entity.player.Player
import kotlin.math.roundToInt

/**
 * The XP rate a player's actions pay at (Skills.getExperienceMod: their own multiplier times the world's), sent for
 * this client's Skill Calculator (its XP_RATE_VARP) in hundredths, so 2.5x is 250. Sent at login and again wherever the
 * player's own multiplier changes.
 */
class XpRate : LoginListener {
    override fun login(player: Player) = send(player)

    companion object {
        const val VARP = 3458

        /** What [player]'s XP in [skill] is multiplied by, as Skills.getExperienceMod does for an action. */
        fun of(player: Player, skill: Int): Double = player.skills.experienceMultiplier * ServerConstants.XP_MULTIPLIER * Scaling.skillXp(skill)

        @JvmStatic
        fun send(player: Player) {
            setVarp(player, VARP, (player.skills.experienceMultiplier * ServerConstants.XP_MULTIPLIER * 100).roundToInt())
        }
    }
}
