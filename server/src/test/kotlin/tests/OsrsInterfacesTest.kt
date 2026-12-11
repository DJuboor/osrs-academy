package tests

import TestUtils
import content.skill.summoning.SpiritWolfNPC
import core.api.getVarp
import core.game.node.item.Item
import content.interfaces.BankWorn
import content.interfaces.EquipStats
import content.interfaces.FamiliarPane
import content.skill.skillcapes.ScrollStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** The OSRS interfaces the academy client draws (content.interfaces): the bonus list, the death risk, the bank's worn items, the familiar pane. */
class OsrsInterfacesTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    @Test fun bonusLinesInOsrsWordingAndOrder() {
        val bonuses = intArrayOf(0, 67, -2, -46, 3, 202, 214, 195, -26, 207, 0, 72, 4, 1, 10)
        val lines = EquipStats.lines(bonuses, 1.15, 1.1667, 4, true, 600)
        assertEquals(19, lines.size)
        assertEquals(listOf("Stab: +0", "Slash: +67", "Crush: -2", "Magic: -46", "Range: +3"), lines.subList(0, 5))
        assertEquals("Summoning: +0", lines[10])
        assertEquals(listOf("Melee strength: +72", "Ranged strength: +10", "Magic damage: +1", "Prayer: +4"), lines.subList(11, 15))
        assertEquals(listOf("Undead: +15%", "Slayer: +16.67%", "Base: 2.4s", "Actual: 1.8s"), lines.subList(15, 19))
        assertEquals("Base: 0.4s", EquipStats.lines(bonuses, 1.0, 1.0, 4, false, 100)[17], "seconds of this world's tick")
    }

    @Test fun riskCountsANoteAtItsItemsPrice() {
        val items = listOf(Item(Items.LOBSTER_379, 2), Item(Items.LOBSTER_380, 3), Item(Items.COINS_995, 100))
        val worth = EquipStats.riskValue(items) { id -> when (id) { Items.COINS_995 -> 1; Items.LOBSTER_379 -> 150; else -> 999 } }
        assertEquals(5L * 150 + 100, worth)
    }

    @Test fun callFollowerBringsTheFollowerToThePlayer() {
        TestUtils.getMockPlayer("callfollower").use { player ->
            assertEquals(false, EquipStats.callFollower(player), "nothing out")
            val wolf = SpiritWolfNPC(player, NPCs.SPIRIT_WOLF_6829)
            wolf.location = player.location.transform(10, 0, 0)
            player.familiarManager.familiar = wolf
            assertEquals(true, EquipStats.callFollower(player))
            assertNotNull(wolf.properties.teleportLocation, "called to the player's side")
        }
    }

    @Test fun bankWornPanelTogglesAndRemovesToTheInventory() {
        val player = TestUtils.getMockPlayer("bankworn")
        player.equipment.replace(Item(Items.RUNE_SCIMITAR_1333), 3)
        BankWorn.click(player, BankWorn.TOGGLE, 155)
        assertEquals(1, getVarp(player, BankWorn.VARP_OPEN))
        BankWorn.click(player, BankWorn.SLOT + 3, 155)
        assertNull(player.equipment.get(3))
        assertEquals(1, player.inventory.getAmount(Items.RUNE_SCIMITAR_1333))
        BankWorn.click(player, BankWorn.TOGGLE, 155)
        assertEquals(0, getVarp(player, BankWorn.VARP_OPEN))
    }

    @Test fun paneQuantityAndTheScrollStoreGetTheirClicks() {
        val player = TestUtils.getMockPlayer("familiarpane")
        FamiliarPane.click(player, FamiliarPane.QTY + 4)
        assertEquals(4, getVarp(player, FamiliarPane.VARP_QTY), "All")
        player.inventory.add(Item(Items.HOWL_SCROLL_12425, 5))
        ScrollStore.fill(player)
        ScrollStore.check(player)
        FamiliarPane.route(player, FamiliarPane.BOB, 155, FamiliarPane.GRID, 0) // Withdraw-1 from the store's first slot
        assertEquals(1, player.inventory.getAmount(Items.HOWL_SCROLL_12425))
        FamiliarPane.click(player, FamiliarPane.DEPOSIT)
        assertEquals(0, player.inventory.getAmount(Items.HOWL_SCROLL_12425))
        assertEquals(5, ScrollStore.of(player)[Items.HOWL_SCROLL_12425])
    }
}
