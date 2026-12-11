package content

import TestUtils
import content.data.Quests
import content.quest.thetouristrap.MaleSlaveDialogue
import content.quest.thetouristrap.TouristTrap
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.link.quest.QuestRepository
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The Tourist Trap: the freed slave still trades his clothes after the mine guard has moved the quest on. */
class TouristTrapSlaveTest {
    companion object { init {
        TestUtils.preTestSetup()
        QuestRepository.register(TouristTrap())
    } }

    @Test fun the_slave_trades_after_the_guard_asks_for_his_pineapple() {
        TestUtils.getMockPlayer("tt-slave").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_TOURIST_TRAP), 50)
            TouristTrap.DESERT_CLOTHES.forEach { p.equipment.add(it, true, false) }
            val d = MaleSlaveDialogue(p)
            d.open(NPC(825))       // "Do you want to trade clothes now?"
            d.handle(0, 0)         // "Yes, I'll trade."
            d.handle(0, 0)         // the slave undresses
            d.handle(0, 0)         // the robe
            d.handle(0, 0)         // the shirt
            d.handle(0, 0)         // the boots
            d.handle(0, 0)         // the swap
            assertTrue(TouristTrap.hasSlaveClothes(p))
        }
    }
}
