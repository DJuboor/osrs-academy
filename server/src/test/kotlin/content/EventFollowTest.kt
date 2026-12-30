package content

import MockPlayer
import TestUtils
import content.event.random.*
import content.skill.agility.AgilityHandler
import core.api.setAttribute
import core.game.node.entity.npc.NPC
import core.game.system.timer.impl.AntiMacro
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.game.worldevents.holiday.HolidayRandomEvents
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** A random event or holiday visitor its player left behind an obstacle comes to their side ([EventFollow]). */
class EventFollowTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val west = Location(2598, 3477, 0) // the coal trucks' log balance, over the river
    private val east = Location(2603, 3477, 0)

    private fun MockPlayer.at(l: Location): MockPlayer { RegionManager.forId(l.regionId).also { core.game.world.map.Region.load(it) }; location = l; TestUtils.advanceTicks(2, false); return this }
    private fun genie(p: MockPlayer): RandomEventNPC = RandomEvents.GENIE.npc.create(p).also { it.init(); setAttribute(p, AntiMacro.EVENT_NPC, it); TestUtils.advanceTicks(2, false) }
    private fun reached(n: NPC, p: MockPlayer) = EventFollow.reaches(n.location, n, p)

    @Test fun overALogTheEventComesAfterThePlayerHasCrossed() {
        TestUtils.getMockPlayer("ef-log").use { p ->
            p.at(west)
            val npc = genie(p)
            assertTrue(reached(npc, p), "it starts beside the player: ${npc.location}")
            AgilityHandler.walk(p, -1, west, east, Animation(155), 0.0, null)
            var crossing = 0
            for (i in 1..30) {
                TestUtils.advanceTicks(1, false)
                if (p.location != east) { crossing++; assertTrue(npc.location.x <= west.x + 1, "it waits while they cross: ${npc.location}") }
                if (p.location == east && reached(npc, p)) break
            }
            assertTrue(crossing > 0)
            assertEquals(east, p.location)
            assertTrue(reached(npc, p), "it came: ${npc.location}")
            assertFalse(npc.finalized)
            npc.terminate(); npc.clear()
        }
    }

    @Test fun aFenceBetweenThemCountsThoughTheyStandSideBySide() {
        TestUtils.getMockPlayer("ef-fence").use { p ->
            p.at(Location(3240, 3335, 0)) // the fence of the jump south of Varrock runs between 3334 and 3335
            val npc = genie(p)
            assertTrue(npc.location.y >= 3335, "it comes on the player's side: ${npc.location}")
            npc.location = Location(3240, 3334, 0)
            assertFalse(reached(npc, p), "the fence is between them")
            TestUtils.advanceTicks(8, false)
            assertTrue(npc.location.y >= 3335 && reached(npc, p), "it came round: ${npc.location}")
            npc.terminate(); npc.clear()
        }
    }

    @Test fun aLongObstacleOrALadderDoesNotLoseItButATeleportDoes() {
        val field = Location(3255, 3290, 0)
        TestUtils.getMockPlayer("ef-long").use { p ->
            p.at(field)
            var npc = genie(p)
            p.lock(4)
            TestUtils.advanceTicks(2, false)
            p.location = field.transform(0, -14, 0)
            TestUtils.advanceTicks(8, false)
            assertFalse(npc.finalized, "an obstacle carried them 14 tiles")
            assertTrue(reached(npc, p), "${npc.location} to ${p.location}")

            p.location = field
            TestUtils.advanceTicks(8, false)
            assertTrue(npc.finalized, "gone 14 tiles off at once with no obstacle, it is left behind as before")
            npc.clear()

            p.at(Location(3205, 3209, 0)) // Lumbridge castle's south stairs
            npc = genie(p)
            p.location = Location(3205, 3209, 1)
            TestUtils.advanceTicks(4, false)
            assertFalse(npc.finalized)
            assertEquals(1, npc.location.z, "it came up the stairs")
            npc.terminate(); npc.clear()
        }
    }

    @Test fun withNowhereBetterItDoesNotFlicker() {
        TestUtils.getMockPlayer("ef-still").use { p ->
            p.at(east)
            val npc = genie(p)
            val follow = EventFollow(npc)
            npc.location = west
            repeat(5) { follow.tick(p) }
            assertNotNull(npc.properties.teleportLocation)
            npc.properties.teleportLocation = null
            repeat(20) { follow.tick(p) }
            assertNull(npc.properties.teleportLocation, "called once for one spot of the player's")
            npc.terminate(); npc.clear()
        }
    }

    @Test fun holidayVisitorsComeTooAndFightersDoNot() {
        TestUtils.getMockPlayer("ef-who").use { p ->
            p.at(west)
            val cook = HolidayRandomEvents.COOK.npc.create(p)
            cook.init()
            TestUtils.advanceTicks(2, false)
            p.location = east
            TestUtils.advanceTicks(8, false)
            assertTrue(reached(cook, p), "${cook.location}")
            cook.terminate(); cook.clear()
            for (e in RandomEvents.values()) {
                val fights = e.npc is TreeSpiritRENPC || e.npc is RockGolemRENPC || e.npc is RiverTrollRENPC || e.npc is ZombieRENPC || e.npc is ShadeRENPC ||
                    e.npc is SwarmNPC || e.npc is EvilChickenNPC || e.npc is EntRENPC || e.npc is StrangePlantNPC
                assertEquals(!fights, e.npc.comes, e.name)
            }
        }
    }
}
