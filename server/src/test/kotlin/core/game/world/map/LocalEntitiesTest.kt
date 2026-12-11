package core.game.world.map

import TestUtils
import core.game.node.entity.npc.NPC
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * RegionManager's local entities read straight from the regions' chunks (a world outside lockstep) are the ones
 * its chunk-by-chunk gather finds (a lockstep world's), in the same order: players and NPCs scattered over a corner
 * where four regions meet, on two planes, asked for from tiles all about it at an aggressive NPC's 4 tiles, a view's
 * 15 and a boss's 64.
 */
class LocalEntitiesTest {
    companion object { init { TestUtils.preTestSetup() } }

    @AfterEach fun tidy() { platform.rl.Lockstep.forced = null }

    @Test fun theSameEntitiesInTheSameOrderAsTheGather() {
        val rnd = Random(5)
        val corner = Location.create(3200, 3200, 0) // four regions meet here
        fun tile() = corner.transform(rnd.nextInt(-70, 71), rnd.nextInt(-70, 71), rnd.nextInt(2))
        val ps = (0 until 300).map { i -> TestUtils.getMockPlayer("le$i").also { it.location = tile() } }
        val ns = (0 until 150).map { NPC(listOf(1, 2, 3, 41)[it % 4], tile()).also { n -> n.init() } }
        try {
            var found = 0
            repeat(300) {
                val at = tile()
                for (distance in listOf(4, 15, 64)) {
                    platform.rl.Lockstep.forced = true
                    val gathered = Triple(RegionManager.getLocalPlayers(at, distance), RegionManager.getLocalNPCs(at, distance), RegionManager.getLocalEntities(at, distance))
                    platform.rl.Lockstep.forced = false
                    val read = Triple(RegionManager.getLocalPlayers(at, distance), RegionManager.getLocalNPCs(at, distance), RegionManager.getLocalEntities(at, distance))
                    assertEquals(gathered.first.map { it.name }, read.first.map { it.name }, "players within $distance of $at")
                    assertEquals(gathered.second.map { System.identityHashCode(it) }, read.second.map { System.identityHashCode(it) }, "NPCs within $distance of $at")
                    assertEquals(gathered.third.map { System.identityHashCode(it) }, read.third.map { System.identityHashCode(it) }, "entities within $distance of $at")
                    found += read.third.size
                }
            }
            assertTrue(found > 10_000, "the tiles asked from had entities about them ($found)")
            // and after the players moved about, some chunks emptied and others filled (Region.playerChunks follows)
            repeat(3) { round ->
                val here = ps.drop(40 * round)
                for (p in here) if (rnd.nextInt(3) == 0) p.location = tile()
                here.take(40).forEach { it.close() } // and some log out
                repeat(100) {
                    val at = tile()
                    for (distance in listOf(4, 64)) {
                        platform.rl.Lockstep.forced = true
                        val gathered = RegionManager.getLocalPlayers(at, distance).map { it.name }
                        platform.rl.Lockstep.forced = false
                        assertEquals(gathered, RegionManager.getLocalPlayers(at, distance).map { it.name }, "players within $distance of $at, after moves")
                    }
                }
            }
        } finally {
            ns.forEach { it.clear() }
            ps.filter { it.isActive }.forEach { it.close() }
        }
    }
}
