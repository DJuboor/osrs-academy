package tests

import TestUtils
import core.game.node.item.Item
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The academy's bank tabs: a tab dragged onto another, and the "new" tab new items go to while viewing all. */
class BankTabTests {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    private val player = TestUtils.getMockPlayer("banktabs")
    private val bank get() = player.bank
    private val ids = listOf(Items.COINS_995, Items.DIAMOND_1601, Items.RUBY_1603, Items.EMERALD_1605, Items.SAPPHIRE_1607, Items.LOBSTER_379)

    /** Tab 1: coins, diamond. Tab 2: ruby. Tab 3: emerald, sapphire. After the tabs: lobster. */
    @BeforeEach fun beforeEach() {
        player.interfaceManager.open(core.game.component.Component(762)) // a drag is taken only with the bank open
        player.inventory.clear()
        bank.clear()
        player.removeAttribute("/save:academy:bank-new-tab")
        player.removeAttribute("/save:academy:bank-placeholders")
        for (id in ids) bank.add(Item(id, 1))
        val starts = bank.tabStartSlot
        starts[0] = 0; starts[1] = 0; starts[2] = 2; starts[3] = 3
        for (t in 4..10) starts[t] = 5
        bank.tabIndex = 10
    }

    private fun tab(t: Int) = (0 until bank.getItemsInTab(t)).map { bank.get(bank.tabStartSlot[t] + it)?.id }

    private fun deposit(id: Int) {
        player.inventory.add(Item(id, 1))
        bank.addItem(player.inventory.getSlot(Item(id, 1)), 1)
    }

    @Test fun aTabDraggedOntoAnEarlierOneTakesItsPlaceWithItsItems() {
        bank.moveTab(3, 1)
        Assertions.assertEquals(listOf(Items.EMERALD_1605, Items.SAPPHIRE_1607), tab(1))
        Assertions.assertEquals(listOf(Items.COINS_995, Items.DIAMOND_1601), tab(2))
        Assertions.assertEquals(listOf(Items.RUBY_1603), tab(3))
        Assertions.assertEquals(Items.LOBSTER_379, bank.get(5)?.id, "what follows the tabs stays")
    }

    @Test fun aStackDraggedOntoViewAllOfAFullBankKeepsItsNumber() {
        bank.add(Item(Items.COINS_995, 499))
        (1..20_000).asSequence().map { core.cache.def.impl.ItemDefinition.forId(it) }.filter { it.isUnnoted && it.id !in ids }.takeWhile { bank.freeSlots() > 0 }.forEach { bank.add(Item(it.id)) }
        Assertions.assertEquals(0, bank.freeSlots())
        bank.moveToTab(0, 10)
        Assertions.assertEquals(500, bank.toArray().filterNotNull().filter { it.id == Items.COINS_995 }.sumOf { it.amount })
        Assertions.assertEquals(0, bank.freeSlots())
    }

    @Test fun aTabDraggedOntoALaterOneTakesItsPlace() {
        bank.moveTab(1, 2)
        Assertions.assertEquals(listOf(Items.RUBY_1603), tab(1))
        Assertions.assertEquals(listOf(Items.COINS_995, Items.DIAMOND_1601), tab(2))
        Assertions.assertEquals(listOf(Items.EMERALD_1605, Items.SAPPHIRE_1607), tab(3))
    }

    @Test fun aTabDraggedOntoAnEmptyOneGoesToTheEnd() {
        bank.moveTab(1, 6)
        Assertions.assertEquals(listOf(Items.COINS_995, Items.DIAMOND_1601), tab(3))
        Assertions.assertEquals(0, bank.getItemsInTab(4))
    }

    @Test fun aPlaceholderMovesWithItsTab() {
        player.setAttribute("/save:academy:bank-placeholders", true)
        bank.takeItem(1, 1) // the diamond, a placeholder now
        bank.moveTab(1, 3)
        Assertions.assertEquals(listOf(Items.COINS_995, Items.DIAMOND_1601), tab(3))
        Assertions.assertEquals(0, bank.get(bank.tabStartSlot[3] + 1)?.amount)
    }

