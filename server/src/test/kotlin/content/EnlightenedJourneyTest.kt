package content

import TestUtils
import content.data.Quests
import content.travel.BalloonTravelLocation
import content.quest.enlightenedjourney.EnlightenedJourney
import content.quest.enlightenedjourney.EnlightenedJourneyListeners
import core.api.getVarbit
import core.api.inInventory
import core.api.isQuestComplete
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Enlightened Journey: the origami balloon and its dyes, the route varbits each stage sets, and the rewards. */
class EnlightenedJourneyTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(EnlightenedJourney())
            EnlightenedJourneyListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) =
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.ENLIGHTENED_JOURNEY), stage)

    private fun use(p: Player, used: Int, with: Int) {
        InteractionListeners.run(p.inventory.getItem(Item(used)), p.inventory.getItem(Item(with)), IntType.ITEM, p)
        TestUtils.advanceTicks(2, false)
    }

    @Test
    fun papyrus_wool_and_a_candle_make_an_origami_balloon_once_auguste_asks_for_one() {
        TestUtils.getMockPlayer("ej-origami").use { p ->
            stage(p, EnlightenedJourney.STAGE_ORIGAMI_BALLOON)
            p.inventory.add(Item(Items.PAPYRUS_970), Item(Items.BALL_OF_WOOL_1759), Item(Items.CANDLE_36))
            use(p, Items.PAPYRUS_970, Items.BALL_OF_WOOL_1759)
            assertTrue(inInventory(p, Items.BALLOON_STRUCTURE_9933))
            use(p, Items.CANDLE_36, Items.BALLOON_STRUCTURE_9933)
            assertTrue(inInventory(p, Items.ORIGAMI_BALLOON_9934))
            assertEquals(35.0, p.skills.getExperience(Skills.CRAFTING), 0.01)
        }
    }

    @Test
    fun dye_colours_an_origami_balloon() {
        TestUtils.getMockPlayer("ej-dye").use { p ->
            stage(p, EnlightenedJourney.STAGE_COMPLETE)
            p.inventory.add(Item(Items.ORIGAMI_BALLOON_9934), Item(Items.RED_DYE_1763))
            use(p, Items.RED_DYE_1763, Items.ORIGAMI_BALLOON_9934)
            assertTrue(inInventory(p, EnlightenedJourneyListeners.DYED_BALLOONS[Items.RED_DYE_1763]!!))
            assertFalse(inInventory(p, Items.ORIGAMI_BALLOON_9934))
        }
    }

    @Test
    fun the_flight_opens_entrana_and_the_reward_opens_taverley_and_no_other_route() {
        TestUtils.getMockPlayer("ej-routes").use { p ->
            stage(p, EnlightenedJourney.STAGE_FLIGHT)
            p.questRepository.getQuest(Quests.ENLIGHTENED_JOURNEY).updateVarps(p)
            assertEquals(EnlightenedJourney.ENTRANA_BALLOON_COMPLETE_2, getVarbit(p, EnlightenedJourney.VARBIT_ENTRANA_BALLOON_2867))
            assertEquals(0, getVarbit(p, EnlightenedJourney.VARBIT_TAVERLEY_BALLOON_2868))
            stage(p, EnlightenedJourney.STAGE_CLAIM_REWARD)
            p.questRepository.getQuest(Quests.ENLIGHTENED_JOURNEY).updateVarps(p)
            assertEquals(EnlightenedJourney.TAVERLEY_BALLOON_AUGUSTE_1, getVarbit(p, EnlightenedJourney.VARBIT_TAVERLEY_BALLOON_2868))
            assertEquals(0, getVarbit(p, BalloonTravelLocation.VARROCK.varbit))
        }
    }

    @Test
    fun finishing_gives_the_bomber_set_and_the_experience_at_quest_rate() {
        TestUtils.getMockPlayer("ej-finish").use { p ->
            stage(p, EnlightenedJourney.STAGE_CLAIM_REWARD)
            p.questRepository.getQuest(Quests.ENLIGHTENED_JOURNEY).finish(p)
            assertTrue(isQuestComplete(p, Quests.ENLIGHTENED_JOURNEY))
            assertTrue(inInventory(p, Items.BOMBER_JACKET_9944))
            assertTrue(inInventory(p, Items.BOMBER_CAP_9945))
            assertEquals(4000.0, p.skills.getExperience(Skills.FIREMAKING), 0.01)
            assertEquals(3000.0, p.skills.getExperience(Skills.FARMING), 0.01)
        }
    }
}
