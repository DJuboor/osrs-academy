package content.quest.shilovillage

import core.api.asItem
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import org.rs09.consts.Items

/**
 * Using the crumpled scroll on Trufitus
 */

class TrufitusCrumpledDialogue : DialogueLabeller() {
    override fun addConversation() {
        item(Items.CRUMPLED_SCROLL_608.asItem(), "You hand the crumpled scroll to Trufitus.")
        player("Have a look at this, tell me what you think.")
        npc("I am speechless Bwana, this is truly ancient. Where did you find it?")
        player("In an underground building of some sort.")
        npc("You must truly have found the temple of Ah Za Rhoon! The scroll gives some interesting details about Rashiliyia, some things I didn't know before.")
        line("Trufitus gives back the scroll.")
        options(
            DialogueOption("help", "Anything that can help?"),
            DialogueOption("thx", "Ok, thanks!"),
        )

        label("help")
        npc("Hmmm, well just that part about the wards...")
        line("Trufitus seems to drift off in thought.")
        npc("It may be possible to make a ward like that... But what is the best thing to make it from? Perhaps something close to Bervirius, an item of some significance to him.")
        goto("end")

        label("thx")
        npc("You're quite welcome Bwana.")
        goto("end")
    }
}