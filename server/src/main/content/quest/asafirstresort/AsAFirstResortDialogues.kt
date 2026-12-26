package content.quest.asafirstresort

import content.quest.asafirstresort.AsAFirstResort.Companion.ATTR_BALNEA
import content.quest.asafirstresort.AsAFirstResort.Companion.BALNEA_JOB
import content.quest.asafirstresort.AsAFirstResort.Companion.BUGS_CLEARED
import content.quest.asafirstresort.AsAFirstResort.Companion.BUGS_REPORTED
import content.quest.asafirstresort.AsAFirstResort.Companion.CHOMPIES_ASKED
import content.quest.asafirstresort.AsAFirstResort.Companion.CHOMPIES_ON
import content.quest.asafirstresort.AsAFirstResort.Companion.COMPLETE
import content.quest.asafirstresort.AsAFirstResort.Companion.FEATHERS_ASKED
import content.quest.asafirstresort.AsAFirstResort.Companion.FEATHERS_GIVEN
import content.quest.asafirstresort.AsAFirstResort.Companion.FIRE_LIT
import content.quest.asafirstresort.AsAFirstResort.Companion.HOTEL
import content.quest.asafirstresort.AsAFirstResort.Companion.LOGS_ASKED
import content.quest.asafirstresort.AsAFirstResort.Companion.LOGS_LAID
import content.quest.asafirstresort.AsAFirstResort.Companion.MISCHIEF
import content.quest.asafirstresort.AsAFirstResort.Companion.PESTS
import content.quest.asafirstresort.AsAFirstResort.Companion.PESTS_CLEARED
import content.quest.asafirstresort.AsAFirstResort.Companion.SALON
import content.quest.asafirstresort.AsAFirstResort.Companion.SALON_ASKED
import content.quest.asafirstresort.AsAFirstResort.Companion.SALON_DONE
import content.quest.asafirstresort.AsAFirstResort.Companion.SEEGUD
import content.quest.asafirstresort.AsAFirstResort.Companion.SPEARS
import content.quest.asafirstresort.AsAFirstResort.Companion.SPEARS_ASKED
import content.quest.asafirstresort.AsAFirstResort.Companion.SPIT_BUILT
import content.quest.asafirstresort.AsAFirstResort.Companion.STONES_TOLD
import content.quest.asafirstresort.AsAFirstResort.Companion.SWAPPED
import content.quest.asafirstresort.AsAFirstResort.Companion.TESS
import content.quest.asafirstresort.AsAFirstResort.Companion.TESS_TAUGHT
import content.quest.asafirstresort.AsAFirstResort.Companion.setStage
import content.quest.asafirstresort.AsAFirstResort.Companion.stage
import content.data.Quests
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.shops.Shops
import core.tools.RandomFunction
import org.rs09.consts.Items
import platform.scaling.Batching

/*
 * Talk-to dialogues of As a First Resort..., word for word from the RuneScape wiki's transcript of the quest
 * (archive/online/rs/transcripts-quests/Transcript_As a First Resort.wikitext) and of each Oo'glog NPC
 * (archive/online/rs/transcripts-npcs/Transcript_<NPC>.wikitext). RS3's archaeology menu in front of Chief Tess
 * is left off: it is not 2009 content.
 */

private const val TESS_NPC = 7051
private const val CHOMP = 7074
private val POOL_QUESTION = arrayOf("Can you tell me about this mud pool?", "Can you tell me about this stinky, green spring?",
    "Can you tell me about this copper-coloured pool?", "Can you tell me about this salt-water spring?", "Can you tell me about this thermal bath?")

private fun name(p: Player?) = p?.username?.replace('_', ' ')?.replaceFirstChar { it.uppercase() } ?: "adventurer"
private fun count(p: Player, vararg ids: Int) = ids.sumOf { amountInInventory(p, it) }

// ------------------------------------------------------------------------------------------------ Chief Tess

class TessDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s == 0 -> "meet"
                s == TESS -> "again"
                s < PESTS -> "how_goes"
                s == PESTS -> "hunting"
                s < PESTS_CLEARED -> "hunting_menu_again"
                s < COMPLETE -> "cleared"
                else -> "after"
            })
        }

        label("meet")
            player("Hello, there.")
            npc("What you want, skinny creature? We not open yet.")
            player("Not open?")
            npc("Nope, not open until dat other human say we ready.")
            player("Other human?")
            npc("Yeah, de bossy one in de bank. She say there is lot to do before we can open, so we not open. Which bring me back to question: what you want, human?")
            goto("meet_menu")

        label("meet_menu")
            options(
                DialogueOption("going_on", "What exactly is going on around here?", skipPlayer = true) { p, _ -> p.questRepository.getQuest(Quests.AS_A_FIRST_RESORT).hasRequirements(p) },
                DialogueOption("unready", "What exactly is going on around here?") { p, _ -> !p.questRepository.getQuest(Quests.AS_A_FIRST_RESORT).hasRequirements(p) },
                DialogueOption("where", "Where exactly am I?"),
                DialogueOption("who", "Who are you and what's that thing on your head?"),
                DialogueOption("larupia", "Do you know there's a larupia loose in this hut?", "Bye! Do you know there's a larupia loose in this hut?"),
                DialogueOption("bye", "Bye!"),
            )

        label("unready")
            npc("Well, it long story. See, dis lady human come to Oo'glog. She look around village a little, got very excited, then start talking at me very fast. Started asking for many things.")
            line("You are not yet ready to help Oo'glog: see the quest journal for what", "As a First Resort... requires.")

        label("going_on")
            exec { player, _ -> startQuest(player, Quests.AS_A_FIRST_RESORT) }
            player("What exactly is going on around here?")
            npc("Well, it long story. See, dis lady human come to Oo'glog. She look around village a little, got very excited, then start talking at me very fast. Started asking for many things.")
            player("What did she want?")
            npc("Dat woman, she very confusing, very bossy. Says lots but make no sense. Hard to understand. All I know is I agree to help her in thing she call 'business venture'.")
            player("You what?")
            npc("I know, I know. It such a mess - cause so much trouble, me not know what to do. I not even know what a 'business venture' looks like.")
            options(
                DialogueOption("venture", "So, about this 'business venture'...", skipPlayer = true),
                DialogueOption("where", "Where exactly am I?"),
                DialogueOption("who", "Who are you and what's that thing on your head?"),
                DialogueOption("larupia", "Do you know there's a larupia loose in this hut?", "Bye! Do you know there's a larupia loose in this hut?"),
                DialogueOption("bye", "Bye!"),
            )

        label("venture")
            player("So, about this 'business venture' - let me get this straight. Some woman shows up out of nowhere, talks to you for a while and you agree to help her with some random plan of hers, without having any idea what she's talking about?")
            npc("Uh, when you put it dat way, it sound less good. But de lady say dat many creatures give us lots of shiny pretties to sit in de pools and mud of Oo'glog! She go on about dis 'business plan' thing - she say it guarantee shiny pretties for everyone if we help her.")
            player("And you...believed this, did you?")
            npc("Well, it sound good at de time... She talk very fast and sound very sure about de shiny pretties. Besides, me had to agree - it was only way to make her stop talking.")
            player("So, when are you going to get these shiny pretties, then?")
            npc("That just the problem. Human lady say much stuffs need be done before everything is ready for customer. We try to help, but, thing is, we no can understand what she wants. We still have to listen to her nonsense talking, and there be no shiny pretties yet for anybody.")
            options(
                DialogueOption("help", "Can I help at all?"),
                DialogueOption("where", "Where exactly am I?"),
                DialogueOption("who", "Who are you and what's that thing on your head?"),
                DialogueOption("larupia", "Do you know there's a larupia loose in this hut?", "Bye! Do you know there's a larupia loose in this hut?"),
                DialogueOption("bye", "Bye!"),
            )

        label("help")
            npc("Dat so very nice of you, skinny creature. Can you go talk to bossy lady at de bank - see what she want? Maybe human have better chance than ogre of understanding her.")
            player("I'd be happy to.")
            goto("where_is_balnea")

        label("again")
            npc("Hello, again, human. What you want now?")
            goto("where_is_balnea")

        label("where_is_balnea")
            options(
                DialogueOption("bossy", "Where exactly is this bossy lady?"),
                DialogueOption("where", "Where exactly am I?"),
                DialogueOption("who", "Who are you and what's that thing on your head?"),
                DialogueOption("larupia", "Do you know there's a larupia loose in this hut?", "Bye! Do you know there's a larupia loose in this hut?"),
                DialogueOption("bye", "Bye!"),
            )

        label("bossy")
            npc("She at de new bank, just south of here.")
            player("Thanks. I'll go see what I can do.")
            npc("Anything else?")
            goto("where_is_balnea")

        label("where")
            npc("You in Oo'glog, human! Biggest and best ogre camp dis side of de Feldip Hills. Anything else?")
            goto("menu_by_stage")

        label("who")
            npc("Me Chief Tess, chief of Oo'glog. Dis head thing a hunting trophy. I best hunter in tribe, you know. Anything else?")
            goto("menu_by_stage")

        label("larupia")
            npc("Oh, yeah, dat's Dawg. You no worry - she only eat people when me tell her to.")
            player("That's a relief...I think.")
            goto("menu_by_stage")

        label("bye")

        label("menu_by_stage")
            exec { player, _ ->
                val s = stage(player)
                loadLabel(player, when { s == 0 -> "meet_menu"; s == TESS -> "where_is_balnea"; else -> "goes_menu" })
            }

        label("how_goes")
            npc("How goes it, human?")
            goto("goes_menu")

        label("goes_menu")
            options(
                DialogueOption("balnea_mean", "I see what you mean about Balnea.", "I see what you mean about Balnea! Just for the record, I'd like to state that she is not representative of our species."),
                DialogueOption("larupia", "Do you know there's a larupia loose in this hut?", "Bye! Do you know there's a larupia loose in this hut?"),
                DialogueOption("males", "So, I've noticed there aren't many male ogres around here.", "So, I've noticed there aren't many male ogres around here..."),
                DialogueOption("bye", "Bye!"),
            )

        label("balnea_mean")
            npc("Dat good. Not sure I want lots of little, puny creatures running around Oo'glog if they all dat confusing. Anything else?")
            goto("goes_menu")

        label("males")
            npc("Heh, yeah, de men! Dey kinda funny - like living in caves. Bit damp, no beach, bad view. Me no understand it, myself.")
            player("Don't you...you know...ever want to see them?")
            npc("Oh, sure! We visit men ogres every now and again - or dey visit us. Throw big celebration, have hunt, eat lots of chompy, listen to shamans tell stories of past...dat sort of thing.")
            options(
                DialogueOption("how_often", "How often do you get together?"),
                DialogueOption("separate", "Why do you live in separate places?", "Why do you live in separate places? Wouldn't it be easier if you all lived in the same place?"),
                DialogueOption("all", "That's all I wanted to know.", "That's all I wanted to know. I'll be seein' ya."),
            )

        label("how_often")
            npc("Oh, me suppose every couple seasons maybe...if we remember. Once we vent to visit dem in caves at same time dey came to visit us here - we completely miss each other, but had good holiday!")
            player("Okay, that's a little weird.")
            options(
                DialogueOption("separate", "Why do you live in separate places?", "Why do you live in separate places? Wouldn't it be easier if you all lived in the same place?"),
                DialogueOption("thanks", "Yes, well, thanks for your time."),
            )

        label("separate")
            npc("You mean, both men and lady ogres live in Oo'glog? But...there not enough space!")
            player("Yeah, but, well, you wouldn't necessarily have to live HERE, you know. You could-")
            npc("What wrong with here? We likes it here! If you no like it, you go somewhere else.")
            player("No, wait! I just meant, you know...if you lived closer together, you'd get to see each other more often.")
            npc("Why we want to do dat?")
            player("Well, I just thought...you know, uh...")
            npc("What funny idea - men an' lady living in same place! How you think of dat, human? You must be excellent story-teller.")
            options(
                DialogueOption("how_often", "How often do you get together?"),
                DialogueOption("thanks", "Yes, well, thanks for your time."),
            )

        label("thanks", "all")

        // ---- the hunting lesson ----
        label("hunting")
            player("Hi there. Balnea said you might be able to help me out.")
            npc("Sure, human. What you want to know?")
            player("Apparently, I need to relocate a family of platypodes and get rid of some diseased kebbits and wimpy birds that are living around the pools.")
            npc("Ah, me understand. You not know ogre way of hunting with smoke.")
            options(
                DialogueOption("scent", "I know how to smoke a trap to remove my scent.", skipPlayer = true),
                DialogueOption("smoke", "You're right. I have no idea what you're talking about."),
            )

        label("scent")
            npc("No, dat not what I meant at all.")
            goto("smoke_lesson")

        label("smoke")
            goto("smoke_lesson")

        label("smoke_lesson")
            npc("Ancestors have been hunting here for many, many ages, so de creatures around here very smart about hunters. Dey know to avoid traps. Hunter must be extra sneaksy to attract de creatures.")
            player("Extra sneaksy?")
            npc("Yeah. To catch creatures, you must attract dem with something they like very much.")
            player("Oh, I already know about baiting traps. I'm an experienced Hunter, I am!")
            npc("Bait helpful, but it not enough. Me told you, de creatures here very clever. So here's what you do: You need to burn something with smell dat dey like. You burn de right thing, dey follow you. Dat way, you can leads dem to de traps.")
            player("You mean I need to start more fires?")
            npc("Yes, but not big fires. You need to burn de stuffs slowly, carefully and hold de smouldering stuffs up high so you can lead de creatures to de traps.")
            npc("It difficult. Stuffs burn away quick-like and you needs to hold it carefully to keep it lit.")
            exec { player, _ -> setStage(player, TESS_TAUGHT) }
            player("Okay, so I need to smoulder certain 'stuffs' in order to lure these creatures to my traps.")
            goto("hunt_menu")

        label("hunting_menu_again")
            player("Hi there. Balnea said you might be able to help me out.")
            npc("Sure, human. What you want to know?")
            goto("hunt_menu")

        label("hunt_menu")
            options(
                DialogueOption("kebbits", "How do I catch diseased kebbits?"),
                DialogueOption("birds", "How do I catch wimpy birds?"),
                DialogueOption("platypodes", "How do I catch platypodes?"),
                DialogueOption("release", "Where should I release the platypodes?"),
                DialogueOption("stuffs", "Where can I find these smoulderable stuffs?"),
            )

        label("kebbits")
            npc("First thing about diseased kebbits, dey can give you disease.")
            player("The name gives nothing away.")
            npc("I just warning you. If you no want to pay attention, fine.")
            player("Sorry. Do please go on.")
            npc("So, they carry disease but they shy. And dumb. Real dumb.")
            player("Hello, pot, this is kettle speaking.")
            npc("Why you talk of pots? You not want to talk of kebbits after all?")
            player("No, really, I'm sorry. I don't know what came over me.")
            npc("Look, all I say is dat diseased kebbit generally leave you alone. Dey gets more aggressive, though, when you burn de tansymum. Much more likely to bite if dey smell burning tansymum.")
            player("So, what do they like?")
            npc("If you want make diseased kebbit follow you, burn fever grass. Dey love fever grass. Love de smell, love de taste, love everything about it. You can even use it to bait de deadfall traps - dey eat it right up.")
            player("That's good to know. Thanks.")
            npc("Anything else you want to know, human?")
            goto("pests_more")

        label("birds")
            npc("Wimpy birds like smell of tansymum burning - dey follow it anywheres. Dey not so much like fever grass burning. It scare dem off.")
            player("Got it.")
            npc("You watch out if you burn lavender near de wimpy birds - dey may be little, but dey have mighty peck.")
            player("Got it.")
            npc("Anyting else you want to know, human?")
            goto("pests_more")

        label("platypodes")
            npc("First thing first: you need box trap to catch de platypus. You no harm platypus, or you make ogres very angry, you understand?")
            player("Don't worry; I'm just supposed to move them, not hurt them.")
            npc("Good, that okay then.")
            player("Out of curiousity, why-")
            npc("You no interrupt just yet. Me speaking.")
            player("Sorry.")
            npc("You no listen very well, do you, human? Anyway, platypus a bit shy. You need encourage them by burning lavender. Dey like de sweet smell.")
            player("Platypodes like lavender. Check. Now, why do-")
            npc("Me not finished yet! Human should remember dis: platypus feel threatened when dey smell burning fever grass. When platypus feel threatened, it likely to attack. It attack with poison spurs on back foot.")
            player("Now you're making things up.")
            npc("You not believe me? Try it out and see. Just don't come running when you meet webbed feet of doom!")
            player("I can't believe I'm having this conversation.")
            npc("Anything else you want to know, human?")
            options(
                DialogueOption("kebbits", "How do I catch diseased kebbits?"),
                DialogueOption("platypodes", "How do I catch platypodes?"),
                DialogueOption("birds", "How do I catch wimpy birds?"),
                DialogueOption("nothing", "Nothing else at the moment, thank you."),
                DialogueOption("protective", "So why are ogres so protective of platypodes?", "So, why are ogres so protective of platypodes?"),
            )

        label("pests_more")
            options(
                DialogueOption("kebbits", "How do I catch diseased kebbits?"),
                DialogueOption("platypodes", "How do I catch platypodes?"),
                DialogueOption("birds", "How do I catch wimpy birds?"),
                DialogueOption("nothing", "Nothing else at the moment, thank you."),
            )

        label("nothing")
            npc("Heh, well, me always here if you no have any luck.")

        label("protective")
            npc("Ah, it long and interesting story. It go back to the days of my mother's mother's mother's... mother's mother's mother's, um, mother's... Well, it was long time ago, anyway.")
            player("Yeah, I got that.")
            npc("Dat's it! Human interrupt too much. If human going to be dat way, I not tell de story!")
            player("Aw, please? I'll be as quiet as a mouse until you're done.")
            npc("No. Maybe I tell you later, when I calm down.")
            player("Pretty please?")
            npc("No, I too angry now to tell it right.")
            player("Pretty please with sugar on top?")
            npc("NO!")
            player("Pretty please with sugar on top and a cherry for good measure?")
            npc("GRRRRAH! NO!")
            player("Fine. Be that way. I'm sure it was a stupid story anyway.")

        label("release")
            npc("Little flat-feets like the bank by the sea to de east, inside gates of Oo'glog. De place has burrows on de shore an' platypus reeds in de shallows. It their favourite fishing spot.")
            player("What's wrong with the beaches to the south?")
            npc("We no can look after platypus dat far away. De little flat-feets are protected here. We make sure no one set box trap near de platypus burrows.")
            player("Why don't you allow-?")
            npc("Human, shush! Me still talking! Now, if you take platypus to de ocean and release dem near de water, dey very, very happy little critters. Dey often do bit of fishing for you in return.")
            player("What?")
            npc("Just try; you see. Release platypus on ocean shore, near reeds. You see what happens then.")

        label("stuffs")
            npc("You walk around outside gate of Oo'glog - you find everything you need growing nearby.")

        label("cleared")
            player("I've caught all of the wimpy birds and diseased kebbits, and I've relocated the entire platypus family that was living by the pools to the east.")
            npc("Really? Me never thought small creature like you could hunt like ogres. You should go tell Balnea-lady dat all pools are clear now.")

        label("after")
            npc("Hey, you pretty good hunter for human. Me impressed! Anything me can do for you, small one?")
            options(
                DialogueOption("males", "So, I've noticed there aren't many male ogres around here...", "So, I've noticed there aren't many male ogres around here..."),
                DialogueOption("kebbits", "How do I catch diseased kebbits?"),
                DialogueOption("birds", "How do I catch wimpy birds?"),
                DialogueOption("platypodes", "How do I catch platypodes?"),
                DialogueOption("larupia", "Do you know there's a larupia loose in this hut?", "Bye! Do you know there's a larupia loose in this hut?"),
            )
    }
}

// ------------------------------------------------------------------------------------------------ Balnea

class BalneaDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s == 0 -> "pre"
                s == TESS -> when (getAttribute(player, ATTR_BALNEA, 0)) { 1 -> "stressed"; 2 -> "proposition"; 3 -> "offer"; else -> "meet" }
                s < LOGS_LAID -> "first_task"
                s < FIRE_LIT -> "advance"
                s == FIRE_LIT -> "hotel"
                s < FEATHERS_GIVEN -> "hotel_again"
                s == FEATHERS_GIVEN -> if (getAttribute(player, "/save:afr:salon-heard", false)) "salon_trouble" else "salon"
                s < SALON_DONE -> "kringk_progress"
                s == SALON_DONE -> "bugs"
                s < BUGS_REPORTED -> "insects"
                s == BUGS_REPORTED -> if (getAttribute(player, "/save:afr:pests-heard", false)) "last_matter" else "pests_intro"
                s < PESTS_CLEARED -> "pests_again"
                s < COMPLETE -> if (player.familiarManager.hasFamiliar()) "follower" else "finale"
                else -> "after"
            })
        }

        label("pre")
            player("Hi there!")
            npc("I'm ever so busy at the moment; please come back after the grand opening.")
            player("What grand opening?")
            npc("I'm sorry, I really can't spare the time to talk to you.")
            player("Uh, sure.")

        label("meet")
            player("Hi, there. My name is ${name(player)} and I've just been talking to Chief Tess. I have no idea what's going on, but I get the feeling that there are some, um, communication difficulties between you and the chief?")
            npc("Oh, thank goodness - another proactive, forward-thinking human! I can't tell you how happy I am to make the acquaintance of someone who is on my wavelength!")
            options(
                DialogueOption("going_on", "Um, yes. So, what's going on around here?"),
                DialogueOption("you_are", "And you are?", "And you are...?"),
            )

        label("you_are")
            npc("My name is Balnea Thermaenni Caldarium.")
            player("That's quite a name.")
            npc("I'm quite a person.")
            player("I see.")

        label("going_on")
            npc("Look, there's lots to do around here and I could really use a hand. You seem like a mover and shaker - can I run an idea up the flagpole?")
            player("Can you what now?")
            npc("Can we have a quick mindstorm together? I have a proposition.")
            player("Are you feeling okay?")
            npc("Well, I'll feel better when we have a firm grasp of incentivizing the hospitality market, but a couple of setbacks have cropped up.")
            exec { player, _ -> setAttribute(player, ATTR_BALNEA, 1) }
            goto("problem_menu")

        label("stressed")
            player("You look a bit stressed, you know.")
            npc("Well, I'll feel better when we have a firm grasp of incentivizing the hospitality market, but a couple of setbacks have cropped up.")
            player("So, what's the problem, exactly?")
            goto("bottom_line")

        label("problem_menu")
            options(
                DialogueOption("quit", "And I'll feel better when I quit talking to you.", "And I'll feel better when I quit talking to you. So, that's what I'm going to do. Right now."),
                DialogueOption("bottom_line", "What's the problem?"),
            )

        label("quit")

        label("bottom_line")
            npc("The bottom line is that upper management is a bit overstretched at the moment.")
            player("Who's upper management?")
            npc("Me.")
            player("Ah, of course.")
            npc("See, we don't have the human resources we need to get this place up-and-running and ready for business. I've acquired a number of ogre resources but, unfortunately, their core skills and customer focus leave, well, much to be desired.")
            player("So, why are you telling me all this?")
            npc("Let me level with you: I need someone who can big-picture an organic growth solution around here - someone who can envisioneer the way forward. Can you bring it to the table and make it happen?")
            player("Can you try to make some sense, please?")
            npc("Are you on board? Can you take it to the next level?")
            player("Nope, sorry, still not following.")
            npc("Look, we need someone to go forward with this and synergize the next stage in our targeted hospitality development plan.")
            player("You're just making up a lot of words that don't mean anything at all, aren't you?")
            npc("Not at all! We've moved the goalposts and it's time to make it pop. Are you ready to be a key player? We'd love to welcome you to the team.")
            exec { player, _ -> setAttribute(player, ATTR_BALNEA, 2) }
            options(
                DialogueOption("bite", "Okay, I'll bite. Tell me more."),
                DialogueOption("hurts", "Sorry, when you talk my brain hurts."),
            )

        label("hurts")
            npc("You're never going to get ahead in this world with that kind of attitude!")
            player("Oh, I'll take my chances, thanks.")

        label("proposition")
            player("So, you were telling me about a business proposition you had in mind?")
            goto("bite")

        label("bite")
            npc("This is all in the strictest confidence, mind you - can I count on your discretion?")
            options(
                DialogueOption("of_course", "But of course!", "But of course! I won't tell a soul - cross my heart, and all that."),
                DialogueOption("blabbermouth", "Actually, I'm a bit of a blabbermouth.", "Actually, I'm a bit of a blabbermouth. I wouldn't trust me much farther than you could throw me."),
            )

        label("blabbermouth")
            npc("Ah, right! Uh, well, it was nice meeting you.")
            player("Likewise!")

        label("of_course")
            npc("Excellent. So, here's the deal. I used to work at my father's tavern in Yanille. It's a...viable business, but he's hardly a visionary when it comes to expansion and franchise. My father missed so many chances to actualize his opportunities, it was unreal.")
            npc("No matter how much I pushed or how much I tried, I couldn't even get him to consider implementing a basic marketing strategy. When he refused to let me institute a beer-pulling mentorship programme, it was the last straw.")
            npc("I realized that if I didn't find some release for my frustration, I'd end up a raging sociopath.")
            player("So what did you do?")
            npc("I took a holiday!")
            player("And this helped, did it?")
            npc("Oooohhhh, yes. I gathered up all my things and went on an extended hunting expedition.")
            player("Hunting? You? You hardly look the type.")
            npc("Oh, there's nothing I enjoy more than tracking and trapping small, defenseless creatures or matching wits and strength against the larger, more clever ones. Relentlessly following one's prey and slowly luring it to its ultimate demise is so...very...gratifying.")
            player("I am somewhat alarmed by the way you're licking your lips.")
            npc("Nonsense. It's just a matter of exercising good business practice: one needs to annihilate one's competitors without hesitancy or compassion.")
            player("Riiiiight...")
            npc("So, anyway, I came upon this encampment of ogresses when I was out on my hunting trip. It may be a bit crude and primitive, but they've got an amazing thing going for them.")
            player("What's that?")
            npc("Have you seen those pools and springs around the place?")
            player("Yeah, they're pretty hard to miss.")
            npc("Well, they have some pretty amazing properties.")
            player("Like what?")
            npc("When you bathe in the waters, they have all manner of benefits to one's health and performance.")
            player("Oh, I see! Or rather, I don't see. What's this have to do with me?")
            npc("Don't you get it? I'm offering you a chance to get in on the ground floor of what's sure to be the biggest new marketing opportunity this side of the River Lum! This place has the potential to be the ultimate holiday destination - a spa where everyone can come to relax, get away from it all and take to the waters!")
            player("But...have you looked around? There's nothing here but a lot of nasty bugs and surly ogres.")
            npc("Oh, that's nothing some good project management can't fix. With a little imagineering and some nose-to-the-grindstone developmentation, I'm convinced we can transform this place into the most luxurious of resorts.")
            npc("Now, I'm an expert at supervisory administration, but these ogres require more hands-on training than I'd initially time-costed. I'm up to my ears in customer relations training and, well, it's HARD to teach those bankers that it's bad form to club a client over the head and take their stuff.")
            player("I can see how that might be problematic.")
            npc("What I really need is someone at the frontline. Someone who can interface between me and the ogres who have signed on to help out in this enterprize.")
            player("So, the ogres are helping you out, are they?")
            npc("But of course. These ladies like 'shiny pretties' just as much as the next.")
            player("Right, okay. So, you want someone to boss around, doing all the difficult stuff, while you sit around and 'supervise'. Is that the deal?")
            npc("Yeah, that about sums it up.")
            exec { player, _ -> setAttribute(player, ATTR_BALNEA, 3) }
            goto("deal_menu")

        label("offer")
            npc("So, have you thought about that offer I made?")
            player("Yeah. So, you want someone to boss around who will do all the difficult stuff while you sit around and 'supervise'. Is that the deal?")
            npc("Yeah, that about sums it up.")
            goto("deal_menu")

        label("deal_menu")
            options(
                DialogueOption("count_me_in", "Well, why not? I've nothing better to do."),
                DialogueOption("whats_in_it", "What's in this for me, then?"),
                DialogueOption("cabbages", "I'd rather fill my bank with cabbages."),
                DialogueOption("shame", "Shame on you!", "Shame on you! Don't you feel bad about exploiting these ogres for your own financial gain?"),
            )

        label("whats_in_it")
            npc("Oh, a man after my own heart. Well, look - there are several outstanding issues that need sorting before we can open to the public. If you can help out until the spa opens then you can have free access to all the spa facilities.")
            options(
                DialogueOption("count_me_in", "That sounds fair, count me in."),
                DialogueOption("what_pools", "These pools - what exactly do they do?", skipPlayer = true),
            )

        label("what_pools")
            npc("Look, you can find that out for yourself, once the spa is open for business. I really don't have time for this. Either you're interested or you're not. Which is it?")
            options(
                DialogueOption("count_me_in", "Well, why not? I've nothing better to do."),
                DialogueOption("cabbages", "I'd rather fill my bank with cabbages."),
            )

        label("cabbages")
            npc("Suit yourself. But, just for the record, don't expect an Oo'glog holiday to be cheap.")

        label("shame")
            npc("Not really. They weren't developing the area before I came along. This way: I get rich, they get some shiny pretties to carry around with them, and the rest of Gielinor gets a lovely holiday destination.")
            player("Huh. I'll have to think about that.")

        label("count_me_in")
            npc("Excellent! Glad to have you on board. Feel free to use the bank if you think it would pool your resources more effectively. I can't guarantee good customer service, but they won't lose your things.")
            player("Okay, so now we have all the chit-chat over with, what needs to be done first?")
            npc("I'm so glad you asked! Our first target is to establish the catering facilities.")
            player("Catering? Please tell me you're not going to teach ogres how to bake crunchies, or something.")
            npc("No, no. I'm afraid our concessionary services will be a bit more...basic.")
            player("What are you planning, then? A nice little tavern like your father's - a friendly atmosphere, good beer and maybe some food on the side?")
            npc("A little simpler than that, I'm afraid.")
            player("Ogre cocktails with pool-side service?")
            npc("Um, not quite that either.")
            player("A little restaurant offering light bites and refreshments?")
            npc("Uh, no.")
            player("What do you have in mind, then?")
            npc("Actually, I'll feel like we're doing well if we can get our chef outfitted with a spit and cooking fire.")
            player("Ah, right. And you think this will go over well, do you?")
            npc("I'm hoping the rustic charm will compensate for the risk of food poisoning.")
            player("Oh, it's sounding better and better.")
            goto("first_task")

        label("first_task")
            npc("So, can you go talk to Chargurr and see if you can set her up with the basics? I don't think much progress has been made on that front.")
            options(
                DialogueOption("sure_thing", "Sure thing."),
                DialogueOption("not_sure", "Actually, I'm not sure I want to be involved with this anymore."),
            )

        label("sure_thing")
            exec { player, _ -> setStage(player, BALNEA_JOB) }
            npc("Thank you so much, ${name(player)}, and good luck; the ball's now in your court. I'm sure, with a little proactivity, you'll effect a big-win solution.")
            player("Yeah, sure. Here's hoping this Chargurr is a better conversationalist than some around here.")
            npc("Sorry, I missed that...")
            player("Oh, nothing.")

        label("not_sure")
            npc("Hey, we've got a verbal contract.")
            player("Hey, you've got a legal team of ogres who can't even set up a spitroast by themselves!")
            npc("Point taken.")

        label("advance")
            npc("Have you managed to advance the agenda at the cooking facilities yet?")
            options(
                DialogueOption("supposed", "What was I supposed to be doing?"),
                DialogueOption("advancing", "Uh, things are advancing all over the place."),
            )

        label("supposed")
            npc("Frankly, I'm disappointed in your self-management. I was hoping you'd take more initiative. The early bird catches the worm, there aren't enough low-hanging grapes for everyone in this world and the sky's your oyster!")
            player("Yeah, you could continue talking nonsense, or you could tell me what I should be doing so I can get on with it.")
            npc("You're supposed to be helping Chargurr set up the cooking fire. She's the ogre chef just to the north.")
            player("Thanks - that's what I needed to know.")

        label("advancing")
            npc("Good, good. Make sure you keep me in the loop. As soon as you're finished with Chargurr, let me know so we can lay this to bed and I can pass you the next baton.")
            player("Yeah, I'll do that.")

        label("hotel")
            player("The cooking fire is lit and the chompies are roasting away.")
            npc("Excellent! That's way much more better. I now need you to go and interface with the manager of the hotel facilities to see what you can bring to the table in terms of advancing the relevant relaxation technologies there.")
            player("You need me to...what now?")
            npc("Oh, I'm not saying it's going to be easy. As things stand, we're driving head-long into a negative growth situation and it's going to require some real blue-sky thinking to pull us out of it.")
            player("When you speak, it makes me distressed and confused.")
            npc("So, can I count on you to take ownership of this opportunity and provide a proactive solution that will help us make it happen?")
            player("Gah! I don't know what you're saying to me. Just tell me what you want doing.")
            npc("Do I need to spell it out again? Just talk to the hotel manager and close the loop, so we can transition this scenario.")
            player("Okay. Let's make this simple. Who do you want me to see?")
            npc("I've just told you. We need to cofunction with-")
            player("No cofunctioning! Give me the name!")
            npc("She's the manager of the hotel facilities and-")
            player("Not her title - her name!")
            npc("Snurgh. Her name is Snurgh.")
            player("That's better! So, you want me to have a chat with Snurgh to see what mess she's made of things?")
            npc("Essentially, yes. Although, I would prefer to view it as making a positivewise transition.")
            options(
                DialogueOption("right_ho", "Right-ho. I'll go and see Snurgh at the hotel and 'transition' away."),
                DialogueOption("positivewise", "I can't possibly help someone who uses the word 'positivewise'.", "I'm sorry, I can't possibly help someone who uses the word 'positivewise'."),
            )

        label("right_ho")
            exec { player, _ -> setStage(player, HOTEL) }
            npc("Brilliant! Be sure to keep me up-to-date with your hospitality solutions.")
            player("Yeah, uh, I'll be sure to do that.")

        label("positivewise")
            npc("Well, okay then, but I suggest you rethink your options if you don't want to be disintermediated.")
            player("I don't have a clue what disintermediation is, but it sure sounds a lot better than standing here listening to you.")

        label("hotel_again")
            npc("Have you made any progress on the issue at the hotel?")
            player("Um, I'm getting to it. I'm still, uh, time-planning.")
            npc("Excellent. Well, I hope you're moving into the realization stage. I'm looking forward to what you come up with in dialogue with hospitality management.")
            player("Yeah, uh...I'm gonna pop over to this 'hotel' thing and talk to Snurgh soon, if that's what you mean.")
            npc("Great news.")

        label("salon")
            exec { player, _ -> setAttribute(player, "/save:afr:salon-heard", true) }
            player("You'll be happy to hear that I've sorted out the 'hotel facilities', such as they are. We decided to go with-")
            npc("Oh, excellent! I'm happy to hear that you facilitated the delivery of a customer-centric solution to a mission-critical situation.")
            player("Don't you want to know what the problem actually was? Or how we solved it?")
            npc("Oh, no, that won't be necessary. You've stepped up to the plate and delivered a home-run resolution. No need to dwell on what's passed when there are new challenges that require some bread-and-butter solutioneering.")
            player("Which means what, exactly?")
            goto("salon_trouble")

        label("salon_trouble")
            npc("As I understand it, there's an issue around the salon's core assets. We need to lever this win-win value proposition into a concrete deliverable.")
            options(
                DialogueOption("salon_ask", "You're going to ask me to go to the salon, right?", "You need me to go to the salon, right?"),
                DialogueOption("without_talking", "Is there any way to have this conversation without you talking?"),
                DialogueOption("whales", "Certain whales are small enough to fit in the palm of your hand.", "You know, certain whales are small enough to fit in the palm of your hand."),
            )

        label("salon_ask")
            npc("I'm hoping you'll take the initiative, break through the clutter and actualize some result-driven outcomes.")
            options(
                DialogueOption("go_salon", "Yeah, sure, I'll go to the salon."),
                DialogueOption("actualize", "I think I'd like to 'actualize' my departure from this conversation now."),
            )

        label("go_salon")
            exec { player, _ -> setStage(player, SALON) }
            npc("Excellent. You'll need to talk to Kringk, our stress-management engineer. I believe she's having some difficulties solidifying her assets.")
            player("You wouldn't want me to talk to a hairdresser, would you?")
            npc("Isn't that what I just said?")
            player("Yeah, sure. That's exactly what you said.")

        label("actualize")
            npc("Some would say you need to incentivize an attitude refocus, you know.")
            player("And some would say you need to synergize your bottom-line core lingual competency and do a bit of customer-focused relanguaging. Eep! Where did that come from? What did I just say?")

        label("without_talking")
            npc("...")
            npc("?")
            player("That's sooooo much better!")
            npc("!")
            player("Quite!")

        label("whales")
            npc("What are you saying to me? I appreciate your efforts to think outside the box, but isn't this a bit of a context switch?")
            player("It's true, actually. They're quite small, and they're rather cute, I hear.")
            npc("Okay...")
            player("Great! Glad we had this conversation.")

        label("kringk_progress")
            npc("How progresses your strategizing with Kringk? Have you managed to fast-track a gold star result yet?")
            player("Um, if you're asking me if I've sorted things out with the hairdresser then I haven't yet.")
            npc("Well, get on it, then! We're depending on you to manage your lifeworld and get us through this functionality freeze.")

        label("bugs")
            player("I've sorted out the problems they were having at the salon. Turns out, all they needed were some bones and fur.")
            npc("I see. Well, now that you've proven yourself on the frontlines, I have a bigger project for you. Hopefully, this one will seem like much less of an exercise in box-ticking.")
            player("I'm listening, but I'm not sure I'm liking this.")
            npc("Oh, it's a wonderful opportunity. It will give you the chance to innovate your own front-end methodologies. The envelope is ready to be pushed into a whole new solutioneering paradigm.")
            player("Whatever you're talking about is going to be terribly unpleasant, isn't it?")
            npc("You'll need to have a one-on-one mindshare with Seegud. She's based just north-east of here. You'll know her when you see her; she's a bit eccentric but very experienced and backgrounded. She'll introduce you to the insect management project.")
            player("You mean I should go check out the smelly old huts to the north-east and see if I can find an old ogre lady about some bugs?")
            npc("Yeeees, though I would encourage you to work on your languaging, unless you want points deducted for poor professionalism.")
            player("Points deducted from what?")
            npc("Uhhhm, you know...the big collection of points you'd have, um, if they weren't being deducted.")
            exec { player, _ -> setStage(player, SEEGUD) }
            player("Riiiiight. Look, how about we pretend this conversation never happened and I just go talk to Seegud, okay?")
            npc("That's very generous of you.")

        label("insects")
            npc("Have you successfully managed the insect situation?")
            options(
                DialogueOption("insects_what", "Wait, what was I supposed to be doing exactly?"),
                DialogueOption("insects_not_yet", "Not quite yet."),
            )

        label("insects_what")
            npc("You need to coordinate with Seegud and come up with a workable solution to these horrible insect infestations around the spa pools.")
            player("Ah, yes, those bugs. Right, I'll go, um, do something proactive.")

        label("insects_not_yet")
            npc("Well, hop to it! Apply yourself. With your skill-set, I expect results.")
            player("I don't get paid enough for this kind of treatment. Wait a minute, I don't get that at all. Weird.")

        label("pests_intro")
            exec { player, _ -> setAttribute(player, "/save:afr:pests-heard", true) }
            player("I've sorted out the insect problem. Seegud says it's under control and she can organise the childs-, um, children to keep the fires lit.")
            npc("Fabulous! That's a load off my mind. Those pools were completely unuseable thanks to those horrid insects.")
            player("Wow, you almost sounded human there for a moment.")
            npc("Don't worry. It'll pass.")
            player("I was afraid of that.")
            player("So, when's the big opening?")
            goto("last_matter")

        label("last_matter")
            npc("Well, unfortunately, there's still one last outstanding matter.")
            player("What's that, then?")
            npc("There are some creatures wandering around Oo'glog that are making themselves quite a nuisance. We're going to have to hunt them down. We simply can't have our guests bathing near poisonous, disease-ridden pests. You look like you may be a decent enough hunter to accelerate this action point. Would you mind doing a bit of trapping?")
            goto("pests_menu")

        label("pests_menu")
            options(
                DialogueOption("anything", "Sure, anything to avoid talking to you for a while."),
                DialogueOption("great_hunter", "Wait; I thought you were supposed to be a great hunter?"),
                DialogueOption("cant_be_bothered", "I'm afraid I just can't be bothered right now."),
            )

        label("anything")
            exec { player, _ -> setStage(player, PESTS) }
            npc("I'll pretend I didn't hear that.")
            player("Yeah, probably best all around. Anyway, what do I need to do?")
            goto("pests")

        label("pests_again")
            player("What was I doing for you, again?")
            goto("pests")

        label("pests")
            npc("There are several creatures that we need to deal with.")
            npc("First, there are some diseased kebbits. You'll need to watch out for their bite - they're rather pestiferous.")
            npc("Then there are some birds that the ogres call 'wimpy birds'. They're not too much of a problem, unless you make them mad; they have a rather mean peck when they're angry.")
            npc("Finally, there's a little family of platypodes just to the north that need moving to a different location. They generally mind their own business, but they're poisonous, so do watch out.")
            player("Sounds simple enough.")
            npc("Don't be deceived - they're not as easy to trap as you might think. Go talk to Chief Tess; she's almost as good a hunter as I am, and she can explain the special techniques required to catch creatures around this area.")
            player("Intriguing... I'll go speak to Chief Tess, then.")

        label("great_hunter")
            npc("Yes, I am a rather fantastic hunter in my spare time; however, at the moment, I don't have any spare time because I'm too busy managing people like you who waste my time asking silly questions.")
            player("I must say, you're not encouraging me to volunteer for this project.")
            npc("Yes, well, I'll mention your reluctance to the payroll department.")
            player("Payroll department? Your ogres don't even understand the concept of counting yet! You don't have a payroll department!")
            npc("Well, we may do one of these days. If we do, I'll mention it to them.")
            player("Oh, good. You do that.")
            npc("Anyway, we're getting off-target. Are you interested in taking ownership of this exciting opportunity?")
            goto("pests_menu")

        label("cant_be_bothered")
            npc("Alright, but by the terms of your contract, unless you follow this project through to completion, you forfeit all rewards and access to our facilities.")
            player("What contract? I don't remember any contract!")
            npc("Well, it was kind of a verbal contract.")
            player("Wait, what are you trying to pull?")
            npc("Well, I'd love to continue our chat, but I'm afraid I'm too busy. Ta ta, toodaloo, bye!")

        label("follower")
            line("You need to dismiss your follower before the grand opening.")

        label("finale")
            player("I've trapped the birds, squashed the diseased kebbits and relocated the lovely little family of platypodes.")
            npc("Excellent! In that case, it's go-time.")
            player("So when's the big opening?")
            npc("Well, we've got to do this properly and invite all the right people - a mistake at this stage could be a PR nightmare.")
            player("All the right people? Like who?")
            npc("Well, we've got a party of VIP trolls coming down from the north for the opening feast; I've invited some fairies to take part in the ribbon cutting; I've sent some free passes to the tree gnomes in order to-")
            player("Hey, look, that's your department. Just let me know when you're up-and-running and I'll pop by for a swim.")
            exec { player, _ -> OpeningCutscene(player).start() }

        label("after")
            npc("Hi, ${name(player)}. What can I do for you today?")
            options(
                DialogueOption("business", "So, how's business?"),
                DialogueOption("baby", "What did you say about hunting baby platypodes?"),
            )

        label("business")
            npc("Word seems to be spreading and, now that we've launched, we're beginning to drill down and strategize about long-term bench-marking and sure-fire value-adding propositions.")
            npc("Would you like to be involved in some horizon scanning? We could use someone with your talent for joined-up thinking and can-do ideation as we upsize this venture to the next level.")
            player("Ah, yes. Now I remember why I was never going to talk to you again.")

        label("baby")
            npc("If you have the skill to care for it, you can catch a baby platypus and raise it as a pet.")
            npc("They need special care, so you can't have more than one at a time, and you can't catch one if you are unable to care for it.")
            npc("If you do manage to catch one, try feeding it raw fish. They seem to love that.")
            player("Thanks for the info!")
    }
}

