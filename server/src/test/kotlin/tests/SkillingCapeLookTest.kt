package tests

import TestUtils
import core.cache.def.impl.ItemDefinition
import content.skill.SkillingItems
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The Skilling master's cape's own models and colours (server/tools/cache Edits.kt). The cache must hold Edits.kt (`just cache-edit`). */
class SkillingCapeLookTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun recolours(id: Int): Map<Int, Int> {
        val def = ItemDefinition.forId(id)
        return def.originalModelColors.indices.associate { (def.originalModelColors[it].toInt() and 0xffff) to (def.modifiedModelColors[it].toInt() and 0xffff) }
    }

    private val earthBrown = listOf(0, 6579, 6699, 8598, 54503).associateWith { 5538 } + mapOf(28 to 5531, 49 to 5531) +
        listOf(6819, 24088, 54183, 57280).associateWith { 21162 } + listOf(37, 25114, 25238).associateWith { 21153 } +
        mapOf(9016 to 10054, 9004 to 9010, 6820 to 7982, 2 to 5512)

    @Test fun capeWearsItsOwnModelsInEarthBrownAndLeafGreen() {
        for (id in listOf(SkillingItems.CAPE, SkillingItems.CAPE_TRIMMED)) {
            val def = ItemDefinition.forId(id)
            // the server's decoder names opcode 25 (the client's female worn model) maleWornModelId2
            assertEquals(listOf(45713, 45714, 45715), listOf(def.interfaceModelId, def.maleWornModelId1, def.maleWornModelId2))
        }
        assertEquals(earthBrown, recolours(SkillingItems.CAPE))
        assertEquals(earthBrown + mapOf(57280 to 9015, 37 to 9005, 25114 to 9015, 25238 to 9015), recolours(SkillingItems.CAPE_TRIMMED))
    }
}
