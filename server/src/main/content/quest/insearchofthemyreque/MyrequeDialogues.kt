package content.quest.insearchofthemyreque

import content.data.Quests
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.AT_HOLLOWS
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.BOAT_FIXED
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.COMPLETE
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.CYREG_PERSUADED
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.CYREG_REFUSED
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.DOORS_OPEN
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.FIGHT
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.HOUND_DEAD
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.KNOW_WALL
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.MET_ALL
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.MET_VELIAF
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.QUIZ
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.STARTED
import content.quest.insearchofthemyreque.InSearchOfTheMyreque.Companion.UP_LADDER
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * Talk-to dialogues of In Search of the Myreque, word for word from the RuneScape wiki's transcript (the 2005 text).
 * Where the transcript carries a later game's wording (life points, the quest overview screen) the 2009 form is used.
 */

private const val VANSTROM = NPCs.VANSTROM_KLAUSE_1577
private const val STRANGER = NPCs.STRANGER_1576

/** Vanstrom Klause in the Hair of the Dog (NPC 2020 shows him, or the stranger once he has gone). */
class VanstromKlauseDialogue : DialogueLabeller() {
    private fun v(vararg text: String) = npc(ChatAnim.NEUTRAL, VANSTROM, *text)

    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (InSearchOfTheMyreque.stage(player) == 0) "start" else "started") }

        label("start")
            v("Hello there, how goes it stranger?")
            player("Quite well, thanks for asking. How about you?")
            v("Hmm, well, I am a little concerned about some friends of mine. They're in dire need of some assistance, but I'm at a loss as to how I can help them.")
            goto("menu")

        label("menu")
            options(
                DialogueOption("friends", "What friends are these?"),
                DialogueOption("why", "Why do they need help? Are they in trouble?"),
                DialogueOption("busy", "I wish I could help, but I'm busy at the moment."),
                DialogueOption("ok", "Ok, thanks.")
            )

        label("friends")
            v("It's a personal tragedy that I have yet to meet them in the flesh. But their exploits make mouth watering hero stories...the real meat and drink of high adventure and daring...so they say.")
            player("What does that mean exactly? I mean, I have some stories. I'm quite a hero myself, you may actually be talking about me?")
            v("They're regarded as heroes in Morytania, though some people see them as vigilantes. The local villagers call them the 'Myreque'. Some people call them terrorists while others call them freedom fighters!")
            goto("menu")

        label("why")
            v("I should imagine that heroes of such high calibre are almost always in some sort of trouble, wouldn't you? There's always some evil heel ready to grind the face of humanity into the dirt?")
            v("However, the Myreque are almost certainly able to handle themselves...given the tools! I hear they're short of weapons, I was hoping to do it myself but I find that I'm rather short of time and ability!")
            player("What help do you hope to give them?")
            v("I'd have taken some weapons to them!")
            player("What kind of weapons do they need?")
            v("Steel, I believe. All six of them require steel weapons. I would have suggested a longsword, two swords, a dagger, a mace and a warhammer.")
            options(
                DialogueOption("friends", "What friends are these?"),
                DialogueOption("why", "Why do they need help? Are they in trouble?"),
                DialogueOption("busy", "I wish I could help, but I'm busy at the moment."),
                DialogueOption("perhaps", "Perhaps I could help you out here.", "Perhaps I could help you out here. Maybe I could take these weapons to the Myreque."),
                DialogueOption("ok", "Ok, thanks.")
            )

        label("perhaps")
            v("Oh yes? Well, that would be very nice of you! Are you sure you want to help out?")
            goto("sure")

        label("sure")
            options(
                DialogueOption("what_do", "What would I have to do?"),
                DialogueOption("what_weapons", "What weapons do I need to get?"),
                DialogueOption("where_take", "Where do I need to take the weapons?"),
                DialogueOption("yes", "Yes, I'll do it!", skipPlayer = true),
                DialogueOption("sorry", "Sorry, I can't do it!")
            )

        label("what_do")
            v("Well, some freedom fighters, called the Myreque, require some weapons. You'd need to get the weapons they require and give them to the freedom fighters.")
            goto("sure")

        label("what_weapons")
            v("Well, I'm sure the following will be fine: a longsword, two swords, a dagger, a mace and a warhammer. All the items should be made of steel.")
            v("You would also have to fund the costs of this yourself and once you've found them, I'll be sure to give you a nice surprise in return for your help.")
            goto("sure")

        label("where_take")
            v("I believe there's a boatman in Mort'ton who can show you the way. I'm sure if you use your powers of persuasion you can get some information out of him! The Myreque have a lot of sympathisers.")
            goto("sure")

        label("yes")
            exec { player, _ ->
                if (!startQuest(player, Quests.IN_SEARCH_OF_THE_MYREQUE)) {
                    sendMessage(player, "You do not meet the requirements to start : 'In Search of the Myreque'.")
                    loadLabel(player, "end")
                }
            }
            player("Yes, I'll do it!")
            v("That's great news, my friend, really great news! Perhaps the many peoples of Morytania now have an additional hero that they can come to rely upon?")

        label("sorry")
            v("Oh. Well, that is a shame, I'm sorry to hear it. But if you change your mind, please visit me again.")

        label("busy")
            v("Hmm, the same as me I fear! Oh well, I'm sure they'll get on well by themselves, the little dears. Thanks for even considering it though.")

        label("ok")
        label("end")

        label("started")
            v("Hello again, how's the quest going?")
            options(
                DialogueOption("help", "Not very well. I need some help."),
                DialogueOption("ok_started", "Ok, thanks."),
                DialogueOption("again", "What am I supposed to do again?")
            )

        label("help")
            v("Oh dear... what do you need help with?")
            goto("help_menu")

        label("help_menu")
            options(
                DialogueOption("h_where", "Where are the Myreque?"),
                DialogueOption("h_weapons", "What weapons am I supposed to get again?"),
                DialogueOption("h_know", "How do you know the 'Myreque'?"),
                DialogueOption("h_else", "Is there anyone else who can help me?"),
                DialogueOption("ok", "Ok, thanks.")
            )

        label("h_where")
            v("You know what? I'm not exactly sure. The only thing I've heard, and it is a rumour, but the boatman in Mort'ton might be able to help. But again, it is only a rumour.")
            goto("help_menu")

        label("h_weapons")
            v("Well, I'm sure the following will be fine: a longsword, two swords, a dagger, a mace and a warhammer. All the items should be made of steel.")
            goto("help_menu")

        label("h_know")
            v("Actually you know, I don't know them at all! I've never actually met them, but would love to at some point! However, I'm sure that you'll be much more able than I at tracking them down.")
            goto("help_menu")

        label("h_else")
            v("Hmm. Apart from the boatman at Mort'ton, I have no clue, my friend!")
            goto("help_menu")

        label("ok_started")
            v("Well, if you have any problems please feel free to come and chat with me.")

        label("again")
            v("You've forgotten already? Ha! That's funny! But I do understand, my memory isn't what it was! It would be great if you could get some steel weapons and take them to the Myreque, the boatman in Mort'ton should be able to help you find them. But you may need to be a bit persuasive!")
    }
}

