package content

import TestUtils
import content.data.Quests
import content.quest.grandtree.GrandTreeListeners
import content.quest.grandtree.TheGrandTree
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Grand Tree: the Daconia rock under the root King Narnode names. */
class GrandTreeTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(TheGrandTree())
            GrandTreeListeners().defineListeners()
        }
    }

    @Test
    fun the_rock_is_under_each_root_the_king_can_name() {
        // two of the five roots are object 32320, not 32319: the king's answer 1 or 5 names one of them
        for ((answer, root) in listOf(1 to Scenery(32320, Location.create(2467, 9896, 0)), 5 to Scenery(32320, Location.create(2473, 9897, 0)), 2 to Scenery(32319, Location.create(2468, 9890, 0)))) {
            TestUtils.getMockPlayer("gt-root-$answer").use { p ->
                p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_GRAND_TREE), 99)
                p.setAttribute("/save:treegnome:rock", answer)
                p.location = root.location.transform(1, 0, 0)
                InteractionListeners.run(root.id, IntType.SCENERY, "search", p, root)
                TestUtils.advanceTicks(3, false)
                assertTrue(p.inventory.contains(Items.DACONIA_ROCK_793, 1), "answer $answer, root ${root.id} at ${root.location}")
            }
        }
    }
}
