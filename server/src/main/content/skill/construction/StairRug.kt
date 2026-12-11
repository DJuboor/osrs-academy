package content.skill.construction

import content.skill.construction.BuildHotspot
import content.skill.construction.HouseManager
import core.game.node.scenery.SceneryBuilder

/**
 * A hall's rug and its stairs, as OSRS has them: both can be built (OSRS's rug space has a with-staircase look), and
 * where the stairs go down to the dungeon the rug's middle under them is left dark ([HOLE], a black floor tile) so the
 * way down shows. The stairs stand on the hall's middle 2x2 tiles, the rug centre's four middle pieces, the same four
 * whichever way the room is turned.
 */
object StairRug {
    /** The dark floor tile (cache-edit's POH_LOCS). */
    const val HOLE = 44150

    private val RUGS = setOf(BuildHotspot.HALL_RUG, BuildHotspot.Q_HALL_RUG)

    /** Whether the ground-floor room at [x], [y] has stairs that lead down: built, over a dungeon room with its own. */
    @JvmStatic fun leadsDown(house: HouseManager, x: Int, y: Int): Boolean {
        val stairs = house.rooms[0][x][y]?.stairs ?: return false
        val below = house.rooms[3][x][y]?.stairs ?: return false
        return stairs.decorationIndex > -1 && below.decorationIndex > -1
    }

    /** Every ground-floor hall's rug middle set to what it should show now: the dark tile, the rug, or its space. */
    @JvmStatic fun apply(house: HouseManager) {
        val region = house.houseRegion ?: return
        val style = house.style
        for (x in 0 until 8) for (y in 0 until 8) {
            val room = house.rooms[0][x][y] ?: continue
            val rug = room.hotspots.firstOrNull { it.hotspot in RUGS } ?: continue
            val chunk = region.chunks[x][y][0] ?: continue
            val built = rug.decorationIndex in rug.hotspot.decorations.indices
            val rugId = if (built) rug.hotspot.decorations[rug.decorationIndex].getObjectId(style) else -1
            val spaceId = rug.hotspot.getObjectId(style)
            val hole = built && leadsDown(house, x, y)
            for (cx in 3..4) for (cy in 3..4) {
                val o = chunk.getObjects(cx, cy).filterNotNull().firstOrNull { it.id == HOLE || it.id == rugId || it.id == spaceId } ?: continue
                val want = when {
                    hole -> HOLE
                    built -> rugId
                    house.isBuildingMode -> spaceId
                    else -> -1
                }
                if (o.id == want) continue
                if (want == -1) SceneryBuilder.remove(o) else SceneryBuilder.replace(o, o.transform(want))
            }
        }
    }
}
