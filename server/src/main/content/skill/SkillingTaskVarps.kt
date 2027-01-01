package content.skill

import core.api.setVarp
import core.game.node.entity.player.Player

/**
 * The skilling task as the client's Skilling Slayer plugin reads it (net.runelite.client.plugins.skillingtask), sent at login
 * and whenever the task, the points or the toolbelt change. [TASK]: the target's ordinal plus one, its low eight bits in
 * bits 0-7 and the rest in 26-28 (0 with no task), what is left in bits 8-21, and in bits 22-25 which of its
 * [SkillingGuide] needs are on the toolbelt.
 * [POINTS]: the points in bits 0-16 and the tasks in a row in bits 17-30; its top bit is always set, so the client
 * can tell a player with nothing from varps not sent yet.
 */
object SkillingTaskVarps {
    const val TASK = 3592
    const val POINTS = 3593
    private const val COUNT = (1 shl 14) - 1

    fun task(player: Player): Int {
        val s = SkillingTasks.of(player)
        val t = s.active ?: return 0
        val belt = SkillingGuide.of(t).needs.withIndex().sumOf { (i, need) -> if (need.onBelt(player)) 1 shl i else 0 }
        val n = t.ordinal + 1
        return (n and 0xFF) or (n shr 8 shl 26) or (minOf(COUNT, s.amount) shl 8) or (belt shl 22)
    }

    fun points(player: Player): Int = SkillingTasks.of(player).let { it.points or (minOf(COUNT, it.streak) shl 17) or Int.MIN_VALUE }

    @JvmStatic fun send(player: Player) {
        setVarp(player, TASK, task(player))
        setVarp(player, POINTS, points(player))
    }
}
