package tests

import TestUtils
import core.game.component.Component
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Quest rewards and lamps give their listed XP; everything else gets the world-wide multiplier. */
class QuestXpTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun questAndLampXpIsAsListed() {
        val old = core.ServerConstants.XP_MULTIPLIER
        core.ServerConstants.XP_MULTIPLIER = 25.0
        try {
            TestUtils.getMockPlayer("questxp").use { p ->
                p.skills.addExperience(Skills.ATTACK, 100.0)
                assertEquals(2_500.0, p.skills.getExperience(Skills.ATTACK), 0.01)
                p.interfaceManager.open(Component(277)) // the quest-complete scroll
                p.skills.addExperience(Skills.STRENGTH, 13_750.0)
                assertEquals(13_750.0, p.skills.getExperience(Skills.STRENGTH), 0.01)
                p.interfaceManager.close()
                p.interfaceManager.open(Component(134)) // a lamp's skill choice
                p.skills.addExperience(Skills.DEFENCE, 10_000.0)
                assertEquals(10_000.0, p.skills.getExperience(Skills.DEFENCE), 0.01)
            }
        } finally { core.ServerConstants.XP_MULTIPLIER = old }
    }
}
