package content.minigame.dungeoneering

import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import kotlin.math.abs
import kotlin.math.sign

/**
 * A slide over ice: the walking queue carries the player in a straight line to where the slide ends, at a run, deaf to
 * clicks until they land. (A forced movement held them still and then snapped them to the end tile, locked on either
 * side of it.)
 */
object IceSlide {
    private const val ATTR = "dg:slide"
    private const val POSE = "render-anim-override"
    /**
     * The arms-out stance of a player on ice, 530's own and the same in 601 and 634: still at a walk (11029), sliding at a run
     * (11030), which carries the slide's sounds (5693 and its four others, every fourth frame).
     */
    const val STANCE = 1429
    private class Slide(val dx: Int, val dy: Int, val end: Location)

    fun sliding(p: Player): Boolean = p.getAttribute<Any?>(ATTR, null) != null

    /**
     * [p]'s step from [from] to [to] on ice, where a slide on (dx, dy) from [from] ends at [end]'s tile: whether the step
     * may be. The first step of a slide is let through and the rest follow it, in the [STANCE]; [land] runs where they stop.
     */
    fun step(p: Player, from: Location, to: Location, end: (Int, Int) -> Location, land: ((Location) -> Unit)? = null): Boolean {
        val dx = (to.x - from.x).sign; val dy = (to.y - from.y).sign
        p.getAttribute<Slide?>(ATTR, null)?.let { return dx == it.dx && dy == it.dy && from != it.end }
        val stop = end(dx, dy)
        if (stop == from) return false
        val s = Slide(dx, dy, stop)
        p.setAttribute(ATTR, s)
        p.setAttribute(POSE, STANCE); p.appearance.sync()
        val length = maxOf(abs(stop.x - from.x), abs(stop.y - from.y))
        GameWorld.Pulser.submit(object : Pulse(1) {
            var last = from
            var held = 0
            override fun pulse(): Boolean {
                if (p.getAttribute<Slide?>(ATTR, null) !== s) return true
                val at = p.location
                // on the slide while they stand on its line, from where it began to where it ends: anywhere else (a
                // death, a push, a teleport) and it is over. However often this runs, a tile or several a time
                val t = maxOf(abs(at.x - from.x), abs(at.y - from.y))
                val on = p.isActive && at.z == from.z && t <= length && at.x == from.x + s.dx * t && at.y == from.y + s.dy * t
                held = if (at == last) held + 1 else 0
                if (!on || at == s.end || held > 2) {
                    p.removeAttribute(ATTR)
                    p.removeAttribute(POSE); p.appearance.sync()
                    if (on) { if (at != s.end) p.walkingQueue.reset(); land?.invoke(at) }
                    return true
                }
                last = at
                p.walkingQueue.reset(true)
                p.walkingQueue.addPath(s.end.x, s.end.y)
                return false
            }
        })
        return true
    }
}
