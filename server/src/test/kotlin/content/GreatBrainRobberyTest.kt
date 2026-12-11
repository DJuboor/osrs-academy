package content

import TestUtils
import content.data.Quests
import content.quest.greatbrainrobbery.*
import content.quest.greatbrainrobbery.GreatBrainRobbery.Companion as Q
import core.api.getVarp
import core.api.isQuestComplete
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Great Brain Robbery: stage numbering against varp 980, the crate, the doctor's tools and the door. */
class GreatBrainRobberyTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(GreatBrainRobbery())
            QuestRepository.register(content.quest.creatureoffenkenstrain.CreatureOfFenkenstrain())
            GreatBrainRobberyListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_GREAT_BRAIN_ROBBERY), stage)

    @Test
    fun every_stage_sends_its_own_config_value_and_complete_is_130() {
        TestUtils.getMockPlayer("gbr-config").use { p ->
            for (s in intArrayOf(Q.STARTED, Q.SPIED, Q.GET_BOOK, Q.GASSED, Q.WARDED, Q.FETCH_FENK, Q.FENK_ARRIVED, Q.GET_TOOLS,
                    Q.DOOR_BLOWN, Q.OPERATED, Q.CONFRONT, Q.BARRELCHEST_DEAD)) {
                stage(p, s)
                p.questRepository.getQuest(Quests.THE_GREAT_BRAIN_ROBBERY).updateVarps(p)
                assertEquals(s * 2, getVarp(p, Q.VARP))
                // the journal draws at every stage without throwing
                p.questRepository.getQuest(Quests.THE_GREAT_BRAIN_ROBBERY).drawJournal(p, s)
            }
            assertEquals(130, Q.configValue(Q.COMPLETE))
        }
    }

    @Test
    fun the_gas_covers_the_island_from_the_prayer_until_the_end() {
        TestUtils.getMockPlayer("gbr-gas").use { p ->
            stage(p, Q.GET_BOOK); assertFalse(Q.gassed(p))
            stage(p, Q.GASSED); assertTrue(Q.gassed(p))
            stage(p, Q.BARRELCHEST_DEAD); assertTrue(Q.gassed(p))
        }
    }

    @Test
    fun broken_steps_need_a_hammer_ten_nails_and_four_planks() {
        TestUtils.getMockPlayer("gbr-steps").use { p ->
            stage(p, Q.STARTED)
            p.location = Location(3828, 9254, 1)
            InteractionListeners.run(GreatBrainRobberyListeners.BROKEN_STEPS, IntType.SCENERY, "repair", p, Scenery(GreatBrainRobberyListeners.BROKEN_STEPS, Location(3829, 9254, 1)))
            TestUtils.advanceTicks(2, false)
            assertEquals(0, Q.vb(p, Q.VB_STEPS))
            p.inventory.add(Item(Items.HAMMER_2347), Item(Items.PLANK_960, 4), Item(Items.RUNE_NAILS_4824, 30))
            InteractionListeners.run(GreatBrainRobberyListeners.BROKEN_STEPS, IntType.SCENERY, "repair", p, Scenery(GreatBrainRobberyListeners.BROKEN_STEPS, Location(3829, 9254, 1)))
            TestUtils.advanceTicks(60, false)
            assertEquals(1, Q.vb(p, Q.VB_STEPS))
            assertEquals(0, p.inventory.getAmount(Items.PLANK_960))
        }
    }

    @Test
    fun ten_wooden_cats_fill_the_crate() {
        TestUtils.getMockPlayer("gbr-cats").use { p ->
            stage(p, Q.FETCH_FENK)
            Q.setVb(p, Q.VB_FENK, 3)
            Q.setVb(p, Q.VB_CRATE, 3)
            p.location = GreatBrainRobberyListeners.CRATE_TILE.transform(-1, 0, 0) // beside the crate: the option walks to it first
            p.inventory.add(Item(BrainItems.WOODEN_CAT, 4))
            InteractionListeners.run(GreatBrainRobberyListeners.CRATE_FILL, IntType.SCENERY, "fill", p, Scenery(GreatBrainRobberyListeners.CRATE_FILL, GreatBrainRobberyListeners.CRATE_TILE))
            TestUtils.advanceTicks(4, false)
            assertEquals(4, Q.vb(p, Q.VB_CATS))
            assertEquals(3, Q.vb(p, Q.VB_CRATE))
            p.inventory.add(Item(BrainItems.WOODEN_CAT, 6))
            InteractionListeners.run(GreatBrainRobberyListeners.CRATE_FILL, IntType.SCENERY, "fill", p, Scenery(GreatBrainRobberyListeners.CRATE_FILL, GreatBrainRobberyListeners.CRATE_TILE))
            TestUtils.advanceTicks(4, false)
            assertEquals(4, Q.vb(p, Q.VB_CRATE))
        }
    }

    @Test
    fun wooden_cats_come_to_the_bench_once_rufus_asks_for_cats() {
        TestUtils.getMockPlayer("gbr-bench").use { p ->
            stage(p, Q.FETCH_FENK)
            assertFalse(BrainItems.canMakeCats(p))
            Q.setVb(p, Q.VB_FENK, 3)
            assertTrue(BrainItems.canMakeCats(p))
            p.skills.setStaticLevel(Skills.CRAFTING, 16)
            p.skills.setLevel(Skills.CRAFTING, 16)
            p.inventory.add(Item(Items.PLANK_960), Item(Items.BEAR_FUR_948))
            BrainItems.makeWoodenCat(p)
            assertEquals(1, p.inventory.getAmount(BrainItems.WOODEN_CAT))
        }
    }

    @Test
    fun sorebones_drop_only_what_the_doctor_still_needs() {
        TestUtils.getMockPlayer("gbr-tools").use { p ->
            stage(p, Q.DOOR_BLOWN)
            assertEquals(BrainItems.CRANIAL_CLAMP, BrainItems.toolDrop(p)!!.id)
            p.inventory.add(Item(BrainItems.CRANIAL_CLAMP))
            assertEquals(BrainItems.BRAIN_TONGS, BrainItems.toolDrop(p)!!.id)
            p.inventory.add(Item(BrainItems.BRAIN_TONGS))
            assertEquals(Item(BrainItems.BELL_JAR, 3).amount, BrainItems.toolDrop(p)!!.amount)
            p.inventory.add(Item(BrainItems.BELL_JAR, 3))
            assertEquals(30, BrainItems.toolDrop(p)!!.amount)
            p.inventory.add(Item(BrainItems.SKULL_STAPLE, 30))
            assertNull(BrainItems.toolDrop(p))
            p.inventory.add(Item(Items.HAMMER_2347))
            BrainItems.giveHammer(p); BrainItems.giveOne(p, BrainItems.CRANIAL_CLAMP, Q.VB_CLAMP)
            BrainItems.giveOne(p, BrainItems.BRAIN_TONGS, Q.VB_TONGS); BrainItems.giveJars(p); BrainItems.giveStaples(p)
            assertTrue(BrainItems.allGiven(p))
        }
    }

    @Test
    fun the_keg_fuse_and_tinderbox_blow_the_barred_door() {
        TestUtils.getMockPlayer("gbr-door").use { p ->
            stage(p, Q.GET_TOOLS)
            Q.setVb(p, Q.VB_BARREL, 1)
            p.location = GreatBrainRobberyListeners.OUTSIDE_DOOR
            p.inventory.add(Item(BrainItems.KEG), Item(BrainItems.FUSE), Item(Items.TINDERBOX_590))
            InteractionListeners.run(Item(BrainItems.KEG), Scenery(GreatBrainRobberyListeners.DOOR_BARRED, GreatBrainRobberyListeners.DOOR), IntType.SCENERY, p)
            TestUtils.advanceTicks(4, false)
            assertEquals(2, Q.vb(p, Q.VB_BARREL))
            InteractionListeners.run(Item(BrainItems.FUSE), Scenery(GreatBrainRobberyListeners.DOOR_KEG, GreatBrainRobberyListeners.DOOR), IntType.SCENERY, p)
            TestUtils.advanceTicks(4, false)
            assertEquals(3, Q.vb(p, Q.VB_BARREL))
            InteractionListeners.run(Item(Items.TINDERBOX_590), Scenery(22483, Location(3803, 2844, 0)), IntType.SCENERY, p)
            TestUtils.advanceTicks(15, false)
            assertEquals(5, Q.vb(p, Q.VB_BARREL))
            assertEquals(Q.DOOR_BLOWN, Q.stage(p))
        }
    }

    @Test
    fun the_reward_is_the_2009_one() {
        TestUtils.getMockPlayer("gbr-finish").use { p ->
            stage(p, Q.BARRELCHEST_DEAD)
            val prayer = p.skills.getExperience(Skills.PRAYER)
            core.api.finishQuest(p, Quests.THE_GREAT_BRAIN_ROBBERY)
            assertTrue(isQuestComplete(p, Quests.THE_GREAT_BRAIN_ROBBERY))
            assertTrue(p.skills.getExperience(Skills.PRAYER) > prayer)
            assertEquals(1, p.inventory.getAmount(BrainItems.BLESSED_LAMP))
            assertEquals(130, getVarp(p, Q.VARP))
        }
    }
}
