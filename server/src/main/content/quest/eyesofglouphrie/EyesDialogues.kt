package content.quest.eyesofglouphrie

import content.data.Quests
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.ALL_KILLED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.ASSESS_DAMAGE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.ATTR_EXTRA_DISCS
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.BRIMSTAIL
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.COMPLETE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.CRYSTAL_SAW
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.CRYSTAL_SEED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.GOT_DISCS
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.HAZELMERE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.HAZEL_LINKED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.HEARD_HAZELMERE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.HUNT
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.INSPECTED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.LOOKED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.OPERATIONAL
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.REPAIRED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.RED_SQUARE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.SABOTAGED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.SEE_HAZELMERE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.STARTED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.TOLD_KING
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.UNLOCKED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.VIOLET_PENTAGON
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.YELLOW_TRIANGLE
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import org.rs09.consts.Items

/** Hazelmere's mind speech is drawn in the transcript's blue. */
private const val MIND = "<col=181682>"

/** Splits a long line into boxes of at most four lines, each line carrying [colour]. */
internal fun boxes(text: String, colour: String = ""): List<Array<String>> =
    splitLines(text, 54).map { colour + it }.chunked(4).map { it.toTypedArray() }

/** A DialogueLabeller whose long lines run over several boxes, as the client draws them. */
abstract class EyesDialogue : DialogueLabeller() {
    fun say(npcId: Int, text: String, anim: ChatAnim = ChatAnim.NEUTRAL, colour: String = "") {
        for (b in boxes(text, colour)) npc(anim, npcId, *b)
    }
    fun me(text: String, anim: ChatAnim = ChatAnim.NEUTRAL, colour: String = "") {
        for (b in boxes(text, colour)) player(anim, *b)
    }
    fun box(text: String) {
        for (b in boxes(text)) line(*b)
    }
}

/**
 * Brimstail, from the first question about Izzie to the reward. Every option label is the transcript's; the
 * essence-mine option is the one he has always had (after Rune Mysteries).
 */
class BrimstailDialogue : EyesDialogue() {
    private fun b(text: String, anim: ChatAnim = ChatAnim.NEUTRAL) = say(BRIMSTAIL, text, anim)

