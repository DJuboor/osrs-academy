package content.quest.asoulsbane

import content.quest.asoulsbane.ASoulsBane.Companion.BRANA
import content.quest.asoulsbane.ASoulsBane.Companion.LAUNA
import content.quest.asoulsbane.ASoulsBane.Companion.QUEST
import content.quest.asoulsbane.ASoulsBane.Companion.TOLNA
import content.quest.asoulsbane.ASoulsBane.Companion.TOLNA_SURFACE_NPC
import content.quest.asoulsbane.ASoulsBane.Companion.stage
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.tools.END_DIALOGUE

/** Dialogue word for word from the OSRS transcript of A Soul's Bane. */
object SoulsBaneDialogues {
    const val PLAYER = 0

    /** A run of lines (speaker 0 is the player, otherwise an NPC id), then [onEnd] once the last is read. */
    open class Talk(private val lines: List<Pair<Int, String>>, private val onEnd: (() -> Unit)? = null) : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            if (stage >= lines.size) { end(); onEnd?.invoke(); return }
            val (who, text) = lines[stage]
            if (who == PLAYER) playerl(FacialExpression.NEUTRAL, text)
            else npcl(who, if (who == LAUNA) FacialExpression.SAD else FacialExpression.NEUTRAL, text)
            stage++
        }
    }

    class Monologue(lines: List<String>, onEnd: (() -> Unit)? = null) : Talk(lines.map { PLAYER to it }, onEnd)

    private fun p(t: String) = PLAYER to t
    private fun l(t: String) = LAUNA to t
    private fun b(t: String) = BRANA to t
    private fun t(t: String) = TOLNA to t
    private fun ts(t: String) = TOLNA_SURFACE_NPC to t

    private const val ANGER = "'Why should I, Tolna, be trapped in such a wretched place? Feel my ANGER!'"
    private const val FEAR = "'It's so quiet and dark. I FEAR I may never escape this horrid place. Mum, help me!'"

    fun launaLines(stage: Int): List<Pair<Int, String>> = when (stage) {
        1 -> listOf(p("Hi."), l("Have you discovered anything yet?"), p("Sorry, what am I supposed to do again?"),
            l("Go into the rift beside me and find my husband and son!"), p("Ah, I'm on my way!"))
        2 -> listOf(p("Hi, I've been down into the rift and I found a strange room. I also heard a voice claiming to be called Tolna."),
            l("My son! What did he say?"), p("He said, $ANGER."), l("Who can be surprised at his frustration?"),
            p("It's a very aggressive room. I think I need to defeat the monsters in there."), l("Don't waste any time, his life could depend on you."))
        3 -> listOf(p("I managed to defeat the monsters in the room!"), l("Have you found him then?"), p("Sorry, I've yet to enter the next room."), l("Please hurry!"))
        4 -> listOf(p("Hi. I've made my way into a second room. I heard your son's voice again as well."), l("What did he say? What did he say?"),
            p(FEAR), l("You must save him! Help him get over his fear!"))
        5 -> listOf(p("I've overcome fear in the second room and an exit has been illuminated."), l("What can you see?"),
            p("Erm, I haven't actually ventured through yet."), l("What are you waiting for? He must be so afraid in that place."))
        6 -> listOf(p("Hi, I've journeyed through to a third room. Your son's voice spoke as I entered."), l("Really? What did he say?"),
            p("Simply, 'Where am I? How long have I been here? Am I still the person I once was? I hate my CONFUSION'."),
            l("You have to help him overcome his confusion!"))
        7 -> listOf(p("Hi. I have prevailed over a third room."), l("Are you any closer to finding my son?"), p("I think I may be getting closer."),
            l("Please don't waste any time."))
        8 -> listOf(p("I have travelled through to a fourth room. As I entered your son's voice spoke to me!"), l("Oh my! What did he say?"),
            p("He said, 'What's the point? Why do I defy such HOPELESSNESS? No-one will ever help me'."), l("You must fight to give him back his hope!"),
            p("Can I succeed?"), l("Of course you can!"))
        9 -> listOf(p("I have endured against hopelessness to finish the fourth room."), l("Any sight of my son?"),
            p("Only his voice. So far he has said to me, $ANGER, $FEAR, 'Where am I? How long have I been here? Am I still the person I once was? I hate my CONFUSION' and 'What's the point? Why do I defy such HOPELESSNESS? No-one will ever help me'."),
            l("You must find him and bring him back to me. Please, I beg you."), p("Don't worry, I will find him!"))
        10 -> listOf(p("I've found your son."), l("You have?"), p("And your husband, but I'm afraid your son is no longer physically what he once was."),
            l("Can you save them?"), p("I will try."), l("Thank you."))
        else -> listOf(p("I have returned your son to his normal state!"), l("And you've spoken to him?!?"),
            p("Er, no, sorry. I just came back here to tell you."), l("What are you waiting for, bring him back to me!"))
    }

    /** Launa at the rift: her story and the start, then what the player has to tell her at each stage. */
    class LaunaDialogue : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            val p = player!!
            if (stage(p) > 0) { end(); openDialogue(p, Talk(launaLines(stage(p))), npc!!); return }
            when (stage) {
                0 -> playerl(FacialExpression.FRIENDLY, "Hi there.").also { stage++ }
                1 -> npcl(FacialExpression.SAD, "Hello.").also { stage++ }
                2 -> playerl(FacialExpression.ASKING, "What's this big hole in the ground all about?").also { stage++ }
                3 -> npcl(FacialExpression.SAD, "Oh I wish I knew for sure... All I do know is that it opened seemingly by itself a few months ago. It was first discovered by the students over at the digsite, a few of which have gone down there but never returned.").also { stage++ }
                4 -> npcl(FacialExpression.SAD, "They told me about it straight away.").also { stage++ }
                5 -> playerl(FacialExpression.ASKING, "So why is it important to you?").also { stage++ }
                6 -> npcl(FacialExpression.SAD, "A few reasons, but I think the situation is beyond help now.").also { stage++ }
                7 -> playerl(FacialExpression.ASKING, "What situation? Maybe I can help.").also { stage++ }
                8 -> npcl(FacialExpression.SAD, "I suppose it wouldn't hurt to tell you. I'm waiting to see my son Tolna. Don't suppose you've seen him?").also { stage++ }
                9 -> playerl(FacialExpression.ASKING, "Your son, Tolna? I don't know, what does he look like?").also { stage++ }
                10 -> npcl(FacialExpression.SAD, "I don't really know.").also { stage++ }
                11 -> playerl(FacialExpression.ASKING, "You don't know what your own son looks like?").also { stage++ }
                12 -> npcl(FacialExpression.SAD, "No. You see, I haven't seen him for... for... 25 years now. He just ran away one day and never returned. I'm hoping he's down this rift as I know he headed in this direction. My husband went to look, but he hasn't").also { stage++ }
                13 -> npcl(FacialExpression.SAD, "returned for days.").also { stage++ }
                14 -> options("Yes", "No", title = "Start the A Soul's Bane quest?").also { stage++ }
                15 -> when (buttonID) {
                    1 -> playerl(FacialExpression.FRIENDLY, "Would you like me to go down to look for your husband and son?").also { stage = 20 }
                    else -> playerl(FacialExpression.ASKING, "Surely by now they'd both be dead?").also { stage = 30 }
                }
                20 -> npcl(FacialExpression.HAPPY, "You would do that? Oh thank you so much!").also { startQuest(p, QUEST); stage++ }
                21 -> playerl(FacialExpression.FRIENDLY, "Don't worry. I'll investigate.").also { stage++ }
                22 -> npcl(FacialExpression.NEUTRAL, "Thank you. You can use a rope to get into the rift, just attach it at the edge.").also { stage++ }
                23 -> playerl(FacialExpression.FRIENDLY, "No problem.").also { stage++ }
                24 -> npcl(FacialExpression.SAD, "Be careful.").also { stage = END_DIALOGUE }
                30 -> npcl(FacialExpression.ANGRY, "What?!?!").also { stage++ }
                31 -> playerl(FacialExpression.WORRIED, "Oops.").also { stage++ }
                32 -> npcl(FacialExpression.ANGRY, "How could you say such a thing? Get away from me!").also { stage = END_DIALOGUE }
            }
        }
    }

    fun branaLines(stage: Int): List<Pair<Int, String>> =
        if (stage >= 11) listOf(p("I think I've saved your son."), b("Please talk to him, make sure he's OK!"))
        else listOf(p("Are you ok?"), b("Please! You must help my son! He's beyond sense."), p("But how can I help?"),
            b("I take it you have travelled through the mental dilemmas of my son, as I have."), p("That's correct."),
            b("Now you must do what I cannot, conquer the physical dilemma!"), p("I will try."), b("Thank you stranger."))

    /** Human Tolna in his room, with his father; at the end all three go up to Launa. */
    fun tolnaHuman(onEnd: () -> Unit) = Talk(listOf(p("Tolna?"), t("Sorry? What happened?"),
        p("You've been trapped down here for years. I've come to rescue you on behalf of your parents."),
        t("Oh yeah. I was looking for the legacy of a civilisation that used to live down here."), b("Son!"),
        t("Father? Oh, I'm so sorry, can you ever forgive me?"), b("Don't worry, I'm just glad you're back to yourself. Are you OK?"),
        t("I'm fine, my memories are slowly returning. How's mother?"), b("She misses you dearly!"), t("Where is she?"),
        p("She's up at the surface waiting for you."),
        b("Thank you traveller, I'm glad my wife and I never gave up hope. We should return to her and tell her the good news."),
        t("Thank you so much. I truly owe you for your help."), p("I'm just glad I could help.")), onEnd)

    /** Tolna at the rift's entrance: the last of the quest, and his coins. */
    fun tolnaSurface(onEnd: (() -> Unit)?) = Talk(listOf(p("Hello Tolna."),
        ts("Hi. Thanks again for saving me, I'm so glad to be out of that horrible place. I was foolish to ignore my parents' warnings when I ran away that day. Luckily I've been able to patch things up with them so they've"),
        ts("returned home with peace of mind."), p("What exactly happened to you down there?"),
        ts("I managed to find the remnants of the ancient civilisation that the stories talked about. It seems people used to worship a god there years ago in numbers far greater than a simple cult following. Sadly there is little"),
        ts("remaining so I have nothing else to tell. As soon as I entered this area the ground swallowed me whole. I felt there was something watching, waiting. It's like there is some evil power under the ground that wanted me to"),
        ts("suffer. As if it got some sort of empowerment from it. At least what ever it is, it doesn't want to reveal itself to the world yet..."),
        p("At least we have a warning. Did you manage to retrieve anything?"), ts("Not really, just a few coins, which you're welcome to have."),
        p("Thanks. So what are you going to do now?"),
        ts("I've decided to keep open the rift. There is a part of it that is perfectly laid out for combat training and remnants of my subconscious remain in there. I want to show people the problems I have faced, so that they"),
        ts("may learn from them. You're welcome to go down there and practice fighting any time."), p("Thanks.")), onEnd)

    /** The exits of each room. */
    class LeaveRoom : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                0 -> options("Yes, I don't mind starting this room again.", "No, I'll finish this room first.", title = "Do you wish to leave?").also { stage++ }
                1 -> { end(); if (buttonID == 1) TolnasRift.leave(player!!) }
            }
        }
    }

    /** The weapon rack. */
    class WeaponRack : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                0 -> options("The Sword", "The Spear", "The Mace", "The Battleaxe", "Nothing", title = "Which weapon would you like to take?").also { stage++ }
                1 -> { end(); TolnasRift.takeFromRack(player!!, if (buttonID in 1..4) buttonID else 0) }
            }
        }
    }
}
