package content.minigame.stealingcreation

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Location

/**
 * The arena's obstacles you use, as in 2009: a rift is jumped (40 Agility) and a wall vaulted (60 Agility), one click
 * and no fail, straight across to the tile opposite; a fog bank is entered (Enter) and left by walking out of it.
 */
object StealingCreationObstacles {
    const val RIFT = org.rs09.consts.Scenery.RIFT_39602
    val WALLS = intArrayOf(org.rs09.consts.Scenery.WALL_39611, org.rs09.consts.Scenery.WALL_39612, org.rs09.consts.Scenery.WALL_39613)
    const val RIFT_LEVEL = 40
    const val WALL_LEVEL = 60
    /** the Wilderness ditch's leap and the stile's climb: the arena's own two (10587, 10589) play as standing still, so the crossing read as a slide */
    const val RIFT_ANIM = 6132
    const val WALL_ANIM = 839

    /** The whole line of rifts or walls [obj] belongs to, as x0, y0, x1, y1: the pieces that touch it, and those that touch them. */
    fun line(obj: Scenery): IntArray {
        val ids = if (obj.id == RIFT) intArrayOf(RIFT) else WALLS
        val seen = HashSet<Location>(); val todo = ArrayDeque(listOf(obj))
        val box = intArrayOf(obj.location.x, obj.location.y, obj.location.x, obj.location.y)
        while (todo.isNotEmpty()) {
            val o = todo.removeFirst()
            if (!seen.add(o.location)) continue
            box[0] = minOf(box[0], o.location.x); box[1] = minOf(box[1], o.location.y)
            box[2] = maxOf(box[2], o.location.x + o.sizeX - 1); box[3] = maxOf(box[3], o.location.y + o.sizeY - 1)
            for ((dx, dy) in listOf(-o.sizeX to 0, o.sizeX to 0, 0 to -o.sizeY, 0 to o.sizeY)) {
                val n = core.game.world.map.RegionManager.getObject(o.location.x + dx, o.location.y + dy, o.location.z, -1, 10) ?: continue
                if (n.id in ids && n.location !in seen) todo.add(n)
            }
        }
        return box
    }

    /**
     * The tile across the line [obj] belongs to from [from]: over it, to the far side, at [from]'s place along it
     * (kept to the line's span, so a jump from beside an end lands beside the same end).
     */
    fun across(obj: Scenery, from: Location): Location {
        val (x0, y0, x1, y1) = line(obj).let { listOf(it[0], it[1], it[2], it[3]) }
        val northSouth = y1 - y0 >= x1 - x0
        return if (northSouth) Location(if (from.x < x0) x1 + 1 else x0 - 1, from.y.coerceIn(y0, y1), from.z)
        else Location(from.x.coerceIn(x0, x1), if (from.y < y0) y1 + 1 else y0 - 1, from.z)
    }

    /** Jumps or vaults [obj] to the far side, if [player] has the Agility. */
    fun cross(player: Player, obj: Scenery): Boolean {
        val rift = obj.id == RIFT
        val level = if (rift) RIFT_LEVEL else WALL_LEVEL
        if (getStatLevel(player, Skills.AGILITY) < level) {
            sendMessage(player, "You need an Agility level of $level to ${if (rift) "jump this rift" else "climb over this wall"}.")
            return false
        }
        forceMove(player, player.location, across(obj, player.location), 0, StealingCreation.cycles(if (rift) 60 else 45), anim = if (rift) RIFT_ANIM else WALL_ANIM)
        return true
    }

    // ---- fog ----

    /** The tile of [fog] nearest [from]: where Enter puts you, one step in from the edge you came from. */
    fun entry(fog: core.game.world.map.zone.ZoneBorders, from: Location) = Location(from.x.coerceIn(fog.southWestX, fog.northEastX), from.y.coerceIn(fog.southWestY, fog.northEastY), from.z)

    /** Steps [player] into the fog bank [obj] from where they stand. */
    fun enterFog(player: Player, game: StealingCreationGame, obj: Scenery): Boolean {
        val fog = game.fogs.firstOrNull { it.insideBorder(obj.location) } ?: return false
        if (fog.insideBorder(player.location)) return true
        forceMove(player, player.location, entry(fog, player.location), 0, StealingCreation.cycles(30), anim = -1)
        return true
    }
}