/** The stranger in Vanstrom's chair. The quest ends with him, once the player has come up the ladder behind the tavern. */
class StrangerDialogue : DialogueLabeller() {
    private fun s(vararg text: String) = npc(ChatAnim.NEUTRAL, STRANGER, *text)

    override fun addConversation() {
        exec { player, _ -> if (InSearchOfTheMyreque.stage(player) >= COMPLETE) loadLabel(player, "after") }
        s("Hello, friend. What can I do for you?")
        player("Oh, sorry. I thought you were someone else.")
        exec { player, _ -> if (InSearchOfTheMyreque.stage(player) != UP_LADDER) loadLabel(player, "end") }
        s("Who did you think I was?")
        player(ChatAnim.ANGRY, "I thought you were that dirty murderer, Vanstrom.")
        s("Whoa! It sounds like you've got a score to settle.")
        player(ChatAnim.ANGRY, "I definitely have!")
        exec { player, _ -> finishQuest(player, Quests.IN_SEARCH_OF_THE_MYREQUE) }

        label("after")
            s("I think we've been through this before, haven't we?")

        label("end")
    }
}

/** Cyreg Paddlehorn, the boatman at Mort'ton: he has to be shamed into lending his boat. */
class CyregPaddlehornDialogue : DialogueLabeller() {
    companion object {
        /** What he says to a player who lacks what the bridge needs, or null if they have it (or the bridge is mended). */
        fun unprepared(player: Player): String? {
            if (MyrequeListeners.bridgeMended(player)) return null
            val planks = amountInInventory(player, Items.PLANK_960) >= 3
            val nails = amountInInventory(player, Items.STEEL_NAILS_1539) >= 75
            return when {
                planks && nails -> null
                nails -> "I cannot let you pass unprepared. You have the hammer and nails for the bridge, but you'll still need 3 wooden planks."
                planks -> "I cannot let you pass unprepared. You have the planks and hammer for the bridge, but you'll still need around 75 nails."
                else -> "I cannot let you pass unprepared. You have the hammer for the bridge, but you'll still need 3 wooden planks and I'd say around 75 nails."
            }
        }
    }

