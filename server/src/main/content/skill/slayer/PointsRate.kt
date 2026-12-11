package content.skill.slayer

import content.data.Quests
import core.api.isQuestComplete
import core.game.node.entity.player.Player

/**
 * Smoking Kills is what makes Slayer reward points pay in full: before it, a task or a superior pays half. An account
 * with no join date on record (bots) keeps the full rate.
 */
object PointsRate {
    @JvmStatic fun full(player: Player): Boolean =
        isQuestComplete(player, Quests.SMOKING_KILLS) || player.details?.accountInfo?.joinDate == null

    @JvmStatic fun of(player: Player, points: Int): Int = if (full(player)) points else maxOf(1, points / 2)
}
