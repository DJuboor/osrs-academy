package content

import TestUtils
import content.data.Quests
import content.quest.defenderofvarrock.DefenderListeners
import content.quest.defenderofvarrock.DefenderOfVarrock
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.setVb
import content.quest.defenderofvarrock.DefenderOfVarrock.Companion.vb
import core.api.getVarbit
import core.api.isQuestComplete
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
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Defender of Varrock: the stage numbering, the trail, the base's locks, Camdozaal, the library, and the end. */
class DefenderOfVarrockTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(DefenderOfVarrock())
            DefenderListeners().defineListeners()
        }
    }

    private fun at(p: Player, v: Int) =
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DEFENDER_OF_VARROCK), v * 2 / 5)

    /** Stands the player beside the tile: an interaction runs once the player has walked up to it. */
    private fun beside(p: Player, loc: Location) { if (p.location.getDistance(loc) > 1.0) p.location = loc.transform(0, 1, 0) }

    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        beside(p, loc)
        InteractionListeners.run(Item(item), Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(3, false)
    }

    private fun interact(p: Player, scenery: Int, loc: Location, option: String) {
        beside(p, loc)
        InteractionListeners.run(scenery, IntType.SCENERY, option, p, Scenery(scenery, loc))
        TestUtils.advanceTicks(3, false)
    }

    @Test
    fun every_stage_value_survives_the_engines_hundred_and_250_is_complete() {
        TestUtils.getMockPlayer("dov-stages").use { p ->
            for (v in listOf(10, 20, 30, 40, 60, 70, 75, 80, 90, 100, 110, 120, 150, 160, 170, 175, 180, 190, 200, 210, 220, 230, 240)) {
                at(p, v)
                assertEquals(v, vb(p))
                assertFalse(isQuestComplete(p, Quests.DEFENDER_OF_VARROCK))
            }
            at(p, 250)
            assertTrue(isQuestComplete(p, Quests.DEFENDER_OF_VARROCK))
        }
    }

    @Test
    fun the_trails_last_tree_is_inspected_from_open_ground() {
        TestUtils.getMockPlayer("dov-tree").use { p ->
            DefenderListeners().defineDestinationOverrides()
            val (id, x, y) = DefenderListeners.TRAIL.last()
            val tree = core.game.node.scenery.Scenery(id, Location(x, y, 0))
            val dest = core.game.interaction.InteractionListeners.getOverride(core.game.interaction.IntType.SCENERY.ordinal, id, "inspect")
            assertEquals(DefenderListeners.LAST_TREE_STAND, dest?.invoke(p, tree))
            // the stand is floor the walk reaches from the trail's open ground north of it
            val walk = core.game.world.map.path.Pathfinder.find(Location(3247, 3633, 0), DefenderListeners.LAST_TREE_STAND)
            assertTrue(walk.isSuccessful && !walk.isMoveNear, "the last tree's stand is not reached")
        }
    }

    @Test
    fun the_trail_gives_the_key_at_the_dead_trees_and_ends_by_the_temple() {
        TestUtils.getMockPlayer("dov-trail").use { p ->
            at(p, DefenderOfVarrock.TRACKING)
            p.skills.setStaticLevel(Skills.HUNTER, 51)
            // a bush off the trail shows nothing
            interact(p, 38900, Location(3205, 3668, 0), "inspect")
            assertEquals(0, core.api.getAttribute(p, DefenderOfVarrock.ATTR_TRACK, 0))
            for ((i, node) in DefenderListeners.TRAIL.withIndex()) {
                assertEquals(node.first, (DefenderListeners.puzzleAnswer(p)!!["loc"]))
                interact(p, node.first, Location(node.second, node.third, 0), "inspect")
                assertEquals(i + 1, core.api.getAttribute(p, DefenderOfVarrock.ATTR_TRACK, 0))
                if (i + 1 == DefenderListeners.KEY_STEP) assertEquals(1, p.inventory.getAmount(DefenderOfVarrock.GRUBBY_KEY))
            }
            assertEquals(DefenderOfVarrock.TRAIL_END, vb(p))
            assertTrue(getVarbit(p, DefenderOfVarrock.VB_TRACK_C) > 0)
        }
    }

    @Test
    fun the_grubby_key_sticks_in_the_trapdoor_and_opens_the_base() {
        TestUtils.getMockPlayer("dov-trapdoor").use { p ->
            at(p, DefenderOfVarrock.TRACKING)
            assertTrue(DefenderListeners.lockedTrapdoor(p))
            at(p, DefenderOfVarrock.TRAIL_END)
            p.inventory.add(Item(DefenderOfVarrock.GRUBBY_KEY))
            useOn(p, DefenderOfVarrock.GRUBBY_KEY, DefenderListeners.TRAPDOOR_CLOSED, Location(3240, 3606, 0))
            assertEquals(DefenderOfVarrock.UNLOCKED, vb(p))
            assertEquals(0, p.inventory.getAmount(DefenderOfVarrock.GRUBBY_KEY))
            assertFalse(DefenderListeners.lockedTrapdoor(p))
        }
    }

    @Test
    fun a_mist_door_takes_three_bottles_of_red_mist() {
        TestUtils.getMockPlayer("dov-mist").use { p ->
            at(p, DefenderOfVarrock.SEEN_BALCONY)
            p.inventory.add(Item(DefenderOfVarrock.BOTTLE_OF_MIST, 2))
            interact(p, DefenderListeners.MIST_DOOR_1, Location(3216, 10011, 0), "open")
            assertEquals(DefenderOfVarrock.SEEN_BALCONY, vb(p))
            p.inventory.add(Item(DefenderOfVarrock.BOTTLE_OF_MIST, 1))
            p.location = Location(3217, 10011, 0)
            interact(p, DefenderListeners.MIST_DOOR_1, Location(3216, 10011, 0), "open")
            assertTrue(vb(p) >= DefenderOfVarrock.FIRST_DOOR)
            // the bottles go along: they empty while Arrav speaks and are filled again for the second door, which keeps them
            assertEquals(3, p.inventory.getAmount(DefenderOfVarrock.BOTTLE_OF_MIST))
            DefenderListeners.mistLeaks(p)
            assertEquals(3, p.inventory.getAmount(DefenderOfVarrock.BOTTLE))
        }
        TestUtils.getMockPlayer("dov-mist-2").use { p ->
            at(p, DefenderOfVarrock.MET_ARRAV)
            p.inventory.add(Item(DefenderOfVarrock.BOTTLE_OF_MIST, 3))
            interact(p, DefenderListeners.MIST_DOOR_2, Location(3220, 10037, 0), "open")
            assertEquals(DefenderOfVarrock.SECOND_DOOR, vb(p))
            assertEquals(0, p.inventory.getAmount(DefenderOfVarrock.BOTTLE_OF_MIST))
        }
    }

    @Test
    fun a_pick_opens_the_hole_and_blurite_stokes_the_forge() {
        TestUtils.getMockPlayer("dov-forge").use { p ->
            at(p, DefenderOfVarrock.DUG)
            p.inventory.add(Item(1265), Item(DefenderOfVarrock.BLURITE_ORE))
            useOn(p, 1265, DefenderListeners.CHURNED_SNOW, Location(3010, 3498, 0))
            assertEquals(DefenderOfVarrock.HOLE, vb(p))
            useOn(p, DefenderOfVarrock.BLURITE_ORE, DefenderListeners.SACRED_FORGE, Location(3048, 9879, 0))
            assertEquals(DefenderOfVarrock.HOLE, vb(p)) // Ramarno has not asked for it yet
            at(p, DefenderOfVarrock.FORGE_ASKED)
            useOn(p, DefenderOfVarrock.BLURITE_ORE, DefenderListeners.SACRED_FORGE, Location(3048, 9879, 0))
            assertEquals(DefenderOfVarrock.FORGE_STOKED, vb(p))
            assertEquals(0, p.inventory.getAmount(DefenderOfVarrock.BLURITE_ORE))
        }
    }

    @Test
    fun the_scrolls_on_the_library_floor_hold_the_list_of_elders_and_reading_it_starts_the_search() {
        TestUtils.getMockPlayer("dov-library").use { p ->
            at(p, DefenderOfVarrock.RELDO)
            interact(p, DefenderListeners.LIBRARY_SCROLLS, Location(1886, 5611, 0), "search")
            assertEquals(DefenderOfVarrock.LIST, vb(p))
            assertEquals(1, p.inventory.getAmount(DefenderOfVarrock.LIST_OF_ELDERS))
            InteractionListeners.run(DefenderOfVarrock.LIST_OF_ELDERS, IntType.ITEM, "read", p, p.inventory.getItem(Item(DefenderOfVarrock.LIST_OF_ELDERS)))
            assertEquals(DefenderOfVarrock.LIST_READ, vb(p))
            val answer = DefenderListeners.puzzleAnswer(p)
            assertNotNull(answer)
            assertTrue(answer!!["npc"] as Int in DefenderOfVarrock.ADOPTABLE)
        }
    }

    @Test
    fun the_end_pays_two_points_and_the_2009_experience() {
        TestUtils.getMockPlayer("dov-done").use { p ->
            at(p, DefenderOfVarrock.SAVED)
            val hunter = p.skills.getExperience(Skills.HUNTER)
            p.questRepository.getQuest(Quests.DEFENDER_OF_VARROCK).finish(p)
            assertTrue(isQuestComplete(p, Quests.DEFENDER_OF_VARROCK))
            assertEquals(DefenderOfVarrock.VB_COMPLETE, getVarbit(p, DefenderOfVarrock.VARBIT))
            assertTrue(p.skills.getExperience(Skills.HUNTER) > hunter)
            setVb(p, DefenderOfVarrock.TRACKING) // never goes backwards
            assertTrue(isQuestComplete(p, Quests.DEFENDER_OF_VARROCK))
        }
    }
}
