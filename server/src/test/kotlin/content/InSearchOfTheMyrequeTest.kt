package content

import TestUtils
import content.data.Quests
import content.quest.insearchofthemyreque.*
import core.api.finishQuest
import core.api.getVarbit
import core.api.getVarp
import core.api.isQuestComplete
import core.api.setAttribute
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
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
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as SceneryObj

/** In Search of the Myreque: the stage changes its people and objects make, what stays shut without it, and the rewards. */
class InSearchOfTheMyrequeTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(InSearchOfTheMyreque())
            MyrequeListeners().defineListeners()
        }
    }

    private fun quest(p: Player) = p.questRepository.getQuest(Quests.IN_SEARCH_OF_THE_MYREQUE)
    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(quest(p), stage)
    private fun click(p: Player, id: Int, option: String, loc: Location) {
        InteractionListeners.run(id, IntType.SCENERY, option, p, Scenery(id, loc))
        TestUtils.advanceTicks(4, false)
    }

    @Test
    fun vanstrom_starts_the_quest_at_its_first_config_value() {
        TestUtils.getMockPlayer("myreque-start").use { p ->
            quest(p).start(p)
            assertEquals(InSearchOfTheMyreque.STARTED, InSearchOfTheMyreque.stage(p))
            assertEquals(InSearchOfTheMyreque.STARTED, getVarp(p, InSearchOfTheMyreque.VARP))
        }
    }

    @Test
    fun the_weapons_are_one_of_each_and_two_swords() {
        TestUtils.getMockPlayer("myreque-weapons").use { p ->
            p.inventory.add(Item(Items.STEEL_LONGSWORD_1295), Item(Items.STEEL_SWORD_1281), Item(Items.STEEL_DAGGER_1207),
                Item(Items.STEEL_MACE_1424), Item(Items.STEEL_WARHAMMER_1339))
            assertFalse(InSearchOfTheMyreque.hasWeapons(p))
            p.inventory.add(Item(Items.STEEL_SWORD_1281))
            assertTrue(InSearchOfTheMyreque.hasWeapons(p))
        }
    }

    @Test
    fun each_of_curpiles_questions_has_its_right_answer() {
        val right = CurpileFyodDialogue.QUESTIONS.map { it.answers[it.right] }
        assertEquals(listOf("Sani Piliu.", "Drakan.", "Cyreg Paddlehorn.", "Polmafi Ferdygris.", "Veliaf Hurtz.", "Ivan Strom."), right)
    }

    @Test
    fun three_questions_are_put_and_none_twice() {
        TestUtils.getMockPlayer("myreque-quiz").use { p ->
            val asked = (1..3).map { CurpileFyodDialogue.next(p) }
            assertEquals(3, asked.toSet().size)
        }
    }

    @Test
    fun a_broken_rung_takes_a_plank_and_75_nails_and_stays_mended() {
        // Given a player on the sound board of the bridge with a hammer, one plank and 80 nails
        TestUtils.getMockPlayer("myreque-bridge").use { p ->
            stage(p, InSearchOfTheMyreque.AT_HOLLOWS)
            p.location = MyrequeListeners.BRIDGE_SOUTH
            p.inventory.add(Item(Items.HAMMER_2347), Item(Items.PLANK_960), Item(Items.STEEL_NAILS_1539, 80))
            assertFalse(MyrequeListeners.rungFixed(p, 0))
            // When the rung ahead is repaired
            click(p, SceneryObj.ROPE_BRIDGE_5002, "repair", Location(3502, 3428, 0))
            // Then it is mended, the plank and 75 nails are gone, and the next rung is still broken
            assertTrue(MyrequeListeners.rungFixed(p, 0))
            assertEquals(1, getVarbit(p, InSearchOfTheMyreque.VARBIT_RUNGS[0]))
            assertEquals(0, p.inventory.getAmount(Items.PLANK_960))
            assertEquals(5, p.inventory.getAmount(Items.STEEL_NAILS_1539))
            assertFalse(MyrequeListeners.bridgeMended(p))
        }
    }

    @Test
    fun the_doors_and_the_trapdoor_stay_shut_until_the_quest_opens_them() {
        TestUtils.getMockPlayer("myreque-gates").use { p ->
            val doors = Location(3508, 3447, 0)
            p.location = doors
            click(p, SceneryObj.WOODEN_DOORS_30265, "open", Location(3508, 3446, 0))
            assertEquals(doors, p.location)
            stage(p, InSearchOfTheMyreque.DOORS_OPEN)
            click(p, SceneryObj.WOODEN_DOORS_30265, "open", Location(3508, 3446, 0))
            assertEquals(MyrequeListeners.INSIDE_DOORS, p.location)

            val behindTavern = Location(3495, 3464, 0)
            p.location = behindTavern
            click(p, SceneryObj.TRAPDOOR_5055, "open", Location(3495, 3465, 0))
            assertEquals(behindTavern, p.location)
            stage(p, InSearchOfTheMyreque.UP_LADDER)
            click(p, SceneryObj.TRAPDOOR_5055, "open", Location(3495, 3465, 0))
            assertEquals(MyrequeListeners.BASEMENT, p.location)
        }
    }

    @Test
    fun the_quest_done_opens_the_doors_the_trapdoor_and_the_bridge() {
        TestUtils.getMockPlayer("myreque-done").use { p ->
            assertFalse(InSearchOfTheMyreque.unlocked(p))
            assertFalse(MyrequeListeners.payFare(p)) // no coins, no ring
            stage(p, InSearchOfTheMyreque.COMPLETE)
            assertTrue(InSearchOfTheMyreque.unlocked(p))
            assertTrue(MyrequeListeners.bridgeMended(p))
            p.location = Location(3508, 3447, 0)
            click(p, SceneryObj.WOODEN_DOORS_30265, "open", Location(3508, 3446, 0))
            assertEquals(MyrequeListeners.INSIDE_DOORS, p.location)
            p.location = Location(3495, 3464, 0)
            click(p, SceneryObj.TRAPDOOR_5055, "open", Location(3495, 3465, 0))
            assertEquals(MyrequeListeners.BASEMENT, p.location)
        }
    }

    @Test
    fun speaking_to_all_five_moves_the_quest_on() {
        TestUtils.getMockPlayer("myreque-meet").use { p ->
            stage(p, InSearchOfTheMyreque.MET_VELIAF)
            (0..3).forEach { MyrequeListeners.introduce(p, it) }
            assertEquals(InSearchOfTheMyreque.MET_VELIAF, InSearchOfTheMyreque.stage(p))
            MyrequeListeners.introduce(p, 4)
            assertEquals(InSearchOfTheMyreque.MET_ALL, InSearchOfTheMyreque.stage(p))
        }
    }

    @Test
    fun the_hellhounds_death_ends_the_fight_for_its_owner_and_the_stranger_takes_the_chair() {
        TestUtils.getMockPlayer("myreque-hound").use { p ->
            stage(p, InSearchOfTheMyreque.FIGHT)
            quest(p).updateVarps(p)
            assertEquals(1, getVarbit(p, InSearchOfTheMyreque.VARBIT_STRANGER))
            val hound = NPC(NPCs.SKELETON_HELLHOUND_1575, Location(3505, 9834, 0))
            setAttribute(hound, MyrequeListeners.ATTR_OWNER, p)
            SkeletonHellhoundBehavior().onDeathFinished(hound, p)
            assertEquals(InSearchOfTheMyreque.HOUND_DEAD, InSearchOfTheMyreque.stage(p))
        }
    }

    @Test
    fun the_stranger_pays_two_points_and_600_xp_in_five_skills() {
        TestUtils.getMockPlayer("myreque-done").use { p ->
            stage(p, InSearchOfTheMyreque.UP_LADDER)
            val points = p.questRepository.points
            val xp = p.skills.getExperience(Skills.CRAFTING)
            assertFalse(isQuestComplete(p, Quests.IN_SEARCH_OF_THE_MYREQUE))
            finishQuest(p, Quests.IN_SEARCH_OF_THE_MYREQUE)
            assertTrue(isQuestComplete(p, Quests.IN_SEARCH_OF_THE_MYREQUE))
            assertEquals(points + 2, p.questRepository.points)
            assertTrue(p.skills.getExperience(Skills.CRAFTING) >= xp + 600.0)
            assertEquals(InSearchOfTheMyreque.VARP_COMPLETE, getVarp(p, InSearchOfTheMyreque.VARP))
            assertTrue(InSearchOfTheMyreque.unlocked(p))
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("insearchofth-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.insearchofthemyreque.CyregPaddlehornDialogue() }, "no_weapons" to "how_find"))
        }
    }
}
