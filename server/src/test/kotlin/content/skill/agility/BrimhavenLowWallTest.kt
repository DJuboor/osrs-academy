package content.skill.agility

import TestUtils
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The Brimhaven arena's low walls are climbed along their length only: from an end to the other end, and from nowhere else. */
class BrimhavenLowWallTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun wall(x: Int, y: Int) = RegionManager.getObject(Location.create(x, y, 3)) ?: error("no low wall at $x, $y")

    @Test fun aLowWallsEndsLieAlongIt() {
        // one lying west to east, one south to north
        assertEquals(listOf(Location.create(2776, 9590, 3), Location.create(2779, 9590, 3)), BrimhavenCourse.lowWallEnds(wall(2777, 9590)).toList())
        assertEquals(listOf(Location.create(2783, 9561, 3), Location.create(2783, 9564, 3)), BrimhavenCourse.lowWallEnds(wall(2783, 9562)).toList())
    }

    @Test fun aClimbFromOnTheWallGoesNowhere() {
        TestUtils.getMockPlayer("lowwall-on").use { p ->
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.AGILITY, 99); p.skills.setLevel(core.game.node.entity.skill.Skills.AGILITY, 99)
            val w = wall(2777, 9590)
            p.location = w.location // on the wall's own tile: the climb once went three tiles north from here, off the platforms
            BrimhavenCourse().handle(p, w, "climb-over")
            TestUtils.advanceTicks(8, false)
            assertEquals(w.location, p.location, "a climb from on the wall")
        }
    }

    @Test fun aClickWalksToTheNearerEnd() {
        TestUtils.getMockPlayer("lowwall-walk").use { p ->
            val w = wall(2777, 9590)
            p.location = Location.create(2780, 9590, 3)
            assertEquals(Location.create(2779, 9590, 3), BrimhavenCourse().getDestination(p, w))
            p.location = Location.create(2775, 9590, 3)
            assertEquals(Location.create(2776, 9590, 3), BrimhavenCourse().getDestination(p, w))
        }
    }
}
