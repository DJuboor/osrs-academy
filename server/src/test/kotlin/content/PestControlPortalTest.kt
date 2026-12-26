package content

import TestUtils
import content.minigame.pestcontrol.PestControlActivityPlugin
import content.minigame.pestcontrol.PestControlSession
import core.game.activity.ActivityManager
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** No pest gets into a portal, where nobody can reach it: a spinner in there healed its portal until the time ran out. */
class PestControlPortalTest {
    companion object {
        private val activity: PestControlActivityPlugin
        init {
            TestUtils.preTestSetup()
            activity = PestControlActivityPlugin().also { ActivityManager.register(it) }
        }
    }

    /** The novice lander's zone, where no fire is lit and no follower called, ends a tile past its deck, not over the island north of it. */
    @Test
    fun a_landers_zone_is_the_lander() {
        TestUtils.getMockPlayer("pc-zone").use { p ->
            fun aboard(y: Int): Boolean { p.location = Location.create(2661, y, 0); p.zoneMonitor.updateLocation(p.location); return p.zoneMonitor.isInZone("pest control lander") }
            for (y in listOf(2638, 2643, 2644)) assertTrue(aboard(y), "$y")
            for (y in listOf(2645, 2650, 2664)) assertFalse(aboard(y), "$y")
        }
    }

    private fun inPortal(s: PestControlSession, n: NPC) = s.portals.any { q ->
        q.isActive && n.location.x < q.location.x + 3 && n.location.y < q.location.y + 3 &&
            n.location.x + n.size() > q.location.x && n.location.y + n.size() > q.location.y
    }

    @Test
    fun no_pest_gets_into_a_portal() {
        TestUtils.getMockPlayer("pc-portal").use { p ->
            var pests = 0
            repeat(3) {
                activity.waitingPlayers.add(p)
                activity.start()
                TestUtils.advanceTicks(2, false)
                val s = p.getExtension<PestControlSession>(PestControlSession::class.java)!!
                val seen = HashSet<NPC>()
                // half the game with every shield still up or falling, half with the portals open
                repeat(400) {
                    s.squire.fullRestore()
                    p.fullRestore()
                    TestUtils.advanceTicks(1, false)
                    for (n in s.region.assembleNpcList(0)) if (n.id in 3727..3776) {
                        seen.add(n)
                        assertFalse(inPortal(s, n), "${n.name} at ${n.location}, tick ${s.ticks}")
                    }
                }
                pests += seen.size
                activity.end(s, false)
                TestUtils.advanceTicks(2, false)
            }
            assertTrue(pests > 100, "only $pests pests came")
        }
    }

    @Test
    fun a_shielded_portal_stops_a_pest_walking_straight_at_it() {
        TestUtils.getMockPlayer("pc-shield").use { p ->
            activity.waitingPlayers.add(p)
            activity.start()
            TestUtils.advanceTicks(2, false)
            val s = p.getExtension<PestControlSession>(PestControlSession::class.java)!!
            for (portal in s.portals) for (id in listOf(3747, 3772)) { // a spinner, and a brawler of two tiles
                val at = portal.location.transform(1, 3, 0)
                val pest = s.addNPC(NPC.create(id, at))
                pest.isWalks = false
                Pathfinder.find(pest, portal.location.transform(1, 1, 0), true, Pathfinder.DUMB).walk(pest)
                assertTrue(pest.walkingQueue.hasPath(), "it means to go in")
                repeat(3) { TestUtils.advanceTicks(1, false); assertFalse(inPortal(s, pest), "$id at ${pest.location}") }
                pest.clear()
            }
            for (portal in s.portals) {
                assertTrue(s.isInPortal(portal.location.transform(1, 1, 0), 1))
                assertTrue(s.isInPortal(portal.location.transform(-1, -1, 0), 2))
                assertFalse(s.isInPortal(portal.location.transform(3, 0, 0), 1))
            }
            activity.end(s, false)
        }
    }
}
