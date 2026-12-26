package content.quest.darknessofhallowvale

import content.data.Quests
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.AEONISIG
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.AMBUSHED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ARRIVED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_CITIZEN_RAL
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_ROALD_TELEPORT
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_SKETCHES_GIVEN
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ATTR_TOME_OWED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.COMPLETE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.FIREPLACE_MESSAGE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.FOLLOW_SYMBOLS
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.GOT_BOOK
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.GOT_MESSAGE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.HAEMALCHEMY
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.INFORM_SANGUINESTI
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.INSISTED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.IN_CITY
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.KNOCKED_OUT
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.KNOW_RAL
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.MESSAGE_GIVEN
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.MESSAGE_SHOWN
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.NORTH_SKETCHED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.PAPYRUS
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.ROALD_SPOKEN
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SARIUS_SPOKE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SEALED_MESSAGE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SEALED_MESSAGE_ITEM
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SEARCH_BUSH
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SEE_DREZEL
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SEE_ROALD
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SEE_SAFALAAN
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SHORTCUT_KEY
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SKETCHES_GIVEN
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SKETCHING
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SKETCH_1
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SKETCH_2
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.SKETCH_3
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.STARTED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.STATUE_KEYED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.TOME_3
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.VERTIDA_MESSAGE
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.WHISPERED
import content.quest.darknessofhallowvale.DarknessOfHallowvale.Companion.stage
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location

/*
 * The Darkness of Hallowvale's conversations, word for word from the OSRS wiki's quest transcript
 * (archive/online/osrs/transcripts-quests/Transcript_Darkness of Hallowvale.wikitext) and the NPC transcripts it points
 * to (transcripts-npcs: Vyrewatch, Meiyerditch miner, Old Man Ral, Cat, Trader Sven, Vampyre Juvinate and Juvenile).
 * Lines OSRS added after 2009 (the Theatre of Blood, vyre noble clothing, Sins of the Father) are left out; Trader Sven's
 * shop sells 2009's vyrewatch and citizen clothes (the 2009 snapshot). Random openers are drawn once per conversation,
 * in the constructor, because a labeller re-reads its text on every line.
 */

private fun Player?.nm(): String = this?.username?.replaceFirstChar { it.uppercase() } ?: ""
private fun has(player: Player, id: Int) = inInventory(player, id)

/** Veliaf Hurtz in the hideout under Burgh de Rott's pub, for the whole quest and after it. */
class VeliafHallowvaleDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s == 0 -> "intro"
                s < ARRIVED -> "remind"
                s < GOT_MESSAGE -> "inside"
                s == GOT_MESSAGE -> if (has(player, VERTIDA_MESSAGE)) "message" else "no_message"
                s < AMBUSHED -> "drezel"
                s < ROALD_SPOKEN -> "werewolves"
                s == ROALD_SPOKEN -> "roald"
                s < SEE_SAFALAAN -> "inform"
                s < SEALED_MESSAGE -> "working"
                s == SEALED_MESSAGE -> if (has(player, SEALED_MESSAGE_ITEM)) "sealed" else "no_sealed"
                else -> "post"
            })
        }

        label("intro")
            player("Hello again. How's things?")
            npc("Very good. I'd say our mission to establish a new hideout has been a great success. All thanks to you, of course.")
            npc("With the hideout sorted, we can now start focusing on the vampyres again. We're looking to re-establish contact with the Sanguinesti region.")
            npc("I also want to look into a diplomatic mission into Misthalin. The support of the king would be very helpful in our fight against Drakan.")
            goto("intro_opts")
        label("intro_opts")
            options(
                DialogueOption("help", "Is there something I can do to help out?"),
                DialogueOption("burgh", "What will you do here in Burgh de Rott?"),
                DialogueOption("why", "Why re-establish contact with the Sanguinesti region?"),
                DialogueOption("misthalin", "Why ask Misthalin for some help?"),
                DialogueOption("end", "Okay, thanks."),
            )
        label("burgh")
            npc("Oh, the usual. Keep a low profile and keep an eye on what the vampyres are up to. There's also plenty of research to do with all the new information you've found for us.")
            goto("intro_opts")
        label("why")
            npc("The region is where the heaviest blood tithing takes place. It's also home to some of the more senior members of vampyre society, including Lowerniel Drakan himself.")
            npc("Assuming the vampyres haven't put an end to them, there should be another group of Myreque operating in the region. We will need  their support in the fight against the vampyres.")
            goto("intro_opts")
        label("misthalin")
            npc("We can't hope to fight the power of the vampyres alone. We'll need help from Misthalin by the bucket-load if we're to stand a chance against them.")
            goto("intro_opts")
        label("help")
            npc("Well, we could use some help with scouting a route into the Sanguinesti region. Are you interested in learning more details?")
            exec { player, _ -> if (!player.questRepository.getQuest(Quests.DARKNESS_OF_HALLOWVALE).hasRequirements(player)) loadLabel(player, "end") }
            options(
                DialogueOption("yes", "Yes.", "Yes. Please tell me more."),
                DialogueOption("no", "No.", "Err, no thanks."),
                title = "Start the Darkness of Hallowvale quest?"
            )
        label("no")
            npc("Very well. We'll be here if you change your mind.")
        label("yes")
            exec { player, _ -> startQuest(player, Quests.DARKNESS_OF_HALLOWVALE) }
            npc("There should be another group of Myreque working in the Sanguinesti region. We need to re-establish contact with them. To do that, we need a route into the region.")
            player("How do I get into the Sanguinesti region?")
            goto("route")
        label("route")
            npc("The entire region is surrounded by a wall that you'll find impossible to get over.")
            npc("That said, you might be able to find a way around the wall at the point where it meets the sea. Perhaps there's something in Burgh de Rott that could help you.")
            npc("Once you're in, try and establish contact with the Myreque there. I'm sure they'll have sympathisers amongst the citizens. Someone should be able to point you in the right direction.")
            npc("One last thing to be aware of is the vyrewatch. They're powerful vampyres that patrol the entire region. We haven't found any way of killing them. Even the Rod of Ivandis does nothing!")
            goto("more")
        label("more")
            options(
                DialogueOption("region", "Can you tell me more about the Sanguinesti region?", "Can you tell me about the Sanguinesti region?"),
                DialogueOption("myreque", "Can you tell me more about the Sanguinesti Myreque?"),
                DialogueOption("end", "Okay, thanks."),
            )
        label("region")
            npc("It's a large region to the east of here. The southern part is a city called Meiyerditch. Humans live there in ghettos and are regularly tithed by the vampyres.")
            npc("The northern part is the vampyre capital of Darkmeyer. It is from his castle there that Lowerniel Drakan rules over all of Morytania.")
            goto("more2")
        label("more2")
            options(
                DialogueOption("route", "How do I get into the Sanguinesti region?"),
                DialogueOption("myreque", "Can you tell me more about the Sanguinesti Myreque?"),
                DialogueOption("end", "Okay, thanks."),
            )
        label("myreque")
            npc("Certainly. The Myreque, or at least the resistance that has now become the Myreque, originated in the region. Previously there was nothing.")
            npc("It was many years ago that a small group, led by a man called Safalaan Hallow, managed to escape from the ghettos of Meiyerditch.")
            npc("They got information out about what was happening and helped to organise the resistance, which today is called the Myreque.")
            npc("The name was given to us by the locals, who named us after the place where we hid in Mort Myre.")
            goto("more3")
        label("more3")
            options(
                DialogueOption("route", "How do I get into the Sanguinesti region?"),
                DialogueOption("region", "Can you tell me more about the Sanguinesti region?", "Can you tell me about the Sanguinesti region?"),
                DialogueOption("end", "Okay, thanks."),
            )

        label("remind")
            npc("Well met, friend.")
            player("Hey. What do I need to do again?")
            npc("We need you to find a way into the Sanguinesti region. Once you're in, you need to try and make contact with any members of the Sanguinesti order of the Myreque.")
            goto("remind_opts")
        label("remind_opts")
            options(
                DialogueOption("r_route", "How do I get into the Sanguinesti region?"),
                DialogueOption("r_region", "Can you tell me more about the Sanguinesti region?", "Can you tell me about the Sanguinesti region?"),
                DialogueOption("r_myreque", "Can you tell me more about the Sanguinesti Myreque?"),
                DialogueOption("end", "Okay, thanks."),
            )
        label("r_route")
            npc("The entire region is surrounded by a wall that you'll find impossible to get over.")
            npc("That said, you might be able to find a way around the wall at the point where it meets the sea. Perhaps there's something in Burgh de Rott that could help you.")
            npc("Once you're in, try and establish contact with the Myreque there. I'm sure they'll have sympathisers amongst the citizens. Someone should be able to point you in the right direction.")
            npc("One last thing to be aware of is the vyrewatch. They're powerful vampyres that patrol the entire region. We haven't found any way of killing them. Even the Rod of Ivandis does nothing!")
            goto("remind_opts")
        label("r_region")
            npc("It's a large region to the east of here. The southern part is a city called Meiyerditch. Humans live there in ghettos and are regularly tithed by the vampyres.")
            npc("The northern part is the vampyre capital of Darkmeyer. It is from his castle there that Lowerniel Drakan rules over all of Morytania.")
            goto("remind_opts")
        label("r_myreque")
            npc("Certainly. The Myreque, or at least the resistance that has now become the Myreque, originated in the region. Previously there was nothing.")
            npc("It was many years ago that a small group, led by a man called Safalaan Hallow, managed to escape from the ghettos of Meiyerditch.")
            npc("They got information out about what was happening and helped to organise the resistance, which today is called the Myreque.")
            npc("The name was given to us by the locals, who named us after the place where we hid in Mort Myre.")
            goto("remind_opts")

        label("inside")
            player("Hey again. I've made my way into the Sanguinesti region, I think!")
            npc("Good news. Presumably you took precautions not to be followed?")
            player("Err... Well anyway, I have some questions.")
            goto("inside_opts")
        label("inside_opts")
            options(
                DialogueOption("i_what", "What did you want me to do again?"),
                DialogueOption("i_tips", "Any tips you can give to help out a bit?"),
                DialogueOption("end", "Okay, thanks."),
            )
        label("i_what")
            npc("Now that you've made your way into the Sanguinesti region, we need you to try and make contact with the Myreque there.")
            player("How should I do that?")
            npc("You may need to ask some of the citizens, but try to be discreet! Remember to avoid the vyrewatch at all costs!")
            goto("inside_opts")
        label("i_tips")
            npc("You may get lost while in the city. It might be worth your while to invest in some teleportation devices to get yourself out.")
            goto("inside_opts")

        label("no_message")
            player("Hello Veliaf.")
            npc("Well met, friend. What news?")
            player("I have met with the Sanguinesti Myreque!")
            npc("Really? I can't believe it!")
            player("Yes! They gave me a message to give to you but I don't have it on me at the moment.")
            npc("Well, please bring it to me when you can. I'd be very interested to hear what they have to say.")
        label("message")
            player("Hello Veliaf.")
            npc("Well met, friend. What news?")
            player("I have a message for you from the Sanguinesti Myreque!")
            npc("Great! Please let me see it.")
            exec { player, _ ->
                if (removeItem(player, VERTIDA_MESSAGE)) DarknessOfHallowvale.setStage(player, MESSAGE_GIVEN) else loadLabel(player, "end")
            }
            item(Item(VERTIDA_MESSAGE), "You hand over the message to Veliaf.")
            npc("Hmm, sounds like they're struggling just as much as we are. At least they still live though.")
            player("So what now?")
            npc("I need some time to consider how we can best support the Sanguinesti Myreque. In the meantime, I have a new task for you.")
            exec { player, _ -> DarknessOfHallowvale.setStage(player, SEE_DREZEL) }
            player("What do you want me to do?")
            npc("I've had word from Drezel that there's something strange going on at Paterdomus. Head up there and see what support you can offer.")
            npc("Once you're done, press onwards to Varrock and seek an audience with King Roald. Express the desperate nature of the situation here and beg him to send troops.")
        label("drezel")
            exec { player, _ -> DarknessOfHallowvale.setStage(player, SEE_DREZEL) }
            npc("Well met, friend.")
            player("Hey there. What should I do now?")
            npc("I've had word from Drezel that there's something strange going on at Paterdomus. Head up there and see what support you can offer.")
            npc("Once you're done, press onwards to Varrock and seek an audience with King Roald. Express the desperate nature of the situation here and beg him to send troops.")
        label("werewolves")
            npc("You've returned already?")
            player("Yes. And I have some news!")
            npc("What is it?")
            player("I was attacked near the temple! On the other side of the Salve!")
            npc("Attacked by who?")
            player("By beasts! From Morytania, I believe. Perhaps werewolves.")
            npc("The vampyres must be behind this! Did you speak with Roald yet? We need his support if we are to end this suffering.")
            player("Not yet, I'm afraid. I thought you would want to know about the werewolves as soon as possible.")
            npc("It's good of you to return with this information, but we need to know Roald's answer before we can make any further plans.")
        label("roald")
            exec { player, _ -> DarknessOfHallowvale.setStage(player, INFORM_SANGUINESTI) }
            npc("Well met, friend.")
            player("Hello, Veliaf. I have some news for you.")
            npc("What is it?")
            player("I was attacked near the temple! On the other side of the Salve!")
            npc("Attacked by who?")
            player("By beasts! From Morytania, I believe. Perhaps werewolves.")
            npc("The vampyres must be behind this! Did you speak with Roald yet? We need his support if we are to end this suffering.")
            player("King Roald cannot send troops! I talked to him at great length and was unable to persuade him. His Saradominist advisor cited Guthixian edicts as the reason for not sending aid.")
            npc("Guthixian edicts? How do they prevent Roald from sending troops?")
            player("Apparently a war in Morytania will risk disturbing the balance between Saradomin and Zamorak so the Guthixians will need to intervene.")
            player("The Church of Saradomin is looking into it now to see if it's true.")
            npc("There has long been a desire by the Church of Saradomin to see Guthixian power eroded away. This stinks of politics. They're just using the situation here for their own gain!")
            player("Roald did agree to enact a mercenary protocol. He said it was the best he could offer for the moment without contravening the Guthixian edicts.")
            npc("Well that's something I guess. Not exactly what we were hoping for though.")
            player("What should we do now? There must be someone else we can turn to?")
            npc("We must inform the Sanguinesti order of the Myreque of these events. Please go as fast as you can back to the Meiyerditch hideout and forward this information to them.")
        label("inform")
            npc("Well met, friend.")
            player("What do I need to do now?")
            npc("We must inform the Sanguinesti order of the Myreque of what we have learnt. Please go as fast as you can back to the Meiyerditch hideout and forward this information to them.")
        label("working")
            npc("Well met, ${player.nm()}. How goes it?")
            player("Hello, Veliaf. I'm doing some work for the Sanguinesti Myreque.")
            npc("Good. It seems like you're really proving your worth. Keep it up.")
        label("no_sealed")
            player("Hello, Veliaf. I have some news for you.")
            npc("Well met, ${player.nm()}. It's good to see you again.")
            player("I've spoken to Safalaan. He gave me a message to give to you but I've misplaced it!")
            npc("Well, that's not particularly good is it? You'll have to go back and ask him if he can rewrite the message for you.")
        label("sealed")
            player("Hello, Veliaf. I have some news for you.")
            npc("Well met, ${player.nm()}. It's good to see you again.")
            player("I have a message for you from Safalaan.")
            npc("Really? Well, let's see it then!")
            exec { player, _ -> if (!removeItem(player, SEALED_MESSAGE_ITEM)) loadLabel(player, "end") }
            item(Item(SEALED_MESSAGE_ITEM), "You show the message to Veliaf.")
            npc("Well, it seems that you have more than proven yourself worthy, ${player.nm()}. Safalaan himself has recommended you for a promotion to the rank of a private within the Myreque!")
            exec { player, _ -> finishQuest(player, Quests.DARKNESS_OF_HALLOWVALE) }
            npc("You've done well. I'd say you've earnt a break. Before you go though, here's a little something to thank you for your hard work.")
        label("post")
            npc("Well met!")
            exec { player, _ ->
                if (getAttribute(player, ATTR_TOME_OWED, false) || !ownsTome(player)) loadLabel(player, "lost_tome")
            }
            goto("post2")
        label("lost_tome")
            player("I've lost my Tome of Experience.")
            npc("Hmm, okay, let's see if I have another one for you... Ah, here we go!")
            exec { player, _ -> if (addItem(player, TOME_3 + DarknessOfHallowvale.pagesRead(player))) removeAttribute(player, ATTR_TOME_OWED) else sendMessage(player, "You don't have enough inventory space.") }
            goto("post2")
        label("post2")
            player("So, what's going to happen now?")
            npc("There's plenty of options for us to move forwards. We'll still keep up intelligence-gathering operations within the local area. We'll also keep looking for weaknesses in the vampyres' defences.")
            npc("I'll probably have to meet up with Safalaan at some point, so we can discuss strategies. This war is far from over, ${player.nm()}. There's plenty of time to contribute so don't worry about that.")
            player("Well you just let me know when you next need me.")
            npc("Don't worry, we will. Myreque prevail.")
        label("end")
    }

    /** A tome is owed only while one was never handed out: a used-up tome (all three reads) is not replaced. */
    private fun ownsTome(player: Player) = DarknessOfHallowvale.pagesRead(player) >= 3 ||
        intArrayOf(DarknessOfHallowvale.TOME_3, DarknessOfHallowvale.TOME_2, DarknessOfHallowvale.TOME_1).any { DarknessOfHallowvale.ownsItem(player, it) }
}

