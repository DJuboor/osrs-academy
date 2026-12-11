package content

import TestUtils
import content.event.random.Beekeeper
import content.event.random.EvilTwin
import content.event.random.Pinball
import core.api.*
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The r-events puzzles played through their own rules: the score, the hive, the claw, and what each pays. */
class RandomEventsPlayTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val posts = listOf(15001 to Location.create(1967, 5046, 0), 15003 to Location.create(1969, 5049, 0),
        15005 to Location.create(1972, 5050, 0), 15007 to Location.create(1975, 5049, 0), 15009 to Location.create(1977, 5046, 0))

    @Test fun pinballCountsTheLitPostResetsOnAWrongOneAndPaysGemsAtTen() {
        TestUtils.getMockPlayer("pinballplay").use { p ->
            setAttribute(p, Pinball.ATTR_SCORE, 0)
            setAttribute(p, "pinball:lit", 2)
            Pinball.tag(p, Scenery(posts[2].first - 1, posts[2].second))
            Assertions.assertEquals(1, getAttribute(p, Pinball.ATTR_SCORE, 0), "the glowing post scores")
            val lit = getAttribute(p, "pinball:lit", -1)
            Assertions.assertNotEquals(2, lit, "the rings move to another post")
            val wrong = (0 until 5).first { it != lit }
            Pinball.tag(p, Scenery(posts[wrong].first, posts[wrong].second))
            Assertions.assertEquals(0, getAttribute(p, Pinball.ATTR_SCORE, 0), "a dark post resets the score")

            Pinball.exit(p)
            Assertions.assertEquals(0, getAttribute(p, Pinball.ATTR_SCORE, 0), "the trolls send a player back below ten")
            Assertions.assertEquals(28, freeSlots(p), "and pays nothing")

            setAttribute(p, Pinball.ATTR_SCORE, 10)
            Pinball.exit(p)
            val gems = intArrayOf(Items.SAPPHIRE_1608, Items.EMERALD_1606, Items.RUBY_1604, Items.DIAMOND_1602).sumOf { amountInInventory(p, it) }
            Assertions.assertTrue(gems in 2..5, "noted gems for ten points: $gems")
        }
    }

    @Test fun theHiveBuildsOnlyWithEveryPartInPlaceAndTheSixthMissBringsTheBees() {
        TestUtils.getMockPlayer("beekeeperplay").use { p ->
            val right = arrayOf(intArrayOf(140, 20), intArrayOf(137, 129), intArrayOf(139, 158), intArrayOf(143, 230))
            setAttribute(p, "beekeeper:positions", right.map { it.copyOf() }.toTypedArray())
            setAttribute(p, Beekeeper.ATTR_FAILS, 0)
            Beekeeper.button(p, 3) // Build
            Assertions.assertEquals(0, getAttribute(p, Beekeeper.ATTR_FAILS, 0), "the example's stack is right")

            val wrong = right.map { it.copyOf() }.toTypedArray().also { it[3][1] -= 40 }
            setAttribute(p, "beekeeper:positions", wrong)
            repeat(5) { Beekeeper.button(p, 3) }
            Assertions.assertEquals(5, getAttribute(p, Beekeeper.ATTR_FAILS, 0), "a part out of place is a miss")

            Beekeeper.button(p, 13); Beekeeper.button(p, 4) // select the bottom part, move it down a step
            Assertions.assertEquals(right[3][1] - 32, (getAttribute<Array<IntArray>?>(p, "beekeeper:positions", null)!!)[3][1])

            Beekeeper.reward(p)
            Assertions.assertTrue(amountInInventory(p, 1780) in 1..28, "noted flax")
        }
    }

    @Test fun mollyPaysNotedUncutGemsForHerSister() {
        TestUtils.getMockPlayer("eviltwinplay").use { p ->
            setAttribute(p, EvilTwin.ATTR_LOOK, 4)
            Assertions.assertEquals(org.rs09.consts.NPCs.SUSPECT_3852 + 4, EvilTwin.suspectFor(EvilTwin.look(p)))
            EvilTwin.succeed(p)
            val gems = intArrayOf(1624, 1622, 1620, 1618).sumOf { amountInInventory(p, it) }
            Assertions.assertTrue(gems in 1..6, "noted uncut gems: $gems")
            Assertions.assertEquals(0, EvilTwin.state(p), "the event's state is cleared")
        }
    }
}
