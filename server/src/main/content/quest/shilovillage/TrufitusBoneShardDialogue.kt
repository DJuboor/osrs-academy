package content.quest.shilovillage

import core.api.asItem
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import org.rs09.consts.Items

/**
 * Using the bone shart on Trufitus
 * Items.BONE_SHARD_604
 */

class TrufitusBoneShardDialogue : DialogueLabeller() {
    override fun addConversation() {
        item(Items.BONE_SHARD_604.asItem(), "You show Trufitus the Bone Shard.")
        player("Could you have a look at this please?")
        line("Trufitus looks at the object for a moment.")
        npc("It looks like a simple shard of bone. Why do you think it is significant?")
        options(
            DialogueOption("zaddy", "It appeared when I buried Zadimus' corpse."),
            DialogueOption("noreason", "No reason really."),
        )

        label("zaddy")
        npc("Ah, interesting, so you think that Zadimus gave you the bone? What makes you say that?")
        options(
            DialogueOption("spooky", "He said something after he gave it to me."),
            DialogueOption("notsure", "I'm not sure."),
        )

        label("spooky")
        npc("What did he say?")
        options(
            DialogueOption("holyshitdoyouknowhowmanydoublechoicedialoguesivewritten", "The spirit said something about keys and kin?"),
            DialogueOption("itsjustachooseyourownadventurebookrighthere", "The spirit rambled on about some nonsense."),
        )

        label("holyshitdoyouknowhowmanydoublechoicedialoguesivewritten")
        npc("Hmmm, maybe it's a clue of some kind?")
        npc("If you found anything at Ah Za Rhoon that you're not sure of, why not investigate it or show it to me and I'll see what I can make of it.")
        goto("end")

        label("itsjustachooseyourownadventurebookrighthere")
        npc("Oh, so it most likely was not very important then.")
        goto("end")

        label("notsure")
        npc("Oh, right. Come back and talk with me if you get an idea.")
        goto("end")

        label("noreason")
        npc("Well why are you showing it to me then?")
        options(
            DialogueOption("zaddy", "It appeared when I buried Zadimus' corpse."),
            DialogueOption("noreason", "No reason really."), // player with int 1 will keep repeating this option lol
        )
    }
}