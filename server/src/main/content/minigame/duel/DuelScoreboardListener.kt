package content.minigame.duel

import core.game.interaction.IntType
import core.game.interaction.InteractionListener

/**
 * Both Duel Arena scoreboards (3192). The east one sits inside the arena's activity zone, which also answers it;
 * the west one at 3319,3227 is outside that zone and only this listener reaches it.
 */
class DuelScoreboardListener : InteractionListener {
    override fun defineListeners() {
        on(SCOREBOARD, IntType.SCENERY, "view") { player, _ ->
            DuelArenaActivity.openScoreboard(player)
            true
        }
        on(SCOREBOARD, IntType.SCENERY, "rated duel") { player, _ ->
            RatedDuel.scoreboard(player)
            true
        }
    }

    companion object {
        const val SCOREBOARD = 3192
    }
}
