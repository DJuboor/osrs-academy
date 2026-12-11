package content.quest

import content.data.Quests
import content.quest.EaglesPeak.Companion.COINS
import content.quest.EaglesPeak.Companion.DOOR_OPEN
import content.quest.EaglesPeak.Companion.EAGLE_CAPE
import content.quest.EaglesPeak.Companion.EAGLE_FEATHER
import content.quest.EaglesPeak.Companion.FAKE_BEAK
import content.quest.EaglesPeak.Companion.FERRET
import content.quest.EaglesPeak.Companion.HAS_FERRET
import content.quest.EaglesPeak.Companion.LESSON
import content.quest.EaglesPeak.Companion.NICK
import content.quest.EaglesPeak.Companion.NICK_DISGUISED
import content.quest.EaglesPeak.Companion.OPENED_PEAK
import content.quest.EaglesPeak.Companion.SWAMP_TAR
import content.quest.EaglesPeak.Companion.VB_NICK_CHAT
import content.quest.EaglesPeak.Companion.YELLOW_DYE
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills

/*
 * Talk-to dialogues of Eagles' Peak: Charlie, Nickolaus in the nest and at his camp, and Asyff's costumes. Every line
 * is the OSRS transcript's (Transcript:Eagles' Peak, Transcript:Charlie, Transcript:Nickolaus), word for word; the
 * few the transcript lacks are marked where they are.
 */

class CharlieEaglesDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (EaglesPeak.stage(player)) {
                0 -> "start"
                in 1 until HAS_FERRET -> "again"
                HAS_FERRET -> "finish"
                else -> "after"
            })
        }

        label("start")
            player("Hi!")
            npc("Yes, er, welcome to the zoo! I'm afraid I'm kind of busy right now; what was it you wanted?")
            options(
                DialogueOption("quest", "Ah, you sound like someone who needs a quest doing!"),
                DialogueOption("animals", "Where did you get the animals from?")
            )

        label("quest")
            exec { player, _ -> if (getDynLevel(player, Skills.HUNTER) < 27) loadLabel(player, "low") }
            npc("Actually, now that you come to mention it, you might be able to help me.")
            npc("A few weeks ago we had a delivery of a northern ferret. They're funny little creatures. Turns out they're tricksy little blighters too.")
            npc("Whilst we were unloading him from the cart he managed to escape his cage. What's more he gave the driver a nasty nip on the way out too.")
            npc("This was obviously a bit of a blow, you can't make a new attraction without any animals.")
            npc("We got in contact with one of our associates, a huntsman called Nickolaus, who agreed to capture us another.")
            npc("Funny thing is we haven't heard from him for some time now. I don't suppose you'd mind having a look for him?")
            options(
                DialogueOption("accept", "Sure.  Any idea where I should start looking?", "Sure. Any idea where I should start looking?"),
                DialogueOption("decline", "Sorry, I don't have the time.")
            )

        label("low")
            npc("Well... maybe. How much do you know about hunting?")
            player("Well I know a little bit...")
            npc("No, I could do with some help, but I'm afraid I need somebody with a little more experience.")

        label("accept")
            exec { player, _ -> startQuest(player, Quests.EAGLES_PEAK) }
            npc("Well the northern ferret is mostly found around the mountains just west of the Gnome Stronghold, so that would probably be as good a place as any to start looking.")
            player("Okay, thanks.")

        label("decline")
            npc("Oh well, I'm sure he'll be okay out there on his own.")

        label("animals")
            npc("We get them from all over the place! The most exotic creatures have been brought back by explorers and sold to us.")
            player("Where on Gielinor did you get that scary looking Cyclops?!")
            npc("Yes he is scary looking!")
            npc("He's from a very far away land, we couldn't find out more as the explorer who brought him back died shortly afterwards!")

        label("again")
            npc("Ah, hello again. Have you had any luck finding out about Nickolaus' whereabouts yet?")
            player("No, nothing yet I'm afraid.")
            npc("Like I said, he's most likely to be camping out somewhere to the west of the Gnome Stronghold.")

        label("finish")
            npc("Ah, hello again. Have you had any luck finding a clue as to Nickolaus' whereabouts yet?")
            player("Yes I have actually. He'd been abducted by giant eagles, but I managed to rescue him. He's now gotten back to his hunting.")
            npc("Giant eagles? What a strange notion. Well, regardless, if you've found him can you tell him to hurry up with that ferret.")
            exec { player, _ -> if (!inInventory(player, FERRET)) loadLabel(player, "none") }
            player("Even better, I have a ferret right here for you.")
            npc(ChatAnim.HAPPY, "You do? Ah, yes, wonderful, I never doubted you for a second. That'll make an excellent addition to the zoo.")
            exec { player, _ ->
                if (EaglesPeak.stage(player) == HAS_FERRET && removeItem(player, FERRET)) finishQuest(player, Quests.EAGLES_PEAK)
            }

        label("after")
            player("Hi, how are you getting on with that ferret?")
            npc("Well he seems to be just as vicious as the one we lost, but we're still very grateful for your help in acquiring him.")

        label("none")
    }
}

