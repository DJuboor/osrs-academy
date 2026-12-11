package core.game.node.entity.combat

import TestUtils
import content.item.QuickSmashSpecialHandler
import core.game.node.entity.npc.NPC
import core.game.world.GameWorld
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

class QuickSmashTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** The granite maul's special at a target that takes no hits this tick (one just teleported in)
     *  threw a NullPointerException out of the combat pulse, as the hit it landed was none. */
    @Test fun theMaulsSpecialAtATargetThatTakesNoHitsSwingsForNothing() {
        TestUtils.getMockPlayer("quicksmash").use { p ->
            val npc = NPC.create(1, p.location.transform(1, 0, 0)).also { it.init() }
            try {
                npc.impactHandler.disabledTicks = GameWorld.ticks + 10
                p.settings.specialEnergy = 100
                p.settings.setSpecialToggled(true)
                Assertions.assertEquals(1, QuickSmashSpecialHandler().swing(p, npc, null))
            } finally {
                npc.clear()
            }
        }
    }
}
