package content

import TestUtils
import content.skill.agility.ApeAtollCourse
import content.skill.agility.ApeAtollCourse.Companion.BARS_LANDING
import content.skill.agility.ApeAtollCourse.Companion.LAP_END
import content.skill.agility.ApeAtollCourse.Companion.MONKEY_BARS_EAST
import content.skill.agility.ApeAtollCourse.Companion.ROPE
import content.skill.agility.ApeAtollCourse.Companion.ROPE_END
import content.skill.agility.ApeAtollCourse.Companion.SKULL_SLOPE
import content.skill.agility.ApeAtollCourse.Companion.SLOPE_END
import content.skill.agility.ApeAtollCourse.Companion.STEPPING_STONE
import content.skill.agility.ApeAtollCourse.Companion.STONE_END
import content.skill.agility.ApeAtollCourse.Companion.TREE_DOWN
import content.skill.agility.ApeAtollCourse.Companion.TREE_UP
import content.skill.agility.ApeAtollCourse.Companion.TREE_UP_TOP
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The Ape Atoll agility course: a ninja monkey's obstacles and the lap bonus; humans and other monkeys are refused. */
class ApeAtollAgilityTest {
    companion object {
        init { TestUtils.preTestSetup() }
        val COURSE = ApeAtollCourse()
    }

    private fun xp(p: Player) = p.skills.getExperience(Skills.AGILITY)
    private fun ninja(p: Player, level: Int) {
        p.appearance.transformNPC(1480)
        p.skills.setStaticLevel(Skills.AGILITY, level); p.skills.setLevel(Skills.AGILITY, level)
    }
    /** Clicks [option] on the obstacle from its stand tile and lets the move play out. */
    private fun run(p: Player, id: Int, loc: Location, option: String) {
        val obstacle = Scenery(id, loc)
        p.location = COURSE.getDestination(p, obstacle)!!
        COURSE.handle(p, obstacle, option)
        TestUtils.advanceTicks(14, false)
    }

    @Test
    fun a_ninja_monkey_at_48_climbs_the_tree_for_its_xp() {
        TestUtils.getMockPlayer("ape-tree").use { p ->
            ninja(p, 48)
            val before = xp(p)
            run(p, TREE_UP, Location(2752, 2741, 0), "climb")
            assertEquals(TREE_UP_TOP, p.location)
            assertTrue(xp(p) > before)
        }
    }

    @Test
    fun a_human_and_a_gorilla_are_refused() {
        TestUtils.getMockPlayer("ape-human").use { p ->
            ninja(p, 99)
            for (form in intArrayOf(-1, 1482)) {
                p.appearance.transformNPC(form)
                val before = xp(p)
                run(p, STEPPING_STONE, Location(2754, 2742, 0), "jump-to")
                assertEquals(Location(2755, 2742, 0), p.location)
                assertEquals(before, xp(p))
            }
        }
    }

    @Test
    fun a_full_lap_pays_the_bonus_and_the_climb_down_alone_pays_nothing() {
        TestUtils.getMockPlayer("ape-lap").use { p ->
            ninja(p, 75)   // no slips from 75
            val start = xp(p)
            run(p, TREE_UP, Location(2752, 2741, 0), "climb")
            val perTreeXp = xp(p) - start   // 40 xp at this world's rate
            run(p, STEPPING_STONE, Location(2754, 2742, 0), "jump-to"); assertEquals(STONE_END, p.location)
            run(p, TREE_UP, Location(2752, 2741, 0), "climb"); assertEquals(TREE_UP_TOP, p.location)
            run(p, MONKEY_BARS_EAST, Location(2752, 2741, 2), "swing across"); assertEquals(BARS_LANDING, p.location)
            run(p, SKULL_SLOPE, Location(2746, 2741, 0), "climb-up"); assertEquals(SLOPE_END, p.location)
            run(p, ROPE, Location(2752, 2731, 0), "swing"); assertEquals(ROPE_END, p.location)
            run(p, TREE_DOWN, Location(2757, 2734, 0), "climb-down"); assertEquals(LAP_END, p.location)
            assertEquals(perTreeXp * (40 + 580) / 40, xp(p) - start, 0.5)   // 40 + 40 + 40 + 60 + 100, then 300 for the lap
            val afterLap = xp(p)
            run(p, TREE_DOWN, Location(2757, 2734, 0), "climb-down")
            assertEquals(LAP_END, p.location)
            assertEquals(afterLap, xp(p), 0.001)
        }
    }
}
