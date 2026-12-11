package content.quest.shilovillage

import content.data.Quests
import content.quest.shilovillage.ShiloVillage.Companion.ATTR_BURIED_ZAD_CORPSE
import content.quest.shilovillage.ShiloVillage.Companion.ATTR_READ_CRUMPLED
import content.quest.shilovillage.ShiloVillage.Companion.ATTR_READ_TATTERED
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_ENTER_BERVI
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_ENTER_CAVERN
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_GET_CORPSE
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_LEAVE_CAVERN
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_SHOW_BELT
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_UNLOCK_RASHI
import core.api.getAttribute
import core.api.getQuestStage
import core.api.inInventory
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import org.rs09.consts.Items

/**
 * Dialogue for Trufitus during Shilo Village quest.
 */

class TrufitusShiloDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = getQuestStage(player, Quests.SHILO_VILLAGE)
            when (stage) {
                // note, quest stage needs to be at least SHILO_SHOW_BELT or greater to open this dialogue

                // after you've started and before you've been to ahza
                in SHILO_SHOW_BELT..SHILO_ENTER_CAVERN -> loadLabel(player, "inprog")

                // after you've been to ahza (and after burying zad corpse)
                SHILO_LEAVE_CAVERN -> loadLabel(player, "beentheredonethat")

                // after visiting Bervirius' Tomb
                SHILO_ENTER_BERVI -> loadLabel(player, "foundbearsville")

                // after visiting the Tomb of Rashiliyia
                in SHILO_UNLOCK_RASHI..SHILO_GET_CORPSE -> loadLabel(player, "beentorashi")

                // after quest
                else -> loadLabel(player, "aftershilo")
            }
        }

        label("inprog")
        npc("Hello Bwana, how goes your quest to find Ah Za Rhoon?")
        options(
            DialogueOption("dotdotdot", "Well thanks..."),
            DialogueOption("where", "Erm, I don't know where to look?"),
            DialogueOption("float", "Do you think it was floating on water?"),
            DialogueOption("thx", "Ok thanks for your help."),
        )

        label("dotdotdot")
        npc("Well that's very good news. Let me know if you find anything useful, I may be able to help out.")
        goto("end")

        label("where")
        npc("Hmm, that doesn't surprise me. The only information I have refers to its name. Ah Za Rhoon, its name means 'Magnificence Floating on Water'.")
        goto("end")

        label("float")
        npc("It's very doubtful. I suspect it was built to 'appear' as if it was floating on water. Perhaps on an island or between large bodies of water.")
        npc("If you search for somewhere like this, you may find something worth investigating.")
        goto("end")

        label("thx")
        npc("You're welcome Bwana, I only hope it helped.")
        goto("end")

        label("beentheredonethat")
        player("Greetings...")
        npc("Greetings Bwana, you have been away! The situation with Rashiliyia is worsening! I pray that you have some good news for me.")
        player("I think I found the temple of Ah Za Rhoon.")
        npc("Well that sounds great Bwana. Tell me, what did you find?")
        options(
            DialogueOption("sawzaddysghost", "I have just buried Zadimus' corpse.", optionIf = { player, _ ->
                !inInventory(player, Items.ZADIMUS_CORPSE_610) && getAttribute(player, ATTR_BURIED_ZAD_CORPSE, false)
            }),
            DialogueOption("bervi", "I need help with Bervirius.", optionIf = {player, _ -> getAttribute(player, ATTR_READ_TATTERED, false)}),
            DialogueOption("items", "I have some items that I need help with."),
            DialogueOption("zaddy", "I need help with Zadimus.", optionIf = { player, _ -> inInventory(player, Items.ZADIMUS_CORPSE_610) }),
            DialogueOption("rashi", "I need help with Rashiliyia.", optionIf = {player, _ -> getAttribute(player, ATTR_READ_CRUMPLED, false)}),
            DialogueOption("temple", "I need some help with the Temple of Ah Za Rhoon."),
        )

        label("bervi")
        npc("Bervirius is the son of Rashiliyia. His tomb may hold some clues as to how Rashiliyia may be defeated.")
        options(
            DialogueOption("sawzaddysghost", "I have just buried Zadimus' corpse.", optionIf = { player, _ ->
                !inInventory(player, Items.ZADIMUS_CORPSE_610) && getAttribute(player, ATTR_BURIED_ZAD_CORPSE, false)
            }),
            DialogueOption("items", "I have some items that I need help with."),
            DialogueOption("zaddy", "I need help with Zadimus.", optionIf = { player, _ -> inInventory(player, Items.ZADIMUS_CORPSE_610) }),
            DialogueOption("rashi", "I need help with Rashiliyia.", optionIf = {player, _ -> getAttribute(player, ATTR_READ_CRUMPLED, false)}),
            DialogueOption("temple", "I need some help with the Temple of Ah Za Rhoon."),
        )

        label("items")
        npc("Well, just let me see the item and I'll help as much as I can.")
        npc("We need to identify that the place you have found is indeed Ah Za Rhoon.")
        npc("Any scrolls or information about Rashiliyia's kin would be helpful.")
        npc("Have you got any items concerning Rashiliyia? If so, please show me them.")
        npc("There must be something relating to Zadimus at the temple. Did you find anything? If so, let me see it.")
        npc("And best of luck!")
        options(
            DialogueOption("sawzaddysghost", "I have just buried Zadimus' corpse.", optionIf = { player, _ ->
                !inInventory(player, Items.ZADIMUS_CORPSE_610) && getAttribute(player, ATTR_BURIED_ZAD_CORPSE, false)
            }),
            DialogueOption("bervi", "I need help with Bervirius.", optionIf = {player, _ -> getAttribute(player, ATTR_READ_TATTERED, false)}),
            DialogueOption("zaddy", "I need help with Zadimus.", optionIf = { player, _ -> inInventory(player, Items.ZADIMUS_CORPSE_610) }),
            DialogueOption("rashi", "I need help with Rashiliyia.", optionIf = {player, _ -> getAttribute(player, ATTR_READ_CRUMPLED, false)}),
            DialogueOption("temple", "I need some help with the Temple of Ah Za Rhoon."),
        )

        label("zaddy")
        npc("Zadimus is a spirit yearning for freedom. Bury him in a sacred place to release his spirit.")
        options(
            DialogueOption("sawzaddysghost", "I have just buried Zadimus' corpse.", optionIf = { player, _ ->
                !inInventory(player, Items.ZADIMUS_CORPSE_610) && getAttribute(player, ATTR_BURIED_ZAD_CORPSE, false)
            }),
            DialogueOption("sacred", "Is there any sacred ground around here?"),
            DialogueOption("bervi", "I need help with Bervirius.", optionIf = {player, _ -> getAttribute(player, ATTR_READ_TATTERED, false)}),
            DialogueOption("rashi", "I need help with Rashiliyia.", optionIf = {player, _ -> getAttribute(player, ATTR_READ_CRUMPLED, false)}),
            DialogueOption("temple", "I need some help with the Temple of Ah Za Rhoon."),
        )

        label("sacred")
        npc("The ground in the centre of the village is very sacred to us. Maybe you could try there?")
        goto("end")

        label("rashi")
        npc("We need to find Rashiliyia's resting place and learn how to put her spirit to rest. You may find some clues to her resting place in Ah Za Rhoon or Bervirius' Tomb.")
        options(
            DialogueOption("sawzaddysghost", "I have just buried Zadimus' corpse.", optionIf = { player, _ ->
                !inInventory(player, Items.ZADIMUS_CORPSE_610) && getAttribute(player, ATTR_BURIED_ZAD_CORPSE, false)
            }),
            DialogueOption("bervi", "I need help with Bervirius.", optionIf = {player, _ -> getAttribute(player, ATTR_READ_TATTERED, false)}),
            DialogueOption("items", "I have some items that I need help with."),
            DialogueOption("zaddy", "I need help with Zadimus.", optionIf = { player, _ -> inInventory(player, Items.ZADIMUS_CORPSE_610) }),
            DialogueOption("temple", "I need some help with the Temple of Ah Za Rhoon."),
        )

        label("temple")
        npc("If you have found the temple, you should search it thoroughly and see if there are any clues about Rashiliyia.")
        npc("We need to identify that the place you have found is indeed Ah Za Rhoon.")
        npc("Any scrolls or information about Rashiliyia's kin would be helpful.")
        npc("Have you got any items concerning Rashiliyia? If so, please show me them.")
        npc("There must be something relating to Zadimus at the temple. Did you find anything? If so, let me see it.")
        npc("And best of luck!")
        options(
            DialogueOption("sawzaddysghost", "I have just buried Zadimus' corpse.", optionIf = { player, _ ->
                !inInventory(player, Items.ZADIMUS_CORPSE_610) && getAttribute(player, ATTR_BURIED_ZAD_CORPSE, false)
            }),
            DialogueOption("bervi", "I need help with Bervirius.", optionIf = {player, _ -> getAttribute(player, ATTR_READ_TATTERED, false)}),
            DialogueOption("items", "I have some items that I need help with."),
            DialogueOption("zaddy", "I need help with Zadimus.", optionIf = { player, _ -> inInventory(player, Items.ZADIMUS_CORPSE_610) }),
            DialogueOption("rashi", "I need help with Rashiliyia.", optionIf = {player, _ -> getAttribute(player, ATTR_READ_CRUMPLED, false)}),
        )

        label("sawzaddysghost")
        npc("Something seems different about you. You look like you have seen a ghost?")
        player("It just so happens that I have!")
        npc("Oh! So you managed to bury Zadimus's corpse?")
        player("Yes, it was pretty grisly!")
        options(
            DialogueOption("rizzly", "The spirit said something about keys and kin?"),
            DialogueOption("ramble", "The spirit rambled on about some nonsense."),
        )

        label("rizzly")
        npc("Hmmm, maybe it's a clue of some kind?")
        npc("Rashiliyia's only kin was a son, 'Bervirius'. His remains were entombed on a small island which lies to the South West. I will do some research into this to see if I can find any other details.")
        npc("But I think we must take Zadimus' clue literally and get some item that belonged to Bervirius as it may be the only way to approach Rashiliyia. Perhaps something like this exists in his tomb?")
        goto("end")

        label("ramble")
        npc("Oh, so it most likely was not very important then.")
        goto("end")

        label("foundbearsville")
        player("Greetings...")
        npc("Greetings Bwana, did you find Bervirius' Tomb?")
        options(
            DialogueOption("found", "I think I found Bervirius' Tomb."),
            DialogueOption("temple", "I need some help with the Temple of Ah Za Rhoon."),
            DialogueOption("fuckingliar", "No, I didn't find a thing."),
        )

        label("found")
        npc("Congratulations Bwana, show me any items you have found though. I may be able to help.")
        options(
            DialogueOption("handholdmethroughthisfuckingquest", "I actually need help with something else."),
            DialogueOption("imfuckingblind", "I didn't find anything in the tomb."),
            DialogueOption("items", "I have some items that I need help with."),
        )

        label("fuckingliar")
        npc("That is a shame Bwana. We really do need to act against Rashiliyia soon if we are ever to stand a chance of defeating her.")
        options(
            DialogueOption("fuckintrickedyoulmao", "Actually I did find the tomb, I was just joking."),
            DialogueOption("handholdmethroughthisfuckingquest", "I actually need help with something else."),
            DialogueOption("imfuckingblind", "I didn't find anything in the tomb."),
        )

        label("handholdmethroughthisfuckingquest")
        npc("What could I possibly help you with Bwana?") // roasted
        options(
            DialogueOption("rashi", "I need help with Rashiliyia.", optionIf = {player, _ -> getAttribute(player, ATTR_READ_CRUMPLED, false)}),
            DialogueOption("zaddy", "I need help with Zadimus.", optionIf = { player, _ -> inInventory(player, Items.ZADIMUS_CORPSE_610) }),
            DialogueOption("items", "I have some items that I need help with."),
            DialogueOption("bervi", "I need help with Bervirius.", optionIf = {player, _ -> getAttribute(player, ATTR_READ_TATTERED, false)}),
            DialogueOption("end", "Ok, thanks!")
        )

        label("imfuckingblind")
        npc("Maybe you need to look around a little more. There must be some small detail at least that can help us.")
        options(
            DialogueOption("items", "I have some items that I need help with."),
            DialogueOption("handholdmethroughthisfuckingquest", "I actually need help with something else."),
        )

        label("fuckintrickedyoulmao")
        npc("Well, Bwana, this is no laughing matter. We need to take this very seriously and act now!")
        npc("If you have found any items at the tomb that you need help with please let me see them and I will help as much as I can.")
        options(
            DialogueOption("imfuckingblind", "I didn't find anything in the tomb."),
            DialogueOption("handholdmethroughthisfuckingquest", "I actually need help with something else."),
        )

        label("beentorashi")
        player("Hello.")
        npc("Greetings again Bwana. I hope that you have managed to locate Rashiliyia's Tomb. Again, if you found anything interesting, please show it to me.")
        options(
            DialogueOption("watdo", "What should I do now?"),
            DialogueOption("ty", "Thanks!"),
        )

        label("watdo")
        line("Trufitus scratches his head.")
        npc("Well Bwana, if you have Rashiliyia's remains, you need to find a way to put her spirit to rest. Perhaps there was a clue with one of the artefacts that you have?")
        npc("Why not have a look through the artefacts that you have found and see if there is some clue that might help? If you do not have her remains, you will need to find them.")
        goto("end")

        label("ty")
        npc("You're more than welcome Bwana! Good luck for the rest of your quest.")
        goto("end")

        label("aftershilo")
        npc("Hello Bwana. I conclude that you have been successful. Mosol sent word that the village is clearing of zombies. You have done us all a great deed!")
        npc("Why not go and visit him and have a look around Shilo village. You may find some interesting things there!")
        goto("end")
    }
}