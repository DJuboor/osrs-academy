package content.minigame.roguesden

import core.game.node.entity.npc.NPC
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location

/**
 * The maze's moving people and things: the rogue guards who throw a player out when they get beside one (flash powder
 * dazes a guard for a few seconds), and the two spin blades circling the square in the north-east, which end a run they
 * pass through. Spawns are OSRS's (npc-spawns-mejrs: guards 3190-3192 are this cache's 2267-2269, spin blades
 * 3195-3196 are 2272-2273).
 */
object RoguesDenNpcs {
    val GUARDS = intArrayOf(2267, 2268, 2269)
    val SPIN_BLADES = intArrayOf(2272, 2273)

    /** How far a guard sees a player from, and how long flash powder dazes him, in ticks. */
    const val GUARD_SIGHT = 4
    const val STUN_TICKS = 8

    val GUARD_SPAWNS = listOf(
        2267 to Location(2958, 5003, 1), 2268 to Location(2956, 5008, 1), 2269 to Location(2962, 5008, 1),
        2268 to Location(3017, 5060, 1), 2267 to Location(3018, 5072, 1),
    )
    val BLADE_SPAWNS = listOf(2272 to Location(3044, 5105, 1), 2273 to Location(3059, 5090, 1))

    /** The square the spin blades circle, anticlockwise from its north-west corner. */
    val LOOP: List<Location> = run {
        val west = 3044
        val east = 3059
        val south = 5090
        val north = 5105
        (north downTo south).map { Location(west, it, 1) } +
            (west + 1..east).map { Location(it, south, 1) } +
            (south + 1..north).map { Location(east, it, 1) } +
            (east - 1 downTo west + 1).map { Location(it, north, 1) }
    }

    val blades = ArrayList<NPC>()
    val guards = ArrayList<NPC>()
    private val dazedUntil = HashMap<NPC, Int>()

    fun spawn() {
        for ((id, at) in GUARD_SPAWNS) {
            val npc = NPC.create(id, at)
            npc.setWalks(true)
            npc.setWalkRadius(3)
            npc.setRespawn(true)
            npc.init()
            guards += npc
        }
        for ((id, at) in BLADE_SPAWNS) {
            val npc = NPC.create(id, at)
            npc.setWalks(false)
            npc.setNeverWalks(true)
            npc.init()
            blades += npc
        }
    }

    /** Moves the blades one step round their square and turns guards toward a player they can see. */
    fun tick() {
        for (npc in blades) moveBlade(npc)
        if (RoguesDen.inside.isEmpty()) return
        for (npc in guards) moveGuard(npc)
    }

    private fun moveBlade(npc: NPC) {
        if (!npc.isActive) return
        val at = LOOP.indexOf(npc.location)
        if (at == -1) {
            npc.properties.teleportLocation = LOOP.minByOrNull { it.getDistance(npc.location) }
            return
        }
        val next = LOOP[(at + 1) % LOOP.size]
        npc.walkingQueue.reset()
        npc.walkingQueue.addPath(next.x, next.y)
    }

    private fun moveGuard(npc: NPC) {
        if (!npc.isActive) return
        if (isDazed(npc)) {
            npc.walkingQueue.reset()
            return
        }
        val target = RoguesDen.inside.entries.filter { (p, run) -> !run.leaving && p.location.withinMaxnormDistance(npc.location, GUARD_SIGHT) }
            .minByOrNull { it.key.location.getDistance(npc.location) }?.key
        if (target == null) {
            npc.setWalks(true)
            return
        }
        npc.setWalks(false)
        npc.face(target)
        if (!target.location.withinMaxnormDistance(npc.location, 1)) {
            val dir = Direction.getLogicalDirection(npc.location, target.location)
            val step = npc.location.transform(dir)
            if (dir.canMove(step)) {
                npc.walkingQueue.reset()
                npc.walkingQueue.addPath(step.x, step.y)
            }
        }
    }

    fun isDazed(npc: NPC) = (dazedUntil[npc] ?: 0) > GameWorld.ticks

    fun daze(npc: NPC) {
        dazedUntil[npc] = GameWorld.ticks + STUN_TICKS
        npc.walkingQueue.reset()
    }

    /** Whether a guard who isn't dazed stands beside [here]. */
    fun guardCatches(here: Location) = guards.any { it.isActive && !isDazed(it) && it.location.withinMaxnormDistance(here, 1) }

    /** Whether a spin blade stands on [here], or on a tile the player stepped onto since the last check. */
    fun bladeTouches(here: Location, walked: List<Location>) = blades.any { it.isActive && (it.location == here || it.location in walked) }
}
