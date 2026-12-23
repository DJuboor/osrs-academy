package content

import TestUtils
import content.quest.rovingelves.RovingElvesObstacles
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/** Isafdar's leaf traps: a jump from any tile beside one, at any of its leaves, lands on open ground across it. */
class LeafTrapTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun everyJumpLandsOnOpenGroundAcrossTheTrap() {
        var jumps = 0
        for (x in 2176 until 2368) for (y in 3136 until 3264) {
            val leaf = RegionManager.getObject(x, y, 0)?.takeIf { it.id in 3924..3925 && it.location == Location(x, y, 0) } ?: continue
            for (from in listOf(Location(x + 1, y, 0), Location(x - 1, y, 0), Location(x, y + 1, 0), Location(x, y - 1, 0))) {
                if (RegionManager.isClipped(from) || RegionManager.getObject(from)?.id in 3924..3925) continue
                val (start, end) = RovingElvesObstacles.leafJump(from, leaf.location)
                assertFalse(RegionManager.isClipped(end), "$from over $leaf lands in a tree at $end")
                assertEquals(4, start.getDistance(end).toInt(), "$from over $leaf")
                assertEquals(true, from.getDistance(start) < from.getDistance(end), "$from over $leaf starts on the far side")
                jumps++
            }
        }
        assertEquals(true, jumps >= 16, "$jumps jumps")
    }
}
