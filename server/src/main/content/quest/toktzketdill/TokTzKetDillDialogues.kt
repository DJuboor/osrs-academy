package content.quest.toktzketdill

import content.data.Quests
import content.quest.toktzketdill.TokTzKetDill.Companion.ATTR_ENDING
import content.quest.toktzketdill.TokTzKetDill.Companion.ATTR_HUR
import content.quest.toktzketdill.TokTzKetDill.Companion.ATTR_KET
import content.quest.toktzketdill.TokTzKetDill.Companion.ATTR_MEJ
import content.quest.toktzketdill.TokTzKetDill.Companion.ATTR_MEJLOR
import content.quest.toktzketdill.TokTzKetDill.Companion.ATTR_MOD
import content.quest.toktzketdill.TokTzKetDill.Companion.ATTR_PLOT
import content.quest.toktzketdill.TokTzKetDill.Companion.ATTR_ROLE
import content.quest.toktzketdill.TokTzKetDill.Companion.ATTR_XIL
import content.quest.toktzketdill.TokTzKetDill.Companion.CHAMBER
import content.quest.toktzketdill.TokTzKetDill.Companion.COMPLETE
import content.quest.toktzketdill.TokTzKetDill.Companion.GUIDE
import content.quest.toktzketdill.TokTzKetDill.Companion.HUR_BREKT
import content.quest.toktzketdill.TokTzKetDill.Companion.HUR_FROK
import content.quest.toktzketdill.TokTzKetDill.Companion.HUR_KLAG
import content.quest.toktzketdill.TokTzKetDill.Companion.KET_JOK
import content.quest.toktzketdill.TokTzKetDill.Companion.KILLED
import content.quest.toktzketdill.TokTzKetDill.Companion.LIBRARY
import content.quest.toktzketdill.TokTzKetDill.Companion.MEJ_KOL
import content.quest.toktzketdill.TokTzKetDill.Companion.MEJ_MALK
import content.quest.toktzketdill.TokTzKetDill.Companion.MINER_JOK
import content.quest.toktzketdill.TokTzKetDill.Companion.MINER_KLAG
import content.quest.toktzketdill.TokTzKetDill.Companion.MINER_KOL
import content.quest.toktzketdill.TokTzKetDill.Companion.MINER_MOR
import content.quest.toktzketdill.TokTzKetDill.Companion.OAK_PLANK
import content.quest.toktzketdill.TokTzKetDill.Companion.PERMITTED
import content.quest.toktzketdill.TokTzKetDill.Companion.PLAY
import content.quest.toktzketdill.TokTzKetDill.Companion.PLOT_AGREED
import content.quest.toktzketdill.TokTzKetDill.Companion.RELDO
import content.quest.toktzketdill.TokTzKetDill.Companion.STARTED
import content.quest.toktzketdill.TokTzKetDill.Companion.STONE_TABLET
import content.quest.toktzketdill.TokTzKetDill.Companion.TABLET
import content.quest.toktzketdill.TokTzKetDill.Companion.TAUGHT
import content.quest.toktzketdill.TokTzKetDill.Companion.TOURIST_GUIDE
import content.quest.toktzketdill.TokTzKetDill.Companion.TREATED_PLANK
import content.quest.toktzketdill.TokTzKetDill.Companion.TUNNEL_1
import content.quest.toktzketdill.TokTzKetDill.Companion.XIL_MOR
import content.quest.toktzketdill.TokTzKetDill.Companion.XIL_TOG
import content.quest.toktzketdill.TokTzKetDill.Companion.stage
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item

/*
 * Talk-to dialogues of TokTz-Ket-Dill, word for word from the RuneScape wiki's transcript of the quest
 * (archive/online/rs/transcripts-quests/Transcript_TokTz-Ket-Dill.wikitext). The transcript's later branches for The
 * Elder Kiln and The Brink of Extinction (2012) are left out as the 2009 game had none; the player is JalYt-Ket, the
 * title the TzHaar give everyone in 2009. Lines the transcript does not record (the page is marked incomplete: a
 * miner given a role written for another caste, Ket-Rok refusing entry, the journal) are marked "not in the transcript".
 */

/** The play's state, read by the miners, Ket-Lurk and Hur-Brekt. */
object Play {
    fun plot(p: Player) = getAttribute(p, ATTR_PLOT, 0)
    fun hur(p: Player) = getAttribute(p, ATTR_HUR, 0)
    fun mej(p: Player) = getAttribute(p, ATTR_MEJ, 0)
    fun xil(p: Player) = getAttribute(p, ATTR_XIL, 0)
    fun ket(p: Player) = getAttribute(p, ATTR_KET, 0)
    fun ending(p: Player) = getAttribute(p, ATTR_ENDING, 0)
    fun set(p: Player, key: String, value: Int) = setAttribute(p, key, value)
    fun role(p: Player, miner: String) = getAttribute(p, ATTR_ROLE + miner, 0)
    fun mod(p: Player, miner: String) = getAttribute(p, ATTR_MOD + miner, 0)

    /** A change that is too good for one miner and makes the others refuse to talk. */
    fun upset(p: Player) = hur(p) == 1 || mej(p) == 1 || xil(p) == 2 || ket(p) == 1 || ending(p) == 2 || ending(p) == 3

    /** Every addition the miners asked for, nothing too good, and an ending in which the plans only sometimes fail. */
    fun agreed(p: Player) = plot(p) == 2 && hur(p) == 2 && mej(p) == 2 && xil(p) == 1 && ket(p) == 0 && ending(p) == 4

    /** The additions are in and only the ending remains to settle. */
    fun readyForEnding(p: Player) = plot(p) == 2 && hur(p) == 2 && mej(p) == 2 && xil(p) == 1 && ket(p) == 0

    /** Back to the last story everyone accepted: the humans started it. */
    fun revert(p: Player) { for (k in arrayOf(ATTR_HUR, ATTR_MEJ, ATTR_XIL, ATTR_KET, ATTR_ENDING)) set(p, k, 0); set(p, ATTR_PLOT, 2) }

    /** Each miner's own role, changed to suit it (and Ket-Jok's not changed so far that it beats the TzHaar-Xil). */
    fun castRight(p: Player) =
        role(p, MINER_MOR) == 1 && role(p, MINER_KOL) == 2 && mod(p, MINER_KOL) == 1 &&
            role(p, MINER_JOK) == 3 && mod(p, MINER_JOK) == 1 && role(p, MINER_KLAG) == 4 && mod(p, MINER_KLAG) == 1
}

abstract class TzDialogue : DialogueLabeller() {
    val me: String get() = "JalYt-Ket-" + player!!.username

    /** "What did you call me?", the same for every TzHaar but for how it describes its own caste. */
    fun callMe(whatAreYou: Array<String>) {
        label("callme")
            npc("Are you not JalYt-Ket?")
            options(
                DialogueOption("callme_why", "Why do you call me 'JalYt-Ket'?"),
                DialogueOption("callme_guess", "I guess so..."),
                DialogueOption("callme_no", "No, I'm not!")
            )
        label("callme_why")
            npc("That what you are...you tough and strong, no?")
            player("Well, yes, I suppose I am...")
            npc("Then you JalYt-Ket!")
            options(
                DialogueOption("callme_you", "What are you then?"),
                DialogueOption("callme_thanks", "Thanks for explaining it.")
            )
        label("callme_you")
            for (line in whatAreYou) npc(line)
        label("callme_guess")
            npc("Well, then. There is no problem.")
        label("callme_no")
            npc("Whatever you say, JalYt!")
        label("callme_thanks")
    }
}

/** TzHaar-Mej-Malk, TzHaar-Xil-Tog and TzHaar-Hur-Frok at the collapse: the start, Hur-Frok's planks and the end. */
class GuardsDialogue : TzDialogue() {
    override fun addConversation() {
        exec { player, npc ->
            val stage = stage(player)
            loadLabel(player, when {
                stage == 0 -> "start"
                stage >= COMPLETE -> "after"
                stage == KILLED -> "saviour"
                npc.id == HUR_FROK -> "frok"
                else -> "waiting"
            })
        }

        label("start")
            npc(XIL_TOG, "What you want, $me?")
            options(
                DialogueOption("happened", "What has happened here?"),
                DialogueOption("callme", "What did you call me?"),
                DialogueOption("nothing", "Nothing.")
            )
        label("happened")
            npc(XIL_TOG, "I tell you what happened! Big creature dug tunnels under TzHaar city and TzHaar-Xil-Tog will kill it!")
            npc(MEJ_MALK, "Yes, TokTz-Ket-Dill dug tunnels under city and now the whole city is in danger.")
            npc(HUR_FROK, "Many TzHaar-Hur are trapped behind this collapse thanks to TokTz-Ket-Dill's tunnels!")
            player("A...TokTz-Ket...Dill, eh? A big lava monster?")
            npc(MEJ_MALK, "A four-legged creature with big claws, covered in stone plate armour. It walks when the lava sphere in the sky is not visible and digs lots of tunnels.")
            player("You mean...an armadillo? In the volcano?")
            npc(MEJ_MALK, "There are many creatures in volcano. One is the TokTz-Ket-Dill. TzHaar hunt them for food.")
            player("Haha. I always thought TzHaar ate rocks.")
            npc(MEJ_MALK, "Why would we eat rocks? We eat flesh like you JalYt.")
            player("I see. Well, why don't you just clear the rubble, then? You look strong enough for the job.")
            npc(XIL_TOG, "We are strong enough!")
            npc(HUR_FROK, "And TzHaar-Hur-Frok is very good miner.")
            npc(MEJ_MALK, "I am afraid it is not that simple, $me. If we mine, we risk another collapse. TokTz-Ket-Dill's tunnels are very unstable and run right under TzHaar city.")
            player("Can't you just fill the tunnels with rocks or something?")
            npc(MEJ_MALK, "We need to stabilise tunnels so that they do not cave in and ruin our city. But we need to get into them first. The only entrance we have found is too small for TzHaar to get into. We dare not make it bigger or tunnels might collapse.")
            exec { player, _ -> if (!player.questRepository.getQuest(Quests.TOKTZ_KET_DILL).hasRequirements(player)) loadLabel(player, "unready") }
            options(
                DialogueOption("accept", "Accept Quest", skipPlayer = true),
                DialogueOption("decline", "Not Right Now", skipPlayer = true),
                title = "Start the TokTz-Ket-Dill quest?"
            )
        label("unready")
            line("You need level 50 Construction, 43 Crafting, 41 Mining, 45 Strength", "and 40 Attack to help the TzHaar.")
        label("accept")
            player("Hmm. Maybe I'm small enough to fit through? And I'm more than capable when it comes to constructing things, so I should be able to repair the tunnels, as well.")
            npc(XIL_TOG, "Leave fate of city in hands of JalYt?")
            npc(MEJ_MALK, "We do not have much choice, TzHaar-Xil-Tog.")
            npc(HUR_FROK, "And we cannot leave TzHaar-Hur trapped.")
            npc(XIL_TOG, "Fine, but make sure you kill TokTz-Ket-Dill, too, so it does not dig more tunnels.")
            exec { player, _ -> startQuest(player, Quests.TOKTZ_KET_DILL) }
            player("Alright, I can do that.")
            npc(MEJ_MALK, "Thank you, $me. Go speak to TzHaar-Ket-Grol, it directly south of here then a little bit to the west. It guards entrance to tunnel. Come back to us when you have repaired tunnels and killed TokTz-Ket-Dill.")
        label("decline")
            player("Oh, that's a shame. Well, I hope it works out for you.")
        label("nothing")
            player("Nothing.")

        label("waiting")
            npc(XIL_TOG, "Are tunnels fixed and TokTz-Ket-Dill killed?")
            player("No, not yet.")

        label("frok")
            npc(HUR_FROK, "Are tunnels fixed and TzHaar-Hur safe yet?")
            options(
                DialogueOption("treat", "Can you treat these oak planks for me?", "Can you treat these oak planks for me? I need them to be fire-resistant before I can start repairing the tunnels.",
                    optionIf = { p, _ -> stage(p) >= PERMITTED && inInventory(p, OAK_PLANK) }),
                DialogueOption("notyet", "No, not yet.")
            )
        label("treat")
            npc(HUR_FROK, "Yes, hand them over and I can take care of it.")
            options(
                DialogueOption("hand", "Here you go."),
                DialogueOption("changed", "I've changed my mind.")
            )
        label("hand")
            exec { player, _ ->
                val n = amountInInventory(player, OAK_PLANK)
                if (n > 0 && removeItem(player, Item(OAK_PLANK, n))) addItem(player, TREATED_PLANK, n)
            }
            line("You hand over your planks to TzHaar-Hur-Frok... TzHaar-Hur-Frok", "treats the planks and hands them back.")
        label("changed")
        label("notyet")

        label("saviour")
            npc(XIL_TOG, "Are tunnels fixed and TokTz-Ket-Dill killed?")
            player("Yes, the TokTz-Ket-Dill is dead now and I have repaired all the damage it caused.")
            npc(MEJ_MALK, "That is very good news, JalYt. You have done TzHaar a great favour.")
            npc(XIL_TOG, "Xil-Tog is impressed, $me. I did not take you for a hunter.")
            exec { player, _ -> finishQuest(player, Quests.TOKTZ_KET_DILL) }
            npc(HUR_FROK, "Yes, very impressive. And you saved the TzHaar-Hur. Well done.")

        // after the quest: not in the transcript beyond the greeting
        label("after")
            npc(XIL_TOG, "What you want, $me?")
            options(
                DialogueOption("callme", "What did you call me?"),
                DialogueOption("nothing", "Nothing.")
            )

        callMe(arrayOf("Poor JalYt.", "I am TzHaar-Xil, one of the hunters for the city. We battle volcanic monsters and provide food and supplies for all TzHaar. There are also the wise TzHaar-Mej who guide us, the mighty TzHaar-Ket who guard us, and the skilled TzHaar-Hur who craft our homes and tools."))
    }
}

