package content.quest.holygrail

import content.data.Quests
import content.quest.holygrail.HolyGrail.Companion.COMPLETE
import content.quest.holygrail.HolyGrail.Companion.CRONE
import content.quest.holygrail.HolyGrail.Companion.FAILED_TITAN
import content.quest.holygrail.HolyGrail.Companion.FEATHER
import content.quest.holygrail.HolyGrail.Companion.FINDING_PERCIVAL
import content.quest.holygrail.HolyGrail.Companion.GIVEN_WHISTLE
import content.quest.holygrail.HolyGrail.Companion.GRAIL
import content.quest.holygrail.HolyGrail.Companion.NAPKIN
import content.quest.holygrail.HolyGrail.Companion.SPOKEN_CRONE
import content.quest.holygrail.HolyGrail.Companion.SPOKEN_MERLIN
import content.quest.holygrail.HolyGrail.Companion.STARTED
import content.quest.holygrail.HolyGrail.Companion.TEA
import content.quest.holygrail.HolyGrail.Companion.WHISTLE
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType

/*
 * Talk-to dialogues of Holy Grail. Lines are the 2004 script's (King Arthur, Merlin, the knights of the Round Table,
 * the High Priest and the crone, Galahad, the fisherman, the Fisher King, Sir Percival and the people of the realm),
 * kept word for word.
 */

/** King Arthur: the start, the golden feather while Percival is missing, and the end. */
class KingArthurGrailDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = HolyGrail.stage(player)
            loadLabel(player, when {
                stage == 0 -> "start"
                stage >= COMPLETE -> "complete"
                stage == FINDING_PERCIVAL -> "percival"
                stage == GIVEN_WHISTLE && inInventory(player, GRAIL) -> "retrieved"
                else -> "progress"
            })
        }

        label("start")
            player("Now I am a knight of the round table, do you have any more quests for me?")
            npc("Aha! I'm glad you are here! I am sending out various knights on an important quest. I was wondering if you too would like to take up this quest?")
            options(
                DialogueOption("tell", "Tell me of this quest.", expression = ChatAnim.ASKING),
                DialogueOption("weary", "I am weary of questing for the time being...", expression = ChatAnim.SAD)
            )

        label("tell")
            npc("Well, we recently found out that the Holy Grail has passed into RuneScape world.")
            npc("This is most fortuitous!")
            npc("None of my knights ever did return with it last time. Now we have the opportunity to give it another go, maybe this time we will have more luck!")
            options(
                DialogueOption("accept", "I'd enjoy trying that."),
                DialogueOption("later", "I may come back and try that later.")
            )

        label("accept")
            exec { player, _ -> if (!startQuest(player, Quests.HOLY_GRAIL)) loadLabel(player, "end") }
            npc("Go speak to Merlin. He may be able to give a better clue as to where it is now you have freed him from that crystal.")
            npc("He has set up his workshop in the room next to the library.")

        label("later")
            npc("Be sure that you come speak to me soon then.")

        label("weary")
            npc("Maybe later then?")
            player("Maybe so.")

        label("complete")
            npc(ChatAnim.HAPPY, "Thank you for retrieving the Grail! You shall be long remembered as one of the greatest heroes amongst the Knights of the Round Table!")

        label("percival")
            player("Hello, do you have a knight named Sir Percival?")
            npc("Ah yes. I remember young Percival. He rode off on a quest a couple of months ago. We are getting a bit worried, he's not back yet...")
            npc("He was going to try and recover the golden boots of Arkaneeses.")
            player(ChatAnim.ASKING, "Any idea which way that would be?")
            npc("Not exactly. We discovered some magic golden feathers that are said to point the way to the boots...")
            npc("They certainly point somewhere.")
            npc("Just blowing gently on them will supposedly show the way to go.")
            exec { player, _ ->
                loadLabel(player, when {
                    freeSlots(player) == 0 -> "no_space"
                    hasAnItem(player, FEATHER).exists() -> "has_feather"
                    else -> "give_feather"
                })
            }

        label("no_space")
            npc("Free up some space and I'll give you a feather.")

        label("has_feather")
            npc("You've got one of the feathers somewhere - off you go.")

        label("give_feather")
            exec { player, _ -> addItem(player, FEATHER) }
            line("King Arthur gives you a feather.")

        label("retrieved")
            npc(ChatAnim.ASKING, "How goes thy quest?")
            player(ChatAnim.HAPPY, "I have retrieved the Grail!")
            npc(ChatAnim.HAPPY, "Wow! Incredible! You truly are a splendid knight!")
            exec { player, _ -> if (removeItem(player, GRAIL)) finishQuest(player, Quests.HOLY_GRAIL) }

        label("progress")
            npc(ChatAnim.ASKING, "How goes thy quest?")
            player("I am making progress, but I have not recovered the Grail yet.")
            npc("Well, the Grail IS very elusive, it may take some perseverance.")
            exec { player, _ -> if (HolyGrail.stage(player) != STARTED) loadLabel(player, "end") }
            npc("As I said before, speak to Merlin in the workshop by the library.")

        label("end")
    }
}

