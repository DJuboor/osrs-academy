package content.skill

import core.ServerConstants
import core.api.addItemOrDrop
import core.api.openDialogue
import core.api.removeAttribute
import core.api.sendMessage
import core.api.sendNPCDialogue
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.tools.RandomFunction
import content.skill.slayer.SlayerRewardsInterface
import content.skill.slayer.SuperiorItems

/**
 * The Skilling master's satchel (obj [ID], new in server/tools/cache Edits.kt NEW_OBJS, a plain satchel in moss green),
 * bought on the skilling mode's Buy tab. Carried or worn, it works on the current task's resource only ([collect]):
 * each one gathered goes to the bank, not the inventory (the inventory when the bank is full), and each has a
 * [bonusChance] of one more, banked too. Check and Get new task are the Slayer gem's, for the skilling task. Used on the
 * Skilling master's cape it is set in it ([set]): the cape gives the perks and offers Check, Get new task and Remove
 * satchel. That is the player's, a saved attribute ([SET]), and [SuperiorItems.VARP]'s [BIT] tells the client to list
 * the cape's options only then (rt4.AcademyItemOps, param 9508).
 */
object Satchel {
    const val ID = 14708
    const val SET = "/save:academy:skilling-satchel-set"
    private const val COINS = 995
    /** Tasks named by who is robbed, not by what is taken. */
    private val THEFT = setOf(Kind.PICKPOCKET, Kind.STALL)
    /** [SuperiorItems.VARP]'s bit while the satchel is in the cape. */
    const val BIT = 4
    val CAPES = intArrayOf(SkillingItems.CAPE, SkillingItems.CAPE_TRIMMED)

    /** The task and completed count the bank message was last sent for: once per task. */
    private const val TOLD = "academy:skilling-satchel-told"

    fun isSet(player: Player): Boolean = player.getAttribute(SET, false)

    private fun carries(player: Player, id: Int) = player.inventory.containsItem(Item(id)) || player.equipment.containsItem(Item(id))

    /** Whether the perks apply: the satchel carried or worn, or the cape holding it carried or worn. */
    fun active(player: Player): Boolean = carries(player, ID) || (isSet(player) && CAPES.any { carries(player, it) })

    /** The bonus haul's chance at a task streak of [streak]: 1%, 0.5% more per task in a row, up to
     *  [ServerConstants.SATCHEL_BONUS_MAX] percent (world.satchel_bonus_max). */
    fun bonusChance(streak: Int): Double = minOf(ServerConstants.SATCHEL_BONUS_MAX / 100.0, 0.01 + 0.005 * streak)

    /** Puts [item] in the bank if it fits; true if it did. */
    private fun bank(player: Player, item: Item): Boolean = player.bank.hasSpaceFor(item) && player.bank.add(item)

    /**
     * [amount] of [id] just gathered (the skills' reward points, after SkillingTasks.gathered): with the satchel, a
     * resource that counted towards the task goes to the bank, with a bonus haul's roll. Returns how many are left for
     * the inventory: all of them off task, without the satchel, or with the bank full.
     */
    @JvmStatic fun collect(player: Player, id: Int, amount: Int): Int =
        if (amount <= 0 || !SkillingTasks.counted(player, id) || !active(player) || !send(player, Item(id, amount))) amount else 0

    /**
     * [loot] just stolen from [mark] (an NPC's or a stall's id), before the theft counts: with the satchel and a task for
     * such marks it goes to the bank as a gathered resource does. False when it is the inventory's, as all of it is on a
     * world without [ServerConstants.SATCHEL_THIEVING] (world.satchel_thieving).
     */
    @JvmStatic fun stolen(player: Player, kind: Kind, mark: Int, loot: Item): Boolean =
        ServerConstants.SATCHEL_THIEVING && SkillingTasks.of(player).active?.counts(kind, mark, null) == true && active(player) && send(player, loot)

    /** [haul] to the bank with a bonus haul's roll (never of coins); false with no room there. */
    private fun send(player: Player, haul: Item): Boolean {
        val s = SkillingTasks.of(player)
        if (!bank(player, haul)) return false
        val tag = "${s.completed}:${s.task?.name}"
        if (player.getAttribute(TOLD, "") != tag) {
            player.setAttribute(TOLD, tag)
            sendMessage(player, "Your satchel sends ${if (s.active?.kind in THEFT) "what you steal" else "your ${s.task?.noun ?: "haul"}"} to the bank.")
        }
        if (haul.id != COINS && RandomFunction.randomDouble(1.0) < bonusChance(s.streak)) {
            sendMessage(player, "Your satchel finds you a bonus haul.")
            if (!bank(player, Item(haul.id))) addItemOrDrop(player, haul.id)
        }
        return true
    }

