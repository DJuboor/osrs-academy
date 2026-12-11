package tests

import TestUtils
import core.game.node.item.Item
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** An item option acts on the backpack's item only, and the bank takes a drag only while it is open. */
class ItemSourceTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun anItemOptionOrUseWithIsAnsweredFromTheBackpackOnly() {
        TestUtils.getMockPlayer("itemsource").use { player ->
            // the backpack's interface names the backpack
            assertSame(player.inventory, PacketProcessor.getLikelyContainerForIface(player, 149))
            // the bank's and the worn-items screen's name nothing: before, a Drink naming the bank ran the backpack's
            // handler on the bank slot's potion, which left its next dose in the backpack slot of that number
            assertNull(PacketProcessor.getLikelyContainerForIface(player, 762))
            assertNull(PacketProcessor.getLikelyContainerForIface(player, 667))
            // and the packet itself leaves both containers as they were
            player.bank.add(Item(Items.STRENGTH_POTION4_113))
            PacketProcessor.enqueue(Packet.ItemAction(player, 0, Items.STRENGTH_POTION4_113, 0, 762, 0))
            TestUtils.advanceTicks(3, false)
            assertNull(player.inventory.get(0))
            assertEquals(Items.STRENGTH_POTION4_113, player.bank.get(0).id)
        }
    }

    @Test fun aBackpackItemIsDraggedIntoTheBankOnlyWhileTheBankIsOpen() {
        TestUtils.getMockPlayer("itemsourcebank").use { player ->
            player.inventory.add(Item(Items.LOBSTER_379))
            val drag = { PacketProcessor.enqueue(Packet.SlotSwitchMultiComponent(player, 763, 0, 0, 762, 41, 0)); PacketProcessor.processQueue() }
            drag()
            assertEquals(0, player.bank.getAmount(Items.LOBSTER_379), "no bank is open: nothing is deposited")
            player.interfaceManager.open(core.game.component.Component(762))
            drag()
            assertEquals(1, player.bank.getAmount(Items.LOBSTER_379))
        }
    }
}
