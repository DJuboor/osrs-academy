package content.quest.catapultconstruction

import content.data.Quests
import content.quest.catapultconstruction.CatapultConstruction.Companion.ASKED_ENGINEER
import content.quest.catapultconstruction.CatapultConstruction.Companion.BUILDING
import content.quest.catapultconstruction.CatapultConstruction.Companion.BUILT
import content.quest.catapultconstruction.CatapultConstruction.Companion.COMPLETE
import content.quest.catapultconstruction.CatapultConstruction.Companion.DELIVERED
import content.quest.catapultconstruction.CatapultConstruction.Companion.LETTER
import content.quest.catapultconstruction.CatapultConstruction.Companion.METAL_PARTS
import content.quest.catapultconstruction.CatapultConstruction.Companion.READ_LETTER
import content.quest.catapultconstruction.CatapultConstruction.Companion.SCHEMATICS
import content.quest.catapultconstruction.CatapultConstruction.Companion.SEE_HINING
import content.quest.catapultconstruction.CatapultConstruction.Companion.SPOKEN_ROLAD
import content.quest.catapultconstruction.CatapultConstruction.Companion.SPOKEN_THAKI
import content.quest.catapultconstruction.CatapultConstruction.Companion.STARTED
import content.quest.catapultconstruction.CatapultConstruction.Companion.TESTED
import content.quest.catapultconstruction.CatapultConstruction.Companion.TESTING
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items

/**
 * Catapult Construction's people. Every line is the RuneScape wiki transcript's (archive/online/rs/transcripts-quests),
 * word for word, including its spellings. The 2012 "Quest Overview" accept screen the transcript shows is not 2009's:
 * the quest starts at that point of the guard's talk instead.
 */
object CatapultConstructionDialogues {
    /** General Hining (Regicide owns his talk-to): true when this quest had something to say. */
    fun answerHining(player: Player, npc: NPC): Boolean {
        val stage = CatapultConstruction.stage(player)
        if (stage < STARTED) return false
        if (stage == STARTED) {
            sendDialogue(player, "The General seems deep in thought, and doesn't respond to you.")
            return true
        }
        DialogueLabeller.open(player, HiningDialogue(), npc)
        return true
    }

    /** Rolad (Between a Rock owns his talk-to): true while the metal parts are being chased. */
    fun answerRolad(player: Player, npc: NPC): Boolean {
        val stage = CatapultConstruction.stage(player)
        if (stage < READ_LETTER || stage >= METAL_PARTS) return false
        DialogueLabeller.open(player, RoladDialogue(), npc)
        return true
    }
}

