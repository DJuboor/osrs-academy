package content.event.random

import core.api.sendMessage
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.plugin.Initializable

/**
 * Main kissing dialogue - transforms Royal Frog into Royal Human.
 */
class RoyalFrogKissDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.OLD_DEFAULT, "I was transformed into a frog by a well-meaning but sadly frog-obsessed old wizard. Only a kiss can turn me back. Will you help me?").also { stage++ }
            1 -> options("All right", "Eww, no way").also { stage++ }
            2 -> when (buttonID) {
                1 -> playerl(FacialExpression.FRIENDLY, "All right.").also { stage = 10 }
                2 -> playerl(FacialExpression.FRIENDLY, "Eww, no way.").also { stage++ }
            }
            3 -> end()
            10 -> {
                end()
                KissTheFrogUtils.performKissTransformation(player!!)
            }
        }
    }
}

/**
 * Handles Royal Frogs (2469/2470) that can be kissed.
 * Stops the walking frog and makes them face the player.
 */
@Initializable
class RoyalFrogDialoguePlugin(player: Player? = null) : DialoguePlugin(player) {
    override fun open(vararg args: Any?): Boolean {
        npc = args[0] as NPC
        val eventNpc = player.getAttribute<KissTheFrogNPC?>("re-npc", null)
        val royalFrog = player.getAttribute<NPC?>(KissTheFrogUtils.ROYAL_FROG_ATTR, null)

        if (eventNpc != null && royalFrog != null && royalFrog.index == npc.index) {
            eventNpc.talkTo(npc)
            return true
        }

        sendMessage(player!!, "The frog doesn't seem interested in talking to you.")
        return true
    }

    override fun handle(interfaceId: Int, buttonId: Int) = true
    override fun newInstance(player: Player?) = RoyalFrogDialoguePlugin(player)
    override fun getIds() = intArrayOf(KissTheFrogUtils.ROYAL_FROG_MALE, KissTheFrogUtils.ROYAL_FROG_FEMALE)
}