package content

import TestUtils
import content.data.Quests
import content.quest.elementalworkshop.EWListeners
import content.quest.elementalworkshop.ElementalWorkshopQuest
import content.quest.elementalworkshop2.ElementalWorkshop2
import content.quest.elementalworkshop2.EW2Listeners
import content.quest.elementalworkshop2.JunctionBoxInterface
import core.api.getVarbit
import core.api.isQuestComplete
import core.api.setVarbit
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.Scenery as SceneryObj

/** Elemental Workshop II: the clue trail to the hatch, the stage varbit, the junction box's answer for quest_helper, and the mind helm that ends it. */
class ElementalWorkshop2Test {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(ElementalWorkshopQuest())
            QuestRepository.register(ElementalWorkshop2())
            EW2Listeners().defineListeners()
            EWListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.ELEMENTAL_WORKSHOP_II), stage)
    /** An interaction runs once the player has walked up: stand on the nearest open tile that reaches the object. */
    private fun reach(p: Player, s: Scenery): Scenery {
        val l = s.location
        val around = (-3..3).flatMap { dx -> (-3..3).map { dy -> l.transform(dx, dy, 0) } }.filter { it != l }.sortedBy { it.getDistance(l) }
            .filter { val path = Pathfinder.find(it, s); path.isSuccessful && !path.isMoveNear && path.points.size <= 1 }
        p.location = around.firstOrNull { !RegionManager.isClipped(it) } ?: around.first()
        return s
    }
    private fun stageOf(p: Player) = p.questRepository.getStage(Quests.ELEMENTAL_WORKSHOP_II)

    @Test
    fun scroll_then_machinery_then_hatch() {
        TestUtils.getMockPlayer("ew2-trail").use { p ->
            stage(p, 2)
            p.inventory.add(Item(Items.SCROLL_9721))
            InteractionListeners.run(Items.SCROLL_9721, IntType.ITEM, "read", p, p.inventory[p.inventory.getSlot(Item(Items.SCROLL_9721))])
            assertEquals(3, stageOf(p))
            assertEquals(1, getVarbit(p, ElementalWorkshop2.EW2_MACHINERY))

            // the map holds the varbit parents (18593, 3413); a click runs on the form the player is shown (PacketProcessor)
            val machinery = RegionManager.getObject(2715, 9902, 0, 18593)!!.getChild(p)
            assertEquals(SceneryObj.MACHINERY_18594, machinery.id, "the scroll turns the map's 18593 into the searchable machinery")
            InteractionListeners.run(machinery.id, IntType.SCENERY, "search", p, reach(p, machinery))
            TestUtils.advanceTicks(2, false)
            assertTrue(p.inventory.contains(Items.KEY_9722, 1))
            assertEquals(4, stageOf(p))

            val hatch = RegionManager.getObject(2719, 9890, 0, 3413)!!
            assertEquals(SceneryObj.HATCH_18595, hatch.getChild(p).id, "the locked hatch is what 3413 shows first")
            assertFalse(InteractionListeners.run(Item(Items.KEY_9722), hatch, IntType.SCENERY, p), "nothing is registered on the parent, so the packet falls to the shown form")
            InteractionListeners.run(Item(Items.KEY_9722), reach(p, hatch.getChild(p)), IntType.SCENERY, p)
            TestUtils.advanceTicks(2, false)
            assertEquals(1, getVarbit(p, ElementalWorkshop2.EW2_HATCH))
        }
    }

    @Test
    fun the_odd_looking_wall_into_the_workshop_takes_the_battered_key() {
        TestUtils.getMockPlayer("ew2-wall").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.ELEMENTAL_WORKSHOP_I), 100)
            stage(p, 3)
            val wall = RegionManager.getObject(2709, 3495, 0, SceneryObj.ODD_LOOKING_WALL_26115)!!
            p.location = Location.create(2709, 3495, 0) // the wall stands on the north edge of this tile
            InteractionListeners.run(wall.id, IntType.SCENERY, "open", p, wall)
            TestUtils.advanceTicks(5, false)
            assertEquals(3495, p.location.y, "without the key the wall stays shut, EW1 done or not")
            p.inventory.add(Item(Items.BATTERED_KEY_2887))
            InteractionListeners.run(wall.id, IntType.SCENERY, "open", p, wall)
            TestUtils.advanceTicks(5, false)
            assertTrue(p.location.y >= 3496, "with it the player walks through: ${p.location}")
        }
    }

    @Test
    fun stage_drives_its_varbit_and_completion_shows_eleven() {
        TestUtils.getMockPlayer("ew2-varbit").use { p ->
            stage(p, 6)
            p.questRepository.syncronizeTab(p)
            assertEquals(6, getVarbit(p, ElementalWorkshop2.EW2_STAGE))
            stage(p, 100)
            p.questRepository.syncronizeTab(p)
            assertEquals(11, getVarbit(p, ElementalWorkshop2.EW2_STAGE))
        }
    }

    @Test
    fun junction_box_answer_clicks_toward_the_solution() {
        TestUtils.getMockPlayer("ew2-pipes").use { p ->
            // empty box: the first right pipe, both ends (bottom left to bottom middle)
            assertEquals(listOf(21, 22), JunctionBoxInterface.puzzleClicks(p)!!.map { it["component"] })
            // a wrong pipe (top left to bottom left) comes off by one of its ends
            setVarbit(p, ElementalWorkshop2.EW2_JCTBOX1, 1)
            assertEquals(1, JunctionBoxInterface.puzzleClicks(p)!!.size)
            // the three right pipes in any order: solved
            setVarbit(p, ElementalWorkshop2.EW2_JCTBOX1, 13)
            setVarbit(p, ElementalWorkshop2.EW2_JCTBOX2, 4)
            setVarbit(p, ElementalWorkshop2.EW2_JCTBOX3, 8)
            assertTrue(JunctionBoxInterface.isSolutionCorrect(p))
            assertNull(JunctionBoxInterface.puzzleClicks(p))
        }
    }

    @Test
    fun mind_bar_on_the_workbench_makes_the_helm_and_finishes() {
        TestUtils.getMockPlayer("ew2-helm").use { p ->
            p.skills.setStaticLevel(Skills.SMITHING, 30); p.skills.setLevel(Skills.SMITHING, 30)
            stage(p, 10)
            p.inventory.add(Item(Items.ELEMENTAL_MIND_BAR_9728), Item(Items.BEATEN_BOOK_9717), Item(Items.HAMMER_2347))
            InteractionListeners.run(p.inventory[0], reach(p, Scenery(SceneryObj.WORKBENCH_3402, Location(2722, 9887, 0))), IntType.SCENERY, p)
            TestUtils.advanceTicks(10, false)
            assertTrue(p.inventory.contains(Items.MIND_HELMET_9733, 1))
            assertTrue(isQuestComplete(p, Quests.ELEMENTAL_WORKSHOP_II))
        }
    }
}
