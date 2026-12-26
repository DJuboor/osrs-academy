package core.live

import MockSession
import TestUtils
import content.event.random.RandomEvents
import content.event.random.StrangeBox
import core.ServerConstants
import core.api.addItem
import core.api.amountInInventory
import core.api.freeSlots
import core.cache.def.impl.ItemDefinition
import core.game.shops.Shop
import core.game.system.SystemManager
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.live.Update

/** A world's own dials (world.strange_box, update_chat_line, shop_prices_from_value), each today's behaviour unless set. */
class WorldDialsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun <T> dial(set: () -> Unit, reset: () -> Unit, block: () -> T): T = try { set(); block() } finally { reset() }

    @Test fun theDialsAreTodaysBehaviourUnlessSet() {
        assertTrue(ServerConstants.STRANGE_BOX && ServerConstants.UPDATE_CHAT_LINE && ServerConstants.ZULRAH_EXIT_SCROLL && !ServerConstants.SHOP_PRICES_FROM_VALUE)
    }

    @Test fun withTheStrangeBoxOffItIsNeverRolledAndAHeldOneOpensToAPrizeOrDropsAway() =
        dial({ ServerConstants.STRANGE_BOX = false }, { ServerConstants.STRANGE_BOX = true }) {
            repeat(500) { assertFalse(RandomEvents.getNonSkillRandom() == RandomEvents.STRANGE_BOX) }
            TestUtils.getMockPlayer("dial_boxopen").use { p ->
                addItem(p, Items.STRANGE_BOX_3062)
                StrangeBox.openWithoutPuzzle(p)
                assertEquals(0, amountInInventory(p, Items.STRANGE_BOX_3062))
                assertTrue(freeSlots(p) < 28, "the prize")
            }
            content.event.random.StrangeBoxListeners().defineListeners() // the box's own drop, not the generic queued one
            TestUtils.getMockPlayer("dial_boxdrop").use { p ->
                addItem(p, Items.STRANGE_BOX_3062)
                core.game.interaction.InteractionListeners.run(Items.STRANGE_BOX_3062, core.game.interaction.IntType.ITEM, "drop", p, p.inventory.get(p.inventory.getSlot(core.game.node.item.Item(Items.STRANGE_BOX_3062))))
                assertEquals(0, amountInInventory(p, Items.STRANGE_BOX_3062), "gone, and no other appears")
            }
        }

    @Test fun withTheStrangeBoxOnItIsStillRolled() {
        assertTrue((1..2000).any { RandomEvents.getNonSkillRandom() == RandomEvents.STRANGE_BOX })
    }

    private fun messages(s: MockSession) = s.getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) }

    private fun countdownLines(): List<String> = TestUtils.getMockPlayer("dial_update").use { p ->
        val s = p.details.session as MockSession
        try {
            PacketWriteQueue.flush(); s.receivedPackets.clear()
            assertEquals(180, Update.countdown(180, "nightly maintenance"))
            assertTrue(SystemManager.isUpdating(), "the timer runs")
            PacketWriteQueue.flush()
            messages(s).filter { it.contains("Update in") }
        } finally {
            try { SystemManager.getUpdater().cancel() } catch (_: IllegalThreadStateException) {}
        }
    }

    @Test fun anUpdatesChatLineIsSaidUnlessTheDialIsOff() {
        assertEquals(1, countdownLines().size)
        dial({ ServerConstants.UPDATE_CHAT_LINE = false }, { ServerConstants.UPDATE_CHAT_LINE = true }) {
            assertEquals(emptyList<String>(), countdownLines(), "the timer alone says it")
        }
    }

    @Test fun shopsPriceFromTheStorePriceUnlessTheDialSaysTheItemsValue() {
        val def = ItemDefinition()
        def.value = 144 // a remap from the cache's 1, which the definition keeps as its store price
        assertEquals(1, Shop.basePrice(def))
        dial({ ServerConstants.SHOP_PRICES_FROM_VALUE = true }, { ServerConstants.SHOP_PRICES_FROM_VALUE = false }) {
            assertEquals(144, Shop.basePrice(def))
        }
    }
}
