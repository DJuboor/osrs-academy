package content

import TestUtils
import content.minigame.clanwars.ClanWarSettings
import content.minigame.clanwars.ClanWarsActivityPlugin
import content.minigame.clanwars.ClanWarsArena
import content.minigame.clanwars.ClanWarsChallengeRoom
import content.minigame.clanwars.ClanWarsVictory
import core.game.activity.ActivityManager
import core.game.node.entity.player.Player
import core.game.system.communication.ClanRepository
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.ref.WeakReference

/**
 * Finished clan wars are released, their arena copies with them, and the next war builds in the freed place (one
 * of the copies the bots make all day, as StealingCreationHeapTest). The wars go round every arena, as the bots' do.
 */
class ClanWarsHeapTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            ActivityManager.register(ClanWarsActivityPlugin())
            ClassScanner.definePlugin(ClanWarsChallengeRoom())
            ClanWarsActivityPlugin.countdownSeconds = 3
        }
    }

    private fun copies() = RegionManager.regionCache.values.count { it is DynamicRegion }
    private fun alive(refs: List<WeakReference<ClanWarsActivityPlugin>>): Int {
        repeat(3) { System.gc(); Thread.sleep(50) }
        return refs.count { it.get() != null }
    }

    private fun clan(p: Player, name: String) {
        val c = ClanRepository(p.name).also { it.name = name; ClanRepository.getClans()[p.name] = it }
        p.communication.clan = c
        c.enter(p)
    }

    @Test
    fun finished_wars_are_collected_and_their_places_used_again() {
        val me = TestUtils.getMockPlayer("cw-heap-a")
        val foe = TestUtils.getMockPlayer("cw-heap-b")
        clan(me, "Heap"); clan(foe, "Heaps")
        val arenas = ClanWarsArena.values()
        val left = ArrayList<WeakReference<ClanWarsActivityPlugin>>()
        val counts = ArrayList<Int>()
        try {
            repeat(3 * arenas.size) { n ->
                // Given a war on the next arena, both leaders on it
                me.location = Location(3270, 3680, 0); foe.location = Location(3274, 3680, 0)
                TestUtils.advanceTicks(2, false)
                me.setAttribute(ClanWarsActivityPlugin.SETTINGS, ClanWarSettings(arenas[n % arenas.size], ClanWarsVictory.KNOCK_OUT))
                assertTrue(ActivityManager.start(me, "Clan wars", false, foe))
                me.removeAttribute(ClanWarsActivityPlugin.SETTINGS)
                val war = me.communication.clan.clanWar as ClanWarsActivityPlugin
                TestUtils.advanceTicks(10, false)
                assertTrue(war.box(war.settings.arena.copy).insideBorder(me.location), "${me.location}")
                // When it ends and its arena times out
                war.finish(0, 4, 8)
                left.add(WeakReference(war))
                TestUtils.advanceTicks(300, false)
                counts.add(copies())
            }
            // Then the region cache holds a round of wars' copies at most once over, however many rounds ran
            println("BENCH cw heap: copies in the region cache after each war $counts")
            val firstRound = counts.take(arenas.size).maxOrNull()!!
            assertTrue(counts.maxOrNull()!! <= 2 * firstRound, "copies are used again, not added to: $counts")
        } finally {
            me.close(); foe.close()
        }
        // And a finished war is reachable only through its copies still in the region cache (its zone is theirs), which
        // the next copy given their ids replaces: arenas of different sizes leave a few wars' copies there at once
        val kept = alive(left)
        val cached = left.count { w -> w.get()?.let { war -> RegionManager.regionCache.values.any { r -> r.regionZones.any { it.zone === war } } } == true }
        println("BENCH cw heap: $kept of ${left.size} finished wars reachable, $cached of them through copies in the cache")
        assertTrue(kept <= arenas.size, "finished wars still reachable: $kept of ${left.size}")
        assertEquals(kept, cached, "a finished war held by something other than its copies")
    }
}
