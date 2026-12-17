package content

import TestUtils
import content.data.Quests
import content.quest.spiritofsummer.SpiritFarm
import content.quest.spiritofsummer.SpiritOfSummer
import content.quest.spiritofsummer.SpiritOfSummerListeners
import content.quest.spiritofsummer.SpiritRealm
import core.api.finishQuest
import core.api.getVarbit
import core.api.inInventory
import core.api.startQuest
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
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

/** Spirit of Summer: its start, the wishes granted in the real world, the real altar, the gesture table, the rewards. */
class SpiritOfSummerTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(SpiritOfSummer())
            SpiritOfSummerListeners().defineListeners()
        }
    }

    private fun stage(p: Player, s: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.SPIRIT_OF_SUMMER), s)
    /** The use-with handler, run as it is when the player has walked to the scenery (the walk itself is the engine's). */
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        InteractionListeners.get(item, scenery, IntType.SCENERY.ordinal)!!.invoke(p, Item(item), Scenery(scenery, loc))
    }

    @Test
    fun the_quest_starts_at_its_varbits_first_value() {
        TestUtils.getMockPlayer("sos-start").use { p ->
            p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_RESTLESS_GHOST), 100)
            for ((skill, level) in mapOf(Skills.CONSTRUCTION to 40, Skills.FARMING to 26, Skills.PRAYER to 35, Skills.SUMMONING to 19)) p.skills.setStaticLevel(skill, level)
            startQuest(p, Quests.SPIRIT_OF_SUMMER)
            assertEquals(SpiritOfSummer.FOLLOW, SpiritOfSummer.stage(p))
            assertEquals(SpiritOfSummer.FOLLOW, getVarbit(p, SpiritOfSummer.VARBIT))
        }
    }

    @Test
    fun a_bucket_empties_the_real_barrel_and_fills_the_realms() {
        TestUtils.getMockPlayer("sos-barrel").use { p ->
            stage(p, SpiritOfSummer.FREED)
            p.location = SpiritRealm.REAL_VILLAGE_ARRIVE
            p.inventory.add(Item(Items.BUCKET_1925))
            useOn(p, Items.BUCKET_1925, 37827, Location.create(2988, 3688, 0))
            assertEquals(1, getVarbit(p, SpiritOfSummer.VB_BARREL))
            assertTrue(inInventory(p, Items.BUCKET_OF_WATER_1929))
        }
    }

    @Test
    fun the_wardrobe_takes_a_hammer_two_planks_and_four_nails() {
        TestUtils.getMockPlayer("sos-wardrobe").use { p ->
            stage(p, SpiritOfSummer.FED)
            p.location = SpiritRealm.REAL_VILLAGE_ARRIVE
            p.skills.setStaticLevel(Skills.CONSTRUCTION, 40)
            p.inventory.add(Item(Items.HAMMER_2347), Item(Items.PLANK_960, 2))
            useOn(p, Items.PLANK_960, 37838, Location.create(2974, 3692, 0))
            assertEquals(0, getVarbit(p, SpiritOfSummer.VB_WARDROBE))
            p.inventory.add(Item(Items.STEEL_NAILS_1539, 4))
            useOn(p, Items.PLANK_960, 37838, Location.create(2974, 3692, 0))
            assertEquals(1, getVarbit(p, SpiritOfSummer.VB_WARDROBE))
            assertFalse(inInventory(p, Items.PLANK_960))
            assertFalse(inInventory(p, Items.STEEL_NAILS_1539))
        }
    }

    @Test
    fun bones_on_the_real_altar_crumble_to_ashes() {
        TestUtils.getMockPlayer("sos-altar").use { p ->
            stage(p, SpiritOfSummer.HELPING)
            p.inventory.add(Item(Items.BONES_526))
            useOn(p, Items.BONES_526, 37901, Location.create(2842, 4315, 0))
            assertFalse(inInventory(p, Items.BONES_526))
            assertTrue(inInventory(p, Items.ASHES_592))
        }
    }

    @Test
    fun every_gesture_has_an_answer_and_none_answers_itself() {
        assertEquals(7, SpiritFarm.ANSWERS.size)
        for ((gesture, answers) in SpiritFarm.ANSWERS) {
            assertTrue(answers.isNotEmpty())
            assertFalse(gesture in answers)
            assertFalse(Emotes.THINK in answers)
        }
    }

    @Test
    fun the_goth_leprechaun_waits_for_the_quest_on_a_new_account_and_the_rewards_are_paid() {
        TestUtils.getMockPlayer("sos-finish").use { p ->
            assertFalse(SpiritOfSummer.gothOpen(p))
            stage(p, SpiritOfSummer.ELDERS_GONE)
            finishQuest(p, Quests.SPIRIT_OF_SUMMER)
            assertTrue(SpiritOfSummer.gothOpen(p))
            assertEquals(SpiritOfSummer.VARBIT_COMPLETE, getVarbit(p, SpiritOfSummer.VARBIT))
            assertEquals(1, getVarbit(p, SpiritOfSummer.VB_PORTALS))
            assertTrue(p.skills.getExperience(Skills.CONSTRUCTION) >= 7500.0)
        }
    }

    @Test
    fun the_farms_people_are_there_when_the_screen_fades_back_in() {
        TestUtils.getMockPlayer("sos-farm").use { p ->
            stage(p, SpiritOfSummer.RINGS)
            SpiritFarm.enter(p)
            TestUtils.advanceTicks(10, false)
            val farm = SpiritFarm.current(p)
            assertTrue(farm != null && SpiritFarm.inside(p), "in the farm")
            assertTrue(farm!!.girl!!.isActive && farm.erik!!.isActive && farm.rings.all { it.isActive }, "its people")
            SpiritFarm.leave(p)
        }
    }
}
