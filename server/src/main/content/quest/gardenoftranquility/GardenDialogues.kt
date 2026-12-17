package content.quest.gardenoftranquility

import content.data.Quests
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.Bed
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.FETCH_KING
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.FETCH_RING
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.GATHERING
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.SEE_WOM
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.TEST_FAILED
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_ALTHRIC
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_BERNALD
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_DANTAERA
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_ELSTAN
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_KRAGEN
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.VB_LYRA
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.charmed
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.hasAny
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.setStage
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.setVb
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.stage
import content.quest.gardenoftranquility.GardenOfTranquility.Companion.vb
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.item.Item
import core.tools.END_DIALOGUE
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/*
 * Talk-to dialogues of Garden of Tranquillity, word for word from the OSRS transcript (Transcript:Garden of
 * Tranquillity). [Charm] options show only while the Ring of charos (a) is worn.
 */

const val ELLAMARIA = NPCs.ELLAMARIA_2581
const val LIST = Items.LIST_6479
const val TROLLEY_ITEM = Items.TROLLEY_6478

/** A short run of lines, each spoken by the NPC (true) or the player (false), then [after]. */
class GardenLines(private val lines: List<Pair<Boolean, String>>, private val after: (Player) -> Unit = {}) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        if (stage < lines.size) {
            val (npcSpeaks, text) = lines[stage]
            if (npcSpeaks) npcl(FacialExpression.NEUTRAL, text) else playerl(FacialExpression.NEUTRAL, text)
            stage++
        } else {
            end()
            stage = END_DIALOGUE
            after(player!!)
        }
    }
}

fun saySeq(player: Player, npc: NPC, vararg lines: Pair<Boolean, String>, after: (Player) -> Unit = {}) =
    openDialogue(player, GardenLines(lines.toList(), after), npc)

/** The ordinary dialogue of a gardener or other NPC this quest borrows, opened once this one has closed. */
fun ordinary(player: Player, npc: NPC) { runTask(player, 1) { player.dialogueInterpreter.open(npc.id, npc) } }

object GardenDialogues {

    /** The Wise Old Man (from RfdSirAmik's talk-to): true when this quest had something to say. */
    @JvmStatic
    fun wom(player: Player, npc: NPC): Boolean {
        if (stage(player) < SEE_WOM) return false
        DialogueLabeller.open(player, WomDialogue(), npc)
        return true
    }

    /** King Roald (from KingRoaldDialogue.open): true when the garden waits for him. */
    @JvmStatic
    fun roald(player: Player, npc: NPC): Boolean {
        if (stage(player) != FETCH_KING) return false
        runTask(player, 0) { DialogueLabeller.open(player, RoaldDialogue(), npc) }
        return true
    }

    /** The extra topic a farming gardener has for this quest, or null (GardenerDialoguePlugin). */
    @JvmStatic
    fun farmerTopic(player: Player, npcId: Int): String? {
        if (stage(player) < GATHERING) return null
        GardenOfTranquility.checkGrown(player)
        return when (npcId) {
            NPCs.ELSTAN_2323 -> when (vb(player, VB_ELSTAN)) {
                0 -> "Do you have any delphinium seeds to spare?"
                in 1..3 -> if (inInventory(player, Items.MARIGOLDS_6010)) "I have those marigolds for you." else "What did I agree to do for delphinium seeds?"
                else -> if (!hasAny(player, Items.DELPHINIUM_SEED_6457) && !GardenOfTranquility.bedPlanted(player, Bed.DELPHINIUM)) "Can I have some more delphinium seeds?" else null
            }
            NPCs.LYRA_2326 -> when (vb(player, VB_LYRA)) {
                0 -> "Do you have any orchid seeds to spare?"
                1 -> "What did you ask me to do?"
                2 -> "Okay, I've grown those onions like you asked."
                else -> if (orchidsLost(player)) "Can I have some more orchid seeds?" else null
            }
            NPCs.KRAGEN_2325 -> when (vb(player, VB_KRAGEN)) {
                0 -> "Do you have any snowdrop seeds to spare?"
                1 -> "What did you ask me to do?"
                2 -> "Okay, I've grown those cabbages like you asked."
                else -> if (!hasAny(player, Items.SNOWDROP_SEED_6460) && !GardenOfTranquility.bedPlanted(player, Bed.SNOWDROP)) "Can I have some more snowdrop seeds?" else null
            }
            NPCs.DANTAERA_2324 -> when {
                vb(player, VB_DANTAERA) == 0 -> "Do you know how I could grow a White Tree?"
                vb(player, VB_DANTAERA) == 2 && shootLost(player) -> "I have lost the cutting from the White Tree."
                else -> null
            }
            NPCs.ALAIN_2339 -> if (vb(player, VB_BERNALD) in 2..3) "I need to ask you about strong plant cures." else null
            else -> null
        }
    }

    @JvmStatic
    fun openFarmer(player: Player, npc: NPC) {
        when (npc.id) {
            NPCs.ELSTAN_2323 -> DialogueLabeller.open(player, ElstanDialogue(), npc)
            NPCs.LYRA_2326 -> DialogueLabeller.open(player, LyraDialogue(), npc)
            NPCs.KRAGEN_2325 -> DialogueLabeller.open(player, KragenDialogue(), npc)
            NPCs.DANTAERA_2324 -> DialogueLabeller.open(player, DantaeraDialogue(), npc)
            NPCs.ALAIN_2339 -> DialogueLabeller.open(player, AlainDialogue(), npc)
        }
    }

    fun orchidsLost(player: Player) = (!hasAny(player, Items.ORCHID_SEED_6458) && !GardenOfTranquility.bedPlanted(player, Bed.PINK_ORCHID)) ||
        (!hasAny(player, Items.ORCHID_SEED_6459) && !GardenOfTranquility.bedPlanted(player, Bed.YELLOW_ORCHID))

    fun shootLost(player: Player) = !GardenOfTranquility.bedPlanted(player, Bed.WHITE_TREE) &&
        (Items.WHITE_TREE_SHOOT_6461..Items.WHITE_TREE_SAPLING_6464).none { hasAny(player, it) }

    fun give(player: Player, id: Int, amount: Int): Boolean {
        if (!hasSpaceFor(player, Item(id, amount))) return false
        addItem(player, id, amount)
        return true
    }
}

class EllamariaDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = stage(player)
            loadLabel(player, when {
                s == 0 -> "start"
                s >= 100 -> "after"
                s == FETCH_KING -> "fetch"
                s == GATHERING && Bed.values().all { GardenOfTranquility.bedPlanted(player, it) } && GardenOfTranquility.statuesPlaced(player) -> "everything"
                else -> "again"
            })
        }

        label("start")
            player("What's going on here? I see a lot of farming patches with nothing growing in them.")
            npc("No, one has just had them installed. One has had the most marvellous idea to bring renewed happiness to one's own dearest husband.")
            player("One? I'm not sure I understand you-")
            npc("Oh dear - the common classes, oh how they fill one with intolerable levels of exasperation, I swear to be most true.")
            player("Ri-ight ... if you say so, my lady. I'll be off then, if you don't mind-")
            npc("Yes, be off with you, before I call the guards.")
            player("No problem, sorry to have bothered you.")
            npc("Peasant - WAIT!!!")
            player("Are you speaking to me?")
            npc("Who else would I be speaking to, you funny little fool? Of course you.")
            player("Well for a moment there I thought there was a dog around here somewhere...")
            npc("Oh yes, sarcasm - how amusing. No, no, peasant - I have a question to ask of you, and you are required to answer.")
            player("Well, seeing as you put it so nicely...")
            npc("Do you know of anyone who might have some degree of horticultural experience?")
            exec { player, _ -> loadLabel(player, if (player.questRepository.getQuest(Quests.GARDEN_OF_TRANQUILITY).hasRequirements(player)) "able" else "unable") }
        label("unable")
            player("Not really.")
            npc("Well, hurry off then. You are of no use to me.")
            line("You do not meet all of the requirements to start the Garden of Tranquillity quest.")
            goto("nowhere")
        label("able")
            npc("Oh, marvellous! Peasant, I hereby order you to assist me with a little project I have planned.")
            player("You'll have to ask me nicely first.")
            npc("Oh, what I have to deal with these days - to think this is what being a Queen has become. Very well then: would you ... good sir help me with a little project of mine?")
            options(
                DialogueOption("yes", "Yes.", skipPlayer = true),
                DialogueOption("no", "No.", skipPlayer = true),
                title = "Start the Garden of Tranquillity quest?"
            )
        label("no")
            player("I'd rather jump off the docks at Port Sarim.")
            npc("Well don't allow one to delay you - it is probably the most constructive thing you could do with your life, to be honest.")
            goto("nowhere")
        label("yes")
            exec { player, _ -> loadLabel(player, if (freeSlots(player) < 1) "no_room_list" else "begin") }
        label("no_room_list")
            npc("Oh dear, what a pathetic creature you are. One would give you a list, but you do not appear to have room enough to carry it.")
            goto("nowhere")
        label("begin")
            exec { player, _ ->
                startQuest(player, Quests.GARDEN_OF_TRANQUILITY)
                addItem(player, LIST)
            }
            player("I would be happy to help someone who is so in touch with the people.")
            npc("Ah, more sarcasm - wonderful. Well, it is nice to have a master of the fine art of gardening to assist me; in the absence of any such person, I gladly accept your service.")
            player("I'm not sure if that's a compliment or not. Anyway, what would you like me to do, and what do I get out of it?")
            npc("To answer your first question, you have noticed the new farming patches that we have had installed around us. We wish to grow many varied and exotic plants in them, to bring happiness back to my husband.")
            player("King Roald?")
            npc("The very same, and that's 'His Most Royal Majesty' to you. Now we come to the plants that one wishes you to grow in these patches. I would tell you all at once, but I fear that your small mind would not cope.")
            player("Thanks, I'm sure. So tell me Queeny, how do I know which plants I am to get for you?")
            npc("I have given you a list of the items that I need in each patch. One is sure that you will know how to use the list with each patch to find out what needs to go in each one. There is one more thing, though.")
            player("One listens with bated breath...")
            npc("Obtaining the seeds may prove difficult if you go about it by hacking and slashing everything that moves. No, to gather these items you will need to employ a finer tactic; the art of persuasion.")
            npc("You must go at once and converse with the wise old man who is said to dwell in Draynor Village; he may guide you in mastering this delicate and sophisticated ability.")
            goto("nowhere")

        label("again")
            options(
                DialogueOption("another_list", "Can I have another list?", optionIf = { p, _ -> !hasAny(p, LIST) }),
                DialogueOption("statues", "How am I supposed to move statues all the way here?"),
                DialogueOption("getting", "What I am supposed to be getting again?"),
                DialogueOption("watering", "Will these patches need much in the way of watering?")
            )
        label("another_list")
            exec { player, _ -> loadLabel(player, if (freeSlots(player) < 1) "no_room_list" else "list_again") }
        label("list_again")
            npc("Take better care with this one.")
            exec { player, _ -> addItem(player, LIST) }
            goto("nowhere")
        label("statues")
            npc("You use the dormant object that lies between your ears, that's how. A statue may be far too heavy to carry, but simplicity itself to push.")
            player("Push?")
            exec { player, _ -> loadLabel(player, if (freeSlots(player) < 1) "no_room_trolley" else "trolley") }
        label("no_room_trolley")
            npc("Yes peasant, push. One would give you something to help with this task, but you do not appear to have room enough to carry it.")
            goto("nowhere")
        label("trolley")
            npc("Yes peasant, push. Here - take this trolley. You can use it to push the statues here.")
            exec { player, _ ->
                GardenListeners.recapture(player, false)
                if (!hasAny(player, TROLLEY_ITEM)) addItem(player, TROLLEY_ITEM)
            }
            goto("nowhere")
        label("getting")
            npc("Haven't you got that list I gave you?")
            exec { player, _ -> loadLabel(player, if (hasAny(player, LIST)) "has_list" else "lost_list") }
        label("has_list")
            player("Yes, I have it here.")
            goto("nowhere")
        label("lost_list")
            player("Err ... no ... I seem to have lost it.")
            exec { player, _ -> loadLabel(player, if (freeSlots(player) < 1) "no_room_list" else "pathetic") }
        label("pathetic")
            npc("Oh dear, what a pathetic creature you are. Here, have another one.")
            exec { player, _ -> addItem(player, LIST) }
            goto("nowhere")
        label("watering")
            npc("Well, you are supposed to be the gardener here, but I would say not. One had the soil imported from an extremely fertile area at great cost - watering should not be necessary one would have thought.")
            goto("nowhere")

        label("everything")
            player("Well, I think that's everything...")
            npc("One finds that hard to believe. Out of my way, let me see for myself.")
            exec { player, npc ->
                val left = GardenOfTranquility.unfinished(player)
                if (left.isEmpty()) loadLabel(player, "done")
                else {
                    val openers = listOf("I see that the", "Also, the", "Thirdly, the", "Oh look, the", "To add to that, the",
                        "And what a surprise, the", "Oh you are doing so well, the", "To add insult to injury, the", "And finally, the")
                    val lines = mutableListOf(
                        true to "One was right not to trust your word, common as it is. The garden is not yet complete.",
                        false to "Really? What haven't I finished yet?")
                    left.forEachIndexed { i, bed -> lines.add(true to "${openers[minOf(i, openers.size - 1)]} ${bed.growing} finished growing.") }
                    lines.add(true to "One suggest you learn a little patience. These plants should not take long to grow - these patches have been filled with extremely fertile soil that was very expensive to import.")
                    player.dialogueInterpreter.close()
                    saySeq(player, npc, *lines.toTypedArray())
                }
            }
        label("done")
            npc("Oh yes, very nice, if a little yobbish. Rollie will be so pleased-")
            player("Rollie?!?")
            npc("You will address my husband by his proper title!!!!! Speaking of whom, I think it is time that we brought him to see his new garden. And when one says we, one means you.")
            exec { player, _ -> setStage(player, FETCH_KING) }
            player("Oh, you want me to go and get Roald - sorry ... King Roald ... and bring him here. Fair enough, wait here then, I'll be back in a mo.")
            goto("nowhere")

        label("fetch")
            npc("So are you going to get Rollie then?")
            player("No, I haven't spoken to Roll ... King Roald ... yet.")
            npc("Well hurry along peasant. This garden will be such a wonderful surprise!")
            goto("nowhere")

        label("after")
            options(
                DialogueOption("potion", "What's the supercompost potion for?"),
                DialogueOption("own", "Can I use this garden for my own farming?")
            )
        label("potion")
            npc("Oh, let one see peasant - perhaps it is a potion for making supercompost?")
            player("No, I didn't mean that-")
            npc("You wish to know how to use it? Pour it on some normal compost and it will transform into supercompost. You can do this with a bucket of compost, although it is possibly wiser to use it on a full compost bin.")
            goto("nowhere")
        label("own")
            npc("What, you want to dig up the plants that took one so long to grow? Don't be ridiculous, you silly little fool.")
            player("All right then, sorry I asked.")
            npc("Impertinent peasant! Oh, if you promise to leave one alone then feel free to pick fruit from the White Tree. One is told that they are a great natural energy restorative.")
        label("nowhere")
    }
}

/** The Wise Old Man's diplomacy test: the seven questions with their answers in a fresh order each time. */
class WomDialogue : DialogueLabeller() {
    private data class Question(val text: String, val answers: List<String>, val right: Set<Int>)

