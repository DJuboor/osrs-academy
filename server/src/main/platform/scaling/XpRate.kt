package platform.scaling

import core.ServerConstants
import core.api.LoginListener
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import kotlin.math.roundToInt

/**
 * The XP rate a player's actions pay at (Skills.getExperienceMod: their own multiplier times the world's), sent for
 * this client's Skill Calculator (its XP_RATE_VARP) in hundredths, so 2.5x is 250, and each skill's own (skill_xp counted)
 * from [SKILL_VARPS] on. Sent at login and again wherever the player's own multiplier changes.
 */
class XpRate : LoginListener {
    override fun login(player: Player) = send(player)

    companion object {
        const val VARP = 3458
        /** The first of a varp per skill, by its slot: 3920-3944. */
        const val SKILL_VARPS = 3920

        /** What [player]'s XP in [skill] is multiplied by, as Skills.getExperienceMod does for an action. */
        fun of(player: Player, skill: Int): Double = player.skills.experienceMultiplier * ServerConstants.XP_MULTIPLIER * Scaling.skillXp(skill)

        @JvmStatic
        fun send(player: Player) {
            setVarp(player, VARP, (player.skills.experienceMultiplier * ServerConstants.XP_MULTIPLIER * 100).roundToInt())
            for (skill in Skills.SKILL_NAME.indices) setVarp(player, SKILL_VARPS + skill, (of(player, skill) * 100).roundToInt())
        }
    }
}
