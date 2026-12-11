package content

import TestUtils
import content.area.wilderness.LavaMazeFishing
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Lava Maze's scenery spots: an oily rod, fishing bait and 53 Fishing, as at any lava eel spot. */
class LavaMazeFishingTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun theSpotNeedsTheRodTheBaitAndTheLevel() {
        val p = TestUtils.getMockPlayer("lava-eels")
        p.skills.setStaticLevel(Skills.FISHING, 53); p.skills.setLevel(Skills.FISHING, 53)
        assertFalse(LavaMazeFishing.ready(p, false))
        p.inventory.add(Item(Items.OILY_FISHING_ROD_1585))
        assertFalse(LavaMazeFishing.ready(p, false))
        p.inventory.add(Item(Items.FISHING_BAIT_313, 10))
        assertTrue(LavaMazeFishing.ready(p, false))
        p.skills.setStaticLevel(Skills.FISHING, 52); p.skills.setLevel(Skills.FISHING, 52)
        assertFalse(LavaMazeFishing.ready(p, false))
    }
}
