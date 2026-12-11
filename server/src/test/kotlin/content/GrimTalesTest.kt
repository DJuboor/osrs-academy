package content

import TestUtils
import content.data.Quests
import content.quest.grimtales.*
import core.api.getVarbit
import core.api.setVarbit
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Grim Tales: the stages its objects move, the piano's tune, the potion's gate, Glod's goblin and the rewards. */
class GrimTalesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(GrimTales())
            QuestRepository.register(content.quest.witchshouse.WitchsHouse())
            GrimTalesListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) {
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.GRIM_TALES), stage)
        p.questRepository.getQuest(Quests.GRIM_TALES).updateVarps(p) // the quest's own setStage sends the varbit
    }
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        InteractionListeners.run(Item(item), Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(4, false)
    }

    @Test
    fun climbing_inside_the_mouse_walls_keeps_you_shrunk_and_leaving_them_does_not() {
        TestUtils.getMockPlayer("gt-walls").use { p ->
            setVarbit(p, GrimTales.VB_SMALL, 1)
            p.location = Location.create(2268, 5519, 2) // up the nails, still in the walls
            GrimTalesMouseWalls().areaLeave(p, false)
            assertEquals(1, getVarbit(p, GrimTales.VB_SMALL))
            p.location = Location.create(2903, 3466, 0) // out of the walls
            GrimTalesMouseWalls().areaLeave(p, false)
            assertEquals(0, getVarbit(p, GrimTales.VB_SMALL))
        }
    }

    @Test
    fun the_cloud_is_served_glod_then_the_golden_goblin() {
        TestUtils.getMockPlayer("gt-glod").use { p ->
            p.location = Location.create(2921, 3425, 0)
            assertEquals(null, GlodCloud.move(p)) // on the ground: the step's own climb
            p.location = Location.create(2139, 5520, 3)
            val glod = core.game.node.entity.npc.NPC(GrimTales.GLOD, Location.create(2143, 5533, 3)).also { it.init() }
            core.api.setAttribute(p, GlodCloud.ATTR_GLOD, glod)
            try {
                assertEquals(mapOf("option" to "Attack"), GlodCloud.move(p)!!["action"])
                glod.clear()
                val g = core.game.node.item.GroundItemManager.create(core.game.node.item.Item(org.rs09.consts.Items.GOLDEN_GOBLIN_11210), Location.create(2143, 5533, 3), p)
                assertEquals(mapOf("option" to "Take"), GlodCloud.move(p)!!["action"])
                core.game.node.item.GroundItemManager.destroy(g)
                // Glod beaten and the goblin taken: back down the beanstalk (travel had no way off the cloud to Sylas)
                assertEquals(mapOf("option" to "Climb-down"), GlodCloud.move(p)!!["action"])
            } finally { if (glod.isActive) glod.clear() }
        }
    }

    @Test
    fun glod_can_be_walked_to_from_where_the_cloud_lands_the_player() {
        TestUtils.getMockPlayer("gt-reach").use { p ->
            // the cloud's copy has the map's own tiles: tried there
            p.location = GlodCloud.ARRIVE
            val glod = core.game.node.entity.npc.NPC(GrimTales.GLOD, GlodCloud.GLOD_SPAWN).also { it.init() }
            try {
                val path = core.game.world.map.path.Pathfinder.find(p, glod)
                assertTrue(path.isSuccessful && !path.isMoveNear, "no walk from the landing to Glod (size ${glod.size()}) at his spawn: ${path.points.lastOrNull()}")
            } finally { glod.clear() }
        }
    }

    @Test
    fun the_quest_varbit_carries_the_stage_and_sixty_when_complete() {
        TestUtils.getMockPlayer("gt-varbit").use { p ->
            stage(p, GrimTales.HAS_BEANS)
            assertEquals(GrimTales.HAS_BEANS, getVarbit(p, GrimTales.VARBIT))
            stage(p, GrimTales.COMPLETE)
            assertEquals(GrimTales.VARBIT_COMPLETE, getVarbit(p, GrimTales.VARBIT))
        }
    }

    @Test
    fun the_piano_opens_its_compartment_only_for_the_whole_tune_in_order() {
        TestUtils.getMockPlayer("gt-piano").use { p ->
            stage(p, GrimTales.STARTED)
            setVarbit(p, GrimTales.VB_DWARFQUEST, 20)
            assertTrue(GrimTalesListeners.playPiano(p))
            // a wrong key part way through starts the tune again
            for (k in GrimTalesListeners.TUNE.take(4)) GrimTalesListeners.pressKey(p, k)
            GrimTalesListeners.pressKey(p, 24)
            assertEquals(0, getVarbit(p, GrimTales.VB_PIANOTRACK))
            // the answer is the whole tune, every key in order, since playing the piano starts it over
            val keys = GrimTalesListeners.puzzleClicks(p)!!.map { it["component"] as Int }
            assertEquals(GrimTalesListeners.TUNE.toList(), keys)
            for (k in keys) GrimTalesListeners.pressKey(p, k)
            assertEquals(1, getVarbit(p, GrimTales.VB_PIANO_USED))
            p.location = Location(2906, 9870, 0) // beside the piano: the option walks to it first
            InteractionListeners.run(24722, IntType.SCENERY, "search", p, Scenery(24722, Location(2907, 9870, 0)))
            TestUtils.advanceTicks(2, false)
            assertEquals(2, p.inventory.getAmount(Items.SHRUNK_OGLEROOT_11205))
            assertEquals(1, p.inventory.getAmount(Items.SHRINKING_RECIPE_11202))
            assertTrue(GrimTales.canMakeShrinkPotion(p))
        }
    }

    @Test
    fun the_piano_keeps_its_old_message_before_miazrqa_mentions_it() {
        TestUtils.getMockPlayer("gt-piano-early").use { p ->
            stage(p, GrimTales.STARTED)
            assertFalse(GrimTalesListeners.playPiano(p))
            assertFalse(GrimTales.canMakeShrinkPotion(p))
        }
    }

    @Test
    fun beans_need_a_dibber_then_the_mound_takes_them() {
        TestUtils.getMockPlayer("gt-beans").use { p ->
            stage(p, GrimTales.HAS_BEANS)
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.FARMING, 45)
            p.inventory.add(Item(Items.MAGIC_BEANS_11211))
            p.location = Location(2920, 3426, 0)
            useOn(p, Items.MAGIC_BEANS_11211, 24884, GrimTales.MOUND)
            assertEquals(0, getVarbit(p, GrimTales.VB_STALK))
            p.inventory.add(Item(Items.SEED_DIBBER_5343))
            useOn(p, Items.MAGIC_BEANS_11211, 24884, GrimTales.MOUND)
            assertEquals(1, getVarbit(p, GrimTales.VB_STALK))
            assertEquals(0, p.inventory.getAmount(Items.MAGIC_BEANS_11211))
        }
    }

    @Test
    fun glod_drops_the_goblin_only_for_a_player_on_the_quest_without_one() {
        TestUtils.getMockPlayer("gt-glod").use { p ->
            stage(p, GrimTales.STALK_GROWN)
            val drops = arrayListOf(Item(Items.BIG_BONES_532, 2), Item(Items.GOLDEN_GOBLIN_11210))
            GlodBehavior().onDropTableRolled(NPC(GrimTales.GLOD), p, drops)
            assertEquals(1, drops.count { it.id == Items.GOLDEN_GOBLIN_11210 })
            stage(p, GrimTales.GAVE_GOBLIN)
            val later = arrayListOf(Item(Items.GOLDEN_GOBLIN_11210))
            GlodBehavior().onDropTableRolled(NPC(GrimTales.GLOD), p, later)
            assertEquals(0, later.count { it.id == Items.GOLDEN_GOBLIN_11210 })
            GlodBehavior().onDeathFinished(NPC(GrimTales.GLOD), p)
            assertEquals(1, getVarbit(p, GrimTales.VB_GIANT_DEAD))
        }
    }

    @Test
    fun the_stalk_is_too_thick_to_chop_until_shrunk() {
        TestUtils.getMockPlayer("gt-chop").use { p ->
            stage(p, GrimTales.GAVE_GOBLIN)
            setVarbit(p, GrimTales.VB_STALK, 2)
            p.inventory.add(Item(Items.BRONZE_AXE_1351))
            p.location = Location(2920, 3426, 0)
            InteractionListeners.run(24884, IntType.SCENERY, "chop", p, Scenery(24884, GrimTales.MOUND))
            TestUtils.advanceTicks(4, false)
            assertEquals(2, getVarbit(p, GrimTales.VB_STALK))
            assertEquals(GrimTales.GAVE_GOBLIN, GrimTales.stage(p))
        }
    }

    @Test
    fun finishing_gives_the_2009_rewards() {
        TestUtils.getMockPlayer("gt-finish").use { p ->
            stage(p, GrimTales.STALK_CUT)
            val wc = p.skills.getExperience(core.game.node.entity.skill.Skills.WOODCUTTING)
            core.api.finishQuest(p, Quests.GRIM_TALES)
            assertTrue(core.api.isQuestComplete(p, Quests.GRIM_TALES))
            assertTrue(p.skills.getExperience(core.game.node.entity.skill.Skills.WOODCUTTING) > wc)
        }
    }

    @Test
    fun miazrqas_spare_key_opens_the_witchs_front_door_after_witchs_house() {
        TestUtils.getMockPlayer("gt-witch-door").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.WITCHS_HOUSE), 100)
            p.location = Location.create(2899, 3473, 0)
            val door = core.game.world.map.RegionManager.getObject(Location.create(2900, 3473, 0))!!
            content.quest.witchshouse.WitchsHousePlugin().handle(p, door, "open")
            TestUtils.advanceTicks(5, false)
            assertEquals(2899, p.location.x) // no key: the lock has changed
            p.inventory.add(Item(Items.DOOR_KEY_2409))
            content.quest.witchshouse.WitchsHousePlugin().handle(p, door, "open")
            TestUtils.advanceTicks(5, false)
            assertTrue(p.location.x >= 2901, "${p.location}")
        }
    }
}
