package content.skill.agility

import TestUtils
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/** The Barbarian Outpost course: its lap bonus comes on the last of the three crumbling walls (flags 4, 5 and 6). */
class BarbarianOutpostLapTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun theLapBonusComesOnTheLastWall() {
        TestUtils.getMockPlayer("barbarianlap").use { p ->
            BarbarianOutpostCourse().getCourse(p)
            for (i in 0..5) AgilityHandler.setObstacleFlag(p, i)
            Assertions.assertEquals(0.0, p.skills.getExperience(Skills.AGILITY), "a lap bonus before the last wall")
            AgilityHandler.setObstacleFlag(p, 6)
            Assertions.assertTrue(p.skills.getExperience(Skills.AGILITY) > 0.0, "no lap bonus on the last wall")
        }
    }
}
