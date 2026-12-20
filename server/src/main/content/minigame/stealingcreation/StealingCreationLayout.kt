package content.minigame.stealingcreation

import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Direction
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.tools.RandomFunction
import org.rs09.consts.Scenery as Locs

/**
 * The arena is assembled for every game from the cache's template region 7769 (1920..1983, 5696..5759), which holds
 * one of every piece as an 8x8 chunk: a walled base with its tables, a kiln pit, an altar, a fog bank, a deposit of
 * each kind and class ringed by barrier bases, a line of rifts, a wall, a boulder, and open ground. Only the template's
 * chunks x 0..7, y 0..3 and x 0..2, y 4 have a floor; the rest is void and draws as black. The template's base opens
 * north and east, so blue's sits in the south-west corner as it is and red's in the north-east corner turned half
 * round, both gaps facing the middle; the rest of the grid is drawn each game from a bag whose mix is [counts].
 */
object StealingCreationLayout {
    const val TEMPLATE = 7769

    /** template chunk coordinates (x, y) */
    val BASE = 0 to 0
    val KILN = 0 to 2
    val ALTAR = 1 to 2
    /** a 4x4 fog bank (loc 39601, an animated cloud) on open ground */
    val FOG = 0 to 3
    val RIFT = 0 to 4
    val WALL = 1 to 4
    val BOULDER = 2 to 4
    /** open ground with only grass on it (the old pick, 4,6, was a void chunk: every one drew as a black square) */
    val EMPTY = 1 to 3
    val FRAGMENTS = 6 to 0
    /** deposits: column by class (5 at x 2 down to 2 at x 5), row by kind (trees, swarms, pools, rocks) */
    fun plot(clazz: Int, row: Int) = (7 - clazz) to row
    /** the class of a deposit chunk, 1 for the fragments, else 0 */
    fun classOf(piece: Pair<Int, Int>): Int = when {
        piece == FRAGMENTS -> 1
        piece.first in 2..5 && piece.second in 0..3 -> 7 - piece.first
        else -> 0
    }

    /** the template's fog bank, which has no name or option */
    const val FOG_BANK = 39601
    /** what each game puts in its place: the same cloud named Fog with Enter (server/tools/cache NEW_LOCS) */
    const val FOG_LOC = 44200
    /** the fog bank's footprint, in tiles from its south-west corner */
    const val FOG_SIZE = 4

    /**
     * The team-coloured force fields with Pass-through, by the template field (no options) they replace: blue then red,
     * one pair per model. The cache's coloured fields stand still; 42210-42213 (server/tools/cache NEW_LOCS) are the same
     * fields with the shimmer (seq 7382) the uncoloured ones play. Until the cache carries them, the still ones stand in.
     */
    private val STILL_FIELDS = mapOf(
        Locs.FORCE_FIELD_39489 to (Locs.FORCE_FIELD_39495 to Locs.FORCE_FIELD_39499),
        Locs.FORCE_FIELD_39490 to (Locs.FORCE_FIELD_39497 to Locs.FORCE_FIELD_39501),
    )
    private val ANIMATED_FIELDS = mapOf(
        Locs.FORCE_FIELD_39489 to (42210 to 42212),
        Locs.FORCE_FIELD_39490 to (42211 to 42213),
    )
    val fieldsAnimated: Boolean get() = core.cache.def.impl.SceneryDefinition.forId(42210).name == "Force field"
    private val FORCE_FIELDS get() = if (fieldsAnimated) ANIMATED_FIELDS else STILL_FIELDS
    /** blue's and red's force fields, still and animated, all with Pass-through */
    val BLUE_FIELDS = intArrayOf(Locs.FORCE_FIELD_39495, Locs.FORCE_FIELD_39497, 42210, 42211)
    val RED_FIELDS = intArrayOf(Locs.FORCE_FIELD_39499, Locs.FORCE_FIELD_39501, 42212, 42213)

