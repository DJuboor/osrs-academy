package content

import TestUtils
import content.data.Quests
import content.quest.shadowofthestorm.ShadowListeners
import content.quest.shadowofthestorm.ShadowOfTheStorm
import core.api.getVarbit
import core.api.hasRequirement
import core.api.isQuestComplete
import core.api.setVarbit
import core.api.startQuest
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Shadow of the Storm: the stages and their varbits, the incantation's two orders, the recruits, the reward, Darklight's gate. */
class ShadowOfTheStormTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (QuestRepository.getQuests()[Quests.SHADOW_OF_THE_STORM] == null) QuestRepository.register(ShadowOfTheStorm())
        }
    }

    private fun at(p: Player, stage: Int) {
        val quest = p.questRepository.getQuest(Quests.SHADOW_OF_THE_STORM)
        p.questRepository.setStageNonmonotonic(quest, stage)
        quest.updateVarps(p)
    }
    private fun prerequisites(p: Player) {
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DEMON_SLAYER), 100)
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_GOLEM), 100)
        p.skills.setStaticLevel(Skills.CRAFTING, 30)
    }

    @Test
    fun starting_shows_badden_and_the_stage_varbit_follows_the_quest() {
        TestUtils.getMockPlayer("sots-start").use { p ->
            prerequisites(p)
            startQuest(p, Quests.SHADOW_OF_THE_STORM)
            assertEquals(ShadowOfTheStorm.STARTED, ShadowOfTheStorm.stage(p))
            assertEquals(10, getVarbit(p, ShadowOfTheStorm.VARBIT))
            assertEquals(1, getVarbit(p, ShadowOfTheStorm.VB_BADDEN))
            assertTrue(ShadowOfTheStorm.portalBlocked(p))
            ShadowOfTheStorm.setStage(p, ShadowOfTheStorm.JOINED)
            assertFalse(ShadowOfTheStorm.portalBlocked(p))
            assertEquals(1, getVarbit(p, ShadowOfTheStorm.VB_REEN))
            at(p, ShadowOfTheStorm.SECOND_RITUAL)
            assertEquals(110, getVarbit(p, ShadowOfTheStorm.VARBIT))
            at(p, ShadowOfTheStorm.FIGHT)
            assertEquals(120, getVarbit(p, ShadowOfTheStorm.VARBIT))
        }
    }

    @Test
    fun three_black_items_make_an_evil_outfit() {
        TestUtils.getMockPlayer("sots-black").use { p ->
            p.equipment.replace(Item(1165), 0)
            p.equipment.replace(Item(1125), 4)
            assertEquals(2, ShadowOfTheStorm.blackWorn(p))
            p.equipment.replace(Item(1077), 7)
            assertEquals(3, ShadowOfTheStorm.blackWorn(p))
        }
    }

    @Test
    fun denaths_order_banishes_and_the_tomes_order_summons() {
        TestUtils.getMockPlayer("sots-chant").use { p ->
            at(p, ShadowOfTheStorm.RITUAL)
            val tome = ShadowOfTheStorm.tomeOrder(p)
            assertEquals(5, tome.toSet().size)
            assertEquals(tome, ShadowOfTheStorm.tomeOrder(p))
            assertEquals(tome.reversed(), ShadowOfTheStorm.denathOrder(p))
            assertEquals(ShadowListeners.WRONG_WAY_ROUND, ShadowListeners.chantResult(p, tome))
            assertEquals(ShadowListeners.NOTHING, ShadowListeners.chantResult(p, listOf(0, 0, 0, 0, 0)))
            assertEquals(ShadowListeners.BANISHES, ShadowListeners.chantResult(p, tome.reversed()))
            ShadowListeners.banished(p)
            assertEquals(ShadowOfTheStorm.BANISHED, ShadowOfTheStorm.stage(p))
            assertEquals(1, getVarbit(p, ShadowOfTheStorm.VB_DAVE))

            assertFalse(ShadowListeners.circleFull(p))
            setVarbit(p, ShadowOfTheStorm.VB_DAVE, 2, true)
            setVarbit(p, ShadowOfTheStorm.VB_BADDEN, 2, true)
            setVarbit(p, ShadowOfTheStorm.VB_REEN, 2, true)
            setVarbit(p, ShadowOfTheStorm.VB_GOLEM, 1, true)
            assertTrue(ShadowListeners.implementOnGolem(p))
            assertEquals(2, getVarbit(p, ShadowOfTheStorm.VB_GOLEM))
            assertFalse(ShadowOfTheStorm.golemInCircle(p))
            setVarbit(p, ShadowOfTheStorm.VB_GOLEM, 3, true)
            assertTrue(ShadowListeners.circleFull(p))
            assertTrue(ShadowOfTheStorm.golemInCircle(p))
            assertEquals(7, ShadowListeners.castFor(p).size)

            at(p, ShadowOfTheStorm.SECOND_RITUAL)
            assertEquals(ShadowListeners.NOTHING, ShadowListeners.chantResult(p, tome.reversed()))
            assertEquals(ShadowListeners.SUMMONS, ShadowListeners.chantResult(p, tome))
            assertEquals(7, ShadowListeners.castFor(p).size)   // the player is the eighth
            ShadowListeners.summoned(p)
            assertEquals(ShadowOfTheStorm.FIGHT, ShadowOfTheStorm.stage(p))
            assertTrue(ShadowListeners.castFor(p).any { it.first == ShadowListeners.AGRITH_NAAR })
        }
    }

    @Test
    fun the_kill_makes_darklight_and_the_chosen_skill_gets_ten_thousand() {
        TestUtils.getMockPlayer("sots-reward").use { p ->
            at(p, ShadowOfTheStorm.FIGHT)
            p.equipment.replace(Item(ShadowOfTheStorm.DYED_SILVERLIGHT), 3)
            ShadowListeners.slain(p)
            assertEquals(ShadowOfTheStorm.SLAIN, ShadowOfTheStorm.stage(p))
            assertEquals(ShadowOfTheStorm.DARKLIGHT, p.equipment.get(3).id)
            assertTrue(ShadowOfTheStorm.rewardOwed(p))
            val points = p.questRepository.points
            val strength = p.skills.getExperience(Skills.STRENGTH)
            // Prayer is not a skill the reward can go to
            ShadowListeners.reward(p, Skills.PRAYER)
            assertEquals(ShadowOfTheStorm.SLAIN, ShadowOfTheStorm.stage(p))
            assertTrue(ShadowOfTheStorm.canCastSigil(p))
            ShadowListeners.reward(p, Skills.STRENGTH)
            assertTrue(isQuestComplete(p, Quests.SHADOW_OF_THE_STORM))
            assertEquals(points + 1, p.questRepository.points)
            assertTrue(p.skills.getExperience(Skills.STRENGTH) >= strength + 10000.0)
            assertEquals(ShadowOfTheStorm.VARBIT_COMPLETE, getVarbit(p, ShadowOfTheStorm.VARBIT))
            assertFalse(ShadowOfTheStorm.golemInCircle(p))
            // a second choice gives nothing
            val after = p.skills.getExperience(Skills.STRENGTH)
            ShadowListeners.reward(p, Skills.STRENGTH)
            assertEquals(after, p.skills.getExperience(Skills.STRENGTH))
        }
    }

    @Test
    fun darklight_needs_the_quest() {
        TestUtils.getMockPlayer("sots-gate").use { p ->
            prerequisites(p)
            // the unbuilt-quest rule's quest points too: Demon Slayer's 3, The Golem's 1 and 5
            p.questRepository.incrementPoints(9)
            assertFalse(hasRequirement(p, Quests.SHADOW_OF_THE_STORM, false))
            at(p, ShadowOfTheStorm.COMPLETE)
            assertTrue(hasRequirement(p, Quests.SHADOW_OF_THE_STORM, false))
            assertNotEquals(0, getVarbit(p, ShadowOfTheStorm.VARBIT))
        }
    }
}
