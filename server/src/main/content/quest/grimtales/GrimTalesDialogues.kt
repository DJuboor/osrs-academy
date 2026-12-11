package content.quest.grimtales

import content.quest.grimtales.GrimTales.Companion.ATTR_BEANS_TALK
import content.quest.grimtales.GrimTales.Companion.ATTR_MIAZ_MID
import content.quest.grimtales.GrimTales.Companion.ATTR_RUPERT_TOLD
import content.quest.grimtales.GrimTales.Companion.set
import content.quest.grimtales.GrimTales.Companion.stage
import content.quest.grimtales.GrimTales.Companion.vb
import content.data.Quests
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items

/*
 * Grim Tales' talk. Every line is the OSRS transcript's (archive/online/osrs/transcripts-quests/Transcript_Grim
 * Tales.wikitext; Sylas's, Rupert's and Winkin's own pages for the talk after the quest, saved under
 * archive/online/osrs/misc), with its options and branches.
 */

private fun DialogueLabeller.nm() = player?.username ?: "adventurer"

/** Grimgnash lashes out: the griffin's warning attack, a heavy hit and the transcript's message. */
fun grimgnashLashes(player: Player, npc: NPC?) {
    npc?.let { animate(it, Animation(6508)); face(it, player) } // GRIM_GRIMNASH_WARNING_ATTACK
    impact(player, RandomFunction.random(5, 16))
    sendMessage(player, "Grimgnash lashes out at you and you recoil backwards in pain. You must be more careful what you say. Grimgnash could eat you at any moment!")
}

class SylasDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val st = stage(player)
            loadLabel(player, when {
                st == 0 -> if (GrimTales.meetsRequirements(player)) "intro" else "cannot"
                st == GrimTales.STARTED -> when {
                    vb(player, GrimTales.VB_GIVEN_FEATHER) == 0 && inInventory(player, Items.GRIFFIN_FEATHER_11196) -> "feather"
                    vb(player, GrimTales.VB_GIVEN_FEATHER) == 1 && inInventory(player, Items.RUPERTS_HELMET_11199) -> "helmet"
                    else -> "again"
                }
                st < GrimTales.HAS_BEANS -> "beans"
                st == GrimTales.HAS_BEANS -> "recap"
                st == GrimTales.STALK_GROWN -> if (inInventory(player, Items.GOLDEN_GOBLIN_11210)) "goblin" else "grown"
                st == GrimTales.GAVE_GOBLIN -> "remind"
                st < GrimTales.COMPLETE -> if (freeSlots(player) > 0) "finish" else "nospace"
                else -> "after"
            })
        }
        label("cannot")
            player("Hello there. My name's ${nm()}.")
            npc("Ahhh, good day young adventurer. I can't stop to talk right now I'm afraid.")
            line("You do not meet all of the requirements to start the Grim Tales quest.")
        label("intro")
            player("Hello there. My name's ${nm()}.")
            npc(ChatAnim.HAPPY, "Ahhh, good day young adventurer. A good day indeed! Sylas is the name. It is lucky for you that you met me.")
            player(ChatAnim.ASKING, "Why, what do you mean?")
            npc(ChatAnim.HAPPY, "Well it just so happens, ${nm()}, that I have something you simply must have!")
            player(ChatAnim.ASKING, "Really? What is it?")
            npc(ChatAnim.JOLLY, "Beans, my friend! Beans!")
            player(ChatAnim.HALF_THINKING, "Why would I want beans exactly? I mean, beans are good, of course, but I'm pretty sure I can get them anywhere.")
            npc("Ahhh, but not beans like this, young ${nm()}. No, not at all! These are 'magic' beans.")
            player("Ok then. So what do they do exactly?")
            npc(ChatAnim.JOLLY, "An excellent question! Excellent indeed! What do they do? What do they do? Yes, yes! A most excellent question!")
            player(ChatAnim.HALF_ROLLING_EYES, "O...kay. So, are you going to tell me what they do?")
            npc("You must plant them in the ground. Water them well. Then the magic will work, it's...er...magic...yes! Plant them, ${nm()}.")
            player(ChatAnim.ASKING, "So, can I have the beans then?")
            npc("All in good time, my excitable young friend. All in good time.")
            npc("Few things in this world are free, you know, and beans - magical or otherwise - are no exception!")
            player("So, how much gold do you want for the beans, if I decide to buy them?")
            npc("Ah, well you see now I am a collector of rare and unusual trinkets and objects. Not much in value, but very important to me.")
            player("Oh, I see. Ok then.")
            npc("Right, well I think that for magic beans, I will need something magical back and I know of just the right items that would help my collection.")
            player("Ok, so if I get these items, you will trade them for the beans. Is that right?")
            npc(ChatAnim.JOLLY, "Yes! Excellent! You do catch on quick! I can see that we will become great business partners indeed. Oh, yes. Yes indeed! Hmm-ha! Yes.")
            player("What items do you need me to find then - assuming I still want those beans of course. Not that I do, but I might.")
            npc("Well, there are two. The first item should be nice and simple for you to get for me. I want a griffin feather. Now, this is not just any feather, this one is special.")
            player(ChatAnim.ASKING, "What's so special about it?")
            npc("There is a griffin named Grimgnash who lives in a nest on one of the peaks of White Wolf Mountain. It is one of his feathers that I want.")
            npc(ChatAnim.WORRIED, "But although this task should be easy, you must be careful ${nm()}. Grimgnash has a very bad temper and even sharper claws!")
            player("Ok, thanks for the advice.")
            exec { player, _ -> if (stage(player) == 0) startQuest(player, Quests.GRIM_TALES) }
            goto("menu")
        label("again")
            player("I have a question or two I would like to ask you.")
            npc("Of course. Go ahead.")
            goto("menu")
        label("menu")
            options(
                DialogueOption("q-feather", "What do you need the feather for?") { p, _ -> vb(p, GrimTales.VB_GIVEN_FEATHER) == 0 },
                DialogueOption("q-find", "How do I find Grimgnash again?") { p, _ -> vb(p, GrimTales.VB_GIVEN_FEATHER) == 0 },
                DialogueOption("q-other", "What's the other item I need to find?"),
                DialogueOption("q-weird", "Do you have any weird items in your collection?"),
                DialogueOption("q-off", "I should be off, I think.")
            )
        label("q-feather")
            npc("I told you, ${nm()}. It is for my collection of magical items and trinkets, weird and wonderful thereof.")
            player(ChatAnim.ASKING, "Thereof?")
            npc(ChatAnim.HAPPY, "Yes, I was quite happy with that word. I think it went rather well in that last sentence, don't you?")
            player("I guess. If you say so.")
            npc("Yes. Excellent! Yes. Now...er...was there anything else?")
            goto("menu")
        label("q-find")
            npc("When he's not chewing on some poor soul's bones or raining terror on an unsuspecting village, he can be found in his nest, atop White Wolf Mountain.")
            player(ChatAnim.EXTREMELY_SHOCKED, "Excuse me...say what now? He chews people's bones? I thought you said this was an easy task?")
            npc("Oh, I daresay he has to eat sometimes. But I don't think he'd take too much fancy for you. Not much meat on you at all. Oh dear me, no!")
            player(ChatAnim.HALF_THINKING, "You know, I'm not sure that was even a compliment.")
            npc(ChatAnim.HAPPY, "I'm sure it was meant to be! Don't worry, ${nm()}, you'll be fine. Now was there anything else?")
            goto("menu")
        label("q-other")
            npc("Right, well, the second item is this. I know of a dwarf named Rupert the Beard who has a very fine dwarven helmet. I'd like you to see if you can obtain it for me.")
            player("Ok. Where can I find him?")
            npc("Travel north-east from here and between the Goblin Village and Ice Mountain you will find Rupert in a tower there.")
            player("Ok, that seems simple enough. I'll get the helmet for you as well.")
            npc("Excellent! Yes, yes. Now was there anything else?")
            goto("menu")
        label("q-weird")
            npc(ChatAnim.LAUGH, "Haha! Weird items? Oh yes. Yes indeed! Yes. Many items. Many items. Yes.")
            player("Umm...I see. Well, can you tell me about any of them?")
            npc("Hmm. Well let's see now. I have the second eye of a mutant two-eyed cyclops. That was a rare find indeed! And at a tidy price too!")
            player(ChatAnim.HALF_THINKING, "A two-eyed cyclops? Uh...wouldn't that be a normal giant perhaps?")
            npc("Whatever do you mean? How many mutant two-eyed cyclops do you think there are out there? Not many, I'd wager!")
            player("Umm...no, I guess not. Well, what else do you have?")
            npc(ChatAnim.HAPPY, "Ah, well I'm glad you asked. My most prized possession to date: Through my connections, I managed to acquire a horn-less Unicorn!")
            player(ChatAnim.AMAZED, "Really? That's amazing! A unicorn without a horn?")
            npc(ChatAnim.JOLLY, "Yes. Yes indeed! Indeed yes! And I'm very proud of it, too! It was an exceptionally lucky find, I must say!")
            player("I expect so. Well, on to other things for now then, I guess.")
            npc("Of course. Was there anything else you wanted?")
            goto("menu")
        label("q-off")
            npc(ChatAnim.HAPPY, "Excellent, excellent! Best of luck then, my friend. I'll be right here waiting for you to return.")
        label("feather")
            player("Hi, Sylas. I have Grimgnash's feather for you.")
            exec { player, _ ->
                if (removeItem(player, Items.GRIFFIN_FEATHER_11196)) set(player, GrimTales.VB_GIVEN_FEATHER, 1)
                else loadLabel(player, "again")
            }
            npc(ChatAnim.HAPPY, "Ah! Good work. Let me take that from you then.")
            npc("I still need you to find Rupert the Beard's Helmet for me.")
            player("Ok, I'll get that next.")
            goto("again")
        label("helmet")
            player("I managed to get Rupert's helmet for you.")
            exec { player, _ ->
                if (removeItem(player, Items.RUPERTS_HELMET_11199)) {
                    set(player, GrimTales.VB_GIVEN_HELMET, 1)
                    GrimTales.setStage(player, GrimTales.GAVE_ITEMS)
                } else loadLabel(player, "again")
            }
            npc(ChatAnim.HAPPY, "Excellent, ${nm()}! I'll take that as well. I hope all this work wasn't too difficult.")
            player(ChatAnim.ANGRY, "Difficult? You have no idea! There were huge creatures trying to eat me, other creatures trying to tear me apart, witches, gnomes in distress, princesses, and I had to deal with them all!")
            npc(ChatAnim.HALF_GUILTY, "Goodness me! I'm glad I sent you instead of going myself.")
            player(ChatAnim.ANGRY, "What?")
            exec { player, _ -> setAttribute(player, ATTR_BEANS_TALK, true) }
            goto("beans-core")
        label("beans")
            // walked away while Sylas was explaining: he picks up where the beans come in
            player("I have a question or two I would like to ask you.")
            goto("beans-core")
        label("beans-core")
            npc(ChatAnim.HALF_GUILTY, "Er...I mean...I knew sending you was the right thing to do. I was sure you could handle anything that came up. Now then, the beans...")
            player("Yes, that's what all this was about wasn't it? Some beans! They must be worth a lot for this much trouble!")
            npc("Actually, the beans are almost worthless.")
            player(ChatAnim.ANGRY, "Worthless? So why did I go to all of this trouble for you? I'm not particularly happy about that.")
            npc("Calm down, my young, hot-headed friend. There was a good reason for getting these beans.")
            npc("Now that you have proven yourself worthy of being a competent and trustworthy treasure collector, I can tell the real use for the beans.")
            npc("As I said before, these beans are magical. There is a specially prepared mound of earth to the south-east of Taverley.")
            npc("Plant the beans there and then be sure to water them well. You will need to have some knowledge of farming for this.")
            player("Ok, so then what do I do?")
            npc("When the beans are planted and watered, they will grow into an enormous plant of some sort. I'm not sure what exactly. At the top of this plant is our prize.")
            player(ChatAnim.ASKING, "Our prize? What exactly is this prize?")
            npc("The ultimate collectible item, my dear friend. It is rumoured that in a land of clouds where none dare to tread lest they plummet to the earth, lies a goblin made of gold...")
            player(ChatAnim.AMAZED, "A golden goblin?")
            npc("Yes. Yes, indeed! A golden goblin. Legend tells of a time when goblins discovered gold in an abandoned dwarf mine and began to mine and smelt it. What for, nobody knows. Something evil, I'd wager.")
            npc("The goblins produced great smelting works, overseen by a particularly smart goblin with a head for business. Gubblebak was his name. He was shrewd, cunning and he loved gold...")
            npc("He worked his fellow goblins day and night to produce more and more gold, until finally they could stand his hard labour no more and they mutinied.")
            player(ChatAnim.ASKING, "They mutinied?")
            npc("That's right. They turned on him. No-one is sure about the exact events, but somehow Gubblebak fell into one of the smelting pots of liquid gold.")
            player(ChatAnim.WORRIED, "That's horrible! Was he killed?")
            npc("Well now, goblins are tough little creatures and he managed to somehow crawl out of the pot covered in hot, molten gold.")
            npc("He was smart indeed, but even smart people do foolish things. He threw himself into a nearby water trough.")
            player(ChatAnim.ASKING, "But surely that's what anyone would have done? Why is that a bad thing?")
            npc("Ahh, well you see...when you take hot liquid metal and cool it instantly, it becomes rock hard straight away. That's how blacksmiths make their weapons and armour.")
            player("Oh, I see. So Gubblebak became hard as a rock?")
            npc("That's right. And that's the way he stayed ever afterwards. So the legend says, at least. And the cloud area will be waiting for you when you have planted the beans to find this golden goblin.")
            player(ChatAnim.HALF_THINKING, "So let me see if I have this straight.")
            player("I need to plant the beans in an earth mound south-east of here, water them, let them grow into some big plant and then climb the plant to get to a cloudy area, find a golden goblin and bring it back to you?")
            npc(ChatAnim.HAPPY, "Exactly right! You've got it. Now did I mention about the giant?")
            player(ChatAnim.WORRIED, "The...giant?")
            npc("Yes, that's right. The giant.")
            player(ChatAnim.ANGRY, "No, I'm pretty sure you didn't mention any giants! What giant? Now would be a good time to mention it if you were going to!")
            npc(ChatAnim.HALF_GUILTY, "Oh right, sorry. Must have slipped my mind. There's a bit of a large-ish giant up there. Uh...shouldn't be anything to worry about. But...uh...I think he might have the goblin, you see.")
            player(ChatAnim.ASKING, "So how exactly do I get the goblin then?")
            npc(ChatAnim.HALF_GUILTY, "Well, you're probably going to have to kill him for it. But...but a big strong adventurer like yourself shouldn't have any trouble whatsoever with that, I'm sure!")
            npc("Here are the beans as promised.")
            exec { player, _ ->
                if (!inInventory(player, Items.MAGIC_BEANS_11211)) addItemOrDrop(player, Items.MAGIC_BEANS_11211)
                removeAttribute(player, ATTR_BEANS_TALK)
                GrimTales.setStage(player, GrimTales.HAS_BEANS)
            }
            player("Ok then, to recap. I need to plant the beans over there, water them, let them grow into some big plant, climb the plant to get to a cloudy area, kill a giant, find a golden goblin and bring it back to you?")
            npc(ChatAnim.HAPPY, "Oh, well done! You do pay attention! Good luck!")
            player(ChatAnim.WORRIED, "Thanks...I think I'm going to need it.")
        label("recap")
            exec { player, _ ->
                // the beans are given back if they were lost before the stalk grew
                if (vb(player, GrimTales.VB_STALK) == 0 && !GrimTales.owns(player, Items.MAGIC_BEANS_11211)) addItemOrDrop(player, Items.MAGIC_BEANS_11211)
            }
            npc("So then. Do you want to run through what you need to do for me again?")
            player("Ok then, to recap: I need to plant the beans, water them, let them grow into some big plant, climb the plant to get to a cloudy area, kill a giant, find a golden goblin and bring it back to you?")
            npc(ChatAnim.HAPPY, "Oh, well done! You do pay attention! Good luck!")
        label("grown")
            player("I've grown the beans into a huge stalk, as you asked. What am I supposed to do now?")
            npc(ChatAnim.ASKING, "Hmm, have you climbed up the stalk yet?")
            options(DialogueOption("g-yes", "Yes."), DialogueOption("g-no", "No."))
        label("g-yes")
            npc("Very well. Did you find the giant?")
            options(DialogueOption("g-yes2", "Yes."), DialogueOption("g-no2", "No."))
        label("g-yes2")
            npc("Right then. Did you defeat him and find the golden goblin?")
            options(DialogueOption("g-yes3", "Yes."), DialogueOption("g-no3", "No."))
        label("g-yes3")
            npc(ChatAnim.HAPPY, "Excellent! Well done. Now bring me the golden goblin and we're almost done.")
            player(ChatAnim.ASKING, "Umm...what happens if I forget to pick up the golden goblin after defeating the giant and leave?")
            npc("Well, I expect it will still be waiting up there for you when you go back up. It's highly unlikely anyone would risk going up there to steal it.")
            player("Ok, thanks.")
        label("g-no3")
            npc("Right then, that's your next task. You will need to defeat that giant to get the golden goblin from him.")
        label("g-no2")
            npc(ChatAnim.HALF_THINKING, "He wasn't there? This is highly irregular. Are you sure you looked properly? I expect he'd be hard to miss.")
            player("I'll go and have another look.")
        label("g-no")
            npc("Right, then you will need to climb the stalk and find the golden goblin for me.")
            player(ChatAnim.ASKING, "Where can I find it?")
            npc("I think a big giant has it at the top of the stalk. You will need to get it from him.")
            player("Right. I'm on my way.")
        label("goblin")
            player(ChatAnim.HAPPY, "Sylas! I found the golden goblin!")
            npc(ChatAnim.HAPPY, "Excellent work, ${nm()}! Now, that giant will likely have friends. It is too dangerous to leave that stalk up there like that.")
            player(ChatAnim.ASKING, "Ok, so what should we do?")
            exec { player, _ -> if (removeItem(player, Items.GOLDEN_GOBLIN_11210)) GrimTales.setStage(player, GrimTales.GAVE_GOBLIN) }
            npc("First, let me take that goblin from you. Next we need to cut down that beanstalk as soon as possible. I hope you're a good woodcutter!")
            npc("Find an axe. Any axe should do. Then cut down that stalk as soon as you can before another giant finds out what you have done and comes for us!")
            player("Right!")
        label("remind")
            player("Can you remind me what I am doing now?")
            npc(ChatAnim.ASKING, "You've forgotten already? Did you get hit on the head by that giant? Do you have amnesia?")
            player("No, I just can't remember what I am supposed to do.")
            npc("I see.")
            npc("Find an axe. Any axe should do. Then cut down that stalk as soon as you can before another giant finds out what you have done and comes for us!")
            player("Right!")
        label("nospace")
            npc("Have you cut down the stalk?")
            player("Yes, it's done.")
            npc("Great work, ${nm()}. Now, I have something for you, but you're going to need a space in your inventory. Speak to me again when you have made some room.")
        label("finish")
            npc("Have you cut down the stalk?")
            player("Yes, it's done.")
            npc(ChatAnim.HAPPY, "Good work, ${nm()}! At last we can relax. We've completed our task and you have done me a great service!")
            player("I'm glad I could help.")
            npc("Now, let me reward you. You may have wondered what possible use I could have had for Rupert's helmet.")
            player("It did indeed seem like an odd item to look for.")
            npc("Ah, yes! However, tucked inside the helmet is a tiny bottle with a very special potion. It was made by a witch, here in Taverley, but Rupert must have found it.")
            npc("Not knowing what the potion was, he simply tucked it away in his helmet.")
            player(ChatAnim.ANGRY, "Not more potions?! I've had enough of potions for now.")
            npc("Relax, my friend. This potion is almost harmless. It is actually a particularly strong hair-tonic.")
            player(ChatAnim.LAUGH, "Oh! Well, that would explain Rupert's beard then.")
            npc(ChatAnim.LAUGH, "Yes, indeed! I also imagine poor Rupert never understood why his beard grew so alarmingly fast. Poor lad.")
            npc("Anyway, I have removed the potion now and you may keep the helmet along with your rewards. Don't worry, it's quite harmless and the helmet should help you in your adventures.")
            exec { player, _ ->
                if (stage(player) < GrimTales.COMPLETE && freeSlots(player) > 0) {
                    addItem(player, Items.DWARVEN_HELMET_11200)
                    finishQuest(player, Quests.GRIM_TALES)
                }
            }
        label("after")
            player("Hello Sylas.")
            npc(ChatAnim.HAPPY, "Ah, ${nm()}! Good to see you again.")
            player("How is the collection going now?")
            npc(ChatAnim.HAPPY, "Thanks to you finding the golden goblin for me, I am the envy of the collector's group. I can't thank you enough.")
            exec { player, _ -> if (inInventory(player, Items.DWARVEN_HELMET_11200)) loadLabel(player, "bye") }
            player(ChatAnim.HALF_GUILTY, "I think I've lost Rupert's helmet.")
            npc("Not to worry, ${nm()} Go and speak to Rupert. These items have a strange way of returning to their owners sometimes!")
            player("Ok, I will. Thanks.")
            npc(ChatAnim.HAPPY, "No, no. Thanks for everything you've done!")
            goto("bye")
        label("bye")
            player("I'm just happy that I could help. Goodbye!")
            npc("Goodbye.")
    }
}