    /** where each base's mystic and its way out (a portal with Leave) stand, as offsets from the base's south-west corner; red's base is turned half round */
    val MYSTIC_OFFSET = 5 to 5
    val RED_MYSTIC_OFFSET = 2 to 2
    const val EXIT_PORTAL = Locs.PORTAL_38697
    val EXIT_OFFSET = 1 to 1
    val RED_EXIT_OFFSET = 6 to 6

    const val MIN_SIZE = 8
    const val MAX_SIZE = 12

    /**
     * Chunks a side for a game of [players]: 8x8 up to ten players, a chunk more a side for each seven or eight after
     * that, to 12x12 (96 tiles) for a full 20-a-side game. The arena stays small enough that the two teams keep meeting:
     * at 22x22 a full game's forty players were lost in it. [StealingCreation.plotStock] makes up the clay.
     */
    fun sizeFor(players: Int): Int = Math.round(MIN_SIZE + (players - 10) / 7.5).toInt().coerceIn(MIN_SIZE, MAX_SIZE)

    /** the red base's chunk in an arena of [size] chunks a side, the far corner; blue's is always 0,0 */
    fun redBaseChunk(size: Int) = size - 1

    /**
     * The bag a [size]-a-side arena draws its free cells from (the cells not fixed by [fixed]). The 2009 wiki gives no
     * numbers beyond "scattered randomly", fog "only in places" and "many empty squares", so these are ours: of the free
     * cells a third are deposits, a tenth class-1 fragments, a few obstacles and fog banks, extra kilns and altars as the
     * arena grows, and the rest (about 45%) open ground. Deposits thin by class: 40% class 2, 30% class 3, 20% class 4,
     * 10% class 5, at least one of each.
     */
    fun counts(size: Int): Map<Pair<Int, Int>, Int> {
        val free = size * size - fixed(size).size
        val deposits = free / 3
        val byClass = mapOf(5 to maxOf(1, deposits / 10), 4 to maxOf(1, deposits / 5), 3 to maxOf(1, deposits * 3 / 10))
        val c2 = deposits - byClass.values.sum()
        val out = LinkedHashMap<Pair<Int, Int>, Int>()
        // a class's deposits spread over the four kinds, the remainder to random kinds
        for ((clazz, n) in byClass + (2 to c2)) {
            val rows = (0..3).shuffled(RandomFunction.RANDOM)
            for (i in 0 until n) out.merge(plot(clazz, rows[i % 4]), 1, Int::plus)
        }
        out[FRAGMENTS] = free / 10
        out[FOG] = size / 4
        val obstacles = maxOf(1, free / 25)
        out[RIFT] = obstacles; out[WALL] = obstacles; out[BOULDER] = obstacles
        out[KILN] = size * size / 48
        out[ALTAR] = size * size / 96
        out[EMPTY] = free - out.values.sum()
        return out
    }

    /** The cells every arena has: the two bases, a clay pit and a kiln by each, open ground at the gaps (red's mirror blue's), and a kiln and an altar mid-field. */
    fun fixed(size: Int): Map<Pair<Int, Int>, Pair<Int, Int>> {
        val r = redBaseChunk(size)
        val c = size / 2
        return mapOf(
            (0 to 0) to BASE, (0 to 1) to FRAGMENTS, (1 to 1) to KILN, (1 to 0) to EMPTY,
            (r to r) to BASE, (r to r - 1) to FRAGMENTS, (r - 1 to r - 1) to KILN, (r - 1 to r) to EMPTY,
            (c - 1 to c) to KILN, (c to c - 1) to ALTAR,
        )
    }

