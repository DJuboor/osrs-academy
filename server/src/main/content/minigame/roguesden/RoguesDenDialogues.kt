package content.minigame.roguesden

import core.api.addItemOrDrop
import core.api.openDialogue
import core.api.sendMessage
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.item.Item
import core.tools.END_DIALOGUE

/**
 * Brian O'Richard, who runs the maze (OSRS transcript, with 2009's handing over of the jewel in conversation rather
 * than at the doorway).
 */
class BrianDialogue(private val quick: Boolean = false) : DialogueFile() {
    private val B = RoguesDen.BRIAN
    private val E = FacialExpression.HALF_GUILTY

    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        when (stage) {
            0 -> when {
                RoguesDen.pendingCrates(p) > 0 -> { end(); openDialogue(p, CrateDialogue()) }
                quick && RoguesDen.hasAccess(p) -> { stage = 40; handle(componentID, buttonID) }
                quick -> { stage = 10; handle(componentID, buttonID) }
                RoguesDen.hasAccess(p) -> npc(B, E, "Hi again, what can I do for you?").also { stage = 30 }
                else -> npc(B, E, "Hi there, looking for a challenge are you?").also { stage = 1 }
            }
            1 -> options("Yes actually, what've you got?", "What is this place?", "No thanks.").also { stage = 2 }
            2 -> when (buttonID) {
                1 -> player(E, "Yes actually, what've you got?").also { stage = 10 }
                2 -> player(E, "What is this place?").also { stage = 20 }
                3 -> player(E, "No thanks.").also { stage = END_DIALOGUE }
            }
            10 -> {
                val skill = RoguesDen.missingSkill(p)
                if (skill != null) {
                    npc(B, E, "Shame, I don't think I have anything for you. Train up", "your $skill skill to at least 50 and I might be able to", "help you out.").also { stage = END_DIALOGUE }
                } else {
                    npc(B, E, "Aha, I have the perfect thing for you! See if you can get", "to the centre of my maze, the further you get the greater", "the rewards. There's even some special prizes if you make", "it right to the end.").also { stage = 11 }
                }
            }
            11 -> options("Ok that sounds good!", "What is this place?", "Actually I think I'll pass thanks.").also { stage = 12 }
            12 -> when (buttonID) {
                1 -> player(E, "Ok that sounds good!").also { stage = 13 }
                2 -> player(E, "What is this place?").also { stage = 20 }
                3 -> player(E, "Actually I think I'll pass thanks.").also { stage = END_DIALOGUE }
            }
            13 -> {
                giveJewel()
                RoguesDen.grantAccess(p)
                npc(B, E, "Great! Here's a jewel - it'll allow you to get out of the", "maze at any time. However that's all you're allowed to", "take in with you, no cheating!").also { stage = 14 }
            }
            14 -> npc(B, E, "Oh one last thing, if you happen to see my harmonica I'd", "really like to have it back.").also { stage = END_DIALOGUE }
            20 -> npc(B, E, "Ah welcome to my humble home, well actually it belongs", "to mummsie but she's getting on a bit so I look after the", "place for her.").also { stage = 21 }
            21 -> npc(B, E, "So are you interested in a challenge?").also { stage = if (RoguesDen.hasAccess(p)) 30 else 1 }
            30 -> options("I want to try the maze again!", "What is this place?", "Nothing thanks.").also { stage = 31 }
            31 -> when (buttonID) {
                1 -> player(E, "I want to try the maze again!").also { stage = 40 }
                2 -> player(E, "What is this place?").also { stage = 20 }
                3 -> player(E, "Nothing thanks.").also { stage = END_DIALOGUE }
            }
            40 -> {
                val skill = RoguesDen.missingSkill(p)
                when {
                    skill != null -> npc(B, E, "Shame, I don't think I have anything for you. Train up", "your $skill skill to at least 50 and I might be able to", "help you out.")
                    p.inventory.getAmount(RoguesDen.JEWEL) > 0 -> npc(B, E, "Great, well you've already got a jewel so away you go!")
                    else -> { giveJewel(); npc(B, E, "Certainly, here's another jewel, good luck!") }
                }
                stage = END_DIALOGUE
            }
        }
    }

    private fun giveJewel() {
        if (player!!.inventory.getAmount(RoguesDen.JEWEL) == 0) addItemOrDrop(player!!, RoguesDen.JEWEL)
    }
}

