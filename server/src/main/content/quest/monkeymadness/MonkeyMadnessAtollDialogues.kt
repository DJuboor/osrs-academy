package content.quest.monkeymadness

import content.quest.monkeymadness.MonkeyMadness.Companion.ATTR_CAUGHT
import content.quest.monkeymadness.MonkeyMadness.Companion.ATTR_CHILD
import content.quest.monkeymadness.MonkeyMadness.Companion.ATTR_FOUGHT
import content.quest.monkeymadness.MonkeyMadness.Companion.ATTR_ZOOK_BONES
import content.quest.monkeymadness.MonkeyMadness.Companion.ATTR_ZOOK_DENTURES
import content.quest.monkeymadness.MonkeyMadness.Companion.ATTR_ZOOK_GOLD
import content.quest.monkeymadness.MonkeyMadness.Companion.ATTR_ZOOK_MOULD
import content.quest.monkeymadness.MonkeyMadness.Companion.ATTR_ZOOK_TALISMAN
import content.quest.monkeymadness.MonkeyMadness.Companion.BANANAS_FOR_CHILD
import content.quest.monkeymadness.MonkeyMadness.Companion.CHALLENGED
import content.quest.monkeymadness.MonkeyMadness.Companion.CHILD_BANANAS
import content.quest.monkeymadness.MonkeyMadness.Companion.CHILD_FED
import content.quest.monkeymadness.MonkeyMadness.Companion.CHILD_STRANGER
import content.quest.monkeymadness.MonkeyMadness.Companion.CHILD_TOY_LENT
import content.quest.monkeymadness.MonkeyMadness.Companion.CHILD_UNCLE
import content.quest.monkeymadness.MonkeyMadness.Companion.COMPLETE
import content.quest.monkeymadness.MonkeyMadness.Companion.DEMON_DEAD
import content.quest.monkeymadness.MonkeyMadness.Companion.DISGUISE_APPROVED
import content.quest.monkeymadness.MonkeyMadness.Companion.DISMISSED
import content.quest.monkeymadness.MonkeyMadness.Companion.GREEGREE
import content.quest.monkeymadness.MonkeyMadness.Companion.MET_GARKOR
import content.quest.monkeymadness.MonkeyMadness.Companion.MET_ZOOKNOCK
import content.quest.monkeymadness.MonkeyMadness.Companion.SIGIL
import content.quest.monkeymadness.MonkeyMadness.Companion.TRUSTED
import content.quest.recipefordisaster.Awowogei
import content.quest.recipefordisaster.AwowogeiFeastDialogue
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.GameWorld
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Ape Atoll's talk: the jailed gnomes, Karam in the grass, Sergeant Garkor behind Awowogei's house, Zooknock and his
 * sappers at the end of the dungeon (and what you hand them), the Elder Guards and Kruk at the throne room, Awowogei and
 * his advisers, the monkey child, the Ardougne zoo's minder and his monkeys, and the squad on the ledge. Lines are the
 * OSRS transcript. The plotters' scenes are chathead sequences.
 */
class MonkeyMadnessAtollDialogues : InteractionListener {
    override fun defineListeners() {
        on(NPCs.LUMO_1413, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, LumoDialogue(), node as NPC); return@on true }
        on(NPCs.BUNKDO_1415, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, BunkdoDialogue(), node as NPC); return@on true }
        on(NPCs.CARADO_1417, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, CaradoDialogue(), node as NPC); return@on true }
        on(NPCs.KARAM_1420, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, KaramDialogue(), node as NPC); return@on true }
        on(intArrayOf(NPCs.KARAM_1421, NPCs.KARAM_1422), IntType.NPC, "talk-to") { player, _ -> sendDialogue(player, "He seems too busy to talk."); return@on true }
        on(NPCs.GARKOR_1411, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, GarkorDialogue(), node as NPC); return@on true }
        on(NPCs.GARKOR_1412, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, GarkorLedgeDialogue(), node as NPC); return@on true }
        on(NPCs.ZOOKNOCK_1425, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, ZooknockDialogue(), node as NPC); return@on true }
        on(NPCs.ZOOKNOCK_1426, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, ZooknockLedgeDialogue(), node as NPC); return@on true }
        on(intArrayOf(NPCs.BUNKWICKET_1423, NPCs.WAYMOTTIN_1424), IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, SapperDialogue(), node as NPC); return@on true }
        on(intArrayOf(NPCs.ELDER_GUARD_1461, NPCs.ELDER_GUARD_1462), IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, ElderGuardDialogue(), node as NPC); return@on true }
        on(NPCs.KRUK_1441, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, KrukDialogue(), node as NPC); return@on true }
        on(MonkeyMadnessListeners.AWOWOGEI_SCENERY, IntType.SCENERY, "talk-to") { player, _ ->
            if (!MonkeyMadnessListeners.isMonkey(player)) sendMessage(player, "Awowogei pays you no attention.")
            else if (MonkeyMadness.stage(player) >= COMPLETE && Awowogei.wantsFeast(player)) {   // Recipe for Disaster: a monkey wearing the monkeyspeak amulet
                if (inEquipment(player, Items.MSPEAK_AMULET_4021)) DialogueLabeller.open(player, AwowogeiFeastDialogue(), NPC(NPCs.AWOWOGEI_1448, player.location))
                else sendDialogue(player, "You don't understand a word Awowogei says. Maybe you've forgotten to wear something...")
            }
            else DialogueLabeller.open(player, AwowogeiDialogue(), NPC(NPCs.AWOWOGEI_1448, player.location))
            return@on true
        }
        on(NPCs.UWOGO_1449, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, UwogoDialogue(), node as NPC); return@on true }
        on(NPCs.MURUWOI_1450, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, MuruwoiDialogue(), node as NPC); return@on true }
        on(NPCs.MONKEY_CHILD_1452, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, MonkeyChildDialogue(), node as NPC); return@on true }
        onUseWith(IntType.NPC, Items.MONKEY_TALISMAN_4023, NPCs.MONKEY_CHILD_1452) { player, _, child ->
            DialogueLabeller.open(player, MonkeyChildDialogue("toy_back"), child as NPC)
            return@onUseWith true
        }
        on(NPCs.MONKEY_MINDER_1469, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, MonkeyMinderDialogue(), node as NPC); return@on true }
        on(NPCs.MONKEY_1463, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, ZooMonkeyDialogue(), node as NPC); return@on true }

        // What you hand Zooknock: the amulet's three parts, and the greegree's two
        onUseWith(IntType.NPC, intArrayOf(Items.GOLD_BAR_2357, Items.MAMULET_MOULD_4020, Items.MONKEY_DENTURES_4006, Items.MONKEY_TALISMAN_4023, *MonkeyMadnessListeners.GREEGREE_BONES.keys.toIntArray()), NPCs.ZOOKNOCK_1425) { player, used, zooknock ->
            if (MonkeyMadness.stage(player) < MET_ZOOKNOCK) { sendMessage(player, "Zooknock has not asked you for anything yet."); return@onUseWith true }
            DialogueLabeller.open(player, ZooknockHandoverDialogue(used.id), zooknock as NPC)
            return@onUseWith true
        }
    }
}