/** The catapult guard (7120) north of the camp. */
class CatapultGuardQuestDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = CatapultConstruction.stage(player)
            loadLabel(player, when {
                stage >= COMPLETE -> "post"
                stage == TESTED -> "reward"
                stage == TESTING -> "test-again"
                stage == BUILT -> "fixed"
                stage == BUILDING && CatapultConstruction.hasAllParts(player) -> "another-go"
                stage >= METAL_PARTS && CatapultConstruction.hasAllParts(player) -> "ready-items"
                stage >= SEE_HINING -> "hello-again"
                stage == STARTED -> "shame"
                CatapultConstruction.ready(player) -> "intro"
                else -> "unready"
            })
        }

        label("unready")
            player("Hello there.")
            npc("Oh, 'ello again. Thanks for that roast rabbit, filled me up a treat, that did.")
            exec { player, _ -> sendMessage(player, "You need to have completed Regicide, with level 42 Fletching and 44 Construction, to help the guard.") }

        label("intro")
            player("Hello there.")
            npc("Oh, 'ello again. Thanks for that roast rabbit, filled me up a treat, that did.")
            player("So, can you keep your mind on the job now?")
            npc("Well, that's just it, mate. I don't think I'll have a job for much longer if General Hining has his way.")
            player("The General wants to throw you out? Why?")
            npc(ChatAnim.SAD, "He asked me to treat the catapult wood. Stops it going rotten, see? Only trouble is, I forgot, and now the catapult frame is damp and rotted away. Yup, I'm in for it this time, the General's already cut me pay in half.")
            exec { player, _ -> startQuest(player, Quests.CATAPULT_CONSTRUCTION) }
            player("Isn't there some way to repair the catapult?")
            npc("I dunno, it looks a bit complicated to me. General Hining has had a catapult engineer sent to us, but, between you and me, it doesn't look like he knows what he's doing.")
            options(
                DialogueOption("fired", "I guess you're going to get fired, then."),
                DialogueOption("lose-job", "What will you do if you lose your job?"),
            )

        label("fired")
            npc("I reckon.")
            player("...")
            npc("...")
            goto("help-guard")

        label("lose-job")
            npc("I dunno, lassie, being a guard is all I know. I ain't got no trade, no home, no money. I can't make armour, or chop wood, or fish... Perhaps I can be a tin miner, I tried that once before. It's hard work, though, and the pay is lousy.")
            player("It can't be much worse than standing around out here all the time.")
            npc("I've gotten used to this way of life, see? Standing around doing nothing for hours just seems to suit me.")
            options(
                DialogueOption("fired", "I guess you're going to get fired, then."),
                DialogueOption("good-luck", "Well, good luck in your future career."),
            )

        label("good-luck")
            npc("...")
            player("...")
            goto("help-guard")

        label("shame")
            player("It's a shame about the broken catapult, and you losing your job and all.")
            goto("help-guard")

        label("help-guard")
            npc("Look, are ya sure there's nothing ya can do to help?")
            options(
                DialogueOption("suggest", "What do you suggest?"),
                DialogueOption("no-time", "Sorry, I really don't have time for this.", "Sorry, I don't really have time for this."),
            )

        label("suggest")
            npc("If ya can repair the catapult, that'd get the General off my back. The way I figure it, I can't fix the catapult, I ain't got the skills. The engineer can't fix it, he ain't got the brains. So that only leaves you. If ya speak to General Hining, I'm sure he'd let ya work on the catapult.")
            options(
                DialogueOption("agree", "Alright, I'll go and speak to General Hining."),
                DialogueOption("no-time", "Sorry, I really don't have time for this.", "Sorry, I don't really have time for this."),
            )

        label("agree")
            exec { player, _ -> CatapultConstruction.setStage(player, SEE_HINING) }
            npc(ChatAnim.HAPPY, "Cheers, mate! He's inside the camp, towards the back.")

        label("no-time")
            npc(ChatAnim.SAD, "Oh. Well, it was nice knowing you, mate. Come back if ya have a change of heart.")

        label("hello-again")
            player("Hello again.")
            npc("Are ya ready to fix the catapult yet?")
            player("Not yet, no.")
            npc("General Hining should have a plan to fix it. Please hurry, I feel a bit silly guarding a load of rotten wood.")
            options(
                DialogueOption("lose-job-2", "What will you do if you lose your job?"),
                DialogueOption("later", "See you later."),
            )

        label("lose-job-2")
            npc("I dunno, mate, being a guard is all I know. I ain't got no trade, no home, no money. I can't make armour, or chop wood, or fish... Perhaps I can be a tin miner, I tried that once before. It's hard work, though, and the pay is lousy.")
            player("It can't be much worse than standing around out here all the time.")
            npc("I've gotten used to this way of life, see? Standing around doing nothing for hours just seems to suit me.")
            player("I'll do what I can to help.")
            npc(ChatAnim.HAPPY, "Thanks, mate, yer a star, that's for sure!")

        label("later")

        label("ready-items")
            player("Hello again.")
            npc("Are ya ready to fix the catapult yet?")
            player("Yes, I've collected everything I need to repair it.")
            goto("great")

        label("another-go")
            npc("You ready to have another go at fixing the catapult, mate?")
            options(
                DialogueOption("great", "Yes, I'll have another go."),
                DialogueOption("busy-fix", "Not right now, I'm a bit busy."),
            )

        label("busy-fix")
            npc("Please hurry, I feel a bit silly guarding a load of rotten wood.")

        label("great")
            npc("Great! Now, there's two sides for ya to repair, remember that, so yer gonna need to use all of the parts ya have. Well, go ahead...")
            exec { player, _ -> CatapultBuilder.open(player) }

        label("fixed")
            npc(ChatAnim.HAPPY, "Wow, you've made a good job of the catapult. It looks good as new! Better than new, actually. It's pretty useless, of course, but it looks nice.")
            player(ChatAnim.ANGRY, "Useless? Give me a break, I just fixed it!")
            npc("Take it easy, mate! I mean, we need to check the aim is on target. When yer launching boulders through the air, ya want to be sure where they're gonna land.")
            player("Shouldn't the catapult engineer be doing that?")
            npc("That'd be difficult, General Hining sent him away. The General says there's enough idiots out in the forest without one more wandering round. I'm not sure what he meant by that, though.")
            player("Okay, so, if we test the catapult the General will be happy again?")
            npc("Yeah, you aim the catapult and fire it, and I'll load and wind it. Are ya ready to test the catapult?")
            goto("ready-test")

        label("test-again")
            npc("Are ya ready to test the catapult yet?")
            goto("ready-test")

        label("ready-test")
            options(
                DialogueOption("test", "Yes, I'll have a go."),
                DialogueOption("busy-test", "Not right now, I'm a bit busy."),
            )

        label("test")
            exec { player, _ -> CatapultConstruction.setStage(player, TESTING) }
            npc("Cheers, this will stop the General complaining. Okay, yer aiming for the three boulders, the ones with a large red cross on. Ya can aim the catapult left and right, and use the counterweight to change how far the shot goes. Remember, yer trying to destroy the three boulders.")
            exec { player, _ -> CatapultTesting.start(player) }

        label("busy-test")
            npc("Let me know as soon as yer ready, then I can get the General off my back.")

        label("reward")
            npc(ChatAnim.HAPPY, "Wow, ya done a splendid job, there. The General will be happy when he hears the catapult is working again. Ya done me a real favour.")
            npc("I don't have much to give as a reward, but here's some stuff I found around the camp.")
            exec { player, _ -> if (freeSlots(player) < 2) loadLabel(player, "no-space") else finishQuest(player, Quests.CATAPULT_CONSTRUCTION) }

        label("no-space")
            npc("Oh, ya don't have enough space in your inventory. Come and see me when ya have 2 more free spaces.")

        label("post")
            npc("Thanks for yer help with the catapult. Ya got me out of some hot water there, I can tell you!")
            player("No problem.")
    }
}

