package content

import TestUtils
import content.data.Quests
import content.quest.trollromance.*
import core.api.finishQuest
import core.api.getVarp
import core.api.isQuestComplete
import core.api.startQuest
import core.game.event.ResourceProducedEvent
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
import org.rs09.consts.Items

/** Troll Romance: the start, the sled's wax, the flower moving the quest on, Dunstan's sled, Arrg's fight and the rewards. */
class TrollRomanceTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(TrollRomance())
            QuestRepository.register(content.quest.trollstronghold.TrollStronghold())
            TrollRomanceListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.TROLL_ROMANCE), stage)
    private fun done(p: Player, q: Quests) = p.questRepository.getQuest(q)?.let { p.questRepository.setStageNonmonotonic(it, 100) }
    private fun use(p: Player, used: Int, with: Int) {
        InteractionListeners.run(p.inventory.getItem(Item(used)), p.inventory.getItem(Item(with)), IntType.ITEM, p)
        TestUtils.advanceTicks(3, false)
    }

    @Test
    fun ug_starts_the_quest_at_talk_to_aga_only_after_troll_stronghold_and_28_agility() {
        TestUtils.getMockPlayer("tr-start").use { p ->
            assertFalse(TrollRomanceQuest.requirementsMet(p))
            done(p, Quests.TROLL_STRONGHOLD)
            p.skills.setStaticLevel(Skills.AGILITY, 28)
            p.skills.setLevel(Skills.AGILITY, 28)
            assertTrue(TrollRomanceQuest.requirementsMet(p))
            startQuest(p, Quests.TROLL_ROMANCE)
            assertEquals(TrollRomance.TALK_TO_AGA, TrollRomance.stage(p))
            assertEquals(TrollRomance.TALK_TO_AGA, getVarp(p, TrollRomance.VARP))
        }
    }

    @Test
    fun dunstan_builds_the_sled_from_logs_a_bar_and_rope() {
        TestUtils.getMockPlayer("tr-dunstan").use { p ->
            stage(p, TrollRomance.MATERIALS)
            assertFalse(TrollRomanceRules.hasMaterials(p))
            p.inventory.add(Item(Items.YEW_LOGS_1515), Item(Items.IRON_BAR_2351), Item(Items.ROPE_954))
            assertTrue(TrollRomanceRules.hasMaterials(p))
            assertTrue(TrollRomanceRules.buildSled(p))
            assertTrue(p.inventory.contains(TrollRomance.SLED, 1))
            assertFalse(p.inventory.contains(Items.YEW_LOGS_1515, 1))
            assertEquals(TrollRomance.WAX_SLED, TrollRomance.stage(p))
        }
    }

    @Test
    fun tar_on_wax_with_a_cake_tin_then_wax_on_the_sled_readies_it() {
        TestUtils.getMockPlayer("tr-wax").use { p ->
            stage(p, TrollRomance.WAX_SLED)
            p.inventory.add(Item(Items.SWAMP_TAR_1939), Item(Items.BUCKET_OF_WAX_30), Item(TrollRomance.SLED))
            use(p, Items.SWAMP_TAR_1939, Items.BUCKET_OF_WAX_30)
            assertFalse(p.inventory.contains(TrollRomance.WAX, 1)) // no cake tin: nothing made
            p.inventory.add(Item(Items.CAKE_TIN_1887))
            use(p, Items.SWAMP_TAR_1939, Items.BUCKET_OF_WAX_30)
            assertTrue(p.inventory.contains(TrollRomance.WAX, 1))
            assertTrue(p.inventory.contains(Items.BUCKET_1925, 1))
            use(p, TrollRomance.WAX, TrollRomance.SLED)
            assertTrue(p.inventory.contains(TrollRomance.WAXED_SLED, 1))
            assertTrue(p.inventory.contains(Items.CAKE_TIN_1887, 1))
            assertEquals(TrollRomance.GET_FLOWER, TrollRomance.stage(p))
        }
    }

    @Test
    fun the_slope_refuses_a_player_on_foot() {
        TestUtils.getMockPlayer("tr-foot").use { p ->
            stage(p, TrollRomance.GET_FLOWER)
            p.location = Location.create(2773, 3836, 0)
            TrollRomanceListeners.slide(p, Scenery(org.rs09.consts.Scenery.SLOPE_5015, Location.create(2773, 3835, 0)))
            TestUtils.advanceTicks(3, false)
            assertEquals(Location.create(2773, 3836, 0), p.location)
        }
    }

    @Test
    fun tenzings_menu_opens_with_the_trollweiss_topic() {
        TestUtils.getMockPlayer("tr-tenzing").use { p ->
            stage(p, TrollRomance.FIND_TROLLWEISS)
            val talk = content.area.trollheim.TenzingDialogue(p)
            talk.stage = 2
            talk.handle(0, 0)
            val topics = p.dialogueInterpreter.activeTopics.map { it.text }
            assertEquals(5, topics.size) // a menu holds five
            assertTrue("Do you know where I can find Trollweiss?" in topics)
        }
    }

    @Test
    fun picking_trollweiss_moves_the_quest_to_bring_it_to_ug() {
        TestUtils.getMockPlayer("tr-flower").use { p ->
            stage(p, TrollRomance.GET_FLOWER)
            TrollRomanceListeners.FlowerHook.process(p, ResourceProducedEvent(TrollRomance.TROLLWEISS, 1, p, -1))
            assertEquals(TrollRomance.BRING_FLOWER, TrollRomance.stage(p))
        }
    }

    @Test
    fun arrg_falling_moves_the_quest_to_tell_ug() {
        TestUtils.getMockPlayer("tr-arrg").use { p ->
            stage(p, TrollRomance.FIGHT_ARRG)
            TrollArena.defeated(p)
            assertEquals(TrollRomance.ARRG_DEFEATED, TrollRomance.stage(p))
        }
    }

    @Test
    fun ug_pays_two_points_the_xp_gems_and_a_sled() {
        TestUtils.getMockPlayer("tr-done").use { p ->
            stage(p, TrollRomance.ARRG_DEFEATED)
            val points = p.questRepository.points
            val agility = p.skills.getExperience(Skills.AGILITY)
            finishQuest(p, Quests.TROLL_ROMANCE)
            assertTrue(isQuestComplete(p, Quests.TROLL_ROMANCE))
            assertEquals(points + 2, p.questRepository.points)
            assertTrue(p.skills.getExperience(Skills.AGILITY) >= agility + 8000.0)
            assertTrue(p.inventory.contains(Items.UNCUT_EMERALD_1621, 4))
            assertTrue(p.inventory.contains(TrollRomance.SLED, 1))
            assertEquals(TrollRomance.VARP_COMPLETE, getVarp(p, TrollRomance.VARP))
        }
    }
}
