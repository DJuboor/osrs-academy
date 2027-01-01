package platform.agent.nav

import core.cache.Cache
import core.game.world.map.Region
import core.game.world.map.RegionManager

/**
 * The walkable map of the whole world, copied out of the engine's own clipping flags once, so the planner can search
 * it off the game thread. Each region is loaded through [Region.load], the loader the engine walks on (bridges come
 * out right because that loader already moves a bridge tile's floor and objects one plane down), and its flags are
 * packed to 10 bits a tile: the 8 wall bits, 0x100 for an object and 0x200 for anything else the engine's
 * pathfinder refuses (solid floor, floor decoration, an unloaded tile, and on upper floors a tile with no floor).
 *
 * The copy is the map as the cache has it at startup: doors in their resting state, which is where they return after
 * they auto-close. Doors are crossings in the transport graph either way.
 */
class Collision internal constructor(internal val planes: Array<ShortArray?>) {

    /** The packed flags of a tile; [BLOCKED] off the map. */
    fun at(x: Int, y: Int, z: Int): Int {
        if (x < 0 || y < 0 || x >= 16384 || y >= 16384 || z < 0 || z > 3) return BLOCKED
        val plane = planes[(((x shr 6) shl 8) or (y shr 6)) * 4 + z] ?: return BLOCKED
        return plane[((x and 63) shl 6) or (y and 63)].toInt()
    }

    fun walkable(x: Int, y: Int, z: Int) = at(x, y, z) and BLOCKED == 0

    /** One step from (x,y) by (dx,dy), each -1..1, with the engine's own masks (SmartPathfinder, size 1). */
    fun canStep(x: Int, y: Int, z: Int, dx: Int, dy: Int): Boolean {
        val nx = x + dx
        val ny = y + dy
        return when {
            dx == 0 && dy == -1 -> at(nx, ny, z) and (BLOCKED or 0x02) == 0
            dx == -1 && dy == 0 -> at(nx, ny, z) and (BLOCKED or 0x08) == 0
            dx == 0 && dy == 1 -> at(nx, ny, z) and (BLOCKED or 0x20) == 0
            dx == 1 && dy == 0 -> at(nx, ny, z) and (BLOCKED or 0x80) == 0
            dx == -1 && dy == -1 -> at(nx, ny, z) and (BLOCKED or 0x0e) == 0 && at(nx, y, z) and (BLOCKED or 0x08) == 0 && at(x, ny, z) and (BLOCKED or 0x02) == 0
            dx == -1 && dy == 1 -> at(nx, ny, z) and (BLOCKED or 0x38) == 0 && at(nx, y, z) and (BLOCKED or 0x08) == 0 && at(x, ny, z) and (BLOCKED or 0x20) == 0
            dx == 1 && dy == -1 -> at(nx, ny, z) and (BLOCKED or 0x83) == 0 && at(nx, y, z) and (BLOCKED or 0x80) == 0 && at(x, ny, z) and (BLOCKED or 0x02) == 0
            dx == 1 && dy == 1 -> at(nx, ny, z) and (BLOCKED or 0xe0) == 0 && at(nx, y, z) and (BLOCKED or 0x80) == 0 && at(x, ny, z) and (BLOCKED or 0x20) == 0
            else -> false
        }
    }

    /**
     * Whether something at (tx,ty) can be reached from (x,y), next to it: a step into its tile that crosses no wall,
     * whatever stands on that tile (an object, an NPC). The target's own tile counts.
     */
    fun reaches(x: Int, y: Int, tx: Int, ty: Int, z: Int): Boolean {
        val dx = tx - x; val dy = ty - y
        if (dx == 0 && dy == 0) return true
        if (Math.abs(dx) > 1 || Math.abs(dy) > 1) return false
        val walls = when {
            dx == 0 && dy == -1 -> 0x02; dx == -1 && dy == 0 -> 0x08; dx == 0 && dy == 1 -> 0x20; dx == 1 && dy == 0 -> 0x80
            dx == -1 && dy == -1 -> 0x0e; dx == -1 && dy == 1 -> 0x38; dx == 1 && dy == -1 -> 0x83; else -> 0xe0
        }
        if (at(tx, ty, z) and walls != 0) return false
        // a diagonal also passes one of the two tiles beside it
        return dx == 0 || dy == 0 || canStep(x, y, z, dx, 0) || canStep(x, y, z, 0, dy)
    }

