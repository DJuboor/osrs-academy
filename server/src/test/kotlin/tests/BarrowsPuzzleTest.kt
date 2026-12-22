package tests

import TestUtils
import content.minigame.barrows.BarrowsActivityPlugin
import content.minigame.barrows.BarrowsPuzzle
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

/** The Barrows tunnels: the chest room's puzzle under the tunnels' attacks, and a brother rising at a door. */
class BarrowsPuzzleTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun aTunnelMonstersSwingLeavesThePuzzleOpen() {
        TestUtils.getMockPlayer("barrows_puzzle").use { p ->
            p.location = Location.create(3540, 9694, 0)
            BarrowsPuzzle.open(p)
            val rat = NPC(2032, p.location.transform(1, 0, 0)).also { it.init() }
            try {
                rat.properties.combatPulse.setCombatFlags(p)
                assertEquals(BarrowsPuzzle.INTERFACE, p.interfaceManager.opened?.id, "the puzzle stays open while a crypt rat attacks")
            } finally { rat.clear() }
        }
    }

    @Test fun theCryptsDrainPrayerThirtyTicksAfterEachWayDown() {
        TestUtils.getMockPlayer("barrows_drain").use { p ->
            val barrows = BarrowsActivityPlugin()
            fun ticksToDrain() = (1..60).first { TestUtils.advanceTicks(1, false); BarrowsActivityPlugin.drains(p) }
            barrows.enter(p)
            assertEquals(30, ticksToDrain())
            TestUtils.advanceTicks(20, false)
            barrows.leave(p, false)
            barrows.enter(p)
            assertEquals(30, ticksToDrain(), "leaving starts it over")
        }
    }

    @Test fun aBrotherRisesBesideTheDoorNeverOnIt() {
        val door = Location.create(3541, 9694, 0)
        repeat(20) { assertNotEquals(door, BarrowsActivityPlugin.besideDoor(door)) }
    }
}
