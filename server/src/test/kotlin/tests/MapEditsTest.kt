package tests

import TestUtils
import core.game.world.map.Region
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/** Locs server/tools/cache took out of the map (Edits.kt LOC_REMOVALS, `just cache-edit`). */
class MapEditsTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun yanillesFloatingHutIsGoneAndTheRestOfThatPlaneStays() {
        Region.load(RegionManager.forId(10288))
        for (z in 2..3) for (x in 2611..2618) for (y in 3100..3107)
            Assertions.assertNull(RegionManager.getObject(x, y, z), "loc at $x, $y, $z")
        Assertions.assertEquals(2500, RegionManager.getObject(2596, 3089, 2)?.id, "the Wizards' Guild's plane 2 is still loaded")
    }
}
