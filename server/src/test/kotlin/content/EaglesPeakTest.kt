package content

import TestUtils
import content.data.Quests
import content.quest.*
import core.api.getVarbit
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Eagles' Peak: the varbit stages, the bird book and outcrop, the three feather puzzles, the door and the gates. */
class EaglesPeakTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(EaglesPeak())
            EaglesPeakListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.EAGLES_PEAK), stage)
    private fun at(id: Int, x: Int, y: Int, z: Int) = Scenery(id, Location(x, y, z))
    /** An interaction runs once the player has walked up: stand on the nearest open tile that reaches the object. */
    private fun reach(p: Player, s: Scenery) {
        val l = s.location
        val around = (-3..3).flatMap { dx -> (-3..3).map { dy -> l.transform(dx, dy, 0) } }.filter { it != l }.sortedBy { it.getDistance(l) }
            .filter { val path = Pathfinder.find(it, s); path.isSuccessful && !path.isMoveNear && path.points.size <= 1 }
        p.location = around.firstOrNull { !RegionManager.isClipped(it) } ?: around.first()
    }
    private fun click(p: Player, id: Int, option: String, x: Int, y: Int, z: Int) {
        reach(p, at(id, x, y, z))
        InteractionListeners.run(id, IntType.SCENERY, option, p, at(id, x, y, z))
        TestUtils.advanceTicks(5, false)
    }
    private fun use(p: Player, item: Int, id: Int, x: Int, y: Int, z: Int) {
        reach(p, at(id, x, y, z))
        InteractionListeners.run(Item(item), at(id, x, y, z), IntType.SCENERY, p)
        TestUtils.advanceTicks(5, false)
    }

    @Test
    fun the_cave_is_entered_on_a_tile_the_feathers_can_be_walked_to_from() {
        val beside = Location(2004, 4970, 3) // by the giant feathers at the chasm's edge
        val path = Pathfinder.find(EaglesPeakListeners.MAIN_FROM_OUTSIDE, beside)
        assertTrue(path.isSuccessful && !path.isMoveNear)
    }

    @Test
    fun every_tunnel_lands_on_a_tile_that_can_be_stood_on_and_walked_off() {
        // the puzzle rooms' tunnels and the ways back into the main cave: never a wall or the chasm
        val landings = with(EaglesPeakListeners) { listOf(MAIN_FROM_OUTSIDE, OUTSIDE, BRONZE_ROOM, SILVER_ROOM, GOLD_ROOM, FROM_BRONZE, FROM_SILVER, FROM_GOLD) }
        for (l in landings) {
            assertTrue(RegionManager.isTeleportPermitted(l), "$l can be stood on")
            val off = (-1..1).flatMap { dx -> (-1..1).map { dy -> l.transform(dx, dy, 0) } }.filter { it != l }
            assertTrue(off.any { val p = Pathfinder.find(l, it); p.isSuccessful && !p.isMoveNear }, "$l can be walked off")
        }
    }

    @Test
    fun charlie_starts_the_quest_at_the_varbits_first_value() {
        TestUtils.getMockPlayer("eagle-start").use { p ->
            p.skills.setStaticLevel(Skills.HUNTER, 27)
            startQuest(p, Quests.EAGLES_PEAK)
            assertEquals(EaglesPeak.STARTED, EaglesPeak.stage(p))
            assertEquals(EaglesPeak.STARTED, getVarbit(p, EaglesPeak.VARBIT))
        }
    }

    @Test
    fun the_bird_books_feather_opens_the_rocky_outcrop() {
        TestUtils.getMockPlayer("eagle-outcrop").use { p ->
            stage(p, EaglesPeak.STARTED)
            p.inventory.add(Item(EaglesPeak.BIRD_BOOK))
            InteractionListeners.run(EaglesPeak.BIRD_BOOK, IntType.ITEM, "read", p, p.inventory.getItem(Item(EaglesPeak.BIRD_BOOK)))
            assertEquals(EaglesPeak.FOUND_FEATHER, EaglesPeak.stage(p))
            assertTrue(p.inventory.contains(EaglesPeak.METAL_FEATHER, 1))
            use(p, EaglesPeak.METAL_FEATHER, 19790, 2328, 3494, 0)
            TestUtils.advanceTicks(5, false) // the cliff swings open three ticks after the feather goes in
            assertEquals(EaglesPeak.OPENED_PEAK, EaglesPeak.stage(p))
        }
    }

    @Test
    fun four_winches_lower_the_bronze_pedestal() {
        TestUtils.getMockPlayer("eagle-bronze").use { p ->
            stage(p, EaglesPeak.OPENED_PEAK)
            click(p, 19980, "take-from", 1974, 4915, 2)
            assertEquals(1, getVarbit(p, EaglesPeak.VB_NET_TRAP))
            val winches = arrayOf(1970 to 4919, 1978 to 4919, 1970 to 4910, 1978 to 4910) // one in each corner of the cave
            for (i in 0..3) click(p, 19976 + i, "operate", winches[i].first, winches[i].second, 2)
            assertTrue(EaglesPeak.bronzeSolved(p))
            click(p, 19980, "take-from", 1974, 4915, 2)
            assertTrue(p.inventory.contains(EaglesPeak.BRONZE_FEATHER, 1))
        }
    }

    @Test
    fun the_gold_caves_solution_walks_its_six_feeds_and_puzzle_clicks_follow_it() {
        TestUtils.getMockPlayer("eagle-gold").use { p ->
            stage(p, EaglesPeak.OPENED_PEAK)
            EaglesPeak.setVb(p, EaglesPeak.VB_DOOR, 6) // bronze and silver already in the door
            p.inventory.add(Item(EaglesPeak.BIRD_SEED, 6))
            var guard = 0
            while (!EaglesPeak.goldSolved(p) && guard++ < 40) {
                val next = EaglesPeak.puzzleClicks(p)!!.first()
                val id = next["object"] as Int
                val x = next["x"] as Int; val y = next["y"] as Int; val z = next["z"] as Int
                val item = next["use"] as Int?
                if (item != null) use(p, item, id, x, y, z) else click(p, id, (next["option"] as String).lowercase(), x, y, z)
            }
            assertTrue(EaglesPeak.goldSolved(p))
            assertFalse(p.inventory.contains(EaglesPeak.BIRD_SEED, 1))
            click(p, 19950, "take-from", 1928, 4907, 2)
            assertTrue(p.inventory.contains(EaglesPeak.GOLDEN_FEATHER, 1))
        }
    }

    @Test
    fun the_third_feather_opens_the_door() {
        TestUtils.getMockPlayer("eagle-door").use { p ->
            stage(p, EaglesPeak.OPENED_PEAK)
            p.inventory.add(Item(EaglesPeak.BRONZE_FEATHER), Item(EaglesPeak.SILVER_FEATHER), Item(EaglesPeak.GOLDEN_FEATHER))
            use(p, EaglesPeak.BRONZE_FEATHER, 19991, 2003, 4948, 3)
            use(p, EaglesPeak.SILVER_FEATHER, 19991, 2003, 4948, 3)
            assertEquals(EaglesPeak.OPENED_PEAK, EaglesPeak.stage(p))
            use(p, EaglesPeak.GOLDEN_FEATHER, 19991, 2003, 4948, 3)
            assertEquals(7, getVarbit(p, EaglesPeak.VB_DOOR))
            assertEquals(EaglesPeak.DOOR_OPEN, EaglesPeak.stage(p))
        }
    }

    @Test
    fun the_open_door_takes_you_out_from_the_tile_against_it_inside() {
        TestUtils.getMockPlayer("eagle-door-out").use { p ->
            stage(p, EaglesPeak.NICK_DISGUISED)
            // the leaves stand on the west edge of 2003: 2003 and 2004 are one side, 2002 the other
            assertTrue(Pathfinder.find(Location.create(2004, 4947, 3), Location.create(2003, 4947, 3)).let { it.isSuccessful && !it.isMoveNear })
            p.location = Location.create(2003, 4947, 3)
            InteractionListeners.run(19991, IntType.SCENERY, "open", p, at(19991, 2003, 4947, 3))
            TestUtils.advanceTicks(3, false)
            assertEquals(2002, p.location.x)
        }
    }

    @Test
    fun box_traps_need_the_lesson() {
        TestUtils.getMockPlayer("eagle-boxtrap").use { p ->
            // Hunter below the quest's 27, before the lesson
            assertFalse(EaglesPeak.boxTrapsAllowed(p))
            stage(p, EaglesPeak.LESSON)
            assertTrue(EaglesPeak.boxTrapsAllowed(p))
        }
    }

    /** The camp's books are a wrapper (19787) showing 19886: the click arrives with the shown id and still reaches the quest. */
    @Test
    fun the_camps_books_answer_a_click_on_their_shown_object() {
        TestUtils.getMockPlayer("eagle-books").use { p ->
            stage(p, EaglesPeak.STARTED)
            p.questRepository.getQuest(Quests.EAGLES_PEAK).updateVarps(p) // the raw stage setter does not sync the varbit the books' form reads
            val books = at(19787, 2319, 3506, 0)
            core.game.node.scenery.SceneryBuilder.add(books) // the click is checked against the map's own object, whatever another test left loaded
            reach(p, books)
            TestUtils.simulateInteraction(p, books, 0)
            TestUtils.advanceTicks(5, false)
            assertTrue(p.inventory.contains(EaglesPeak.BIRD_BOOK, 1))
        }
    }
}
