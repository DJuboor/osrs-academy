package content.minigame.roguesden

import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager

/**
 * Where the Rogues' Den maze's traps, blades, crossings and progress regions lie, read once from the map's own objects
 * (the first time anyone goes in), so the tables follow the cache rather than a hand-copied list.
 */
object RoguesDenMap {

    /** The searchable traps: three floor kinds and three wall kinds, each with its own animations and message. */
    enum class Trap(val id: Int, val wall: Boolean, val trapAnim: Int, val playerAnim: Int, val searchAnim: Int) {
        FLOOR_SPIKES(7227, false, 1111, 1113, 2244),
        FLOOR_EXPLOSION(7230, false, 2202, 2242, 2244),
        FLOOR_SPRING(7245, false, 2207, 2239, 2244),
        WALL_SPIKES(7228, true, 2195, 1113, 2246),
        WALL_GAS(7229, true, 2200, 2241, 2245),
        WALL_CRUSHER(7249, true, 2211, 1114, 2245);

        companion object {
            val BY_ID = values().associateBy { it.id }
        }
    }

    /** A placed trap and the tiles that set it off. */
    class PlacedTrap(val scenery: Scenery, val type: Trap, val triggers: List<Location>)

    /** A ledge or the beam: an end at each side, the tiles between, and the agility each crossing costs. */
    class Ledge(val ends: List<Location>, val tiles: List<Location>, val beam: Boolean) {
        val cost get() = if (beam) tiles.size * RoguesDen.BEAM_COST_PER_TILE else RoguesDen.LEDGE_COST
    }

    const val SPINNING_BLADES = 7224
    const val PENDULUM = 7241
    const val FLOOR_BLADE = 7252
    const val WALL_SCYTHE = 7225
    const val WALL_SAW = 7248

    /** Pendulums and floor blades knock the player over (their walk stops); the wall blades are jumped. */
    val KNOCKDOWNS = setOf(PENDULUM, FLOOR_BLADE)
    private val JUMPS = setOf(PENDULUM, FLOOR_BLADE, WALL_SCYTHE, WALL_SAW)

    val LEDGES = listOf(
        Ledge(listOf(loc(2958, 5030), loc(2958, 5035)), (5031..5034).map { loc(2958, it) }, true),
        Ledge(listOf(loc(2994, 5004), loc(2988, 5004)), (2993 downTo 2989).map { loc(it, 5004) }, false),
        Ledge(listOf(loc(2994, 5005), loc(2988, 5005)), (2993 downTo 2989).map { loc(it, 5005) }, false),
        Ledge(listOf(loc(2982, 5087), loc(2991, 5087)), (2983..2990).map { loc(it, 5087) }, false),
        Ledge(listOf(loc(2982, 5090), loc(2991, 5090)), (2983..2990).map { loc(it, 5090) }, false),
    )

    fun loc(x: Int, y: Int, z: Int = 1) = Location(x, y, z)

    /** The maze and its viewing gallery. */
    fun inBox(l: Location) = l.x in 2944..3071 && l.y in 4992..5119 && l.z in 1..2

    /** Traps by each tile that sets one off, and by their own tile for searches. */
    val traps = HashMap<Location, MutableList<PlacedTrap>>()
    val trapsAt = HashMap<Location, PlacedTrap>()

    /** The tiles under the spinning blades on their pedestals. */
    val blades = HashSet<Location>()

    /** For each tile of a pendulum, floor blade or wall blade, the crossing it belongs to and the object's id. */
    val crossings = HashMap<Location, Int>()
    val crossingKind = HashMap<Location, Int>()

    /** The experience per drained level a player leaving from each tile is paid. */
    val regions = HashMap<Location, Double>()

    @Volatile private var loaded = false

    /** The tile beyond a wall object or the tile a wall-mounted trap faces, by rotation (0 west, 1 north, 2 east, 3 south). */
    fun facing(rotation: Int): Direction = when (rotation and 3) {
        0 -> Direction.WEST
        1 -> Direction.NORTH
        2 -> Direction.EAST
        else -> Direction.SOUTH
    }

