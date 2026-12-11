package content.event.random

import core.api.getAttribute
import core.api.removeAttribute
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC

/**
 * Royal Human giving reward after successful kiss.
 * Opened programmatically after the kiss transformation completes.
 */
class RoyalHumanRewardDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        if (npc == null) {
            npc = getAttribute(player!!, KissTheFrogUtils.ROYAL_HUMAN_ATTR, null) as? NPC
        }

        when (stage) {
            0 -> {
                npcl(FacialExpression.FRIENDLY, "Thank you so much, ${player!!.username.capitalize()}. I must return to my fairytale kingdom. But take this as a reward. You can exchange it at the Varrock clothes store for a costume.")
                stage++
            }
            1 -> {
                removeAttribute(player!!, "frog:reward-dialogue-shown")
                val eventNpc = getAttribute(player!!, "re-npc", null) as? KissTheFrogNPC
                KissTheFrogUtils.performAnimatedCleanup(player!!) {
                    if (eventNpc != null) {
                        eventNpc.terminate()
                    } else {
                        KissTheFrogUtils.cleanupEvent(player!!)
                    }
                }
                end()
            }
        }
    }
}