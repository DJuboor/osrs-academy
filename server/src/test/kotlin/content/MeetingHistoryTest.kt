package content

import TestUtils
import content.data.Quests
import content.quest.meetinghistory.*
import content.quest.meetinghistory.MeetingHistory.Companion as MH
import core.api.getVarbit
import core.api.inInventory
import core.api.setAttribute
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Meeting History: the quest's start, the medicine, the fruit trees, the brooch, the stories' count and the key's hunt. */
class MeetingHistoryTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(MeetingHistory())
            QuestRepository.register(content.quest.makinghistory.MakingHistory())
            MeetingHistoryListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.MEETING_HISTORY), stage)
    private fun use(p: Player, a: Int, b: Int) { InteractionListeners.run(Item(a), Item(b), IntType.ITEM, p); TestUtils.advanceTicks(2, false) }
    /** Use-with walks to the object first: the player starts where that walk ends, on the map's own object where it has one. */
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        val target = core.game.world.map.RegionManager.getObject(loc.x, loc.y, loc.z, scenery, -1) ?: Scenery(scenery, loc)
        p.location = loc.transform(-1, 0, 0)
        core.game.interaction.DestinationFlag.OBJECT.getDestination(p, target)?.let { p.location = it }
        InteractionListeners.run(p.inventory.getItem(Item(item)) ?: Item(item), target, IntType.SCENERY, p)
        TestUtils.advanceTicks(3, false)
    }

    @Test
    fun starting_plants_every_seedling_in_the_wrong_patch() {
        TestUtils.getMockPlayer("mh-start").use { p ->
            p.questRepository.getQuest(Quests.MEETING_HISTORY).start(p)
            assertEquals(MH.NOTES_GIVEN, MH.stage(p))
            for (patch in MH.PATCHES) assertEquals(patch.wrong, getVarbit(p, patch.varbit))
            assertFalse(MH.treesRight(p))
        }
    }

    @Test
    fun the_medicine_is_honey_then_milk_then_ground_guam() {
        TestUtils.getMockPlayer("mh-medicine").use { p ->
            stage(p, MH.RESEARCHED)
            p.inventory.add(Item(MH.BOWL), Item(MH.MILK), Item(MH.GUAM), Item(MH.PESTLE))
            useOn(p, MH.BOWL, MH.BEEHIVE, Location(3284, 5280, 0))
            assertTrue(inInventory(p, MH.HONEY))
            use(p, MH.GUAM, MH.HONEY)
            assertTrue(inInventory(p, MH.GUAM)) // "The medicine needs another ingredient."
            use(p, MH.MILK, MH.HONEY)
            assertTrue(inInventory(p, MH.MILK_HONEY) && inInventory(p, MH.BUCKET))
            use(p, MH.PESTLE, MH.GUAM)
            use(p, MH.GROUND_GUAM, MH.MILK_HONEY)
            assertTrue(inInventory(p, MH.MEDICINE))
        }
    }

    @Test
    fun replanting_each_seedling_in_its_own_patch_grows_the_trees() {
        TestUtils.getMockPlayer("mh-trees").use { p ->
            stage(p, MH.RESEARCHED)
            MH.plantWrong(p)
            p.inventory.add(Item(MH.SPADE), Item(MH.POT, 6))
            val tiles = mapOf(38153 to Location(3285, 5276, 0), 38155 to Location(3281, 5276, 0), 38157 to Location(3281, 5281, 0),
                38159 to Location(3281, 5286, 0), 38161 to Location(3281, 5291, 0), 38163 to Location(3285, 5291, 0))
            for (patch in MH.PATCHES) useOn(p, MH.POT, patch.wrapper, tiles[patch.wrapper]!!)
            for (patch in MH.PATCHES) assertEquals(0, getVarbit(p, patch.varbit))
            for (patch in MH.PATCHES) useOn(p, MH.SEEDLINGS[patch.right - 1], patch.wrapper, tiles[patch.wrapper]!!)
            assertTrue(MH.treesRight(p))
        }
    }

    @Test
    fun the_brooch_buried_in_the_earlier_past_is_dug_up_in_the_later() {
        TestUtils.getMockPlayer("mh-brooch").use { p ->
            stage(p, MH.RESEARCHED)
            setAttribute(p, MH.ATTR_LAURA, MH.LAURA_BROOCH)
            p.location = Location(3301, 5291, 0)
            p.inventory.add(Item(MH.BROOCH))
            useOn(p, MH.BROOCH, MH.SOIL_MOUND, Location(3302, 5291, 0))
            assertEquals(MH.LAURA_BURIED, MH.laura(p))
            assertFalse(inInventory(p, MH.BROOCH))
            p.location = Location(3365, 5227, 0)
            p.inventory.add(Item(MH.SPADE))
            useOn(p, MH.SPADE, MH.SOIL_MOUND, Location(3366, 5227, 0))
            assertEquals(MH.LAURA_DUG, MH.laura(p))
            assertTrue(inInventory(p, MH.BROOCH))
        }
    }

    @Test
    fun max_counts_four_kinds_of_help_and_the_campfires_follow() {
        TestUtils.getMockPlayer("mh-fires").use { p ->
            stage(p, MH.RESEARCHED)
            assertEquals(0, MH.helped(p))
            MH.setLaura(p, MH.LAURA_MAP)
            MH.setRoger(p, MH.ROGER_DONE)
            assertEquals(2, MH.helped(p))
            assertEquals(10, getVarbit(p, 5076))
            MH.setJack(p, MH.JACK_DONE)
            MH.setLaura(p, MH.LAURA_DONE)
            assertTrue(MH.allTold(p))
            assertEquals(15, getVarbit(p, 5075))
        }
    }

    @Test
    fun the_second_hunt_digs_its_sites_in_order_and_the_key_melts_after_the_last() {
        TestUtils.getMockPlayer("mh-hunt").use { p ->
            stage(p, MH.COMPLETE)
            p.questRepository.getQuest(Quests.MAKING_HISTORY)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
            setAttribute(p, "/save:makinghistory:key-dissolved", true)
            p.inventory.add(Item(MH.KEY))
            for ((i, site) in MeetingHistoryHunt.SITES.withIndex()) {
                p.location = site.location
                assertTrue(MeetingHistoryHunt.dig(p), "site $i")
            }
            assertEquals(MeetingHistoryHunt.SITES.size, MeetingHistoryHunt.found(p))
            assertFalse(inInventory(p, MH.KEY))
            assertTrue(MeetingHistoryHunt.dissolved(p))
        }
    }

    @Test
    fun jorral_leaves_a_player_without_the_requirements_to_making_history() {
        TestUtils.getMockPlayer("mh-jorral").use { p ->
            assertFalse(MeetingHistoryListeners.answer(p, core.game.node.entity.npc.NPC(MH.JORRAL)))
        }
    }
}
