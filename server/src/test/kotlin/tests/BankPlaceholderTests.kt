package tests

import TestUtils
import core.game.node.item.Item
import content.skill.skillcapes.MaxCape
import content.skill.skillcapes.MaxHood
import content.skill.slayer.SlayerHelmetRing
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The academy's bank placeholders (BankContainer, toggled by the client's OSRS button bar). */
class BankPlaceholderTests {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    private val player = TestUtils.getMockPlayer("placeholders")

    @BeforeEach fun beforeEach() {
        player.inventory.clear()
        player.bank.clear()
        player.bank.add(Item(Items.COINS_995, 10), Item(Items.DIAMOND_1601, 1), Item(Items.RUBY_1603, 2))
        player.setAttribute("/save:academy:bank-placeholders", true)
    }

    @Test fun emptyingASlotLeavesAPlaceholderTheNextDepositFills() {
        player.bank.takeItem(1, 1)
        Assertions.assertEquals(Items.DIAMOND_1601, player.bank.get(1)?.id)
        Assertions.assertEquals(0, player.bank.get(1)?.amount)
        Assertions.assertEquals(1, player.inventory.getAmount(Items.DIAMOND_1601))
        player.bank.addItem(player.inventory.getSlot(Item(Items.DIAMOND_1601)), 1)
        Assertions.assertEquals(1, player.bank.get(1)?.amount)
    }

    @Test fun aChargedItemsPlaceholderIsItsEmptyOnesTooAndBack() {
        val (empty, charged) = Item(content.boss.zulrah.ZulrahItems.BLOWPIPE_EMPTY) to Item(content.boss.zulrah.ZulrahItems.BLOWPIPE, 1, 614)
        player.bank.add(Item(empty.id))
        for ((out, back) in listOf(empty to charged, charged to empty)) {
            player.bank.takeItem(3, 1)
            Assertions.assertEquals(0, player.bank.get(3)?.amount)
            player.inventory.clear()
            player.bank.deposit(back, true)
            Assertions.assertEquals(back.id, player.bank.get(3)?.id, "${out.id}'s slot takes ${back.id}")
            Assertions.assertEquals(back.charge, player.bank.get(3)?.charge)
            Assertions.assertEquals(4, player.bank.toArray().count { it != null })
        }
    }

    @Test fun releaseRemovesPlaceholders() {
        player.bank.takeItem(1, 1)
        player.bank.takeItem(2, 2)
        Assertions.assertEquals(2, player.bank.releasePlaceholders())
        Assertions.assertEquals(1, player.bank.toArray().filterNotNull().size)
    }

    @Test fun insertingPastAPlaceholderKeepsIt() {
        player.bank.takeItem(1, 1) // a diamond placeholder at slot 1
        player.bank.insert(2, 0, false) // the ruby to the front, across the placeholder
        Assertions.assertEquals(Items.RUBY_1603, player.bank.get(0)?.id)
        Assertions.assertEquals(Items.COINS_995, player.bank.get(1)?.id)
        Assertions.assertEquals(Items.DIAMOND_1601, player.bank.get(2)?.id)
        Assertions.assertEquals(0, player.bank.get(2)?.amount)
        player.bank.shift()
        Assertions.assertEquals(Items.DIAMOND_1601, player.bank.get(2)?.id, "a shift keeps the placeholder in its place")
    }

    @Test fun swappingWithAPlaceholderKeepsIt() {
        player.bank.takeItem(1, 1)
        val coins = player.bank.get(0)
        val placeholder = player.bank.get(1)
        player.bank.replace(placeholder, 0, false)
        player.bank.replace(coins, 1, false)
        Assertions.assertEquals(Items.DIAMOND_1601, player.bank.get(0)?.id)
        Assertions.assertEquals(0, player.bank.get(0)?.amount)
        Assertions.assertEquals(Items.COINS_995, player.bank.get(1)?.id)
    }

