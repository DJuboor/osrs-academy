package content

import TestUtils
import content.skill.fishing.Fish
import content.skill.fishing.FishingOption
import core.ServerConstants
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A spot with two fish tries the higher-level one first, as the source game did: a high success dial (Express)
 *  that makes the lower fish certain must not hide the higher one (salmon at a lure spot). */
class FishingRollTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun aHighLevelLureCatchesSalmonUnderAHighSuccessDial() {
        val p = TestUtils.getMockPlayer("salmon-roll")
        p.skills.setStaticLevel(Skills.FISHING, 99); p.skills.setLevel(Skills.FISHING, 99)
        val dial = ServerConstants.SKILL_SUCCESS_MULTIPLIER
        try {
            ServerConstants.SKILL_SUCCESS_MULTIPLIER = 3.0
            val caught = (1..2_000).mapNotNull { FishingOption.LURE.rollFish(p) }
            assertTrue(caught.count { it == Fish.SALMON } > caught.size / 2, "salmon first at 99: ${caught.groupingBy { it }.eachCount()}")
        } finally {
            ServerConstants.SKILL_SUCCESS_MULTIPLIER = dial
            p.close()
        }
    }
}
