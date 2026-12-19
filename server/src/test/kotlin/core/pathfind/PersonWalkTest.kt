package core.pathfind

import TestUtils
import core.api.truncateLoc
import core.game.interaction.MovementPulse
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * A person's walk is searched to where they clicked across the scene, as the game's client walked it: the engine cut a walk
 * longer than server.max_pathfind_dist (25) into straight-line hops, each to the nearest tile it could reach to a point on
 * the line, so a walk round a wall (a castle, a dungeon's rooms) went up to the wall and stopped or turned off.
 */
class PersonWalkTest {
    init { TestUtils.preTestSetup() }

    @Test fun aPersonsWalkIsSearchedAcrossTheScene() {
        val p = TestUtils.getMockPlayer("walk-reach")
        try {
            assertEquals(Pathfinder.SCENE_REACH, Pathfinder.reach(p))
            assertFalse(truncateLoc(p, p.location.transform(40, 0, 0)).first, "a 40-tile walk was cut")
            assertTrue(truncateLoc(p, p.location.transform(60, 0, 0)).first, "past the scene")
        } finally { p.close() }
    }

    /** Walks of 26 to 45 tiles that the old hops could not finish (the old search ended near, short of the tile) arrive. */
    @Test fun aLongWalkRoundWallsArrives() {
        val p = TestUtils.getMockPlayer("walk-round")
        val rng = java.util.Random(20261219)
        val areas = listOf(Location(3222, 3218, 0), Location(3212, 3428, 0), Location(2965, 3380, 0), Location(3093, 3245, 0), Location(3097, 9880, 0), Location(3237, 9866, 0))
        var walked = 0
        try {
            for (area in areas) {
                var tries = 0
                while (tries++ < 400) {
                    val start = area.transform(rng.nextInt(21) - 10, rng.nextInt(21) - 10, 0)
                    val dest = start.transform(rng.nextInt(91) - 45, rng.nextInt(91) - 45, 0)
                    val far = dest.getDistance(start)
                    if (far <= 26 || far > 45 || RegionManager.getClippingFlag(start) != 0 || RegionManager.getClippingFlag(dest) != 0) continue
                    val now = Pathfinder.find(start, 1, dest, true, Pathfinder.WALK, RegionManager::getClippingFlag)
                    if (!now.isSuccessful || now.isMoveNear) continue
                    val hop = Pathfinder.find(start, 1, dest, true, Pathfinder.SMART, RegionManager::getClippingFlag)
                    if (hop.isSuccessful && !hop.isMoveNear) continue // the old hops managed it too
                    p.properties.teleportLocation = start; TestUtils.advanceTicks(2, false)
                    assertEquals(start, p.location)
                    p.pulseManager.run(object : MovementPulse(p, dest, true) { override fun pulse() = true })
                    var ticks = 0
                    while (p.location != dest && ticks++ < 80) TestUtils.advanceTicks(1, false)
                    assertEquals(dest, p.location, "a walk from $start to $dest (${far.toInt()} tiles) ended at ${p.location}")
                    assertTrue(ticks <= now.points.size / 2 + 4, "it took $ticks ticks for ${now.points.size} steps")
                    walked++
                    break
                }
            }
            assertTrue(walked >= 3, "long walks round walls found: $walked")
        } finally { p.close() }
    }
}
