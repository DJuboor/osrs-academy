package content.skill.slayer

import content.skill.slayer.Master
import content.skill.slayer.SlayerManager
import content.skill.slayer.SlayerUtils
import core.ServerConstants
import core.api.openDialogue
import core.api.sendMessage
import core.api.sendNPCDialogue
import core.api.setVarp
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import org.rs09.consts.Items

/**
 * The enchanted gem's and slayer helmets' functions as right-click options, as OSRS's (Check; this world has no slayer
 * partner or log), plus the academy's "Get new task": a new task from the player's Slayer master, wherever they are, by
 * [assign], the rule talking to that master uses (SlayerMasterDialogue's "I need another assignment."). The ring of
 * slaying gets Check too (its Rub dialogue's "Give me a slayer update"); its teleports are content.item.JewelleryOptions.
 * Every master's Assignment option asks them in person, through that dialogue.
 */
object SlayerItems {
    val HELMETS = intArrayOf(Items.SLAYER_HELMET_13263, Items.SLAYER_HELMET_E_14636, Items.SLAYER_HELMET_CHARGED_14637, *FullSlayerHelmet.FULL)
    val GEM_AND_HELMETS = intArrayOf(Items.ENCHANTED_GEM_4155, *HELMETS)
    val RINGS = (Items.RING_OF_SLAYING8_13281..Items.RING_OF_SLAYING1_13288).toList().toIntArray()

    enum class Assignment { TOO_WEAK, STILL_HUNTING, ASSIGNED }

    /**
     * A master's answer to "I need another assignment.": not strong enough for them; still hunting (Turael alone
     * replaces a task that isn't one of his); or a new task from [master]'s list, as SlayerManager.generate picks it.
     */
    @JvmStatic
    fun assign(player: Player, master: Master): Assignment {
        if (!master.hasRequirements(player)) return Assignment.TOO_WEAK
        val slayer = SlayerManager.getInstance(player)
        val hasTask = slayer.hasTask()
        val reroll = hasTask && master == Master.TURAEL && !Master.hasSameTask(master, player)
        if (hasTask && !reroll) return Assignment.STILL_HUNTING
        slayer.generate(master)
        return Assignment.ASSIGNED
    }

    /**
     * Get new task: [assign] by the master who gave the last task, who answers through the gem as they would in person.
     * Still hunting, the master offers to cancel it for the Tasks tab's price ([Replace]), or says what it costs.
     * Where tasks come only from the masters (world.tasks_in_person), no item lists it and one asked anyway says so.
     */
    fun newTask(player: Player) {
        if (ServerConstants.TASKS_IN_PERSON) {
            sendMessage(player, "You need to speak to a Slayer master to get a new task.")
            return
        }
        val slayer = SlayerManager.getInstance(player)
        if (!slayer.hasStarted()) {
            sendMessage(player, "You need to speak to a Slayer master to start Slayer.")
            return
        }
        val master = slayer.master ?: return
        val npc = master.npc
        when (assign(player, master)) {
            Assignment.TOO_WEAK -> sendNPCDialogue(player, npc, master.refusal(player), FacialExpression.HALF_GUILTY)
            Assignment.STILL_HUNTING -> {
                val price = SlayerRewardsInterface.CANCEL_PRICE
                val have = Points.SLAYER.balance(player)
                if (have >= price) openDialogue(player, Replace())
                else sendNPCDialogue(player, npc, "You're still hunting ${SlayerUtils.pluralise(slayer.taskName)}. Cancelling that task costs $price Slayer points; you have $have.", FacialExpression.HALF_GUILTY)
            }
            Assignment.ASSIGNED -> sendNPCDialogue(player, npc, "Excellent, you're doing great. Your new task is to kill ${slayer.amount} ${SlayerUtils.pluralise(slayer.taskName)}.", FacialExpression.HALF_GUILTY)
        }
    }

    /**
     * OSRS's Check, on the gem, every helmet and hood (their charges after it): the task, how many are left and the master
     * who gave it, as a game message, and a skilling task's line under it (content.skill).
     */
    fun check(player: Player) {
        val slayer = SlayerManager.getInstance(player)
        if (!slayer.hasTask()) {
            sendMessage(player, "You need something new to hunt.")
        } else {
            val master = slayer.master?.let { " for ${it.name.lowercase().replaceFirstChar(Char::uppercase)}" } ?: ""
            sendMessage(player, "You're assigned to kill ${SlayerUtils.pluralise(slayer.taskName)}$master; only ${slayer.amount} more to go.")
            setVarp(player, 2502, slayer.flags.taskFlags shr 4)
        }
        if (content.skill.SkillingTasks.of(player).active != null) sendMessage(player, content.skill.SkillingTasks.progress(player))
    }

    /** Cancel the task for [SlayerRewardsInterface.CANCEL_PRICE] points, as the Tasks tab's Cancel, and [newTask] at once; or keep it. */
    class Replace : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            val p = player!!
            val board = SlayerRewardsInterface.SlayerBoard
            when (stage) {
                0 -> options("Cancel ${board.task(p)} for ${SlayerRewardsInterface.CANCEL_PRICE} points and get a new task", "Keep my task").also { stage++ }
                1 -> {
                    end()
                    if (buttonID == 1 && board.task(p) != null && board.points.spend(p, SlayerRewardsInterface.CANCEL_PRICE)) {
                        board.cancel(p)
                        newTask(p)
                    }
                }
            }
        }
    }

    class Listener : InteractionListener {
        override fun defineListeners() {
            on(GEM_AND_HELMETS + RINGS, IntType.ITEM, "check") { player, _ -> check(player); true }
            on(GEM_AND_HELMETS + RINGS, IntType.ITEM, "get new task") { player, _ -> newTask(player); true } // academy: the ring too (Edits.kt)
            on(HELMETS, IntType.ITEM, "task master") { player, node -> SuperiorItems.helmetTeleport(player, node.asItem()); true }
            on(HELMETS, IntType.ITEM, "remove gem") { player, _ -> SuperiorItems.removeGem(player); true }
            // every master's Assignment (Edits.kt NPC_EDITS): their dialogue's "I need another assignment." straight away, as OSRS's
            on(Master.values().map { it.npc }.toIntArray(), IntType.NPC, "assignment") { player, node ->
                player.dialogueInterpreter.open(node.id, node.asNpc(), "assignment"); true
            }
        }
    }
}