    override fun addConversation() {
        exec { player, _ ->
            val stage = InSearchOfTheMyreque.stage(player)
            loadLabel(player, when {
                stage >= COMPLETE -> "complete"
                stage >= BOAT_FIXED -> if (unprepared(player) != null) "unprepared" else "more_qs"
                stage == CYREG_PERSUADED -> "persuaded"
                stage == CYREG_REFUSED -> "how_find"
                stage == STARTED -> "first"
                else -> "stranger"
            })
        }

        label("stranger")
            npc("Hello there, friend.")

        label("first")
            npc("Hello there, friend.")
            player("Hello there. I have some weapons for you to give to the 'Myreque'.")
            exec { player, _ -> if (!InSearchOfTheMyreque.hasWeapons(player)) loadLabel(player, "no_weapons") }
            npc("Hmm, I'm sure I don't know what you're talking about.")
            player("Come on, I know you're in cahoots with them; just take these weapons to them.")
            npc("Ok, seriously, I did some work for them before, it's just too dangerous. I won't take the weapons to them, I'm sorry, it's just too dangerous.")
            exec { player, _ -> InSearchOfTheMyreque.setStage(player, CYREG_REFUSED) }
            goto("how_find")

        label("no_weapons")
            npc("Hmm, well, it doesn't look as if you've got the right sort of weapons to me!")
            goto("how_find")

        label("how_find")
            player("Can you tell me how to find the Myreque?")
            npc("Their base is well hidden, and I'm sorry but I can't reveal the directions. Sorry, but I guess you're all out of luck.")
            goto("menu")

        label("menu")
            options(
                DialogueOption("come_on", "Oh come on, you can tell me!"),
                DialogueOption("die", "Well, I guess they'll just die without weapons."),
                DialogueOption("cash", "I'll give you some cash if you tell me."),
                DialogueOption("help_them", "I just want to help them, I think they need help."),
                DialogueOption("end", "Ok, thanks.")
            )

        label("come_on")
            npc("I'm sorry, I can't. I just can't... people are watching... eyes everywhere!")
            goto("menu")

        label("cash")
            npc(ChatAnim.ANGRY, "You think you can buy me!")
            player("Er, no, I just want to compensate you for your trouble!")
            npc("You keep your money and I'll keep my secrets.")
            goto("menu")

        label("help_them")
            npc("Aye, well, they may do... but it's just not safe and it's not likely to get safer any time soon. Though I do feel sorry for Ivan, the baby of the group. He's seen too few winters to be involved in such toil.")
            goto("menu")

        label("die")
            npc("Hmm, you don't seem too concerned about their welfare... I'm glad I didn't tell you where they were. In any case, they're resourceful. They can look after themselves.")
            player("What's that supposed to mean?")
            npc("They're resourceful folks, that's all I'm saying. Their leader, Veliaf, looks after them well.")
            options(
                DialogueOption("come_on", "Oh come on, you can tell me!"),
                DialogueOption("resourceful", "Resourceful enough to get their own steel weapons?"),
                DialogueOption("cash", "I'll give you some cash if you tell me."),
                DialogueOption("help_them", "I just want to help them, I think they need help."),
                DialogueOption("end", "Ok, thanks.")
            )

        label("resourceful")
            npc("Maybe they are... what do you care anyway? They've been up against it ever since they got started. All of 'em have suffered more loss and heartache than you'll ever know. Now, leave me be!")
            goto("menu3")

        label("menu3")
            options(
                DialogueOption("against", "What have they been up against?"),
                DialogueOption("loss", "What kind of loss and heartache?"),
                DialogueOption("on_your_head", "If you don't tell me, their deaths are on your head!"),
                DialogueOption("help_them", "I just want to help them, I think they need help."),
                DialogueOption("end", "Ok, thanks.")
            )

        label("against")
            npc("You're not from around here or you wouldn't be asking such foolish questions. Morytania is ruled by a cruel dark overlord by the name of Drakan. His reign over Morytania means we all live in fear.")
            goto("menu3")

        label("loss")
            npc("The worst kind, most have lost members of their family. Little Sani Piliu, she was orphaned overnight when a vampyre went on the rampage... Imagine that, losing your entire family in one night? Terrible!")
            player("It sounds awful... Who is Sani Piliu?")
            npc("She's the only female member of the Myreque. She's already proven herself with her agility and light fingers, if you know what I mean!")
            goto("menu3")

        label("on_your_head")
            npc("There's death aplenty in this forsaken place... what do I care that some foolhardy vigilantes decided to go it alone against the Drakans? Stupidity of youth is to blame, I shan't carry it on my shoulders!")
            goto("menu4")

        label("menu4")
            options(
                DialogueOption("vigilante", "One mans vigilante is another mans freedom fighter!", "One man's vigilante is another man's freedom fighter!"),
                DialogueOption("drakans", "Who are the Drakans?"),
                DialogueOption("what_kind", "What kind of a man are you to say that you don't care?"),
                DialogueOption("forsaken", "Why do you say that this place is 'forsaken'?"),
                DialogueOption("end", "Ok, thanks.")
            )

        label("vigilante")
            npc("Aye, you can see it from both sides I suppose. But many of us consider it fool hardy to fight for something we'll never get, even Polmafi, a scholar, such as he was, agrees that the chances are slim.")
            player("Polmafi? Who's he?")
            npc("Polmafi Ferdygris is one of the Myreque. He's a technical sort and advises on all sorts of things to Veliaf. He was a scholar before he became a renegade.")
            goto("menu4")

        label("drakans")
            npc("The Drakans are the family of overlords that rule Morytania. They're the ones to whom the blood tithes are paid. Too much I have told you already! Ignorance is better than these truths, I tell you!")
            npc("I can pretend once more that I am a free man, and some relief from this gloom can I feel again. Be gone with you now and leave me with my dreams.")
            goto("menu4")

        label("forsaken")
            npc("All of these lands are forsaken of Saradomin's kindness, only cold death from the evil gods do we now feel. Those lucky ones to the west of the Salve little realise their fate if the river should one day become tainted.")
            goto("menu4")

        label("what_kind")
            npc(ChatAnim.ANGRY, "Don't dare to judge me, young fool... what do you know of the heartache I carry? Can you not see the anchor of woe that holds me fast?")
            npc("Very well, if you would take your chance to help these strangers, who am I to stop you?")
            exec { player, _ -> InSearchOfTheMyreque.setStage(player, CYREG_PERSUADED) }
            player("But will you help me? Will you take me to them?")
            goto("use_my_boat")

        label("persuaded")
            player("Will you still take me to the Myreque?")
            goto("use_my_boat")

        label("use_my_boat")
            npc("No, I won't take you, but you can use my boat. You'll be going through Mort Myre, though, so I won't be letting you go unless you've some defence against the Ghasts.")
            exec { player, _ -> if (!inInventory(player, Items.DRUID_POUCH_2958)) loadLabel(player, "no_pouch") }
            item(Item(Items.DRUID_POUCH_2958), "You show the boatman your druid pouch.")
            player("I have this druid pouch! This turns the Ghasts visible and I can kill them once I can see them.")
            exec { player, _ -> if (amountInInventory(player, Items.PLANK_960) < 3) loadLabel(player, "no_planks") }
            player("I also have the three wooden planks you asked for.")
            options(
                DialogueOption("give", "Give wooden planks to Cyreg.", skipPlayer = true),
                DialogueOption("keep", "Don't give any wooden planks to Cyreg.", "Not just yet, sorry."),
                title = "Do you want to give Cyreg three wooden planks?"
            )

        label("no_pouch")
            player("I don't have anything which I can use against them at this time.")

        label("no_planks")
            npc("Very well, but I still cannot let you pass unprepared! My boat needs some work, so I'll need three wooden planks. The bridge you'll need to cross later is rotten and may need to be mended, so you'll need three more planks as well as a hammer, and I'd say around 75 nails.")

        label("give")
            exec { player, _ ->
                if (!removeItem(player, Item(Items.PLANK_960, 3))) loadLabel(player, "end")
                else InSearchOfTheMyreque.setStage(player, BOAT_FIXED)
            }
            item(Item(Items.PLANK_960), "The boatman takes 3 wooden planks from you.")
            exec { player, _ -> if (amountInInventory(player, Items.PLANK_960) >= 3) loadLabel(player, "end") }
            npc("Thank you, but I still cannot let you pass unprepared. The bridge you'll need to cross later is rotten and may need to be mended. You'll need three more planks as well as a hammer, and I'd say around 75 nails.")

        label("keep")

        label("unprepared")
            manual { player, npc -> interpreter!!.sendDialogues(npc, ChatAnim.NEUTRAL, *splitLines(unprepared(player) ?: "You have what you need for the bridge.")) }
            goto("more_qs")

        label("more_qs")
            options(
                DialogueOption("questions", "Can I ask some more questions?"),
                DialogueOption("end", "Ok", skipPlayer = true)
            )

        label("questions")
            npc("Sure you can.")
            goto("q_menu")

        label("q_menu")
            options(
                DialogueOption("q_where", "Where do I go after I get to the hollows?"),
                DialogueOption("q_myreque", "Tell me about the 'Myreque.'", "Tell me about the 'Myreque'."),
                DialogueOption("q_drakans", "Tell me about the Drakans,", "Tell me about the Drakans"),
                DialogueOption("q_self", "Tell me about yourself", "Tell me about yourself."),
                DialogueOption("end", "Ok thanks.", "Ok, thanks.")
            )

        label("q_where")
            npc("You should head north and look for an unusual tree. You look like you know a thing or two about exploring so I guess I don't need to tell you to keep your eyes peeled!")
            goto("q_menu")

        label("q_myreque")
            npc("What do you want to know?")
            goto("q_myreque_menu")

        label("q_myreque_menu")
            options(
                DialogueOption("q_called", "Why are they called 'the Myreque'?"),
                DialogueOption("q_members", "Tell me about the members of the Myreque"),
                DialogueOption("q_menu", "--- Ask a different question. ---", skipPlayer = true)
            )

        label("q_called")
            npc("The locals just called them after the place where they hide out, in Mort Myre. They are Myreque, 'hidden in the myre'.")
            goto("q_myreque_menu")

        label("q_members")
            npc("Well, you have Radigad Ponfit... he's your average mercenary from Asgarnia, ready to slice anyone's head off for a price. He's got a personal score to settle with the Drakans, though no one knows what it is.")
            npc("Then there's Veliaf, he's the leader. and then there's Ivan, he's the baby of the group. There's Sani Piliu, she's a lovely girl, though a bit shady if you know what I mean.")
            npc("You've also got Harold Evans, he's a bit hot-headed, always straight into the fray. And the brains of the operation, reporting directly to Veliaf, is Polmafi Ferdygris; he used to be quite a clever scholar!")
            goto("q_myreque_menu")

        label("q_drakans")
            npc("Well it's rumoured that they're controlling the whole of Morytania. They live in the Sanguinesti region, but I've never been, like most villagers in Morytania, I'm afraid to leave the village and dread what lies beyond.")
            goto("q_menu")

        label("q_self")
            npc("I'm just a humble boatman, Cyreg Paddlehorn is my name. Like most of the Paddlehorns before me, I make my living by tacking the swamps of Mort Myre.")
            goto("q_menu")

        label("complete")
            player("Thanks for your help in finding the Myreque.")
            npc(ChatAnim.SAD, "Well, I'd like to say that you're welcome. But I heard that you led Vanstrom straight to their hideout and he killed Sani and Harold. I feel so guilty.")
            player(ChatAnim.SAD, "Hmm, yeah, I know how you feel.")

        label("end")
    }
}

