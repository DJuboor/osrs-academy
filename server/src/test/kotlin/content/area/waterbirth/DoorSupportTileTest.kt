package content.area.waterbirth

import TestUtils
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The three door supports before the Kings' ladder stand on tiles a player walks over once they fall: no map door holds
 *  those tiles, on the first load or after the region sleeps and loads again. */
class DoorSupportTileTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val supports = listOf(Location(2545, 10145, 0), Location(2543, 10143, 0), Location(2545, 10141, 0))

    private fun assertOpen(when_: String) = supports.forEach { t ->
        val o = RegionManager.getObject(t)
        assertNull(o, "$when_: ${o?.name} ${o?.id} (type ${o?.type}, rotation ${o?.rotation}) still stands on $t")
        assertFalse(RegionManager.isClipped(t), "$when_: $t is clipped (${Integer.toHexString(RegionManager.getClippingFlag(t))})")
    }

    @Test fun the_supports_tiles_hold_no_door_after_the_region_reloads() {
        assertOpen("first load")
        val region = RegionManager.forId(supports[0].regionId)
        region.flagInactive(true)
        Region.load(region)
        assertOpen("after a reload")
    }
}
