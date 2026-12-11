package content

import TestUtils
import content.data.Quests
import content.quest.catapultconstruction.CatapultBuilder
import content.quest.catapultconstruction.CatapultConstruction
import content.quest.catapultconstruction.CatapultConstructionListeners
import content.quest.catapultconstruction.CatapultTesting
import core.api.addItem
import core.api.amountInInventory
import core.api.finishQuest
import core.api.getVarbit
import core.api.inInventory
import core.api.isQuestComplete
import core.api.setVarbit
import core.api.startQuest
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Catapult Construction: its stages on the cache varbit, the builder's frames, the test shots and what the end pays. */
class CatapultConstructionTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(CatapultConstruction())
        }
    }

    @Test
    fun the_stage_is_the_cache_varbit_and_the_end_pays_and_repairs_the_catapult() {
        TestUtils.getMockPlayer("cc-start").use { p ->
            // the guard only starts it after Regicide, at 42 Fletching and 44 Construction
            p.questRepository.getQuest(Quests.REGICIDE)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
            p.skills.setStaticLevel(Skills.FLETCHING, 42); p.skills.setStaticLevel(Skills.CONSTRUCTION, 44)
            startQuest(p, Quests.CATAPULT_CONSTRUCTION)
            assertEquals(CatapultConstruction.STARTED, CatapultConstruction.stage(p))
            assertEquals(5, getVarbit(p, CatapultConstruction.VARBIT))
            CatapultConstruction.setStage(p, CatapultConstruction.SPOKEN_ROLAD)
            assertEquals(25, getVarbit(p, CatapultConstruction.VARBIT))
            CatapultConstruction.setStage(p, CatapultConstruction.BUILT)
            assertEquals(CatapultConstruction.CATAPULT_REPAIRED, getVarbit(p, CatapultConstruction.VB_CATAPULT))
            finishQuest(p, Quests.CATAPULT_CONSTRUCTION)
            assertEquals(60, getVarbit(p, CatapultConstruction.VARBIT))
            assertTrue(isQuestComplete(p, Quests.CATAPULT_CONSTRUCTION))
            assertEquals(2, p.questRepository.points)
            assertTrue(p.skills.getExperience(Skills.CONSTRUCTION) >= 15000.0)
            assertTrue(p.skills.getExperience(Skills.FLETCHING) >= 5000.0)
            assertEquals(30, amountInInventory(p, Items.TEAK_PLANK_8781))
            assertTrue(inInventory(p, Items.ADAMANT_HALBERD_3200))
            assertEquals(2000, amountInInventory(p, Items.COINS_995))
        }
    }

    @Test
    fun the_solution_fills_both_frames_and_a_piece_out_of_place_does_not() {
        TestUtils.getMockPlayer("cc-board").use { p ->
            CatapultBuilder.reset(p)
            assertFalse(CatapultBuilder.solved(p))
            for (s in CatapultBuilder.SOLUTION) {
                setVarbit(p, CatapultBuilder.VB_X[s[0]], s[2]); setVarbit(p, CatapultBuilder.VB_Y[s[0]], s[3])
                setVarbit(p, CatapultBuilder.VB_TURN[s[0]], s[4]); setVarbit(p, CatapultBuilder.VB_PIECE_SIDE[s[0]], s[1])
            }
            assertTrue(CatapultBuilder.solved(p))
            assertEquals(22, CatapultBuilder.FRAME[0].size)
            assertEquals(20, CatapultBuilder.FRAME[1].size)
            setVarbit(p, CatapultBuilder.VB_X[0], 13)
            assertFalse(CatapultBuilder.solved(p))
        }
    }

    @Test
    fun the_helper_walks_an_empty_board_to_the_solution() {
        TestUtils.getMockPlayer("cc-helper").use { p ->
            CatapultConstruction.setStage(p, CatapultConstruction.METAL_PARTS)
            CatapultBuilder.reset(p)
            val clicks = CatapultBuilder.puzzleClicks(p)
            assertNotNull(clicks)
            assertEquals(10, clicks!!.count { it["option"] == "Select-Piece" })
        }
    }

    @Test
    fun only_the_three_settings_from_the_guide_land_on_a_boulder() {
        val hits = mutableListOf<Pair<Int, Int>>()
        for (dir in 0 until CatapultTesting.DIRECTIONS) for (w in 0..CatapultTesting.MAX_WEIGHT) {
            if (CatapultTesting.ROCKS.any { it.first == CatapultTesting.landing(dir, w) }) hits += dir to w
        }
        assertEquals(listOf(0 to 5, 4 to 0, 6 to 6), hits.sortedBy { it.first })
    }

    @Test
    fun the_schematics_turn_planks_and_nails_into_the_ten_parts() {
        TestUtils.getMockPlayer("cc-parts").use { p ->
            addItem(p, Items.HAMMER_2347); addItem(p, Items.SAW_8794); addItem(p, Items.KNIFE_946)
            addItem(p, Items.MAHOGANY_PLANK_8782, 10); addItem(p, Items.MITHRIL_NAILS_4822, 60); addItem(p, Items.RUNE_NAILS_4824, 40)
            CatapultConstructionListeners.makeParts(p)
            assertTrue(CatapultConstruction.hasAllWoodenParts(p))
            assertEquals(0, amountInInventory(p, Items.MAHOGANY_PLANK_8782))
            assertEquals(0, amountInInventory(p, Items.MITHRIL_NAILS_4822))
            assertEquals(10, amountInInventory(p, Items.RUNE_NAILS_4824))
        }
    }
}
