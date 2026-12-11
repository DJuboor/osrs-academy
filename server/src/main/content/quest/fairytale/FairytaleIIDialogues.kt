package content.quest.fairytale

import content.data.Quests
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.item.Item
import org.rs09.consts.Items

/*
 * Talk-to dialogues of Fairytale II's hideout and planes. As with Fairytale I, the lines are written from the OSRS
 * transcript's outline (it could not be fetched verbatim): the facts, order and branches are the quest's.
 */

const val FAIRY_VERY_WISE = 4442
const val FAIRY_QUEEN = 4437
const val LAMP = Items.ANTIQUE_LAMP_6543

/** Fairy Nuff in the hideout, beside the sleeping Queen. */
class NuffHideoutDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = FairytaleII.stage(player)
            val hasSecateurs = inInventory(player, Items.QUEENS_SECATEURS_9020)
            loadLabel(player, when {
                stage <= FairytaleII.FOUND_HIDEOUT -> "first"
                stage == FairytaleII.PICKPOCKET -> if (hasSecateurs) "give" else "urge"
                stage == FairytaleII.GOT_SECATEURS -> if (hasSecateurs) "give" else "lost"
                stage == FairytaleII.GAVE_SECATEURS -> "recipe"
                stage == FairytaleII.MAKE_POTION -> when {
                    FairytaleII.hasEssence(player) -> "potion"
                    inInventory(player, Items.MAGIC_ESSENCEUNF_9019) || inInventory(player, Items.STAR_FLOWER_9017) -> "half"
                    else -> "none"
                }
                else -> "after"
            })
        }
        label("first")
            npc("You found us! I was so worried my message would never reach you.")
            npc("After you brought back the Queen's secateurs I asked the Godfather for them, to wake her. He refused.")
            npc("Then I noticed friends of mine were missing. He said they were working for him, and had his bodyguards threaten me.")
            npc("I was frightened for the Queen, so I moved her here. When I went back my grotto had been torn apart, and the fairies loyal to her fled the city with me. I hid the note where you would look.")
            player("Why would the Godfather do this?")
            npc("He wants to rule in the Queen's place. He has invited monsters into the Lost City.")
            player("What should I do?")
            npc(FAIRY_VERY_WISE, "News! The Godfather has an army of orks, and they wander Zanaris as they please.")
            player("Who is this?")
            npc("This is Fairy Very Wise, the Queen's advisor.")
            npc(FAIRY_VERY_WISE, "And you are the adventurer who killed the Tanglefoot... and then handed the Queen's secateurs to the Godfather. You idiot!")
            player("It was a mistake.")
            npc(FAIRY_VERY_WISE, "You are not evil, only not very bright. Now mend the damage. First, get the secateurs back from the Godfather.")
            player("I'll pick his pocket.")
            npc(FAIRY_VERY_WISE, "Be careful. His henchmen have keen eyes.")
            exec { player, _ -> FairytaleII.setStage(player, FairytaleII.PICKPOCKET) }
        label("urge")
            npc("You must get the Queen's secateurs back from the Godfather. Please hurry!")
        label("lost")
            npc("I'm so glad to see you. Do you have the secateurs?")
            player("I've lost them.")
            npc("Lost them?! Then go and find them, at once! The Godfather's pocket is where they will be.")
        label("give")
            npc("Did you get the secateurs?")
            player("He never noticed a thing. Here they are.")
            npc("I hope we are not too late.")
            exec { player, _ ->
                if (removeItem(player, Item(Items.QUEENS_SECATEURS_9020))) {
                    sendMessage(player, "You hand fairy Nuff the Queen's enchanted secateurs.")
                    FairytaleII.setStage(player, FairytaleII.GAVE_SECATEURS)
                    loadLabel(player, "recipe")
                }
            }
        label("recipe")
            npc("It hasn't worked. She has been asleep too long.")
            player("But her magical essence is back. There must be something else we can do.")
            npc("There is one small chance, but it needs a potion of Magic Essence.")
            npc("Mix a vial of water with a Star Flower, a herb rich in magic essence. It cures poison, and poison is what ails her.")
            npc("Then add a Gorak's claw, ground to powder. Goraks drain life, so the claw may draw the Queen's life back into her.")
            player("Where do I find them?")
            npc("Star Flowers grow only on the higher planes, and are very rare. Goraks live on a plane of their own. Both can only be reached through the fairy rings.")
            exec { player, _ -> FairytaleII.setStage(player, FairytaleII.MAKE_POTION) }
        label("none")
            npc("How is the potion coming along?")
            player("I haven't found a Star Flower yet.")
            npc("A Star Flower in a vial of water, then powdered Gorak's claw. Fairy ring CKP for the flower, DIR for the Goraks. Hurry!")
        label("half")
            npc("How is the potion coming along?")
            player("I have a Star Flower, but I still need a Gorak's claw.")
            npc("Then stop wasting time and finish it! Fairy ring DIR.")
        label("potion")
            player("I've made the Magic Essence potion.")
            npc("Fantastic! Give it to Her Majesty at once!")
        label("after")
            npc("Keep the certificate: you need it to find your way here. And thank you, for everything.")
    }
}

class VeryWiseDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (FairytaleII.stage(player) >= FairytaleII.QUEEN_AWAKE) "after" else "before") }
        label("before")
            npc("I am worried. Without the Queen we may be driven out of this world altogether. You must wake her.")
        label("after")
            npc("Thank you for your service. The fairy people are in your debt.")
    }
}

/** The Fairy Queen in the hideout, once the magic essence has woken her. */
class QueenHideoutDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (FairytaleII.stage(player) >= FairytaleII.COMPLETE) "after" else "wake") }
        label("after")
            player("Have you managed to work out a plan yet?")
            npc("Not yet, but it looks like we'll need to ask you for your help again, I'm afraid. I'll be able to tell you more once we have finished making our battle plans.")
        label("wake")
            npc("Ooh, I feel dreadful. What happened?")
            npc(FAIRY_NUFF, "Your Majesty! You're awake!")
            npc("I remember facing the Tanglefoot, with the Godfather at my side...")
            player("THE GODFATHER?")
            npc("I'm not feeling myself. Forgive me, I had not noticed you. Who is this?")
            player("The Godfather has taken your throne. He kept your secateurs so that you would never wake.")
            npc("That is absurd.")
            npc(FAIRY_VERY_WISE, "It is true, Majesty. Nobody knew he was with you at the fight.")
            npc("The Tanglefoot fled... and then everything went black.")
            npc(FAIRY_VERY_WISE, "He struck you from behind and left you for dead. Then he took Zanaris, hired orks, and set them on anyone who asked questions. Nuff saved you by fleeing here.")
            npc("Then he will answer for it. How do I return to Zanaris?")
            npc(FAIRY_VERY_WISE, "Stop! He has a large army. We are few, and many of us are hurt. You would be captured or killed.")
            npc("I shall think on your advice. And you, adventurer: thank you. Please take this magic lamp as a reward.")
            exec { player, _ -> loadLabel(player, if (freeSlots(player) < 1) "no_room" else "reward") }
        label("no_room")
            player("I don't have room to carry it.")
            npc("Then come back for it when you do.")
        label("reward")
            exec { player, _ ->
                if (!isQuestComplete(player, Quests.FAIRYTALE_II_CURE_A_QUEEN)) {
                    addItem(player, LAMP)
                    finishQuest(player, Quests.FAIRYTALE_II_CURE_A_QUEEN)
                }
            }
    }
}

class CosmicBeingDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Hello.")
        npc("It is unusual for a human to visit this plane. How may I help you?")
        options(
            DialogueOption("look", "I'm just looking around, thanks."),
            DialogueOption("who", "Who are you?"),
            DialogueOption("flower", "I'm looking for a Star Flower.", optionIf = { player, _ -> FairytaleII.stage(player) >= FairytaleII.MAKE_POTION })
        )
        label("look")
            npc("Then look well. There is much to see, for those who can.")
        label("who")
            npc("I am one who watches the planes turn. A name would mean little to you.")
        label("flower")
            npc("The Star Flower grows only here, and lives only minutes. Search around: one will open before long.")
    }
}

/** The Co-ordinator on the fairy rings, once the Godfather has sent you to her. */
class CoordinatorRingsDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("rings", "The fairy rings.", "The Godfather sent me to ask you about the fairy rings."),
            DialogueOption("cert", "Fairy Nuff's certificate.", "Do you know what the marks on this certificate mean?", optionIf = { player, _ -> inInventory(player, Items.NUFFS_CERTIFICATE_9025) }),
            DialogueOption("other", "Something else.", skipPlayer = true)
        )
        label("other")
            exec { player, npc -> ordinaryDialogue(player, npc) }
        label("cert")
            npc("They look familiar, but I couldn't tell you from where. Ask around. And Nuff won't thank you for taking it: she's very proud of that certificate.")
        label("rings")
            npc("As if I didn't have enough to do! Very well.")
            npc("Zanaris is very old, and may be the nexus of all the planes. The Fairy Queen woke its sleeping portal, and that made the fairy rings.")
            npc("There are three rings here. The one in the market and the one by the evil chicken's shrine each go to one place only.")
            npc("The ring by the fountains is a major portal. Step on it and you can dial a three-letter code. Some codes go nowhere, and some go to dangerous places.")
            npc("Stand in the middle of a ring and nothing can attack you. And as a human you will need your Dramen staff to make them work.")
    }
}
