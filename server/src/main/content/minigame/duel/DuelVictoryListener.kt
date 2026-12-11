package content.minigame.duel

import core.api.closeInterface
import core.game.interaction.InterfaceListener

/**
 * The duel's victory screens close from their own buttons. DuelSession handles only the challenge, rules and stake
 * screens, so on 633 (a friendly duel won) and 634 (a staked one) a click on Close did nothing: the residents pressed
 * it 175 times in a day and stood behind the screen. Closing 634 runs its close event, which pays out as before; its
 * item grid ([WINNINGS]) keeps its Examine.
 */
class DuelVictoryListener : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(FRIENDLY) { player, _, _, _, _, _ -> closeInterface(player); true }
        on(STAKED) { player, _, _, button, _, _ ->
            if (button == WINNINGS) return@on false
            closeInterface(player)
            true
        }
    }

    companion object {
        const val FRIENDLY = 633
        const val STAKED = 634
        /** 634's grid of what was won (DuelSession: InterfaceContainer.generateItems(..., 634, 33)). */
        const val WINNINGS = 33
    }
}