/** Lumo in the jail: the welcome, the way out, and the heckling when the guards bring you back. */
class LumoDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when {
                MonkeyMadness.stage(player) >= COMPLETE -> loadLabel(player, "after")
                !getAttribute(player, "mm:lumo-met", false) -> loadLabel(player, "first")
                else -> loadLabel(player, "again")
            }
        }

        label("first")
            player("Hello?")
            npc("Hello - Who are you?")
            player("I am in the service of King Narnode Shareen. I have been sent here to locate the missing 10th squad of the Royal Guard.")
            npc("Well we're certainly missing home, I'll give you that.")
            player("How long have you been here?")
            npc("Oh, not for too long ... The jail guards keep us entertained every now and then too.")
            npc("Isn't that right Bunkdo?")
            npc(NPCs.BUNKDO_1415, "That's right Lumo. Remember the time when they got all confused when changing shifts?")
            npc("Oh yeah. Trefaji and Aberab - they're as dense as bricks. They do give mighty punches though.")
            npc(NPCs.BUNKDO_1415, "Indeed. My backside is still a little sore...")
            npc("Your backside??")
            npc(NPCs.BUNKDO_1415, "I turned around at the wrong time...")
            npc(NPCs.CARADO_1417, "Serves you bloody right too.")
            npc("Now, now lads, watch your language. You'll have to excuse them, human, they're only soldiers!")
            npc(NPCs.CARADO_1417, "Excuse me -")
            player("Oh that's quite alright...")
            exec { player, _ -> setAttribute(player, "/save:mm:lumo-met", true) }
            npc("So human, what can we do for you?")
            goto("escape")
        label("again")
            npc("What can I do for you, human?")
            goto("escape")
        label("escape")
            player("Well I suppose I ought to help you escape.")
            npc(NPCs.BUNKDO_1415, "No, it's alright, laddie, we quite like it in here.")
            npc("Do your best to ignore him...")
            npc("To be fair human, you're not much help stuck in there.")
            player("Well how do I get out?")
            npc("Well, you can try picking the lock on your door. Watch out for the guards though.")
            npc("We've been trying to pick ours but we haven't been able to do so yet.")

        label("after")
            player("How did you get back in there?")
            npc("Simple: we got caught again.")
            player("Deliberately?")
            npc("Yes. We are working undercover here. Isn't that right, guys?")
            npc(NPCs.CARADO_1417, "Whatever you say, boss.")
            npc("See.")
    }

    companion object {
        /** The cell's commentary when the guards put you back; one line per visit, with the milestones. */
        fun heckle(player: Player, caught: Int) {
            val lumo = NPCs.LUMO_1413; val bunkdo = NPCs.BUNKDO_1415; val carado = NPCs.CARADO_1417
            val lines: List<Pair<Int, String>> = when (caught) {
                1 -> listOf(lumo to "Look - a newcomer. I'd say let me be the first to welcome you to Ape Atoll, but I see you've already met the welcoming party...")
                10 -> listOf(lumo to "Oh my god - ${if (player.isMale) "he's" else "she's"} been through here ten times now.", bunkdo to "And which god would that be, eh?", bunkdo to "You know what I mean...")
                15 -> listOf(bunkdo to "Fifteen times ... wait: is it fifteen?", carado to "Yup, it sure is.", lumo to "I'm beginning to lose count now.")
                20 -> listOf(lumo to "Twenty times! Give this kid an applause!", bunkdo to "Lumo, you're beginning to irritate me. Imagine what it's like for them.")
                50 -> listOf(lumo to "Fifty times a loser! I don't believe it!", bunkdo to "Wahey - party hats all round!", bunkdo to "I was only kidding...")
                100 -> listOf(lumo to "One hundred times... It's just not real anymore.", bunkdo to "I think we should give ${MonkeyMadnessGnomeDialogues.him(player)} a prize.", lumo to "You're right. I know just the thing.", bunkdo to "No... not the..", carado to "Monkey corpse stuffed with seaweed!?")
                else -> when (RandomFunction.random(12)) {
                    0 -> listOf(lumo to "And another one ... eats the dirt.", carado to "The phrase is 'bites the dust' Lumo...")
                    1 -> listOf(lumo to "You know, we could try and break out ourselves.", bunkdo to "No... don't be silly. We're here to be rescued, after all.")
                    2 -> listOf(lumo to "Carado - are you thinking what I'm thinking?", carado to "Only if it involves 3 tonnes of ice-cream, a helium balloon and an inflatable pink gorilla...", lumo to "... a 'no' would have sufficed.")
                    3 -> listOf(lumo to "Ouch. That must have hurt.")
                    4 -> listOf(lumo to "... and that completes our tour of the Jail of the Future. Please remember to use your conveniently located and totally pickable cell-door to exit.")
                    5 -> listOf(lumo to "Bunkdo?", bunkdo to "Yeah?", lumo to "Do you ever look up at the stars at night and think about just how insignificant all of this is?", bunkdo to "Stars? You can look UP??", carado to "And I thought 'night' was just a rumour...")
                    6 -> listOf(lumo to "Have you noticed how they all look the same?", carado to "And they all seem to have the same clothes...", bunkdo to "Spooky.")
                    7 -> listOf(lumo to "Bunkdo?", bunkdo to "Yeah?", lumo to "You know - I've noticed something.", bunkdo to "What's that?", lumo to "No matter how many monkeys these people seem to kill, there are never any fewer of them...", bunkdo to "That's just the Way of the World, Lumo.")
                    8 -> listOf(lumo to "Have we seen this one before?", carado to "I'm not sure - I'm beginning to lose track.")
                    9 -> listOf(lumo to "You know, you should really try to avoid being captured.", bunkdo to "I think ${MonkeyMadnessGnomeDialogues.he(player)} knows that Lumo...")
                    10 -> listOf(lumo to "... and that's how I saved Narnode from the fire-breathing gnome-eating lizard-dragon-king of Jool.", bunkdo to "You know - everytime I hear that story it seems less and less convincing...")
                    else -> listOf(lumo to "Hey guys, look who's here.")
                }
            }
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    for ((id, text) in lines) npc(id, text)
                    if (caught == 100) {
                        exec { p, _ -> addItemOrDrop(p, Items.STUFFED_MONKEY_3169) }
                        item(Item(Items.STUFFED_MONKEY_3169), "Lumo throws you a seaweed stuffed monkey corpse.")
                    }
                }
            }, NPC(lumo, player.location))
        }
    }
}

class BunkdoDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("What are you looking at then? Never seen a Gnome in a Monkey jail before?")
        player("Not before I came here, no...")
    }
}

class CaradoDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Well I'm not complaining - this jail cell is larger than my room in the Grand Tree! It is a little sparse however...")
        exec { player, _ -> loadLabel(player, if (MonkeyMadness.stage(player) >= COMPLETE) "after" else "soon") }
        label("soon")
            player("We'll get you out of there soon enough.")
            npc("No hurries...")
        label("after")
            player("We'll get you out of there soon enough.")
            npc("I'm meant to be here now. We're working undercover.")
    }
}

/** Karam, the squad's assassin, in the long grass behind the jail. */
class KaramDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (MonkeyMadness.stage(player) >= COMPLETE) "after" else "first") }

        label("first")
            player("Hello? Is anybody there?")
            npc("That depends on who is asking...")
            player("I am in the service of King Narnode Shareen. I have been sent here to locate the missing 10th squad of the Royal Guard.")
            npc("I see. As you can see, this is a dangerous place to be.")
            player("It certainly is ... who are you?")
            npc("Karam, 10th squad, Royal Guard. High Assassin at your service.")
            goto("menu") // a label is a stage of its own: the line above does not run on into it
        label("menu")
            options(DialogueOption("doing", "What are you doing here?"), DialogueOption("unseen", "How do you remain unseen?"),
                DialogueOption("everywhere", "How can you be everywhere?"), DialogueOption("end", "I'll be back later."))
        label("doing")
            npc("I am thinking of a way to free my friends. In the meantime, I am helping those who further my cause.")
            goto("menu")
        label("unseen")
            npc("I have been gifted by Zooknock, our squad mage. I have saved his life on a number of occasions.")
            player("Is there any way I could be like that?")
            npc("Your best chance is to hide in this grass, human.")
            goto("menu")
        label("everywhere")
            npc("I move quickly.")
            goto("menu")

        label("after")
            player("What are you doing now?")
            npc("My squad and I are to remain on this island in secret. The monkeys think we are trying to break our friends out of the jail, but we are just biding our time.")
        label("end")
    }
}

