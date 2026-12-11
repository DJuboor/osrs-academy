package content.quest.sweptaway

import content.data.Quests
import content.quest.sweptaway.SweptAway.Companion.ATTR_BETTY_ASKED
import content.quest.sweptaway.SweptAway.Companion.ATTR_CRATES
import content.quest.sweptaway.SweptAway.Companion.ATTR_GUS
import content.quest.sweptaway.SweptAway.Companion.ATTR_HETTY_ASKED
import content.quest.sweptaway.SweptAway.Companion.ATTR_LOTTIE
import content.quest.sweptaway.SweptAway.Companion.ATTR_NEWT_GIVEN
import content.quest.sweptaway.SweptAway.Companion.ATTR_PICKED
import content.quest.sweptaway.SweptAway.Companion.BROOM
import content.quest.sweptaway.SweptAway.Companion.ENCHANTED
import content.quest.sweptaway.SweptAway.Companion.ENCHANT_AGGIE
import content.quest.sweptaway.SweptAway.Companion.ENCHANT_BETTY
import content.quest.sweptaway.SweptAway.Companion.ENCHANT_HETTY
import content.quest.sweptaway.SweptAway.Companion.LABELS
import content.quest.sweptaway.SweptAway.Companion.NEWT
import content.quest.sweptaway.SweptAway.Companion.OINTMENT
import content.quest.sweptaway.SweptAway.Companion.SLATE
import content.quest.sweptaway.SweptAway.Companion.STIR
import content.quest.sweptaway.SweptAway.Companion.STIRRED
import content.quest.sweptaway.SweptAway.Companion.WAND
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.tools.RandomFunction
import org.rs09.consts.Components

/*
 * Talk-to dialogues of Swept Away. Lines are the RuneScape wiki's quest transcript, kept word for word (its own
 * spelling included). Where the transcript has no line for a state (Maggie mid-quest, a lost broom, Aggie's reply
 * once Betty or Hetty is done, three of Gus's answers after a wrong labelling, Hetty without a newt), the line here
 * is written to match and the report lists it.
 */

private fun wheelsAndOxen(): Array<DialogueOption> = arrayOf(
    DialogueOption("wheels", "Your house appears to be on wheels."),
    DialogueOption("oxen", "So, about those oxen.")
)

class MaggieDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (SweptAway.stage(player)) {
                0 -> "welcome"
                ENCHANTED -> "good_news"
                STIR -> "stir"
                STIRRED -> "stirred"
                in SweptAway.STARTED until ENCHANTED -> "midway"
                else -> "after"
            })
        }

        label("welcome")
            npc(ChatAnim.HAPPY, "Welcome, traveller! What can I do for you, this fine day, cha?")
            options(
                DialogueOption("smells", "Oo, something smells rather ... interesting!", "Oo, something smells rather ... interesting around here."),
                DialogueOption("wheels_then_help", "Your house appears to be on wheels."),
                DialogueOption("oxen_then_help", "So, about those oxen."),
                title = "Choose an option:"
            )

        label("smells")
            npc(ChatAnim.HAPPY, "Cha! That would be the cauldron, that would. I'm brewing up a mean batch of good stuff, don'tcha know.")
            player(ChatAnim.ASKING, "What's that then?")
            npc(ChatAnim.HAPPY, "Oh, it'll be the most top-notch, bees-knees, sock-off-knockin' premium batcheroo you ever did see. But, such an extraordinary brew isn't easy to make, don'tchaknow. What it really needs is some sparkle – some pizzazz. Some of the old razzle-dazzle.")
            player(ChatAnim.ASKING, "Razzle-dazzle?")
            npc("Classic, old-school enchantment, that's what I'm talking about, cha! Without a bit of witchly charm, this slop will be about as useful as an axe made out of toadstools. Only thing is, ol' Babe over there has the sniffles, so I'm not sure I'm going to be able to finish it off. I don't want to leave her alone in this condition.")
            goto("help")

        label("wheels_then_help")
            npc(ChatAnim.LAUGH, "How observant you are, cha! Of course it's on wheels – how would I get around otherwise?")
            player(ChatAnim.ASKING, "Get around?")
            npc("Oh yes, I like to keep moving, don'tchaknow. There's nothing I hate more than being stuck in the same place for too long.")
            goto("help")

        label("oxen_then_help")
            npc(ChatAnim.SAD, "Yes, poor ol' Babe, cha. I hope she gets over her sniffles soon. After all, I could hardly ask her to pull this ol' caravan in the condition she's in, cha!")
            goto("help")

        label("help")
            options(
                DialogueOption("offer", "Is there any way I could help?"),
                DialogueOption("good_luck", "Well, good luck with that."),
                DialogueOption("witch", "But aren't you a witch?")
            )

        label("offer")
            options(
                DialogueOption("accept", "Accept quest", skipPlayer = true),
                DialogueOption("good_luck", "Not right now", "Well, good luck with that.", skipPlayer = true),
                title = "Swept Away"
            )

        label("good_luck")
            player("Well, good luck with that.")
            npc("Thanks, cha.")

        label("witch")
            npc(ChatAnim.HAPPY, "That I am, cha! However, a brew this goods needs the help of at least three experienced witches, not including the cook.")
            goto("help")

        label("accept")
            npc(ChatAnim.HAPPY, "Why yes, come to think of it, there is something you could do, cha. Really, the only thing left to finish off this old brewerooni is to give it a stir with an enchanted broomstick. Adds a bit of flavour and spark, don'tchaknow. So it happens, I have a broom right here!")
            player(ChatAnim.ASKING, "Well, what's the problem then?")
            npc("Well, the broom hasn't been properly enchanted, that's what. Good stuff like this will only come out when there are several witches involved. Hetty, Betty, and Aggie are the perfect ladies for the job. We've worked together before and, if you can get them to work their magic on this ol' broom of mine, we'll have a cauldron fill o' something quite spectacular when all is said and done. If I game you my broom, could you take it to Hetty in Rimmington, Betty in Port Sarim, and Aggie in Draynor, and ask each of them to enchant it for me? In return, I'd be more than willing to share the good stuff all around!")
            goto("accept_options")

        label("accept_options")
            options(
                DialogueOption("sure", "Sure, I can do that for you."),
                DialogueOption("brewing", "What actually are you brewing?"),
                DialogueOption("short", "Sorry, I'm a bit short of time right now.")
            )

        label("sure")
            exec { player, _ ->
                if (!startQuest(player, Quests.SWEPT_AWAY)) { loadLabel(player, "end"); return@exec }
                addItemOrDrop(player, BROOM)
            }
            npc(ChatAnim.HAPPY, "Excellent. Here's my broom then, cha. Hurry back once that's enchanted, won't you?")
            player("Of course.")

        label("brewing")
            npc(ChatAnim.HAPPY, "Didn't I tell you? I'm only brewing the best of the best of the most spectacular of brewifications, cha!")
            player(ChatAnim.ASKING, "But what does it do?")
            npc(ChatAnim.AMAZED, "Do? Ye blazes, man! There's not time in the day to describe the glory of the good stuff! So are you in or not? Can I count on you to get my broom enchanted so that we can finish this thing off?")
            goto("accept_options")

        label("short")
            npc(ChatAnim.SAD, "Shame, cha. Well, you know where to find me if you change your mind.")

        // While the broom is out with the witches (no transcript: written to match)
        label("midway")
            npc(ChatAnim.HAPPY, "Welcome, traveller! What can I do for you, this fine day, cha?")
            options(
                DialogueOption("lost_broom", "I've lost your broom.", optionIf = { p, _ -> !SweptAway.hasBroom(p) }),
                DialogueOption("how_goes", "About your broom...", optionIf = { p, _ -> SweptAway.hasBroom(p) }),
                *wheelsAndOxen()
            )

        label("how_goes")
            npc(ChatAnim.ASKING, "Cha! Has it been enchanted yet? Hetty in Rimmington, Betty in Port Sarim and Aggie in Draynor, don'tchaknow. Hurry back once it is, won't you?")

        label("lost_broom")
            exec { player, _ -> addItemOrDrop(player, BROOM) }
            npc(ChatAnim.HAPPY, "Lost it? Cha, no matter – I always keep a spare broom about the caravan. Here, take this one, and mind you don't lose it this time!")

        label("wheels")
            npc(ChatAnim.LAUGH, "How observant you are, cha! Of course it's on wheels – how would I get around otherwise?")
            player(ChatAnim.ASKING, "Get around?")
            npc("Oh yes, I like to keep moving, don'tchaknow. There's nothing I hate more than being stuck in the same place for too long.")

        label("oxen")
            npc(ChatAnim.SAD, "Yes, poor ol' Babe, cha. I hope she gets over her sniffles soon. After all, I could hardly ask her to pull this ol' caravan in the condition she's in, cha!")

        label("good_news")
            exec { player, _ -> if (!SweptAway.hasBroom(player)) loadLabel(player, "midway") }
            player(ChatAnim.HAPPY, "I have good news for you.")
            npc(ChatAnim.AMAZED, "Cha, and how! What's that crackle in the air and that smile on your face then?")
            player(ChatAnim.HAPPY, "I've visited Betty in Port Sarim, Hetty in Rimmington, and Aggie in Draynor and they've all enchanted the broomstick for us.")
            npc(ChatAnim.HAPPY, "Aye, you say? Brilliant! Oh, I can't tell you how grateful I am. You're in for a treat, you are – it you'd just do one more little thing for me.")
            player(ChatAnim.ASKING, "What's that, then?")
            npc("To finish the good stuff off, we just need to give it a good ol' stir with that broomstick there. It'll come out all the better if you do it, since you're the one who had it enchanted. Could you stir the good stuff in that cauldron for me? Pretty please with sweeties on top?")
            options(
                DialogueOption("of_course", "Of course I could."),
                DialogueOption("wont", "Well, I could, but I won't right now.")
            )

        label("of_course")
            exec { player, _ -> SweptAway.setStage(player, STIR) }
            npc(ChatAnim.HAPPY, "Brill! Just a quick stir or two with the broom should be all it needs.")
            player("Sounds easy enough.")

        label("wont")
            npc(ChatAnim.ANNOYED, "Cha and nonsense! You're a strange one, you are.")

        label("stir")
            exec { player, _ -> if (!SweptAway.hasBroom(player)) loadLabel(player, "midway") }
            npc(ChatAnim.HAPPY, "Brill! Just a quick stir or two with the broom should be all it needs.")

        label("stirred")
            npc(ChatAnim.HAPPY, "Welcome, traveller! What can I do for you, this fine day, cha?")
            options(DialogueOption("goulash", "I've stirred the cauldron for you.", skipPlayer = true), *wheelsAndOxen())

        label("goulash")
            player(ChatAnim.HAPPY, "I stirred the cauldron for you – that stuff has a kick to it.")
            npc(ChatAnim.HAPPY, "I should think so, cha! With all that added spice, that ought to be one spicy goulash. Would you like to try some?")
            player(ChatAnim.AMAZED, "Wait, what? Goulash? I thought you were brewing some amazingly magical witchly potion.")
            npc(ChatAnim.HAPPY, "Well, what witch doesn't love goulash, I ask you? What could be more witchly than a big ol' cauldron full of spicy yumminess?")
            player(ChatAnim.ANNOYED, "But what about all that effort I went to enchant that broom?")
            npc(ChatAnim.HAPPY, "Cha! Well, you don't think spicing something this good is easy, do you? Look, I'm so grateful for your help. Why don't you help yourself to 10 bowlfuls? Just dip a bowl in the cauldron and help yourself – but hang on to your hat. That stuff's magic, after all. Not to blow my own horn, but one bowl can improve almost any aspect of your life! Here's a bowl you can use. You can also keep my broom, if you'd like. Now that we've used it to infuse the brew with some good ol' spice, it's not much use to me. You can't do much but sweep with it at the moment, but there are other witches out there who would be happy to enchant it for you, if you're interested.")
            exec { player, _ -> finishQuest(player, Quests.SWEPT_AWAY) }

        label("after")
            npc(ChatAnim.HAPPY, "Welcome, traveller! What can I do for you, this fine day, cha?")
            options(
                DialogueOption("lost_broom", "I've lost your broom.", optionIf = { p, _ -> !hasAnItem(p, BROOM).exists() }),
                *wheelsAndOxen()
            )
    }
}