/** Curpile Fyod, guarding the hollow tree: three questions out of six, all three to be answered rightly. */
class CurpileFyodDialogue : DialogueLabeller() {
    companion object {
        const val ATTR_ASKED = "myreque:quiz-asked"     // bitmask of the questions already put this time
        const val ATTR_COUNT = "myreque:quiz-count"     // how many have been answered
        const val ATTR_RIGHT = "myreque:quiz-right"     // how many of them rightly

        /** Question, the title over its answers, the answers in the order shown, and which of them is right. */
        class Question(val text: String, val title: String, val right: Int, vararg val answers: String)

        val QUESTIONS = listOf(
            Question("Name the only female member of the Myreque.", "Name the only female member of the Myreque.", 0,
                "Sani Piliu.", "Santi Peliou.", "Sani Peridou.", "Sandi Pherimou.", "Don't know!"),
            Question("What family is rumoured to rule Morytania?", "What family is rumoured to rule Morytania?", 1,
                "Drunken.", "Drakan.", "Draynor.", "Praymore.", "I don't know!"),
            Question("What is the boatman's name?", "What is the boatman's name?", 3,
                "Geof Paddleman.", "Cyreg Paddlebone.", "Gyrec Paddlehorn.", "Cyreg Paddlehorn.", "I don't know!"),
            Question("Which member of the Myreque was originally a scholar?", "Who was previously a scholar?", 3,
                "Sani Piliu.", "Harold Evans.", "Radigad Ponfit.", "Polmafi Ferdygris.", "Don't know!"),
            Question("Who is the leader of the Myreque?", "Who is the leader of the myreque?", 2,
                "Sani Piliu.", "Harold Evans.", "Veliaf Hurtz.", "Radigad Ponfit.", "Don't know!"),
            Question("Who is the youngest member of the Myreque?", "Who is the youngest member of the Myreque?", 1,
                "Sani Piliu.", "Ivan Strom.", "Veliaf Hurtz.", "Radigad Ponfit.", "Don't know!")
        )
        private val ORDINAL = arrayOf("Okay, first question.", "Okay, second question.", "Okay, third and final question.")

        /** A question not yet put in this sitting. */
        fun next(player: Player): Int {
            val asked = getAttribute(player, ATTR_ASKED, 0)
            val left = QUESTIONS.indices.filter { asked and (1 shl it) == 0 }
            val pick = left[RandomFunction.random(left.size)]
            setAttribute(player, ATTR_ASKED, asked or (1 shl pick))
            return pick
        }
    }

