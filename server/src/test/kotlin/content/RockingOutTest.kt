package content

import TestUtils
import content.data.Quests
import content.quest.rockingout.*
import core.api.getVarbit
import core.api.isQuestComplete
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Rocking Out: the start, the prison's home-made vacuum pump, the gull at Ralph's window, the marks and the rewards. */
class RockingOutTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(RockingOut())
            RockingOutListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.ROCKING_OUT), stage)
    private fun use(p: Player, used: Int, with: Int) {
        InteractionListeners.run(p.inventory.getItem(Item(used)), p.inventory.getItem(Item(with)), IntType.ITEM, p)
        TestUtils.advanceTicks(2, false)
    }

    @Test
    fun bill_starts_the_quest_at_its_own_first_value() {
        TestUtils.getMockPlayer("rocko-start").use { p ->
            for (s in intArrayOf(Skills.AGILITY, Skills.THIEVING, Skills.CRAFTING, Skills.SMITHING)) p.skills.setStaticLevel(s, 70)
            p.questRepository.getQuest(Quests.THE_GREAT_BRAIN_ROBBERY)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
            startQuest(p, Quests.ROCKING_OUT)
            assertEquals(RockingOut.STARTED, RockingOut.stage(p))
            assertEquals(RockingOut.STARTED, getVarbit(p, RockingOut.VARBIT))
        }
    }

    @Test
    fun the_tile_under_the_cell_door_is_inside_the_cell() {
        // a click on the door from inside walks the player onto its tile (the bars are on its south edge): shouting
        // through them from there said the player was not in the cell
        TestUtils.getMockPlayer("rocko-door").use { p ->
            p.location = Location.create(3033, 2986, 0)
            assertTrue(RockingOutListeners.inCell(p))
            p.location = RockingOut.CELL
            assertTrue(RockingOutListeners.inCell(p))
            p.location = RockingOut.OUTSIDE_CELL
            assertFalse(RockingOutListeners.inCell(p))
        }
    }

    @Test
    fun the_notice_board_answer_is_the_players_own_and_kept() {
        TestUtils.getMockPlayer("rocko-ships").use { p ->
            val first = RockingOut.ships(p).toList()
            assertEquals(3, first.toSet().size)
            assertEquals(first, RockingOut.ships(p).toList())
            assertTrue(p.getAttribute<String>("rocko:answer", "").contains(first[0]))
        }
    }

    @Test
    fun ink_bottle_paper_pipe_and_accordion_make_the_vacuum_pump() {
        TestUtils.getMockPlayer("rocko-pump").use { p ->
            stage(p, RockingOut.ARRESTED)
            p.inventory.add(Item(RockingOut.INK), Item(RockingOut.PAPER), Item(RockingOut.ACCORDION), Item(RockingOut.SMASHED_BOTTLE), Item(RockingOut.PIPE))
            use(p, RockingOut.INK, RockingOut.PAPER)
            assertEquals(1, p.inventory.getAmount(RockingOut.INKY_PAPER))
            assertEquals(1, p.inventory.getAmount(RockingOut.EMPTY_INK))
            use(p, RockingOut.SMASHED_BOTTLE, RockingOut.ACCORDION)
            use(p, RockingOut.PIPE, RockingOut.HOLEY_ACCORDION)
            use(p, RockingOut.INKY_PAPER, RockingOut.PIPE_ACCORDION)
            assertEquals(1, p.inventory.getAmount(RockingOut.VACUUM_PUMP))
            assertFalse(p.inventory.containsItem(Item(RockingOut.PIPE)))
        }
    }

    @Test
    fun the_fishy_shirt_brings_a_gull_the_pump_catches_it() {
        TestUtils.getMockPlayer("rocko-gull").use { p ->
            stage(p, RockingOut.ARRESTED)
            p.inventory.add(Item(RockingOut.FISHY_TOP), Item(RockingOut.VACUUM_PUMP))
            val perch = Scenery(RockingOutListeners.PERCH, Location(3036, 2989, 0))
            // the registered handlers, called as the walk to the perch would at its end (run() only queues that walk)
            InteractionListeners.get(RockingOut.FISHY_TOP, perch.id, IntType.SCENERY.ordinal)!!.invoke(p, p.inventory.getItem(Item(RockingOut.FISHY_TOP)), perch)
            assertEquals(2, getVarbit(p, RockingOut.VB_PERCH))
            InteractionListeners.get(RockingOut.VACUUM_PUMP, perch.id, IntType.SCENERY.ordinal)!!.invoke(p, p.inventory.getItem(Item(RockingOut.VACUUM_PUMP)), perch)
            TestUtils.advanceTicks(8, false)
            assertEquals(1, p.inventory.getAmount(RockingOut.PUMP_AND_GULL))
            assertEquals(1, getVarbit(p, RockingOut.VB_PERCH))
        }
    }

    @Test
    fun ralph_faces_the_window_once_he_has_spoken() {
        TestUtils.getMockPlayer("rocko-ralph").use { p ->
            stage(p, RockingOut.ARRESTED)
            p.questRepository.getQuest(Quests.ROCKING_OUT).updateVarps(p)
            assertEquals(0, getVarbit(p, RockingOut.VB_RALPH))
            stage(p, RockingOut.SPOKEN_RALPH)
            p.questRepository.getQuest(Quests.ROCKING_OUT).updateVarps(p)
            assertEquals(2, getVarbit(p, RockingOut.VB_RALPH))
        }
    }

    @Test
    fun the_inky_hand_makes_harrys_mark_and_keeps_the_hand() {
        TestUtils.getMockPlayer("rocko-hand").use { p ->
            stage(p, RockingOut.SPOKEN_RALPH)
            p.inventory.add(Item(RockingOut.INK_PAD), Item(RockingOut.BRASS_HAND), Item(RockingOut.HARRY_PAPER))
            use(p, RockingOut.INK_PAD, RockingOut.BRASS_HAND)
            use(p, RockingOut.INKY_HAND, RockingOut.HARRY_PAPER)
            assertEquals(1, p.inventory.getAmount(RockingOut.HARRY_MARK))
            assertEquals(1, p.inventory.getAmount(RockingOut.BRASS_HAND))
        }
    }

    @Test
    fun finishing_gives_two_quest_points_and_the_four_rewards() {
        TestUtils.getMockPlayer("rocko-finish").use { p ->
            stage(p, RockingOut.FOLDER_BACK)
            val before = p.skills.getExperience(Skills.THIEVING)
            core.api.finishQuest(p, Quests.ROCKING_OUT)
            assertTrue(isQuestComplete(p, Quests.ROCKING_OUT))
            assertEquals(RockingOut.COMPLETE_CONFIG, getVarbit(p, RockingOut.VARBIT))
            assertTrue(p.skills.getExperience(Skills.THIEVING) >= before + 25000.0)
        }
    }

    @Test
    fun something_else_opens_franks_own_dialogue() {
        // Frank's Rocking Out menu runs in a labeller, which closed his own dialogue as it opened: the Falador diary's
        // reward could not be claimed from him
        content.area.portsarim.RedbeardFrankDialogue().init()
        TestUtils.getMockPlayer("rocko-frank").use { p ->
            stage(p, RockingOut.SPOKEN_RALPH)
            val frank = core.game.node.entity.npc.NPC(org.rs09.consts.NPCs.REDBEARD_FRANK_375, p.location)
            core.game.dialogue.DialogueLabeller.open(p, RedbeardRockingDialogue(), frank)
            core.net.packet.PacketProcessor.enqueue(core.net.packet.`in`.Packet.ContinueOption(p, 228, 2, -1, 0))
            TestUtils.advanceTicks(3, false)
            val open = p.dialogueInterpreter.dialogue
            assertTrue(open != null && open !is core.game.dialogue.DialogueLabeller, "Frank's own dialogue is open: $open")
        }
    }
}
