package content

import TestUtils
import content.area.lumbridge.HarlanDialogue
import core.game.node.entity.npc.NPC
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Harlan, Lumbridge's melee tutor, hands out whichever half of the training sword and shield a player lacks. */
class HarlanTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun eitherHalfOfTheTrainingSetCanBeReplaced() {
        for ((held, given) in mapOf(Items.TRAINING_SHIELD_9704 to Items.TRAINING_SWORD_9703, Items.TRAINING_SWORD_9703 to Items.TRAINING_SHIELD_9704)) {
            TestUtils.getMockPlayer("harlan-$held").use { p ->
                p.inventory.add(Item(held))
                val talk = HarlanDialogue(p)
                talk.open(NPC(705, p.location))
                talk.stage = 15
                repeat(3) { talk.handle(0, 1) } // asks for both, hears which half is owned, takes the other
                assertEquals(1, p.inventory.getAmount(given), "given $given with $held in the pack")
                assertEquals(1, p.inventory.getAmount(held))
            }
        }
    }
}
