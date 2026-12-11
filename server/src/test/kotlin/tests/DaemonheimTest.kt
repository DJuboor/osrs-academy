package tests

import TestUtils
import content.area.daemonheim.Daemonheim
import content.area.daemonheim.DaemonheimListeners
import content.system.groupfinder.Activities
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Daemonheim's ground and Al Kharid's jetty from 601 (server/tools/cache Daemonheim601.kt), and the ferry between them. */
class DaemonheimTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            DaemonheimListeners().defineListeners()
            for (r in listOf(13625, 13626, 13627, 13881, 13882, 13883, 14137, 14138, 12849, 12850)) Region.load(RegionManager.forId(r))
        }
    }

    /** Every tile a walk reaches from [from] by the server's blocking while [within] holds (Pathfinder gives up on long walks). */
    private fun reach(from: Location, within: (Location) -> Boolean): Set<Location> {
        val seen = hashSetOf(from)
        val todo = ArrayDeque(listOf(from))
        val steps = listOf(Triple(0, 1, Pathfinder.PREVENT_NORTH), Triple(1, 0, Pathfinder.PREVENT_EAST), Triple(0, -1, Pathfinder.PREVENT_SOUTH), Triple(-1, 0, Pathfinder.PREVENT_WEST))
        while (todo.isNotEmpty()) {
            val at = todo.removeFirst()
            for ((dx, dy, mask) in steps) {
                val n = at.transform(dx, dy, 0)
                if (n in seen || !within(n) || RegionManager.getClippingFlag(n.z, n.x, n.y) and mask != 0) continue
                seen += n; todo += n
            }
        }
        return seen
    }

    private fun onPeninsula(l: Location) = l.x in 3392..3583 && l.y in 3648..3839

    @Test fun thePeninsulaIsOneWalkFromTheJettyToTheCastleAndItsPeople() {
        val ground = reach(Daemonheim.JETTY) { onPeninsula(it) }
        val places = mapOf("the entrance's return" to Daemonheim.ENTRANCE_RETURN, "the banker, beside the bank marker at 3446,3727" to Location(3448, 3727, 0),
            "Wiglaf" to Location(3431, 3697, 0), "Estrith" to Location(3433, 3680, 0), "Sonje" to Location(3501, 3696, 0),
            "the shipmaster" to Location(3513, 3694, 0), "a chicken" to Location(3426, 3687, 0))
        for ((who, at) in places) assertTrue(at in ground, "$who's tile $at is walked to from the jetty")
        assertTrue(ground.size > 2000, "the peninsula is ground, not a void (${ground.size} tiles)")
    }

    @Test fun theCastleHasItsEntranceAndTheHallsBarriers() {
        assertEquals(Daemonheim.ENTRANCE, RegionManager.getObject(Location(3444, 3730, 0))?.id, "the west entrance")
        assertEquals(Daemonheim.ENTRANCE, RegionManager.getObject(Location(3455, 3730, 0))?.id, "the east entrance")
        for ((at, id) in listOf(Location(3442, 3732, 0) to 57001, Location(3441, 3734, 0) to 57002, Location(3442, 3738, 0) to 57003,
            Location(3457, 3738, 0) to 57004, Location(3449, 3738, 0) to 57005, Location(3450, 3738, 0) to 57006))
            assertEquals(id, RegionManager.getObject(at)?.id, "the barrier at $at")
    }

    /** The hall's walls block walking: each entrance is an alcove in a wall corner, climbed down into from the hall's floor in front of it. */
    @Test fun theHallsWallsBlockWalking() {
        val hall = reach(Daemonheim.ENTRANCE_RETURN) { it.x in 3430..3470 && it.y in 3720..3745 }
        for (x in listOf(3444, 3455)) {
            for (y in 3730..3731) assertFalse(Location(x, y, 0) in hall, "the entrance's alcove $x,$y is walked into")
            val path = Pathfinder.find(Daemonheim.ENTRANCE_RETURN, RegionManager.getObject(Location(x, 3730, 0))!!)
            assertTrue(path.isSuccessful && !path.isMoveNear, "the entrance at $x,3730 is reached from the hall")
        }
    }

    @Test fun theCastlesStaircasesClimbBetweenTheHallAndTheFloorAbove() {
        val hall = reach(Daemonheim.ENTRANCE_RETURN) { it.x in 3430..3470 && it.y in 3720..3745 }
        TestUtils.getMockPlayer("daemonheim-stairs").use { p ->
            for ((up, down) in listOf(Location(3447, 3734, 0) to Location(3448, 3738, 1), Location(3451, 3734, 0) to Location(3451, 3738, 1))) {
                val stair = RegionManager.getObject(up)!!
                assertEquals("Staircase", stair.name, "the stair at $up")
                p.location = Daemonheim.ENTRANCE_RETURN
                assertTrue(InteractionListeners.run(stair.id, IntType.SCENERY, "climb-up", p, stair), "$up climbs up")
                TestUtils.advanceTicks(12, false) // the walk from the entrance, then the climb
                assertEquals(1, p.location.z, "$up leads to the floor above (${p.location})")
                assertTrue(reach(p.location) { it.x in 3430..3470 && it.y in 3720..3760 }.size > 4, "the landing ${p.location} is floor")
                val top = RegionManager.getObject(down)!!
                assertTrue(InteractionListeners.run(top.id, IntType.SCENERY, "climb-down", p, top), "$down climbs down")
                TestUtils.advanceTicks(8, false)
                assertTrue(p.location in hall, "$down leads back to the hall (${p.location})")
            }
        }
    }

    @Test fun alKharidHasTheJettyAndTheShip() {
        assertEquals("Fremennik ship", RegionManager.getObject(Location(3251, 3168, 0))?.name)
        val shore = reach(Location(3270, 3170, 0)) { it.x in 3240..3290 && it.y in 3150..3200 }
        assertTrue(Daemonheim.AL_KHARID_JETTY in shore, "the jetty is walked onto from Al Kharid")
    }

    @Test fun theFerrySailsBothWays() {
        TestUtils.getMockPlayer("daemonheim-ferry").use { p ->
            p.location = Daemonheim.AL_KHARID_JETTY
            DaemonheimListeners.sail(p, toDaemonheim = true)
            TestUtils.advanceTicks(8, false)
            assertEquals(Daemonheim.JETTY, p.location)
            DaemonheimListeners.sail(p, toDaemonheim = false)
            TestUtils.advanceTicks(8, false)
            assertEquals(Daemonheim.AL_KHARID_JETTY, p.location)
        }
    }

    @Test fun theGroupFindersDungeoneeringRowLandsOnGround() {
        val at = Activities.get("dg")!!.at!!
        assertTrue(RegionManager.isTeleportPermitted(at), "$at is floor")
        assertTrue(at in reach(Daemonheim.JETTY) { onPeninsula(it) }, "$at is on the peninsula's ground")
    }
}
