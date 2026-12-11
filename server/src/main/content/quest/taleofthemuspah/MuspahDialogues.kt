package content.quest.taleofthemuspah

import content.data.Quests
import content.quest.taleofthemuspah.TaleOfTheMuspah.Companion as Q
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items

/** The Tale of the Muspah's talk, from the 2009 transcript. Labels follow its sections. */
private fun trials(p: Player) = isQuestComplete(p, Quests.THE_FREMENNIK_TRIALS)
private fun fremName(p: Player): String = getAttribute(p, "fremennikname", p.username)
private fun outerlander(p: Player) = if (trials(p)) fremName(p) else "outerlander"
private fun seen(p: Player, flag: String) = getAttribute(p, "/save:muspah:$flag", false)
private fun see(p: Player, flag: String) = setAttribute(p, "/save:muspah:$flag", true)

class ErjolfDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = Q.stage(player)
            loadLabel(player, when {
                s == 0 -> if (seen(player, "declined")) "again" else "start"
                s == Q.FOLLOWED -> "water"
                s == Q.TAUGHT -> "menu"
                s == Q.MELTED -> "monster"
                s == Q.FROZEN_SEEN -> "not-found"
                s < Q.ALI_TAUGHT -> "back"
                s == Q.ALI_TAUGHT -> "waking"
                s < Q.AWAKE -> "getting-on"
                s == Q.JHALLAN -> "advice"
                s < Q.JHALLAN -> "fled"
                s == Q.CANOE_ADVICE -> "canoe"
                s == Q.CANOE_SHOWN -> "canoe-reminder"
                s < Q.HIBERNATING -> "nice-canoe"
                s == Q.HIBERNATING -> "trophy"
                else -> "post"
            })
        }

        label("start")
            npc(ChatAnim.HAPPY, "Incredible! This'll show them!")
            player("Hello?")
            npc("Oh! Hello there.")
            player("You seem rather excited about something.")
            npc("Who, me? No, I'm not excited about anything. I certainly haven't found anything amazing inside the caves here.")
            player("You won't mind if I have a look inside the cave, then.")
            npc("Just you hold on a minute. I know what you adventurers are like, you'll wander in there and decide that anything you find is yours to take.")
            goto("offer")

        label("again")
            player("Hello again, weird-secret-cave-boy.")
            npc("My name is Erjolf, you know.")
            player("Okay. Hey, Erjolf...")
            goto("offer")

        label("offer")
            options(
                DialogueOption("accept", "I thought there was nothing in the caves to get excited about."),
                DialogueOption("not-now", "Not right now.", skipPlayer = true),
                title = "Start The Tale of the Muspah?"
            )
        label("not-now")
            exec { _, _ -> }
        label("accept")
            exec { player, _ -> if (!Q.meetsLevels(player)) loadLabel(player, "unable") }
            npc("Alright, ${if (player!!.isMale) "grandpa" else "grandma"}, you caught me out! If you promise to keep it a secret, I'll show you what I've found.")
            options(
                DialogueOption("secret", "Okay, your secret is safe with me."),
                DialogueOption("no-secrets", "No thanks, I don't like secrets."),
                title = "What would you like to say?"
            )
        label("unable")
            line("You do not meet the requirements to start : 'The Tale of the Muspah'.")
        label("secret")
            npc(ChatAnim.HAPPY, "Great! Then follow me into the caves to see something amazing!")
            exec { player, _ ->
                player.questRepository.getQuest(Quests.THE_TALE_OF_THE_MUSPAH).start(player)
                MuspahCave.enter(player, follow = true)
            }
        label("no-secrets")
            npc(ChatAnim.ANGRY, "Then, in the name of the Fremennik people, I shall not let you enter the cave!")
            player(ChatAnim.THINKING, "(I wonder what he's hiding down there?)")
            npc("Well, you can carry on wondering.")
            exec { player, _ -> see(player, "declined") }

        label("water")
            npc("See the ice there, in the middle of the pool? There's something in there. Earlier, when the ice was clearer, I could see spikes. Perhaps it's some long-lost armour! Whatever it is, this could be just what I need to get me through the Fremennik Trials!")
            exec { player, _ -> if (trials(player)) loadLabel(player, "water-trials") }
            player(ChatAnim.ASKING, "The Fremennik Trials?")
            npc("Of course...you're an outerlander. You wouldn't know about these things.")
            player(ChatAnim.ASKING, "What things?")
            npc("No, I really can't say.")
            player("Hey! I promised to keep your secret before, surely you can trust me with this.")
            npc("Outerlander, I shouldn't even be talking to you.")
            npc("So I'm certainly not going to tell you all about the Fremennik rite of passage.")
            player("Ah! so the Trials are a set of tasks you must complete to prove you're an adult?")
            npc("Oh! No...well...yes...but it's not for outerlanders to know about!")
            npc(ChatAnim.ANGRY, "Tricking me with your...your clever words! Bah!")
            goto("menu")
        label("water-trials")
            npc("You'd know all about that, wouldn't you, ${fremName(player!!)}?")
            player(ChatAnim.ASKING, "You've heard of me?")
            npc(ChatAnim.HAPPY, "We've all heard of the outerlander who passed the Trials, and here you are! Adventuring with ${fremName(player!!)} - what a day!")
            goto("menu")

        label("menu")
            options(
                DialogueOption("why-ice", "Why are you excited about the ice?"),
                DialogueOption("trials", "Tell me more about your Trials.") { p, _ -> Q.stage(p) == Q.FOLLOWED && !seen(p, "trials") },
                DialogueOption("help", "Perhaps I can help with your Trials.") { p, _ -> Q.stage(p) == Q.FOLLOWED && seen(p, "trials") },
                DialogueOption("tools", "I need some tools to melt the ice.") { p, _ -> Q.stage(p) == Q.TAUGHT },
                DialogueOption("remind", "Can you remind me how to melt the ice?") { p, _ -> Q.stage(p) == Q.TAUGHT },
                DialogueOption("never", "Never mind."),
                title = "What would you like to say?"
            )
        label("why-ice")
            npc("There's something in there, I caught a glimpse of it earlier, before the ice frosted over. I'm sure I saw spikes, it was like a fearsome piece of armour.")
            player(ChatAnim.ASKING, "Why is that important to you?")
            npc("If I can find something that impresses the Council then I'll pass the Trials and become a man!")
            goto("menu")
        label("trials")
            npc("I'm proving my worth to my kinsfolk. The Fremennik Trials! Once completed, I will have come of age. I'm having some trouble with some of the tasks, though. I was set a maze task yesterday.")
            npc("I spent all day in there and still couldn't find the way out. I never did have a good sense of direction. I'm sure that if I can get whatever's in the ice it would help me prove my worth.")
            npc("Perhaps it won't even matter that I'm having trouble with Swensen's maze!")
            exec { player, _ -> see(player, "trials"); loadLabel(player, "menu") }
        label("help")
            npc("You know, I was hoping you would say that. Not that I couldn't do it on my own, you know. It's just that I can see you want to help so much.")
            player("Er...well, if you'd rather-")
            npc("No! It's settled. You'll help me.")
            player(ChatAnim.ASKING, "Okay, what do I need to do?")
            npc("We need to somehow melt the ice in the middle of the pool. I've had a think about it, and I've come up with a way! I'll show you when you're ready.")
            options(
                DialogueOption("why-ice", "Why are you excited about the ice"),
                DialogueOption("ready", "I'm ready to learn how to melt the ice."),
                DialogueOption("never", "Never mind."),
                title = "What would you like to say?"
            )
        label("ready")
            npc("Great! Now listen carefully...")
            goto("plan")
        label("remind")
            npc("Sure! Now listen carefully...")
            goto("plan")
        label("plan")
            npc("We're going to melt the ice in the middle of the pool using an old Fremennik tradition...making boats and setting fire to them! We won't need full-sized boats, of course, a simple raft will do.")
            npc("Then we can light them, and set them in the pool so they drift out to the ice in the middle!")
            player(ChatAnim.ASKING, "You want me to build rafts then set them on fire and launch them?")
            npc(ChatAnim.HAPPY, "Got it in one!")
            npc("First I'll show you how to build a raft.")
            npc("Take a piece of driftwood from one of these piles to make a fire raft.")
            npc("Watch carefully how I make them. I just take this knife... ...and use it with some driftwood, like this...")
            npc("...and you get a fire raft! Now to launch it. You need a tinderbox to do this.")
            exec { player, npc -> MuspahCave.demoRaft(player, npc) }
            npc("There she goes! We just need to figure out how to get the rafts to the ice in the middle. Let's look around the cave.")
            npc("So, here's the ice in the middle of the pool with water flowing around it. If you watch the ice falling in to the pool you can see how the water is flowing.")
            npc("There are four streams around the pool. You can block or clear some streams to adjust the flow.")
            npc("This is the north stream. Water flows into the pool from here. This is the only stream that feeds the pool.")
            npc("This is the west stream. Water flows out of the pool, as long as the stream is unblocked. If it is unblocked then nearby fire rafts will move towards it.")
            npc("This is the south stream. Water flows out of the pool here, just like the west stream.")
            npc("This is the east stream. Guess what? It's just like the west and south streams. Water flows out of it!")
            npc("Here's one last tip for you... I can't work out how to melt all the ice, but... If you launch several fire rafts at once, they'll come to rest against each other.")
            npc("That means you'll be able to melt pieces of ice which look difficult to reach by launching several rafts at once.")
            npc("Well, hop to it then! Make some rafts, change the current, and melt the ice.")
            exec { player, _ -> Q.setStage(player, Q.TAUGHT) }
        label("tools")
            exec { player, _ ->
                val missing = listOf(Items.KNIFE_946, Items.SPADE_952, Items.TINDERBOX_590).filter { !inInventory(player, it) }
                if (missing.isEmpty()) loadLabel(player, "have-tools") else missing.forEach { addItemOrDrop(player, it) }
            }
            npc("There you go, now you have all you need to start melting the ice.")
            player(ChatAnim.HAPPY, "Thanks!")
        label("have-tools")
            npc("Actually, you seem to have all the tools you need for melting the ice already.")
        label("never")
            player("Never mind.")

        label("monster")
            npc(ChatAnim.AMAZED, "Oh, it isn't a piece of armour at all!")
            player("A frozen monster...")
            npc(ChatAnim.THINKING, "I wonder how it got in there.")
            player("Perhaps it got trapped in an avalanche.")
            npc("But...something's not right.")
            npc("The ice closest to it hasn't melted, not even a bit. Is it some kind of magic?")
            npc("And I don't think I've ever heard of a creature like this before. Not even in stories!")
            player(ChatAnim.ASKING, "So...you leave it alone and get on with the Trials?")
            npc("Not a chance! If I could get some kind of trophy from it, that'd impress everyone!")
            npc(ChatAnim.HAPPY, "The whole Council would vote in my favour, I'd pass the Trials straight away!")
            goto("monster-menu")
        label("monster-menu")
            options(
                DialogueOption("make-of", "What do you make of the creature in the ice?"),
                DialogueOption("now-what", "What should we do now?"),
                DialogueOption("never", "Never mind."),
                title = "What would you like to say?"
            )
        label("make-of")
            npc("Well, I'm a bit disappointed that it's not some flashy armour. But at least it's impressive!")
            npc("If I can just get a trophy from it... but...")
            npc("It's odd that there's still ice around the creature. Perhaps we need some specialist help here.")
            exec { player, _ -> loadLabel(player, if (Q.stage(player) >= Q.DESCRIBED) "back-menu" else "monster-menu") }
        label("now-what")
            npc("Hey, I know who we can ask about the frozen creature.")
            npc("A natural historian from a museum is in the area, looking for yetis.")
            npc(ChatAnim.THINKING, "Now, where did I see him last...")
            npc("Oh, yes! Up at the Trollweiss Hunter Area! Apparently he's trying to research yetis for the museum in Varrock.")
            npc("I doubt he's having much luck, though: no one will help him find them because he's an outerlander!")
            player(ChatAnim.ASKING, "So I should go to the Trollweiss Hunter Area and speak to this natural historian?")
            npc("Yes. I'd go, but I must stay here and guard the cave. I don't want anyone else getting my trophy!")
            player("I guess I'll be going to find the natural historian on my own, then.")
            npc("Before you go to find the natural historian, take a good look at the creature.")
            npc("You'll need to describe it to him so he can tell us more about it.")
            exec { player, _ -> Q.setStage(player, Q.FROZEN_SEEN) }
            options(
                DialogueOption("look", "Yes, look at the creature.", skipPlayer = true),
                DialogueOption("later", "No, I'll look later.", skipPlayer = true),
                title = "Do you want to look at the creature?"
            )
        label("look")
            line("You study the creature, trying to remember every detail.")
        label("later")
            exec { _, _ -> }
        label("not-found")
            npc("You're back! What did the natural historian say about the creature?")
            player("Oh, I haven't found him yet.")
            npc("Well, take a good look at the creature, remember it well so that you can describe it to the natural historian.")
            player("Okay, thank you.")

        label("back")
            npc("You're back! What did the natural historian say about the creature?")
            player("It was most curious. He's never heard of the creature in real life before, but he did say it's similar to a statue they've heard about in the Kharidian Desert.")
            npc("Perhaps it would be helpful to visit the statue to see if you can learn more.")
            player("Of course. I'll have a good look near the Desert Mining Camp.")
            npc("Okay, thank you. And take a spade with you; sandstorms may have covered the statue, so there may be some digging to do.")
            goto("back-menu")
        label("back-menu")
            options(
                DialogueOption("make-of", "What do you make of the creature in the ice?"),
                DialogueOption("desert", "What should we do now?"),
                DialogueOption("never", "Never mind."),
                title = "What would you like to say?"
            )
        label("desert")
            npc("You should go to the Kharidian Desert to find the statue the natural historian told you about.")
            player(ChatAnim.ASKING, "And what will you do?")
            npc("I'll stay here to keep an eye on the creature, of course. I don't want anyone else to find it before I get my trophy.")

        label("waking")
            npc("You're back! What did the natural historian say about the creature?")
            player("It was most curious. The natural historian said the creature was a myth, and couldn't really exist.")
            npc("Of course it exists, it's right here! What else did you find out?")
            player("I met Ali the Wise in the desert. He told me even more...")
            line("You repeat to Erjolf everything that Ali the Wise told you.")
            npc(ChatAnim.AMAZED, "By the gods! So what we have here is a mythical creature? With a trophy from that I'll pass my Trials, for sure.")
            player("Doesn't it bother you? Not knowing how it came to be here, I mean.")
            npc("Oh, it'll be something to do with those powerful mages you mentioned. Don't worry about that, I don't!")
            player("Err...if you're sure.")
            npc("Now, you said Ali told you how to thaw the creature? I've managed to build a small bridge out to it.")
            player("Yes. I can bore gemstones in to the ice and then enchant them.")
            npc("Hmmm...I'm not much of a magic user, so I can't help you there. Looks like another job for you. Hop to it!")
            player(ChatAnim.LAUGH, "Ha! You're becoming quite bossy, aren't you?")
            npc("Yes, I'm practising in case I become the Chieftain one day.")
            exec { player, _ -> Q.setStage(player, Q.BRIDGE); MuspahCave.rebuild(player) }

        label("getting-on")
            npc("How are you getting on with thawing out the creature?")
            player("I'm still working on it.")
            npc("Good stuff. Please hurry, though, there's a bitter chill in here.")

        label("fled")
            player(ChatAnim.ASKING, "What are you doing out here?")
            npc(ChatAnim.SCARED, "Is it gone yet? The monster? Only...")
            player(ChatAnim.ASKING, "What?")
            npc("I really need a trophy from it to help me pass my trials.")
            player("I'll see what I can do.")

        label("advice")
            player("Hey, Erjolf?")
            npc(ChatAnim.SCARED, "Is it gone yet? The monster? Only...I really need a trophy from it.")
            player("Listen, I need to find some way of travelling round the coast.")
            npc("The mountains are really steep and slippy, you'll fall for sure!")
            player(ChatAnim.ASKING, "Then how about travelling by water?")
            npc("Well, I don't have a boat, but you could always make a canoe.")
            npc("You did a good job making those fire rafts, a canoe should be no problem.")
            player(ChatAnim.ASKING, "Any idea where I can find a log to make one?")
            npc("Yes, I keep my eyes open, not like you oldies!")
            npc("Meet me on the west coast on the Trollweiss Hunter Area, near where all the land all turns to snow. And bring a hatchet with you!")
            exec { player, _ -> Q.setStage(player, Q.CANOE_ADVICE) }
            player("I had better go and find Erjolf.")

        label("canoe")
            player("Hi again.")
            npc(ChatAnim.HAPPY, "Ha! I got here much faster than you. I've been waiting ages!")
            player("You seem a bit out of breath to be honest.")
            npc("No, I'm not! I didn't run here really fast just to beat you.")
            player("Anyway, I'm more interested in making a canoe.")
            npc("You should use the great big log over there.")
            player("Okay, I'll get to work.")
            npc("Yes, and don't forget about my trophy!")
            exec { player, _ -> Q.setStage(player, Q.CANOE_SHOWN) }
        label("canoe-reminder")
            npc("You should use the great big log over there.")
            player("Okay, I'll get to work.")
            npc("Yes, and don't forget about my trophy!")
        label("nice-canoe")
            npc("Nice canoe! I knew you'd do a good job. I'd have made a better one though.")
            player("I'm sure you would.")
            npc("Anyway, how are you doing at getting me a trophy?")
            player("I'm still working on it.")

        label("trophy")
            player("Still hanging around here?")
            npc("If you think I'm going home without a trophy, then you're wrong.")
            player("It just so happens I have something for you here.")
            npc(ChatAnim.HAPPY, "Really? You're great!")
            exec { player, _ ->
                if (!removeItem(player, MuspahIds.MUSPAH_TAIL)) { loadLabel(player, "no-tail"); return@exec }
                sendMessage(player, "You give Erjolf the Muspah's tail.")
                player.questRepository.getQuest(Quests.THE_TALE_OF_THE_MUSPAH).finish(player)
            }
        label("no-tail")
            player("Oh, I seem to have left it somewhere.")

        label("post")
            player(ChatAnim.ASKING, "So, do you think the Muspah's tail is a good enough trophy?")
            npc(ChatAnim.HAPPY, "It's the best! I can't wait to show this off, I'll pass the Fremennik Trials, for sure!")
            player("Glad I could help.")
            npc("Oh, yeah, about that...")
            npc("It'd probably be best to keep this on the quiet, yeah? Otherwise I might not get all the credit I deserve.")
            player(ChatAnim.ASKING, "You want me to lie about helping you?")
            npc("No, no, not at all! Just...don't mention it to anyone.")
            player("I'm making no promises.")
            npc("Fair enough. I thought it might be a bit much to ask. Well, see you around!")
            player("Bye.")
    }
}

