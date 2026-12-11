package content.quest.shilovillage

import content.data.Quests
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_ENTER_BERVI
import core.api.getQuestStage
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption

/**
 * Using the bone key on Trufitus
 * Items.BONE_KEY_605
 */

class TrufitusBoneKeyDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Have a look at this!")
        npc("This is amazing Bwana, the level of detail is incredible. Where did you find it?")
        options(
            DialogueOption("crafts", "I made it from the bone shard that Zadimus gave me."),
            DialogueOption("open", "Do you know what it opens?"),
        )

        label("crafts")
        npc("How very inventive Bwana. You must have seen the lock to have crafted it so well. Does the key work?")
        options(
            DialogueOption("explore", "Yes and I explored inside some sort of cavern.", optionIf = {player, _ -> getQuestStage(player, Quests.SHILO_VILLAGE) >= SHILO_ENTER_BERVI }),
            DialogueOption("idk", "I don't know, I haven't tried it yet."),
        )

        label("explore")
        npc("How interesting Bwana, did you find anything?")
        options(
            DialogueOption("no", "Not really."),
            DialogueOption("stuff", "Yes, I found lots of things."),
        )

        label("no")
        npc("Maybe you should go back and try to find some more things.")
        npc("Show me any other items that you may have. We need any clue to locate Rashiliyia's resting place.")
        goto("end")

        label("stuff")
        npc("If you let me see them Bwana, perhaps I can offer you some extra information.")
        goto("end")

        label("idk")
        npc("It may be an idea to try it and then scout out the area. If it relates to Rashiliyia, it might help us to defeat her.")
        goto("end")

        label("open")
        npc("You must already know what it opens to have carved it so perfectly. Perhaps in your travels you have come across some unique doors with a unique lock? I hope this helps with your quest.")
        goto("end")
    }
}