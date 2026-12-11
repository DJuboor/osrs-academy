package content.quest.biohazard

import content.data.Quests
import content.quest.biohazard.Biohazard.Companion.CLIMBED_LADDER
import content.quest.biohazard.Biohazard.Companion.COMPLETE
import content.quest.biohazard.Biohazard.Companion.FOUND_DISTILLATOR
import content.quest.biohazard.Biohazard.Companion.FOUND_SECRET
import content.quest.biohazard.Biohazard.Companion.GIVEN_DISTILLATOR
import content.quest.biohazard.Biohazard.Companion.POISONED_STEW
import content.quest.biohazard.Biohazard.Companion.RELEASED_PIGEONS
import content.quest.biohazard.Biohazard.Companion.REPORTED_ELENA
import content.quest.biohazard.Biohazard.Companion.SPOKEN_CHEMIST
import content.quest.biohazard.Biohazard.Companion.SPOKEN_JERICO
import content.quest.biohazard.Biohazard.Companion.STARTED
import content.quest.biohazard.Biohazard.Companion.USED_BIRDFEED
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * Talk-to dialogues of Biohazard. Lines are the 2004 script's (Elena, Jerico, Omart, Kilron, Nurse Sarah, the
 * mourners, the chemist, his three errand boys, Guidor and his wife, King Lathas), kept word for word.
 */

class ElenaBiohazardDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (Biohazard.stage(player)) {
                0 -> if (isQuestComplete(player, Quests.PLAGUE_CITY)) "start" else "stranger"
                STARTED -> "started"
                SPOKEN_JERICO, USED_BIRDFEED -> "spoken_jerico"
                RELEASED_PIGEONS -> "pigeons"
                CLIMBED_LADDER, POISONED_STEW -> "no_distillator"
                FOUND_DISTILLATOR -> if (inInventory(player, Items.DISTILLATOR_420)) "distillator" else "distillator_missing"
                GIVEN_DISTILLATOR, SPOKEN_CHEMIST -> "errand"
                FOUND_SECRET -> "secret"
                REPORTED_ELENA -> "see_king"
                else -> "complete"
            })
        }

        label("stranger")
            player(ChatAnim.HAPPY, "Good day to you.")
            npc("Good day.")

        label("start")
            player(ChatAnim.HAPPY, "Good day to you Elena.")
            npc(ChatAnim.HAPPY, "You too, thanks for freeing me.")
            npc(ChatAnim.SAD, "It's just a shame the mourners confiscated my equipment.")
            player(ChatAnim.ASKING, "What did they take?")
            npc("My distillator. I can't test any plague samples without it. They're holding it in the mourner quarters in West Ardougne.")
            npc("I must somehow retrieve that distillator if I am to find a cure for this awful affliction.")
            options(
                DialogueOption("accept", "I'll try to retrieve it for you."),
                DialogueOption("decline", "Well, good luck.")
            )

        label("accept")
            npc("I was hoping you would say that. Unfortunately they discovered the tunnel and filled it in. We need another way over the wall.")
            player(ChatAnim.ASKING, "Any ideas?")
            exec { player, _ -> if (!startQuest(player, Quests.BIOHAZARD)) loadLabel(player, "end") }
            npc("My father's friend Jerico is in communication with West Ardougne. He might be able to help us, he lives next to the chapel.")

        label("decline")
            npc(ChatAnim.THINKING, "Thanks traveller.")

        label("started")
            player(ChatAnim.HAPPY, "Hello Elena.")
            npc(ChatAnim.HAPPY, "Hello brave adventurer. Any luck finding my distillator?")
            player(ChatAnim.SAD, "No, I'm afraid not.")
            npc("Speak to Jerico, he will help you to cross the wall. He lives next to the chapel.")

        label("spoken_jerico")
            player(ChatAnim.HAPPY, "Hello Elena, I've spoken to Jerico.")
            npc(ChatAnim.ASKING, "Was he able to help?")
            player("He has two friends who will help me cross the wall, but first I need to distract the watch tower.")
            npc(ChatAnim.THINKING, "Hmm, could be tricky.")

        label("pigeons")
            player(ChatAnim.HAPPY, "Elena, I've distracted the guards at the watchtower.")
            npc("Yes, I saw. Quickly meet with Jerico's friends and cross the wall before the pigeons fly off.")

        label("no_distillator")
            player(ChatAnim.HAPPY, "Hello again.")
            npc(ChatAnim.ASKING, "You're back, did you find the distillator?")
            player(ChatAnim.SAD, "I'm afraid not.")
            npc(ChatAnim.SAD, "I can't test the samples without the distillator. Please don't give up until you find it.")

        label("distillator_missing")
            npc(ChatAnim.ASKING, "So, have you managed to retrieve my distillator?")
            player(ChatAnim.SAD, "I'm afraid not.")
            npc(ChatAnim.SAD, "Oh, you haven't... People may be dying even as we speak.")

        label("distillator")
            npc(ChatAnim.ASKING, "So, have you managed to retrieve my distillator?")
            player(ChatAnim.HAPPY, "Yes, here it is!")
            npc(ChatAnim.HAPPY, "You have? That's great! Now can you pass me those reaction agents please?")
            line("You hand Elena the distillator and an assortment of vials.")
            player("Those look pretty fancy.")
            npc("Well, yes and no. The liquid honey isn't worth much, but the others are. Especially this colourless ethenea. Be careful with the sulphuric broline, it's highly poisonous.")
            player("You're not kidding, I can smell it from here!")
            line("Elena puts the agents through the distillator.")
            npc(ChatAnim.THINKING, "I don't understand... the touch paper hasn't changed colour at all...")
            npc("You'll need to go and see my old mentor Guidor. He lives in Varrock. Take these vials and this sample to him.")
            exec { player, _ ->
                if (!removeItem(player, Items.DISTILLATOR_420)) { loadLabel(player, "end"); return@exec }
                Biohazard.setStage(player, GIVEN_DISTILLATOR)
                for (item in intArrayOf(Items.LIQUID_HONEY_416, Items.ETHENEA_415, Items.SULPHURIC_BROLINE_417, Items.PLAGUE_SAMPLE_418)) addItemOrDrop(player, item)
            }
            line("Elena gives you three vials and a sample in a tin container.")
            npc("But first you'll need some more touch paper. Go and see the chemist in Rimmington.")
            npc("Just don't get into any fights, and be careful who you speak to.")
            npc("Those vials are fragile, and plague carriers don't tend to be too popular.")

        label("errand")
            npc(ChatAnim.ASKING, "What are you doing back here?")
            options(
                DialogueOption("goodbye", "I just find it hard to say goodbye sometimes.", expression = ChatAnim.SAD),
                DialogueOption("lost", "I'm afraid I've lost some of the stuff that you gave me...", expression = ChatAnim.SAD),
                DialogueOption("forgot", "I've forgotten what I need to do.", expression = ChatAnim.SAD)
            )

        label("goodbye")
            npc(ChatAnim.THINKING, "Yes... I have feelings for you too...")
            npc(ChatAnim.ANGRY, "Now get back to work!")

        label("lost")
            npc("That's alright, I've got plenty.")
            exec { player, _ ->
                for (item in intArrayOf(Items.LIQUID_HONEY_416, Items.ETHENEA_415, Items.SULPHURIC_BROLINE_417, Items.PLAGUE_SAMPLE_418))
                    if (!inInventory(player, item)) addItemOrDrop(player, item)
                sendMessage(player, "Elena replaces your items.")
            }
            npc("Ok, so that's your colourless Ethenea... Some highly toxic sulphuric broline... And some bog-standard liquid honey...")
            player(ChatAnim.HAPPY, "Great, I'll be on my way.")

        label("forgot")
            npc("Go to Rimmington and get some touch paper from the chemist. Use his errand boys to smuggle the vials into Varrock.")
            npc("Then collect the samples and take them to Guidor, my old mentor.")
            player("Ok, I'll get to it.")

        label("secret")
            npc(ChatAnim.HAPPY, "You're back! So what did Guidor say?")
            player(ChatAnim.THINKING, "Nothing.")
            npc(ChatAnim.THINKING, "What?")
            player(ChatAnim.THINKING, "He said that there is no plague.")
            npc(ChatAnim.ASKING, "So what, this thing has all been a big hoax?")
            player("Or maybe we're about to uncover something huge.")
            npc("Then I think this thing may be bigger than both of us.")
            player(ChatAnim.ASKING, "What do you mean?")
            exec { player, _ -> Biohazard.setStage(player, REPORTED_ELENA) }
            npc("I mean you need to go right to the top... You need to see the King of East Ardougne!")

        label("see_king")
            player(ChatAnim.HAPPY, "Hello Elena.")
            npc("You must go see King Lathas immediately!")

        label("complete")
            player(ChatAnim.HAPPY, "Hello Elena.")
            npc(ChatAnim.HAPPY, "Hey, how are you?")
            player(ChatAnim.HAPPY, "Good thanks, yourself?")
            npc(ChatAnim.HAPPY, "Not bad, let me know when you hear from King Lathas again.")
            player(ChatAnim.HAPPY, "Will do.")
    }
}

class JericoDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (Biohazard.stage(player)) {
                0 -> "stranger"
                STARTED -> "started"
                SPOKEN_JERICO, USED_BIRDFEED -> "distract"
                RELEASED_PIGEONS -> "pigeons"
                else -> "crossed"
            })
        }

        label("stranger")
            player(ChatAnim.HAPPY, "Hello.")
            npc(ChatAnim.ASKING, "Can I help you?")
            player("Just passing by.")

        label("started")
            player(ChatAnim.HAPPY, "Hello Jerico.")
            npc("Hello, I've been expecting you. Elena tells me you need to cross the wall.")
            player("That's right.")
            npc("My messenger pigeons help me communicate with friends over the wall.")
            exec { player, _ -> Biohazard.setStage(player, SPOKEN_JERICO) }
            npc("I have arranged for two friends to aid you with a rope ladder. Omart is waiting for you at the south end of the wall.")
            npc(ChatAnim.HALF_GUILTY, "But be careful, if the mourners catch you the punishment will be severe.")
            player("Thanks Jerico.")

        label("distract")
            player(ChatAnim.HAPPY, "Hello Jerico, I need someway to distract the watch tower, any ideas?")
            npc("Hmmm. Nothing springs to mind.")
            options(
                DialogueOption("shout", "Maybe you could shout and scream, and call them away?", expression = ChatAnim.ASKING),
                DialogueOption("use_pigeons", "Maybe I could use your messenger pigeons to distract them?", expression = ChatAnim.ASKING),
                DialogueOption("quiet", "Maybe if I'm really quiet they won't notice me?", expression = ChatAnim.ASKING),
                DialogueOption("no_idea", "I can't think of anything either.", expression = ChatAnim.ASKING)
            )

        label("shout")
            npc("So they chase after me?")
            player("Yes. How quickly can you run?")
            npc("No. I don't like this idea.")

        label("use_pigeons")
            npc("You might have some luck with that idea. The pigeons are around the back of my house if you want to try that.")
            player(ChatAnim.HAPPY, "Ok, maybe I'll give it a go.")

        label("quiet")
            npc(ChatAnim.ASKING, "And what stops them seeing you?")
            player(ChatAnim.ASKING, "Well... perhaps I wait till nightfall?")
            npc(ChatAnim.ASKING, "There's no time for that.")

        label("no_idea")
            npc("That's too bad.")

        label("pigeons")
            player(ChatAnim.HAPPY, "Hello there.")
            npc("The guards are distracted by the birds, you must go now, quickly traveller.")

        label("crossed")
            player(ChatAnim.HAPPY, "Hello again Jerico.")
            npc("So you've returned traveller. Did you get what you wanted?")
            player("Not yet.")
            npc("Omart will be waiting by the wall, in case you need to cross again.")
    }
}

class OmartDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (Biohazard.stage(player)) {
                0, STARTED -> "stranger"
                SPOKEN_JERICO, USED_BIRDFEED -> "need_distraction"
                RELEASED_PIGEONS -> "throw_ladder"
                CLIMBED_LADDER, POISONED_STEW, FOUND_DISTILLATOR -> "again"
                else -> "too_risky"
            })
        }

        label("stranger")
            player(ChatAnim.HAPPY, "Hello there.")
            npc(ChatAnim.HAPPY, "Hello.")
            player(ChatAnim.ASKING, "How are you?")
            npc("Fine thanks.")

        label("need_distraction")
            player("Omart, Jerico said you might be able to help me.")
            npc("He informed me of your problem traveller. I would be glad to help, I have a rope ladder and my associate, Kilron, is waiting on the other side.")
            player(ChatAnim.HAPPY, "Good stuff.")
            npc(ChatAnim.SAD, "Unfortunately we can't risk it with the watch tower so close. So first we need to distract the guards in the tower.")
            player(ChatAnim.ASKING, "How?")
            npc("Try asking Jerico, if he's not too busy with his pigeons. I'll be waiting here for you.")

        label("throw_ladder")
            npc(ChatAnim.HAPPY, "Well done, the guards are having real trouble with those birds. You must go now traveller, it's your only chance.")
            line("Omart calls to his associate.")
            npc("Kilron!")
            line("He throws one end of the rope ladder over the wall.")
            npc("You must go now traveller.")
            goto("choose")

        label("again")
            player(ChatAnim.HAPPY, "Hello Omart.")
            npc(ChatAnim.HAPPY, "Hello traveller. The guards are still distracted if you wish to cross the wall.")
            goto("choose")

        label("choose")
            options(
                DialogueOption("cross", "Ok, lets do it."),
                DialogueOption("later", "I'll be back soon.")
            )

        label("cross")
            exec { player, _ -> BiohazardListeners.climbLadder(player, BiohazardListeners.WEST_OF_WALL) }

        label("later")
            npc("Don't take too long, those mourners will soon be rid of those birds.")

        label("too_risky")
            player(ChatAnim.HAPPY, "Hello Omart.")
            npc("Hello adventurer. I'm afraid it's too risky to use the ladder again, but I believe that Edmond's working on another tunnel.")
    }
}

class KilronDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (Biohazard.stage(player) >= CLIMBED_LADDER) "back" else "stranger") }

        label("stranger")
            player(ChatAnim.HAPPY, "Hello there.")
            npc(ChatAnim.HAPPY, "Hello.")
            player(ChatAnim.ASKING, "How are you?")
            npc("Busy.")

        label("back")
            player(ChatAnim.HAPPY, "Hello Kilron.")
            npc("Hello traveller. Do you need to go back over?")
            options(
                DialogueOption("not_yet", "Not yet Kilron."),
                DialogueOption("yes", "Yes I do.")
            )

        label("not_yet")
            npc("Okay, just give me the word.")

        label("yes")
            npc(ChatAnim.HALF_GUILTY, "Okay, quickly now!")
            exec { player, _ -> BiohazardListeners.climbLadder(player, BiohazardListeners.EAST_OF_WALL) }
    }
}

class WatchtowerMournerDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Keep away civilian.")
        player("What's it to you?")
        npc("This tower's here for your protection.")
    }
}

class NurseSarahBiohazardDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (Biohazard.stage(player) == POISONED_STEW) "poisoned" else "coping") }

        label("poisoned")
            player(ChatAnim.HAPPY, "Hello nurse.")
            npc(ChatAnim.HAPPY, "Oh hello there.")
            npc("I'm afraid I can't stop and talk, a group of mourners have become ill with food poisoning. I need to go over and see what I can do.")
            player(ChatAnim.HALF_GUILTY, "Hmmm, strange that!")

        label("coping")
            player(ChatAnim.HAPPY, "Hello nurse.")
            npc(ChatAnim.SAD, "I don't know how much longer I can cope here.")
            player(ChatAnim.ASKING, "What? Is the plague getting to you?")
            npc(ChatAnim.THINKING, "No, strangely enough the people here don't seem to be affected. It's just the awful living conditions that is making people ill.")
            player(ChatAnim.THINKING, "I was under the impression that everyone here was affected.")
            npc(ChatAnim.THINKING, "Me too, but that doesn't seem to be the case.")
    }
}

/** The guard at the headquarters door while the mourners are ill and no doctor has come. */
class HeadquartersGuardDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Stay away from there.")
        player(ChatAnim.ASKING, "Why?")
        npc("Several mourners are ill with food poisoning, we're waiting for a doctor.")
    }
}

/** The mourners downstairs, sick from the stew. */
class SickMournerDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Hello there.")
        npc(ChatAnim.SAD, "Oh dear oh dear. I feel terrible, I think it was the stew.")
        player("You should be more careful with your ingredients.")
        exec { player, _ -> loadLabel(player, if (Biohazard.wearingGown(player)) "doctor" else "no_doctor") }

        label("doctor")
            npc(ChatAnim.SAD, "There is one mourner who's really sick. They're resting upstairs. You should see to them first.")
            player("Okay, I'll see what I can do.")

        label("no_doctor")
            npc(ChatAnim.SAD, "I need a doctor. The nurse's hut is to the south west. Go now and bring us a doctor, that's an order.")
    }
}

/** The mourner upstairs: whatever the "doctor" prescribes, he sees through it and attacks. He carries the key. */
class DyingMournerDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Hello there.")
        npc(ChatAnim.SAD, "You're here at last! I don't know what I've eaten but I feel like I'm on death's door.")
        player("Hmm... interesting, sounds like food poisoning.")
        npc(ChatAnim.SAD, "Yes, I'd figured that out already. What can you give me to help.")
        options(
            DialogueOption("breath", "Just hold your breath and count to ten."),
            DialogueOption("pray", "The best I can do is pray for you."),
            DialogueOption("fatal", "There's nothing I can do, it's fatal.")
        )

        label("breath")
            npc(ChatAnim.THINKING, "What? How will that help? What kind of doctor are you?")
            player(ChatAnim.HALF_GUILTY, "Erm... I'm new, I just started.")
            npc(ChatAnim.ANGRY, "You're no doctor!")
            exec { player, npc -> npc.attack(player) }

        label("pray")
            npc(ChatAnim.ANGRY, "Pray for me? You're no doctor... You're an imposter!")
            exec { player, npc -> npc.attack(player) }

        label("fatal")
            npc(ChatAnim.AMAZED, "No, I'm too young to die! I've never even had a girlfriend.")
            player("That's life for you.")
            npc(ChatAnim.THINKING, "Wait a minute, where's your equipment?")
            player(ChatAnim.HALF_GUILTY, "It's erm... at home.")
            npc(ChatAnim.ANGRY, "You're no doctor!")
            exec { player, npc -> npc.attack(player) }
    }
}

class ChemistBiohazardDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Sorry, I'm afraid we're just closing now. You'll have to come back another time.")
        options(
            DialogueOption("cant_wait", "This can't wait, I'm carrying a plague sample.", spokenText = "This can't wait, I'm carrying a plague sample that desperately needs analysis."),
            DialogueOption("friend", "It's ok, I'm Elena's friend.")
        )

        label("cant_wait", "more_paper")
            exec { player, _ -> removeItem(player, Items.PLAGUE_SAMPLE_418) }
            npc(ChatAnim.AMAZED, "You idiot! A plague sample should be confined to a lab! I'm taking it off you. I'm afraid it's the only responsible thing to do.")
            line("He takes the plague sample from you.")

        label("friend")
            npc("Oh, well that's different then. Must be pretty important to come all this way.")
            npc(ChatAnim.ASKING, "How's everyone doing there anyway? Wasn't there some plague scare?")
            options(
                DialogueOption("more_paper", "I need some more touch paper for this plague sample.", spokenText = "That's why I'm here. I need some more touch paper for this plague sample."),
                DialogueOption("guidor", "I just need some touch paper for a guy called Guidor.", spokenText = "Who knows... I just need some touch paper for a guy called Guidor.")
            )

        label("guidor")
            npc("Guidor? This one's on me then... the poor guy. Sorry for the interrogation.")
            npc(ChatAnim.HALF_GUILTY, "It's just that there've been rumours of someone travelling with the plague on them.")
            npc(ChatAnim.SAD, "They're even doing spot checks in Varrock. It's a pharmaceutical disaster!")
            player("Oh right... so am I going to be ok carrying these three vials with me?")
            npc("With touch paper as well? You're asking for trouble. You'd better use my errand boys, outside. Give them a vial each.")
            npc("They're not the most reliable people in the world. One's a painter, one's a gambler, and one's a drunk. Still if you pay peanuts you'll get monkeys, right?")
            npc("It's better than entering Varrock with half a laboratory in your napsack.")
            player(ChatAnim.HAPPY, "Ok, thanks for your help. I know Elena appreciates it.")
            npc("Yes well don't stand around here gassing. You'd better hurry if you want to see Guidor... He won't be around for much longer.")
            exec { player, _ ->
                Biohazard.setStage(player, SPOKEN_CHEMIST)
                addItemOrDrop(player, Items.TOUCH_PAPER_419)
            }
            line("He gives you the touch paper.")
    }
}

class ChemistTouchPaperDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.HAPPY, "Hello again.")
        npc(ChatAnim.ASKING, "Oh hello, do you need more touch paper?")
        player(ChatAnim.HAPPY, "Yes please.")
        npc(ChatAnim.HAPPY, "Ok, here you go.")
        exec { player, _ -> addItemOrDrop(player, Items.TOUCH_PAPER_419) }
        line("The chemist gives you some touch paper.")
    }
}

/**
 * The chemist's errand boys: each takes one vial from Rimmington to the Dancing Donkey Inn in Varrock. Hops can be
 * trusted only with the sulphuric broline (he drinks the rest), Chancy only with the liquid honey (he sells anything
 * worth money) and Da Vinci only with the ethenea (he paints with the others).
 */
enum class ErrandBoy(val attr: String, val rimmington: Int, val varrock: Int, val trusted: Int) {
    HOPS(Biohazard.ATTR_HOPS, NPCs.HOPS_340, NPCs.HOPS_341, Items.SULPHURIC_BROLINE_417),
    CHANCY(Biohazard.ATTR_CHANCY, NPCs.CHANCY_338, NPCs.CHANCY_339, Items.LIQUID_HONEY_416),
    DA_VINCI(Biohazard.ATTR_DA_VINCI, NPCs.DA_VINCI_336, NPCs.DA_VINCI_337, Items.ETHENEA_415);

    companion object {
        const val TRUSTED = 1
        const val LOST = 2
    }
}

class ErrandBoyDialogue(private val boy: ErrandBoy) : DialogueLabeller() {
    private fun give(vial: Int, name: String) {
        label("give_$vial")
            exec { player, _ ->
                if (!removeItem(player, vial)) { loadLabel(player, "nothing"); return@exec }
                setAttribute(player, boy.attr, if (vial == boy.trusted) ErrandBoy.TRUSTED else ErrandBoy.LOST)
                sendMessage(player, "You give him the vial of $name.")
            }
            when (boy) {
                ErrandBoy.HOPS -> {
                    player("Ok, I'll see you in Varrock.")
                    npc(ChatAnim.HAPPY, "Sure, I'm a regular at the Dancing Donkey Inn as it happens.")
                }
                ErrandBoy.CHANCY -> {
                    player("Right. I'll see you later in the Dancing Donkey Inn.")
                    npc(ChatAnim.HAPPY, "Be lucky!")
                }
                ErrandBoy.DA_VINCI -> {
                    player("Ok, we're meeting at the Dancing Donkey in Varrock right?")
                    npc(ChatAnim.HAPPY, "That's right.")
                }
            }
    }

    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                getAttribute(player, boy.attr, 0) != 0 -> "carrying"
                Biohazard.stage(player) == SPOKEN_CHEMIST -> "offer"
                else -> "busy"
            })
        }

        label("carrying")
            when (boy) {
                ErrandBoy.HOPS -> npc("I suppose I'd better get going. I'll meet you at the Dancing Donkey Inn.")
                ErrandBoy.CHANCY -> npc("Look, I've got your vial but I'm not taking two. I always like to play the percentages.")
                ErrandBoy.DA_VINCI -> npc("Oh, it's you again. Please don't distract me now, I'm contemplating the sublime.")
            }

        label("busy")
            when (boy) {
                ErrandBoy.HOPS -> line("He isn't in a fit state to talk.")
                ErrandBoy.CHANCY -> line("Chancy doesn't feel like talking.")
                ErrandBoy.DA_VINCI -> line("Da Vinci does not feel sufficiently moved to talk.")
            }

        label("offer")
            when (boy) {
                ErrandBoy.HOPS -> {
                    player("Hi, I've got something for you to take to Varrock.")
                    npc("Sounds like pretty thirsty work.")
                    player("Well, there's an Inn in Varrock if you're desperate.")
                    npc(ChatAnim.HALF_GUILTY, "Don't worry, I'm a pretty resourceful fellow you know.")
                }
                ErrandBoy.CHANCY -> {
                    player("Hello, I've got a vial for you to take to Varrock.")
                    npc(ChatAnim.AMAZED, "Tssch... that chemist asks for a lot for the wages he pays.")
                    player("Maybe you should ask him for more money.")
                    npc(ChatAnim.HALF_GUILTY, "Nah... I just use my initiative here and there.")
                }
                ErrandBoy.DA_VINCI -> {
                    player("Hello, I hear you're an errand boy for the chemist.")
                    npc(ChatAnim.ASKING, "Well that's my job yes. But I don't necessarily define my identity in such black and white terms.")
                    player("Good for you. Now can you take a vial to Varrock for me?")
                    npc(ChatAnim.HALF_GUILTY, "Go on then.")
                }
            }
            options(
                DialogueOption("give_${Items.ETHENEA_415}", "You give him the vial of ethenea...", skipPlayer = true),
                DialogueOption("give_${Items.LIQUID_HONEY_416}", "You give him the vial of liquid honey...", skipPlayer = true),
                DialogueOption("give_${Items.SULPHURIC_BROLINE_417}", "You give him the vial of sulphuric broline...", skipPlayer = true)
            )

        give(Items.ETHENEA_415, "ethenea")
        give(Items.LIQUID_HONEY_416, "liquid honey")
        give(Items.SULPHURIC_BROLINE_417, "sulphuric broline")

        label("nothing")
            line("You can't give him what you don't have.")
    }
}

