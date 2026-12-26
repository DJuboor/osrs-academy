package content.quest.meetinghistory

import content.data.Quests
import content.quest.makinghistory.MakingHistoryScript
import content.quest.meetinghistory.MeetingHistory.Companion.ALL_TOLD
import content.quest.meetinghistory.MeetingHistory.Companion.BROOCH
import content.quest.meetinghistory.MeetingHistory.Companion.COMPLETE
import content.quest.meetinghistory.MeetingHistory.Companion.HONEY
import content.quest.meetinghistory.MeetingHistory.Companion.IN_THE_PAST
import content.quest.meetinghistory.MeetingHistory.Companion.JACK
import content.quest.meetinghistory.MeetingHistory.Companion.JACK_DONE
import content.quest.meetinghistory.MeetingHistory.Companion.JACK_MET
import content.quest.meetinghistory.MeetingHistory.Companion.JACK_TREES
import content.quest.meetinghistory.MeetingHistory.Companion.KEY
import content.quest.meetinghistory.MeetingHistory.Companion.LAURA_A
import content.quest.meetinghistory.MeetingHistory.Companion.LAURA_BROOCH
import content.quest.meetinghistory.MeetingHistory.Companion.LAURA_BURIED
import content.quest.meetinghistory.MeetingHistory.Companion.LAURA_DONE
import content.quest.meetinghistory.MeetingHistory.Companion.LAURA_DUG
import content.quest.meetinghistory.MeetingHistory.Companion.LAURA_MAP
import content.quest.meetinghistory.MeetingHistory.Companion.LAURA_WANTS_MAP
import content.quest.meetinghistory.MeetingHistory.Companion.MAP
import content.quest.meetinghistory.MeetingHistory.Companion.MEDICINE
import content.quest.meetinghistory.MeetingHistory.Companion.MET_LAURA
import content.quest.meetinghistory.MeetingHistory.Companion.MILK_HONEY
import content.quest.meetinghistory.MeetingHistory.Companion.NOTES
import content.quest.meetinghistory.MeetingHistory.Companion.NOTES_GIVEN
import content.quest.meetinghistory.MeetingHistory.Companion.OLD_KEY
import content.quest.meetinghistory.MeetingHistory.Companion.RESEARCHED
import content.quest.meetinghistory.MeetingHistory.Companion.ROGER_A
import content.quest.meetinghistory.MeetingHistory.Companion.ROGER_DONE
import content.quest.meetinghistory.MeetingHistory.Companion.ROGER_STORY
import content.quest.meetinghistory.MeetingHistory.Companion.TOME
import content.quest.meetinghistory.MeetingHistory.Companion.era
import content.quest.meetinghistory.MeetingHistory.Companion.helped
import content.quest.meetinghistory.MeetingHistory.Companion.jack
import content.quest.meetinghistory.MeetingHistory.Companion.laura
import content.quest.meetinghistory.MeetingHistory.Companion.owns
import content.quest.meetinghistory.MeetingHistory.Companion.ownsKey
import content.quest.meetinghistory.MeetingHistory.Companion.roger
import content.quest.meetinghistory.MeetingHistory.Companion.stage
import content.quest.meetinghistory.MeetingHistory.Companion.treesRight
import core.api.*
import core.game.dialogue.FacialExpression.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import org.rs09.consts.Components

/*
 * The conversations of Meeting History, word for word from the RS transcript (the "historical dialogue" where the
 * transcript marks a line as changed after 2009). Who says what is chosen by the era the player stands in.
 */

