package content

import TestUtils
import content.data.Quests
import content.quest.sweptaway.SweptAway
import content.quest.sweptaway.SweptAwayListeners
import core.api.getVarbit
import core.api.inInventory
import core.api.setAttribute
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Swept Away: the start, the three enchantments, the sand pattern's answers, the menagerie, the cauldron's bowls. */
class SweptAwayTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(SweptAway())
            SweptAwayListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) =
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.SWEPT_AWAY), stage)

    @Test
    fun maggie_starts_the_quest_at_the_cauldrons_first_stage() {
        TestUtils.getMockPlayer("swept-start").use { p ->
            startQuest(p, Quests.SWEPT_AWAY)
            assertEquals(SweptAway.STARTED, SweptAway.stage(p))
            assertEquals(SweptAway.STARTED, getVarbit(p, SweptAway.VARBIT))
        }
    }

    @Test
    fun the_sand_pattern_has_exactly_two_answers_of_four_triangles() {
        assertEquals(2, SweptAwayListeners.SOLUTIONS.size)
        assertTrue(SweptAwayListeners.SOLUTIONS.all { it.size == 4 && SweptAwayListeners.solves(it) })
        assertFalse(SweptAwayListeners.solves(setOf(0, 1, 4, 5)))
    }

    @Test
    fun the_ointment_is_hettys_enchantment_and_the_third_moves_the_quest_on() {
        TestUtils.getMockPlayer("swept-enchant").use { p ->
            stage(p, SweptAway.STARTED)
            SweptAway.enchant(p, SweptAway.ENCHANT_AGGIE)
            SweptAway.enchant(p, SweptAway.ENCHANT_BETTY)
            p.inventory.add(Item(SweptAway.OINTMENT), Item(SweptAway.BROOM))
            InteractionListeners.run(p.inventory.getItem(Item(SweptAway.OINTMENT)), p.inventory.getItem(Item(SweptAway.BROOM)), IntType.ITEM, p)
            assertFalse(inInventory(p, SweptAway.OINTMENT))
            assertTrue(SweptAway.enchanted(p, SweptAway.ENCHANT_HETTY))
            assertEquals(SweptAway.ENCHANTED, SweptAway.stage(p))
        }
    }

    @Test
    fun the_menagerie_starts_scrambled_and_its_answer_is_six_moves() {
        TestUtils.getMockPlayer("swept-pens").use { p ->
            stage(p, SweptAway.STARTED)
            SweptAwayListeners.sync(p)
            assertTrue(SweptAwayListeners.pens(p).contentEquals(SweptAwayListeners.INITIAL))
            val clicks = SweptAwayListeners.puzzleClicks(p, "swept-menagerie")
            assertNotNull(clicks)
            assertEquals(12, clicks!!.size)
        }
    }

    @Test
    fun the_crates_answer_follows_the_players_mixup() {
        TestUtils.getMockPlayer("swept-crates").use { p ->
            stage(p, SweptAway.STARTED)
            setAttribute(p, SweptAway.ATTR_GUS, 1)
            setAttribute(p, SweptAway.ATTR_CRATES, 1)
            setAttribute(p, SweptAway.ATTR_PICKED, -1)
            val clicks = SweptAwayListeners.puzzleClicks(p, "swept-crates")!!
            assertEquals("Extract-creature", clicks.first()["option"])
            assertEquals(4, clicks.size)
        }
    }

    @Test
    fun completion_shows_ten_bowls_in_the_cauldron() {
        TestUtils.getMockPlayer("swept-done").use { p ->
            stage(p, 100)
            SweptAway.refresh(p)
            assertEquals(SweptAway.VARBIT_COMPLETE, getVarbit(p, SweptAway.VARBIT))
            setAttribute(p, SweptAway.ATTR_BOWLS, 10)
            SweptAway.refresh(p)
            assertEquals(SweptAway.VARBIT_EMPTY, getVarbit(p, SweptAway.VARBIT))
        }
    }
}
