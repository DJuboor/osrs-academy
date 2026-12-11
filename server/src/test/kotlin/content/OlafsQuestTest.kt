package content

import TestUtils
import content.data.Quests
import content.quest.olafsquest.OlafsQuest
import content.quest.olafsquest.OlafsQuestListeners
import core.api.getVarbit
import core.api.isQuestComplete
import core.api.startQuest
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Olaf's Quest: its start, the dig gate, the picture wall's answer, the lock's answer, the walkway's odds and the treasure. */
class OlafsQuestTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(OlafsQuest())
            // its package is content.quest.thefremenniktrials, outside the packages TestUtils scans for quests
            QuestRepository.register(content.quest.thefremenniktrials.FremennikTrials())
            OlafsQuestListeners().defineListeners()
            OlafsQuestListeners().defineInterfaceListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.OLAFS_QUEST), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }

    @Test
    fun olaf_starts_the_quest_at_its_own_stage() {
        TestUtils.getMockPlayer("olaf-start").use { p ->
            done(p, Quests.THE_FREMENNIK_TRIALS)
            startQuest(p, Quests.OLAFS_QUEST)
            assertEquals(OlafsQuest.STARTED, OlafsQuest.stage(p))
            assertEquals(OlafsQuest.STARTED, getVarbit(p, OlafsQuest.VARBIT))
        }
    }

    @Test
    fun a_new_account_digs_into_the_cavern_only_with_svens_map() {
        TestUtils.getMockPlayer("olaf-dig").use { p ->
            assertFalse(OlafsQuestListeners.mayDig(p))
            stage(p, OlafsQuest.MAP)
            assertTrue(OlafsQuestListeners.mayDig(p))
        }
    }

    @Test
    fun the_picture_wall_clicks_quest_helper_gives_solve_the_wall() {
        TestUtils.getMockPlayer("olaf-wall").use { p ->
            stage(p, OlafsQuest.MAP)
            val clicks = OlafsQuestListeners.puzzleClicks(p)!!
            assertEquals(OlafsQuestListeners.LEVER_CONFIRM, clicks.last()["component"])
            OlafsQuestListeners.openWall(p)
            for (c in clicks.dropLast(1)) OlafsQuestListeners.pullLever(p, c["component"] as Int)
            assertTrue(OlafsQuestListeners.solved(p))
        }
    }

    @Test
    fun the_lock_click_is_the_hole_that_fits_the_key_carried() {
        TestUtils.getMockPlayer("olaf-lock").use { p ->
            p.inventory.add(Item(11041))
            val click = OlafsQuestListeners.lockClicks(p)!!.single()
            assertEquals(11041, OlafsQuestListeners.LOCK_BUTTONS[click["component"] as Int])
        }
    }

    // a slip as the lock opened left it open on the shore, and a lock clicked there took the key and walked the player
    // over the sea towards the gate
    @Test
    fun the_lock_turns_only_at_the_gate_and_a_fall_closes_it() {
        TestUtils.getMockPlayer("olaf-fall").use { p ->
            p.inventory.add(Item(11041))
            p.location = OlafsQuestListeners.GATE_WEST
            core.api.openInterface(p, OlafsQuestListeners.LOCK_IFACE)
            OlafsQuestListeners.fall(p, "The barrel twists under your feet, sending you into the water!")
            assertEquals(null, p.interfaceManager.opened)
            p.location = OlafsQuestListeners.SHORE
            val button = OlafsQuestListeners.LOCK_BUTTONS.entries.single { it.value == 11041 }.key
            core.game.interaction.InterfaceListeners.run(p, core.game.component.Component(OlafsQuestListeners.LOCK_IFACE), 0, button, -1, -1)
            assertTrue(p.inventory.contains(11041, 1), "the key is kept")
        }
    }

    // the walkway was crossed east of the gate without a lock chosen
    @Test
    fun the_closed_gate_holds_the_walkway() {
        val path = core.game.world.map.path.Pathfinder.find(OlafsQuestListeners.GATE_WEST, OlafsQuestListeners.GATE_EAST.transform(1, 0, 0))
        assertFalse(path.isSuccessful && !path.isMoveNear, "walked through the gate: ${path.points}")
    }

    @Test
    fun each_walkway_tile_follows_mod_ashs_odds() {
        TestUtils.getMockPlayer("olaf-walk").use { p ->
            p.skills.setStaticLevel(Skills.AGILITY, 1); p.skills.setLevel(Skills.AGILITY, 1)
            assertEquals(33.33, OlafsQuestListeners.stepChance(p), 0.01)
            p.skills.setStaticLevel(Skills.AGILITY, 78); p.skills.setLevel(Skills.AGILITY, 78)
            assertEquals(99.55, OlafsQuestListeners.stepChance(p), 0.01)
            p.skills.setStaticLevel(Skills.AGILITY, 79); p.skills.setLevel(Skills.AGILITY, 79) // 79 x 0.86 + 32.47 = 100.41: the first level that never slips
            assertTrue(OlafsQuestListeners.stepChance(p) >= 100.0)
        }
    }

    @Test
    fun the_chest_after_ulfric_gives_the_treasure_and_completes_the_quest() {
        TestUtils.getMockPlayer("olaf-chest").use { p ->
            stage(p, OlafsQuest.ULFRIC_SLAIN)
            OlafsQuestListeners.openChest(p)
            assertTrue(isQuestComplete(p, Quests.OLAFS_QUEST))
            assertEquals(20000, p.inventory.getAmount(Items.COINS_995))
            assertEquals(4, p.inventory.getAmount(Items.RUBY_1603))
            assertTrue(p.inventory.contains(OlafsQuest.PARCHMENT, 1))
        }
    }
}
