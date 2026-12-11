package content

import TestUtils
import content.minigame.stealingcreation.StealingCreation
import content.minigame.stealingcreation.StealingCreationGame
import content.minigame.stealingcreation.StealingCreationListeners
import content.minigame.stealingcreation.StealingCreationLobby
import core.api.getScenery
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.ref.WeakReference

/**
 * A finished Stealing Creation game is released, its arena's copies with it, and the next game builds in the freed
 * place (the Fight Cave and the God Wars chambers have their own leak checks; this game is the copy the
 * worlds make most often, its bots playing one after another all day).
 */
class StealingCreationHeapTest {
    companion object { init { TestUtils.preTestSetup(); StealingCreationListeners().defineListeners(); StealingCreationLobby.defineListeners() } }

    private fun copies() = RegionManager.regionCache.values.count { it is DynamicRegion }
    private fun alive(refs: List<WeakReference<StealingCreationGame>>): Int {
        repeat(3) { System.gc(); Thread.sleep(50) }
        return refs.count { it.get() != null }
    }

    @Test
    fun finished_games_are_collected_and_their_places_used_again() {
        val p = TestUtils.getMockPlayer("sc-heap")
        val settings = core.game.world.GameWorld.settings!!
        val left = ArrayList<WeakReference<StealingCreationGame>>()
        val counts = ArrayList<Int>()
        try {
            settings.minigames_solo = true
            repeat(12) {
                // Given a game with a player in it who gathers clay, as a bot does
                StealingCreationLobby.blue.add(p)
                val game = StealingCreationLobby.start()
                TestUtils.advanceTicks(2, false)
                assertTrue(game.active)
                val fragments = game.stock.keys.first { getScenery(it)?.id == StealingCreation.FRAGMENTS }
                p.properties.teleportLocation = fragments.transform(1, 0, 0)
                TestUtils.advanceTicks(1, false)
                game.gather(p, getScenery(fragments)!!)
                // When it ends and its arena goes to sleep
                game.end()
                left.add(WeakReference(game))
                TestUtils.advanceTicks(60, false)
                counts.add(copies())
            }
            // Then the region cache holds a game's copies at most once over, however many games ran
            println("BENCH sc heap: copies in the region cache after each game $counts")
            assertTrue(counts.last() <= 2 * counts.first(), "copies are used again, not added to: $counts")
        } finally {
            settings.minigames_solo = false
            StealingCreationLobby.blue.clear()
            p.close()
        }
        // And the finished games are collected (the last one's player is the only one still holding a reference)
        val kept = alive(left)
        assertTrue(kept <= 1, "finished games still reachable: $kept of ${left.size}")
    }
}
