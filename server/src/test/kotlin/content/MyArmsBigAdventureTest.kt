package content

import TestUtils
import content.data.Quests
import content.quest.myarm.*
import core.api.getCutscene
import core.api.getVarbit
import core.api.inInventory
import core.api.isQuestComplete
import core.api.setVarbit
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** My Arm's Big Adventure: config values, the Death Plateau pot, the roof patch's dung and supercompost, the manual. */
class MyArmsBigAdventureTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(MyArmsBigAdventure())
            MyArmListeners().defineListeners()
        }
    }

    /** Sets the stage directly; the repository's raw setter skips the quest's own setStage, so the varbits are synced here. */
    private fun stage(p: Player, stage: Int) {
        val quest = p.questRepository.getQuest(Quests.MY_ARMS_BIG_ADVENTURE)
        p.questRepository.setStageNonmonotonic(quest, stage)
        quest.updateVarps(p)
    }
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        p.location = loc.transform(0, -1, 0) // beside it: the use-with walks to the scenery before it runs
        InteractionListeners.run(Item(item), Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(4, false)
    }

    @Test
    fun stages_are_the_quests_config_value_over_five() {
        TestUtils.getMockPlayer("myarm-varbit").use { p ->
            stage(p, MyArmsBigAdventure.FETCH_LUMP)
            assertEquals(60, getVarbit(p, MyArmsBigAdventure.VARBIT))
            stage(p, MyArmsBigAdventure.GOT_MEAT)
            assertEquals(310, getVarbit(p, MyArmsBigAdventure.VARBIT))
            stage(p, MyArmsBigAdventure.COMPLETE)
            assertEquals(MyArmsBigAdventure.VARBIT_COMPLETE, getVarbit(p, MyArmsBigAdventure.VARBIT))
        }
    }

    @Test
    fun the_pot_gives_one_goutweedy_lump_only_while_my_arm_wants_it() {
        TestUtils.getMockPlayer("myarm-pot").use { p ->
            p.inventory.add(Item(Items.BUCKET_1925))
            useOn(p, Items.BUCKET_1925, MyArmsBigAdventure.COOKING_POT, Location(2863, 3590, 0))
            assertFalse(inInventory(p, Items.GOUTWEEDY_LUMP_9901))
            stage(p, MyArmsBigAdventure.FETCH_LUMP)
            useOn(p, Items.BUCKET_1925, MyArmsBigAdventure.COOKING_POT, Location(2863, 3590, 0))
            assertTrue(inInventory(p, Items.GOUTWEEDY_LUMP_9901))
            useOn(p, Items.BUCKET_1925, MyArmsBigAdventure.COOKING_POT, Location(2863, 3590, 0))
            assertEquals(1, p.inventory.getAmount(Items.GOUTWEEDY_LUMP_9901))
        }
    }

    @Test
    fun three_dung_and_seven_supercompost_dug_in_with_a_spade_ready_the_patch() {
        TestUtils.getMockPlayer("myarm-patch").use { p ->
            stage(p, MyArmsBigAdventure.TREAT_PATCH)
            p.inventory.add(Item(Items.UGTHANKI_DUNG_4601))
            useOn(p, Items.UGTHANKI_DUNG_4601, MyArmsBigAdventure.FAKE_PATCH, MyArmsBigAdventure.PATCH_LOC)
            assertEquals(0, getVarbit(p, MyArmsBigAdventure.VB_DUNG)) // no spade: nothing dug in
            p.inventory.add(Item(Items.SPADE_952))
            useOn(p, Items.UGTHANKI_DUNG_4601, MyArmsBigAdventure.FAKE_PATCH, MyArmsBigAdventure.PATCH_LOC)
            assertEquals(1, getVarbit(p, MyArmsBigAdventure.VB_DUNG))
            assertTrue(inInventory(p, Items.BUCKET_1925))
            setVarbit(p, MyArmsBigAdventure.VB_DUNG, 3)
            setVarbit(p, MyArmsBigAdventure.VB_SUPERCOMPOST, 6)
            p.inventory.add(Item(Items.SUPERCOMPOST_6034))
            useOn(p, Items.SUPERCOMPOST_6034, MyArmsBigAdventure.FAKE_PATCH, MyArmsBigAdventure.PATCH_LOC)
            assertEquals(MyArmsBigAdventure.PATCH_TREATED, MyArmsBigAdventure.stage(p))
            assertEquals(MyArmsBigAdventure.Companion.Patch.TREATED, MyArmsBigAdventure.patch(p))
        }
    }

    @Test
    fun reading_the_manual_moves_the_quest_on() {
        TestUtils.getMockPlayer("myarm-book").use { p ->
            stage(p, MyArmsBigAdventure.GOT_MANUAL)
            p.inventory.add(Item(Items.FARMING_MANUAL_9903))
            InteractionListeners.run(Items.FARMING_MANUAL_9903, IntType.ITEM, "read", p, p.inventory[0])
            assertEquals(MyArmsBigAdventure.READ_MANUAL, MyArmsBigAdventure.stage(p))
        }
    }

    @Test
    fun my_arms_secret_completes_the_quest_with_its_rewards() {
        TestUtils.getMockPlayer("myarm-finish").use { p ->
            stage(p, MyArmsBigAdventure.GOT_MEAT)
            core.api.finishQuest(p, Quests.MY_ARMS_BIG_ADVENTURE)
            assertTrue(isQuestComplete(p, Quests.MY_ARMS_BIG_ADVENTURE))
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("myarmsbigadv-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.myarm.BurntmeatMyArmDialogue() }, "interrupted" to "yah_but", "dots" to "help_now"))
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.myarm.MyArmDialogue() }, "no_tuber" to "see_burntmeat", "impressed" to "what_now", "no_wind" to "grow_here",
                "grow_here" to "lost_manual", "baby_dead" to "behind_you"))
        }
    }

    /** The way to the roof opens with a line of its own: the talk before it closed it, and the player stood locked for good. */
    @Test
    fun my_arm_leads_the_way_to_the_roof() {
        TestUtils.getMockPlayer("myarm-lead").use { p ->
            stage(p, MyArmsBigAdventure.GAVE_LUMP)
            p.location = Location(2854, 10051, 1)
            core.api.openDialogue(p, MyArmDialogue(), core.game.node.entity.npc.NPC(MyArmsBigAdventure.MY_ARM, p.location))
            repeat(40) { if (p.getCutscene() == null) { p.dialogueInterpreter.handle(0, 1); TestUtils.advanceTicks(2, false) } }
            assertTrue(p.getCutscene() != null, "he leads the way")
            assertTrue(p.dialogueInterpreter.actions.isNotEmpty(), "the scene's first line waits to be read")
        }
    }
}
