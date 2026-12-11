package content.item

import TestUtils
import core.api.EquipmentSlot
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

class EquipmentDegraderTest {
    companion object { init { TestUtils.preTestSetup(); BarrowsEquipmentRegister().newInstance(null) } }

    /** A piece worn without the levels to wear it (a minigame bot's kit) degrades to its next piece, never vanishes. */
    @Test fun aPieceWornWithoutItsLevelsDegradesInPlace() {
        TestUtils.getMockPlayer("degrade-low").use { p ->
            p.skills.setStaticLevel(Skills.DEFENCE, 1)
            p.equipment.replace(Item(Items.DHAROKS_HELM_4716), EquipmentSlot.HEAD.ordinal)
            p.degrader.checkArmourDegrades(p)
            assertEquals(Items.DHAROKS_HELM_100_4880, p.equipment.get(EquipmentSlot.HEAD.ordinal)?.id)
        }
    }
}