/** Aggie in her house in Draynor (922), answering through [SweptAway.answer]. */
class AggieDraynorDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("What can I help you with?")
        options(
            DialogueOption("brooms", "Talk about Swept Away", "Could we talk about brooms?"),
            DialogueOption("other", "Talk about something else", skipPlayer = true)
        )

        label("other")
            exec { player, npc -> SweptAway.ownDialogue(player, npc) }

        label("brooms")
            exec { player, _ -> if (SweptAway.enchanted(player, ENCHANT_AGGIE)) loadLabel(player, "after") }
            npc("Of course. What can I do for you?")
            player("Maggie has asked me to help her enchant her broom. She needs it to finish a potion that she's brewing. I was wondering if you could help me out.")
            npc(ChatAnim.HAPPY, "Of course; Maggie's an old friend and we go back quite a way. Now, in order to enchant the broom, we'll need a bit of space and privacy. There's a little clearing us witches sometimes use. Would you like me to teleport you there so that we can get started?")
            options(
                DialogueOption("go", "Yes, I'm ready to go now."),
                DialogueOption("wait", "No. I'd like to wait a bit.")
            )

        label("go")
            exec { player, _ -> if (!SweptAway.hasBroom(player)) loadLabel(player, "no_broom") }
            npc(ChatAnim.HAPPY, "Okay, hold on to your hat!")
            exec { player, _ -> SweptAwayListeners.enterClearing(player) }

        label("no_broom")
            npc(ChatAnim.ASKING, "But where's Maggie's broom, dearie? I can't enchant a broom you haven't brought. Go and ask Maggie for it.")

        label("wait")
            npc("Okay, just let me know when you're ready to go.")

        label("after")
            npc(ChatAnim.HAPPY, "Of course. How goes the enchanting of Maggie's broom?")
            exec { player, _ ->
                val betty = SweptAway.enchanted(player, ENCHANT_BETTY); val hetty = SweptAway.enchanted(player, ENCHANT_HETTY)
                loadLabel(player, when { !betty && !hetty -> "need_both"; !betty -> "need_betty"; !hetty -> "need_hetty"; else -> "need_none" })
            }

        label("need_both")
            player("Not bad, but I still need to get it enchanted by Betty and Hetty.")
            goto("get_on")
        label("need_betty")
            player("Not bad, but I still need to get it enchanted by Betty.")
            goto("get_on")
        label("need_hetty")
            player("Not bad, but I still need to get it enchanted by Hetty.")
            goto("get_on")
        label("need_none")
            player(ChatAnim.HAPPY, "Very well! Betty and Hetty have enchanted it too, so I'm taking it back to Maggie.")
            goto("get_on")

        label("get_on")
            npc("Ah, right. I'll let you get on with that then. Maggie can get quite impatient when it comes to her concoctions.")
    }
}