    override fun addConversation() {
        exec { player, _ ->
            removeAttributes(player, ATTR_ASKED, ATTR_COUNT, ATTR_RIGHT)
            if (InSearchOfTheMyreque.stage(player) >= DOORS_OPEN || InSearchOfTheMyreque.stage(player) < STARTED) loadLabel(player, "guarding")
        }
        npc("Hey, what're you doin' here?")
        goto("menu")

        label("guarding")
            npc("Hey, leave me be. I'm guardin' this place.")  // ends here: he only guards, before the quest and after the doors

        label("menu")
            options(
                DialogueOption("help", "I've come to help the Myreque. I've brought weapons."),
                DialogueOption("answer_to_you", "I don't have to answer to you!"),
                DialogueOption("no_reason", "No reason."),
                DialogueOption("lost", "I'm lost, can you show me the way out?"),
                DialogueOption("go", "I have to go.")
            )

        label("answer_to_you")
            npc(ChatAnim.ANGRY, "You do if you know what's good for you!")
            exec { player, npc ->
                animate(npc, 422)
                impact(player, 3)
                sendMessage(player, "Curpile punches you.")
            }

        label("no_reason")
            npc("Come on... speak up! I may be able to help you. However, you's gotta know that you's trespassing and that, by rights, I should slap you around a bit. You know: just like as a warning.")
            goto("menu")

        label("lost")
            npc("You got yourself in here, now get yourself out. And quickly, if I were you.")
            goto("menu")

        label("go")
            npc("Sure... be on your way, stranger.")

        label("help")
            exec { player, _ -> if (!InSearchOfTheMyreque.hasWeapons(player)) loadLabel(player, "fake") }
            npc("Okay, I see ya got da weapons, but how'd I know you're not gonna use 'em against my friends?")
            player("But I just want to help deliver these weapons.")
            npc("Well, dat's as maybe, and I'm not doubting your sincerity here, you seems all sincered up to me. It's choking me up right here, you're making me cry, but hey, I's godda do my job or da kids don't get fed!")
            npc("Okay, so say I asks you a few questions and you were to answer them all correct and so on; well, that'd make me believe yous. I'd get to feeling that you was the real deal an' all. How's dat sound?")
            player("Sounds fine to me. Go ahead, shoot!")
            npc("Hey...don't tempt me! You's dicing wiv death here, my friend.")
            exec { player, _ -> InSearchOfTheMyreque.setStage(player, QUIZ) }
            goto("ask")

        label("fake")
            npc(ChatAnim.ANGRY, "It doesn't look as if you have the right weapons to me. Get out of here, you fake.")  // ends here: thrown out for the wrong weapons

        label("ask")
            exec { player, _ -> loadLabel(player, "q${next(player)}") }

        val count = player?.let { getAttribute(it, ATTR_COUNT, 0) } ?: 0
        QUESTIONS.forEachIndexed { i, q ->
            label("q$i")
                npc("${ORDINAL[count.coerceIn(0, 2)]} ${q.text}")
                options(*q.answers.mapIndexed { a, text -> DialogueOption(if (a == q.right) "right" else "wrong", text) }.toTypedArray(), title = q.title)
        }

        label("right")
            exec { player, _ -> setAttribute(player, ATTR_RIGHT, getAttribute(player, ATTR_RIGHT, 0) + 1) }
            goto("wrong")

        label("wrong")
            exec { player, _ ->
                val answered = getAttribute(player, ATTR_COUNT, 0) + 1
                setAttribute(player, ATTR_COUNT, answered)
                loadLabel(player, "answered$answered")
            }

        label("answered1")
            npc("Okay, interesting answer. First question answered.")
            goto("ask")

        label("answered2")
            npc("An interesting response. Second question answered.")
            goto("ask")

        label("answered3")
            npc("Hmm, a calculated retort. Third question answered.")
            exec { player, _ -> loadLabel(player, "result${getAttribute(player, ATTR_RIGHT, 0)}") }

        label("result0")
            npc("I'm sorry, but you got them all wrong! Go on, get outta here.")
            goto("knocked_out")

        label("result1")
            npc("I'm sorry, but you only got one question correct! Go on, get outta here.")
            goto("knocked_out")

        label("result2")
            npc("I'm sorry, but you only got 2 questions correct! Go on, get outta here.")
            goto("knocked_out")

        label("knocked_out")
            exec { player, npc -> MyrequeListeners.knockOut(player, npc) }

        label("result3")
            npc("Okay, I believes ya, you can go on.")
            player("What's the combination to the door?")
            npc("Oh, there isn't one. I'll unlock it for you.")
            exec { player, _ -> InSearchOfTheMyreque.setStage(player, DOORS_OPEN) }
    }
}

/** Veliaf Hurtz, who leads the Myreque of Mort Myre. */
class VeliafHurtzDialogue : DialogueLabeller() {
    private val names = listOf("Sani", "Harold", "Radigad", "Polmafi", "Ivan")