/** TzHaar-Ket-Grol at the crack in the wall: the list, the test of what it says, and leave to enter the tunnels. */
class GrolDialogue : TzDialogue() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = stage(player)
            loadLabel(player, when {
                stage < STARTED || stage >= COMPLETE -> "idle"
                stage == STARTED -> "first"
                stage < GUIDE -> "again"
                stage == GUIDE -> "test"
                stage < TAUGHT -> "whatnow"
                stage == TAUGHT -> "magma"
                else -> "tunnels"
            })
        }

        label("idle")
            npc("What you want, JalYt?")
            player("Nothing.")

        label("first")
            npc("What you want, JalYt?")
            options(
                DialogueOption("told", "I was told to talk to you.", "I'm here to help stabilise the tunnels under the city and kill the beast that dug them. The TzHaar over there told me to talk to you as you're the guard of the tunnel entrance."),
                DialogueOption("nothing", "Nothing.")
            )
        label("told")
            npc("They asked JalYt to help? We cannot leave safety of TzHaar city in hands of JalYt!")
            player("But I'm the only one small enough to get through the crack.")
            npc("Yes. JalYt is tiny and soft. Can probably squeeze through crack easily. But what do you know about things like these?")
            player("I'm very good at Construction and could easily repair a few tunnels.")
            npc("Bah. Hur is nothing without its tools. Ket-Grol cannot possibly let JalYt enter unless JalYt is prepared.")
            player("Hmm. Alright, what do I need?")
            npc("First of all, you need strong Tok-Xil-Im, Tok-Ket-Hurt, and TokJal-Hurt.")
            player("What? Could you say that in...you know, non-TzHaar?")
            npc("If JalYt will work with TzHaar, JalYt will use TzHaar tools!")
            player("I'm sure I could get what I need, but I don't understand what the words mean.")
            npc("We already speak JalYt language to keep you tourists happy, we will not change names for you, too!")
            player("But then how will I be able to help you?")
            npc("Ket-Grol knew JalYt would be no help! I will write you list of items and how many you could need. I have not been into tunnels so I, of course, do not know exact numbers. You might need less.")
            exec { player, _ -> addItemOrDrop(player, STONE_TABLET); TokTzKetDill.setStage(player, TABLET) }
            item(Item(STONE_TABLET), "TzHaar-Ket-Grol carves something into a flat rock and hands it to you.")
            npc("There you go. Before JalYt works with TzHaar, I suggest you go north-west through city, past Plaza, to TzHaar library and learn how to read TzHaar.")
        label("nothing")
            player("Nothing.")

        label("again")
            npc("What you want, JalYt?")
            exec { player, _ ->
                // a lost list is carved again
                if (!inInventory(player, STONE_TABLET) && !inBank(player, STONE_TABLET)) { addItemOrDrop(player, STONE_TABLET); sendMessage(player, "TzHaar-Ket-Grol carves you another list.") }
            }
            options(
                DialogueOption("cant", "I can't understand the list.", "I don't understand this list. It has some weird symbols on it and words in TzHaar."),
                DialogueOption("nothing", "Nothing.")
            )
        label("cant")
            npc("Weird symbols are TzHaar! JalYt should stop insults and go to library to learn how to read.")

        label("test")
            npc("What you want, JalYt?")
            options(
                DialogueOption("know", "I know what to bring now.", "I read this book that told me a bit about the TzHaar language, so I know what to bring now."),
                DialogueOption("nothing_all", "Nothing at all.")
            )
        label("nothing_all")
            player("Nothing at all.")
        label("know")
            npc("Good, tell me.")
            options(
                DialogueOption("wrong", "A saw."),
                DialogueOption("wrong", "A chisel."),
                DialogueOption("wrong", "A hatchet"),
                DialogueOption("wrong", "A hammer."),
                DialogueOption("pickaxe", "A pickaxe.", "First, I need a pickaxe.")
            )
        label("wrong")
            npc("No, that is not right! Come back when you have studied.")
        label("pickaxe")
            npc("Yes, go on.")
            options(
                DialogueOption("wrong", "Some maple logs."),
                DialogueOption("wrong", "Teak planks."),
                DialogueOption("wrong", "Some pieces of leather."),
                DialogueOption("wrong", "A few bundles of rope."),
                DialogueOption("planks", "Oak planks.", "Some oak planks. I need to have a TzHaar treat them to make them resistant to fire.")
            )
        label("planks")
            npc("Yes, very good. Hur-Frok can treat planks. And last items JalYt need?")
            options(
                DialogueOption("wrong", "Medium-sized blocks of granite."),
                DialogueOption("wrong", "Mithril bars."),
                DialogueOption("wrong", "Iron nails."),
                DialogueOption("stone", "Blocks of stone.", "Finally, I need some blocks of stone. The kind you use come from your own mines, so that's where I should get them as well."),
                DialogueOption("wrong", "Steel bars.")
            )
        label("stone")
            exec { player, _ -> TokTzKetDill.setStage(player, PERMITTED) }
            npc("Correct. $me surprises Ket-Grol. I did not think you would learn TzHaar. And yes, now you need to go to TzHaar mines to east. There you must have a TzHaar teach you how to safely mine magma. Tunnels will be very unstable and we cannot let you in if you do not have experience. When you know this, you can get the rocks. I will tell Ket-Rok that you are allowed to enter TzHaar mine.")
            player("Alright, thank you.")

        label("whatnow")
            npc("What you want, JalYt?")
            options(
                DialogueOption("forgot", "What should I do now?", "I've forgot what I was supposed to do now."),
                DialogueOption("nothing", "Nothing.")
            )
        label("forgot")
            npc("Go to TzHaar mine and learn to mine magma. Then get Tok-Ket-Hurt and come back here.")

        label("magma")
            npc("What you want, JalYt?")
            options(
                DialogueOption("learned", "I know how to mine through magma now.", "Hur-Brekt has taught me how to safely mine through magma now, so I should be able to enter the tunnels."),
                DialogueOption("how", "How do I repair the tunnels?", "You wouldn't happen to have some tips on how to repair the tunnels? I want to be sure I don't make it any worse."),
                DialogueOption("nevermind", "Nothing.", "Nevermind, it was nothing.")
            )
        label("learned")
            npc("Yes, Ket-Grol has heard. And Hur-Brekt will put up play? That is strange.")
            player("Yeah, I found it kind of odd, as well. Anyway, can I enter the tunnels now?")
            exec { player, _ -> TokTzKetDill.setStage(player, TUNNEL_1) }
            npc("Yes, you may.")
        label("nevermind")

        label("tunnels")
            npc("What you want, JalYt?")
            options(
                DialogueOption("how", "How do I repair the tunnels?", "You wouldn't happen to have some tips on how to repair the tunnels? I want to be sure I don't make it any worse."),
                DialogueOption("nevermind", "Nothing.", "Nevermind, it was nothing.")
            )
        label("how")
            npc("Useless JalYt. Fine, Ket-Grol can give you hints. Different damages require different materials to repair. In cramped spaces, JalYt should only ever repair with pillars if damage is very bad. Otherwise use planks. In open spaces, JalYt should only ever repair with planks if the damage is very light. Otherwise use pillars.")
            player("Alright, that's good to know.")
    }
}

