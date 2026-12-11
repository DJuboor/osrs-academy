package tests

import TestUtils
import core.game.world.map.Location
import content.stubs.DeadEnds
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

class DeadEndsTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun everyTwinLeadsSomewhereElse() {
        for ((from, to) in DeadEnds.TWINS) Assertions.assertNotEquals(from, to, "$from leads to itself")
    }

    @Test fun aCaveMouthAndItsExitLeadToEachOther() {
        val mouth = Location.create(2809, 3703, 0)
        val exit = Location.create(2805, 10104, 0)
        Assertions.assertEquals(exit, DeadEnds.TWINS[mouth])
        Assertions.assertEquals(mouth, DeadEnds.TWINS[exit])
    }

    @Test fun theKalphiteTunnelReachesTheDorgeshKaanSouthDungeonAndBack() {
        val tunnel = Location.create(3515, 9520, 2)
        val blocked = Location.create(2710, 5206, 0)
        Assertions.assertEquals(blocked, DeadEnds.TWINS[tunnel])
        Assertions.assertEquals(tunnel, DeadEnds.TWINS[blocked])
    }

    @Test fun theRatcatchersMansionLadderClimbsToTheRoomAbove() {
        // "The ladder doesn't seem to lead anywhere" stopped the mansion's way up from the rooms below
        Assertions.assertEquals(1, DeadEnds.destination(Location.create(2862, 5092, 0))?.z)
        Assertions.assertEquals(0, DeadEnds.destination(Location.create(2862, 5092, 1))?.z)
    }

    @Test fun anUnmappedTileHasNoDestination() {
        Assertions.assertNull(DeadEnds.destination(Location.create(3222, 3218, 0)))
    }
}