class ErrandBoyVarrockDialogue(private val boy: ErrandBoy) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val carried = getAttribute(player, boy.attr, 0)
            removeAttribute(player, boy.attr)
            if (carried == ErrandBoy.TRUSTED) addItemOrDrop(player, boy.trusted)
            loadLabel(player, when (carried) { ErrandBoy.TRUSTED -> "kept"; ErrandBoy.LOST -> "lost"; else -> "busy" })
        }

        label("busy")
            when (boy) {
                ErrandBoy.HOPS -> line("He isn't in a fit state to talk.")
                ErrandBoy.CHANCY -> line("Chancy doesn't feel like talking.")
                ErrandBoy.DA_VINCI -> line("Da Vinci does not feel sufficiently moved to talk.")
            }

        label("kept")
            when (boy) {
                ErrandBoy.HOPS -> {
                    player(ChatAnim.HAPPY, "Hello, how was your journey?")
                    npc("Pretty thirst-inducing actually...")
                    player(ChatAnim.THINKING, "Please tell me that you haven't drunk the contents...")
                    npc(ChatAnim.AMAZED, "Oh the gods no! What do you take me for?")
                    npc("Here's your vial anyway.")
                    line("He gives you the vial of sulphuric broline.")
                    player("Thanks, I'll let you get your drink now.")
                }
                ErrandBoy.CHANCY -> {
                    player(ChatAnim.HAPPY, "Hi, thanks for doing that.")
                    npc(ChatAnim.HAPPY, "No problem.")
                    line("He gives you the vial of liquid honey.")
                    npc(ChatAnim.SAD, "Next time give me something more valuable... I couldn't get anything for this on the blackmarket.")
                    player("That was the idea.")
                }
                ErrandBoy.DA_VINCI -> {
                    npc(ChatAnim.HAPPY, "Hello again. I hope your journey was as pleasant as mine.")
                    player(ChatAnim.HAPPY, "Well, as they say, it's always sunny in RuneScape.")
                    npc(ChatAnim.HAPPY, "Ok, here it is.")
                    line("He gives you the vial of ethenea.")
                    player(ChatAnim.HAPPY, "Thanks, you've been a big help.")
                }
            }

        label("lost")
            when (boy) {
                ErrandBoy.HOPS -> {
                    player(ChatAnim.HAPPY, "Hello, how was your journey?")
                    npc("Pretty thirst-inducing actually...")
                    player(ChatAnim.THINKING, "Please tell me that you haven't drunk the contents...")
                    npc(ChatAnim.HALF_GUILTY, "Of course I can tell you that I haven't drunk the contents...")
                    npc(ChatAnim.HALF_GUILTY, "But I'd be lying. Sorry about that me old mucker, can I get you a drink?")
                    player(ChatAnim.ANGRY, "No, I think you've done enough for now.")
                }
                ErrandBoy.CHANCY -> {
                    player(ChatAnim.HAPPY, "Hi, thanks for doing that.")
                    npc(ChatAnim.HAPPY, "No problem. I've got some money for you actually.")
                    player(ChatAnim.THINKING, "What do you mean?")
                    npc(ChatAnim.HALF_GUILTY, "Well, it turns out that potion you gave me, was quite valuable...")
                    player(ChatAnim.AMAZED, "What?")
                    npc(ChatAnim.HALF_GUILTY, "I know that I probably shouldn't have sold it... but some friends and I were having a little wager, the odds were just too good!")
                    player(ChatAnim.ANGRY, "You sold my vial and gambled with the money?!")
                    npc(ChatAnim.HALF_GUILTY, "Actually yes... but praise be to Saradomin because I won! So all's well that ends well right?")
                    options(
                        DialogueOption("chancy_truth", "No! Nothing could be further from the truth!", expression = ChatAnim.ANGRY),
                        DialogueOption("chancy_idea", "You have no idea what you have just done!", expression = ChatAnim.ANGRY)
                    )
                }
                ErrandBoy.DA_VINCI -> {
                    npc(ChatAnim.HAPPY, "Hello again. I hope your journey was as pleasant as mine.")
                    player(ChatAnim.HAPPY, "Yep. Anyway, I'll take the package off you now.")
                    npc(ChatAnim.ASKING, "Package? That's a funny way to describe a liquid of such exquisite beauty!")
                    options(
                        DialogueOption("vinci_rest", "I'm getting a bad feeling about this.", expression = ChatAnim.SAD),
                        DialogueOption("vinci_rest", "Just give me the stuff now please.")
                    )
                }
            }

        label("chancy_truth")
            npc("Well, there's no pleasing some people.")

        label("chancy_idea")
            npc("Ignorance is bliss I'm afraid.")

        label("vinci_rest")
            player(ChatAnim.ASKING, "You do still have it don't you?")
            npc(ChatAnim.HAPPY, "Absolutely. It's just not stored in a vial anymore.")
            player(ChatAnim.THINKING, "What?")
            npc(ChatAnim.HAPPY, "Instead it has been liberated. It now gleams from the canvas of my latest epic: The Majesty of Varrock!")
            player(ChatAnim.SAD, "That's great. Thanks to you I'll have to walk back to East Ardougne to get another vial.")
            npc(ChatAnim.HAPPY, "Well you can't put a price on art.")
    }
}

class GuidorsWifeBiohazardDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                Biohazard.stage(player) == FOUND_SECRET -> "after"
                Biohazard.dressedAsPriest(player) -> "priest"
                else -> "refuse"
            })
        }

        label("after")
            player("Hello again.")
            npc(ChatAnim.SAD, "Hello there. I fear Guidor may not be long for this world!")

        label("priest")
            npc(ChatAnim.SAD, "Father, thank heavens you're here! My husband is very ill! Perhaps you could read him his final rites?")
            player("I'll see what I can do.")

        label("refuse")
            player("Hello, I'm a friend of Elena, here to see Guidor.")
            npc(ChatAnim.SAD, "I'm afraid...(she sobs)...that Guidor is not long for this world! So I'm not letting people see him now.")
            player("I'm really sorry to hear about Guidor.")
            player(ChatAnim.ANGRY, "But I do have some very important business to attend to!")
            npc(ChatAnim.ANGRY, "You heartless rogue! What could be more important than Guidor's life? A life spent well, if not always wisely... I just hope that Saradomin shows mercy on his soul!")
            player(ChatAnim.THINKING, "Guidor is a religious man?")
            npc(ChatAnim.SAD, "Oh god no! But I am! If only I could get him to see a priest!")
    }
}

class GuidorDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (Biohazard.stage(player)) {
                SPOKEN_CHEMIST -> "visit"
                FOUND_SECRET, REPORTED_ELENA, COMPLETE -> "after"
                else -> "no_visitors"
            })
        }

        label("no_visitors")
            npc(ChatAnim.SAD, "I don't really want any visitors just now.")

        label("after")
            player(ChatAnim.HAPPY, "Hello again Guidor.")
            npc("Well, hello traveller. I still can't understand why they would lie about the plague.")
            player("It's strange, anyway how are you doing?")
            npc("I'm hanging in there.")
            player("Good for you.")

        label("visit")
            player("Hello, you must be Guidor. I understand that you are unwell.")
            npc(ChatAnim.ANGRY, "Is my wife asking priests to visit me now? I'm a man of science for god's sake.")
            npc("Ever since she heard rumors of a plague carrier travelling from Ardougne she's kept me under house arrest.")
            npc(ChatAnim.SAD, "Of course she means well, and I am quite frail now... So what brings you here?")
            options(
                DialogueOption("plague", "I've come to ask your assistance in stopping a plague.", spokenText = "Well it's funny you should ask actually... I've come to ask your assistance in stopping a plague that could kill thousands."),
                DialogueOption("bless", "I was just going to bless your room and I've done that now.", spokenText = "Oh, nothing, I was just going to bless your room and I've done that now. Goodbye.")
            )

        label("bless")

        label("plague")
            npc(ChatAnim.AMAZED, "So you're the plague carrier!")
            options(
                DialogueOption("elena", "No! Well, yes...", spokenText = "No! Well, yes... but not exactly. It's contained in a sealed unit from Elena."),
                DialogueOption("elena", "I've been sent by your old pupil Elena.", spokenText = "I've been sent by your old pupil Elena, she's trying to halt the virus.")
            )

        label("elena")
            npc(ChatAnim.ASKING, "Elena eh?")
            player("Yes, she wants you to analyse it. You might be the only one who can help.")
            npc(ChatAnim.HAPPY, "Right then, sounds like we'd better get to work!")
            exec { player, _ -> if (!inInventory(player, Items.PLAGUE_SAMPLE_418)) loadLabel(player, "no_sample") }
            player(ChatAnim.HAPPY, "I have the plague sample.")
            npc("Now I'll be needing some liquid honey, some sulphuric broline, and then...")
            player(ChatAnim.HAPPY, "... some ethenea?")
            npc(ChatAnim.HAPPY, "Indeed!")
            exec { player, _ ->
                if (!Biohazard.VIALS.all { inInventory(player, it) }) { loadLabel(player, "no_reagents"); return@exec }
                if (!inInventory(player, Items.TOUCH_PAPER_419)) { loadLabel(player, "no_paper"); return@exec }
                for (item in Biohazard.VIALS + Items.PLAGUE_SAMPLE_418 + Items.TOUCH_PAPER_419) removeItem(player, item)
                Biohazard.setStage(player, FOUND_SECRET)
            }
            npc("Now I'll just apply these to the sample and... I don't get it... the touch paper has remained the same.")
            options(
                DialogueOption("why_elena", "That's why Elena wanted you to do it.", spokenText = "That's why Elena wanted you to do it, because she wasn't sure what was happening."),
                DialogueOption("verdict", "So what does that mean exactly?", expression = ChatAnim.ASKING)
            )

        label("why_elena")
            npc("Well that's just it, nothing has happened.")
            goto("verdict")

        label("verdict")
            npc("I don't know what this sample is, but it certainly isn't toxic.")
            player(ChatAnim.ASKING, "So what about the plague?")
            npc(ChatAnim.ANGRY, "Don't you understand? There is no Plague!")
            npc("I'm very sorry, I can see that you've worked very hard for this... ... but it seems that someone has been lying to you.")
            npc(ChatAnim.THINKING, "The only question is... ... why?")

        label("no_sample")
            npc("Seems like you don't actually HAVE the plague sample. It's a long way to come empty-handed... and quite a long way back too.")

        label("no_reagents")
            npc("Look, I need all three reagents to test the plague sample. Come back when you've got them.")

        label("no_paper")
            npc("Oh. You don't have any touch paper, and so I won't be able to help after all.")
    }
}

