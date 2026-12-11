package content.event.random

import core.api.openDialogue
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.plugin.Initializable
import org.rs09.consts.NPCs

/**
 * Exit dialogue in Frogland punishment zone.
 */
class FroglandExitDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        npc = NPC(NPCs.FROG_3300)
        when (stage) {
            0 -> npcl(FacialExpression.OLD_NORMAL, "Are you ready to leave now?").also { stage++ }
            1 -> options("Yes, I'd like to leave now.", "No, I'd rather stay.").also { stage++ }
            2 -> when (buttonID) {
                1 -> {
                    playerl(FacialExpression.OLD_NORMAL, "Yes, I'd like to leave now.")
                    KissTheFrogUtils.returnFromFrogland(player!!)
                    end()
                }
                2 -> {
                    playerl(FacialExpression.OLD_NORMAL, "No, I'd rather stay.")
                    end()
                }
            }
        }
    }
}

/**
 * Handles Frogland Royal Frog (3300) exit dialogue.
 * Stops the walking frog and makes them face the player.
 */
@Initializable
class FroglandRoyalFrogDialoguePlugin(player: Player? = null) : DialoguePlugin(player) {
    override fun open(vararg args: Any?): Boolean {
        npc = args[0] as NPC
        openDialogue(player, FroglandExitDialogue(), npc)
        return true
    }

    override fun handle(interfaceId: Int, buttonId: Int) = true
    override fun newInstance(player: Player?) = FroglandRoyalFrogDialoguePlugin(player)
    override fun getIds() = intArrayOf(KissTheFrogUtils.FROGLAND_ROYAL_FROG)
}