    @Test fun aNewItemMakesTheNewTabWhileViewingAll() {
        deposit(Items.BONES_526)
        Assertions.assertEquals(listOf(Items.BONES_526), tab(4))
        deposit(Items.ASHES_592)
        Assertions.assertEquals(listOf(Items.BONES_526, Items.ASHES_592), tab(4), "the next goes in the same tab")
        Assertions.assertEquals(Items.LOBSTER_379, bank.get(bank.tabStartSlot[10])?.id)
    }

    @Test fun anItemAlreadyBankedStaysInItsSlot() {
        bank.get(0)!!.amount = 5
        deposit(Items.COINS_995)
        Assertions.assertEquals(6, bank.get(0)?.amount)
        Assertions.assertEquals(0, bank.getItemsInTab(4), "no new tab for it")
    }

    @Test fun viewingATabANewItemGoesThere() {
        bank.tabIndex = 2
        deposit(Items.BONES_526)
        Assertions.assertEquals(listOf(Items.RUBY_1603, Items.BONES_526), tab(2))
    }

    @Test fun aBagEmptiedIntoTheBankViewingATabPutsNewItemsThere() {
        bank.tabIndex = 2
        val coal = content.skill.slayer.TypedStore({ true }, { 2 }, { 1000 })
        coal.add(Items.COAL_453, 30)
        coal.add(Items.LOBSTER_379, 2)
        content.skill.slayer.RewardMoves.bank(player, coal)
        Assertions.assertEquals(listOf(Items.RUBY_1603, Items.COAL_453), tab(2))
        Assertions.assertEquals(30, bank.getAmount(Items.COAL_453))
        Assertions.assertEquals(3, bank.getAmount(Items.LOBSTER_379), "banked already: onto its stack")
        Assertions.assertTrue(coal.contents.isEmpty())
    }

    @Test fun depositAllViewingATabPutsNewItemsThere() {
        bank.tabIndex = 2
        player.inventory.add(Item(Items.BONES_526, 1), Item(Items.ASHES_592, 1), Item(Items.LOBSTER_379, 1))
        core.api.dumpContainer(player, player.inventory)
        Assertions.assertEquals(listOf(Items.RUBY_1603, Items.BONES_526, Items.ASHES_592), tab(2))
        Assertions.assertEquals(2, bank.getAmount(Items.LOBSTER_379)) // banked already: onto its stack
    }

    @Test fun theNewMarkFollowsItsTabWhenItMoves() {
        deposit(Items.BONES_526) // the new tab is tab 4
        bank.moveTab(4, 1)
        deposit(Items.ASHES_592)
        Assertions.assertEquals(listOf(Items.BONES_526, Items.ASHES_592), tab(1))
    }

    @Test fun theNewMarkFollowsItsTabWhenAnEarlierOneCloses() {
        deposit(Items.BONES_526) // tab 4
        bank.collapseTab(2)
        deposit(Items.ASHES_592)
        Assertions.assertEquals(listOf(Items.BONES_526, Items.ASHES_592), tab(3))
    }

    private fun drag(fromInterface: Int, fromSlot: Int, toComponent: Int, toSlot: Int = 0) {
        PacketProcessor.enqueue(Packet.SlotSwitchMultiComponent(player, fromInterface, if (fromInterface == 762) 73 else 0, fromSlot, 762, toComponent, toSlot))
        PacketProcessor.processQueue()
    }
    private fun tabButton(tab: Int) = 41 - 2 * tab // 41 is View all
    private fun outsideTabs() = (bank.tabStartSlot[10] until bank.itemCount()).map { bank.get(it)?.id }
    private fun mark() = core.api.getVarp(player, 3403)

    /** "New" stood on a tab holding nothing, and on the next unused one. */
    @Test fun theNewMarkIsOnlyEverOnATabThatHoldsSomething() {
        bank.setNewItemsTab(6) // "New items here" on the + after the last tab
        Assertions.assertEquals(0, mark(), "an unused tab carries no mark")
        deposit(Items.BONES_526)
        Assertions.assertEquals(listOf(Items.BONES_526), tab(4), "the next new item makes that tab")
        Assertions.assertEquals(4, mark())
        drag(762, bank.tabStartSlot[4], tabButton(1)) // its only item dragged to tab 1
        Assertions.assertEquals(0, bank.getItemsInTab(4))
        Assertions.assertEquals(0, mark(), "the tab is gone, and its mark with it")
    }

