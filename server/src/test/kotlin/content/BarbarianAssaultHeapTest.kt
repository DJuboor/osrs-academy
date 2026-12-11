package content

import TestUtils
import content.minigame.barbassault.*
import content.minigame.barbassault.BarbAssault.Role
import core.game.node.entity.skill.Skills
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.ref.WeakReference

/**
 * Finished Barbarian Assault waves are released, their arena copies with them, and the next wave builds in the freed
 * place (one of the copies the bots make all day, as StealingCreationHeapTest). Each wave is a person's with three
 * bot teammates, won or lost by turns, the queen's arena every fourth.
 */
class BarbarianAssaultHeapTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            for (c in listOf(BAListeners(), BAPenanceBehavior(), BAInterfaces(), BALobbyTicker(), platform.bots.minigames.MinigameBotsTicker()))
                ClassScanner.loadContentInterface(c)
        }
    }

    private fun copies() = RegionManager.regionCache.values.count { it is DynamicRegion }
    private fun alive(refs: List<WeakReference<BASession>>): Int {
        repeat(3) { System.gc(); Thread.sleep(50) }
        return refs.count { it.get() != null }
    }

    @Test
    fun finished_waves_are_collected_and_their_places_used_again() {
        val p = TestUtils.getMockPlayer("ba-heap")
        BarbAssault.setTutorial(p, 2)
        for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 80); p.skills.setLevel(s, 80) }
        val left = ArrayList<WeakReference<BASession>>()
        val counts = ArrayList<Int>()
        try {
            repeat(12) { n ->
                // Given a wave with its Penance out
                p.inventory.clear()
                BALobby.teams.clear()
                BALobby.start(if (n % 4 == 3) 10 else 1, linkedMapOf(p to Role.values()[n % 4]), null)
                val s = BASessions.of(p)!!
                TestUtils.advanceTicks(30, false)
                // When it ends and its arena goes to sleep
                s.end(n % 2 == 0)
                left.add(WeakReference(s))
                BALobby.teams.clear()
                TestUtils.advanceTicks(60, false)
                counts.add(copies())
            }
            println("BENCH ba heap: copies in the region cache after each wave $counts")
            assertTrue(counts.last() <= 2 * counts.first(), "copies are used again, not added to: $counts")
        } finally {
            for (s in BASessions.running.toList()) s.end(false)
            BALobby.teams.clear()
            p.close()
        }
        // And the finished waves are collected (the bots that played them, logged out as the waves ended, with them)
        val kept = alive(left)
        assertTrue(kept <= 1, "finished waves still reachable: $kept of ${left.size}")
    }
}
