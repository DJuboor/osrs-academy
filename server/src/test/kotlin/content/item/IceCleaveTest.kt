package content.item

import TestUtils
import core.api.hasTimerActive
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The Zamorak godsword's special. Ice Cleave (2009 wiki): a godsword hit that freezes for 20 seconds. */
class IceCleaveTest {
    companion object { init { TestUtils.preTestSetup(); IceCleaveSpecialHandler().newInstance(null); core.game.system.timer.TimerRegistry.registerTimer(core.game.system.timer.impl.Frozen()) } } // tests load no plugins or timers

    private fun cleave(p: Player, victim: Entity): BattleState {
        p.equipment.replace(Item(11700), 3)
        p.properties.combatPulse.style = CombatStyle.MELEE
        repeat(200) {
            p.settings.specialEnergy = 100
            p.settings.setSpecialToggled(true)
            val h = p.getSwingHandler(true)
            assertTrue(h is IceCleaveSpecialHandler, "the ZGS's special handler: ${h.javaClass.simpleName}")
            val s = BattleState(p, victim)
            assertEquals(1, h.swing(p, victim, s))
            assertEquals(40, p.settings.specialEnergy, "Ice Cleave takes 60%")
            if (s.estimatedHit > 0) { h.adjustBattleState(p, victim, s); return s }
        }
        fail<Unit>("Ice Cleave never hit in 200 swings")
        throw IllegalStateException()
    }

    @Test fun iceCleaveHitsAndFreezesAMonster() {
        TestUtils.getMockPlayer("icecleave").use { p ->
            val npc = NPC.create(1, p.location.transform(1, 0, 0)).also { it.init() }
            try {
                cleave(p, npc)
                assertTrue(hasTimerActive(npc, "frozen"), "the monster is frozen")
            } finally { npc.clear() }
        }
    }

    @Test fun iceCleaveFreezesAPlayer() {
        TestUtils.getMockPlayer("icecleave_a").use { p ->
            TestUtils.getMockPlayer("icecleave_b").use { v ->
                cleave(p, v)
                assertTrue(hasTimerActive(v, "frozen"), "the player is frozen")
            }
        }
    }
}
