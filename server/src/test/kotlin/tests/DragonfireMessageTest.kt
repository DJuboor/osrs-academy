package tests

import MockPlayer
import MockSession
import TestUtils
import core.api.EquipmentSlot
import core.api.calculateDragonfireMaxHit
import core.api.registerTimer
import core.api.spawnTimer
import core.game.node.item.Item
import core.game.system.timer.TimerRegistry
import core.game.system.timer.impl.DragonFireImmunity
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The breath's message says "fully absorb" only when nothing can get through. */
class DragonfireMessageTest {
    companion object { init { TestUtils.preTestSetup(); TimerRegistry.registerTimer(DragonFireImmunity()) } }

    private fun messages(p: MockPlayer): List<String> = PacketWriteQueue.flush().let { (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) } }

    private fun protect(p: MockPlayer) {
        p.equipment.replace(Item(Items.ANTI_DRAGON_SHIELD_1540), EquipmentSlot.SHIELD.ordinal)
        registerTimer(p, spawnTimer<DragonFireImmunity>())
        TestUtils.advanceTicks(1, false)
    }

    @Test
    fun full_protection_against_an_ordinary_dragon_says_fully_absorb() {
        TestUtils.getMockPlayer("df-full").use { p ->
            protect(p); messages(p)
            assertEquals(0, calculateDragonfireMaxHit(p, 52, false, 0, true))
            assertTrue(messages(p).any { it.contains("Your potion and shield fully absorb the fiery breath.") })
        }
    }

    @Test
    fun breath_that_still_gets_through_never_says_fully() {
        TestUtils.getMockPlayer("df-elvarg").use { p ->
            protect(p); messages(p)
            // Elvarg: up to 3 gets through shield and potion
            assertEquals(3, calculateDragonfireMaxHit(p, 60, false, 3, true))
            val lines = messages(p)
            assertTrue(lines.any { it.contains("Your potion and shield absorb most of the fiery breath.") }, lines.toString())
            assertTrue(lines.none { it.contains("fully absorb") }, lines.toString())
        }
    }
}
