package content.quest.makinghistory

import content.data.Quests
import content.quest.biohazard.Biohazard
import content.quest.biohazard.KingLathasBiohazardDialogue
import content.quest.makinghistory.MakingHistory.Companion.COMPLETE
import content.quest.makinghistory.MakingHistory.Companion.GHOST_ASKED
import content.quest.makinghistory.MakingHistory.Companion.GHOST_DONE
import content.quest.makinghistory.MakingHistory.Companion.GHOST_FORGIVEN
import content.quest.makinghistory.MakingHistory.Companion.GHOST_SCROLL
import content.quest.makinghistory.MakingHistory.Companion.JOURNAL
import content.quest.makinghistory.MakingHistory.Companion.KEY
import content.quest.makinghistory.MakingHistory.Companion.LETTER_FOR_JORRAL
import content.quest.makinghistory.MakingHistory.Companion.LETTER_FOR_KING
import content.quest.makinghistory.MakingHistory.Companion.LETTER_TO_JORRAL
import content.quest.makinghistory.MakingHistory.Companion.LETTER_TO_KING
import content.quest.makinghistory.MakingHistory.Companion.SCROLL
import content.quest.makinghistory.MakingHistory.Companion.STARTED
import content.quest.makinghistory.MakingHistory.Companion.TRADER_CHEST
import content.quest.makinghistory.MakingHistory.Companion.TRADER_DONE
import content.quest.makinghistory.MakingHistory.Companion.TRADER_JOURNAL
import content.quest.makinghistory.MakingHistory.Companion.TRADER_KEY
import content.quest.makinghistory.MakingHistory.Companion.WARRIOR_ANSWERED
import content.quest.makinghistory.MakingHistory.Companion.WARRIOR_BRIEFED
import content.quest.makinghistory.MakingHistory.Companion.WARRIOR_DONE
import content.quest.makinghistory.MakingHistory.Companion.WARRIOR_SNUBBED
import content.quest.undergroundpass.KingLathasPassDialogue
import content.quest.undergroundpass.UndergroundPass
import content.quest.regicide.KingLathasRegicideDialogue
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

private val HAPPY = FacialExpression.HAPPY
private val SAD = FacialExpression.SAD
private val ANGRY = FacialExpression.ANGRY
private val ASKING = FacialExpression.ASKING
private val THINKING = FacialExpression.THINKING

fun wearsGhostspeak(player: Player) =
    inEquipment(player, Items.GHOSTSPEAK_AMULET_552) || inEquipment(player, Items.GHOSTSPEAK_AMULET_4250)

/** The item anywhere the player keeps things: carried, worn or banked. */
fun owns(player: Player, id: Int) = inInventory(player, id) || inEquipment(player, id) || inBank(player, id)

