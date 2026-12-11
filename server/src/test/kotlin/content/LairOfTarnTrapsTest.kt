package content

import TestUtils
import content.quest.lairoftarn.LairOfTarnTraps
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.tools.secondsToTicks
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Scenery

/** The Lair of Tarn's traps as the map places them (LairOfTarnTraps). */
class LairOfTarnTrapsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun lair(vararg at: Location) = at.forEach { Region.load(RegionManager.forId(it.regionId)) }

    /** Damage [player] takes from [action] (two ticks for the hit to land). */
    private fun damage(player: core.game.node.entity.player.Player, action: () -> Unit): Int {
        player.skills.setStaticLevel(Skills.HITPOINTS, 99); player.skills.lifepoints = 99
        action()
        TestUtils.advanceTicks(2, false)
        return 99 - player.skills.lifepoints
    }

    @Test fun aSpikeFloorHitsSevenOrEightUntilThisPlayerDisarmsIt() {
        val at = Location(3167, 4549, 0)
        lair(at)
        val floor = LairOfTarnTraps.spikes(at)
        assertNotNull(floor)
        TestUtils.getMockPlayer("tarn-spikes").use { p ->
            p.location = at
            assertTrue(damage(p) { LairOfTarnTraps.step(p, at) } in 7..8)
            p.skills.setStaticLevel(Skills.THIEVING, 99); p.skills.setLevel(Skills.THIEVING, 99)
            LairOfTarnTraps.searchSpikes(p, floor!!)
            assertEquals(0, damage(p) { LairOfTarnTraps.step(p, at) }, "disarmed for this player")
        }
    }

    @Test fun spearWallsGuardTheTileTheirRotationFacesAndSpring() {
        val east = Location(3158, 4577, 0) // r2 wall at 3157,4577
        val north = Location(3147, 4556, 0) // r1 wall at 3147,4555
        val own = Location(3141, 4566, 1) // r3 wall (level 1, no water) on its own tile
        lair(east, north, own)
        assertNotNull(LairOfTarnTraps.spearWall(north))
        assertNotNull(LairOfTarnTraps.spearWall(own))
        assertEquals(null, LairOfTarnTraps.spearWall(Location(3157, 4576, 0)))
        TestUtils.getMockPlayer("tarn-spear").use { p ->
            p.location = east
            assertTrue(damage(p) { LairOfTarnTraps.step(p, east) } in 7..10)
            assertEquals(Scenery.WALL_20932, RegionManager.getObject(3157, 4577, 0, -1, 10)?.id, "the wall shows sprung")
            TestUtils.advanceTicks(LairOfTarnTraps.SPRUNG_TICKS, false)
            assertEquals(Scenery.WALL_20920, RegionManager.getObject(3157, 4577, 0, -1, 10)?.id)
        }
    }

    @Test fun aFlagstoneHoldsItsLogTenToFifteenSeconds() {
        val trap = LairOfTarnTraps.LOGS.getValue(Scenery.PILLAR_20879)
        lair(trap.log)
        assertTrue(!LairOfTarnTraps.logHeld(trap))
        TestUtils.getMockPlayer("tarn-log").use { p ->
            LairOfTarnTraps.pressFlagstone(p, RegionManager.getObject(3138, 4595, 1, -1, 22)!!)
            assertTrue(LairOfTarnTraps.logHeld(trap))
            TestUtils.advanceTicks(secondsToTicks(10) - 2, false)
            assertTrue(LairOfTarnTraps.logHeld(trap), "still held before ten seconds")
            TestUtils.advanceTicks(secondsToTicks(6) + 2, false)
            assertTrue(!LairOfTarnTraps.logHeld(trap), "back after fifteen")
        }
    }

    @Test fun aRecedingWallPushesOffTheLedgeOrOntoATrapdoor() {
        val ledge = Location(3162, 4600, 1)
        val beside = Location(3144, 4556, 2) // pushes west onto the trapdoor at 3143,4556
        lair(ledge, beside)
        TestUtils.getMockPlayer("tarn-push").use { p ->
            p.location = ledge
            LairOfTarnTraps.shoot(ledge, listOf(p))
            assertEquals(Location(3162, 4599, 0), p.properties.teleportLocation, "off the ledge to the floor below")
            assertEquals(Scenery.WALL_20947, RegionManager.getObject(3162, 4600, 1, -1, 10)?.id, "the wall is out")
            TestUtils.advanceTicks(3, false)
            p.location = beside
            val hit = damage(p) { LairOfTarnTraps.shoot(beside, listOf(p)) }
            assertEquals(8, hit, "the trapdoor's spikes")
            assertEquals(1, p.properties.teleportLocation?.z ?: p.location.z, "a floor down")
        }
    }

    @Test fun aTrapdoorDropsAFloorOntoSpikes() {
        val door = Location(3157, 4569, 2)
        lair(door)
        TestUtils.getMockPlayer("tarn-trapdoor").use { p ->
            p.location = door
            assertEquals(8, damage(p) { LairOfTarnTraps.step(p, door) })
            val landed = p.location
            assertEquals(1, landed.z)
            assertTrue(RegionManager.isTeleportPermitted(landed))
        }
    }
}