/** Erjolf's word as the last pillar of ice melts. */
fun erjolfMelted(player: Player) = "Well done, ${outerlander(player)}! You've melted the ice! Come and speak to me when you have a moment."

class NaturalHistorianDialogue : DialogueLabeller() {
    private val answers = intArrayOf(3, 2, 1, 2, 2, 1) // yellow, four arms, no legs, spikes, spiky tail, pincers

    override fun addConversation() {
        exec { player, _ ->
            val s = Q.stage(player)
            loadLabel(player, when {
                s >= Q.COMPLETE -> if (seen(player, "lamp")) "post" else "reward"
                s >= Q.DESCRIBED -> "described"
                s == Q.FROZEN_SEEN && seen(player, "wrong") -> "again"
                else -> "hello"
            })
        }

        label("hello")
            player("Hello.")
            npc(ChatAnim.HAPPY, "Ah ha!")
            npc(ChatAnim.ASKING, "Oh...you're not a yeti...are you?")
            goto("menu")
        label("menu")
            options(
                DialogueOption("identify", "Are you any good at identifying creatures?") { p, _ -> Q.stage(p) == Q.FROZEN_SEEN && seen(p, "asked-historian") },
                DialogueOption("yeti", "Don't you know what a yeti looks like?"),
                DialogueOption("doing", "What are you doing here?"),
                DialogueOption("never", "Never mind."),
                title = "What would you like to say?"
            )
        label("yeti")
            npc("Of course I know. Great big thing. Covered in white fur. A hunched posture, generally. Quite a roar on it.")
            npc("It's just that I'm keeping an open mind at the moment.")
            player(ChatAnim.ASKING, "Why's that?")
            npc("Well, I've been out here so long and I've never seen so much as a yeti track, never mind the actual creature itself.")
            npc("I'm starting to wonder if people are just imagining them.")
            npc("You know, someone spots a kebbit in the distance at sundown, but the shadow makes it look much bigger...")
            npc("The next thing you know, they've got yeti rumours rippling out across the whole continent.")
            exec { player, _ -> see(player, "asked-historian"); loadLabel(player, "menu") }
        label("doing")
            npc("I'm doing valuable research work for the Varrock Museum.")
            exec { player, _ -> see(player, "asked-historian") }
            goto("doing-menu")
        label("doing-menu")
            options(
                DialogueOption("far", "You're quite far from home, aren't you?"),
                DialogueOption("research", "What exactly are you researching?"),
                DialogueOption("menu", "[Talk about something else.]", skipPlayer = true),
                DialogueOption("never", "Never mind."),
                title = "What would you like to say?"
            )
        label("far")
            npc("Oh, yes. For me, this is where the real museum is!")
            npc("Not stuffed away in echoing galleries or writing exhibit cards in an ill-lit cupboard.")
            goto("doing-menu")
        label("research")
            npc("I'm trying to find out about yetis for the Varrock Museum.")
            npc("There's a whole exhibit there dedicated to natural history.")
            player(ChatAnim.ASKING, "So you're trying to make a yeti exhibit?")
            npc("Yes, the displays in the museum are most impressive, you know.")
            npc("Instead of just reading about different creatures they have moving models of them, so you really get an idea of what the animals are like.")
            player(ChatAnim.HAPPY, "Sounds fun!")
            npc("Oh, yes. You should definitely visit the Varrock Museum!")
            goto("doing-menu")
        label("never")
            player("Never mind.")

        label("identify")
            npc("I am rather good. Why do you ask?")
            player("It's because of a curious creature I've found, I'm trying to find out what it is.")
            npc("Oh, I'm sure I can help you.")
            npc("Now, I'll ask you questions about the creature, you tell me the answers, and let's see if we can figure out what it is.")
            options(
                DialogueOption("start", "Okay, I can start describing it now."),
                DialogueOption("remind", "I need to remind myself what it looks like first."),
                title = "What would you like to say?"
            )
        label("again")
            player("Hello again.")
            npc("Oh! You were telling me about that creature you found in the ice. Would you like to try describing it to me again?")
            options(
                DialogueOption("start", "Okay, I can start describing it now."),
                DialogueOption("remind", "I need to remind myself what it looks like first."),
                title = "What would you like to say?"
            )
        label("remind")
            npc("Okay, pop back when you're ready.")
        label("start")
            npc("Then let's get started!")
            line("You start to describe the creature to the natural historian.")
            exec { player, _ -> setAttribute(player, "muspah:wrong-answer", false) }
            npc("To start with, what colour is the creature?")
            options(
                DialogueOption("c1", "It's blue."), DialogueOption("c2", "It's red."), DialogueOption("c3", "It's yellow."),
                DialogueOption("later", "I'll come back later."), title = "What would you like to say?"
            )
        for (i in 1..3) label("c$i") { exec { p, _ -> answer(p, 0, i); loadLabel(p, "arms") } }
        label("arms")
            npc("Okay, and how many arms does it have?")
            options(
                DialogueOption("a1", "It has two arms."), DialogueOption("a2", "It has four arms."), DialogueOption("a3", "It has six arms."),
                DialogueOption("later", "I'll come back later."), title = "What would you like to say?"
            )
        for (i in 1..3) label("a$i") { exec { p, _ -> answer(p, 1, i); loadLabel(p, "legs") } }
        label("legs")
            npc("Okay, now how many legs does it have?")
            options(
                DialogueOption("l1", "It has no legs, like a snail."), DialogueOption("l2", "It has four legs, like a mammal."),
                DialogueOption("l3", "It has eight legs, like a spider."), DialogueOption("later", "I'll come back later."),
                title = "What would you like to say?"
            )
        for (i in 1..3) label("l$i") { exec { p, _ -> answer(p, 2, i); loadLabel(p, "head") } }
        label("head")
            npc("Tell me about its head.")
            options(
                DialogueOption("h1", "It has a smooth skull."), DialogueOption("h2", "It has spikes, which run down its spine."),
                DialogueOption("h3", "It has unkempt hair flowing down its back.", spokenText = "It has unkempt hair flowing down its head."),
                DialogueOption("later", "I'll come back later."), title = "What would you like to say?"
            )
        for (i in 1..3) label("h$i") { exec { p, _ -> answer(p, 3, i); loadLabel(p, "tail") } }
        label("tail")
            npc("Now could you describe its tail, please?")
            options(
                DialogueOption("t1", "It's like a scorpion's stinging tail."), DialogueOption("t2", "It has a spiky tail, with vicious spines."),
                DialogueOption("t3", "It's a bit like a fish tail."), DialogueOption("later", "I'll come back later."),
                title = "What would you like to say?"
            )
        for (i in 1..3) label("t$i") { exec { p, _ -> answer(p, 4, i); loadLabel(p, "hands") } }
        label("hands")
            npc("We're nearly there, just one more question. Tell me what its hands are like please.")
            options(
                DialogueOption("n1", "It has pincers, like a crab."), DialogueOption("n2", "It has three big fingers on each hand."),
                DialogueOption("n3", "It has webbed skin between its talons."), DialogueOption("later", "I'll come back later."),
                title = "What would you like to say?"
            )
        for (i in 1..3) label("n$i") { exec { p, _ -> answer(p, 5, i); loadLabel(p, if (getAttribute(p, "muspah:wrong-answer", false)) "wrong" else "right") } }
        label("later")
            npc("Okay, we'll try again when you're ready.")
        label("wrong")
            exec { player, _ -> see(player, "wrong") }
            npc(ChatAnim.SAD, "Oh dear, that doesn't sound right at all. I don't think I've ever heard of anything like that.")
            player("I must have made a mistake.")
            npc(ChatAnim.ASKING, "Would you like to have another go now?")
            options(
                DialogueOption("start", "Yes, I'll try to describe it again."),
                DialogueOption("remind", "No, I need to remind myself what it looks like first."),
                title = "What would you like to say?"
            )
        label("right")
            exec { player, _ -> Q.setStage(player, Q.DESCRIBED) }
            npc(ChatAnim.AMAZED, "Oh my! Well that sounds like... But it can't be...")
            goto("what")
        label("what")
            player(ChatAnim.ASKING, "What is the creature I described?")
            npc("I must say, the creature you've described to me is most puzzling.")
            player(ChatAnim.ASKING, "Can you tell me what it is, then?")
            npc("I can try, but I'm afraid it's as much of a mystery to me as it is to you.")
            player(ChatAnim.ASKING, "What do you mean?")
            npc("Well, this is a mythical creature. Just consider the way it's built, nothing like that could really exist.")
            npc("I've never heard of a real creature such as this, it's the kind of being you'd find in folk tales.")
            goto("after")
        label("after")
            options(
                DialogueOption("what", "What is the creature I described?"),
                DialogueOption("find-out", "Where can I find out more about this creature?"),
                DialogueOption("statue", "Where is the statue you talked about?") { p, _ -> seen(p, "teletab") },
                DialogueOption("never", "Never mind."),
                title = "What would you like to say?"
            )
        label("find-out")
            exec { player, _ -> if (seen(player, "teletab")) loadLabel(player, "find-out-again") }
            npc("I'm unable to say, I doubt any natural historian can help you.")
            npc("I do have one piece of information which may help, though.")
            npc("On my field trips I hear many reports of interesting finds. One such report was of a statue found in the Kharidian Desert which had a remarkable similarity to the creature you've described to me.")
            player(ChatAnim.ASKING, "A statue in the desert? Whereabouts?")
            npc("That's just it, other people went looking for it, but never found it. The rumour said it was east of the Desert Mining Camp.")
            npc("If you could find the statue, perhaps you'll be able to learn more about the creature. If you let me know where it is, I have a small reward I can give you for your effort.")
            player("It's certainly worth a go. The desert is a fair distance off, though.")
            npc("I can help you get some of the way there at least. Here's a teletab which will take you to Lumbridge. You can use it regardless of your Magic level.")
            exec { player, _ -> see(player, "teletab"); addItemOrDrop(player, Items.LUMBRIDGE_TELEPORT_8008) }
            item(Item(Items.LUMBRIDGE_TELEPORT_8008), "The natural historian gives you a Lumbridge teletab.")
            player(ChatAnim.HAPPY, "Thanks!")
        label("find-out-again")
            npc("I'm unable to say, I doubt any natural historian can help I do have one piece of information which may help, though. On my field trips I hear many reports of interesting finds.")
            npc("One such report was of a statue found in the Kharidian Desert which had a remarkable similarity to the creature you've described to me.")
            player(ChatAnim.ASKING, "A statue in the desert? Whereabouts?")
            goto("statue-location")
        label("statue")
            goto("statue-location")
        label("statue-location")
            npc("That's just it, other people went looking for it, but never found it. The rumour said it was east of the Desert Mining Camp. If you could find the statue, perhaps you'll be able to learn more about the creature.")
            npc("If you let me know where it is, I have a small reward I can give you for your effort.")
            player("It's certainly worth a go. The desert is a fair distance off, though.")
            npc("If you use the teletab I gave you, that will take you as far as Lumbridge, at least.")
            options(
                DialogueOption("lost", "I've lost the teletab you gave me."),
                DialogueOption("use", "Okay, I'll use the teletab you gave me."),
                title = "What would you like to say?"
            )
        label("lost")
            npc(ChatAnim.SAD, "Oh dear. And that was my last one, too.")
            npc("Well, I suppose you'll be travelling to the desert on the shoe express, then!")
        label("use")
            exec { _, _ -> }
        label("described")
            goto("after")

        label("reward")
            player("Hello, I've come to claim a reward.")
            npc(ChatAnim.HAPPY, "How wonderful. And what is this reward for?")
            player("I've managed to locate the statue of the Muspah.")
            npc("Of course! The mysterious desert statue. Now, if you could just pinpoint its location on my map for me...")
            line("You mark the location of the Muspah statue on the historian's map.")
            npc("That's wonderful, now we'll be able to study it when the opportunity arises.")
            npc("As promised, here's a token of our thanks!")
            line("The historian carefully hands you an antique lamp.")
            exec { player, _ -> MuspahListeners.historianLamp(player) }
        label("post")
            npc("How splendid to see you again. I can't wait to study the statue you found in the desert.")
            player(ChatAnim.ASKING, "Are you still looking for yetis?")
            npc("Yes, but I think I'll have to give up here. I'm sure the locals could help, but they won't even talk to me.")
            npc("They just mutter about some kind of trials, then set me a bunch of impossible tasks!")
            player("Perhaps you'll have better luck with the desert statue.")
            npc("I do hope so.")
    }