/** Jorral, in the outpost. [afterCutscene]: the cutscene of the outpost has just played. */
class JorralDialogue(private val afterCutscene: Boolean = false) : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        if (afterCutscene) return offer()
        val stage = MakingHistory.stage(p)
        when {
            stage >= COMPLETE -> says("Thanks for the help again. Feel free to browse the room next door!", HAPPY)
            stage == 0 -> {
                me("Hi there.")
                says("All is lost!", SAD)
                me("Sorry?", ASKING)
                if (!isQuestComplete(p, Quests.PRIEST_IN_PERIL) || !isQuestComplete(p, Quests.THE_RESTLESS_GHOST)) {
                    says("Don't bother, you're not experienced enough to help me!", ANGRY)
                    return
                }
                says("Just look around you! This great building will soon be in ruin.", SAD)
                me("Great building?", ASKING)
                says("Of course! This building has a history spanning generations!")
                me("Ah, I see, a great history. But why will it be in ruin?")
                says("It's to be ripped apart to make way for King Lathas' new alchemists' lab.", SAD)
                me("Does the king not respect the outpost's GREAT history?", ASKING)
                says("Well, actually nobody knows what the history is. But there must be something.", THINKING)
                says("Wait a minute. You could help me!", HAPPY)
                me("Me?", ASKING)
                says("Yes! Uncover the history of this building to convince King Lathas to leave it alone. Do you want to know more?")
                choose("Select an option",
                    "Tell me more." to {
                        me("Tell me more.")
                        finally { OutpostCutscene(p, npc).start() }
                    },
                    "I don't care about some dusty building" to { refuse() })
            }
            stage == STARTED -> {
                me("Hi there.")
                says("How's it going?")
                later { report(false) }
            }
            stage == LETTER_TO_KING -> {
                if (owns(p, LETTER_FOR_KING)) {
                    says("Have you taken that letter to King Lathas in Ardougne yet?")
                    me("No, sorry.", SAD)
                    says("Any time soon would be great.")
                } else {
                    me("Don't suppose you could give me the letter again?")
                    says("Ok. Just don't lose it again!", ANGRY)
                    act { addItemOrDrop(p, LETTER_FOR_KING) }
                }
            }
            stage == LETTER_TO_JORRAL -> {
                if (inInventory(p, LETTER_FOR_JORRAL)) {
                    me("I've been to see the king and he gave me this letter.", HAPPY)
                    says("Quick, let me see.")
                    box("Jorral reads the letter.")
                    says("Hurrah! Good work, you've done it. You've saved the outpost!", HAPPY)
                    me("My pleasure.", HAPPY)
                    says("I can now continue with my plans for this place. Thank you.", HAPPY)
                    says("Take a look at the artefacts in the new museum room. You may find something of interest.")
                    finally {
                        if (removeItem(p, LETTER_FOR_JORRAL)) finishQuest(p, Quests.MAKING_HISTORY)
                    }
                } else {
                    me("I was given a letter to give to you from the king! But I seem to have lost it!", SAD)
                    says("Perhaps he will give you another one.")
                }
            }
        }
    }

    private fun refuse() {
        me("I don't care about some dusty building.")
        says("It's doomed. DOOMED!", SAD)
    }

    private fun offer() {
        val p = player!!
        says("If all goes well, I hope to be able to turn it into a museum as a monument to the area's history. What do you think?")
        choose("Start the Making History quest?",
            "Yes." to {
                me("OK, I will make a stand for history!", HAPPY)
                act { if (MakingHistory.stage(p) == 0) startQuest(p, Quests.MAKING_HISTORY) }
                says("Oh thank you so much, you really are my saviour!", HAPPY)
                me("But where should I start?", ASKING)
                help()
            },
            "No." to { refuse() })
    }

    private fun help() {
        me("What do I need to do now?", ASKING)
        says("There are three people that may be able to help:")
        choose("Select an option",
            "A trader in Ardougne" to {
                says("There is a silver trader in East Ardougne called Erin, who I believe can help.")
                me("In what way can he help?", ASKING)
                says("His Great Grandfather lived in this outpost according to the records. He must know something!")
                me("OK, I'll see what he has to say.")
                more()
            },
            "A ghost in Port Phasmatys" to {
                says("I've been told that there's a ghost far off in Port Phasmatys that moans of losing his life to this place.")
                me("Sounds ominous. Does he have a name?", ASKING)
                says("He does indeed. It's Droalak.")
                me("I'll track him down.")
                says("It might not be so simple! You'll need an amulet of ghostspeak to talk to him!")
                me("I've conversed with the dead before, that shouldn't be too much of a problem.")
                more()
            },
            "A warrior in Rellekka" to {
                says("Up near the mountains, in Rellekka is a warrior called Dron whom I have spoken to in the past. He is always on the lookout for information that can improve his fighting and commanding skills.")
                me("And how's he related to this outpost?", ASKING)
                says("He isn't directly, but he's studied many wars, and as this used to be an outpost it should have been involved in some war.")
                me("That sounds simple enough.")
                says("He isn't the easiest person to talk to, so you may need to speak to his brother, Blanin, first.")
                more()
            })
    }

    private fun more() {
        val p = player!!
        choose("Select an option",
            "What's the story so far?" to {
                me("What's the story so far?", ASKING)
                val t = MakingHistory.trader(p) == TRADER_DONE
                val g = MakingHistory.ghost(p) == GHOST_DONE
                val w = MakingHistory.warrior(p) == WARRIOR_DONE
                if (!t && !g && !w) says("What do you mean? You've discovered nothing!", ANGRY)
                // academy: the transcript has only the nothing-yet answer; what has been found is told back in Jorral's own report lines
                if (t) says("The person who wrote the journal spent time living in the outpost, following the order of Zamorak.")
                if (g) says("So there was a great battle at the outpost. Then one of the survivors became king, and the other started the market place.")
                if (w) says("Two ex-friends, one of Zamorak and one of Saradomin, were the battle's sole survivors at the top of the outpost, and both then decided to unite under Guthix.")
            },
            "What do I need to do now?" to { help() },
            "Got to go, bye!" to { me("Got to go, bye!") })
    }

    /** Hands in whatever the player has brought, one piece after another, then the whole story once all three are in. */
    private fun report(reported: Boolean) {
        val p = player!!
        val t = MakingHistory.trader(p)
        val g = MakingHistory.ghost(p)
        val w = MakingHistory.warrior(p)
        when {
            t == TRADER_JOURNAL && inInventory(p, JOURNAL) -> {
                me("I found a journal!", HAPPY)
                says("Good work. Let's see what it says.")
                box("Jorral reads through the journal.")
                act { if (removeItem(p, JOURNAL)) MakingHistory.setTrader(p, TRADER_DONE) }
                says("The person who wrote the journal spent time living in the outpost, following the order of Zamorak.")
                me("I see.")
                says("He talks of all the nasty things they did to the people of Ardougne, which I don't care to mention! It looks like they were stopped by someone. But it doesn't say who.")
                me("Interesting.", THINKING)
                later { report(true) }
            }
            g == GHOST_SCROLL && inInventory(p, SCROLL) -> {
                me("I have been in contact with the ghost you suggested, and I've recovered this:")
                box("Jorral skims over the contents of the scroll")
                act { if (removeItem(p, SCROLL)) MakingHistory.setGhost(p, GHOST_DONE) }
                says("Very interesting. So there was a great battle at the outpost. Then one of the survivors became king, and the other started the market place. Good work.", HAPPY)
                later { report(true) }
            }
            w == WARRIOR_ANSWERED -> {
                me("I've talked to the warrior.")
                says("Excellent! What did he say?", HAPPY)
                me("Well...")
                me("And then I asked him about getting the blood stains out of his clothes, but he didn't like that!")
                says("It seems you're lucky he didn't beat you up! Well done, that's another piece of the puzzle.")
                act { MakingHistory.setWarrior(p, WARRIOR_DONE) }
                later { report(true) }
            }
            MakingHistory.allReported(p) -> wholeStory()
            reported -> {}
            t == TRADER_CHEST || inInventory(p, MakingHistory.CHEST) -> {
                me("Hi. I found a chest.")
                says("Best you look inside then.")
            }
            else -> help()
        }
    }

    private fun wholeStory() {
        val p = player!!
        says("It all makes sense now, I never realised there was quite so much history to this place, it was more than I could have hoped.", HAPPY)
        me("I'm glad to hear. What's the whole story?")
        says("Many years ago, there were two friends who fell out over their difference of opinion in religion. One decided to dedicate his life to Saradomin, the other to Zamorak.")
        says("Years passed and the follower of Zamorak moved into this outpost with a group of others to cause havoc for the city of Ardougne. The people of the city called upon some Saradomin followers, who happened to be led by the other friend.")
        says("A battle ensued that ended with the two ex-friends at the top of the outpost as the sole survivors. Realising their mistakes they made friends again.")
        says("One decided to become King and spread the word of equality, and the other chose to start up a market where all could trade their wares equally and fairly. The one that became king is the great grandfather of the King Lathas that we know!")
        me("So what should I do now?", ASKING)
        says("Well, what I'll do is write down the details you have provided in a more easy to digest manner, along with my plans for using this building as a museum.")
        later {
            if (freeSlots(p) < 1) {
                says("Well I would give you the letter if you had space to carry it.")
            } else {
                act {
                    if (addItem(p, LETTER_FOR_KING)) MakingHistory.setStage(p, LETTER_TO_KING)
                }
                me("Then I suppose you want ME to deliver it to the king?")
                says("You've got that right!", HAPPY)
            }
        }
    }
}