/** A ferret used on Charlie after the quest. */
class CharlieSpareFerretDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Hey, I've got another ferret if you're interested?")
        npc("Er, oh! Well that's very kind of you, but we don't really need another ferret at the moment, I'm afraid. We're having enough trouble taming the one we've got.")
    }
}

/** Nickolaus in the eagle's nest: across the chasm (Shout-to) at 15, in the nest (Talk-to) from 20. */
class NickolausNestDialogue(private val approach: Boolean = false) : DialogueLabeller() {
    private fun nick(vararg lines: String) = npc(ChatAnim.NEUTRAL, NICK, *lines)

    override fun addConversation() {
        exec { player, _ ->
            val st = EaglesPeak.stage(player)
            val chat = EaglesPeak.vb(player, VB_NICK_CHAT)
            loadLabel(player, when {
                approach -> "approach"
                st == OPENED_PEAK && chat < 3 -> "shout"
                st == OPENED_PEAK -> "visit"
                st == DOOR_OPEN -> if (EaglesPeak.disguised(player)) "hatchling" else "not_worn"
                else -> "given"
            })
        }

        label("approach")
            exec { player, _ -> if (EaglesPeak.vb(player, VB_NICK_CHAT) < 1) EaglesPeak.setVb(player, VB_NICK_CHAT, 1) }
            nick("Hello? Er... excuse me?")
            nick("Hello?  Er... excuse me?")
            player("Hello, are you Nickolaus?")
            nick("Aha, I see my reputation precedes me. Yes, I am the renowned hunter and explorer Nickolaus. You've arrived just in time to witness a very momentous occasion, for I have just discovered the nest of a giant")
            nick("eagle.  And a most amazing discovery it is too, even if I do say so myself.")
            goto("initial")

        label("initial")
            options(
                DialogueOption("zookeeper", "The Ardougne zookeeper sent me to find you."),
                DialogueOption("rescue", "Oh, but I'd come to rescue you.", "I've come to rescue you."),
                DialogueOption("mythical", "Aren't giant eagles mythical?")
            )

        label("shout")
            player("Hello Nickolaus, how are you getting on with your discoveries?")
            nick("Wonderfully, these giant eagles are simply magnificent creatures.  I absolutely must see about getting one as a pet.")
            options(
                DialogueOption("zookeeper", "The Ardougne zookeeper sent me to find you."),
                DialogueOption("pet", "A pet?  Are you crazy?"),
                DialogueOption("rescue", "I've come to rescue you."),
                DialogueOption("mythical", "Aren't giant eagles mythical?")
            )

        label("pet")
            nick("Quite possibly, quite possibly, but I haven't found a creature I couldn't tame yet.")
            goto("initial")

        label("zookeeper")
            nick("Ah yes, he sent me to find a ferret. A trivial task, and one which pales in comparison compared to this momentous discovery. I'm sure he can wait.")
            options(
                DialogueOption("give_ferret", "Well if you gave me a ferret I could take it back for you."),
                DialogueOption("not_trapped", "So it's not that you're trapped then?")
            )

        // The transcript has no reply to this option; the OSRS quick guide continues to "Could I help at all?".
        label("give_ferret")
            goto("help_menu")

        label("not_trapped")
            nick("Well I think trapped is quite a negative way of looking at it.")
            goto("trapped_rest")

        label("trapped_rest")
            nick("I will admit however that getting out of here may be a little tricky. I did have a plan, but unfortunately it didn't involve being stuck in this nest.")
            goto("help_menu")

        label("help_menu")
            options(
                DialogueOption("help", "Could I help at all?"),
                DialogueOption("study", "Well it'll give you a lot of time to study the eagles", "Well it'll give you a lot of time to study the eagles.")
            )

        label("help")
            nick("Actually I believe you could. I need to somehow trick the eagles into thinking I'm one of them. Could you fashion some sort of disguise for me?")
            player("What would that involve?")
            nick("Well, you could go and speak to the fancy dress shop owner in Varrock.  He can make anything if you give him the right materials. In fact you should probably get a couple of disguises, one for each of us.")
            player("That's a good idea. There are plenty of feathers around here. I'll see what I can do.")
            exec { player, _ -> if (EaglesPeak.vb(player, VB_NICK_CHAT) < 3) EaglesPeak.setVb(player, VB_NICK_CHAT, 3) }

        label("study")
            nick("Very true, and certainly an opportunity I wouldn't want to miss.")
            player("Well, I'll let you get on with your work then.")
            nick("It's always a pleasure to discuss my discoveries.")

        label("rescue")
            nick("How very kind of you. But Nickolaus Farrick never needs rescuing.  I may apparently be trapped in a giant eagle's nest, but it is all a cunning ruse to put the beast at ease.")
            options(
                DialogueOption("mythical", "Aren't giant eagles mythical?"),
                DialogueOption("not_really", "Oh, so you're not really trapped?")
            )

        label("not_really")
            nick("Well I think trapped is quite a negative way of looking at it.")
            goto("trapped_rest")

        label("mythical")
            nick("Oh many people believe so, yes, but my relentless exploration has paid off once again, for I stand now in the nest of such a supposedly mythical creature.")
            player("How did you manage to find the nest?")
            nick("Through unfaltering dedication, attention to detail, oh, and I suppose there's the minor point that I got carried here by an eagle.")
            player("So in fact the eagle found you?")
            nick("So it might appear to an amateur yes, and, well, I may have been a little lucky, but it's still a remarkable discovery don't you think?")
            options(
                DialogueOption("amazing", "Amazing, but what do you intend to do now you've discovered it?"),
                DialogueOption("leave", "Well, I'll let you get on with your work then.")
            )

        label("amazing")
            nick("Well, there's all sorts to do. I need to observe its behaviour patterns and document its feeding habits.  The discovery is only just the beginning you know.")
            options(
                DialogueOption("think_trapped", "I think you're trapped."),
                DialogueOption("leave", "Well, I'll let you get on with your work then.")
            )

        label("think_trapped")
            nick("Well I think trapped is quite a negative way of looking at it.")
            goto("trapped_rest")

        label("leave")
            nick("It's always a pleasure to discuss my discoveries.")

        label("visit")
            player("Hello Nickolaus, how are you getting on with your discoveries?")
            nick("Wonderfully thank you, although I am still having just a little trouble convincing them to let me leave.")
            nick("I don't suppose you've managed to get that disguise I asked for yet?")
            goto("not_yet")

        label("not_yet")
            player("I'm afraid not yet.")
            nick("Well like I said, the Varrock fancy dress shop is a good bet if you have the materials, and there are plenty of feathers around here.")
            nick("And while you're working on that, I'll get back to studying these incredible winged wonders.")

        label("not_worn")
            player("Hello Nickolaus, how are you getting on with your discoveries?")
            nick("Wonderfully thank you, although I am still having just a little trouble convincing them to let me leave.")
            nick("I don't suppose you've managed to get that disguise I asked for yet?")
            exec { player, _ -> if (!spare(player)) loadLabel(player, "not_yet") }
            player("Yes, I have one right here.")
            nick("Well bring it over here then.  It's not much use to me over there.")

        label("hatchling")
            player("Hello Nickolaus, how are you getting on with your discoveries?")
            nick("What's this, a young hatchling?  Oh no, I hope it doesn't think I'm its dinner!")
            player("No, Nickolaus, it's me!  I'm just in disguise!")
            nick("You're sure...you're sure you're not going to eat me?")
            player("No of course not. You sent me to get you an eagle outfit remember?  So you could get out of this nest?")
            nick("Wow, that really is a very convincing disguise.  Have you got one for me too?")
            exec { player, _ -> if (!spare(player)) loadLabel(player, "not_yet") }
            player("Yes, I have one right here.")
            exec { player, _ ->
                if (removeItem(player, EAGLE_CAPE) && removeItem(player, FAKE_BEAK)) EaglesPeak.setStage(player, NICK_DISGUISED)
                else loadLabel(player, "not_yet")
            }
            line("You give Nickolaus a fake beak and an eagle feather cape.")
            nick("Excellent, now there is no way the eagle will be able to tell me from one of its own.")
            nick("Now you run off, and I'll meet you back down at the camp site.")

        label("given")
            player("I've given you the disguise you needed, can we go now?")
            nick("Calm down.  You must realise I can't leave just like that, this is far too amazing an opportunity.  Just go down to the camp site and I'll meet you there.")
    }

