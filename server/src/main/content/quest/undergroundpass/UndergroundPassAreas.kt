package content.quest.undergroundpass

import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.tools.RandomFunction
import java.util.Random

/**
 * The parts of the pass that fire on a step rather than a click: the grid of stones, the wall traps, and the way up
 * from the cavern floor under Iban's walkways.
 */

/** A grid of five by five stones, ten tiles by ten; each player has their own safe path, the same every time, and any other stone drops them. */
class UndergroundPassGrid : MapArea {
    override fun defineAreaBorders() = arrayOf(ZoneBorders(2467, 9673, 2476, 9682))

    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        val player = entity as? Player ?: return
        if (!defineAreaBorders()[0].insideBorder(location) || location in pathFor(player)) return
        if (getAttribute(player, FALLING, 0) > getWorldTicks()) return  // one fall per wrong step: a walk ends at its first trap
        setAttribute(player, FALLING, getWorldTicks() + 4)
        stopWalk(player)
        sendMessage(player, "It's a trap!")
        sendMessage(player, "You fall through onto some spikes, and climb back up to the grid's edge.")
        sendChat(player, "Ouch!")
        impact(player, RandomFunction.random(1, 4))
        teleport(player, UndergroundPassListeners.GRID_EAST)
    }

    companion object {
        const val FALLING = "up:grid-falling"
        private val paths = HashMap<String, Set<Location>>()

        /**
         * The path is of whole stones, as they look: five by five, each two tiles across, from a stone of the east side
         * west with at most three sideways steps. The east column of tiles is safe to step onto and the west column safe
         * to walk along to the lever. The same for a player every time, different between players.
         */
        fun pathFor(player: Player): Set<Location> = paths.getOrPut(player.name) {
            val rnd = Random(player.name.hashCode().toLong())
            val safe = HashSet<Location>()
            for (y in 9673..9682) { safe.add(Location(2476, y, 0)); safe.add(Location(2467, y, 0)) }  // both edges: on, and along to the lever
            var column = 0
            var row = rnd.nextInt(5)
            var sideways = 0
            while (true) {
                for (x in 0..1) for (y in 0..1) safe.add(Location(2475 - 2 * column + x, 9673 + 2 * row + y, 0))
                val r = rnd.nextInt(10)
                when {
                    r < 6 || sideways >= 3 -> if (++column == 5) break
                    r < 8 && row > 0 -> { row--; sideways++ }
                    row < 4 -> { row++; sideways++ }
                    else -> if (++column == 5) break
                }
            }
            safe
        }
    }
}

/** The corridor west of the portcullis: blades in the wall at the odd markings, unless the markings were disarmed lately. */
class UndergroundPassWallTraps : MapArea {
    override fun defineAreaBorders() = arrayOf(BORDERS)

    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        val player = entity as? Player ?: return
        val marking = TRAP_COLUMNS[location.x] ?: return
        if (location.x == lastLocation.x) return
        if (getAttribute(player, UndergroundPassListeners.DISARMED + marking, 0) > getWorldTicks()) return
        if (RandomFunction.random(100) < 60) {
            sendMessage(player, "A blade shoots out of the wall and cuts you!")
            impact(player, RandomFunction.random(3, 9))
        }
    }

    companion object {
        val BORDERS = ZoneBorders(2429, 9673, 2445, 9679)
        /** corridor column -> the odd markings that trap it (each marking is two tiles wide) */
        val TRAP_COLUMNS = mapOf(2430 to 2430, 2431 to 2430, 2432 to 2432, 2433 to 2432, 2435 to 2435, 2436 to 2435, 2440 to 2440, 2441 to 2440, 2443 to 2443, 2444 to 2443)
    }
}

/**
 * Fall from the walkways and you land among the soulless on the cavern floor, which has no way up of its own: after a
 * few ticks down there you find a crack in the rock and squeeze through into the dwarves' cavern, by the stairs.
 */
class IbansLairFloor : MapArea {
    override fun defineAreaBorders() = arrayOf(ZoneBorders(2112, 4544, 2175, 4740, 0, true))  // plane 0 only: the walkways above are plane 1

    override fun areaEnter(entity: Entity) {
        val player = entity as? Player ?: return
        runWorldTask(12) {
            if (!defineAreaBorders()[0].insideBorder(player.location)) return@runWorldTask
            sendMessage(player, "You find a crack in the rock and squeeze through into a cavern.")
            teleport(player, IbansLairListeners.DWARF_CAVERN_STAIRS)
        }
    }
}