/** Aggie in the witches' clearing (8207). */
class AggieClearingDialogue(private val start: String? = null) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, start ?: if (SweptAway.enchanted(player, ENCHANT_AGGIE)) "after_menu" else "getting_on")
        }

        label("arrive")
            goto("woah")

        label("woah")
            player(ChatAnim.AMAZED, "Woah! Where are we and what are are we doing here?")
            npc("Oh, this is just a little place that some of us witches use on occasion. It's rather convenient for the occasional ritual or spell. Not only is it infused with a bit of magical pizzazz, but it's out of the way enough that we don't get a lot of unnecessary interruptions.")
            player(ChatAnim.ASKING, "Ah, right. Which leaves the quest of what we're doing here?")
            npc("You want that broom of yours enchanted, right?")
            player("Right.")
            npc("Well, the best way to enchant that hunk of dead wood is to harness the power latent in the magical symbol here. Do you see that pattern of 16 lines drawn out of sand on the ground?")
            player("How could I miss it?")
            npc("In order to enchant the broom, you need to sweep away 4 of those 16 lines, such that you leave only 4 small triangles on the ground – and nothing else. If you run into any trouble, let me know and I'll reconfigure the original pattern for you. I can also teleport you back to Draynor when you're ready to leave.")
            player("Okay, thanks. I'll give it a try.")

        label("getting_on")
            npc(ChatAnim.ASKING, "How are you getting on?")
            options(
                DialogueOption("woah", "Where are we?", skipPlayer = true),
                DialogueOption("remind", "Could you remind me what I'm meant to be doing?"),
                DialogueOption("restore", "Could you return it to the original sand pattern, please?", skipPlayer = true),
                DialogueOption("go_back", "I'd like to go back to Draynor please.", skipPlayer = true),
                DialogueOption("fine", "Fine, thanks.")
            )

        label("remind")
            npc("Of course! See those lines of sand on the ground?")
            player("Yes.")
            npc("There is a lot of magic stored up in these sorts of magical symbols.")
            npc("To activate it, you need to sweep away 4 of those 16 lines, such that you leave only 4 small triangles on the ground - and no extra lines or shapes.")
            npc("Once you do that, you should be able to feel a bit of a fizzle as the enchantment infuses the broom.")
            player("Okay, thanks.")

        label("restore")
            exec { player, _ -> if ((SweptAwayListeners.run(player)?.swept?.size ?: 0) == 0) loadLabel(player, "already") }
            player("Could you return it to the original sand pattern, please?")
            npc("Of course. Give me just a moment.")
            exec { player, _ -> SweptAwayListeners.run(player)?.let { SweptAwayListeners.layPattern(it) } }

        label("already")
            npc("The symbol is already in its original configuration - you're good to start sweeping whenever you're ready.")

        label("go_back")
            npc(ChatAnim.HAPPY, "Sure thing! Just hold on to your hat and you'll be back in Draynor before you can wiggle your nose.")
            exec { player, _ -> SweptAwayListeners.leaveClearing(player, true) }

        label("fine")
            // the transcript's whole answer is the player's own line

        label("wrong")
            npc(ChatAnim.THINKING, "Hmm, that doesn't look quite right. To enchant the broom, you need to sweep away 4 lines to make a pattern of 4 small triangles - and no extra lines or shapes.")
            npc(ChatAnim.ASKING, "Would you like me to lay out the sand lines so that you can try again?")
            options(
                DialogueOption("relay", "Yes, please.", skipPlayer = true),
                DialogueOption("no_relay", "No, thank you.")
            )

        label("relay")
            npc("Okay, just one moment.")
            exec { player, _ -> SweptAwayListeners.run(player)?.let { SweptAwayListeners.layPattern(it) } }

        label("no_relay")
            npc("All right. If you change your mind, just let me know.")

        label("too_many")
            npc("You've already swept away four lines. Come talk to me and I'll set the sand pattern up for you again.")

        label("solved")
            player(ChatAnim.AMAZED, "Woah, I felt that down to my toes!")
            npc(ChatAnim.HAPPY, "You did it! The enchantment form the sand pattern has infused Maggie's broom. There's nothing more to do here howl come have a chat when you're ready and I'll take you back to Draynor with me.")
            player(ChatAnim.AMAZED, "Wow that was impressive.")
            npc("Yes, there is a lot of power in these types of magical symbols.")
            goto("after_menu")

        label("after_menu")
            options(
                DialogueOption("anything", "Is there anything else that needs to be done?", "Is there anything else that needs to be done here?"),
                DialogueOption("woah", "Where are we?", skipPlayer = true),
                DialogueOption("go_back", "I'd like to go back to Draynor please.")
            )

        label("anything")
            npc("No. The magic from the sand pattern has infused the broom, so we're ready to go back to Draynor.")
            npc(ChatAnim.ASKING, "Would you like me to take you back now?")
            options(
                DialogueOption("go_back", "I'd like to go back to Draynor, please.", "I'd like to go back to Draynor please."),
                DialogueOption("stay", "No, I'd like to wait a bit.")
            )

        label("stay")
            npc("Okay, just let me know when you're ready to go.")
    }
}

