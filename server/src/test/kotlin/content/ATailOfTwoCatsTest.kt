package content

import TestUtils
import content.data.Quests
import content.quest.tailoftwocats.ATailOfTwoCats
import content.quest.tailoftwocats.TwoCatsBob
import content.quest.tailoftwocats.TwoCatsListeners
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper
import core.api.finishQuest
import core.api.getVarbit
import core.api.inInventory
import core.api.amountInInventory
import core.api.isQuestComplete
import core.api.setVarbit
import core.api.startQuest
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

/** A Tail of Two Cats: the start, the chores and what they draw, the locator's compass, and the present at the end. */
class ATailOfTwoCatsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(ATailOfTwoCats())
            QuestRepository.register(IcthlarinsLittleHelper())
            TwoCatsListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.A_TAIL_OF_TWO_CATS), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
    private val house = Location.create(2919, 3557, 0)
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        InteractionListeners.run(Item(item), Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(6, false)
    }

    @Test
    fun the_holiday_scenes_dragon_lair_holds_only_the_scenes_cast() {
        TestUtils.getMockPlayer("tc-holiday").use { p ->
            val scene = content.quest.tailoftwocats.HolidayCutscene(p)
            scene.start()
            scene.runStage(12) // the King Black Dragon's lair
            val inLair = core.game.world.map.RegionManager.getLocalNPCs(scene.base.transform(32, 32, 0), 46).filter { it.location.regionId == scene.base.regionId }
            assertTrue(inLair.none { it.id == org.rs09.consts.NPCs.KING_BLACK_DRAGON_50 }, "${inLair.map { it.id }}")
            assertTrue(inLair.any { it.id == 2642 }, "${inLair.map { it.id }}") // the scene's own, who only talks
            scene.end(false)
        }
    }

    @Test
    fun unferth_starts_the_quest_at_the_varbits_first_value() {
        TestUtils.getMockPlayer("twocats-start").use { p ->
            assertFalse(startQuest(p, Quests.A_TAIL_OF_TWO_CATS))
            done(p, Quests.ICTHLARINS_LITTLE_HELPER)
            assertTrue(startQuest(p, Quests.A_TAIL_OF_TWO_CATS))
            assertEquals(ATailOfTwoCats.STARTED, ATailOfTwoCats.stage(p))
            assertEquals(ATailOfTwoCats.STARTED, getVarbit(p, ATailOfTwoCats.VARBIT))
        }
    }

    @Test
    fun the_five_chores_draw_the_house_and_the_last_sends_you_to_unferth() {
        TestUtils.getMockPlayer("twocats-chores").use { p ->
            p.location = house
            stage(p, ATailOfTwoCats.TOLD_BOB)
            TwoCatsListeners.giveChores(p)
            assertEquals(ATailOfTwoCats.CHORES, ATailOfTwoCats.stage(p))
            assertEquals(4, getVarbit(p, ATailOfTwoCats.VB_HAIR))
            assertTrue(inInventory(p, ATailOfTwoCats.CHORES_LIST))

            p.inventory.add(Item(1511), Item(ATailOfTwoCats.TINDERBOX), Item(ATailOfTwoCats.CHOCOLATE_CAKE), Item(ATailOfTwoCats.BUCKET_OF_MILK))
            useOn(p, 1511, 9440, Location.create(2919, 3557, 0))
            assertEquals(1, getVarbit(p, ATailOfTwoCats.VB_FIRE))
            useOn(p, ATailOfTwoCats.TINDERBOX, 9441, Location.create(2919, 3557, 0))
            assertEquals(2, getVarbit(p, ATailOfTwoCats.VB_FIRE))
            useOn(p, ATailOfTwoCats.BUCKET_OF_MILK, 9431, Location.create(2920, 3556, 0))
            assertEquals(2, getVarbit(p, ATailOfTwoCats.VB_TABLE))
            assertTrue(inInventory(p, ATailOfTwoCats.BUCKET))
            useOn(p, ATailOfTwoCats.CHOCOLATE_CAKE, 9432, Location.create(2920, 3556, 0))
            assertEquals(4, getVarbit(p, ATailOfTwoCats.VB_TABLE))

            InteractionListeners.run(9437, IntType.SCENERY, "make", p, Scenery(9437, Location.create(2917, 3556, 0)))
            TestUtils.advanceTicks(6, false)
            assertEquals(1, getVarbit(p, ATailOfTwoCats.VB_BED))

            setVarbit(p, ATailOfTwoCats.VB_HAIR, 8)
            setVarbit(p, ATailOfTwoCats.VB_PATCH, 8)
            TwoCatsListeners.choreDone(p)
            assertEquals(ATailOfTwoCats.CHORES_DONE, ATailOfTwoCats.stage(p))
        }
    }

    @Test
    fun shears_on_unferth_as_he_is_spawned_cut_his_hair() {
        TestUtils.getMockPlayer("twocats-shears").use { p ->
            stage(p, ATailOfTwoCats.TOLD_BOB)
            TwoCatsListeners.giveChores(p)
            p.inventory.add(Item(org.rs09.consts.Items.SHEARS_1735))
            // the spawn is the wrapper id; its children (by his hair) have no tile of their own
            val unferth = NPC.create(TwoCatsListeners.UNFERTH_SPAWN, Location.create(2921, 3558, 0)).also { it.init() }
            p.location = Location.create(2920, 3558, 0)
            InteractionListeners.run(Item(org.rs09.consts.Items.SHEARS_1735), unferth, IntType.NPC, p)
            TestUtils.advanceTicks(20, false)
            assertEquals(8, getVarbit(p, ATailOfTwoCats.VB_HAIR))
            unferth.clear()
        }
    }

    @Test
    fun the_bed_is_not_made_before_bob_asks() {
        TestUtils.getMockPlayer("twocats-bed").use { p ->
            p.location = house
            stage(p, ATailOfTwoCats.ENCHANTED)
            InteractionListeners.run(9437, IntType.SCENERY, "make", p, Scenery(9437, Location.create(2917, 3556, 0)))
            TestUtils.advanceTicks(6, false)
            assertEquals(0, getVarbit(p, ATailOfTwoCats.VB_BED))
        }
    }

    @Test
    fun the_locator_points_the_eight_ways() {
        val here = Location.create(3200, 3200, 0)
        assertEquals(0, TwoCatsBob.directionTo(here, Location.create(3200, 3300, 0)))
        assertEquals(1, TwoCatsBob.directionTo(here, Location.create(3300, 3300, 0)))
        assertEquals(2, TwoCatsBob.directionTo(here, Location.create(3300, 3200, 0)))
        assertEquals(4, TwoCatsBob.directionTo(here, Location.create(3200, 3100, 0)))
        assertEquals(6, TwoCatsBob.directionTo(here, Location.create(3100, 3200, 0)))
        assertEquals(7, TwoCatsBob.directionTo(here, Location.create(3100, 3300, 0)))
    }

    @Test
    fun finishing_gives_the_present_and_it_holds_two_lamps_and_a_mouse_toy() {
        TestUtils.getMockPlayer("twocats-finish").use { p ->
            stage(p, ATailOfTwoCats.HOLIDAY_SEEN)
            finishQuest(p, Quests.A_TAIL_OF_TWO_CATS)
            assertTrue(isQuestComplete(p, Quests.A_TAIL_OF_TWO_CATS))
            assertEquals(ATailOfTwoCats.VARBIT_COMPLETE, getVarbit(p, ATailOfTwoCats.VARBIT))
            assertTrue(inInventory(p, ATailOfTwoCats.PRESENT))
            InteractionListeners.run(ATailOfTwoCats.PRESENT, IntType.ITEM, "open", p, p.inventory.get(p.inventory.getSlot(Item(ATailOfTwoCats.PRESENT))))
            TestUtils.advanceTicks(2, false)
            assertEquals(2, amountInInventory(p, ATailOfTwoCats.LAMP))
            assertTrue(inInventory(p, ATailOfTwoCats.MOUSE_TOY))
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("atailoftwoca-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.tailoftwocats.ApothecaryTwoCatsDialogue() }, "nurse" to "vial"))
        }
    }
}
