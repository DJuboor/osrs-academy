package platform.agent.nav

import content.event.random.RandomEventInstance
import content.minigame.inferno.Inferno
import core.ServerConstants
import core.api.LoginListener
import core.api.log
import core.api.queueScript
import core.api.stopExecuting
import core.game.interaction.QueueStrength
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.Log

/**
 * A player saved off the map (a disconnect inside a cutscene's copy of a region saved its tile, What Lies Below's at
 * 136,38) logs in where nothing is walkable within a few tiles; they are returned home instead of standing in the void.
 * A player saved on a tile no step leaves (a disconnect inside an obstacle: the Wilderness course's pipe) logs in on the
 * nearest tile from which they can walk away.
 * A player a random event has just taken back into its copy of a room stays there, and one whose paused Inferno run has
 * resumed: those copies are off the map on purpose.
 */
class OffMap : LoginListener {
    override fun login(player: Player) {
        queueScript(player, 2, QueueStrength.SOFT) {
            val l = player.location
            if (player.getAttribute<Any?>("activity", null) == null && RandomEventInstance.region(player) == null &&
                Inferno.run(player) == null) {
                val map = Nav.map
                val lost = map != null && (-3..3).none { dx -> (-3..3).any { dy -> map.walkable(l.x + dx, l.y + dy, l.z) } }
                if (lost) {
                    log(this::class.java, Log.INFO, "returned ${player.username} from $l, off the map, to ${ServerConstants.HOME_LOCATION}")
                    player.properties.teleportLocation = ServerConstants.HOME_LOCATION
                } else if (!canLeave(l)) free(l)?.let {
                    log(this::class.java, Log.INFO, "moved ${player.username} from $l, a tile no step leaves, to $it")
                    player.properties.teleportLocation = it
                }
            }
            stopExecuting(player)
        }
    }

    companion object {
        /** Whether a step leaves [l] in some direction, by the engine's own masks. */
        fun canLeave(l: Location) = Direction.values().any { d -> d.canMove(l.transform(d.stepX, d.stepY, 0)) }

        /** The nearest tile to [l], within [RADIUS], that can be stood on and walked away from: a step leaves it, and from
         *  it [ROOM] tiles are reached (not another pocket of the obstacle). */
        fun free(l: Location): Location? {
            for (r in 1..RADIUS) {
                val ring = ArrayList<Location>()
                for (dx in -r..r) for (dy in -r..r) if (maxOf(Math.abs(dx), Math.abs(dy)) == r) ring.add(l.transform(dx, dy, 0))
                ring.sortBy { it.getDistance(l) }
                ring.firstOrNull { standable(it) && roomy(it) }?.let { return it }
            }
            return null
        }

        private const val RADIUS = 10
        private const val ROOM = 20
        private fun standable(l: Location) = RegionManager.isLandscape(l) && RegionManager.getClippingFlag(l) and 0x12c0100 == 0

        private fun roomy(start: Location): Boolean {
            val seen = HashSet<Location>(); val next = ArrayDeque<Location>()
            seen.add(start); next.add(start)
            while (next.isNotEmpty() && seen.size < ROOM) {
                val at = next.removeFirst()
                for (d in Direction.values()) {
                    val to = at.transform(d.stepX, d.stepY, 0)
                    if (to !in seen && d.canMove(to)) { seen.add(to); next.add(to) }
                }
            }
            return seen.size >= ROOM
        }
    }
}