    val bytes: Long get() = planes.sumOf { (it?.size ?: 0) * 2L }

    companion object {
        const val OBJECT = 0x100
        const val BLOCKED = 0x300
        private const val ENGINE_BLOCKED = 0x12c0000

        fun pack(flag: Int): Int {
            if (flag == -1) return 0x3ff
            var c = flag and 0x1ff
            if (flag and ENGINE_BLOCKED != 0) c = c or 0x200
            return c
        }

        /**
         * Gives back to the engine the regions [build] loaded that were not loaded before (the ones it gave back): their objects cleared and
         * their flags dropped, marked unloaded, so the engine loads them again lazily as it would have. NPCs standing
         * in them stay where they are (only the map is dropped); a region it created is removed from the cache. Keeps the world copy from costing a preloaded map.
         */
        fun release(regions: Collection<Int>, cachedBefore: Set<Int>): List<Int> {
            val out = ArrayList<Int>()
            for (id in regions) {
                val region = RegionManager.regionCache[id] ?: continue
                if (region.isViewed || region.chunks.any { a -> a.any { b -> b.any { it.players.isNotEmpty() } } }) continue
                for (a in region.chunks) for (b in a) for (c in b) c.clear()
                region.setLoaded(false)
                RegionManager.regionChanged(id) // core.game.interaction.PathPrefetch, MapChunkRenderer
                // a region the engine had not even created is dropped whole (its 256 chunks are most of the memory)
                if (id !in cachedBefore) {
                    RegionManager.lock.lock()
                    try { (RegionManager.regionCache as MutableMap<Int, *>).remove(id) } finally { RegionManager.lock.unlock() }
                }
                val cx0 = ((id shr 8) shl 6) shr 3
                val cy0 = ((id and 0xff) shl 6) shr 3
                for (z in 0..3) for (cx in 0 until 8) for (cy in 0 until 8) {
                    val key = (z shl 22) or ((cx0 + cx) shl 11) or (cy0 + cy)
                    RegionManager.CLIPPING_FLAGS.remove(key)
                    RegionManager.PROJECTILE_FLAGS.remove(key)
                }
                out.add(id)
            }
            return out
        }

        /** Every region the cache has a map for. */
        fun regionIds(): List<Int> {
            val index = Cache.getIndexes()[5]
            val ids = ArrayList<Int>()
            for (rx in 0 until 256) for (ry in 0 until 256) {
                if (index.getArchiveId("m${rx}_$ry") >= 0) ids.add((rx shl 8) or ry)
            }
            return ids
        }

        /**
         * Loads the given regions through the engine and copies their flags. Must run where the engine's map may be
         * touched: at startup or on the game thread. A plane with no walkable tile is not stored.
         *
         * Region by region, a column of regions (one region x) at a time, in the order the whole map loaded in at once
         * (every region's map held at once took over 1.6 GB of heap at its peak): a region is copied once the columns
         * either side have loaded (a wall on a region's edge flags the tile across it too, in the next region's flags,
         * and a region copied before its neighbour had loaded lacked them: the Mort Myre fence along y 3456 was open from
         * the north, and trips walked into it and stopped). [visit] runs for each region while every region within
         * [REACH] columns of it is loaded (the transport scan: a ladder's other end is found within a column of it and
         * landed on beside that), and [done] is handed each column once nothing will read it again, to give back.
         */
        fun build(regions: List<Int> = regionIds(), visit: (Int) -> Unit = {}, done: (Int) -> Unit = {}): Collision {
            val planes = arrayOfNulls<ShortArray>(65536 * 4)
            val columns = regions.groupBy { it shr 8 }
            if (columns.isNotEmpty()) for (c in columns.keys.minOrNull()!! - REACH..columns.keys.maxOrNull()!! + REACH) {
                columns[c + REACH]?.forEach { Region.load(RegionManager.forId(it)) }
                columns[c + REACH - 1]?.forEach { copy(it, planes) }
                columns[c]?.forEach(visit)
                done(c - REACH)
            }
            for (r in NEVER_WALKED) for (x in r.x1..r.x2) for (y in r.y1..r.y2) {
                val plane = planes[(((x shr 6) shl 8) or (y shr 6)) * 4 + r.z] ?: continue
                val i = ((x and 63) shl 6) or (y and 63)
                plane[i] = (plane[i].toInt() or 0x200).toShort()
            }
            return Collision(planes)
        }

        private fun copy(id: Int, planes: Array<ShortArray?>) {
            val region = RegionManager.forId(id)
            if (!region.isHasFlags) return
            val baseX = (id shr 8) shl 6
            val baseY = (id and 0xff) shl 6
            for (z in 0..3) {
                val packed = ShortArray(4096)
                var any = false
                for (cx in 0 until 8) for (cy in 0 until 8) {
                    // above the ground floor a tile with no floor is air: the engine flags it 0 (open), but
                    // nobody stands there, and walking it would join every building's upper floor
                    val floor = if (z == 0) null else region.chunks[cx][cy][z].flags.landscape
                    val flags = RegionManager.getFlags((z shl 22) or (((baseX shr 3) + cx) shl 11) or ((baseY shr 3) + cy), false)
                    for (ox in 0 until 8) for (oy in 0 until 8) {
                        var c = pack(flags[ox * 8 + oy])
                        if (floor != null && !floor[ox][oy]) c = c or 0x200
                        if (c and BLOCKED == 0) any = true
                        packed[(((cx shl 3) + ox) shl 6) or ((cy shl 3) + oy)] = c.toShort()
                    }
                }
                if (any) planes[id * 4 + z] = packed
            }
        }

        /** Columns either side of a region that [build] holds loaded while it visits it: a ladder's far end within one, the tile it lands on within two, and that tile's walls from three. */
        const val REACH = 3

        /**
         * Floor the planner never crosses: content that fires on a step and sends the walker back (a trap). [safe] is
         * the content's own safe tiles for a player, which that player's plans and quest helper do use.
         */
        class NeverWalked(val name: String, val x1: Int, val y1: Int, val x2: Int, val y2: Int, val z: Int,
            /** The safe lines run diagonally too, and are stepped that way: a step is a slide in its direction (ice), or the line turns corners so (Contact!'s tunnels). */
            val slide: Boolean = false,
            /** On ice, where a step in a direction slides to (x, y, z, dx, dy): the planner takes only whole slides there. */
            val slideTo: ((core.game.node.entity.player.Player, Int, Int, Int, Int, Int) -> core.game.world.map.Location)? = null,
            val safe: ((core.game.node.entity.player.Player) -> Set<core.game.world.map.Location>)? = null) {
            fun near(x: Int, y: Int, z: Int, r: Int) = z == this.z && x >= x1 - r && x <= x2 + r && y >= y1 - r && y <= y2 + r

            @Volatile private var last: Pair<Set<core.game.world.map.Location>, Set<Int>>? = null

            /** [safe]'s tiles for [player] as tile keys. The content hands back the same set while its answer holds (a
             *  quest's fixed line, the Rogues' Den outside a run, a player's solved ice puzzle), and its keys are then the
             *  last call's: a copy for every route search is about 1 MB of boxed keys, held while the search waits. */
            fun safeKeys(player: core.game.node.entity.player.Player): Set<Int> {
                val tiles = safe?.invoke(player)?.takeIf { it.isNotEmpty() } ?: return emptySet()
                // one set handed for two places (the Land of Snow's) gets one set of keys, read once by PlayerView's Tiles
                val keys = NEVER_WALKED.firstNotNullOfOrNull { n -> n.last?.takeIf { it.first === tiles }?.second } ?: tiles.map { it.key() }.toSet()
                last = tiles to keys
                return keys
            }
        }
        /** Whether x,y,z is within [by] tiles of a [NEVER_WALKED] place: the engine's own path to a farther waypoint can cut over one. */
        fun nearTrap(x: Int, y: Int, z: Int, by: Int = 3) = NEVER_WALKED.any { z == it.z && x in it.x1 - by..it.x2 + by && y in it.y1 - by..it.y2 + by }

        val NEVER_WALKED = listOf(
            // the Underground Pass grid of stones: the inner stones drop a walker to the spikes and back to the east
            // edge, and each player's safe path differs: a player's own plans walk that player's path a tile at a time,
            // and the "manual" crossing in data/academy/crossings.json is what a plan without a player names
            NeverWalked("Underground Pass grid of stones", 2468, 9673, 2475, 9682, 0) { content.quest.undergroundpass.UndergroundPassGrid.pathFor(it) },
            // the pyramid under Sophanem (Icthlarin's Little Helper): the hidden pits of its first corridor and of the one
            // to the chest, with the tiles round them (they alternate sides of a two-tile passage, as the wall crushers
            // do, so the way through turns corners and is stepped diagonally; the crushers only strike who stops on them)
            NeverWalked("Sophanem pyramid first corridor", 3296, 9170, 3309, 9171, 0, slide = true) { content.quest.icthlarinslittlehelper.PyramidZone.SAFE },
            NeverWalked("Sophanem pyramid chest corridor", 3303, 9188, 3310, 9189, 0, slide = true) { content.quest.icthlarinslittlehelper.PyramidZone.SAFE },
            // the trapped level of the tunnels under Sophanem (Contact!): crushers, spikes, wall traps and sand pits
            // all over it, with the one line from the bank's ladder to the cavern's (its three traps hurt unless
            // searched first, which the quest guide's steps say)
            // the line turns some corners diagonally (the tiles either side are trapped), so it is stepped that way too:
            // walked only straight, the line was broken and no trip crossed the level
            NeverWalked("Sophanem tunnels", 3266, 9219, 3325, 9276, 2, slide = true) { content.quest.contact.ContactTunnels.SAFE },
            // the Miscellania dungeon (Royal Trouble): the wide steam vents scald each tick and the wet rocks slip every
            // two; a plank carries the regent over the rocks (the quest guide's step), so their tiles are never planned
            NeverWalked("Miscellania dungeon steam vents", 2548, 10264, 2557, 10274, 0) { content.quest.royaltrouble.RoyalTroubleListeners.VENT_SAFE },
            NeverWalked("Miscellania dungeon wet rocks", 2538, 10285, 2549, 10289, 0) { content.quest.royaltrouble.RoyalTroubleListeners.ROCKS_SAFE },
            // the Land of Snow (Myths of the White Lands): every step on the ice is a slide to the next obstacle, so the
            // planner may only use the answer's lines; the sixth cavern's line is this player's own block puzzle, solved
            NeverWalked("Land of Snow ice caverns", 1985, 5697, 2047, 5726, 0, slide = true, slideTo = content.quest.myths.LandOfSnow::slideFor) { content.quest.myths.LandOfSnow.safe(it) },
            NeverWalked("Land of Snow snowfield", 2052, 5780, 2100, 5806, 0, slide = true, slideTo = content.quest.myths.LandOfSnow::slideFor) { content.quest.myths.LandOfSnow.safe(it) },
            // Marim's storeroom (Monkey Madness): a human on the light square in its middle wakes the sleeping monkey,
            // whose comrades put them in the jail; a player in monkey form walks it
            NeverWalked("Marim storeroom light floor", 2762, 2767, 2767, 2772, 0) { p ->
                if (content.quest.monkeymadness.MonkeyMadnessListeners.isMonkey(p)) (2762..2767).flatMap { x -> (2767..2772).map { y -> core.game.world.map.Location(x, y, 0) } }.toSet() else emptySet()
            },
            // Isafdar's leaf traps (IsafdarZone): a step onto one drops the walker into a pit under the forest
            NeverWalked("Isafdar leaf trap", 2274, 3174, 2274, 3174, 0),
            NeverWalked("Isafdar leaf trap", 2209, 3203, 2209, 3203, 0),
            NeverWalked("Isafdar leaf trap", 2267, 3203, 2267, 3203, 0),
            NeverWalked("Isafdar leaf trap", 2277, 3262, 2277, 3262, 0),
            NeverWalked("Rogues' Den maze", 2944, 4992, 3071, 5119, 1) { content.minigame.roguesden.RoguesDenMap.safeTiles(it) }, // academy: floor and wall traps, spinning blades and the spin blades' square; disarmed traps open for that player
        )
    }
}
