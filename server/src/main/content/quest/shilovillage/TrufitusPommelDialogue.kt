package content.quest.shilovillage

import core.api.asItem
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import org.rs09.consts.Items

/**
 * Using the sword pommel on Trufitus
 * Items.SWORD_POMMEL_623
 */

class TrufitusPommelDialogue : DialogueLabeller() {
    override fun addConversation() {
        item(Items.SWORD_POMMEL_623.asItem(), "You show Trufitus the sword pommel.")
        npc("It is a very nice item Bwana. It may be just what you need to gain access to Rashiliyia's tomb. While you were away, I did some research.")
        npc("Rashiliyia would spare the lives of those who wore bronze necklaces. This pommel may have some significance to Bervirius. Perhaps you can craft something from it that can help?")
        npc("My guess is that you will need some protection from Rashiliyia if you intend to enter her tomb!")
        options(
            DialogueOption("make", "How do I make a bronze necklace?"),
            DialogueOption("put", "What should I put on the necklace?"),
        )

        label("make")
        npc("Well, Bwana, I would guess that you would need to get some bronze metal and work it into something that could be turned into a necklace?") // you're a fucking idiot, bwana
        options(
            DialogueOption("put", "What should I put on the necklace?"),
            DialogueOption("thanks", "Thanks!"),
        )

        label("put")
        npc("Perhaps Zadimus' clue has the answer? Now, what was it that he said again? Something about kin and keys? That sword pommel belonged to Bervirius didn't it?")
        options(
            DialogueOption("make", "How do I make a bronze necklace?"),
            DialogueOption("thanks", "Thanks!"),
        )

        label("thanks")
        npc("You're more than welcome Bwana! Good luck for the rest of your quest.")
        goto("end")
    }
}