/** Jorral, through Making History's talk-to (one `// academy:` line there asks [MeetingHistoryListeners.answer] first). */
class JorralMeetingDialogue : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        when (stage(p)) {
            0 -> choose("Select an Option",
                "How's the outpost?" to {
                    me("How's the outpost?")
                    says("Thanks for the help again. Feel free to browse the room next door!", HAPPY)
                },
                "Anything else I can help you with?" to { offer(p) })
            NOTES_GIVEN, IN_THE_PAST -> {
                me("Hi Jorral.")
                says("Anything to report?")
                me("Hmmm. I want to investigate further before I commit myself to a hypothesis.", THINKING)
                says("I look forward to it.")
                later {
                    if (!replaceKey(p)) return@later
                    if (stage(p) == NOTES_GIVEN && !owns(p, NOTES)) {
                        me("Oh, sorry, but I lost the notes you gave me; can I have them back?", HALF_GUILTY)
                        says("Hold on.")
                        later {
                            if (freeSlots(p) == 0) { me("Actually, wait. I have no inventory space free."); return@later }
                            act { addItem(p, NOTES) }
                            says("Here you go. Please don't make me write them out again.")
                        }
                    }
                }
            }
            MET_LAURA -> {
                me("Jorral! Jorral! You won't believe what happened.", AMAZED)
                says("Yes?")
                me("I went back in time; back before Ardougne even existed!")
                says("What? Are you sure? What did you see?", AMAZED)
                me("Wait, let me tell you.")
                finally { SomeTimeLater.fade(p) { openDialogue(p, JorralToldDialogue(), npc!!) } }
            }
            ALL_TOLD -> {
                me("Hello, Jorral.")
                says("Hello. Discovered much?")
                me("Yep. I've got the complete picture now.", HAPPY)
                says("Excellent. Please tell all.")
                me("It seems that, a great many years ago, the god Guthix created a portal between Gielinor and another dimensional plane. The first humans that stepped through into this realm discovered runes and decided to name our world Gielinor after them. Guthix paid frequent visits to those first settlers; Saradomin and Zamorak don't appear to have even been heard of back then.")
                says("Amazing. This answers so many questions and I'm sure Varrock Museum will be interested to hear all this, too. I'm going to plan some visits to the past; hopefully, I will need your assistance in the future.", AMAZED)
                me("That'd be great.")
                later {
                    if (!ownsKey(p)) {
                        says("I suppose you'll be needing this.")
                        act { addItemOrDrop(p, KEY) }
                        me("The key? But how...what...why?", ASKING)
                        says("I think you should take better care of it in the future.")
                    }
                    later {
                        if (freeSlots(p) == 0) {
                            says("Hmmm. I was going to offer you a reward, but your inventory seems full. Come back when you have more space.")
                            return@later
                        }
                        act {
                            addItem(p, TOME)
                            finishQuest(p, Quests.MEETING_HISTORY)
                        }
                    }
                }
            }
            COMPLETE -> {
                // After the quest Jorral has only the key to give back (the 2009 key page: "a replacement key can be
                // obtained from" Jorral); his lines are the quest's own for a lost key.
                says("I suppose you'll be needing this.")
                act { addItemOrDrop(p, KEY) }
                me("The key? But how...what...why?", ASKING)
                says("I think you should take better care of it in the future.")
            }
            else -> {
                me("Hello, Jorral.")
                says("Hello. Discovered much?")
                me("I'm still looking into things at the moment.")
                says("Then, please keep talking to the family and trying to meet their requests. They should soon give you all the information you need to know.")
                later { replaceKey(p) }
            }
        }
    }

    /** The key lost: Jorral has it again. False when there was no room for it (the conversation ends there). */
    private fun replaceKey(p: Player): Boolean {
        if (ownsKey(p)) return true
        if (freeSlots(p) == 0) {
            says("And I suppose you'll be needing this.")
            me("The key? But how...what...why?", ASKING)
            me("Hold on, I have no inventory space free.")
            return false
        }
        says("I suppose you'll be needing this.")
        act { addItem(p, KEY) }
        me("The key? But how...what...why?", ASKING)
        says("I think you should take better care of it in the future.")
        return true
    }

    private fun offer(p: Player) {
        me("Is there anything else I can help you with?")
        says("It's strange that you should ask. I've come into possession of many papers that talk of an enchanted key-")
        me("Which gets hotter and colder?")
        says("Why, yes! How'd you know?", AMAZED)
        me("Oh, the key and I go way back. It's a bizarre item, so it'd be great if I could study these papers.")
        says("They may be a load of nonsense.")
        choose("Start Meeting History?",
            "Not Right Now" to {
                me("Actually, I've had my fill of adventure for now.")
                says("That's disappointing.", SAD)
            },
            "Accept Quest" to {
                me("I'm sure I'll enjoy finding out.", HAPPY)
                later { accept(p) }
            })
    }

    private fun accept(p: Player) {
        val inBag = inInventory(p, KEY) || inInventory(p, OLD_KEY)
        val banked = !inBag && (inBank(p, KEY) || inBank(p, OLD_KEY))
        when {
            inBag -> act { swapOldKey(p) }
            banked -> {
                says("Okay, then. Do you still have the key?")
                me("Yes, it's in my bank.")
                says("Good. Make sure you have the key ready to use with the notes.")
                act { swapOldKey(p) }
            }
            else -> {
                says("Okay, then. You may also want to take this.")
                me("The key? But how...what...why?", ASKING)
                says("I just found it with the notes.")
                me("But I disposed of it!", AMAZED)
                says("Hmm, it must have some ability to find its way into the right hands.", THINKING)
                if (freeSlots(p) == 0) {
                    me("Well, I don't seem to have enough space to take it; I'll be right back.")
                    return
                }
                act { addItem(p, KEY) }
            }
        }
        later {
            if (freeSlots(p) == 0) {
                says("And now the notes...")
                me("Hold on, I don't seem to have enough space, I'll be right back.")
                return@later
            }
            says("Here's a copy of the important notes. We wouldn't want the originals getting marked, now, would we?")
            act {
                addItem(p, NOTES)
                startQuest(p, Quests.MEETING_HISTORY)
            }
            later {
                if (!carriesOtherThanKey(p)) return@later
                says("The other notes mentioned that carrying additional items other than the key made using the key difficult. Would you like me to take the items you are carrying and wearing for the bank for you?")
                choose("Deposit all items in bank",
                    "Yes" to { me("Yes, please."); act { depositAllButKey(p) } },
                    "No" to { me("No, thanks.") })
            }
        }
    }

    /** Making History's key becomes the Meeting History key (the same key, with its Rub option), where it lies. */
    private fun swapOldKey(p: Player) {
        if (removeItem(p, OLD_KEY)) addItem(p, KEY)
        else if (removeItem(p, OLD_KEY, Container.BANK)) addItem(p, KEY, 1, Container.BANK)
    }
}

