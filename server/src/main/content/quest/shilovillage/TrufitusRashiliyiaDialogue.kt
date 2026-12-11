package content.quest.shilovillage

import core.api.asItem
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import org.rs09.consts.Items

/**
 * Using Rashiliyia's corpse on Trufitus
 * Items.RASHILIYIA_CORPSE_609
 */

class TrufitusRashiliyiaDialogue : DialogueLabeller() {
    override fun addConversation() {
        item(Items.RASHILIYIA_CORPSE_609.asItem(), "You show Trufitus the remains...")
        player("Could you have a look at this..")
        npc("This is truly incredible bwana... So these are the remains of the dread Queen Rashiliyia?")
        player("Yes, I think so.")
        options(
            DialogueOption("wat", "What should I do with them?"),
            DialogueOption("take", "Can you take them off my hands?"),
        )

        label("wat")
        npc("Hmm, I'm not exactly sure... Perhaps there is a clue in one of the artefacts you have found?")
        options(
            DialogueOption("take", "Can you take them off my hands?"),
            DialogueOption("thx", "Thanks!"),
        )

        label("thx")
        npc("You're more than welcome Bwana! Good luck for the rest of your quest.")
        goto("end")

        label("take")
        npc("I dare not take them, I may be taken over by the evil spirit of Rashiliyia!")
        options(
            DialogueOption("wat", "What should I do with them?"),
            DialogueOption("thx", "Thanks!"),
        )
    }
}