/** A Meiyerditch citizen (4717 to 4745). The opener is one of four, drawn once. */
class CitizenDialogue : DialogueLabeller() {
    private val opener = (0..3).random()
    private val job = (0..5).random()
    override fun addConversation() {
        exec { player, _ -> if (stage(player) in 1 until ARRIVED) loadLabel(player, "stranger") }
        when (opener) {
            0 -> { npc("He-he-hello?"); player("Hello, I wondered if I could have a chat.") }
            1 -> { npc("Argghghhh!"); player("Hey, don't be scared, I just want to talk to you.") }
            2 -> { npc("Leave me alone!"); player("Sorry but I need to ask a couple of questions.") }
            else -> { npc("Get off me! I haven't got anything!"); player("Hey, calm down, I'm not going to hurt you. I just want to ask a few questions.") }
        }
        npc("Well, I guess so.")
        goto("opts")
        label("opts")
            options(
                DialogueOption("do", "What do you do here?"),
                DialogueOption("lost", "I'm lost... Can you help me?"),
                DialogueOption("know", "Do you know about the Myreque?", optionIf = { p, _ -> stage(p) < WHISPERED || stage(p) >= KNOW_RAL }),
                DialogueOption("know", "Do you know of the Myreque?", optionIf = { p, _ -> stage(p) == WHISPERED }),
                DialogueOption("whisper", "(whisper) Do you know about the Myreque?", "Do you know about the Myreque?", optionIf = { p, _ -> stage(p) < WHISPERED || stage(p) >= KNOW_RAL }),
                DialogueOption("insist", "(whisper) I really need to meet the Myreque.", "I really need to meet the Myreque. If you can't talk to me about them, maybe you know someone who will?", optionIf = { p, _ -> stage(p) == WHISPERED }),
                DialogueOption("introduce", "Can you introduce me to Old Man Ral?", optionIf = { p, _ -> stage(p) == INSISTED }),
                DialogueOption("ralhelp", "How can Old Man Ral help me?", optionIf = { p, _ -> stage(p) == INSISTED }),
                DialogueOption("more", "- More questions -"),
            )
        label("do")
            when (job) {
                0 -> npc("I'm barely surviving...")
                1 -> npc("When I'm not being drained of blood, the vyrewatch force me to repair the walls.")
                2 -> npc("When I'm not being drained of blood I'm fixing up the ghetto.")
                3 -> npc("I just try to make a living the best way I can. You haven't got some food have you?")
                4 -> npc("Like everyone else, I just survive here. Just try to keep alive till after the next blood tithe. That's when they feed us.")
                else -> { npc("Why do you wanna know?"); player("Just curious, that's all."); npc("I dunno. I don't know if I can trust you...") }
            }
            goto("opts")
        label("lost")
            npc("Well, you're in sector one, but if you were hoping for any other help then I'm very sorry. I find it hard enough to help myself.")
            npc("Life's so very hard here. Before too long they'll be wanting to have another blood tithing and then I'll feel just awful again.")
            player("What's a blood tithing?")
            npc("You must be new here, else you'd know for sure. It's where we have to give a blood tithe to the vampyres. They do it on a weekly basis, a different sector each week so they don't kill us all off.")
            goto("opts")
        label("know")
            npc("It's probably best not to talk about that, friend.")
            player("I need to make contact with them. Please don't worry - I'm on their side.")
            npc("As are we all, but I really can't talk about them. It's not a subject easily broached here.")
            goto("opts")
        label("whisper")
            exec { player, _ -> if (stage(player) in IN_CITY until WHISPERED) DarknessOfHallowvale.setStage(player, WHISPERED) }
            npc("Yes... but I really can't talk about them.")
            goto("opts")
        label("insist")
            exec { player, _ -> DarknessOfHallowvale.setStage(player, INSISTED) }
            npc("I understand, but you may not like what you find. Go and talk to Old Man Ral. He might help you. He lives in the centre of sector one.")
            goto("opts")
        label("introduce")
            npc("Well, I don't need to do that. Just tell him that a friend has recommended you to him. It makes him feel important.")
            goto("opts")
        label("ralhelp")
            exec { player, _ -> setAttribute(player, ATTR_CITIZEN_RAL, true); DarknessOfHallowvale.setStage(player, KNOW_RAL) }
            npc("He should be able to give you some background information on this place and perhaps put you in touch with people of the same way of thinking as yourself... Hope that helps. See you around.")
        label("more")
            options(
                DialogueOption("region", "Can you tell me about the Sanguinesti region?"),
                DialogueOption("vamps", "What do you know about the vampyres?"),
                DialogueOption("drakan", "What do you know about Drakan?"),
                DialogueOption("more2", "- More questions -"),
            )
        label("region")
            npc("Yep, that's where we are at the moment. This place, Meiyerditch, is just one large ghetto.")
            npc("The city is sectioned off so that the vampyres can collect blood tithes on a rotational basis. That way they don't kill us all off in one go.")
            goto("more")
        label("vamps")
            npc("They're monsters, I know that much. I've never known anything else, but I have a feeling it might be nice to not have to live in fear the whole time. Worrying if I'm going to make the next blood tithe quota.")
            npc("I know that the juveniles are the lowest form of the vampyres. Apparently they were human once, converted by the vampyres.")
            npc("Then you have juvinates. They're initiated juveniles who've had some training and are starting to get some powers.")
            npc("After that you have the vyres. They're nasty... really nasty.")
            goto("more")
        label("drakan")
            player("What do you know about Drakan?")
            npc("Drakan? Which one: Ranis or Vanescula?")
            player("Well, I was referring to the main Drakan, you know, the overlord of Morytania.")
            npc("Hmm, nothing has been seen of him for many years now. Some people say they occasionally see Ranis or Vanescula flying about, but it's not too often.")
            goto("more")
        label("more2")
            options(
                DialogueOption("todo", "What is there to do around here?"),
                DialogueOption("helpout", "Is there anything I can do to help?"),
                DialogueOption("end", "Okay, thanks."),
                DialogueOption("opts", "- Initial questions -", skipPlayer = true),
            )
        label("todo")
            npc("To do? Around here? Survive! Eke out an existence and just live for another day, that's it really.")
            npc("The juvinates organise work crews to mine the daeyalt, fix the walls, the castles and so on. If we refuse to do the work, they put us on double tithes and you can't do that for long before you dry up.")
            goto("more2")
        label("helpout")
            npc("It's very nice of you to offer, my friend, but I shouldn't expect that you could do anything. The vampyres are just too powerful to overcome.")
            npc("They say this place once had a Saradominist Queen. Even she could not withstand the vampyres. Anyone who has challenged their power in the past has come undone.")
            goto("more2")
        label("stranger")
            npc("What're you doin' in here? You don't belong here! Go back to where you came from, 'fore the vyrewatch sees ya.")
        label("end")
    }
}

