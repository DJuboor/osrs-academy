package content

import TestUtils
import content.data.Quests
import content.quest.deviousminds.DeviousMinds
import content.quest.deviousminds.DeviousMindsListeners
import core.api.getVarbit
import core.cache.def.impl.ItemDefinition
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

/** Devious Minds: the bow-sword, the orb and its pouch, the altar that starts the theft, and the varbits each stage sets. */
class DeviousMindsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(DeviousMinds())
            DeviousMindsListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.DEVIOUS_MINDS), stage)
    private fun use(p: Player, used: Int, with: Int) {
        InteractionListeners.run(p.inventory.getItem(Item(used)), p.inventory.getItem(Item(with)), IntType.ITEM, p)
        TestUtils.advanceTicks(2, false)
    }

    @Test
    fun grinding_the_two_hander_and_stringing_it_makes_the_bow_sword() {
        TestUtils.getMockPlayer("devious-sword").use { p ->
            stage(p, DeviousMinds.STARTED)
            p.skills.setStaticLevel(Skills.SMITHING, 65)
            p.skills.setStaticLevel(Skills.FLETCHING, 50)
            p.inventory.add(Item(Items.MITHRIL_2H_SWORD_1315), Item(Items.BOW_STRING_1777))
            DeviousMindsListeners.grind(p)
            TestUtils.advanceTicks(5, false)
            assertEquals(1, p.inventory.getAmount(DeviousMinds.SLENDER_BLADE))
            assertEquals(0, p.inventory.getAmount(Items.MITHRIL_2H_SWORD_1315))
            use(p, Items.BOW_STRING_1777, DeviousMinds.SLENDER_BLADE)
            assertEquals(1, p.inventory.getAmount(DeviousMinds.BOW_SWORD))
            assertEquals(0, p.inventory.getAmount(Items.BOW_STRING_1777))
        }
    }

    @Test
    fun the_bow_string_needs_fifty_fletching() {
        TestUtils.getMockPlayer("devious-fletch").use { p ->
            stage(p, DeviousMinds.STARTED)
            p.skills.setStaticLevel(Skills.FLETCHING, 49)
            p.inventory.add(Item(DeviousMinds.SLENDER_BLADE), Item(Items.BOW_STRING_1777))
            use(p, Items.BOW_STRING_1777, DeviousMinds.SLENDER_BLADE)
            assertEquals(1, p.inventory.getAmount(DeviousMinds.SLENDER_BLADE))
            assertEquals(0, p.inventory.getAmount(DeviousMinds.BOW_SWORD))
        }
    }

    @Test
    fun only_a_whole_large_pouch_takes_the_orb_and_empty_gives_it_back() {
        TestUtils.getMockPlayer("devious-pouch").use { p ->
            stage(p, DeviousMinds.HAVE_ORB)
            p.skills.setStaticLevel(Skills.RUNECRAFTING, 50)
            p.inventory.add(Item(DeviousMinds.ORB), Item(Items.SMALL_POUCH_5509), Item(Items.GIANT_POUCH_5514), Item(DeviousMinds.LARGE_POUCH))
            use(p, DeviousMinds.ORB, Items.SMALL_POUCH_5509)
            use(p, DeviousMinds.ORB, Items.GIANT_POUCH_5514)
            assertEquals(1, p.inventory.getAmount(DeviousMinds.ORB))
            use(p, DeviousMinds.ORB, DeviousMinds.LARGE_POUCH)
            assertEquals(0, p.inventory.getAmount(DeviousMinds.ORB))
            assertEquals(0, p.inventory.getAmount(DeviousMinds.LARGE_POUCH))
            assertEquals(1, p.inventory.getAmount(DeviousMinds.ORB_POUCH))
            assertTrue(DeviousMinds.hasOrb(p))
            // the boat and the balloon refuse it: the Abyss is the way in
            assertFalse(ItemDefinition.canEnterEntrana(p))
            core.api.finishQuest(p, Quests.RUNE_MYSTERIES)
            assertTrue(content.skill.runecrafting.MysteriousRuinListener.checkReq(p, content.skill.runecrafting.Altar.LAW), "the law rift turned the orb away")
            p.equipment.replace(Item(Items.BRONZE_SWORD_1277), 3)
            assertFalse(content.skill.runecrafting.MysteriousRuinListener.checkReq(p, content.skill.runecrafting.Altar.LAW), "the law rift let a sword in")
            p.equipment.clear()
            InteractionListeners.run(DeviousMinds.ORB_POUCH, IntType.ITEM, "empty", p, p.inventory.getItem(Item(DeviousMinds.ORB_POUCH)))
            assertEquals(1, p.inventory.getAmount(DeviousMinds.ORB))
            assertEquals(1, p.inventory.getAmount(DeviousMinds.LARGE_POUCH))
        }
    }

    @Test
    fun the_pouch_on_entranas_altar_starts_the_theft_and_the_monk_is_found_dead() {
        TestUtils.getMockPlayer("devious-altar").use { p ->
            stage(p, DeviousMinds.HAVE_ORB)
            p.inventory.add(Item(DeviousMinds.ORB_POUCH))
            p.location = Location(2852, 3348, 0)
            InteractionListeners.run(p.inventory.getItem(Item(DeviousMinds.ORB_POUCH)), Scenery(DeviousMinds.ALTAR, DeviousMinds.ALTAR_AT), IntType.SCENERY, p)
            TestUtils.advanceTicks(6, false)
            assertEquals(DeviousMinds.CUTSCENE, DeviousMinds.stage(p))
            assertEquals(0, p.inventory.getAmount(DeviousMinds.ORB_POUCH))
            assertEquals(1, getVarbit(p, DeviousMinds.VARBIT_MONK))
            assertEquals(DeviousMinds.CUTSCENE, getVarbit(p, DeviousMinds.VARBIT))
        }
    }

    @Test
    fun the_quest_varbit_and_monk_follow_the_stage() {
        TestUtils.getMockPlayer("devious-varbits").use { p ->
            stage(p, DeviousMinds.STARTED)
            p.questRepository.getQuest(Quests.DEVIOUS_MINDS)!!.updateVarps(p)
            assertEquals(DeviousMinds.STARTED, getVarbit(p, DeviousMinds.VARBIT))
            assertEquals(0, getVarbit(p, DeviousMinds.VARBIT_MONK))
            stage(p, DeviousMinds.COMPLETE)
            p.questRepository.getQuest(Quests.DEVIOUS_MINDS)!!.updateVarps(p)
            assertEquals(DeviousMinds.VARBIT_COMPLETE, getVarbit(p, DeviousMinds.VARBIT))
            assertEquals(1, getVarbit(p, DeviousMinds.VARBIT_MONK))
            assertEquals(0, getVarbit(p, DeviousMinds.VARBIT_ALTAR))
        }
    }
}
