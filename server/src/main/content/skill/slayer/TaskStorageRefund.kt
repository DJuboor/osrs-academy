package content.skill.slayer

import content.skill.slayer.SlayerManager
import content.skill.slayer.Tasks
import core.api.LoginListener
import core.api.sendMessage
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import content.skill.SkillingTasks

/**
 * Task storage, the Slayer and Skilling masters' unlock, was removed. A player who bought it gets its
 * points back once, a tick after login (the saves load after login hooks), and a task they had stored becomes their task
 * if they have none; otherwise it is discarded. The saved storageRefunded flag keeps it to once.
 */
object TaskStorageRefund {
    /** What each unlock cost. */
    const val SLAYER_COST = 500
    const val SKILLING_COST = 500
    private const val UNLOCK = "TASK_STORAGE"
    private const val MAX_POINTS = 64_000

    fun refund(player: Player) {
        val r = SlayerRewards.of(player)
        val slayerStored = r.legacyStoredTask?.let { runCatching { Tasks.valueOf(it) }.getOrNull() }
        val slayerAmount = r.legacyStoredAmount
        r.legacyStoredTask = null
        r.legacyStoredAmount = 0
        if (!r.storageRefunded && r.unlocks.remove(UNLOCK)) {
            r.storageRefunded = true
            val s = SlayerManager.getInstance(player)
            s.slayerPoints = minOf(MAX_POINTS, s.slayerPoints + SLAYER_COST)
            val restored = slayerStored != null && slayerAmount > 0 && !s.hasTask()
            if (restored) {
                s.task = slayerStored
                s.amount = slayerAmount
            }
            tell(player, SLAYER_COST, "Slayer", slayerStored?.takeIf { slayerAmount > 0 }?.getName(), restored)
        }

        val k = SkillingTasks.of(player)
        val skillingStored = k.legacyStored
        val skillingAmount = k.legacyStoredAmount
        k.legacyStored = null
        k.legacyStoredAmount = 0
        if (!k.storageRefunded && k.unlocks.remove(UNLOCK)) {
            k.storageRefunded = true
            k.points = minOf(SkillingTasks.MAX_POINTS, k.points + SKILLING_COST)
            val restored = skillingStored != null && skillingAmount > 0 && k.active == null
            if (restored) {
                k.task = skillingStored
                k.amount = skillingAmount
            }
            tell(player, SKILLING_COST, "skilling", skillingStored?.takeIf { skillingAmount > 0 }?.noun, restored)
        }
    }

    /** The refund and, on a line of its own (the chatbox splits long ones), what became of the stored task. */
    private fun tell(player: Player, points: Int, kind: String, stored: String?, restored: Boolean) {
        sendMessage(player, "Task storage was removed; $points $kind points refunded.")
        if (stored != null) sendMessage(player, if (restored) "Your stored task, $stored, is now your task." else "Your stored task, $stored, was discarded: you already have one.")
    }
}

class TaskStorageRefundLogin : LoginListener {
    override fun login(player: Player) {
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                TaskStorageRefund.refund(player)
                content.skill.SkillingTaskVarps.send(player) // after the save is read and a stored task is back
                return true
            }
        })
    }
}
