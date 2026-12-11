package content

import TestUtils
import content.quest.zogreflesheaters.SithikIntsDialogue
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Zogre Flesh Eaters: sketching Sithik takes the papyrus only when the portrait is made. */
class ZogreFleshEatersTest {
    companion object { init {
        TestUtils.preTestSetup()
        SithikIntsDialogue().defineListeners()
    } }

    private fun sketch(name: String, stages: Int): Pair<Int, Int> {
        TestUtils.getMockPlayer(name).use { p ->
            p.location = Location(3222, 3218, 0)
            p.inventory.add(Item(Items.PAPYRUS_970), Item(Items.CHARCOAL_973))
            InteractionListeners.run(p.inventory.getItem(Item(Items.PAPYRUS_970)), Scenery(6888, Location(3223, 3218, 0)), IntType.SCENERY, p)
            TestUtils.advanceTicks(3, false)
            repeat(stages) { p.dialogueInterpreter.handle(0, 1) }
            p.dialogueInterpreter.close()
            return p.inventory.getAmount(Items.PAPYRUS_970) to p.inventory.getAmount(Items.SITHIK_PORTRAIT_4814) + p.inventory.getAmount(Items.SITHIK_PORTRAIT_4815)
        }
    }

    @Test fun leaving_the_sketch_early_keeps_the_papyrus() {
        assertEquals(1 to 0, sketch("zogre-early", 0))
    }

    @Test fun finishing_the_sketch_trades_the_papyrus_for_a_portrait() {
        assertEquals(0 to 1, sketch("zogre-done", 2))
    }
}