/** Merlin in his workshop beside the library. */
class MerlinGrailDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (HolyGrail.stage(player)) {
                COMPLETE -> "complete"
                GIVEN_WHISTLE -> "discovered"
                else -> "advice"
            })
        }

        label("complete")
            npc(ChatAnim.HAPPY, "Congratulations, brave knight, on aiding Camelot in so many ways! If we ever require help again, I will make sure to call upon you!")
            player(ChatAnim.HAPPY, "Thanks!")

        label("discovered")
            npc(ChatAnim.HAPPY, "My magic powers tell me that you have discovered the Grail! Take it to Arthur immediately!")

        label("advice")
            player("Hello. King Arthur has sent me on a quest for the Holy Grail. He thought you could offer some assistance.")
            npc(ChatAnim.HAPPY, "Ah yes... the Holy Grail...")
            npc(ChatAnim.HAPPY, "That is a powerful artefact indeed. Returning it here would help Camelot a lot.")
            npc(ChatAnim.HAPPY, "Due to its nature the Holy Grail is likely to reside in a holy place.")
            player(ChatAnim.ASKING, "Any suggestions?")
            npc(ChatAnim.ASKING, "I believe there is a holy island somewhere not far away... I'm not entirely sure... I spent too long inside that crystal! Anyway, go and talk to someone over there.")
            exec { player, _ -> if (HolyGrail.stage(player) == STARTED) HolyGrail.setStage(player, SPOKEN_MERLIN) }
            npc(ChatAnim.HAPPY, "I suppose you could also try speaking to Sir Galahad?")
            npc(ChatAnim.HAPPY, "He returned from the quest many years after everyone else. He seems to know something about it, but he can only speak about those experiences cryptically.")
            options(
                DialogueOption("thanks", "Thank you for the advice."),
                DialogueOption("where", "Where can I find Sir Galahad?", expression = ChatAnim.ASKING)
            )

        label("thanks")

        label("where")
            npc(ChatAnim.HAPPY, "Galahad now lives a life of religious contemplation. He lives somewhere west of McGrubor's Wood I think.")
    }
}

/** What each knight of the Round Table says while the Grail is being sought. */
class KnightGrailDialogue(private val knight: Int) : DialogueLabeller() {
    companion object {
        const val LANCELOT = 239
        const val GAWAIN = 240
        const val KAY = 241
        const val BEDIVERE = 242
        const val TRISTRAM = 243
        const val PELLEAS = 244
        const val LUCAN = 245
        const val PALOMEDES = 3787
        val ALL = intArrayOf(LANCELOT, GAWAIN, KAY, BEDIVERE, TRISTRAM, PELLEAS, LUCAN, PALOMEDES)
    }

