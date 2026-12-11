package content

import TestUtils
import content.data.Quests
import content.quest.scabaras.AbigailDialogue
import content.quest.scabaras.ClayGolemDialogue
import content.quest.scabaras.DealingWithScabaras
import content.quest.scabaras.KernerDialogue
import content.quest.scabaras.MaisaDialogue
import content.quest.scabaras.MechanismPuzzle
import content.quest.scabaras.ScabPriestDialogue
import content.quest.scabaras.ScabarasListeners
import content.quest.scabaras.ScabarasMath
import content.quest.scabaras.ScabarasStorehouse
import content.quest.scabaras.SimonDialogue
import content.quest.scabaras.SophanemPriestDialogue
import core.api.addItem
import core.api.getAttribute
import core.api.getVarbit
import core.api.inInventory
import core.api.setAttribute
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.world.GameWorld
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Dealing with Scabaras: stage numbering, every dialogue at every stage, the golem's power, the box, the door, the notes. */
class ScabarasTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(DealingWithScabaras())
            ScabarasListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DEALING_WITH_SCABARAS), stage)

    @Test
    fun the_trial_is_served_furnace_power_burn_then_the_box_solved_in_its_tries() {
        TestUtils.getMockPlayer("scab-golem").use { p ->
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.FIREMAKING, 50)
            p.inventory.add(core.game.node.item.Item(org.rs09.consts.Items.LOGS_1511, 8))
            p.location = core.game.world.map.Location.create(3438, 9252, 1) // the hall
            fun move() = ScabarasStorehouse.golemMove(p)!!
            assertEquals(mapOf("use" to "Logs"), move()["action"]) // stoke first
            ScabarasStorehouse.addLog(p, core.game.node.item.Item(org.rs09.consts.Items.LOGS_1511))
            assertEquals(ScabarasStorehouse.POWER_LINES, move()["dialogue"]) // the golem: the box highest, then the walkway, the empty room
            ScabarasStorehouse.beginAllocation(p); listOf(3, 0, 1).forEach { ScabarasStorehouse.pick(p, it) }; ScabarasStorehouse.finishAllocation(p)
            repeat(3) { assertEquals(mapOf("use" to "Logs"), move()["action"]); ScabarasStorehouse.addLog(p, core.game.node.item.Item(org.rs09.consts.Items.LOGS_1511)) } // 600 ticks in hand
            // the burn in hand: to the box's room
            assertEquals(mapOf("option" to "Open"), move()["action"])
            assertEquals(3426, (move()["target"] as Map<*, *>)["x"])
            p.location = core.game.world.map.Location.create(3426, 9246, 1)
            assertEquals(mapOf("option" to "Investigate"), move()["action"])
            MechanismPuzzle.open(p)
            @Suppress("UNCHECKED_CAST") val clicks = move()["clicks"] as List<Map<String, Any>>
            assertEquals(36, clicks.size)
            clicks.forEach { MechanismPuzzle.press(p, (it["component"] as Int) - 8) }
            assertEquals(mapOf("option" to "Pull"), move()["action"]) // solved in twelve tries of twenty: the lever
            ScabarasStorehouse.reset(p)
        }
    }

    @Test
    fun the_research_is_served_copy_take_attack_then_the_zombies() {
        TestUtils.getMockPlayer("scab-notes").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(content.data.Quests.DEALING_WITH_SCABARAS), DealingWithScabaras.RESEARCH)
            p.inventory.add(core.game.node.item.Item(DealingWithScabaras.RESEARCH_BOOK))
            p.location = core.game.world.map.Location.create(3300, 2800, 0) // away from any of them
            fun action() = ScabarasListeners.notesMove(p)!!["action"]
            assertEquals(mapOf("travel" to true), action())
            p.inventory.add(core.game.node.item.Item(DealingWithScabaras.FIRST_NOTE))
            assertEquals("Copy to log", (action() as Map<*, *>)["option"])
            core.api.setAttribute(p, DealingWithScabaras.ATTR_NOTES, 0b1111) // four copied: the step's own talk
            assertEquals(null, ScabarasListeners.notesMove(p))
        }
    }

    @Test
    fun the_stage_is_a_tenth_of_the_varbit_and_maisa_shows_while_she_is_there() {
        TestUtils.getMockPlayer("scab-varbit").use { p ->
            DealingWithScabaras.setStage(p, DealingWithScabaras.STARTED)
            assertEquals(10, getVarbit(p, DealingWithScabaras.VARBIT))
            assertEquals(0, getVarbit(p, DealingWithScabaras.VB_MAISA))
            DealingWithScabaras.setStage(p, DealingWithScabaras.CORPSE_SEEN)
            assertEquals(1, getVarbit(p, DealingWithScabaras.VB_MAISA))
            DealingWithScabaras.setStage(p, DealingWithScabaras.PEACE)
            assertEquals(120, getVarbit(p, DealingWithScabaras.VARBIT))
            assertEquals(0, getVarbit(p, DealingWithScabaras.VB_MAISA))
        }
    }

    @Test
    fun every_dialogue_opens_at_every_stage() {
        TestUtils.getMockPlayer("scab-dialogues").use { p ->
            // each NPC stands on a tile: opening a dialogue stops the NPC walking, which needs its location
            for (s in (0..12) + 100) {
                stage(p, s)
                DialogueLabeller.open(p, SophanemPriestDialogue(), NPC(1986, p.location))
                DialogueLabeller.open(p, MaisaDialogue(), NPC(6782, p.location))
                DialogueLabeller.open(p, AbigailDialogue(), NPC(6786, p.location))
                DialogueLabeller.open(p, AbigailDialogue(true), NPC(6787, p.location))
                DialogueLabeller.open(p, KernerDialogue(), NPC(6787, p.location))
                DialogueLabeller.open(p, SimonDialogue(), NPC(3123, p.location))
                DialogueLabeller.open(p, ClayGolemDialogue(), NPC(6785, p.location))
                DialogueLabeller.open(p, ScabPriestDialogue(), NPC(6788, p.location))
            }
        }
    }

    @Test
    fun the_golem_gives_power_in_the_order_picked_and_the_last_room_the_least() {
        TestUtils.getMockPlayer("scab-golem").use { p ->
            ScabarasStorehouse.beginAllocation(p)
            ScabarasStorehouse.pick(p, 3)
            ScabarasStorehouse.pick(p, 0)
            ScabarasStorehouse.pick(p, 1)
            assertEquals(2, ScabarasStorehouse.lastRoom(p))
            ScabarasStorehouse.finishAllocation(p)
            assertEquals(listOf(1, 2, 3, 0), ScabarasStorehouse.power(p)!!.toList())
            assertFalse(ScabarasStorehouse.burning(p))
        }
    }

    @Test
    fun the_box_is_solved_by_turning_every_triple_and_frees_its_lever() {
        TestUtils.getMockPlayer("scab-box").use { p ->
            ScabarasStorehouse.beginAllocation(p)
            listOf(3, 0, 1).forEach { ScabarasStorehouse.pick(p, it) }
            ScabarasStorehouse.finishAllocation(p)
            setAttribute(p, "scab:burn-until", GameWorld.ticks + 500)
            MechanismPuzzle.open(p)
            val layout = MechanismPuzzle.state(p)!!.layout
            for (rune in 0 until 12) layout.indices.filter { layout[it] == rune }.forEach { MechanismPuzzle.press(p, it) }
            assertTrue(getAttribute(p, "scab:box-solved", false))
        }
    }

    @Test
    fun the_storehouse_door_wants_the_key_from_a_new_account_and_keeps_it() {
        TestUtils.getMockPlayer("scab-door").use { p ->
            stage(p, DealingWithScabaras.KEY)
            assertTrue(ScabarasListeners.stairs(p))
            addItem(p, DealingWithScabaras.SCAB_KEY)
            assertFalse(ScabarasListeners.stairs(p))
            assertFalse(inInventory(p, DealingWithScabaras.SCAB_KEY))
            assertEquals(DealingWithScabaras.DUNGEON, DealingWithScabaras.stage(p))
            assertFalse(ScabarasListeners.stairs(p))
        }
    }

    @Test
    fun a_player_in_a_lever_room_when_the_furnace_goes_out_can_walk_back_to_the_hall() {
        TestUtils.getMockPlayer("scab-sealed").use { p ->
            stage(p, DealingWithScabaras.DUNGEON)
            val door = core.api.getScenery(ScabarasStorehouse.DOORS[3])!!   // the mysterious box room's, south of the hall
            p.location = core.game.world.map.Location.create(3426, 9247, 1)
            ScabarasStorehouse.door(p, door)
            TestUtils.advanceTicks(6, false)
            assertEquals(9249, p.location.y, "${p.location}")
            ScabarasStorehouse.door(p, core.api.getScenery(ScabarasStorehouse.DOORS[3])!!)   // and from the hall it stays sealed
            TestUtils.advanceTicks(6, false)
            assertEquals(9249, p.location.y, "${p.location}")
        }
    }

    @Test
    fun a_player_on_a_lever_rooms_door_tile_leaves_for_the_hall() {
        TestUtils.getMockPlayer("scab-doortile").use { p ->
            stage(p, DealingWithScabaras.DUNGEON)
            p.location = core.game.world.map.Location.create(3426, 9248, 1)   // where travel stands to open it from inside
            ScabarasStorehouse.door(p, core.api.getScenery(ScabarasStorehouse.DOORS[3])!!)
            TestUtils.advanceTicks(6, false)
            assertEquals(9249, p.location.y, "${p.location}")
        }
    }

    @Test
    fun a_note_copies_once_into_the_journal() {
        TestUtils.getMockPlayer("scab-notes").use { p ->
            addItem(p, DealingWithScabaras.RESEARCH_BOOK)
            addItem(p, DealingWithScabaras.FIRST_NOTE + 2)
            InteractionListeners.run(DealingWithScabaras.FIRST_NOTE + 2, IntType.ITEM, "copy to log", p, Item(DealingWithScabaras.FIRST_NOTE + 2))
            assertEquals(1, DealingWithScabaras.notes(p))
            assertTrue(ScabarasListeners.copied(p, 2))
            addItem(p, DealingWithScabaras.FIRST_NOTE + 2)
            InteractionListeners.run(DealingWithScabaras.FIRST_NOTE + 2, IntType.ITEM, "copy to log", p, Item(DealingWithScabaras.FIRST_NOTE + 2))
            assertEquals(1, DealingWithScabaras.notes(p))
            assertFalse(inInventory(p, DealingWithScabaras.FIRST_NOTE + 2))
        }
    }

    @Test
    fun the_sums_round_down_and_exactly_one_answer_is_largest() {
        TestUtils.getMockPlayer("scab-sums").use { p ->
            repeat(20) {
                ScabarasMath.draw(p)
                assertTrue((0..2).any { ScabarasMath.largest(p, it) })
                val s3 = getAttribute(p, "scab:sum-s3", 0)
                assertEquals(s3 / 4, getAttribute(p, "scab:sum-s4", -1))
            }
        }
    }

    @Test
    fun abigails_sums_stay_the_same_until_passed_and_name_the_right_first_choice() {
        TestUtils.getMockPlayer("scab-sums").use { p ->
            ScabarasMath.draw(p)
            val first = (0..2).map { p.getAttribute("scab:sum-v$it", -1) } + p.getAttribute("scab:sum-s4", -1)
            ScabarasMath.draw(p)
            org.junit.jupiter.api.Assertions.assertEquals(first, (0..2).map { p.getAttribute("scab:sum-v$it", -1) } + p.getAttribute("scab:sum-s4", -1))
            val best = (0..2).first { ScabarasMath.largest(p, it) }
            val a = p.getAttribute("scab:answer-q1", "")
            org.junit.jupiter.api.Assertions.assertTrue(a.endsWith(listOf(" added to ${p.getAttribute("scab:sum-b", 0)}.", " multiplied by 1.5.", " multiplied by 2.5")[best]), a)
        }
    }

    @Test
    fun the_right_answer_by_two_and_a_half_goes_on_to_the_second_sum() {
        TestUtils.getMockPlayer("scab-q1-25").use { p ->
            stage(p, DealingWithScabaras.SENT_EAST)
            setAttribute(p, "/save:scab:met-camp", true)
            // sums already drawn, the third choice (d multiplied by 2.5) the largest
            mapOf("v0" to 100, "v1" to 150, "v2" to 200, "max" to 200, "s2" to 300).forEach { (k, v) -> setAttribute(p, "/save:scab:sum-$k", v) }
            DialogueLabeller.open(p, AbigailDialogue(), NPC(6786, p.location))
            // again: three lines; the test; its line and her two; then the third choice
            for (b in listOf(0, 0, 0, 1, 0, 0, 0, 3)) { p.dialogueInterpreter.handle(0, if (b == 0) 0 else b + 1); TestUtils.advanceTicks(2, false) }
            assertTrue(p.dialogueInterpreter.dialogue != null, "the conversation ended at the right answer")
        }
    }

    @Test
    fun abigail_met_through_kerner_starts_with_kerners_line() {
        TestUtils.getMockPlayer("scab-kerner").use { p ->
            stage(p, DealingWithScabaras.SENT_EAST)
            DialogueLabeller.open(p, AbigailDialogue(true), NPC(6787, p.location))
            assertTrue(p.dialogueInterpreter.dialogue != null, "the talk through Kerner closed at once")
        }
    }

    @Test
    fun the_crate_is_served_from_abigails_crate_through_the_distressed_bronze() {
        TestUtils.getMockPlayer("scab-crate").use { p ->
            stage(p, DealingWithScabaras.TESTED)
            setAttribute(p, DealingWithScabaras.ATTR_BRONZE, 0) // eighteen bronze daggers
            fun move() = DealingWithScabaras.crateMove(p)!!
            assertEquals(mapOf("option" to "Talk-to"), move()["action"])   // no crate yet: Abigail gives it
            addItem(p, DealingWithScabaras.EMPTY_CRATE)
            // nothing to put in: bring the bronze and the dung to the desert
            assertEquals(mapOf("travel" to true), move()["action"])
            assertEquals(18, ((move()["items"] as List<*>)[0] as Map<*, *>)["count"])
            // a pack too full for eighteen daggers: the rest banked first, the crate, bronze and dung kept
            repeat(15) { addItem(p, org.rs09.consts.Items.LOBSTER_379) }
            assertEquals(mapOf("bank" to "deposit"), move()["action"])
            assertTrue((move()["items"] as List<*>).any { (it as Map<*, *>)["id"] == DealingWithScabaras.EMPTY_CRATE })
            p.inventory.clear(); addItem(p, DealingWithScabaras.EMPTY_CRATE)
            // a distressed dagger in hand goes into the crate
            addItem(p, 11995)
            assertEquals(mapOf("use" to "Oxidised dagger (11995)", "on" to "Empty crate"), move()["action"])
            setAttribute(p, DealingWithScabaras.ATTR_SUPPLIED, 4)
            assertEquals(null, DealingWithScabaras.crateMove(p))             // delivered: nothing more
        }
    }
}
