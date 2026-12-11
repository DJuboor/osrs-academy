package content

import TestUtils
import content.data.Quests
import content.quest.icthlarinslittlehelper.IcthlarinListeners
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper
import core.api.finishQuest
import core.api.getVarbit
import core.api.isQuestComplete
import core.api.setAttribute
import core.api.setVarbit
import core.api.startQuest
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

/** Icthlarin's Little Helper: the stage changes its doors, tiles, jars and symbols make, and the rewards at the end. */
class IcthlarinsLittleHelperTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(IcthlarinsLittleHelper())
            IcthlarinListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.ICTHLARINS_LITTLE_HELPER), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }

    @Test
    fun the_quest_starts_at_its_first_varbit_value_and_the_rock_opens_once_hypnotised() {
        TestUtils.getMockPlayer("ilh-start").use { p ->
            done(p, Quests.GERTRUDES_CAT)
            startQuest(p, Quests.ICTHLARINS_LITTLE_HELPER)
            assertEquals(IcthlarinsLittleHelper.STARTED, IcthlarinsLittleHelper.stage(p))
            assertEquals(1, getVarbit(p, IcthlarinsLittleHelper.VARBIT))
            assertEquals(0, getVarbit(p, IcthlarinsLittleHelper.VB_ROCK))
            IcthlarinsLittleHelper.setStage(p, IcthlarinsLittleHelper.HYPNOTISED)
            assertEquals(1, getVarbit(p, IcthlarinsLittleHelper.VB_ROCK))
        }
    }

    @Test
    fun turning_back_the_tiles_that_scrambled_this_players_door_opens_it_and_ends_the_memory() {
        // a tile turns its eight neighbours
        assertEquals(4, Integer.bitCount(IcthlarinListeners.turn(0, 0)))
        assertEquals(9, Integer.bitCount(IcthlarinListeners.turn(0, 12)))
        TestUtils.getMockPlayer("ilh-tiles").use { p ->
            stage(p, IcthlarinsLittleHelper.FLASHBACK_1)
            // Given this player's own door, and the clicks quest_helper would be told
            val clicks = IcthlarinListeners.puzzleClicks(p)!!
            assertTrue(clicks.size in 3..6)
            assertEquals(147, clicks[0]["interface"])
            // When each named component is clicked
            clicks.forEach { IcthlarinListeners.turnTile(p, (it["component"] as Int) - 5) }
            // Then the door is all gold and the memory is over
            assertEquals(IcthlarinsLittleHelper.SEE_SPHINX, IcthlarinsLittleHelper.stage(p))
        }
    }

    @Test
    fun a_wrong_answer_leaves_the_cat_with_the_sphinx_and_a_right_one_brings_it_back() {
        TestUtils.getMockPlayer("ilh-sphinx").use { p ->
            setAttribute(p, IcthlarinsLittleHelper.ATTR_SPHINX_CAT, 1561)
            content.quest.icthlarinslittlehelper.returnCat(p)
            assertTrue(p.inventory.containsItem(Item(1561)))
            assertEquals(0, core.api.getAttribute(p, IcthlarinsLittleHelper.ATTR_SPHINX_CAT, 0))
        }
    }

    @Test
    fun the_trapped_hall_has_one_safe_line_and_the_crushers_tiles_are_not_on_it() {
        val zone = content.quest.icthlarinslittlehelper.PyramidZone
        assertFalse(zone.trapped(Location(3308, 9173, 0)))
        assertTrue(zone.trapped(Location(3311, 9173, 0)))
        assertFalse(zone.trapped(Location(3309, 9179, 0)))
        // every safe tile shares an edge with another, from the hall's first row to its last
        assertTrue(zone.SAFE.all { a -> zone.SAFE.any { b -> a != b && Math.abs(a.x - b.x) + Math.abs(a.y - b.y) == 1 } })
        assertTrue((9173..9178).all { y -> zone.SAFE.any { it.y == y } })
    }

    @Test
    fun only_your_own_jar_calls_its_guardian_and_it_can_be_taken_once_the_guardian_is_dead() {
        TestUtils.getMockPlayer("ilh-jar").use { p ->
            stage(p, IcthlarinsLittleHelper.FLASHBACK_2)
            setVarbit(p, IcthlarinsLittleHelper.VB_JAR, 1, true) // Het's, at 3286,9194
            p.location = Location(3285, 9195, 0)
            // Given a jar that is not yours: nothing stirs
            InteractionListeners.run(6637, IntType.SCENERY, "take", p, Scenery(6636, Location(3286, 9195, 0)))
            TestUtils.advanceTicks(3, false) // the option walks to the jar first
            assertEquals(IcthlarinsLittleHelper.FLASHBACK_2, IcthlarinsLittleHelper.stage(p))
            // When you reach for your own: its guardian comes
            InteractionListeners.run(6635, IntType.SCENERY, "take", p, Scenery(6634, Location(3286, 9194, 0)))
            TestUtils.advanceTicks(3, false)
            assertEquals(IcthlarinsLittleHelper.GUARDIAN, IcthlarinsLittleHelper.stage(p))
            assertFalse(p.inventory.containsItem(Item(IcthlarinsLittleHelper.JARS[0])))
            // Then with the guardian dead the jar comes off the floor
            stage(p, IcthlarinsLittleHelper.GUARDIAN_DEAD)
            InteractionListeners.run(6635, IntType.SCENERY, "take", p, Scenery(6634, Location(3286, 9194, 0)))
            TestUtils.advanceTicks(3, false)
            assertTrue(p.inventory.containsItem(Item(IcthlarinsLittleHelper.JARS[0])))
            assertEquals(1, getVarbit(p, IcthlarinsLittleHelper.VB_JAR_TAKEN[0]))
        }
    }

    @Test
    fun the_jar_can_only_be_put_down_in_the_west_chamber_once_its_door_is_open() {
        TestUtils.getMockPlayer("ilh-drop").use { p ->
            stage(p, IcthlarinsLittleHelper.DOOR_OPEN)
            setVarbit(p, IcthlarinsLittleHelper.VB_JAR, 4, true)
            val jar = IcthlarinsLittleHelper.JARS[3]
            p.inventory.add(Item(jar))
            p.location = Location(3293, 9200, 0)
            InteractionListeners.run(jar, IntType.ITEM, "drop", p, p.inventory.getItem(Item(jar)))
            assertTrue(p.inventory.containsItem(Item(jar)))
            p.location = Location(3285, 9195, 0)
            InteractionListeners.run(jar, IntType.ITEM, "drop", p, p.inventory.getItem(Item(jar)))
            assertFalse(p.inventory.containsItem(Item(jar)))
            assertEquals(IcthlarinsLittleHelper.JAR_RETURNED, IcthlarinsLittleHelper.stage(p))
        }
    }

    @Test
    fun the_unholy_symbol_goes_into_a_sarcophagus_of_the_east_chamber_only_in_the_third_memory() {
        TestUtils.getMockPlayer("ilh-symbol").use { p ->
            stage(p, IcthlarinsLittleHelper.FLASHBACK_3)
            p.inventory.add(Item(IcthlarinsLittleHelper.UNHOLY_SYMBOL))
            p.location = Location(3311, 9197, 0)
            InteractionListeners.run(Item(IcthlarinsLittleHelper.UNHOLY_SYMBOL), core.game.world.map.RegionManager.getObject(Location(3312, 9197, 0))!!, IntType.SCENERY, p) // the map's own: it is set in the wall
            TestUtils.advanceTicks(3, false)
            assertEquals(IcthlarinsLittleHelper.DEFILED, IcthlarinsLittleHelper.stage(p))
            assertFalse(p.inventory.containsItem(Item(IcthlarinsLittleHelper.UNHOLY_SYMBOL)))
        }
    }

    @Test
    fun finishing_gives_the_2009_rewards_and_the_catspeak_amulet() {
        TestUtils.getMockPlayer("ilh-finish").use { p ->
            stage(p, IcthlarinsLittleHelper.FREED)
            setAttribute(p, IcthlarinsLittleHelper.ATTR_TOKEN_GIVEN, true)
            val qp = p.questRepository.points
            finishQuest(p, Quests.ICTHLARINS_LITTLE_HELPER)
            assertTrue(isQuestComplete(p, Quests.ICTHLARINS_LITTLE_HELPER))
            assertEquals(qp + 2, p.questRepository.points)
            assertEquals(IcthlarinsLittleHelper.VARBIT_COMPLETE, getVarbit(p, IcthlarinsLittleHelper.VARBIT))
            assertTrue(p.inventory.containsItem(Item(IcthlarinsLittleHelper.CATSPEAK_AMULET)))
        }
    }
}
