package tests

import TestUtils
import core.api.applyPoison
import core.api.curePoison
import core.api.getVarp
import core.game.system.timer.impl.Poison
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/** The poison varp the academy client's green hitpoints orb, health bar and Poison plugin read (Poison.VARP): OSRS's
 *  poison varp, the poison's severity (its next hit is a fifth of it, rounded up), and venom past a million. */
class PoisonOrbTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test fun setWhilePoisonedAndClearedWhenCured() {
        TestUtils.getMockPlayer("poisonorb").use { p ->
            applyPoison(p, p, 10)
            Assertions.assertEquals(10, getVarp(p, Poison.VARP))
            applyPoison(p, p, 20)
            Assertions.assertEquals(20, getVarp(p, Poison.VARP), "a stronger poison over it")
            curePoison(p)
            Assertions.assertEquals(0, getVarp(p, Poison.VARP))
        }
    }

    @Test fun clearedWhenThePoisonWearsOff() {
        TestUtils.getMockPlayer("poisonorbwears").use { p ->
            p.skills.lifepoints = 99
            applyPoison(p, p, 2)
            Assertions.assertEquals(2, getVarp(p, Poison.VARP))
            TestUtils.advanceTicks(35, false)
            Assertions.assertEquals(1, getVarp(p, Poison.VARP), "a hit down")
            TestUtils.advanceTicks(30, false)
            Assertions.assertEquals(0, getVarp(p, Poison.VARP))
        }
    }

    @Test fun venomIsPastAMillionAndRisesWithItsHits() {
        TestUtils.getMockPlayer("venomorb").use { p ->
            p.skills.lifepoints = 99
            content.boss.zulrah.Venom.apply(p, p)
            Assertions.assertEquals(1_000_000, getVarp(p, Poison.VARP), "its first hit, 6")
            TestUtils.advanceTicks(35, false)
            Assertions.assertEquals(1_000_001, getVarp(p, Poison.VARP), "its next, 8")
        }
    }
}