    @Test fun insertingAcrossTabsMovesTheItemIntoTheOtherTab() {
        player.bank.clear()
        for (id in listOf(Items.COINS_995, Items.DIAMOND_1601, Items.RUBY_1603, Items.EMERALD_1605, Items.SAPPHIRE_1607, Items.LOBSTER_379)) player.bank.add(Item(id, 1))
        val starts = player.bank.tabStartSlot // tab 0: slots 0-2, tab 1: slots 3-5
        starts[0] = 0; starts[1] = 3; for (t in 2..10) starts[t] = 6
        player.bank.insertItem(1, 4) // the diamond into tab 1, among its items
        Assertions.assertEquals(Items.DIAMOND_1601, player.bank.get(4)?.id)
        Assertions.assertEquals(1, player.bank.getTabByItemSlot(4), "it is in the tab it was dropped in")
        Assertions.assertEquals(2, player.bank.getItemsInTab(0))
        Assertions.assertEquals(4, player.bank.getItemsInTab(1))
        Assertions.assertEquals(0, player.bank.getTabByItemSlot(1), "the ruby stays in tab 0")
        player.bank.insertItem(4, 0) // and back to the front of tab 0
        Assertions.assertEquals(Items.DIAMOND_1601, player.bank.get(0)?.id)
        Assertions.assertEquals(3, player.bank.getItemsInTab(0))
        Assertions.assertEquals(3, player.bank.getItemsInTab(1))
    }

    @Test fun aRecolouredMaxCapeFillsTheOldColoursPlaceholder() {
        player.bank.add(Item(MaxCape.CAPE))
        player.bank.takeItem(3, 1) // a red cape placeholder at slot 3
        MaxCape.recolour(player, player.inventory[player.inventory.getSlot(Item(MaxCape.CAPE))], "Blue")
        val blue = MaxCape.COLOURS.getValue("Blue")
        player.bank.addItem(player.inventory.getSlot(Item(blue)), 1)
        Assertions.assertEquals(blue, player.bank.get(3)?.id, "the blue cape went into the red one's slot")
        Assertions.assertEquals(1, player.bank.get(3)?.amount)
        Assertions.assertEquals(4, player.bank.toArray().filterNotNull().size)
        player.bank.takeItem(3, 1)
        Assertions.assertEquals(blue, player.bank.get(3)?.id, "the placeholder shows the colour last deposited")
        Assertions.assertEquals(0, player.bank.get(3)?.amount)
    }

    /** Banks [item], withdraws it (leaving its placeholder at slot 3), sets its charge to [charge], deposits it back. */
    /** A ring of kinship set to another class is another item, and opened a slot of its own. */
    @Test fun aRingOfKinshipOfAnotherClassFillsTheRingsPlaceholder() {
        val kins = content.minigame.dungeoneering.KinshipClasses.Kin.values()
        player.bank.add(Item(kins[0].ring))
        player.bank.takeItem(3, 1)
        player.inventory.add(Item(kins[1].ring))
        player.bank.addItem(player.inventory.getSlot(Item(kins[1].ring)), 1)
        Assertions.assertEquals(kins[1].ring, player.bank.get(3)?.id, "the other class's ring went into the ring's slot")
        Assertions.assertEquals(4, player.bank.toArray().filterNotNull().size)
    }

    private fun roundTrip(item: Item, charge: Int) {
        player.bank.add(item)
        player.bank.takeItem(3, 1)
        val slot = player.inventory.getSlot(Item(item.id))
        player.inventory[slot].charge = charge
        player.bank.addItem(slot, 1)
        Assertions.assertEquals(item.id, player.bank.get(3)?.id, "it went back into its placeholder")
        Assertions.assertEquals(1, player.bank.get(3)?.amount)
        Assertions.assertEquals(charge, player.bank.get(3)?.charge, "it kept its charge")
        Assertions.assertEquals(4, player.bank.toArray().filterNotNull().size, "no second slot")
    }

    @Test fun aFireMaxHoodFillsItsPlaceholder() = roundTrip(Item(MaxCape.FIRE_HOOD), 1000)

