package content.area.alkharid

import core.api.*
import core.api.utils.PlayerCamera
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation

/**
 * Leaning against the Duel Arena's walls, to watch: the player steps onto the wall's tile, leans, and the camera hangs over
 * the arena's edge nearest him until he walks off (the 2004 scripts' duel_arena_lean, with its camera heights).
 */
object ArenaWalls {
    val WALLS = intArrayOf(3077, 3079, 3082, 3083, 19418, 19422)
    private const val LEAN = 915
    private const val LEANING = 916

    /** The six arenas' middles. */
    private val MIDDLES = listOf(3345, 3376).flatMap { x -> listOf(3213, 3232, 3251).map { y -> Location.create(x, y, 0) } }

    fun lean(p: Player, wall: Scenery) {
        val at = wall.location
        val middle = MIDDLES.minByOrNull { it.getDistance(at) }!!
        // the camera's place on the arena's edge: a corner, or the middle of a side
        val ex = listOf(-15, 0, 15).minByOrNull { kotlin.math.abs(middle.x + it - at.x) }!!
        val ey = listOf(-9, 0, 9).filter { ex != 0 || it != 0 }.minByOrNull { kotlin.math.abs(middle.y + it - at.y) }!!
        val edge = middle.transform(ex, ey, 0); val sx = Integer.signum(ex); val sy = Integer.signum(ey)
        teleport(p, at)
        p.pulseManager.run(object : Pulse(1, p) {
            var tick = 0
            override fun pulse(): Boolean {
                when (tick++) {
                    0 -> { p.faceLocation(at.transform(Integer.signum(middle.x - at.x).takeIf { sx != 0 } ?: 0, Integer.signum(middle.y - at.y).takeIf { sy != 0 } ?: 0, 0)); p.animate(Animation(LEAN)) }
                    1 -> {
                        p.appearance.setAnimations(Animation(LEANING)); p.appearance.sync()
                        val camera = PlayerCamera(p)
                        if (sx != 0 && sy != 0) {
                            camera.setPosition(edge.x + 6 * sx, edge.y + 2 * sy, 1980); camera.rotateTo(edge.x, edge.y - sy, 1155, 100)
                        } else {
                            camera.setPosition(edge.x + 8 * sx, edge.y + 8 * sy, 1926); camera.rotateTo(edge.x + 3 * sx, edge.y + 3 * sy, 1276, 100)
                        }
                    }
                }
                return tick > 2 && p.location != at
            }
            override fun stop() {
                super.stop()
                PlayerCamera(p).reset()
                p.appearance.setDefaultAnimations(); p.appearance.sync()
            }
        })
    }
}

class ArenaWallListeners : InteractionListener {
    override fun defineListeners() {
        on(ArenaWalls.WALLS, IntType.SCENERY, "lean against") { player, node -> ArenaWalls.lean(player, node as Scenery); return@on true }
    }
}