/** Sergeant Garkor, listening behind Awowogei's house. */
class GarkorDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = MonkeyMadness.stage(player)
            when {
                stage < MET_GARKOR -> loadLabel(player, "first")
                stage < GREEGREE -> loadLabel(player, "hurry")
                stage == GREEGREE && !MonkeyMadnessListeners.isMonkey(player) -> loadLabel(player, "made")
                stage == GREEGREE && !MonkeyMadnessListeners.isKaramjanMonkey(player) -> loadLabel(player, "wrong")
                stage == GREEGREE -> loadLabel(player, "right")
                stage < TRUSTED -> loadLabel(player, "seek")
                stage == TRUSTED -> loadLabel(player, "plot")
                stage == SIGIL -> loadLabel(player, "sigil_menu")
                stage < COMPLETE -> loadLabel(player, "report")
                else -> loadLabel(player, "after")
            }
        }

        label("first")
            player("Hello?")
            npc("A fine day you have chosen to visit this hellish island, human.")
            player("Good day to you too Sergeant. I've been sent by your King Narnode to -")
            npc("Investigate the circumstances surrounding the mysterious disappearance of my squad. Yes, I know.")
            player("How did you know that?")
            npc("The King and I are still in communication, albeit sporadic. I decided I need a human of your calibre to assist me. It is pleasing to see you are still alive.")
            player("Why do you need a human?")
            npc("There is more going on than meets your eye, human. Did you not find it strange that an entire squad be sent to decommission a shipyard?")
            player("Well -")
            npc("Indeed. But there are more pressing matters at hand. Three of my squad have been captured and placed in the jail. They are watched over by somewhat overpowering guards.")
            npc("Before we can resume our original mission we must rescue them.")
            player("I know about the guards - I had to sneak out between the change of shifts.")
            npc("Trust me; we too have considered this, but whilst it is possible for one, it is near impossible for three.")
            npc("We have considered many things. I have my squad mage and sappers working below us right now. My, assassin Karam, is operating in the village itself.")
            npc("I remain here so that I may overhear Awowogei's plans.")
            player("Awowogei?")
            npc("The self-proclaimed ruler of the island. I have been listening to him for some time now. I believe we will incur a minimum of casualties if we have an insider - a monkey working for us.")
            player("Have you seen these monkeys? You could never convince them to work for you!")
            npc("I wasn't suggesting convincing them, human, but you.")
            player("Don't be ridiculous! I'm a human - not a monkey!")
            npc("Do not be so sceptical ... you humans are considered to be quite closely related to monkeys.")
            player("Yes, but -")
            npc("Go and see my squad mage, Zooknock. Tell him I have asked you to be 'disguised' as a monkey so that you may infiltrate the village. As you will see, he is something of an expert on the subject.")
            player("I can't even communicate with the monkeys!")
            npc("Just go and find my squad mage, human.")
            exec { player, _ -> MonkeyMadness.setStage(player, MET_GARKOR) }

        label("hurry")
            npc("Have you spoken to Zooknock about the monkey disguise yet?")
            player("No, not yet.")
            npc("You must hurry. He is working somewhere beneath the Ape Atoll.")

        label("made")
            npc("Have you spoken to Zooknock about the monkey disguise yet?")
            player("Yes - I've now made an amulet of monkey speak and a monkey greegree.")
            npc("Very good. In a moment, speak to me through your monkey disguise so that I may judge how good it is.")

        label("wrong")
            npc("My my, Zooknock has outdone himself this time. You do look very much like a monkey you know.")
            player("I know.")
            npc("However, you look like the wrong sort of monkey. My plan requires that you look like one of the monkeys of mainland Karamja.")
            player("What exactly is your plan?")
            npc("When the time comes, you are to pretend you are an envoy from the monkeys of Karamja and that you are seeking an alliance.")
            player("How do you know this will work?")
            npc("As I said, I've been listening to Awowogei for some time now. Come back when you look like one of the Karamjan monkeys.")

        label("right")
            npc("My my, Zooknock has outdone himself this time. You do look very much like a monkey you know.")
            player("I know.")
            npc("And by happy coincidence you appear to be just the right sort of monkey.")
            exec { player, _ -> MonkeyMadness.setStage(player, DISGUISE_APPROVED) }
        label("seek")
            npc("I need you now to seek audience with Awowogei. Claim you are an envoy from the monkeys of Karamja and are seeking an alliance.")
            npc("You must win his trust if we are to succeed.")

        label("plot")
            npc("Well done on winning Awowogei's trust. I overheard everything from here.")
            npc("However, your efforts may be in vain...")
            player("What do you mean?")
            npc("Progress in the caves has been slow. Whilst you were in Ardougne, Bunkwicket and Waymottin overheard a slightly disturbing conversation.")
            player("Who was speaking? What was said?")
            npc("Listen closely whilst I narrate the details...")
            line("Somewhere far below the Ape Atoll...")
            npc(NPCs.GLO_CARANOCK_1427, "Good evening, Awowogei.")
            npc(NPCs.AWOWOGEI_1448, "It is always dark here, Gnome. Why have you asked to see me in private?")
            npc(NPCs.WAYDAR_1408, "Caranock and I have a suggestion to make.")
            npc(NPCs.AWOWOGEI_1448, "Then be quick about it.")
            npc(NPCs.WAYDAR_1408, "The foot soldiers of the Royal Guard in your jail...")
            npc(NPCs.GLO_CARANOCK_1427, "Would it not be easier if they were somehow just to ... die?")
            npc(NPCs.AWOWOGEI_1448, "Why would I want to do that? Your king would declare war on my island.")
            npc(NPCs.GLO_CARANOCK_1427, "I can assure you he will not. We will lay the blame at the humans' feet.")
            npc(NPCs.GLO_CARANOCK_1427, "Narnode will indeed declare war: not against you, but against humankind.")
            npc(NPCs.WAYDAR_1408, "You are of course welcome to your share of the profits.")
            npc(NPCs.AWOWOGEI_1448, "Intriguing. I have recently secured an alliance with the northern monkeys, which may prove useful.")
            npc(NPCs.AWOWOGEI_1448, "What would you have me do?")
            npc(NPCs.GLO_CARANOCK_1427, "Kill the foot soldiers and the rest of the 10th squad. My superior has sent you a few tricks which may prove useful.")
            npc(NPCs.AWOWOGEI_1448, "Such as?")
            npc(NPCs.GLO_CARANOCK_1427, "High magic: the ability to summon the entire 10th squad to a single location. And -")
            npc(NPCs.AWOWOGEI_1448, "Even those who escaped?")
            npc(NPCs.GLO_CARANOCK_1427, "Yes. And of course, you will also receive access to one of his 'pets'.")
            npc(NPCs.GLO_CARANOCK_1427, "You must be careful with these, as you have only one use of each. Ensure you set your trap well - none must survive lest they spread the truth.")
            npc(NPCs.WAYDAR_1408, "What of my human?")
            npc(NPCs.AWOWOGEI_1448, "What human??")
            npc(NPCs.GLO_CARANOCK_1427, "Ignore ${MonkeyMadnessGnomeDialogues.him(player!!)}. My colleague's official mission was to look after a human in the area, but don't worry: it is probably dead already.")
            npc(NPCs.AWOWOGEI_1448, "I should hope so, for both of your sakes.")
            npc(NPCs.AWOWOGEI_1448, "Very well. I shall let you know when I have dealt with the Royal Guard.")
            npc(NPCs.GLO_CARANOCK_1427, "Good luck, Awowogei.")
            npc(NPCs.AWOWOGEI_1448, "With access to one of Glough's 'pets', I don't think I'll need it...")
            line("Monkey Madness: Chapter 4", "", "The Final Battle")
            player("What shall we do?")
            npc("Zooknock and I have come up with a plan.")
            player("What kind of a plan?")
            npc("I hope you were listening closely. The teleportation spell that was provided will teleport ALL of the 10th squad, no matter where we may be.")
            npc("In effect, the spell will break Lumo, Bunkdo and Carado out of the jail for us.")
            player("But you will be teleported straight into whatever trap they have prepared!")
            npc("Indeed. This is where you come in. Do not forget that we are the 10th squad of the Royal Guard, and that we are more than capable of holding our own.")
            npc("With your assistance, we should be able to defeat whatever is thrown at us.")
            player("But how will I join you?")
            npc("Simple. We fool the teleportation spell that you are in fact a member of our squad.")
            player("What?")
            npc("Zooknock knows Glough's grasp of magic well. He believes the spell is linked to the sigils that all of our squad carry.")
            npc("It is these sigils that identify us as a member of the squad.")
            exec { player, _ -> addItemOrDrop(player, Items.TENTH_SQUAD_SIGIL_4035); MonkeyMadness.setStage(player, SIGIL) }
            item(Item(Items.TENTH_SQUAD_SIGIL_4035), "Garkor hands you some kind of medallion.")
            npc("Welcome to the 10th squad, ${player!!.username}.")
            player("What is it?")
            npc("It is a replica Waymottin has made of our squad sigils. If you wear that when the spell is cast, you will be summoned along with the rest of us.")
            npc("You should prepare. Collect your thoughts and belongings and then wear the sigil. Hurry, human, we do not wish to enter this fight without you.")
            player("All I have to do is wear this sigil?")
            npc("Yes - but do not do so until you are ready.")
            goto("sigil_menu") // a label is a stage of its own: the line above does not run on into it

        label("sigil_menu")
            options(DialogueOption("now", "What should I do now?"), DialogueOption("enemy", "What kind of enemy do we face?"),
                DialogueOption("lost", "I've lost the sigil.", "I've lost the sigil...", optionIf = { p, _ -> !inEquipmentOrInventory(p, Items.TENTH_SQUAD_SIGIL_4035) }))
        label("now")
            npc("Collect your thoughts and belongings and then wear our squad sigil. Hurry, human, we do not wish to enter this fight without you.")
        label("enemy")
            npc("I don't know. I truly don't know.")
        label("lost")
            npc("For all your power, your kind are exceptionally foolish. You must seek out Waymottin and ask him to make a replica. I have no spares.")

        label("report")
            npc("You should report to King Narnode immediately. Tell him that the 10th squad still survives and has suffered no casualties.")

        label("after")
            player("What are you doing now?")
            npc("My squad and I are to remain on this island as undercover operatives. I am collecting information on Awowogei and his policies.")
    }
}