    private fun answer(player: Player, question: Int, choice: Int) {
        if (answers[question] != choice) setAttribute(player, "muspah:wrong-answer", true)
    }
}

class AliTheWiseDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            val s = Q.stage(player)
            loadLabel(player, when {
                s >= Q.COMPLETE && npc.id == MuspahIds.ALI_THE_WISE_NARDAH && !seen(player, "ali-told") -> "post"
                s >= Q.STATUE -> "greet"
                else -> "before"
            })
        }

        label("before")
            npc("They call me Ali the Wise, and I explore the desert in my eternal quest for knowledge.")
        label("greet")
            npc("That's just what I'm looking for. Is the statue not splendid?")
            goto("menu")
        label("menu")
            options(
                DialogueOption("who", "Who are you?"),
                DialogueOption("why", "Why are you interested in the statue?") { p, _ -> Q.stage(p) < Q.AWAKE },
                DialogueOption("found", "I've found a creature just like this statue.") { p, _ -> Q.stage(p) < Q.AWAKE && !seen(p, "ali-1") },
                DialogueOption("myth", "Why do you think the creature I've found is a myth?") { p, _ -> Q.stage(p) < Q.AWAKE && seen(p, "ali-1") && !seen(p, "ali-2") },
                DialogueOption("how", "If the Muspah is a myth, how could I have found it?") { p, _ -> Q.stage(p) < Q.AWAKE && seen(p, "ali-2") && !seen(p, "ali-3") },
                DialogueOption("clear", "How can I clear the ice from around the Muspah?") { p, _ -> Q.stage(p) < Q.AWAKE && seen(p, "ali-3") },
                DialogueOption("cave", "Can you help me get back to the Muspah cave?", spokenText = "Can you help me get back to the Muspah's cave?") { p, _ -> Q.stage(p) in Q.ALI_TAUGHT until Q.AWAKE },
                DialogueOption("now", "What will you do now?") { p, _ -> Q.stage(p) >= Q.AWAKE },
                DialogueOption("cleared", "I cleared the ice from around the Muspah!") { p, _ -> Q.stage(p) == Q.AWAKE },
                DialogueOption("not-what", "The Muspah! It's not what it appeared to be!", spokenText = "The Muspah isn't what it appeared to be!") { p, _ -> Q.stage(p) >= Q.JHALLAN },
                DialogueOption("never", "Never mind."),
                title = "What would you like to say?"
            )
        label("who")
            npc("They call me Ali the Wise, and I explore the desert in my eternal quest for knowledge.")
            player(ChatAnim.ASKING, "And this statue is knowledge?")
            npc("Indeed, from my cursory glance I can see that it is incredibly old...")
            npc("Perhaps it can tell us something about the beings who created the statue.")
            goto("menu")
        label("why")
            npc("I heard a rumour about it and, inquisitive as I am, I came searching for it.")
            player("You came along at just the right time then, I've only just dug it out of the sand.")
            npc("That would explain why I haven't found it before, even though I've passed this way many times.")
            npc("The sand storms in this area are particularly bad. It may have been covered and uncovered thousands of times over the years.")
            npc(ChatAnim.HAPPY, "And look what I've missed out on - such magnificence! Such tremendous masonry!")
            player(ChatAnim.ASKING, "You're really pleased with the statue, aren't you?")
            npc("I shall study it without delay!")
            goto("menu")
        label("found")
            npc(ChatAnim.AMAZED, "Hold there, adventurer! That cannot be!")
            npc("Do you mean to tell me that you have found such a creature in the flesh?")
            player("Well, it's a rather strange story. My Fremennik ally, Erjolf, found the body entombed in ice, but I can't seem to melt all the ice around it.")
            player("Then I asked a natural historian about the creature.")
            npc("Very interesting, please continue.")
            player("Well, he said he had heard a rumour about this statue, too, and when I described my creature to him, he realised that this must be a statue of the very same monster.")
            player("So I've come here to find out more about it, hoping to find a way to melt the remaining ice.")
            npc("You would normally be hard pressed to learn much about the creature. But happily you have stumbled upon my wise and learned self.")
            player(ChatAnim.HAPPY, "Wonderful! So tell me all about it.")
            npc("The creature you have found is the Muspah. It is a fearsome predator, designed by a cruel and archaic god.")
            player(ChatAnim.ASKING, "So why haven't I heard of this creature before? I've never even heard rumours about it.")
            npc("Because, my dear adventurer, it doesn't exist.")
            exec { player, _ -> see(player, "ali-1"); loadLabel(player, "menu") }
        label("myth")
            npc("It's certainly puzzling, but I will explain what I can.")
            npc("This plane is inhabited by many different races, and through my explorations and investigations I have come to understand them well.")
            npc("Each of these races has their own folk tales and fables, it is simply a part of culture.")
            player("Go on...")
            npc("One little known race, which has now become very rare, travelled to this plane from a distant and cruel world.")
            npc("They brought with them their strange ways, rituals and folk tales.")
            npc("It is one of these folk tales that speaks of the Muspah.")
            npc("From various inscriptions I've read, the tale is of a creator-god who combined his most fearsome creatures to produce a monster the likes of which is unknown to this world.")
            npc("In truth, however, this creature would not work. As fearsome as it appears, it would actually be fairly easy to destroy. It is a terror of the mind, not of the flesh.")
            exec { player, _ -> see(player, "ali-2"); loadLabel(player, "menu") }
        label("how")
            player("The natural historian said it was a myth, too, but it doesn't make any sense. I've seen it with my own eyes!")
            npc("That I cannot say. The race of which I speak are terribly powerful mages, though, it is likely that some of their magic is at work here.")
            exec { player, _ -> see(player, "ali-3"); loadLabel(player, "menu") }
        label("clear")
            player("Erjolf needs a trophy from it to earn his rite of passage.")
            npc(ChatAnim.THINKING, "Now, let me ponder this...")
            npc("It would certainly save me the trouble of investigating this myself...")
            npc("Okay, I'll teach you a special way to clear the ice from around the Muspah, but on one condition: you must return and tell me everything you discover.")
            player("Of course!")
            npc("Excellent. If I am not here when you return, you shall find me at my house in Nardah.")
            npc("Now then, given the creature and the race, it is likely that the ice is somehow magically imbued.")
            player(ChatAnim.ASKING, "Does that mean I need to use magic to remove the ice?")
            npc("Indeed. It's nice to see you pick things up so quickly. A simple Enchant Sapphire spell will suffice.")
            player("I've practised Magic enough to be able to do that. What exactly do I need to do?")
            npc("You'll need four sapphires to enchant. Uncut sapphires won't work, they'll need to be cut first.")
            npc("Take four sapphires, four cosmic runes and four water runes to the Muspah.")
            npc("Use a knife to bore the gems into the ice around the Muspah, and cast the enchantment on each gem. That will focus any magic away from the creature, allowing the ice to melt.")
            player("Okay, I think I can manage that.")
            exec { player, _ -> Q.setStage(player, Q.ALI_TAUGHT); loadLabel(player, "menu") }
        label("cave")
            exec { player, _ -> if (seen(player, "camelot")) loadLabel(player, "no-tabs") }
            npc(ChatAnim.THINKING, "Hmmm... Whereabouts is it?")
            player("It's to the east of Rellekka.")
            npc("Well, I can get you to Camelot, at least - I have a teletab which will take you there.")
            exec { player, _ -> see(player, "camelot"); addItemOrDrop(player, Items.CAMELOT_TELEPORT_8010) }
            item(Item(Items.CAMELOT_TELEPORT_8010), "Ali the Wise gives you a Camelot teletab.")
            player(ChatAnim.HAPPY, "Thanks!")
            goto("menu")
        label("no-tabs")
            npc("I'm sorry, I don't have any more teletabs for you.")
            player("I guess I'll walk then.")
            npc("Sounds like good exercise!")
            goto("menu")
        label("now")
            npc("I will continue to study and sketch the statue for a while, before returning to Nardah to archive my findings. Then I shall be off out in to the desert again to find out what other treasures it holds.")
            player(ChatAnim.ASKING, "Is that how you spend all your time? Wandering the desert?")
            npc("Yes, although I have my den in Nardah, I am not there often. I usually only return there to store artefacts I find and to write up my notes.")
            player("Perhaps I'll see you in Nardah one day, then.")
            npc("Indeed. If I am not here when you return then you'll find me waiting in Nardah, eager to hear about your adventure. And now, if you'll excuse me, I shall record this magnificent find before another sand storm conceals it again.")
        label("cleared")
            player("I enchanted sapphires around it, just like you said.")
            npc("I'm glad to see my advice helped you.")
            player(ChatAnim.AMAZED, "And yet...it's the oddest thing: it's alive!")
            npc("I did not confide in you earlier, adventurer, but I did perhaps wonder if that would be the case.")
            npc("It sounded rather like some form of protective magic was at work, causing the creature to hibernate, protecting it within the ice.")
            player(ChatAnim.ANGRY, "Thanks for the warning, I don't think!")
            npc("Do not fret, such hibernation leaves the subject in a weakened state. I would have advised you if I believed you to be in any danger.")
            npc("Besides, you're an adventurer, you should love danger - it's what you people do!")
            player("Yes, I suppose I would have woken the Muspah even if you told me it was far too dangerous to try.")
            npc("I advise you to make the most of this opportunity. You should try to communicate with the Muspah to see what you can learn.")
            player("Okay, I'll go and speak to the Muspah.")
            goto("menu")
        label("not-what")
            npc(ChatAnim.AMAZED, "Oh! So you have some information for me? I must record this!")
            player("It's changed into another creature. It turned out to be alive all along, and once I'd freed it, it... changed.")
            player("It told me it was a Mahjarrat. It was quite a shock to suddenly see its head was a skull.")
            npc("I did not confide in you earlier, adventurer, but I did perhaps wonder if that would be the case.")
            npc("Remember I said the creature was a myth? I wondered if one of the powerful mages I mentioned had somehow changed in to Muspah form.")
            exec { player, _ -> if (Q.stage(player) >= Q.HIBERNATING) loadLabel(player, "resting") }
            player("He's called Jhallan. He says he's weak and wants to hibernate under the Mahjarrat ritual site.")
            player("Apparently the Mahjarrat perform a ritual there which will rejuvinate them.")
            npc("I advise you to make the most of this opportunity. You should try to communicate further with the creature to see what you can learn.")
            player("Okay, I'll go and find out all I can.")
            goto("menu")
        label("resting")
            player("He's called Jhallan. He said he was weak and wanted to hibernate under the Mahjarrat ritual site.")
            player("Apparently the Mahjarrat perform a ritual there which will rejuvinate them.")
            player("I found him somewhere peaceful to rest again.")
            npc("What a curious character! Well, at least we know where to find him, should we ever need to.")
        label("never")
            player("Never mind.")

        label("post")
            player(ChatAnim.ASKING, "So this is your place?")
            npc("Humble but homely, I think. It suits me well. How good to see you again!")
            player("You told me how to thaw out the Muspah, I thought I should keep my part of the bargain.")
            npc(ChatAnim.AMAZED, "Oh! So you have some information for me? I must record this!")
            player("To start with, the Muspah wasn't what it appeared to be. It turned out to be alive all along, and once I'd freed it, it... changed. It told me it was a Mahjarrat. It was quite a shock to suddenly see its head was a skull.")
            npc(ChatAnim.ASKING, "The Muspah creature was a Mahjarrat in disguise?")
            player("Yes, he's called Jhallan. He was incredibly weak and wanted to hibernate under the Mahjarrat ritual site. I found him somewhere peaceful and put him back to sleep. Apparently the ritual will rejuvenate any Mahjarrat nearby.")
            npc("We know where to find him again, should we ever need to. Well, that creature in the ice has given me much to think about.")
            npc("I've started to research these Mahjarrat; I'm worried they may be a threat to us humans. We need to collaborate to gather as much information as possible.")
            exec { player, _ -> see(player, "ali-told") }
    }
}

class MuspahDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (Q.stage(player) > Q.AWAKE) loadLabel(player, "jhallan") }
        npc("Rrarggh... My head!")
        npc("I feel terrible, so confused...")
        player(ChatAnim.AMAZED, "You... you can talk!")
        npc(ChatAnim.ANGRY, "Rrarggh!")
        player(ChatAnim.SCARED, "(Perhaps if I edge slowly out of the cave...)")
        npc(ChatAnim.ANGRY, "You there!")
        npc("What is the meaning of this? Why do I feel like I have too many arms?")
        player("Oh, hello there. Er...you have got quite a few arms. I should know, I counted them.")
        npc(ChatAnim.ANGRY, "Speak clearly, you trembling fool! I don't understand. Where am I?")
        npc("What am I?")
        player("Now I can answer those questions, at least.")
        player("You're somewhere near Trollweiss Mountain, where you were found sleeping in a block of ice.")
        npc(ChatAnim.THINKING, "Hmmm....that doesn't remind me of anything. Carry on.")
        player("As for what kind of creature you are, I had to get some expert help on that.")
        player("And the expert says that you're a Muspah.")
        npc("I'm a Muspah? But...")
        npc("But how did I...")
        npc("Of course! Now I recall it all!")
        player(ChatAnim.ASKING, "Er...good?")
        exec { player, npc -> MuspahCave.transform(player, npc) }
        npc(MuspahIds.JHALLAN, "Do you see, human? Does your mind race to comprehend what I have become?")
        player("Er...")
        npc(MuspahIds.JHALLAN, "Know, then, the majesty of Jhallan, before whom you are but a speck.")
        player(ChatAnim.SCARED, "Your...head...what are you?")
        npc(MuspahIds.JHALLAN, "Begone, human, I have plans to make.")
        npc(MuspahIds.JHALLAN, "I do not need your bleating to distract me.")
        player("Okay, don't worry, I'm going.")
        npc(MuspahIds.JHALLAN, "Hmmm...beneath me my legs buckle so.")
        npc(MuspahIds.JHALLAN, "Have I lost so much strength through my slumbering years?")
        player("Feeling weak, eh? Well, whether you're strong or not, it costs nothing to show a little gratitude.")
        npc(MuspahIds.JHALLAN, "Do you still plague me with your feeble mind?")
        options(
            DialogueOption("help", "I only wanted to help!"),
            DialogueOption("fine", "Fine! You're on your own!"),
            DialogueOption("never", "Never mind."),
            title = "What would you like to say?"
        )
        label("jhallan")
            exec { player, _ -> if (Q.stage(player) >= Q.CANOE_ADVICE) loadLabel(player, "jhallan-menu") }
            npc(MuspahIds.JHALLAN, "Do you still plague me with your feeble mind?")
            options(
                DialogueOption("help", "I only wanted to help!"),
                DialogueOption("fine", "Fine! You're on your own!"),
                DialogueOption("never", "Never mind."),
                title = "What would you like to say?"
            )
        label("help")
            npc(MuspahIds.JHALLAN, "Help, eh? Now, let me think...")
            npc(MuspahIds.JHALLAN, "I suppose in this weakened state I could use a drudge such as this.")
            player(ChatAnim.ANGRY, "Hey!")
            npc(MuspahIds.JHALLAN, "Oh! Did I say that aloud? Forgive me, I am tired. I was merely admiring your patience, adventurer. I apologise for my ill manners - I was rather startled, you see.")
            options(
                DialogueOption("okay", "That's okay."),
                DialogueOption("amends", "It'll take more than that to make amends."),
                title = "What would you like to say?"
            )
        label("amends")
            npc(MuspahIds.JHALLAN, "I understand your rage. I regret I have nothing to offer you as recompense.")
            npc(MuspahIds.JHALLAN, "Perhaps you could wait until you've calmed down, then speak to me again?")
            player("We'll see.")
        label("fine")
            npc(MuspahIds.JHALLAN, "Yes, and I rather prefer things that way.")
        label("okay")
            player("I guess some people just find it difficult to wake up.")
            goto("questions")
        label("questions")
            options(
                DialogueOption("happened", "What happened? You were a strange creature before..."),
                DialogueOption("unusual", "You look a bit...unusual."),
                DialogueOption("ice", "What were you doing in the ice?"),
                DialogueOption("never", "Never mind."),
                title = "What would you like to say?"
            )
        label("jhallan-menu")
            options(
                DialogueOption("canoe", "Erjolf is going to show me where to make a canoe."),
                DialogueOption("happened", "What happened? You were a strange creature before..."),
                DialogueOption("unusual", "You look a bit...unusual."),
                DialogueOption("ice", "What were you doing in the ice?"),
                DialogueOption("never", "Never mind."),
                title = "What would you like to say?"
            )
        label("canoe")
            npc(MuspahIds.JHALLAN, "Splendid. You can use it to travel to the caves under the ritual site.")
            npc(MuspahIds.JHALLAN, "I shall teleport myself there, rather than risking sea travel.")
            player("I'll see you there.")
        label("happened")
            npc(MuspahIds.JHALLAN, "Yes, I was also taken by surprise by that, if you recall. During my slumber, I must have dreamt of the Muspah: an horrific creature from my people's imagination.")
            npc(MuspahIds.JHALLAN, "It is a mythical being from our folk tales.")
            player(ChatAnim.ASKING, "And when you started to dream about it you changed into it?")
            npc(MuspahIds.JHALLAN, "Yes. My race is highly skilled at taking on the shape of other beings. It is incredibly strenuous to achieve, though; I weep when I think about how much of my power the transformation must have consumed.")
            exec { player, _ -> loadLabel(player, if (Q.stage(player) >= Q.CANOE_ADVICE) "jhallan-menu" else "questions") }
        label("unusual")
            npc(MuspahIds.JHALLAN, "This is what we Mahjarrat become in the long, tired years leading up to our rejuvenation.")
            player(ChatAnim.ASKING, "Rejuvenation?")
            npc(MuspahIds.JHALLAN, "Yes, for years I have been waiting in the ice, growing ever weaker, waiting to be filled with power once more.")
            exec { player, _ -> loadLabel(player, if (Q.stage(player) >= Q.CANOE_ADVICE) "jhallan-menu" else "questions") }
        label("ice")
            npc(MuspahIds.JHALLAN, "I was hibernating, a most difficult feat.")
            player(ChatAnim.ASKING, "But why?")
            npc(MuspahIds.JHALLAN, "It is to do with our ritual of rejuvenation.")
            options(
                DialogueOption("ritual", "Tell me about the rejuvenation ritual."),
                DialogueOption("never", "Never mind"),
                DialogueOption("questions", "[Talk about something else.]", skipPlayer = true),
                title = "What would you like to say?"
            )
        label("ritual")
            npc(MuspahIds.JHALLAN, "Ah, the ritual that brings energy anew to us Mahjarrat. Such a shame that one of our kind must be sacrificed, but it is a small price to pay really.")
            player(ChatAnim.AMAZED, "You mean to say that the Mahjarrat kill each other?")
            npc(MuspahIds.JHALLAN, "Oh, it's nothing as uncivilised as slaughter. We do battle, although I fear my enemies plot and scheme against me.")
            npc(MuspahIds.JHALLAN, "This is why I could not take part in the ritual. I am too weak to fend off my foes. And, so, I concealed myself under the ritual site, that I may be rejuvenated without fear.")
            player("Ah! So, you've been hiding in the ice!")
            npc(MuspahIds.JHALLAN, "How long have you been in this realm, human? I have been here many years. I stopped counting after a few thousand.")
            player(ChatAnim.AMAZED, "You've been alive for thousands of years?")
            npc(MuspahIds.JHALLAN, "Yes. And, in that time, can you imagine the destruction I have seen?")
            npc(MuspahIds.JHALLAN, "There was a time when what you call the Wilderness was a paradise blessed by the gods.")
            npc(MuspahIds.JHALLAN, "There was a time when this whole world was at war. I have seen Zamorak stride across the battlefield, a storm of hate and wrath and fire.")
            player("I...I had no idea. You must have seen so much.")
            npc(MuspahIds.JHALLAN, "Indeed, and what I have seen has tempered me somewhat. I am weary of battle now.")
            goto("ritual-menu")
        label("ritual-menu")
            options(
                DialogueOption("need", "So what do you need now?"),
                DialogueOption("happened", "What happened? You were a strange creature before..."),
                DialogueOption("unusual", "You look a bit...unusual."),
                DialogueOption("ice", "What were you doing in the ice?"),
                DialogueOption("never", "Never mind."),
                title = "What would you like to say?"
            )
        label("need")
            npc(MuspahIds.JHALLAN, "I must hibernate again under the ritual site. There are caves beneath it, but this time I must choose my resting place with more care.")
            npc(MuspahIds.JHALLAN, "This time my rest must not be disturbed. I must not dream of the Muspah again.")
            npc(MuspahIds.JHALLAN, "Transforming into that creature used almost all the energy I have.")
            player("Good luck with hibernating, then.")
            npc(MuspahIds.JHALLAN, "Wait there, human! I do not have the power to go into hibernation again. I need you to help me.")
            player("I've started, so I may as well finish. What do I need to do?")
            npc(MuspahIds.JHALLAN, "Use the same process you used to awaken me. That should allow me to focus the remaining power I have to send me into a slumber again.")
            player(ChatAnim.ASKING, "Okay, I need four sapphires, the runes to enchant them and a knife?")
            npc(MuspahIds.JHALLAN, "Exactly. You learn well, for a human.")
            player(ChatAnim.ASKING, "And where should I meet you?")
            npc(MuspahIds.JHALLAN, "You will need to find a way to the caves beneath the ritual site.")
            player(ChatAnim.ASKING, "How will I do that?")
            npc(MuspahIds.JHALLAN, "Why not ask your little Fremennik friend? He waits just without this cave. I smell his fear!")
            player("Good for you.")
            exec { player, _ -> Q.setStage(player, Q.JHALLAN); loadLabel(player, "ritual-menu") }
        label("never")
            player("Never mind.")
    }
}