// ------------------------------------------------------------------------------------------------ Chargurr

class ChargurrDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            val spears = SPEARS.sumOf { amountInInventory(player, it) }
            val notedSpears = SPEARS.sumOf { amountInInventory(player, it + 1) }
            val raw = amountInInventory(player, Items.RAW_CHOMPY_2876)
            loadLabel(player, when {
                s == 0 -> "pre"
                s < BALNEA_JOB -> "dessert"
                s == BALNEA_JOB -> "fire"
                s == LOGS_ASKED -> when {
                    Batching.held(player, Items.ACHEY_TREE_LOGS_2862) >= 8 && Batching.held(player, Items.EUCALYPTUS_LOGS_12581) >= 10 -> "logs_all"
                    Batching.held(player, Items.ACHEY_TREE_LOGS_2862) > 0 || Batching.held(player, Items.EUCALYPTUS_LOGS_12581) > 0 -> "logs_some"
                    else -> "logs_again"
                }
                s == LOGS_LAID -> "spears"
                s == SPEARS_ASKED -> when {
                    spears >= 4 -> "spears_give"
                    spears > 0 -> "spears_some"
                    notedSpears > 0 -> "spears_noted"
                    else -> "spears_none"
                }
                s == SPIT_BUILT -> "chompies"
                s == CHOMPIES_ASKED -> when {
                    raw >= 2 -> "chompies_give"
                    raw == 1 -> "chompies_one"
                    inInventory(player, Items.COOKED_CHOMPY_2878) || inInventory(player, Items.COOKED_CHOMPY_7228) -> "chompies_cooked"
                    inInventory(player, Items.RAW_CHOMPY_2877) || inInventory(player, Items.COOKED_CHOMPY_2879) -> "chompies_noted"
                    else -> "chompies_none"
                }
                s == CHOMPIES_ON -> "light_it"
                s == FIRE_LIT -> "lit"
                s < COMPLETE -> "thanks"
                else -> "after"
            })
        }

        label("pre")
            npc("You scrawny, but look like you might make good dessert. You come back when fire lit and I introduce you to cooking spit.")
            player("Somehow, this doesn't seem in-line with my personal development plan but, um, thanks for the offer.")

        label("dessert")
            npc("I been told I not allowed to cook helpful human for dessert. Is too bad.")
            player("It's probably for the best. My bones would stick in the teeth, you see.")
            npc("You no talks to me. I got even bigger problems than you.")

        label("fire")
            npc("You see dis fire?")
            player("Um, no, actually. All I see is a big pit of char.")
            npc("Dat de problem.")
            player("Look, if it's that big of a deal, I can just bring you some logs and a tinderbox.")
            npc("But you no understand, human. Dis fire need be BIG. Need to cook much chompy!")
            player("Right. So what are you saying?")
            npc("Silly human! You know nothing? To build fire, me need LOTS logs! Lots logs! Also need long spearses for spit and some raw chompy to cook. It hopeless!")
            options(
                DialogueOption("get_stuff", "I think I could get that stuff for you.", "I think I could get that stuff for you. What do you need?"),
                DialogueOption("busy", "Sorry, I'm pretty busy right now."),
            )

        label("busy")
            npc("Den you no come crying to Chargurr when you hungry and there nothing to eats, human!")

        label("get_stuff")
            npc("Dat very nice of you, little human! I need spears an' chompy birds, but first I needs logs.")
            player("Okay, I'll bring you some logs then. How many do you need?")
            npc("Ummm... Uhhh... Me know! How many pokesy fingers you got, human?")
            player("Um, I've 8 fingers and 2 thumbs...")
            npc("Dat good! Give me dat many fingers of achey tree logs. Never mind thumbs! How many toesies you gots?")
            player("I've 10 toes, last I counted.")
            npc("Dat good! Bring me dat many euc'lyptus logs.")
            player("Right, let me get this straight: you want 8 achey tree logs and 10 eucalyptus logs?")
            exec { player, _ -> setStage(player, LOGS_ASKED) }
            npc("Yes, yes! You very smart - good at counting! You go get dem right now, yes? You can find de treesies just outside de camp.")
            player("I can think of nothing I'd rather do than collect dead trees for you.")
            goto("spear_number")

        label("spear_number")
            player("I don't suppose you know how many spears and birds you'll want?")
            npc("You not worry about dat now. Will need couple birds, maybe couple more spearses. We worry about dat when you gets de woods.")

        label("logs_again")
            player("What stuff did you need again?")
            npc("You good at counting, not so good at remembering. I needs all your fingers-number of achey woods and all your toeses-number of euc'lyptus woods.")
            player("Ah, right. You need 8 achey tree logs an' 10 eucalyptus logs. I'm on it.")
            npc("I also needs some spears and chompy birds, but you no worry about dat now.")
            goto("spear_number")

        label("logs_some")
            player("I've brought some of the logs you need.")
            npc("You good at counting, but me not. Just give me all woods at once so I not get confused.")
            options(
                DialogueOption("back_soon", "Okay, I'll be back soon."),
                DialogueOption("logs_again_q", "What stuff did you need again?", skipPlayer = true),
            )

        label("back_soon")

        label("logs_again_q")
            goto("logs_again")

        label("logs_all")
            player("I've brought the logs you need.")
            npc("Thank you, human. You put dem right dere, on de fire pit, den come talk to me, okay?")
            player("Sure thing!")
            exec { player, _ ->
                if (Batching.take(player, Item(Items.ACHEY_TREE_LOGS_2862, 8)) && Batching.take(player, Item(Items.EUCALYPTUS_LOGS_12581, 10))) {
                    animate(player, 827)
                    setStage(player, LOGS_LAID)
                }
            }

        label("spears")
            npc("Good human! Dis wood make nice, big fire. Now you bring me spearses? I need big, long spears on which me cook chompies.")
            player("Yeah, so I'm a little confused by this. Aren't spits a little more suited to your purpose?")
            npc("Bah! Spits too small for big fire like this. You go bring me spears!")
            options(
                DialogueOption("own_spears", "Get your own spears!"),
                DialogueOption("fine_spears", "Fine, I'll get some spears for you.", "Fine, I'll get some spears for you. How many do you need?"),
            )

        label("own_spears")
            npc("Annoying creature - you get logs but no spears? What, you worry you hurt yourself with sharp stick?")

        label("fine_spears")
            npc("Ummm... Uhhh... Errrrrr...")
            player("Look, I don't have all day. How about I just bring you 4 and you can see how you get on.")
            npc("How many is dat again? Me forget wiv de big numbers.")
            player("Four, as in 1, 2, 3, 4. It's the number of, um, eyes you'd have if you had, uh, two more eyes.")
            npc("Oh yeah, dat good number. Bring me 4 spears, den. Any kind.")
            exec { player, _ -> setStage(player, SPEARS_ASKED) }
            player("Okay, will do. Glad to have that sorted. Any idea how many chompies you'll want?")
            npc("Ugh, too much thinky-thinky all at once, human! I only need couple chompies, me think. Ask later, when you have de spears.")

        label("spears_none")
            npc("You gots de spearses, human?")
            options(
                DialogueOption("no_spears", "I'm afraid I don't have any spears for you yet."),
                DialogueOption("how_many_spears", "How many spears did you want?", "How many spears did you want? I forgot."),
            )

        label("no_spears")
            npc("Well, me not expect much from tiny head creature like you.")

        label("how_many_spears")
            npc("Poor, tiny creature. Not much space in head for rememberin. Me needs double number of eyes in your head.")
            player("Gotcha. Now, while we're at it, any idea of how many chompies you'll want?")
            npc("Ugh, too much thinky-thinky all at once, human! I only need couple chompies, me think. Ask later, when you haves de spears.")

        label("spears_some")
            npc("You gots de spearses, human?")
            player("I'm afraid I don't have all 4 of them yet.")
            npc("Hurry up, den! Me bored. Want to get cooking. And don't bring me any of dem poison spears or banknotes - me wants nice, clean, real spears.")

        label("spears_noted")
            npc("You gots de spearses, human?")
            player("I've got some spears right here.")
            npc("I not take de banknotes! I no can cook foods on little pieces of paper.")

        label("spears_give")
            npc("You gots de spearses, human?")
            player("I've got the spears right here.")
            npc("You not get de spearses back, human. Dat okay?")
            options(
                DialogueOption("keep_spears", "No, I'd like to keep hold of my spears after all.", "Um, actually, I'd like to keep hold of my spears after all."),
                DialogueOption("give_spears", "Yes, I'd like to give 4 spears to Chargurr.", skipPlayer = true),
                title = "Are you sure you want to give Chargurr your spears?"
            )

        label("keep_spears")
            npc("You waste time, human! Hurry up and bring me some spearses I can use or else I cook YOU for dinner!")

        label("give_spears")
            npc("Thank you, human! Just put dem right up in big trees, over fire pit, den come right back.")
            player("No problem.")
            exec { player, _ ->
                var left = 4
                for (id in SPEARS) {
                    val n = minOf(left, amountInInventory(player, id))
                    if (n > 0 && removeItem(player, Item(id, n))) left -= n
                }
                if (left == 0) { animate(player, 827); setStage(player, SPIT_BUILT) }
            }

        label("chompies")
            npc("Now all I needs is chompy bird. You get those next for me, okay?")
            options(
                DialogueOption("tired", "Look, I'm really tired of fetching things for you."),
                DialogueOption("of_course_chompy", "But of course! I'll bring you some chompy birds.", "But of course! I'll bring you some chompy birds. How many do you need?"),
            )

        label("tired")
            npc("Pwetty pwease? Just dis once?")
            options(
                DialogueOption("no", "NO!"),
                DialogueOption("of_course_chompy", "Well, alright then.", "Well, alright then. How many do you need?"),
            )

        label("no")

        label("of_course_chompy")
            npc("Uhhhhm... Errrr... Ummm...")
            player("...Yes?")
            npc("Mmmmm.. How many eyes do you have if you *not* have extra eyes?")
            player("Two. I have two eyes.")
            npc("Yeah, me think dat sounds like a good number. Me wants 2 chompies, den.")
            exec { player, _ -> setStage(player, CHOMPIES_ASKED) }
            player("Okay, sure. Two chompy birds, coming right up.")

        label("chompies_none")
            npc("You got de chompies for me?")
            player("Not yet; how many did you want, again?")
            npc("Same as number of your thumbsies. Quit playing around, human! Me belly rumbling.")
            player("Oh, that's right. Don't worry, I'll be back with your 2 chompy birds in a jiffy.")

        label("chompies_noted")
            npc("You got de chompies for me?")
            player("You don't happen to take banknotes, do you?")
            npc("Me not think so - piece of paper not very tasty.")

        label("chompies_one")
            npc("You got de chompies for me?")
            player("I've made a start but I don't have all of them yet.")
            npc("You know I no good at counting! Get dem all and I take dem then.")
            player("Okay, I'll be back with your 2 chompy birds before you know it.")

        label("chompies_cooked")
            npc("You got de chompies for me?")
            player("I've got some lovely chompy right here.")
            npc("You not trying to give me dat cooked chompy, is you?")
            player("Um, well, so what if i were?")
            npc("It no good! i need de FRESH chompy so i can cooks it nice and good!")
            player("Right, okay, I'll be back with 2 raw chompy birds for you.")

        label("chompies_give")
            npc("You got de chompies for me?")
            player("Sure do! Shall I put 'em up for you?")
            npc("Yes, please...den come talk to me again.")
            exec { player, _ -> if (removeItem(player, Item(Items.RAW_CHOMPY_2876, 2))) { animate(player, 827); setStage(player, CHOMPIES_ON) } }
            player("Why was I afraid you were going to say that?")

        label("light_it")
            player("Okay, I've fetched your logs, got your spears and brought you some raw chompies. I suppose you'll want something else, now?")
            npc("Relax, human, you too tense! All you need do now is start de fire so I can cooks the birdies.")
            player("That's all?")
            npc("Dat's all.")
            player("Alright, then. That I can do.")

        label("lit")
            player("The fire's all lit and ready to go.")
            npc("Thank you very much, human. You more useful than you look!")
            player("Thanks, um, I think. Anything else you need?")
            npc("No, me okay now, but maybe bossy human lady have more for you to do - she always complaining about something.")
            player("Somehow, that doesn't surprise me. I'll go speak to Balnea then.")
            npc("Hey, human, you don't forget to come back when we open I give you good deal if you want meat - or give you shiny pretties if you has some meats to sell.")
            player("Thanks, I'll keep that in mind.")

        label("thanks")
            npc("Thank you for your help, human. You come back when we open, I give you good deals if you want meat - or have some you want to get rids of.")
            player("Thanks, I'll keep that in mind.")

        label("after")
            npc("Now we open, you want some meat? I cook for you or you cook dem yourself! I also give shiny pretties if you have meats you no want.")
            options(
                DialogueOption("shop", "Sure, show me what you've got.", skipPlayer = true),
                DialogueOption("later", "Maybe later."),
            )

        label("shop")
            exec { player, _ -> Shops.openId(player, 80) }

        label("later")
            npc("Later fine. Me not going nowheres.")
    }
}

