package tests

import TestUtils
import core.cache.def.impl.SceneryDefinition
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The older ore rocks everywhere (server/tools/cache Edits.kt's LOC_LOOKS). The cache must hold Edits.kt (`just cache-edit`). */
class OldRocksTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun alKharidsCopperRockLooksLikeYanillesAndStillMines() {
        // Al Kharid's copper (11936) and its depleted rock (11552) as west of Yanille's (2090, 450)
        for ((newer, older) in listOf(11936 to 2090, 11552 to 450)) {
            val def = SceneryDefinition.forId(newer)
            val old = SceneryDefinition.forId(older)
            assertArrayEquals(old.modelIds, def.modelIds, "loc $newer's models")
            assertArrayEquals(old.originalColors, def.originalColors, "loc $newer's colours")
            assertArrayEquals(old.modifiedColors, def.modifiedColors, "loc $newer's colours")
        }
        assertEquals(listOf("Mine", "Prospect", "hidden", null, null), SceneryDefinition.forId(11936).options.toList()) // 530 rocks carry a hidden third option
    }

    @Test fun tutorialIslandsRocksLookOldLikeTheirDepletedRock() {
        // Tutorial Island's copper and tin (3042, 3043) as Yanille's (2090, 2094); both deplete to 11552, already 450's look
        for ((tutorial, older) in listOf(3042 to 2090, 3043 to 2094)) {
            assertArrayEquals(SceneryDefinition.forId(older).modelIds, SceneryDefinition.forId(tutorial).modelIds, "loc $tutorial's models")
            assertArrayEquals(SceneryDefinition.forId(older).modifiedColors, SceneryDefinition.forId(tutorial).modifiedColors, "loc $tutorial's colours")
        }
    }
}