/** Jhallan under the ritual site: arriving, being guided, and the resting place. */
class JhallanSiteDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                MuspahListeners.following(player) -> "following"
                seen(player, "site-met") -> "again"
                else -> "met"
            })
        }
        label("met")
            player(ChatAnim.HAPPY, "Hello, I made it!")
            npc("And not a moment too soon. My...legs are about to give way, I...can scarcely even think.")
            player("You seem to be in pretty bad shape.")
            npc("Yes, but now I have arrived!")
            npc("This central point is...directly beneath the ritual stone.")
            npc("You can even feel its force...seeping through the mountain.")
            npc("You will need to do my thinking for me here. Guide me...to a place where I can rest.")
            player("Well, how about right here?")
            npc("I'm afraid not. I need somewhere that's...ice cold, where I won't be disturbed by running water or creatures, and that...isn't too light.")
            npc("And not in a tunnel, either! I don't want to be...disturbed while sleeping!")
            exec { player, _ -> see(player, "site-met") }
            goto("guide")
        label("again")
            player("Hello again.")
            goto("guide")
        label("guide")
            npc("Are you ready to guide me to a peaceful...hibernation spot now?")
            options(
                DialogueOption("follow", "Yes, follow me. We'll find somewhere you can rest."),
                DialogueOption("no-time", "No, I don't have time for this right now."),
                title = "What would you like to say?"
            )
        label("follow")
            exec { player, npc ->
                if (player.familiarManager.hasFamiliar()) loadLabel(player, "familiar") else MuspahListeners.follow(player, npc)
            }
        label("familiar")
            npc("Be so kind as to remove the...creature that is already following you. Then come and...talk to me again.")
        label("no-time")
            exec { _, _ -> }

        label("following")
            npc("Yes, oh brave adventurer?")
            options(
                DialogueOption("spot", "Is this spot peaceful enough for you?"),
                DialogueOption("stop", "Can you stop following me?", spokenText = "Can you stop following me? I have something else to do."),
                DialogueOption("end", "Never mind.", skipPlayer = true),
                title = "What would you like to say?"
            )
        label("spot")
            exec { player, npc -> loadLabel(player, MuspahListeners.spotVerdict(player)) }
        label("tunnel")
            npc("I'm afraid not, I may be disturbed if I'm somewhere...people might walk.")
            goto("room-reqs")
        label("warm")
            npc("I'm afraid not, here it is too warm. Do you not see...the absence of ice? I could not sustain hibernation here.")
            goto("room-reqs")
        label("light")
            npc("I'm afraid not, here it is too light. The rays would...penetrate the ice around me, and cause me...to dream again. Who knows what I would...become were that to occur again!")
            goto("room-reqs")
        label("jellies")
            npc("I'm afraid not, the hideous creatures here would...disturb me in my slumber. I must have complete peace. You saw with your own...eyes what became of me last time I was disturbed.")
            player(ChatAnim.ASKING, "Perhaps if I killed the creatures first?")
            npc("That will not do at all. They would soon...return, as creatures do. Instead you must find me somewhere completely...peaceful.")
            goto("room-reqs")
        label("streams")
            npc("I'm afraid not. The sound from the streams would disturb...me in my slumber. I must have complete peace. You saw with your own...eyes what became of me the last time I was disturbed.")
            goto("room-reqs")
        label("room-reqs")
            npc("I need somewhere that's...ice cold, where I won't be disturbed by running water or creatures, and that...isn't too light. And not in a tunnel, either! I don't want...to be disturbed while sleeping!")
        label("suitable")
            npc("How wonderful. Yes, I think this...shall do very nicely.")
            npc("Now, if you would be so kind as to bore...the sapphires in around me.")
            player("Okay, here I go again.")
            exec { player, npc -> MuspahListeners.settle(player, npc) }
        label("stop")
            npc("As you wish. Pray...be swift, I feel my strength draining...as we speak.")
            exec { player, npc -> MuspahListeners.unfollow(player, npc) }
        label("end")
            exec { _, _ -> }
    }
}

