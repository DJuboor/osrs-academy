package content.skill

import core.api.openDialogue
import core.api.sendNPCDialogue
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.tools.END_DIALOGUE
import content.skill.slayer.SlayerRewardsInterface

/**
 * The Skilling master (NPC 8613, new in server/tools/cache Edits.kt NEW_NPCS, a Lumberjack Leif look-alike), by the pond
 * in Falador Park (npc_spawns.json): Talk-to, Assignment and Rewards, as a Slayer master's.
 */
object SkillingMaster {
    const val ID = 8613
    /** Skills on a page of Pick a skill's options: five options at most, with "More..." and "Never mind". */
    const val PICK_PAGE = 3

    /** The Tool Leprechauns' answer now that their gear is the masters' (ToolLeprechaunHandler, ToolLeprechaunDialogue). */
    const val LEPRECHAUN_LINE = "Me gear's not for coin no more! Earn yer points from the Skilling master in Falador Park or a Slayer master, and spend 'em with them."

    @JvmStatic fun leprechaunRewards(player: Player, npc: Int) = sendNPCDialogue(player, npc, LEPRECHAUN_LINE, FacialExpression.OLD_NORMAL)

    /** The master's answer to "I need another assignment.". */
    fun assignmentLine(player: Player): String = when (SkillingTasks.newTask(player)) {
        SkillingTasks.Assignment.STILL_GATHERING -> "You're still on your task: ${SkillingTasks.describe(player)}. Come back when it's done."
        SkillingTasks.Assignment.NONE -> "I've nothing for you that you haven't blocked. Unblock something in my rewards first."
        SkillingTasks.Assignment.ASSIGNED -> "Your new task: ${SkillingTasks.describe(player)}."
    }

    class Dialogue(private val assignment: Boolean = false) : DialogueFile() {
        /** Pick a skill's page of skills, [PICK_PAGE] at a time with "More..." (and "Never mind") after them. */
        private var page = 0
        private val pickable by lazy { SkillingPerks.pickable(player!!) }
        private fun pickShown() = pickable.drop(page * PICK_PAGE).take(PICK_PAGE)
        private fun pickMore() = pickable.size > (page + 1) * PICK_PAGE

        private fun pickPage() {
            val shown = pickShown()
            if (shown.isEmpty()) { npcl(ID, FacialExpression.FRIENDLY, "I've nothing I could set you right now."); stage = END_DIALOGUE; return }
            val names = shown.map { core.game.node.entity.skill.Skills.SKILL_NAME[it] }
            options(*(names + (if (pickMore()) listOf("More...") else emptyList()) + "Never mind.").toTypedArray())
            stage = 31
        }

        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                0 -> if (assignment) {
                    player("I need another assignment.")
                    stage = 10
                } else {
                    npcl(ID, FacialExpression.FRIENDLY, "Greetings, gatherer. I set tasks for those who work the rocks, the trees, the waters and the wilds, as the Slayer masters do for those who fight.")
                    stage = 1
                }
                1 -> {
                    options("I need another assignment.", "How am I getting on with my task?", "I'd like a task in...", "I'd like to see your rewards.", "Er... nothing.")
                    stage = 2
                }
                2 -> when (buttonID) {
                    1 -> { player("I need another assignment."); stage = 10 }
                    2 -> { player("How am I getting on with my task?"); stage = 20 }
                    3 -> { npcl(ID, FacialExpression.FRIENDLY, "Choose your skill and I'll set you a task in it, for ${SkillingPerks.PICK_SKILL_PRICE} skilling points."); stage = 30 }
                    4 -> { end(); SlayerRewardsInterface.openSkilling(player!!) }
                    else -> end()
                }
                10 -> { npcl(ID, FacialExpression.FRIENDLY, assignmentLine(player!!)); stage = END_DIALOGUE }
                30 -> pickPage()
                31 -> {
                    val shown = pickShown()
                    when {
                        buttonID <= shown.size -> { npcl(ID, FacialExpression.FRIENDLY, SkillingPerks.pickSkill(player!!, shown[buttonID - 1])); stage = END_DIALOGUE }
                        pickMore() && buttonID == shown.size + 1 -> { page++; pickPage() }
                        else -> end()
                    }
                }
                20 -> {
                    val line = SkillingTasks.describe(player!!)
                    npcl(ID, FacialExpression.FRIENDLY, if (line == null) "You've no task. Ask me for one." else "$line to go. Keep at it.")
                    stage = END_DIALOGUE
                }
                else -> end()
            }
        }
    }

    class Listener : InteractionListener {
        override fun defineListeners() {
            on(ID, IntType.NPC, "talk-to") { player, node -> openDialogue(player, Dialogue(), node.asNpc()); true }
            on(ID, IntType.NPC, "assignment") { player, node -> openDialogue(player, Dialogue(assignment = true), node.asNpc()); true }
            on(ID, IntType.NPC, "rewards") { player, _ -> SlayerRewardsInterface.openSkilling(player); true }
        }
    }
}
