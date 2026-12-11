package content.quest.shilovillage

import core.api.asItem
import core.game.dialogue.DialogueLabeller
import org.rs09.consts.Items

/**
 * Using the tattered scroll on Trufitus
 * Items.TATTERED_SCROLL_607
 */

class TrufitusTatteredDialogue : DialogueLabeller() {
    override fun addConversation() {
        item(Items.TATTERED_SCROLL_607.asItem(), "You hand the tattered scroll to Trufitus.")
        player("What do you make of this?")
        npc("Truly amazing Bwana, this scroll must be ancient. I'm not sure if I get more meaning from it than you though. Perhaps Bervirius' tomb is still accessible?")
        line("Trufitus hands the tattered scroll back to you.")
        goto("end")
    }
}