/** TzHaar-Mej-Lor, Lord of the TzHaar Library. */
class MejLorDialogue : TzDialogue() {
    override fun addConversation() {
        npc("Welcome to TzHaar library, $me. Can Mej-Lor, Lord of TzHaar Library, help you?")
        options(
            DialogueOption("again", "Where did you get the \"books\"?", "Sorry, but could you tell me again where you got these...uh...\"books\" from?",
                optionIf = { p, _ -> getAttribute(p, ATTR_MEJLOR, false) }),
            DialogueOption("help", "I need help with the TzHaar language.", "I've got this list of various items I need to gather, but there are a bunch of weird characters and words I can't understand. Ket-Grol wasn't very helpful in translating, so he sent me here to study.",
                optionIf = { p, _ -> !getAttribute(p, ATTR_MEJLOR, false) && stage(p) in TABLET until COMPLETE }),
            DialogueOption("library", "A TzHaar library, eh?", "A TzHaar library, eh? I didn't know the TzHaar had libraries. Or knew how to read, for that matter."),
            DialogueOption("ashes", "What's with the ashes?", "How come the bookcases in the back are full of ashes?"),
            DialogueOption("callme", "What did you call me?"),
            DialogueOption("no", "No, thanks.")
        )
        label("again")
            npc("Yes, we got them from Lord of Library in JalYt town to north-east. I think you call it Varrock.")
        label("help")
            npc("JalYt has come to right place. I am Library Lord, so I am here to help. Is the language TzHaar?")
            player("Yes, it is. So, would you help me?")
            npc("I told you, I am Lord of Library, of course I can help. The book you look for is in JalYt section.")
            player("Alright, and where is the JalYt section?")
            npc("At the far back, of course. You can see shelves right down this corridor.")
            line("You look down the corridor and spot a bookcase full of ashes.")
            player("Er...it looks to me like that bookcase is filled with ashes.")
            npc("Yes, ashes is what TzHaar call them, but this library is for tourists who visit TzHaar city, so we call them books.")
            player("But...they are actual ashes, not books.")
            npc("JalYt can stop politeness, we can call them books.")
            player("Okay, let's call them books. So...how do you read them? I mean, they're ash- er, books.")
            npc("JalYt is weird. We do not yet know how to read your type of books. TzHaar use hard rock to carve text on, we are not used to your type of text.")
            player("But that's not what we use. We use books. Paper. And we write on it.")
            npc("JalYt must be confused. We asked for books, and this is what we got.")
            player("Ah, I think I understand now. The books must've been burnt when they were brought into the volcano.")
            npc("Ashes do not burn. Crazy JalYt.")
            player("No, I mean...er...nevermind. Anyway, maybe you know what these words mean?")
            npc("Mej-Lor is Lord of Library, not teacher! Read your JalYt book and you will find out!")
            player("Fine. Well, can you at least tell me where you got the book from? Whoever wrote them must know.")
            exec { player, _ -> setAttribute(player, ATTR_MEJLOR, true); TokTzKetDill.setStage(player, LIBRARY) }
            npc("Yes, we got them from the Lord of the Library in your city to the north-east. Varrock, I think you call it.")
            player("Alright, thank you.")
        label("library")
            npc("TzHaar have a very good language, $me. We always have known how to carve and read but we have not always had library. It was idea we got when JalYt started to visit TzHaar city. You seem very lost and very misplaced in our culture. Yes, you crowd the Fight Pit which is good entertainment to watch, but you know nothing. So to make city easier for JalYt to understand, we set up library and got books for you. But you do not seem to want to learn. Almost only TzHaar visit library now. The few JalYt who do come here always ask about ashes and never about books. You seem to be obsessed with ashes.")
        label("ashes")
            npc("Yes, TzHaar call them ashes. We did not bring them here for TzHaar. They are for JalYt who visit the city, so you can read and learn about TzHaar.")
            player("How are you supposed to read ashes?")
            npc("They are JalYt books, you should know. I am TzHaar, we read on stone.")
            player("Alright...well, I'm off now. Bye.")
        label("no")
        callMe(arrayOf("Foolish JalYt.", "I am TzHaar-Mej, one of the mystics of this city. The TzHaar-Mej guide the TzHaar when change is necessary, and tend to TzHaar eggs to ensure they are hot and healthy. TzHaar-Mej are keepers of knowledge and magic. There are also the mighty TzHaar-Ket who guard us, the swift TzHaar-Xil who hunt for our food, and the skilled TzHaar-Hur who craft our homes and tools."))
    }
}

/** Reldo on the TzHaar language, opened from Reldo's own dialogue while the quest needs it ([TokTzKetDillDialogues.reldo]). */
class ReldoTzHaarDialogue : TzDialogue() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (stage(player) == LIBRARY) "first" else "again") }
        label("first")
            player("Hello, Reldo. I've just been in the library down in the TzHaar city where I found the ashes of a book-")
            npc("They burned the books I sent them?")
            player("Oh no, not at all. The heat from the volcano caused them to burn and the TzHaar simply think that the ashes are what we humans read.")
            npc("Oh. Haha! That's quite comical.")
            player("Anyway, one of the books apparently contained a dictionary of some sort. I have a couple of words and characters in TzHaar that I need translating. The TzHaar librarian couldn't help me, so I figured I'd go to the person who sent them the books - namely you.")
            exec { player, _ -> TokTzKetDill.setStage(player, RELDO) }
            npc("Ah, that must be the TzHaar Tourist Guide. I didn't write it myself, but I do indeed have a copy of it. It should be in one of the bookcases here in the library. I'm afraid I don't know exactly which one it's in though, but I'm sure it won't be too hard to find.")
            player("Alright, I'll get looking then. Thank you.")
        label("again")
            player("Hello, Reldo. Could you remind me where I could find that book on the TzHaar language?")
            npc("Of course. It's the TzHaar Tourist Guide. It should be somewhere in the library. I'm not sure exactly where, but if you have a look around, I'm sure you will find it.")
            player("Alright, thank you.")
    }
}

object TokTzKetDillDialogues {
    /** Hooked from Reldo's dialogue: true when Reldo had TzHaar business with the player instead. */
    @JvmStatic
    fun reldo(player: Player, npc: NPC): Boolean {
        val stage = stage(player)
        if (stage != LIBRARY && !(stage in RELDO until PERMITTED && !inInventory(player, TOURIST_GUIDE))) return false
        // Reldo's own dialogue closes first; this one opens on the next tick
        runTask(player, 1) { DialogueLabeller.open(player, ReldoTzHaarDialogue(), npc) }
        return true
    }
}

/** TzHaar-Ket-Rok at the mine's entrance. */
class RokDialogue : TzDialogue() {
    override fun addConversation() {
        npc("What you want, JalYt?")
        options(
            DialogueOption("in", "Can I go in here?"),
            DialogueOption("guard", "What are you guarding?", "What are you guarding here?"),
            DialogueOption("none", "Nothing at all.")
        )
        label("in")
            exec { player, _ -> if (stage(player) < PERMITTED) loadLabel(player, "no") }
            npc("Yes, go ahead. Ket-Grol told me you have permission.")
        label("no")
            npc("No. Ket-Grol has not said JalYt may enter.") // not in the transcript
        label("guard")
            npc("None of JalYt's business.")
            player("How come? Is there some sort of top secret project going on beyond this tunnel?")
            npc("No, it is an area to mine.")
            player("Ah, I see.")
        label("none")
    }
}

/** TzHaar-Ket-Lurk, guard of the mines, who knows the miners inside out. */
class LurkDialogue : TzDialogue() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (stage(player)) { PLAY -> "play"; PLOT_AGREED -> "cast"; else -> "plain" })
        }
        label("plain")
            npc("You need help, $me?")
            options(
                DialogueOption("who", "Who are you?"),
                DialogueOption("callme", "What did you call me?"),
                DialogueOption("no", "No, thanks.")
            )
        label("who")
            npc("I am Ket-Lurk. I am guard of the mines.")
            player("It doesn't seem to be the most active place to guard.")
            npc("JalYt is right, it is not. All they ever do is mine and they say they do not need any help, that they can handle themselves. But those TzHaar are as old as the crater and may fall apart if they had to fight.")
            player("Haha. Boring job and ungrateful clients. That's just wonderful.")
            npc("It is not too bad. They always squabble so I have entertainment. They claim to be most unique TzHaar ever to walk the magma, but I know them inside out by now.")
            player("I see. So if I ever want the gossip, I should come to you then?")
            npc("Yes, JalYt, if you have any questions, just ask.")
            player("I'll keep that in mind, thank you.")

        label("play")
            npc("Hur-Brekt want you to set up story? Need any information?")
            goto("menu")
        label("cast")
            npc("You need to give roles to the miners? Maybe I can help.")
            goto("menu")
        label("menu")
            options(
                DialogueOption("hints", "Could you give me some hints?", "Could you give me some hints on how to make them all happy with the play?"),
                DialogueOption("relations", "Could you tell me about the miners' relations?", "Could you tell me about the miners' relations? Who likes who, and so on."),
                DialogueOption("moods", "What are their current moods?", "Could you tell me what the miners' current moods are?"),
                DialogueOption("no", "No, thanks.")
            )
        label("hints")
            npc("Of course. First thing to think about is that you do not give any of them too good changes. If you make Ket-Jok too happy, Xil-Mor and Mej-Kol will probably be mad. If you make Xil-Mor too happy, Ket-Jok will be mad. If you make Mej-Kol too happy, Xil-Mor and Hur-Klag will be mad. If you make Hur-Klag too happy, Mej-Kol will be mad. So only give them just enough. If something goes wrong, try to talk to Hur-Brekt.")
            player("Alright, I'll keep that in mind. Thank you.")
            npc("You are welcome, JalYt. Need more information?")
            goto("menu")
        label("relations")
            npc("Of course, JalYt. It is a bit confusing but I will do my best. Who you want to know about?")
            options(
                DialogueOption("r_klag", "Hur-Klag.", skipPlayer = true),
                DialogueOption("r_jok", "Ket-Jok.", skipPlayer = true),
                DialogueOption("r_kol", "Mej-Kol.", skipPlayer = true),
                DialogueOption("r_mor", "Xil-Mor.", skipPlayer = true),
                DialogueOption("r_none", "I've changed my mind.", "I've changed my mind. I don't want to know about any of them.")
            )
        label("r_klag")
            npc("Hur-Klag thinks both Ket-Jok and Xil-Mor are okay. It thinks TzHaar-Ket are important to city, which we are, and it thinks TzHaar-Xil are a bit too bloodthirsty but perform their duties well, which is also true. It is not very fond of Mej-Kol. It thinks the TzHaar-Mej act like they better than other TzHaar. Hur-Klag tries to be the leader of the mines but Mej-Kol does not like that and tries to take role from it. Need more information?")
            goto("menu")
        label("r_jok")
            npc("Ket-Jok thinks highly of all TzHaar-Hur and has great respect for them. It does not think Hur-Klag is exception to that. It does not feel same about TzHaar-Xil. It thinks they are too aggressive and trouble makers and always need to be watched over or they will break peace. It seems to have mixed opinions about TzHaar-Mej. It thinks they are good organisers, but that they think too much of themselves and would never make it alone. Need more information?")
            goto("menu")
        label("r_kol")
            npc("Mej-Kol thinks poorly of everyone. It thinks TzHaar-Ket are good for guards, but that they are stupid. Which we are not! It also thinks TzHaar-Xil are valuable, but dangerous if not kept in check. It tries to manipulate them into behave. It really does not like Hur-Klag. Hur-Klag is TzHaar-Hur so it wants to be leader of mines, which Mej-Kol does not like. Mej-Kol wants to be in charge and hates Hur-Klag for dare to challenge it. Need more information?")
            goto("menu")
        label("r_mor")
            npc("Xil-Mor is very selfish. It does not like Ket-Jok because it gets all credit because it is strong. Xil-Mor thinks TzHaar-Xil are just as good at combat. It also thinks Mej-Kol is too full of itself, but otherwise likes TzHaar-Mej. Like Ket-Jok, it also has lots of respect for the TzHaar-Hur. Need more information?")
            goto("menu")
        label("r_none")
        label("moods")
            exec { player, _ ->
                loadLabel(player, when {
                    stage(player) == PLAY && Play.hur(player) == 1 -> "m_hur"
                    stage(player) == PLAY && Play.mej(player) == 1 -> "m_mej"
                    stage(player) == PLAY && Play.xil(player) == 2 -> "m_xil"
                    stage(player) == PLAY && Play.ket(player) == 1 -> "m_ket"
                    else -> "m_happy"
                })
            }
        label("m_happy")
            npc("As far as Ket-Lurk can tell, they seem to be happy. You need any more information, JalYt?")
            goto("menu")
        label("m_hur")
            npc("Mej-Kol got very mad when you made good deal with Hur-Klag. They do not like each other very much. You need any more information, JalYt?")
            goto("menu")
        label("m_mej")
            npc("Xil-Mor did not look too happy when you made good deal with Mej-Kol. Hur-Klag got mad when you did what Mej-Kol wanted. You need any more information, JalYt?")
            goto("menu")
        label("m_xil")
            npc("Ket-Jok does not seem to be happy. You were probably too nice to Xil-Mor. Making good change for Xil-Mor made Mej-Kol mad. You need any more information, JalYt?")
            goto("menu")
        label("m_ket")
            npc("Xil-Mor seemed to get mad when you made good deal with Ket-Jok. Mej-Kol did not like that you made Ket-Jok seem to be smartest. You need any more information, JalYt?")
            goto("menu")
        label("no")
            player("No, thanks.")
        callMe(arrayOf("No, JalYt. I am TzHaar-Ket, one of the guardians of our city. There are also the wise TzHaar-Mej who guide us, the swift TzHaar-Xil who hunt for our food, and the skilled TzHaar-Hur who craft our homes and tools."))
    }
}