/** General Hining once the guard has sent you. */
class HiningDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = CatapultConstruction.stage(player)
            loadLabel(player, when {
                stage >= COMPLETE -> "post"
                stage == SEE_HINING -> "first"
                else -> "after"
            })
        }

        label("first")
            player("Hello, General.")
            npc("I'm too busy to talk now. Vile forces are afoot and I have many problems to resolve before the coming darkness.")
            player("Is one of your problems catapult-shaped?")
            npc(ChatAnim.ANGRY, "That blabbermouth guard! Even left outside the camp he causes botheration.")
            options(
                DialogueOption("broken", "So, the Tyras Camp catapult is broken?"),
                DialogueOption("fire", "Are you going to fire the Catapult Guard?", "Are you going to fire the catapult guard?"),
            )

        label("broken")
            npc("It is, but I don't see how that is any concern of yours.")
            player("I'm just wondering how I can help, there's no need to get annoyed.")
            npc("My apologies...that catapult is an essential part of our defences. Our future was uncertain even when it was working, but now, without the catapult, we are certainly doomed.")
            options(
                DialogueOption("repair", "Perhaps I can help to repair it?"),
                DialogueOption("fire", "Are you going to fire the catapult guard?"),
            )

        label("repair")
            npc("I doubt it: catapults can only be worked on by an experienced carpenter. You would need good Construction and Fletching skills to make the repair parts, as they must be strong as well as accurate. I've drafted in a catapult engineer to come and take a look, but he seems rather lacking in the brains department.")
            options(
                DialogueOption("brains", "What makes you say that?"),
                DialogueOption("service", "General, I believe I can be of service to you."),
            )

        label("brains")
            npc("He arrived without tools or materials. Even now, he's fumbling his way around the forest looking for suitable timber. I doubt he'll find any wood strong enough in this region, though.")
            options(
                DialogueOption("luck", "Well, good luck fixing the catapult."),
                DialogueOption("service", "General, I believe I can be of service to you."),
            )

        label("luck")
            npc("It will take much more than luck to fend off the depraved foes that are to come.")
            player("Sure. Well, good luck with that.")

        label("service")
            npc("Well, if you think you are up to the task, you may assist in repairing the Tyras Camp catapult.")
            player("I can handle it. What should I do first?")
            npc("Start by finding that idiotic catapult engineer. He'll have the schematics and information needed to make repair parts for the catapult.")
            player("Okay, I'll go and find him.")
            npc("Not so fast! A letter has arrived for the engineer. My guess is it's from his commanding officer, I can only assume it's a dressing-down. A good tongue-lashing will hopefully have some impact on that scatterbrain.")
            exec { player, _ ->
                if (freeSlots(player) < 1) loadLabel(player, "no-room")
                else { addItem(player, Items.ENGINEERS_LETTER_12594); CatapultConstruction.setStage(player, LETTER) }
            }
            player("Alright, I'll take him the letter.")
            npc("And be sure to move with urgency, our ballistic weapon is essential to our line of defence.")

        label("no-room")
            npc("You don't have room for the letter now, come and get it from me again when you're ready.")

        label("fire")
            npc("We have few enough resources as it is, I won't waste my rations on men who cannot be relied upon. One more mistake and that guard is out on his ear.")
            options(
                DialogueOption("broken", "So, the Tyras Camp catapult is broken?"),
                DialogueOption("fair", "I guess that's fair."),
            )

        label("fair")
            npc("Fair has nothing to do with it! We're talking about survival. The battlefield is no place for sympathy. As seasoned soldiers say, 'Do or die'.")
            options(
                DialogueOption("broken", "So, the Tyras Camp catapult is broken?"),
                DialogueOption("bye", "Goodbye."),
            )

        label("bye")

        label("after")
            player("Hello, I'm meant to take a letter to the catapult engineer, aren't I?")
            npc("Yes, you'll find him somewhere in the forest.")
            exec { player, _ ->
                val owed = CatapultConstruction.stage(player) < DELIVERED && !inInventory(player, Items.ENGINEERS_LETTER_12594)
                if (owed && freeSlots(player) > 0) loadLabel(player, "letter-again")
                else loadLabel(player, "after-options")
            }

        label("letter-again")
            exec { player, _ -> addItem(player, Items.ENGINEERS_LETTER_12594) }
            npc("Here's the letter you need to deliver.")
            goto("after-options")

        label("after-options")
            options(
                DialogueOption("outside", "Why did you send the catapult guard outside the camp?"),
                DialogueOption("problem", "What exactly is the problem with the catapult engineer?"),
                DialogueOption("carry-on", "I'd better carry on trying to fix the catapult."),
            )

        label("outside")
            npc(ChatAnim.ANGRY, "Catapult guard? Pah! He's not fit to guard a dog's dinner. Such a clumsy, lazy man!")
            player("He isn't the sharpest scimitar in the smithy, is he?")
            npc("He's downright dangerous to the other men. I sent him out to guard the catapult just to keep him out of trouble. I should just have sent him on his way.")
            goto("after-options")

        label("problem")
            npc("The man is well-meaning, but incompetent. I'm sure he passed his engineer's training with flying colours but there are some things you can only learn by being out in the field.")
            player("Surely, catapults are the same wherever you build them?")
            npc("Yes, but the resources available are different everywhere you go. Our young engineer hasn't grasped that. No doubt that's why he arrived so ill-equipped.")
            goto("after-options")

        label("carry-on")

        label("post")
            player("Hello.")
            npc("Ah, adventurer, good job repairing the catapult.  You've done the Tyras Camp a great service. You'll probably find you're more skilled at using them as a result, eh? However... This is not a good place to be, go and prepare for the coming darkness.")
            player("What do you mean?")
            npc(ChatAnim.SAD, "There is no great hero left to fight back the forces that face us now... Go, leave, prepare for the darkness. While you still have time!")
    }
}

