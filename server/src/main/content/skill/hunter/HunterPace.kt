package content.skill.hunter

import core.ServerConstants
import core.game.node.entity.npc.NPC
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.tools.RandomFunction
import org.rs09.consts.NPCs
import platform.scaling.Scaling
import kotlin.math.abs
import kotlin.math.max

/**
 * The real game's Hunter pace, on a world with ServerConstants.HUNTER_OSRS_PACE.
 *
 * "The trap hunts the NPC rather than vice-versa. It's looking approximately every 3 cycles" (Mod Ash, 17 February 2017,
 * of box traps, which look 2 tiles around them: 28 July 2019). So each set trap here looks for a creature it can take and
 * walks it in, where the source engine's creatures each made for some trap of the world's on about one walk in fifty,
 * the less often the more traps other players had out. Whether it is then caught is [CatchRate]'s, as before.
 *
 * Jagex's: the box trap's 2 tiles and 3 ticks; the 15 ticks before a deadfall draws anything (the update of 19 August
 * 2026, which made it 8); one deadfall at a time beside other traps; the falconry kebbits' 4 seconds. The 2010 RuneScape
 * wiki's: a butterfly back in 3 to 4 seconds. Best known, from servers that copy the live game's packets or caches: the
 * other traps' reach and interval, and the other creatures' return.
 */
object HunterPace {
    @JvmStatic val on: Boolean get() = ServerConstants.HUNTER_OSRS_PACE

    /** Ticks after it is set before a deadfall draws or catches anything. */
    const val DEADFALL_ARMS = 15
    /** Ticks until a falconry kebbit is back, from the falcon's leaving its body: 4 seconds. */
    const val KEBBIT_BACK = 7
    /** Ticks until a caught butterfly is back: 3 to 4 seconds. */
    const val BUTTERFLY_BACK = 6

    /** How many tiles around it a [trap] looks. */
    fun reach(trap: Traps) = when (trap) {
        Traps.DEAD_FALL, Traps.NET_TRAP -> 3
        else -> 2
    }

    /** Ticks between a [trap]'s looks. */
    fun interval(trap: Traps) = when (trap) {
        Traps.DEAD_FALL, Traps.NET_TRAP -> 5
        else -> 3
    }

    /** Whether [wrapper] draws and catches yet. */
    @JvmStatic fun armed(wrapper: TrapWrapper) =
        !on || wrapper.type != Traps.DEAD_FALL || GameWorld.ticks - wrapper.setAt >= DEADFALL_ARMS

    /** Ticks until a creature [trap] caught is back. */
    @JvmStatic fun back(trap: Traps, npc: Int) = when {
        trap == Traps.BIRD_SNARE -> 6
        npc == NPCs.CHINCHOMPA_5079 || npc == NPCs.CARNIVOROUS_CHINCHOMPA_5080 -> 7
        trap == Traps.IMP_BOX -> null // imps roam the world, and come back as after any death
        else -> 10
    }

    /** [npc], just caught or freed of the falcon, is back in [ticks]. */
    @JvmStatic fun backIn(npc: NPC, ticks: Int?) {
        if (on && ticks != null) npc.respawnTick = GameWorld.ticks + max(3, Scaling.respawn(ticks))
    }

    /** What a caught creature leaves: a bird 5 to 10 feathers, not always 8. */
    @JvmStatic fun loot(trap: Traps, rewards: Array<Item>): Array<Item> =
        if (!on || trap != Traps.BIRD_SNARE) rewards
        else Array(rewards.size) { i -> if (i == 0) Item(rewards[0].id, RandomFunction.random(5, 11)) else rewards[i] }

    /** Each tick of a set trap: every [interval] it looks around and draws one creature in. */
    @JvmStatic fun look(wrapper: TrapWrapper) {
        if (!on || wrapper.type == Traps.RABBIT_SNARE) return
        val age = GameWorld.ticks - wrapper.setAt
        if (age <= 0 || age % interval(wrapper.type) != 0 || !armed(wrapper)) return
        if (wrapper.isCaught || wrapper.isBusy || wrapper.isFailed) return
        val hook = wrapper.hook ?: return
        val centre = wrapper.`object`.location
        val drawn = wrapper.drawn
        if (drawn != null && drawn.isActive && !drawn.isInvisible && drawn.walkingQueue.isMoving && near(drawn.location, centre, reach(wrapper.type))) return // on its way in
        val npc = RegionManager.getLocalNPCs(centre, reach(wrapper.type) + 1)
            .filter { near(it.location, centre, reach(wrapper.type)) && free(it, wrapper) }.randomOrNull() ?: return
        wrapper.drawn = npc
        npc.setAttribute(DRAWN, GameWorld.ticks + interval(wrapper.type))
        if (hook.isHooked(npc.location)) { wrapper.type.catchNpc(wrapper, npc); return }
        npc.setNextWalk()
        for (to in hook.locations.sortedBy { it.getDistance(npc.location) }) { // the near side of a boulder first
            val path = Pathfinder.find(npc, to, true, Pathfinder.SMART)
            if (!path.isSuccessful || path.isMoveNear) continue
            path.walk(npc)
            return
        }
    }

    private const val DRAWN = "hunter:drawn"

    private fun near(a: Location, b: Location, tiles: Int) = a.z == b.z && max(abs(a.x - b.x), abs(a.y - b.y)) <= tiles

    /** Whether [wrapper] may draw [npc]: a creature of its kind, within its owner's level, that no other trap or fight holds. */
    private fun free(npc: NPC, wrapper: TrapWrapper): Boolean {
        if (npc !is HunterNPC || npc.trap != wrapper.type || !npc.isActive || !npc.type.canCatch(wrapper, npc)) return false
        if (npc.locks.isMovementLocked || npc.getAttribute("return-to-spawn", false) || npc.properties.combatPulse.isInCombat) return false
        return npc.getAttribute(DRAWN, 0) <= GameWorld.ticks
    }
}
