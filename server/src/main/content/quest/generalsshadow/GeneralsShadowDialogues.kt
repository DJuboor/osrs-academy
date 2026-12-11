package content.quest.generalsshadow

import content.data.Quests
import content.quest.hazeelcult.HazeelCult
import content.quest.generalsshadow.GeneralsShadow as GS
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.item.Item
import org.rs09.consts.Items

// Dialogue: the OSRS transcript "Transcript:The General's Shadow", word for word (archive/online/osrs/transcripts-miniquests);
// the guardian ghost's lines are the RS transcript's. Lines the transcripts lack are marked "not in the transcript".

private const val MESSAGE = "Khazard says: 'The planets are nearing alignment; we will meet in the place of half light and ice soon. Beware of the others, for though they are weak and few, they are cunning.'"

/** General Khazard's ghost, south-east of Rellekka (5566, shown through 5573). */
class KhazardGhostDialogue : DialogueLabeller() {
    private fun k(anim: ChatAnim, vararg m: String) = npc(anim, GS.KHAZARD, *m)
    private fun k(vararg m: String) = npc(ChatAnim.NEUTRAL, GS.KHAZARD, *m)

    override fun addConversation() {
        val found = player?.let { GS.foundCount(it) } ?: 0
        exec { player, _ ->
            when {
                !GS.ghostspeak(player) -> loadLabel(player, "woo")
                !GS.robes(player) -> loadLabel(player, "opaque")
                else -> loadLabel(player, when (GS.stage(player)) {
                    GS.NOT_STARTED -> "start"
                    GS.SENT_TO_SEER -> "goldfish"
                    GS.SEER_VERDICT -> "verdict"
                    GS.SCOUTING -> "progress"
                    GS.ALL_SCOUTS -> "report"
                    GS.GOT_LEG -> "again"
                    else -> "done"
                })
            }
        }

        label("woo")
        k("Wooooo whooo wooo. Whoot!")
        player("You tell 'em.")

        label("opaque")
        k("You can see into the Shadow Realm and yet you are not of it. Oh well, you will be of no use.")
        player(ChatAnim.THINKING, "Huh? What do you mean I am not of it?")
        k("Your form is still solid. To be of the Shadow Realm you must be less opaque.")

        label("start")
        player("Hello, General.")
        k(ChatAnim.ANGRY, "What? You are not dead and yet you walk and talk in the Shadow Realm. Explain yourself.")
        player("I'm a being of great power and experience. I can see and speak to ghosts. For my assistance they clothed me in their garb. Can I offer you assistance, General?")
        k(ChatAnim.THINKING, "This intrigues me. How do you know me? You look familiar but I can't place it.")
        options(
            DialogueOption("eyes", "Uh, well, you don't really have eyes, so how can you tell?"),
            DialogueOption("faces", "I just have one of those faces."),
        )

        label("eyes")
        k("There are ways to see that you humans cannot grasp.")
        player("Oh.")
        goto("blood")

        label("faces")
        k("True, I never can tell you humans apart. You're all ugly creatures, anyway.")
        player(ChatAnim.ANGRY, "Hey!")
        goto("blood")

        label("blood")
        k("It doesn't matter anyway. You are not of the blood and I cannot trust you.")
        options(
            DialogueOption("trust", "I'm a very trustworthy person."),
            DialogueOption("untrust", "You're right. I'm completely untrustworthy.", skipPlayer = true),
        )

        label("trust")
        k("That is not something I can take your word on.")
        player("So who's word would you take?")
        k(ChatAnim.THINKING, "Hmm... There is one person's word I would believe. If you visited the Sin Seer, and she judged you trustworthy, then I would have use for you.")
        exec { player, _ -> if (GS.stage(player) == GS.NOT_STARTED) GS.setStage(player, GS.SENT_TO_SEER) }
        player("Where would I find her?")
        k("Well, considering I told you she was a seer, of sorts, I would imagine you would find her in Seers' Village. It is to the south of here, not far.")
        k("Go and see her, return with her report and I will see if I have use for you. You will be well rewarded.")
        player("Okay! That sounds reasonable. Sin Seer, huh? How do you know someone like her?")
        k("It's a long story, and I do not have the time to tell it.")

        label("untrust")

        label("goldfish")
        player(ChatAnim.THINKING, "Err, what was I supposed to do again?")
        k(ChatAnim.ANGRY, "You goldfish! Go find the Sin Seer - she will determine if you are trustworthy. She lives in Seers' Village to the south of here.")

        label("verdict")
        player("I have been to the Sin Seer. She has made her verdict.")
        k("And?")
        exec { player, _ -> if (!inInventory(player, GS.SEER_NOTE)) loadLabel(player, "nonote") }
        player("She said to give you this note to prove I went to see her.")
        exec { player, _ ->
            if (removeItem(player, GS.SEER_NOTE)) GS.setStage(player, GS.SCOUTING)
        }
        k("The note says you have committed many sins and atrocities in your life. I'm impressed; I will use you.")
        k("It has been a long time since I have left my home in the south. I have lost track of what is going on in the world, but now it is imperative that I know.")
        k("So, I sent out four scouts to gather information for me. I brought them to walk like me in the Shadow Realm, so they would be safe from my enemies.")
        k("I sent them on four missions. One was to go to the land of the gnomes and explore their holdings. One was to go to a jungle to the south. One was to explore where the White Knights rule. And one to the place that")
        k("I once called home - a place of great heat.")
        k("I am going to entrust you with a very important message, which you must deliver to each one of them.")
        k("Tell them: The planets are nearing alignment; we will meet in the place of half light and ice soon. Beware of the others, for though they are weak and few, they are cunning.")
        player("You can trust me to do it, sir!")

        label("nonote")
        player(ChatAnim.HALF_GUILTY, "Err, and I seem to have misplaced the note she gave me.")
        k(ChatAnim.ANGRY, "Well, you'd best go get another one! Be off with you!")

        label("progress")
        k("Do you make progress in finding my scouts?")
        if (found == 0) {
            player("I haven't found any. Where were they headed?")
        } else {
            val n = arrayOf("one", "two", "three", "three")[(found - 1).coerceIn(0, 3)]
            player("I've found $n, but they're kind of hard to find. Where were they headed again?")
        }
        player?.let { p ->
            if (!GS.found(p, GS.JUNGLE)) k("One was to go to a jungle to the south.")
            if (!GS.found(p, GS.GNOMES)) k("One was to go to the land of the gnomes and explore their holdings.")
            if (!GS.found(p, GS.FALADOR)) k("One was to explore where the White Knights rule.")
            if (!GS.found(p, GS.DESERT)) k("One was to go to a place of great heat.")
        }
        k("If I knew more of their locations I would go myself. Now go and finish the job.")

        label("report")
        player("I did it, sir! I found all of the scouts and delivered your message. The last one said I should report back to you.")
        k("Oh, and what did he say that for?")
        player("He said to tell you, 'We of the blood are still loyal. Pavlov is the messenger.'")
        k(ChatAnim.THINKING, "Ah. Interesting. Well, you have served your purpose. Now to award you with something appropriate.")
        k("There is a cave near where the fish-men gather. Go to the east branch of this cave and seek out one who lives in the Shadow Realm. He will reward you well.")
        player(ChatAnim.HAPPY, "Right! Fish-men. Cave. Ghost. Thanks, General!")
        k("Wait! Take this, it is the key to your reward.")
        exec { player, _ ->
            if (freeSlots(player) == 0) {
                loadLabel(player, "full")
            } else {
                addItem(player, GS.SEVERED_LEG)
                GS.setStage(player, GS.GOT_LEG)
                loadLabel(player, "given")
            }
        }

        label("full")
        k("You do not have enough space for it. Speak to me again when you do.")

        label("given")
        item(Item(GS.SEVERED_LEG), "The General hands you a severed leg.")
        exec { player, _ -> loadLabel(player, if (isQuestComplete(player, Quests.THE_HAND_IN_THE_SAND)) "hand" else "nohand") }

        label("hand")
        player(ChatAnim.DISGUSTED, "Ugh, well, at least it's not another hand.")
        k("Ah, you have dealt with severed limbs before?")
        player("It's a long story.")
        goto("dontworry")

        label("nohand")
        player(ChatAnim.DISGUSTED, "Ugh! A leg? That's revolting!")
        goto("dontworry")

        label("dontworry")
        k("Don't worry if you lose it, I can always get more to replace it.")

        label("again")
        options(
            DialogueOption("where", "Sorry, sir. Where was my reward again?"),
            DialogueOption("lost", "I lost the key to my reward."),
            DialogueOption("nevermind", "Never mind."),
        )

        label("where")
        k("There is a cave near where the fish-men gather. Go there and seek out one who lives in the Shadow Realm. He will reward you well.")

        label("lost")
        k(ChatAnim.ANGRY, "Incompetent fool!")
        exec { player, _ ->
            when {
                GS.hasLeg(player) -> loadLabel(player, "hasleg")
                freeSlots(player) == 0 -> loadLabel(player, "full")
                else -> { addItem(player, GS.SEVERED_LEG); loadLabel(player, "another") }
            }
        }

        label("hasleg")
        k("You already have one. What use could you have for two?")

        label("another")
        item(Item(GS.SEVERED_LEG), "The General hands you a severed leg.")
        k("Here, take another. They are easy to come by.")

        label("nevermind")

        label("done")
        player(ChatAnim.ANGRY, "Your dog attacked me. AGAIN!")
        k("He was angry that you killed him. Quite natural, really.")
        k(ChatAnim.ANGRY, "Now get out of here, you filthy skinbag. I will not waste my time on you.")
    }
}

