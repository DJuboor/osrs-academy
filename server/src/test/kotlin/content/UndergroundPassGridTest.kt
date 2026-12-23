package content

import TestUtils
import content.quest.undergroundpass.UndergroundPassGrid
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The Underground Pass grid: every player has a way across, and a stone is safe or trapped as a whole. */
class UndergroundPassGridTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun everyPlayersPathIsOfWholeStonesAndCrosses() {
        val paths = (0 until 200).map { i -> TestUtils.getMockPlayer("upgrid$i").use { UndergroundPassGrid.pathFor(it) } }
        for (path in paths) {
            // the inner tiles of a stone (the edge columns are always safe) are safe together
            for (column in 0 until 5) for (row in 0 until 5) {
                val stone = (0..1).flatMap { x -> (0..1).map { y -> Location(2467 + 2 * column + x, 9673 + 2 * row + y, 0) } }.filter { it.x in 2468..2475 }
                assertEquals(1, stone.map { it in path }.toSet().size, "$stone")
            }
            val seen = hashSetOf(Location(2476, 9678, 0)); val next = ArrayDeque(seen)
            while (next.isNotEmpty()) {
                val at = next.removeFirst()
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) at.transform(dx, dy, 0).let { if (it in path && seen.add(it)) next.add(it) }
            }
            assertTrue(seen.any { it.x == 2467 }, "no way across")
        }
        assertTrue(paths.toSet().size > 20, "the paths differ between players")
    }
}
