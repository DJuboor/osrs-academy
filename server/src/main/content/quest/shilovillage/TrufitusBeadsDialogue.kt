package content.quest.shilovillage

import core.api.asItem
import core.game.dialogue.DialogueLabeller
import org.rs09.consts.Items

/**
 * Using the bone beads on Trufitus
 * Items.BONE_BEADS_618
 */

class TrufitusBeadsDialogue : DialogueLabeller() {
    override fun addConversation() {
        item(Items.BONE_BEADS_618.asItem(), "You show Trufitus the beads that you crafted.")
        player("Take a look at these.")
        npc("Hmm, very interesting Bwana, your abilities are much more focused than I had initially thought. I presume these are to be part of the ward to protect you from Rashiliyia?")
        goto("end")
    }
}