/** Garkor on the ledge: fight first, then the dismissal. */
class GarkorLedgeDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (MonkeyMadness.stage(player) == DEMON_DEAD) "won" else if (MonkeyMadness.stage(player) >= DISMISSED) "report" else "fight") }
        label("fight")
            npc("Stop talking and start fighting!")
        label("won")
            npc("Well done, human! For a second there, I thought we would fail.")
            player("Well, we made it.")
            npc("Indeed we did - and with no casualties either.")
            npc("You should report to King Narnode immediately. Tell him that the 10th squad still survives and has suffered no casualties.")
            player("Rest assured, I will do so. How do I leave this place?")
            npc("Speak to Zooknock. He will arrange for you to leave.")
            exec { player, _ -> MonkeyMadness.setStage(player, DISMISSED) }
        label("report")
            npc("Speak to Zooknock. He will arrange for you to leave.")
    }
}

/** Zooknock on the ledge. */
class ZooknockLedgeDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (MonkeyMadness.stage(player) >= DISMISSED) "leave" else "fight") }
        label("fight")
            npc("Stop talking and start fighting!")
        label("leave")
            npc("Well done, human. Bear with me now.")
            exec { player, _ -> MonkeyMadnessListeners.leaveLedge(player) }
    }
}

/** Zooknock, the squad mage, at the end of the dungeon. */
class ZooknockDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = MonkeyMadness.stage(player)
            when {
                stage >= MET_ZOOKNOCK -> loadLabel(player, "menu")
                stage >= MET_GARKOR && getAttribute(player, "/save:mm:zook-story", false) -> loadLabel(player, "sent")
                stage < MET_GARKOR && getAttribute(player, "/save:mm:zook-story", false) -> loadLabel(player, "tunnelling")
                else -> loadLabel(player, "story")
            }
        }

        label("story")
            player("Hello?")
            npc("A human... here? What business have you on Ape Atoll?")
            player("I am on a mission for King Narnode Shareen of the Gnomes.")
            player("I have been sent to investigate the whereabouts of the 10th squad of his Royal Guard, which went missing during a recent mission to Karamja.")
            npc("Well you've found us - what's left of us, that is.")
            npc("I am Zooknock, the 10th squad mage. These are Bunkwicket and Waymottin, two of our finest sappers. I assume you will want to know how we got here?")
            player("Of course.")
            npc("Your story first, human. What possessed you to travel to this forsaken island?")
            player("I am currently in the service of your King. I was the human who exposed Glough's warfaring plans and defeated his demon.")
            player("As far as I understand, the 10th squad were sent to oversee the decommission of Glough's shipyard in east Karamja.")
            player("Rumour has it you were blown off course. The King worried as to your fate, and sent me to investigate.")
            npc("You were sent alone?")
            player("No, I have been accompanied by Flight Commander Waydar. We flew south on a special type of glider and landed on a small island to our east.")
            npc("The so called Crash Island. We left there one of our number, Lumdo, to guard our gliders until our return.")
            player("Yes, we have met. He ferried me across to the atoll.")
            npc("He did!? He was explicitly ordered to guard the gliders! How did this happen? Who is guarding the gliders now?")
            player("Waydar ordered him to leave his post. He is guarding the gliders himself.")
            npc("Flight Commander Waydar you said? For some reason that name is familiar...")
            player("So why are you here?")
            npc("The rumours are correct. We were indeed blown off course. Fortunately, we managed to find a small island to steer our gliders towards, else we surely would have drowned.")
            player("Then you gathered enough wood to fashion two boats. Your Sergeant and the rest of the 10th squad took the larger boat to this island, leaving Lumdo to guard the gliders and the other boat...")
            npc("Correct. I assume Lumdo told you this?")
            player("Yes. What happened when you landed here?")
            npc("We split up into several small groups to search the island for potential gnome glider launch sites. Whilst we knew the island to be inhabited, we did not expect its occupants to be quite so ... militant.")
            player("...")
            npc("Monkeys. Lots of monkeys. They are unlike any other type of monkey we've come across. A far cry from the usual wild variety, these were armed with high quality weaponry and uncanny tactical ability.")
            npc("We were overwhelmed in numbers. Some of us managed to escape, but the rest were taken captive.")
            player("Who survived?")
            npc("Myself, the Sergeant, Bunkwicket and Waymottin here. Karam, our assassin, probably managed to escape - he usually does.")
            player("And of the rest?")
            npc("Lumo, Bunkdo and Carado were captured, as I said. We believe they are being held in the jail. We are working on a way to release them. I have sensed there lies a cavern to the north.")
            npc("We are attempting to tunnel to this northern cavern and then move upwards from there.")
            player("Why don't you just go overground?")
            npc("We have considered this, but every entrance seems to be excessively guarded.")
            exec { player, _ -> setAttribute(player, "/save:mm:zook-story", true); if (MonkeyMadness.stage(player) < MET_GARKOR) loadLabel(player, "later") }
            player("I see.")
            player("I have spoken to your Sergeant. He believes that the best way to rescue the rest of your squad with the minimum of casualties is to have an insider - a monkey working for us.")
            npc("Aha. He wants me to turn you into a monkey.")
            goto("disguise")
        label("later")
            player("I'll be back later.")
            goto("end")

        label("tunnelling")
            player("How goes the tunneling work?")
            npc("Slow, as ever. Can't you tell?")
            goto("end")

        label("sent")
            player("I have been sent by your Sergeant. He believes that the best way to rescue the rest of your squad with the minimum of casualties is to have an insider - a monkey working for us.")
            npc("Finally. He wants me to turn you into a monkey.")
        label("disguise")
            player("Actually, it was more along the lines of a disguise...")
            npc("I think you misunderstand, human. Do you know why you were sent here?")
            player("King Narnode Shareen asked me to...")
            npc("Indeed. However, King Narnode Shareen is still in contact with Garkor! You were sent here because Garkor specifically asked Narnode for you!")
            player("Why wasn't I told?")
            npc("Before you arrived on this island, that information would have endangered both yourself and the mission.")
            player("But why a human? Why me?")
            npc("Garkor had long decided that we need a monkey insider. I have the necessary magic to perform the shapeshifting spell, but we needed a human to transform.")
            player("Why don't you just transform a gnome?")
            npc("It has been tried in the past, but the results were far from ... satisfactory. Although we, like you, are related to the monkeys, the link is too weak for a successful transformation. That is why we need you.")
            player("Right. What do I have to do?")
            npc("There will be two aspects to your transformation. We must first arrange it so that you are able to understand and communicate with the monkeys.")
            npc("We must also transform your body so that you may pass amongst them unnoticed.")
            npc("So that the effects of my spells are not permanent, I will invest their power into magical items which you must find. You can then use them at your will.")
            player("What kind of items?")
            npc("For the spells to take full effect, they will have to be in some way related to the monkeys.")
            npc("I suggest that I invest the ability to communicate with the monkeys in an authentic monkey amulet.")
            npc("Similarly, the transformation spell should be stored in a monkey talisman of some kind.")
            exec { player, _ -> MonkeyMadness.setStage(player, MET_ZOOKNOCK) }

        label("menu")
            options(DialogueOption("amulet", "What do we need for the monkey amulet?"), DialogueOption("talisman", "What do we need for the monkey talisman?"),
                DialogueOption("lost_amulet", "I've lost the monkey amulet...", optionIf = { p, _ -> MonkeyMadness.stage(p) >= GREEGREE }),
                DialogueOption("another", "Can you make another monkey talisman?", optionIf = { p, _ -> MonkeyMadness.stage(p) >= GREEGREE }),
                DialogueOption("end", "I'll be back later."))
        label("amulet")
            npc("We need a gold bar, a monkey amulet mould and something to do monkey speech.")
            goto("amulet_menu") // a label is a stage of its own: the lines above it do not run on into it
        label("amulet_menu")
            options(DialogueOption("gold", "Where do I find a gold bar?"), DialogueOption("mould", "Where do I find a monkey amulet mould?"),
                DialogueOption("speech", "Where do I find something to do with monkey speech?"), DialogueOption("end", "I'll be back later."))
        label("gold")
            npc("I am not sure. You look wealthy enough to know the answer to that question anyway.")
            goto("amulet_menu")
        label("mould")
            npc("They ought to be for sale in the village, but be careful: you probably will not be able to walk straight in and buy one.")
            goto("amulet_menu")
        label("speech")
            npc("I don't know. I'm sure you'll think of something.")
            goto("amulet_menu")
        label("talisman")
            npc("We need some kind of monkey remains as well as an authentic magical monkey talisman.")
            goto("talisman_menu") // a label is a stage of its own: the lines above it do not run on into it
        label("talisman_menu")
            options(DialogueOption("remains", "Where do I find monkey remains?"), DialogueOption("magical", "Where do I find a magical monkey talisman?"), DialogueOption("end", "I'll be back later."))
        label("remains")
            npc("I'll leave that to your better judgement... However, bear in mind the type of remain might affect the type of monkey you become...")
            player("What if I need to be another type of monkey?")
            npc("Then bring me different monkey remains and another talisman.")
            goto("talisman_menu")
        label("magical")
            npc("There ought to be something in the village. I cannot be sure, as I have not spent much time there.")
            goto("talisman_menu")
        label("lost_amulet")
            npc("Are you sure?")
            options(DialogueOption("lost_yes", "Yes", "Yes."), DialogueOption("end", "No", skipPlayer = true))
        label("lost_yes")
            npc("Careless human. No matter - bring me the same materials again and I will prepare for you another one.")
            exec { player, _ -> removeAttribute(player, ATTR_ZOOK_GOLD); removeAttribute(player, ATTR_ZOOK_MOULD); removeAttribute(player, ATTR_ZOOK_DENTURES) }
            goto("amulet")
        label("another")
            npc("Are you sure?")
            options(DialogueOption("another_yes", "Yes", "Yes."), DialogueOption("another_no", "No", "Actually, I'm not that sure."))
        label("another_yes")
            npc("Very well. Bring me the required materials again and I will prepare for you another one.")
            exec { player, _ -> removeAttribute(player, ATTR_ZOOK_TALISMAN); removeAttribute(player, ATTR_ZOOK_BONES) }
            goto("talisman")
        label("another_no")
        label("end")
    }
}