    /**
     * A player's New tab counted six slots holding nothing ahead of its one item, which the bank
     * drew as six empty places. A bank saved like that opens whole, the mark and the view still on that tab.
     */
    @Test fun aTabCountingSlotsThatHoldNothingOpensWhole() {
        bank.replace(null, 5, false)
        bank.replace(Item(Items.LOBSTER_379, 1), 11, false)
        for (t in 5..10) bank.tabStartSlot[t] = 12 // tab 4: slots 5 to 11, six of them empty, then the lobster
        player.setAttribute("/save:academy:bank-new-tab", 4)
        bank.tabIndex = 4
        Assertions.assertTrue(bank.tidy())
        Assertions.assertEquals(listOf(Items.LOBSTER_379), tab(4))
        Assertions.assertEquals(listOf(5, 6), listOf(bank.tabStartSlot[4], bank.tabStartSlot[10]))
        Assertions.assertEquals(4, bank.tabIndex)
        deposit(Items.BONES_526)
        Assertions.assertEquals(listOf(Items.LOBSTER_379, Items.BONES_526), tab(4), "the next item goes right after it")
        Assertions.assertFalse(bank.tidy(), "a whole bank is left alone")
    }

    /** A tab that held only such slots is no tab: it goes, and the mark and the view that were on it. */
    @Test fun aTabOfOnlyEmptySlotsGoes() {
        bank.replace(null, 5, false)
        bank.replace(Item(Items.LOBSTER_379, 1), 6, false)
        for (t in 5..10) bank.tabStartSlot[t] = 6 // tab 4: slot 5, which holds nothing; the lobster after the tabs
        player.setAttribute("/save:academy:bank-new-tab", 4)
        bank.tabIndex = 4
        Assertions.assertTrue(bank.tidy())
        Assertions.assertEquals(0, bank.getItemsInTab(4))
        Assertions.assertEquals(listOf(Items.LOBSTER_379), outsideTabs())
        Assertions.assertEquals(10, bank.tabIndex, "the view goes back to all")
        bank.sendNewItemsTab()
        Assertions.assertEquals(0, mark())
    }

    /** With such a tab at the end, an item dropped on View all went into it, not out of the tabs. */
    @Test fun anItemDroppedOnViewAllLeavesItsTab() {
        drag(762, 3, tabButton(0)) // the emerald, from tab 3
        Assertions.assertEquals(listOf(Items.SAPPHIRE_1607), tab(3))
        Assertions.assertEquals(listOf(Items.LOBSTER_379, Items.EMERALD_1605), outsideTabs())
        bank.takeItem(bank.getSlot(Item(Items.LOBSTER_379)), 1)
        bank.takeItem(bank.getSlot(Item(Items.EMERALD_1605)), 1) // nothing outside the tabs now
        drag(762, 2, tabButton(0)) // the ruby, tab 2's only item
        Assertions.assertEquals(listOf(Items.RUBY_1603), outsideTabs())
        Assertions.assertEquals(listOf(Items.SAPPHIRE_1607), tab(2), "tab 3 moved down into the closed tab's place")
    }

    @Test fun anItemTakenBehindTheBanksBackClosesItsSlotAndItsEmptiedTab() {
        Assertions.assertTrue(bank.remove(Item(Items.RUBY_1603, 1))) // as a quest's bank.remove: tab 2's only item
        Assertions.assertEquals(listOf(Items.EMERALD_1605, Items.SAPPHIRE_1607), tab(2))
        Assertions.assertEquals(listOf(Items.LOBSTER_379), outsideTabs())
        Assertions.assertFalse(bank.tidy())
    }

    @Test fun theViewLeavesATabThatCloses() {
        bank.tabIndex = 2
        bank.takeItem(2, 1) // the ruby: tab 2 is empty and closes
        Assertions.assertEquals(10, bank.tabIndex, "viewing all, not a tab that is no longer there")
        bank.tabIndex = 2 // the old tab 3
        bank.collapseTab(1)
        Assertions.assertEquals(1, bank.tabIndex, "the view stays on its tab as an earlier one closes")
    }

    @Test fun onlyTheBanksOwnItemsMoveAndOnlyOntoItems() {
        val before = (0 until 6).map { bank.get(it)?.id }
        drag(763, 1, 73, 4) // a backpack slot dropped on the bank's items
        drag(763, 1, tabButton(3))
        drag(762, 1, 73, 40) // dropped past the items
        drag(762, 40, 73, 1) // from a slot holding nothing
        Assertions.assertEquals(before, (0 until 6).map { bank.get(it)?.id })
        Assertions.assertEquals(listOf(2, 1, 2), (1..3).map { bank.getItemsInTab(it) })
    }

