package content

import TestUtils
import content.data.Quests
import content.quest.inaidofthemyreque.*
import core.api.getVarbit
import core.api.setAttribute
import core.api.startQuest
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

/** In Aid of the Myreque: the stage changes its objects and items make, and the gates an unfinished quest keeps shut. */
class InAidOfTheMyrequeTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(InAidOfTheMyreque())
            InAidListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.IN_AID_OF_THE_MYREQUE), stage)
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        // the item as the inventory holds it: a handler may replace it by its slot
        // and the map's own object where it has one: the walk ends where its rotation lets it be reached
        val target = core.game.world.map.RegionManager.getObject(loc.x, loc.y, loc.z, scenery, -1) ?: Scenery(scenery, loc)
        InteractionListeners.run(p.inventory.getItem(Item(item)) ?: Item(item), target, IntType.SCENERY, p)
        TestUtils.advanceTicks(6, false)
    }

    @Test
    fun the_quest_starts_at_its_first_varbit_value() {
        TestUtils.getMockPlayer("inaid-start").use { p ->
            // Veliaf's requirements: In Search of the Myreque, 25 Crafting, 15 Mining, 7 Magic
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.IN_SEARCH_OF_THE_MYREQUE), 100)
            p.skills.setStaticLevel(Skills.CRAFTING, 25); p.skills.setStaticLevel(Skills.MINING, 15); p.skills.setStaticLevel(Skills.MAGIC, 7)
            startQuest(p, Quests.IN_AID_OF_THE_MYREQUE)
            assertEquals(InAidOfTheMyreque.STARTED, InAidOfTheMyreque.stage(p))
            assertEquals(20, getVarbit(p, InAidOfTheMyreque.VARBIT))
            assertFalse(InAidOfTheMyreque.gateOpen(p))
            assertFalse(InAidOfTheMyreque.shopOpen(p))
        }
    }

    @Test
    fun food_in_the_chest_opens_the_gate() {
        TestUtils.getMockPlayer("inaid-chest").use { p ->
            stage(p, InAidOfTheMyreque.STARTED)
            p.inventory.add(Item(329))
            p.location = Location(3483, 3245, 0) // beside the chest: use-with walks to it first
            useOn(p, 329, InAidListeners.FOOD_CHEST, Location(3483, 3246, 0))
            assertEquals(InAidOfTheMyreque.FED_CHEST, InAidOfTheMyreque.stage(p))
            assertEquals(0, p.inventory.getAmount(329))
            assertTrue(InAidOfTheMyreque.gateOpen(p))
        }
    }

    @Test
    fun the_broken_down_wall_is_climbed_both_ways() {
        // Darkness of Hallowvale's way out of the cellar: up the ladder into the trapdoor room, then over this wall
        TestUtils.getMockPlayer("inaid-wall").use { p ->
            val wall = core.game.world.map.RegionManager.getObject(3491, 3230, 0, InAidListeners.INN_WALL, -1) ?: Scenery(InAidListeners.INN_WALL, Location(3491, 3230, 0))
            p.location = InAidListeners.INN
            InteractionListeners.run(InAidListeners.INN_WALL, IntType.SCENERY, "climb-over", p, wall)
            TestUtils.advanceTicks(10, false)
            assertEquals(Location(3491, 3229, 0), p.location)
            InteractionListeners.run(InAidListeners.INN_WALL, IntType.SCENERY, "climb-over", p, wall)
            TestUtils.advanceTicks(10, false)
            assertEquals(Location(3491, 3231, 0), p.location)
        }
    }

    @Test
    fun a_pickaxe_clears_the_trapdoor_and_fifteen_loads_clear_the_cellar() {
        TestUtils.getMockPlayer("inaid-rubble").use { p ->
            stage(p, InAidOfTheMyreque.FED_CHEST)
            p.skills.setStaticLevel(Skills.MINING, 15)
            p.inventory.add(Item(1265), Item(InAidListeners.SPADE))
            p.location = Location(3491, 3231, 0) // beside the rubble, inside the inn's walls
            useOn(p, 1265, InAidListeners.TRAPDOOR_RUBBLE, Location(3489, 3231, 0))
            assertEquals(InAidOfTheMyreque.TRAPDOOR_CLEAR, InAidOfTheMyreque.stage(p))
            assertEquals(1, getVarbit(p, InAidOfTheMyreque.VB_TRAPDOOR_RUBBLE))
            // Given the cellar entered and every heap mined, when fifteen loads are scooped into buckets
            stage(p, InAidOfTheMyreque.IN_CELLAR)
            setAttribute(p, InAidListeners.ATTR_LOOSE, InAidOfTheMyreque.RUBBLE_LOADS)
            p.location = InAidListeners.RUBBLE_TILES[0].transform(-1, 0, 0) // beside the heap
            repeat(InAidOfTheMyreque.RUBBLE_LOADS) {
                p.inventory.remove(Item(7622), Item(4819, 10), Item(4820, 5), Item(1539, 3), Item(4821, 2), Item(4822), Item(968), Item(1469))
                p.inventory.add(Item(InAidListeners.BUCKET))
                useOn(p, InAidListeners.SPADE, InAidListeners.CELLAR_PILE, InAidListeners.RUBBLE_TILES[0])
            }
            // Then the cellar is clear
            assertEquals(InAidOfTheMyreque.RUBBLE_LOADS, getVarbit(p, InAidOfTheMyreque.VB_RUBBLE_REMOVED))
            assertEquals(InAidOfTheMyreque.CELLAR_CLEAR, InAidOfTheMyreque.stage(p))
        }
    }

    /** Every heap mined before the first was scooped, and the piles settled back: there was nothing left to mine or to scoop. */
    @Test
    fun a_heap_that_settled_back_is_broken_up_again_for_the_loads_left_in_it() {
        TestUtils.getMockPlayer("inaid-settled").use { p ->
            stage(p, InAidOfTheMyreque.IN_CELLAR)
            p.skills.setStaticLevel(Skills.MINING, 15)
            p.inventory.add(Item(1265), Item(InAidListeners.SPADE), Item(InAidListeners.BUCKET))
            setAttribute(p, InAidListeners.ATTR_LOOSE, InAidOfTheMyreque.RUBBLE_LOADS)
            InAidListeners.ensureRubble()
            val at = InAidListeners.RUBBLE_TILES[1]
            p.location = at.transform(-1, 0, 0)
            val heap = core.game.world.map.RegionManager.getObject(at.x, at.y, at.z, InAidListeners.CELLAR_RUBBLE, -1)!!
            InteractionListeners.run(InAidListeners.CELLAR_RUBBLE, IntType.SCENERY, "mine", p, heap)
            TestUtils.advanceTicks(6, false)
            assertEquals(InAidListeners.CELLAR_PILE, core.game.world.map.RegionManager.getObject(at)?.id)
            assertEquals(InAidOfTheMyreque.RUBBLE_LOADS, core.api.getAttribute(p, InAidListeners.ATTR_LOOSE, 0), "no load is added")
            useOn(p, InAidListeners.SPADE, InAidListeners.CELLAR_PILE, at)
            assertEquals(1, getVarbit(p, InAidOfTheMyreque.VB_RUBBLE_REMOVED))
        }
    }

    @Test
    fun the_rod_is_cast_only_with_the_mould_and_blessed_only_with_a_rope() {
        TestUtils.getMockPlayer("inaid-rod").use { p ->
            stage(p, InAidOfTheMyreque.MOULD)
            p.skills.setStaticLevel(Skills.CRAFTING, 25)
            p.inventory.add(Item(InAidListeners.SILVER_BAR), Item(InAidListeners.MITHRIL_BAR), Item(InAidListeners.SAPPHIRE))
            InAidListeners.castRod(p)
            assertEquals(0, p.inventory.getAmount(InAidListeners.SILVTHRILL_ROD))
            p.inventory.add(Item(InAidListeners.ROD_MOULD))
            InAidListeners.castRod(p)
            assertEquals(1, p.inventory.getAmount(InAidListeners.SILVTHRILL_ROD))
            assertEquals(InAidOfTheMyreque.ROD, InAidOfTheMyreque.stage(p))
            // The enchanted rod without a rope stays as it is; with one it becomes the Rod of Ivandis
            p.inventory.remove(Item(InAidListeners.SILVTHRILL_ROD))
            p.inventory.add(Item(InAidListeners.ENCHANTED_ROD))
            stage(p, InAidOfTheMyreque.ENCHANTED)
            p.location = Location(3422, 9890, 0) // beside the well
            useOn(p, InAidListeners.ENCHANTED_ROD, InAidListeners.SALVE_WELL, Location(3423, 9890, 0))
            assertEquals(InAidOfTheMyreque.ENCHANTED, InAidOfTheMyreque.stage(p))
            p.inventory.add(Item(InAidListeners.ROPE))
            useOn(p, InAidListeners.ENCHANTED_ROD, InAidListeners.SALVE_WELL, Location(3423, 9890, 0))
            assertEquals(InAidOfTheMyreque.BLESSED, InAidOfTheMyreque.stage(p))
            assertEquals(1, p.inventory.getAmount(InAidListeners.ROD_OF_IVANDIS))
        }
    }
}
