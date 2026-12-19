package core.net

import TestUtils
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** What a client's packets may cost the world: nothing kept that they name, whatever the values (PacketProcessor). */
class PacketAbuseTest {
    init { TestUtils.preTestSetup() }

    /** A scenery or ground-item packet naming a tile far from the player is refused before its lookup and makes no map
     *  region; nor does a region id past the map. */
    @Test fun aFarCoordinateMakesNoRegion() {
        TestUtils.getMockPlayer("far-coords").use { p ->
            p.location = Location.create(3222, 3218, 0)
            val before = RegionManager.regionCache.size
            for ((x, y) in listOf(4000 to 4000, 16500 to 3200, 3222 to 20000)) {
                PacketProcessor.enqueue(Packet.SceneryAction(p, 0, 1, x, y))
                PacketProcessor.enqueue(Packet.GroundItemAction(p, 0, 995, x, y))
                PacketProcessor.enqueue(Packet.ComponentSceneryAction(p, 192, 1, 1, x, y))
                PacketProcessor.enqueue(Packet.ComponentGroundItemAction(p, 192, 1, -1, 995, x, y))
                PacketProcessor.enqueue(Packet.UseWithScenery(p, 995, 0, 1, x, y))
                PacketProcessor.enqueue(Packet.UseWithGroundItem(p, 995, 995, 149, 0, 0, x, y))
            }
            PacketProcessor.processQueue()
            assertNull(RegionManager.peek((4000 shr 6 shl 8) or (4000 shr 6)))
            RegionManager.forId(0x1_0000)
            RegionManager.forId(-5)
            assertEquals(before, RegionManager.regionCache.size)
        }
    }

    /** A tick's failing packets are logged a trace each, the same trace a few times a minute, never the tick's so far
     *  with each: n failures were n² text, every line kept for bug reports. */
    @Test fun failingPacketsLogLinearly() {
        InteractionListeners.add(1, 2, IntType.ITEM.ordinal) { _, _, _ -> throw IllegalStateException("a handler's bug") }
        TestUtils.getMockPlayer("failing-packets").use { p ->
            p.inventory.add(Item(1), Item(2))
            val n = 100
            repeat(n) { PacketProcessor.enqueue(Packet.UseWithItem(p, 1, 2, 0, 1, 149, 149, 0, 0)) }
            // and the player indices a client may send that the lists reject: refused, not thrown
            PacketProcessor.enqueue(Packet.UseWithPlayer(p, 1, 0, 149, 0))
            PacketProcessor.enqueue(Packet.UseWithNpc(p, 1, 40_000, 149, 0))
            PacketProcessor.enqueue(Packet.ComponentPlayerAction(p, 0, 192, 1))
            PacketProcessor.processQueue()
            val lines = core.tools.SystemLogger.recentWith("a handler's bug", 10_000)
            val one = lines.first().length
            assertTrue(lines.sumOf { it.length } <= (PacketProcessor.TRACES_A_MINUTE + 1) * one, "${lines.size} lines, ${lines.sumOf { it.length }} chars")
            val all = core.tools.SystemLogger.recentWith("Error Processing", 10_000)
            assertTrue(all.none { "UseWithPlayer" in it || "UseWithNpc" in it || "ComponentPlayerAction" in it }, all.joinToString("\n"))
        }
    }

    /** An Error from a packet's handler is that packet's, not the tick thread's end: the next packets still run. A drag
     *  (opcode 231) under a chatbox whose close is refused is dropped, where it called itself until the stack ran out. */
    @Test fun anErrorEndsItsPacketNotTheTick() {
        InteractionListeners.add(1, 4, IntType.ITEM.ordinal) { _, _, _ -> TODO("a handler not yet written") }
        TestUtils.getMockPlayer("erroring-packets").use { p ->
            p.inventory.add(Item(1), Item(4))
            p.interfaceManager.openChatbox(core.game.component.Component(241).setCloseEvent { _, _ -> false })
            p.session.lastPing = 0
            PacketProcessor.enqueue(Packet.UseWithItem(p, 1, 4, 0, 1, 149, 149, 0, 0))
            PacketProcessor.enqueue(Packet.SlotSwitchSingleComponent(p, 149, 0, 0, 1, false))
            PacketProcessor.enqueue(Packet.Ping(p))
            PacketProcessor.processQueue()
            assertTrue(p.session.lastPing > 0, "the packets after them ran")
            assertEquals(1, p.inventory[0]?.id, "the drag under the chatbox was dropped")
        }
    }

    /** A zone hears every button, its interface open or not: Waterbirth's dungeon warning lets a player in only from the
     *  warning itself. */
    @Test fun waterbirthsWarningLetsInOnlyWhenOpen() {
        val zone = content.area.waterbirth.WaterBirthIslandZone()
        TestUtils.getMockPlayer("waterbirth").use { p ->
            p.properties.teleportLocation = null
            zone.actionButton(p, 574, 17, -1, -1, 155)
            assertNull(p.properties.teleportLocation, "Yes with the warning never opened")
            p.interfaceManager.open(core.game.component.Component(574))
            zone.actionButton(p, 574, 17, -1, -1, 155)
            assertEquals(Location.create(2443, 10146, 0), p.properties.teleportLocation)
        }
    }
    /** A backpack's worth of drops in one tick all go through (the client's Drop all sends them at once): the drop
     *  packet's cap is the backpack's size, the other packets' 10 a tick. */
    @Test fun aBackpackOfDropsGoesInOneTick() {
        core.game.global.action.DropListener().defineListeners()
        TestUtils.getMockPlayer("drop-all").use { p ->
            p.inventory.clear()
            repeat(28) { p.inventory.add(Item(org.rs09.consts.Items.LOGS_1511)) }
            val buf = java.nio.ByteBuffer.allocate(28 * 9)
            for (slot in 0 until 28) { // ITEM_ACTION_5: item and slot as shortA, the component as intB
                buf.put(135.toByte())
                for (v in intArrayOf(org.rs09.consts.Items.LOGS_1511, slot)) { buf.put((v shr 8).toByte()); buf.put((v + 128).toByte()) }
                val hash = 149 shl 16
                buf.put((hash shr 16).toByte()); buf.put((hash shr 24).toByte()); buf.put(hash.toByte()); buf.put((hash shr 8).toByte())
            }
            buf.flip()
            p.session.setObject(p) // the session's player, as a login sets it
            core.net.event.GameReadEvent(p.session, buf).read(p.session, buf)
            TestUtils.advanceTicks(2, false)
            assertEquals(0, p.inventory.getAmount(org.rs09.consts.Items.LOGS_1511))
        }
    }
}