/** Any item used on Sylas. */
class SylasItemDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Hey, look what I found!")
        npc("Well now, that is indeed extremely interesting! I remember finding something just like that a little while back. Perhaps it's still in my collection? Let me see...")
        exec { player, _ -> sendMessage(player, "Sylas mumbles to himself absent-mindedly. He appears to be looking for something in his pockets.") }
    }
}

/** Grimgnash on his nest: the first meeting, then the bedtime story that puts him to sleep. */
class GrimgnashDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, if (vb(player, GrimTales.VB_STORYLINE) == 0) "first" else "story")
        }
        label("first")
            player(ChatAnim.WORRIED, "Uh...hello?")
            npc(ChatAnim.ANGRY, "Human? Human come to Grimgnash? Grimgnash pleased! Grimgnash hungry!")
            player(ChatAnim.SCARED, "No, wait! I didn't come to be eaten!")
            npc(ChatAnim.ANGRY, "What human come for then? Grimgnash tired and hungry. Be quick, human. Answer Grimgnash before Grimgnash eats your legs!")
            exec { player, _ -> set(player, GrimTales.VB_STORYLINE, 1) }
            player(ChatAnim.SCARED, "Uh...uh...")
            options(
                DialogueOption("f-mighty", "I heard you were a great and mighty Griffin!"),
                DialogueOption("f-feather", "I have come for your magic feather!"),
                DialogueOption("f-quest", "Do you have any quests for me?")
            )
        label("f-mighty")
            npc(ChatAnim.LAUGH, "Hah! Human hears right about Grimgnash! Grimgnash great and mighty griffin!")
            npc(ChatAnim.ANNOYED, "Now what human want? Grimgnash tired and can't sleep. Wolves make awful howling racket. Keep Grimgnash up all night.")
            player("Perhaps I can help you get to sleep in some way. Is there anything I can do?")
            goto("story")
        label("f-feather")
            npc(ChatAnim.FURIOUS, "Grimgnash's feather? Human come to steal feather? How dare human! Puny, scrawny little morsel! Grimgnash should eat human where human stands!")
            goto("lash")
        label("f-quest")
            npc(ChatAnim.ANGRY, "Quests? Quests? Human morsel wants a quest from Grimgnash? Human think Grimgnash is drunken dwarf or lazy ork? Grimgnash not gives quests!")
            npc(ChatAnim.FURIOUS, "Grimgnash tired and hungry and will eat little bite-size human!")
            player(ChatAnim.SCARED, "Argh!")
            goto("lash")
        label("lash")
            exec { player, npc -> grimgnashLashes(player, npc) }
        label("story")
            npc(ChatAnim.ANGRY, "Human toothpick dares to approach Grimgnash again after what human just say? Why human disturb Grimgnash? Human have death wish?")
            player(ChatAnim.WORRIED, "No, wait! I was wondering if perhaps I could help you at all. You said you couldn't sleep. Is there anything I can do?")
            npc("Human help Grimgnash sleep? This good. Grimgnash let human help.")
            player("Ok. What can I do?")
            npc("Hmm. When Grimgnash little grifflet, Grimgnash's mother-griff used to tell bedtime story to Grimgnash. That always help Grimgnash sleep.")
            player(ChatAnim.ASKING, "So you want me to tell you a bed-time story, is that right?")
            npc(ChatAnim.HAPPY, "Yes! Grimgnash like stories!")
            player("Right, well I'm sure that shouldn't be too hard. I know lots of stories!")
            npc(ChatAnim.HAPPY, "Good. Grimgnash like stories. Lots of death and fire and destruction! Grimgnash ready!")
            player(ChatAnim.HALF_WORRIED, "Death and fire?...ok then. Let me see...")
            npc(ChatAnim.ANGRY, "And make story good. Otherwise, if no sleep, Grimgnash more hungry!")
            player("Ok!")
            goto("s1")
        label("s1")
            options(
                DialogueOption("s-graveyard", "There once was a graveyard filled with undead."),
                DialogueOption("s-roland", "There once was a king named Roland."),
                DialogueOption("s-esmerelda", "There once was a princess named Esmerelda."),
                DialogueOption("s-flumper", "There once was a little bunny called Flumper.")
            )
        label("s-roland")
            npc(ChatAnim.ANGRY, "Gaah! This sound like boring story! Maybe Grimgnash eat you instead, yes?")
            player(ChatAnim.SCARED, "What? No! Wait, I got that bit wrong! Sorry. What I meant was...")
            goto("lash")
        label("s-esmerelda")
            npc(ChatAnim.DISGUSTED, "Urgh! Grimgnash hate princesses. They bones and no meat. Need eating more, Grimgnash thinks. Speak of eating, Grimgnash maybe eat you instead of story!")
            goto("lash")
        label("s-flumper")
            npc(ChatAnim.FURIOUS, "Bunnies? Bunnies!? Grimgnash hate this story! This story smell worse than Grimgnash's feet. Stupid human tell awful story! Make Grimgnash more hungry than ever!")
            goto("lash")
        label("s-graveyard")
            npc("Graveyard is good place for story. Is undeads all horrible and ugly?")
            player(ChatAnim.HALF_THINKING, "Uh...yes...yes I suppose they could be.")
            npc(ChatAnim.HAPPY, "Grimgnash like this story. Go on. Go on.")
            goto("s2")
        label("s2")
            options(
                DialogueOption("s-name-grim", "There lived a skeleton named Grimgnash."),
                DialogueOption("s-skullrot", "There lived a skeleton named Skullrot."),
                DialogueOption("s-boney", "There lived a skeleton named Boney."),
                DialogueOption("s-harry", "There lived a skeleton named Harry.")
            )
        label("s-name-grim")
            npc(ChatAnim.ANGRY, "Grimgnash? That Grimgnash's name! Not stupid skeleton's name! How skeleton have Grimgnash's name?")
            player(ChatAnim.HALF_GUILTY, "Oh, wait! Sorry! I got that bit wrong there. I was thinking of your name. My mistake! What I meant was...")
            goto("s2")
        label("s-boney")
            npc(ChatAnim.FURIOUS, "Boney? That stupid name for skeleton. Of course he boney. Human think Grimgnash stupid? Human make fun of Grimgnash? Grimgnash think human look better in Grimgnash's belly!")
            player(ChatAnim.SCARED, "No wait...I...")
            goto("lash")
        label("s-harry")
            npc(ChatAnim.ANGRY, "What kind of name Harry for skeleton? That stupid name. How many skeletons called Harry you meet?")
            player(ChatAnim.HALF_GUILTY, "Uh, I've not really...")
            npc(ChatAnim.FURIOUS, "Grimgnash think Grimgnash just eat you instead of story!")
            goto("lash")
        label("s-skullrot")
            npc(ChatAnim.HAPPY, "Oh yes! Skullrot. That great name! Grimgnash like that name. Maybe Grimgnash call himself Grimgnash Skullrotter? What human think?")
            player(ChatAnim.HALF_WORRIED, "I...er..I'm sure nobody would disagree with you.")
            npc(ChatAnim.HAPPY, "Yes. Grimgnash Skullrotter. Grimgnash like that very much. What happens next? This good story...for human.")
            player("Thank you.")
            options(
                DialogueOption("s-happy", "Skullrot was happy!"),
                DialogueOption("s-sad", "Skullrot was sad!"),
                DialogueOption("s-angry", "Skullrot was angry!"),
                DialogueOption("s-insane", "Skullrot was insane!")
            )
        label("s-happy")
            npc(ChatAnim.ASKING, "Why Skullrot happy?")
            player(ChatAnim.HALF_THINKING, "Uh...he was happy because...er...he was dead?")
            npc(ChatAnim.FURIOUS, "Because he dead? That stupid. How someone happy if they dead? Stupid human tell stupid story! Raaargh!")
            goto("lash")
        label("s-sad")
            npc(ChatAnim.ASKING, "Sad? Why he sad?")
            player(ChatAnim.HALF_THINKING, "Uh...I guess because he was...er...dead?")
            npc(ChatAnim.ANGRY, "What human mean, dead? How Skullrot dead if he alive and walking around? That stupid!")
            player("No, I don't think you understand what a skeleton is, exactly...")
            npc(ChatAnim.FURIOUS, "Now human call Grimgnash stupid? Human is stupid! Human is tasty morsel! Grimgnash likes tasty morsels!")
            player(ChatAnim.SCARED, "Argh...!")
            goto("lash")
        label("s-angry")
            npc(ChatAnim.ASKING, "What Skullrot angry about?")
            player(ChatAnim.HALF_THINKING, "Uh...he was angry because...er...he had a headache?")
            npc(ChatAnim.ANGRY, "A headache? That daft idea. Skeletons have nothing in head to ache. Grimgnash think human is making story up. Not real story like mother-griff used to tell.")
            npc(ChatAnim.FURIOUS, "Grimgnash just eat human instead!")
            player(ChatAnim.SCARED, "Oww!")
            goto("lash")
        label("s-insane")
            npc(ChatAnim.LAUGH, "Yes, insane! Grimgnash like that word! Grimgnash mother always say Grimgnash's daddy insane. Grimgnash's daddy eat own claws. Grimgnash laughed.")
            line("Grimgnash cackles in what you can only imagine must be a griffin's laugh.")
            player(ChatAnim.HALF_WORRIED, "That's...lovely. Uh...shall I continue?")
            npc(ChatAnim.HAPPY, "Yes! Grimgnash liking this story now! Go on!")
            player("Ok, then. So Skullrot was completely insane. He was off his rocker. One noodle short of a bowl of spaghetti. Not quite all there.")
            player("Anyway, he was out haunting his graveyard one day when he came across a small gnome.")
            npc(ChatAnim.DISGUSTED, "Grimgnash not like gnomes. They stringy and chewy and they not have much meat for Grimgnash's belly.")
            player("Uh, I'm sorry to hear that. Anyway, this poor gnome had somehow got his foot stuck under a fallen gravestone.")
            options(
                DialogueOption("s-lifted", "Skullrot lifted the gravestone off."),
                DialogueOption("s-left", "Skullrot left the gnome there to die."),
                DialogueOption("s-laughed", "Skullrot laughed at the gnome."),
                DialogueOption("s-hair", "Skullrot hungrily grabbed the gnome's hair.")
            )
        label("s-lifted")
            player("And the gnome ran away as quick as his little feet could carry him.")
            npc(ChatAnim.FURIOUS, "What?! Gnome snack gets away? That dumb. How Skullrot eat? Stupid human can't tell good story!")
            player(ChatAnim.SCARED, "No, wait...!")
            goto("lash")
        label("s-left")
            player("So the gnome, thinking this was his chance, found a log to lever the stone off his foot and he scarpered away quickly.")
            npc(ChatAnim.FURIOUS, "What?! Gnome snack gets away? That stupid. That not good story! Grimgnash only feel more hungry now!")
            player(ChatAnim.SCARED, "No, wait, I got it wrong! Wait...!")
            goto("lash")
        label("s-laughed")
            player("In fact, he laughed so hard that he fell backwards into an empty grave and was never seen again. The end.")
            npc(ChatAnim.ASKING, "Graah! That good stor...wait. What happen to gnome?")
            player(ChatAnim.HALF_GUILTY, "Eh? Oh, uh...well without Skullrot there he was able to get himself free again and ran away, vowing never to return to the graveyard ever again.")
            npc(ChatAnim.FURIOUS, "What?! Little bite-size gnome runs away? That not good ending! Gnome should be mashed by something like...something like Grimgnash! Stupid human get eaten now!")
            player(ChatAnim.SCARED, "No, wait, I got it wrong! Wait...!")
            goto("lash")
        label("s-hair")
            player("Skullrot wrenched the gnome out with one hand, pulling hard on his hair. The poor gnome's foot snapped out of the gravestone and went crack as his foot dislocated!")
            npc(ChatAnim.LAUGH, "Raahahaha! Stupid gnome! Serves gnome right for being stringy and chewy! What happen next?")
            player("Well, the poor gnome - Nobby was his name - was in terrible pain and fear as to what would happen to him next.")
            npc(ChatAnim.ANNOYED, "Grimgnash not care what gnome's name is. Grimgnash not give food names. Does human call a carrot Jasper or something? Tell rest of story!")
            player("Ok, ok. Anyway, the gnome was in awful pain, so Skullrot took him back to his home in his grave where he...")
            options(
                DialogueOption("s-cage", "Locked him in an iron cage."),
                DialogueOption("s-pot", "Put him into a pot for dinner."),
                DialogueOption("s-strangle", "Started to strangle the poor gnome."),
                DialogueOption("s-attic", "Locked the gnome in the attic to die.")
            )
        label("s-cage")
            player("Luckily, the bars were built for a human sized person and so the gnome quickly slipped through them and ran - painfully - out the door.")
            player("The gnome headed straight out the graveyard, glad to still be alive and never wanting to return.")
            npc(ChatAnim.FURIOUS, "Stringy gnome gets away? Stupid human make Grimgnash more hungry with story like that!")
            player(ChatAnim.SCARED, "No, stop! Arrgh...!")
            goto("lash")
        label("s-pot")
            player("Skullrot was making a stew and had decided that the gnome would taste wonderful in it.")
            npc(ChatAnim.HAPPY, "Ah! Grimgnash likes gnome stew. Just like Grimgnash used to eat at home. Mmmm!")
            player("However, Skullrot had filled the pot up too much, and so while the skeleton's back was turned, the gnome swam to the edge of the pot and up, over the side.")
            player("With a little shout of glee, the gnome hopped on one leg straight out of the door and fled as fast as his little foot could hop him!")
            npc(ChatAnim.FURIOUS, "Gnome gets away? What kind of story that? Grimgnash think he eat human now!")
            player(ChatAnim.SCARED, "Argh...!")
            goto("lash")
        label("s-attic")
            player("Fortunately for the gnome, Skullrot forgot that he lived in a grave, so he didn't have an attic. Instead the gnome was locked outside.")
            player("The gnome quickly limped away, glad to still be alive.")
            npc(ChatAnim.FURIOUS, "Gnome gets away? What kind of story that? Stupid human make Grimgnash more hungry!")
            player(ChatAnim.SCARED, "Argh...!")
            goto("lash")
        label("s-strangle")
            player("The gnome struggled with the cold boney fingers that were trying to end his life until he managed to pry himself free!")
            npc(ChatAnim.HAPPY, "Ohhh! This getting good! Grimgnash like this. (Yawn!) Grimgnash feels sleepy.")
            player("Ok, it was all the little gnome could do to crawl painfully across the floor away from Skullrot, who was busy getting a pot to put the gnome in.")
            player("Then, when all seemed lost for the little gnome, he suddenly saw something that might save his little life!")
            npc(ChatAnim.ANGRY, "Grargh! What? What? What little gnome see? He must not escape! Grimgnash hungry to think of it!")
            player("Ok, ok! Don't worry, we're almost done.")
            npc(ChatAnim.OLD_SLEEPY, "Grmmm. Good. Grimgnash getting sleepy...(yawn).")
            line("It looks like Grimgnash is almost asleep. You better think about the best way to finish this story!")
            player("So, then. The gnome looked up and he saw what might be his best chance to get out alive!")
            options(
                DialogueOption("e-hole", "He saw a hole he could just fit through."),
                DialogueOption("e-axe", "He saw a big axe leaning on the wall."),
                DialogueOption("e-bones", "He saw some bones lying in the corner."),
                DialogueOption("e-sandwich", "He saw a small sandwich on the floor.")
            )
        label("e-hole")
            player("As he crawled forward two yellow slitted eyes appeared in the gloom before him. He froze in fear!")
            player("Skullrot did not get his dinner that night, but something else...something much worse...did. The end.")
            player(ChatAnim.ASKING, "So what did you think, Grimgnash?")
            goto("asleep")
        label("e-axe")
            player("He crawled painfully, oh so painfully over to the axe. He could use it to kill Skullrot.")
            player("As he grasped the axe he realised it was a lot heavier than it looked! In fact much heavier indeed! He couldn't hold it or stop it falling off the wall!")
            player(ChatAnim.LOUDLY_LAUGHING, "SCHNUNK!!")
            npc(ChatAnim.ASKING, "What happened? Human tell Grimgnash!")
            player("As the axe fell, the poor gnome could not get out of the way in time and the razor sharp blade fell CRACK! And it killed him instantly.")
            player("And so Skullrot was pleased to find that he had a nice dinner for that night and sat down for a big supper! The end.")
            player(ChatAnim.ASKING, "What did you think, Grimgnash?")
            goto("asleep")
        label("e-bones")
            player("He quickly remembered that if he buried them he could get his prayer up and so might be able to cast a heal spell on his legs!")
            player("He dragged his painful body over to the bones and buried them all - there was quite a large pile - in the floor.")
            player("All of a sudden, he remembered a good spell to heal himself from his injuries. He started to recite the prayer quickly.")
            player("Just then, a huge zombie appeared out of nowhere and mumbled something about his bones being disturbed! The zombie crunched his fist down on the gnome's head.")
            player("The gnome cried out in terror and realised that all was lost! He could not get away now!")
            player("And so, Skullrot decided to invite the zombie to dinner as he never usually had guests.")
            player("Then the two of them laughed and joked merrily throughout the night with their stomachs full of a hearty dinner! The end.")
            player(ChatAnim.ASKING, "So what did you think, Grimgnash?")
            goto("asleep")
        label("e-sandwich")
            player("He pulled himself over to it. In his desperation he thought to himself, there's a sandwich here. A sandwich! Maybe the skeleton will eat that instead?")
            player("He quickly grasped the sandwich in his little hands. Strangely, in his panic-stricken state, he noticed that it was long and tubular shaped.")
            player("What an odd thing to notice, he thought. And then all of a sudden he heard an almighty voice boom out of nowhere!")
            player(ChatAnim.ANGRY, "'SANDWICHES!!!'")
            player("'Oi!', said the voice. 'I didn't say you could take that!' And with that, there was an almighty crunch on his little gnome head, and that was the last thing he felt.")
            player("Skullrot sat down for the night and had a lovely big dinner, followed by many baguette sandwiches. Not triangle ones, no, no! The end.")
            player(ChatAnim.ASKING, "What did you think, Grimgnash?")
            goto("asleep")
        label("asleep")
            npc(ChatAnim.SLEEPING, "Zzzzzz....zzzz....zzz...")
            exec { player, _ -> set(player, GrimTales.VB_GRIFFIN_ASLEEP, 1) }
            line("It looks like that did the trick. Grimgnash is snoring loudly! You better grab the feather and get out before he wakes up again!")
    }
}

