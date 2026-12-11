package content.skill.construction

import content.skill.construction.HouseManager
import core.game.world.map.build.ChunkFlags
import core.game.world.map.Region

/**
 * No walking outside the house's rooms, on any floor or in the dungeon, building mode or not: every tile of a room
 * space with no room (or only a roof) is solid. In building mode the empty spaces were open ground (the ground floor's
 * grass, the dungeon's unfilled void), so the owner could walk round the outside of his rooms.
 */
object HouseBounds {
    @JvmStatic fun apply(house: HouseManager) {
        house.houseRegion?.let { for (z in 0 until 3) seal(it, z) { x, y -> house.hasRoomAt(z, x, y) } }
        house.dungeonRegion?.let { seal(it, 0) { x, y -> house.hasRoomAt(3, x, y) } }
    }

    private fun seal(region: Region, z: Int, room: (Int, Int) -> Boolean) {
        val base = region.baseLocation
        for (cx in 0 until 8) for (cy in 0 until 8) {
            if (room(cx, cy)) continue
            val flags = ChunkFlags(base.x + cx * 8, base.y + cy * 8, z)
            for (x in 0 until 8) for (y in 0 until 8) flags.flagSolidTile(x, y)
        }
    }
}