/** The talk as Jhallan is frozen again: he conjures the tail. */
class JhallanTailDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("At last, I...can rest again.")
        player(ChatAnim.ASKING, "So, that's it then? I won't see you again, I suppose.")
        npc("Do not get sentimental, human.")
        player("It's not that, I just...")
        player("Things just don't seem complete, you know?")
        npc("No, I do not know. Explain...yourself.")
        player("Well, usually in an adventure things wrap up nicely at the end. But this time...")
        player("I started out promising to help Erjolf with his Trials, but I don't seem to have helped him at all.")
        npc("I cannot help that. Nor do I...care for this Erjolf.")
        player("Oh, well, I imagine he'll just try to find you again to get some kind of trophy.")
        npc(ChatAnim.ANGRY, "That cannot be allowed! I must...not be disturbed!")
        player("And, of course, he knows how to bring you out of hibernation, he just needs to practise his magic a bit...")
        npc(ChatAnim.ANGRY, "Curses! A pox on all adventurers...and their meddling ways!")
        player("Still, as long as you're happy with him waking you up again...")
        npc("Pah! I am left with...no choice.")
        npc("Imagine how much this...will pain me, human, weak as I am.")
        npc("I use all...the strength I have left to conjure a trophy for you.")
        npc("Behold, the tail...of the Muspah!")
        exec { player, _ -> addItemOrDrop(player, MuspahIds.MUSPAH_TAIL) }
        item(Item(MuspahIds.MUSPAH_TAIL), "Jhallan gives you the Muspah's tail.")
        player(ChatAnim.HAPPY, "Wonderful! That should do just fine, thanks!")
        npc("And now, continue...with the hibernation.")
        exec { player, npc -> MuspahListeners.hibernate(player, npc) }
    }
}