/** Erin, the silver merchant of East Ardougne's market, once the quest has started. */
class ErinDialogue : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        if (MakingHistory.stage(p) >= COMPLETE) return afterQuest()
        says("Silver! Silver! Best prices for buying and selling in all Kandarin!", HAPPY)
        choose("Select an option",
            "Yes please." to { finally { npc!!.openShop(p) } },
            "Ask about the outpost." to { outpost() },
            "No thank you." to { me("No thank you.") })
    }

    private fun outpost() {
        val p = player!!
        val t = MakingHistory.trader(p)
        when {
            t == 0 -> {
                me("Are you Erin?", ASKING)
                says("That I am. What do you want? You realise I'm working here.")
                me("This shouldn't take too long. I just want to ask you a bit about your great Grandfather, the one who lived in the outpost?")
                says("What's it to you?")
                me("I'm doing some research for a man called Jorral. Apparently the King is going to make the outpost into his very own alchemists' lab.")
                says("That can only cause chaos! Well, my great Grandfather lived and died there according to my mother, but even she knows very little about him.")
                me("I see.")
                says("The only thing I have of his is a key. It's a strange key, it changes temperature by itself as you walk around. I'm afraid I don't know what it's for though.")
                me("No idea at all?", ASKING)
                says("Well, I imagine it's to some sort of chest of his belongings as it's too small for a door. Perhaps if you find some of his belongings you will discover some clues amongst them.")
                me("It's better than nothing. Will you lend it to me then?")
                says("Why not. I can't use it anyway. Try feeling its change in temperature as you walk around.")
                act {
                    addItemOrDrop(p, KEY)
                    MakingHistory.setTrader(p, TRADER_KEY)
                }
            }
            inInventory(p, JOURNAL) -> {
                me("Would you like to see the journal I have found?")
                says("Let's have a look.")
                box("Erin reads the Journal.")
                says("Very interesting. Best you show it to Jorral at the outpost.")
                me("I was just about to. Do you want the key back?")
                says("Keep it, it may come in handy.")
            }
            else -> {
                me("I haven't found anything yet.")
                says("Keep trying. Have you noticed that the key changes temperature as you walk around?")
                // academy: no source covers a lent key that was lost before the chest was found; Erin hands over another
                if (t == TRADER_KEY && !owns(p, KEY)) act { addItemOrDrop(p, KEY) }
            }
        }
    }

    private fun afterQuest() {
        val p = player!!
        me("Hello again.")
        says("Hello, I hope Jorral was pleased with that Journal.")
        me("I'm sure it's been a valuable find.")
        when {
            EnchantedKey.dissolved(p) -> {
                me("Oh, You know that key you gave me?")
                says("Yes?", ASKING)
                me("It dissolved!")
                says("Really? I suppose it served its purpose.")
            }
            inInventory(p, KEY) -> says("You know you can use that enchanted key you have all over Gielinor. Who knows what you might find?")
            owns(p, KEY) -> says("You know you can use that enchanted key you've got stored? You can use it all over Gielinor. Who knows what you might find?")
            else -> {
                me("What I came to ask was: I lost that key you gave me.")
                says("Oh dear, luckily I found it, but it'll cost you 500gp as I know it's valuable.")
                choose("Select an option",
                    "Yes please." to {
                        me("Yes please.")
                        later {
                            when {
                                !inInventory(p, Items.COINS_995, 500) -> says("You don't have enough money, sorry.")
                                freeSlots(p) < 1 -> says("You don't have the space to carry it! Empty some space in your inventory.")
                                else -> {
                                    act { if (removeItem(p, core.game.node.item.Item(Items.COINS_995, 500))) addItem(p, KEY) }
                                    says("Thank you, enjoy!", HAPPY)
                                }
                            }
                        }
                    },
                    "No thanks." to { me("No thanks.") })
            }
        }
    }
}