/** A Meiyerditch child (4746 to 4755). */
class MeiyerditchChildDialogue : DialogueLabeller() {
    private val opener = (0..3).random()
    private val job = (0..3).random()
    override fun addConversation() {
        when (opener) {
            0 -> { npc("He-he-hello?"); player("Hello, I wondered if I could have a chat.") }
            1 -> { npc("Argghghhh!"); player("Hey, don't be scared, I just want to talk to you.") }
            2 -> { npc("Leave me alone!"); player("Sorry but I need to ask a couple of questions.") }
            else -> { npc("Get off me! I haven't got anything!"); player("Hey, calm down, I'm not going to hurt you. I just want to ask a few questions.") }
        }
        npc("Well, I guess so.")
        goto("opts")
        label("opts")
            options(
                DialogueOption("do", "What do you do here?"),
                DialogueOption("lost", "I'm lost, can you help me?"),
                DialogueOption("know", "Do you know about the Myreque?"),
                DialogueOption("whisper", "(whisper) Do you know about the Myreque?"),
                DialogueOption("end", "Okay, thanks."),
            )
        label("do")
            when (job) {
                0 -> npc("I'm not supposed to talk to strangers, and you sure are strange...")
                1 -> npc("Nuffin'! I wasn't doin' nuffin'!")
                2 -> npc("I 'elp wiv building fings an' da wall. But mainly I is hiding from da vyresies. I don't like dem vyresies.")
                else -> npc("I was playin', but den da flapsies came so I was hidin'. Don't want da flapsies to bit me.")
            }
            goto("opts")
        label("lost")
            npc("Urm, well I fink we're in sector one. Not sure what else to say. I'm only a kid ya know!")
            goto("opts")
        label("know")
            npc("Err, me dad says I'm not allowed to talk about that. Do you have any sweets?")
            player("No, sorry, but please can you answer my questions?")
            goto("opts")
        label("whisper")
            npc("Err, no! I'm not allowed to say any thingies about dem; but they're the good 'uns what can help us.")
            goto("opts")
        label("end")
    }
}

/** Old Man Ral, the sage of Sanguinesti, in the centre of sector one. */
class OldManRalDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (stage(player) >= FOLLOW_SYMBOLS) loadLabel(player, "after") }
        player("Hello there!")
        npc("Hmph!")
        goto("opts")
        label("opts")
            options(
                DialogueOption("lost", "I'm lost... Can you help me?"),
                DialogueOption("know", "Do you know anything about the Myreque?"),
                DialogueOption("help", "I just want to help, what should I do?"),
                DialogueOption("someone", "Someone said you could help me.", optionIf = { p, _ -> getAttribute(p, ATTR_CITIZEN_RAL, false) && stage(p) == KNOW_RAL }),
                DialogueOption("end", "Sorry to bother you."),
            )
        label("lost")
            npc("Hmph! What do I know about anything? I know nothing of you!")
            goto("opts")
        label("know")
            npc("Hmph! A simple man only knows simple truths, and what I know is my own business. I share that which is precious only to those who consider it valuable. Nothing will I share with those who are unknown to me.")
            goto("opts")
        label("help")
            npc("Hmph! I am a simple man, what little do I know? In esteem, must a man be held, before he feels his efforts are truly appreciated?")
            player("You're answering every question with a question!")
            npc("Hmph! Am I?")
            goto("opts")
        label("someone")
            npc("Hmph! People say things they do not mean - many times this has been true.")
            player("It's true. They said that you were very well informed. In fact they had a name for you!")
            npc("Hmph! Oh yes, what was it?")
            goto("names")
        label("names")
            options(
                DialogueOption("pal", "Old Man Ral, he's a very good pal."),
                DialogueOption("rascal", "Old Man Ral, the nefarious rascal."),
                DialogueOption("snitch", "Old Man Ral, the Meiyerditch snitch."),
                DialogueOption("sage", "Old Man Ral, the sage of Sanguinesti."),
                DialogueOption("end", "Sorry to bother you."),
            )
        label("pal")
            npc("Hmph! Nope, that's not me they're talking about, must be someone else.")
            player("No, I'm sure they gave you a name, but it might have been something else.")
            npc("Hmph! Okay then, what was it?")
            goto("names")
        label("rascal")
            npc("Hmph! Nope, doesn't sound like me, you sure you've not got me confused with someone else?")
            player("No, I'm pretty sure they directed me to you. What was that name they used to describe you?")
            npc("Hmph! Yes indeed, what was the name?")
            goto("names")
        label("snitch")
            npc("Hmph! A snitch! Are you trying to insult me? Get out! Go on!")
            player("No, no, sorry, I do apologise. I'm sure that was someone else. My mistake entirely!")
            npc("Hmph! So no one actually referred you to me at all then?")
            player("No they did, and they referred to you as...")
            goto("names")
        label("sage")
            npc("Hmph! Sage of Sanguinesti, eh?")
            player("Yes, yes, saying you were the local font of knowledge.")
            npc("Hmph! So that's what they call me now is it?")
            player("Oh yes, yes. All the time. And only in the most respectful way.")
            npc("Hmmm. Sage of Sanguinesti. Has a nice ring to it. Yes, that sounds like they were referring to me. What else did they say about me?")
            player("They said that you might be able to help me find some people... Some hidden people...")
            npc("Hmmmph. That depends. Did they hide themselves or did someone else hide them?")
            player("Well, hopefully they hid themselves. I need to make contact with the Myreque.")
            exec { player, _ -> DarknessOfHallowvale.setStage(player, FOLLOW_SYMBOLS) }
            npc("Hmph. Myreque, eh? Well, it'll take a lot to find them. It's not an easy route up to sector three, but that's where they are. You'll need to follow the symbols in order to get there.")
            npc("And now you should leave. I have little tolerance for people and talking to you has tired me out.")
            player("Okay, thanks very much.")

        label("after")
            player("Hello again!")
            npc("Hmph!")
            goto("aopts")
        label("aopts")
            options(
                DialogueOption("papyrus", "Safalaan said I could get some more papyrus from you.", optionIf = { p, _ -> needsPapyrus(p) }),
                DialogueOption("a_do", "What do you do here?"),
                DialogueOption("a_lost", "I'm lost... Can you help me?"),
                DialogueOption("a_know", "Do you know about the Myreque?"),
                DialogueOption("a_help", "Can you help me?"),
                DialogueOption("end", "Okay, thanks", "Okay, thanks"),
            )
        label("papyrus")
            exec { player, _ -> addItemOrDrop(player, PAPYRUS, 3 - papyrusAndSketches(player)) }
            npc("Hmph, hmm, I suppose so, here you go.")
            item(Item(PAPYRUS), "Old Man Ral gives you some papyrus.")
            goto("aopts")
        label("a_do")
            npc("Hmph! Why? What do I know? I'm just an old man; what would anyone want with an old man?")
            goto("aopts")
        label("a_lost")
            npc("Hmph! Who says I'm not lost, eh? Ever think of that, did you?")
            npc("In a rush to find out all the answers, not thinking for a second that someone else might be just as lost, if not more lost, than you! And what do you care about them, huh?")
            goto("aopts")
        label("a_know")
            npc("Hmph! Why should I know about the Myreque, eh? What use have they ever been to me, huh? I ask you!")
            goto("aopts")
        label("a_help")
            npc("Hmph! What makes you think that I can help you, eh? Do I look like a fountain of knowledge, eh? Do I?")
            player("Well, you've helped me before! You said something about symbols? To find the Myreque!")
            npc("Hmph! Yes of course, that's how to get to them. Follow the symbols.")
            player("Which symbols?")
            npc("The symbol of the Myreque - the silver sickle!")
            player("Oh, and where would that be then?")
            npc("Around and about; it should be an aid.")
            goto("aopts")
        label("end")
    }

    companion object {
        fun papyrusAndSketches(p: Player) = amountInInventory(p, PAPYRUS) + intArrayOf(SKETCH_1, SKETCH_2, SKETCH_3).count { inInventory(p, it) }
        fun needsPapyrus(p: Player) = stage(p) in SKETCHING until SKETCHES_GIVEN && !getAttribute(p, ATTR_SKETCHES_GIVEN, false) && papyrusAndSketches(p) < 3
    }
}