/** The doorway turning a player back, in Brian's voice. */
class BrianDoorwayDialogue(private val entry: RoguesDen.Entry) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val e = FacialExpression.HALF_GUILTY
        when (stage) {
            0 -> when (entry) {
                RoguesDen.Entry.NO_JEWEL -> npc(RoguesDen.BRIAN, e, "And where do you think you're going? A little too eager", "I think. Come and talk to me before you go wandering", "around in there.")
                RoguesDen.Entry.CARRYING -> npc(RoguesDen.BRIAN, e, "Tut tut tut, now you know you're not allowed to take", "anything except that jewel in with you.")
                RoguesDen.Entry.FOLLOWER -> npc(RoguesDen.BRIAN, e, "Sorry but I can't allow you to take your follower in there,", "never know what trouble they might cause.")
                RoguesDen.Entry.OK -> end()
            }.also { stage = END_DIALOGUE }
        }
    }
}

/** The mystic jewel: out of the maze on request. */
class MysticJewelDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        val e = FacialExpression.HALF_GUILTY
        when (stage) {
            0 -> if (RoguesDen.run(p) == null) {
                npc(RoguesDen.BRIAN, e, "You don't really need my help do you? You're not even in", "the maze yet!").also { stage = END_DIALOGUE }
            } else {
                npc(RoguesDen.BRIAN, e, "Want to come out then? Giving up are you? You know", "there's no time limit here.").also { stage = 1 }
            }
            1 -> options("Yes I'd like to leave!", "No I'm fine thanks.").also { stage = 2 }
            2 -> when (buttonID) {
                1 -> player(e, "Yes I'd like to leave!").also { stage = 3 }
                else -> player(e, "No I'm fine thanks.").also { stage = END_DIALOGUE }
            }
            3 -> npc(RoguesDen.BRIAN, e, "Right you are then, out you come.").also { stage = 4 }
            4 -> {
                end()
                val run = RoguesDen.run(p) ?: return
                if (run.leaving) return
                run.leaving = true
                RoguesDen.leave(p, RoguesDen.Exit.JEWEL)
            }
        }
    }
}

/** Brian's word as a run ends, and the experience box when the run paid. */
class BrianOutcomeDialogue(private val line: Array<String>, private val thievingXp: Int, private val agilityXp: Int) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        when (stage) {
            0 -> npc(RoguesDen.BRIAN, FacialExpression.HALF_GUILTY, *line).also { stage = if (thievingXp >= 0) 1 else 2 }
            1 -> interpreter!!.sendDialogue("You gained:", "$thievingXp Thieving Experience.", "$agilityXp Agility Experience.").also { stage = 2 }
            2 -> {
                end()
                if (RoguesDen.pendingCrates(p) > 0) openDialogue(p, CrateDialogue())
            }
        }
    }
}

/**
 * A rogue's equipment crate: the player picks the piece of rogue equipment they want, or a rogue kit. Unopened crates
 * wait with Brian (talking to him opens the next) so closing the window loses nothing.
 */
class CrateDialogue : DialogueFile() {
    private val first = listOf("Rogue mask" to 5554, "Rogue top" to 5553, "Rogue trousers" to 5555)
    private val second = listOf("Rogue gloves" to 5556, "Rogue boots" to 5557, "Rogue kit" to RoguesDen.ROGUE_KIT)

    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        when (stage) {
            0 -> interpreter!!.sendDialogue("You open a rogue's equipment crate. Choose one item to take.").also { stage = 1 }
            1 -> options(*(first.map { it.first } + "More...").toTypedArray(), title = "Take which item?").also { stage = 2 }
            2 -> if (buttonID in 1..3) take(first[buttonID - 1].second) else { stage = 3; handle(componentID, buttonID) }
            3 -> options(*(second.map { it.first } + "Back...").toTypedArray(), title = "Take which item?").also { stage = 4 }
            4 -> if (buttonID in 1..3) take(second[buttonID - 1].second) else { stage = 1; handle(componentID, buttonID) }
        }
    }

    private fun take(item: Int) {
        val p = player!!
        end()
        if (RoguesDen.openCrate(p, item)) {
            sendMessage(p, "You take the ${core.cache.def.impl.ItemDefinition.forId(item).name.lowercase()} from the crate.")
            if (RoguesDen.pendingCrates(p) > 0) openDialogue(p, CrateDialogue())
        }
    }
}

/** The rogue kit's "Build": one tool for one kit, for good. */
class RogueKitDialogue : DialogueFile() {
    private val tools = listOf("Spade" to 952, "Chisel" to 1755, "Rope" to 954, "Tinderbox" to 590)

    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> options(*tools.map { it.first }.toTypedArray(), title = "What do you want to make?").also { stage = 1 }
            1 -> {
                end()
                val p = player!!
                val tool = tools.getOrNull(buttonID - 1) ?: return
                if (p.inventory.remove(Item(RoguesDen.ROGUE_KIT, 1))) {
                    addItemOrDrop(p, tool.second)
                    sendMessage(p, "You turn the rogue kit into a ${tool.first.lowercase()}.")
                }
            }
        }
    }
}