    override fun addConversation() {
        val male = player?.isMale != false
        when (knight) {
            PELLEAS -> {
                npc(ChatAnim.HAPPY, "Greetings to the court of King Arthur!")
                exec { player, _ -> if (!HolyGrail.inProgress(player)) loadLabel(player, "end") }
                player("Any suggestions on finding the Grail?")
                npc("My best guess would be some sort of spell. Merlin is our magic expert. Ask him?")
                npc("Although having said that, I believe Galahad found its location once...")
                player(ChatAnim.ASKING, "Really? Know where I can find him?")
                npc("I'm afraid not. He left here many moons ago and I know not where he went.")
            }
            LUCAN -> {
                npc(ChatAnim.HAPPY, "Hello there adventurer.")
                player("I seek the Grail of legend!")
                npc(ChatAnim.HAPPY, "I'm afraid I don't have any suggestions...")
                player(ChatAnim.HAPPY, "Thanks. I'll try and find someone who does.")
            }
            KAY -> {
                npc(ChatAnim.HAPPY, "Good morrow ${if (male) "sirrah" else "madam"}!")
                npc(ChatAnim.HAPPY, "I hear you are questing for the Holy Grail?!")
                player("That's right. Any hints?")
                npc(ChatAnim.HAPPY, "Unfortunately not, Sirrah.")
            }
            TRISTRAM -> {
                npc(ChatAnim.HAPPY, "Hail Arthur, King of the Britons!")
                player(ChatAnim.ASKING, "Um... Hello.")
                exec { player, _ -> if (!HolyGrail.inProgress(player)) loadLabel(player, "end") }
                player("I am seeking the Grail...")
                npc("Good luck with that!")
            }
            LANCELOT -> {
                npc(ChatAnim.HAPPY, "Greetings! I am Sir Lancelot, the greatest Knight in the land! What do you want?")
                player("I am questing for the Holy Grail.")
                npc("The Grail? Ha! Frankly, little ${if (male) "man" else "lady"}, you're not in that league.")
                player(ChatAnim.ASKING, "Why do you say that?")
                npc("You got lucky with freeing Merlin but there's no way a puny wannabe like you is going to find the Holy Grail where so many others have failed.")
                player(ChatAnim.SAD, "We'll see about that.")
            }
            BEDIVERE -> {
                npc(ChatAnim.HAPPY, "May I help you?")
                exec { player, _ -> if (!HolyGrail.inProgress(player)) loadLabel(player, "end") }
                npc(ChatAnim.HAPPY, "You are looking for the Grail now adventurer?")
                player("Absolutely.")
                npc(ChatAnim.HAPPY, "The best of luck to you! Make the name of Camelot proud, and bring it back to us.")
            }
            PALOMEDES -> {
                npc(ChatAnim.HAPPY, "Hello there adventurer, what do you want of me?")
                player("I'd like some advice on finding the Grail.")
                npc(ChatAnim.HAPPY, "Sorry, I cannot help you with that.")
            }
            GAWAIN -> {
                npc(ChatAnim.HAPPY, "Good day to you ${if (male) "sir" else "madam"}!")
                player("I seek the Grail in the name of Camelot!")
                npc("The Grail? That is truly a noble quest indeed. None but Galahad have come close.")
                player(ChatAnim.ASKING, "Galahad? Who is he?")
                npc("He used to be one of the Knights of the Round Table, but he mysteriously disappeared many years ago.")
                player("Why would he quit being a Knight?")
                npc(ChatAnim.SAD, "That is a good question.")
                npc(ChatAnim.SAD, "I'm afraid I don't have the answer.")
            }
        }
        label("end")
    }
}

