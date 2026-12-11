package content.quest.shilovillage

import core.api.asItem
import core.game.dialogue.DialogueLabeller
import org.rs09.consts.Items

/**
 * Using the locating crystal on Trufitus
 * Items.LOCATING_CRYSTAL_611
 */

class TrufitusCrystalDialogue : DialogueLabeller() {
    override fun addConversation() {
        item(Items.LOCATING_CRYSTAL_611.asItem(), "You show Trufitus the Locating Crystal.")
        npc("This is incredible Bwana.")
        player("It is?")
        npc("Absolutely! This will help you to locate the entrance to Rashiliyia's tomb. Simply activate it when you think you are near, and it should glow different colours to show how near you are.")
        goto("end")
    }
}