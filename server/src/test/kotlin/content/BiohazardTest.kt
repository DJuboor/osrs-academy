package content

import TestUtils
import content.data.Quests
import content.quest.biohazard.*
import core.api.finishQuest
import core.api.getVarp
import core.api.isQuestComplete
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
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
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as SceneryObj

/** Biohazard: the stage changes its objects and items make, the errand boys' vial rule, and the rewards at the end. */
class BiohazardTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(Biohazard())
            QuestRepository.register(content.quest.plaguecity.PlagueCity()) // Elena's requirement
            BiohazardListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.BIOHAZARD), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        InteractionListeners.run(Item(item), Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(6, false)
    }

    @Test
    fun elena_starts_the_quest_at_its_first_config_value() {
        TestUtils.getMockPlayer("bio-start").use { p ->
            done(p, Quests.PLAGUE_CITY)
            startQuest(p, Quests.BIOHAZARD)
            assertEquals(Biohazard.STARTED, Biohazard.stage(p))
            assertEquals(Biohazard.STARTED, getVarp(p, Biohazard.VARP))
        }
    }

    @Test
    fun bird_feed_then_pigeons_distract_the_watchtower_and_the_ladder_crosses_the_wall() {
        // Given a player Jerico has sent to the wall, with his bird feed and a cage of pigeons
        TestUtils.getMockPlayer("bio-pigeons").use { p ->
            stage(p, Biohazard.SPOKEN_JERICO)
            p.inventory.add(Item(Items.BIRD_FEED_422), Item(Biohazard.PIGEONS))
            p.location = Location(2561, 3300, 0)
            // When the feed goes onto the watchtower and the cage is opened beside it
            useOn(p, Items.BIRD_FEED_422, SceneryObj.WATCHTOWER_FENCE_2067, Location(2561, 3301, 0))
            assertEquals(Biohazard.USED_BIRDFEED, Biohazard.stage(p))
            InteractionListeners.run(Biohazard.PIGEONS, IntType.ITEM, "open", p, p.inventory.getItem(Item(Biohazard.PIGEONS)))
            TestUtils.advanceTicks(6, false)
            // Then the pigeons are out, the cage is empty, and the rope ladder lands in West Ardougne
            assertEquals(Biohazard.RELEASED_PIGEONS, Biohazard.stage(p))
            assertEquals(1, p.inventory.getAmount(Biohazard.EMPTY_CAGE))
            BiohazardListeners.climbLadder(p, BiohazardListeners.WEST_OF_WALL)
            TestUtils.advanceTicks(6, false)
            assertEquals(Biohazard.CLIMBED_LADDER, Biohazard.stage(p))
            assertEquals(BiohazardListeners.WEST_OF_WALL, p.location)
        }
    }

    @Test
    fun the_pigeons_stay_in_the_cage_away_from_the_watchtower() {
        TestUtils.getMockPlayer("bio-cage").use { p ->
            stage(p, Biohazard.USED_BIRDFEED)
            p.inventory.add(Item(Biohazard.PIGEONS))
            p.location = Location(2612, 3324, 0)
            InteractionListeners.run(Biohazard.PIGEONS, IntType.ITEM, "open", p, p.inventory.getItem(Item(Biohazard.PIGEONS)))
            assertEquals(Biohazard.USED_BIRDFEED, Biohazard.stage(p))
            assertEquals(1, p.inventory.getAmount(Biohazard.PIGEONS))
        }
    }

    @Test
    fun a_rotten_apple_poisons_the_stew_the_mourner_drops_the_key_and_the_crate_holds_the_distillator() {
        TestUtils.getMockPlayer("bio-hq").use { p ->
            stage(p, Biohazard.CLIMBED_LADDER)
            p.inventory.add(Item(Items.ROTTEN_APPLE_1984))
            p.location = Location(2544, 3332, 0)
            useOn(p, Items.ROTTEN_APPLE_1984, SceneryObj.CAULDRON_2043, Location(2543, 3332, 0))
            assertEquals(Biohazard.POISONED_STEW, Biohazard.stage(p))
            SickMournerBehavior().onDeathFinished(NPC(NPCs.MOURNER_370), p)
            assertEquals(1, p.inventory.getAmount(Biohazard.KEY))
            p.location = Location(2554, 3326, 1) // beside the crate: the search runs when the walk to it ends
            InteractionListeners.run(SceneryObj.CRATE_2064, IntType.SCENERY, "search", p, Scenery(SceneryObj.CRATE_2064, Location(2554, 3327, 1)))
            TestUtils.advanceTicks(3, false)
            assertEquals(Biohazard.FOUND_DISTILLATOR, Biohazard.stage(p))
            assertEquals(1, p.inventory.getAmount(Items.DISTILLATOR_420))
        }
    }

    @Test
    fun each_errand_boy_is_trusted_with_one_vial_only() {
        assertEquals(Items.SULPHURIC_BROLINE_417, ErrandBoy.HOPS.trusted)
        assertEquals(Items.LIQUID_HONEY_416, ErrandBoy.CHANCY.trusted)
        assertEquals(Items.ETHENEA_415, ErrandBoy.DA_VINCI.trusted)
    }

    @Test
    fun the_varrock_guard_takes_the_vials_but_not_the_sample() {
        // Given a player carrying everything into Varrock's south-east quarter themselves
        TestUtils.getMockPlayer("bio-guard").use { p ->
            stage(p, Biohazard.SPOKEN_CHEMIST)
            Biohazard.VIALS.forEach { p.inventory.add(Item(it)) }
            p.inventory.add(Item(Items.PLAGUE_SAMPLE_418), Item(Items.TOUCH_PAPER_419))
            p.location = Location(3263, 3405, 0)
            // the map's own gate: a made-up object on its tile sits behind the real gate's wall and is never reached
            val gate = (3262..3265).flatMap { x -> (3404..3407).map { y -> core.game.world.map.RegionManager.getObject(x, y, 0) } }
                .first { it != null && (it.id == SceneryObj.GATE_2050 || it.id == SceneryObj.GATE_2051) }!!
            InteractionListeners.run(gate.id, IntType.SCENERY, "open", p, gate)
            TestUtils.advanceTicks(3, false)
            // Then the three vials are gone and the sample and touch paper are not
            assertEquals(0, Biohazard.VIALS.sumOf { p.inventory.getAmount(it) })
            assertEquals(1, p.inventory.getAmount(Items.PLAGUE_SAMPLE_418))
            assertEquals(1, p.inventory.getAmount(Items.TOUCH_PAPER_419))
        }
    }

    @Test
    fun king_lathas_pays_three_points_and_thieving_xp_and_the_config_says_complete() {
        TestUtils.getMockPlayer("bio-done").use { p ->
            stage(p, Biohazard.REPORTED_ELENA)
            val points = p.questRepository.points
            val xp = p.skills.getExperience(Skills.THIEVING)
            assertFalse(isQuestComplete(p, Quests.BIOHAZARD))
            finishQuest(p, Quests.BIOHAZARD)
            assertTrue(isQuestComplete(p, Quests.BIOHAZARD))
            assertEquals(points + 3, p.questRepository.points)
            assertTrue(p.skills.getExperience(Skills.THIEVING) >= xp + 1250.0)
            assertEquals(Biohazard.VARP_COMPLETE, getVarp(p, Biohazard.VARP))
        }
    }

    /** Elena is home once Plague City is done: she is who starts Biohazard. */
    @Test
    fun elena_is_home_after_plague_city() {
        TestUtils.getMockPlayer("bio-elena").use { p ->
            val plague = p.questRepository.getQuest(Quests.PLAGUE_CITY)
            plague.updateVarps(p)
            assertEquals(0, core.api.getVarbit(p, content.quest.plaguecity.PlagueCity.ELENA_HOME))
            p.questRepository.setStageNonmonotonic(plague, 100)
            plague.updateVarps(p)
            assertEquals(1, core.api.getVarbit(p, content.quest.plaguecity.PlagueCity.ELENA_HOME))
        }
    }
}