/** The catapult engineer in his clearing north of the catapult (7119, showing 7118 at stages 10 to 25). */
class EngineerDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = CatapultConstruction.stage(player)
            loadLabel(player, when {
                stage == LETTER && inInventory(player, Items.ENGINEERS_LETTER_12594) -> "deliver"
                stage == LETTER -> "no-letter"
                stage == DELIVERED -> "read"
                stage == ASKED_ENGINEER -> "complicated"
                !inInventory(player, Items.CATAPULT_SCHEMATICS_12593) -> "copy"
                else -> "with-schematics"
            })
        }

        label("no-letter")
            player("Hello, are you the catapult engineer?")
            npc("Oh, yes, I am.")

        label("deliver")
            player("Hello, are you the catapult engineer?")
            npc("Oh, yes, I am.")
            player("I've brought you a letter which was delivered to the Tyras Camp.")
            exec { player, _ -> if (removeItem(player, Items.ENGINEERS_LETTER_12594)) CatapultConstruction.setStage(player, DELIVERED) }
            npc("Thank you, it's probably from the chief catapult engineer. Hopefully it contains my replacement orders. I'll read it in a moment.")
            goto("first-options")

        label("first-options")
            options(
                DialogueOption("out-here", "What are you doing out here?"),
                DialogueOption("orders", "Why do you need replacement orders?"),
                DialogueOption("asked", "General Hining asked me to find you."),
            )

        label("out-here")
            npc("I need to find good, strong timber to repair the Tyras Camp catapult. It's proving difficult, though - this forest doesn't have a very good selection of wood. It's really most inconvenient.")
            options(
                DialogueOption("orders", "Why do you need replacement orders?"),
                DialogueOption("asked", "General Hining asked me to find you."),
                DialogueOption("bye", "See you later."),
                title = "Choose an option:",
            )

        label("orders")
            npc("Oh...well...it's a little embarrassing... I left the orders in my pocket...")
            player("...and?")
            npc("I forgot they were there and washed my clothes. I wrote to the chief engineer to ask for another set of orders.")
            options(
                DialogueOption("out-here", "What are you doing out here?"),
                DialogueOption("asked", "General Hining asked me to find you."),
                DialogueOption("bye", "See you later."),
                title = "Choose an option:",
            )

        label("bye")
            npc("Bye, mate.")

        label("asked")
            npc(ChatAnim.SAD, "Oh dear, I imagine the General isn't very happy with me.")
            player("I think he just wants a working catapult.")
            npc("It all looked so straight-forward during training, but this job is harder than it seems. I've had some rotten luck, too. I managed to leave my toolbox on the ship that brought me to the Tyras Camp.")
            exec { player, _ -> CatapultConstruction.setStage(player, ASKED_ENGINEER) }
            goto("complicated")

        label("complicated")
            player("I've heard that catapults are complicated. That's why General Hining asked me to help you out.")
            npc("Oh dear, I don't think that would work. It takes lots of training before you are skilled enough to work on a catapult.")
            goto("help-options")

        label("help-options")
            options(
                DialogueOption("toolbox", "How can you work without a toolbox?"),
                DialogueOption("carpenter", "I'm quite an experienced carpenter."),
                DialogueOption("never-mind", "Never mind, it sounds too difficult."),
            )

        label("toolbox")
            npc("I'm not sure. The tools are basic, and usually easy to get hold of: a saw, a hammer and a knife. But, out here, I'm not sure where I can get replacements. I went back to the ship to get my tools, but it had already set sail.")
            goto("help-options")

        label("carpenter")
            npc("I don't know...I should really be able to repair it on my own.")
            player("Still, you've had some bad luck, it would be a shame if you were judged on that.")
            npc("I suppose it would. And two heads are better than one. Alright, you've convinced me.")
            player("Great! Thank you.")
            npc("Oh...and...you won't tell the chief engineer, will you? I'll be in deep trouble if he finds out I had help.")
            player("Don't worry, he won't hear about this from me.")
            exec { player, _ -> addItemOrDrop(player, Items.CATAPULT_SCHEMATICS_12593); CatapultConstruction.setStage(player, SCHEMATICS) }
            item(Item(Items.CATAPULT_SCHEMATICS_12593), "The engineer hands you the catapult schematics.")
            npc("Here's a copy of the catapult schematics. I hope you have better luck than me.")

        label("never-mind")

        label("read")
            npc("I read the letter you delivered: it's a telling-off from the chief engineer.")
            options(
                DialogueOption("secret", "Can I read the letter?"),
                DialogueOption("out-here", "What are you doing out here?"),
                DialogueOption("toolbox-early", "How can you work without a toolbox?"),
                DialogueOption("asked", "General Hining asked me to find you."),
                title = "Choose an option:",
            )

        label("secret")
            npc("Sorry, no. Some of the information enclosed is secret: only catapult engineers are allowed to know.")
            goto("read")

        label("toolbox-early")
            npc("I'm not sure. The tools are basic, and usually easy to get hold of: a saw, a hammer and a knife. But, out here, I'm not sure where I can get replacements. I went back to the ship to get my tools, but it had already set sail.")
            goto("read")

        label("copy")
            exec { player, _ -> addItemOrDrop(player, Items.CATAPULT_SCHEMATICS_12593) }
            npc("You need another copy of the schematics, yes? Here's a copy of the catapult schematics. I hope you have better luck than me.")
            goto("with-schematics")

        label("with-schematics")
            npc("I read the letter you delivered: it's a telling-off from the chief engineer.")
            options(
                DialogueOption("letter", "Can I read the letter?"),
                DialogueOption("rolad", "Where can I find Rolad the dwarf?", optionIf = { p, _ -> CatapultConstruction.stage(p) >= READ_LETTER }),
                DialogueOption("out-here-2", "What are you doing out here?"),
                DialogueOption("toolbox-2", "How can you work without a toolbox?"),
                title = "Choose an option:",
            )

        label("letter")
            npc("It isn't very flattering about me, but you can read it if you think it will help.")
            exec { player, _ ->
                CatapultConstruction.setStage(player, READ_LETTER)
                CatapultConstructionListeners.readLetter(player)
            }

        label("rolad")
            npc("If I remember my training correctly, Rolad's workshop is on Ice Mountain.")
            player("That's quite some distance to travel.")
            npc("Yes, but well worth it. The dwarves make the finest metal parts, you know.")
            player("I see.")

        label("out-here-2")
            npc("I need to find good, strong timber to repair the Tyras Camp catapult. It's proving difficult, though - this forest doesn't have a very good selection of wood. It's really most inconvenient.")
            goto("with-schematics")

        label("toolbox-2")
            npc("I'm not sure. The tools are basic, and usually easy to get hold of: a saw, a hammer and a knife. But, out here, I'm not sure where I can get replacements. I went back to the ship to get my tools, but it had already set sail.")
            goto("with-schematics")
    }
}