/** Trader Sven, the black-market trader of sector one. */
class TraderSvenDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Oh, hello. How's everything?")
        player("Not too bad thanks, but I wanted to ask a question.")
        npc("Go ahead.")
        goto("opts")
        label("opts")
            options(
                DialogueOption("shop", "What have you got for sale?", optionIf = { p, _ -> getAttribute(p, "/save:hallowvale:sven", false) }),
                DialogueOption("do", "What do you do here?"),
                DialogueOption("where", "Where am I?"),
                DialogueOption("end", "Actually, I'm good."),
            )
        label("shop")
            npc("Take a look.")
            exec { player, npc -> openNpcShop(player, npc.id) }
        label("do")
            exec { player, _ -> setAttribute(player, "/save:hallowvale:sven", true) }
            npc("I'm a black-market trader. Fancy taking a look at my wares?")
            goto("wares")
        label("wares")
            options(
                DialogueOption("look", "Yes, I'll take a look at your wares."),
                DialogueOption("sort", "What sort of stuff have you got?"),
                DialogueOption("end", "I'm good."),
            )
        label("look")
            npc("Good on ya!")
            exec { player, npc -> openNpcShop(player, npc.id) }
        label("sort")
            npc("Well then, young 'un, that is a good question. In fact, I specifically deal in vyrewatch uniforms. They might leave you alone a bit more if they think you're one of them!")
            npc("Makes it easier to move around the sectors without them demanding a blood tithe every time you dare breathe. So then, do you wanna have a look at my stuff?")
            goto("wares")
        label("where")
            npc("You're in sector one of Meiyerditch. And don't forget, we're all here forever.")
            goto("opts")
        label("end")
    }
}

/** Vertida Sefalatis, second in command of the Sanguinesti Myreque, in the Meiyerditch hideout. */
class VertidaDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s >= COMPLETE -> "standard"
                s < GOT_MESSAGE -> if (getAttribute(player, "/save:hallowvale:met-vertida", false)) "give_again" else "first"
                s == GOT_MESSAGE -> "again"
                s < ROALD_SPOKEN -> "hello"
                s == ROALD_SPOKEN || s >= SKETCHING -> "safalaan"
                s == INFORM_SANGUINESTI -> "news"
                else -> "remind"
            })
        }
        label("first")
            player("Hey. You're with the Myreque aren't you?")
            npc("Who are you? What are you doing here?")
            player("I'm ${player.nm()}. I'm a friend of the Myreque. I've come to help!")
            npc("Oh, and I'm just supposed to believe you am I?")
            player("It's true. I was sent by Veliaf. We've just moved base from the Hollows to Burgh de Rott.")
            npc("Veliaf? Is he still alive? Amazing! Well, you make a convincing story, so I guess I'll have to believe you, for now.")
            npc("So anyway, I'm Vertida, one of the Myreque here. What brings you to this miserable place?")
            exec { player, _ -> setAttribute(player, "/save:hallowvale:met-vertida", true) }
            player("I was asked to make contact with the Myreque here.")
            npc("Well, it seems like you've done that! I'll tell you what I'll do. I'll write you out a message to give to Veliaf as proof that the Sanguinesti order of the Myreque still exists.")
            goto("give_again")
        label("give_again")
            exec { player, _ ->
                if (addItem(player, VERTIDA_MESSAGE)) DarknessOfHallowvale.setStage(player, GOT_MESSAGE)
                else { sendMessage(player, "You don't have enough inventory space."); loadLabel(player, "end") }
            }
            item(Item(VERTIDA_MESSAGE), "Vertida gives you a message.")
            npc("There you go.")
            goto("first_opts")
        label("first_opts")
            options(
                DialogueOption("what_do", "So what do you do here?"),
                DialogueOption("end", "Okay, thanks."),
            )
        label("what_do")
            npc("I'm the second in command of the Myreque here in Meiyerditch. The others are all out on missions right now.")
            player("Have you always lived here?")
            npc("Not always. I was originally from Lumbridge, perhaps much like yourself. I ended up here when I was captured by the vampyres while exploring Mort Myre. That was a long time ago.")
            player("How have you survived this long?")
            npc("I found Safalaan, the leader of this group. Together we escaped from Meiyerditch and formed the Myreque out in Mort Myre.")
            npc("We eventually came back here though. We knew we couldn't leave the people here to the vampyres.")
            options(
                DialogueOption("now", "What should I do now?"),
                DialogueOption("end", "Okay, thanks."),
            )
        label("now")
            exec { player, _ -> if (!inInventory(player, VERTIDA_MESSAGE)) loadLabel(player, "lost") }
            npc("That's really up to you. That said, I imagine you'll probably want to get back to where you came from and deliver that message I gave you.")
            goto("first_opts")
        label("lost")
            npc("That's really up to you. Why are you here anyway?")
            player("I was asked to make contact with the Myreque here.")
            npc("Well, it seems like you've done that! I'll tell you what I'll do. I'll write you out a message to give to Veliaf as proof that the Sanguinesti order of the Myreque still exists.")
            goto("give_again")
        label("again")
            player("Hey again. How are you?")
            npc("Good, thanks!")
            options(
                DialogueOption("now", "What should I do now?"),
                DialogueOption("what_do", "So what do you do here?"),
                DialogueOption("end", "Okay, thanks."),
            )
        label("hello")
            player("Hello there.")
            npc("Myreque prevail! What can I do for you?")
            goto("hello_opts")
        label("hello_opts")
            options(
                DialogueOption("h_do", "What do you do here?"),
                DialogueOption("h_myreque", "What can you tell me about the Myreque?"),
                DialogueOption("h_lost", "I'm a bit lost... Can you help?"),
                DialogueOption("end", "Nothing, thanks."),
            )
        label("h_do")
            npc("I'm the second in command of the Myreque here in Meiyerditch. The others are all out on missions right now.")
            player("Have you always lived here?")
            npc("Not always. I was originally from Lumbridge, perhaps much like yourself. I ended up here when I was captured by the vampyres while exploring Mort Myre. That was a long time ago.")
            player("How have you survived this long?")
            npc("I found Safalaan, the leader of this group. Together we escaped from Meiyerditch and formed the Myreque out in Mort Myre.")
            npc("We eventually came back here though. We knew we couldn't leave the people here to the vampyres.")
            goto("hello_opts")
        label("h_myreque")
            npc("Well, I've been with them for years now. We have multiple groups in Morytania but I only really know about those of us based here.")
            npc("To be honest, things haven't been great for us. Our leader, Safalaan, keeps us going. We'd be nowhere without him.")
            goto("hello_opts")
        label("h_lost")
            npc("I'd like to help, I really would, but I can't leave the base right now. The others are all out on missions so someone needs to keep watch here.")
            goto("hello_opts")
        label("safalaan")
            player("Hello there. What should I do now?")
            npc("Myreque prevail, ${player.nm()}. You should have a chat with Safalaan. He may be able to help you.")
        label("news")
            player("Hello there.")
            npc("Myreque prevail! What can I do for you?")
            player("I have a message from Veliaf. It's bad news I'm afraid. I was sent on a mission to Misthalin to seek help from King Roald. Sadly, he isn't able to offer much support.")
            player("That's not all though. On my way to Varrock, I came across some beasts on the other side of the River Salve! I think they were werewolves working for the vampyres.")
            exec { player, _ -> DarknessOfHallowvale.setStage(player, SEE_SAFALAAN) }
            npc("This is disastrous! Things seem to go from bad to worse! You will have to communicate this information to our leader, Safalaan. He needs to know as soon as possible.")
            player("Where is Safalaan and what does he look like?")
            npc("He's out on a mission sketching Castle Drakan. He's taken the wall route so you'll need to do the same.")
            npc("There is a barricade that prevents further travel north. It's located under the wall. You'll need to search the wall southeast of the barricade to release the lock on the door.")
            player("Okay, great, that's helpful. Now, how can I recognise Safalaan?")
            goto("lead")
        label("remind")
            player("Hello there. What do I need to do now?")
            npc("You need to report to our leader, Safalaan. He's out on a mission sketching Castle Drakan. He's taken the wall route so you'll need to do the same.")
            npc("There is a barricade that prevents further travel north. It's located under the wall. You'll need to search the wall southeast of the barricade to release the lock on the door.")
            player("Okay, great, that's helpful. How can I recognise Safalaan?")
            goto("lead")
        label("lead")
            npc("He's very distinctive. It shouldn't be a problem trying to find him if you know where to look, and you've got a good set of eyes on you!")
            npc("Anyway, I need to head towards the wall myself now, so you can come with me. It'll be quicker than going back on your own.")
            options(
                DialogueOption("go", "Okay, lead the way."),
                DialogueOption("own", "I'll make my own way."),
            )
        label("go")
            exec { player, _ -> HallowvaleListeners.ledThroughGhetto(player) }
        label("own")
            npc("I'll be here if you change your mind.")
        label("standard")
            player("Hello Vertida, how are things?")
            npc("We're surviving. That's as good as we can hope for right now.")
        label("end")
    }
}

