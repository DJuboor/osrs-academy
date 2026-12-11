package content.poh

import TestUtils
import com.moandjiezana.toml.Toml
import content.skill.construction.Decoration
import content.skill.construction.WorkbenchListeners
import core.game.system.config.ServerConfigParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.scaling.Preset
import platform.scaling.Scaling

/** With free_construction on, a workbench flatpack still takes its materials;
 *  free flatpacks sold to the GE bots were a coin fountain. */
class FreeFlatpackTest {
    init { TestUtils.preTestSetup() }

    @Test fun aFlatpackTakesItsMaterialsEvenWithFreeConstruction() {
        try {
            Preset.apply(Toml().read("[world]\npreset = \"express\""))
            assertTrue(Scaling.freeConstruction, "express builds for free")
            val deco = Decoration.values().first { it.flatpackItemID != -1 && it.items.isNotEmpty() }
            TestUtils.getMockPlayer("flatpackfree").use { p ->
                p.details.rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER  // admins build flatpacks free
                WorkbenchListeners.produceFlatpack(p, deco)
                assertEquals(0, p.inventory.getAmount(deco.flatpackItemID), "a flatpack came out of nothing")
                deco.items.forEach { p.inventory.add(it) }
                WorkbenchListeners.produceFlatpack(p, deco)
                assertEquals(1, p.inventory.getAmount(deco.flatpackItemID), "the materials made no flatpack")
            }
        } finally { Preset.apply(ServerConfigParser.tomlData!!) }
    }
}
