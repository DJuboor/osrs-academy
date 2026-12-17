package content

import TestUtils
import content.data.Quests
import content.quest.whatliesbelow.OutlawNPC
import content.quest.whatliesbelow.WhatLiesBelow
import core.game.activity.ActivityManager
import core.game.global.action.PickupHandler
import core.game.node.item.GroundItemManager
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/** What Lies Below: the outlaws' papers, and the library cutscene where Surok's spell turns King Roald. */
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

    /** An outlaw leaves one paper, his killer's: his drop table's. */
    @Test
    fun an_outlaw_leaves_one_paper_his_killers() {
        TestUtils.getMockPlayer("wlb-killer").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.WHAT_LIES_BELOW), 10)
            val at = Location.create(3115, 3475, 0)
            p.location = at
            p.inventory.clear()
            OutlawNPC(5842, at).also { it.init(); it.isRespawn = false }.finalizeDeath(p)
            val papers = GroundItemManager.getItems().filter { it.id == WhatLiesBelow.RATS_PAPER.id && it.location == at }
            assertEquals(listOf(true), papers.map { it.droppedBy(p) })
            PickupHandler.take(p, papers.single())
            assertEquals(1, p.inventory.getAmount(WhatLiesBelow.RATS_PAPER))
        }
    }
}