/** An item used on Zooknock: the amulet's gold bar, mould and dentures; the greegree's talisman and remains. */
class ZooknockHandoverDialogue(private val item: Int) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val label = when (item) {
                Items.GOLD_BAR_2357 -> if (getAttribute(player, ATTR_ZOOK_GOLD, false)) "have" else "gold"
                Items.MAMULET_MOULD_4020 -> if (getAttribute(player, ATTR_ZOOK_MOULD, false)) "have" else "mould"
                Items.MONKEY_DENTURES_4006 -> if (getAttribute(player, ATTR_ZOOK_DENTURES, false)) "have" else "dentures"
                Items.MONKEY_TALISMAN_4023 -> if (getAttribute(player, ATTR_ZOOK_TALISMAN, false)) "have" else "talisman"
                else -> if (getAttribute(player, ATTR_ZOOK_BONES, 0) != 0) "have" else "bones"
            }
            if (label != "have" && !removeItem(player, Item(item, 1))) loadLabel(player, "end") else loadLabel(player, label)
        }

        label("have")
            npc("You have already given me one of those.")
            goto("end")

        label("gold")
            exec { player, _ -> setAttribute(player, ATTR_ZOOK_GOLD, true) }
            item(Item(Items.GOLD_BAR_2357), "You hand Zooknock the gold bar.")
            npc("Well done, human.")
            goto("amulet_check")
        label("mould")
            exec { player, _ -> setAttribute(player, ATTR_ZOOK_MOULD, true) }
            item(Item(Items.MAMULET_MOULD_4020), "You hand Zooknock the monkey amulet mould.")
            npc("Well done, human.")
            goto("amulet_check")
        label("dentures")
            exec { player, _ -> setAttribute(player, ATTR_ZOOK_DENTURES, true) }
            item(Item(Items.MONKEY_DENTURES_4006), "You hand Zooknock the magical monkey dentures.")
            npc("Excellent.")
            goto("amulet_check")
        label("amulet_check")
            exec { player, _ ->
                val missing = listOfNotNull(
                    if (getAttribute(player, ATTR_ZOOK_GOLD, false)) null else "the gold bar",
                    if (getAttribute(player, ATTR_ZOOK_MOULD, false)) null else "the monkey amulet mould",
                    if (getAttribute(player, ATTR_ZOOK_DENTURES, false)) null else "something to do with monkey speech")
                if (missing.isEmpty()) loadLabel(player, "enchant") else setAttribute(player, "mm:zook-missing", missing.joinToString(" and "))
            }
            npc("We still need ${getAttribute(player!!, "mm:zook-missing", "")}.")
            goto("end")
        label("enchant")
            npc("Now listen closely, human. I will cast a spell to enchant this gold bar with the power contained in these monkey dentures.")
            npc("You must then smith the gold using the monkey amulet mould. However, unless you do this in a place of religious significance to the monkeys, the spirits contained within will likely depart.")
            player("Where do I find a place of religious significance to monkeys?")
            npc("Somewhere in the village. It ought to be obvious. Now give me a moment.")
            exec { player, npc ->
                animate(npc, MonkeyMadnessListeners.ZOOKNOCK_SPELL)
                removeAttribute(player, ATTR_ZOOK_GOLD); removeAttribute(player, ATTR_ZOOK_MOULD); removeAttribute(player, ATTR_ZOOK_DENTURES)
                addItemOrDrop(player, Items.ENCHANTED_BAR_4007); addItemOrDrop(player, Items.MAMULET_MOULD_4020)
            }
            item(Item(Items.ENCHANTED_BAR_4007), Item(Items.MAMULET_MOULD_4020), "Zooknock hands you back the gold bar and the monkey amulet mould.")
            goto("end")

        label("talisman")
            exec { player, _ -> setAttribute(player, ATTR_ZOOK_TALISMAN, true) }
            item(Item(Items.MONKEY_TALISMAN_4023), "You hand Zooknock the monkey talisman.")
            npc("Excellent.")
            exec { player, _ -> if (getAttribute(player, ATTR_ZOOK_BONES, 0) != 0) loadLabel(player, "greegree") }
            npc("We still need some kind of monkey remains.")
            goto("end")
        label("bones")
            exec { player, _ -> setAttribute(player, ATTR_ZOOK_BONES, item) }
            item(Item(item), "You hand Zooknock the monkey remains.")
            npc("Excellent.")
            exec { player, _ -> if (getAttribute(player, ATTR_ZOOK_TALISMAN, false)) loadLabel(player, "greegree") }
            npc("We still need an authentic magical monkey talisman.")
            goto("end")
        label("greegree")
            npc("Well done, human.")
            npc("Bear with me human: I must now cast an extremely powerful spell. It is not often we are successful in investing shapeshifting powers within objects.")
            exec { player, npc ->
                animate(npc, MonkeyMadnessListeners.ZOOKNOCK_SPELL)
                val bones = getAttribute(player, ATTR_ZOOK_BONES, Items.MONKEY_BONES_3183)
                removeAttribute(player, ATTR_ZOOK_TALISMAN); removeAttribute(player, ATTR_ZOOK_BONES)
                addItemOrDrop(player, MonkeyMadnessListeners.GREEGREE_BONES[bones] ?: Items.MONKEY_GREEGREE_4031)
            }
            item(Item(Items.MONKEY_GREEGREE_4031), "Zooknock hands you back the talisman. It seems to glow slightly.")
            npc("I am afraid I have not been able to fully invest my powers in that talisman. You may use it, but it will continue to draw its energy directly from me.")
            npc("The range at which I will be able to sustain it is limited. I cannot ensure it will be effective off the atoll.")
            npc("Furthermore, you will not be able to attack whilst using this, so be careful. Perhaps when I refine my spells I could look into making this possible.")
            exec { player, _ -> if (MonkeyMadness.stage(player) >= GREEGREE) loadLabel(player, "end") }
            // Meanwhile, somewhere far below the Ape Atoll: Caranock and Waydar
            line("Meanwhile, somewhere far below the Ape Atoll...")
            npc(NPCs.GLO_CARANOCK_1427, "It is good of you to meet me, Waydar.")
            npc(NPCs.WAYDAR_1408, "It is good to see you again, Caranock. It is a strange island these monkeys inhabit.")
            npc(NPCs.GLO_CARANOCK_1427, "Well observed. How have you been keeping yourself occupied?")
            npc(NPCs.WAYDAR_1408, "I am now a Flight Commander. My duties include testing Glough's prototype military glider.")
            npc(NPCs.GLO_CARANOCK_1427, "My my. How things have changed somewhat since Glough's time... Now, what of the human?")
            npc(NPCs.WAYDAR_1408, "The human? Just somebody Narnode appears to have taken a fancy to. It is hard to tell why. I suspect the human was involved with Glough's fall from grace.")
            npc(NPCs.GLO_CARANOCK_1427, "You may be right. Never mind - there are greater matters afoot. With Glough gone, it falls to us to continue with his plans.")
            npc(NPCs.GLO_CARANOCK_1427, "Also, the shipyard workers are becoming restless.")
            npc(NPCs.WAYDAR_1408, "I see. What do you have in mind?")
            npc(NPCs.GLO_CARANOCK_1427, "Money for me, Waydar, and promotion for you. As you know, the 10th squad of the Royal Guard are slightly worse for wear on this island.")
            npc(NPCs.WAYDAR_1408, "This I know. But I don't see how it leads to money or promotion.")
            npc(NPCs.GLO_CARANOCK_1427, "What if they were to die? An entire squad of the Royal Guard goes missing in the jungle of Karamja ... We could blame it on the humans.")
            npc(NPCs.WAYDAR_1408, "Narnode would be furious!")
            npc(NPCs.GLO_CARANOCK_1427, "Precisely. He might even order an invasion. At the very least he'll step up the defence. More orders for me, promotion for you.")
            npc(NPCs.WAYDAR_1408, "Very clever. It might also serve us well to remind Narnode of Bolren's situation.")
            npc(NPCs.GLO_CARANOCK_1427, "Ah yes - all that trouble with the Khazard. Last I heard, Bolren had retrieved the orbs of protection. Apparently some human lent their assistance.")
            npc(NPCs.WAYDAR_1408, "Really? Typical meddling human behaviour. Nevertheless, it will stoke fires of worry. After all, the battle still continues.")
            npc(NPCs.GLO_CARANOCK_1427, "I agree. Anyhow, we don't want your human wondering as to your whereabouts. When the time is right, don't hesitate to ... dispose of it.")
            npc(NPCs.WAYDAR_1408, "Understood. Military gliders are after all an untested form of transport...")
            line("Monkey Madness: Chapter 3", "", "In which our hero finds themselves contending with", "life as a monkey.")
            exec { player, _ -> MonkeyMadness.setStage(player, GREEGREE) }
        label("end")
    }
}

