package content

import TestUtils
import content.data.Quests
import content.quest.thefremenniktrials.FremennikTrials
import content.area.waterbirth.Bardur
import core.api.inInventory
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Bardur: a cooked shark for a Fremennik blade, shield or helm, from a Fremennik only; nothing else is taken. */
class BardurTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (QuestRepository.getQuests()[Quests.THE_FREMENNIK_TRIALS] == null) QuestRepository.register(FremennikTrials())
        }
    }

    @Test fun aSharkForAPieceFromAFremennikOnly() {
        val p = TestUtils.getMockPlayer("bardur-trade")
        p.inventory.add(Item(Items.FREMENNIK_HELM_3748), Item(Items.BRONZE_SWORD_1277))
        assertFalse(Bardur.trade(p, Items.FREMENNIK_HELM_3748)) // an outerlander
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_FREMENNIK_TRIALS), 100)
        assertFalse(Bardur.trade(p, Items.BRONZE_SWORD_1277))
        assertTrue(Bardur.trade(p, Items.FREMENNIK_HELM_3748))
        assertTrue(inInventory(p, Items.SHARK_385))
        assertFalse(inInventory(p, Items.FREMENNIK_HELM_3748))
    }
}