/** Betty in her emporium (583), answering through [SweptAway.answer] until she has enchanted the broom. */
class BettySweptDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("swept", "Talk to Betty about Swept Away.", skipPlayer = true),
            DialogueOption("shop", "Talk to Betty about her shop.", skipPlayer = true)
        )

        label("shop")
            exec { player, npc -> SweptAway.ownDialogue(player, npc) }

        label("swept")
            exec { player, _ -> if (inInventory(player, WAND)) loadLabel(player, "wand") }
            player("I was wondering if you could help me out with an enchantment.")
            npc(ChatAnim.ASKING, "I suppose that depends on what sort of enchantment you're looking for.")
            player("Well. Maggie needs her broom enchanted so that she can finish the stuff she's brewing in her cauldron.")
            npc(ChatAnim.HAPPY, "Ah, I see! She's brewing again, is she? Well, I'd be happy to help – Maggie always comes up with the most amazing brews.")
            player(ChatAnim.HAPPY, "Wonderful! Thank you so much.")
            npc("Now, Maggie always likes things on the spicy sidel so, what I really need for this sort of enchantment is my wand. I keep it down in the cellar in a locked chest. If you could retrieve the wand and bring it to me, I'd be happy to enchant Maggie's broom for you. There's just one little problem.")
            player(ChatAnim.ASKING, "What's that?")
            npc("You see, my chest is locked by highly magical means. I'd explain it to you in detail, but I haven't the time. You'll find my apprentice, Lottie, downstairs – just pop down the trapdoor over there and tell her I sent you. She'll be happy to explain everything.")
            exec { player, _ -> setAttribute(player, ATTR_BETTY_ASKED, true) }
            player("Okay, thanks.")

        label("wand")
            exec { player, _ -> if (!SweptAway.hasBroom(player)) loadLabel(player, "no_broom") }
            player(ChatAnim.HAPPY, "I've got your wand for you.")
            exec { player, _ ->
                if (!removeItem(player, WAND)) { loadLabel(player, "end"); return@exec }
                SweptAway.enchant(player, ENCHANT_BETTY)
            }
            npc(ChatAnim.HAPPY, "Excellent! Let me just enchant that broom for you, then. There you go! I'm sure that's just the spice that Maggie's looking for.")
            player(ChatAnim.HAPPY, "Many thanks.")

        label("no_broom")
            player(ChatAnim.HAPPY, "I've got your wand for you.")
            npc(ChatAnim.ASKING, "Lovely, dear, but where's Maggie's broom? Bring it along and I'll enchant it for you.")
    }
}