// ------------------------------------------------------------------------------------------------ Snurgh

class SnurghDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            val stripy = amountInInventory(player, Items.STRIPY_FEATHER_10087)
            loadLabel(player, when {
                s < HOTEL -> "pre"
                s == HOTEL -> if (getAttribute(player, "/save:afr:snurgh-met", false)) "fluffsies" else "meet"
                s == FEATHERS_ASKED -> when {
                    stripy >= 8 -> "give"
                    stripy > 0 && inInventory(player, Items.FEATHER_314) -> "some_plus_other"
                    stripy > 0 -> "some"
                    inInventory(player, Items.FEATHER_314) -> "other"
                    else -> "none"
                }
                s < SALON -> "steaks"
                s < COMPLETE -> "thanks"
                else -> "after"
            })
        }

        label("pre")
            npc("Outta de way, human. Dis place not open yet!")
            player("That's not very friendly.")
            npc("Me said OUTTA DE WAY! You no can sleep here!")
            player("Alright, alright! Keep your hat on! I never said I wanted to.")

        label("meet")
            exec { player, _ -> setAttribute(player, "/save:afr:snurgh-met", true) }
            player("I heard you may need a bit of help?")
            npc("Dat Balnea-woman tell me to make comfsy pillows for little, softy human heads. I try use good, raw meat - is softest thing I knows.")
            player("Um, doesn't that smell a bit in the morning?")
            npc("Of course it smell in the morning! Me thought dat an extra bonus!")
            player("Riiiight. So, for those of us who don't like to start the morning with a faceful of rotting flesh, have you thought about making some pillows from, oh, say, FEATHERS? I know it's a radical idea.")
            npc("Hmm, feathers - okay, maybe. Not attract so many flies. Yes, feathers good - just might work! Good idea from such small, softy head, human. So, you bring me some fluffsies, then, human?")
            goto("feathers")

        label("fluffsies")
            npc("So, you bring me some fluffsies, then, human?")
            goto("feathers")

        label("feathers")
            options(
                DialogueOption("sure", "Sure, I'll bring you some feathers.", "Sure, I'll bring you some feathers. I dread to ask this, but how many do you need?"),
                DialogueOption("yourself", "Can't you get them yourself?"),
            )

        label("sure")
            npc("I think me need big pile - maybe, uh, well...I needs...about same number of fluffsies as number of legs on creepy- crawly spider?")
            player("I knew a simple answer would be too much to ask. I'll bring you 8 and see how that suits. Does that work for you?")
            exec { player, _ -> setStage(player, FEATHERS_ASKED) }
            npc("Yeah, but don't bring chompy fluffsies - dey too itchy- itchy. Need stripy fluffsies from waggy-tail birdy.")
            player("You want feathers from a tropical wagtail? Why can't you use any old feathers?")
            npc("Why you still talking, not out getting de fluffsies, human? You making me want use YOU for pillow!")
            player("I see I'll be getting nowhere fast with this line of questioning.")

        label("yourself")
            npc("No, dis little hat thing too tight for me to go hunting birdies. It make me grouchy.")
            player("Oh, of course. Why do I even bother asking?")

        label("none")
            npc("Where's de fluffsies from de waggy-tail birdy?")
            player("Hold your horses! I'm on it.")
            npc("What you standing there talking about mythical creatures for, human? ME WANTS DE FLUFFSIES!")

        label("other")
            npc("Where's de fluffsies from de waggy-tail birdy?")
            player("I don't have any stripy feathers, but I've got some others that you could have.")
            goto("other_feathers")

        label("other_feathers")
            npc("Me no want fluffsies from strange birdies! Me want stripy fluffsies from de waggy tail!")
            player("But-")
            npc("No but! Get out of face until you have some stripy fluffsies from de little bitty waggy-tail birdy.")

        label("some")
            npc("You gots de stripy fluffsies from de waggy-tail birdies?")
            player("I've made a start, but I don't have all 8 yet.")
            npc("Counting to de big, big numbers make me angry. Go away, human, an' come back when you has ALL de fluffsies.")

        label("some_plus_other")
            npc("You gots de stripy fluffsies from de waggy-tail birdies?")
            player("I've made a start, but I don't have all 8 yet.")
            npc("Counting to de big, big numbers make me angry. Go away, human, an' come back when you has ALL de fluffsies.")
            player("I've got some other feathers you can have, if that would help.")
            goto("other_feathers")

        label("give")
            npc("You gots de stripy fluffsies from de waggy-tail birdies?")
            player("As a matter of fact, I do.")
            npc("Good, you gives me now.")
            exec { player, _ -> if (removeItem(player, Item(Items.STRIPY_FEATHER_10087, 8))) setStage(player, FEATHERS_GIVEN) }
            npc("Thank you very much. I go make de pillows for de little softy human heads now!")
            player("Glad to help. Anything else you need?")
            npc("No, not unless human want some leftover steak. It bit smelly, not so good for eating, but still soft an' comfsy if you no have any feathers.")
            player("I...think I'm alright, thanks. I should probably touch base with Balnea and let her know you're sorted.")

        label("steaks")
            npc("Does human want de leftover steaks? Dey a bit smelly, not so good for eating, but still soft an' comfsy for sleeping on. Still be okay for few more days, at least, me thinks.")
            player("I...think I'm alright, thanks. I should probably touch base with Balnea and let her know you're sorted.")

        label("thanks")
            npc("Thanks for de help, human. Nice fluffsies make good comfsy pillows. Dey's gonna be less smelly in de morning, too.")
            player("Glad to help. Good luck finishing them up!")

        label("after")
            player("How's business?")
            npc("Is okay. De sleepers like de fluffsie pillows. Dey good for small, soft heads like yours. You big help to Snurgh. If you ever wants to try dem out, you can stay free anytime.")
            player("Why, thank you. I'll keep that in mind.")
    }
}