    fun beyond(s: Scenery): Location = s.location.transform(facing(s.rotation))

    /** The tiles an object covers on its floor. */
    fun footprint(s: Scenery): List<Location> {
        val turned = s.rotation % 2 == 1
        val w = maxOf(1, if (turned) s.definition.sizeY else s.definition.sizeX)
        val l = maxOf(1, if (turned) s.definition.sizeX else s.definition.sizeY)
        return (0 until w).flatMap { dx -> (0 until l).map { dy -> s.location.transform(dx, dy, 0) } }
    }

    /** Every object on a tile of the maze floor. */
    fun objectsAt(l: Location): List<Scenery> {
        RegionManager.getObject(l) // loads the region
        return RegionManager.getRegionChunk(l).getObjects(l.chunkOffsetX, l.chunkOffsetY)?.filterNotNull() ?: emptyList()
    }

    fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            load()
            loaded = true
        }
    }

    private fun load() {
        val jumpTiles = HashMap<Location, Int>()
        for (x in 2944..3071) for (y in 4992..5119) {
            for (s in objectsAt(loc(x, y))) {
                val trap = Trap.BY_ID[s.id]
                when {
                    trap != null -> {
                        // a wall spike trap fires on the tile its face looks onto; the floor traps and the long wall
                        // traps on their own tiles
                        val triggers = if (trap == Trap.WALL_SPIKES) listOf(beyond(s)) else footprint(s)
                        val placed = PlacedTrap(s, trap, triggers)
                        trapsAt[s.location] = placed
                        triggers.forEach { traps.getOrPut(it) { ArrayList() } += placed }
                    }
                    s.id == SPINNING_BLADES -> blades += footprint(s)
                    s.id in JUMPS -> footprint(s).forEach { jumpTiles[it] = s.id }
                }
            }
        }
        // touching pieces of one kind form one crossing, so a row of pendulums or a corridor of blades costs once
        var next = 0
        for (tile in jumpTiles.keys) {
            if (tile in crossings) continue
            val kind = jumpTiles[tile]!!
            val queue = ArrayDeque(listOf(tile))
            crossings[tile] = next
            crossingKind[tile] = kind
            while (queue.isNotEmpty()) {
                val at = queue.removeFirst()
                for (dx in -1..1) for (dy in -1..1) {
                    val near = at.transform(dx, dy, 0)
                    if (jumpTiles[near] == kind && near !in crossings) {
                        crossings[near] = next
                        crossingKind[near] = kind
                        queue += near
                    }
                }
            }
            next++
        }
        for (region in RoguesDen.REGIONS) {
            val seen = HashSet<Location>()
            val queue = ArrayDeque(listOf(region.seed))
            seen += region.seed
            while (queue.isNotEmpty()) {
                val at = queue.removeFirst()
                if (at !in regions) regions[at] = region.multiplier(at)
                for (dir in Direction.values()) {
                    val near = at.transform(dir)
                    if (near in seen || !inBox(near) || !dir.canMove(near)) continue
                    seen += near
                    queue += near
                }
            }
        }
    }

    /**
     * The tiles a player's own plans may walk in the maze (platform.agent.nav.Collision's NeverWalked): every floor tile of
     * the maze but the traps not disarmed for that player, the spinning blades and the spin blades' square.
     */
    @JvmStatic
    fun safeTiles(player: Player): Set<Location> {
        ensureLoaded()
        val run = RoguesDen.run(player)
        // academy: outside a run nothing is disarmed, so the set is the same for everyone: made once (every plan asks for it)
        if (run == null) return outsideRun ?: safe(null).also { outsideRun = it }
        return safe(run)
    }

    private var outsideRun: Set<Location>? = null

    private fun safe(run: RoguesDen.Run?): Set<Location> {
        val out = HashSet<Location>(regions.keys)
        for ((tile, placed) in traps) {
            if (run != null && placed.any { it.scenery.location in run.disarmed }) continue
            out -= tile
        }
        out -= blades
        out -= RoguesDenNpcs.LOOP.toSet()
        return out
    }
}