    /**
     * What first put a player's tabs out: his first saved bank has 56 items and a tab 3
     * of 11 slots, every one empty. A backpack item dropped on a tab was read as the bank's slot of that
     * number; a backpack slot past the bank's items is an empty bank slot, and each such drop inserted it into the tab
     * and moved the later tabs' starts on by one, while the item stayed in the backpack to be dropped again.
     */
    @Test fun aBackpackItemDroppedOnATabAddsNoEmptySlotToIt() {
        player.inventory.add(Item(Items.BONES_526, 1))
        repeat(11) { drag(763, 20, tabButton(3)) } // backpack slot 20: the bank holds 6 items
        Assertions.assertEquals(listOf(Items.EMERALD_1605, Items.SAPPHIRE_1607), tab(3))
        Assertions.assertEquals(listOf(Items.LOBSTER_379), outsideTabs())
        Assertions.assertFalse(bank.tidy(), "the tabs and the items agree")
    }

    /**
     * As OSRS: a backpack item dragged onto a tab is deposited into that tab, all of it, at the tab's end; one banked
     * in another tab already moves there with it. The bank's item of the backpack slot's number (the diamond) stays.
     */
    @Test fun aBackpackItemDraggedOntoATabIsDepositedIntoIt() {
        player.inventory.add(Item(Items.LOBSTER_379, 1)) // backpack slot 0
        player.inventory.add(Item(Items.FEATHER_314, 3)) // slot 1: not banked
        player.inventory.add(Item(Items.EMERALD_1605, 1)) // slot 2: banked in tab 3
        drag(763, 1, tabButton(3))
        Assertions.assertEquals(listOf(Items.EMERALD_1605, Items.SAPPHIRE_1607, Items.FEATHER_314), tab(3))
        Assertions.assertEquals(3, bank.getAmount(Items.FEATHER_314))
        Assertions.assertEquals(listOf(Items.COINS_995, Items.DIAMOND_1601), tab(1))
        drag(763, 2, tabButton(1))
        Assertions.assertEquals(listOf(Items.COINS_995, Items.DIAMOND_1601, Items.EMERALD_1605), tab(1))
        Assertions.assertEquals(2, bank.getAmount(Items.EMERALD_1605))
        Assertions.assertEquals(listOf(Items.SAPPHIRE_1607, Items.FEATHER_314), tab(3))
        drag(763, 0, tabButton(2)) // the lobster, from outside the tabs
        Assertions.assertEquals(listOf(Items.RUBY_1603, Items.LOBSTER_379), tab(2))
        Assertions.assertEquals(0, player.inventory.itemCount(), "all of each went in")
        Assertions.assertFalse(bank.tidy())
    }

    /** Onto the "+" after the last tab: a new tab with the item; onto View all: out of the tabs. */
    @Test fun aBackpackItemDraggedOntoTheNewTabOrViewAll() {
        player.inventory.add(Item(Items.BONES_526, 1))
        player.inventory.add(Item(Items.RUBY_1603, 1))
        drag(763, 0, tabButton(4))
        Assertions.assertEquals(listOf(Items.BONES_526), tab(4))
        drag(763, 1, tabButton(0)) // the ruby: tab 2's only item, so tab 2 closes
        Assertions.assertEquals(listOf(Items.LOBSTER_379, Items.RUBY_1603), outsideTabs())
        Assertions.assertEquals(2, bank.getAmount(Items.RUBY_1603))
        Assertions.assertEquals(listOf(Items.BONES_526), tab(3))
        Assertions.assertFalse(bank.tidy())
    }

    @Test fun newItemsHereChoosesATabAndViewAllTurnsItOff() {
        bank.setNewItemsTab(2)
        deposit(Items.BONES_526)
        Assertions.assertEquals(listOf(Items.RUBY_1603, Items.BONES_526), tab(2))
        bank.setNewItemsTab(0)
        deposit(Items.ASHES_592)
        Assertions.assertEquals(listOf(Items.RUBY_1603, Items.BONES_526), tab(2))
        Assertions.assertEquals(0, bank.getItemsInTab(4))
    }
}