// ------------------------------------------------------------------------------------------------ Kringk

class KringkDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            val bones = amountInInventory(player, Items.WOLF_BONES_2859)
            val furs = count(player, Items.TATTY_LARUPIA_FUR_10093, Items.LARUPIA_FUR_10095)
            loadLabel(player, when {
                s < SALON -> "pre"
                s == SALON -> "tools"
                s == SALON_ASKED -> when {
                    bones >= 4 && furs >= 8 -> "everything"
                    bones > 0 || furs > 0 -> "some"
                    count(player, Items.WOLF_BONES_2860, Items.TATTY_LARUPIA_FUR_10094, Items.LARUPIA_FUR_10096) > 0 -> "noted"
                    else -> "some"
                }
                s < COMPLETE -> "thanks"
                else -> "after"
            })
        }

        label("pre")
            player("What's going on here?")
            npc("Me very busy. No have time to talk to puny creature like you.")
            player("Well, excuse me!")
            npc("No excuse for you - you in my way.")

        label("tools")
            npc("How I do hair wiv no tools?")
            player("I don't know, how *do* you do hair with no tools?")
            npc("Me not know! Dat what me asking you!")
            player("That's a pretty poor joke.")
            npc("It not a joke! It a problem!")
            player("Ah, I see. So, might I surmise that you need me to get some things for you?")
            npc("Aww...would you do dat for me?")
            options(
                DialogueOption("wind_up", "Of course not; I was just asking so that I could wind you up!"),
                DialogueOption("happy", "Why, sure, I'd be happy to help."),
            )

        label("wind_up")
            npc("Tell you what, human. You come back here as soon as we open. Me give you a free sample of what I can do to little human heads.")
            player("Um, I think all my hairdressing needs are being met at present, but thank you for the offer.")

        label("happy")
            npc("Good, good! Can make nice brush for hair with some pretty wolfsie bones and some spiney lup-lup furses. De spines really good for tearing out tangles in hair of customer.")
            player("Um, eek!")
            npc("What, you going to sit and talk all day or is you going to get de wolfsie bones and lup-lup furses?")
            player("Lup-lup furses? Do you mean spined larupia fur?")
            npc("Is what I said.")
            player("Right... Okay, wolf bones and spined larupia fur. How many of each?")
            npc("One...two...unngh! Human go away and just bring bones and furses. No make Kringk count - counting hurts head!")
            player("But, can't you just give me an idea of how many you need?")
            exec { player, _ -> setStage(player, SALON_ASKED) }
            npc("Me not know! Handful of wolfsie bones - maybe as many as de number of webby foots on a platypus? And double dat number of furses?")
            player("Alright, fine; 4 wolf bones and 8 spined larupia furs, coming up.")

        label("some")
            npc("How you doing wiv de stuffs you promised me, human?")
            player("I've made a start, but I don't have everything yet.")
            npc("Huh? Why you not bring everything?")
            player("You're right; how silly of me to think that you would find it convenient to have a partial delivery, before collecting the rest of your order.")
            npc("Dat sentence too long for me to think about. You go away, get all stuff and bring it here, okay?")
            player("Okay.")

        label("noted")
            npc("How you doing wiv de stuffs you promised me, human?")
            player("You don't happen to take banknotes, do you?")
            npc("How I supposed to make hair brush with piece of paper?")
            player("I'll take that as a no then.")

        label("everything")
            npc("How you doing wiv de stuffs you promised me, human?")
            player("I've got everything right here.")
            npc("Well? Can I have them?")
            options(
                DialogueOption("can", "You sure can!"),
                DialogueOption("cant", "You sure can't.", "You sure can't!"),
            )

        label("can")
            exec { player, _ ->
                var furs = 8
                for (id in intArrayOf(Items.TATTY_LARUPIA_FUR_10093, Items.LARUPIA_FUR_10095)) {
                    val n = minOf(furs, amountInInventory(player, id))
                    if (n > 0 && removeItem(player, Item(id, n))) furs -= n
                }
                if (furs == 0 && removeItem(player, Item(Items.WOLF_BONES_2859, 4))) setStage(player, SALON_DONE)
            }
            npc("Thank you much, little creature. Dis very helpful.")
            goto("kringk_thanks")

        label("kringk_thanks")
            player("Glad to help. Anything else you ogresses need around here?")
            npc("No, me think we all good. You can tell dat Balnea-human dat we got all de stuffs we need.")
            player("Great, I'll do that.")

        label("cant")
            npc("You should know. Me no have sense of humour, creature.")
            player("Aw, that must be so dismal for you.")

        label("thanks")
            npc("Thank you much for all de stuffs, little creature. It very helpful.")
            goto("kringk_thanks")

        label("after")
            npc("I would offer haircut, but it hard to do style for puny human with puny head.")
            npc("Me know. You want wig intead? Me give you big-big discount!")
            options(
                DialogueOption("wig", "Yes, please.", skipPlayer = true),
                DialogueOption("no_wig", "No, thank you."),
                title = "Would you like to buy an ogre wig for 50 gp?"
            )

        label("wig")
            exec { player, _ ->
                loadLabel(player, when {
                    amountInInventory(player, Items.COINS_995) < 50 -> "poor"
                    freeSlots(player) < 1 -> "full"
                    removeItem(player, Item(Items.COINS_995, 50)) && addItem(player, Items.OGRE_WIG_12559) -> "sold"
                    else -> "poor"
                })
            }

        label("poor")
            npc("You no have enough shiny pretties, human.")

        label("full")
            npc("You no have enough room to hold it, human. Come back when you have space.")

        label("sold")
            npc("There you go. Nice wig for you, made from de freshest wolfsie bones.")

        label("no_wig")
    }
}