/** The second half of Jorral's first report, after "Some time later...". */
class JorralToldDialogue : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        box("Some time later...")
        act { SomeTimeLater.fadeIn(p) }
        me("...and then I used the key to return to, er, now.")
        says("That's amazing.", AMAZED)
        me("It looks as if that family could do with a hand - they're new to a strange world, after all. It could provide us with a great opportunity to learn about the past. I should travel back and see what I can learn from Roger, Jack and Laura.")
        says("That sounds like a plan! Before you go, though, I've been looking through the notes and it seems you can travel to different times by rubbing different parts of the key.", HAPPY)
        me("Rub different parts of the key, check.")
        act { MeetingHistory.setStage(p, RESEARCHED) }
    }
}

/** "Screen fades out. Some time later... Screen fades in." */
object SomeTimeLater {
    fun fade(p: Player, then: () -> Unit) {
        lock(p, 6)
        p.interfaceManager.closeOverlay()
        openOverlay(p, Components.FADE_TO_BLACK_120)
        runTask(p, 6) { then() }
    }

    fun fadeIn(p: Player) {
        p.interfaceManager.closeOverlay()
        openOverlay(p, Components.FADE_FROM_BLACK_170)
    }
}

/** Laura: the mother, building her shed in Past A; older and well-travelled (or not) in Past B. */
class LauraDialogue : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        val st = stage(p)
        val l = laura(p)
        if (MeetingHistory.era(p) == 1) {
            when {
                st < RESEARCHED && !getAttribute(p, "/save:meetinghistory:laura-first", false) -> {
                    me("Hi, I-")
                    says("Who are you? Where'd you come from?", ASKING)
                    me("I, er, I was just outside Ardougne Castle whe-")
                    says("Ardoin Castle? I don't think there are any castles around here.", THINKING)
                    me("Oh? What about Lumbridge? Falador? Varrock?")
                    says("What strange names. We've been here a while now and we've not come across any civilisations, let alone the ones you're talking about.")
                    me("This is RuneScape, isn't it?", ASKING)
                    says("Of course. Why? Where are you from?", ASKING)
                    me("RuneScape. Then this must be...the past?", AMAZED)
                    says("What are you rambling on about?")
                    me("And you're just a normal family?")
                    says("We're a perfectly normal family, thank you very much! I'm Laura, there's my husband Roger, young Jack, our baby Sarah, and our beloved dog, Snowy. Who are you?", ANGRY)
                    me("Sorry, I have to go.")
                    me("(I should use the key to go back to the future and speak with Jorral).", THINKING)
                    says("Oi! Who are you?", ANGRY)
                    act {
                        setAttribute(p, "/save:meetinghistory:laura-first", true)
                        MeetingHistory.setStage(p, MET_LAURA)
                    }
                }
                st < RESEARCHED -> {
                    me("Sorry, you did say this was RuneScape, didn't you?")
                    says("Of course. Who are you? What's going on?", ASKING)
                    me("That's what I'm going to find out. I need to speak with a friend.")
                }
                st >= COMPLETE -> {
                    me("Hi, Laura.")
                    says("The friendly traveller! Did you have all your questions answered?", HAPPY)
                    me("I think so, unless you have anything interesting to tell me?")
                    says("Hmmm. Did you know that no piece of square paper can be folded in half more than seven times?", THINKING)
                    me("Great. Thanks. Fascinating.", ROLLING_EYES)
                }
                l >= LAURA_BURIED -> {
                    me("How's the shed going?")
                    says("Not so bad, stranger. It'd go faster if you stopped pestering me.", ANNOYED)
                    me("Sorry I asked.")
                }
                l == LAURA_BROOCH -> {
                    me("Hi there. This may seem a little strange, but do you have a brooch?")
                    says("A 'little' strange? I don't have it on me, but that's not really any of your business, even if you did help me out with that map.", ANNOYED)
                }
                inInventory(p, MAP) -> {
                    me("Excuse me, but I've got something for you.")
                    says("Yes. What is it now?", ANNOYED)
                    me("It's this map; it shows you the surrounding lands. You can use it to explore.")
                    says("Really? That is quite interesting, how did you find it?", ASKING)
                    me("Oh, I've just been mapping the nearby lands during my travels, that's all.")
                    says("Wonderful! I shall give it a look right after I've finished this shed and taken Snowy for a walk. Thank you, stranger.", HAPPY)
                    act { if (removeItem(p, MAP)) MeetingHistory.setLaura(p, LAURA_MAP) }
                    me("My pleasure.")
                }
                else -> {
                    me("Hello again. I was wondering if you could help me out with some information?")
                    says("Look, I'm busy with this here shed; I've got no time for strangers. Kindly leave my family alone.", ANNOYED)
                }
            }
            return
        }
        // Past B
        when {
            st >= COMPLETE || l >= LAURA_DONE -> choose("Select an Option",
                "General chat." to {
                    if (st >= COMPLETE) {
                        me("Hello.")
                        says("Oh, it's the young'un that returned my brooch! Thanks again, my dear.", HAPPY)
                        me("That's fine. I wanted to ask: what was it like where you came from?")
                        says("In some ways it was very similar to RuneScape, but with lots more people.")
                        me("I can't imagine that.")
                        says("You wait and see. One day, you won't be able to kick a pebble without hitting another person.")
                    } else {
                        me("Hi Laura. Thanks again for telling me your story.")
                        says("It was my pleasure, dear.", HAPPY)
                    }
                },
                "Repeat story." to {
                    me("Hi, could you continue your story about the history of this world?")
                    says("Yes.")
                    finally { StoryCutscene(p, StoryCutscene.LAURA).start() }
                })
            l == LAURA_DUG && inInventory(p, BROOCH) -> {
                me("Look what I have!", HAPPY)
                says("Oh my, is that my brooch?", AMAZED)
                me("It most certainly is.")
                says("Oh, thank you so much!", HAPPY)
                act { removeItem(p, BROOCH) }
                me("No problem. I was hoping you could help me out by telling me about your past. I've been looking into the history of this world.")
                says("Most definitely, friendly traveller.", HAPPY)
                finally { StoryCutscene(p, StoryCutscene.LAURA).start() }
            }
            l >= LAURA_BURIED -> {
                me("Are you still looking for your brooch?")
                says("I am, yes. Why?", ASKING)
                me("Oh, I just get the feeling that it's a lot closer than you think.")
            }
            l >= LAURA_MAP -> {
                me("Hello. Tell me, have you travelled much in your life?")
                says("Most certainly! I've travelled long and far. I'm sure, in my lifetime, I've experienced more adventures than most.", HAPPY)
                me("So, no regrets?")
                says("Just the one. You see, I had a family heirloom - a brooch - that I lost somewhere on my travels, over the years. I wish I'd taken better care of it.", SAD)
                me("A brooch? I'll see what I can do.")
                act { MeetingHistory.setLaura(p, LAURA_BROOCH) }
            }
            else -> {
                me("Excuse me. Could you tell me about your past?")
                says("What? Speak up!", ASKING)
                me("I SAID, COULD YOU TELL ME ABOUT YOUR PAST?", ANGRY)
                says("No need to shout. There's not much to tell. I've spent my entire life looking after my family. I so wish I'd done more travelling when I was young, seen the world and had some adventures.", SAD)
                me("You regret not seeing more of the world? Why didn't you?")
                says("I didn't know where to start or what to expect. It's not good to leave your family and never return because you got lost. I wish I'd had a map of the lands, just something to get me interested and started.")
                me("A map for your younger self? Hmmm.", THINKING)
                act { MeetingHistory.setLaura(p, LAURA_WANTS_MAP) }
            }
        }
    }
}

