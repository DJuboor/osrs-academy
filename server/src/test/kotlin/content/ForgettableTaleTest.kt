package content

import TestUtils
import content.data.Quests
import content.quest.forgettabletale.ForgettableTale
import content.quest.forgettabletale.ForgettableTaleListeners
import content.quest.forgettabletale.Ft
import content.quest.forgettabletale.FtTalk
import content.quest.forgettabletale.KeldaPatch
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Forgettable Tale...: the stage varbit, the seeds, the Kelda patch, the track puzzles' answers and the rewards. */
class ForgettableTaleTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (QuestRepository.getQuests()[Quests.FORGETTABLE_TALE] == null) QuestRepository.register(ForgettableTale())
            ForgettableTaleListeners().defineListeners()
            core.game.system.timer.TimerRegistry.registerTimer(content.quest.forgettabletale.KeldaGrowth()) // the patch's clock, as the server's scan registers it
        }
    }

    private fun stage(p: Player, stage: Int) {
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.FORGETTABLE_TALE), stage)
        ForgettableTale.sync(p)
    }

    @Test
    fun stages_above_eighty_send_the_caches_own_values_to_the_varbit() {
        TestUtils.getMockPlayer("ft-varbit").use { p ->
            stage(p, ForgettableTale.SEEDS)
            assertEquals(30, getVarbit(p, ForgettableTale.VARBIT))
            assertEquals(0, getVarbit(p, ForgettableTale.VB_BOARDS))
            stage(p, ForgettableTale.ROOM2)
            assertEquals(110, getVarbit(p, ForgettableTale.VARBIT))
            assertEquals(1, getVarbit(p, ForgettableTale.VB_BOARDS))
            stage(p, ForgettableTale.COMPLETE)
            assertEquals(140, getVarbit(p, ForgettableTale.VARBIT))
        }
    }

    @Test
    fun every_section_of_the_transcript_opens() {
        TestUtils.getMockPlayer("ft-talk").use { p ->
            val npc = NPC(Ft.DRUNKEN_DWARF, Location(2912, 10222, 0))
            for (label in listOf("nofish", "v_start", "v_again", "dd_first", "dd_beer", "dd_seeds", "barmaid", "rowdy_first", "rowdy_again", "khorvak",
                "khorvak_again", "barman", "gauss", "gauss_again", "rind_first", "rind_again", "rind_letter", "elstan", "rind_delivered", "rind_after",
                "rind_harvested", "rind_lost", "dd_hops", "rind_brewing", "rind_brewed", "barmaid2", "barman2", "dd_stout", "dd_after", "v_story", "cond1",
                "cond2", "v_cond", "director", "v_dir", "listen", "v_report", "v_report2", "v_post")) {
                DialogueLabeller.open(p, FtTalk(label, "Tester", "a cabbage", "Purple Pewter"), npc)
                assertTrue(p.dialogueInterpreter.dialogue != null, label)
                p.dialogueInterpreter.close()
            }
        }
    }

    @Test
    fun the_drunken_dwarf_replaces_lost_seeds_and_the_patch_grows_them() {
        TestUtils.getMockPlayer("ft-seeds").use { p ->
            stage(p, ForgettableTale.SEEDS)
            setVarbit(p, ForgettableTale.VB_SEED_GAUSS, 1)
            assertEquals(2, ForgettableTale.seedsOwed(p))
            assertEquals(1, Ft.branch(p, NPC(Ft.DRUNKEN_DWARF), "dd_seeds/o1"))
            stage(p, ForgettableTale.GROW)
            p.inventory.add(Item(ForgettableTale.KELDA_SEED, 4), Item(5341), Item(5343), Item(952))
            val patch = Scenery(KeldaPatch.PATCH, Location(2854, 10203, 0))
            p.location = Location(2853, 10203, 0) // beside the patch: use-with walks to it first
            repeat(3) {
                InteractionListeners.run(Item(5341), patch, IntType.SCENERY, p)
                TestUtils.advanceTicks(8, false) // the walk, then the three-tick rake; a new click would cancel one still running
            }
            assertEquals(3, KeldaPatch.state(p))
            InteractionListeners.run(Item(ForgettableTale.KELDA_SEED), patch, IntType.SCENERY, p)
            TestUtils.advanceTicks(4, false)
            assertEquals(4, KeldaPatch.state(p))
            assertFalse(inInventory(p, ForgettableTale.KELDA_SEED))
            KeldaPatch.set(p, 8)
            InteractionListeners.run(Item(952), patch, IntType.SCENERY, p)
            TestUtils.advanceTicks(4, false)
            assertTrue(inInventory(p, ForgettableTale.KELDA_HOPS))
            assertEquals(ForgettableTale.BREW, ForgettableTale.stage(p))
            ForgettableTale.brewed(p)
            assertEquals(ForgettableTale.GIVE_STOUT, ForgettableTale.stage(p))
        }
    }

    @Test
    fun each_chasms_answers_use_exactly_the_stones_its_boxes_give() {
        for (room in 0..2) {
            var green = 0
            var yellow = 0
            for (box in 0..2) {
                green += ForgettableTaleListeners.STONES[room][box].first
                yellow += ForgettableTaleListeners.STONES[room][box].second
                val answer = ForgettableTaleListeners.ANSWERS[room][box]
                assertEquals(green, answer.values.count { it == 1 }, "room $room answer $box green")
                assertEquals(yellow, answer.values.count { it == 2 }, "room $room answer $box yellow")
                assertTrue(answer.keys.all { it in 1..ForgettableTaleListeners.BOARDS[room][2] })
            }
        }
    }

    @Test
    fun the_first_chasm_is_crossed_with_the_helpers_junctions() {
        TestUtils.getMockPlayer("ft-chasm").use { p ->
            stage(p, ForgettableTale.ROOM1)
            ForgettableTaleListeners.searchBox(p, 0)
            assertTrue(inInventory(p, ForgettableTale.STONE_GREEN) && inInventory(p, ForgettableTale.STONE_YELLOW))
            ForgettableTaleListeners.searchBox(p, 0)
            assertEquals(1, amountInInventory(p, ForgettableTale.STONE_GREEN))
            setVarbit(p, ForgettableTale.VB_JUNCTION, 2)
            setVarbit(p, ForgettableTale.VB_JUNCTION + 2, 1)
            ForgettableTaleListeners.rideCart(p)
            assertEquals(1, getAttribute(p, Ft.ATTR_AT, 0))
            for ((junction, stone) in ForgettableTaleListeners.ANSWERS[0][2]) setVarbit(p, ForgettableTale.VB_JUNCTION + junction - 1, stone)
            ForgettableTaleListeners.rideCart(p)
            assertEquals(ForgettableTale.LISTEN, ForgettableTale.stage(p))
            assertEquals(0, getVarbit(p, ForgettableTale.VB_JUNCTION))
        }
    }

    @Test
    fun finishing_gives_the_2009_rewards() {
        TestUtils.getMockPlayer("ft-finish").use { p ->
            stage(p, ForgettableTale.KEBAB)
            val points = p.questRepository.points
            finishQuest(p, Quests.FORGETTABLE_TALE)
            assertTrue(isQuestComplete(p, Quests.FORGETTABLE_TALE))
            assertEquals(points + 2, p.questRepository.points)
            assertEquals(2, amountInInventory(p, 5747))
            assertEquals(140, getVarbit(p, ForgettableTale.VARBIT))
        }
    }
}