/** Grimechin under the salon's hairdryer. */
class GrimechinDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("So, how do you like what's, um, being done to your head?")
        npc(7063, "Quit talking to goblin, ${name(player)}. If she moves her head, she mess up work.")
        player("Oh, sorry! I would never dream of interfering in the creative process.")
    }
}

/** The salon customer under the other hairdryer. */
class SalonCustomerDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Hello, there.")
        player("Hello?")
        player("Hello.")
        player("I don't think she can hear me under there.")
    }
}

// ------------------------------------------------------------------------------------------------ Seegud

class SeegudDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s < SEEGUD -> "pre"
                s == SEEGUD -> "explain"
                s == STONES_TOLD -> "how_doing"
                s == MISCHIEF -> "wrong"
                s == SWAPPED -> "swapped"
                s == BUGS_CLEARED -> "sorted"
                s < COMPLETE -> "thanks"
                else -> "after"
            })
        }

        label("pre")
            player("Hello, there! Nice day, isn't it?")
            npc("Hmph, it an okay day. Not so sure is nice day. Bit sticky, bit hot. Makes my bones itch.")
            player("Makes your bones...itch? How does that work?")
            npc("When you get old, you understand.")

        label("explain")
            player("So, Balnea tells me you know how to get rid of those annoying insects hovering around the pools?")
            npc("Yes-yes, me surprised you humans haven't figured out about buzzy buzzy-repelling smoke for yourselfs. You not have nice, tough skin like ogres.")
            player("Yes, well, we're generally smart enough to not build our towns in the middle of insect-infested mud pits.")
            npc("Pah! When you tough like ogres, you no worry about a few little buzzy-buzzies.")
            player("Yeah, okay, so ogres are tough and wonderfully bug- proof; humans are soft little bundles of insect bait.")
            npc("Now you understand!")
            player("Great. So, how do I get rid of these pesky little things?")
            goto("pools")

        label("pools")
            npc("Listen close, I give you instructions. You may notice dat we have several different pools here. Each pool is made up of different stuffs. An' each pool attracts different type of buzzy-buzzies.")
            player("All the bugs look pretty much the same to me.")
            npc("Pah! Shows what you know, human. Dey may not look different, but it take different thing to get rid of each kind of buzzy.")
            player("What do you mean?")
            npc("By each pool, you find fire pit where you need start fire, burning stuffs to make de smells dat buzzy-buzzies hate most.")
            player("How do I know what to burn?")
            npc("Dat easy. I do all de hard work for you already. I too busy an' too old to keep walkin' around, keepin' fires goin', an' it difficult to remember what to burn where. So, I left piles of stones by each fire pit dat remind me what to burn.")
            player("Piles of stones?")
            npc("Yes, I use different colours and shapes for each stuffs I have to burn. All you need do is look at pile of stones, see what colours there are. I use different type of stone for each material.")
            player("So, what stones stand for what material?")
            npc("Listen close an' I tells you.")
            goto("rocks")

        label("rocks")
            npc("When you see long, brown rock: add euc'lyptus log to fire. Every fire needs euc'lyptus log. When you see green, lump-shaped rock: add fever grass. When you see red, round rock: use primweed.")
            npc("When you see yellow, egg-shaped rock: put in tansymum. When you see orange, squarish rock: add stinkbloom. When you see tall, purple rock: add lavender to de fire.")
            exec { player, _ -> AsAFirstResort.stones(player); setStage(player, STONES_TOLD) }
            player("Okay, I think I've got that. I'll go look for these piles of stones and start some fires.")
            npc("Good-good. Come back if you forget. It a lot to keep in head all at once.")

        label("how_doing")
            npc("How you doing getting rid of de buzzy-buzzies?")
            options(
                DialogueOption("pools", "Can you please remind me how to get rid of these insects?", skipPlayer = true),
                DialogueOption("remind_rocks", "Could you please remind me what items go with which rock?"),
            )

        label("remind_rocks")
            npc("Of course. Listen close dis time.")
            goto("rocks")

        label("wrong")
            player("There seems to be something wrong. I tried to start the fire as you suggested, but it didn't work and those little ogre children are acting rather suspiciously.")
            npc("Hmm. Me see. Little wee ogre childs often very up-to-no- good these days. Not like when I was wee ogre childs - we very good then.")
            player("Yes, I'm sure you were. That hardly helps us now, though, does it?")
            npc("No, not so much.")
            player("So, what's the bottom line, here?")
            npc("I say dat those little ogre childs undo all me hard work - mix up my rocks. Too bad for you. You going to have to find out what they did.")
            player("So, can you remember what materials had to be burnt at each pool? If you could just tell me what needs burning where, I could build the fires.")
            npc("Afraid dat a bit difficult. Too many fires, lots of different things to burn. I remembers one thing - every fire need euc'lyptus log, but apart from that, it not easy to remember what went where. Dat's why I make the stone piles. Need something to aid memory.")
            player("You don't remember what went where? This is hopeless! I can't try every combination of materials with each fire pit and just hope one of them works!")
            npc("Hmm...let me think. Dis may not be as bad as it seems. Ogre childs, dey playful and mischievous, but not really bad-hearted. Also, young ogre childs don't have tough skin yet. Dey wouldn't want buzzy-buzzy bites when using pools any more than you, human.")
            player("So, what are you thinking?")
            npc("Maybe we lucky and dey not make too much of a mess of things. Perhaps they just switch around which stone means which burning stuffs. If so, all you need do is figure out what stone dey swapped for what.")
            exec { player, _ -> AsAFirstResort.writeAnswers(player); setStage(player, SWAPPED) }
            player("Ah, I see! If they've just switched what stone represents which item, I just need to figure out what each stone means now!")
            npc("Dat right, human. Good luck!")

        label("swapped")
            npc("How you doing wiv de buzzy-buzzies, human?")
            options(
                DialogueOption("okay", "Oh, I'm doing okay, I guess."),
                DialogueOption("stuck", "I think I'm a little stuck.", "I think I'm a little stuck. Can you help me at all?"),
                DialogueOption("items", "What are the different items that can be burned to repel insects?"),
            )

        label("okay")
            npc("Just okay?")
            player("Yup, just okay.")
            npc("Huh.")

        label("stuck")
            npc("Sure, me try. What de problem?")
            options(
                DialogueOption("explain_again", "Can you explain what I should be doing again?", "I think I'm a little stuck. Can you explain what I should be doing again?"),
                DialogueOption("remember", "Don't you remember anything about what things went in which fire?", skipPlayer = true),
                DialogueOption("items", "What are the different items that can be burned to repel insects?"),
            )

        label("explain_again")
            npc("No problem wiv dat. Okay. So you remember, I set out piles of different-coloured rocks by each pool?")
            player("Yes. Each different rock corresponds to something that needed to be put on the fire.")
            npc("Right. I told you what colour rock stood for which material you put on fire.")
            player("Yeah, and I tried your scheme. It didn't work and those little ogre children started giggling in the most unhelpful way.")
            npc("Yes, yes. I think I know de problem. Ogre childs mixed up de colours. Where I put down green rock, dey trade for maybe red rock. Or yellow rock. Or orange rock. Me not know.")
            player("So, all I need to do is figure out which rock stands for which item that needs to be put on the fire. But how will I know I'm right?")
            npc("Dat de easy part: when you right, de buzzy-buzzies disappear!")
            player("Oh, yeah, of course.")

        label("remember")
            npc("It very difficult. Dat why me leave pile of stones.")
            player("That doesn't help at all!")
            npc("Me remember one thing dat may be useful - each and every fire pit needs to have euc'lyptus logs. So, if you find de same type of stone at each fire pit, you know it must be euc'lyptus!")
            player("Oh, that is helpful! Thank you.")

        label("items")
            npc("Easy. You can burn tansymum, fever grass, stinkbloom, lavender, primweed and euc'lyptus logs on de fire pits near de pools.")
            player("Excellent. Thanks.")

        label("sorted")
            player("I've sorted out that insect problem for you.")
            npc("Thank you much, human! You may be scrawny, but you not bad thinker. I make sure the little ogre childs keep fires lit so buzzy-buzzies stay away.")
            player("That sounds like a good idea.")
            exec { player, _ -> setStage(player, BUGS_REPORTED) }
            npc("You can tell Balnea-woman dat de buzzy-buzzies have buzzed their last.")
            player("Will do. Thanks for your help.")

        label("thanks")
            npc("Thank you much, human. You may be scrawny, but you not bad thinker. I make sure de little ogre childs keep fires lit so buzzy-buzzies stay away.")
            player("That sounds like a good idea.")

        label("after")
            npc("Thank you much, human. You may be scrawny, but you not bad thinker.")
            options(
                DialogueOption("ta", "Thanks!"),
                DialogueOption("about_pools", "Can you tell me about these pools?"),
            )

        label("ta")

        label("about_pools")
            npc("Of course. Which pool you want know about?")
            goto("pool_menu")

        label("pool_menu")
            options(
                DialogueOption("bandos", "Bandos pool", "Can you tell me about the red Bandos pool, please?"),
                DialogueOption("salt", "Salt-water spring", "Can you tell me about the salt-water spring, please?"),
                DialogueOption("mud", "Mud bath", "Can you tell me about the mud pool, please?"),
                DialogueOption("sulphur", "Sulphur spring", "Can you tell me about the sulphur spring, please?"),
                DialogueOption("thermal", "Thermal bath", "Can you tell me about the thermal bath, please?"),
            )

        label("bandos")
            npc("Oh, dat de most mysterious of all pools here - it infused with energy of Bandos. Anyone who takes bath in dat pool can be recognised as one of Bandos' own. No follower of Bandos will raise hand against you when you purified with dat water.")
            player("Interesting.")
            goto("know_about")

        label("salt")
            npc("Dat pool very interesting - is fed by source under surface of water. You feel it moving fast when you bathe there. We take swim in that pool if we know we have long way to run. Always seems like one not get so tired quickly after bath in fast waters.")
            goto("know_about")

        label("mud")
            npc("Dat a very useful pool for young creatures who like to hunt. Mud very good at disguising smells. You take a swim in de mud, you find de little creatures nearly jump into your traps.")
            goto("know_about")

        label("sulphur")
            npc("Hmm, yes, dat an interesting pool, human. Mostly used by ogre shamans and mystics like me, though some like to bathe in it because it smell so nice.")
            player("It smells like horrible rotten eggs that have been marinated in swamp gas!")
            npc("Yes, very lovely smell - and lasts long time!")
            player("Uh, right.")
            npc("It also good place to go if you feeling empty in spirit. Me think you humans use altars? We ogres sometimes use pools like this one.")
            goto("know_about")

        label("thermal")
            npc("Ah, dat pool very pure and it runs deep - you can tell by de turquoise colour. You relax in dat pool for a while, you feel much better.")
            npc("Ogres use dat pool for many, many years to cure all sorts of ailments. If you poisoned, if you diseased, if you hurt, you just take a swim - you feel better than ever, me promise!")
            goto("know_about")

        label("know_about")
            npc("Anything else you want know about?")
            options(
                DialogueOption("yes_please", "Yes, please."),
                DialogueOption("no_thanks", "No, thanks.", "No thanks."),
            )

        label("yes_please")
            npc("Sure thing! Which pool you want know about?")
            goto("pool_menu")

        label("no_thanks")
    }
}

// ------------------------------------------------------------------------------------------------ the ogre children

