package content

import TestUtils
import content.data.Quests
import content.quest.deserttreasure.RasoloDialogueFile
import core.game.node.entity.npc.NPC
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Desert Treasure: Rasolo and the ring of visibility. */
class DesertTreasureTest {
    companion object { init { TestUtils.preTestSetup() } }

    // a finished quest with no cross errand on record got the errand again, and no ring
    @Test
    fun rasolo_replaces_the_ring_after_the_quest() {
        TestUtils.getMockPlayer("dt-ring").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DESERT_TREASURE), 100)
            core.api.openDialogue(p, RasoloDialogueFile(), NPC(NPCs.RASOLO_1972, p.location))
            p.dialogueInterpreter.handle(0, 0) // his thanks, then the menu: "I lost that ring you gave me..." is its third
            p.dialogueInterpreter.handle(0, 4)
            repeat(3) { p.dialogueInterpreter.dialogue?.let { _ -> p.dialogueInterpreter.handle(0, 0) } }
            assertTrue(p.inventory.contains(Items.RING_OF_VISIBILITY_4657, 1))
        }
    }
}