/** TzHaar-Hur-Brekt, miner trainer and play writer. */
class BrektDialogue : TzDialogue() {
    private val plots = arrayOf(
        "It is a dramatic tale of a TzHaar called TokTz-Ket-Ek-Mack who has turned against TzHaar society. TokTz-Ket-Ek-Mack starts a wave of crime with murder of a JalYt. Then TokTz-Ket-Ek-Mack starts do more crime. Steals from other TzHaar, kills more JalYt, and attacks TzHaar in its own home. And it is never caught! It tells how life without TzHaar rules becomes chaotic and full of misery.",
        "It is a dramatic tale of a TzHaar called TokTz-Ket-Ek-Mack who has turned against TzHaar society. It starts with TokTz-Ket-Ek-Mack starts a wave of crime by robbing a JalYt. Then TokTz-Ket-Ek-Mack starts do more crime. It steals from more JalYt and even TzHaar, and then breaks into home of another TzHaar. And it is never caught! No one dies but it shows how chaotic life in TzHaar city can be without rules.",
        "It is a dramatic tale of a TzHaar called TokTz-Ket-Ek-Mack who has turned against TzHaar society. It starts with TokTz-Ket-Ek-Mack attacked by JalYt and kills JalYt in self defence. TokTz-Ket-Ek-Mack likes the feeling and starts do more crime. Steals from other TzHaar, kills another JalYt attacker, and then breaks into home and assaults another TzHaar. And it is never caught! It shows how a TzHaar can spiral downwards if it lacks rules and discipline.",
        "It is a dramatic tale of a TzHaar called TokTz-Ket-Ek-Mack who has turned against society. TokTz-Ket-Ek-Mack starts a wave of crime with murder of a JalYt. Then TokTz-Ket-Ek-Mack starts do more crime. Steals from and kills more JalYt, and leaves TzHaar city to break into homes of other JalYt. And it is never caught! It shows how TzHaar must have rules and live peacefully so that other races don't get harmed.",
        "It is a dramatic tale of a TzHaar called TokTz-Ket-Ek-Mack who has turned against TzHaar society. TokTz-Ket-Ek-Mack starts a wave of crime with murder of one of its own kind. Then TokTz-Ket-Ek-Mack starts do more crime. It steals from and kills more TzHaar, and attacks TzHaar in its own home. And it is never caught! It tells how life without TzHaar rules becomes chaotic and full of misery."
    )
    private val finalStart = "It is a dramatic tale of a TzHaar-Xil casually called TokTz-Ket-Ek-Mack who has turned against TzHaar society. It starts with TokTz-Ket-Ek-Mack attacked by JalYt and kills JalYt in self defence. TokTz-Ket-Ek-Mack likes the feeling and starts do more crime. Steals from a TzHaar-Mej, kills another JalYt attacker, and then breaks into home and assaults a TzHaar-Hur."

