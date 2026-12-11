package content

import TestUtils
import content.data.Quests
import content.quest.toweroflife.*
import core.api.getVarbit
import core.api.isQuestComplete
import core.api.setVarbit
import core.api.startQuest
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Tower of Life: the start, Bonafido's door, the three machines solved by their own next-click answers, the Homunculus's mind. */
class TowerOfLifeTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(TowerOfLife())
            TowerOfLifeListeners().defineListeners()
            CreatureCreation().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.TOWER_OF_LIFE), stage)

    /** Presses whatever the machine's answer says until it has none left; the number of presses. */
    private fun solve(p: Player, kind: String): Int {
        var n = 0
        while (n < 1000) {
            val click = TowerOfLifePuzzles.puzzleClicks(p, kind)?.firstOrNull() ?: break
            TowerOfLifePuzzles.press(p, click["interface"] as Int, click["component"] as Int)
            n++
            if (when (kind) { "tol-pressure" -> getVarbit(p, TowerOfLife.VB_PRES_PROG); "tol-pipe" -> getVarbit(p, TowerOfLife.VB_PIPE_PROG); else -> getVarbit(p, TowerOfLife.VB_CAGE_PROG) } == 2) break
        }
        return n
    }

    @Test
    fun effigy_starts_the_quest_at_its_first_varbit_value_with_10_construction() {
        TestUtils.getMockPlayer("tol-start").use { p ->
            assertFalse(startQuest(p, Quests.TOWER_OF_LIFE))
            p.skills.setStaticLevel(Skills.CONSTRUCTION, 10)
            assertTrue(startQuest(p, Quests.TOWER_OF_LIFE))
            assertEquals(TowerOfLife.STARTED, TowerOfLife.stage(p))
            assertEquals(TowerOfLife.STARTED, getVarbit(p, TowerOfLife.VARBIT))
        }
    }

    @Test
    fun only_a_dressed_builder_may_go_in_while_the_work_is_on() {
        TestUtils.getMockPlayer("tol-door").use { p ->
            stage(p, TowerOfLife.SPOKEN_BONAFIDO)
            assertFalse(TowerOfLifeListeners.mayEnter(p))
            stage(p, TowerOfLife.BUILDER)
            assertFalse(TowerOfLifeListeners.mayEnter(p))
            for (id in TowerOfLife.COSTUME) p.equipment.add(core.game.node.item.Item(id), false, false) // worn, not taken from the inventory
            assertTrue(TowerOfLifeListeners.mayEnter(p))
        }
    }

    @Test
    fun the_pressure_machine_works_once_every_leak_is_blocked_and_every_pipe_is_full() {
        TestUtils.getMockPlayer("tol-pressure").use { p ->
            stage(p, TowerOfLife.ENTERED)
            setVarbit(p, TowerOfLife.VB_PRES_PROG, 1)
            TowerOfLifePuzzles.open(p, TowerOfLifePuzzles.PRESSURE_IFACE)
            assertTrue(solve(p, "tol-pressure") < 100)
            assertEquals(2, getVarbit(p, TowerOfLife.VB_PRES_PROG))
            for (i in 0..3) assertEquals(1, getVarbit(p, TowerOfLife.VB_PRES_SOLVED1 + i))
        }
    }

    @Test
    fun one_answer_for_the_cage_places_a_whole_bar() {
        TestUtils.getMockPlayer("tol-cage-bar").use { p ->
            stage(p, TowerOfLife.ENTERED)
            setVarbit(p, TowerOfLife.VB_CAGE_PROG, 1)
            val clicks = TowerOfLifePuzzles.puzzleClicks(p, "tol-cage")!!
            assertTrue(clicks.size >= 2, "${clicks.size} clicks") // its way round and Confirm, at least
            clicks.forEach { TowerOfLifePuzzles.press(p, it["interface"] as Int, it["component"] as Int) }
            assertEquals(1, Integer.bitCount(p.getAttribute("tol:cage-bars", 0))) // that one answer put a bar in
        }
    }

    @Test
    fun one_answer_for_the_pipe_machine_carries_a_piece_the_whole_way_to_its_slot() {
        TestUtils.getMockPlayer("tol-pipe-path").use { p ->
            stage(p, TowerOfLife.ENTERED)
            setVarbit(p, TowerOfLife.VB_PIPE_PROG, 1)
            val clicks = TowerOfLifePuzzles.puzzleClicks(p, "tol-pipe")!!
            assertTrue(clicks.size > 20, "${clicks.size} clicks")
            clicks.forEach { TowerOfLifePuzzles.press(p, it["interface"] as Int, it["component"] as Int) }
            assertEquals(1, getVarbit(p, TowerOfLife.VB_PIPE_PIECE1)) // the first piece locked in
        }
    }

    @Test
    fun the_pipe_machine_and_the_cage_lock_in_piece_by_piece_and_bar_by_bar() {
        TestUtils.getMockPlayer("tol-pipe-cage").use { p ->
            stage(p, TowerOfLife.ENTERED)
            setVarbit(p, TowerOfLife.VB_PIPE_PROG, 1)
            setVarbit(p, TowerOfLife.VB_CAGE_PROG, 1)
            solve(p, "tol-pipe")
            assertEquals(2, getVarbit(p, TowerOfLife.VB_PIPE_PROG))
            assertTrue(solve(p, "tol-cage") in 12..200)
            assertEquals(2, getVarbit(p, TowerOfLife.VB_CAGE_PROG))
            assertEquals(1, getVarbit(p, TowerOfLife.VB_CAGE_STATE))
        }
    }

    @Test
    fun seven_magic_answers_settle_the_homunculus_and_neither_answers_leave_it() {
        TestUtils.getMockPlayer("tol-mind").use { p ->
            stage(p, TowerOfLife.TALKING)
            HomunculusMind.begin(p)
            assertEquals(null, HomunculusMind.answer(p, HomunculusMind.NEITHER))
            repeat(6) { assertEquals(null, HomunculusMind.answer(p, HomunculusMind.MAGIC)) }
            assertEquals("magic", HomunculusMind.answer(p, HomunculusMind.MAGIC))
            assertEquals(TowerOfLife.MIND_FIXED, TowerOfLife.stage(p))
            assertEquals(14, HomunculusMind.QUESTIONS.size)
            assertTrue(HomunculusMind.QUESTIONS.all { q -> q.answers.map { it.second }.sorted() == listOf(-1, 0, 1) })
        }
    }

    @Test
    fun the_quest_completes_with_its_rewards_and_opens_the_altars() {
        TestUtils.getMockPlayer("tol-finish").use { p ->
            stage(p, TowerOfLife.SCARED)
            core.api.finishQuest(p, Quests.TOWER_OF_LIFE)
            assertTrue(isQuestComplete(p, Quests.TOWER_OF_LIFE))
            assertEquals(TowerOfLife.VARBIT_COMPLETE, getVarbit(p, TowerOfLife.VARBIT))
            assertTrue(p.skills.getExperience(Skills.CONSTRUCTION) >= 1000.0)
            assertEquals(6, CreatureCreation.ALTARS.size)
        }
    }
}