/** Safalaan Hallow on the walls of Castle Drakan (4711) and in the Meiyerditch hideout (4712). */
class SafalaanDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            val all = inInventory(player, SKETCH_1) && inInventory(player, SKETCH_2) && inInventory(player, SKETCH_3)
            loadLabel(player, when {
                s < SKETCHING -> "meet"
                s == SKETCHING -> "again"
                s < SARIUS_SPOKE -> "one_sketch"
                s < SKETCHES_GIVEN -> if (all) "sketches" else "no_sketches"
                s == SKETCHES_GIVEN -> if (inInventory(player, FIREPLACE_MESSAGE)) "message" else "riddle"
                s < STATUE_KEYED -> "lab_hint"
                s < GOT_BOOK -> if (inInventory(player, HAEMALCHEMY)) "book" else "lab_found"
                s == GOT_BOOK -> if (inInventory(player, HAEMALCHEMY)) "book" else "lab_found"
                s == SEALED_MESSAGE -> if (inInventory(player, SEALED_MESSAGE_ITEM)) "sealed" else "lost_sealed"
                else -> "post"
            })
        }
        label("meet")
            player("You must be Safalaan. My name is ${player.nm()}. I come with a very important message from Vertida.")
            npc("Vertida, eh? What makes you think I know a Vertida?")
            player("He's asked me to come and seek you out. I'm working with Veliaf in Burgh de Rott.")
            npc("Ah, Veliaf! Myreque prevail! My friend, you're just the tonic for my otherwise dark mood. Tell me, what news comes from the west?")
            player("I went to see King Roald to request support in our fight. Unfortunately, his advisor reminded him that the Guthixian edicts prevent his intervention.")
            npc("Guthixian edicts? Sounds like excuses to me. I commend you on your efforts to rally support for our cause though.")
            player("I'm afraid that's not all. I was attacked by beasts on the western side of the Salve, near to Paterdomus. I think they were werewolves working for the vampyres.")
            npc("This is terrible! Surely the magical influence of the Salve should be preventing that? What if the vampyres are able to cross as well? Drakan could start a full onslaught!")
            npc("I must return to the base in order to discuss this information and work out what must be done.")
            player("Can I help in some way?")
            npc("Yes, you certainly can, my friend. I was on a mission to scout out this castle. I have yet to start, but please could you take over for me?")
            player("I can certainly try! Are there any specific details I should know?")
            npc("Indeed there are. We need sketches of the northern, western, and southern sides of the castle.")
            npc("I've checked the vyrewatch flight patterns and I think you'll attract less attention if you make your way to the north and do that sketch first, then sketch the western side, and finally finish off here.")
            exec { player, _ ->
                if (freeSlots(player) < 2) { sendMessage(player, "You need two free inventory spaces for the charcoal and papyrus."); loadLabel(player, "end") }
                else { addItem(player, DarknessOfHallowvale.CHARCOAL); addItem(player, PAPYRUS, 3); DarknessOfHallowvale.setStage(player, SKETCHING) }
            }
            item(Item(DarknessOfHallowvale.CHARCOAL), Item(PAPYRUS), "Safalaan gives you some charcoal and papyrus.")
            npc("One of the others has already marked the best spots to sketch from. If you need some more papyrus, you can get some off Old Man Ral. He's helped us out once or twice before.")
            npc("Good luck, my friend. Return to the hideout when you have completed the sketches.")
        label("again")
            player("Hello again!")
            npc("Myreque prevail!")
            player("What did you want me to do again?")
            npc("We need some accurate plans of the castle. Please make some careful sketches starting from the north side, moving to the west and finishing off with a sketch from this view.")
            npc("One of the others has already placed some markers on the walls at the best vantage points.")
        label("one_sketch")
            player("What was I supposed to be doing?")
            npc("We really need those sketches showing the plans of the castle. Use charcoal and papyrus in order to make the sketches. There are three sides to the castle that need to be sketched.")
        label("no_sketches")
            player("Hey, I've finished at the castle.")
            npc("Good work. Do you have the sketches then?")
            player("Err... No.")
            npc("Sounds like you're not finished after all then. Please return once you have the sketches.")
        label("sketches")
            player("Hey, I've finished at the castle. It was a close one though. I was attacked by Vanstrom!")
            npc("What?")
            player("He came out of nowhere! I tried to fight back, but I just couldn't hurt him.")
            npc("Brave, very brave. He didn't follow you here did he?")
            player("No, I'm pretty sure I wasn't followed. So anyway, during the fight, Vanstrom knocked me to the floor and I thought I was done for. But then a woman named Sarius showed up.")
            npc("Sarius? Vanescula Drakan's servant? Hmmm, interesting. Was Vanescula herself nearby?")
            player("No, I saw Vanescula earlier, but when I saw Sarius arrive, Vanescula wasn't around. Sarius told Vanstrom that Vanescula wanted to interrogate me. So Vanstrom got angry and flew away.")
            player("Sarius then told me about a message which was meant for you. Something about 'smoke and statues'? She said that Vanescula was interested in you for some reason?")
            npc("Well, ${player.nm()}, you certainly seem to have had a very close call. Thanks for letting me know all of this. It's all highly interesting.")
            npc("Oh, and I almost forgot. Do you have the sketches?")
            exec { player, _ ->
                if (removeItem(player, SKETCH_1) && removeItem(player, SKETCH_2) && removeItem(player, SKETCH_3)) {
                    setAttribute(player, ATTR_SKETCHES_GIVEN, true)
                    DarknessOfHallowvale.setStage(player, SKETCHES_GIVEN)
                } else loadLabel(player, "end")
            }
            item(Item(SKETCH_1), Item(SKETCH_2), "You give the sketches to Safalaan.")
            npc("You have my gratitude, friend! Myreque prevail! I need to take a good look at these and see what we can learn.")
            player("What should I do now?")
            npc("Hmm, good question. Didn't you mention something about Sarius and a message?")
            player("That's right. If I remember correctly, she said it was hidden 'behind tiles where smoke is carried away from the depiction of statuesque evil'.")
            npc("A riddle? Clearly she doesn't want the message to be easily found. I'd appreciate it if you could look into this further.")
            player("I'll see what I can do.")
        label("riddle")
            player("Hey, I've returned.")
            npc("Myreque prevail!")
            player("What should I do now?")
            npc("Hmm, good question. Didn't you mention something about Sarius and a message?")
            player("That's right. If I remember correctly, she said it was hidden 'behind tiles where smoke is carried away from the depiction of statuesque evil'.")
            npc("A riddle? Clearly she doesn't want the message to be easily found. I'd appreciate it if you could look into this further.")
            player("I'll see what I can do.")
        label("message")
            player("Hey, I've returned.")
            npc("Myreque prevail!")
            player("What should I do now?")
            npc("Hmm, good question. Didn't you mention something about Sarius and a message?")
            player("Ah yes. I have it here.")
            exec { player, _ -> DarknessOfHallowvale.setStage(player, MESSAGE_SHOWN) }
            item(Item(FIREPLACE_MESSAGE), "You show the message to Safalaan.")
            npc("Hmm, interesting. This message gives details of some sort of laboratory. Maybe there is some information there which could help us.")
            npc("We should keep an eye out for this place. In fact, it would be great if you could look for it for us. Keep the message. It may help you to locate the laboratory.")
        label("lab_hint")
            player("Hey, I've returned.")
            npc("Myreque prevail!")
            player("What should I do now?")
            npc("Well that message you brought me had some details regarding a laboratory. Maybe there is some information there which could help us.")
            player("Where do you think this laboratory could be?")
            npc("It's a good question, but not one I have an answer for. The message seemed to have some hints though. If you get a chance could you look into this for us?")
            player("I'll see what I can do.")
        label("lab_found")
            player("Hey, I think I've found that laboratory.")
            npc("Is there anything of note there?")
            player("I haven't found anything yet.")
            npc("Well keep looking. There must be something there we can use.")
        label("book")
            player("Safalaan. I have something you might be interested in. I found it in the laboratory.")
            exec { player, _ -> if (removeItem(player, HAEMALCHEMY)) DarknessOfHallowvale.setStage(player, GOT_BOOK) else loadLabel(player, "end") }
            item(Item(HAEMALCHEMY), "You show the book on haemalchemy to Safalaan. He takes it and quickly flicks through some pages.")
            npc("You've done well, ${player.nm()}, very well indeed. I can't decipher much of it, but from what I can tell, this tome contains research notes on the vampyres' weaknesses.")
            player("Well, whatever it is, someone went to a lot of trouble to try and hide it.")
            npc("I can believe that, ${player.nm()}. Once again you have our gratitude. For my part, your arrival has not come soon enough. I have a feeling that your efforts in our struggle are not yet over.")
            npc("I for one would be grateful for your continued assistance. Together we can pull back the darkness of Hallowvale.")
            player("I'll do what I can, Safalaan. You have my support.")
            npc("Then I must beg you for one more small task, to return to Veliaf with a message to advise him of what has transpired here.")
            npc("I realise that bearing messages seems somewhat lowly, but your ability to pass in and out of the city without being detected makes you perfect for this assignment.")
            npc("I also have some information which should help with your journeys through Meiyerditch. There are two doors, one is in sector one and the other is in sector two. You can use them to reach this hideout faster.")
            exec { player, _ ->
                addItemOrDrop(player, SEALED_MESSAGE_ITEM)
                if (!DarknessOfHallowvale.ownsItem(player, SHORTCUT_KEY)) addItemOrDrop(player, SHORTCUT_KEY)
                DarknessOfHallowvale.setStage(player, SEALED_MESSAGE)
            }
            item(Item(SEALED_MESSAGE_ITEM), Item(SHORTCUT_KEY), "Safalaan gives you a shortcut key for the doors and a sealed message. It's addressed to Veliaf.")
            player("Very well, I'll return to Veliaf. Farewell.")
            npc("Farewell and good luck, my friend!")
        label("sealed")
            player("What should I do again?")
            npc("Take the message that I gave you to Veliaf. He should be able to explain everything to you when you get there.")
        label("lost_sealed")
            player("What should I do again?")
            npc("Take the message that I gave you to Veliaf. He should be able to explain everything to you when you get there.")
            player("But I've lost that message. Can I have another one please?")
            npc("Well, okay, but please don't lose this one.")
            exec { player, _ -> addItemOrDrop(player, SEALED_MESSAGE_ITEM); if (!DarknessOfHallowvale.ownsItem(player, SHORTCUT_KEY)) addItemOrDrop(player, SHORTCUT_KEY) }
            item(Item(SEALED_MESSAGE_ITEM), "Safalaan gives you a sealed message. It's addressed to Veliaf.")
        label("post")
            player("Hello again!")
            npc("Myreque prevail!")
            exec { player, _ -> if (!DarknessOfHallowvale.ownsItem(player, SHORTCUT_KEY)) { addItemOrDrop(player, SHORTCUT_KEY); sendMessage(player, "Safalaan gives you another shortcut key.") } }
        label("end")
    }
}