    override fun addConversation() {
        val teleport = DialogueOption("teleport", "Can you teleport me to the Rune Essence Mine?")
        fun quest(label: String, text: String, cond: ((Player) -> Boolean)? = null) =
            DialogueOption(label, text, skipPlayer = true, optionIf = { p, _ -> cond?.invoke(p) ?: true })

        b("Hello adventurer, what can I do for you?")
        options(
            quest("start", "What's that cute creature wandering around?") { EyesOfGlouphrie.stage(it) == 0 },
            quest("again", "We were discussing gnome magic...") { EyesOfGlouphrie.stage(it) == STARTED },
            quest("looked", "I've had a look in the other room now.") { EyesOfGlouphrie.stage(it) == LOOKED },
            quest("where", "So where do I find this Hazelmere chap then?") { EyesOfGlouphrie.stage(it) in SEE_HAZELMERE until HEARD_HAZELMERE },
            quest("visited", "I've visited Hazelmere, he told me all sorts of interesting things.") { EyesOfGlouphrie.stage(it) == HEARD_HAZELMERE },
            quest("sabotage", "The machine is broken, I suspect sabotage...!") { EyesOfGlouphrie.stage(it) == SABOTAGED },
            quest("damage", "Something's happened to the machine! It's broken!") { EyesOfGlouphrie.stage(it) == ASSESS_DAMAGE },
            quest("sticky", "I'm still a bit confused about how to fix Oaknock's machine.") { EyesOfGlouphrie.stage(it) == INSPECTED },
            quest("fixed", "I think I've fixed the machine now!") { EyesOfGlouphrie.stage(it) == REPAIRED },
            quest("discs", "I can't work out what to do with these discs!") { EyesOfGlouphrie.stage(it) == GOT_DISCS },
            quest("unlocked", "I think Oaknock's machine is now unlocked, what do I do now?") { EyesOfGlouphrie.stage(it) == UNLOCKED },
            quest("working", "Phew! I've got that machine working now. What do I need to do now?") { EyesOfGlouphrie.stage(it) == OPERATIONAL },
            quest("creatures", "What should we do about these creatures?") { EyesOfGlouphrie.stage(it) in HUNT until ALL_KILLED },
            quest("allkilled", "I've killed all of the spies.") { EyesOfGlouphrie.stage(it) == ALL_KILLED },
            quest("seed", "I've lost the crystal seed King Narnode gave me.") { EyesOfGlouphrie.stage(it) >= COMPLETE && !ownsSeed(it) },
            teleport,
        )

        label("teleport")
            exec { player, npc ->
                closeDialogue(player)
                if (isQuestComplete(player, Quests.RUNE_MYSTERIES)) content.travel.EssenceTeleport.teleport(npc, player)
                else sendMessage(player, "You need to have completed the Rune Mysteries Quest to use this feature.")
            }
            goto("nowhere")

        // ---- getting started ---------------------------------------------------------------------------------
        label("start")
            player("What's that cute creature wandering around?")
            b("Oh Izzie? He's my pet.")
            player("What kind of creature is Izzie?")
            b("I'm not sure. He's very cute though don't you think? It's very restful having a pet, especially when you are stuck in a cave for as long as I am!")
            player("So, what do you do down here anyway?")
            b("Isn't that obvious? I investigate Thaumaturgy, I research the Arcane, I attempt to explain the inexplicable.")
            player("You study magic then, what kind of magic? I do a bit of magic myself you know.")
            b("Are you a budding mage? I can tell you more about my research if you'd like.")
            options(
                DialogueOption("fascinating", "Yes, that sounds fascinating..."),
                DialogueOption("later", "Err, maybe some other time."),
            )
        label("later")
            b("Well, I'd better carry on with my research then..")
            goto("nowhere")
        label("fascinating")
            b("Excellent, it's so rare I can find someone to discuss my researches, most gnomes seem to find it all very tedious.")
            player("Never. How could they think that? Though, I suppose gnomes aren't known for their magic.")
            b("Well that's true. These days, apart from a few combat spells most gnomes seem to be a bit suspicious of mages.")
            player("Really? Why is that?")
            b("Well there is a bit of history there, do you want me to tell you about it?")
            goto("history_choice") // a label is a stage of its own: the line above does not run on into it
        label("history_choice")
            options(
                DialogueOption("history", "Oh, yes I love a bit of History."),
                DialogueOption("researches", "I'm more interested in your researches right now."),
                DialogueOption("going", "Actually I'd better get going..."),
            )
        label("researches")
            b("Gah! Young mages these days. No patience. No perseverance. Magic is not a toy or a shiny weapon you know! You cannot alter reality unless you understand it. And you cannot understand unless you search for the true causes of things. And history is a record of the causes of things.")
            player("I stand corrected - tell me more.")
            goto("history_choice")
        label("going")
            b("Well, I'd better carry on with my research then..")
            goto("nowhere")
        label("history")
            b("Very wise, a good knowledge of the History of Magic is crucial to understanding the Arcane.")
            b("Well, the most famous Gnomish Mage of all got into a bit of .... trouble.")
            b("Most gnomes don't really talk about him. Other than telling stories about him as if he was some sort of boogie-man.")
            b("Ridiculous! He was a gnome like any other - he sounds like a fascinating character.")
            b("He was one of King Healthorg the Great's advisors during the Grand Migration. But he was exiled after the Goblin Wars.")
            player("Why was that?")
            b("Well, I'm not really sure. This was all before I was born - and no-one talks about what happened to Glouphrie these days.")
            player("He must have done something very bad then.")
            b("Well, maybe? I'm not so sure. As it happens I've been looking into that part of our History. All I've managed to establish was that he was particularly interested in optics and light magic.")
            player("It's hard to see what he could misuse light in a way that would get him exiled.")
            b("Well, indeed. I have also found though he was generally disliked by other gnomes - his moniker was 'Glouphrie the Untrusted'.")
            b("Oaknock the Engineer and Glouphrie didn't like each other either...")
            player("Oaknock? I haven't heard of him before.")
            b("Ah, Oaknock was an engineer and architect. Very famous. There are statues to him around the place - his reputation amongst gnomes is second only to King Healthorg himself. He built most of the Stronghold you know.")
            b("Are you really interested in all of this? Do you want to see something interesting?")
            exec { player, _ ->
                if (!EyesOfGlouphrie.meetsRequirements(player)) loadLabel(player, "unready")
            }
            options(
                DialogueOption("begin", "Yes.", skipPlayer = true),
                DialogueOption("notnow", "No.", skipPlayer = true),
                title = "Start the The Eyes of Glouphrie quest?",
            )
        label("begin")
            player("Of course!")
            exec { player, _ -> startQuest(player, Quests.THE_EYES_OF_GLOUPHRIE) }
            b("Well, have a careful look around at everything in the next cave and come back and tell me what you find.")
            goto("nowhere")
        label("notnow")
            player("Errm, not right now. I'd better go.")
            b("Fine! Humans really do prefer to live their lives in ignorance...")
            goto("nowhere")
        label("unready")
            // The quest's requirements unmet (The Grand Tree, 5 Construction, 46 Magic): the transcript's own parting line.
            b("Well, I'd better carry on with my research then..")
            exec { player, _ -> sendMessage(player, "You need to have completed The Grand Tree, and have 5 Construction and 46 Magic, to help Brimstail.") }
            goto("nowhere")

        label("again")
            player("We were discussing gnome magic...")
            b("Ah, yes indeed. Well I do have a little mystery for you. Has your curiosity been piqued?")
            options(
                DialogueOption("curious", "Of course!"),
                DialogueOption("busy", "Actually, I'm a bit busy right now."),
            )
        label("curious")
            b("Well, have a careful look around at everything in the next cave and come back and tell me what you find.")
            goto("nowhere")
        label("busy")
            b("Fine, wander blindly on then!")
            goto("nowhere")

        // ---- the next room -----------------------------------------------------------------------------------
        label("looked")
            player("I've had a look in the other room now.")
            b("So? What did you find?")
            player("There was a pit with a crystalline looking bowl in the centre.")
            b("Indeed, sadly I know very little about that, it looks elven to me though...")
            player("There is also a large strange looking machine...")
            b("That's right. It was built by Oaknock.")
            player("How do you know that?")
            b("That room used to be Oaknock's workshop. I'd also recognise his style anywhere.")
            player("What does it do?")
            b("I have no idea. But I do know someone who might.")
            b("There is one gnome left who knew Oaknock, and King Healthorg and Glouphrie for that matter...")
            player("Who is that?")
            b("Have a guess.")
            player("Errm....")
            b("Well, King Narnode tells me you've already visited him...")
            player("Err....")
            player("Oh I know, you're talking about Hazelmere aren't you?")
            b("Very good, young apprentice.")
            player("Didn't he help create the Grand Tree?")
            b("That's right. He was the third advisor to King Healthorg, he found and tended to the Grand Tree.")
            b("If you are really interested in all of this, then could you do me a favour and visit Hazelmere for me? I've been meaning to go for a while, but I have responsibilities here - there's always someone who wants to use the Rune Essence mines.")
            options(
                DialogueOption("favour", "Of course, I'd love to!"),
                DialogueOption("busy", "Actually, I'm a bit busy right now."),
            )
        label("favour")
            exec { player, _ -> EyesOfGlouphrie.setStage(player, SEE_HAZELMERE) }
            b("Good! Good!")
            me("Wait a minute, am I going to have to translate everything he says using that dictionary again?")
            b("Ha! He's an old fashioned kind of gnome and doesn't like visitors much. But I'm sure he'll want to talk about the Old Days.")
            player("But he only speaks Ancient Gnomish!")
            b("That may be true, though he may just be faking it to deter visitors. Either way - he is a wise old gnome. If he really wants to talk to you I'm sure he'll find a way.")
            player("Well alright, if you say so. What do you want me to ask him?")
            b("Well ask him if he knows anything about Oaknock's machine. And anything you can find about Glouphrie would be very interesting, wouldn't you agree?")
            player("Right then. I'd better be on my way. I'll be back soon.")
            goto("nowhere")

        label("where")
            b("So haven't you managed to have a chat with Hazelmere yet?")
            player("Not yet I'm afraid. Where do I find him again?")
            b("He has a hut in a small island east of Yanille. It has a lovely sea-view, I'm jealous. I love my cave, but it's not very picturesque.")
            me("Maybe you need some pictures. Though your pot plant adds something to ambiance of the place.")
            b("Oh, that's not my potplant. I think it was Oaknock's.")
            player("Really? It's survived a long time. It must be a special pot plant.")
            b("I suppose it must be. It shakes every now and again you know... I don't know why.")
            player("How very odd. Anyway, I'd better get on my way to Hazelmere... See you soon.")
            goto("nowhere")

        // ---- the sabotage ------------------------------------------------------------------------------------
        label("visited")
            me("I've visited Hazelmere, he told me all sorts of interesting things.")
            b("Ah, thank you my young apprentice. What did he tell you?")
            player("Right. Well it starts during the Great Migration...")
            line("You tell Brimstail everything Hazelmere told you - Brimstail takes lots of notes.")
            exec { player, npc -> closeDialogue(player); SabotageCutscene(player).start() }
            goto("nowhere")

        label("sabotage")
            player("The machine is broken, I suspect sabotage...!")
            b("This is intolerable! How could this happen?")
            player("I'm confused, it must have happened while we were here talking!")
            b("But we were just standing here, how could someone get past us?")
            player("I did see something odd behind you...")
            b("Wait a minute, how did the saboteur know about the machine?")
            b("Hmmm ... You're the only person I've told about the machine...")
            player("Hey! Don't look at me like that. The only person I've talked to is Hazelmere.")
            b("Surely this couldn't be the work of Hazelmere... That turncoat!!")
            player("Wait! Wait! None of this makes any sense. There must be another explanation.")
            b("Alright. Someone snuck in here without us noticing. How?")
            player("The intruder must have been invisible.")
            b("Right, and how does one make oneself invisible?")
            exec { player, _ ->
                // Karam of the 10th squad hides himself in the jungle once Garkor's squad is met (Monkey Madness).
                if (getQuestStage(player, Quests.MONKEY_MADNESS) < 55) loadLabel(player, "illusion")
            }
            me("Of course! I've seen this before. Karam in the 10th squad used some sort of magic to make himself invisible.")
            b("Do you think the 10th squad did this?")
            me("No, but I think our saboteur must have learnt the same magicks. Is Glouphrie still alive?")
            goto("whoknows")
        label("illusion")
            player("Illusion magic?")
            b("Invisibility is a form of illusion magic. So that makes sense...")
            player("So this was done by Glouphrie? Is he still alive?")
            goto("whoknows")
        label("whoknows")
            b("Who knows, but he may well have taught the skills to his gnomes.")
            player("You mean the gnomes that went with Glouphrie to Arposandra?")
            b("Right. And why would they sabotage an anti-illusion device?")
            player("Because there is an illusion that they want to remain hidden?")
            b("Of course. Which makes it imperative that we fix this machine and find out what it is!")
            b("Have a look at the machine and assess the damage. I'll hunt around my boxes and see if I can find anything that might help.")
            exec { player, _ -> EyesOfGlouphrie.setStage(player, ASSESS_DAMAGE) }
            goto("nowhere")

        label("damage")
            b("Have you had a look at the damage yet?")
            player("Not yet. I'll get right to it.")
            goto("nowhere")

        label("sticky")
            b("So how are your investigations going?")
            player("I'm not getting anywhere with these 'sticky runes'.")
            b("Hmmm, which runes would you think are sticky.")
            me("Runes are runes! None of them are sticky! They're all round and disc-like and definitely non-adhesive.")
            b("Open your mind and think laterally. Thinking sideways is an important skill for a mage.")
            me("Oh, all right. I'll give it a go. Well - air, water and fire and earth runes. There's nothing sticky about them.")
            b("I concur.")
            player("Mind and body runes. Again distinctly non-glue-like in any way.")
            b("Keep going.")
            me("Nature and Cosmic runes. Once more distinctly lacking in any gooeyness. Bah! This is a waste of time.")
            b("Patience young apprentice. You are on the right path - just think it through and I'm sure it will become obvious.")
            player("Maybe. What do I do with the rune when I find it?")
            b("What did Oaknock do?")
            player("Well it looked powdered in the glue.")
            b("So there you go. What more do you need to know?")
            exec { player, _ -> if (inInventory(player, Items.BUCKET_OF_SAP_4687)) loadLabel(player, "hassap") }
            player("Well, I'm still a bit unsure about getting this glue.")
            b("So, what do you know so far?")
            player("It looked ambery in colour and sticky, smelt of pine and had flecks of silvery stuff in it.")
            b("It smelt of pine and was ambery in colour, that sounds like tree sap. From a coniferous tree probably.")
            player("Tree sap?")
            b("Have you never tried cutting a coniferous tree and watching the sap drip out?")
            player("Err no.")
            b("Well maybe if you had, you'd know something about tree sap!")
            player("So where do I put the stuff?")
            b("Hmmm, use your head! What kind of substance is this tree sap?")
            player("What do you mean?")
            b("Is it a solid, a liquid or a gas?")
            player("Oh, I see - a liquid I suppose.")
            b("So where do you put liquids?")
            player("Some form of container?")
            b("Right! I think you know everything you need now...")
            player("Thanks!")
            goto("nowhere")
        label("hassap")
            player("Right. I'll go away and think about what you've said.")
            b("That's right, use your noddle, exercise your noggin, employ your cranium. Think, think, think!")
            player("Now you're just confusing me more...")
            goto("nowhere")

        // ---- the lock and the discs --------------------------------------------------------------------------
        label("fixed")
            player("I think I've fixed the machine now!")
            b("Well done! You're almost as good at fixing things as a gnome! Who'd have thought?")
            me("Though I still don't think it's actually activated. There appears to be some sort of lock on the front. I think I know what the discs are for though. There's a slot in the front that looks like it might fit a disc, and a number.")
            b("So what do you think the number means?")
            player("I'm not sure yet. Maybe I should put a disc into the slot and see what happens?")
            b("That reminds me, I found those crystal discs I mentioned before.")
            exec { player, _ ->
                addItemOrDrop(player, RED_SQUARE)
                addItemOrDrop(player, YELLOW_TRIANGLE)
                EyesOfGlouphrie.setStage(player, GOT_DISCS)
            }
            item(core.game.node.item.Item(RED_SQUARE), core.game.node.item.Item(YELLOW_TRIANGLE), "Brimstail gives you a red square and a yellow triangle.")
            b("They are not quite the same as the one Hazelmere gave you, but they look similar in size and weight.")
            player("They also look as if they might fit in the slots on both of the machines. Maybe I should try it out?")
            b("I wonder if the different sizes and shapes mean anything.")
            player("I've been thinking that as well, I shall ponder it some more.. I'll work it out.")
            b("That's the spirit! This is all good training for the mind...")
            goto("nowhere")

        label("discs")
            b("Hmmm. Maybe all of these discs all have different values and you have to choose the right one in order for it to work?")
            player("Interesting. But how do I work out which discs are worth what value?")
            b("I'm not sure, but there will be some logic somewhere. Maybe if you look around the workshop you'll find some clues?")
            player("I'll have a look.")
            exec { player, _ -> if (EyesOfGlouphrie.owedDiscs(player)) loadLabel(player, "morediscs") }
            goto("nowhere")
        label("morediscs")
            b("Oh, I've been rooting through my drawers and I've found a few more discs that you might find useful.")
            exec { player, _ ->
                setAttribute(player, ATTR_EXTRA_DISCS, true)
                repeat(3) { addItemOrDrop(player, OaknockMachine.BRIMSTAIL_DISCS.random()) }
            }
            player("Thanks, I'm sure they'll be very useful.")
            goto("nowhere")

        label("unlocked")
            player("I seem to have opened some sort of control panel.")
            b("I wonder how it works? a similar way to the locking mechanism I'd guess.")
            player("There seems to be more than one slot. Maybe I need more than one disc?")
            exec { player, _ -> if (EyesOfGlouphrie.owedDiscs(player)) loadLabel(player, "morediscs") }
            goto("nowhere")

        // ---- the spies ---------------------------------------------------------------------------------------
        label("working")
            me("Phew! I've got that machine working now. What do I need to do now?")
            b("Well, it seems that Izzie was not so cute after all! How awful! How mysterious!")
            me("So this was an illusion the Arposandrans went to so much effort to conceal? A pet. That wasn't cute enough.")
            player("Where did you find this one?")
            b("Izzie just wandered into my cave. He was cute and friendly so I kept him.")
            b("He seemed very curious, and used to watch me do my researches. I liked the companionship - research is lonely work...")
            player("So he's been keeping an eye on you while you do important magical research...")
            b("I suppose it has. I hadn't thought of it like that. I'm sure I've seen others of these creatures around the place...")
            player("Where?")
            b("I think King Narnode has one, and I think I saw one by the gates. And I'm sure I've seen a few more wandering around.")
            player("In other words all places to keep an eye on what's going in the Stronghold...")
            b("Oh my goodness. I think I'm beginning to understand where you are going with this.")
            me("Yes, they must be spies. They are watching us with those creepy red eyes. And they must have told someone that we were working on the machine.")
            b("So that horrible thing was listening to us all along. You'd better tell the King what's going on.")
            exec { player, _ -> EyesOfGlouphrie.setStage(player, HUNT) }
            goto("nowhere")

        label("creatures")
            exec { player, _ -> if (EyesOfGlouphrie.isKilled(player, 0)) loadLabel(player, "izziedead") }
            b("So this horrible thing is listening to us right now... Aargh. Get rid of it! Don't forget to tell the king what's going on!")
            player("I'll get on it now.")
            goto("nowhere")
        label("izziedead")
            player("What should we do about these creatures?")
            b("Have you talked to the King yet?")
            player("I'll get on it now.")
            goto("nowhere")

        label("allkilled")
            b("That's a relief. Well, that's all good work, but I think you'd better inform the King now.")
            player("I'll get on it now.")
            goto("nowhere")

        // ---- after the quest: a lost seed (no transcript has this exchange; the 2009 wiki says he replaces it) --
        label("seed")
            player("I've lost the crystal seed King Narnode gave me.")
            b("Careless! Luckily for you Oaknock's bowl remembers its own. Here, take this one - and look after it this time.")
            exec { player, _ -> addItemOrDrop(player, CRYSTAL_SEED) }
            goto("nowhere")
    }

