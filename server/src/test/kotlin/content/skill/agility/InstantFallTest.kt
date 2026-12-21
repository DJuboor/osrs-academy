package content.skill.agility

import TestUtils
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A fail with no animation (the Barbarian and Wilderness rope swings' miss) drops the player into the pit, hurt, at once. */
class InstantFallTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun aMissedRopeSwingFallsIntoThePit() {
        TestUtils.getMockPlayer("ropefall").use { p ->
            p.location = Location.create(2551, 3554, 0)
            val pit = Location.create(2549, 9951, 0)
            val before = p.skills.lifepoints
            AgilityHandler.fail(p, 0, pit, null, 3, "You slip and fall to the pit below.")
            TestUtils.advanceTicks(3, false)
            assertEquals(pit, p.location, "where the miss lands")
            assertTrue(p.skills.lifepoints < before, "the fall hurts")
        }
    }

    /** The rope swings' miss chance is the OSRS wiki's chart: Barbarian 200-280/256 (none from 70), Wilderness 200-250/256 (2% at 99). */
    @Test fun ropeSwingsMissAsOften() {
        TestUtils.getMockPlayer("ropechance").use { p ->
            fun at(level: Int) { p.skills.setStaticLevel(Skills.AGILITY, level); p.skills.setLevel(Skills.AGILITY, level) }
            fun misses(high: Double) = (1..4000).count { AgilityCourse.ropeSwingFails(p, high) } / 4000.0
            at(70); assertEquals(0.0, misses(280.0), "Barbarian at 70")
            at(35); assertTrue(misses(280.0) in 0.07..0.14, "Barbarian at 35, about 11%")
            at(99); assertTrue(misses(250.0) in 0.005..0.04, "Wilderness at 99, about 2%")
            at(52); assertTrue(misses(250.0) in 0.08..0.15, "Wilderness at 52, about 11%")
        }
    }
}