/** Sarius Guile over the knocked-out player on the south wall (4714, shown on varbit 2593). */
class SariusDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (stage(player) != KNOCKED_OUT) loadLabel(player, "end") }
        npc("Awaken! There are things for you to know.")
        player("Huh? What happened?")
        npc("Your life may be forfeit but for now you live. My mistress will understand my motives. She has an interest in the one called Safalaan.")
        npc("As a gesture for my intervening on your behalf, I'd take it as a kindness if you would deliver a message to him.")
        exec { player, _ -> DarknessOfHallowvale.setStage(player, SARIUS_SPOKE) }
        npc("The message you will find secreted behind tiles where smoke is carried away from the depiction of statuesque evil.")
        npc("And now be away, but forget not the task that Safalaan set you! For why else would you be here?")
        exec { player, npc -> HallowvaleListeners.sariusLeaves(player, npc) }
        label("end")
    }
}

/** A vyrewatch spoken to (Talk-to): a brush-off, and after meeting Vertida the way to the mines. */
class VyrewatchTalkDialogue : DialogueLabeller() {
    private val line = (0..2).random()
    override fun addConversation() {
        player("Hello?")
        when (line) {
            0 -> npc("Get lost, food sack!")
            1 -> npc("Get out of my face, meat sack, I don't 'play' with my food.")
            else -> npc("Go about your business, meat sack, before I perforate you real good!")
        }
        exec { player, _ -> if (!Vyrewatch.minesOpen(player)) loadLabel(player, "end") }
        options(
            DialogueOption("mines", "Send me to the mines.", "Send me to the mines!"),
            DialogueOption("end", "Sorry."),
        )
        label("mines")
            npc("Very well...")
            exec { player, npc -> Vyrewatch.sendToMines(player, npc) }
        label("end")
    }
}

/** A vyrewatch that has taken an interest in the player: a bite, a fight, a distraction or the mines. */
class VyrewatchNoticeDialogue : DialogueLabeller() {
    private val first = (0..2).random()
    private val second = (0..2).random()
    override fun addConversation() {
        when (first) {
            0 -> npc("I want a word with you!")
            1 -> npc("Stand where you are!")
            else -> npc("Halt! Halt, I say!")
        }
        exec { player, _ -> if (Vyrewatch.minesOpen(player)) loadLabel(player, "mines_offer") }
        when (second) {
            0 -> npc("Slurp! You look positively delicious - let me help you lose a bit of weight! Either I get a bite or you can be my combat practice; which is it to be, meat sack?")
            1 -> npc("Hmm, you look like a tasty specimen - in fact I'm quite peckish right now. You can either give me a bite or I'll use you for combat practice; what do you say?")
            else -> npc("Ooh, a meat sack... I could just do with a snack. What's it to be: do I use you for combat practice or do I get a bite?")
        }
        options(
            DialogueOption("bite", "Okay, have a bite (Offer a blood tithe).", "Okay, have a bite."),
            DialogueOption("fight", "Give me your best shot, you evil bloodsucker!"),
            DialogueOption("distract", "Hey, look over there! (Distract and sneak away).", "Hey, look over there!"),
            title = "The vyrewatch wants an answer."
        )
        label("mines_offer")
            when (second) {
                0 -> npc("Slurp! You look positively delicious - let me help you lose a bit of weight! Either I get a bite or you can go to the mines; which is it to be, meat sack?")
                1 -> npc("Hmm, you look like a tasty specimen - in fact I'm quite peckish right now. You can either go to the mines or give me a bite; what do you say?")
                else -> npc("Ooh, a meat sack... I could just do with a snack. What's it to be: some time in the mines or do I get a bite?")
            }
            options(
                DialogueOption("bite", "Okay, have a bite. (Offer a blood tithe).", "Okay, have a bite."),
                DialogueOption("mines", "Send me to the mines! (Do a bit of menial work)", "Send me to the mines!"),
                DialogueOption("distract", "Hey, look over there! (Distract and sneak away).", "Hey, look over there!"),
                title = "The vyrewatch wants an answer!"
            )
        label("bite")
            exec { player, npc -> Vyrewatch.tithe(player, npc) }
        label("fight")
            npc("Impressive. Not many of you have the spine for it these days!")
            exec { player, npc -> Vyrewatch.challenge(player, npc) }
        label("mines")
            npc("Very well...")
            exec { player, npc -> Vyrewatch.sendToMines(player, npc) }
        label("distract")
            exec { player, _ -> if (!Vyrewatch.distracted(player)) loadLabel(player, "failed") }
            exec { player, _ -> sendMessage(player, "You manage to distract the vampyre and sneak away.") }
            npc("What? What? Where?")
            exec { player, npc -> Vyrewatch.sneakAway(player, npc) }
        label("failed")
            exec { player, _ -> sendMessage(player, "You failed to distract the vampyre.") }
            npc("Ha! I'm not falling for that! Prepare to be tithed...")
            player("Okay, have a bite.")
            exec { player, npc -> Vyrewatch.tithe(player, npc) }
    }
}

/** A Meiyerditch miner in the daeyalt mine. */
class MeiyerditchMinerDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Hello there.")
        npc("Oh, hello, you must be new here.")
        goto("opts")
        label("opts")
            options(
                DialogueOption("where", "Where are we?"),
                DialogueOption("do", "What do you do here?"),
                DialogueOption("pick", "Do you have a spare pick?", optionIf = { p, _ -> !Vyrewatch.hasPickaxe(p) }),
                DialogueOption("out", "How do you get out of here?"),
                DialogueOption("mining", "What is it that you're mining?", optionIf = { p, _ -> Vyrewatch.hasPickaxe(p) }),
                DialogueOption("end", "Okay, thanks."),
            )
        label("where")
            npc("What, you can't tell from your surroundings that you're in a mine? You must have been hit hard on the head to not notice that.")
            goto("opts")
        label("do")
            npc("We're miners, perhaps that might give you a clue! We're forced to mine for those stinking vyres. Once we've filled the cart, they sometimes let us go back to Meiyerditch, but then we get tithed. Don't know if I prefer it in here or out there!")
            goto("opts")
        label("pick")
            npc("Sure, got one here you can use.")
            exec { player, _ -> addItemOrDrop(player, DarknessOfHallowvale.BRONZE_PICKAXE) }
            line("The miner hands you a rustic-looking pickaxe.")
            goto("opts")
        label("out")
            npc("They can't keep you in here forever because they have to tithe you, so once you've filled the cart, they let you go. Takes about fifteen loads to get the cart filled.")
            goto("opts")
        label("mining")
            npc("We're mining for daeyalt. Don't rightly know what it does - we don't ask too many questions - but I've been doing it since I was a kid. The carts keep getting filled, and they keep going along the tracks. Goes to some huge refinery place, it does - massive, like another city under the earth.")
            player("What? Have you seen this place?")
            npc("Not myself, like, but other people I know of have seen it and they wouldn't lie!")
            npc(DarknessOfHallowvale.MINE_GUARDS[0], "You two shut up and get back to work!")
        label("end")
    }
}

/**
 * A juvinate guard in the daeyalt mine. The OSRS transcript for this guard's own lines could not be found locally or
 * on the wiki (Transcript:Vampyre Juvinate has no mine section): these two lines are written from the miners' account
 * (fifteen loads fill the cart, then the guards let you go) and are not verbatim.
 */
class MineGuardDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (getAttribute(player, DarknessOfHallowvale.ATTR_CART, 0) >= 15) "free" else "work") }
        label("work")
            npc("What's your problem, food sack? That cart isn't full yet. Get back to work!")
        label("free")
            npc("The cart's full. Get out of my sight, food sack, before I change my mind.")
            exec { player, _ -> Vyrewatch.leaveMines(player) }
    }
}