    private val questions = listOf(
        Question("1/7: Two goblins are fighting over the colour of their armour. What do you do?", listOf(
            "Kill them both and steal their bronze spears.",
            "Leave them to it. Armour's not going to help - any noob could take them.",
            "Show them a range of colours so that they can come to a compromise."), setOf(2)),
        Question("2/7: A Drunken dwarf offers you a kebab. What do you do?", listOf(
            "Take his generous gift even though you have no need for it.",
            "Run away leaving the lonely dwarf on his own.",
            "Stand there until he gets annoyed and attacks you."), setOf(0)),
        Question("3/7: Are you enjoying your experience of Farming?", listOf(
            "Definitely.",
            "Yes.",
            "It's absolutely, unquestionably the most interesting thing I've ever done!"), setOf(2)),
        Question("4/7: A dwarf asks you to put on a silly golden helmet so that you can be fired from a cannon into a wall. What do you do?", listOf(
            "Refuse this crazy request blankly.",
            "Put on the silly helmet and jump into the cannon.",
            "Put the helmet on the dwarf and fire him into the wall."), setOf(1)),
        Question("5/7: You meet Pkmaster0036 in the wilderness who asks you who is the greatest player killer in the world. How do you answer?", listOf(
            "Cower in fear and quickly cast teleport to Varrock.",
            "You of course Pkmaster0036, no one could ever challenge your greatness!",
            "I am, prepare to meet your doom Pkmaster0036!"), setOf(1)),
        Question("6/7: Queen Ellamaria orders you to go on a foolish quest without any offer of reward. What do you say?", listOf(
            "I'll do whatever you ask - I just love the monarchy!",
            "Ask me nicely and I might consider it.",
            "Stop ordering me about and get behind the bar where you belong!"), setOf(1)),
        // The seventh has two good answers, and any answer passes once the first six are right (OSRS wiki trivia).
        Question("7/7: A Draynor bank guard asks you if you've seen any suspicious characters lately, because the bank has been robbed. What do you say?", listOf(
            "No, especially not that wise old man, who doesn't look at all suspicious.",
            "If I do I'll let you know.",
            "Yes, that wise old man over there looks incredibly dodgy."), setOf(0, 1, 2))
    )
    private val order = questions.map { listOf(0, 1, 2).shuffled() }
    private var wrong = 0

    override fun addConversation() {
        npc("Greetings, @name.")
        exec { player, _ ->
            loadLabel(player, when (stage(player)) {
                SEE_WOM -> "menu_new"
                FETCH_RING -> "menu_ring"
                TEST_FAILED -> "menu_retake"
                else -> "menu_done"
            })
        }

        label("menu_new")
            options(
                DialogueOption("sent", "Queen Ellamaria has sent me to seek your guidance."),
                DialogueOption("more", "More...", skipPlayer = true)
            )
        label("menu_ring")
            options(
                DialogueOption("reobtain", "How can I re-obtain the Ring of Charos?", optionIf = { p, _ -> !GardenOfTranquility.hasRing(p) && !GardenOfTranquility.ringStored(p) }),
                DialogueOption("returned", "I have returned to you with the Ring of Charos.", "I have returned to you with the Ring of Charos. Now will you reveal its 'hidden power beyond belief'?",
                    optionIf = { p, _ -> GardenOfTranquility.hasRing(p) || GardenOfTranquility.ringStored(p) }),
                DialogueOption("more", "More...", skipPlayer = true)
            )
        label("menu_retake")
            options(
                DialogueOption("retake", "Can I retake the diplomacy test?"),
                DialogueOption("more", "More...", skipPlayer = true)
            )
        label("menu_done")
            options(
                DialogueOption("thanks", "Thanks for your help, wise old man."),
                DialogueOption("more", "More...", skipPlayer = true),
                DialogueOption("thousand", "[Charm] I think you wanted to give me a thousand coins...", "I think you wanted to give me a thousand coins...", optionIf = { p, _ -> charmed(p) })
            )
        label("more")
            exec { player, npc -> ordinary(player, npc) }
            goto("nowhere")

        label("sent")
            npc("Ellamaria? Well, if you're in her service my guidance is this: do the fastest run that you can off the shortest pier you can find.")
            player("You know Queen Ellamaria?")
            npc("Oh yes, we go way back, long before she married that fool the King of Varrock. She wasn't always royal you know.")
            player("Really?")
            npc("No, in her youth she was a barmaid at the Blue Moon inn. All that fancy talk, that's just for show. No, the Ellamaria I knew was as common as muck, until she lucked onto good King Roald.")
            player("I'll certainly look at her in a different light when I return to Varrock.")
            npc("So what sort of guidance has Little-Miss-Hoity-Toity sent you to seek?")
            player("I am supposed to gain some knowledge of diplomacy and persuasion from you.")
            npc("That is an area that - luckily for you, young @name - I have studied. Have you heard of the diplomat known as Charos?")
            player("Charos? I must say the name rings a bell...")
            player("Charos...")
            player("Yes, I remember! Once, during my travels to Morytania, I came upon an item of magical jewellery called the Ring of Charos.")
            npc("You have found the Ring of Charos?!? Tell me - do you still have it in your possession?")
            exec { player, _ ->
                loadLabel(player, when {
                    GardenOfTranquility.hasRing(player) && anyInEquipment(player, Items.RING_OF_CHAROS_4202, Items.RING_OF_CHAROSA_6465) -> "wearing"
                    GardenOfTranquility.hasRing(player) -> "in_bag"
                    GardenOfTranquility.ringStored(player) -> "stored"
                    else -> "lost"
                })
            }
        label("wearing")
            player("Yes, I'm wearing it at the moment. Is it important, then?")
            goto("history")
        label("in_bag")
            player("Yes, I have it in my bag. Is it important, then?")
            goto("history")
        label("stored")
            player("Yes, I have it stored somewhere. Is it important, then?")
            npc("Important?!? This ring possesses hidden power beyond belief! Go and get it, and I will tell you its secrets.")
            exec { player, _ -> setStage(player, FETCH_RING) }
            goto("nowhere")
        label("lost")
            player("No, I'm afraid that I lost it at some point.")
            npc("Lost the Ring of Charos?!? That is indeed a disastrous turn of events. This ring that you have so casually thrown away possesses hidden power beyond belief.")
            exec { player, _ -> setStage(player, FETCH_RING) }
        label("reobtain")
            player("How can I re-obtain the Ring of Charos?")
            npc("If everything I have heard about Charos's ring is true, it will not stay lost forever. Where did you originally find it?")
            player("I ... um ... 'borrowed' it from a rather shady character called Fenkenstrain.")
            npc("In order to find the ring it may be wise to return to Fenkenstrain - he may have found a way to regain it. If you manage to reobtain the ring, return to me and I will reveal its secrets to you.")
            goto("nowhere")

        label("returned")
            exec { player, _ -> loadLabel(player, if (GardenOfTranquility.hasRing(player)) "joking" else "not_on_you") }
        label("not_on_you")
            npc("I don't see it on you - do you have it in your bag?")
            player("Er, no - I've stored it somewhere.")
            npc("Well go and get it then, and I will tell you its secrets.")
            goto("nowhere")
        label("joking")
            npc("The Ring of Charos? What's that?")
            player("I thought you told me to-")
            npc("Just joking, @name - good good, I will now tell you what this ring is capable of.")
            goto("history")

        label("retake")
            npc("Do you have the ring with you?")
            exec { player, _ ->
                loadLabel(player, when {
                    GardenOfTranquility.hasRing(player) -> "here_goes"
                    GardenOfTranquility.ringStored(player) -> "in_bank"
                    else -> "lost_again"
                })
            }
        label("in_bank")
            player("I have it stored in the bank. Should I go and get it then?")
            npc("Yes, yes get it and return back to me.")
            goto("nowhere")
        label("lost_again")
            player("No, I'm afraid that I lost it at some point.")
            npc("Lost the Ring of Charos?!? That is indeed a disastrous turn of events. This ring that you have so casually thrown away possesses hidden power beyond belief.")
            goto("reobtain")

        label("history")
            npc("Charos rose to power under the rule of Lord Drakan of Morytania, his only living servant. The Vampyre Lord suffered the existence of Charos because of the talents that this sophisticated diplomat had to offer.")
            player("The art of persuasion?")
            npc("Indeed. Charos had many uses - spy, assassin, negotiator - because he could convince anyone to do his wishes. These talents were in some part Charos's own, but greatly enhanced by the ring that he fashioned.")
            player("The Ring of Charos.")
            npc("Exactly. One who wears the ring must possess some innate ability of their own, which the ring enhances so that the wearer can convince all but the most strong- minded to do their bidding.")
            player("What happened to Charos? And why did Fenkenstrain have the ring?")
            npc("Charos had a castle built on the northern coast of Morytania, where he dwelt for many years in service to Drakan. None really know what became of him, but some say that he became too certain of his abilities,")
            npc("and turned them on his master. This would have been his ultimate downfall, for the ring's power would have had little or no effect upon Drakan.")
            npc("Fenkenstrain probably found the ring many years later, buried somewhere within the depths of Charos's castle.")
            player("So what you are telling me is that nobody really knows what happened to Charos? That he could still be alive? And if he is still alive...")
            npc("...he would naturally come looking for the ring that is his by right. But I don't believe that you should worry about that - it has been many years since his disappearance, and the likelyhood is that he is dead.")
            player("Still - it doesn't inspire me with much confidence.")
            npc("I could activate the power within this ring for you, but for me to do that I must know that you will use it wisely. To do that I must ask you a few questions, to see how good a diplomat you can be.")
            player("Okay, go ahead...")
            goto("q0")

        label("here_goes")
            npc("Well, if you think it will do any good ... here goes then-")
            goto("q0")

        // The seven questions: each a box with the question, then its three answers to pick from.
        for (q in questions.indices) {
            val question = questions[q]
            val shown = order[q]
            label("q$q")
                exec { _, _ -> if (q == 0) wrong = 0 }
                line(*splitQuestion(question.text))
                options(
                    DialogueOption("a$q-0", "[A] ${question.answers[shown[0]]}", skipPlayer = true),
                    DialogueOption("a$q-1", "[B] ${question.answers[shown[1]]}", skipPlayer = true),
                    DialogueOption("a$q-2", "[C] ${question.answers[shown[2]]}", skipPlayer = true)
                )
            for (pick in 0..2) {
                label("a$q-$pick")
                    exec { _, _ -> if (shown[pick] !in question.right) wrong++ }
                    goto(if (q == questions.size - 1) "verdict" else "q${q + 1}")
            }
        }

        label("verdict")
            player("Okay, I've answered your questions - what's the verdict?")
            npc("Mmmm, it was close but..")
            exec { player, _ -> loadLabel(player, if (wrong == 0) "passed" else "failed") }
        label("failed")
            exec { player, _ -> setStage(player, TEST_FAILED) }
            npc("... but I'm afraid that you don't seem to have the aptitude. To you, the Ring of Charos is but a worthless trinket.")
            options(
                DialogueOption("another_go", "I can't believe that - can I have another go?"),
                DialogueOption("thats_that", "Oh well, that's that I suppose.")
            )
        label("another_go")
            npc("Well, if you think it will do any good ... here goes then-")
            goto("q0")
        label("thats_that")
            npc("Now look, don't start making me feel sorry for you...")
            player("No, I'm just a dull-headed moron, you're right about that.")
            npc("I didn't say that - look, if you want another try, come back and speak to me again.")
            goto("nowhere")

        label("passed")
            npc("... Congratulations! You have clearly got what it takes to use the Ring of Charos. Wait a moment, @name...")
            exec { player, _ ->
                val worn = player.equipment.containsItem(Item(Items.RING_OF_CHAROS_4202)) || player.equipment.containsItem(Item(Items.RING_OF_CHAROSA_6465))
                activate(player)
                setStage(player, GATHERING)
                loadLabel(player, if (worn) "activated_worn" else "activated_palm")
            }
        label("activated_worn")
            item(Item(Items.RING_OF_CHAROSA_6465), "The wise old man passes his hand slowly over the Ring of Charos that encircles your ring-finger. Gradually, you feel the ring begin to vibrate with gentle energy.")
            npc("The Ring of Charos has now been opened to you, @name. You may use its power to charm the weak-minded, but it will only work whilst you are wearing it.")
            options(
                DialogueOption("thanks", "Thanks for your help, wise old man."),
                DialogueOption("thousand", "[Charm] I think you wanted to give me a thousand coins...", "I think you wanted to give me a thousand coins...")
            )
        label("activated_palm")
            item(Item(Items.RING_OF_CHAROSA_6465), "The wise old man passes his hand slowly over the Ring of Charos that lies in your outstretched palm. Gradually, you feel the ring begin to vibrate with gentle energy.")
            npc("The Ring of Charos has now been opened to you, @name. You may use its power to charm the weak-minded, but it will only work whilst you are wearing it.")
            player("Thanks for your help, wise old man.")
        label("thanks")
            npc("Funny, I thought you would take the chance to test the power of the ring on me! No matter - leave me be now, I have important surveillance duties to carry out.")
            goto("nowhere")
        label("thousand")
            npc("Ha ha! I thought you might try that!! But remember, @name - the power of the Ring of Charos will not work with everybody, especially not a wise old bird like me!")
        label("nowhere")
    }