    private fun ownsSeed(player: Player) =
        hasAnItem(player, CRYSTAL_SEED).exists() || hasAnItem(player, CRYSTAL_SAW).exists()
}

/** Hazelmere's mind speech: the story of Glouphrie's exile, and the violet pentagon. */
class HazelmereEyesDialogue : EyesDialogue() {
    private fun h(text: String) = say(HAZELMERE, text, colour = MIND)
    private fun p(text: String) = me(text, colour = MIND)

    override fun addConversation() {
        exec { player, _ ->
            when {
                EyesOfGlouphrie.stage(player) >= HEARD_HAZELMERE -> loadLabel(player, "after")
                EyesOfGlouphrie.stage(player) >= HAZEL_LINKED -> loadLabel(player, "again")
            }
        }
        line("The mage starts to speak but all you hear is:")
        npc(HAZELMERE, "Blah. Blah, blah, blah, blah...blah!")
        player("Err, hello Hazelmere.")
        npc(HAZELMERE, "Blah blah blah human. Sarko!")
        player("Brimstail has sent me to ask you some questions.")
        npc(HAZELMERE, "Ha! Atarischeray! Blah blah mesi blah blah.")
        me("I have some questions about the old days. Brimstail has been filling me in about Gnomish History.")
        npc(HAZELMERE, "Blah Brimstail blah blah human blah minahar!")
        me("It sounds like a fascinating time. It also sounds like some important things happened then. Events that we shouldn't forget.")
        npc(HAZELMERE, "Hmmph. Laquinay blah human. Blah blah blah.")
        player("He has also found a machine - he says it was built by Oaknock...")
        npc(HAZELMERE, "Oaknock! Ha blah blah minapor blah blah blah.")
        npc(HAZELMERE, "Blah blah blah blah Oaknock blah blah blah.")
        npc(HAZELMERE, "Blah blah blah blah.")
        npc(HAZELMERE, "Blah blah blah blah Healthorg cinqo blah blah blah.")
        player("Erm, I'm sorry I don't understand a word you're saying.")
        npc(HAZELMERE, "*SIGH* Ipmesi human.")
        goto("spell")

        label("again")
            line("The mage starts to speak but all you hear is:")
            npc(HAZELMERE, "Blah. Blah, blah, blah, blah...blah!")
            goto("spell")
        label("spell")
            exec { player, npc -> EyesOfGlouphrie.mindSpell(player, npc) }
            line(MIND + "You feel very strange - as if Hazelmere has started poking around in your head.")
            exec { player, _ -> if (getStatLevel(player, Skills.MAGIC) < 46) loadLabel(player, "failed") }
            exec { player, _ -> EyesOfGlouphrie.setStage(player, HAZEL_LINKED) }
            line(MIND + "And yet everything seems a lot clearer.")
            h("Hmph. Not bad for a human.")
            box(MIND + "You can hear Hazelmere's voice in your head, but he's not moving his lips. Very strange. You understand what he's saying though, which is a bonus.")
            player("Weird! How are you doing this Hazelmere?")
            h("Old magicks beyond your skill human. You can stop flapping your big human lips as well. Just think.")
            p("So how do I do this. Wow. That's impressive.  Brimstail was telling me that Gnomes don't trust Mages these days. Can you hear me? Glouphrie wasn't it? He did something bad and got exiled. Ooh, I'm feeling a little dizzy. You knew him didn't you? What can you tell me about him? And what's this machine that Oaknock built? Isn't that magical as well? Do you know what it does?")
            h("Stop wittering on ${player?.username ?: "human"}. You're giving me a headache.  This mind speech is hard enough without having to listen to your incoherent babbling. Think about nothing. Clear your mind.")
            p("Clear my mind? Hey, how did you know my name.")
            h("I'm reading your mind foolish human. How do you think?  Now CLEAR YOUR MIND...")
            p("How do I think about nothing? I'll give it a go.")
            p("...")
            p("......")
            p("Hmm tasty lobster. Gah! I'm thinking about something. Stop thinking about Lobsters. Pink Lobsters. Big Lobsters. Lobsters with wings. Wings? Lobsters don't have wings. ARRGH. I can't do this.")
            h("Just shut up and listen! I have a story to tell you that will answer most of your questions.")
            exec { player, npc -> closeDialogue(player); MemoriesCutscene(player, npc).start() }
            goto("nowhere")

        label("failed")
            npc(HAZELMERE, "... ethereal link ... failed ... puny human mind ... insufficiently disciplined ... mental rigour required ... trained ... magical skills ...")
            goto("nowhere")

        label("after")
            line("The mage starts to speak but all you hear is:")
            npc(HAZELMERE, "Blah. Blah, blah, blah, blah...blah!")
            exec { player, npc -> EyesOfGlouphrie.mindSpell(player, npc) }
            h("What do you want now? Go and talk to Brimstail, that's why you came to see me in the first place...")
            p("Oh yes...")
            goto("nowhere")
    }
}

