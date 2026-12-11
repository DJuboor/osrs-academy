package tests

import TestUtils
import content.interfaces.BankPresets
import content.interfaces.BankTabIcons
import core.api.getVarp
import core.game.component.Component
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** A bank tab's chosen icon (content.interfaces.BankTabIcons). */
class BankTabIconsTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test fun aTabKeepsTheItemChosenForItUntilFirstSlotIsChosenFollowingItsTab() {
        val player = TestUtils.getMockPlayer("banktabicons")
        val bank = player.bank
        player.interfaceManager.open(Component(BankPresets.BANK))
        for (id in listOf(Items.BRONZE_BAR_2349, Items.RUNITE_BAR_2363, Items.LOGS_1511, Items.MAGIC_LOGS_1513, Items.COPPER_ORE_436)) bank.add(Item(id, 1))
        val starts = bank.tabStartSlot
        starts[0] = 0; starts[1] = 0; starts[2] = 2
        for (t in 3..10) starts[t] = 4 // tab 1: the bars, tab 2: the logs, after the tabs: the ore
        fun icon(tab: Int) = getVarp(player, BankTabIcons.VARP_ICON + tab - 1)
        fun choose(choice: Int) = BankPresets.click(player, BankPresets.PICK, 155, choice)

        BankTabIcons.open(player, 2)
        Assertions.assertEquals(BankTabIcons.PICKER + 2, getVarp(player, BankPresets.VARP_PICKER), "Change icon opens the picker for that tab")
        choose(BankPresets.PICK_ITEM + Items.RUNITE_BAR_2363)
        Assertions.assertEquals(0, icon(2), "an item of another tab is no choice")
        choose(BankPresets.PICK_ITEM + Items.MAGIC_LOGS_1513)
        Assertions.assertEquals(listOf(0, Items.MAGIC_LOGS_1513 + 1), listOf(icon(1), icon(2)), "tab 2 shows the magic logs, tab 1 its first slot")
        Assertions.assertEquals(0, getVarp(player, BankPresets.VARP_PICKER), "a choice closes the picker")

        bank.collapseTab(1)
        Assertions.assertEquals(Items.MAGIC_LOGS_1513 + 1, icon(1), "the logs' tab became tab 1 and kept its icon")

        BankTabIcons.open(player, 1)
        choose(BankTabIcons.FIRST_SLOT)
        Assertions.assertEquals(0, icon(1), "First slot")

        BankTabIcons.open(player, 1)
        choose(BankPresets.PICK_ITEM + Items.MAGIC_LOGS_1513)
        Assertions.assertEquals(Items.MAGIC_LOGS_1513 + 1, icon(1))
        bank.remove(Item(Items.MAGIC_LOGS_1513, 1))
        Assertions.assertEquals("", player.getAttribute("/save:academy:bank-tab-icons", ""), "gone from the bank with no placeholder: forgotten")
        Assertions.assertEquals(0, icon(1))
    }
}
