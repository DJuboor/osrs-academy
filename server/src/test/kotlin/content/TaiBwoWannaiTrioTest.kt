package content

import TestUtils
import content.data.Quests
import content.quest.taibwowannaitrio.TaiBwoWannaiTrio
import content.quest.taibwowannaitrio.TaiBwoWannaiTrioListeners
import core.api.finishQuest
import core.api.getVarp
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

/** Tai Bwo Wannai Trio: the start, the sons' counters, the hunt's rule, Tinsay's recipes and the end. */
class TaiBwoWannaiTrioTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(TaiBwoWannaiTrio())
            TaiBwoWannaiTrioListeners().defineListeners()
        }
        private val Q = TaiBwoWannaiTrio
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.TAI_BWO_WANNAI_TRIO), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }

    @Test
    fun timfraku_starts_the_quest_at_its_config_value_once_jungle_potion_and_the_skills_are_there() {
        TestUtils.getMockPlayer("tbwt-start").use { p ->
            done(p, Quests.JUNGLE_POTION)
            assertFalse(startQuest(p, Quests.TAI_BWO_WANNAI_TRIO))
            p.skills.setStaticLevel(Skills.AGILITY, 15); p.skills.setLevel(Skills.AGILITY, 15)
            p.skills.setStaticLevel(Skills.COOKING, 30); p.skills.setLevel(Skills.COOKING, 30)
            p.skills.setStaticLevel(Skills.FISHING, 5); p.skills.setLevel(Skills.FISHING, 5)
            assertTrue(startQuest(p, Quests.TAI_BWO_WANNAI_TRIO))
            assertEquals(Q.STARTED, Q.stage(p))
            assertEquals(Q.STARTED, getVarp(p, Q.VARP))
        }
    }

    @Test
    fun the_quest_moves_to_timfraku_only_when_all_three_sons_and_lubufu_are_done() {
        TestUtils.getMockPlayer("tbwt-brothers").use { p ->
            stage(p, Q.STARTED)
            setAttribute(p, Q.ATTR_TAMAYU, Q.TAMAYU_COMPLETE)
            setAttribute(p, Q.ATTR_TINSAY, Q.TINSAY_COMPLETE)
            setAttribute(p, Q.ATTR_LUBUFU, Q.LUBUFU_COMPLETE)
            Q.checkBrothers(p)
            assertEquals(Q.STARTED, Q.stage(p))
            setAttribute(p, Q.ATTR_TIADECHE, Q.TIADECHE_COMPLETE)
            Q.checkBrothers(p)
            assertEquals(Q.ALL_BROTHERS, Q.stage(p))
        }
    }

    @Test
    fun the_hunt_kills_only_with_four_doses_and_a_karambwan_poisoned_spear_better_than_bronze() {
        TestUtils.getMockPlayer("tbwt-hunt").use { p ->
            setAttribute(p, Q.ATTR_AGILITY, 4)
            setAttribute(p, Q.ATTR_SPEAR_KP, true)
            assertFalse(Q.killingHunt(p))
            setAttribute(p, Q.ATTR_SPEAR_GOOD, true)
            assertTrue(Q.killingHunt(p))
            setAttribute(p, Q.ATTR_AGILITY, 3)
            assertFalse(Q.killingHunt(p))
        }
    }

    @Test
    fun tinsays_recipes_combine_and_only_raw_paste_on_burnt_bones_marinates_them_right() {
        TestUtils.getMockPlayer("tbwt-recipes").use { p ->
            p.skills.setStaticLevel(Skills.COOKING, 30); p.skills.setLevel(Skills.COOKING, 30)
            p.inventory.add(Item(Q.KARAMJAN_RUM), Item(Q.SLICED_BANANA))
            assertTrue(TaiBwoWannaiTrioListeners.combine(p, Q.KARAMJAN_RUM, Q.SLICED_BANANA, Q.RUM_SLICED_BANANA, ""))
            assertEquals(1, p.inventory.getAmount(Q.RUM_SLICED_BANANA))
            assertEquals(Q.BURNT_BONES_RAW_PASTE, TaiBwoWannaiTrioListeners.PASTY[Q.BURNT_JOGRE_BONES to Q.RAW_KARAMBWANJI_PASTE])
            p.inventory.add(Item(Q.BURNT_BONES_RAW_PASTE), Item(Q.BONES_RAW_PASTE))
            TaiBwoWannaiTrioListeners.cookBones(p, Q.BURNT_BONES_RAW_PASTE)
            TaiBwoWannaiTrioListeners.cookBones(p, Q.BONES_RAW_PASTE)
            assertEquals(1, p.inventory.getAmount(Q.BURNT_BONES_MARINATED))
            assertEquals(1, p.inventory.getAmount(Q.BONES_MARINATED))
            assertEquals(3171, TaiBwoWannaiTrioListeners.KP_SPEARS[1239])
        }
    }

    @Test
    fun karambwan_cooks_properly_only_after_tiadeches_lesson() {
        TestUtils.getMockPlayer("tbwt-cook").use { p ->
            assertFalse(Q.cooksKarambwan(p))
            assertFalse(Q.knowsVessel(p))
            setAttribute(p, Q.ATTR_LUBUFU, Q.LUBUFU_COMPLETE)
            assertTrue(Q.knowsVessel(p))
            setAttribute(p, Q.ATTR_TIADECHE, Q.TIADECHE_REWARDED)
            assertTrue(Q.cooksKarambwan(p))
        }
    }

    @Test
    fun the_stalls_and_the_huts_wait_for_the_sons() {
        TestUtils.getMockPlayer("tbwt-gates").use { p ->
            assertEquals(0, Q.stage(p))
            assertFalse(Q.trades(p, Q.TIADECHE_VILLAGE))
            assertFalse(Q.villageFriend(p))
            setAttribute(p, Q.ATTR_TIADECHE, Q.TIADECHE_REWARDED)
            assertTrue(Q.trades(p, Q.TIADECHE_VILLAGE))
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.TAI_BWO_WANNAI_TRIO), Q.COMPLETE)
            assertTrue(Q.villageFriend(p))
        }
    }

    @Test
    fun timfraku_pays_two_quest_points_and_the_config_says_complete() {
        TestUtils.getMockPlayer("tbwt-done").use { p ->
            stage(p, Q.GOLD_REWARD)
            val points = p.questRepository.points
            assertFalse(isQuestComplete(p, Quests.TAI_BWO_WANNAI_TRIO))
            finishQuest(p, Quests.TAI_BWO_WANNAI_TRIO)
            assertTrue(isQuestComplete(p, Quests.TAI_BWO_WANNAI_TRIO))
            assertEquals(points + 2, p.questRepository.points)
            assertEquals(Q.VARP_COMPLETE, getVarp(p, Q.VARP))
            assertTrue(Q.villageFriend(p))
        }
    }
}