/** Jack: the boy who will be Super Jack the Fantasmic (Past A) and the young man leaving on a trip (Past B). */
class JackDialogue : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        val st = stage(p)
        val j = jack(p)
        if (MeetingHistory.era(p) == 1) {
            when {
                st < RESEARCHED -> {
                    me("Excuse me, can you help me?")
                    box("The boy is pretending not to notice you.")
                }
                st >= COMPLETE -> {
                    me("Hi, Jack. How goes the practice?")
                    says("Not so bad. I think I may be getting a little better.", CHILD_NORMAL)
                    me("That's good.")
                    says("Either that or I've hurt my body so much that I can no longer feel pain. I've also scared Snowy one too many times, but I'm sure he's still fond of me.", CHILD_THINKING)
                    me("That's at least something.")
                    says("Actually, I've been thinking up spell names. I've decided to call my first spell Fire Strike!", CHILD_LOUDLY_LAUGHING)
                    me("Ha ha! I'm sure that'll stick.", LAUGH)
                }
                j >= JACK_TREES && treesRight(p) -> {
                    me("Fantasmo Jack!", HAPPY)
                    says("It's Super Jack the Fantasmic!", CHILD_ANGRY)
                    me("Sorry, Jack.")
                    says("You'd better be or I'll...I'll fry you with my amazing magic rays of heat, or I'll freeze your bones, or...or...I'll turn your hair to wiggly worms!", CHILD_ANGRY)
                    me("Anything but worms, Jack.", AFRAID)
                }
                j >= JACK_TREES -> {
                    me("Hi, Jack, or should I say, Super Jack the Fantasmic! Do you happen to know much about fruit trees?")
                    says("Fruit trees? My mum's planted some behind the house. Don't know why, I hate fruit. Blurgh.", CHILD_SIDE_EYE)
                    me("Well, thanks anyway.")
                }
                else -> {
                    me("Hi, young'un.")
                    says("I'll have you know, mister, that I'm practicing to be a big and powerful druid, the likes of which you have never seen! I shall be known as Super Jack the Fantasmic.", CHILD_FRIENDLY)
                    me("It's good to see ambition.")
                    says("I've started trying to light this fire. I've got these rare and powerful runes. Let me tell you a secret: they're called cosmic, mind, body and fire runes.", CHILD_RECALLING)
                    me("You don't say. You made them all by yourself?", ASKING)
                    says("No, silly billy, I got them from a druid called Misalionar. He saw my potential to be the bestest druid in all of Gielinor: all at the age of seven!", CHILD_LOUDLY_LAUGHING)
                    me("I had better watch out, then. I hope you're going to use your magic for good and not evil.")
                    says("Most definitely good. When, I'm all-powerful, I'll create chocolate cakes out of any substance. Mmmmm.", CHILD_FRIENDLY)
                    me("Surely you'd be better off making gold bars? Or rare and powerful weaponry?", ASKING)
                    says("How boring. No, I'll make it rain strawberry-flavoured milk and conjure magical birds that will fly me around the world.", CHILD_NORMAL)
                    me("What it is to be young.")
                    act { MeetingHistory.setJack(p, JACK_MET) }
                }
            }
            return
        }
        // Past B
        when {
            st >= COMPLETE -> choose("Select an Option",
                "General chat." to {
                    me("Hello, Jack.")
                    says("Don't you mean Super Jack the Fantasmic? Hahaha.", LAUGH)
                    me("Heh. I was just wondering how things are going?")
                    says("Not bad, not bad, my friend. I'm preparing for a journey across the sea. I'll be among the first to travel across the seas of RuneScape!", HAPPY)
                    me("Good luck and be careful. I foresee strange things in other parts of the world.")
                    says("Ah. Right-oh, traveller.")
                },
                "Repeat story." to { story(p) })
            j >= JACK_DONE -> choose("Select an Option",
                "General chat." to {
                    me("So, did you manage to master your Magic skill?")
                    says("Most definitely, my friend. Although I ran out of runes and set fire to the house, I was inspired to keep at it.", HAPPY)
                    me("That's great, what inspired you?")
                    says("Not what, who! A traveller stopped by when I was younger and helped my family out. He also took the time to talk me about my ambitions. All without asking for anything in return.")
                    me("That's kind.")
                    says("Indeed. I don't want to seem big-headed, but without that inspiration, I would never have founded the Wizards' Guild; although, much work remains in spreading the word about magic.")
                    me("That's great. I'm sure it'll go very well.", HAPPY)
                },
                "Repeat story." to { story(p) })
            j >= JACK_TREES && treesRight(p) -> {
                me("Hi, Jack. I've sorted all the trees out.", HAPPY)
                says("What do you mean, traveller?", ASKING)
                me("You asked me to find out why the trees didn't grow; they're all bearing fruit now.")
                says("I never said that to you. They've been bearing scrumptious fruit for years.", ASKING)
                me("Oh, I see! You wouldn't know about the poorly placed trees because I changed histo- Wait. Ignore me. So, do you think you could answer some of my questions?", HALF_GUILTY)
                says("I can't see why not.")
                story(p)
            }
            j >= JACK_TREES -> {
                me("Hi, Jack.")
                says("Any luck with the trees, traveller?", ASKING)
                me("I'm still looking into it.")
                says("I hope you find something soon, I'm starving! Perhaps you should chat to Sarah; she may have some ideas.", SAD)
            }
            j >= JACK_MET && st >= RESEARCHED -> {
                me("Excuse me. Can I have a word? Jack, is it?")
                says("Yes, I'm Jack, but I'm about to leave on a trip, so this had best be important.")
                menu(p)
            }
            else -> {
                me("Excuse me. Can I have a word?")
                says("I don't recognise you and I'm about to leave on a trip, so I'm afraid I can't spare the time.")
            }
        }
    }

    private fun story(p: Player) {
        me("What do you know about runes and magic?", ASKING)
        finally { StoryCutscene(p, StoryCutscene.JACK).start() }
    }

    private fun menu(p: Player) {
        choose("Select an Option",
            "I thought you wanted to become a druid?" to {
                me("I thought you wanted to become a druid?", ASKING)
                says("That was a chilhood dream. Hang on, how'd you know that?", ASKING)
                me("Oh, erm, a lucky guess.", HALF_GUILTY)
                later { menu(p) }
            },
            "Perhaps you'd spare the time if I read your mind with magic?" to {
                me("Perhaps you'd spare the time if I read your mind with magic?")
                says("Magic? Well I did have an interest in it when I was younger... Okay.", THINKING)
                quiz(p)
            },
            "Sorry to bother you." to { me("Sorry to bother you.") })
    }

    /** The mind reading: each right answer leads to the next question, a wrong one ends the conversation. */
    private fun quiz(p: Player) {
        choose("You wanted to be known as...",
            "Super Jack the Fantasmic." to {
                me("You wanted to be known as Super Jack the Fantasmic.")
                says("Oh yeah. Hahaha. I remember.", LAUGH)
                later { q2(p) }
            },
            "Superb Jack the Fantastic." to { me("You wanted to be known as Superb Jack the Fantastic."); says("What? No, I didn't.", ANNOYED) },
            "Fantasmic Jack." to { me("You wanted to be known as Fantasmic Jack."); says("That sounds familiar, but it's not quite right.", THINKING) })
    }

    private fun q2(p: Player) {
        choose("You started with...",
            "Fire, earth, air and body runes." to { me("You started with fire, earth, air and body runes."); says("No. That's not as I remember it.") },
            "Cosmic, mind, body and fire runes." to {
                me("You started with cosmic, mind, body and fire runes.")
                says("Yes, thats right. That's all I knew of back then.")
                later { q3(p) }
            },
            "Mind, water, air and earth runes." to { me("You started with mind, water, air and earth runes."); says("No. It was definitely something else.") })
    }

    private fun q3(p: Player) {
        choose("You got the runes from...",
            "Merlin." to { me("You got the runes from Merlin."); says("Who's Merlin? I don't remember.", ASKING) },
            "Misthalin." to { me("You got the runes from Misthalin."); says("No. That sounds more like a place than a person, anyway.") },
            "Misalionar." to {
                me("You got the runes from Misalionar.")
                says("Yes, that's right! Good, old Misalionar; what a strange chap he was.", HAPPY)
                later { q4(p) }
            })
    }

    private fun q4(p: Player) {
        choose("You started learning magic when you were...",
            "Four." to { me("You started learning magic when you were four."); says("I'm not sure that sounds right.", THINKING) },
            "Seven." to {
                me("You started learning magic when you were seven.")
                says("Must have been. I remember that being my first birthday on Gielinor.")
                later { q5(p) }
            },
            "Ten." to { me("You started learning magic when you were ten."); says("No, I was younger than that, if I remember correctly.") })
    }

    private fun q5(p: Player) {
        choose("You started to learn by...",
            "Trying to levitate objects." to { me("You started to learn by trying to levitate objects."); says("I don't recall any levitation. No, that's not correct.") },
            "Trying to freeze monsters." to { me("You started to learn by trying to freeze monsters."); says("Monsters? Certainly not by my recollection.") },
            "Trying to create fire." to {
                me("You started to learn by trying to create fire.")
                says("Oh, yeah. I can remember a lot of sore bones from those early days.", LAUGH)
                later { q6(p) }
            })
    }

    private fun q6(p: Player) {
        choose("You hoped to...",
            "Create chocolate cakes." to {
                me("You hoped to create chocolate cakes.")
                says("Oh, wow, that's true! I was obsessed with chocolate cake as a child.", LAUGH)
                later { q7(p) }
            },
            "Make gold bars." to { me("You hoped to make gold bars."); says("Hmmm. I don't think I was ever interested in wealth.") },
            "Take over the world." to { me("You hoped to take over the world."); says("Hahah. Certainly not.", LAUGH) })
    }

    private fun q7(p: Player) {
        choose("You wanted to use your new powers for...",
            "Good." to {
                me("You wanted to use your new powers for good.")
                says("That's true. Although, I probably had quite greedy ideas.")
                later { q8(p) }
            },
            "Evil." to { me("You wanted to use your new powers for evil."); says("I was many things, but I was never a bad kid.", ANNOYED) })
    }

    private fun q8(p: Player) {
        choose("And your favourite flavour of milk is...",
            "Banana." to {
                me("And your favourite flavour of milk is banana.")
                says("What on Gielinor is a banana?", ASKING)
                me("You've not heard of bananas?", AMAZED)
                says("Not in these lands.")
            },
            "Vanilla." to { me("And your favourite flavour of milk is vanilla."); says("My tastes may have changed, but I've never liked vanilla.") },
            "Strawberry." to {
                me("And your favourite flavour of milk is strawberry.")
                says("That's very impressive. If you're so good at looking into the past, then perhaps you could answer a more useful question?", AMAZED)
                me("This shouldn't be too hard.")
                says("My mother planted trees behind our house, but sadly they never grew. Perhaps you can find out why? Finding food is starting to become a real problem and, without good nutrients, we're frequently falling ill. I think she planted the trees in the wrong patches, but I'm no expert.", SAD)
                me("I'll see what I can do.")
                act { MeetingHistory.setJack(p, JACK_TREES) }
            })
    }
}

