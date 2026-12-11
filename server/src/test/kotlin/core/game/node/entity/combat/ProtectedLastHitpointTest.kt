package core.game.node.entity.combat

import TestUtils
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

class ProtectedLastHitpointTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** A duel opponent at 1 hitpoint behind protect from missiles took 13 zeros in a row: the hit
     *  was capped at the hitpoint left before protection's 0.6 cut it, and 1 x 0.6 rounds to 0. */
    @Test fun aProtectedPlayerAtOneHitpointCanStillBeKilled() {
        TestUtils.getMockPlayer("lasthp_a").use { a ->
            TestUtils.getMockPlayer("lasthp_b").use { b ->
                b.location = a.location.transform(1, 0, 0)
                for (s in intArrayOf(Skills.ATTACK, Skills.STRENGTH)) a.skills.setStaticLevel(s, 99).also { a.skills.setLevel(s, 99) }
                b.prayer.getActive().add(PrayerType.PROTECT_FROM_MELEE)
                val h = CombatStyle.MELEE.swingHandler
                var landed = 0
                repeat(300) {
                    b.skills.lifepoints = 1
                    val s = BattleState(a, b)
                    s.style = CombatStyle.MELEE
                    h.swing(a, b, s)
                    h.adjustBattleState(a, b, s)
                    Assertions.assertTrue(s.estimatedHit <= 1, "never more than the hitpoint left: ${s.estimatedHit}")
                    if (s.estimatedHit == 1) landed++
                }
                Assertions.assertTrue(landed > 0, "some hit takes the last hitpoint")
            }
        }
    }
}