    override fun addConversation() {
        exec { player, _ ->
            val stage = stage(player)
            loadLabel(player, when {
                stage >= COMPLETE -> "after"
                stage == PLAY && Play.upset(player) -> "upset"
                stage == PLAY && Play.readyForEnding(player) && Play.ending(player) == 0 -> "nearly"
                stage == PLAY -> "work"
                stage == PLOT_AGREED -> "roles"
                else -> "plain"
            })
        }

        label("plain")
            npc("You need help, $me?")
            options(
                DialogueOption("who", "Who are you?"),
                DialogueOption("teach", "Can you teach me magma mining?", "I've been told I have to learn how to safely mine through magma, and I also need access to your mines here to get some rocks for a repair. Maybe you could teach me?",
                    optionIf = { p, _ -> stage(p) == PERMITTED }),
                DialogueOption("callme", "What did you call me?"),
                DialogueOption("fine", "No, I'm fine, thanks.")
            )
        label("fine")
            player("No, I'm fine, thanks.")
        label("who")
            npc("I am Hur-Brekt, one of finest TzHaar-Hur and also great play writer!")
            options(
                DialogueOption("writer", "Did you say...play writer?"),
                DialogueOption("standing", "How come you're just standing around here when everyone else is busy mining?"),
                DialogueOption("oh", "Oh, alright.")
            )
        label("writer")
            npc("Yes, $me. When I not work I write amazing plays for TzHaar. The best plays ever!")
            player("I didn't know the TzHaar did theatre...")
            npc("We do not. All the other TzHaar think Hur-Brekt is crazy because I write theatre and poetry. Not good entertainment, they say. They want real violence like Fight Pit. But I think theatre can be good for TzHaar. You learn something and it is fun to watch.")
            player("I see. Well, good luck with that.")
            npc("Thank you. Can Hur-Brekt be of further assistance?")
            goto("plain_menu")
        label("standing")
            npc("I am the miner trainer of the old TzHaar who come here. I just do not have much to do because TzHaar already know how to mine.")
            options(
                DialogueOption("teach", "Then maybe you could teach me magma mining?", optionIf = { p, _ -> stage(p) == PERMITTED }),
                DialogueOption("pointless", "That sounds rather pointless."),
                DialogueOption("oh", "You have fun, then.")
            )
        label("pointless")
            npc("No! It is a great honour. It gives me time to work on my fantastic plays.")
            player("You are the only TzHaar I've ever met who has even mentioned TzHaar plays.")
            npc("They are still fantastic and some day TzHaar will appreciate Hur-Brekt's work!")
            options(
                DialogueOption("teach", "Can you teach me magma mining?", optionIf = { p, _ -> stage(p) == PERMITTED }),
                DialogueOption("oh", "I'm sure they will.")
            )
        label("plain_menu")
            options(
                DialogueOption("teach", "Can you teach me magma mining?", "I've been told I have to learn how to safely mine through magma, and I also need access to your mines here to get some rocks for a repair. Maybe you could teach me?",
                    optionIf = { p, _ -> stage(p) == PERMITTED }),
                DialogueOption("callme", "What did you call me?"),
                DialogueOption("fine", "No, I'm fine, thanks.")
            )
        label("oh")

        label("teach")
            npc("Hur-Brekt is not teacher for JalYt. Hur-Brekt is teacher for TzHaar.")
            player("But you don't look very busy and one of the TzHaar guards told me I should come here to learn.")
            npc("TzHaar-Ket are not in charge of who to train to mine, Hur-Brekt is, so Hur-Brekt decides who gets to learn.")
            options(
                DialogueOption("important", "But it's very important!", "But it's very important! I need to learn so that I can enter the tunnels below the city and repair the damage caused by some big rodent. If I don't, the tunnels risk collapsing, destroying the TzHaar city!"),
                DialogueOption("pay", "What if I pay you?", "What if I pay you? I could probably scrape together some TokKul to make it worth your trouble."),
                DialogueOption("elsewhere", "Fine, I'll go somewhere else.")
            )
        label("pay")
            npc("By scrape, JalYt means to kill TzHaar for it?")
            player("Oh no! Not like that at all. But alright, if you don't want TokKul, maybe I can help you out with something?")
            goto("help")
        label("important")
            npc("That does sound important. Too important for a JalYt to do.")
            player("The entrance into the tunnels is too narrow for a TzHaar to get through, that's why they asked me to do it.")
            npc("JalYt makes a good point. Hur-Brekt may be able to help you.")
            player("But of course you want something for your trouble...")
            goto("help")
        label("help")
            npc("Now that you mention it, Hur-Brekt could use JalYt's help.")
            player("Alright, what do you need? Four buckets and a piece of clay? Five iron ore and a rare feather from a long lost species of birds? Any dangerous beasts in trap-filled dungeons you need slaying?")
            npc("$me is weird. No, Hur-Brekt needs JalYt to help convince other four TzHaar miners in here that theatre is good, and I need them to star in my play.")
            player("Hmm. And how do you suggest we go about doing that? Convincing ANYONE that theatre can be good is a challenge. I don't think convincing a TzHaar will be any easier.")
            npc("JalYt thinks Hur-Brekt's play is stupid?")
            player("No! No! Not like that.")
            npc("Good. First, JalYt and Hur-Brekt need to come up with good plot that suits other TzHaar miners. When they happy with plot, we give them roles.")
            player("Okay, so what is the plot of the story?")
            exec { player, _ -> Play.set(player, ATTR_PLOT, 0); TokTzKetDill.setStage(player, PLAY) }
            npc(plots[0])
            player("Doesn't sound too bad, I suppose. I'll see what I can do.")
        label("elsewhere")
            player("Fine, I'll go somewhere else.")

        // the play
        label("upset")
            npc("How is work going, $me?")
            exec { player, _ -> if (Play.ending(player) != 0 && Play.readyForEnding(player)) loadLabel(player, "upset_ending") }
            player("It was going well for a while, but I seem to have made some changes to the plot that were highly unpopular.")
            exec { player, _ -> Play.revert(player) }
            npc("Okay, we will go back to last story that seemed accepted. TokTz-Ket-Ek-Mack only kills the JalYt in self defence, and it steals from and assaults TzHaar.")
            player("Alright, I will start working from there again.")
        label("upset_ending")
            player("It was going well for a while, but I seem to have made some changes to the plot that were highly unpopular.")
            npc("Okay, what do you think we should do?")
            options(
                DialogueOption("change_ending", "We should change the plot.", "I think the ending could do with some changes."),
                DialogueOption("dunno", "I don't know.", "I don't know, sorry. I will have to give it some thought.")
            )
        label("dunno")

        label("nearly")
            npc("How is work going, $me?")
            player("We're really getting somewhere now. The TzHaar who gets assaulted in its home should be a TzHaar-Hur. The rich TzHaar should be a TzHaar-Mej who is at least somewhat aware of what is going on but decides not to do anything about it for some reason. And the criminal is a TzHaar-Xil. I think we need to make just a few more changes before everyone is pleased now.")
            npc("That is great news, $me. What do you think we should do now?")
            options(
                DialogueOption("ending", "We should decide an ending."),
                DialogueOption("notyet", "Nothing yet.", "Nothing quite yet. I need to take care of some more things first.")
            )
        label("notyet")
        label("change_ending")
            npc("Hmm. What do you suggest, $me?")
            goto("ending_menu")
        label("ending")
            npc("Hmm. What do you suggest, $me?")
            goto("ending_menu")
        label("ending_menu")
            options(
                DialogueOption("foiled", "The criminal's plans are foiled.", "I think it would be a bad idea to let one TzHaar complmetely outsmart all others. It doesn't have to get caught, but what if its plans are at least foiled?"),
                DialogueOption("joint", "The criminal gets caught through joint efforts.", "I don't think it would be too good to have one TzHaar outsmart all the rest. What if the others work together and eventually capture the criminal through joint efforts?"),
                DialogueOption("killed", "The criminal is killed.", "I don't think it's good that one TzHaar outsmarts all the others and gets away with it flawlessly. I think such severe actions deserve a severe punishment, so it should get caught and killed."),
                DialogueOption("nothing_got", "Nevermind.", "Nevermind, I've got nothing.")
            )
        label("foiled")
            exec { player, _ -> Play.set(player, ATTR_ENDING, 1) }
            npc("Good idea, $me. That is better than first idea.")
        label("joint")
            exec { player, _ -> Play.set(player, ATTR_ENDING, 2) }
            npc("Yes, very good idea. It shows how TzHaar are strong when we work together.")
        label("killed")
            exec { player, _ -> Play.set(player, ATTR_ENDING, 3) }
            npc("Hmm. I am not sure, but I can give it a try.")
        label("nothing_got")

        label("work")
            npc("How is work going, $me?")
            options(
                DialogueOption("what", "What is the plot?", "What is the current plot of the story?"),
                DialogueOption("change", "We should change the plot.", "I think the plot could do with some changes.",
                    optionIf = { p, _ -> Play.ending(p) == 0 && Play.hur(p) == 0 && Play.mej(p) == 0 && Play.xil(p) == 0 && Play.ket(p) == 0 }),
                DialogueOption("change_ending", "We should change the ending.", "I think the ending could do with some changes.", optionIf = { p, _ -> Play.ending(p) != 0 }),
                DialogueOption("happy", "They are all happy with the plot.", "I've got good news, Hur-Brekt. All the miners are happy with the plot now, so we can move on and start handing out the roles."),
                DialogueOption("stuff", "I've still got some stuff to do.")
            )
        label("stuff")
        label("what")
            exec { player, _ ->
                loadLabel(player, when (Play.ending(player)) {
                    1, 4 -> "what_foiled"; 2 -> "what_joint"; 3 -> "what_killed"
                    else -> "what_" + Play.plot(player)
                })
            }
        for (i in plots.indices) {
            label("what_$i")
                npc(plots[i])
        }
        label("what_foiled")
            npc("$finalStart However, TokTz-Ket-Ek-Mack's plans always end up foiled by various TzHaar.")
        label("what_killed")
            npc("$finalStart But, eventually, TokTz-Ket-Ek-Mack is killed for its crimes.")
        label("what_joint")
            npc("$finalStart But, eventually, TokTz-Ket-Ek-Mack is caught through joint efforts of the city's TzHaar.")

        label("change")
            npc("Hmm. What do you suggest, $me?")
            options(
                DialogueOption("robs", "No one gets killed, he merely robs.", "I don't think anyone should get killed. All the villain should do is rob or the play might send across the wrong signals."),
                DialogueOption("strong", "A strong human defeats him.", "How about this? The second human this evil TzHaar attacks is a strong warrior. It could be someone who's been training with the Void Knights for months! Anyway, so the TzHaar attacks another human and the human pulls out an abyssal whip and defeats the TzHaar."),
                DialogueOption("started", "The humans started it.", "Maybe unprovoked violence from a TzHaar isn't the best way to start the story. What if the humans who get killed were killed in self defence? Then this first kill could spark a hunger in the TzHaar, which drives him to commit more crimes."),
                DialogueOption("onlyhumans", "It only steals from and assaults humans.", "It may not be a good idea to pit the TzHaar directly against each other. What if the crimes are only directed at humans? The play could show how the TzHaar act together to stop the criminal in order to keep the peace with the other races."),
                DialogueOption("nohumans", "No humans are involved.", "I think the TzHaar would find it more interesting if it was only about them and didn't have any humans involved.")
            )
        label("robs")
            exec { player, _ -> Play.set(player, ATTR_PLOT, 1) }
            npc("Hmm. But that would be very little action. I guess JalYt has a point, though. Fine, TokTz-Ket-Ek-Mack only robs. No one gets killed.")
        label("strong")
            npc("That is a horrible idea! TzHaar are much too powerful for JalYt. Especially for Void Knight products!")
            player("What? Have you been outside of the mines recently? Humans are very capable fighters.")
            npc("No! Horrible idea!")
        label("started")
            exec { player, _ -> Play.set(player, ATTR_PLOT, 2) }
            npc("Not bad idea, $me. TzHaar always have been peaceful. We only fight on equal terms or self defence. Yes, Hur-Brekt likes idea.")
        label("onlyhumans")
            exec { player, _ -> Play.set(player, ATTR_PLOT, 3) }
            npc("Hmm. Not really what Hur-Brekt had in mind, but it could work. Yes, that change okay.")
        label("nohumans")
            exec { player, _ -> Play.set(player, ATTR_PLOT, 4) }
            npc("JalYt makes good point. Only TzHaar are involved.")

        label("happy")
            exec { player, _ ->
                loadLabel(player, when {
                    Play.agreed(player) -> "agreed"
                    Play.readyForEnding(player) && Play.ending(player) == 1 -> "only_mor"
                    else -> "unhappy"
                })
            }
        label("unhappy")
            npc(KET_JOK, "I am not happy! Plot is horrible!")
            npc(XIL_MOR, "Xil-Mor does not like it! It is bad entertainment and bad for TzHaar!")
            npc(MEJ_KOL, "That is not truth! JalYt cannot be trusted even with this.")
            npc(HUR_KLAG, "No, it is a bad story. Hur-Klag does not like.")
            npc("Hmph! They are not happy with it at all! Hur-Brekt will not help you unless you convince them.")
        label("only_mor")
            npc(XIL_MOR, "Xil-Mor does not like it! It is bad entertainment and bad for TzHaar!")
            npc("Hmph! They are not happy with it at all! Hur-Brekt will not help you unless you convince them.")
        label("agreed")
            exec { player, _ -> TokTzKetDill.setStage(player, PLOT_AGREED) }
            npc("That is great! Then you can start to give out roles.")
            player("What are the roles?")
            npc("The first character is TokTz-Ket-Ek-Mack, the TzHaar-Xil criminal. The second character is KetKul-Schmul, the rich TzHaar-Mej who gets robbed by TokTz-Ket-Ek-Mack. The third character is JalYt-Jenny, the JalYt who gets killed in self defence. The fourth character is the TzHaar-Hur who gets assaulted in its home.")
            player("Alright, I'll get back to work then.")

        // casting
        label("roles")
            npc("How is work going, $me? Have you given out roles yet?")
            options(
                DialogueOption("whatroles", "What are the roles?"),
                DialogueOption("given", "Yes, all roles have been given out.", "Yeah, all of the roles have been given out now."),
                DialogueOption("notgiven", "Not yet.")
            )
        label("whatroles")
            npc("The first character is TokTz-Ket-Ek-Mack, the TzHaar-Xil criminal. The second character is KetKul-Schmul, the rich TzHaar-Mej who gets robbed by TokTz-Ket-Ek-Mack. The third character is JalYt-Jenny, the JalYt who gets killed in self defence. The fourth character is the TzHaar-Hur who gets assaulted in its home.")
        label("notgiven")
        label("given")
            npc("Good work, JalYt. Are they happy with roles?")
            exec { player, _ -> if (!Play.castRight(player)) loadLabel(player, "badcast") }
            npc(KET_JOK, "Ket-Jok is happy with role.")
            npc(XIL_MOR, "Yes, Xil-Mor is happy with roles.")
            npc(MEJ_KOL, "Roles are fine with Mej-Kol.")
            npc(HUR_KLAG, "Yes, roles are just fine with Hur-Klag.")
            npc("Very good work, JalYt! Now I can start rehearsal.")
            player("I don't have to be involved in that, do I? I have a feeling it...eh...won't run as smoothly as it should.")
            exec { player, _ -> TokTzKetDill.setStage(player, TAUGHT) }
            npc("No, JalYt has done what it promised. Hur-Brekt can train you now.")
            line("TzHaar-Hur-Brekt teaches you the technique to safely mine though magma.")
            player("Thank you very much, now I can finally mine these rocks and then get into the tunnels to start repairing.")
        label("badcast")
            npc("Hmph! They are not happy with it at all! Hur-Brekt will not help you unless you convince them.")

        // after the quest: the play
        label("after")
            npc("You need help, $me.")
            options(
                DialogueOption("coming", "How is the play coming along?", "How is the play coming along, Hur-Brekt?"),
                DialogueOption("callme", "What did you call me?")
            )
        label("coming")
            npc("It is done now! We have not yet shown it to rest of TzHaar, but since you helped with it, maybe you want to see it?")
            options(
                DialogueOption("watch", "Yeah, I'd love to."),
                DialogueOption("later", "Not right now.", "Although it does sound very interesting. I'm not sure if I have time right now.")
            )
        label("watch")
            exec { player, _ -> TzHaarOpera.start(player) }
        label("later")
            npc("That is okay, $me. Just come talk to me again when you have time.")
            player("Alright, I'll do that.")

        callMe(arrayOf("I am TzHaar-Hur, one of the crafters for this city. We craft tools and sculptures, and carve homes for the TzHaar. There are also the wise TzHaar-Mej who guide us, the mighty TzHaar-Ket who guard us, and the swift TzHaar-Xil who hunt for our food."))
    }
}

/**
 * The four old miners: Ket-Jok, Xil-Mor, Mej-Kol and Hur-Klag. Each wants its own caste in the play and objects to a
 * rival's being made too much of; then each takes a role and wants it changed to suit it.
 */
class MinerDialogue(private val miner: String) : TzDialogue() {
    private val roles = arrayOf("", "TokTz-Ket-Ek-Mack", "KetKul-Schmul", "JalYt-Jenny", "TzHaar-Hur")

