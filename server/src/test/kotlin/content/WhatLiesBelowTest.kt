package content

import TestUtils
import content.data.Quests
import content.quest.whatliesbelow.WhatLiesBelow
import core.game.activity.ActivityManager
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/** What Lies Below: the library cutscene where Surok's spell turns King Roald. */
class WhatLiesBelowTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (ActivityManager.getActivity("What Lies below") == null) WhatLiesBelow().newInstance(null)
        }
    }

    @Test
    fun the_king_fights_once_the_spell_takes_him_whatever_closed_surok_s_lines() {
        TestUtils.getMockPlayer("wlb-king").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.WHAT_LIES_BELOW), 70)
            p.inventory.add(WhatLiesBelow.BEACON_RING)
            ActivityManager.start(p, "What Lies below", false)
            p.dialogueInterpreter.close() // a click elsewhere before the spell
            TestUtils.advanceTicks(25, false)
            assertFalse(p.locks.isMovementLocked, "the player is free to fight the king")
            assertFalse(p.locks.isInteractionLocked)
        }
    }
}
