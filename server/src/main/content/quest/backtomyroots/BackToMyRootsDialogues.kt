package content.quest.backtomyroots

import content.data.Quests
import content.quest.backtomyroots.BackToMyRoots.Companion as Q
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression as F
import core.game.node.entity.player.Player
import core.tools.END_DIALOGUE

/*
 * The quest's dialogue, word for word from the RuneScape wiki's transcript (archive/online/rs/transcripts-quests/
 * Transcript_Back to my Roots.wikitext). Lines the transcript does not have (the quest-free answers already in the Tribal
 * Totem dialogues, Horacio's services after the quest) are marked where they are written.
 */

private fun hasAnywhere(player: Player, id: Int) = hasAnItem(player, id, true).container != null

/** Horacio, by stage: the start, the progress chat, the report, the wild vine and the end. */
class HoracioRootsDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        val s = Q.stage(p)
        when (stage) {
            0 -> when {
                s == 0 -> npcl(F.HAPPY, "It's a fine day to be out in the garden, isn't it?").also { stage = 1 }
                s < Q.SEALED_POT -> npcl(F.HAPPY, "How goes the hunt, brave gardener?").also { stage = 100 }
                s == Q.SEALED_POT -> playerl(F.HAPPY, "Guess what? I got you a cutting...and it should still be alive, too!").also { stage = 200 }
                s == Q.REPORTED -> npcl(F.ASKING, "Umm... Have you had time to plant that vine yet?").also { stage = 300 }
                s < Q.VINE_KILLED -> npcl(F.PANICKED, "ARG! It's going to eat all me lovely flowers!").also { stage = 400 }
                s == Q.VINE_KILLED -> npcl(F.PANICKED, "What are you waiting for? Kill it!").also { stage = 450 }
                s < Q.COMPLETE -> if (freeSlots(p) < 1) {
                    npcl(F.NEUTRAL, "If you had space, I'd give you a seed to plant your own jade vine, come back when you can fit it in your pack.").also { stage = END_DIALOGUE }
                } else npcl(F.ANGRY, "You call yourself a farmer?! How could you let the vine go wild like that?").also { stage = 500 }
                else -> npcl(F.HAPPY, "It's a fine day to be out in the garden, isn't it?").also { stage = 600 }
            }
            // Before accepting
            1 -> options("Yes, it's very nice.", "So... who are you?").also { stage = 2 }
            2 -> when (buttonID) {
                1 -> playerl(F.HAPPY, "Yes, it's very nice.").also { stage = 3 }
                else -> playerl(F.ASKING, "So... who are you?").also { stage = 5 }
            }
            3 -> npcl(F.HAPPY, "Days like these make me glad to be alive!").also { stage = END_DIALOGUE } // Tribal Totem's line
            5 -> npcl(F.HAPPY, "My name is Horacio Dobson. I'm the gardener to Lord Handelmort. Take a look around this beautiful garden, all of this is my handiwork.").also { stage = 6 }
            6 -> options("So... do you garden round the back, too?", "Do you need any help?").also { stage = 7 }
            7 -> when (buttonID) {
                1 -> playerl(F.THINKING, "So... do you garden round the back, too?").also { stage = 10 }
                else -> playerl(F.ASKING, "Do you need any help?").also { stage = 20 }
            }
            10 -> npcl(F.HAPPY, "That I do!").also { stage++ }
            11 -> playerl(F.ASKING, "Doesn't all of the security around the house get in your way then?").also { stage++ }
            12 -> npcl(F.HAPPY, "Ah, I'm used to all that. I have my keys, the guard dogs know me, and I know the combinations to the door lock. It's rather easy, it's his middle name.").also { stage++ }
            13 -> playerl(F.ASKING, "Whose middle name?").also { stage++ }
            14 -> npcl(F.HALF_GUILTY, "Hum. I probably shouldn't have said that. Forget I mentioned it.").also { stage = END_DIALOGUE }
            20 -> npcl(F.HAPPY, "Actually, now you mention it, yes... I'm going to improve the garden around the house. Would you be willing to help me?").also { stage++ }
            21 -> options("Sure, I enjoy a bit of gardening.", "No thanks, I don't like getting my hands dirty.").also { stage++ }
            22 -> when (buttonID) {
                1 -> playerl(F.HAPPY, "Sure, I enjoy a bit of gardening.").also { startQuest(p, Quests.BACK_TO_MY_ROOTS); stage = 30 }
                else -> playerl(F.NEUTRAL, "No thanks, I don't like getting my hands dirty.").also { stage = 25 }
            }
            25 -> npcl(F.SAD, "Oh... I was rather hoping you could... but never mind, I'm sure I shall manage.").also { stage = END_DIALOGUE }
            30 -> npcl(F.HAPPY, "Well, let's see now. I'm reworking the beds and have marked out two special patches as you can see, they're a bit weedy at the moment, though. I'm sure Lord Handelmort will appreciate the beauty of what I have planned there. It may even cheer him up a little.").also { stage++ }
            31 -> playerl(F.ASKING, "What's wrong with him?").also { stage++ }
            32 -> npcl(F.SAD, "One of his treasures was stolen...").also { stage++ }
            33 -> playerl(F.HALF_GUILTY, "Oh...err...I see. There are some...nasty people around these days.").also { stage++ }
            34 -> npcl(F.NEUTRAL, "Indeed there are. Still, life isn't always a bed of roses is it? Back to the root of the problem: I need a very rare plant... and I think you can get it for me.").also { stage++ }
            35 -> playerl(F.ASKING, "Oh? What plant would that be? A magic tree?").also { stage++ }
            36 -> npcl(F.HAPPY, "Oh no, no, no. Nothing so mundane! It's a vine, you see...").also { stage++ }
            37 -> playerl(F.ASKING, "What sort of vine?").also { stage++ }
            38 -> npcl(F.HAPPY, "One that only grows wild in one place on Karamja just east of Shilo Village...at least, that's what I've heard from other gardeners. It's called the Jade Vine.").also { stage++ }
            39 -> playerl(F.ASKING, "Oh, right. So what's the problem? Why don't you just go and get it?").also { stage++ }
            40 -> npcl(F.NEUTRAL, "I tried...and failed lots of times. So has Garth - the farmer on Karamja - he knows quite a bit about the vine. You see, because it's so delicate, the cutting is very difficult to keep alive for very long. I have an idea, though: go talk to that mad Wizard Cromperty. He has been boasting recently that he has discovered preservation magic. I'm not sure I believe him, though.").also { stage++ }
            41 -> playerl(F.HAPPY, "Okay, I'm off to see the wizard...so long as he's not going to teleport me places again, we should be fine!").also { stage++ }
            42 -> npcl(F.HAPPY, "That would be excellent!").also { stage = END_DIALOGUE }
            // After accepting
            100 -> playerl(F.NEUTRAL, "Well...simply de vine...I haven't got the Jade Vine cutting yet.").also {
                stage = when {
                    s == Q.STARTED -> 101
                    s < Q.PACKAGE_OPENED -> 110
                    s == Q.PACKAGE_OPENED -> 120
                    else -> END_DIALOGUE
                }
            }
            101 -> playerl(F.HALF_GUILTY, "In fact... I've forgotten what I'm doing.").also { stage++ }
            102 -> npcl(F.WORRIED, "Oh dear! You were getting a special Jade Vine plant for me, but to protect it you'll need to talk to the Wizard Cromperty first.").also { stage++ }
            103 -> playerl(F.HAPPY, "Aha! I remember now.").also { stage = END_DIALOGUE }
            110 -> npcl(F.HALF_ROLLING_EYES, "I think the compost has gone to your head...").also { stage++ }
            111 -> playerl(F.ANNOYED, "Not yet, but Wizard Cromperty is driving me potty. He has me running about the city after his post").also { stage++ }
            112 -> npcl(F.ASKING, "I say, is that really necessary?").also { stage++ }
            113 -> playerl(F.NEUTRAL, "Apparently, it's for his preservation magic, but I think it's all a bit of an illusion.").also { stage++ }
            114 -> npcl(F.NEUTRAL, "Yes, but he's a wizard, isn't that what they do?").also { stage++ }
            115 -> playerl(F.HAPPY, "Look, don't worry, I'll get you your cutting.").also { stage = END_DIALOGUE }
            120 -> playerl(F.DISGUSTED, "But I did find something pretty awful in a package at the R.P.D.T.").also { stage++ }
            121 -> npcl(F.ASKING, "Oh? Does it give me a hand getting my Vine cutting?").also { stage++ }
            122 -> playerl(F.HALF_GUILTY, "Well...err...not exactly...").also { stage++ }
            123 -> npcl(F.ANNOYED, "Well then, get on with it!").also { stage = END_DIALOGUE }
            // Reporting back
            200 -> npcl(F.AMAZED, "Wow! You managed it - you must be an incredibly accomplished farmer, and quite handy in a muddle too. How did you find the trip?").also { stage++ }
            201 -> playerl(F.NEUTRAL, "Oh, it wasn't that hard.").also { stage++ }
            202 -> npcl(F.HAPPY, "Well, I think it was pretty amazing. As me old dad says, 'Looking for oranges on an apple tree will be fruitless searchin', but I appear to have picked a real ripe one in you.").also { stage++ }
            203 -> playerl(F.ASKING, "Glad to have helped. So... What do I get for trekking through hot jungle and risking my neck for this Vine?").also { stage++ }
            204 -> npcl(F.HAPPY, "Oh yes, yes, a very good farmer you are, far better than me - salt of the earth you might say.").also { stage++ }
            205 -> playerl(F.SUSPICIOUS, "What are you after?").also { stage++ }
            206 -> npcl(F.HALF_GUILTY, "Umm...well, you seem like such an accomplished farmer....").also { stage++ }
            207 -> playerl(F.SUSPICIOUS, "Yeeeesss?").also { stage++ }
            208 -> npcl(F.HALF_GUILTY, "Well I kind of thought that you might...").also { stage++ }
            209 -> playerl(F.SUSPICIOUS, "Might?").also { stage++ }
            210 -> npcl(F.HALF_GUILTY, "Err...plant and grow it?").also { stage++ }
            211 -> playerl(F.FURIOUS, "WHAT? After all I just went through to get you that wretched cutting? You now want me to grow it, too? Who's the gardener here?!").also { stage++ }
            212 -> npcl(F.NEUTRAL, "Hold your nasturtiums. I didn't ask you to chop your head off or anything. Just plant and grow the vine till it's adult. I can take over then. You see I've got all those ugly beds to dig and replant with new flowers.").also { stage++ }
            213 -> playerl(F.ANNOYED, "I have a feeling I'm going to regret this but okay. Just this once. And only because I wouldn't want to see you kill it and waste all my hard work.").also {
                Q.setStage(p, Q.REPORTED); stage = END_DIALOGUE
            }
            300 -> playerl(F.NEUTRAL, "No, but I will, eventually.").also { stage++ }
            301 -> npcl(F.NEUTRAL, "Well, I've managed to keep one patch free of weeds, you can use that one.").also { stage++ }
            302 -> playerl(F.NEUTRAL, "Okay.").also { stage = END_DIALOGUE }
            // Before the wild vine is dead
            400 -> playerl(F.WORRIED, "Never mind your flowers, what about yourself?").also { stage++ }
            401 -> npcl(F.PANICKED, "Quick, grab a hatchet and secateurs and kill it!").also { stage++ }
            402 -> playerl(F.ASKING, "A hatchet and secateurs?").also { stage++ }
            403 -> npcl(F.PANICKED, "Yes! I reckon it's the only way to kill it.").also { stage++ }
            404 -> playerl(F.HALF_ROLLING_EYES, "Erm, did you hear that through the grape vine?").also { stage++ }
            405 -> npcl(F.ANGRY, "Look, who's the gardener here?").also { stage++ }
            406 -> playerl(F.NEUTRAL, "Okay, okay, I just happen to have those with me!").also { stage++ }
            407 -> npcl(F.PANICKED, "Then what are you waiting for? Help me kill it!").also { stage = 450 }
            450 -> JadeVineFight.offer(this, p)
            451 -> { end(); JadeVineFight.enter(p) }
            452 -> npcl(F.WORRIED, "It doesn't look like you're prepared properly. You'll need to be wielding a hatchet to fight the vine!").also { stage++ }
            453 -> playerl(F.NEUTRAL, "Okay, I'll go grab one.").also { stage = END_DIALOGUE }
            // Finishing
            500 -> playerl(F.ANNOYED, "Oh, stop vining. I didn't know it would go wild and try to kill you.").also { stage++ }
            501 -> npcl(F.SAD, "Oh, I don't think I can take much more of this.").also { stage++ }
            502 -> playerl(F.ASKING, "Do they always do that?").also { stage++ }
            503 -> npcl(F.NEUTRAL, "Why, yes, they do. If you let this species get wild by leaving it unpruned, it will attack anything. Some closely related species that can pop up pretty much anywhere has a large purple fruit, you've probably seen it.").also { stage++ }
            504 -> npcl(F.HAPPY, "Anyway, thank you for saving my life.").also { stage++ }
            505 -> playerl(F.HAPPY, "You're welcome.").also { stage++ }
            506 -> npcl(F.HAPPY, "Here, take this seed that the vine dropped and if you need another, let me know. You can use the other vine patch here if you want. Remember that if you don't prune your vine every couple of days, it will grow wild and you'll have to kill it...or get me to do it.").also { stage++ }
            507 -> npcl(F.HAPPY, "I'm going to go replant my vine - now we have seeds it'll be easy! Oh, I'm so glad you managed to help, I'm going to contact the Slayer Masters about this, I bet they haven't fought a strongylodon macrobotrys vine for a long time, we thought they'd been hunted to extinction at one point.").also { stage++ }
            508 -> npcl(F.HAPPY, "Still, your jade vine may prove useful for training your Slayer abilities.").also {
                if (Q.stage(p) == Q.VINE_CUT && addItem(p, Q.JADE_VINE_SEED)) finishQuest(p, Quests.BACK_TO_MY_ROOTS)
                stage = END_DIALOGUE
            }
            // After the quest: his services for the player's own vine (lines written for this world: no transcript has them)
            600 -> options("Can I have another jade vine seed?", "Would you look after my jade vine for me?", "Nothing, thanks.").also { stage++ }
            601 -> when (buttonID) {
                1 -> playerl(F.ASKING, "Can I have another jade vine seed?").also { stage = 610 }
                2 -> playerl(F.ASKING, "Would you look after my jade vine for me?").also { stage = 620 }
                else -> playerl(F.NEUTRAL, "Nothing, thanks.").also { stage = END_DIALOGUE }
            }
            610 -> when {
                hasAnywhere(p, Q.JADE_VINE_SEED) -> npcl(F.NEUTRAL, "You've already got one! Plant that before you come asking for more.").also { stage = END_DIALOGUE }
                JadeVinePatch.occupied(p) -> npcl(F.NEUTRAL, "You've a vine in your patch already. Clear it first and I'll give you another seed.").also { stage = END_DIALOGUE }
                freeSlots(p) < 1 -> npcl(F.NEUTRAL, "If you had space, I'd give you a seed. Come back when you can fit it in your pack.").also { stage = END_DIALOGUE }
                else -> npcl(F.HAPPY, "Of course, here you are. Mind you prune it this time!").also { addItem(p, Q.JADE_VINE_SEED); stage = END_DIALOGUE }
            }
            620 -> when {
                JadeVinePatch.isProtected(p) -> npcl(F.HAPPY, "I'm already looking after it for you.").also { stage = END_DIALOGUE }
                !JadeVinePatch.growing(p) -> npcl(F.NEUTRAL, "There's nothing growing in your patch to look after.").also { stage = END_DIALOGUE }
                !inInventory(p, JadeVinePatch.WILDBLOOD_HOPS, 10) -> npcl(F.NEUTRAL, "I'll keep it free of disease for ten wildblood hops. Bring me those and it's a deal.").also { stage = END_DIALOGUE }
                else -> npcl(F.HAPPY, "Ten wildblood hops and it's a deal. I'll keep it free of disease for you.").also { stage++ }
            }
            621 -> options("Here, take the hops.", "No, I'll look after it myself.").also { stage++ }
            622 -> when (buttonID) {
                1 -> playerl(F.HAPPY, "Here, take the hops.").also {
                    if (removeItem(p, core.game.node.item.Item(JadeVinePatch.WILDBLOOD_HOPS, 10))) JadeVinePatch.protect(p)
                    stage = 623
                }
                else -> playerl(F.NEUTRAL, "No, I'll look after it myself.").also { stage = END_DIALOGUE }
            }
            623 -> npcl(F.HAPPY, "Thank you. I'll make sure no disease gets to it. Pruning it is still your job, mind!").also { stage = END_DIALOGUE }
        }
    }
}