    /** A costume for Nickolaus: a cape and a beak in the pack, besides the pair the player may be wearing. */
    private fun spare(player: Player) = inInventory(player, EAGLE_CAPE) && inInventory(player, FAKE_BEAK)
}

/** Nickolaus back at his camp north of the peak. */
class NickolausCampDialogue : DialogueLabeller() {
    private fun nick(vararg lines: String) = npc(ChatAnim.NEUTRAL, NICK, *lines)

    override fun addConversation() {
        exec { player, _ ->
            val st = EaglesPeak.stage(player)
            loadLabel(player, when {
                st == NICK_DISGUISED || st == LESSON -> "lesson"
                st >= HAS_FERRET -> "after"
                else -> "before"
            })
        }

        label("before")
            player("Hello.")
            nick("Shhhh!  You'll scare the kebbits.")

        label("lesson")
            player("Hello again Nickolaus.")
            nick("Ah, hello again.  Can I help at all?")
            options(
                DialogueOption("ferret", "Well I was originally sent to find you because of a ferret.", "Well I was originally sent to find you because of a ferret.  Can you get me one at all?"),
                DialogueOption("eagles", "I was just wondering how you got on with those eagles."),
                DialogueOption("dropping", "No thanks.  I was just dropping by.", "No thanks.  I was just dropping by, wanted to make sure you hadn't been abducted again.")
            )

        label("ferret")
            nick("I'll do better than that.  I'll teach you how to capture one yourself.")
            options(
                DialogueOption("show", "That sounds good to me.", "That sounds good to me.  What do I do."),
                DialogueOption("no_time", "I've not got the time right now.")
            )

        label("show")
            nick("Come with me and I'll show you.")
            exec { player, _ ->
                EaglesPeak.setStage(player, LESSON)
                FerretLessonCutscene(player).start()
            }

        label("no_time")
            nick("Ah you don't get out of it that easily. When you've got the time come back and see me.")

        label("after")
            player("Hello again Nickolaus.")
            nick("Ah, hello again.  Can I help at all?")
            options(
                DialogueOption("eagles", "I was just wondering how you got on with those eagles."),
                DialogueOption("dropping", "No thanks.  I was just dropping by.", "No thanks.  I was just dropping by, wanted to make sure you hadn't been abducted again.")
            )

        label("eagles")
            nick("Ah wonderfully.  They're actually most cooperative creatures once they get used to you.  With some rope I'm sure you could find some way to tame them... maybe even fly on them.")

        label("dropping")
            nick("No such luck I'm afraid, but I'm sure I'll make another discovery soon enough.  I always seem to.")
    }
}