/** Blanin, east of Rellekka's longhall: what his brother will ask. */
class BlaninQuestDialogue : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        me("Hello there. Are you the brother of Dron?", ASKING)
        says("That I am. Why? Has he killed one of your family?", ASKING)
        me("Not that I know of...")
        says("Oh good, how can I help you?", HAPPY)
        me("Well I'd like to talk to your brother Dron about the outpost North of Ardougne.")
        says("I'm afraid he's not easy to talk to, so it's good that you came to see me. You'll need to remember a few things when talking to him.")
        me("Like?", ASKING)
        says("You must be firm with him and don't mention that I sent you. In case he asks, he wields an iron mace in battle, eats rats for breakfast, kittens for lunch and bunnies for tea!")
        says("His favorite drink is red spider blood, he's 36 years, 8 months and 21 days old, studies famous battles of the Fourth and Fifth ages, lives on the North East side of town and his, erm... pet cat is called Fluffy.")
        me("O..K....", THINKING)
        says("I know this sounds strange but Dron won't talk to anyone unless they know him well - he's a secretive guy.")
        act { if (MakingHistory.warrior(p) < WARRIOR_BRIEFED) MakingHistory.setWarrior(p, WARRIOR_BRIEFED) }
    }
}

/** Blanin once the quest is done (his transcript's after-quest lines). */
class BlaninAfterDialogue : MakingHistoryScript() {
    override fun script() {
        me("That's one less thing to worry about.")
        says("Glad I could help.", HAPPY)
    }
}

