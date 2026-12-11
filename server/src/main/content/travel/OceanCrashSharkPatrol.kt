package content.travel

import core.api.getAttribute
import core.api.setAttribute
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.world.map.Location
import org.rs09.consts.NPCs

/**
 * Makes the sharks in the ocean crash site swim around in a clockwise patrol.
 * All three should have their own slightly different route instead of a shared one but honestly I cba.
 * @author Edith
 */
class OceanCrashSharkPatrol : NPCBehavior(NPCs.SHARK_5067, NPCs.SHARK_5068, NPCs.SHARK_5069) {
    companion object {
        private const val ATTRIBUTE_NEXT_WAYPOINT = "balloon_shark_next_waypoint"

        private fun route(vararg coordinates: Pair<Int, Int>) =
            Array(coordinates.size) { Location.create(coordinates[it].first, coordinates[it].second) }

        private val PATROL_ROUTE = route(
            1799 to 4885,
            1798 to 4886,
            1797 to 4887,
            1797 to 4892,
            1798 to 4893,
            1798 to 4894,
            1799 to 4894,
            1803 to 4894,
            1804 to 4893,
            1805 to 4893,
            1807 to 4893,
            1807 to 4887,
            1806 to 4886,
            1805 to 4885
        )
    }

    override fun onCreation(self: NPC) {
        val startingWaypoint = PATROL_ROUTE.indexOf(self.location)
        val nextWaypoint = if (startingWaypoint == -1) 0 else (startingWaypoint + 1) % PATROL_ROUTE.size
        setAttribute(self, ATTRIBUTE_NEXT_WAYPOINT, nextWaypoint)
    }

    override fun tick(self: NPC): Boolean {
        if (!self.walkingQueue.hasPath()) {
            var nextWaypoint = getAttribute(self, ATTRIBUTE_NEXT_WAYPOINT, 0)

            if (self.location == PATROL_ROUTE[nextWaypoint]) {
                nextWaypoint = (nextWaypoint + 1) % PATROL_ROUTE.size
                setAttribute(self, ATTRIBUTE_NEXT_WAYPOINT, nextWaypoint)
            }

            val destination = PATROL_ROUTE[nextWaypoint]
            self.walkingQueue.reset()
            self.walkingQueue.addPath(destination.x, destination.y)
        }

        return false
    }
}