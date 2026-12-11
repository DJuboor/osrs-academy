package content.quest.shilovillage

import content.data.Quests
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_AGREE_HELP
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_COMPLETE
import content.quest.shilovillage.ShiloVillage.Companion.SHILO_NOT_STARTED
import core.api.*
import core.game.dialogue.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.item.Item
import core.game.world.map.Location
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Mosol Rei Dialogue. Shilo Village quest.
 */

class MosolReiDialogue : InteractionListener {
    override fun defineListeners() {
        on(NPCs.MOSOL_REI_500, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, MosolReiDialogueFile(), node.asNpc())
            return@on true
        }
    }
}

class MosolReiDialogueFile : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val shilo = getQuestStage(player, Quests.SHILO_VILLAGE)

            if (!isQuestComplete(player, Quests.JUNGLE_POTION)) {
                loadLabel(player, "junglepotion")
            } else {
                when (shilo) {
                    // quest not started
                    SHILO_NOT_STARTED -> loadLabel(player, "shilovillagequeststage0")

                    // after quest
                    SHILO_COMPLETE -> loadLabel(player, "shilo_complete")

                    // quest in progress
                    else -> loadLabel(player, "shilo_started")
                }
            }
        }

        // jungle potion
        label("junglepotion")
        npc("Sorry Bwana, I cannot help you at this time. Go and talk to Trufitus at Tai Bwo Wannai, I believe he needs some help.")
        goto("end")

        // shilo village

        // ----------------- BEFORE QUEST START ----------------- //

        label("shilovillagequeststage0")
        line("Mosol seems to be looking around very cautiously. He jumps a little", "when you approach and talk to him.")
        npc(ChatAnim.SCARED, "Run! Run for your life! Save yourself! I'll keep them", "back as long as I can...")
        goto("main_options")

        label("main_options")
        options(
            DialogueOption("whyrun", "Why do I need to run?", expression = ChatAnim.THINKING),
            DialogueOption("yeahrunning", "Yeah... Ok, I'm running!"),
            DialogueOption("whoareyou", "Who are you?"),
            DialogueOption("okthanks", "Ok. Thanks for your help.")
        )

        label("whyrun")
        npc("Your very life is in danger. Rashiliyia has returned and we are all doomed.")
        options(
            DialogueOption("rashiliyia", "Rashiliyia? Who is she?"),
            DialogueOption("whatdanger", "What danger is there around here?"),
            DialogueOption("okthanks", "Ok. Thanks for your help."),
        )

        label("whatdanger")
        npc("Can you not see Bwana? This whole area is infested with the living dead.")
        /** TODO: undead attack, need good source
         * Two undead ones appear
         * Mosol Rei: Arrggghhh, here are some now!
         * Undead one: Rahhhhh! OOoohhhhhh!
         * Undead one: Prepare to go to the other side!
         */
        goto("end")

        label("rashiliyia")
        npc("Rashiliyia is the Queen of the dead. She has returned and has brought a plague of undead with her. They now occupy our village and we have them trapped. I warn people like yourself to stay away.")
        options(
            DialogueOption("whatdo", "What can we do?"),
            DialogueOption("nasty", "Uh, it sounds nasty, just the kind of thing I want to avoid.", "Uh, it sounds nasty, just the kind of thing I want to avoid!"),
            DialogueOption("okthanks", "Ok. Thanks for your help."),
        )

        label("whatdo")
        npc("We're doing all we can to keep the undead at bay. The village is covered in a deadly green mist. If you go into the village, a terrible sickness will befall you.")
        npc("And the undead are even stronger beyond the gates. My guess is that it has something to do with the Legend of Rashiliyia.")
        npc("But you would need to talk to the Shaman in Tai Bwo Wannai village to get more details about that. I really have to go now and fight these undead.")
        goto("big_options")

        label("big_options")
        options(
            DialogueOption("whyundead", "Why are the undead here?"),
            DialogueOption("whatdo", "What can we do?"),
            DialogueOption("canihelp", "Can I help in any way?"),
            DialogueOption("shaman", "I'll go see the Shaman."),
            DialogueOption("okthanks", "Ok. Thanks for your help."),
        )

        label("shaman")
        npc("Well, that would be helpful Bwana. If you're sure you", "want to go, you can take a Wampum belt to him for", "me. It would give the Shaman, Trufitus the story of our", "problems down here. Are you sure you want to go?")
        options(
            DialogueOption("secondthoughts", "Errr, I'm having second thoughts now."),
            DialogueOption("takebelt", "Yes, I'm sure and I'll take the Wampum belt to Trufitus."),
            DialogueOption("okthanks", "Ok. Thanks for your help."),
        )

        label("takebelt")
        exec { player, _ ->
            if (hasAnItem(player, Items.WAMPUM_BELT_625).exists()) loadLabel(player, "youhavebelt")
            else loadLabel(player, "givebelt")
        }

        label("youhavebelt")
        // need an authentic source for how the belt is reobtained if you lose it. This is just a guess.
        npc("It looks like you already have one. Go give it to Trufitus.")
        goto("end")

        label("givebelt")
        npc("I would be very grateful if you did. Here take this...")
        item(Item(Items.WAMPUM_BELT_625), "Mosol gives you a Wampum belt")
        exec { player, _ ->
            addItemOrDrop(player, Items.WAMPUM_BELT_625)
            setQuestStage(player, Quests.SHILO_VILLAGE, SHILO_AGREE_HELP)
        }
        npc("Please can you give it to Trufitus. He may be able to give you extra details on the legend surrounding Rashiliyia. Good luck!")
        goto("end")

        label("canihelp")
        npc("I don't think so Bwana, but you may want to consult with Trufitus the Shaman in Tai Bwo Wannai village, he may have some information which could help.")
        goto("big_options")

        label("whyundead")
        npc("Rashiliyia! The Queen of the undead has risen! She is the mother of the undead creatures that roam this land. But alas I know nothing of the legend that surrounds her.")
        goto("big_options")

        label("secondthoughts")
        npc("That's Ok Bwana, it's a big responsibility. Come back and see me if you change your mind.")
        goto("end")

        label("nasty")
        npc("Quite right, Bwana, please make all haste! Before your spine turns to water as we speak.")
        goto("end")

        label("yeahrunning")
        npc("God speed to you my friend.")
        goto("end")

        label("whoareyou")
        npc("I am Mosol Rei, I am a Jungle Warrior. I used to live in this village, but it is too dangerous for you to stay around here.")
        player("Mosol Rei, that's a nice name.")
        line("Mosol looks at you and shakes his head in bewilderment.")
        npc("Thanks, but you really should leave.")
        goto("end")

        label("okthanks")
        npc("You're welcome Bwana, good luck.")
        goto("end")

        // ----------------- AFTER QUEST START ----------------- //

        label("shilo_started")
        npc("Hey there Bwana, have you delivered that Wampum Belt to Trufitus yet?")
        // these options provide a somewhat roundabout way to reobtain the wampum belt. As close as I can tell from wiki, it's the authentic method.
        options(
            DialogueOption("yesgive", "Yes, of course!"),
            DialogueOption("nogive", "Not yet, I've been busy."),
        )

        label("yesgive")
        npc("Well hopefully Trufitus will come up with some good ideas on how to resolve this problem with Rashiliyia. You should talk to him if you really want to help.")
        options(
            DialogueOption("whyundead", "Why are the undead here?"),
            DialogueOption("okthanks", "Ok. Thanks for your help."),
        )

        label("nogive")
        npc("If you can take it to him quickly, it would help me out a lot. If not, please can you give it back to me so that I can send a scout to deliver it.")
        options(
            DialogueOption("whyundead", "Why are the undead here?"),
            DialogueOption("okthanks", "Ok. Thanks for your help."),
        )

        // ----------------- AFTER QUEST COMPLETE ----------------- //

        label("shilo_complete")
        player("Greetings!")
        npc("Greetings Bwana! We've removed the threat of Rashiliyia and though there are still some random outbreaks of undead activity we are more than able to deal with it.")
        npc("You're welcome to enter the village now Bwana, shall I show you the way?")
        options(
            DialogueOption("let_meee_innn", "Yes, Ok, I'll go into the village!"),
            DialogueOption("lettt_me_iiiinnnnnnnn", "I think I'll see it some other time."),
        )

        label("let_meee_innn")
        line("Mosol leads you into the village.")
        exec { player, _ ->
            sendMessage(player, "Mosol leaves you by the gate and walks back out into the jungle.")
            teleport(player, Location(2867, 2953, 0))
        }
        goto("end")

        label("lettt_me_iiiinnnnnnnn")
        exec { player, _ ->
            sendMessage(player, "You decide not to visit the village.")
        }
        goto("end")
    }
}