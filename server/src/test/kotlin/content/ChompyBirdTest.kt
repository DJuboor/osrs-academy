package content

import TestUtils
import content.data.Quests
import content.quest.chompybird.ChompyBird
import content.quest.chompybird.RantzChompyBirdDialogue
import core.api.getAttribute
import core.game.node.entity.npc.NPC
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** Big Chompy Bird Hunting: the family's ingredients. */
class ChompyBirdTest {
    companion object { init { TestUtils.preTestSetup() } }

    // every click of Rantz's lines drew the three again, so the one he named was not the one he wanted
    @Test
    fun the_ingredients_rantz_names_stay_through_his_lines() {
        TestUtils.getMockPlayer("chompy-ing").use { p ->
            val quest = p.questRepository.getQuest(Quests.BIG_CHOMPY_BIRD_HUNTING)
            p.questRepository.setStageNonmonotonic(quest, 60)
            p.inventory.add(Item(Items.RAW_CHOMPY_2876))
            core.api.openDialogue(p, RantzChompyBirdDialogue(quest), NPC(NPCs.RANTZ_1010, p.location))
            val drawn = getAttribute(p, ChompyBird.ATTR_ING_RANTZ, -1)
            assertNotEquals(-1, drawn)
            repeat(8) {
                p.dialogueInterpreter.dialogue?.let { _ -> p.dialogueInterpreter.handle(0, 0) }
                assertEquals(drawn, getAttribute(p, ChompyBird.ATTR_ING_RANTZ, -1))
            }
        }
    }
}
