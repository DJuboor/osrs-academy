package content

import TestUtils
import content.minigame.fishingtrawler.FishingTrawlerActivity
import content.minigame.fishingtrawler.FishingTrawlerInteractionHandler
import content.minigame.fishingtrawler.FishingTrawlerSession
import core.game.activity.ActivityManager
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.scenery.Scenery
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.ref.WeakReference

/**
 * Finished Fishing Trawler trips are released, their boat copies with them (the sunk boat's too), and the next trip
 * builds in the freed place (one of the copies made all day, as StealingCreationHeapTest).
 */
class FishingTrawlerHeapTest {
    companion object { init { TestUtils.preTestSetup(); core.plugin.ClassScanner.loadContentInterface(FishingTrawlerInteractionHandler()); core.plugin.ClassScanner.loadContentInterface(FishingTrawlerSession()) } }

    private fun copies() = RegionManager.regionCache.values.count { it is DynamicRegion }
    private fun alive(refs: List<WeakReference<FishingTrawlerSession>>): Int {
        repeat(3) { System.gc(); Thread.sleep(50) }
        return refs.count { it.get() != null }
    }

    @Test
    fun finished_trips_are_collected_and_their_places_used_again() {
        val activity = FishingTrawlerActivity().also { ActivityManager.register(it) }
        val p = TestUtils.getMockPlayer("ft-heap")
        val left = ArrayList<WeakReference<FishingTrawlerSession>>()
        val counts = ArrayList<Int>()
        try {
            repeat(12) { n ->
                // Given a trip under way
                activity.addPlayer(p)
                var session: FishingTrawlerSession? = null
                for (i in 0 until 300) {
                    session = p.getAttribute<FishingTrawlerSession?>("ft-session", null)
                    if (session?.isActive == true) break
                    TestUtils.advanceTicks(1, false)
                }
                session!!
                TestUtils.advanceTicks(5, false)
                // When it ends, by time or by sinking (then the player swims ashore on a barrel)
                if (n % 2 == 0) session.timeLeft = 1 else session.waterAmount = 500
                TestUtils.advanceTicks(10, false)
                if (n % 2 == 1) InteractionListeners.get(2159, IntType.SCENERY.ordinal, "climb-on")!!.invoke(p, Scenery(2159, p.location))
                left.add(WeakReference(session))
                TestUtils.advanceTicks(160, false)
                counts.add(copies())
            }
            println("BENCH ft heap: copies in the region cache after each trip $counts")
            assertTrue(counts.last() <= 2 * counts.first(), "copies are used again, not added to: $counts")
        } finally {
            p.close()
        }
        val kept = alive(left)
        assertTrue(kept <= 1, "finished trips still reachable: $kept of ${left.size}")
    }
}