    @Test fun aFireMaxHoodWithAHelmetFillsItsPlaceholderAndKeepsTheHelmet() =
        roundTrip(Item(MaxCape.FIRE_HOOD), MaxHood.HELMET + 5) // a slayer helmet (ring) with 5 charges fitted

    @Test fun aBlueFireMaxHoodWithAHelmetFillsItsPlaceholder() =
        roundTrip(Item(MaxCape.FIRE_COLOURS.getValue("Blue") + 1, 1, MaxHood.HELMET), MaxHood.HELMET + 1000) // plain helmet, then (e)

    @Test fun aChargedSlayerHelmetRingFillsItsPlaceholder() = roundTrip(Item(SlayerHelmetRing.HELM, 1, 8), 3)

    @Test fun aFireMaxCapeFillsItsPlaceholder() = roundTrip(Item(MaxCape.FIRE_CAPE), 1000)

    /** One item at another charge is a stack of its own: beside the one that is there, in its tab, and each comes out as it went in. */
    @Test fun aStackAtAnotherChargeGoesBesideTheOneInItsTab() {
        for (placeholders in listOf(true, false)) for (tabbed in listOf(true, false)) {
            val case = "placeholders $placeholders, tabbed $tabbed"
            val bank = player.bank
            bank.clear()
            player.inventory.clear()
            player.setAttribute("/save:academy:bank-placeholders", placeholders)
            for (id in listOf(Items.COINS_995, Items.DIAMOND_1601)) bank.add(Item(id, 1))
            bank.add(Item(SlayerHelmetRing.HELM, 1, 8))
            for (id in listOf(Items.RUBY_1603, Items.EMERALD_1605, Items.LOBSTER_379)) bank.add(Item(id, 1))
            val starts = bank.tabStartSlot // tabbed: the coins in tab 1, the diamond to the ruby in tab 2, the rest in none
            starts.fill(0)
            if (tabbed) { starts[2] = 1; for (t in 3..10) starts[t] = 4 }
            bank.tabIndex = 0
            fun tab(id: Int) = bank.getTabByItemSlot(bank.getSlot(Item(id)))
            val tabs = listOf(Items.COINS_995, Items.DIAMOND_1601, Items.RUBY_1603, Items.EMERALD_1605, Items.LOBSTER_379).associateWith(::tab)
            player.inventory.add(Item(SlayerHelmetRing.HELM, 1, 3))
            Assertions.assertEquals(1, bank.addItem(player.inventory.getSlot(Item(SlayerHelmetRing.HELM)), 1), case)
            Assertions.assertEquals(listOf(8, 3), listOf(2, 3).map { bank.get(it).takeIf { it.id == SlayerHelmetRing.HELM }?.charge }, "$case: side by side")
            Assertions.assertEquals(bank.getTabByItemSlot(2), bank.getTabByItemSlot(3), "$case: in one tab")
            for ((id, was) in tabs) Assertions.assertEquals(was, tab(id), "$case: $id stays in its tab")
            Assertions.assertEquals(7, bank.itemCount(), case)
            bank.takeItem(3, 1)
            bank.takeItem(2, 1)
            Assertions.assertEquals(listOf(3, 8), player.inventory.toArray().filterNotNull().map { it.charge }, "$case: each with its own charge")
            for ((id, was) in tabs) Assertions.assertEquals(was, tab(id), "$case: $id stays in its tab when they are out")
            for (slot in 0..1) bank.addItem(slot, 1)
            Assertions.assertEquals(listOf(3, 8), bank.toArray().filterNotNull().filter { it.id == SlayerHelmetRing.HELM && it.amount == 1 }.map { it.charge }.sorted(), "$case: and back")
            Assertions.assertEquals(7, bank.itemCount(), "$case: no place more")
        }
    }

    @Test fun withPlaceholdersOffTheSlotCloses() {
        player.setAttribute("/save:academy:bank-placeholders", false)
        player.bank.takeItem(1, 1)
        Assertions.assertEquals(Items.RUBY_1603, player.bank.get(1)?.id)
    }
}