/** Roger: the father with the crying baby (Past A); a little lost in later years (Past B). */
class RogerDialogue : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        val st = stage(p)
        val r = roger(p)
        if (MeetingHistory.era(p) == 2) {
            if (r >= ROGER_DONE) {
                me("Hi, Roger.")
                says("Why, hello, young ${if (p.isMale) "sir" else "lady"}! Lovely day today.", HAPPY)
                me("It certainly is, and how are you?")
                says("A little tired, but still in one piece. I kind of miss Snowy, though.", SAD)
                me("Yes, he was a lovely dog.", SAD)
            } else {
                me("Hello.")
                says("Waa waaaa!")
                me("Err. Yeah. What?", ASKING)
                says("That's the sound the baby makes. Waaaa!")
                me("How nice. But can you tell me about your past? Where are you from?")
                says("...")
                me("Well?")
                says("I like rabbits, they never cry. Nope. Never.")
                me("You've lost the plot, haven't you? Totally bonkers.")
                says("Hey. You remind me of someone. Your face looks very familiar...but it can't be.", THINKING)
                me("I'll think I'll have better luck talking to your past self.")
                says("What?", ASKING)
                me("Just take it easy.")
            }
            return
        }
        when {
            st < RESEARCHED -> {
                me("Excuse me?")
                says("Arrghh! Who are you? Get away from my baby!", ANGRY)
                me("I'm sorry, I'm just a traveller, I-")
                says("Leave us be.", ANGRY)
            }
            st >= COMPLETE -> choose("Select an Option",
                "General chat." to {
                    me("Hello, Rodger.")
                    says("Hello, friend. Were you pleased with your findings?", HAPPY)
                    me("Most definitely. How is little Sarah?")
                    says("She's fine, she sleeps so soundly these days, thanks to your help.", HAPPY)
                    me("You're welcome.")
                },
                "Repeat story." to { continueStory(p) })
            r >= ROGER_DONE -> choose("Select an Option",
                "General chat." to {
                    me("Hello, Roger.")
                    says("Hello, friend. Things well?", HAPPY)
                    me("Most definitely. All is good, although it's a shame about Snowy.")
                    says("Snowy?", ASKING)
                    me("Oh, I probably shouldn't have said that. Ignore me, I've got a condition.", HALF_GUILTY)
                    says("What kind of condition?", ASKING)
                    me("Erm. Speaky-rubbish-ionosys. It means I'm prone to talking garbage.")
                    says("Oh, yes. Sounds familiar. I think my aunt had that.", THINKING)
                    me("What? Really?", AMAZED)
                    says("Yes, but don't worry, I've got see-through-speaky-rubbish-ionosys.")
                    me("My brain hurts.", SAD)
                },
                "Repeat story." to { continueStory(p) })
            r == ROGER_STORY -> continueStory(p)
            inInventory(p, MEDICINE) -> {
                me("Hello. I've got some medicine for your daughter.")
                says("How can I trust a stranger?", SUSPICIOUS)
                me("Please, I mean no harm. The recipe was from, er, your wife.", HALF_GUILTY)
                says("My wife? I suppose it's okay, then. Please feed it to my daughter, but be careful!", WORRIED)
            }
            inInventory(p, HONEY) || inInventory(p, MILK_HONEY) -> {
                me("Hello. I'm making some medicine for your daughter.")
                says("That looks dreadful. There's no way I'll trust you with that.", DISGUSTED)
                me("Hold on, it's not finished yet.")
            }
            else -> {
                me("Hi.")
                says("Coochy coochy coo! Who's my beautiful darling?", HAPPY)
                me("Erm, I am?", ASKING)
                says("Not you, stranger. I'm trying to calm my daughter.", ANNOYED)
                me("Oh, sorry.", HALF_GUILTY)
                says("She won't stop crying. I can't understand what's wrong! I wish I could talk to her and find out what's wrong.", SAD)
                me("Hmmm. That's a very good idea. Hold on, I'll be right back.", THINKING)
            }
        }
    }

    private fun continueStory(p: Player) {
        me("Hi, Roger. Do you think you could continue your story?")
        says("Oh, yes.")
        finally { StoryCutscene(p, StoryCutscene.ROGER).start() }
    }
}