/** The Sin Seer, upstairs in the spinning wheel house in Seers' Village (5571). */
class SinSeerDialogue : DialogueLabeller() {
    private fun s(anim: ChatAnim, vararg m: String) = npc(anim, GS.SIN_SEER, *m)
    private fun s(vararg m: String) = npc(ChatAnim.NEUTRAL, GS.SIN_SEER, *m)

    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (GS.stage(player)) {
                GS.NOT_STARTED -> "idle"
                GS.SENT_TO_SEER -> "seek"
                else -> "after"
            })
        }

        // not in the transcript: before Khazard sends anyone, she has no business with the player
        label("idle")
        s("Are you another one of those 'holier than thou' fools wanting to redeem themselves?")
        player("Uh, no. I was just leaving.")

        label("seek")
        player("I'm looking for the Sin Seer.")
        s(ChatAnim.SUSPICIOUS, "Are you another one of those 'holier than thou' fools wanting to redeem themselves?")
        player("Uh, no actually, I'm trying to join a really evil guy's team.")
        s(ChatAnim.HAPPY, "Really? Finally, something worthwhile.")
        s("It was fun messing with those devotees the first few times but, after a while, condemning people to an eternity of damnation gets a bit dull.")
        s("So, whom are you trying to hook up with? Dark priest? Warlord? Penguin?")
        player("Uh, I want to prove to General Khazard I'm trustworthy.")
        s(ChatAnim.ANNOYED, "Oh, that old fart? Is he still around? Humph. I dunno if I can be bothered.")
        options(
            DialogueOption("bribe", "Bribe", skipPlayer = true),
            DialogueOption("plead", "Plead", skipPlayer = true),
        )

        label("bribe")
        player("What if I pay you for the trouble - would you then? I can't imagine you make much money, seeing people's sins and all.")
        s("Oh, there's money in it. I just don't get invited to many parties.")
        s("You got me all excited about evil plots, and now it's just a matter of trust. I really can't be bothered to strain myself on that account.")
        player("Fine, you don't actually have to see my sins, just pronounce me to be trustworthy. I'll pay you and be on my way.")
        s("He'll know it's a lie. But I do need the cash, so I'll do it. Gimme 40 gold coins and you'll be as trustworthy as a newborn.")
        options(
            DialogueOption("paybribe", "Here's the money."),
            DialogueOption("nevermind", "Never mind.", skipPlayer = true),
        )

        label("paybribe")
        exec { player, _ -> if (!inInventory(player, Items.COINS_995, GS.SEER_FEE)) loadLabel(player, "poor") }
        s("Fine. I declare you trustworthy, if you consider bribing a seer a trustworthy transaction.")
        exec { player, _ -> pay(player) }
        s("Give this note to Khazard, it will prove you have been to see me.")
        item(Item(GS.SEER_NOTE), "You receive a note from the Sin Seer.")

        label("plead")
        player(ChatAnim.PANICKED, "PLEASE! I want to know what he's up to.")
        s(ChatAnim.EVIL_LAUGH, "Ooooh, you're going to learn of his plans and stab him in the back?")
        player("Absolutely.")
        s("Fine, give me 40 gold coins and I'll take a look at your sins.")
        options(
            DialogueOption("paysins", "Here's the money."),
            DialogueOption("nevermind", "Never mind.", skipPlayer = true),
        )

        label("paysins")
        exec { player, _ -> if (!inInventory(player, Items.COINS_995, GS.SEER_FEE)) loadLabel(player, "poor") }
        s("You have done many great deeds...but many terrible deeds. Sometimes you do them by accident, but are still sins. No, I would not trust you to walk my dog.")
        exec { player, _ -> pay(player) }
        s("Give this note to Khazard, it will prove you have been to see me.")
        item(Item(GS.SEER_NOTE), "You receive a note from the Sin Seer.")

        label("poor")
        s("Sorry, you don't have enough money.")

        label("nevermind")

        label("after")
        s(ChatAnim.ANNOYED, "Whatcha lookin' at chicken legs? Don't you have a General you should speak to?")
        options(
            DialogueOption("lostnote", "I lost the note.", optionIf = { player, _ -> GS.stage(player) == GS.SEER_VERDICT }),
            DialogueOption("nevermind", "Yes, I should get to that."),
        )

        label("lostnote")
        exec { player, _ ->
            if (inInventory(player, GS.SEER_NOTE)) loadLabel(player, "havenote") else addItemOrDrop(player, GS.SEER_NOTE)
        }
        s("Here ya go. Take more care of it this time.")

        label("havenote")
        s(ChatAnim.ANNOYED, "You already have one. Get on with you!")
    }

    private fun pay(player: core.game.node.entity.player.Player) {
        if (GS.stage(player) != GS.SENT_TO_SEER) return
        if (!removeItem(player, Item(Items.COINS_995, GS.SEER_FEE))) return
        addItemOrDrop(player, GS.SEER_NOTE)
        GS.setStage(player, GS.SEER_VERDICT)
    }
}

