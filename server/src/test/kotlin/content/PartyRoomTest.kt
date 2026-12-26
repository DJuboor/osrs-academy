package content

import TestUtils
import content.area.falador.PartyRoomPlugin
import core.game.world.GameWorld
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PartyRoomTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun theKnightsDanceEnds() {
        val before = GameWorld.Pulser.currentPulses.size
        PartyRoomPlugin::class.java.getDeclaredMethod("commenceDance").apply { isAccessible = true }.invoke(PartyRoomPlugin())
        TestUtils.advanceTicks(3, false)
        assertEquals(before + 1, GameWorld.Pulser.currentPulses.size, "dancing")
        TestUtils.advanceTicks(27, false)
        assertEquals(before, GameWorld.Pulser.currentPulses.size)
    }
}