/** Baby Sarah, Past A: talking to her is teasing her, as far as Roger is concerned. */
class BabySarahDialogue : MakingHistoryScript() {
    override fun script() {
        me("Ahhh. Look at the ickle baby.", HAPPY)
        says("Gwaaaa waaaa!", CHILD_SAD)
        by(ROGER_A, "Hey you, stranger. Don't tease my baby.", ANGRY)
    }
}

/** Feeding baby Sarah the bowl of milk, honey and guam, then Roger's story. */
class FeedBabyDialogue : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        me("Here, little one.")
        says("Waaa! Waaa!", CHILD_SAD)
        me("C'mon now, drinky-upsies.")
        says("Waaa?", CHILD_SURPRISED)
        me("There's a good baby.", HAPPY)
        says("Gyaaa!", CHILD_FRIENDLY)
        act { removeItem(p, MEDICINE) }
        by(ROGER_A, "She stopped crying! Thank you, thank you, thank you. I can hear myself think again.", HAPPY)
        me("My pleasure. Now that we can talk in peace, I was wondering if you could help me out.")
        by(ROGER_A, "What's the matter?", ASKING)
        me("Can you tell me where you came from?", ASKING)
        act { MeetingHistory.setRoger(p, ROGER_STORY) }
        finally { StoryCutscene(p, StoryCutscene.ROGER).start() }
    }
}

