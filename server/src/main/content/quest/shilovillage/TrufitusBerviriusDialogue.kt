package content.quest.shilovillage

import core.api.asItem
import core.game.dialogue.DialogueLabeller
import org.rs09.consts.Items

/**
 * Using the Bervirius notes on Trufitus
 * Items.BERVIRIUS_NOTES_624
 */

class TrufitusBerviriusDialogue : DialogueLabeller() {
    override fun addConversation() {
        item(Items.BERVIRIUS_NOTES_624.asItem(), "You hand the notes over to Trufitus.")
        npc("Hmm, these notes are quite extraordinary Bwana. They give location details of Rashiliyia's tomb, and some information on how to use the crystal.")
        npc("The information is quite specific, North of Ah Za Rhoon! That's a great place to start looking!")
        goto("end")
    }
}