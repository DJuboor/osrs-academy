package platform.agent.nav

import core.ServerConstants
import core.api.LoginListener
import core.api.log
import core.api.queueScript
import core.api.stopExecuting
import core.game.interaction.QueueStrength
import core.game.node.entity.player.Player
import core.tools.Log

/**
 * A player saved off the map (a disconnect inside a cutscene's copy of a region saved its tile, What Lies Below's at
 * 136,38) logs in where nothing is walkable within a few tiles; they are returned home instead of standing in the void.
 */
class OffMap : LoginListener {
    override fun login(player: Player) {
        val map = Nav.map ?: return
        queueScript(player, 2, QueueStrength.SOFT) {
            val l = player.location
            val lost = (-3..3).none { dx -> (-3..3).any { dy -> map.walkable(l.x + dx, l.y + dy, l.z) } }
            if (lost && player.getAttribute<Any?>("activity", null) == null) {
                log(this::class.java, Log.INFO, "returned ${player.username} from $l, off the map, to ${ServerConstants.HOME_LOCATION}")
                player.properties.teleportLocation = ServerConstants.HOME_LOCATION
            }
            stopExecuting(player)
        }
    }
}