/** Asyff's eagle costumes, opened from his own dialogue's menu (AsyffDialogue) when the quest has something to say. */
class AsyffEaglesDialogue : DialogueLabeller() {
    companion object {
        /** The menu line the quest adds to Asyff's options, or null when it has nothing to say. */
        fun topic(player: Player): String? {
            val st = EaglesPeak.stage(player)
            val chat = EaglesPeak.vb(player, VB_NICK_CHAT)
            return when {
                st == OPENED_PEAK && chat == 3 -> "Well, specifically I'm after a couple of bird costumes."
                st == OPENED_PEAK && chat == 4 -> if (materials(player, 10)) "I've got the feathers and materials you requested." else "What was it you needed to make those eagle costumes again?"
                (st >= OPENED_PEAK && chat >= 5) || st > OPENED_PEAK -> "Could you make another eagle costume for me?"
                else -> null
            }
        }

        fun materials(player: Player, feathers: Int) =
            inInventory(player, EAGLE_FEATHER, feathers) && inInventory(player, SWAMP_TAR) && inInventory(player, YELLOW_DYE)
    }

    override fun addConversation() {
        exec { player, _ ->
            val st = EaglesPeak.stage(player)
            val chat = EaglesPeak.vb(player, VB_NICK_CHAT)
            loadLabel(player, when {
                st == OPENED_PEAK && chat == 3 -> "costumes"
                st == OPENED_PEAK && chat == 4 -> if (materials(player, 10)) "materials" else "again"
                else -> "another"
            })
        }

        label("costumes")
            player("Well, specifically I'm after a couple of bird costumes.")
            npc("Ah, an inspired choice. What kind of bird were you thinking of?")
            player("A giant eagle.")
            npc("Very interesting. Unfortunately I don't think I have any giant eagle costumes in stock at the moment.")
            npc("Of course if I had the materials I could make them for you.")
            player("What materials would you need?")
            npc("Well, the main problem is that I'm fresh out of giant eagle feathers. I've been meaning to get onto my supplier about that for some time.")
            player("Wait a second, you have a supplier? But I thought nobody knew where to find the nests?")
            npc("Well, there was some chap in desert clothing. He said his name was Ali. He assured me they were giant eagle feathers, although when I come to think about it they were suspiciously similar to chicken feathers.")
            npc("Anyway, you're probably looking at about 10 giant eagle feathers, assuming you can find a nest.")
            npc("I'd also need some swamp tar to hold things together and some yellow dye for the beaks.  Everything else I can supply myself.")
            player("I'll see what I can do.")
            exec { player, _ -> if (EaglesPeak.vb(player, VB_NICK_CHAT) < 4) EaglesPeak.setVb(player, VB_NICK_CHAT, 4) }

        label("again")
            player("What was it you needed to make those eagle costumes again?")
            npc("I should be able to knock something up if you get me 10 of the right sort of feather. I'll also need some swamp tar and some yellow dye.")

        label("materials")
            player("I've got the feathers and materials you requested. Can you make those giant eagle costumes for me now?")
            npc("Certainly. It'll also cost you 50 gold pieces.")
            options(
                DialogueOption("eagle_me", "Okay, here are the materials. Eagle me up.", skipPlayer = true),
                DialogueOption("expensive", "On second thoughts, that's too expensive.")
            )

        label("eagle_me")
            exec { player, _ -> if (!inInventory(player, COINS, 50)) loadLabel(player, "poor") }
            player("Okay, here are the materials.  Eagle me up.")
            exec { player, _ ->
                if (materials(player, 10) && removeItem(player, core.game.node.item.Item(EAGLE_FEATHER, 10)) && removeItem(player, SWAMP_TAR)
                    && removeItem(player, YELLOW_DYE) && removeItem(player, core.game.node.item.Item(COINS, 50))) {
                    addItemOrDrop(player, EAGLE_CAPE, 2)
                    addItemOrDrop(player, FAKE_BEAK, 2)
                    EaglesPeak.setVb(player, VB_NICK_CHAT, 5)
                } else loadLabel(player, "none")
            }
            npc("There we go; two eagle costumes. You should be the envy of the entire party with those.")
            player("Thanks.")

        label("poor")
            player("I'm afraid I don't have that much money with me.")

        label("expensive")
            npc("Well, feel free to come back if you change your mind.")

        label("another")
            player("Could you make another eagle costume for me?")
            npc("Certainly, if you can supply the materials. I'll need appropriate feathers, swamp tar and some yellow dye. It'll also cost you 25 gold pieces.")
            exec { player, _ -> if (!(materials(player, 5) && inInventory(player, COINS, 25))) loadLabel(player, "see") }
            // Not in the transcript: what happens when the player has them. Half of the first order's feathers for one costume.
            exec { player, _ ->
                if (removeItem(player, core.game.node.item.Item(EAGLE_FEATHER, 5)) && removeItem(player, SWAMP_TAR)
                    && removeItem(player, YELLOW_DYE) && removeItem(player, core.game.node.item.Item(COINS, 25))) {
                    addItemOrDrop(player, EAGLE_CAPE)
                    addItemOrDrop(player, FAKE_BEAK)
                } else loadLabel(player, "none")
            }
            line("Asyff makes you an eagle cape and a fake beak.")

        label("see")
            player("I'll see what I can do.")

        label("none")
    }
}