/** Horacio as the vine grows wild in his patch, right after the planting. */
class HoracioWildDialogue(private val from: Int = 0) : DialogueFile() {
    init { stage = from }

    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        when (stage) {
            0 -> npcl(F.PANICKED, "ARG! It's grown out of control! You should have pruned it yesterday... Now we'll need a hatchet and secateurs to deal with it. Can you help fight it?").also { stage++ }
            1 -> options("Okay, I'm ready for combat.", "Hang on, I'm not ready for combat.").also { stage++ }
            2 -> when (buttonID) {
                1 -> playerl(F.NEUTRAL, "Okay, I'm ready for combat.").also { stage = 450 }
                else -> playerl(F.WORRIED, "Hang on, I'm not ready for combat yet.").also { stage = END_DIALOGUE }
            }
            450 -> JadeVineFight.offer(this, p)
            451 -> { end(); JadeVineFight.enter(p) }
            452 -> npcl(F.WORRIED, "It doesn't look like you're prepared properly. You'll need to be wielding a hatchet to fight the vine!").also { stage++ }
            453 -> playerl(F.NEUTRAL, "Okay, I'll go grab one.").also { stage = END_DIALOGUE }
        }
    }
}

/** Wizard Cromperty's Back to my Roots topic, before the cutting is sealed. */
class CrompertyRootsDialogue(private val from: Int = 0) : DialogueFile() {
    init { stage = from }

    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        val s = Q.stage(p)
        when (stage) {
            0 -> options("Talk about Back to my Roots", "Talk about something else").also { stage++ }
            1 -> when (buttonID) {
                1 -> when {
                    s == Q.STARTED -> playerl(F.ASKING, "Horacio tells me that you may have something that could help me preserve a vine cutting?").also { stage = 10 }
                    s < Q.PACKAGE_OPENED -> npcl(F.ASKING, "Have you gotten those lazy workers to deliver my parcel yet?").also { stage = 30 }
                    s == Q.PACKAGE_OPENED -> playerl(F.NEUTRAL, "You should have your parcel now, I solved the problem at the R.P.D.T., although it was rather...unpleasant.").also { stage = 40 }
                    s == Q.LID_BROKEN && !(inInventory(p, Q.POT_LID) && getAttribute(p, Q.ATTR_NEW_LID, false)) -> npcl(F.ASKING, "Have you made the pot lid yet?").also { stage = 60 }
                    s == Q.LID_BROKEN -> npcl(F.HAPPY, "Ah, brilliant, I see you have completed a fine work of art.").also { stage = 70 }
                    else -> npcl(F.THINKING, "I think it was that you were to talk to a nice man called Garth.").also { stage = 90 } // repeats his own line
                }
                else -> { end(); p.dialogueInterpreter.open(Q.CROMPERTY, npc) }
            }
            10 -> npcl(F.HAPPY, "Ah yes, my very latest invention, but it's still in experimental stages at the moment, and quite fragile.").also { stage++ }
            11 -> playerl(F.ASKING, "So what is it and can I have one?").also { stage++ }
            12 -> npcl(F.NEUTRAL, "Oh, can't possibly let you have one I'm afraid. All top secret and hush-hush.").also { stage++ }
            13 -> playerl(F.HALF_WORRIED, "Look, I need it to help Horacio...please?").also { stage++ }
            14 -> npcl(F.THINKING, "Well...I guess you did test out my teleportation device last time, I suppose you might be of some help now.").also { stage++ }
            15 -> playerl(F.SUSPICIOUS, "That sounds like you want me to do something.").also { stage++ }
            16 -> npcl(F.ANNOYED, "Indeed! You see, my latest rather clever magical preserving device requires one more missing part...quite a specialist part and it's those terribly lackadaisical workers at the R.P.D.T. who refuse to budge. I tell you, they never seem to do any work...except putting the kettle on...and another thing...").also { stage++ }
            17 -> playerl(F.NEUTRAL, "Okay, okay, I'll go see what I can do about it.").also { stage++ }
            18 -> npcl(F.HAPPY, "Oh, would you? I'd be ever so grateful...and might even let you use my new magical preservation magic thingummy.").also { stage++ }
            19 -> playerl(F.HALF_ROLLING_EYES, "*sigh* I guess I'd better see what's happening at the R.P.D.T. depot then.").also { Q.setStage(p, Q.CROMPERTY_ASKED); stage = END_DIALOGUE }
            30 -> playerl(F.NEUTRAL, "Not yet, but I will, even if I have to box them round the ears.").also { stage = END_DIALOGUE }
            40 -> npcl(F.HAPPY, "Ah, excellent. You are a handy person to have around, you know.").also { stage++ }
            41 -> { end(); CrompertyTable.inspect(p, npc) }
            // resumed after he looks in the parcel at his table
            42 -> npcl(F.FURIOUS, "Argh! My specialist equipment is broken. Those bumbling idiots at the R.P.D.T. have messed up a simple job again!").also { stage++ }
            43 -> playerl(F.NEUTRAL, "It's a pot lid.").also { stage++ }
            44 -> npcl(F.ANGRY, "WHAT? I'll have you know this is specialist magical equipment.").also { stage++ }
            45 -> playerl(F.NEUTRAL, "It's still a pot lid.").also { stage++ }
            46 -> npcl(F.ANGRY, "Are you implying that I'm lying, young ${if (p.isMale) "man" else "woman"}?").also { stage++ }
            47 -> playerl(F.HALF_GUILTY, "No, not at all, sir... *whispers* I'm implying you're a bit potty.").also { stage++ }
            48 -> npcl(F.ANNOYED, "I heard that... I will need a new one, do you think you can make it?").also { stage++ }
            49 -> playerl(F.HALF_ROLLING_EYES, "Some people make pottery to urn a living, but not me: I just run errands for potty wizards...").also { stage++ }
            50 -> npcl(F.ANGRY, "Why, you young whippersnapper! Don't you know that only foolish potters make wisecracks?").also { stage++ }
            51 -> playerl(F.NEUTRAL, "Okay, okay, I'll make your pot lid.").also { Q.setStage(p, Q.LID_BROKEN); stage = END_DIALOGUE }
            60 -> playerl(F.NEUTRAL, "Not yet, no.").also { stage++ }
            61 -> npcl(F.ANNOYED, "Well, get cracking then!").also { stage++ }
            62 -> playerl(F.ASKING, "I thought you wanted a whole pot lid?").also { stage++ }
            63 -> npcl(F.FURIOUS, "...!").also { stage = END_DIALOGUE }
            70 -> playerl(F.NEUTRAL, "It's a pot lid.").also { stage++ }
            71 -> npcl(F.HAPPY, "Yes, yes, it is, I hope it fits your pot okay - you do have a pot to go with it, right? You'll need both the pot and the lid to preserve the cutting, and make sure the seal is nice and tight. Now, to find out more about how to take the cuttings, Horacio tells me to tell you that...err...or is that the other way round?").also { stage++ }
            72 -> playerl(F.ANNOYED, "Just tell me what Horacio said...").also { stage++ }
            73 -> npcl(F.THINKING, "I think it was that you were to talk to a nice man called Garth.").also { stage++ }
            74 -> playerl(F.HALF_ROLLING_EYES, "Well, that really helps... Runescape's not exactly small, you know.").also { stage++ }
            75 -> npcl(F.THINKING, "Erm. Oh. I think he said something about a jungle and that Garth was a farmer.").also { stage++ }
            76 -> playerl(F.HAPPY, "Ahh, that Garth, on Karamja. Right, I'll go see him then.").also { Q.setStage(p, Q.LID_MADE); stage++ }
            77 -> npcl(F.HAPPY, "Would you like me to telep-").also { stage++ }
            78 -> playerl(F.PANICKED, "No! I'll walk, thanks!").also { stage++ }
            79 -> npcl(F.AMAZED, "You can walk on water? How impressive... I'll want to talk to you about that sometime. Perhaps I could manipulate the molecules and make them somehow get friendlier and then I could...").also { stage++ }
            80 -> dialogue("You think it best to depart before Wizard Cromperty thinks up anymore inventions.").also { stage = END_DIALOGUE }
            90 -> playerl(F.HAPPY, "Ahh, that Garth, on Karamja. Right, I'll go see him then.").also { stage = END_DIALOGUE }
        }
    }
}