/** The four scouts (5567-5570 behind 5574-5577), one dialogue each, from the transcript's four sections. */
class ScoutDialogue(private val scout: Int) : DialogueLabeller() {
    private val head = GS.SCOUTS[scout]
    private fun s(anim: ChatAnim, vararg m: String) = npc(anim, head, *m)
    private fun s(vararg m: String) = npc(ChatAnim.NEUTRAL, head, *m)

    override fun addConversation() {
        exec { player, _ ->
            val stage = GS.stage(player)
            when {
                !GS.ghostspeak(player) -> loadLabel(player, "woo")
                !GS.robes(player) -> {
                    sendMessage(player, "They object to your opaque clothes.")
                    loadLabel(player, "opaque" + (1..5).random())
                }
                stage < GS.SCOUTING -> loadLabel(player, "busy")
                stage <= GS.ALL_SCOUTS && !GS.found(player, scout) -> loadLabel(player, "deliver")
                stage == GS.SCOUTING -> loadLabel(player, "hint")
                stage == GS.ALL_SCOUTS -> loadLabel(player, "whatnow")
                stage == GS.GOT_LEG -> loadLabel(player, "fishmen")
                else -> loadLabel(player, "hello")
            }
        }

        // not in the transcript: a scout without a ghostspeak amulet sounds as Khazard does
        label("woo")
        s("Wooooo whooo wooo. Whoot!")
        player("You tell 'em.")

        label("opaque1")
        s("I am on a mission. I cannot spare time to speak to you.")
        player("Okay.")
        label("opaque2")
        s(ChatAnim.ANGRY, "Spy! I shall kill you!")
        player(ChatAnim.SCARED, "Eek!")
        label("opaque3")
        s("You can see into the Shadow Realm, but you are not of it. I cannot trust you.")
        player(ChatAnim.THINKING, "I am not of it? What Shadow Realm? Hello? He's not listening.")
        label("opaque4")
        s(ChatAnim.ANGRY, "Begone, you filthy human. I spare no words for you.")
        player("All you had to say was: 'Please, come back some other time.'")
        label("opaque5")
        s("A mere mortal can see into the Shadow Realm? The General will want to know of this.")
        player("General who? Hello? How rude, he's not listening.")

        // not in the transcript: before Khazard sends the player, a scout has no time for them
        label("busy")
        s("I am on a mission. I cannot spare time to speak to you.")
        player("Okay.")

        label("deliver")
        when (scout) {
            GS.JUNGLE -> jungle()
            GS.GNOMES -> gnomes()
            GS.FALADOR -> falador()
            else -> desert()
        }
        exec { player, _ -> loadLabel(player, if (GS.deliver(player, scout) == 4) "last" else "hint") }

        label("hint")
        hint()

        label("last")
        player("Well, I've found all of you now.")
        s(ChatAnim.THINKING, "How do you mean?")
        player("The General sent me to find his four scouts, and now I've found all of you and delivered his message.")
        s("You have served the General well. I hope he rewards you. How did you come to his service?")
        player("He was surprised to see someone like me in the Shadow Realm and I offered to give him assistance if he needed it.")
        s(ChatAnim.SUSPICIOUS, "You did not know of him before that? I am surprised he would speak to someone who did not know of his greatness.")
        player(ChatAnim.ANGRY, "Greatness? He's crazy. He kidnapped innocent people and butchered them in his arena. Not to mention sicking that dog on people. Killing it was the best thing I ever...heard about.")
        s("Indeed? Strange you would serve a man you feel that way about, but I will not doubt the General's judgement. You'd best go back to the General and report. I have a message you could take him.")
        player("Okay, let 'er rip.")
        s("I have nothing to rip, but the message is 'We of the blood are still loyal. Pavlov is the messenger.'")
        player("Right, I'll remember that. Anything else?")
        s("No, you may go.")

        label("whatnow")
        player(ChatAnim.THINKING, "So, what was I supposed to do now?")
        s("You must speak to General Khazard to obtain your 'well-earned' reward.")

        label("fishmen")
        player(ChatAnim.THINKING, "The General said I would find my reward near where the fish-men gather. I don't know what he means!")
        s(ChatAnim.ROLLING_EYES, "The General is a bit...cliché. Fish-men are fishermen. Now, away with you!")

        label("hello")
        player("Hello again.")
        s("I can't speak to you; I must continue on my mission.")
    }

