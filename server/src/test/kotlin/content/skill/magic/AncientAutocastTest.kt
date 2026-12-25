package content.skill.magic

import MockSession
import TestUtils
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.item.Item
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Which staves autocast Ancient Magicks, and the refusal names them all. */
class AncientAutocastTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun ahrimsStaffAutocastsAncientsAndTheRefusalNamesIt() {
        TestUtils.getMockPlayer("autocastahrims").use { p ->
            p.spellBookManager.setSpellBook(SpellBookManager.SpellBook.ANCIENT)
            p.equipment.replace(Item(Items.AHRIMS_STAFF_4710), EquipmentContainer.SLOT_WEAPON)
            val tab = WeaponInterface(p)
            tab.updateInterface()
            assertTrue(tab.canAutocast(false), "Ahrim's staff could not autocast ancients")
            p.equipment.replace(Item(Items.STAFF_OF_AIR_1381), EquipmentContainer.SLOT_WEAPON)
            tab.updateInterface()
            PacketWriteQueue.flush(); (p.details.session as MockSession).clear()
            assertFalse(tab.canAutocast(true), "a staff of air autocast ancients")
            val said = PacketWriteQueue.flush().let { (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1) } }
            assertTrue(said.any { "Ahrim's" in it }, "the refusal leaves Ahrim's staff out: $said")
        }
    }

    @Test fun aSpellChosenWithTheStaffInHandIsCastFromItsOwnReach() {
        BloodSpells().newInstance(null) // no class scan registers it here
        TestUtils.getMockPlayer("autocastreach").use { p ->
            p.spellBookManager.setSpellBook(SpellBookManager.SpellBook.ANCIENT)
            p.equipment.replace(Item(Items.AHRIMS_STAFF_4710), EquipmentContainer.SLOT_WEAPON)
            val tab = WeaponInterface(p)
            tab.updateInterface()
            assertSame(CombatStyle.MELEE.swingHandler, p.getSwingHandler(false), "the staff alone is swung")
            tab.selectAutoSpell(tab.getAutospellId(BLOOD_BARRAGE), true, false) // as the spell screen's click and a fixture do
            assertEquals(BLOOD_BARRAGE, p.properties.autocastSpell?.spellId, "the staff autocasts another spell, or none")
            assertSame(CombatStyle.MAGIC.swingHandler, p.getSwingHandler(false), "the fight walks to the staff's reach, not the spell's")
        }
    }

    private val BLOOD_BARRAGE = 7
}
