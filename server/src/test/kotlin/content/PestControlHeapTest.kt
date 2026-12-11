package content

import TestUtils
import content.minigame.pestcontrol.PestControlActivityPlugin
import content.minigame.pestcontrol.PestControlSession
import core.game.activity.ActivityManager
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.ref.WeakReference

/**
 * Finished Pest Control games are released, their island copies with them, and the next game builds in the freed place
 * (one of the copies the bots make all day, as StealingCreationHeapTest).
 */
class PestControlHeapTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun copies() = RegionManager.regionCache.values.count { it is DynamicRegion }
    private fun alive(refs: List<WeakReference<PestControlSession>>): Int {
        repeat(3) { System.gc(); Thread.sleep(50) }
        return refs.count { it.get() != null }
    }

    @Test
    fun finished_games_are_collected_and_their_places_used_again() {
        val activity = PestControlActivityPlugin().also { ActivityManager.register(it) }
        val p = TestUtils.getMockPlayer("pc-heap")
        val left = ArrayList<WeakReference<PestControlSession>>()
        val counts = ArrayList<Int>()
        try {
            repeat(12) { game ->
                // Given a game with a player on the island, its portals and pests up
                activity.waitingPlayers.add(p)
                activity.start()
                TestUtils.advanceTicks(60, false)
                val session = p.getExtension<PestControlSession>(PestControlSession::class.java)!!
                // When it ends, won or lost, and its island goes to sleep
                activity.end(session, game % 2 == 0)
                left.add(WeakReference(session))
                TestUtils.advanceTicks(60, false)
                counts.add(copies())
            }
            // Then the region cache holds a game's copies at most once over, however many games ran
            println("BENCH pc heap: copies in the region cache after each game $counts")
            assertTrue(counts.last() <= 2 * counts.first(), "copies are used again, not added to: $counts")
        } finally {
            p.close()
        }
        // And the finished games are collected (the last one's player is the only one still holding a reference)
        val kept = alive(left)
        assertTrue(kept <= 1, "finished games still reachable: $kept of ${left.size}")
    }
}
