package content.event.random

import core.api.playGlobalAudio
import core.game.node.entity.impl.PulseType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Sounds
import kotlin.math.abs
import kotlin.math.max

/**
 * How a random event or holiday visitor that wants its player's attention keeps up with them. It walks after them in a
 * straight line and finds no way round things, so a player who took an agility shortcut, climbed a ladder or stepped
 * round a fence left it standing there, out of reach. As a pet does, it now comes to the player's side: when it has
 * stood [LOST_TICKS] ticks where the player can't be talked to, when they are on another floor, or when a long
 * obstacle carried them out of its range. Never while they are still crossing, while it is fighting, or twice for one
 * spot of the player's (where no tile is better, it would flicker). One who outruns it, or teleports off, still loses it.
 */
class EventFollow(private val npc: NPC) {
    private var last: Location? = null
    private var still = 0
    private var calledTo: Location? = null
    private var crossed = -CROSSED_TICKS

    /** [player] has left the event behind for good. */
    fun outrun(player: Player): Boolean {
        val tiles = distance(npc.location, player.location)
        if (tiles > CROSSING_RANGE) return true
        if (GameWorld.ticks - crossed < CROSSED_TICKS) return false
        return if (npc.location.z == player.location.z) !player.location.withinDistance(npc.location, RANGE) else tiles > RANGE
    }

    /** Once a tick: brings the event to [player] when it can't get to them. */
    fun tick(player: Player) {
        if (!lost(player)) return
        still = 0
        calledTo = player.location
        val tile = beside(player, npc) ?: return
        if (tile == npc.location) return
        npc.pulseManager.clear(PulseType.STANDARD)
        npc.walkingQueue.reset()
        npc.properties.teleportLocation = tile
        Graphics.send(Graphics(86), tile)
        playGlobalAudio(tile, Sounds.SMOKEPUFF_1930)
    }

    private fun lost(player: Player): Boolean {
        val here = npc.location
        val stood = here == last
        last = here
        if (player.locks.isMovementLocked) {
            crossed = GameWorld.ticks
            still = 0
            return false
        }
        if (npc.properties.combatPulse.isAttacking || calledTo == player.location) { still = 0; return false }
        if (here.z != player.location.z || !here.withinDistance(player.location, RANGE)) return true
        still = if (stood && !reaches(here, npc, player)) still + 1 else 0
        return still >= LOST_TICKS
    }

    companion object {
        /** Ticks an event stands out of the player's reach before it comes to them. */
        const val LOST_TICKS = 3
        /** Tiles a player gets away from an event before it gives up. */
        const val RANGE = 10
        /** The same for a player an obstacle has just carried off. */
        const val CROSSING_RANGE = 20
        private const val CROSSED_TICKS = 3

        private fun distance(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))

        /** From [l], [npc] stands beside [player] with no wall or fence between them. */
        fun reaches(l: Location, npc: NPC, player: Player): Boolean = l != player.location && l.z == player.location.z &&
            Pathfinder.canInteract(l.x, l.y, npc.size(), player.location.x, player.location.y, player.size(), player.size(), 0, l.z, RegionManager::getClippingFlag)

        /** A free tile by [player] for [npc], on their side of any fence if there is one; null where none is free. */
        fun beside(player: Player, npc: NPC): Location? {
            val size = npc.size()
            val p = player.location
            return listOf(p.transform(-size, 0, 0), p.transform(player.size(), 0, 0), p.transform(0, -size, 0), p.transform(0, player.size(), 0)).firstOrNull { l ->
                (0 until size).all { x -> (0 until size).all { y -> RegionManager.isTeleportPermitted(l.transform(x, y, 0)) } } && reaches(l, npc, player)
            } ?: RegionManager.getSpawnLocation(player, npc)
        }
    }
}
