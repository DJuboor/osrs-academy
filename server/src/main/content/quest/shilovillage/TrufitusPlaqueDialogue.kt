package content.quest.shilovillage

import content.data.Quests
import content.quest.shilovillage.ShiloVillage
import core.api.isQuestComplete
import core.api.setAttribute
import core.game.dialogue.DialogueLabeller

/**
 * Using the stone plaque on Trufitus
 * Items.STONE_PLAQUE_606
 */

class TrufitusPlaqueDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Can you decipher this please?")
        exec { player, _ ->
            if (!isQuestComplete(player, Quests.SHILO_VILLAGE)) setAttribute(player, ShiloVillage.ATTR_DECIPHER_PLAQUE, true)
        }
        npc("This is an ancient artefact!")
        line("Trufitus looks at the item in awe.")
        npc("I can certainly try! Hmm, incredible, it seems very ancient and mentions something about Zadimus and Ah Za Rhoon. It says, 'Here lies the traitor Zadimus, let his spirit be forever tormented'.")
        line("Trufitus hands the Stone Plaque back.")
        npc("Trufitus: If you have found anything else that you need help with, please just let me know.")
        goto("end")
    }
}