/** Dron, north of the longhall: twelve questions only Blanin's briefing answers. */
class DronQuestDialogue : MakingHistoryScript() {
    private class Q(val ask: String, val opts: List<String>, val right: Int, val special: Map<Int, () -> Unit> = emptyMap())

    private val questions = listOf(
        Q("If so, what weapon do I use?", listOf("An iron axe", "An iron mace", "A steel mace"), 1),
        Q("When do I like to eat rats?", listOf("Breakfast", "Tea", "Lunch"), 0),
        Q("When are kittens best devoured?", listOf("Tea", "Lunch"), 1),
        Q("What do I usually eat for tea?", listOf("Bunnies", "Kittens", "Puppies"), 0, mapOf(1 to {
            me("Kittens.")
            says("Eww. Gross. You have some strange tastes.", FacialExpression.DISGUSTED)
            me("You can't lecture ME on eating habits.", ANGRY)
        })),
        Q("What colour spider blood tastes the best?", listOf("Green", "Red", "Blue"), 1),
        Q("How many years old am I?", listOf("38", "36"), 1),
        Q("and months?", listOf("8", "21", "5"), 0),
        Q("What are the most interesting ages for battles?", listOf("Fourth", "Third and Fourth", "Fifth and Fourth"), 2),
        Q("And my house is situated where?", listOf("North side of the town", "North West side of town", "North East side of town"), 2),
        Q("What is my brother's name?", listOf("Blanin", "Dave", "Blanon"), 0, mapOf(1 to {
            me("Dave.")
            says("Dev?", ASKING)
            me("No. D-A-V-E")
            says("What a strange name. Unlike my brothers!")
        })),
        Q("And my pet cat is called?", listOf("Fluffy", "Snowy"), 0),
        Q("What's 5 plus 7?", listOf("12, but what does that have to do with anything?", "14"), 0),
    )

    override fun script() {
        val p = player!!
        val w = MakingHistory.warrior(p)
        if (w < WARRIOR_BRIEFED) {
            me("Excuse me.")
            says("Look, I don't have time for weaklings, if you want conversation, talk to my brother Blanin!", ANGRY)
            act { if (MakingHistory.warrior(p) == 0) MakingHistory.setWarrior(p, WARRIOR_SNUBBED) }
            return
        }
        if (w >= WARRIOR_ANSWERED) {
            says("You have your answers, now go away!", ANGRY)
            return
        }
        me("I need to talk to you.")
        says("Why should I?", ANGRY)
        choose("Select an option",
            "Erm, sorry I don't mean to cause offence." to { me("Erm, sorry I don't mean to cause offence."); wrong() },
            "Please don't hurt me." to { me("Please don't hurt me.", FacialExpression.SCARED); wrong() },
            "I'm after important answers." to {
                me("I'm after important answers.")
                says("But how do you know me?", ASKING)
                choose("Select an option",
                    "I just talked to your brother." to {
                        me("I just talked to your brother.")
                        says("Don't talk of my brother. He's not on my good side at the moment.", ANGRY)
                    },
                    "Why, you're the famous warrior Dron!" to {
                        me("Why, you're the famous warrior Dron!")
                        ask(0)
                    })
            })
    }

    private fun ask(i: Int) {
        if (i == questions.size) return answered()
        val q = questions[i]
        says(q.ask, ASKING)
        choose("Select an option", *q.opts.mapIndexed { n, label ->
            label to {
                when {
                    n == q.right -> {
                        me(if (label.first().isDigit() || label.endsWith("?")) label else "$label.")
                        ask(i + 1)
                    }
                    q.special.containsKey(n) -> q.special.getValue(n)()
                    else -> wrong()
                }
            }
        }.toTypedArray())
    }

    private fun wrong() {
        says(listOf("Don't waste my time!", "You know nothing!", "Leave me alone!", "Wrong, wrong, wrong!")[RandomFunction.random(4)], ANGRY)
    }

