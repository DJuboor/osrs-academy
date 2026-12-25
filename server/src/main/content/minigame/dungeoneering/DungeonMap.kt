package content.minigame.dungeoneering

import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionChunk
import core.game.world.map.RegionManager
import core.game.world.map.build.ChunkFlags
import core.game.world.map.build.DynamicRegion
import core.game.world.map.build.LandscapeParser

/**
 * A floor in the world: each layout room is its template's 16 x 16 tiles, turned, at cell (x, y) of the layout, 16 tiles
 * a cell from [base]. A room is built when the party first opens a door into it ([open]); until then its cell is void,
 * as the game showed only the rooms found. Two by two regions whatever the floor's size, so a path searched in it reads
 * only this floor's void past its rooms (as Stealing Creation's arena).
 */
class DungeonMap(val layout: DungeonLayout, val plan: Map<Int, Placed>, val regions: List<DynamicRegion>, val base: Location) {
    /** The rooms built so far. */
    val opened = HashSet<Int>()

    /**
     * Builds [room], if not yet built: its two by two chunks each take their template chunk turned the room's way
     * ([DungeonPlan.turnChunk]), so the client draws them as the server holds them; its scenery and the template's
     * floor and blocked tiles are placed here turned the same way, since the engine's chunk copy reads clipping from the chunk at
     * the same place in the template and drops the map's blocked tiles. The template's plane 1 goes too ([PLANES]).
     * Returns false if it was built already.
     */
    fun open(room: Int): Boolean {
        if (!opened.add(room)) return false
        val placed = plan.getValue(room)
        val t = placed.template
        for (i in 0..1) for (j in 0..1) {
            val (di, dj) = DungeonPlan.turnChunk(i, j, placed.turns)
            val cx = layout.x(room) * 2 + di; val cy = layout.y(room) * 2 + dj
            val r = regions[(cx / 8) * SPAN + cy / 8]
            for (z in 0 until PLANES) {
                val chunk = RegionChunk(Location.create(t.x + i * 8, t.y + j * 8, z), placed.turns)
                r.chunks[cx % 8][cy % 8][z] = chunk
                chunk.currentBase = r.baseLocation.transform((cx % 8) shl 3, (cy % 8) shl 3, z)
                chunk.resetClippingFlags()
            }
        }
        place(this, room, placed)
        return true
    }
    /** Where tile ([x], [y]) of [room]'s template (0-15 each way, the template unturned) stands on this floor. */
    fun tile(room: Int, x: Int, y: Int, plane: Int = 0): Location {
        val (tx, ty) = DungeonPlan.turnTile(x, y, plan.getValue(room).turns)
        return base.transform(layout.x(room) * ROOM + tx, layout.y(room) * ROOM + ty, plane)
    }

    /** The room [l] stands in, or null off this floor's rooms. */
    fun roomAt(l: Location): Int? {
        val dx = l.x - base.x; val dy = l.y - base.y
        if (dx < 0 || dy < 0) return null
        val cx = dx / ROOM; val cy = dy / ROOM
        if (cx >= layout.width || cy >= layout.height) return null
        return layout.at(cx, cy).takeIf { it in plan }
    }

    /** [room]'s south-west tile. */
    fun roomBase(room: Int): Location = base.transform(layout.x(room) * ROOM, layout.y(room) * ROOM, 0)

    companion object {
        const val ROOM = 16

        const val SPAN = 2

        /**
         * The planes a template uses. Plane 1 holds the black outside of the room's outer walls (601's 50575 and 50576, drawn
         * with plane 0), without which one looks through the back of a wall into the room; also the tops of some
         * pillars and arches, and the raised floor in two boss rooms (the Divine Skinweaver's dais and the Rammernaut's
         * arena), which the client lifts whoever is on it to. Everyone is still on plane 0.
         */
        const val PLANES = 2

        /** Reserves a floor's regions for [plan], every room still unbuilt. */
        fun build(layout: DungeonLayout, plan: Map<Int, Placed>): DungeonMap {
            val borders = DynamicRegion.reserveArea(SPAN * 8, SPAN * 8)
            val regions = ArrayList<DynamicRegion>()
            for (rx in 0 until SPAN) for (ry in 0 until SPAN) {
                val r = DynamicRegion(-1, (borders.southWestX shr 6) + rx, (borders.southWestY shr 6) + ry)
                r.borders = borders
                RegionManager.addRegion(r.id, r)
                Region.load(r)
                regions.add(r)
            }
            regions[0].link(*regions.drop(1).toTypedArray())
            return DungeonMap(layout, plan, regions, Location.create(borders.southWestX, borders.southWestY, 0))
        }

        private fun place(map: DungeonMap, room: Int, placed: Placed) {
            val t = placed.template
            val src = RegionManager.forId(((t.x shr 6) shl 8) or (t.y shr 6))
            Region.load(src, true)
            for (i in 0..1) for (j in 0..1) {
                val from = src.chunks[((t.x and 63) shr 3) + i][((t.y and 63) shr 3) + j][0]
                for (x in 0 until 8) for (y in 0 until 8) {
                    val rx = i * 8 + x; val ry = j * 8 + y
                    val solid = from.flags.getFlag(x, y) and ChunkFlags.SOLID_TILE != 0
                    val (here, hx, hy) = at(map.tile(room, rx, ry))
                    if (solid) here.flags.flagSolidTile(hx, hy)
                    // the floor too: without it the engine takes the tile for one with nothing under it, as a table's (a drop is
                    // reached for from beside it, and no tile is free)
                    if (from.flags.landscape[x][y]) here.flags.landscape[hx][hy] = true
                    for (o in from.getStatObjects(x, y)) {
                        if (o == null) continue
                        val turned = (o.rotation and 1) == 1
                        val sx = if (turned) o.definition.sizeY else o.definition.sizeX
                        val sy = if (turned) o.definition.sizeX else o.definition.sizeY
                        val (px, py) = turnSized(rx, ry, sx, sy, placed.turns)
                        val l = map.roomBase(room).transform(px, py, 0)
                        val (c, ox, oy) = at(l)
                        LandscapeParser.flagScenery(c, ox, oy, Scenery(o.id, l, o.type, (o.rotation + placed.turns) and 3), true, true)
                    }
                }
            }
        }

        /** Where an object of [sx] x [sy] tiles at room tile ([x], [y]) has its south-west tile once the room is turned. */
        fun turnSized(x: Int, y: Int, sx: Int, sy: Int, turns: Int): Pair<Int, Int> = when (turns and 3) {
            1 -> y to ROOM - x - sx
            2 -> ROOM - x - sx to ROOM - y - sy
            3 -> ROOM - y - sy to x
            else -> x to y
        }

        private fun at(l: Location): Triple<RegionChunk, Int, Int> = Triple(RegionManager.getRegionChunk(l), l.chunkOffsetX, l.chunkOffsetY)
    }
}