/** The High Priest of Entrana, and the crone who overhears him. */
class HighPriestGrailDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.HAPPY, "Many greetings. Welcome to our fair island.")
        player("Hello, I am in search of the Holy Grail.")
        npc(ChatAnim.HAPPY, "The object of which you speak did once pass through holy Entrana. I know not where it is now however.")
        npc("Nor do I really care.")
        npc(ChatAnim.NEUTRAL, CRONE, "Wait!")
        npc(ChatAnim.ASKING, CRONE, "Did you say the Grail? You are a Grail knight, yes? Well you'd better hurry. A Fisher King is in pain.")
        player(ChatAnim.ANGRY, "Well I would, but I don't know where I am going!")
        npc(ChatAnim.NEUTRAL, CRONE, "Go to where the six heads face, blow the whistle and away you go!")
        exec { player, _ -> if (HolyGrail.stage(player) == SPOKEN_MERLIN) HolyGrail.setStage(player, SPOKEN_CRONE) }
        options(
            DialogueOption("six_heads", "What are the six heads?", expression = ChatAnim.ASKING),
            DialogueOption("fisher_king", "What's a Fisher King?", expression = ChatAnim.ASKING),
            DialogueOption("searching", "Ok, I will go searching."),
            DialogueOption("whistle", "What do you mean by the whistle?")
        )

        label("six_heads")
            npc(ChatAnim.NEUTRAL, CRONE, "The six stone heads have appeared just recently in the world. They all face the point of realm crossing. Find where two of the heads face,")
            npc(ChatAnim.NEUTRAL, CRONE, "and you should be able to pinpoint where it is.")
            options(
                DialogueOption("fisher_king", "What's a Fisher King?", expression = ChatAnim.ASKING),
                DialogueOption("searching", "Ok, I will go searching."),
                DialogueOption("whistle", "What do you mean by the whistle?"),
                DialogueOption("realm", "The point of realm crossing?")
            )

        label("fisher_king")
            npc(ChatAnim.NEUTRAL, CRONE, "The Fisher King is the owner and slave of the Grail...")
            options(
                DialogueOption("six_heads", "What are the six heads?", expression = ChatAnim.ASKING),
                DialogueOption("searching", "Ok, I will go searching..", "Ok, I will go searching."),
                DialogueOption("whistle", "What do you mean by the whistle?")
            )

        label("whistle")
            npc(ChatAnim.NEUTRAL, CRONE, "You don't know about the whistles yet? The whistles are easy.")
            npc(ChatAnim.NEUTRAL, CRONE, "You will need one to get to and from the Fisher King's realm. They reside in a haunted manor house in Misthalin, though you may not perceive them unless you carry something from the realm of the Fisher King...")
            options(
                DialogueOption("six_heads", "What are the six heads?", expression = ChatAnim.ASKING),
                DialogueOption("fisher_king", "What's a Fisher King?", expression = ChatAnim.ASKING),
                DialogueOption("searching", "Ok, I will go searching.")
            )

        label("searching")
            npc(ChatAnim.NEUTRAL, CRONE, "Good luck with that.")

        label("realm")
            npc(ChatAnim.NEUTRAL, CRONE, "The realm of the Fisher King is not quite of this reality. It is of a reality very close to ours though... Where it is easiest to cross, THAT is a point of realm crossing.")
    }
}

/** Brother Galahad, west of McGrubor's Wood: tea for everyone, and the napkin for a Grail knight. */
class GalahadDialogue : DialogueLabeller() {
    private fun lacksNapkin(player: Player) = !inInventory(player, NAPKIN)

    private fun giveTea(player: Player) {
        addItemOrDrop(player, TEA)
        player.achievementDiaryManager.finishTask(player, DiaryType.SEERS_VILLAGE, 0, 2)
    }