    private fun refuses(p: Player): Boolean = when (miner) {
        MINER_KLAG -> Play.mej(p) == 1
        MINER_KOL -> Play.hur(p) == 1 || Play.xil(p) == 2
        MINER_MOR -> Play.ket(p) == 1
        else -> Play.xil(p) == 2
    }

    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (stage(player)) {
                PLAY -> if (refuses(player)) "refuse_$miner" else "greet_$miner"
                PLOT_AGREED -> "cast_$miner"
                else -> "plain"
            })
        }

        label("plain") // not in the transcript: outside the play the miners only mine
            npc("What you want, $me?")
            player("Nevermind.")

        // refusals while a rival is made too much of
        label("refuse_$MINER_KLAG")
            npc("The TzHaar-Mej already thinks they are better than all other TzHaar. This play is an insult! I will not discuss until it is changed.")
            player("Hmm. I'll talk to Hur-Brekt and see what I can do.")
        label("refuse_$MINER_KOL")
            npc("The play is horrible! Mej-Kol refuse to even discuss it unless JalYt change it right now!")
            player("Hmm. I'll talk to Hur-Brekt and see what I can do.")
        label("refuse_$MINER_MOR")
            npc("This play is disgusting! Xil-Mor did not think it could be worse than Hur-Brekt's first idea, but you have proven me wrong.")
            player("Hmm. I'll talk to Hur-Brekt and see what I can do.")
        label("refuse_$MINER_JOK")
            npc("Leaving TzHaar-Xil in charge is nothing but disaster! Ket-Jok refuses to discuss unless Hur-Brekt changes this.")
            player("Hmm. I'll talk to it and see what I can do.")

        label("greet_$MINER_KLAG")
            exec { player, _ -> if (Play.plot(player) != 0 || Play.hur(player) != 0) loadLabel(player, "greet_plain") }
            npc("What you want, $me? I heard you agreed to help Hur-Brekt set up a play.")
            goto("menu")
        label("greet_$MINER_KOL")
            npc("You need help, $me?")
            goto("menu")
        label("greet_$MINER_MOR")
            npc("What do you want, $me?")
            goto("menu")
        label("greet_$MINER_JOK")
            npc("Can I help you, $me?")
            goto("menu")
        label("greet_plain")
            npc("What you want, $me?")
            goto("menu")
        label("menu")
            options(
                DialogueOption("theatre_$miner", "Why don't you like theatre?"),
                DialogueOption("tell", "Let me tell you all about the plot.", skipPlayer = true),
                DialogueOption("better", "How can I make the story better?", "How can I make the story better for you?"),
                DialogueOption("nevermind", "Nevermind.")
            )
        label("nevermind")

        label("theatre_$MINER_KLAG")
            npc("It is based on fantasy and applied with fantasy. Not real issues or real challenges. It is pointless to TzHaar.")
            player("But something good can always come out of it. A play could very well take up real issues and demonstrate them in a safe and educational way.")
            npc("Hur-Klag does not see how that could happen. No TzHaar caste is made for theatre. Was there anything else?")
            goto("menu")
        label("theatre_$MINER_KOL")
            npc("Because it is a distraction to TzHaar. Each caste has its own duties, theatre is not one of them.")
            player("But as far as I understand, mining isn't part of your caste role, either?")
            npc("No, but TzHaar-Hur mine and other TzHaar are not distracted by it so it does not hurt if old TzHaar do it when they are too old to fulfil their caste duties. Was there anything else you wanted?")
            goto("menu")
        label("theatre_$MINER_MOR")
            npc("Because it is stupid and not good! Fight Pit, that is good.")
            player("What is it that makes the Fight Pit exciting?")
            npc("Because different opponents' different skills to hunt down their prey makes it fun to watch. And it is made for TzHaar-Xil. Theatre is made for no one. Anything else you want to know?")
            goto("menu")
        label("theatre_$MINER_JOK")
            npc("Because I am TzHaar-Ket. My role is to guard TzHaar city, not play or watch theatre.")
            player("But then your role doesn't include mining?")
            npc("When TzHaar get old, TzHaar mine. That is how it has always been!")
            player("But then why can't you play or watch theatre when you get old?")
            npc("Because that is not how it has always been and it is stupid!")
            player("Why is it stupid, then? Surely, it can at least be entertaining.")
            npc("It has nothing to do with TzHaar at all. At least mine is part of TzHaar society. What else do you want to bother Ket-Jok with?")
            goto("menu")

        // the four miners' verdicts on the plot
        label("tell")
            exec { player, _ ->
                loadLabel(player, when (Play.ending(player)) {
                    1 -> "tell_foiled"; 2 -> "tell_joint"; 4 -> "tell_sometimes"
                    else -> "tell_" + Play.plot(player)
                })
            }
        label("tell_0")
            player("The story Hur-Brekt has written is about a TzHaar called TokTz-Ket-Ek-Mack who has gone against TzHaar society and becomes a criminal. Its crime wave starts when a human visits the TzHaar city and ends up killed, and then the events escalate from there. TokTz-Ket-Ek-Mack starts stealing from other TzHaar, kills another human visitor, and even assaults TzHaar in their homes. This smart criminal always manages to evade the arm of the law and never gets caught. The play is meant to show how chaotic life would be if the TzHaar didn't follow their rules. So, what do you think about it?")
            npc(KET_JOK, "Awful! No TzHaar-Ket would ever let any other TzHaar attack other races unprovoked and break our peace.")
            npc(MEJ_KOL, "Horrible! Such an unbalanced society cannot possibly be the result of a TzHaar-Mej's organisation.")
            npc(XIL_MOR, "Pathetic! The TzHaar-Xil would never allow themselves to be pushed around like that!")
            npc(HUR_KLAG, "It disgusts me! That is in no way an accurate depiction of TzHaar society. A TzHaar-Hur would have no place in it at all.")
            player("Hmm. I guess I need to talk to Hur-Brekt about some changes, then.")
        label("tell_1")
            player("Hur-Brekt and I have made some changes, and the story is now about a TzHaar called TokTz-Ket-Ek-Mack who has gone against the TzHaar society and becomes a criminal. Its crime wave starts when a human visits the TzHaar city and TokTz-Ket-Ek-Mack robs him. It continues to rob humans but also other TzHaar, and even assaults TzHaar in their homes, but it never gets caught. Nobody is killed in the story, but it still shows how bad life would be if there weren't for the rules the TzHaar follow. So what do you think about it?")
            npc(KET_JOK, "That's terrible! No TzHaar-Ket would ever let any other TzHaar do such things and risk our peace. Even if it only steals. TzHaar would not be trusted anymore.")
            npc(MEJ_KOL, "Such an unbalanced society cannot possibly be the result of a TzHaar-Mej's organisation, regardless of whether JalYt dies or not.")
            npc(XIL_MOR, "Pathetic! The TzHaar-Xil would never allow themselves to be pushed around like that. Especially not by a coward who cannot even finish the hunt.")
            npc(HUR_KLAG, "That is in no way an accurate depiction of TzHaar society. A TzHaar-Hur would have no place in it at all.")
            player("Hmm. I guess I need to talk to Hur-Brekt about some changes, then.")
        label("tell_2")
            player("Hur-Brekt and I have made some changes, and the story is now about a TzHaar called TokTz-Ket-Ek-Mack who has gone against the TzHaar society and becomes a criminal. It all starts when a human visitor attacks it and it kills the human in self-defence. This triggers a spark in TokTz-Ket-Ek-Mack, and it likes the rush. It starts stealing from other TzHaar, kills another human in self-defence, and assaults a TzHaar in its home, yet it never gets caught. The play is meant to show how chaotic life would be if the TzHaar didn't follow their rules. So, what do you think about it?")
            npc(KET_JOK, "Hm. It is far from good, but it is better than before. At least it does not kill JalYt unprovoked.")
            npc(MEJ_KOL, "Mej-Kol agrees with Ket-Jok. It is still horrible because no TzHaar-Mej would be part of such unorganised society, but at least our peace with other races is not broken.")
            npc(XIL_MOR, "I can understand why TokTz-Ket-Ek-Mack would not tolerate JalYt like that. Xil-Mor would do the same! But it is still not really good.")
            npc(HUR_KLAG, "It disgusts me! That is in no way an accurate depiction of TzHaar society. A TzHaar-Hur would have no place in it at all.")
            player("Alright, we're getting somewhere now. Most of you seem to be willing to at least work with this. I can probably make some small adjustments and even Hur-Klag will be satisfied.")
        label("tell_3")
            player("Hur-Brekt and I have made some changes, and the story is now about a TzHaar called TokTz-Ket-Ek-Mack who has gone against the TzHaar society and becomes a criminal. It all starts when TokTz-Ket-Ek-Mack kills a human visitor to the TzHaar city. This gives it a rush and it likes the feeling. It kills, steals from and assaults several other humans throughout the story, but is never caught. It shows how out of control the TzHaar could go if it weren't for the rules. So what do you think about it?")
            npc(KET_JOK, "Awful! No TzHaar-Ket would ever let any other TzHaar attack other races unprovoked and break our peace.")
            npc(MEJ_KOL, "Horrible! Such an unbalanced society cannot possibly be the result of a TzHaar-Mej's organisation.")
            npc(XIL_MOR, "Too little TzHaar involved, but better than first story.")
            npc(HUR_KLAG, "It disgusts me! That is in no way an accurate depiction of TzHaar society. A TzHaar-Hur would have no place in it at all.")
            player("Hmmm. If only Xil-Mor is willing to work with this, I probably need to talk some more to Hur-Brekt about it.")
        label("tell_4")
            player("Hur-Brekt and I have made some changes, and the story is now about a TzHaar called TokTz-Ket-Ek-Mack who has gone against the TzHaar society and becomes a criminal. Its crime wave starts when it kills another TzHaar, and then the events escalate from there. TokTz-Ket-Ek-Mack starts stealing from, killing, and assaulting TzHaar in their homes, but never gets caught. The play is meant to show how chaotic life would be if the TzHaar didn't follow their rules. So, what do you think about it?")
            npc(KET_JOK, "At least peace with other races is not broken, but TzHaar-Ket should still catch criminal.")
            npc(MEJ_KOL, "That is horrible! A TzHaar-Mej would never allow such unbalance to happen in TzHaar society.")
            npc(XIL_MOR, "Good with no JalYt and focus is on TzHaar, but a TzHaar-Xil would never be pushed around like that.")
            npc(HUR_KLAG, "It disgusts me! That is in no way an accurate depiction of TzHaar society. A TzHaar-Hur would have no place in it at all.")
            player("Ket-Jok and Xil-Mor seem to be able to at least work with me on this story, but that's not enough. I need to talk to Hur-Brekt again.")
        label("tell_foiled")
            player("Hur-Brekt and I have made some changes, and the story is now about a TzHaar-Xil called TokTz-Ket-Ek-Mack who has gone against the TzHaar society and becomes a criminal. It all starts when a human visitor attacks it and it kills the human in self-defence. This triggers a spark in TokTz-Ket-Ek-Mack, and it like the rush. It steals from a TzHaar-Mej, kills another human in self-defence, and assaults a TzHaar-Hur in its home. However, the actual goals of the TzHaar-Xil's plans are constantly being foiled. So, what do you think about it?")
            npc(KET_JOK, "Yes, Ket-Jok likes that.")
            npc(MEJ_KOL, "Mej-Kol is also okay with story.")
            npc(XIL_MOR, "Xil-Mor is not entirely pleased with TzHaar-Xil's plans always getting foiled. Makes TzHaar-Xil look stupid.")
            npc(HUR_KLAG, "Hur-Klag likes it.")
            player("Okay, everyone except for Xil-Mor seems entirely pleased with this story. I can work with that.")
        label("tell_sometimes") // the transcript has no telling of the final plot: the four verdicts of the casting
            player("Hur-Brekt and I have made some changes, and the story is now about a TzHaar-Xil called TokTz-Ket-Ek-Mack who has gone against the TzHaar society and becomes a criminal. It all starts when a human visitor attacks it and it kills the human in self-defence. This triggers a spark in TokTz-Ket-Ek-Mack, and it like the rush. It steals from a TzHaar-Mej, kills another human in self-defence, and assaults a TzHaar-Hur in its home. However, the actual goals of the TzHaar-Xil's plans are constantly being foiled. So, what do you think about it?")
            npc(KET_JOK, "Yes, Ket-Jok likes that.")
            npc(MEJ_KOL, "Mej-Kol is also okay with story.")
            npc(XIL_MOR, "Yes, that would be good.")
            npc(HUR_KLAG, "Hur-Klag likes it.")
        label("tell_joint")
            player("Hur-Brekt and I have made some changes, and the story is now about a TzHaar-Xil called TokTz-Ket-Ek-Mack who has gone against the TzHaar society and becomes a criminal. It all starts when a human visitor attacks it and it kills the human in self-defence. This triggers a spark in TokTz-Ket-Ek-Mack, and it likes the rush. It steals from a TzHaar-Mej, kills another human in self-defence, and assaults a TzHaar-Hur in its home. But, eventually it is caught through joint efforts of the other TzHaar in the city. So, what do you think about it?")
            npc(KET_JOK, "Ket-Jok think it is pretty good.")
            npc(MEJ_KOL, "That is horrible! TzHaar should not work together like that, we have specific caste roles that we should follow.")
            npc(XIL_MOR, "That story makes TzHaar-Xil look like it does not know what it is doing! TzHaar-Xil's purpose is stealth and hunt and we are good at it.")
            npc(HUR_KLAG, "Well, Hur-Klag think it is good.")
            player("Hmm. Only Ket-Jok and Hur-Klag seems to like this idea. I should talk to Hur-Brekt again.")

        // "How can I make the story better?"
        label("better")
            exec { player, _ ->
                if (Play.plot(player) != 2) { loadLabel(player, "notyet"); return@exec }
                loadLabel(player, when (miner) {
                    MINER_KLAG -> when (Play.hur(player)) { 1 -> "klag_rich"; 2 -> "klag_done"; else -> "klag_none" }
                    MINER_KOL -> when { Play.mej(player) != 0 -> "kol_done"; Play.hur(player) != 0 -> "kol_hur"; else -> "kol_none" }
                    MINER_MOR -> when { Play.ending(player) == 1 -> "mor_foiled"; Play.xil(player) == 2 -> "mor_leader"; Play.xil(player) == 1 -> "mor_done"
                        Play.hur(player) != 0 && Play.mej(player) != 0 -> "mor_ask"; else -> "mor_none" }
                    else -> if (Play.ket(player) == 1) "jok_done" else "jok_none"
                })
            }
        label("notyet")
            player("I should probably try to find an overall storyline that more of them are at least somewhat comfortable with before I start trying to make small changes.")
            goto("menu")

        label("klag_rich")
            npc("But the story is really good now.")
            options(DialogueOption("klag_menu", "I want to change it anyway.", skipPlayer = true), DialogueOption("klag_keep", "Nevermind, then."))
        label("klag_done")
            npc("But JalYt has already made change.")
            options(DialogueOption("klag_menu", "I want to change it again.", skipPlayer = true), DialogueOption("klag_keep", "Nevermind, then."))
        label("klag_keep")
            npc("Good. That was it?")
            goto("menu")
        label("klag_none")
            npc("There are not even any TzHaar-Hur in play! Make that happen first.")
            goto("klag_menu")
        label("klag_menu")
            options(
                DialogueOption("klag_richset", "Rich TzHaar-Hur uncovers criminal TzHaar.", "What if the rich character in the story is a TzHaar-Hur? When the criminal robs it, it discovers its identity and uncovers its reign of terror."),
                DialogueOption("klag_assault", "TzHaar who gets assaulted in its home is TzHaar-Hur.", "So you want one of the characters to be a TzHaar-Hur? How about the TzHaar who gets assaulted in its home? It could have been because the criminal wanted to get its hands on the TzHaar-Hur's fine creations."),
                DialogueOption("klag_dunno", "I don't know how to.")
            )
        label("klag_richset")
            exec { player, _ -> Play.set(player, ATTR_HUR, 1) }
            npc("That shows TzHaar-Hur is both successful and intelligent. Good idea, $me.")
            npc(MEJ_KOL, "As if Hur-Klag has not been fed enough power as it is!")
            npc("You are just mad because TzHaar-Hur are more intelligent than TzHaar-Mej! Get over it!")
            player("Hmm. Maybe this wasn't too good after all.")
            npc("Do not mind Mej-Kol, it is never pleased unless it gets exactly what it wants. Now, was there anything else?")
            goto("menu")
        label("klag_assault")
            exec { player, _ -> Play.set(player, ATTR_HUR, 2) }
            npc("Not happy about TzHaar-Hur to be portrayed as weak, but it is good that we get recognised for our work. Anything else?")
            goto("menu")
        label("klag_dunno")
            npc("Fine. That is it, then?")
            goto("menu")

        label("kol_hur")
            npc("If one TzHaar in play can be a TzHaar-Hur, then one should also be TzHaar-Mej.")
            options(
                DialogueOption("kol_unaware", "One is a TzHaar-Mej who is unaware of who the criminal is.", "What if one of the characters is a TzHaar-Mej, but, even though it is an organiser and leader, it is not sure of who the criminal is?"),
                DialogueOption("kol_aware", "One is a TzHaar-Mej who is aware of the situation.", "What if one of the characters is a TzHaar-Mej who is aware of the whole situation, even who the criminal is, but for some reason keeps it to himself?"),
                DialogueOption("kol_nothing", "I can't think of anything.")
            )
        label("kol_unaware")
            npc("I have already told you, a TzHaar-Mej would never let TzHaar society go out of control like that.")
            player("Alright, I'll see if I can think of something else.")
            npc("That is good. Did you want anything else?")
            goto("menu")
        label("kol_aware")
            exec { player, _ -> Play.set(player, ATTR_MEJ, 2) }
            npc("Hmm. As a test, maybe? Yes, Mej-Kol is fine with that.")
            player("Thank you. We're geting somewhere now.")
            npc("Yes. Anything else?")
            goto("menu")
        label("kol_nothing")
            npc("I figured. Is JalYt done now or is there anything else?")
            goto("menu")
        label("kol_done")
            npc("Mej-Kol already think story is good, why does JalYt want to change?")
            options(DialogueOption("kol_none", "Sorry, but we must change it.", skipPlayer = true), DialogueOption("kol_keep", "Okay, no more changes."))
        label("kol_keep")
            npc("Good. JalYt wants anything else?")
            goto("menu")
        label("kol_none")
            npc("Mej-Kol is not play writer, you think of something.")
            options(
                DialogueOption("kol_staged", "It was a plot staged by a TzHaar-Mej.", "What if the whole thing was just a plot staged by a mastermind TzHaar-Mej who wanted to test the loyalty of the local TzHaar?"),
                DialogueOption("kol_evilxil", "It was all staged by an evil TzHaar-Xil.", "What if all the crimes are planned by an evil TzHaar-Xil and the TzHaar-Mej are unaware of it because the TzHaar-Xil has been a good TzHaar up until this point?"),
                DialogueOption("kol_nothing", "I can't think of anything.")
            )
        label("kol_staged")
            exec { player, _ -> Play.set(player, ATTR_MEJ, 1) }
            npc("Yes, Mej-Kol is very happy with that idea. Good work, JalYt.")
            npc(HUR_KLAG, "That is NOT good work! TzHaar-Mej cannot control everything!")
            npc("This is not everything! We are very capable of our duties, and we stick to them, unlike you TzHaar-Hur!")
            npc(XIL_MOR, "TzHaar-Hur are very good at craft weapons! TzHaar-Mej need to learn its place.")
            npc("You do not know what you talk about, either of you! Now, was there anything else you wanted, JalYt?")
            goto("menu")
        label("kol_evilxil")
            npc("Not a good idea. TzHaar-Xil are kept very much in check by TzHaar-Mej. We have had years of experience how to keep them under control and they could not do anything like that without the TzHaar-Mej know about it.")
            player("Hmm. Fine, I will see if I can think of something else.")
            npc("That is good. Did you want any more of TzHaar-Mej's valuable advice?")
            goto("menu")

        label("mor_done")
            npc("Stupid JalYt, you already made change! TokTz-Ket-Ek-Mack is TzHaar-Xil now. That is good.")
            player("Oh yeah, I'd already talked to you about that.")
            npc("Yes, you had. Anything else?")
            goto("menu")
        label("mor_ask")
            npc("If there is a TzHaar-Hur and TzHaar-Mej in play, there should also be a TzHaar-Xil!")
            options(
                DialogueOption("mor_criminal", "The criminal could be a TzHaar-Xil.", "What if we make the smart and stealthy criminal a TzHaar-Xil?"),
                DialogueOption("mor_sorry", "No, sorry.", "No, sorry, but I don't think there is room for a TzHaar-Xil among the characters.")
            )
        label("mor_criminal")
            exec { player, _ -> Play.set(player, ATTR_XIL, 1) }
            npc("Yes, that would be good. Shows that TzHaar-Xil are not to be underestimated and taken for granted.")
            player("Alright, that's great. We're really getting somewhere now. I should talk to Hur-Brekt about this.")
        label("mor_sorry")
            npc("That is unfair! If there is no more you want, leave!")
            goto("menu")
        label("mor_leader")
            npc("Stupid JalYt, you already made change!")
            options(DialogueOption("mor_none", "I have to make another one.", skipPlayer = true), DialogueOption("mor_keep", "Fine, I don't have to change more."))
        label("mor_keep")
            npc("Good. Anything else?")
            goto("menu")
        label("mor_none")
            npc("You could show how great TzHaar-Xil are, that we are not just weak version of TzHaar-Ket.")
            options(
                DialogueOption("mor_leaderset", "The criminal is a TzHaar-Xil who becomes military leader.", "What if the criminal is a TzHaar-Xil who does what it does to prove their superiority? As a result, the TzHaar-Xil could be recognised as the military leaders of the TzHaar."),
                DialogueOption("mor_ket", "The criminal is a TzHaar-Ket.", "What if the criminal is a TzHaar-Ket? It would show that they don't have as much self-control as they'd like to think."),
                DialogueOption("mor_nothing", "I can't think of anything good.", "Sorry, but I can't think of anything to fix that.")
            )
        label("mor_leaderset")
            exec { player, _ -> Play.set(player, ATTR_XIL, 2) }
            npc("That is really good idea, $me. Finally a good reason for theatre.")
            npc(KET_JOK, "This play just gets worse and worse.")
            npc(MEJ_KOL, "That is horrible!")
            player("Glad I could be of help, but the others don't seem too happy about this.")
            npc("Do not mind them. Anything else you want?")
            goto("menu")
        label("mor_ket")
            npc("No, that is bad idea. The criminal is smart not to get caught, a TzHaar-Ket is not!")
            player("Oh. Well, I will try to think of something else, then.")
            npc("Good. Anything else you want to bother Xil-Mor with?")
            goto("menu")
        label("mor_nothing")
            npc("Fine. That is it?")
            goto("menu")
        label("mor_foiled")
            npc("Now everything TzHaar-Xil does fails, that is not good!")
            options(
                DialogueOption("mor_leaderset", "The criminal becomes a military leader.", "What if the criminal is a TzHaar-Xil who does what it does to prove their superiority? As a result, the TzHaar-Xil could be recognised as the military leaders of the TzHaar."),
                DialogueOption("mor_sometimes", "The plans aren't always foiled.", "What if the criminal's plans are just occasionally foiled? It would still gain from it."),
                DialogueOption("mor_nothing", "I can't think of anything to fix that.", "Sorry, but I can't think of anything to fix that.")
            )
        label("mor_sometimes")
            exec { player, _ -> Play.set(player, ATTR_ENDING, 4) }
            npc("Yes, that would be good.")
            player("Alright, that's great. Everyone seems to be happy with the story now, so I should talk to Hur-Brekt.")

        label("jok_done")
            npc("JalYt has no memory? You already made great change, you do not have to change more.")
            options(DialogueOption("jok_none", "Yes, I do.", skipPlayer = true), DialogueOption("jok_keep", "Alright."))
        label("jok_keep")
            npc("Anything else?")
            goto("menu")
        label("jok_none")
            npc("It is TzHaar-Ket's job to keep peace and should not be unaware of what happens.")
            options(
                DialogueOption("jok_aware", "A TzHaar-Ket is aware of what's going on.", "What if one of the characters is a TzHaar-ket who is aware of the whole situation, even who the criminal is, but decides not to stop it for some reason?"),
                DialogueOption("jok_capture", "A TzHaar-Ket captures and punishes the criminal.", "What if a TzHaar-Ket discovers who the criminal is, and then captures and punishes it?"),
                DialogueOption("jok_nothing", "I can't think of anything.", "Sorry, but I can't think of anything that would change that.")
            )
        label("jok_aware")
            npc("Horrible idea! A TzHaar-Ket would never do such a thing. If we know who criminal is, we stop criminal's plans.")
            player("Alright, I guess that makes sense. I'll see if I can come up with something else.")
            npc("Good! Now what else do you want?")
            goto("menu")
        label("jok_capture")
            exec { player, _ -> Play.set(player, ATTR_KET, 1) }
            npc("Yes, that is great idea. Ket-Jok really likes it.")
            npc(XIL_MOR, "Ket-Jok is probably only one who likes it!")
            npc(MEJ_KOL, "Yes, idea is stupid!")
            npc("You only say so because you did not think of it. So, what else can Ket-Jok do for you, JalYt?")
            goto("menu")
        label("jok_nothing")
            npc("Bah, no good. Was there anything else?")
            goto("menu")

        // casting call
        label("cast_$MINER_MOR")
            npc("What do you want now, $me?")
            goto("cast_menu")
        label("cast_$MINER_KOL")
            npc("You need help, $me?")
            goto("cast_menu")
        label("cast_$MINER_JOK")
            npc("Can I help you, $me?")
            goto("cast_menu")
        label("cast_$MINER_KLAG")
            npc("What you want now, $me?")
            goto("cast_menu")
        label("cast_menu")
            options(
                DialogueOption("give", "You will play the role...", skipPlayer = true),
                DialogueOption("think", "What do you think of your current role?", "What is your current role and what do you think about it?"),
                DialogueOption("modify", "We should modify your current role.", "We should make some changes to your current role. Maybe we can make it better?"),
                DialogueOption("done", "That was it.")
            )
        label("done")
        label("give")
            options(
                DialogueOption("as_1", "...TokTz-Ket-Ek-Mack.", "You will play the role of TokTz-Ket-Ek-Mack."),
                DialogueOption("as_2", "...KetKul-Schmul.", "You will play the role of KetKul-Schmul."),
                DialogueOption("as_3", "...JalYt-Jenny.", "You will play the role of JalYt-Jenny."),
                DialogueOption("as_4", "...TzHaar-Hur.", "You will play the role of the TzHaar-Hur.")
            )
        for (r in 1..4) {
            label("as_$r")
                exec { player, _ ->
                    setAttribute(player, ATTR_ROLE + miner, r); setAttribute(player, ATTR_MOD + miner, 0)
                    loadLabel(player, "said_${miner}_$r")
                }
        }
        // what each says on being given a role (Xil-Mor's four are the transcript's; the others' own role only)
        label("said_${MINER_MOR}_1")
            npc("That is good. Anything else you want?")
            goto("cast_menu")
        label("said_${MINER_MOR}_2")
            npc("That is good. Xil-Mor will be rich and powerful!")
            npc(MEJ_KOL, "That is completely out of line!")
            npc("Ignore Mej-Kol, $me. Role is fine. You want anything else?")
            goto("cast_menu")
        label("said_${MINER_MOR}_3")
            npc("You want Xil-Mor to play JalYt? That is absurd! If you do not want anything else, you can go now.")
        label("said_${MINER_MOR}_4")
            npc("And be weak and get attacked? Bah...if you do not have better ideas, leave.")
        label("said_${MINER_KOL}_2")
            npc("Sure, let the TzHaar-Mej get robbed! How else will you try to ruin my day?")
            goto("cast_menu")
        label("said_${MINER_JOK}_3")
            npc("A puny JalYt? That is not good at all. What else you want from me?")
            goto("cast_menu")
        label("said_${MINER_KLAG}_4")
            npc("Of course, you cannot possibly let Hur-Klag be anything special!")
            player("Hmm?")
            npc("What?")
            goto("cast_menu")
        for (m in arrayOf(MINER_KOL, MINER_JOK, MINER_KLAG)) for (r in 1..4) {
            if ((m == MINER_KOL && r == 2) || (m == MINER_JOK && r == 3) || (m == MINER_KLAG && r == 4)) continue
            label("said_${m}_$r") // not in the transcript
                npc("That role is not for a TzHaar like me. Give it to someone else.")
                goto("cast_menu")
        }

        label("think")
            exec { player, _ ->
                val r = Play.role(player, miner)
                val m = Play.mod(player, miner)
                loadLabel(player, when {
                    r == 0 -> "think_none"
                    miner == MINER_MOR -> when (r) { 1 -> "think_mor_1"; 2 -> "think_mor_2"; else -> "think_mor_bad" }
                    m == 1 -> "think_fine"
                    else -> "said_${miner}_$r"
                })
            }
        label("think_none") // not in the transcript
            npc("JalYt has not given me a role yet.")
            goto("cast_menu")
        label("think_mor_1")
            npc("It is TokTz-Ek-Mack. Xil-Mor likes that role. Anything else you wanted?")
            goto("cast_menu")
        label("think_mor_2")
            npc("It is KetKul-Schmul, and I like it. You want anything else, $me?")
            goto("cast_menu")
        label("think_mor_bad")
            npc("It does not matter! You have given out horrible roles and Xil-Mor refuses to be part of the play unless you change them.")
            player("Okay, I will see what I can do.")
            npc("Good! You want anything else?")
            goto("cast_menu")
        label("think_fine")
            exec { player, _ -> loadLabel(player, "fine_$miner") }
        label("fine_$MINER_KOL")
            npc("Roles are fine with Mej-Kol.")
            goto("cast_menu")
        label("fine_$MINER_JOK")
            npc("Ket-Jok is happy with role.")
            goto("cast_menu")
        label("fine_$MINER_KLAG")
            npc("Good, then I am happy with it. Hur-Klag who only gets disturbed, not beaten. Anything else you wanted?")
            goto("cast_menu")
        label("fine_$MINER_MOR")

        label("modify")
            exec { player, _ ->
                val r = Play.role(player, miner)
                loadLabel(player, when {
                    r == 0 -> "think_none"
                    miner == MINER_MOR -> when (r) { 1, 2 -> "mod_mor_good"; 3 -> "mod_mor_3"; else -> "mod_mor_4" }
                    miner == MINER_KOL && r == 2 -> "mod_kol"
                    miner == MINER_JOK && r == 3 -> "mod_jok"
                    miner == MINER_KLAG && r == 4 -> "mod_klag"
                    else -> "said_${miner}_$r"
                })
            }
        label("mod_mor_good")
            npc("Current role is good. No need to change. Anything else?")
            goto("cast_menu")
        label("mod_mor_3")
            npc("At least you cannot make it worse. JalYt-Jenny is horrible.")
            player("What is we make it TzHaar instead?")
            npc("Xil-Mor would get killed!")
            player("But it would at least be by another TzHaar-Xil.")
            npc("Xil-Mor is best TzHaar-Xil alive. I cannot lose!")
            player("What if you survive the attack?")
            npc("Still bad.")
            player("Fine, then.")
            npc("You want anything else? If not, you can go now.")
        label("mod_mor_4")
            npc("Xil-Mor cannot play someone who gets defeated!")
            options(
                DialogueOption("mor_avoid", "What if you avoid the attacker?", "What if the TzHaar-Hur you play discovers and avoids the attacker?"),
                DialogueOption("mor_fight", "What if you go down fighting?", "What if you at least put up a good fight before you get defeated?"),
                DialogueOption("mor_idk", "Then I don't know.", "Sorry, but then I don't know.")
            )
        label("mor_avoid")
            exec { player, _ -> setAttribute(player, ATTR_MOD + miner, 1) }
            npc("Okay, I guess that is fine. You want anything else?")
            goto("cast_menu")
        label("mor_fight")
            npc("No, that is still bad!")
            goto("cast_menu")
        label("mor_idk")
            npc("What else you want?")
            goto("cast_menu")
        label("mod_kol")
            npc("Mej-Kol cannot get robbed by criminal. KetKul-Schmul is supposed to be aware of situation, how can it get robbed?")
            player("Well, what if it tricks TokTz-Ket-Ek-Mack and it only manages to get away with a small sum of TokKul?")
            exec { player, _ -> setAttribute(player, ATTR_MOD + miner, 1) }
            npc("Yes, that would work. Good idea, JalYt. Was there anything else?")
            goto("cast_menu")
        label("mod_jok")
            npc("Ket-Jok cannot play JalYt. Make JalYt-jenny a strong TzHaar-Ket and I will be happy.")
            player("Yeah, I can do that.")
            npc("Good. And I want to defeat the TzHaar-Xil when it attacks me.")
            options(
                DialogueOption("jok_win", "Ugh. Sure, I guess so."),
                DialogueOption("jok_survive", "No, we can't have that.", "No, we can't have that. But I can let you at least survive the attack.")
            )
        label("jok_win")
            exec { player, _ -> setAttribute(player, ATTR_MOD + miner, 2) }
            goto("cast_menu")
        label("jok_survive")
            exec { player, _ -> setAttribute(player, ATTR_MOD + miner, 1) }
            npc("Hm. Fine, I guess that is good enough. What else you want?")
            goto("cast_menu")
        label("mod_klag")
            npc("Hur-Klag cannot play this role!")
            player("Why not? It's a TzHaar-Hur, it suits you perfectly. I even made the role just because you wanted it.")
            npc("Yes, but Hur-Klag is not normal TzHaar-Hur. Hur-Klag would not get robbed and beaten like this.")
            player("Hm. What if you don't get assaulted then? TokTz-Ket-Ek-Mack can break into your home, but doesn't have to assault you, just look for some items.")
            npc("Okay, and the great TzHaar-Hur can be called Hur-Klag?")
            options(
                DialogueOption("klag_yes", "Eh, I guess so."),
                DialogueOption("klag_no", "No, you can't.")
            )
        label("klag_yes")
            exec { player, _ -> setAttribute(player, ATTR_MOD + miner, 1) }
            npc("Good, then I am happy with it. Hur-Klag who only gets disturbed, not beaten. Anything else you wanted?")
            goto("cast_menu")
        label("klag_no")
            goto("cast_menu")
    }
}