    override fun addConversation() {
        exec { player, _ ->
            val stage = InSearchOfTheMyreque.stage(player)
            loadLabel(player, when {
                stage >= HOUND_DEAD -> "after_attack"
                stage == FIGHT -> "fight"
                stage == MET_ALL -> if (InSearchOfTheMyreque.hasWeapons(player)) "weapons" else "no_weapons"
                stage == MET_VELIAF -> "introduced"
                stage >= AT_HOLLOWS -> "first"
                else -> "intruder"
            })
        }

        label("intruder")
            player("Hello there...")
            npc("Hello there... how did you get in here? Who are you?")

        label("first")
            player("Hello there...")
            npc("Hello there... how did you get in here? Who are you?")
            player("I was asked to bring you some weapons. Apparently you need them? Don't worry, I'm a friend!")
            npc("Hmm, well, it's true we could do with some supplies. It's very good of you to bring them to us. I'm sorry but I'm a bit busy at the moment; please introduce yourself to the others, then we can talk about those weapons.")
            exec { player, _ -> InSearchOfTheMyreque.setStage(player, MET_VELIAF) }
            goto("menu")

        label("menu")
            options(
                DialogueOption("leader", "So are you the leader?"),
                DialogueOption("organisation", "Can you tell me about your organisation?"),
                DialogueOption("morytania", "What can you tell me about Morytania?"),
                DialogueOption("plans", "What are your plans for the future?"),
                DialogueOption("end", "Ok, thanks.")
            )

        label("leader")
            npc("Well, as much as anyone is, it's not official or anything. I guess the others just look up to me or something. I feel a certain responsibility for them so I guess that means I'm a leader of sorts.")
            goto("menu")

        label("organisation")
            npc("Huh, organisation? That's rich! We're really not that organised, however, the Myreque are dedicated to mounting a resistance against the Drakans and the evil that they've brought to Morytania.")
            goto("menu")

        label("morytania")
            npc("I can tell you that it used to be a beautiful country before Lowerniel and his quarelling siblings arrived.")
            player("Lowerniel? Who's that?")
            npc("Lowerniel Vergidiyad Drakan - he's the head of the Drakan family and along with his brother Ranis and his sister Vanescula they play out their petty backstabbing games using the peoples of Morytania as their pawns.")
            player("You sound very bitter.")
            npc(ChatAnim.SAD, "So would you, if you lost everyone dear to you at the hands of such monsters.")
            goto("menu")

        label("plans")
            npc("At the moment we're maintaining a low profile after we were spotted scouting out the Drakans' castle. The forest where we camped is infested with vampyres, and even though they're only juveniles in terms of experience, we only just managed to survive.")
            npc("After we've regrouped, we will try to recruit more people to our cause. At the minute we're hopelessly outnumbered.")
            goto("menu")

        label("introduced")
            npc("Have you introduced yourself to the rest of the gang?")
            options(
                DialogueOption("questions_first", "I wanted to ask you some questions first.", "I wanted to ask some questions first."),
                DialogueOption("not_yet", "Not yet, I'll go do that now."),
                DialogueOption("who_else", "Who else do I have to introduce myself to?", skipPlayer = true)
            )

        label("questions_first")
            npc("Well, ok, but only briefly, I have things to do.")
            goto("menu")

        label("not_yet")
            npc("OK, great.")

        label("who_else")
            manual { player, _ ->
                val met = getVarbit(player, InSearchOfTheMyreque.VARBIT_INTRODUCED)
                interpreter!!.sendDialogue(*names.mapIndexed { i, name -> if (met and (1 shl i) != 0) "<str>$name</str>" else name }.toTypedArray())
            }

        label("no_weapons")
            npc("Hello again... so, you've introduced yourself to the team, have you? Good. Now, let's have a look at those weapons you brought us.")
            npc("Well, you don't seem to have what we need in your inventory. We really need specific weapons, we each have our own specialisms. If you're wielding one of the weapons which you want us to have, probably best to un-equip it and then come and have a chat.")
            options(
                DialogueOption("go_get", "Ok, I'll go get them."),
                DialogueOption("which", "Which weapons do you need?")
            )

        label("go_get")
            npc("Ok, I'd appreciate that.")

        label("which")
            npc("Here, I've compiled a list.")
            manual { player, _ ->
                fun entry(text: String, id: Int, amount: Int) = if (amountInInventory(player, id) >= amount) "<str>$text</str>" else text
                interpreter!!.sendDialogue(
                    entry("1 steel longsword", Items.STEEL_LONGSWORD_1295, 1), entry("2 steel swords", Items.STEEL_SWORD_1281, 2),
                    entry("1 steel dagger", Items.STEEL_DAGGER_1207, 1), entry("1 steel mace", Items.STEEL_MACE_1424, 1),
                    entry("1 steel warhammer", Items.STEEL_WARHAMMER_1339, 1)
                )
            }
            npc("Mind you, I've only checked your main inventory. If you're wielding one of those weapons, I won't take that into account.")

        label("weapons")
            npc("Hello again... so, you've introduced yourself to the team, have you? Good. Now, let's have a look at those weapons you brought us.")
            exec { player, _ -> MyrequeListeners.giveWeapons(player) }

        label("fight")
            exec { player, _ -> sendMessage(player, "Veliaf can't talk right now, he seems to be formulating a plan.") }

        label("after_attack")
            npc(ChatAnim.ANGRY, "That murderer Vanstrom has killed Sani and Harold! He came in and killed them right in front of our eyes. And that beast he summoned probably would have killed the rest of us if it wasn't for you!")
            player(ChatAnim.SAD, "It was the least I could do! After all, I was the one he followed here, I'm sort of responsible.")
            npc("That is for your conscience to bear, but now perhaps you can understand why we fight for our freedom?")
            player("Yes, I think I understand now.")
            goto("after_menu")

        label("after_menu")
            options(
                DialogueOption("join", "I want to join your organisation."),
                DialogueOption("now", "What do you plan to do now?"),
                DialogueOption("out", "How do I get out of here?"),
                DialogueOption("revenge", "Let's get revenge on Vanstrom!"),
                DialogueOption("end", "Ok, thanks.")
            )

        label("join")
            npc("Hmm, well, thanks for your support. But I'll need to talk to my superior first.")
            goto("after_menu")

        label("now")
            npc("Well, I guess Vanstrom will expect that we're dead. He's so arrogant that he doesn't really consider us a threat. I can understand that; if I was that powerful I would probably feel the same.")
            npc("I guess we'll regroup and then try to recruit more people. We first need to know how we can fight against these monsters, then we'll take the war to them!")
            goto("after_menu")

        label("out")
            npc("If you go back into the main corridor which leads into this room, it goes down towards the basement of an inn.")
            npc("If you search the wall, you'll find that it is in fact moveable. You should be able to get into the room, take the ladder to come out to the south of the 'Hair of the Dog Tavern' in Canifis.")
            exec { player, _ -> InSearchOfTheMyreque.setStage(player, KNOW_WALL) }
            npc("While you're there, you could see if that murderer Vanstrom is still hanging around.")
            goto("after_menu")

        label("revenge")
            npc(ChatAnim.ANGRY, "Yes, of course, we'll certainly get our revenge on him and his superiors! Then they'll taste the bitter sorrow that we've had to endure so long!")
            goto("after_menu")

        label("end")
    }
}

/**
 * The other five. Each has a line before Veliaf has been met, an introduction, a greeting for later visits, four
 * questions, and (for the three who live) a line after the attack.
 */
class MyrequeMemberDialogue(private val member: Member) : DialogueLabeller() {