    override fun addConversation() {
        exec { player, _ ->
            when (HolyGrail.stage(player)) {
                COMPLETE -> loadLabel(player, "complete")
                FAILED_TITAN -> loadLabel(player, "titan")
            }
        }
        npc("Welcome to my home. It's rare for me to have guests! Would you like a cup of tea? I'll just put the kettle on.")
        line("Brother Galahad hangs a kettle over the fire.")
        options(
            DialogueOption("relation", "Are you any relation to Sir Galahad?", expression = ChatAnim.ASKING),
            DialogueOption("quest", "I'm on a quest to find the Holy Grail!") { player, _ -> HolyGrail.stage(player) >= SPOKEN_MERLIN },
            DialogueOption("lonely", "Do you get lonely out here on your own?"),
            DialogueOption("seek_item", "I seek an item from the realm of the Fisher King.") { player, _ -> HolyGrail.stage(player) == SPOKEN_CRONE && lacksNapkin(player) }
        )

        label("relation")
            npc("I AM Sir Galahad.")
            npc("Although I've retired as a Knight, and now live as a solitary monk. Also, I prefer to be known as brother rather than sir now. Half a moment, your cup of tea is ready.")
            goto("give_tea")

        label("lonely")
            npc("Sometimes I do, yes. Still not many people to share my solidarity with, as most of the religious men around here are worshippers of Saradomin. Half a moment, your cup of tea is ready.")
            goto("give_tea")

        label("quest")
            npc("Ah... the Grail... yes... that did fill me with wonder! Oh, that I could have stayed forever! The spear, the food, the people...")
            options(
                DialogueOption("how", "So how can I find it?"),
                DialogueOption("what", "What are you talking about?"),
                DialogueOption("why_leave", "Why did you leave?"),
                DialogueOption("why_grail", "Why didn't you bring the Grail with you?")
            )

        label("seek_item")
            npc("Funny you should mention that, but when I left there I took this small cloth from the table as a keepsake.")
            goto("borrow_cloth")

        label("how")
            npc("I did not find it through looking - though admittedly I looked long and hard - eventually, it found me.")
            options(
                DialogueOption("what", "What are you talking about?"),
                DialogueOption("why_leave", "Why did you leave?"),
                DialogueOption("why_grail", "Why didn't you bring the Grail with you?"),
                DialogueOption("get_going", "Well, I'd better be going then.")
            )

        label("what")
            npc("The Grail castle... It's... hard to describe with words. It mostly felt like a dream!")
            options(
                DialogueOption("how", "So how can I find it?"),
                DialogueOption("why_leave", "Why did you leave?"),
                DialogueOption("why_grail", "Why didn't you bring the Grail with you?"),
                DialogueOption("get_going", "Well, I'd better be going then.")
            )

        label("why_leave")
            npc("Apparently the time is getting close when the world will need Arthur and his knights of the round table again.")
            npc(ChatAnim.SAD, "And that includes me.")
            npc("Leaving was tough for me, so I took this small cloth from the table as a keepsake.")
            exec { player, _ -> if (HolyGrail.stage(player) >= SPOKEN_CRONE && lacksNapkin(player)) loadLabel(player, "borrow_cloth") }

        label("why_grail")
            npc("...I'm not sure. Because... it seemed to be... NEEDED in the Grail castle? Half a moment, your cup of tea is ready.")
            goto("give_tea")

        label("get_going")
            npc("Half a moment, your cup of tea is ready.")
            exec { player, _ -> giveTea(player) }
            line("Sir Galahad gives you a cup of tea.")
            npc("If you do come across any particularily difficult obstacles on your quest, do not hesitate to ask my advice.")
            npc("I know more about the realm of the Grail than many, and I have a feeling you may need to come back and speak to me anyway...")  // ends here: the tea is already given

        label("give_tea")
            exec { player, _ -> giveTea(player) }
            line("Sir Galahad gives you a cup of tea.")

        label("borrow_cloth")
            player(ChatAnim.ASKING, "I don't suppose I could borrow that? It could come in useful on my quest.")
            exec { player, _ -> addItemOrDrop(player, NAPKIN) }
            line("Galahad reluctantly passes you a small cloth.")

        label("complete")
            npc("Would you like a cup of tea? I'll just put the kettle on.")
            line("Brother Galahad hangs a kettle over the fire.")
            player(ChatAnim.HAPPY, "I returned the Holy Grail to Camelot!")
            npc("I'm impressed! That's something I was never able to do. Half a moment; your cup of tea is ready.")
            goto("give_tea")

        label("titan")
            npc("How goes thy quest?")
            player(ChatAnim.SAD, "I now need to defeat a black knight titan. He seems invulnerable!")
            npc(ChatAnim.THINKING, "A black knight titan hmm? Haven't seen one of them about in a while...")
            npc("You'll need a special sword to defeat it, such as excalibur. You should be able to get that from the lady of the lake ...if you haven't already.")
            exec { player, _ -> if (hasAnItem(player, NAPKIN).exists()) loadLabel(player, "continue") }
            options(
                DialogueOption("continue", "Thank you I shall continue with my quest", skipPlayer = true),
                DialogueOption("lost", "I have lost the holy table napkin", "I have lost the holy table napkin...", ChatAnim.SAD)
            )

        label("lost")
            exec { player, _ -> addItemOrDrop(player, NAPKIN) }
            line("Galahad gives you another table napkin.")
            npc(ChatAnim.HAPPY, "Lucky I had more than one, eh?")
            line("Galahad winks at you.")
            npc(ChatAnim.HAPPY, "Try not to lose this one!")

        label("continue")
            player("Thank you. I shall continue with my quest.")
            npc("Half a moment, your cup of tea is ready.")
            goto("give_tea")
    }
}

