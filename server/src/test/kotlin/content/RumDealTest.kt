package content

import TestUtils
import content.data.Quests
import content.quest.rumdeal.RumDeal
import content.quest.rumdeal.RumDealListeners
import core.api.*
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
import org.rs09.consts.Items

/** Rum Deal: the stage changes its objects make, from the blindweed patch to the output tap, and the rewards. */
class RumDealTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(RumDeal())
            RumDealListeners().defineListeners()
        }
        val PATCH = Location(2162, 5069, 0)
        val HOPPER = Location(2142, 5102, 2)
        val BARREL = Location(2141, 5102, 2)
        // the floor south of the two is not walkable: the hopper is reached from the north, the barrel from the west
        val HOPPER_SIDE = Location(2142, 5103, 2)
        val BARREL_SIDE = Location(2140, 5102, 2)
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.RUM_DEAL), stage)
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location, from: Location = loc.transform(0, -1, 0)) {
        p.location = from // beside it: the use-with walks to the scenery before it runs
        InteractionListeners.run(Item(item), Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(6, false)
    }
    private fun option(p: Player, scenery: Int, loc: Location, option: String, from: Location = loc.transform(0, -1, 0)) {
        p.location = from
        InteractionListeners.run(scenery, IntType.SCENERY, option, p, Scenery(scenery, loc))
        TestUtils.advanceTicks(6, false)
    }

    @Test
    fun the_window_cutscene_starts_after_the_captains_talk_has_closed() {
        TestUtils.getMockPlayer("rum-window").use { p ->
            stage(p, RumDeal.ON_ISLAND)
            core.game.dialogue.DialogueLabeller.open(p, content.quest.rumdeal.CaptainBraindeathDialogue(), core.game.node.entity.npc.NPC(2827, p.location))
            var n = 0
            while (p.dialogueInterpreter.dialogue != null && n++ < 60) p.dialogueInterpreter.handle(0, 0)
            // the talk closes on "Them!"; started inside it, the cutscene lost its first caption to that close and the
            // player stayed locked
            assertEquals(null, p.getAttribute<Any?>(core.game.activity.Cutscene.ATTRIBUTE_CUTSCENE, null))
            TestUtils.advanceTicks(3, false)
            assertTrue(p.getAttribute<Any?>(core.game.activity.Cutscene.ATTRIBUTE_CUTSCENE, null) != null)
        }
    }

    @Test
    fun the_quest_starts_at_its_first_config_value() {
        TestUtils.getMockPlayer("rum-start").use { p ->
            for (q in arrayOf(Quests.ZOGRE_FLESH_EATERS, Quests.PRIEST_IN_PERIL)) p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
            p.questRepository.getQuest(Quests.RUM_DEAL)!!.start(p)
            assertEquals(RumDeal.STARTED, RumDeal.stage(p))
            assertEquals(RumDeal.STARTED, getVarp(p, RumDeal.VARP))
        }
    }

    @Test
    fun the_blindweed_is_raked_planted_grown_and_picked() {
        TestUtils.getMockPlayer("rum-patch").use { p ->
            stage(p, RumDeal.GROW_BLINDWEED)
            p.skills.setStaticLevel(Skills.FARMING, 40)
            p.inventory.add(Item(Items.RAKE_5341), Item(Items.SEED_DIBBER_5343), Item(Items.BLINDWEED_SEED_6710))
            repeat(3) { useOn(p, Items.RAKE_5341, RumDealListeners.PATCH_STATES[getVarbit(p, RumDeal.VARBIT_PATCH)], PATCH) }
            assertEquals(3, getVarbit(p, RumDeal.VARBIT_PATCH))
            useOn(p, Items.BLINDWEED_SEED_6710, RumDealListeners.PATCH_STATES[3], PATCH)
            assertEquals(4, getVarbit(p, RumDeal.VARBIT_PATCH))
            assertEquals(RumDeal.PLANTED, RumDeal.stage(p))
            // five minutes pass
            setAttribute(p, RumDeal.ATTR_PLANTED_AT, platform.clock.GameClock.millis() - RumDealListeners.GROW_MS - 1)
            RumDealListeners.growCheck(p)
            assertEquals(5, getVarbit(p, RumDeal.VARBIT_PATCH))
            option(p, RumDealListeners.PATCH_STATES[5], PATCH, "pick")
            assertTrue(inInventory(p, Items.BLINDWEED_6711))
            assertEquals(RumDeal.PICKED, RumDeal.stage(p))
        }
    }

    @Test
    fun the_hopper_takes_each_ingredient_only_at_its_stage() {
        TestUtils.getMockPlayer("rum-hopper").use { p ->
            stage(p, RumDeal.SHOWN_BLINDWEED)
            p.inventory.add(Item(Items.BLINDWEED_6711), Item(Items.BUCKET_OF_WATER_6712))
            useOn(p, Items.BUCKET_OF_WATER_6712, RumDealListeners.HOPPER, HOPPER, HOPPER_SIDE)
            assertTrue(inInventory(p, Items.BUCKET_OF_WATER_6712)) // not yet
            useOn(p, Items.BLINDWEED_6711, RumDealListeners.HOPPER, HOPPER, HOPPER_SIDE)
            assertEquals(RumDeal.BLINDWEED_IN, RumDeal.stage(p))
            stage(p, RumDeal.HAVE_WATER)
            useOn(p, Items.BUCKET_OF_WATER_6712, RumDealListeners.HOPPER, HOPPER, HOPPER_SIDE)
            assertEquals(RumDeal.WATER_IN, RumDeal.stage(p))
            assertTrue(inInventory(p, Items.BUCKET_1925))
        }
    }

    @Test
    fun five_sea_creatures_go_in_the_barrel_before_the_lever_works() {
        TestUtils.getMockPlayer("rum-barrel").use { p ->
            stage(p, RumDeal.FETCH_SLUGS)
            p.inventory.add(Item(Items.SLUGLINGS_6715, 1), Item(Items.SLUGLINGS_6715, 1), Item(Items.SLUGLINGS_6715, 1), Item(Items.SLUGLINGS_6715, 1), Item(Items.KARAMTHULHU_6716, 1), Item(Items.SLUGLINGS_6715, 1))
            option(p, 10166, Location(2141, 5103, 2), "pull", Location(2140, 5103, 2))
            assertEquals(RumDeal.FETCH_SLUGS, RumDeal.stage(p)) // nothing in the barrel yet
            repeat(4) { useOn(p, Items.SLUGLINGS_6715, RumDealListeners.PRESSURE_BARREL, BARREL, BARREL_SIDE) }
            useOn(p, Items.KARAMTHULHU_6716, RumDealListeners.PRESSURE_BARREL, BARREL, BARREL_SIDE)
            assertEquals(5, getVarbit(p, RumDeal.VARBIT_BARREL))
            useOn(p, Items.SLUGLINGS_6715, RumDealListeners.PRESSURE_BARREL, BARREL, BARREL_SIDE)
            assertEquals(1, amountInInventory(p, Items.SLUGLINGS_6715)) // a sixth won't fit
            option(p, 10165, Location(2141, 5103, 2), "pull", Location(2140, 5103, 2))
            assertEquals(RumDeal.PRESSURISED, RumDeal.stage(p))
        }
    }

    @Test
    fun the_output_tap_fills_a_bucket_with_swill_once_brewed() {
        TestUtils.getMockPlayer("rum-tap").use { p ->
            stage(p, RumDeal.SERVE_DONNIE)
            p.inventory.add(Item(Items.BUCKET_1925))
            option(p, RumDealListeners.OUTPUT_TAP, Location(2142, 5093, 1), "turn")
            assertTrue(inInventory(p, Items.UNSANITARY_SWILL_6719))
            assertFalse(inInventory(p, Items.BUCKET_1925))
        }
    }

    @Test
    fun finishing_rewards_the_xp_and_clears_the_quest_items() {
        TestUtils.getMockPlayer("rum-done").use { p ->
            stage(p, RumDeal.DONNIE_DRANK)
            p.inventory.add(Item(Items.SLUGLINGS_6715), Item(Items.HOLY_WRENCH_6714))
            val before = p.skills.getExperience(Skills.PRAYER)
            finishQuest(p, Quests.RUM_DEAL)
            assertTrue(isQuestComplete(p, Quests.RUM_DEAL))
            assertEquals(RumDeal.VARP_COMPLETE, getVarp(p, RumDeal.VARP))
            assertTrue(p.skills.getExperience(Skills.PRAYER) > before)
            assertFalse(inInventory(p, Items.SLUGLINGS_6715))
            assertTrue(inInventory(p, Items.HOLY_WRENCH_6714))
        }
    }
}