/** Any item used on Grimgnash. */
class GrimgnashItemDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Look what I've got!")
        npc(ChatAnim.FURIOUS, "Grargk! Grimgnash not care for stupid human things! Grimgnash hungry!")
        exec { player, npc -> grimgnashLashes(player, npc) }
    }
}

/** Rupert the Beard, heard through the drain pipe at the foot of the tower (opened with the pipe's NPC 5991). */
class DrainPipeDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val dq = vb(player, GrimTales.VB_DWARFQUEST)
            val started = stage(player) >= GrimTales.STARTED
            loadLabel(player, when {
                dq >= 10 -> "beard-down"
                dq >= 5 -> "idea"
                !started -> "before"
                vb(player, GrimTales.VB_DWARFSPOKEN) == 1 -> "again"
                else -> "first"
            })
        }
        label("before", "first")
            player("Hello there!")
            npc(ChatAnim.AMAZED, "I say! Where on Gielinor did that voice come from?")
            player("Uh...hello there! Can you hear me?")
            npc(ChatAnim.AMAZED, "Why yes. Yes I can. My word. Is that...is that one of the gods? Guthix perhaps? Saradomin?")
            player("No, no. I'm not either of them.")
            npc(ChatAnim.SCARED, "Egad! You're not...Zamorak...are you? I mean, uh...begging your pardon of course, my Lord. No offence intended!")
            player(ChatAnim.LAUGH, "Ha ha! No, I'm speaking to you through the pipe here! I'm at the bottom of your tower.")
            npc(ChatAnim.HAPPY, "Oh. Oh I see! Oh, yes. How clever! Remarkable idea! However did you think of that? Good show, old bean!")
            player(ChatAnim.ASKING, "Who are you?")
            npc("Rupert the Beard. At your service, old fruit.")
            player(ChatAnim.ASKING, "Rupert the Beard?")
            npc("Yes, old ogleroot! On account of my wonderfully long bearded chin, you see.")
            player(ChatAnim.ASKING, "So what are you doing up there exactly? And how come you talk so strangely?")
            npc("What am I doing? Well, I guess I'm stuck in a matter of speaking. Dear me, yes! I'm stuck. And I speak in the King's speech, I'll have you know.")
            player(ChatAnim.ASKING, "Really? Which king?")
            npc(ChatAnim.ANNOYED, "Which K...? Why, THE King old spud! THE King! Only one worth mentioning in my opinion.")
            player("Hey, you're not related to Sir Tiffy by any chance are you?")
            npc(ChatAnim.ANGRY, "What? That namby pamby nincompoop? Not on your nelly! More fluff in the ears than sense, that man!")
            player("I see. Well is there anything I can do to help you up there?")
            exec { player, _ ->
                set(player, GrimTales.VB_DWARFSPOKEN, 1)
                if (stage(player) < GrimTales.STARTED) loadLabel(player, "stuck")
            }
            npc(ChatAnim.HAPPY, "By Guthix, I know how you can help me!")
            player("Sure. What can I do?")
            npc(GrimTales.MIAZRQA, "Hey, what's that noise over there? Is someone there?")
            npc(ChatAnim.SCARED, "Ye gods! We can't talk like this anymore. You need to find a way up to speak to me privately, old boot!")
            player(ChatAnim.ASKING, "Why? I don't understand what's going on!")
            npc(ChatAnim.WORRIED, "That woman is a princess. She's holding me prisoner. If she sees you I will be in even more trouble and who knows what she'll do to you!")
            player(ChatAnim.HALF_THINKING, "Right! Let me have a think, then!")
            exec { player, _ -> pipeHeard(player) }
        label("stuck")
            npc(ChatAnim.HALF_THINKING, "Hmmm. No, no, I can't think of anything at the moment. I'm a bit stuck. Let me know if you get any ideas though.")
            player("I'll do my best!")
        label("again")
            player("Hello there!")
            npc(ChatAnim.AMAZED, "I say! Where on Gielinor did that voice come from?")
            player("Umm...it's me again. ${nm()}. I'm speaking in the drain pipe, remember?")
            npc(ChatAnim.HAPPY, "Drain pi...oh, yes! Of course! Well, hello again old cigar! How great to se...er...hear from you again.")
            player("I'm sure there must be something I can do to help you up there.")
            npc(ChatAnim.HALF_THINKING, "Hmm. Let me think now.")
            player("Sure. What can I do?")
            npc(GrimTales.MIAZRQA, "Hey, what's that noise over there? Is someone there?")
            player(ChatAnim.ASKING, "Why? I don't understand what's going on!")
            npc(ChatAnim.WORRIED, "That woman is a princess. She's holding me prisoner. If she sees you I will be in even more trouble and who knows what she'll do to you!")
            player(ChatAnim.HALF_THINKING, "Right! Let me have a think, then!")
            player("I think I might have an idea!")
            exec { player, _ -> pipeHeard(player) }
        label("idea")
            player("I think I might have an idea!")
            npc(ChatAnim.HAPPY, "Jolly good show, old bean! What do you suggest?")
            options(
                DialogueOption("i-down", "You could try and climb down."),
                DialogueOption("i-up", "I could try and climb up."),
                DialogueOption("i-speak", "I could try speaking to the princess."),
                DialogueOption("i-kill", "I could kill the princess for you!")
            )
        label("i-down")
            npc(ChatAnim.EXTREMELY_SHOCKED, "Climb down? What what what? It's miles! People are like little ants from up here...oh wait...no that's just a line of ants on the wall.")
            player("It's really not that far.")
            npc(ChatAnim.ANNOYED, "Tish, posh and nonsense! You and your gangly long legs might be fine, but we dwarves are of shorter, stockier breed, old toothbrush!")
            player(ChatAnim.ASKING, "So you won't try it then?")
            npc("Indeed, definitely and most indubitably not! Think of something else!")
            player("Right...")
        label("i-up")
            npc("Hmm, a worthy endeavour I would say. Possibly with its merits. Yes, indeed. Now how will you get up here?")
            options(
                DialogueOption("u-walls", "I could try and climb the walls."),
                DialogueOption("u-help", "Is there anything up there that can help?"),
                DialogueOption("u-fly", "I can fly!"),
                DialogueOption("u-down", "There must be something down here that might help."),
                DialogueOption("u-ask", "I could ask the princess!")
            )
        label("u-walls")
            npc("I don't know if that would work, old trousers. These walls are made from very smooth and flat stone. Excellent workmanship. Simply excellent.")
            player(ChatAnim.ANNOYED, "I'm glad you're able to admire the architecture, but you're still stuck up there!")
            npc(ChatAnim.HAPPY, "Right you are, old pockets! Keep thinking! These are excellent ideas you're having!")
        label("u-help")
            npc(ChatAnim.LAUGH, "Not really, old spoon. There's not much up here except for me and my beard. Ha ha!")
            player(ChatAnim.AMAZED, "Wait! That's it!")
            npc(ChatAnim.ASKING, "What's it, old banana?")
            player("I can't believe I'm going to say this, but...Rupert, Rupert, let down your beard!")
            npc(ChatAnim.ASKING, "Eh? Let down my beard? Have you lost it down there, old chum? Going a bit loopy?")
            player("No, I mean hang your beard down over the tower and I'll climb up it, ok?")
            npc(ChatAnim.LAUGH, "Ah ha ha! Excellent idea, old tomato! Here it comes then!")
            exec { player, _ ->
                set(player, GrimTales.VB_DWARFQUEST, 10)
                set(player, GrimTales.VB_BEARD, 2)
                sendMessage(player, "Rupert's beard tumbles down the side of the tower.")
            }
        label("u-fly")
            npc(ChatAnim.AMAZED, "By Guthix and Saradomin, that's astounding! You are an absolute marvel! Can you really fly?")
            player(ChatAnim.HALF_GUILTY, "Well...er...no, sorry, I made that last bit up!")
            npc(ChatAnim.ANNOYED, "I see. Not very sporting in the circumstances, was it?")
            player(ChatAnim.HALF_GUILTY, "Umm, no I guess not. Sorry about that.")
        label("u-down")
            npc("I'm afraid I have no idea! It's a long way down as I said, so I can't see much from way up here!")
            player("I'm telling you, it's really not that high.")
            npc(ChatAnim.ANNOYED, "Lies! Lies! Now can you see anything down there that might help, old chicken?")
            player("Not really, no.")
        label("u-ask")
            npc("Hang on, old underpants!...you're going to ask the princess to help you climb up this wall to see her prisoner.")
            player(ChatAnim.HALF_GUILTY, "You know, on second thought maybe that's not such a good idea after all.")
            npc("No, indeed. Indeed, no.")
            player("Well, I could try and ask her to let you out, perhaps? You know, get her to listen to reason.")
            npc(ChatAnim.HALF_THINKING, "Reason, eh? Hmmm. Well you could give that a try.")
            exec { player, _ -> set(player, GrimTales.VB_REASON, 1) }
        label("i-speak")
            npc("Well, I suppose it wouldn't hurt to try, old socks! What would you say?")
            player("Well, I could try and get her to listen to reason, I suppose.")
            npc(ChatAnim.HALF_THINKING, "Reason, eh? Hmmm. Well, you could give that a try.")
            exec { player, _ -> set(player, GrimTales.VB_REASON, 1) }
        label("i-kill")
            npc(ChatAnim.EXTREMELY_SHOCKED, "What? Kill the princess?")
            player("Sure, she doesn't look so tough!")
            npc(ChatAnim.ANGRY, "What ever has gotten into your head, old war wound? Kill the princess. No, no, no. We don't do that sort of thing round here.")
            player(ChatAnim.ASKING, "But she's kidnapped you. Surely that makes her evil?")
            npc("Well, yes of course. In a manner of speaking, yes. But...but that still doesn't give us the right to go around lopping people's heads off because they're not very nice!")
            npc("No, there must be another way! Keep thinking!")
            player("Ok...")
            player(ChatAnim.LAUGH, "But it would have been fun though, wouldn't it? Haha!")
            npc(ChatAnim.ANNOYED, "Hmmm.")
            player(ChatAnim.LAUGH, "She would never have seen it coming! Blam!")
            npc(ChatAnim.ANNOYED, "Yes, I get the idea. Now be a sport and think of a better idea!")
            player("Right!")
        label("beard-down")
            player("Hello? Rupert?")
            npc(ChatAnim.ASKING, "Eh? What? Oh! You don't have to use that anymore, old spoon! Climb up to speak to me!")
            player(ChatAnim.ASKING, "Climb up how?")
            npc(ChatAnim.LAUGH, "Up my beard of course! It was your idea after all, old spinach.")
    }

    private fun pipeHeard(player: Player) {
        if (stage(player) >= GrimTales.STARTED && vb(player, GrimTales.VB_DWARFQUEST) < 5) {
            set(player, GrimTales.VB_DWARFQUEST, 5)
            set(player, GrimTales.VB_BEARD, 1)
        }
    }
}