/** Sarah grown up, Past B: the garden, her cough and its medicine, and later her engagement. */
class SarahDialogue : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        when {
            stage(p) >= COMPLETE -> {
                me("Hello, Sarah, how's things?")
                says("Very good, actually. For starters, I'm engaged to be married to a traveller who was passing by. Secondly, I've started an interesting study into plants and how they can be made into potions and medicines.", HAPPY)
                me("Herblore.")
                says("Herblore? Hmm, that's the perfect name for the discipline. From now on I will call it 'Herblore'!", HAPPY)
                me("Nah. You should probably call it '${p.name}'s lore'.", LAUGH)
                says("I think I'll stick with Herblore, thanks.")
            }
            roger(p) >= ROGER_DONE && jack(p) >= JACK_DONE -> {
                me("How's things; still sad?")
                says("Actually, things are perfect, traveller. I've met a very special guy and we're engaged to be married!", HAPPY)
                me("Really?", AMAZED)
                says("With the family doing so well, more travellers have been passing by and I've met my dream guy.", HAPPY)
                me("That's great.")
                says("The wedding's soon and I can't wait to start living a full life!", HAPPY)
            }
            jack(p) >= JACK_TREES -> choose("Talk about...",
                "General chat" to {
                    me("Hello, I'm just travelling through.")
                    says("Hello, traveller. *cough* Nice to meet *cough* you.", SAD)
                    me("What's the matter?", ASKING)
                    says("Oh, I just *cough* need to take some more medicine. Hold on a second.", SAD)
                    act { sendChat(npc!!, "*gulp*") }
                    says("That's better - milk, honey and guam. It's just a condition I've had since I was a baby. My father was always confused as to why I'd never stop crying.")
                    me("Shame.", SAD)
                },
                "Trees" to {
                    me("Excuse me, do you know much about these trees?", ASKING)
                    if (treesRight(p)) {
                        says("They're fruit trees. We planted them years ago and they've always grown so well.", HAPPY)
                        me("That's fantastic. I'll have to talk to Jack.")
                        says("Why?", ASKING)
                        me("Oh, nothing.", HALF_GUILTY)
                    } else {
                        says("They're fruit trees my mum planted years ago, but they haven't ever borne leaves, never mind fruit. I've always thought they were planted in the wrong patches. Perhaps if the avocado tree was closer to water and the quince further away?", THINKING)
                        says("If we had fruit I wouldn't feel so ill all the time and I'm very bored of the other food we have. It's a shame I couldn't go back in time and try planting the trees differently.", SAD)
                        me("Time travel? You have an interesting imagination.", LAUGH)
                    }
                })
            else -> {
                me("Hello there.")
                says("Oh, hello, who are you?", ASKING)
                me("Just a traveller interested in getting to know people in distant lands.")
                says("Lucky you. I seem to be stuck here gardening.", SAD)
                me("It's not as good as it sounds, it's rather dangerous.")
            }
        }
    }
}

