package tests

import TestUtils
import core.ServerConstants
import core.api.getVarp
import platform.scaling.XpRate
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/** The XP rate the academy client's Skill Calculator reads (XpRate.VARP): the player's multiplier times the world's. */
class XpRateTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test fun sentAtLoginInHundredthsWithBothMultipliers() {
        val world = ServerConstants.XP_MULTIPLIER
        ServerConstants.XP_MULTIPLIER = 4.0
        try {
            TestUtils.getMockPlayer("xprate").use { p ->
                p.skills.experienceMultiplier = 2.5
                XpRate().login(p)
                Assertions.assertEquals(1000, getVarp(p, XpRate.VARP))
            }
        } finally {
            ServerConstants.XP_MULTIPLIER = world
        }
    }
}
