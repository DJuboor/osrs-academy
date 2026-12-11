package content

import TestUtils
import content.data.Quests
import content.quest.betweenarock.BetweenARock
import content.quest.betweenarock.BetweenARockListeners
import content.quest.betweenarock.SchematicPuzzle
import core.api.finishQuest
import core.api.getAttribute
import core.api.getVarbit
import core.api.isQuestComplete
import core.api.setAttribute
import core.api.startQuest
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Between a Rock...: the quest's varbit, the three pages, the schematics puzzle, the boatman's cut and the rewards. */
class BetweenARockTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (QuestRepository.getQuests()[Quests.BETWEEN_A_ROCK] == null) QuestRepository.register(BetweenARock())
        }
    }

    private fun stage(p: Player, stage: Int) {
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.BETWEEN_A_ROCK), stage)
        BetweenARock.sync(p)
    }
    private fun ready(p: Player) {
        for (s in intArrayOf(Skills.DEFENCE, Skills.MINING, Skills.SMITHING)) p.skills.setStaticLevel(s, 50)
        for (q in listOf(Quests.DWARF_CANNON, Quests.FISHING_CONTEST)) p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(q), 100)
    }

    @Test
    fun the_quest_needs_its_skills_and_quests_and_starts_at_its_varbit_value() {
        TestUtils.getMockPlayer("rock-start").use { p ->
            assertFalse(startQuest(p, Quests.BETWEEN_A_ROCK))
            ready(p)
            assertTrue(startQuest(p, Quests.BETWEEN_A_ROCK))
            assertEquals(BetweenARock.START, BetweenARock.stage(p))
            assertEquals(BetweenARock.START, getVarbit(p, BetweenARock.VARBIT))
        }
    }

    @Test
    fun three_pages_found_in_any_order_become_the_set_rolad_wants() {
        TestUtils.getMockPlayer("rock-pages").use { p ->
            stage(p, BetweenARock.PAGES)
            BetweenARockListeners.findPage(p, 2, "cart")
            assertEquals(1, p.inventory.getAmount(BetweenARock.PAGE_2))
            BetweenARockListeners.findPage(p, 2, "cart")
            BetweenARockListeners.findPage(p, 1, "scorpion")
            assertEquals(1, p.inventory.getAmount(BetweenARock.PAGES_TWO))
            assertEquals(0, p.inventory.getAmount(BetweenARock.PAGE_2))
            BetweenARockListeners.findPage(p, 3, "rock")
            assertEquals(1, p.inventory.getAmount(BetweenARock.PAGES_THREE))
            assertEquals(7, getAttribute(p, BetweenARock.ATTR_PAGES, 0))
        }
    }

    @Test
    fun following_the_puzzles_own_hint_assembles_the_schematics() {
        TestUtils.getMockPlayer("rock-puzzle").use { p ->
            stage(p, BetweenARock.SCHEMATICS)
            for (part in BetweenARock.SCHEMATIC_PARTS) p.inventory.add(Item(part))
            var presses = 0
            while (!BetweenARock.solved(p) && presses++ < 200) {
                val hint = SchematicPuzzle.next(SchematicPuzzle.state(p))
                SchematicPuzzle.click(p, hint.substringAfter("(button ").substringBefore(")").toInt())
            }
            assertTrue(BetweenARock.solved(p))
            assertEquals(1, p.inventory.getAmount(BetweenARock.SCHEMATIC_ASSEMBLED))
            assertEquals(0, p.inventory.getAmount(BetweenARock.BASE_SCHEMATICS))
        }
    }

    @Test
    fun the_boatman_keeps_a_fifth_rounded_up_or_a_tenth_for_the_ring() {
        assertEquals(6, BetweenARockListeners.oreFee(26, false))
        assertEquals(3, BetweenARockListeners.oreFee(26, true))
        assertEquals(1, BetweenARockListeners.oreFee(1, false))
        TestUtils.getMockPlayer("rock-boat").use { p ->
            p.inventory.add(Item(BetweenARock.GOLD_ORE, 26))
            BetweenARockListeners.deliverGold(p, false)
            assertEquals(0, p.inventory.getAmount(BetweenARock.GOLD_ORE))
            assertEquals(20, p.bank.getAmount(BetweenARock.GOLD_ORE))
        }
    }

    @Test
    fun the_avatar_answers_the_players_best_style_and_the_rewards_are_2009s() {
        TestUtils.getMockPlayer("rock-finish").use { p ->
            p.skills.setStaticLevel(Skills.RANGE, 80)
            assertEquals(0, BetweenARockListeners.avatarStyle(p))
            p.skills.setStaticLevel(Skills.MAGIC, 90)
            assertEquals(1, BetweenARockListeners.avatarStyle(p))
            p.skills.setStaticLevel(Skills.STRENGTH, 99)
            assertEquals(2, BetweenARockListeners.avatarStyle(p))
            stage(p, BetweenARock.DEFEATED)
            assertEquals(BetweenARock.VARBIT_DEFEATED, getVarbit(p, BetweenARock.VARBIT))
            val points = p.questRepository.points
            finishQuest(p, Quests.BETWEEN_A_ROCK)
            assertTrue(isQuestComplete(p, Quests.BETWEEN_A_ROCK))
            assertEquals(points + 2, p.questRepository.points)
            assertEquals(BetweenARock.VARBIT_COMPLETE, getVarbit(p, BetweenARock.VARBIT))
            assertEquals(1, p.inventory.getAmount(BetweenARock.RUNE_PICKAXE))
            assertTrue(p.skills.getExperience(Skills.SMITHING) >= 5000.0)
        }
    }
}