    private fun jungle() {
        player("Hello there! General Khazard sent me.")
        s("You must be a great mage to be able to see me, human.")
        player(ChatAnim.THINKING, "So, are you a ghost?")
        s("Nothing so morbid. I am a scout for Khazard, and I move more easily through the land unseen. There are enemies everywhere.")
        player(ChatAnim.THINKING, "If you're not a ghost, why do I need an Amulet of Ghostspeak to talk to you?")
        s("Those who walk fully in the Shadow Realm become warped by it and speak as ghosts do. That is why I cannot speak to you unless you wear the amulet.")
        player("Oh. Well, here's your message.")
        player(MESSAGE)
        s("Thank you, messenger.")
        player("So, how's your mission going?")
        s(ChatAnim.ANNOYED, "There is nothing pleasant about this land. The animals are vile, the temperature is unbearable and the plant life is often more dangerous than the animals.")
        player?.let { p ->
            if (isQuestComplete(p, Quests.JUNGLE_POTION)) s("There were some strange occurrences in Tai Bwo Wannai. The people fled their village because their gods were angry with them, or the like, but now they have returned. I must investigate why.")
            if (isQuestComplete(p, Quests.SHILO_VILLAGE)) s("Shilo Village was overrun with the undead, but someone of great ability has brought the situation under control.")
        }
        player("Well, there's always something interesting going on here.")
    }

