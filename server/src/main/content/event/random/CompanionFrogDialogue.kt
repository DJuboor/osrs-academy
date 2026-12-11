package content.event.random

import core.api.inBorders
import core.api.openDialogue
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialoguePlugin
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.plugin.Initializable
import org.rs09.consts.NPCs

/**
 * Companion frogs belonging to the player's event.
 */
class FrogDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        npc = NPC(NPCs.FROG_2471)
        when (stage) {
            0 -> {
                val title = KissTheFrogUtils.getRoyalTitle(player!!)
                npcl(FacialExpression.OLD_DEFAULT, "Hurrah for the frog $title!")
                stage++
            }
            1 -> end()
        }
    }
}

/**
 * Companion frogs belonging to other players.
 */
class FrogOtherDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        npc = NPC(NPCs.FROG_2471)
        when (stage) {
            0 -> {
                npcl(FacialExpression.OLD_DEFAULT, "Don't look at me, I'm just a frog. Ribbit! Ribbit!")
                stage++
            }
            1 -> end()
        }
    }
}

/**
 * Handles companion frogs (2471) in both event and Frogland contexts.
 */
@Initializable
class CompanionFrogDialoguePlugin(player: Player? = null) : DialoguePlugin(player) {
    override fun open(vararg args: Any?): Boolean {
        npc = args[0] as NPC

        // In Frogland, all frogs use friendly dialogue
        if (inBorders(player!!, KissTheFrogUtils.FROGLAND_AREA)) {
            openDialogue(player, FrogDialogue(), npc)
            return true
        }

        // Outside Frogland - check if this is player's event frog
        val eventNpc = player.getAttribute<KissTheFrogNPC?>("re-npc", null)
        val companions = player.getAttribute<List<*>?>(KissTheFrogUtils.COMPANION_FROGS_ATTR, null)

        if (eventNpc != null && companions?.contains(npc) == true) {
            openDialogue(player, FrogDialogue(), npc)
            return true
        }

        // Not player's event frog
        openDialogue(player, FrogOtherDialogue(), npc)
        return true
    }

    override fun handle(interfaceId: Int, buttonId: Int) = true
    override fun newInstance(player: Player?) = CompanionFrogDialoguePlugin(player)
    override fun getIds() = intArrayOf(KissTheFrogUtils.COMPANION_FROG)
}