package tests

import MockSession
import TestUtils
import content.skill.summoning.BurdenBeast
import content.skill.summoning.Familiar
import content.skill.summoning.SummoningPouch
import core.game.component.Component
import core.game.interaction.InterfaceListeners
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Components
import org.rs09.consts.Items

/** The bank's Deposit beast of burden button deposits without a dialogue; a pouch of the familiar out renews it. */
class BeastOfBurdenBankAndRenewTest {
    companion object { init {
        TestUtils.preTestSetup()
        content.interfaces.BankInterface().defineInterfaceListeners()
        content.skill.summoning.PackYakNPC().newInstance(null)
    } }

    private val yakPouch = 12093

    private fun summonedYak(name: String) = TestUtils.getMockPlayer(name).also { p ->
        p.skills.setStaticLevel(Skills.SUMMONING, 99); p.skills.setLevel(Skills.SUMMONING, 99)
        p.inventory.clear(); p.bank.clear()
        p.inventory.add(Item(yakPouch, 2))
        p.familiarManager.summon(Item(yakPouch), false)
    }

    @Test
    fun the_bank_button_deposits_the_beasts_load_without_a_dialogue() {
        val p = summonedYak("bob-deposit")
        val yak = p.familiarManager.familiar as BurdenBeast
        yak.container.add(Item(Items.SHARK_385, 3))
        p.bank.open()
        InterfaceListeners.run(p, Component(Components.BANK_V2_MAIN_762), 155, 18, -1, -1) // 762's Deposit beast of burden
        assertTrue(yak.container.isEmpty, "the yak kept ${yak.container.toArray().filterNotNull()}")
        assertEquals(3, p.bank.getAmount(Items.SHARK_385))
        assertNull(p.dialogueInterpreter.dialogue?.file, "a dialogue opened")
    }

    @Test
    fun a_second_pouch_of_the_same_familiar_renews_it_and_keeps_its_load() {
        val p = summonedYak("bob-renew")
        val yak = p.familiarManager.familiar as BurdenBeast
        yak.container.add(Item(Items.SHARK_385, 3))
        Familiar::class.java.getDeclaredField("ticks").apply { isAccessible = true }.setInt(yak, 1000) // well before its last 2.5 minutes
        val points = p.skills.getLevel(Skills.SUMMONING)
        core.net.packet.PacketWriteQueue.flush(); (p.details.session as MockSession).clear()
        content.skill.summoning.SummoningOrb.frame(p, 234) // the orb's Renew Familiar, which summons the pouch again
        assertSame(yak, p.familiarManager.familiar, "a new familiar replaced the old")
        assertEquals(5800, yak.getTicks(), "the timer was not refreshed")
        assertEquals(3, yak.container.getAmount(Items.SHARK_385))
        assertEquals(0, p.inventory.getAmount(yakPouch), "the pouch was not used")
        assertEquals(points - SummoningPouch.get(yakPouch).summonCost, p.skills.getLevel(Skills.SUMMONING))
        val lines = core.net.packet.PacketWriteQueue.flush().let { (p.details.session as MockSession).getPacketsWithOpcode(70) }
            .map { String(it, Charsets.ISO_8859_1) }
        assertTrue(lines.any { "You renew your familiar." in it }, "no message: $lines")
    }
}