/** The fisherman by the dead river: his talk of bells puts one outside the castle. */
class GrailFishermanDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.HAPPY, "Hi! I don't get many visitors here!")
        options(
            DialogueOption("fishing", "How's the fishing?", expression = ChatAnim.ASKING),
            DialogueOption("castle", "Any idea how to get into the castle?", expression = ChatAnim.ASKING),
            DialogueOption("dump", "Yes, well, this place is a dump.", "Yes, well, this place is a dump!", ChatAnim.ANGRY)
        )

        label("fishing")
            npc(ChatAnim.SAD, "Not amazing. Not many fish can live in this gungey stuff. I remember when this was a pleasant river teeming with every sort of fish...")

        label("castle")
            npc(ChatAnim.AMAZED, "Why, that's easy!")
            npc("Just ring one of the bells outside.")
            player(ChatAnim.ASKING, "...I didn't see any bells.")
            exec { player, _ -> HolyGrailListeners.placeBell(player) }
            npc("You must be blind then. There's ALWAYS bells there when I go to the castle.")

        label("dump")
            npc("This place used to be very beautiful, however, as our king grows old and weak, the land seems to be dying too.")
    }
}

/** The Fisher King, upstairs in the castle of the dying land. */
class FisherKingDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.HAPPY, "Ah! You got inside at last! You spent all that time fumbling around outside, I thought you'd never make it here.")
        options(
            DialogueOption("how", "How did you know what I have been doing?", expression = ChatAnim.THINKING),
            DialogueOption("grail", "I seek the Holy Grail."),
            DialogueOption("well", "You don't look too well.")
        )

        label("how")
            npc("Oh, I can see what is happening in my realm. I have sent clues to help you get here, such as the fisherman, and the crone.")
            options(
                DialogueOption("grail", "I seek the Holy Grail."),
                DialogueOption("well", "You don't look too well."),
                DialogueOption("look", "Do you mind if I have a look around?", expression = ChatAnim.ASKING)
            )

        label("grail")
            npc(ChatAnim.HAPPY, "Ah excellent. A knight come to seek the Holy Grail. Maybe our land can be restored to its former glory.")
            npc(ChatAnim.HAPPY, "At the moment the Grail cannot be removed from the castle. Legend has it a questing knight will one day work out how to restore our land; then he will claim the Grail as his prize.")
            player("Any ideas how I can restore the land?")
            npc(ChatAnim.SAD, "None at all.")
            options(
                DialogueOption("well", "You don't look too well."),
                DialogueOption("look", "Do you mind if I have a look around?", expression = ChatAnim.ASKING)
            )

        label("look")
            npc(ChatAnim.HAPPY, "No, not at all. Please, be my guest.")

        label("well")
            npc(ChatAnim.SAD, "Nope, I don't feel so good either.")
            npc("I fear my life is running short... Alas, my son and heir is not here. I am waiting for my son to return to this castle.")
            npc("If you could find my son, that would be a great weight off my shoulders.")
            player(ChatAnim.ASKING, "Who is your son?")
            npc("He is known as Percival.")
            npc("I believe he is a knight of the round table.")
            exec { player, _ -> if (HolyGrail.inProgress(player)) HolyGrail.setStage(player, FINDING_PERCIVAL) }
            player("I shall go and see if I can find him.")
    }
}

