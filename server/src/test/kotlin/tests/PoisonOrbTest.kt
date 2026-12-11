package tests

import TestUtils
import core.api.applyPoison
import core.api.curePoison
import core.api.getVarp
import core.game.system.timer.impl.Poison
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/** The poison varp the academy client's green hitpoints orb and health bar read (Poison.VARP). */
class PoisonOrbTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test fun setWhilePoisonedAndClearedWhenCured() {
        TestUtils.getMockPlayer("poisonorb").use { p ->
            applyPoison(p, p, 10)
            Assertions.assertEquals(1, getVarp(p, Poison.VARP))
            curePoison(p)
            Assertions.assertEquals(0, getVarp(p, Poison.VARP))
        }
    }

    @Test fun clearedWhenThePoisonWearsOff() {
        TestUtils.getMockPlayer("poisonorbwears").use { p ->
            p.skills.lifepoints = 99
            applyPoison(p, p, 1)
            Assertions.assertEquals(1, getVarp(p, Poison.VARP))
            TestUtils.advanceTicks(35, false)
            Assertions.assertEquals(0, getVarp(p, Poison.VARP))
        }
    }
}
