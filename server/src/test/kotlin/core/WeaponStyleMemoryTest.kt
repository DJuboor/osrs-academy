package core

import MockPlayer
import MockSession
import TestUtils
import content.interfaces.AutocastSelectPlugin
import content.interfaces.CombatTabInterface
import content.skill.magic.BloodSpells
import core.game.component.Component
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.player.info.login.LoginConfiguration
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Each kind of weapon comes back with the attack style last chosen for it, on the server and on the client's combat tab. */
class WeaponStyleMemoryTest {
    companion object { init { TestUtils.preTestSetup(); BloodSpells().newInstance(null) } }

    private fun MockPlayer.tab() = getExtension<WeaponInterface>(WeaponInterface::class.java)

    /** Wields [id] from the pack, as its Wield option does. */
    private fun MockPlayer.wield(id: Int) = assertTrue(equipment.add(inventory.get(inventory.getSlot(Item(id))), true, true), "${Item(id).name} was not wielded")

    /** Clicks [button] on the combat tab. */
    private fun MockPlayer.click(button: Int) = CombatTabInterface().handle(this, Component(tab().weaponInterface.interfaceId), 155, button, 0, -1)

    /** What the client was last told is selected (varp 43), and what the server fights with. */
    private fun MockPlayer.styles(): Pair<Int?, Int> {
        PacketWriteQueue.flush()
        val told = (details.session as MockSession).getPacketsWithOpcode(60)
            .filter { (it[0].toInt() and 0xff shl 8) + (it[1] - 128 and 0xff) == 43 }.lastOrNull()?.let { -it[2] }
        return told to properties.attackStyle.style
    }

    private fun player(name: String, vararg items: Int) = TestUtils.getMockPlayer(name).also { p ->
        p.spellBookManager.setSpellBook(SpellBookManager.SpellBook.ANCIENT)
        for (skill in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(skill, 99); p.skills.setLevel(skill, 99) }
        WeaponInterface(p).open(p)
        for (id in items) p.inventory.add(Item(id))
    }

    private val rapid = 1 to WeaponInterface.STYLE_RAPID

    @Test fun aCrossbowStaysOnRapidBesideAnAutocastStaff() {
        player("stylebow", Items.AHRIMS_STAFF_4710, Items.RUNE_CROSSBOW_9185).use { p ->
            p.wield(Items.AHRIMS_STAFF_4710)
            p.click(5)
            p.tab().selectAutoSpell(p.tab().getAutospellId(BLOOD_BLITZ), true, false)
            val casting = p.styles()
            assertEquals(WeaponInterface.STYLE_CAST, casting.second)
            p.wield(Items.RUNE_CROSSBOW_9185)
            assertEquals(0 to WeaponInterface.STYLE_RANGE_ACCURATE, p.styles(), "a crossbow with no style chosen yet, after casting")
            p.click(4)
            assertEquals(rapid, p.styles(), "Rapid clicked")
            for (turn in 1..2) {
                p.wield(Items.AHRIMS_STAFF_4710)
                assertEquals(casting, p.styles(), "the staff, turn $turn")
                assertEquals(BLOOD_BLITZ, p.properties.autocastSpell?.spellId, "the staff's spell, turn $turn")
                p.wield(Items.RUNE_CROSSBOW_9185)
                assertEquals(rapid, p.styles(), "the crossbow, turn $turn")
            }
        }
    }

    /** A deposit box closed, a trade declined, a lamp used: each opens the tabs again. */
    @Test fun autocastKeepsItsStyleWhenTheTabsOpenAgain() {
        for ((button, style) in listOf(4 to WeaponInterface.STYLE_DEFENSIVE_CAST, 5 to WeaponInterface.STYLE_CAST)) {
            player("styletabs$button", Items.AHRIMS_STAFF_4710).use { p ->
                p.wield(Items.AHRIMS_STAFF_4710)
                p.click(3)
                p.click(button)
                AutocastSelectPlugin().handle(p, Component(797), 155, p.tab().getAutospellId(BLOOD_BLITZ), 0, -1)
                val casting = p.styles()
                assertEquals(style, casting.second, "the spell chosen")
                p.interfaceManager.openDefaultTabs()
                assertEquals(casting, p.styles(), "the tabs opened again")
                assertEquals(BLOOD_BLITZ, p.properties.autocastSpell?.spellId)
            }
        }
    }

    @Test fun everyKindOfWeaponKeepsItsOwnStyleThroughALogin() {
        val chosen = linkedMapOf( // weapon to the button clicked and the slot it selects
            Items.RUNE_CROSSBOW_9185 to (4 to 1), Items.MAGIC_SHORTBOW_861 to (3 to 2), Items.ABYSSAL_WHIP_4151 to (4 to 2),
            Items.DRAGON_SCIMITAR_4587 to (3 to 1), Items.RUNE_BATTLEAXE_1373 to (2 to 0), Items.STAFF_OF_AIR_1381 to (2 to 1))
        player("stylekinds", *chosen.keys.toIntArray()).use { p ->
            for ((id, c) in chosen) { p.wield(id); p.click(c.first) }
            fun check(during: String) {
                for ((id, c) in chosen) {
                    p.wield(id)
                    assertEquals(c.second to p.tab().weaponInterface.attackStyles[c.second].style, p.styles(), "${Item(id).name}, $during")
                }
            }
            check("switched")
            p.relog()
            WeaponInterface(p).open(p)
            check("after a login")
        }
    }

    /** A save with no styles in it: the style the player left with is the worn weapon's. */
    @Test fun theStyleWornAtALoginIsTheWeaponsFromThenOn() {
        player("stylelogin", Items.RUNE_CROSSBOW_9185, Items.ABYSSAL_WHIP_4151).use { p ->
            p.wield(Items.RUNE_CROSSBOW_9185)
            p.click(4)
            core.api.removeAttribute(p, WeaponInterface.ATTRIBUTE_CHOSEN_STYLES)
            assertEquals(null, p.getAttribute<String?>(WeaponInterface.ATTRIBUTE_CHOSEN_STYLES), "no styles in the save")
            p.relog()
            LoginConfiguration.configureGameWorld(p)
            assertEquals(rapid, p.styles(), "after the login")
            p.wield(Items.ABYSSAL_WHIP_4151)
            p.click(4)
            p.wield(Items.RUNE_CROSSBOW_9185)
            assertEquals(rapid, p.styles(), "after the whip's Deflect")
        }
    }

    private val BLOOD_BLITZ = 5
}
