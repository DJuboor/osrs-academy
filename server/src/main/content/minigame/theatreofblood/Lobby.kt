package content.minigame.theatreofblood

import content.minigame.theatreofblood.Theatre.Mode
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.player.Player
import core.game.world.map.Location

/**
 * Ver Sinhaza, over the Theatre of Blood: the way in, the notice board that says how a party forms, the scoreboard, a bank and the
 * chest that keeps what was left in the vault. Burgh de Rott's boat lands on the shore below it, before the castle's drain.
 */
class Lobby : InteractionListener {
    companion object {
        const val ENTRANCE = 45044
        const val BOARD = 45045
        const val DEPOSIT_BOX = 45047
        const val BANK_BOOTH = 45048
        const val SCOREBOARD = 45049
        private const val STAIRS = 45052
        private const val DRAIN = 45056
        /** The shore below the castle, by the boat. */
        @JvmField val LANDING: Location = Location.create(3660, 3176, 0)
        /** Before the entrance. */
        @JvmField val OUTSIDE: Location = Location.create(3677, 3219, 0)
        private fun attr(mode: Mode) = "/save:theatreofblood:won:${mode.name.lowercase()}"
        fun won(p: Player, mode: Mode): Int = getAttribute(p, attr(mode), 0)
        /** [p] has beaten the Theatre in [mode], once more. */
        fun count(p: Player, mode: Mode) = setAttribute(p, attr(mode), won(p, mode) + 1)
    }

    class Entering : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                0 -> { options("Entry mode", "Normal mode", "Stay out", title = "Enter the Theatre of Blood?"); stage = 1 }
                else -> {
                    end()
                    when (buttonID) { 1 -> Theatre.enter(player!!, Mode.ENTRY); 2 -> Theatre.enter(player!!, Mode.NORMAL) }
                }
            }
        }
    }

    override fun defineListeners() {
        on(ENTRANCE, IntType.SCENERY, "enter") { p, _ -> openDialogue(p, Entering()); return@on true }
        on(BOARD, IntType.SCENERY, "read") { p, _ ->
            sendDialogueLines(p, "One to five performers may enter the Theatre together.",
                "Those in one clan chat, or on each other's friends lists, share a party", "when they enter in the same mode before its first fight has begun.", "The Group Finder has others who are looking for one.")
            return@on true
        }
        on(SCOREBOARD, IntType.SCENERY, "read") { p, _ ->
            sendDialogueLines(p, "Your performances in the Theatre of Blood", "Entry mode: ${won(p, Mode.ENTRY)}", "Normal mode: ${won(p, Mode.NORMAL)}")
            return@on true
        }
        on(DEPOSIT_BOX, IntType.SCENERY, "deposit") { p, _ -> openDepositBox(p); return@on true }
        on(DRAIN, IntType.SCENERY, "squeeze-through") { p, n -> // under the south wall, which OSRS leaves shut
            lock(p, 2)
            queueScript(p, 1, QueueStrength.SOFT) { teleport(p, Location.create(n.location.x, if (n.location.y == 3211) 3215 else 3210, 0)); stopExecuting(p) }
            return@on true
        }
        on(STAIRS, IntType.SCENERY, "climb-down") { p, _ -> sendMessage(p, "The vampyres keep the cellars shut."); return@on true }
    }
}
