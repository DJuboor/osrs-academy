package tests

import TestUtils
import core.api.sendDialogue
import core.game.container.Container
import core.game.container.ContainerEvent
import core.game.container.ContainerListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.net.packet.PacketProcessor
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** An inventory drag while a chatbox is open ("You open the mystery box and find..."): the client moves the item on its
 *  own screen before it tells the server, so the server either does the same move or sends the inventory as it is.
 *  A drag to an empty slot was read back to front and dropped in silence: the screen showed the item in a slot the
 *  server held empty, and the next log chopped drew over it until a bank was opened. */
class InventoryDragTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** What the client shows of the inventory: its own drags at once, then whatever the server sends. */
    private class Screen(val inv: Container) : ContainerListener {
        val slots = arrayOfNulls<Item>(28)
        override fun update(c: Container, event: ContainerEvent) {
            for (slot in event.slots) slots[slot] = event.items[slot].takeIf { it !== ContainerEvent.NULL_ITEM }
        }
        override fun refresh(c: Container) { for (i in slots.indices) slots[i] = c.get(i) }
        fun drag(from: Int, to: Int) { val item = slots[from]; slots[from] = slots[to]; slots[to] = item }
        fun shown() = slots.map { it?.let { i -> i.id to i.amount } }
        fun held() = (0 until 28).map { inv.get(it)?.let { i -> i.id to i.amount } }
    }

    private fun screen(p: Player): Screen = Screen(p.inventory).also { p.inventory.register(it); p.inventory.refresh() }

    private fun drag(p: Player, s: Screen, from: Int, to: Int) {
        s.drag(from, to)
        PacketProcessor.switchItem(from, to, p.inventory, false, p)
    }

    @Test fun aDragToAnEmptySlotWithAChatboxOpenIsDone() {
        TestUtils.getMockPlayer("dragchat").use { p ->
            val s = screen(p)
            p.inventory.add(Item(Items.BOW_STRING_1778, 35))
            sendDialogue(p, "You open the mystery box and find 35x bow string!")
            assertTrue(p.interfaceManager.hasChatbox())
            drag(p, s, 0, 1)
            assertEquals(Items.BOW_STRING_1778, p.inventory.getId(1), "the notes moved to the slot they were dragged to")
            assertNull(p.inventory.get(0))
            p.inventory.add(Item(Items.LOGS_1511))
            assertEquals(s.held(), s.shown(), "the screen shows what is held, the notes and the log")
            assertEquals(35, p.inventory.getAmount(Items.BOW_STRING_1778))
        }
    }

    @Test fun aSwapWithAChatboxOpenIsDone() {
        TestUtils.getMockPlayer("dragswap").use { p ->
            val s = screen(p)
            p.inventory.add(Item(Items.BOW_STRING_1778, 35)); p.inventory.add(Item(Items.LOGS_1511))
            sendDialogue(p, "You open the mystery box and find 35x bow string!")
            drag(p, s, 0, 1)
            assertEquals(Items.LOGS_1511, p.inventory.getId(0))
            assertEquals(Items.BOW_STRING_1778, p.inventory.getId(1))
            assertEquals(s.held(), s.shown())
        }
    }

    @Test fun aDragTheServerHasNothingForPutsTheScreenRight() {
        TestUtils.getMockPlayer("dragnone").use { p ->
            val s = screen(p)
            p.inventory.add(Item(Items.BOW_STRING_1778, 35))
            // the screen is behind: it still shows something in slot 3 that the server no longer holds there
            s.slots[3] = Item(Items.LOGS_1511)
            drag(p, s, 3, 5)
            assertEquals(s.held(), s.shown(), "a drag that isn't done is answered with the inventory as it is")
        }
    }
}