/** King Lathas, told that the plague is a hoax. Before and after this he belongs to Underground Pass and Regicide. */
class KingLathasBiohazardDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.ASKING, "I assume that you are the King of East Ardougne?")
        npc(ChatAnim.ANGRY, "You assume correctly, but where do you get such impertinence.")
        player("I get it from finding out that the plague is a hoax.")
        npc(ChatAnim.THINKING, "A hoax? I've never heard such a ridiculous thing...")
        player("I have evidence, from Guidor of Varrock.")
        npc("Ah... I see. Well then you are right about the plague. But I did it for the good of my people.")
        player(ChatAnim.ASKING, "When is it ever good to lie to people like that?")
        npc(ChatAnim.SAD, "When it protects them from a far greater danger, a fear too big to fathom.")
        options(
            DialogueOption("explain", "I don't understand...", expression = ChatAnim.THINKING),
            DialogueOption("wasted", "Well I've wasted enough of my time here.", spokenText = "I've wasted enough of my time here.", expression = ChatAnim.ANGRY)
        )

        label("wasted")
            npc("No time is ever wasted, thanks for all you've done.")

        label("explain")
            npc(ChatAnim.SAD, "Their King, Tyras, journeyed out to the West on a voyage of discovery. But he was captured by the Dark Lord.")
            npc(ChatAnim.SAD, "The Dark Lord agreed to spare his life, but only on one condition... That he would drink from the Chalice of Eternity.")
            player(ChatAnim.ASKING, "So what happened?")
            npc(ChatAnim.SAD, "The chalice corrupted him. He joined forces with the Dark Lord, the embodiment of pure evil, banished all those years ago...")
            npc(ChatAnim.SAD, "And so I erected this wall, not just to protect my people, but to protect all the people of RuneScape.")
            npc(ChatAnim.SAD, "Now, with the King of West Ardougne, the Dark Lord has an ally on the inside.")
            npc(ChatAnim.SAD, "So I'm sorry that I lied about the plague. I just hope that you can understand my reasons.")
            player(ChatAnim.ASKING, "Well at least I know now, but what can we do about it?")
            npc("Nothing at the moment, I'm waiting for my scouts to come back. They will tell us how we can get through the mountains.")
            npc(ChatAnim.ASKING, "When this happens, can I count on your support?")
            player("Absolutely!")
            npc(ChatAnim.HAPPY, "Thank the gods! I give you permission to use my training area.")
            npc(ChatAnim.HAPPY, "It's located just to the north west of Ardougne, there you can prepare for the challenge ahead.")
            player(ChatAnim.ASKING, "Ok. There's just one thing I don't understand, how do you know so much about King Tyras?")
            npc(ChatAnim.SAD, "How could I not do? He was my brother.")
            exec { player, _ -> finishQuest(player, Quests.BIOHAZARD) }
    }
}