/** Rupert at the top of his tower (the window loc, or Rupert himself once he shows to be talked to). */
class RupertTowerDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val dq = vb(player, GrimTales.VB_DWARFQUEST)
            loadLabel(player, when {
                dq < 15 -> "met"
                dq < 20 -> "again"
                vb(player, GrimTales.VB_HAVE_PENDANT) == 1 || GrimTales.owns(player, Items.MIAZRQAS_PENDANT_11197) -> "found"
                else -> "pendant"
            })
        }
        label("met")
            npc(ChatAnim.HAPPY, "Aha! You made it. Well done, old sausage!")
            player("Yes, it was quite a climb, but you have a very strong beard.")
            npc(ChatAnim.HAPPY, "Indeed I do. Indeed I do.")
            player(ChatAnim.ASKING, "So, what can I help you with?")
            npc("Ah! Straight to the point, eh, what? Good show old carrot, good show. Now let me explain.")
            npc(ChatAnim.WORRIED, "I'm in a bit of a fix right now. You see, the princess down there has this horrible relative who happens to be a witch.")
            player(ChatAnim.ASKING, "A witch? Let me guess, would this witch be her evil stepmother?")
            npc(ChatAnim.LAUGH, "Stepmother? Ho! Good lord, no. No king in his right mind would marry a hag like that! No, this is her evil second-cousin, twice-removed.")
            player("I see. Go on.")
            npc("Right, well a young gnome friend of mine by the name of Winkin recently disappeared whilst delivering ogleroots to the market in Draynor.")
            player(ChatAnim.ASKING, "Really? What happened to him?")
            npc(ChatAnim.WORRIED, "I don't know exactly, but someone told me he was last seen talking to a witch before he disappeared.")
            player("Ok, so how can I help?")
            npc("My investigations brought me to our friend the princess down there, old pinata. She's related to this witch, as I mentioned. I was...you know...showing a bit of interest in her to get her to give me information.")
            player(ChatAnim.ASKING, "And then what happened?")
            npc(ChatAnim.ANGRY, "She invited me back to her 'tower', saying she would tell me all I wanted to know, and then as I walked in the door she slammed it shut behind me.")
            player(ChatAnim.EXTREMELY_SHOCKED, "Goodness me! How rude!")
            npc(ChatAnim.ANGRY, "Yes, indeed! Rude indeed! Then, as I was hammering on the door I heard a hissing sound and smelt something strange. The next thing I remember is waking up to find my armour gone!")
            npc(ChatAnim.FURIOUS, "That wench must have taken it!")
            player("Ok, let me go and talk to her for you, then.")
            exec { player, _ ->
                set(player, GrimTales.VB_DWARFQUEST, 15)
                set(player, GrimTales.VB_BEARD, 3)
            }
            npc(ChatAnim.HAPPY, "Excellent! Good show, old spice! Off you go then.")
        label("again")
            npc(ChatAnim.ASKING, "Ahh, you're back. Have you spoken to the princess yet, old mushroom?")
            player("Oh, no I haven't had a chance yet. I'll be back when I have.")
            npc("Right you are then, old chestnut.")
        label("pendant")
            player("Hi Rupert.")
            npc(ChatAnim.ASKING, "Ah! Welcome back, old curtains! How did it go with the old princess down there? Did she agree to let me out?")
            player("Sort of. She's asked me to do something for her first.")
            npc(ChatAnim.ASKING, "Oh, right. What was it then, old parrot?")
            player("I have to find a gold pendant of hers that she lost in that witch's house in Taverley.")
            npc(ChatAnim.WORRIED, "By all the gods! You have to go in there? You must be careful, ${nm()}. She's a wily one that witch, from what I've heard. No doubt there's all sorts of weird magics over there!")
            player("Don't worry. I'll be careful. I've been in there once before, so I know what's there.")
            npc(ChatAnim.AMAZED, "You've been in there? Goodness me! What did you see? Did you see a gnome in there anywhere?")
            player(ChatAnim.HALF_THINKING, "I don't think so. I'm sure I would have remembered. I was looking for a ball for a boy who had lost it in the witch's garden.")
            npc("Hmm, he was probably lucky that was all he lost with all that weird magic going on, eh?")
            player("Yes, quite. I'll see what I can find out though.")
            npc(ChatAnim.HAPPY, "Ah! Good show, old kebab! I'll wait here for you. But don't be long. Who knows what that princess will do to me next!")
        label("found")
            player("Hi Rupert.")
            npc(ChatAnim.HAPPY, "Ah! ${nm()}, old pantaloons! Good to see you, good to see you. What news?")
            player(ChatAnim.HAPPY, "Princess Miazrqa has agreed to free you.")
            npc(ChatAnim.HALF_THINKING, "Princess Marzipan, eh? What a mouthful.")
            player("Miazrqa. It's a silent Q.")
            npc(ChatAnim.ASKING, "Ah, I see. Good show. Say, did you find out anything about my missing friend?")
            player(ChatAnim.SAD, "I did, I think. But it's not good news. The witch has your friend locked up in a cage, down under the house itself.")
            npc(ChatAnim.FURIOUS, "Good gods! That's awful! I won't have all this kidnapping nonsense! And to think we're supposed to be a civilised land!")
            player(ChatAnim.ASKING, "What will you do?")
            npc("I'll think of something. In the meantime, you still need to get me out of here. Maybe you should see if Miazrqa is ready to let me out.")
            player("Right. I'm on it!")
    }
}