    private fun answered() {
        val p = player!!
        says("Everything! Besides, it's 13!")
        me("Er, I think you'll find it's 12.", THINKING)
        says("....")
        says("..........")
        says("Very well, you seem to know me quite well, I'll answer your questions best I can.")
        me("Phew!", HAPPY)
        says("Well what are they then?")
        me("I'm trying to find out the history of the outpost near Ardougne. I was hoping you could help me.")
        says("Let me see. Ah yes, I remember reading of a battle that took place at the outpost many years ago. Two ex- friends led forces in a small battle that ended with them pitted against each other at the top of the outpost as the sole survivors because of their superior strength.")
        me("Ex-friends?", ASKING)
        says("They were once friends but a difference in their beliefs meant they fell out. One chose to follow the god Zamorak, whilst the other chose Saradomin. But finding themselves in this extreme situation at the top of the outpost caused them to see the errors of their ways, like the waste of life, the lost friendship and the wasted time. They both then decided to unite under Guthix.")
        me("Ah, I like happy endings.", HAPPY)
        says("You would.")
        act { MakingHistory.setWarrior(p, WARRIOR_ANSWERED) }
        me("Thank you, I can report this back to Jorral now.")
        says("Anything else?")
        me("Well, I was wondering how you get the blood stains out of your clothes?")
        says("BE GONE!", ANGRY)
    }
}

/** Droalak, the ghost outside Port Phasmatys' general store. */
class DroalakDialogue : MakingHistoryScript(NPCs.DROALAK_2938) {
    override fun script() {
        val p = player!!
        if (!wearsGhostspeak(p)) return says("wooo wooo")
        val stage = MakingHistory.stage(p)
        val g = MakingHistory.ghost(p)
        when {
            stage == 0 -> {
                says("Please, leave me alone.", SAD)
                me("Your loss!")
            }
            stage >= COMPLETE || g == GHOST_DONE -> {
                me("I have delivered the scroll, you can rest in peace now.")
                says("Thanks for telling me! I've been waiting for ages!", HAPPY)
                me("Good bye.")
                says("Bye!", HAPPY)
                act {
                    setAttribute(p, MakingHistory.ATTR_DROALAK_RESTED, true)
                    MakingHistory.sync(p)
                }
            }
            g < GHOST_ASKED -> {
                me("Hello. Are you Droalak?", ASKING)
                says("Wow. I haven't spoken to the living for... for... I don't remember how long.")
                me("So your name IS Droalak?", ASKING)
                says("Sorry, yes I am he.")
                me("Great. Do you know anything about the outpost North of Ardougne?")
                says("I don't really like to talk about it, but I died there.", SAD)
                me("Oh dear.", SAD)
                says("I do have a scroll which might interest you that describes the timeline of the outpost. But first I wonder if I could ask you to tie up a problem?")
                me("Like what?", ASKING)
                says("Well, I left to go to the outpost against the wishes of my wife. I promised I would return to her, but obviously I did not as I died there. She's a ghost nearby, but won't listen to my apologies.", SAD)
                me("You want me to patch things up?", ASKING)
                says("Yes, how'd you guess?")
                me("Call it 'traveller's intuition'.")
                says("OK, well perhaps you could give her a strung sapphire amulet, because this is what I gave her the day I left. Her name is Melina by the way.")
                me("No problem.")
                act { MakingHistory.setGhost(p, GHOST_ASKED) }
            }
            g < GHOST_FORGIVEN -> when {
                inInventory(p, Items.SAPPHIRE_AMULET_1694) -> {
                    me("I have a sapphire amulet!", HAPPY)
                    says("Good work. Just give it to Melina, who's wandering somewhere nearby.")
                }
                inInventory(p, Items.SAPPHIRE_AMULET_1675) -> {
                    me("I have a sapphire amulet!", HAPPY)
                    says("I said it needed to be a STRUNG sapphire amulet - best get some string!", ANGRY)
                }
                else -> {
                    me("What do you want me to do again?", ASKING)
                    says("Make a strung sapphire amulet and give it to Melina!")
                    me("Ok. Ok.")
                }
            }
            g == GHOST_FORGIVEN -> {
                me("I've given her the amulet. She was very pleased and said she just wanted to know you still cared.", HAPPY)
                says("Excellent! I am so glad she believes me. I can finally rest in peace.", HAPPY)
                me("Could I have that scroll you mentioned first?", ASKING)
                says("Of course. Let me know if it was of any use and then I can be forever free.")
                act {
                    if (freeSlots(p) > 0) addItem(p, SCROLL) else produceGroundItem(p, SCROLL, 1, p.location)
                    MakingHistory.setGhost(p, GHOST_SCROLL)
                }
                later { if (inInventory(p, SCROLL)) me("Thank you.") }
            }
            g == GHOST_SCROLL && inInventory(p, SCROLL) -> says("Take that scroll to Jorral in the outpost.")
            g == GHOST_SCROLL -> {
                me("Thank's for the scroll, but I seem to have lost it.", SAD)
                says("It's a good job I stuck around then isn't it! Have another copy.")
                act { addItemOrDrop(p, SCROLL) }
            }
        }
    }
}