/** Max the traveller, Past B: the campfires grow with every family member helped. */
class MaxDialogue : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        when (MeetingHistory.helped(p)) {
            0 -> {
                me("I don't remember seeing you here before.")
                says("I don't remember seeing you either but, then, I'm not from around here.")
                me("Where did you come from, then?", ASKING)
                says("I'm travelling around and exploring. This family said I could camp here if I wish.")
                me("That's kind of them.")
                says("True, but they are all rather preoccupied and stressing settling into the area.")
                me("So, not the best of hosts? I've a feeling I'll end up helping the family out, so, perhaps, they'll find time for others.")
                says("This certainly is a good, safe location for travellers to stop at. The name's Max, by the way.")
                me("Nice to meet you, Max.", HAPPY)
            }
            1 -> {
                me("Is that another campfire? I only remember seeing one before.", ASKING)
                says("It's been there for a while. I didn't make it, so I suppose some other traveller must have been invited to camp here.")
                me("Interesting. Perhaps my helping the family is having an impact, giving them the ability to open up to others.", THINKING)
                says("I'm sorry?", ASKING)
                me("Oh, nothing.")
            }
            2 -> {
                me("Now I know the number of campfires is growing. Have you set up these others?", ASKING)
                says("Certainly not, these are from other explorers. I arrived just as another was leaving.")
                me("My helping the family seems to be changing all sorts of things. At least it's in a positive way.")
                says("I'm not sure what you're rambling on about, but I hope you're intentions are good. This family are kind and understanding and deserve not to be done wrong by.", SUSPICIOUS)
                me("Don't worry about me.")
            }
            3 -> {
                me("Wow, there are four campfires now. I remember when there was none at all.", AMAZED)
                says("You must have been here a long while before me. I've been staying here for the past week with another group of travellers -all thanks to the family living here.")
                me("Are the family really that nice?", ASKING)
                says("Certainly. They've done exceptionally well to establish themselves here without help.")
                me("I don't like to brag, but from the looks of things I've had a big effect on the family.", HAPPY)
            }
            else -> {
                me("Hi, Max.")
                says("Well, hello.")
                me("It seems from the campfires that this is becoming a common place for travellers to stay.")
                says("Definitely! Word has spread of this place and the family her, I'm sure it'll be an important location in years to come.", HAPPY)
                me("Fantastic. I'm so pleased that my helping the family is having this effect.", HAPPY)
                says("If you are the cause for this, you must also receive my warm thanks!", HAPPY)
                me("My pleasure.")
            }
        }
    }
}

/** Snowy the dog, Past A: Chat, Stroke, Shoo-away, and once the family know you, "Take me to...". */
class SnowyDialogue : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        val dog = npc!!
        val opts = mutableListOf<Pair<String, () -> Unit>>(
            "Chat" to {
                me("Ahhhh, how cute. Hello, little doggy-woggy.", HAPPY)
                says("Yip yip yap woof!")
            },
            "Stroke" to { act { stroke(p, dog) } })
        if (stage(p) >= RESEARCHED) opts.add("Take me to..." to {
            choose("Select an Option",
                "Jack" to { fetch(p, dog, "Jack", JACK, "Hi, Snowy! We'll play later.", null) },
                "Laura" to { fetch(p, dog, "Laura", LAURA_A, "Ah, Snowy. I'll feed you in a minute.", null) },
                "Sarah" to { fetch(p, dog, "Sarah", JACK, "Sorry, Snowy, you can't go in the house.", DOOR) },
                "Roger" to { fetch(p, dog, "Roger", JACK, "Dad will take you for a walkies soon, Snowy.", DOOR) })
        })
        opts.add("Shoo-away" to {
            act {
                sendChat(p, "Thbbbbt!")
                runTask(dog, 1) { sendChat(dog, "Whine!") }
            }
        })
        choose("Select an Option", *opts.toTypedArray())
    }

    private fun stroke(p: Player, dog: NPC) {
        face(p, dog, 3)
        animate(p, STROKE_ANIM)
        runTask(dog, 2) { sendChat(dog, "Yip yap!") }
    }

    /** Snowy walks to the person (or to the house door, which Jack keeps him out of); they speak over their heads. */
    private fun fetch(p: Player, dog: NPC, who: String, speaker: Int, line: String, door: Location?) {
        me("Go find $who!")
        act {
            sendChat(dog, "Yip!")
            val target = findLocalNPC(dog, speaker)
            val dest = door ?: target?.location ?: return@act
            Pathfinder.find(dog, dest).walk(dog)
            runTask(dog, 5) {
                target?.let { face(it, dog, 2); sendChat(it, line) }
                runTask(dog, 2) { sendChat(dog, "Yip yip!") }
            }
        }
    }

    companion object {
        val DOOR = Location(3298, 5284, 0)
        // academy: the stroke is the pet-stroking emote of this cache's era; the 2008 animation id is not in a local source
        const val STROKE_ANIM = 827
    }
}