/**
 * Every child of Oo'glog. Chomp and I'rk are the two who swapped Seegud's stones; after the opening each child talks
 * about the pool it plays by ([pool]: 0 mud, 1 sulphur, 2 Bandos, 3 salt-water, 4 thermal).
 */
class OgreChildDialogue(private val pool: Int, private val mischievous: Boolean) : DialogueLabeller() {
    private val random = RandomFunction.random(9)

    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s in MISCHIEF until BUGS_CLEARED -> if (mischievous) "taunt" else "hint"
                s in BUGS_CLEARED until COMPLETE -> "fires_lit"
                s >= COMPLETE -> "after"
                else -> "before"
            })
        }

        label("before")
            npc("Hi, human.")
            player("Hi, ogre.")
            goto("how_are_you")

        label("how_are_you")
            player("How are you today, little ogre?")
            exec { player, _ -> loadLabel(player, "random$random") }

        label("random0")
            npc("Can I have some shiny pretties, human?")
            player("What makes you think I'd give my shiny pretties to you?")
            npc("That skinny lady at de bank say visitors bring lots of shiny pretties with them when they come visit Oo'glog. Me want my share!")
            player("Ah, you see, I've given your share to that skinny lady at the bank; you'll have to ask her for it yourself. Make sure you ask really loudly and growl at her every time she uses a word you don't understand, okay?")
            npc("Yay! Thanks human. I'm gonna get my shiny pretties, even if I have to growl all afternoon.")
        label("random1")
            npc("Fine, please and thank you very much, madam sir!")
            player("You're very...polite.")
            npc("Me know! Me practising! Balnea say I can have job in Customer Rations when I grow up if me polite enough.")
            player("Don't you mean 'Customer Relations'?")
            npc("Blechh! Dat not sound near as tasty as 'Customer Rations'. Me not sure me want de job after all.")
        label("random2")
            npc("Hey, human. What did you bring me?")
            player("Hmm, let me think carefully about this. Oh, yes, I remember, now! Absolutely nothing.")
            npc("Aw, shucks.")
        label("random3")
            npc("How does it feel to be so puny wee small, human?")
            player("Oh, I dunno. How does it feel to be so incredibly dense?")
            npc("Uhh...what dat s'pposed to mean?")
            player("Never mind.")
        label("random4")
            npc("Me like pie!")
            player("Doesn't everyone?")
            npc("Pie! Pie! Pie! Pie! Pie!")
            player("Yes, dear, pie.")
        label("random5")
            npc("Me wanna go visit Fycie 'n Bugs!")
            player("Yes, they're both delightful individuals.")
            npc("Will you take me to see dem, human?")
            player("Didn't your mother ever teach you not to talk to strangers?")
        label("random6")
            npc("Me wants CHOMPY for dinner!")
            player("Me hopes you GETS chompy for dinner!")
            npc("What you talk weird like dat for, human? You sound silly!")
        label("random7")
            npc("Not so very good. Me just drop me lunch in de pool.")
            player("Ew...I think I can see it floating over there.")
            npc("Oh, thank you human! I have it as a snack next time I go for swim!")
        label("random8")
            npc("You very cute, little creature. Me want to have a human as a pet. What you doing, human? You busy? You want be my little pet human creature?")
            player("Uh...I think I'm busy at the moment.")
            npc("Pwetty please?")
            player("Look, sorry to disappoint, but this isn't going to happen.")
            npc("Aw, you no fun, human.")

        label("taunt")
            npc("Hi, human.")
            player("Yeah, hi. Say, something seems to be wrong with the rocks Seegud left by the fire pits. You wouldn't be able to help me out, would you?")
            exec { player, _ -> loadLabel(player, "taunt${random % 5}") }
        label("taunt0")
            npc("BWAAAHAHAHA! You never gonna figure out what we dids to de coloured rocks, human.")
            goto("veeery")
        label("taunt1")
            npc("Hee-hee *snort* haw! You never gonna keep buzzy-buzzies away with fires like you making!")
            goto("veeery")
        label("taunt2")
            npc("Human not so smart after all, heh! You might as well gives up now.")
            goto("veeery")
        label("taunt3")
            npc("Somefin' wrong, human? What, your little head not have enough brains to figure it out?")
            goto("veeery")
        label("taunt4")
            npc("Tee-hee-HEE-hee-haw! Dis de funniest thing I ever saw, you running around Oo'glog like dat, making bad fires.")
            goto("veeery")
        label("veeery")
            player("Oh, thank you. Veeeeerrrrry helpful.")

        label("hint")
            npc("Hi, human.")
            player("Yeah, hi. Say, something seems to be wrong with the rocks Seegud left by the fire pits. You wouldn't be able to help me out, would you?")
            npc("Why not you try lighting de fire by de thermal bath first? It only take two things to make it burn, and you already know each fire need euc'lyptus logs.")
            player("Which one is the thermal bath?")
            npc("It de bluey-greeny, steamy pool.")
            player("Thanks. I'll get right on it.")

        label("fires_lit")
            npc("Hi, human.")
            player("Yeah, hi. Say, something seems to be wrong with the rocks Seegud left by the fire pits. You wouldn't be able to help me out, would you?")
            npc("What you talkin' 'bout, human? All de buzzy-buzzy fires are already lit! Maybe you need talk to auntie Seegud.")
            player("Oh, uh, yeah... Okay, I feel a bit silly, now.")
            npc("An' you look a bit silly, too!")
            player("Gee, thanks.")

        label("after")
            npc("Hi, human.")
            player("Hi, ogre.")
            options(
                DialogueOption("how_are_you", "How are you today?", skipPlayer = true),
                DialogueOption("pool", POOL_QUESTION[pool], if (pool == 1) "Can you tell me about this stinky, green pool?" else POOL_QUESTION[pool]),
            )

        label("pool")
            exec { player, _ -> loadLabel(player, "pool$pool") }
        label("pool0")
            npc("Dat my favourite pool, dat is! It nice and sticky mud, very warm and comfy. It de muddiest mud around!")
            player("The muddiest mud?")
            npc("Plus, if you lie in de mud for a while, it much easier to sneaky-sneak hunt de creatures. De mud, it cover your awful human stink!")
            player("Huh! I'll have to try that sometime.")
        label("pool1")
            npc("What you mean, stinky? It smell delightful!")
            player("Um, right. Semantics aside, can you tell me anything about it?")
            npc("Oh, yeah, it very nice place to have bath. You smell pretty and mum say it refresh the soul.")
            player("What do you mean?")
            npc("Well, it a bit confusing, but mum say that dat taking bath here is as good as goin' to altar.")
        label("pool2")
            npc("Yeah, it red!")
            player("Yes, I can see that.")
            npc("Then why you ask, silly human?")
            player("Well, it's hard to explain. I just sense a strange energy coming from this pool. Do you know anything about it?")
            npc("Oh, well, it called de 'Bandos pool' round here. It s'pposed to be special-special. It hard to explain to human creature like you. Maybe you need talk to auntie Seegud. She explain good about these things.")
        label("pool3")
            npc("Yeah, sure, human! De water flows fast from underground. When you bathe here, it make you flow fast overground for long, long time.")
            player("Flow fast?")
            npc("You know, flow on your feetsies. Fast-like. Quick, like a bunny!")
            player("Are you talking about running?")
            npc("Yeah, run, flow - same thing. Have bath here, it not matter how heavy you are, how much you carry - you can flow long time!")
            player("Thanks, that's good to know.")
        label("pool4")
            npc("Yes, it very hot!")
            player("Yes. Hence the word 'thermal' as a descriptor. How terribly observant of you.")
            npc("Heat come up from belly of de ground, make you feel lots better when you swim in it.")
            player("What do you mean?")
            npc("Oh, it simple! You feel poisoned, you feel diseased or you just take beating in battle, just take bath in de hot water and you feel all better in no time. It easy to notice effect if you just try it out - but maybe you human types not smart enough to notice things much.")
            player("Ahem!")
            npc("Oo, no spread that cough to me - it sound bad! You better take a swim right now, feel better!")
    }
}

// ------------------------------------------------------------------------------------------------ the rest of Oo'glog

class FrawdDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (AsAFirstResort.done(player)) "after" else "pre") }

        label("pre")
            npc("Go away, human. Can't you see me busy here?")
            player("Oh, well, excuse me! My mistake entirely! Why would I ever think that someone standing behind a cash register might be interested in helping me?")

        label("after")
            npc("What you want, human?")
            options(
                DialogueOption("shop", "So what do you have for sale, then?", skipPlayer = true),
                DialogueOption("never", "Never mind."),
            )

        label("shop")
            exec { player, _ -> Shops.openId(player, 245) }

        label("never")
            npc("You a bit annoying, human; you know that?")
            player("Thanks. I try.")
    }
}

class MugghDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (AsAFirstResort.done(player)) "after" else "pre") }

        label("pre")
            npc("Hey, what you doing here? We not open yet.")
            player("Just having a nosey, really.")
            npc("You bring dat nose back here when we open for business. I fix you up good.")
            player("Fix me up?")
            npc("Yeah, me give you facial. Try to make your ugly face look bit nicer.")
            player("Charming.")

        label("after")
            npc("Hey, what you doing here? You want me give you facial?")
            options(
                DialogueOption("facial", "Why, sure, since you make it sound so delightful."),
                DialogueOption("later", "Um, maybe later."),
            )

        label("facial")
            exec { player, _ ->
                val head = player.equipment.get(core.api.EquipmentSlot.HEAD.ordinal)
                loadLabel(player, when {
                    head?.id == Items.MUD_12558 -> "already"
                    head != null -> "hat"
                    else -> "smack"
                })
            }

        label("hat")
            npc("Take dat thing off your head, human, else you no get facial.")

        label("already")
            npc("Silly human, you already gots face full of muds.")

        label("smack")
            exec { player, _ -> player.equipment.replace(Item(Items.MUD_12558), core.api.EquipmentSlot.HEAD.ordinal) }
            line("Muggh smacks a fistful of mud on your face.")

        label("later")
    }
}

class ThumpDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (AsAFirstResort.done(player)) "after" else "pre") }

        label("pre")
            npc(7061, "C'mere, human. Me need practice at dis massage thing. Me not sure how to do it without breaking spine of small, puny creatures.")
            player("I...think I'll take a rain check on that.")

        label("after")
            npc(7059, "RAAAAAAAGH!")
            npc(66, "Send...help...!")
    }
}

class DawgDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (AsAFirstResort.done(player)) "after" else "pre") }

        label("pre")
            npc("Grrrr!")
            npc(TESS_NPC, "Watch out, human; Dawg like human for breakfast.")

        label("after")
            player("Hi there, um, puppy... cat... thing. Good Dawg.")
            npc("Grrrr!")
            npc(TESS_NPC, "Huh, huh! Me think Dawg like you now.")
            player("He has a funny way of showing it!")
    }
}

class GlumDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (AsAFirstResort.done(player)) "after" else "pre") }

        label("pre")
            player("Do you know anything about this ship?")
            npc("No, I just waiting here for de humans who make it go to come back. I wanna ride when dey open for business.")

        label("after")
            npc("Stupid humans. Dey won't let me have a ride in de boat unless I gives dem lots of shiny pretties.")
            player("That's so often the way, I'm afraid.")
    }
}

/** The fire that failed by Seegud's own key: the children laugh. */
class MischiefDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("How strange! I followed Seegud's instructions perfectly, but something isn't right.")
        npc(CHOMP, "Hee hee hee *snort* hee!")
        player("Hmm, suspicious. Perhaps I should talk to Seegud and see if she knows what's going on.")
    }
}
