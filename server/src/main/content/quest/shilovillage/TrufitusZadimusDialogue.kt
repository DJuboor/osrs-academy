package content.quest.shilovillage

import core.api.asItem
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.dialogue.FacialExpression
import org.rs09.consts.Items

/**
 * Using the Zadimus corpse on Trufitus
 * Items.ZADIMUS_CORPSE_610
 */

class TrufitusZadimusDialogue : DialogueLabeller() {
    override fun addConversation() {
        item(Items.ZADIMUS_CORPSE_610.asItem(), "You show Trufitus the corpse.")
        player("What do you make of this?")
        npc(FacialExpression.AMAZED, "! GASP ! That's incredible, where did you find it?")
        player("I found the corpse in a decomposing gallows. I get a very strange feeling every time I try to bury the body.") // not sus at all...
        npc("Hmmm, that sounds very strange. I sense a spirit in torment, you should try to bury the remains.")
        options(
            DialogueOption("sacred", "Is there any sacred ground around here?"),
            DialogueOption("trash", "Can you dispose of this for me?"),
        )

        label("sacred")
        npc("The ground in the centre of the village is very sacred to us. Maybe you could try there?")
        goto("end")

        label("trash")
        line("Trufitus pulls away from you...")
        npc("I dare not touch it. I am a spiritual man and the spirit of this being may possess me and turn me into a minion of Rashiliyia.") // evidently player is not spiritual lol
        goto("end")
    }
}