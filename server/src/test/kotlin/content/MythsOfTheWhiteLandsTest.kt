package content

import TestUtils
import content.data.Quests
import content.quest.myths.LandOfSnow
import content.quest.myths.MythsOfTheWhiteLands
import core.api.getVarbit
import core.api.inInventory
import core.api.startQuest
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Myths of the White Lands: the quest varbit, the caverns' slides on this map, the block puzzle's answer, the reward. */
class MythsOfTheWhiteLandsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(MythsOfTheWhiteLands())
            Region.load(RegionManager.forId(LandOfSnow.CAVES))
            Region.load(RegionManager.forId(LandOfSnow.FIELD))
        }
    }

    private fun walk(from: Location, moves: List<String>): Location {
        var at = from
        for (m in moves) { val (dx, dy) = LandOfSnow.delta(m); at = LandOfSnow.slideEnd(at, dx, dy) }
        return at
    }

    @Test
    fun jack_starts_the_quest_at_its_varbit_value() {
        TestUtils.getMockPlayer("myths-start").use { p ->
            startQuest(p, Quests.MYTHS_OF_THE_WHITE_LANDS)
            assertEquals(MythsOfTheWhiteLands.STARTED, MythsOfTheWhiteLands.stage(p))
            assertEquals(MythsOfTheWhiteLands.STARTED, getVarbit(p, MythsOfTheWhiteLands.VB_STAGE))
        }
    }

    @Test
    fun each_caverns_moves_slide_to_its_doorway() {
        assertEquals(Location(2093, 5795, 0), walk(LandOfSnow.ARRIVAL, LandOfSnow.FIELD_MOVES))
        for (room in LandOfSnow.ROOMS.filter { it.moves.isNotEmpty() }) assertEquals(room.door, walk(room.start, room.moves), "cavern ${room.n}")
        assertEquals(Location(1998, 5723, 0), walk(LandOfSnow.ROOM5_EAST, LandOfSnow.ROOM5_TO_CREVICE))
    }

    @Test
    fun a_slide_that_ends_in_a_doorway_carries_on_into_the_next_cavern() {
        // round 4: travel_to slid the account into the first cavern's doorway (1999,5702) and it stayed there
        TestUtils.getMockPlayer("myths-doorway").use { p ->
            p.location = Location(1998, 5702, 0)
            LandOfSnow.slide(p, 1, 0)
            TestUtils.advanceTicks(10, false)
            assertEquals(LandOfSnow.room(2).start, p.location)
        }
    }

    @Test
    fun the_block_puzzle_has_an_answer_from_the_sixth_caverns_start() {
        TestUtils.getMockPlayer("myths-blocks").use { p ->
            val answer = LandOfSnow.Room6.solve(p, LandOfSnow.room(6).start)
            assertEquals(2, answer.count { it.first.startsWith("push") })
            assertTrue(LandOfSnow.safe(p).contains(LandOfSnow.CAVE_MOUTH))
        }
    }

    @Test
    fun jack_takes_the_stones_for_the_lamp() {
        TestUtils.getMockPlayer("myths-finish").use { p ->
            startQuest(p, Quests.MYTHS_OF_THE_WHITE_LANDS)
            p.questRepository.getQuest(Quests.MYTHS_OF_THE_WHITE_LANDS).finish(p)
            assertTrue(inInventory(p, MythsOfTheWhiteLands.LAMP))
            assertEquals(MythsOfTheWhiteLands.VB_COMPLETE, getVarbit(p, MythsOfTheWhiteLands.VB_STAGE))
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("mythsofthewh-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.myths.MythsJackDialogue() }, "paid-dung" to "paid-coins"))
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.myths.SnowImpsDialogue() }, "she" to "prank"))
        }
    }
}