/** The TzHaar-Hur trapped in the TokTz-Ket-Dill mine. */
class TrappedHurDialogue : TzDialogue() {
    override fun addConversation() {
        npc("You need help, $me?")
        options(
            DialogueOption("seen", "Have you seen a big armadillo?", "Have you seen a big arma- uh...TokTz-Ket-Dill around here? The one who dug all the tunnels under the city.",
                optionIf = { p, _ -> stage(p) in CHAMBER until COMPLETE }),
            DialogueOption("callme", "What did you call me?"),
            DialogueOption("fine", "No, I'm fine, thanks.")
        )
        label("seen")
            npc("Yes, it has passed by here. It should be killed, it almost destroyed city!")
            player("Yeah, that's what I'm here for. So where did it go?")
            npc("It has its home in small cave just north from here. It went in there.")
            player("Hmm. So it's basically trapped in a corner? Why haven't you killed it yourself?")
            npc("Do I look like TzHaar-Xil to you? TzHaar-Hur do not hunt or kill, we craft and mine.")
            player("I see. Well, I better go and take care of it myself.")
            npc("Good luck, JalYt.")
        label("fine")
            player("No, I'm fine, thanks.")
        callMe(arrayOf("Not so, JalYt. I am TzHaar-Hur, one of the crafters for this city. There are also the wise TzHaar-Mej who guide us, the mighty TzHaar-Ket who guards us, and the swift TzHaar-Xil who hunt for our food."))
    }
}

/** "You hear a big creature moving around just inside the cave. Are you sure you want to enter?" */
class LairWarningDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("yes", "Yes.", skipPlayer = true),
            DialogueOption("no", "No.", skipPlayer = true),
            title = "You hear a big creature moving around just inside the cave. Are you sure you want to enter?"
        )
        label("yes")
            exec { player, _ -> DillTunnels.enterLair(player) }
        label("no")
    }
}
