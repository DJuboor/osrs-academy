package tests

import TestUtils
import content.interfaces.AutocastSelectPlugin
import content.interfaces.CombatTabInterface
import core.game.component.Component
import core.game.container.impl.EquipmentContainer
import core.game.interaction.InterfaceListeners
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Components
import org.rs09.consts.Items

/** Small reports that live in the world: the bank's Deposit inventory button and a staff's spell button. */
class KnownSmallTest {
    companion object { init {
        TestUtils.preTestSetup()
        content.interfaces.BankInterface().defineInterfaceListeners() // as the world registers them at start
        content.skill.magic.AirSpell().newInstance(null)
    } }

    @Test
    fun the_bank_bars_deposit_inventory_and_worn_buttons_empty_both_into_the_bank() {
        val p = TestUtils.getMockPlayer("ks-deposit")
        p.bank.clear(); p.inventory.clear(); p.equipment.clear()
        p.inventory.add(Item(Items.LOBSTER_379, 5)); p.inventory.add(Item(Items.COINS_995, 1000)); p.inventory.add(Item(Items.BRONZE_DAGGER_1205))
        p.equipment.replace(Item(Items.IRON_FULL_HELM_1153), EquipmentContainer.SLOT_HAT)
        p.bank.open()
        val bank = Component(Components.BANK_V2_MAIN_762)
        InterfaceListeners.run(p, bank, 155, 109, -1, -1) // the bar's Deposit inventory
        assertTrue(p.inventory.isEmpty, "the backpack kept ${p.inventory.toArray().filterNotNull()}")
        assertEquals(5, p.bank.getAmount(Items.LOBSTER_379)); assertEquals(1000, p.bank.getAmount(Items.COINS_995)); assertEquals(1, p.bank.getAmount(Items.BRONZE_DAGGER_1205))
        InterfaceListeners.run(p, bank, 155, 110, -1, -1) // Deposit worn items
        assertTrue(p.equipment.isEmpty)
        assertEquals(1, p.bank.getAmount(Items.IRON_FULL_HELM_1153))
    }

    @Test
    fun a_staffs_spell_button_opens_the_autocast_book_and_a_spell_picked_there_is_autocast() {
        val p = TestUtils.getMockPlayer("ks-autocast")
        p.equipment.replace(Item(Items.STAFF_OF_AIR_1381), EquipmentContainer.SLOT_WEAPON)
        val tab = WeaponInterface(p)
        tab.updateInterface()
        // the combat tab's Spell button (4 on the staff's interface 90)
        CombatTabInterface().handle(p, Component(Components.WEAPON_STAFF_SEL_90), 155, 4, -1, -1)
        assertTrue(p.getAttribute("autocast_select", false), "the Spell button did not open the autocast book")
        val book = p.getAttribute<Component?>("autocast_component", null)
        assertNotNull(book); assertEquals(319, book!!.id)
        // sent as a modal, the client closed it with any window and the combat tab stayed empty
        assertTrue(book.definition.isWalkable, "the autocast book opened as a modal, which the client's close-all drops from the combat tab")
        // Wind Strike, the book's first button
        AutocastSelectPlugin().handle(p, book, 155, 0, -1, -1)
        assertEquals(1, p.properties.autocastSpell?.spellId, "no spell was set to autocast")
    }
}