/** The end of Hazelmere's story, back in his hut once the memories fade: Arposandra and the violet pentagon. */
class HazelmereAfterDialogue : EyesDialogue() {
    private fun h(text: String) = say(HAZELMERE, text, colour = MIND)
    private fun p(text: String) = me(text, colour = MIND)

    override fun addConversation() {
        p("So where's this Arposandra place anyway?")
        h("Nobody knows for certain, somewhere rocky I suppose. The rumour is that after founding his new home, Glouphrie used his magicks to shroud the city in mist. Arposandra may not exist at all, however I suspect that")
        h("Glouphrie is still around, one way or another.")
        p("Why do you think that?")
        h("Just call it Gnomish intuition.")
        p("So the machine that Brimstail has found is the one that Oaknock built to stop Glouphrie's illusions.  Do you know how it worked?")
        h("I never studied it, but I believe it used elven magic - So it must have used crystals of some sort. Crystal discs, yes that sounds familiar.  Actually come to think of it I think I may have one lying around.  Here take")
        h("this, maybe it will help you.")
        exec { player, _ ->
            addItemOrDrop(player, VIOLET_PENTAGON)
            EyesOfGlouphrie.setStage(player, HEARD_HAZELMERE)
        }
        item(core.game.node.item.Item(VIOLET_PENTAGON), "Hazelmere gives you a violet pentagon.")
        p("Well, thank you, Hazelmere. You've told me a lot of things I need to ponder for a while.")
        h("Very well. Oh and when you see that lazy toad Brimstail, tell him next time he needs information to come himself.")
        p("I'll do that. Farewell.")
    }
}

