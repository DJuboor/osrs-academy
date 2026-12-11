package content

import TestUtils
import content.data.Quests
import content.quest.watchtower.GoradBehavior
import content.quest.watchtower.Watchtower
import content.quest.watchtower.WatchtowerListeners
import core.api.getVarbit
import core.api.getVarp
import core.api.isQuestComplete
import core.api.setAttribute
import core.api.setVarbit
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

/** Watchtower: the stage changes its objects and items make, the potion's order, the shamans, the pillars and the rewards. */
class WatchtowerTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(Watchtower())
            WatchtowerListeners().defineListeners()
            content.skill.herblore.PotionMixingListener().defineListeners() // jangerberries on a guam potion arrives through the mixer
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.WATCHTOWER), stage)
    private fun click(p: Player, scenery: Int, option: String, loc: Location) {
        InteractionListeners.run(scenery, IntType.SCENERY, option, p, Scenery(scenery, loc))
        TestUtils.advanceTicks(6, false)
    }
    private fun use(p: Player, a: Int, b: Int) {
        InteractionListeners.run(Item(a), Item(b), IntType.ITEM, p)
        TestUtils.advanceTicks(2, false)
    }

    @Test
    fun the_wizard_starts_the_quest_at_its_first_config_value() {
        TestUtils.getMockPlayer("wt-start").use { p ->
            startQuest(p, Quests.WATCHTOWER)
            assertEquals(Watchtower.STARTED, Watchtower.stage(p))
            assertEquals(Watchtower.STARTED, getVarp(p, Watchtower.VARP))
        }
    }

    @Test
    fun the_fingernail_bush_gives_fingernails_once_and_only_while_looking_for_evidence() {
        TestUtils.getMockPlayer("wt-bush").use { p ->
            val bush = Location(2544, 3134, 0)
            p.location = Location(2544, 3133, 0)
            click(p, SceneryObj.BUSH_2799, "search", bush)
            assertEquals(0, p.inventory.getAmount(Items.FINGERNAILS_2384))
            stage(p, Watchtower.STARTED)
            click(p, SceneryObj.BUSH_2799, "search", bush)
            click(p, SceneryObj.BUSH_2799, "search", bush)
            assertEquals(1, p.inventory.getAmount(Items.FINGERNAILS_2384))
        }
    }

    @Test
    fun ogs_key_opens_tobans_chest_and_gorad_loses_a_tooth_to_someone_grew_sent() {
        TestUtils.getMockPlayer("wt-ogres").use { p ->
            stage(p, Watchtower.GIVEN_FINGERNAILS)
            p.location = Location(2575, 3030, 0)
            click(p, SceneryObj.CHEST_2790, "open", Location(2575, 3031, 0))
            assertEquals(0, p.inventory.getAmount(Items.TOBANS_GOLD_2393))
            p.inventory.add(Item(Items.TOBANS_KEY_2378))
            click(p, SceneryObj.CHEST_2790, "open", Location(2575, 3031, 0))
            assertEquals(1, p.inventory.getAmount(Items.TOBANS_GOLD_2393))
            assertEquals(0, p.inventory.getAmount(Items.TOBANS_KEY_2378))

            GoradBehavior().onDeathFinished(NPC(NPCs.GORAD_856), p)
            assertEquals(0, p.inventory.getAmount(Items.OGRE_TOOTH_2377))
            setAttribute(p, Watchtower.ATTR_GREW, 1)
            GoradBehavior().onDeathFinished(NPC(NPCs.GORAD_856), p)
            GoradBehavior().onDeathFinished(NPC(NPCs.GORAD_856), p)
            assertEquals(1, p.inventory.getAmount(Items.OGRE_TOOTH_2377))
        }
    }

    @Test
    fun the_skavid_caves_need_the_map_and_a_light() {
        TestUtils.getMockPlayer("wt-caves").use { p ->
            stage(p, Watchtower.SOLVED_RIDDLE)
            val outside = Location(2553, 3034, 0)
            p.location = outside
            click(p, SceneryObj.CAVE_ENTRANCE_2809, "enter", Location(2553, 3033, 0))
            assertEquals(outside, p.location)
            p.inventory.add(Item(Items.SKAVID_MAP_2376))
            click(p, SceneryObj.CAVE_ENTRANCE_2809, "enter", Location(2553, 3033, 0))
            assertEquals(outside, p.location)
            p.inventory.add(Item(Items.LIT_CANDLE_33))
            click(p, SceneryObj.CAVE_ENTRANCE_2809, "enter", Location(2553, 3033, 0))
            assertEquals(Location(2504, 9441, 0), p.location)
        }
    }

    @Test
    fun the_potion_is_guam_then_jangerberries_then_ground_bat_bones_once_the_wizard_has_told_it() {
        TestUtils.getMockPlayer("wt-potion").use { p ->
            p.skills.setStaticLevel(Skills.HERBLORE, 14)
            p.skills.setLevel(Skills.HERBLORE, 14)
            stage(p, Watchtower.FED_NIGHTSHADE)
            p.inventory.add(Item(Items.GUAM_POTIONUNF_91), Item(Items.JANGERBERRIES_247), Item(Items.GROUND_BAT_BONES_2391))
            use(p, Items.JANGERBERRIES_247, Items.GUAM_POTIONUNF_91)
            assertEquals(1, p.inventory.getAmount(Items.GUAM_POTIONUNF_91))
            stage(p, Watchtower.LEARNED_POTION)
            use(p, Items.JANGERBERRIES_247, Items.GUAM_POTIONUNF_91)
            assertEquals(1, p.inventory.getAmount(Watchtower.GUAM_JANGER_VIAL))
            use(p, Items.GROUND_BAT_BONES_2391, Watchtower.GUAM_JANGER_VIAL)
            assertEquals(1, p.inventory.getAmount(Watchtower.OGRE_POTION))
        }
    }

    @Test
    fun the_sixth_shaman_dissolved_drops_a_crystal_and_the_rock_gives_the_last() {
        TestUtils.getMockPlayer("wt-shamans").use { p ->
            p.skills.setStaticLevel(Skills.MAGIC, 14)
            p.skills.setStaticLevel(Skills.MINING, 40)
            stage(p, Watchtower.MADE_POTION)
            p.inventory.add(Item(Items.MAGIC_OGRE_POTION_2395), Item(Items.BRONZE_PICKAXE_1265))
            p.location = Location(2590, 9448, 0)
            click(p, SceneryObj.ROCK_OF_DALGROTH_2816, "mine", Location(2590, 9449, 0))
            assertEquals(0, p.inventory.getAmount(Watchtower.CRYSTAL_ROCK))
            for (i in 0..4) WatchtowerListeners.dissolveShaman(p, i)
            WatchtowerListeners.dissolveShaman(p, 4)
            assertEquals(5, Watchtower.shamansKilled(p))
            assertEquals(0, p.inventory.getAmount(Watchtower.CRYSTAL_SHAMAN))
            WatchtowerListeners.dissolveShaman(p, 5)
            assertEquals(6, Watchtower.shamansKilled(p))
            assertEquals(1, p.inventory.getAmount(Watchtower.CRYSTAL_SHAMAN))
            assertEquals(0, p.inventory.getAmount(Items.MAGIC_OGRE_POTION_2395))
            click(p, SceneryObj.ROCK_OF_DALGROTH_2816, "mine", Location(2590, 9449, 0))
            assertEquals(1, p.inventory.getAmount(Watchtower.CRYSTAL_ROCK))
        }
    }

    @Test
    fun the_lever_starts_the_shield_and_pays_four_points_magic_xp_coins_and_the_scroll() {
        TestUtils.getMockPlayer("wt-done").use { p ->
            stage(p, Watchtower.FOUND_ALL_CRYSTALS)
            val points = p.questRepository.points
            val xp = p.skills.getExperience(Skills.MAGIC)
            // Given two crystals on their pillars and one missing
            setVarbit(p, 3128, 1)
            setVarbit(p, 3129, 1)
            p.inventory.add(Item(Watchtower.CRYSTAL_SHAMAN))
            WatchtowerListeners.pullLever(p)
            assertFalse(isQuestComplete(p, Quests.WATCHTOWER))
            // When the last is in hand and the lever is pulled
            p.inventory.add(Item(Watchtower.CRYSTAL_ROCK))
            WatchtowerListeners.pullLever(p)
            assertTrue(isQuestComplete(p, Quests.WATCHTOWER))
            assertEquals(points + 4, p.questRepository.points)
            assertTrue(p.skills.getExperience(Skills.MAGIC) >= xp + 15250.0)
            assertEquals(5000, p.inventory.getAmount(Items.COINS_995))
            assertEquals(1, p.inventory.getAmount(Items.SPELL_SCROLL_2396))
            assertEquals(0, p.inventory.getAmount(Watchtower.CRYSTAL_ROCK))
            assertEquals(2, getVarbit(p, 3130))
            assertEquals(Watchtower.VARP_COMPLETE, getVarp(p, Watchtower.VARP))
            // Reading the scroll moves the config on
            InteractionListeners.run(Items.SPELL_SCROLL_2396, IntType.ITEM, "read", p, p.inventory.getItem(Item(Items.SPELL_SCROLL_2396)))
            assertEquals(Watchtower.VARP_READ_SCROLL, getVarp(p, Watchtower.VARP))
        }
    }
}
