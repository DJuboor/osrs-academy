package content

import TestUtils
import content.data.Quests
import content.quest.spiritsoftheelid.AliCurseDialogue
import content.quest.spiritsoftheelid.AwusahDialogue
import content.quest.spiritsoftheelid.CreviceGenieDialogue
import content.quest.spiritsoftheelid.ElidSpiritsDialogue
import content.quest.spiritsoftheelid.GhaslorDialogue
import content.quest.spiritsoftheelid.ShirattiDialogue
import content.quest.spiritsoftheelid.SpiritsOfTheElid
import content.quest.spiritsoftheelid.SpiritsOfTheElidListeners
import content.quest.spiritsoftheelid.TownspersonDialogue
import core.api.addItem
import core.api.finishQuest
import core.api.getVarbit
import core.api.inInventory
import core.api.isQuestComplete
import core.api.startQuest
import core.game.dialogue.DialogueLabeller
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

/** Spirits of the Elid: the stage is the cache's varbit 1444, the robes, the channels, the sole and the plinth. */
class SpiritsOfTheElidTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(SpiritsOfTheElid())
            SpiritsOfTheElidListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) =
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.SPIRITS_OF_THE_ELID), stage)

    @Test
    fun the_stage_is_the_varbit_and_sixty_means_complete() {
        TestUtils.getMockPlayer("elid-start").use { p ->
            startQuest(p, Quests.SPIRITS_OF_THE_ELID)
            assertEquals(SpiritsOfTheElid.STARTED, SpiritsOfTheElid.stage(p))
            assertEquals(10, getVarbit(p, SpiritsOfTheElid.VARBIT))
            SpiritsOfTheElid.setStage(p, SpiritsOfTheElid.CREVICE)
            assertEquals(40, getVarbit(p, SpiritsOfTheElid.VARBIT))
        }
    }

    @Test
    fun every_dialogue_opens_at_every_stage() {
        TestUtils.getMockPlayer("elid-talk").use { p ->
            for (s in listOf(0, 10, 20, 25, 27, 30, 35, 40, 50, 55, 100)) {
                stage(p, s)
                DialogueLabeller.open(p, AwusahDialogue(), NPC(SpiritsOfTheElidListeners.AWUSAH, p.location))
                DialogueLabeller.open(p, AwusahDialogue("knife"), NPC(SpiritsOfTheElidListeners.AWUSAH, p.location))
                DialogueLabeller.open(p, GhaslorDialogue(), NPC(3029, p.location))
                DialogueLabeller.open(p, ShirattiDialogue(), NPC(SpiritsOfTheElidListeners.SHIRATTI, p.location))
                DialogueLabeller.open(p, ElidSpiritsDialogue(), NPC(SpiritsOfTheElidListeners.NIRRIE, p.location))
                DialogueLabeller.open(p, CreviceGenieDialogue(), NPC(SpiritsOfTheElidListeners.GENIE, p.location))
                AliCurseDialogue.talk(p, NPC(3030, p.location))
                TownspersonDialogue.answer(p, NPC(SpiritsOfTheElidListeners.GARAI, p.location))
            }
        }
    }

    @Test
    fun the_needle_and_thread_mend_each_torn_robe() {
        TestUtils.getMockPlayer("elid-robes").use { p ->
            stage(p, SpiritsOfTheElid.BALLAD)
            addItem(p, SpiritsOfTheElidListeners.NEEDLE); addItem(p, SpiritsOfTheElidListeners.THREAD, 2)
            addItem(p, SpiritsOfTheElid.TORN_TOP); addItem(p, SpiritsOfTheElid.TORN_BOTTOM)
            InteractionListeners.run(Item(SpiritsOfTheElidListeners.NEEDLE), Item(SpiritsOfTheElid.TORN_TOP), IntType.ITEM, p)
            InteractionListeners.run(Item(SpiritsOfTheElidListeners.NEEDLE), Item(SpiritsOfTheElid.TORN_BOTTOM), IntType.ITEM, p)
            assertTrue(inInventory(p, SpiritsOfTheElid.ROBE_TOP))
            assertTrue(inInventory(p, SpiritsOfTheElid.ROBE_BOTTOM))
            assertFalse(inInventory(p, SpiritsOfTheElidListeners.THREAD))
            addItem(p, SpiritsOfTheElid.KEY)
            SpiritsOfTheElidListeners.checkKit(p)
            assertEquals(SpiritsOfTheElid.HAVE_KEY, SpiritsOfTheElid.stage(p))
        }
    }

    @Test
    fun the_rope_is_thrown_at_the_root_from_the_ledge() {
        // no floor lies beside the root over the falls: a rope used on it is used from the ledge
        val root = Scenery(SpiritsOfTheElidListeners.ROOT, Location.create(3369, 3132, 0))
        TestUtils.getMockPlayer("elidroot").use { p ->
            val dest = InteractionListeners.getOverride(IntType.SCENERY.ordinal, SpiritsOfTheElidListeners.ROOT, "use")?.invoke(p, root)
            assertEquals(SpiritsOfTheElidListeners.WATERFALL, dest)
        }
    }

    @Test
    fun three_cleared_channels_send_the_player_to_the_spirits() {
        TestUtils.getMockPlayer("elid-channels").use { p ->
            stage(p, SpiritsOfTheElid.IN_CAVES)
            SpiritsOfTheElidListeners.channelCleared(p, SpiritsOfTheElid.VB_MINING_CHANNEL, "")
            SpiritsOfTheElidListeners.channelCleared(p, SpiritsOfTheElid.VB_RANGING_CHANNEL, "")
            assertEquals(SpiritsOfTheElid.IN_CAVES, SpiritsOfTheElid.stage(p))
            SpiritsOfTheElidListeners.channelCleared(p, SpiritsOfTheElid.VB_THIEVING_CHANNEL, "")
            assertEquals(SpiritsOfTheElid.CHANNELS, SpiritsOfTheElid.stage(p))
        }
    }

    @Test
    fun the_shoes_are_cut_out_of_the_mayors_sight_only() {
        TestUtils.getMockPlayer("elid-shoes").use { p ->
            stage(p, SpiritsOfTheElid.CREVICE)
            addItem(p, 946); addItem(p, SpiritsOfTheElid.SHOES)
            p.location = Location.create(3440, 2913, 0)
            InteractionListeners.run(Item(946), Item(SpiritsOfTheElid.SHOES), IntType.ITEM, p)
            assertFalse(inInventory(p, SpiritsOfTheElid.SOLE))
            p.location = Location.create(3420, 2913, 0)
            InteractionListeners.run(Item(946), Item(SpiritsOfTheElid.SHOES), IntType.ITEM, p)
            assertTrue(inInventory(p, SpiritsOfTheElid.SOLE))
        }
    }

    @Test
    fun the_statuette_on_its_plinth_finishes_the_quest_with_its_rewards() {
        TestUtils.getMockPlayer("elid-finish").use { p ->
            stage(p, SpiritsOfTheElid.STATUETTE)
            addItem(p, SpiritsOfTheElid.STATUETTE_ITEM)
            val prayer = p.skills.getExperience(Skills.PRAYER)
            val plinth = Scenery(SpiritsOfTheElidListeners.PLINTH, Location.create(3426, 2930, 0))
            // the use-with handler, run as it is when the player has walked to the plinth (the walk itself is the engine's)
            InteractionListeners.get(SpiritsOfTheElid.STATUETTE_ITEM, plinth.id, IntType.SCENERY.ordinal)!!.invoke(p, Item(SpiritsOfTheElid.STATUETTE_ITEM), plinth)
            assertTrue(isQuestComplete(p, Quests.SPIRITS_OF_THE_ELID))
            assertEquals(SpiritsOfTheElid.VARBIT_COMPLETE, getVarbit(p, SpiritsOfTheElid.VARBIT))
            assertTrue(p.skills.getExperience(Skills.PRAYER) > prayer)
            assertFalse(inInventory(p, SpiritsOfTheElid.STATUETTE_ITEM))
        }
    }

    @Test
    fun finishing_directly_also_sets_the_varbit() {
        TestUtils.getMockPlayer("elid-finish2").use { p ->
            stage(p, SpiritsOfTheElid.STATUETTE)
            finishQuest(p, Quests.SPIRITS_OF_THE_ELID)
            assertEquals(SpiritsOfTheElid.VARBIT_COMPLETE, getVarbit(p, SpiritsOfTheElid.VARBIT))
        }
    }
}