/** Vampyre juveniles and juvinates in the streets of Meiyerditch. */
class StreetVampyreDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("What's your problem, food sack? Better move on before I perforate you real good!")
    }
}

/** Drezel beneath Paterdomus, while the quest has business with him. */
class DrezelHallowvaleDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (stage(player)) {
                SEE_DREZEL -> "first"
                SEARCH_BUSH -> "again"
                AMBUSHED -> "attacked"
                SEE_ROALD -> "varrock"
                else -> "edicts"
            })
        }
        label("first")
            player("Hey, Drezel. Veliaf sent me. Apparently there have been some strange goings on which you need me to investigate.")
            player("Actually, that's a bit odd isn't it? Because in Morytania, strange is the order of the day. I'd have been more surprised if there had been reports of things getting back to normal!")
            npc("I'm glad you're keeping your sense of humour. It will help you to maintain mental clarity while dealing with the tasks you've been given.")
            player("Well there's no shortage of tasks for me. Once I'm done here I have to go and speak to King Roald, or rather, Roald. We've been on first name terms for quite a while now. Funny that, eh?")
            player("To think, a lowly adventurer like me having friends like you and the king. Still, at least I haven't lost my common touch.")
            player("But anyway, what do you need from me?")
            exec { player, _ -> DarknessOfHallowvale.setStage(player, SEARCH_BUSH) }
            npc("Ivan mentioned that he heard some strange noises recently out in front of the temple. Could you have a look and make sure there's nothing funny going on?")
            goto("opts")
        label("again")
            player("Sorry, Drezel, what did you want me to do again?")
            npc("Ivan mentioned that he heard some strange noises recently out in front of the temple. Could you have a look and make sure there's nothing funny going on?")
            goto("opts")
        label("opts")
            options(
                DialogueOption("when", "When and where were these noises heard?"),
                DialogueOption("you", "Did you hear the noises as well?"),
                DialogueOption("seen", "Has anyone seen or reported anything unusual?"),
                DialogueOption("ivan", "How is Ivan? Is he okay?"),
                DialogueOption("end", "Okay, will do."),
            )
        label("subopts")
            options(
                DialogueOption("when", "When and where were these noises heard?"),
                DialogueOption("you", "Did you hear the noises as well?"),
                DialogueOption("seen", "Has anyone seen or reported anything unusual?"),
                DialogueOption("ivan", "How is Ivan? Is he okay?"),
                DialogueOption("end", "Okay, thanks."),
            )
        label("when")
            npc("Ivan said he heard them throughout the day, but usually when things were very quiet. We both looked around near the temple but we didn't find anything.")
            npc("We were both a bit nervous about going any further west than the steps.")
            player("Do you think the noises could have come from beyond the steps? I mean, from further west?")
            npc("It's certainly possible and more than likely. I'd be grateful if you could extend your search as wide as you can.")
            goto("subopts")
        label("you")
            npc("I must confess, I have heard some strange things around here recently. Like hushed voices.")
            player("So, maybe Ivan was whispering to you?")
            npc("They didn't sound human!")
            player("Right! That's different! What did they sound like?")
            npc("Very gruff. almost animal-like in fact.")
            player("Hmmm, never fear, ${player.nm()} is here! I'll work this out Drezel, don't you worry!")
            goto("subopts")
        label("seen")
            npc("Unfortunately, they have. Several people have gone missing from the local limestone mining area.")
            npc("Other locals have reported seeing shadowy figures in the Silvaria pass. Could just be an enterprising, though perhaps ruthless, bunch of brigands. If it is, simply give them a taste of Misthalin law and order.")
            player("And if it turns out to be more than that?")
            npc("Well then, my friend, I will pray that Saradomin's blessings be upon you and that he guides your actions and keeps you safe from harm.")
            player("How incredibly reassuring!")
            npc("Don't take that tone with me! Saradomin's powers are not to be underestimated.")
            goto("subopts")
        label("ivan")
            npc("He's as well as can be expected considering the circumstances. He's a very confused young man at the moment what with the shadowy events that started his life.")
            npc("Both his parents died in the Sanguinesti region, though he still holds hope that they may be found alive.")
            npc("The death of Sani has really affected him as well. Like him, she was an orphan. They had a lot in common.")
            player("It's all so tragic. I wish there was something I could do for him.")
            npc("Well, you brought him here, which was very brave. He's very grateful to you. It's remarkable, really. He has this inner calmness that I find so very affecting.")
            npc("His studies go well and he has Saradomin's blessings, it's clear to see. I would see him as a worthy successor as protector of Paterdomus. When all of his teachings are done, naturally.")
            goto("subopts")
        label("attacked")
            npc("Hello, ${player.nm()}. Did you find anything out nearby?")
            player("Perhaps a bit too much!")
            npc("How do you mean, ${player.nm()}?")
            player("I was attacked from behind!")
            npc("Did you see the assailants?")
            player("Not clearly, but I believe they could have been werewolves.")
            npc("This is terrible, terrible news! They have found a way to get across the Salve!")
            player("I know, it's very worrying.")
            npc("I must make immediate preparations and meet with other members of my order. You must hurry directly to King Roald and impart this information to him.")
            npc("Here, take these runes. They should help you to return to Varrock faster.")
            exec { player, _ ->
                addItemOrDrop(player, DarknessOfHallowvale.LAW_RUNE, 1); addItemOrDrop(player, DarknessOfHallowvale.AIR_RUNE, 3)
                addItemOrDrop(player, DarknessOfHallowvale.FIRE_RUNE, 1); DarknessOfHallowvale.setStage(player, SEE_ROALD)
            }
            item(Item(DarknessOfHallowvale.LAW_RUNE), Item(DarknessOfHallowvale.AIR_RUNE), "Drezel gives you some runes.")
            player("Very well, I'll make my way to Varrock and bid you good luck.")
            npc("Likewise, ${player.nm()}.")
        label("varrock")
            npc("Hello, ${player.nm()}. Have you been to Varrock yet?")
            player("Not yet, sorry. What should I do again?")
            npc("You need to warn King Roald about possible incursions into Misthalin from Morytania.")
            player("Ah yes, quite right. Thanks for reminding me.")
        label("edicts")
            npc("Hello, ${player.nm()}. Have you been to Varrock yet?")
            player("I have. King Roald isn't able to send troops for our fight against the Drakans. Apparently, some Guthixian edicts need to be scrutinised in more detail or else the balance will be affected?")
            npc("Oh dear! I once did some studying of the edicts. I can see why the king and his advisors are cautious.")
            goto("e_opts")
        label("e_opts")
            options(
                DialogueOption("e_now", "What should I do now?"),
                DialogueOption("e_explain", "Can you explain a little about the Guthixian edicts?"),
                DialogueOption("end", "Okay, thanks."),
            )
        label("e_now")
            npc("The Myreque will need to know all that you have experienced so far. You should report to Veliaf when you can.")
            goto("e_opts")
        label("e_explain")
            npc("Well, only a little. The followers of Guthix make all sorts of wild claims where he is involved. Those of us who serve Saradomin know that these claims are mostly baseless.")
            npc("What we do know is that Guthix is a god of nature and balance. We believe him to be of average power. Enough to pay attention to, but nothing compared to the strength of Saradomin.")
            npc("It is said that long ago, back when the gods walked these lands with us, a great war was fought called the God Wars.")
            npc("The stories say the war lasted for thousands of years and that the carnage saw the world forever changed.")
            npc("The followers of Guthix claim that this war ended when Guthix awoke from his slumber and banished the other gods, leaving the world to mortals.")
            npc("This is likely not the true version of events. Guthixians also claim that it was Guthix himself who made the world. Obviously, that is not correct.")
            player("So where do these edicts come in?")
            npc("They were apparently created at the end of the God Wars to ensure that the world never sees a conflict like that again.")
            npc("The edicts state that no single god should be allowed to gain enough power to become dominant. Instead, a balance must be kept between the gods and their servants.")
            npc("If the balance is not kept, the followers of Guthix will try to intervene. If they are unable to restore balance, they will supposedly awaken Guthix from his slumber beneath the earth.")
            npc("Once he awakens, they say he will remake the world, destroying civilisation as we know it.")
            npc("It's just a story of course. All made up by the Guthixians to help them feel relevant.")
            player("But if the edicts are just made up, what's the risk?")
            npc("Well when there's threats of the world being remade, you can't be too careful. It is wise to be cautious. After all, wisdom is one of Saradomin's greatest strengths.")
            goto("e_opts")
        label("end")
    }

    companion object {
        /** Drezel's business with the quest: from Veliaf's errand until the king has been seen and reported. */
        fun wants(player: Player) = stage(player) in SEE_DREZEL..ROALD_SPOKEN
    }
}