    private fun gnomes() {
        player("Hello there! General Khazard sent me.")
        s(ChatAnim.ANGRY, "What news, skinbag?")
        player(ChatAnim.ANGRY, "Hey, no need to be rude.")
        s(ChatAnim.DISGUSTED, "Your smell disgusts me, so make it quick.")
        player(MESSAGE)
        s("I'll be glad when all this is over. The General will be strong again and we will push back this tide of filth that is humanity.")
        player(ChatAnim.ANGRY, "Oi! I am one of the filth, I mean, humans! Besides, we were here first.")
        s(ChatAnim.LAUGH, "Haa, haa, haa. Oh, you naive mortals. There were many here before you. The last time the General went north, all this land belonged to the elves. Do not think so highly of your race.")
        player("Discovered anything interesting on your travels?")
        s("As I passed through Ardougne, I overheard some news. The plague in the west grows worse. King Lathas's popularity continues to increase as he tries to combat it. I suspect there is more to be learned, but my")
        s("mission is to observe gnomes, not humans.")
        player?.let { p ->
            if (isQuestComplete(p, Quests.HAZEEL_CULT)) {
                if (HazeelCult.carnilleanArc(p)) s("I have heard that the cultists, who think they are so well hidden in the sewers, have failed in their ritual.")
                else s("I have heard that the cultists, who think they are so well hidden in the sewers, have succeeded in their ritual.")
            }
        }
        s("I head to the land of the gnomes; rumours say it is peaceful right now.")
        player?.let { p -> if (isQuestComplete(p, Quests.THE_GRAND_TREE)) s("But I hear Glough has lost his position as advisor.") }
        s("That is all I have heard.")
    }

