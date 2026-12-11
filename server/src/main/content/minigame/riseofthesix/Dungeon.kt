package content.minigame.riseofthesix

import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.game.world.map.build.ChunkFlags
import core.game.world.map.build.DynamicRegion
import java.util.Random

/**
 * A team's own dungeon below the Barrows on the way to the arena, as 2013's: the well drops the team in a room beside a
 * rope, a corridor of rooms leads on (straights, turns, rooms with a bridge over a chasm, a new layout every
 * instance), and the last room's pressure pads pass a player through one of its two barriers, the left one as they face
 * them into the arena west of the rift, the right one east. Beside it the graveyard (2013's upper floor, brought to the
 * ground), where a death in the arena leaves its grave and the well's Enter-graveyard leads.
 *
 * The rooms are 2013's own 16-tile blocks (its square 38,94, our 7973: tools/cache Rs2013Map.kt), laid on a four-by-four
 * grid of an empty copy and turned to join up. A chunk turned by the server keeps its locs' blocking but not the
 * tiles', so each block's blocked tiles are read off the palette and flagged where they land, and every edge tile but a
 * joined opening's six is shut (2013's blocks leave some floorless tiles open at their edges).
 */
class Dungeon(seed: Long) {
    /** The corridor's copy (empty but for the blocks laid on it) and the graveyard's. */
    val corridor: DynamicRegion
    val graveyard: DynamicRegion = DynamicRegion.create(GRAVEYARD)
    /** The cells of the grid the corridor takes, from the rope's room to the pads' room, with the block laid on each and its turn. */
    val path: List<Pair<Int, Int>>
    val blocks = ArrayList<Pair<Block, Int>>()
    /** Where the well drops a player, beside the rope back up. */
    val start: Location
    /** Each pressure pad's tile, and whether it leads west of the rift. */
    val pads = HashMap<Location, Boolean>()
    val graveyardArrival: Location get() = graveyard.baseLocation.transform(GRAVEYARD_ARRIVAL.first, GRAVEYARD_ARRIVAL.second, 0)
    /** Where a death in the arena leaves its grave: the graveyard's middle. */
    val grave: Location get() = graveyard.baseLocation.transform(GRAVE.first, GRAVE.second, 0)

    /** One of the palette's blocks: its 16-tile square's place in 7973, its openings (N 0, E 1, S 2, W 3) as 2013 lays it. */
    class Block(val bx: Int, val by: Int, val open: Set<Int>)

    init {
        val rng = Random(seed)
        path = layout(rng)
        val palette = RegionManager.forId(PALETTE)
        Region.load(palette, true)
        val borders = DynamicRegion.reserveArea(8, 8)
        corridor = DynamicRegion(-1, borders.southWestX shr 6, borders.southWestY shr 6)
        corridor.borders = borders
        RegionManager.addRegion(corridor.id, corridor)
        Region.load(corridor)
        val base = corridor.baseLocation
        val pb = palette.baseLocation
        for ((k, cell) in path.withIndex()) {
            val toPrev = if (k > 0) dir(cell, path[k - 1]) else -1
            val toNext = if (k < path.size - 1) dir(cell, path[k + 1]) else -1
            val (block, r) = when {
                k == 0 -> START to (toNext + 2) % 4
                k == path.size - 1 -> PLATES[rng.nextInt(PLATES.size)] to (toPrev + 2) % 4
                (toPrev + 2) % 4 == toNext -> STRAIGHTS[rng.nextInt(STRAIGHTS.size)] to toPrev % 2 + 2 * rng.nextInt(2)
                else -> TURNS[rng.nextInt(TURNS.size)] to ((if ((toPrev + 1) % 4 == toNext) toPrev else toNext) + 2) % 4
            }
            blocks += block to r
            val (cx, cy) = cell
            for (i in 0..1) for (j in 0..1) {
                val (di, dj) = when (r) { 0 -> i to j; 1 -> j to 1 - i; 2 -> 1 - i to 1 - j; else -> 1 - j to i }
                corridor.replaceChunk(0, 2 * cx + di, 2 * cy + dj, palette.chunks[2 * block.bx + i][2 * block.by + j][0].copy(), palette)
                if (r != 0) corridor.chunks[2 * cx + di][2 * cy + dj][0].rotate(TURNS_BY[r])
            }
            val opens = block.open.map { (it + r) % 4 }.toSet()
            for (x in 0..15) for (y in 0..15) {
                val from = RegionManager.getClippingFlag(0, pb.x + 16 * block.bx + x, pb.y + 16 * block.by + y)
                val (tx, ty) = turn(x, y, r)
                if (from != -1 && from and ChunkFlags.SOLID_TILE != 0 || shut(tx, ty, opens))
                    RegionManager.addClippingFlag(0, base.x + 16 * cx + tx, base.y + 16 * cy + ty, false, ChunkFlags.SOLID_TILE)
            }
            if (k == path.size - 1) for ((west, tiles) in PADS.getValue(block)) for (t in tiles) pads[turned(cell, t, r)] = west
        }
        start = turned(path[0], START_ARRIVAL, blocks[0].second)
    }

