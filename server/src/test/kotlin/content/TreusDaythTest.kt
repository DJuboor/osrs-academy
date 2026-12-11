package content

import TestUtils
import content.quest.hauntedmine.HauntedMine
import content.quest.hauntedmine.TreusDaythNPCBehavior
import core.api.getAttribute
import core.api.setAttribute
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.NPCs

/** Treus Dayth runs away (two tiles a tick) instead of teleporting, and fights again once there. */
class TreusDaythTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun daythRunsToAFleeTile() {
        val start = Location(2785, 4450, 0)
        Region.load(RegionManager.forId(start.regionId))
        TestUtils.getMockPlayer("dayth-runs").use { p ->
            p.location = start.transform(0, -2, 0)
            val behavior = TreusDaythNPCBehavior()
            val dayth = NPC(NPCs.TREUS_DAYTH_1540, start)
            dayth.behavior = behavior
            dayth.isRespawn = false
            dayth.init()
            setAttribute(dayth, HauntedMine.ATTR_HAUNTED_TARGET, p.username)
            behavior.runAwayGhost(dayth)
            var last = dayth.location
            var longest = 0
            for (t in 1..20) {
                TestUtils.advanceTicks(1, false)
                longest = maxOf(longest, last.getDistance(dayth.location).toInt())
                last = dayth.location
                if (!getAttribute(dayth, "fleeing", false)) break
            }
            assertEquals(false, getAttribute(dayth, "fleeing", true), "the run ends")
            assertTrue(dayth.location != start, "he moved")
            assertEquals(2, longest, "he ran, two tiles a tick")
            assertEquals(false, dayth.walkingQueue.isRunning)
            dayth.clear()
        }
    }
}
