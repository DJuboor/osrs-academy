package content

import TestUtils
import content.minigame.mta.TelekineticZone
import core.game.node.item.GroundItemManager
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The Mage Training Arena's Telekinetic Theatre: the statue the spell moves. */
class MageTrainingArenaTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun statue(p: core.game.node.entity.player.Player) =
        GroundItemManager.getItems().firstOrNull { it.id == TelekineticZone.STATUE && it.dropper == p && it.isActive }?.location

    // a grab moved the statue once and no later grab moved it again
    @Test
    fun grabs_from_each_side_in_turn_keep_moving_the_statue() {
        TestUtils.getMockPlayer("mta-statue").use { p ->
            val zone = TelekineticZone.setZone(p)
            val base = zone.base
            val (north, south, west, east) = zone.maze.data.toList()
            val z = zone.maze.statueLocation.z
            val sides = listOf(Location(base.x + 15, base.y + north, z), Location(base.x + east, base.y + south + 1, z),
                Location(base.x + 15, base.y + south, z), Location(base.x + west, base.y + south + 1, z))
            val seen = mutableListOf(statue(p))
            for (i in 0 until 8) {
                if (seen.last() == null) break // solved
                p.location = sides[i % 4]
                p.unlock()
                zone.moveStatue()
                TestUtils.advanceTicks(20, false)
                seen.add(statue(p))
            }
            val moves = seen.zipWithNext().count { (a, b) -> a != b }
            assertTrue(moves >= 2, "maze ${zone.maze}: the statue went $seen")
        }
    }
}
