package content.quest.shilovillage

import core.api.forceMove
import core.api.lock
import core.api.queueScript
import core.game.interaction.QueueStrength
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location

/**
 * The rocks of the two tombs, climbed in legs. Each leg starts the moment the last one lands, so no click falls between two
 * of them: a click there used to call the rest of the climb off, and nobody can walk off the slope. Leaving the game on the
 * way puts the player back where the climb began.
 */
internal object TombRocks {
    private const val LOGOUT = "tomb-rocks"

    /** One leg: where it lands, its animation, the way the player faces, and what happens as it starts. */
    class Leg(val to: Location, val anim: Int, val facing: Direction? = null, val begin: () -> Unit = {})

    /** Climbs [legs] from where [player] stands; [landed] runs a tick after the last, with the player still held. */
    fun climb(player: Player, vararg legs: Leg, landed: () -> Unit) {
        val from = player.location
        player.logoutListeners[LOGOUT] = { it.location = from }
        go(player, from, legs.toList(), landed)
    }

    private fun go(player: Player, from: Location, legs: List<Leg>, landed: () -> Unit) {
        val leg = legs.firstOrNull() ?: return after(player, 1) { player.logoutListeners.remove(LOGOUT); landed() }
        leg.begin()
        forceMove(player, from, leg.to, 0, 60, leg.facing, leg.anim) { go(player, leg.to, legs.drop(1), landed) }
    }

    /** Runs [then] in [ticks] ticks, whatever the player clicks meanwhile. */
    fun after(player: Player, ticks: Int, then: () -> Unit) {
        lock(player, ticks + 1)
        queueScript(player, ticks, QueueStrength.SOFT) { then(); true }
    }
}