/** King Roald and his advisor Aeonisig Raispher on Morytania. */
class RoaldHallowvaleDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Greetings, your majesty.")
        options(
            DialogueOption("morytania", "Talk to the king about Morytania.", skipPlayer = true),
            DialogueOption("else", "Talk about something else.", skipPlayer = true),
        )
        label("else")
            exec { player, npc -> RoaldHallowvaleDialogue.ordinary(player, npc) }
        label("morytania")
            exec { player, _ ->
                loadLabel(player, when (stage(player)) {
                    in SEE_DREZEL until SEE_ROALD -> "busy"
                    SEE_ROALD -> "grave"
                    else -> "again"
                })
            }
        label("busy")
            player("I must speak with you on a matter of grave importance.")
            npc("I'm very sorry, but I'm currently rather busy. Apparently old Drezel is having a bit of bother near Paterdomus and I have to try and sort someone out to go and visit him.")
            npc("I don't suppose you would fancy popping in and seeing him, would you?")
            player("Oh, Veliaf asked me to pay him a visit, actually. I guess I could go and meet with him.")
            npc("That would be very good indeed. Your king commends you!")
        label("grave")
            exec { player, npc -> HallowvaleListeners.summonAeonisig(player, npc) }
            player("I must speak with you on a matter of grave importance.")
            npc("Certainly. What seems to be the problem?")
            player("I've witnessed a great many terrible things happening in Morytania, some of which could be happening in Misthalin before long!")
            npc("This sounds pretty grave, please go on.")
            player("I have been helping a collection of brave freedom fighters called the Myreque for some time now. They've been fighting against the vampyres and their ruler, Lowerniel Drakan.")
            npc("We're all too aware of Drakan and his vampyres. What risk do they pose to Misthalin though?")
            player("In Morytania, Drakan and his kin farm humans for their blood! People, my lord, like your own loyal subjects!")
            player("It's not just the citizens of Morytania at risk though. It seems that werewolves have been kidnapping people from this side of the Salve to be used as blood tithes for the vampyres!")
            npc("This is awful! Yes, yes of course, we must do something!")
            npc(AEONISIG, "I would beg my lord not to give in so easily to his very compassionate nature. We know not if these people are loyal Saradomin supporters, my liege.")
            npc("Oh yes, we need to consider that as well. You're right of course, Aeonisig. Do you know if these people follow Saradomin?")
            player("I am not certain, but surely this isn't the issue? They are in dire need...")
            npc(AEONISIG, "As are many, my young friend. Is the king meant to leave Misthalin unguarded on the whim of some errant adventurer?")
            player("But you don't understand! It's not just about the people of Morytania. Like I say, there were werewolves in Misthalin!")
            npc("I dare say you gave fight and slaughtered the foul beasts where they stood!")
            player("I'm sad to say that I did not. I had no chance. I was knocked unconscious before I could properly react. Please, Misthalin must come to the aid of the people of Morytania.")
            player("The Myreque cannot fight this battle against the vampyres by themselves!")
            npc("Yes, yes! I will ready my army and prepare to enter Morytania via Paterdomus. Morytania has for too long threatened the borders of Misthalin.")
            npc(AEONISIG, "My lord, this course of action will lead to very severe consequences! Your interference in Morytania will likely upset the balance and could send the world into another cataclysmic God War.")
            npc("But Drakan has invaded Misthalin! I must respond!")
            npc(AEONISIG, "There is no proof that Drakan has invaded Misthalin, my lord!")
            player("Yes there is! I saw it with my own eyes!")
            npc(AEONISIG, "Being knocked out by agents unknown does not constitute evidence. In fact, it's something that the most inexperienced of local folk could accomplish!")
            npc("But I can't just stand here and do nothing, Aeonisig! I must try to help if I can.")
            npc(AEONISIG, "I am afraid with the Guthixian edicts regarding religious balance, there is little else we can do.")
            player("Guthixian edicts?")
            npc(AEONISIG, "Indeed. They were put in place by Guthix himself at the end of the God Wars. At least, so his followers claim. All of us must abide by them, lest the world fall into ruin again.")
            npc("What a load of tosh!")
            npc(AEONISIG, "An apt description, my lord. The edicts are likely to be little more than propaganda created by the followers of Guthix.")
            npc("Well then what's the issue?")
            npc(AEONISIG, "The edicts need closer study before we can be sure.")
            npc("But that will take ages, we need to act now!")
            npc(AEONISIG, "As you say, it will take some time. We now pay the price for our lack of foresight in letting Guthixian edicts restrict the might of Saradomin's will.")
            npc("Yes, yes, but we can start to make amends for that now, can't we?")
            npc(AEONISIG, "Yes sire, there are some papers to sign, but essentially we can start work on this right away.")
            player("Signing papers! Is that the sum of the aid that Misthalin can provide to Morytania?")
            npc(AEONISIG, "Hold your disrespectful tongue! How dare you address the king in that way? We should throw you in the stocks!")
            exec { player, _ -> DarknessOfHallowvale.setStage(player, ROALD_SPOKEN) }
            npc("I am sorry, but Aeonisig is my advisor, and what he says, while it pains me, is the truth. However, I will enact a mercenary protocol.")
            npc("This will allow all able-bodied men to fight in the defence of Misthalin for glory and spoils. You will find that many sword arms from Misthalin should soon join the resistance force.")
            npc("In the meantime, we will look into the Guthixian edicts and find a way to rid ourselves of Drakan for good.")
            goto("q")
        label("q")
            options(
                DialogueOption("now", "What should I do now?"),
                DialogueOption("troops", "Why can't you send troops to Morytania?"),
                DialogueOption("protocol", "What is a mercenary protocol?"),
                DialogueOption("aid", "When can you send aid to Morytania?"),
                DialogueOption("end", "Okay, thanks."),
            )
        label("now")
            npc("That is for you to decide, but I would assume that you'd want to report back to your comrades in Morytania.")
            npc("If they're relying on support from Misthalin, you'll need to let them know that it might take some time before that happens.")
            player("So I came all this way for nothing?")
            npc(AEONISIG, "Is it nothing then to have an audience with the king? Your lack of respect astonishes me. How you have survived so long with such disgraceful manners is nothing short of a miracle!")
            player("Sorry. I had just hoped for so much more.")
            npc("Well then, I must try to do something to satisfy you. I will have my advisor Aeonisig teleport you to Paterdomus so that you are more quickly on your way. Will you accept my offer?")
            goto("tele")
        label("tele")
            options(
                DialogueOption("yes", "Yes thanks. I'll accept the free teleport."),
                DialogueOption("no", "No thanks. I've other things to do here."),
            )
        label("yes")
            npc("Very good. My advisor, Aeonisig, will teleport you back. The best of luck to you.")
            npc(AEONISIG, "Prepare yourself for teleport!")
            exec { player, _ -> HallowvaleListeners.teleother(player) }
        label("no")
            npc("Very well. Come back if you change your mind.")
        label("troops")
            npc("The Guthixian edicts supposedly exist to ensure a balance is kept when it comes to religious and spiritual beliefs in the world. At the moment, things are considered to be in balance.")
            npc("Misthalin is a Saradominist region, but Morytania is filled with creatures of Zamorak. A war between our two regions would be considered a war between Saradomin and Zamorak.")
            npc("If I send troops to Morytania, there is risk that the balance will be disrupted. Many followers of Guthix are apparently bound by oath to fight to keep the balance.")
            npc("It is said that when all three sides are joined in war, Guthix will 'reawaken and remake the world without mercy for the pain of beast or man.'")
            player("Is that really true?")
            npc("Personally, I don't think so. However, Aeonisig does not feel we should risk it until we can do further research on the Guthixian edicts.")
            goto("q")
        label("protocol")
            npc("It means that people can fight with the blessings of the king in defence of the kingdom.")
            npc("Normally, if a force is amassed, they may be considered a threat to Misthalin's national security. We'd have to send the army to disband them.")
            npc("However, a mercenary protocol allows a group to form a mercenary company. They are allowed certain rights so long as they operate within the law.")
            npc("The Guthixian edicts prevent us from doing too much at this point, but this situation in Morytania requires some action. Unfortunately, this is the best thing I can think of at the moment.")
            goto("q")
        label("aid")
            npc("It depends on how long it takes the Church of Saradomin to read through the Guthixian edicts and return with an answer on how to proceed.")
            player("What part does Guthix play in all this?")
            npc("Guthixian edicts rule over those of all other religions. Many followers of Guthix claim that the edicts have largely controlled the peace that Misthalin has experienced for so many years.")
            npc("Apparently, some followers of Guthix have sworn an oath to perform ceremonies to try and re-awaken Guthix if the edicts are broken.")
            npc("They say that peace and tolerance are needed to maintain the balance. I've no doubt it's all a load of rubbish, but we can't proceed until we are sure.")
            goto("q")
        label("again")
            exec { player, npc -> HallowvaleListeners.summonAeonisig(player, npc) }
            options(
                DialogueOption("stand", "Does your offer of a teleport still stand?"),
                DialogueOption("ask", "I'd like to ask a few questions if I may?"),
            )
        label("stand")
            npc("Certainly, are you ready now?")
            goto("tele")
        label("ask")
            npc("Certainly, go ahead.")
            goto("q")
        label("end")
    }

    companion object {
        /** The king has business with the quest from Veliaf's errand until his teleport is taken. */
        fun wants(player: Player): Boolean {
            val s = stage(player)
            return s in SEE_DREZEL until SEE_ROALD && s < AMBUSHED || s == SEE_ROALD || s >= ROALD_SPOKEN && s < COMPLETE && !getAttribute(player, ATTR_ROALD_TELEPORT, false)
        }

        /** "Talk about something else": the king's usual plugin, once, without coming back here. */
        fun ordinary(player: Player, npc: core.game.node.entity.npc.NPC) {
            setAttribute(player, "hallowvale:roald-skip", true)
            runTask(player, 1) { player.dialogueInterpreter.open(npc.id, npc) }
        }
    }
}

/** The cats of Meiyerditch, for a player wearing a catspeak amulet. */
class MeiyerditchCatDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("place", "What is this place?"),
            DialogueOption("how", "How are you doing?"),
            DialogueOption("smell", "What's that awful smell?"),
            DialogueOption("long", "How long have you been here?"),
            DialogueOption("end", "Okay, thanks."),
        )
        label("place")
            npc("It's a desolate, sad place... The peoples here seldom feed me - take me with you!")
            player("I'm sorry, I can't take you with me, but I will help if I can.")
            goto("again")
        label("how")
            npc("Not well, I have to ssssssay, but you look healthy. I wish I were healthy like you.")
            goto("again")
        label("smell")
            npc("*Sniff, sniff* I don't think it's me. All I can smell is dirty vyrewatches tithing the poor humans.")
            goto("again")
        label("long")
            npc("As long as I can remember. So far we've not found any way out of this place, and after all, we couldn't leave these poor humans to fend for themselves.")
            goto("again")
        label("again")
            options(
                DialogueOption("place", "What is this place?"),
                DialogueOption("how", "How are you doing?"),
                DialogueOption("smell", "What's that awful smell?"),
                DialogueOption("long", "How long have you been here?"),
                DialogueOption("end", "Okay, thanks."),
            )
        label("end")
    }
}