/** Bunkwicket and Waymottin, the sappers: busy, but Waymottin keeps a spare sigil. */
class SapperDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, npc ->
            when {
                npc.id == NPCs.WAYMOTTIN_1424 && MonkeyMadness.stage(player) >= COMPLETE -> loadLabel(player, "after")
                npc.id == NPCs.WAYMOTTIN_1424 && MonkeyMadness.stage(player) >= SIGIL && !inEquipmentOrInventory(player, Items.TENTH_SQUAD_SIGIL_4035) -> loadLabel(player, "replica")
                else -> loadLabel(player, "busy")
            }
        }
        label("busy")
            npc(busyLine())
        label("replica")
            npc(busyLine())
            player("Sergeant Garkor has sent me. You are asked to create another replica of the 10th squad sigil so that I may join you for the final battle.")
            npc("Already made one. Figured it would come in handy.")
            npc(NPCs.BUNKWICKET_1423, "He's cleverer than he looks, is that Waymottin.")
            npc("Oi!")
            player("Can I have it then?")
            npc("Of course.")
            exec { player, _ -> addItemOrDrop(player, Items.TENTH_SQUAD_SIGIL_4035) }
            item(Item(Items.TENTH_SQUAD_SIGIL_4035), "Waymottin hands you a replica of the squad sigil.")
        label("after")
            npc(busyLine())
            npc("But if you ever lose your sigil, let me know.")
    }

    private fun busyLine() = when (RandomFunction.random(3)) { 0 -> "Can't you see I'm busy?"; 1 -> "Can't talk now."; else -> "I'm too busy to talk, sorry." }
}

/** The Elder Guards at Awowogei's door: Kruk's permission first, then they let the envoy in and out. */
class ElderGuardDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = MonkeyMadness.stage(player)
            when {
                !MonkeyMadnessListeners.isMonkey(player) || stage < DISGUISE_APPROVED -> loadLabel(player, "early")
                MonkeyMadnessListeners.inThroneRoom(player) -> loadLabel(player, "leave")
                stage == DISGUISE_APPROVED -> loadLabel(player, "kruk")
                else -> loadLabel(player, "enter")
            }
        }
        label("early")
            npc(ChatAnim.OLD_ANGRY1, "Grrr ... What do you want?")
            player("Oh nothing ... I'm just passing by.")
        label("kruk")
            npc(ChatAnim.OLD_ANGRY1, "Grrr ... What do you want?")
            player("I'd like to speak with Awowogei, please.")
            npc("Only the Captain of the Monkey Guard or those he authorises may enter this building. You will need his permission to enter.")
            player("Who is the Captain of the Monkey Guard?")
            npc("He goes by the name of Kruk.")
        label("enter")
            npc(ChatAnim.OLD_ANGRY1, "Grrr ... What do you want?")
            player("I must speak with Awowogei on a subject of great import.")
            npc("As you wish.")
            exec { player, _ -> MonkeyMadnessListeners.throneRoom(player, true) }
        label("leave")
            npc(ChatAnim.OLD_ANGRY1, "Grrr ... What do you want?")
            player("I would like to leave now.")
            npc("As you wish.")
            exec { player, _ -> MonkeyMadnessListeners.throneRoom(player, false) }
    }
}

