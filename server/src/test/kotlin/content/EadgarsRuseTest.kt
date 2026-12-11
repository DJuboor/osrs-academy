package content

import TestUtils
import content.data.Quests
import content.quest.eadgarsruse.EadgarsRuse
import content.quest.eadgarsruse.EadgarsRuseListeners
import core.api.finishQuest
import core.api.getVarp
import core.api.isQuestComplete
import core.api.setAttribute
import core.api.startQuest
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

/** Eadgar's Ruse: the stage changes its objects and items make, the storeroom's rules, and the rewards at the end. */
class EadgarsRuseTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(EadgarsRuse())
            QuestRepository.register(content.quest.DruidicRitual())                    // Sanfew's requirements
            QuestRepository.register(content.quest.trollstronghold.TrollStronghold())
            EadgarsRuseListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.EADGARS_RUSE), stage)

    @Test
    fun the_quest_starts_at_its_first_config_value() {
        TestUtils.getMockPlayer("eadgar-start").use { p ->
            for (q in arrayOf(Quests.DRUIDIC_RITUAL, Quests.TROLL_STRONGHOLD)) p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(q), 100)
            p.skills.setStaticLevel(core.game.node.entity.skill.Skills.HERBLORE, 31)
            startQuest(p, Quests.EADGARS_RUSE)
            assertEquals(EadgarsRuse.STARTED, EadgarsRuse.stage(p))
            assertEquals(EadgarsRuse.STARTED, getVarp(p, EadgarsRuse.VARP))
        }
    }

    @Test
    fun alco_chunks_need_both_of_petes_answers_and_catch_one_parrot() {
        TestUtils.getMockPlayer("eadgar-parrot").use { p ->
            stage(p, EadgarsRuse.NEEDS_PARROT)
            p.inventory.add(Item(Items.PINEAPPLE_CHUNKS_2116), Item(Items.VODKA_2015))
            // Without Pete's answers the chunks stay dry
            EadgarsRuseListeners.makeAlcoChunks(p, Items.VODKA_2015)
            assertEquals(0, p.inventory.getAmount(Items.ALCO_CHUNKS_3270))
            setAttribute(p, EadgarsRuse.ATTR_PETE_VODKA, true)
            setAttribute(p, EadgarsRuse.ATTR_PETE_CHUNKS, true)
            EadgarsRuseListeners.makeAlcoChunks(p, Items.VODKA_2015)
            assertEquals(1, p.inventory.getAmount(Items.ALCO_CHUNKS_3270))
            // At the hatch they catch a parrot, once
            EadgarsRuseListeners.catchParrot(p)
            assertEquals(1, p.inventory.getAmount(Items.DRUNK_PARROT_3266))
            assertEquals(0, p.inventory.getAmount(Items.ALCO_CHUNKS_3270))
        }
    }

    @Test
    fun the_parrot_goes_under_the_prison_rack() {
        TestUtils.getMockPlayer("eadgar-rack").use { p ->
            stage(p, EadgarsRuse.EXPLAINED_PLAN)
            p.inventory.add(Item(Items.DRUNK_PARROT_3266))
            EadgarsRuseListeners.hideParrot(p)
            assertEquals(EadgarsRuse.HID_PARROT, EadgarsRuse.stage(p))
            assertEquals(0, p.inventory.getAmount(Items.DRUNK_PARROT_3266))
        }
    }

    @Test
    fun ground_thistle_makes_the_troll_potion_only_while_eadgar_waits_for_it() {
        TestUtils.getMockPlayer("eadgar-potion").use { p ->
            p.skills.setStaticLevel(Skills.HERBLORE, 31)
            p.skills.setLevel(Skills.HERBLORE, 31)
            p.inventory.add(Item(Items.GROUND_THISTLE_3264), Item(Items.RANARR_POTIONUNF_99))
            stage(p, EadgarsRuse.NEEDS_ITEMS)
            EadgarsRuseListeners.mixTrollPotion(p)
            assertEquals(0, p.inventory.getAmount(Items.TROLL_POTION_3265))
            stage(p, EadgarsRuse.NEEDS_POTION)
            EadgarsRuseListeners.mixTrollPotion(p)
            assertEquals(1, p.inventory.getAmount(Items.TROLL_POTION_3265))
            assertEquals(0, p.inventory.getAmount(Items.RANARR_POTIONUNF_99))
        }
    }

    @Test
    fun the_drawers_give_the_key_and_the_key_unlocks_the_storeroom_once() {
        TestUtils.getMockPlayer("eadgar-key").use { p ->
            stage(p, EadgarsRuse.GOT_BURNT_MEAT)
            p.location = Location(2852, 10050, 1) // beside the drawers: the search runs when the walk to them ends
            InteractionListeners.run(SceneryObj.KITCHEN_DRAWERS_3817, IntType.SCENERY, "search", p, Scenery(SceneryObj.KITCHEN_DRAWERS_3817, Location(2852, 10049, 1)))
            TestUtils.advanceTicks(3, false)
            assertEquals(1, p.inventory.getAmount(Items.STOREROOM_KEY_3269))
            p.location = Location(2870, 10085, 0)
            EadgarsRuseListeners.storeroomDoor(p, Scenery(SceneryObj.STOREROOM_DOOR_3810, Location(2869, 10085, 0)))
            assertEquals(EadgarsRuse.UNLOCKED_STOREROOM, EadgarsRuse.stage(p))
            assertEquals(0, p.inventory.getAmount(Items.STOREROOM_KEY_3269))
            assertEquals(EadgarsRuse.VARP_UNLOCKED, getVarp(p, EadgarsRuse.VARP))
        }
    }

    @Test
    fun a_guard_who_sees_you_puts_you_back_at_the_storeroom_door() {
        TestUtils.getMockPlayer("eadgar-guard").use { p ->
            p.location = Location(2855, 10086, 0)
            EadgarsRuseListeners.knockOut(p, NPC.create(NPCs.GUARD_1143, Location(2855, 10087, 0)), "!")
            TestUtils.advanceTicks(4, false)
            assertEquals(EadgarsRuseListeners.KO_SPOT, p.location)
        }
    }

    @Test
    fun every_patrol_starts_and_ends_inside_the_storeroom() {
        for (i in EadgarsRuseListeners.PATROLS.indices) {
            for (tile in EadgarsRuseListeners.patrol(i)) {
                assertTrue(tile.x in 2850..2864 && tile.y in 10075..10092, "guard $i leaves the storeroom at $tile")
            }
        }
    }

    @Test
    fun sanfew_pays_one_point_and_herblore_xp_and_the_config_says_complete() {
        TestUtils.getMockPlayer("eadgar-done").use { p ->
            stage(p, EadgarsRuse.UNLOCKED_STOREROOM)
            val points = p.questRepository.points
            val xp = p.skills.getExperience(Skills.HERBLORE)
            assertFalse(isQuestComplete(p, Quests.EADGARS_RUSE))
            finishQuest(p, Quests.EADGARS_RUSE)
            assertTrue(isQuestComplete(p, Quests.EADGARS_RUSE))
            assertEquals(points + 1, p.questRepository.points)
            assertTrue(p.skills.getExperience(Skills.HERBLORE) >= xp + 11000.0)
            assertEquals(EadgarsRuse.VARP_COMPLETE, getVarp(p, EadgarsRuse.VARP))
        }
    }
}
