package tests

import TestUtils
import core.api.getVarp
import platform.scaling.Preset
import platform.scaling.RespawnDial
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/** The respawn dial the academy client's Woodcutting and Mining timers read (RespawnDial.VARP). */
class RespawnDialTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test fun sentAtLoginInHundredths() {
        TestUtils.getMockPlayer("respawndial").use { p ->
            RespawnDial().login(p)
            Assertions.assertEquals(Math.round(Preset.double("respawn") * 100).toInt(), getVarp(p, RespawnDial.VARP))
        }
    }
}