    /** Check: the task, what's left, and the streak. */
    fun check(player: Player) {
        val s = SkillingTasks.of(player)
        sendMessage(player, SkillingTasks.progress(player))
        sendMessage(player, "You have completed ${s.streak} skilling tasks in a row.")
    }

    /** Get new task: a new one from the master, or, still gathering, the offer to cancel it for the Tasks tab's price ([Replace]).
     *  Not where tasks come only from the masters (world.tasks_in_person). */
    fun newTask(player: Player) {
        if (ServerConstants.TASKS_IN_PERSON) {
            sendMessage(player, "You need to speak to the Skilling master to get a new task.")
            return
        }
        when (val asking = SkillingTasks.newTask(player)) {
            SkillingTasks.Assignment.STILL_GATHERING -> {
                val price = SlayerRewardsInterface.CANCEL_PRICE
                val have = SkillingBoard.points.balance(player)
                if (have >= price) openDialogue(player, Replace())
                else sendNPCDialogue(player, SkillingMaster.ID, "You're still on your task: ${SkillingTasks.describe(player)}. Cancelling it costs $price skilling points; you have $have.", FacialExpression.FRIENDLY)
            }
            else -> sendNPCDialogue(player, SkillingMaster.ID, SkillingMaster.assignmentLine(player, asking), FacialExpression.FRIENDLY)
        }
    }

    /** Cancel the task for [SlayerRewardsInterface.CANCEL_PRICE] skilling points and [newTask] at once, or keep it: content.skill.slayer.SlayerItems.Replace's. */
    class Replace : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            val p = player!!
            when (stage) {
                0 -> options("Cancel ${SkillingBoard.task(p)} for ${SlayerRewardsInterface.CANCEL_PRICE} points and get a new task", "Keep my task").also { stage++ }
                1 -> {
                    end()
                    if (buttonID == 1 && SkillingBoard.task(p) != null && SkillingBoard.points.spend(p, SlayerRewardsInterface.CANCEL_PRICE)) {
                        SkillingBoard.cancel(p)
                        newTask(p)
                    }
                }
            }
        }
    }

    /** The satchel used on the cape: set in it. */
    fun set(player: Player, satchel: Item): Boolean {
        if (isSet(player)) return sendMessage(player, "Your cape already holds a satchel.").let { true }
        if (!player.inventory.remove(satchel, satchel.slot, true)) return false
        player.setAttribute(SET, true)
        SuperiorItems.sendHeld(player)
        sendMessage(player, "You fasten the satchel to your Skilling master's cape.")
        return true
    }

    fun remove(player: Player) {
        if (!isSet(player)) return sendMessage(player, "Your cape holds no satchel.")
        if (player.inventory.freeSlots() < 1) return sendMessage(player, "You need a free inventory space to take the satchel off.")
        removeAttribute(player, SET)
        SuperiorItems.sendHeld(player)
        player.inventory.add(Item(ID))
        sendMessage(player, "You take the satchel off your Skilling master's cape.")
    }

    /** The cape's Check and Get new task, while it holds the satchel. */
    private fun fromCape(player: Player, action: (Player) -> Unit) {
        if (isSet(player)) action(player) else sendMessage(player, "Your cape holds no satchel.")
    }

    class Listener : InteractionListener {
        override fun defineListeners() {
            on(ID, IntType.ITEM, "check") { player, _ -> check(player); true }
            on(ID, IntType.ITEM, "get new task") { player, _ -> newTask(player); true }
            on(CAPES, IntType.ITEM, "check") { player, _ -> fromCape(player, ::check); true }
            on(CAPES, IntType.ITEM, "get new task") { player, _ -> fromCape(player, ::newTask); true }
            on(CAPES, IntType.ITEM, "remove satchel") { player, _ -> remove(player); true }
            // either way round: the satchel on the cape, or the cape on the satchel
            onUseWith(IntType.ITEM, ID, *CAPES) { player, used, with -> set(player, (if (used.id == ID) used else with).asItem()) }
        }
    }
}