/** Lottie in Betty's cellar (8206). */
class LottieDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                SweptAwayListeners.menagerieSolved(player) -> "solved"
                getAttribute(player, ATTR_LOTTIE, false) -> "again"
                else -> "first"
            })
        }

        label("first")
            npc(ChatAnim.ANNOYED, "So, what do you want then?")
            options(
                DialogueOption("who", "Who are you and what are you doing in Betty's basement?"),
                DialogueOption("bettysent", "I need to retrieve Betty's wand.", skipPlayer = true,
                    optionIf = { p, _ -> getAttribute(p, ATTR_BETTY_ASKED, false) && !SweptAway.enchanted(p, ENCHANT_BETTY) }),
                DialogueOption("place", "What is this place?"),
                DialogueOption("rude", "No need to be rude!")
            )

        label("who")
            npc("My name is Lottie and it should be rather obvious what I'm doing here.")
            options(
                DialogueOption("cleaning", "Are you the cleaning lady?"),
                DialogueOption("wise", "Are you a wise and powerful witch, here to show Betty the ropes?")
            )

        label("cleaning")
            npc(ChatAnim.ANGRY, "I most certain am not! I'm learning the ways of witchcraft from Betty. If you knew anything at all, you'd be able to tell from my witchly deportment, and aura of mysticism and enchantment that radiates from my every pore.")
            player(ChatAnim.ASKING, "Aura of ... what now?")
            npc("Mysticism and enchantment. My brilliance permeates the room, I'm sure.")
            player(ChatAnim.ASKING, "So, if you're so amazing, why are you still a witch-in-training and not a fully-fledged witch in your own right?")
            npc("A mere formality, I'm sure. I think it's something to do with the minimum age at which one can apply for one's witching license.")
            player("Ah, of course.")

        label("wise")
            npc(ChatAnim.HAPPY, "Oh, is my witchly prowess that obvious? How flattering. In actuality, it is I who is the apprentice, but I'm sure it is only a matter of time before I'm a fully licensed witch.")

        label("place")
            npc(ChatAnim.ROLLING_EYES, "Well, if you'd use your eyes, you could tell it is – I know this is going to be difficult to believe – A basement.")
            player(ChatAnim.ANNOYED, "Oh, very helpful. I can see it's a basement, but what are these cages doing down here?")
            npc("I see you don't know your witchcraft very well. This is Betty's menagerie. Many witches keep some creatures on hand for their spells and incantations. Not to mention the company.")

        label("rude")
            npc(ChatAnim.HALF_GUILTY, "Sorry, it's just that I'm very busy. I've lots of studying to do and all of these creatures to look after. It's not easy to keep track of everything and make casual conversation as well.")

        label("bettysent")
            player("Betty sent me here to fetch her wand, but said there might be a small complication?")
            npc("I'll say there are complications! Betty has a penchant for intricacy. You're not going to be able to get that wand until you get that chest open.")
            player(ChatAnim.ASKING, "That sounds simple enough; what's so complicated about opening a little chest?")
            npc("Well, the chest in which Betty stores her wand is magically sealed. I won't confuse you with the details right now, but here's the deal: The chest is simply not going to open until order has been restored to Betty's menagerie.")
            player(ChatAnim.ASKING, "What do you mean? What menagerie?")
            npc("Well, if you look around, you'll see that there are six separate chambers, each of which is designed to house a little critter. Each creature has an enclosure that has been made especially for it, but, at the moment, several of them are out of place.")
            player(ChatAnim.ASKING, "So, what you're saying is that we need to put each creature in its proper enclosure in order to open the chest?")
            npc("Exactly. Now I should warn you – these are very sensitive creatures and they really don't like each other.")
            player(ChatAnim.ASKING, "What does that have to do with anything?")
            exec { player, _ ->
                setAttribute(player, ATTR_LOTTIE, true)
                if (!hasAnItem(player, SLATE).exists()) addItemOrDrop(player, SLATE)
            }
            npc("Two things. First, you can't carry more than one creature at a time. Second, you can't carry a creature through the door of a chamber which contains another creature. You'll have to move the creatures one by one. You can use the holding pen in this room to help shift them all into the right position. One more thing I should mention, you shouldn't have to move the bat and the snail at all – they're already exactly where they need to be. Now, if you have any questions or want me to put the creatures back to the arrangement they're in now, just let me know. Here is a magic slate. It always shows an overview of exactly who is where. You can use it for reference, if you like. It's not necessary, but I find it helpful.")
            player("Okay, thanks.")

        label("again")
            exec { player, _ -> if (!hasAnItem(player, SLATE).exists()) addItemOrDrop(player, SLATE) }
            npc(ChatAnim.ASKING, "Hello. How goes the task of returning the creatures to their proper places?")
            options(
                DialogueOption("who", "Who are you and what are you doing in Betty's basement?"),
                DialogueOption("remind", "Could you remind me what I should be doing?"),
                DialogueOption("chest", "What do these animals have to do with opening that chest?"),
                DialogueOption("restore", "Could you return the creatures to their original arrangement?"),
                DialogueOption("fine", "I'm fine, thanks.")
            )

        label("remind")
            npc(ChatAnim.ROLLING_EYES, "Of course I can, though you really ought to learn to pay attention more closely.")
            npc("In order to open the chest that contains Betty's wand, you need to sort out the creatures in Betty's menagerie.")
            npc("Each creature has its own pen. All you need to do is move each creature into its own pen.")
            player(ChatAnim.ASKING, "Can't you do that for me?")
            npc(ChatAnim.ANNOYED, "No. Now, pay attention.")
            npc("These are very sensitive creatures. You absolutely cannot take a creature into a chamber where there's another creature.")
            npc("You can't even take a creature through the door if the chamber you are trying to enter is occupied.")
            npc("Nor can you hold more than one creature at a time. You need to move them one by one into empty pens.")
            npc("You can use the temporary holding pen in this room to help shuffle the little guys around.")
            npc("Remember, you shouldn't need to move the bat and the snail at all.")
            npc("If you get stuck and want me to return the creatures to their original configuration, just let me know.")
            player("Okay, sounds good. Thanks.")

        label("chest")
            npc("Well, it's extremely complicated. I'm not sure you'd be able to understand it.")
            player("Try me.")
            npc("Well, once you've moved each creature into the correct pen, the room's energy density will be configured in such a way that you'll be able to open the chest.")
            player(ChatAnim.ASKING, "Energy density?")
            npc("Yes, the amount of magical energy stored in this basement, per unit volume. Don't worry about the details - it's a witching thing, and it's very technical indeed.")
            options(
                DialogueOption("obvious", "Oh, of course!", "Oh, of course. How obvious! Why didn't I think of that?"),
                DialogueOption("far_fetched", "That sounds a little far-fetched.", "That sounds a little far-fetched, actually.")
            )

        label("obvious")
            npc(ChatAnim.HAPPY, "Well, not everyone can be as clever as I am.")

        label("far_fetched")
            npc("Well, we are witches, after all. Being far-fetched is kinda what we do for a living.")
            player("Oh, I see.")

        label("restore")
            exec { player, _ ->
                if (SweptAwayListeners.pens(player).contentEquals(SweptAwayListeners.INITIAL) && SweptAwayListeners.carried(player) == 0) loadLabel(player, "unmoved")
            }
            npc("Of course! Give me just a second.")
            exec { player, _ ->
                lock(player, 4)
                openOverlay(player, Components.FADE_TO_BLACK_120)
                runTask(player, 3) {
                    SweptAwayListeners.resetMenagerie(player)
                    openOverlay(player, Components.FADE_FROM_BLACK_170)
                }
            }
            npc("There you go.")
            player("Thanks.")

        label("unmoved")
            npc("They're exactly how they were when you first came downstairs!")

        label("fine")
            npc("Good, good.")

        label("solved")
            npc(ChatAnim.HAPPY, "Well done! You've got all the creatures in their proper pens. Did you ever get that broom of yours enchanted by Betty?")
            player("Not quite yet.")
            npc("Well, good luck with all of that.")
    }
}

