package content

import TestUtils
import content.data.Quests
import content.quest.contact.Contact
import content.quest.contact.ContactListeners
import content.quest.contact.ContactTunnels
import content.quest.contact.JexDialogue
import content.quest.contact.Keris
import content.quest.contact.MaisaDialogue
import content.quest.contact.OsmanAlKharidDialogue
import content.quest.contact.ContactHighPriestDialogue
import core.api.finishQuest
import core.api.getAttribute
import core.api.getVarbit
import core.api.inInventory
import core.api.isQuestComplete
import core.api.startQuest
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Contact!: its stage and varbit numbering, the tunnels' safe line and traps, the parchment, the Keris and the rewards. */
class ContactTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(Contact())
            ContactListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.CONTACT), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }

    @Test
    fun the_trapdoors_warning_opens_with_a_guard_who_stands_nowhere() {
        TestUtils.getMockPlayer("contact-warning").use { p ->
            core.game.dialogue.DialogueLabeller.open(p, content.quest.contact.BankGuardWarningDialogue(), core.game.node.entity.npc.NPC(5274))
            assertTrue(p.dialogueInterpreter.dialogue != null)
        }
    }

    @Test
    fun the_stage_is_a_tenth_of_the_varbit_and_osman_and_maisa_follow_it() {
        TestUtils.getMockPlayer("contact-start").use { p ->
            done(p, Quests.PRINCE_ALI_RESCUE); done(p, Quests.ICTHLARINS_LITTLE_HELPER)
            startQuest(p, Quests.CONTACT)
            assertEquals(Contact.STARTED, Contact.stage(p))
            assertEquals(10, getVarbit(p, Contact.VARBIT))
            Contact.setStage(p, Contact.OSMAN_COMING)
            assertEquals(70, getVarbit(p, Contact.VARBIT))
            assertEquals(0, getVarbit(p, Contact.VB_OSMAN))
            assertEquals(0, getVarbit(p, Contact.VB_MAISA_GONE))
            Contact.setStage(p, Contact.SCARAB)
            assertEquals(2, getVarbit(p, Contact.VB_OSMAN))
            assertEquals(1, getVarbit(p, Contact.VB_MAISA_GONE))
        }
    }

    @Test
    fun every_dialogue_opens_at_every_stage() {
        TestUtils.getMockPlayer("contact-talk").use { p ->
            done(p, Quests.PRINCE_ALI_RESCUE); done(p, Quests.ICTHLARINS_LITTLE_HELPER)
            val at = Location.create(3315, 2796, 0) // an NPC needs a tile to stop on when a dialogue opens
            for (s in listOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 100)) {
                stage(p, s)
                DialogueLabeller.open(p, ContactHighPriestDialogue(if (s == 1) "after_bridge" else null), NPC(ContactListeners.HIGH_PRIEST, at))
                DialogueLabeller.open(p, JexDialogue(), NPC(ContactListeners.JEX, at))
                DialogueLabeller.open(p, MaisaDialogue(), NPC(5281, at))
                DialogueLabeller.open(p, OsmanAlKharidDialogue(), NPC(ContactListeners.OSMAN, at))
            }
        }
    }

    @Test
    fun the_safe_line_runs_ladder_to_ladder_a_step_at_a_time_and_only_its_three_traps_are_on_it() {
        val line = ContactTunnels.SAFE.toList()
        assertEquals(ContactListeners.TUNNELS, line.first())
        assertEquals(ContactListeners.TUNNELS_END, line.last())
        line.zipWithNext().forEach { (a, b) -> assertTrue(Math.abs(a.x - b.x) <= 1 && Math.abs(a.y - b.y) <= 1) }
        TestUtils.getMockPlayer("contact-line").use { p ->
            val hazards = line.filter { ContactTunnels.dangerous(p, it) }
            // the spikes at 3300-3301,9268 and the wall traps at 3321,9252-9253 and 3305-3306,9237
            assertEquals(setOf(Location.create(3300, 9268, 2), Location.create(3301, 9268, 2), Location.create(3321, 9253, 2),
                Location.create(3321, 9252, 2), Location.create(3305, 9237, 2), Location.create(3306, 9237, 2)), hazards.toSet())
        }
    }

    @Test
    fun the_helper_searches_the_next_trap_on_the_line_and_nothing_past_the_last() {
        TestUtils.getMockPlayer("contact-traps").use { p ->
            p.location = ContactListeners.TUNNELS
            val first = ContactTunnels.trapMove(p)!!
            assertEquals("Search", (first["action"] as Map<*, *>)["option"])
            assertEquals(listOf(3300, 9268), (first["target"] as Map<*, *>).let { listOf(it["x"], it["y"]) })
            p.location = Location.create(3321, 9258, 2) // past the spikes, before the first wall trap
            assertEquals(listOf(3320, 9252), (ContactTunnels.trapMove(p)!!["target"] as Map<*, *>).let { listOf(it["x"], it["y"]) })
            p.location = ContactListeners.TUNNELS_END
            assertNull(ContactTunnels.trapMove(p))
        }
    }

    @Test
    fun kaleefs_parchment_is_found_once_and_reading_it_moves_the_quest_on() {
        TestUtils.getMockPlayer("contact-kaleef").use { p ->
            stage(p, Contact.INVESTIGATE)
            val body = core.game.node.scenery.Scenery(ContactListeners.KALEEF, Location.create(3239, 9243, 0))
            p.location = Location.create(3239, 9244, 0)
            InteractionListeners.run(ContactListeners.KALEEF, IntType.SCENERY, "search", p, body)
            TestUtils.advanceTicks(2, false) // the search runs once the player has walked up
            assertTrue(inInventory(p, Contact.PARCHMENT))
            InteractionListeners.run(Contact.PARCHMENT, IntType.ITEM, "read", p, Item(Contact.PARCHMENT))
            assertEquals(Contact.READ_PARCHMENT, Contact.stage(p))
        }
    }

    @Test
    fun the_keris_adds_a_third_against_scabarites_and_nothing_elsewhere() {
        TestUtils.getMockPlayer("contact-keris").use { p ->
            p.equipment.replace(Item(Contact.KERIS), 3)
            val hits = (1..200).map { Keris.apply(p, NPC(5250), 30) }
            assertTrue(hits.all { it == 40 || it == 90 })
            assertEquals(30, Keris.apply(p, NPC(1), 30))
            p.equipment.replace(Item(1215), 3)
            assertEquals(30, Keris.apply(p, NPC(5250), 30))
        }
    }

    @Test
    fun finishing_gives_the_lamp_with_two_wishes_and_opens_the_bank() {
        TestUtils.getMockPlayer("contact-finish").use { p ->
            done(p, Quests.PRINCE_ALI_RESCUE); done(p, Quests.ICTHLARINS_LITTLE_HELPER)
            stage(p, Contact.REPORT)
            finishQuest(p, Quests.CONTACT)
            assertTrue(isQuestComplete(p, Quests.CONTACT))
            assertEquals(Contact.VARBIT_COMPLETE, getVarbit(p, Contact.VARBIT))
            assertTrue(inInventory(p, Contact.COMBAT_LAMP))
            assertEquals(2, getAttribute(p, Contact.ATTR_WISHES, 0))
            assertTrue(ContactListeners.bankOpen(p))
            assertEquals(1, getVarbit(p, Contact.VB_BANKERS))
            assertFalse(ContactListeners.osman(p, NPC(ContactListeners.OSMAN, Location.create(3286, 3180, 0))) && Contact.ownsKeris(p))
        }
    }
}