/** Cromperty "teleports" to the parcel on his table (his double, NPC 6386, shows while varbit 4056 is 1). */
object CrompertyTable {
    fun inspect(player: Player, npc: core.game.node.entity.npc.NPC?) {
        lock(player, 5)
        setVarbit(player, Q.VARBIT_CROMPERTY_AT_TABLE, 1)
        runWorldTask(1) {
            findLocalNPC(player, Q.CROMPERTY_DOUBLE)?.let { sendChat(it, "Now, let's see what we have here...") }
        }
        runWorldTask(4) {
            setVarbit(player, Q.VARBIT_CROMPERTY_AT_TABLE, 0)
            openDialogue(player, CrompertyRootsDialogue(42), npc ?: findLocalNPC(player, Q.CROMPERTY) ?: return@runWorldTask)
        }
    }
}

/** An R.P.D.T. employee about the smelly package and, later, the hand dropped outside. */
class RpdtRootsDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        val s = Q.stage(p)
        when (stage) {
            0 -> when {
                s == Q.CROMPERTY_ASKED -> playerl(F.ASKING, "What's the holdup here?").also { stage = 10 }
                s == Q.RPDT_SPOKEN -> npcl(F.ASKING, "Have you opened the package yet?").also { stage = 40 }
                !getAttribute(p, ATTR_TOLD, false) -> playerl(F.DISGUSTED, "Well, I got it open...not sure I wanted to, though.").also { setAttribute(p, ATTR_TOLD, true); stage = 50 }
                else -> playerl(F.PANICKED, "I lost the hand!").also { stage = 70 }
            }
            10 -> npcl(F.ANNOYED, "It's stinkin' up the place.").also { stage++ }
            11 -> playerl(F.ASKING, "What is?").also { stage++ }
            12 -> npcl(F.DISGUSTED, "The package...over there on the table.").also { stage++ }
            13 -> playerl(F.ASKING, "So why not deliver it then? You guys always seem to be sitting around while Postie Pete is out there pushing the envelope in mail delivery performance.").also { stage++ }
            14 -> npcl(F.NEUTRAL, "Can't. The label's unreadable, think it got a bit water damaged, came in on the shipment from Karamja last week in that big storm.").also { stage++ }
            15 -> playerl(F.ASKING, "So...if you can't deliver it, why not open it and find out what's inside?").also { stage++ }
            16 -> npcl(F.AMAZED, "Ooooh...can't do that, more than my job's worth! See, policy 387.29 sub paragraph 4 states that no package is to be tampered with or opened by R.P.D.T. workers whilst in the care of the R.P.D.T.... So, you see, there's no way we can open it - we'll just have to have another cup of tea and stay out of the stink.").also { stage++ }
            17 -> playerl(F.HALF_ROLLING_EYES, "Erm, look, I hate to point out the obvious, but... I'm not an R.P.D.T. worker.").also { stage++ }
            18 -> npcl(F.THINKING, "'Ere, I just thought of somethin'. You're not an R.P.D.D. worker.").also { stage++ }
            19 -> playerl(F.ANNOYED, "That's what I jus-").also { stage++ }
            20 -> npcl(F.HAPPY, "You can open it! Then we can get back to work, we got about a week's backlog now 'coz of the stench.").also { stage++ }
            21 -> playerl(F.HALF_ROLLING_EYES, "*sighs* Why do I have to think of everything?").also { stage++ }
            22 -> npcl(F.HAPPY, "Was my idea! So... Are you going to open it?").also { stage++ }
            23 -> playerl(F.NEUTRAL, "I guess I'll have to if I'm not to disillusion the wizard.").also { Q.setStage(p, Q.RPDT_SPOKEN); stage = END_DIALOGUE }
            40 -> playerl(F.DISGUSTED, "Nope, not yet. Looks a bit smelly to me.").also { stage++ }
            41 -> npcl(F.ANNOYED, "That's why we're not working! Do you see any parcels being carried out of here?").also { stage++ }
            42 -> playerl(F.NEUTRAL, "I guess I'll have to open it then.").also { stage++ }
            43 -> npcl(F.NEUTRAL, "Yep. Let us know when you have, I'm kinda curious as to what's in it.").also { stage = END_DIALOGUE }
            50 -> npcl(F.DISGUSTED, "So's I see. Looked pretty nasty to me. Hope you can dispose of it.").also { stage++ }
            51 -> playerl(F.NEUTRAL, "Yes...I think it belongs to a wizard I sort of know.").also { stage++ }
            52 -> npcl(F.ASKING, "Sort of?").also { stage++ }
            53 -> playerl(F.NEUTRAL, "Well, I didn't really get to know him till after he was dead. But he ended up being fairly handy as I now get lots of sand.").also { stage++ }
            54 -> npcl(F.SUSPICIOUS, "Errr...yeah...right. Look, I got work to do, so you can go now.").also { stage++ }
            55 -> playerl(F.HAPPY, "Oh yes, Wizard Cromperty will so look forward to his parcel. Will you deliver that now?").also { stage++ }
            56 -> npcl(F.HAPPY, "Of course. We'll make it our first priority.").also { stage++ }
            57 -> playerl(F.NEUTRAL, "I'll go see him then and get rid of this...err...appendage. Zavistic might be happy to see his apprentice.").also { stage = END_DIALOGUE }
            70 -> npcl(F.NEUTRAL, "Calm down, lad, I can give you a hand.").also { stage++ }
            71 -> playerl(F.HAPPY, "Oh really? How kind of you.").also { stage++ }
            72 -> npcl(F.ASKING, "Sure, what do you need help with?").also { stage++ }
            73 -> playerl(F.ANNOYED, "Nooo... I mean the hand! The one I got out of the package.").also { stage++ }
            74 -> npcl(F.NEUTRAL, "Oh, that one. Yeah, we found it just outside: you dropped it.").also { stage++ }
            75 -> playerl(F.ASKING, "Can I have it back, please?").also { stage = if (freeSlots(p) < 1) 76 else 78 }
            76 -> npcl(F.NEUTRAL, "Would love to give you the hand...but you don't have space for it. Please make space and come back to claim it...as quick as you can. We don't want it here!").also { stage++ }
            77 -> playerl(F.NEUTRAL, "Oh, ok.").also { stage = END_DIALOGUE }
            78 -> npcl(F.HAPPY, "Yes, yes, you can. We definitely don't want it hanging around here anymore!").also { addItem(p, Q.HAND); stage++ }
            79 -> playerl(F.HAPPY, "Thanks so much!").also { stage = END_DIALOGUE }
        }
    }

    companion object {
        const val ATTR_TOLD = "/save:backtomyroots:rpdt-told"

        /** Whether this quest has something for the employee to say: the package, its aftermath, or a lost hand. */
        fun wants(player: Player): Boolean {
            val s = Q.stage(player)
            if (s == Q.CROMPERTY_ASKED || s == Q.RPDT_SPOKEN) return true
            if (s < Q.PACKAGE_OPENED) return false
            if (s == Q.PACKAGE_OPENED && !getAttribute(player, ATTR_TOLD, false)) return true
            return !getAttribute(player, Q.ATTR_HAND_GIVEN, false) && !hasAnywhere(player, Q.HAND)
        }
    }
}

