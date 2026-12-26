package content

import MockSession
import TestUtils
import content.area.kandarin.PyreSiteListener
import content.quest.barbariantraining.BarbarianTraining
import core.api.setAttribute
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Barbarian Training's pyre ships: each log needs its level of both Crafting and Firemaking. */
class PyreShipTest {
    companion object { init { TestUtils.preTestSetup(); PyreSiteListener().defineListeners() } }

    @Test fun each_log_needs_its_level_of_crafting_and_of_firemaking() {
        TestUtils.getMockPlayer("pyre-ship").use { p ->
            val site = Scenery(25286, Location.create(2503, 3498, 0), 10, 0)
            p.location = site.location.transform(1, 0, 0)
            setAttribute(p, BarbarianTraining.attributePyreShip, 1)
            fun construct(crafting: Int, firemaking: Int): String {
                p.skills.setStaticLevel(Skills.CRAFTING, crafting); p.skills.setLevel(Skills.CRAFTING, crafting)
                p.skills.setStaticLevel(Skills.FIREMAKING, firemaking); p.skills.setLevel(Skills.FIREMAKING, firemaking)
                val session = p.details.session as MockSession
                core.net.packet.PacketWriteQueue.flush(); session.receivedPackets.clear()
                InteractionListeners.get(site.id, IntType.SCENERY.ordinal, "construct")!!.invoke(p, site)
                core.net.packet.PacketWriteQueue.flush()
                return session.receivedPackets.joinToString("\n") { String(it.payload, Charsets.ISO_8859_1) }
            }
            fun carry(log: Int) { p.inventory.clear(); p.inventory.add(Item(Items.BRONZE_AXE_1351), Item(Items.TINDERBOX_590), Item(Items.CHEWED_BONES_11338), Item(log)) }
            for (type in PyreSiteListener.LogType.values()) {
                carry(type.log.logId)
                val no = "level of ${type.level} "
                assertTrue(no in construct(type.level - 1, 99), "$type, short of Crafting")
                assertTrue(no in construct(99, type.level - 1), "$type, short of Firemaking")
            }
            TestUtils.advanceTicks(2, false)
            assertFalse(p.locks.isInteractionLocked, "no ship was begun")
            carry(Items.LOGS_1511)
            construct(11, 11)
            TestUtils.advanceTicks(2, false)
            assertTrue(p.locks.isInteractionLocked, "at its level the ship is built")
            TestUtils.advanceTicks(60, false)
            assertEquals(0, p.inventory.getAmount(Items.LOGS_1511))
        }
    }
}