    enum class Member(val npc: Int, val bit: Int, val unmet: String, val after: List<Pair<Boolean, String>>) {
        SANI(NPCs.SANI_PILIU_1570, 0,
            "Hi there... you're new here, aren't you? You'd best go and talk with Veliaf. But afterwards, I'd love to introduce myself properly.", emptyList()),
        HAROLD(NPCs.HAROLD_EVANS_1571, 1,
            "Hail and well met, friend! You'd better go and introduce yourself to Veliaf. But after come and have a chat if you've a mind to.", emptyList()),
        RADIGAD(NPCs.RADIGAD_PONFIT_1572, 2,
            "Greetings, friend! Once you've introduced yourself to Veliaf please feel free to chat with me...",
            listOf(true to "Are you alright?",
                false to "Yeah, I'm fine, thanks. You certainly proved yourself against that unearthly monster that Vanstrom conjured. I'm sorry I can't be more upbeat, but I'm very sad about Harold and Sani.",
                false to "It's terrible to see your comrades cut down in combat, especially those two. They were still so very young.")),
        POLMAFI(NPCs.POLMAFI_FERDYGRIS_1573, 3,
            "Good day. You should quickly introduce yourself to Veliaf - after that I'll be happy to have a chat with you.",
            listOf(false to "I'm so sad since Sani and Harold were killed. The Myreque will be lonelier without them. Still, at least they didn't suffer.",
                true to "My commiserations for your loss. I wish that there was something I could do to help.",
                false to "Don't worry. No one blames you. Anyone could have been tricked by Vanstrom. Whilst I mourn the loss of my comrades, it serves no useful purpose to blame anyone for it.")),
        IVAN(NPCs.IVAN_STROM_1574, 4,
            "Oh--er... hello... greetings that is... sorry... you need to speak to Veliaf first. I'm not sure if I'm supposed to be talking to you.",
            listOf(false to "Oh, thank Saradomin you managed to kill that awful beast! It was so horrible seeing Sani and Harold killed right in front of my own eyes!",
                true to "I'm so sorry for your loss. If there's anything I can do, please let me know.",
                false to "I think you've done enough already, bringing that monster Vanstrom here."));

        companion object { fun of(npc: Int) = values().firstOrNull { it.npc == npc } }
    }

    private fun menu(vararg topics: Pair<String, String>) {
        label("menu")
            options(*topics.map { DialogueOption(it.first, it.second) }.toTypedArray(), DialogueOption("end", "Ok, thanks."))
    }