/** Rolad at the Dwarven Mine camp under Ice Mountain, while the metal parts are being chased. */
class RoladDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (CatapultConstruction.stage(player) >= SPOKEN_ROLAD) "again" else "first") }

        label("first")
            npc("Oh, hello...can I help you?")
            player("I'm looking for some metal catapult parts that were meant to be sent to the Tyras Camp.")
            npc("Ah, yes, I remember that order; oversaw the production myself.")
            options(
                DialogueOption("engineer", "I see. So, are you an engineer?"),
                DialogueOption("get-parts", "Can I have the metal parts for the Tyras Camp catapult please?", "Can I have the metal parts for the Tyras Camp catapult, please?"),
            )

        label("engineer")
            npc("Why, no, I'm a scholar. catapults are quite advanced devices, so I often get orders for siege weapons. stronger parts because I dedicate time to researching new designs.")
            player("Catapults do seem pretty complicated.")
            npc("I imagine they do, but compared to, say, a cannon, catapults are quite simple, really.")
            player("Can I have the metal parts for the Tyras Camp catapult, please?")
            goto("get-parts")

        label("get-parts")
            npc("They've already been dispatched I'm afraid. a delivery dwarf, down to Port Sarim with them to put them on a ship heading to the Tyras dock.")
            player("But the pieces haven't arrived.")
            npc("Thaki hasn't returned yet, perhaps something is holding him up.")
            player("In that case, I'll go and have a look for him at Port Sarim.")
            exec { player, _ -> CatapultConstruction.setStage(player, SPOKEN_ROLAD) }

        label("again")
            npc("Oh, hello... did you find Thaki the delivery dwarf?")
            player("Where did you say he would be?")
            npc("He was sent to Port Sarim to put the metal catapult parts on a ship.")
            player("In that case, I'll go and have a look for him.")
    }
}

