package content

import TestUtils
import content.item.PvpRules
import content.skill.construction.RejuvenationPool
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Rule Q3: the house's rejuvenation pool refreshes nobody within a minute of fighting another player. */
class PvpPoolTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** [p]'s special energy after drinking from the first pool with it at 10. */
    private fun drink(p: core.game.node.entity.player.Player): Int {
        p.settings.setSpecialEnergy(10)
        RejuvenationPool.drink(p, RejuvenationPool.FIRST)
        return p.settings.specialEnergy
    }

    @Test fun withNoPvpThePoolRefreshes() {
        TestUtils.getMockPlayer("pool-nopvp").use { p -> assertEquals(100, drink(p)) }
    }

    @Test fun insideAMinuteOfPvpThePoolRefuses() {
        TestUtils.getMockPlayer("pool-pvp").use { p ->
            TestUtils.getMockPlayer("pool-foe").use { foe ->
                PvpRules.fought(foe, p)
                assertEquals(10, drink(p))
                p.setAttribute(PvpRules.FOUGHT, platform.clock.GameClock.millis() - 59_000L)
                assertEquals(10, drink(p))
            }
        }
    }

    @Test fun aMinuteAfterPvpThePoolRefreshesAgain() {
        TestUtils.getMockPlayer("pool-after").use { p ->
            p.setAttribute(PvpRules.FOUGHT, platform.clock.GameClock.millis() - 60_000L)
            assertEquals(100, drink(p))
        }
    }
}