/** King Narnode once the spies are seen for what they are. */
class NarnodeEyesDialogue : EyesDialogue() {
    private fun k(text: String) = say(EyesOfGlouphrie.NARNODE, text)

    override fun addConversation() {
        exec { player, _ ->
            when (EyesOfGlouphrie.stage(player)) {
                HUNT -> {}
                ALL_KILLED -> loadLabel(player, "done")
                else -> loadLabel(player, "notyet")
            }
        }
        me("Good day sire, I take it you've noticed that cute creature you had in here is looking rather different now.")
        k("Why yes! Do you know what's going on?")
        me("I think I do. It's a long story but the short version is this. The Arposandran gnomes have planted these creatures as spies to watch what's going on in the Stronghold.")
        k("What!? That's outrageous!")
        me("I have just reactivated a machine that was built by Oaknock that dispels illusions, and now these creatures true forms are revealed.")
        k("Glouphrie! Now we know what he has been up to all these years. Gah! Never trust a Mage.")
        me("Well, I wouldn't go as far as that - it is only through Brimstail's and my researches that we have established this is going on.")
        k("Harumph! Well, all of these creatures must be removed, we cannot allow the Arposandrans to spy on us any more. How many of these things are there?")
        player("I don't know sire.")
        k("Well find them all and dispatch them now.")
        player("I'm right on it.")
        exec { player, _ -> EyesOfGlouphrie.setStage(player, TOLD_KING) }
        goto("nowhere")

        label("notyet")
            k("Have you found all of those spies yet?")
            player("Not yet, I'm still looking for them.")
            goto("nowhere")

        label("done")
            k("Have you found all of those spies yet?")
            player("I think so. There were six in total.")
            k("Thank goodness. Thank you for your help. Brimstail also tells me that you helped him a lot finding out what was going on!")
            player("Help? I did all of the hard work!")
            k("Aha! Getting others to do the donkey work seems to be a skill that Mages develop well.")
            player("So what will you do now?")
            k("Well, I have many things to think about. Why are the Arposandrans spying on us, and what are they planning?")
            me("It's certainly worrying, and whoever sabotaged the machine couldn't have been far from here. Are there gnomes here who are also spies?")
            k("Indeed, that is another thing that worries me...")
            player("If you find out more I'd be willing to help investigate.")
            k("That may well be useful. Thank you - I may well call for your help again.")
            exec { player, _ -> if (freeSlots(player) < 1) loadLabel(player, "nospace") }
            k("Oh, before you leave - I have something you might like.")
            player("What's that?")
            k("It was passed down to me from King to King. It belonged to Oaknock. He proclaimed that only a hero of the gnomes should have it. I think you count as a hero. Also since you have been looking into Oaknock you")
            k("might be able to work out what it is.")
            exec { player, _ -> addItemOrDrop(player, CRYSTAL_SEED) }
            item(core.game.node.item.Item(CRYSTAL_SEED), "King Narnode gives you a small crystal seed.")
            player("Hmm I wonder what it does?")
            k("Well, I'm sure that your magical research skills will help you there. Good luck!")
            exec { player, _ -> finishQuest(player, Quests.THE_EYES_OF_GLOUPHRIE) }
            goto("nowhere")
        label("nospace")
            k("Come back when you have some inventory space and I'll give you your reward.")
            goto("nowhere")
    }
}