    private fun turned(cell: Pair<Int, Int>, at: Pair<Int, Int>, r: Int): Location {
        val (x, y) = turn(at.first, at.second, r)
        return corridor.baseLocation.transform(16 * cell.first + x, 16 * cell.second + y, 0)
    }

    fun inside(l: Location) = l.regionId == corridor.id || l.regionId == graveyard.id

    companion object {
        /** 2013's square 38,94 (the corridor's rooms) and 37,94's upper floor (the graveyard), in our map. */
        const val PALETTE = 7973
        const val GRAVEYARD = 7972
        /** 2013's rope up out of the rope's room and the graveyard (87998). */
        const val ROPE = 58907
        private val GRAVEYARD_ARRIVAL = 32 to 37
        private val GRAVE = 22 to 45
        private val START_ARRIVAL = 8 to 6
        /** How many rooms lie between the rope's and the pads': 2013's corridor took a few turns. */
        val BETWEEN = 3..6
        val START = Block(0, 0, setOf(2))
        /** The turns (south and west open): one plain, two crossing a chasm by a bridge. */
        val TURNS = listOf(Block(1, 1, setOf(2, 3)), Block(1, 2, setOf(2, 3)), Block(1, 3, setOf(2, 3)))
        val STRAIGHTS = listOf(Block(2, 1, setOf(0, 2)), Block(2, 2, setOf(0, 2)), Block(2, 3, setOf(0, 2)))
        /** The pads' rooms, entered from the south: barriers west, or north. 2013's T-shaped room (3,1) a corridor without branches has no use for. */
        val PLATES = listOf(Block(0, 2, setOf(2)), Block(0, 3, setOf(2)))
        /** Each pads' room's two pairs of pads, by the barrier they open: west of the rift (the left, facing them) first. */
        private val PADS = mapOf(
            PLATES[0] to mapOf(true to listOf(3 to 4, 3 to 5), false to listOf(3 to 10, 3 to 11)),
            PLATES[1] to mapOf(true to listOf(4 to 12, 5 to 12), false to listOf(10 to 12, 11 to 12)),
        )
        private val TURNS_BY = arrayOf(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)
        private val DX = intArrayOf(0, 1, 0, -1)
        private val DY = intArrayOf(1, 0, -1, 0)

        /** A tile of a 16-tile block turned [r] quarters clockwise, as the server turns a chunk (RegionChunk.rotate). */
        fun turn(x: Int, y: Int, r: Int): Pair<Int, Int> = when (r) { 0 -> x to y; 1 -> y to 15 - x; 2 -> 15 - x to 15 - y; else -> 15 - y to x }

        /** Whether an edge tile of a laid block is shut: on an edge with no opening, or outside an opening's middle six. */
        fun shut(x: Int, y: Int, opens: Set<Int>): Boolean {
            fun edge(d: Int, along: Int) = d !in opens || along !in 5..10
            return (y == 15 && edge(0, x)) || (x == 15 && edge(1, y)) || (y == 0 && edge(2, x)) || (x == 0 && edge(3, y))
        }

        private fun dir(from: Pair<Int, Int>, to: Pair<Int, Int>): Int = (0..3).first { from.first + DX[it] == to.first && from.second + DY[it] == to.second }

        /** A walk over the four-by-four grid that never crosses itself: the rope's room, [BETWEEN] rooms, the pads' room. */
        fun layout(rng: Random): List<Pair<Int, Int>> {
            val length = 2 + BETWEEN.first + rng.nextInt(BETWEEN.last - BETWEEN.first + 1)
            while (true) {
                val p = arrayListOf(rng.nextInt(4) to rng.nextInt(4))
                while (p.size < length) {
                    val (x, y) = p.last()
                    val next = (0..3).map { x + DX[it] to y + DY[it] }.filter { (a, b) -> a in 0..3 && b in 0..3 && (a to b) !in p }
                    if (next.isEmpty()) break
                    p += next[rng.nextInt(next.size)]
                }
                if (p.size == length) return p
            }
        }
    }
}