/** Thaki the delivery dwarf in the Rusty Anchor, Port Sarim. */
class ThakiDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (inEquipment(player, Items.SAILORS_HAT_12595)) "hat" else "no-hat") }

        label("no-hat")
            player("Hi there, are you a delivery dwarf?")
            npc("Wassat? Yer, that's me alright, Thaki the delivery dwarf. What yer want?")
            player("I'm looking for some metal parts to be delivered to the Tyras Camp.")
            npc("Ah, yer, the special delivery, I gots to keep it safe, Rolad said. Make sure yer puts it on a ship, he said.")
            player("That's wonderful. Can I have the parts, please?")
            npc(ChatAnim.ANGRY, "You ain't no sailor! Comin' in here trying to trick me!")
            exec { player, _ -> CatapultConstruction.setStage(player, SPOKEN_THAKI) }
            options(
                DialogueOption("honest", "I am a sailor, honest."),
                DialogueOption("not-sailor", "You're right, I'm not a sailor."),
            )

        label("honest")
            npc(ChatAnim.LAUGH, "Tha's a laugh, you ain't even got the right hat on!")
            player("I don't think I'm getting through to this guy.")

        label("not-sailor")
            npc("'S what I thought, yer can't fool me!")
            player("I don't think I'm getting through to this guy.")

        label("hat")
            player("Hi there, are you a delivery dwarf?")
            npc("Wassat? Yer, that's me alright, Thaki the delivery dwarf. What yer want?")
            player("I'm looking for some metal parts to be delivered to the Tyras Camp.")
            npc("Ah, yer, the special delivery, I gots to keep it safe, Rolad said. Make sure yer puts it on a ship, he said.")
            exec { player, _ -> loadLabel(player, "yarr") }

        label("yarr")
            manual { player, _ ->
                player.dialogueInterpreter.sendDialogues(player, core.game.dialogue.FacialExpression.NEUTRAL,
                    "(I'd better convince the dwarf that I'm a sailor if I want to get those catapult parts...) Yarr! I be seaman ${player.username}, an' I come for the special delivery.")
            }
            npc("Took yer time, didn't yer?")
            player("Uh... yes, sorry about that, it took a while to find you.")
            npc("Eh...? That don't sound like sailor talk to me.")
            player("Oh...I mean, Yarr! I hads to weigh anchor...And splice the mainbrace... and...uh...shiver the timbers?")
            npc("Well, yer has a sailor hat, and that's good enough for me.")
            player(ChatAnim.HAPPY, "Great! I mean, Yarr!")
            exec { player, _ ->
                if (freeSlots(player) < 1) loadLabel(player, "no-space")
                else { addItem(player, Items.METAL_CATAPULT_PARTS_12596); CatapultConstruction.setStage(player, METAL_PARTS) }
            }
            npc("Here's the special delivery, take good care of it, Rolad says.")
            player("Don't worry, I'll have these catapult parts delivered in no time at all.")

        label("no-space")
            npc(ChatAnim.LAUGH, "Ha ha! You haven't even got any space to carry the parts, come back when you have a free inventory slot.")
            player("Oh, yes, silly me. I'll come back later.")
    }
}