/** Melina, Droalak's wife, in the house south of the pub. */
class MelinaDialogue : MakingHistoryScript(NPCs.MELINA_2935) {
    override fun script() {
        val p = player!!
        if (!wearsGhostspeak(p)) return says("wooo wooo")
        val g = MakingHistory.ghost(p)
        if (MakingHistory.stage(p) != STARTED || g < 1 || g >= GHOST_FORGIVEN) return says("Leave me be.", SAD)
        if (!inInventory(p, Items.SAPPHIRE_AMULET_1694)) {
            me("Hi.")
            says("Oh why did he leave me? Did he truly love me?", SAD)
            me("Erm. I think you're talking about Droalak. I believe he did love you and he's very sorry for leaving you!")
            says("You're giving me empty words. That is all.", ANGRY)
            return
        }
        me("If you don't mind me asking, are you Melina?", ASKING)
        says("That I am. What's it to you?")
        me("I've been talking to Droalak. I believe he left you but never returned.")
        says("He did. I suppose he has asked you to tell me he's sorry. What an empty gesture!", ANGRY)
        me("Well actually he told me to give you this amulet.")
        says("A sapphire amulet! He remembers! It's just like the one he gave me before he left.", HAPPY)
        me("I honestly believe he's sorry.")
        says("I'm so glad. Please, tell him I forgive him!", HAPPY)
        me("I will.")
        says("At last I feel complete. Fare well.", HAPPY)
        me("Goodbye.")
        finally {
            if (removeItem(p, Items.SAPPHIRE_AMULET_1694)) MakingHistory.setGhost(p, GHOST_FORGIVEN)
        }
    }
}

/** King Lathas while one of the quest's letters is between him and Jorral. */
class LathasDialogue : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        val stage = MakingHistory.stage(p)
        if (stage == LETTER_TO_KING && !inInventory(p, LETTER_FOR_KING)) {
            me("Excuse me. I have been asked to give you from Jorral... Ooops, I had a letter, but I don't have it with me - be right back!", SAD)
            return
        }
        choose("Select an option",
            "Talk about the outpost." to {
                if (MakingHistory.stage(p) == LETTER_TO_KING) {
                    me("Excuse me. I have been asked to hand you this from Jorral at the outpost.")
                    says("I see.")
                    box("The King reads the letter.")
                    says("I had no idea that place had any value at all! All this about my Great Grandfather and Jorral's plans to make it into a museum makes for a convincing case.")
                    me("I am sure he only wants what is best.")
                    says("Very well, I will comply with his request. Take this letter back to him with my kind regards.")
                    act {
                        if (removeItem(p, LETTER_FOR_KING)) {
                            addItemOrDrop(p, LETTER_FOR_JORRAL)
                            MakingHistory.setStage(p, LETTER_TO_JORRAL)
                        }
                    }
                    me("Thank you.")
                } else if (owns(p, LETTER_FOR_JORRAL)) {
                    says("Have you taken that letter to Jorral yet?")
                    me("I'm working on it!")
                } else {
                    me("Excuse me sire, but I seem to have lost that letter you gave me.", SAD)
                    says("Very well, take another.")
                    act { addItemOrDrop(p, LETTER_FOR_JORRAL) }
                }
            },
            "Talk about something else." to { finally { otherBusiness(p, npc!!) } })
    }

    companion object {
        /** What King Lathas says when it is not this quest's business: Underground Pass's owner handler, unchanged. */
        fun otherBusiness(player: Player, npc: NPC) {
            if (Biohazard.stage(player) == Biohazard.REPORTED_ELENA) DialogueLabeller.open(player, KingLathasBiohazardDialogue(), npc)
            else if (UndergroundPass.stage(player) >= UndergroundPass.COMPLETE) DialogueLabeller.open(player, KingLathasRegicideDialogue(), npc)
            else DialogueLabeller.open(player, KingLathasPassDialogue(), npc)
        }
    }
}
