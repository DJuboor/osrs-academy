package tests

import TestUtils
import core.game.node.entity.Entity
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DeathStartTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun schedulingAndRunningTheStrongPulseDispatchOneDeathPerVictim() {
        TestUtils.getMockPlayer("death-start").use { p ->
            var deaths = 0
            repeat(2) {
                val npc = NPC.create(1, p.location)
                npc.init()
                try {
                    npc.behavior = object : NPCBehavior() {
                        override fun onDeathStarted(self: NPC, killer: Entity) { deaths++ }
                    }
                    DeathTask.startDeath(npc, p)
                    DeathTask.startDeath(npc, p)
                    assertEquals(it + 1, deaths)
                } finally {
                    npc.clear()
                }
            }
        }
    }
}