/** Hetty in Rimmington (307), answering through [SweptAway.answer] until her ointment is made. */
class HettySweptDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                getAttribute(player, ATTR_NEWT_GIVEN, false) -> "again"
                getAttribute(player, ATTR_HETTY_ASKED, false) -> "newt"
                else -> "ask"
            })
        }

        label("ask")
            player("Hello there. Maggie sent me to ask for your help in enchanting her broom.")
            npc(ChatAnim.HAPPY, "Ah, brewing up a cauldron of her infamous 'good stuff' is she? Well of course I'll help. I think this calls for one of my specialties: my famous theurgical broom ointment. Now, I can provide you with the ointment; all you'll need to do is apply the ointment to the broom.")
            player(ChatAnim.HAPPY, "Excellent!")
            npc("But, first, I'll need a newt.")
            player(ChatAnim.ASKING, "A newt?")
            exec { player, _ -> setAttribute(player, ATTR_HETTY_ASKED, true) }
            npc("Yes, a newt. Now, if you'll just pop down to my cellar, through that trapdoor out back, I've just had a recent delivery of newts and toads. The delivery ghoul is still here – I can't think what could be taking him so long. In any case, once the crates are unloaded, just bring me a newt from the newt crate and I'll set you up with the ointment.")
            player("Okay, will do.")

        label("newt")
            npc(ChatAnim.ASKING, "Have you managed to get that newt yet?")
            exec { player, _ -> loadLabel(player, if (inInventory(player, NEWT)) "has_newt" else "no_newt") }

        label("has_newt")
            player(ChatAnim.HAPPY, "Yes, it's right here.")
            exec { player, _ ->
                if (!removeItem(player, NEWT)) { loadLabel(player, "end"); return@exec }
                setAttribute(player, ATTR_NEWT_GIVEN, true)
                addItemOrDrop(player, OINTMENT)
            }
            npc(ChatAnim.HAPPY, "Excellent. I'll just take it and add a little newt slime to the ointment. That should do it. Just rub this ointment on the broom; that should suit Maggie's purposes.")
            player(ChatAnim.HAPPY, "Wonderful, thanks.")

        label("no_newt")
            player("Not yet.")

        label("again")
            exec { player, _ -> addItemOrDrop(player, OINTMENT) }
            npc(ChatAnim.ANNOYED, "Lost my ointment already, have you? Here's some more. Just rub it on the broom this time; that should suit Maggie's purposes.")
    }
}