    private fun splitQuestion(text: String): Array<String> {
        val out = mutableListOf<String>()
        var line = StringBuilder()
        for (word in text.split(" ")) {
            if (line.length + word.length + 1 > 58 && line.isNotEmpty()) { out.add(line.toString()); line = StringBuilder() }
            if (line.isNotEmpty()) line.append(' ')
            line.append(word)
        }
        if (line.isNotEmpty()) out.add(line.toString())
        return out.toTypedArray()
    }

    /** The plain ring becomes the activated one where it lies. */
    private fun activate(player: Player) {
        val worn = player.equipment.getSlot(Item(Items.RING_OF_CHAROS_4202))
        if (worn >= 0) { player.equipment.replace(Item(Items.RING_OF_CHAROSA_6465), worn); return }
        val held = player.inventory.getSlot(Item(Items.RING_OF_CHAROS_4202))
        if (held >= 0) player.inventory.replace(Item(Items.RING_OF_CHAROSA_6465), held)
    }
}

class ElstanDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (vb(player, VB_ELSTAN)) {
                0 -> "ask"
                in 1..3 -> if (inInventory(player, Items.MARIGOLDS_6010)) "have_marigolds" else "agreed"
                else -> "more_seeds"
            })
        }
        label("ask")
            player("Do you have any delphinium seeds to spare?")
            npc("I do have delphinium seeds, yes - but to spare, I'm not so sure. You don't look like that much of a gardener to me.")
            exec { player, _ -> loadLabel(player, if (charmed(player)) "charm1" else "pretty_good") }
        label("pretty_good")
            player("I'll have you know I'm a pretty good farmer, actually!")
            goto("nowhere")
        label("charm1")
            options(
                DialogueOption("pretty_good_end", "I'll have you know I'm a pretty good farmer, actually!"),
                DialogueOption("expert", "[Charm] That is why I have come to an expert for advice.", "That is why I have come to an expert for advice.")
            )
        label("pretty_good_end")
            goto("nowhere")
        label("expert")
            npc("Ah, now that I like the sound of. So people are saying I'm an expert, then?")
            options(
                DialogueOption("just_said", "No, I just said that to get you to give me some seeds."),
                DialogueOption("milk", "Yeah, carry on - milk it for all it's worth."),
                DialogueOption("the_expert", "[Charm] Not just AN expert, Elstan - they say you are THE expert.", "Not just AN expert, Elstan - they say you are THE expert.")
            )
        label("just_said")
            npc("Really?!? Well, give me any more of that kind of talk and I'll give you something to remember me by, and I'll tell you now that it ain't seeds!!")
            goto("nowhere")
        label("milk")
            npc("What?!? Any more of that talk and it'll be curtains for you, mate!")
            goto("nowhere")
        label("the_expert")
            npc("I can't say that I'm surprised, really - I do seem to have the golden touch with the old gardening lark. Only just the other day I managed to grow a - I'm not boring you, am I?")
            options(
                DialogueOption("stop", "Yes, please stop right now."),
                DialogueOption("love_stories", "[Charm] Oh no, I love listening to gardening stories...", "Oh no, I love listening to gardening stories...")
            )
        label("stop")
            npc("As a matter of fact I will! I'm not wasting my time on the likes of you!")
            goto("nowhere")
        label("love_stories")
            npc("You do! That's the first person I've ever met has said that! Well, don't you worry mate, I've got millions of 'em!")
            options(
                DialogueOption("kill_me", "Somebody kill me now."),
                DialogueOption("millions", "[Charm] Millions? Ah, just what I wanted to hear...", "Millions? Ah, just what I wanted to hear...")
            )
        label("kill_me")
            goto("nowhere")
        label("millions")
            npc("Ah, but there's plenty of time for stories. You wanted delphinium seeds, did you say?")
            player("Er .. what ... er ...")
            player("Yes, delphinium seeds!")
            npc("As I'm in an especially good mood I think I will let you have some. But you have to do something for me first.")
            player("And what's that?")
            npc("I need some marigolds to give to Lyra, one of my fellow gardeners over in Morytania. She's a bit mysterious, and has some - well - sinister ways to be sure, but she's just my type.")
            player("So, a bunch of marigolds then?")
            npc("Yes, and while I'm at it I can see how good a gardener you are. Grow those marigolds in this flower patch here from seed to flower, pick them and give them to me, and I'll give you some delphinium seeds.")
            exec { player, _ -> loadLabel(player, if (inInventory(player, Items.MARIGOLDS_6010)) "already" else "deal") }
        label("already")
            player("I have those marigolds for you.")
            npc("Ah, fantastic - Lyra will surely be mine now! Here you go mate, here's those delphinium seeds you were after. Yes, here you go - I hope they grow for you.")
            exec { player, _ -> if (removeItem(player, Item(Items.MARIGOLDS_6010, 1))) { setVb(player, VB_ELSTAN, 4); addItemOrDrop(player, Items.DELPHINIUM_SEED_6457, 4) } }
            goto("nowhere")
        label("deal")
            options(
                DialogueOption("okay", "Okay, I'll grow you some marigolds."),
                DialogueOption("no_time", "No, I don't have time to do that."),
                DialogueOption("sure", "[Charm] Are you sure you don't just want to give me the seeds now?", "Are you sure you don't just want to give me the seeds now?")
            )
        label("okay")
            exec { player, _ -> if (vb(player, VB_ELSTAN) == 0) setVb(player, VB_ELSTAN, 1) }
            goto("nowhere")
        label("no_time")
            npc("Have it your own way, mate. No seeds for you then.")
            goto("nowhere")
        label("sure")
            npc("Strange - there's this funny buzzing in my head that says that I should - but I don't think I will. I need those marigolds for Lyra.")
            goto("deal")

        label("have_marigolds")
            player("I have those marigolds for you.")
            exec { player, _ -> loadLabel(player, if (vb(player, VB_ELSTAN) == 3) "grown_here" else "not_here") }
        label("not_here")
            npc("Hang on, I didn't see you growing any marigolds! I want them grown here, in this patch.")
            player("But they'll be no different to any other marigolds!")
            npc("Do you want those seeds or not?")
            player("If you're going to be like that, it'll take more than flowers to make Lyra want to date you.")
            goto("nowhere")
        label("grown_here")
            npc("Ah, fantastic - Lyra will surely be mine now! Here you go mate, here's those delphinium seeds you were after.")
            npc("Yes, here you go - I hope they grow for you.")
            exec { player, _ -> if (removeItem(player, Item(Items.MARIGOLDS_6010, 1))) { setVb(player, VB_ELSTAN, 4); addItemOrDrop(player, Items.DELPHINIUM_SEED_6457, 4) } }
            item(Item(Items.DELPHINIUM_SEED_6457), "Elstan gives you some delphinium seeds.")
            goto("nowhere")
        label("agreed")
            player("What did I agree to do for delphinium seeds?")
            npc("I need some marigolds so that I can woo Lyra. Grow them from seed to flower in this flower patch here, pick them and give them to me, and I'll give you some delphinium seeds.")
            goto("nowhere")

        label("more_seeds")
            player("Can I have some more delphinium seeds?")
            exec { player, _ -> loadLabel(player, if (GardenDialogues.give(player, Items.DELPHINIUM_SEED_6457, 4)) "more_given" else "more_no_room") }
        label("more_no_room")
            npc("I would give you some, but you don't appear to have room to carry them.")
            goto("nowhere")
        label("more_given")
            npc("Yes, here you go - I hope they grow for you.")
            item(Item(Items.DELPHINIUM_SEED_6457), "Elstan gives you some delphinium seeds.")
        label("nowhere")
    }
}

class LyraDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (vb(player, VB_LYRA)) { 0 -> "ask"; 1 -> "asked"; 2 -> "grown"; else -> "more_seeds" })
        }
        label("ask")
            player("Do you have any orchid seeds to spare?")
            npc("Please, do not bother me - I have problems to attend to.")
            exec { player, _ -> loadLabel(player, if (charmed(player)) "charm1" else "sorry") }
        label("sorry")
            player("Oh sorry, I didn't mean to take up your valuable time.")
            goto("nowhere")
        label("charm1")
            options(
                DialogueOption("sorry", "Oh sorry, I didn't mean to take up your valuable time.", skipPlayer = true),
                DialogueOption("problems", "[Charm] If you tell me your problems, I may be able to help you.", "If you tell me your problems, I may be able to help you.")
            )
        label("problems")
            npc("As you ask so nicely I will relate my problems to you, but I very much doubt that you may help me at all.")
            player("Try me.")
            npc("You must think it strange that a girl such as myself would choose to ply her trade in a place such as this, this darkest of lands.")
            options(
                DialogueOption("treat", "No, not really - you fit in here a treat."),
                DialogueOption("wondering", "[Charm] Yes, I was wondering about that.", "Yes, I was wondering about that.")
            )
        label("treat")
            npc("Then begone simple fool and halt your churlish tongue. There are things about me that would leave you with nightmares for the rest of your life.")
            goto("nowhere")
        label("wondering")
            npc("My mother, Alice, tends to our farming shop in yonder farmhouse, while I tend to this small allotment. Passing trade has quite literally died off in recent years, and with it our income.")
            options(
                DialogueOption("move", "I can only say one thing to you - move."),
                DialogueOption("hard", "[Charm] Times must be very hard for you.", "Times must be very hard for you.")
            )
        label("move")
            npc("And leave behind all that we possess?!? Never!!!")
            goto("nowhere")
        label("hard")
            npc("It is but the smallest of our worries. We get by, we survive, on the miserable harvests that I grow here. The price of our survival is what pains me, as it is a price I have paid with the souls of others.")
            options(
                DialogueOption("psycho", "Ah, it all makes sense now - you're a psychopath."),
                DialogueOption("cause", "[Charm] Whatever you've done, I'm sure you had just cause.", skipPlayer = true)
            )
        label("psycho")
            goto("nowhere")
        label("cause")
            npc("You say this, but you know nothing of my crimes. I cannot tell you all, but this much I will say - that being allowed to exist in this land is a privilege that must be paid for, and the cost is dear.")
            options(
                DialogueOption("yawn", "*Yawn* Could you get to the point please?", skipPlayer = true),
                DialogueOption("fee", "[Charm] And what is the nature of this fee that you pay?", "And what is the nature of this fee that you pay?")
            )
        label("yawn")
            npc("If your time is so pressing then leave me be and go about your business!")
            goto("nowhere")
        label("fee")
            npc("Mother and I must pay a tithe of blood to the vampyres. Father would have protected us, but he is no longer with us, although his presence still walks among us in the fields. We pay with the blood of others.")
            options(
                DialogueOption("withdraw", "Er, can I withdraw my offer of help now?"),
                DialogueOption("whose", "[Charm] If not yours, then whose blood are you offering?", "If not yours, then whose blood are you offering?")
            )
        label("withdraw")
            goto("nowhere")
        label("whose")
            npc("Sometimes I travel to market fairs in distant lands, and I use my feminine arts to lure young farmers back to this land; then the vampyres come for them and I see them no more.")
            options(
                DialogueOption("enjoy", "Something tells me that you actually enjoy it, really."),
                DialogueOption("guilt", "[Charm] How can you deal with so much guilt?", "How can you deal with so much guilt?")
            )
        label("enjoy")
            npc("I would not talk so if I were you - I know a secret call that will bring the vampyres here right now, and then you may live only long enough to feel regret for your impertinence.")
            goto("nowhere")
        label("guilt")
            npc("Please - ask me no more. You said that you were looking for some orchid seeds? I do have some as a matter of fact, and you may as well have them because they do not grow well in this grim land.")
            player("Okay, can I have them then...")
            npc("You must pass a test first. These are no ordinary flowers, and no ordinary farmer can grow them. You must grow onions here in one of these patches, and when they are fully grown I will give you the seeds.")
            goto("deal")
        label("deal")
            options(
                DialogueOption("onions", "That's a deal - I'll grow a patch of onions for you."),
                DialogueOption("loitered", "I think not - I've loitered too long in this land."),
                DialogueOption("saradomin", "[Charm] Oh for Saradomin's sake, just give me the seeds!", "Oh for Saradomin's sake, just give me the seeds!")
            )
        label("onions")
            exec { player, _ -> if (vb(player, VB_LYRA) == 0) setVb(player, VB_LYRA, 1) }
            npc("Speak to me when they are fully grown. You need not pick them for me, I will be able to assess your skills by simply watching you.")
            goto("nowhere")
        label("loitered")
            npc("Yes, I agree - far too long.")
            goto("nowhere")
        label("saradomin")
            npc("This feeling in my head - it is so strange - and it is a feeling I have felt before, although I cannot explain it. If you are trying to use some unnatural power over me, you have failed.")
            goto("deal")

        label("asked")
            player("What did you ask me to do?")
            npc("I need you to grow some onions in one of these vegetable patches, from seed until they are fully grown - then I will give you some orchid seeds.")
            goto("nowhere")
        label("grown")
            player("Okay, I've grown those onions like you asked.")
            exec { player, _ -> loadLabel(player, if (freeSlots(player) < 2) "grown_no_room" else "grown_give") }
        label("grown_no_room")
            npc("Yes, you have demonstrated that you have some moderate skills as a farmer, but I fear that you would not have the space to carry them.")
            goto("nowhere")
        label("grown_give")
            npc("Yes, you have demonstrated that you have some moderate skills as a farmer. Take these seeds, and do with them what you will.")
            exec { player, _ -> setVb(player, VB_LYRA, 3); addItemOrDrop(player, Items.ORCHID_SEED_6458, 3); addItemOrDrop(player, Items.ORCHID_SEED_6459, 3) }
            item(Item(Items.ORCHID_SEED_6458), "Lyra gives you some orchid seeds.")
            goto("nowhere")

        label("more_seeds")
            player("Can I have some more orchid seeds?")
            exec { player, _ -> loadLabel(player, if (freeSlots(player) < 2) "more_no_room" else "more_give") }
        label("more_no_room")
            npc("I would give you some orchid seeds, but I fear that you would not have the space to carry them.")
            goto("nowhere")
        label("more_give")
            exec { player, _ -> addItemOrDrop(player, Items.ORCHID_SEED_6458, 3); addItemOrDrop(player, Items.ORCHID_SEED_6459, 3) }
            item(Item(Items.ORCHID_SEED_6458), "Lyra gives you some orchid seeds.")
        label("nowhere")
    }
}

class KragenDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when (vb(player, VB_KRAGEN)) { 0 -> "ask"; 1 -> "asked"; 2 -> "grown"; else -> "more_seeds" })
        }
        label("ask")
            player("Do you have any snowdrop seeds to spare?")
            npc("No I don't, as it happens. Sorry.")
            exec { player, _ -> loadLabel(player, if (charmed(player)) "charm1" else "told") }
        label("told")
            player("But I was told that you did!")
            npc("Well, you were told wrong then!")
            npc("Goodbye!!")
            goto("nowhere")
        label("charm1")
            options(
                DialogueOption("told_opt", "But I was told that you did!", skipPlayer = true),
                DialogueOption("irritable", "[Charm] You seem to be a little irritable, my friend.", "You seem to be a little irritable, my friend.")
            )
        label("told_opt")
            goto("told")
        label("irritable")
            npc("Oh, you think so?!? And what concern is it of yours?")
            options(
                DialogueOption("not_concerned", "I'm not concerned, I just want you to give me some snowdrop seeds."),
                DialogueOption("upset", "[Charm] I don't like to see a fellow human being so upset.", "I don't like to see a fellow human being so upset.")
            )
        label("not_concerned")
            npc("Is that right?!? Well, I do actually have some snowdrop seeds, but you would be the last person I would give them to.")
            goto("nowhere")
        label("upset")
            npc("I must say, you don't often meet people who show concern the way you have done.")
            options(
                DialogueOption("cant_take", "I can't take it anymore - just give me the seeds."),
                DialogueOption("ails", "[Charm] So what ails you, my friend?", "So what ails you, my friend?")
            )
        label("cant_take")
            npc("And to think I listened to you! I was right after all - there is no kindness between human beings anymore.")
            goto("nowhere")
        label("ails")
            npc("All these people, asking me to look after their crops! And no-one ever asking me how I feel, or if there's something they can do for me!")
            options(
                DialogueOption("whining", "Oh stop whining, it's not like you do it for free."),
                DialogueOption("anything", "[Charm] Well, is there anything I can do for you?", "Well, is there anything I can do for you?")
            )
        label("whining")
            line("Kragen stares at you in silence, in such a manner that says to you that it's probably best to end this conversation right now.")
            goto("nowhere")
        label("anything")
            npc("Oh, that's very kind of you! And there I was, thinking of giving it all up and heading off across the seas to find my fortune!")
            options(
                DialogueOption("cabin_boys", "Don't let me stop you, there are plenty of ships missing cabin boys."),
                DialogueOption("what_can_i", "[Charm] So what can I do for you?", "So what can I do for you?")
            )
        label("cabin_boys")
            npc("If you carry on speaking to me like that I might just put this spade to good use, and I'm not talking about digging!")
            goto("nowhere")
        label("what_can_i")
            npc("I'd like just for once for somebody to grow something for me. Just something simple; some vegetables would be nice.")
            player("How about some potatoes?")
            npc("Nah, there's a whole field of them over to the west. I don't have any particular use for onions, so how about cabbages, then?")
            player("Cabbages? Sounds good to me. Where do you want me to grow them?")
            npc("Oh, in one of these allotments here. Plant them from seed, and when they're ready for harvesting let me know, I'll give you your seeds.")
            goto("deal") // a label is a stage of its own: the line above does not run on into it
        label("deal")
            options(
                DialogueOption("cabbages", "That's a deal - I'll let you know when your cabbages are ready."),
                DialogueOption("not_wasting", "I'm not wasting my time growing cabbages."),
                DialogueOption("hate", "[Charm] Aarrrrrghhhh! I hate cabbages!!!! Give me the seeds!!!!!", "Aarrrrrghhhh! I hate cabbages!!!! Give me the seeds!!!!!")
            )
        label("cabbages")
            exec { player, _ -> if (vb(player, VB_KRAGEN) == 0) setVb(player, VB_KRAGEN, 1) }
            goto("nowhere")
        label("not_wasting")
            npc("And I'm not wasting my seeds on an upstart like you!")
            goto("nowhere")
        label("hate")
            npc("Give ... you ... the ...")
            npc("... yes I should ...")
            npc("... no I won't ...")
            npc("Not after speaking to me like that you upstart!!! Is it a deal or not?!?")
            goto("deal")

        label("asked")
            player("What did you ask me to do?")
            npc("You said that you would grow me some cabbages in one of these allotments. When they're ready for harvest come and talk to me, and I'll give you those snowdrop seeds that you're after.")
            goto("nowhere")
        label("grown")
            player("Okay, I've grown those cabbages like you asked.")
            npc("Yes, I saw - what fine farming prowess! Nobody has ever done anything like that for me before; here you go, these are the seeds you were after I believe.")
            exec { player, _ -> loadLabel(player, if (hasSpaceFor(player, Item(Items.SNOWDROP_SEED_6460, 4))) "grown_give" else "no_room") }
        label("grown_give")
            exec { player, _ -> setVb(player, VB_KRAGEN, 3); addItemOrDrop(player, Items.SNOWDROP_SEED_6460, 4) }
            npc("Yes, here you go - I hope they grow for you.")
            item(Item(Items.SNOWDROP_SEED_6460), "Kragen gives you some snowdrop seeds.")
            goto("nowhere")
        label("no_room")
            npc("I would give you some, but you don't appear to have room to carry them.")
            goto("nowhere")

        label("more_seeds")
            player("Can I have some more snowdrop seeds?")
            exec { player, _ -> loadLabel(player, if (GardenDialogues.give(player, Items.SNOWDROP_SEED_6460, 4)) "more_given" else "no_room") }
        label("more_given")
            npc("Yes, here you go - I hope they grow for you.")
            item(Item(Items.SNOWDROP_SEED_6460), "Kragen gives you some snowdrop seeds.")
        label("nowhere")
    }
}

class DantaeraDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (vb(player, VB_DANTAERA) == 0) "ask" else "lost") }
        label("ask")
            player("Do you know how I could grow a White Tree?")
            npc("There are no more White Trees left in the world - they have all been chopped down, and their beauty has forever left this world.")
            exec { player, _ -> loadLabel(player, if (charmed(player)) "charm1" else "over") }
        label("over")
            player("Then my quest is over - I cannot grow a White Tree.")
            npc("Even if there were a White Tree somewhere I would not tell you, for as soon as it would grow then it would be slaughtered in its prime. Man's hunger for fire is greater than his admiration of beauty.")
            goto("nowhere")
        label("charm1")
            options(
                DialogueOption("over", "Then my quest is over - I cannot grow a White Tree.", skipPlayer = true),
                DialogueOption("not_telling", "[Charm] I think that there is something that you are not telling me.", "I think that there is something that you are not telling me.")
            )
        label("not_telling")
            npc("Am I so transparent? You have seen through me; there is something I would rather not tell you.")
            options(
                DialogueOption("chill", "You need to chill out and stop taking yourself so seriously."),
                DialogueOption("burden", "[Charm] A secret is a dreadful burden to have to keep to yourself.", "A secret is a dreadful burden to have to keep to yourself.")
            )
        label("chill")
            npc("Leave me in peace then, if you are so unable to understand my grief.")
            goto("nowhere")
        label("burden")
            npc("It is not hard to keep this secret - to give it away would cause me great sorrow.")
            player("I don't see how. Tell me your secret, and I will keep it as well as you have done.")
            npc("Very well - I feel deep trust in you for some reason. It is the White Tree, last survivor of a race of Trees that have disappeared from our landscape. Once they covered the land; now there is only one.")
            player("What happened to them?")
            npc("Man desired the wood of the White Tree, because of its wood of pure white. Need I tell you more?")
            player("I can fill in the rest. So where is the remaining White Tree?")
            npc("She stands atop Ice Mountain, alone and sorrowful; and, I fear, that she is dying.")
            player("If I took a cutting from ... her ... then I could grow another one.")
            npc("Yes, but she only has life enough to produce one shoot. Cut this shoot, and she will die, last of her kind gone forever. If you failed to grow this shoot, there would be no more White Trees.")
            options(
                DialogueOption("get_out", "You should get out a bit more and quit worrying about trees."),
                DialogueOption("die_anyway", "[Charm] Unless you allow me to do this she will die anyway.", "Unless you allow me to do this she will die anyway.")
            )
        label("get_out")
            npc("No, I am afraid I cannot do that. She is the last White Tree, and I am the last to care about her. I will not let her pass away alone and unloved.")
            goto("nowhere")
        label("die_anyway")
            npc("I know, but I try not to think about that. You speak truly - she does not have much time left.")
            player("Then will you allow me to take this cutting?")
            exec { player, _ -> if (vb(player, VB_DANTAERA) == 0) setVb(player, VB_DANTAERA, 1) }
            npc("Do so with my blessing. I wish you good fortune, @name. Go now, and save the beauty of the White Tree.")
            goto("nowhere")

        label("lost")
            player("I have lost the cutting from the White Tree.")
            npc("I do not believe what I am hearing, after everything you said to me before!")
            player("Er, yes I know ... sorry ...")
            npc("Maybe - just maybe - there might be another shoot somewhere on the Tree that you can take as a cutting. Go and have a look, before she dies without offspring!")
        label("nowhere")
    }
}

class AlainDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("I need to ask you about strong plant cures.")
        npc("Well, you have come to the right person, then - I researched exotic plant diseases as part of my druidic training. What is the affliction that you need to cure?")
        player("Bernald up in Burthorpe has got some seriously diseased grapevines. I tried plant cure on them, but it didn't seem to have any positive effect.")
        npc("Ah, so is this the famous Burthorpe Vine?")
        player("The very one.")
        npc("I'm afraid that my researches did not extend to Burthorpe Vine. Bernald and his ancestors have always closely guarded their heritage, that vine. In fact, I'm surprised that he has involved you.")
        player("Er, I did have some ... assistance there.")
        npc("I see. Well, if it involves some unnatural power I would rather not know. I prefer the use of power that can be brought forth from the plants around us.")
        options(
            DialogueOption("suggest", "Are you sure there's nothing you can suggest?"),
            DialogueOption("hiding", "[Charm] You're hiding something from me.", "You're hiding something from me.", optionIf = { p, _ -> charmed(p) })
        )
        label("suggest")
            npc("Well...")
            npc("There is one thing you could try. One of the most potent cures I have discovered involves using the natural power held within a very special mineral, but it is a very closely guarded secret.")
            player("Do you mean the rune essence?")
            npc("You know of that?!? Then I can do no further harm here. You can make a potent plant cure by mixing some crumbled rune essence into a normal plant cure. This may possibly cure Bernald's vines.")
            exec { player, _ -> if (vb(player, VB_BERNALD) == 2) setVb(player, VB_BERNALD, 3) }
            player("Thank you Alain, I will try it out immediately!")
            goto("nowhere")
        label("hiding")
            npc("This is the power you are abusing!! I feel it now - it emanates from the ring you wear, a festering fountain of corruption that appalls my very soul!!!")
            player("Oh, sorry. I forgot that it only works on the weak- minded.")
            npc("You, @name, are the one who must be weak- minded, if you consider using such a dreadful weapon. Beware - it may one day be your downfall.")
        label("nowhere")
    }
}

class BernaldGardenDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val b = vb(player, VB_BERNALD)
            loadLabel(player, when {
                b == 0 -> "start"
                b == 1 -> "deal_made"
                b == 2 -> "failed"
                b == 3 -> "alain"
                b == 4 -> "cured"
                !hasAny(player, Items.VINE_SEED_6456) && !GardenOfTranquility.bedPlanted(player, Bed.VINE) -> "more"
                else -> "how"
            })
        }
        label("start")
            npc("Do you know anything about grapevine diseases?")
            player("I might - what's the problem?")
            npc("You see those grapevines over there?")
            player("Yes. They don't look too happy at the moment.")
            npc("They've come down with some strange disease that I've never encountered before. I've tried everything with them, but nothing seems to work. If it carries on like this I will lose all this year's crops.")
            player("I could probably help you with that, but I'd need something in return.")
            npc("Anything, you just need to ask!")
            player("Well, I'd like a supply of Burthorpe Vine seeds.")
            npc("I'm afraid I can't do that.")
            exec { player, _ -> loadLabel(player, if (charmed(player)) "charm1" else "anything") }
        label("anything")
            player("I thought you said anything!")
            npc("I'm afraid that is the one thing I cannot give you. Burthorpe Vine has been bred over many years and many past generations of my family. I could never give away something so special.")
            goto("nowhere")
        label("charm1")
            options(
                DialogueOption("anything_opt", "I thought you said anything!", skipPlayer = true),
                DialogueOption("only_way", "[Charm] But it is the only way that these vines will be cured.", "But it is the only way that these vines will be cured.")
            )
        label("anything_opt")
            goto("anything")
        label("only_way")
            npc("Hmm, you may be right. If I lose these crops what use are more seeds to me, when I have gone out of business? Very well then, this is the deal - cure my vines and I will give you some Burthorpe Vine seeds.")
            options(
                DialogueOption("accept", "I accept the deal."),
                DialogueOption("hard_work", "Actually, it seems like a lot of hard work for nothing.")
            )
        label("accept")
            exec { player, _ -> if (vb(player, VB_BERNALD) == 0) setVb(player, VB_BERNALD, 1) }
            goto("nowhere")
        label("hard_work")
            npc("I wouldn't call my livelihood 'nothing' if I were you. Very well, I shall find someone else to assist me.")
            goto("nowhere")

        // Between the deal and the first try with plant cure there is no line in the transcript; he repeats his worry.
        label("deal_made")
            npc("You see those grapevines over there?")
            player("Yes. They don't look too happy at the moment.")
            goto("nowhere")

        label("failed")
            npc("Plant cure not doing the trick, eh?")
            player("I don't understand - it's worked with everything else.")
            npc("That grapevine disease must be much stronger than the usual. You'll need something a bit more potent to cut out that infection.")
            player("Do you know of any stronger cures?")
            npc("No, I don't - but I know of a man who might. Not far from here there's a druid gardener who goes by the name of Alain. He's an expert on things like this, so they tell me.")
            player("Why didn't you just go and ask him yourself?")
            npc("These vines are very precious indeed. I could not hazard the risk that someone would steal my grapes while I was away - they may be diseased, but they still contain Burthorpe Vine seeds.")
            goto("nowhere")

        label("alain")
            npc("Have you spoken to Alain yet?")
            player("Yes. He has given me some knowledge so that I can make a more potent plant cure.")
            npc("Let's hope that it does the job, then.")
            goto("nowhere")

        label("cured")
            npc("My vines are cured! You have worked a wonder here, @name! Here, you can have those seeds like I promised.")
            exec { player, _ -> loadLabel(player, if (GardenDialogues.give(player, Items.VINE_SEED_6456, 4)) "given" else "no_room") }
        label("given")
            exec { player, _ -> setVb(player, VB_BERNALD, 5) }
            npc("Yes, here you go - I hope they grow for you.")
            item(Item(Items.VINE_SEED_6456), "Bernald gives you some Burthorpe Vine seeds.")
            goto("nowhere")
        label("no_room")
            npc("I would give you some, but you don't appear to have room to carry them.")
            goto("nowhere")

        label("more")
            player("Do you have any more Burthorpe Vine seeds?")
            npc("What did you do with the ones I gave you?")
            player("Erm...")
            exec { player, _ -> loadLabel(player, if (GardenDialogues.give(player, Items.VINE_SEED_6456, 4)) "more_given" else "no_room") }
        label("more_given")
            npc("Yes, here you go - I hope they grow for you.")
            item(Item(Items.VINE_SEED_6456), "Bernald gives you some Burthorpe Vine seeds.")
            goto("nowhere")

        label("how")
            player("How are your grapes coming along?")
            npc("Marvellously, thanks to your help, @name!")
        label("nowhere")
    }
}

class AlthricDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (vb(player, VB_ALTHRIC) >= 1) "again" else if (charmed(player)) "charm1" else "plain") }
        label("plain")
            player("Can I have some rosebush seeds, please?")
            npc("No, I think not. These bushes are my pride and joy, and I will not give them away so cheaply.")
            goto("nowhere")
        label("charm1")
            options(
                DialogueOption("plain", "Can I have some rosebush seeds, please?", skipPlayer = true),
                DialogueOption("beautiful", "[Charm] These are the most beautiful rosebushes I've ever seen.", "These are the most beautiful rosebushes I've ever seen.")
            )
        label("beautiful")
            npc("Nice of you to say so, but I sense the use of some unnatural power underneath your fine words. You are concealing something of great evil, an evil that cannot touch someone of my purity.")
            player("Oh ... no, that's not true ...")
            exec { player, _ -> if (vb(player, VB_ALTHRIC) == 0 && stage(player) == GATHERING) setVb(player, VB_ALTHRIC, 1) }
            npc("Nonsense, you reek of this evil power! I suggest that you throw whatever dark talisman it is that you are using down the Edgeville well, and never think of it again! Either that or just simply destroy it!")
            goto("nowhere")
        label("again")
            player("Very nice rosebushes you have here.")
            npc("Yes, it has taken me many long hours in this garden to bring them to this state of near-perfection.")
        label("nowhere")
    }
}

class RoaldDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Greetings, your majesty.")
        npc("Yes, citizen. Do you need something?")
        options(
            DialogueOption("follow", "Would you like to follow me for a minute?"),
            DialogueOption("not_really", "Not really.")
        )
        label("not_really")
            npc("You will have to excuse me then. I am very busy as I have a kingdom to run!")
            goto("nowhere")
        label("follow")
            npc("Follow you?!? I am the King! I am the followed, not the follower!!")
            exec { player, _ -> loadLabel(player, if (charmed(player)) "charm1" else "bothered") }
        label("charm1")
            options(
                DialogueOption("bothered", "Well, if you can't be bothered then neither can I.", skipPlayer = true),
                DialogueOption("forgive", "[Charm] Of course, your majesty - please forgive me.", "Of course, your majesty - please forgive me.")
            )
        label("forgive")
            npc("Forgiveness is something that cannot be earned so easily. And I'm certainly not following you off on some wild goose chase when I have important matters of state to attend to.")
            options(
                DialogueOption("had_it", "That's it - I've had it with royalty."),
                DialogueOption("queen", "[Charm] The Queen asked me to bring you.", "The Queen asked me to bring you.")
            )
        label("had_it")
            npc("And I've had enough of peasantry! Get out of my castle!")
            goto("nowhere")
        label("queen")
            npc("Ellie?")
            npc("Now that's a different matter. Lead on, peasant - let's see what my darling wife has been up to now.")
            exec { player, _ -> GardenTourCutscene(player).start() }
            goto("nowhere")
        label("bothered")
            player("Well, if you can't be bothered then neither can I.")
            npc("Suit yourself.")
            player("No, you suit yourself.")
            npc("You're quite argumentative for a peasant.")
            player("I'm not the one who's arguing, you are.")
            npc("Then why do you keep answering me back?")
            player("No, you're answering me back.")
            player("Well, stop talking and I'll stop answering.")
            npc("No, you stop talking.")
            player("I have stopped talking.")
            npc("No you haven't, you're doing it now.")
            player("No, I'm just answering what you're saying.")
            npc("Okay, so if I don't say anything, you won't answer me back.")
            player("Suits me.")
            npc("Go on, then.")
            player("No, you first.")
            line("King Roald doesn't say anything to you.")
            line("You don't say anything back.")
            npc("See, that's better.")
            player("Yes, much better.")
            npc("What were you saying about me following you somewhere?")
            player("I can't remember, it was such a long time ago.")
            npc("Ah, that's a shame - I could have done with a breath of fresh air.")
            player("Oh well.")
            npc("Yes, never mind.")
            player("See you around.")
            npc("Yes, see you later.")
            npc("I thought you were going.")
            player("I was until you spoke to me again.")
            npc("I'm sorry, I'll stop speaking to you then.")
            player("See you around.")
            npc("Yes, see you later.")
        label("nowhere")
    }
}

/** Fruit from the White Tree after the quest; the Varrock medium diary's task (restored from its stand-in). */
fun whiteTreeFruitPicked(player: Player) {
    player.achievementDiaryManager.finishTask(player, DiaryType.VARROCK, 1, 16)
}