    override fun addConversation() {
        exec { player, _ ->
            val stage = InSearchOfTheMyreque.stage(player)
            loadLabel(player, when {
                stage >= HOUND_DEAD -> "after_attack"
                stage == FIGHT -> "fight"
                stage < MET_VELIAF -> "unmet"
                getVarbit(player, InSearchOfTheMyreque.VARBIT_INTRODUCED) and (1 shl member.bit) != 0 -> "again"
                else -> "first"
            })
        }

        label("unmet")
            npc(member.unmet)

        label("fight")
            exec { player, _ -> sendMessage(player, "This person isn't able to talk to you at this time.") }

        label("after_attack")
            member.after.forEach { (mine, text) -> if (mine) player(text) else npc(text) }

        label("first")
            exec { player, _ -> MyrequeListeners.introduce(player, member.bit) }
        val name = player?.username ?: "adventurer"
        when (member) {
            Member.IVAN -> {
                player("Greetings! My name is $name. Veliaf said that I should introduce myself to all members of the Myreque.")
                npc("Veliaf says it's okay for me to talk to you. My name is Ivan, nice to meet you.")
                player("Would you mind if I ask you a few questions?")
                goto("answer")
                label("again")
                    npc("Oh, hello again. How are you?")
                    player("Fine, thanks. I'd like to ask a few questions if that's alright?")
                    goto("answer")
                label("answer")
                    npc("Yeah, I suppose so, but I don't know how much I can help.")
                    goto("menu")
                menu("a" to "What are you doing here?", "b" to "What can you tell me about the Myreque?", "c" to "What do you know about Morytania?", "d" to "Have you heard any rumours?")
                label("a")
                    npc("I'm not sure really. I should really be at the temple to Saradomin, but Veliaf says that the trip's too dangerous. I am a trainee cleric of Saradomin. I hope one day to serve him as faithfully as all his priests.")
                    goto("menu")
                label("b")
                    npc("Well, they're certainly brave and they're prepared to put up a fight against the evil of the Drakan clan. I'm proud to be associated with them, but with my poor skills I worry that I will let them down.")
                    goto("menu")
                label("c")
                    npc("It's a lost land ruled by the evil Drakans. People cling to each other in fear every week when the blood tithes are to be paid. With Saradomin's help we'll bring light back to this dark land.")
                    goto("menu")
                label("d")
                    npc("I'm sorry my friend, but I spend most of my free time in prayer to Saradomin. I prefer to cleanse my soul in case he should wish that I serve him closer.")
                    goto("menu")
            }
            Member.POLMAFI -> {
                npc("Good! Now that you've introduced yourself to Veliaf and observed proper protocol, I'll be happy to chat with you. Now, please tell me... what can I do for you?")
                player("Do you mind if I ask a few questions?")
                goto("answer")
                label("again")
                    npc("Warmest salutations of the day, my friend! How are you?")
                    player("Fine, thanks. I'd like to ask a few questions, if that's okay.")
                    goto("answer")
                label("answer")
                    npc("Not at all, I'm sure I'll be able to help; and if I can't, I'll tell you so.")
                    goto("menu")
                menu("a" to "What are you doing here?", "b" to "What can you tell me about the Myreque?", "c" to "What do you know about Morytania?", "d" to "Have you heard any rumours?")
                label("a")
                    npc("I am the key advisor to Veliaf. He seeks my council on many issues before we engage the enemy. Not that we would be doing that any time soon... the situation is somewhat difficult and terrifying at the moment.")
                    npc("However, we must always remember, 'All that is required for evil to survive is for good people to do nothing.'")
                    goto("menu")
                label("b")
                    npc("Well, we have a hierarchical chain of command. Veliaf reports to Calsidiu who is considered the head of the armed resistance against the Drakans.")
                    npc("I've also heard people talking about a spiritual man who inspires many people to join the resistance. He's said to be very influential with supposed contacts within the Drakan clan.")
                    goto("menu")
                label("c")
                    npc("It has a rugged landscape, situated to the east of the River Salve. Primary occupants seem to be human in appearance, but are in fact large vampyric predators.")
                    npc("They maintain a stock of human villages in the same way that humans keep cattle. Weekly blood tithes are paid to the Vampyric overlord Drakan in return for moderate safety.")
                    goto("menu")
                label("d")
                    npc("Yes, I hear them all the time, but they're usually neither correct nor even all that interesting. I suspect that we will be looking to make a strike against the human sympathisers some time soon.")
                    goto("menu")
            }
            Member.RADIGAD -> {
                npc("Ah, it's $name. I see you've introduced yourself to Veliaf, good! Now, how can I be of service to you?")
                player("Do you mind if I ask a few questions?")
                goto("answer")
                label("again")
                    npc("Hello again! Radigad at your service. Are you planning to join the fray against the Morytanian monsters and the rest of the Drakans?")
                    player("Maybe! I'd like to ask a few questions, if that's OK?")
                    goto("answer")
                label("answer")
                    npc("Sure, go ahead. I'll answer as best I can.")
                    goto("menu")
                menu("a" to "What's your job here?", "b" to "What can you tell me about the Myreque?", "c" to "What're your plans for the future?", "d" to "Have you heard any rumours?")
                label("a")
                    npc("I'm a bit of an all-rounder and help Veliaf where I can. I've relied on his sword arm many a time, and I like to think that he can rely on mine.")
                    goto("menu")
                label("b")
                    npc("We're just developing the resistance against the Drakans and the rest of the Vampyric entourage. We're seriously outnumbered. Veliaf doesn't like to hear us saying 'hopeless' but that's our situation at the minute.")
                    goto("menu")
                label("c")
                    npc("I'm not really sure. I guess Veliaf might know that, however I hope that more people will join the ranks and take the fight to the dead hearts of our vampyric foe so that we might one day reclaim our right to exist.")
                    goto("menu")
                label("d")
                    npc("I have. Something you might find interesting is that our enigmatic leader 'Safalaan' has connections inside the Drakan Clan. I'm not sure how true that is but it would be great!")
                    goto("menu")
            }
            Member.SANI -> {
                npc("Hello... very nice to meet you! My name is Sani Piliu, what's yours?")
                player("I am known as $name; nice to meet you, Sani.")
                npc("The pleasure's all mine! Excuse me for being forward, but you somehow seem different to other people, somehow more determined. I sense a powerful aura... sorry, that must seem really strange?")
                player("Well, perhaps a little; but it's nice of you to say so in any case. I'd like to ask a few questions if that's alright.")
                goto("answer")
                label("again")
                    npc("Oh hello $name, nice to see you again! How's things?")
                    player("Fine thanks, do you mind if I ask a few questions?")
                    goto("answer")
                label("answer")
                    npc("Sure, go ahead, I'll answer as best I can.")
                    goto("menu")
                menu("a" to "Tell me a bit about yourself.", "b" to "What can you tell me about the Myreque?", "c" to "What's going on in Morytania?", "d" to "Is this your main camp?")
                label("a")
                    npc("There's not much to tell, really. I was about nine years old when my family was ripped to pieces by a vampyre attack. One day a happy member of a loving family, the next day an orphan living a hand to mouth existence.")
                    npc("Somehow I managed to get by, eking out a living wherever I could. People took pity on me, I earned food by helping people out. Before too long I was quite adept at helping myself, other people appreciated my skills.")
                    npc("I bumped into Veliaf in Canifis. He saw that I would be an asset to the resistance so I joined. I want to fight back against those killers who took my family. One day I may even escape to the west across the Salve! Who knows?")
                    goto("menu")
                label("b")
                    npc("As far as I know, Veliaf is one of two Lieutenants who report to another soldier called Calsidiu. While we don't advertise the fact, there are quite a lot of people in Morytania who want to put up a fight.")
                    npc("Our current operations are merely trying to find a weakness in the Drakans' hierarchy and perhaps get a spy in there. We need to find out how to kill them before we then take the war to them.")
                    player("You make it sound easy!")
                    npc("With determination you can achieve great things. However, Veliaf always tells us not to underestimate the enemy. After those juvenile vampyres discovered us in the forest, it's a mistake I won't be making again.")
                    goto("menu")
                label("c")
                    npc("Lowerniel Drakan and his siblings collect blood tithes from the locals as a way of controlling the population and keeping their brood happy. Sanguinesti and Castle Drakan hold sway over all the inhabitants of Morytania.")
                    npc("We're nothing more than an ill-organised rabble, but we're determined to fight against these evil monsters. We won't just offer our family members to the Drakans for a weekly snack, we're going to fight back!")
                    goto("menu")
                label("d")
                    npc("It's our only camp! At least, I don't know of any others.")
                    goto("menu")
            }
            Member.HAROLD -> {
                npc("Well met, friend! My name's Harold... nice to meet a fellow soldier. Just joined us have you?")
                player("Not exactly! I am $name. I'd like to ask a few questions if that's okay.")
                goto("answer")
                label("again")
                    npc("Well met, $name! Here's to your strong sword arm!")
                    player("Do you mind if I ask a few questions?")
                    goto("answer")
                label("answer")
                    npc("Sure, go ahead. I'll answer as best I can.")
                    goto("menu")
                menu("a" to "What's your job here?", "b" to "What can you tell me about your squad?", "c" to "What's your grasp of the situation, soldier?", "d" to "Have you heard any rumours?")
                label("a")
                    npc("I generally do what Veliaf orders. Taking a bridge, defending a tactical retreat... you name it, I'm usually in the thick of it. It's funny, I seem to cheat death most of the time.")
                    goto("menu")
                label("b")
                    npc("They're all good soldiers, though they're pretty much a bunch of irregulars. I consider them a good squad, ready to leap into the fray if needed, but we're seriously outnumbered by the Drakans and their brood.")
                    npc("Most fights we have to improvise but this bunch are very good at that. That young lad over there, Ivan Strom, he saved our bacon in the last encounter by his faith in Saradomin... he weakened the Juves and we ran for it!")
                    player("Juves? What are they?")
                    npc("It's short for 'juvenile', that's the stage that those vampyres were at in the forest. They've only recently become vampyric and they're pretty inexperienced.")
                    npc("However, they're stronger and faster than many well trained militia men, and twice as bloodthirsty.")
                    goto("menu")
                label("c")
                    npc("The situation is grave, it would be dangerous to think differently. We're really up against it here, but we have no choice: this is a battle for our right to exist and we need to employ any tactics to achieve our goal.")
                    goto("menu")
                label("d")
                    npc("Yes, I hear them all the time. Thankfully, I don't pay any attention to them.")
                    goto("menu")
            }
        }

        label("end")
    }
}