/** Garth's "Talk about the Back to my Roots quest." topic, ahead of his gardener's menu. */
class GarthRootsDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        val s = Q.stage(p)
        when (stage) {
            0 -> options("Would you look after my crops for me?", "Talk about the Back to my Roots quest.", "Can you sell me something?", "That's all, thanks.", title = "Choose an option:").also { stage++ }
            1 -> when (buttonID) {
                2 -> when {
                    s == Q.LID_MADE -> playerl(F.NEUTRAL, "Horacio has told me that you know a lot about taking root cuttings.").also { stage = 10 }
                    s == Q.GARTH_SPOKEN -> npcl(F.ASKING, "Got that cutting yet?").also { stage = 40 }
                    else -> playerl(F.HAPPY, "Hello, Garth.").also { stage = 60 }
                }
                4 -> { end() }
                else -> { end(); p.dialogueInterpreter.open(Q.GARTH, npc) }
            }
            10 -> npcl(F.HAPPY, "Oo, oi. That I do.").also { stage++ }
            11 -> playerl(F.ASKING, "Erm...do you think you could pass on some of that knowledge to me?").also { stage++ }
            12 -> npcl(F.HAPPY, "Oo, arr. That I could.").also { stage++ }
            13 -> playerl(F.ASKING, "I see. Please tell me how to take a root cutting from the Jade Vine over to the east of Shilo Village?").also { stage++ }
            14 -> npcl(F.HAPPY, "See, you only have to ask properly and you shall gets. Now...let's get to the root of the problem.").also { stage++ }
            15 -> npcl(F.NEUTRAL, "Root cuttings are very fragile, especially from that great vine, I've tried several times but never managed to keep the thing alive long enough. It doesn't seem to like to be exposed to the air much, so sealing it up some how would be good.").also { stage++ }
            16 -> playerl(F.NEUTRAL, "Yes, Horacio said that, so I went to Wizard Cromperty and he told me about this magical preservation device.").also { stage++ }
            17 -> npcl(F.HAPPY, "Oo, he is a wonderful wizard.").also { stage++ }
            18 -> playerl(F.NEUTRAL, "Oh, yes, he's a wonderful wizard because...").also { stage++ }
            19 -> npcl(F.ASKING, "Because?").also { stage++ }
            20 -> playerl(F.THINKING, "Because...").also { stage++ }
            21 -> playerl(F.NEUTRAL, "Because he reminded me of this pot lid to seal the cutting away in a pot.").also { stage++ }
            22 -> playerl(F.THINKING, "I must remember to bring a pot with me before I go into the Vine...a pot lid is no good on its own, though.").also { stage++ }
            23 -> npcl(F.NEUTRAL, "Oo, oi. That looks about right, though you might need to try several times to find a cutting that will take. Okay, tools you'll need for taking the cutting would be a plant pot full of earth like you can use for trees, secateurs and obviously a spade to dig down to the roots.").also { stage++ }
            24 -> npcl(F.NEUTRAL, "You'll also need to do this right close to the main trunk; I had no success at all with the smaller roots further out. That might prove a bit of a problem.").also { stage++ }
            25 -> playerl(F.ASKING, "Oh? What's the problem?").also { stage++ }
            26 -> npcl(F.NEUTRAL, "Well, you might have a problem getting to the main roots now, it's been a while since I last tried...and even then it wasn't easy at all. You'll definitely need yer wood hatchet and something to hack down the jungle. It's kind of wild and overgrown - make sure you have an escape root.").also { stage++ }
            27 -> playerl(F.WORRIED, "Oh dear. I should go prepared then.").also { stage++ }
            28 -> npcl(F.NEUTRAL, "Oo, oi. Most definitely. You'll have problems if you're not prepared. Just like soil if it's not been weeded. Don't forget to seal that cutting away as soon as it takes, else you'll be needing to go back there again.").also {
                Q.goodRoot(p); Q.setStage(p, Q.GARTH_SPOKEN); stage = END_DIALOGUE
            }
            40 -> playerl(F.NEUTRAL, "No, do you have any more cutting remarks for me today?").also { stage++ }
            41 -> npcl(F.LAUGH, "Oo. That was almost funny. You should quit farming and practice your comedy.").also { stage++ }
            42 -> options("Please tell me again about root cuttings.", "Very funny. I'm not hanging around here.").also { stage++ }
            43 -> when (buttonID) {
                1 -> playerl(F.ASKING, "Please tell me again about root cuttings from the Jade Vine to the east of Shilo Village.").also { stage = 44 }
                else -> playerl(F.ANNOYED, "Very funny. I'm not hanging around here.").also { stage = END_DIALOGUE }
            }
            44 -> npcl(F.AMAZED, "Oo! Still not managed it?").also { stage++ }
            45 -> playerl(F.NEUTRAL, "No. Not yet. You know - people who throw dirt are sure to lose ground.").also { stage++ }
            46 -> npcl(F.LAUGH, "Oo, another funny... Well done, when are you going to make a career of it?").also { stage++ }
            47 -> playerl(F.SILENT, "...").also { stage++ }
            48 -> npcl(F.NEUTRAL, "Err...yes, right then. Tools you'll need for taking the cutting would be a plant pot full of earth like you can use for trees, secateurs and obviously a spade to dig down to the roots. Don't forget your sealed potty thing that the mad wizard told you about.").also { stage++ }
            49 -> npcl(F.NEUTRAL, "You'll also need to do this right close to the main trunk, I had no success at all with the smaller roots further out. But that might prove a bit of a problem because of the tangled mess it all is now.").also { stage++ }
            50 -> npcl(F.NEUTRAL, "Oo, you might also need to try several times to get your cutting to take. Don't' forget to seal that cutting away as soon as it takes, else you'll be needing to go back there again.").also { stage++ }
            51 -> playerl(F.NEUTRAL, "Right. Okay.").also { stage = END_DIALOGUE }
            60 -> npcl(F.HAPPY, "Oo! I see from your face that you have managed to grow a cutting successfully! Well done.").also {
                stage = if (hasAnywhere(p, Q.SEALED_POT_ITEM) || s >= Q.PLANTED) 61 else 70
            }
            61 -> playerl(F.HAPPY, "Yes, it was a case of trowel and error.").also { stage++ }
            62 -> npcl(F.HALF_ROLLING_EYES, "That was a really seedy pun. I think you should take your cutting and leaf.").also { stage++ }
            63 -> playerl(F.LAUGH, "Me?! That was even worse! So where should I grow?").also { stage++ }
            64 -> npcl(F.ANNOYED, "For the love of Guthix, please see Horacio as soon as possible, my poor ears won't take mulch more!").also { stage++ }
            65 -> playerl(F.HAPPY, "Okay, okay, I'm growing, I'm growing!").also { stage++ }
            66 -> dialogue("Garth threatens you with a spade. You think it's time to leave.").also { stage = END_DIALOGUE }
            70 -> playerl(F.HALF_GUILTY, "Yes.. I did. But I lost it somewhere.").also { stage++ }
            71 -> npcl(F.HAPPY, "Oooo. No, no, no, no. I gots it right here. Found it laying just over there on the hill, had a little peek in and knew it was your work. It's still alive.").also { stage = if (freeSlots(p) < 1) 72 else 74 }
            72 -> playerl(F.NEUTRAL, "I'll be back when I have space for it!").also { stage++ }
            73 -> npcl(F.HAPPY, "Oo, oi.").also { stage = END_DIALOGUE }
            74 -> playerl(F.HAPPY, "Excellent! May I have it please?").also { addItem(p, Q.SEALED_POT_ITEM); stage++ }
            75 -> npcl(F.HAPPY, "Oo, oi, young sir. 'Ere you go.").also { stage++ }
            76 -> playerl(F.HAPPY, "Thank you very much!").also { stage++ }
            77 -> npcl(F.HAPPY, "Yer welcome. Go take it to Horacio now, else he'll be gettin' worried.").also { stage = END_DIALOGUE }
        }
    }
}