/** Kruk, Captain of the Monkey Guard, on the platform at the gate. */
class KrukDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = MonkeyMadness.stage(player)
            when {
                !MonkeyMadnessListeners.isMonkey(player) || stage < DISGUISE_APPROVED -> loadLabel(player, "early")
                stage == DISGUISE_APPROVED -> loadLabel(player, "envoy")
                else -> loadLabel(player, "busy")
            }
        }
        label("early")
            player("Hello?")
            npc("What brings you up here, monkey?")
            player("Nothing ... I'm just exploring.")
            npc("You would do better to explore elsewhere - we are extremely busy at the moment.")
        label("envoy")
            npc("What brings you up here, monkey?")
            player("I have come to seek audience with Awowogei. I am told I need your permission to do so.")
            npc("That's right - you do. What business have you on our island?")
            player("I am envoy from the monkeys of Karamja. I have come to propose an alliance.")
            exec { player, _ -> if (!MonkeyMadnessListeners.isKaramjanMonkey(player)) loadLabel(player, "wrong") }
            npc("I see. Very well, you look genuine enough. Follow me.")
            exec { player, _ -> MonkeyMadnessListeners.throneRoom(player, true) }
            goto("end")
        label("wrong")
            npc("I don't believe you. You don't look much like any Karamja monkey I've seen.")
            npc("Stop wasting my time.")
            goto("end")
        label("busy")
            player("Hello?")
            npc("Sorry, I am far too busy dealing with the invaders right now.")
        label("end")
    }
}

/** Awowogei on his throne: the envoy's audience, the test, and the captive. */
class AwowogeiDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = MonkeyMadness.stage(player)
            when {
                stage < DISGUISE_APPROVED -> loadLabel(player, "ignore")
                stage == DISGUISE_APPROVED -> loadLabel(player, "audience")
                stage == CHALLENGED && inInventory(player, Items.MONKEY_4033) -> loadLabel(player, "captive")
                stage == CHALLENGED -> loadLabel(player, "not_yet")
                else -> loadLabel(player, "pondering")
            }
        }
        label("ignore")
            npc("Who let this commoner in? Remove it.")
            goto("end")
        label("audience")
            player("Greetings, Awowogei.")
            npc("Greetings, visitor. What brings you to my island?")
            player("I am an envoy from the monkeys of Karamja. We wish to propose an alliance.")
            npc("I see. Ours is a strong and mighty lineage of monkey, visitor. We clearly do not need your offer of an alliance.")
            player("Awowogei, please consider my offer carefully.")
            player("We offer strength in numbers and our island would serve as a northern platform for defence. All that we ask for in return is peace.")
            npc(NPCs.UWOGO_1449, "I don't believe him, Awowogei. Never trust a northern monkey.")
            npc("What is your opinion, Murowoi?")
            npc(NPCs.MURUWOI_1450, "I think he seems trustworthy, sir.")
            npc("I must admit, I have always regarded your kind as our inferior cousins, visitor.")
            npc("However, I am well aware that you may have a few things to offer.")
            npc(NPCs.UWOGO_1449, "Don't listen to him, Awowogei!")
            npc("Be silent, Uwogo.")
            npc("I have heard your kind are exceptionally resourceful. I wish to put this reputation to the test.")
            npc("You must be well aware your kind are hunted and trapped almost everywhere.")
            npc("In particular you may have heard of such activities in a city known to the humans as Ardougne.")
            npc("There are several of your kind kept captive there. I challenge you to free one and return it to me.")
            player("How am I meant to free one of them?")
            npc("This is for you to decide, visitor.")
            player("Very well. I will be back later, with one of the captives.")
            exec { player, _ -> MonkeyMadness.setStage(player, CHALLENGED) }
            goto("end")
        label("not_yet")
            npc("Have you brought with you a captive?")
            player("No, not yet.")
            npc("Then hurry, visitor. I am beginning to lose my faith in you.")
            goto("end")
        label("captive")
            npc("Have you brought with you a captive?")
            player("Yes, I have.")
            exec { player, _ -> removeItem(player, Item(Items.MONKEY_4033, 1)); MonkeyMadness.setStage(player, TRUSTED) }
            npc("Well done!")
            npc("You have shown yourself to be very resourceful. You have managed to complete an extremely long journey remarkably quickly.")
            player("Thank you.")
            npc("You are clearly well acquainted with the ways of this world. We will talk more on this later.")
            npc("In the meantime, feel free to remain as long as you like on my island.")
            player("What about the proposed alliance, Awowogei?")
            npc("I must think upon it some more and discuss the matter with my advisers. We will contact you when we are ready.")
            goto("end")
        label("pondering")
            npc("We are still pondering your proposition... We will let you know when we have an answer...")
        label("end")
    }
}

class UwogoDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (!MonkeyMadnessListeners.isMonkey(player)) loadLabel(player, "human") }
        player("Good day, Uwogo.")
        npc("Get away from me, you foul commoner!")
        goto("end")
        label("human")
            npc("Guards! A human in the throne room!")
        label("end")
    }
}

class MuruwoiDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (!MonkeyMadnessListeners.isMonkey(player)) "human" else if (MonkeyMadness.stage(player) >= TRUSTED) "after" else "first") }
        label("first")
            player("Good day, Muruwoi.")
            npc("Good day, visitor.")
        label("after")
            player("Good day, Muruwoi.")
            npc("Well done on retrieving the captive, visitor. Awowogei was impressed.")
        label("human")
            npc("Guards! A human in the throne room!")
    }
}

