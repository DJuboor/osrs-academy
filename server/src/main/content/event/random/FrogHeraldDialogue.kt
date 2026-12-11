package content.event.random

import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import org.rs09.consts.NPCs

/**
 * Frog Herald dialogue when player talks to their own event Herald.
 */
class FrogHeraldDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        npc = NPC(NPCs.FROG_2472)
        when (stage) {
            0 -> {
                val title = KissTheFrogUtils.getRoyalTitle(player!!)
                npcl(FacialExpression.OLD_DISTRESSED, "Don't talk to me! Speak to the frog $title!")
                stage++
            }
            1 -> end()
        }
    }
}

/**
 * Frog Herald dialogue when other players try to talk to someone else's Herald.
 */
class FrogHeraldOtherDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        npc = NPC(NPCs.FROG_2472)
        when (stage) {
            0 -> {
                npcl(FacialExpression.OLD_DEFAULT, "The frogs do not need your help right now.")
                stage++
            }
            1 -> end()
        }
    }
}