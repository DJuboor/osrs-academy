package tests

import MockSession
import TestUtils
import content.area.barcrawl.BarcrawlManager
import content.data.consumables.Consumables
import content.item.VialSmash
import core.api.getVarp
import core.game.component.Component
import core.game.interaction.InterfaceListeners
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Components
import org.rs09.consts.Items

/** Vial smashing, learnt from the barcrawl, switched in All Settings (the Options tab's academy button). */
class VialSmashTest {
    companion object { init {
        TestUtils.preTestSetup()
        content.interfaces.SettingsTabInterface().defineInterfaceListeners()
    } }

    /** [p] drinks the last dose of an attack potion. */
    private fun finishAPotion(p: Player) {
        p.inventory.clear()
        p.inventory.add(Item(Items.ATTACK_POTION1_125))
        Consumables.getConsumableById(Items.ATTACK_POTION1_125).consumable.consume(p.inventory.get(0), p)
    }

    private fun lines(p: Player) = PacketWriteQueue.flush().let { (p.details.session as MockSession).getPacketsWithOpcode(70) }
        .map { String(it, Charsets.ISO_8859_1) }

    @Test
    fun theBarcrawlTeachesItAndAllSettingsSwitchesIt() {
        val p = TestUtils.getMockPlayer("vial-smash")
        VialSmash.send(p)
        assertEquals(0, getVarp(p, VialSmash.VARP), "not learnt: no row")
        finishAPotion(p)
        assertEquals(1, p.inventory.getAmount(Items.VIAL_229), "the vial stays before the barcrawl")

        p.setAttribute("barcrawl-inst", BarcrawlManager().also { it.bars.fill(true) }) // every bar visited
        VialSmash.send(p)
        assertEquals(2, getVarp(p, VialSmash.VARP), "learnt and on")
        PacketWriteQueue.flush(); (p.details.session as MockSession).clear()
        finishAPotion(p)
        assertTrue(p.inventory.isEmpty, "the vial was not smashed: ${p.inventory.toArray().filterNotNull()}")
        assertTrue(lines(p).any { VialSmash.MESSAGE in it })

        InterfaceListeners.run(p, Component(Components.OPTIONS_261), 155, VialSmash.BUTTON, -1, -1) // All Settings' row
        assertEquals(1, getVarp(p, VialSmash.VARP), "switched off")
        finishAPotion(p)
        assertEquals(1, p.inventory.getAmount(Items.VIAL_229), "off: the vial stays")
    }

    @Test
    fun aBarcrawlFinishedBeforeVialSmashingExistedCountsAtLogin() { // Express's players finished it long ago
        val p = TestUtils.getMockPlayer("vial-smash-old")
        val save = org.json.simple.JSONObject()
        save["barCrawl"] = org.json.simple.JSONObject().also { b ->
            b["started"] = false
            b["bars"] = org.json.simple.JSONArray().also { a -> repeat(10) { a.add(true) } }
        }
        // the login as LoginParser runs it: the login hooks, then the save's content hooks, then the ticks after
        BarcrawlManager().login(p)
        VialSmash.Login().login(p)
        BarcrawlManager().parsePlayer(p, save)
        assertEquals(0, getVarp(p, VialSmash.VARP))
        TestUtils.advanceTicks(3, false)
        assertEquals(2, getVarp(p, VialSmash.VARP), "the row is missing for a barcrawl finished before")
        finishAPotion(p)
        assertTrue(p.inventory.isEmpty, "the vial was not smashed")
    }
}