    private fun falador() {
        player("Hello there! General Khazard sent me.")
        s(ChatAnim.HAPPY, "Finally, news! What message does he send?")
        player(ChatAnim.THINKING, "Err, it was something about planets.")
        s(ChatAnim.ANNOYED, "Well, spit it out! I can't wait here all day.")
        player(MESSAGE)
        s("Good. I long for the slaughter. These local squabbles and politics bore me. I wonder if the others have begun to move as well?")
        player(ChatAnim.THINKING, "The other what? Who are you slaughtering?")
        s("Ah, not for your ears, messenger!")
        player("So how's your mission going. Enjoying the Draynor woods?")
        player?.let { p ->
            if (isQuestComplete(p, Quests.VAMPIRE_SLAYER)) s("There is talk in the village that the Count of Draynor Manor has been slain by some meddling adventurer. I will need to enter the manor to verify this.")
            else s("The villagers still live in fear of the Count of Draynor Manor, so all is as it should be.")
        }
        s("Other than that, nothing of interest.")
    }

    private fun desert() {
        player("Hello there! General Khazard sent me.")
        s(ChatAnim.EXTREMELY_SHOCKED, "Gah! Don't sneak up on me!")
        player(ChatAnim.HALF_GUILTY, "Uh, sorry.")
        s(ChatAnim.AFRAID, "I think I can see my heart pounding!")
        player("You're pretty jumpy for a scout. I thought you'd be made of sterner stuff.")
        s("What is it you want exactly?")
        player("I bring a message from the General!")
        player(MESSAGE)
        s("Oh good, I long for the cold. This place is so hot! The General has told me much of his time spent here and I can see why he left.")
        player(ChatAnim.THINKING, "Oh, did the General live here?")
        s("Long ago, yes. But not by choice. His evil lord and master forced him and his kind to reside here.")
        player(ChatAnim.AMAZED, "Khazard with a master? Hard to believe. Who was it?")
        s("I think I have said too much already.")
        player("So what have you discovered on your travels through the desert?")
        s("The fighting in the desert has come to a stop. However, there is still much distrust between Menaphos and Al Kharid. It seems like it would be possible to reignite the war if needed.")
        player?.let { p ->
            if (isQuestComplete(p, Quests.DESERT_TREASURE)) s("I have heard whisperings in the bandit camp that the prisoner of Jaldraocht is now free.")
            if (isQuestComplete(p, Quests.ENAKHRAS_LAMENT)) s("I followed one called Lazim. He let slip that he had discovered the buried temple. Now the two others who were there are on the move. The General may find there are new players at the ritual this time.")
        }
        player("The desert seems to be a hotbed of information. Do you want me to relay any of this to the General?")
        s("Not at this time. I must investigate further.")
    }