/** Rupert outside his tower once freed: his helmet, the princess's news, and the talk after the quest. */
class RupertFreeDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val helmetHome = vb(player, GrimTales.VB_GIVEN_HELMET) == 1 || GrimTales.owns(player, Items.RUPERTS_HELMET_11199)
            loadLabel(player, when {
                !helmetHome -> if (getAttribute(player, "grimtales:freed-now", false)) "thanks" else "helmet-again"
                vb(player, GrimTales.VB_INFORMED) == 1 && !getAttribute(player, ATTR_RUPERT_TOLD, false) -> "told"
                stage(player) >= GrimTales.COMPLETE -> "after"
                else -> "busy"
            })
        }
        label("thanks")
            exec { player, _ -> removeAttribute(player, "grimtales:freed-now") }
            npc(ChatAnim.HAPPY, "Thank you, ${nm()}. You've done a great service for me and all the dwarves and gnomes.")
            player(ChatAnim.AMAZED, "I'm just happy I could help...hey! What happened to your long beard? Where did it go?")
            npc(ChatAnim.LAUGH, "Hah! Don't fret, old penny whistle! It's still here. The front of my armour was specially crafted to allow my beard to fold up inside. Do you see?")
            player(ChatAnim.HAPPY, "Oh yes! I can see it now. That's pretty clever!")
            npc(ChatAnim.HAPPY, "Indeed it is, old cheese! Now allow me to reward you in some way. All I have is my armour, but you are welcome to take any piece of it that you wish.")
            player("Please could I have the helmet?")
            npc(ChatAnim.HAPPY, "Of course, of course. Here you go, old pumpkin.")
            exec { player, _ -> if (!GrimTales.owns(player, Items.RUPERTS_HELMET_11199)) addItemOrDrop(player, Items.RUPERTS_HELMET_11199) }
            player(ChatAnim.ASKING, "So what will you be doing now, Rupert?")
            npc(ChatAnim.HAPPY, "Thanks to you I can carry on my investigations. Good show, old brussels sprout!")
            player("I'm glad I could help.")
        label("helmet-again")
            // a helmet lost before it reached Sylas: Rupert hands over the same piece again
            npc(ChatAnim.HAPPY, "Hello again, old cheesecake! Wonderful to see you.")
            player("Please could I have the helmet?")
            npc(ChatAnim.HAPPY, "Of course, of course. Here you go, old pumpkin.")
            exec { player, _ -> addItemOrDrop(player, Items.RUPERTS_HELMET_11199) }
        label("told")
            player("Rupert, I told Miazrqa about what the witch was doing and she was horrified by it.")
            npc("I'm not surprised, old kiwi. It's a pretty ghastly business with all this kidnapping gnomes and dwarves.")
            player("Yes. Miazrqa has said she would like to help you with your investigations and that you can use this tower as your base of operations if you want.")
            npc(ChatAnim.AMAZED, "Really? That's just fantastic! You are certainly full of surprises, ${nm()}. Good show!")
            player("Well, I had better be going for now. Good luck.")
            exec { player, _ -> setAttribute(player, ATTR_RUPERT_TOLD, true) }
            npc(ChatAnim.HAPPY, "And to you, my friend. And to you.")
        label("busy")
            npc(ChatAnim.HAPPY, "Thanks to you I can carry on my investigations. Good show, old brussels sprout!")
        label("after")
            npc(ChatAnim.HAPPY, "Hello again, old cheesecake! Wonderful to see you.")
            options(
                DialogueOption("a-inv", "How are the investigations going?"),
                DialogueOption("a-helm", "Have you another helmet like the one you gave me?")
            )
        label("a-inv")
            npc(ChatAnim.HAPPY, "Thanks to you freeing me, very well! I have much more to do of course, but now I am free, I can continue where I left off.")
            player(ChatAnim.HAPPY, "That's great news!")
        label("a-helm")
            npc("You might be in luck, old bellybutton fluff - I have made replacements. You could have one for 60,000 coins - for the materials, you understand.")
            exec { player, _ -> if (!inInventory(player, Items.COINS_995, 60000)) loadLabel(player, "poor") }
            options(
                DialogueOption("buy", "Okay, that sounds fair."),
                DialogueOption("poor", "I don't think I can afford that, sorry.")
            )
        label("buy")
            exec { player, _ ->
                if (freeSlots(player) == 0 && amountInInventory(player, Items.COINS_995) != 60000) {
                    sendMessage(player, "You don't have enough inventory space.")
                } else if (removeItem(player, Item(Items.COINS_995, 60000))) {
                    addItem(player, Items.DWARVEN_HELMET_11200)
                    sendItemDialogue(player, Items.DWARVEN_HELMET_11200, "Rupert hands you a dwarven helmet.")
                }
            }
        label("poor")
            player("I don't think I can afford that, sorry.")
            npc(ChatAnim.HAPPY, "No problem! Come back and see me any time, old garters.")
    }
}

class MiazrqaDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val dq = vb(player, GrimTales.VB_DWARFQUEST)
            loadLabel(player, when {
                dq < 5 || stage(player) < GrimTales.STARTED && dq == 0 -> "rude"
                dq < 15 -> if (vb(player, GrimTales.VB_REASON) == 1) "reason" else "noise"
                dq < 20 -> if (getAttribute(player, ATTR_MIAZ_MID, false)) "mid" else "ladyship"
                dq < 25 -> if (GrimTales.owns(player, Items.MIAZRQAS_PENDANT_11197) && inInventory(player, Items.MIAZRQAS_PENDANT_11197)) "pendant" else "another"
                vb(player, GrimTales.VB_INFORMED) == 0 && winkinSeen(player) -> "cousins"
                else -> "thanks"
            })
        }
        label("rude")
            player("Hello there.")
            npc("Oh, hello.")
            player(ChatAnim.ASKING, "Who are you?")
            npc(ChatAnim.ANNOYED, "Who am I? Why, how impertinent! I am a princess and I will be spoken to like one. Now be off with you. I have no time for scruffy adventurers like yourself!")
            player("Uh...ok. Never mind then!")
        label("noise")
            player("Excuse me?")
            npc(ChatAnim.ANGRY, "You there! Young scrub! Was that you making all that noise back there? Well? Speak up now.")
            player(ChatAnim.HALF_GUILTY, "Noise? What noise? I didn't hear any noise.")
            npc(ChatAnim.ANNOYED, "Well I distinctly heard voices at least! In any case, keep away from my tower.")
            player(ChatAnim.ANNOYED, "You're not very nice, are you?")
            npc("I am a princess. I don't have to be nice.")
            player(ChatAnim.ASKING, "I thought princesses were usually kind and loving and graceful?")
            npc(ChatAnim.LAUGH, "Ha! This isn't a fairytale, you know. This is rea...well, it's life!")
            player("I see. Well I think I had better go then.")
            npc(ChatAnim.ANNOYED, "Yes, and stay away from my dwar...uh...tower!")
        label("reason")
            player("Pardon me...?")
            npc(ChatAnim.ANNOYED, "Yes? Please make it quick, I am waiting for someone.")
            player(ChatAnim.ASKING, "Oh, really? Who are you waiting for? Maybe I've met them?")
            npc("You think so? Ha! Although you'd most likely remember if you had met this person. If you must know, I am waiting for a relative of mine to arrive.")
            player("Oh, okay. Can I ask you something?")
            npc("I suppose so.")
            player("I notice you have a dwarf in the tower here. I was wondering why he is locked in there?")
            npc(ChatAnim.ANNOYED, "You are a nosy young person! Well, if you must know, he's in there because I have caught him for someone.")
            player(ChatAnim.ASKING, "Oh, who's that then?")
            npc("I am not at liberty to say. In any case, this dwarf was caught spying and snooping and that sort of thing is not taken lightly.")
            player("But he seems like a very nice person to me. A bit odd perhaps, but couldn't you let him go?")
            npc("No, I don't think so. I will be nicely rewarded for catching him.")
            player("Oh go on. Please?")
            npc(ChatAnim.HAPPY, "Hmm, well as you asked nicely. Ok then.")
            player(ChatAnim.AMAZED, "Really?")
            npc(ChatAnim.ANGRY, "No! Now please leave. You're annoying me!")
        label("ladyship")
            player("Pardon me, your ladyship.")
            npc(ChatAnim.HAPPY, "Ah! What nice manners. It's so hard to find decently mannered young people these days. My name is Princess Miazrqa.")
            player(ChatAnim.HALF_GUILTY, "Pleased to meet you, Princess Miarz... er... Mizaz... Miquipzi... Marzipan?")
            npc(ChatAnim.ANNOYED, "Miazrqa. With a silent Q.")
            goto("l-menu")
        label("l-menu")
            options(
                DialogueOption("l-name", "That's an unusual name. Where is it from?"),
                DialogueOption("l-dwarf", "I see there is an embarrassed-looking dwarf...", spokenText = "I see there is an embarrassed-looking dwarf in the tower there.")
            )
        label("l-name")
            npc("My birth certificate. Now. how can I be of help?")
            goto("l-menu")
        label("l-dwarf")
            npc("Yes, that's right. I'm waiting for him to be collected by someone.")
            exec { player, _ -> setAttribute(player, ATTR_MIAZ_MID, true) }
            goto("guess")
        label("guess")
            options(
                DialogueOption("g-wrong", "Your first-cousin, once removed?"),
                DialogueOption("g-wrong", "Your second-cousin, once removed?"),
                DialogueOption("g-wrong", "Your first-cousin, twice removed?"),
                DialogueOption("g-right", "Your second-cousin, twice removed?")
            )
        label("g-right")
            npc(ChatAnim.HAPPY, "Why, yes! That was a very clever guess indeed! She's actually a very powerful witch. Now allow me to reward you in some way as I am feeling generous.")
            npc("As I said, my cousin is a witch but she is also a lover of music. She has a lovely gramophone and she keeps a piano in her basement - why? I have no idea - but you may find it interesting to examine.")
            player(ChatAnim.ASKING, "What's so special about it? I've seen pianos all over the place.")
            npc("I don't really know. I know my cousin goes on about that piano a lot, but I've played on it many times and I can't figure out why she likes it so much.")
            player(ChatAnim.HALF_ROLLING_EYES, "I see. Thank you for that...er...useful knowledge.")
            goto("explain")
        label("g-wrong")
            npc(ChatAnim.ANNOYED, "No. You shouldn't guess answers like that. It's not very becoming. She is my second-cousin, twice removed and she is also a very powerful witch who could turn you into something nasty!")
            player(ChatAnim.HALF_GUILTY, "Gosh! Sorry, please continue.")
            goto("explain")
        label("mid")
            player("Please can you repeat that last bit? A flock of noisy birds flew overhead there and I couldn't hear you.")
            npc(ChatAnim.ANNOYED, "I see. How ghastly. Let me continue.")
            goto("explain")
        label("explain")
            npc("Now as I was saying, my second-cousin, twice-removed is coming to collect the dwarf. She will find out why he's been snooping around. She has most...persuasive methods.")
            player("Yes, that's actually why I came to speak with you. I was wondering if you couldn't let Rupert go? He's a nice fellow and I can't think he'd have done anything wrong.")
            npc(ChatAnim.LAUGH, "Ha! That won't matter to my cousin. She values her privacy above all else, you see.")
            player(ChatAnim.ASKING, "Surely there must be something that will change your mind? Is there anything you want?")
            npc(ChatAnim.HALF_THINKING, "Hmmm...well I suppose there is something you can do for me that might make me change my mind.")
            player("Ok, what's that?")
            npc(ChatAnim.SAD, "I was at my second-cousin's house just the other day when I suddenly dropped a very valuable pendant that I was wearing. The chain must have broken, you see.")
            player("Ok, go on.")
            npc(ChatAnim.SAD, "Well, no sooner had it touched the ground when all of a sudden a mouse ran out from a hole in the wall. It took my pendant in its teeth and disappeared back inside its hole.")
            npc(ChatAnim.SAD, "As I'm sure you will believe, I was most upset as the pendant was a gift from my mother. I simply must get it back somehow.")
            player(ChatAnim.ASKING, "So you would like me to find it for you?")
            npc(ChatAnim.HAPPY, "Oh, yes please! It means so much to me. If you are able to find the pendant for me, I will let your dwarf friend go.")
            player("Very well. I will find it for you.")
            exec { player, _ ->
                removeAttribute(player, ATTR_MIAZ_MID)
                set(player, GrimTales.VB_DWARFQUEST, 20)
            }
            goto("p-menu")
        label("another")
            player("I just have another question before I look for your pendant.")
            npc(ChatAnim.ANNOYED, "If you must, but you are wasting time.")
            goto("p-menu")
        label("p-menu")
            options(
                DialogueOption("p-house", "Where is your second-cousin's house?"),
                DialogueOption("p-look", "What does your pendant look like?"),
                DialogueOption("p-where", "Where are you the princess of exactly?"),
                DialogueOption("p-key", "I need a key for the house."),
                DialogueOption("p-off", "I should be off, I think.")
            )
        label("p-house")
            npc("It's not far to the west of here, in Taverley village. It has a beautiful long garden - you can't miss it!")
            player(ChatAnim.AMAZED, "Hey! I do know that house! I rescued some little kid's ball from there!")
            npc(ChatAnim.EXTREMELY_SHOCKED, "That was you? Oh, my cousin was absolutely furious when she found out about that! She went on about it for ages and even made her hair turn a quite ghastly green colour!")
            player(ChatAnim.HALF_GUILTY, "Oh dear.")
            npc("Well I suggest you be extra careful when you look for my pendant then.")
            goto("p-menu")
        label("p-look")
            npc(ChatAnim.HAPPY, "It's a lovely gold pendant.")
            player(ChatAnim.ASKING, "Is it particularly valuable?")
            npc("Only to me really. It's not worth much and isn't magical, but it has a lot of sentimental value. It was my mother's pendant. She gave it to me on my tenth birthday.")
            goto("p-menu")
        label("p-where")
            npc("I am the daughter of a great and powerful king. In a land far, far away.")
            player(ChatAnim.ASKING, "How far, exactly?")
            npc("Far, far.")
            player(ChatAnim.ASKING, "Oh. What's the place called?")
            npc("Asgarnia.")
            player(ChatAnim.HALF_THINKING, "Asgarnia? Aren't we in Asgarnia?")
            npc(ChatAnim.HALF_GUILTY, "Well...yes. I suppose, but that doesn't mean it's not far, far away from somewhere else.")
            player("Uh...I see.")
            npc(ChatAnim.HAPPY, "I am the great niece of King Vallance himself.")
            player("How impressive!")
            npc(ChatAnim.HAPPY, "Yes, it is, isn't it? Now was there anything else?")
            goto("p-menu")
        label("p-key")
            exec { player, _ -> if (GrimTales.owns(player, Items.DOOR_KEY_2409)) loadLabel(player, "p-haskey") }
            npc("Of course. You may have one of my spare keys.")
            exec { player, _ -> addItemOrDrop(player, Items.DOOR_KEY_2409) }
            player("Thanks very much.")
            goto("p-menu")
        label("p-haskey")
            npc(ChatAnim.ANNOYED, "Don't be silly. You have one already in your bag. Goodness me, how ever will you find my pendant with a memory like that?")
            player(ChatAnim.HALF_GUILTY, "Ah, yes. Sorry.")
            goto("p-menu")
        label("p-off")
            npc("Very well. Good luck with finding my pendant.")
        label("pendant")
            player(ChatAnim.HAPPY, "I found your pendant, Princess Miazrqa!")
            npc(ChatAnim.HAPPY, "Oh, how wonderful! I'm so grateful.")
            player(ChatAnim.HALF_WORRIED, "Umm, your second-cousin has some very strange...creatures she keeps.")
            npc(ChatAnim.HAPPY, "Oh yes. Those are her little darlings. I shudder to think what she might do if something were to happen to any of them.")
            player(ChatAnim.ASKING, "Uh... Really?")
            npc("Oh yes. Why, only last month one of them got out for a wander and some horrid farmer attacked it with his ear!")
            player(ChatAnim.ASKING, "With his ear?")
            npc(ChatAnim.HAPPY, "Indeed! Tried to choke the poor thing with it. Anyway, my cousin went into a frightful rage and turned that wretched farmer into one of his own chickens. We had a lovely roast meal that day. Happy memories...")
            player(ChatAnim.DISGUSTED, "I think I feel a little ill...")
            npc(ChatAnim.WORRIED, "Oh dear, I hope you're not coming down with something.")
            npc("Now, can I have the pendant please?")
            player(ChatAnim.ASKING, "Will you agree to let Rupert go free?")
            npc(ChatAnim.HAPPY, "Of course. The pendant means more to me than anything.")
            exec { player, npc ->
                if (removeItem(player, Items.MIAZRQAS_PENDANT_11197)) {
                    set(player, GrimTales.VB_DWARFQUEST, 25)
                    // after this talk has closed: started inside it, its closing took the scene's first line and left the player locked
                    runWorldTask { RupertFreedCutscene(player).start() }
                }
            }
        label("cousins")
            player("Princess Miazrqa, I found out what your cousin is up to.")
            npc(ChatAnim.ASKING, "Really? You know, I have always wondered. She's ever so secretive and never tells me anything. I was hoping she might tell me when I saw her next.")
            player(ChatAnim.ASKING, "So you didn't know that she kidnaps poor defenceless gnomes?")
            npc(ChatAnim.EXTREMELY_SHOCKED, "What?! Never! That's absolutely awful! How could she? Oh, that's just so...so...mean!")
            player("I thought so too.")
            npc(ChatAnim.ASKING, "It's quite hard to believe. Do you have any proof?")
            player("Yes. There is a gnome in her basement right now!")
            npc(ChatAnim.ANGRY, "How horrid! Well, when I see her I will tell her exactly what I think. Thank you for telling me all this, ${nm()}.")
            player("You know, Rupert - the dwarf here - is trying to put a stop to what is going on. I am sure he could use your help.")
            npc(ChatAnim.HAPPY, "Really? You may tell him that I will help him in any way I can.")
            exec { player, _ -> set(player, GrimTales.VB_INFORMED, 1) }
            player(ChatAnim.HAPPY, "Great! Thanks.")
        label("thanks")
            npc(ChatAnim.HAPPY, "Thanks again for finding my pendant. I felt so lost without it.")
            player("You're welcome. Goodbye.")
    }

    /** Winkin's cage in the witch's cellar is where the player learns what the cousin does with gnomes. */
    private fun winkinSeen(player: Player) = getAttribute(player, WinkinDialogue.ATTR_SEEN, false)
}