/** Gus the delivery ghoul in Hetty's cellar (8205). */
class GusDialogue(private val start: String? = null) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, start ?: when (getAttribute(player, ATTR_GUS, 0)) {
                2 -> "thanks"
                1 -> "menu"
                else -> if (SweptAway.active(player) && !SweptAway.enchanted(player, ENCHANT_HETTY)) "intro" else "idle"
            })
        }

        label("idle")
            npc("I make deliveries for Numinous Witchery Supplies Ltd.")

        label("intro")
            player("Hello. Are you the delivery, um, ghoul? Hetty told me that you could give me a newt for her potion.")
            npc("Yes, but I'd prefer it if you called me Gus. I make deliveries for Numinous Witchery Supplies Ltd. If it's a newt you're after, you can have one from one of these crates ... but there's a problem.")
            player(ChatAnim.ASKING, "What kind of problem?")
            npc(ChatAnim.WORRIED, "A newty, toady sort of problem, I'm afraid. You see, the labels on the crates have somehow got mixed up. One of these crates contains just newts. One contains just toads. One contains a mixture of newts and toads. The problem is, I've put the wrong label on ALL three crates! I can't remember which crate contains newts, toads, or both newts and toads.")
            player(ChatAnim.WORRIED, "Oh dear, that certain sounds like quite a problem.")
            npc(ChatAnim.WORRIED, "Indeed! Please don't tell Ms Hetty or I'll be tomorrow's soup. The other problem is that I can't look in the crates myself. You see, I have a terrible fear of newts. You will work out which box contains toads, which 1 contains newts, and which 1 has both? If you could sort out the labels, I'd be happy to give you a newt to take to Ms Hetty. Is it a deal?")
            goto("deal_options")

        label("deal_options")
            options(
                DialogueOption("deal", "It's a deal"),
                DialogueOption("cant", "Can't you just let me take a newt now?"),
                DialogueOption("sorry", "Sorry, you're on your own.")
            )

        label("deal")
            npc(ChatAnim.HAPPY, "Excellent! I'm so relieved.")
            player(ChatAnim.ASKING, "So what do we need to do to sort out these crates, then?")
            npc("Well, here's the problem. We need to figure out what is in each crate. All we know is that I've put the wrong label on EACH and EVERY crate. So, not one crate has the correct label on it.")
            player("That sounds easy enough; I'll just have a look in each crate and –")
            npc(ChatAnim.AFRAID, "No, no, no! You can't do that! We can't disturb them! Don't you know anything about magical frogs and newts? Also, we cannot waste too much stock: Ms Hetty will find out if we start taking newts and frogs out of crates as we please.")
            player(ChatAnim.ASKING, "So what do you suggest?")
            exec { player, _ ->
                setAttribute(player, ATTR_GUS, 1)
                setAttribute(player, ATTR_CRATES, RandomFunction.random(0, 2))
                setAttribute(player, ATTR_PICKED, -1)
                for (l in LABELS) if (!inInventory(player, l)) addItemOrDrop(player, l)
            }
            npc("Well, when I was cramming for my crate delivery certification exam, I remember reading about situations like this. A person can figure out exactly what is in all 3 crates by only take out ONE item from ONE crate. The problem is, I can't remember how to figure it out. I'm pretty sure the key is in what I said earlier: that EACH and EVERY crate has a wrong label on it. Here are 3 labels that you can paste on the crates. If you lose your labels or want me to put things back the way they were, just let me know.")
            player("Thanks, Gus.")

        label("cant")
            npc("No. I'm afraid that these newts and toads are the property of Numinous Magical Supplies Ltd up until the time that they have been properly delivered. So, what do you say? Will you help me in return for a newt that you can take to Ms Hetty?")
            goto("deal_options")

        label("sorry")
            npc(ChatAnim.ANNOYED, "Hmmph. Well, I wish you the best of luck finding a quality newt somewhere else!")

        label("menu")
            npc(ChatAnim.ASKING, "You haven't finished labelling the crates. What's wrong?")
            options(
                DialogueOption("remind", "Can you remind me what I need to do?", "Excuse me, Gus, but can you remind me what I need to do?"),
                DialogueOption("so_far", "Can you remind me what I've done so far?"),
                DialogueOption("put_back", "Can you put everything back to how it was originally?", "Can you put everything back to how it was originally? I've confused myself.")
            )

        label("remind")
            npc("Well, you see, the labels on these crates have somehow become confused. I've put the wrong label on EACH and EVERY crate.")
            npc("I don't really know how it happened; all of us delivery ghouls receive top-notch training in everything that has to do with labels and crates.")
            player(ChatAnim.ANNOYED, "Yes, yes. Never mind what went wrong; how do we fix it?")
            npc("Each crate has the wrong label on it. You need to put the correct labels on each crate.")
            npc("Before you start, you can pick one creature out of any crate of your choice.")
            npc("If you pick wisely, you should be able to figure out exactly what is in ALL of the crates, using only that information.")
            player("Ah, yes, that was it.")

        label("so_far")
            exec { player, _ ->
                val p = getAttribute(player, ATTR_PICKED, -1)
                if (p >= 0) loadLabel(player, "picked_${p / 4}_${p % 4}")
            }
            npc("Absolutely nothing! The crates are labelled exactly how they were before you showed up.")
            npc("You can get started by picking out a creature from one of the crates.")

        label("picked_0_1")
            npc("Of course. You've picked a newt from the western-most crate.")
        label("picked_0_2")
            npc("Of course. You've picked a toad from the western-most crate.")
        label("picked_1_1")
            npc("Of course. You've picked a newt from the middle crate.")
        label("picked_1_2")
            npc("Of course. You've picked a toad from the middle crate.")
        label("picked_2_1")
            npc("Of course. You've picked a newt from the eastern-most crate.")
        label("picked_2_2")
            npc("Of course. You've picked a toad from the eastern-most crate.")

        label("put_back")
            npc(ChatAnim.ANNOYED, "Confounded newts - I share your frustration!")
            npc("I think I can get everything back to how it was, but you'll need to give me any labels you have left and we'll have to start from the beginning.")
            npc(ChatAnim.ASKING, "Do you want me to put everything back to how it was for you?")
            goto("reset_options")

        label("reset_options")
            options(
                DialogueOption("reset", "Yes, please."),
                DialogueOption("spirit", "No, I think I can solve this.")
            )

        label("reset")
            npc("Okay, give me a second.")
            exec { player, _ -> SweptAwayListeners.resetCrates(player) }

        label("spirit")
            npc(ChatAnim.HAPPY, "That's the spirit.")

        label("wrong")
            npc(ChatAnim.WORRIED, "I see you've put new labels on all the crates. Oh, newts! This is so confusing, but I think something is wrong with the labelling.")
            npc(ChatAnim.ASKING, "Please can you give it another go? Do you want me to put everything back to how it was for you?")
            options(
                DialogueOption("reset", "Yes, please."),
                DialogueOption("spirit", "No, I think I can solve this."),
                DialogueOption("whats_wrong", "What's wrong with the way I did it?"),
                DialogueOption("but_gus", "But, Gus...")
            )

        label("whats_wrong")
            npc(ChatAnim.THINKING, "I can't rightly say which, but at least one of those crates still has the wrong label. Remember: I put the wrong label on EACH and EVERY crate to begin with.")

        label("but_gus")
            npc(ChatAnim.WORRIED, "No buts, please! Ms Hetty will be wanting her newt, and I'll be tomorrow's soup.")

        label("solved")
            npc(ChatAnim.HAPPY, "Hurray! I do believe that you've labeled the crates correctly! Ms Hetty will be so pleased. Now, you need a newt right? Feel free to take one from the newts-only crate – the others aren't appropriate for ointments and potions.")

        label("thanks")
            npc(ChatAnim.HAPPY, "Thank you so much for sorting out those labels for me! I would have been here for weeks trying to sort out that mess.")
            player("You're very welcome. Now that those crates are sorted, could I please have a newt to bring to Hetty?")
            npc("Of course. Just take one from the crate containing newts only.")
            player("Okay, thanks.")
    }
}