/** Sir Percival, out of his sack in the Goblin Village. */
class SirPercivalDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (HolyGrail.stage(player)) {
                FINDING_PERCIVAL -> "found"
                GIVEN_WHISTLE -> "see_you"
                COMPLETE -> "complete"
                else -> "hello"
            })
        }

        label("hello")
            player("Hello.")
            npc("Hello yourself.")

        label("see_you")
            npc("I said I will see you there then!")

        label("complete")
            player(ChatAnim.ASKING, "Aren't you supposed to be at the Grail Castle?")
            npc(ChatAnim.THINKING, "Huh? I think you're confusing me with somebody else...")

        label("found")
            npc(ChatAnim.HAPPY, "Wow, thank you! I could hardly breathe in there!")
            options(
                DialogueOption("sack", "How did you end up in a sack?", expression = ChatAnim.ASKING),
                DialogueOption("king", "Come with me, I shall make you a king."),
                DialogueOption("father", "Your father wishes to speak to you.")
            )

        label("sack")
            npc(ChatAnim.SAD, "It's a little embarrassing really.")
            npc(ChatAnim.SAD, "After going on a long and challenging quest to retrieve the boots of Arkaneeses, defeating many powerful enemies on the way, I fell into a goblin trap!")
            npc(ChatAnim.SAD, "I've been kept as a slave here for the last 3 months!")
            npc(ChatAnim.SAD, "A day or so ago, they decided it was a fun game to put me in this sack: then they forgot about me!")
            npc(ChatAnim.SAD, "I'm now very hungry, and my bones feel very stiff.")
            options(
                DialogueOption("king", "Come with me, I shall make you a king."),
                DialogueOption("father", "Your father wishes to speak to you.")
            )

        label("king")
            npc(ChatAnim.ASKING, "What are you talking about?")
            npc(ChatAnim.ASKING, "The king of where?")
            player(ChatAnim.SAD, "Your father is apparently someone called the Fisher King. He is dying and wishes you to be his heir.")
            goto("told")

        label("father")
            npc(ChatAnim.ASKING, "My father? You have spoken to him recently?")
            player(ChatAnim.SAD, "He is dying and wishes you to be his heir.")
            goto("told")

        label("told")
            npc(ChatAnim.SAD, "I have been told that before.")
            npc(ChatAnim.SAD, "I have not been able to find that castle again though...")
            player("Well, I do have the means to get us there - a magic whistle!")
            exec { player, _ ->
                if (HolyGrail.stage(player) == FINDING_PERCIVAL && removeItem(player, WHISTLE)) HolyGrail.setStage(player, GIVEN_WHISTLE)
                else loadLabel(player, "no_whistle")
            }
            line("You give a whistle to Sir Percival. You tell sir Percival what to do with the whistle.")
            npc("Ok, I will see you there then!")

        label("no_whistle")
            player("I will just go and get you one.")
    }
}

/** King Percival, in his father's place once the land is healed. */
class KingPercivalDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.HAPPY, "You missed all the excitement!")
        npc(ChatAnim.HAPPY, "I got here and agreed to take over duties as king here, then before my eyes the most miraculous changes occured here... grass and trees were growing outside before our very eyes!")
        npc(ChatAnim.HAPPY, "Thank you very much for showing me the way home.")
    }
}

/** The Black Knight Titan on his bridge. */
class TitanDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.ANGRY, "I am the Black Knight Titan! You must pass through me before you can continue in this realm!")
        options(
            DialogueOption("fight", "Ok, have at ye oh evil knight!", expression = ChatAnim.ANGRY),
            DialogueOption("run", "Actually I think I'll run away!", expression = ChatAnim.AFRAID)
        )

        label("fight")
            exec { player, npc -> player.attack(npc) }

        label("run")
    }
}

/** What the titan says when a blow that should have killed him does not. */
class TitanInvincibleDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.ANGRY, "Puny mortal... You cannot defeat me...")
        npc(ChatAnim.ANGRY, "I... Am... INVINCIBLE!!!")
    }
}