    private fun hint() {
        when (scout) {
            GS.JUNGLE -> {
                player("Any idea where the other scouts are?")
                s("I am a scout, not a spy. I do not keep track of them.")
                s("I was told to go south, so here I am. I know one was to investigate the gnomes. I believe one headed towards Asgarnia. Another was told to go to a place of great heat, but that they would have to sneak through a pass.")
            }
            GS.GNOMES -> {
                player("I'm still looking for some of the other scouts. Any suggestions?")
                s("I was ordered west. One was told to seek out the warmth of the jungles. The other two headed east: one in search of deserts, the other in search of knights.")
            }
            GS.FALADOR -> {
                player("Have you been in touch with any of the other scouts?")
                s("I'm too busy scouting to be in touch. One headed this direction with me seeking the place of heat and sand, another sought a place of moisture and growth and the last sought gnomes.")
            }
            else -> {
                player("Any idea where I can find the other scouts?")
                s(ChatAnim.THINKING, "Hmm, I left one of them near a haunted wood - the trees kept trying to hit us. One scout headed for the jungle and the other for the gnomes.")
            }
        }
    }
}

/** The Shadow Realm's guardian in Bouncer's cavern (5572): replaces a lost shadow sword. RS transcript. */
class GuardianGhostDialogue : DialogueLabeller() {
    private fun g(vararg m: String) = npc(ChatAnim.NEUTRAL, GS.GUARDIAN_GHOST, *m)

    override fun addConversation() {
        exec { player, _ -> if (!GS.ghostspeak(player)) loadLabel(player, "woo") }
        player(ChatAnim.THINKING, "I fought a really big ghost dog in here - is he gone now?")
        g("Yes, he is gone from this place. You did a great thing removing him.")
        exec { player, _ -> if (GS.hasSword(player)) loadLabel(player, "kept") }
        player(ChatAnim.SAD, "But I lost my shadow sword and I don't know how to get it back.")
        g("Ah, so that is why you return. I can assist you in that and give you another.")
        exec { player, _ -> addItemOrDrop(player, GS.SHADOW_SWORD) }
        item(Item(GS.SHADOW_SWORD), "The ghost hands you a shadow sword.")
        goto("who")

        label("kept")
        g("You were well rewarded for your effort. But you should leave this place, for it is not wise to tarry.")
        goto("who")

        label("who")
        player(ChatAnim.THINKING, "Who are you anyway...or were you...?")
        g("Who I was does not matter. Now, I am a guardian for the Shadow Realm and I am protecting this area from any more disturbances.")
        g("There are those who walk in the Shadow Realm whom should not.")

        // not in the transcript: without the amulet he sounds as the other ghosts do
        label("woo")
        g("Wooooo whooo wooo. Whoot!")
        player("You tell 'em.")
    }
}