/** Any item used on Miazrqa. */
class MiazrqaItemDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Look what I've got!")
        npc(ChatAnim.DISGUSTED, "I'm pretty sure I don't want that.")
        player(ChatAnim.ANNOYED, "Well it's mine and you can't have it anyway. So there!")
    }
}

/** Miazrqa catches a player at her tower door, or one too clumsy to climb her wall unseen. */
class MiazrqaShoutDialogue(private val wall: Boolean) : DialogueLabeller() {
    override fun addConversation() {
        if (wall) {
            npc("Hey, what's that noise over there? Is someone there? Who's near my tower?")
            player(ChatAnim.HALF_GUILTY, "Uh...no...no, nothing to see here. It was just the...er...wind! Yes, the wind.")
            line("It looks like you will need a Thieving level of 58 to climb over this wall without being seen.")
        } else {
            line("This door appears to be securely locked.")
            npc(ChatAnim.ANNOYED, "Excuse me. You can't go in there.")
            player(ChatAnim.HALF_GUILTY, "Oh, sorry.")
        }
    }
}

/** Winkin, the gnome in the witch's cage. */
class WinkinDialogue : DialogueLabeller() {
    companion object { const val ATTR_SEEN = "/save:grimtales:winkin" }
    override fun addConversation() {
        exec { player, _ -> setAttribute(player, ATTR_SEEN, true) }
        player(ChatAnim.ASKING, "Why are you in that cage?")
        npc(ChatAnim.ANGRY, "That evil witch put me in here! She kidnapped me!")
        player(ChatAnim.WORRIED, "That's awful! Why did she do that?")
        npc(ChatAnim.ANGRY, "She wanted the secret of my ogleroots, so she did!")
        player(ChatAnim.HALF_THINKING, "Your ogleroots? I don't think I understand. What secret is that?")
        npc("Well now, I have perfected a spell that would grow an ogleroot to an enormous size.")
        player(ChatAnim.AMAZED, "That's amazing! But how do you move the ogleroot around if it's so big?")
        npc("You know, I had the very same problem so I came up with a simple solution. I used a spell I learned from a chap called Larry to shrink 'em down really small so that I could carry whole bags filled with 'em to the market place.")
        npc("Then when I got there, I would use the growing spell once more to make 'em huge and sell 'em for a tidy sum.")
        player(ChatAnim.ASKING, "That's amazing! So how does the witch fit in to all this?")
        npc("Well that old witch - she's a sly one, I tell you. She found out about my spell and kidnapped me along with my bag of ogleroots.")
        npc(ChatAnim.ANGRY, "She wants the secret of the spell but I ain't talking! No sir! So she's been feeding my mini-ogleroots to those ugly...things over there.")
        player(ChatAnim.ASKING, "So she hasn't found out the spell yet?")
        npc("Not yet, no. And I still ain't telling her. But from what I gather, she's started to use them ogleroots in some of her potions for something. I don't know what, though.")
        player("I see. Can I get you out of there somehow?")
        npc("No, it's ok. I want to keep an eye on what the witch is up to down here with these odd creatures.")
        player(ChatAnim.WORRIED, "So, will you be alright?")
        npc(ChatAnim.HAPPY, "Yes, I'll be fine for now. Good luck with your tasks!")
    }
}