/** Zavistic Rarve takes Clarence's hand. */
class ZavisticHandDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        when (stage) {
            0 -> npcl(F.HALF_WORRIED, "What are you doing... Oh... it's you... sorry... didn't realize... what can I do for you?").also { stage++ }
            1 -> playerl(F.NEUTRAL, "I have a rather sandy problem that I'd like to palm off on you.").also { stage++ }
            2 -> npcl(F.HAPPY, "Thank you so much for helping to bring Clarence home and lock up his murderer! I only wish we could find the rest of him to truly put him to rest.").also { stage++ }
            3 -> playerl(F.NEUTRAL, "I think... that I might have found something.").also { stage++ }
            4 -> npcl(F.ASKING, "Oh? What's that?").also { stage++ }
            5 -> playerl(F.NEUTRAL, "Another hand.").also { stage++ }
            6 -> npcl(F.ASKING, "In the sand?").also { stage++ }
            7 -> playerl(F.NEUTRAL, "No.").also { stage++ }
            8 -> npcl(F.ASKING, "On your arm?").also { stage++ }
            9 -> playerl(F.HALF_GUILTY, "Err, no. I mean, yes... but, no.").also { stage++ }
            10 -> npcl(F.WORRIED, "Oh my, it really does sound like you've lost your head and are a bit shaken up!").also { stage++ }
            11 -> playerl(F.ANNOYED, "Wouldn't you be? It was in a package in the RPDT in Ardougne. But I have it here with me.").also { stage++ }
            12 -> dialogue("You show the hand to Zavistic.").also { stage++ }
            13 -> npcl(F.SAD, "It's... it's Clarence. I shall keep it with the rest of him. If we can find enough, we can finally put him to rest.").also { stage++ }
            14 -> playerl(F.ASKING, "You mean, you didn't already bury him... or, at least, what you had of him?").also { stage++ }
            15 -> npcl(F.AMAZED, "Oh no, that would be terrible! We must find as much as we can before we bury him so that he can go whole to the Wizards' Great Hall.").also { stage++ }
            16 -> playerl(F.HALF_ROLLING_EYES, "Right. Are all wizards a little potty?").also { stage++ }
            17 -> dialogue("You hand over the hand and get a weird sense of deja vu.").also {
                if (removeItem(p, Q.HAND)) setAttribute(p, Q.ATTR_HAND_GIVEN, true)
                stage++
            }
            18 -> npcl(F.HAPPY, "Thank you for helping us, please see if you can find any more of him.").also { stage = END_DIALOGUE }
        }
    }
}