    /** Tape piece IDs are template x * 8 + y in x-major arena order. Check before reserving regions. */
    fun recorded(size: Int, ids: List<Int>): Array<Array<Pair<Int, Int>>> {
        require(size in MIN_SIZE..MAX_SIZE && ids.size == size * size)
        val fixed = fixed(size)
        val pieces = setOf(KILN, ALTAR, FOG, RIFT, WALL, BOULDER, EMPTY, FRAGMENTS)
        return Array(size) { x -> Array(size) { y ->
            val id = ids[x * size + y]
            val piece = id / 8 to id % 8
            val required = fixed[x to y]
            require(if (required != null) piece == required else piece in pieces || classOf(piece) > 1)
            piece
        } }
    }

    /** The [size] x [size] grid of template chunks for one game. */
    fun plan(size: Int): Array<Array<Pair<Int, Int>>> {
        val bag = ArrayList<Pair<Int, Int>>()
        for ((piece, n) in counts(size)) repeat(n) { bag.add(piece) }
        bag.shuffle(RandomFunction.RANDOM)
        val fixed = fixed(size)
        var i = 0
        return Array(size) { x -> Array(size) { y -> fixed[x to y] ?: bag[i++] } }
    }

    /**
     * Builds a fresh arena of [size] chunks a side: two by two linked dynamic regions. Returns the regions, the
     * south-west one first; the chunks past [size] stay void, outside the arena's borders.
     */
    fun build(size: Int, plan: Array<Array<Pair<Int, Int>>> = plan(size)): List<DynamicRegion> {
        val template = RegionManager.forId(TEMPLATE)
        Region.load(template, true)
        // academy: two by two even for an arena of eight chunks, so a path searched from in it (a scene of 104 tiles each way)
        // reads this game's own void past the arena, never what an earlier game left in the regions beside it (the RL
        // kernel's arena is the same: platform.rl.Sc, research/rl/kernel duel/stealingcreation.rs)
        val span = maxOf(2, (size + 7) / 8)
        val borders = DynamicRegion.reserveArea(span * 8, span * 8)
        val regions = ArrayList<DynamicRegion>()
        for (rx in 0 until span) for (ry in 0 until span) {
            val r = DynamicRegion(-1, (borders.southWestX shr 6) + rx, (borders.southWestY shr 6) + ry)
            r.borders = borders
            RegionManager.addRegion(r.id, r)
            Region.load(r)
            regions.add(r)
        }
        val r = redBaseChunk(size)
        for (x in 0 until size) for (y in 0 until size) {
            val (tx, ty) = plan[x][y]
            val region = regions[(x / 8) * span + y / 8]
            region.replaceChunk(0, x % 8, y % 8, template.chunks[tx][ty][0].copy(), template)
            // red's base turned half round: its gaps open south and west, onto the arena
            if (x == r && y == r) region.chunks[x % 8][y % 8][0].rotate(Direction.SOUTH)
        }
        if (regions.size > 1) regions[0].link(*regions.drop(1).toTypedArray())
        // the template's gaps hold uncoloured force fields with no option (the real game swaps them by varbit 5493 per
        // viewer); here each base's gaps get its team's coloured field with Pass-through, and only that team passes
        val redSw = r * 8
        val fields = FORCE_FIELDS
        for (o in regions.flatMap { it.assembleObjectList(0) }) {
            if (o.id == FOG_BANK) { SceneryBuilder.replace(o, Scenery(FOG_LOC, o.location, o.type, o.rotation)); continue }
            val (blue, red) = fields[o.id] ?: continue
            val local = o.location.x - borders.southWestX
            SceneryBuilder.replace(o, Scenery(if (local >= redSw) red else blue, o.location, o.type, o.rotation))
        }
        val sw = regions[0].baseLocation
        SceneryBuilder.add(Scenery(EXIT_PORTAL, sw.transform(EXIT_OFFSET.first, EXIT_OFFSET.second, 0), 10, 0))
        SceneryBuilder.add(Scenery(EXIT_PORTAL, sw.transform(redSw + RED_EXIT_OFFSET.first, redSw + RED_EXIT_OFFSET.second, 0), 10, 0))
        return regions
    }
}
