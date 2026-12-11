package content

import TestUtils
import core.game.activity.ActivityManager
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Dragon Slayer: the voyage to Crandor. */
class DragonSlayerTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (ActivityManager.getActivity("Dragon Slayer") == null) ActivityManager.register(content.quest.dragonslayer.DragonSlayerCutscene())
        }
    }

    @Test
    fun the_voyage_holds_the_player_in_place_while_ned_talks() {
        TestUtils.getMockPlayer("ds-voyage").use { p ->
            ActivityManager.start(p, "Dragon Slayer", false)
            TestUtils.advanceTicks(6, false)
            assertTrue(p.getAttribute<Any?>("cutscene:original-loc", null) != null)
            // a walk asked mid-voyage closed Ned's lines and the scene never reached the crash on Crandor
            assertTrue(p.locks.isMovementLocked)
        }
    }
}