/** The monkey child in the banana garden: his uncle, twenty bananas, and his new toy. */
class MonkeyChildDialogue(private val start: String? = null) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val mood = MonkeyMadness.child(player)
            val label = when {
                !MonkeyMadnessListeners.understandsMonkeys(player) -> "ook"
                start != null -> start
                getAttribute(player, "mm:child-crying", 0) > GameWorld.ticks -> "crying"
                getAttribute(player, "mm:child-crying", 0) > 0 -> "better"
                mood == 0 -> "hello"
                mood == CHILD_STRANGER -> "again"
                mood == CHILD_UNCLE -> "bored"
                mood == CHILD_BANANAS -> "bananas"
                mood == CHILD_FED && getAttribute(player, "mm:toy-at", 0) > GameWorld.ticks -> "no_toy"
                mood == CHILD_FED -> "toy"
                else -> "lent"
            }
            loadLabel(player, label)
        }

        label("ook")
            player("Hello there little monkey.")
            npc("Ook. Ook. Ook Ah Uh! Ook Ah Uh!")
            line("You cannot understand what he is saying.")
            goto("end")

        label("hello")
            player("Hello there little monkey.")
            npc("Hello big-big. Aunty told me not to talk to strangers.")
            player("Oh I'm not a stranger...")
            npc("You look strange to me!")
            exec { player, _ -> setAttribute(player, ATTR_CHILD, CHILD_STRANGER) }
            goto("end")

        label("again")
            exec { player, _ -> if (getAttribute(player, "mm:child-asked", false)) loadLabel(player, "what") }
            player("Hello again little monkey.")
            npc("You're strange! Go away!")
            player("I'm not a stranger...!")
            npc("Then what are you?")
            goto("what_menu")
        label("what")
            npc("You never said what you were!")
            goto("what_menu") // a label is a stage of its own: the lines above it do not run on into it
        label("what_menu")
            exec { player, _ -> setAttribute(player, "mm:child-asked", true) }
            options(DialogueOption("brother", "I'm a monkey's brother!"), DialogueOption("sister", "I knew your sister's mother!"),
                DialogueOption("lover", "I'm just a monkey lover!"), DialogueOption("uncle", "Well I'll be a monkey's uncle!"))
        label("brother")
            npc("Ook! But I don't have any brothers!")
            goto("end")
        label("sister")
            npc("But I don't have any sisters! Ook Ook!")
            goto("end")
        label("lover")
            npc("Aunty told me not to talk to monkey lovers! Ook!")
            goto("end")
        label("uncle")
            npc("Uh ah! You do look like my uncle!")
            exec { player, _ -> setAttribute(player, ATTR_CHILD, CHILD_UNCLE); animate(player, MonkeyMadnessListeners.LAUGH) }
            goto("end")

        label("bored")
            npc("You look a lot bigger than last time, Uncle!")
            player("I've been ... eating more bananas... just like you should be!")
            npc("I'm bored.")
            player("Why are you bored?")
            npc("Aunty told me to pick loads of bananas. She said if, I got bananas, she'd give me a new toy!")
            goto("bored_menu") // a label is a stage of its own: the lines above it do not run on into it
        label("bored_menu")
            options(DialogueOption("toy_kind", "What kind of toy did Aunty say she'd give you?"), DialogueOption("how_many", "How many bananas did Aunty want?"))
        label("toy_kind")
            npc("She said it would be something from the magic shop!")
            goto("bored_menu")
        label("how_many")
            npc("Twenty! But I can't count! It's very mean of her, isn't it Uncle?")
            player("Yes, very mean ... do you want me to get the bananas for you?")
            npc("Ok! Ook Ook!")
            player("But only if you promise to let me borrow your toy...")
            npc("Ok Uncle!")
            exec { player, _ -> setAttribute(player, ATTR_CHILD, CHILD_BANANAS) }
            goto("end")

        label("bananas")
            npc("Did you get any bananas, Uncle?")
            exec { player, _ ->
                val n = amountInInventory(player, Items.BANANA_1963)
                loadLabel(player, if (n == 0) "no_bananas" else if (n < BANANAS_FOR_CHILD) "few_bananas" else "enough")
            }
        label("no_bananas")
            player("No, not yet. I'm still trying to get them.")
            goto("end")
        label("few_bananas")
            player("Yes, I have some here.")
            npc("That doesn't look like 20 bananas Uncle! Aunty will be so angry with me!")
            player("Don't worry, I'll get some more.")
            goto("end")
        label("enough")
            player("Yes, I have some here.")
            npc("Wow that's a lot of bananas! Are there twenty?")
            player("Yes, of course there are.")
            exec { player, _ ->
                if (removeItem(player, Item(Items.BANANA_1963, BANANAS_FOR_CHILD))) {
                    setAttribute(player, ATTR_CHILD, CHILD_FED)
                    setAttribute(player, "mm:toy-at", GameWorld.ticks + MonkeyMadnessListeners.TOY_WAIT)
                }
            }
            item(Item(Items.BANANA_1963), "You give the monkey child your bananas.")
            npc("Aunty will be so happy!")
            goto("end")

        label("no_toy")
            player("Has Aunty given you the toy yet?")
            npc("No, not yet... she said she's too busy dealing with something called humans.")
            goto("end")
        label("toy")
            player("Has Aunty given you the toy yet?")
            npc("Yeah - it's really neat!")
            player("Can I borrow it now then?")
            npc("But I only just got it!")
            player("Please?")
            npc("Ok then...")
            exec { player, _ -> setAttribute(player, ATTR_CHILD, CHILD_TOY_LENT); addItemOrDrop(player, Items.MONKEY_TALISMAN_4023) }
            item(Item(Items.MONKEY_TALISMAN_4023), "The monkey child gives you some kind of talisman.")
            goto("end")

        label("lent")
            options(DialogueOption("how", "How are you today?"), DialogueOption("lost", "I've lost that toy you gave me..."))
        label("how")
            npc("I'm good, uncle! I'd quite like my toy back now...")
            goto("end")
        label("lost")
            npc("You lost it!? What am I going to play with now?")
            exec { player, _ -> sendMessage(player, "The monkey child begins to cry..."); setAttribute(player, "mm:child-crying", GameWorld.ticks + MonkeyMadnessListeners.CRY) }
            goto("end")
        label("crying")
            exec { player, _ -> sendMessage(player, "The monkey child is too busy crying...") }
            goto("end")
        label("better")
            exec { player, _ -> removeAttribute(player, "mm:child-crying") }
            npc("I'm feeling a bit better now...")
            player("It's good to see you've cheered up then.")
            npc("Yes - Aunty gave me a new toy!")
            options(DialogueOption("sweet", "That's really sweet of her!"), DialogueOption("borrow", "Wow - can I borrow it?"))
        label("sweet")
            goto("end")
        label("borrow")
            npc("Only if you promise to give it back...")
            options(DialogueOption("promise", "Ok, I promise!"), DialogueOption("end", "Actually, I don't really need it."))
        label("promise")
            exec { player, _ -> addItemOrDrop(player, Items.MONKEY_TALISMAN_4023) }
            item(Item(Items.MONKEY_TALISMAN_4023), "The monkey child gives you some kind of talisman.")
            goto("end")

        // The talisman used on him
        label("toy_back")
            npc("Hello there, uncle!")
            exec { player, _ -> if (MonkeyMadness.child(player) < CHILD_TOY_LENT) loadLabel(player, "no_use") }
            npc("Thank you uncle - I love you!")
            item(Item(Items.MONKEY_4033), "The monkey child gives you a hug!")
            goto("end")
        label("no_use")
            npc("I have no use for that.")
        label("end")
    }
}

/** The monkey minder at the Ardougne zoo: his pen, from either side of the bars. */
class MonkeyMinderDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when {
                MonkeyMadnessListeners.isMonkey(player) -> loadLabel(player, "caught")
                MonkeyMadnessListeners.inZooPen(player) -> loadLabel(player, "escape")
                else -> loadLabel(player, "menu")
            }
        }
        label("menu")
            options(DialogueOption("cruel", "Try to convince the minder to let the monkeys escape...", "Don't you think this is all a bit cruel?"),
                DialogueOption("ask", "Ask the minder for a monkey...", "I've just thought of a way to solve your little monkey problem..."))
        label("cruel")
            npc("What do you mean?")
            player("Keeping so many monkeys locked up in that crowded pen. I bet they dream of being back in the jungle...")
            player("Don't you ever dream?")
            npc("I ... er ... used to dream to be a Monkey Minder when I was young boy...")
            player("And look at you now ... all grown up having achieved your dreams! Would you deny me my dreams? Would you deny a monkey its dreams?")
            npc("Er, look, stop wasting my time.")
            player("I -")
            npc("Leave me alone now. Some of us have work to do.")
            goto("end")
        label("ask")
            npc("Oh, what's that then?")
            player("Well, you have too many monkeys, don't you?")
            npc("Yes...")
            player("Well, you could give away your monkeys to people who would look after them. You could even start with me!")
            npc("I'm sorry, I don't think I'm allowed to do that. I've just been ordered to not let any monkeys escape.")
            goto("end")
        label("caught")
            player("Ook Ook!")
            npc("Why do you monkeys keep trying to escape? Good thing I've caught you before you got away, you little scoundrel.")
            player("Ook!")
            npc("Let's put you back in your cage where you belong...")
            player("Ok!")
            npc("What??")
            player("Err ... Ook?")
            npc("I must be imagining things ... monkeys can't talk.")
            exec { player, _ -> MonkeyMadnessListeners.zooPen(player, true) }
            goto("end")
        label("escape")
            npc("My word - what are you doing in there?")
            player("I ... er ... I don't know! One minute I was asleep, and the next minute I was here surrounded by monkeys!")
            npc("Well, don't worry. We'll have you out of there shortly.")
            exec { player, _ -> MonkeyMadnessListeners.zooPen(player, false) }
            player("Thank you.")
            npc("No problem.")
        label("end")
    }
}

/** A monkey in the zoo's pen: one will ride in your backpack. */
class ZooMonkeyDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when {
                !MonkeyMadnessListeners.isMonkey(player) -> loadLabel(player, "chatter")
                MonkeyMadness.stage(player) != CHALLENGED || inInventory(player, Items.MONKEY_4033) -> loadLabel(player, "hello")
                else -> loadLabel(player, "escape")
            }
        }
        label("chatter")
            npc("Ook. Ook ook.")
            line("You cannot understand what it is saying.")
            goto("end")
        label("hello")
            player("Hello there, little monkey.")
            npc("Hello there!")
            goto("end")
        label("escape")
            player("Hello there, little monkey.")
            npc("Hello there!")
            player("How would you like to get out of here?")
            npc("Escape!? It's all I ever think about!")
            player("That's convenient. When would you like to leave?")
            npc("Where will you be taking me?")
            player("Erm ... to the happy, sunny jungle of Karamja...")
            npc("Wowee! I was born there you know!")
            player("That's nice. Are you ready to go?")
            npc("Yes. Actually, can I bring some of my friends?")
            player("No, I only have space for one.")
            npc("Pleeeeease?")
            player("No!")
            npc("Pretty pleeeeease?")
            player("No!!")
            npc("Pretty please with a banana on top?")
            player("Look, I already said no. If you want to come then jump into my backpack.")
            npc("Ook!")
            exec { player, _ -> addItemOrDrop(player, Items.MONKEY_4033) }
        label("end")
    }
}
