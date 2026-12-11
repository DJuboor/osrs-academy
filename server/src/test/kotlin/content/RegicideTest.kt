package content

import TestUtils
import content.data.Quests
import content.quest.regicide.*
import core.api.finishQuest
import core.api.getScenery
import core.api.getVarp
import core.api.isQuestComplete
import core.api.setAttribute
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Regicide: the stage changes the forest's objects make, the bomb's assembly, the catapult, Arandar's gate and the reward. */
class RegicideTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(Regicide())
            RegicideListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.REGICIDE), stage)
    /** Clicks [option] on the object at [loc] from the tile beside it. */
    private fun click(p: Player, scenery: Int, loc: Location, option: String) {
        p.location = Location(loc.x - 1, loc.y, loc.z)
        InteractionListeners.run(scenery, IntType.SCENERY, option, p, getScenery(loc) ?: Scenery(scenery, loc))
        TestUtils.advanceTicks(6, false)
    }
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        p.location = Location(loc.x - 1, loc.y, loc.z)
        InteractionListeners.run(Item(item), getScenery(loc) ?: Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(6, false)
    }
    private fun useWith(p: Player, used: Int, with: Int) {
        InteractionListeners.run(p.inventory.getItem(Item(used)), p.inventory.getItem(Item(with)), IntType.ITEM, p)
    }

    @Test
    fun the_tracks_lead_into_impassable_woodland_once_the_tracker_sends_you_west() {
        TestUtils.getMockPlayer("reg-tracks").use { p ->
            stage(p, Regicide.MET_IORWERTH)
            click(p, RegicideListeners.TRACKS, Location(2240, 3150, 0), "follow")
            assertEquals(Regicide.MET_IORWERTH, Regicide.stage(p))   // not yet: the tracker hasn't asked
            stage(p, Regicide.TRACKER_HELPING)
            click(p, RegicideListeners.TRACKS, Location(2240, 3150, 0), "follow")
            assertEquals(Regicide.FOUND_TRACKS, Regicide.stage(p))
        }
    }

    @Test
    fun the_bomb_comes_together_from_its_four_ingredients_and_a_fuse() {
        // Given a barrel of naphtha, sulphur, quicklime, a pot, a pestle and a strip of cloth
        TestUtils.getMockPlayer("reg-bomb").use { p ->
            stage(p, Regicide.HAVE_BOOK)
            p.inventory.add(Item(Items.BARREL_OF_NAPHTHA_3221), Item(Items.SULPHUR_3209), Item(Items.QUICKLIME_3213), Item(Items.EMPTY_POT_1931),
                Item(Items.PESTLE_AND_MORTAR_233), Item(Items.STRIP_OF_CLOTH_3224))
            // When each is ground and added, in the quicklime-first order
            useWith(p, Items.PESTLE_AND_MORTAR_233, Items.SULPHUR_3209)
            useWith(p, Items.PESTLE_AND_MORTAR_233, Items.QUICKLIME_3213)
            assertEquals(1, p.inventory.getAmount(Items.GROUND_SULPHUR_3215))
            assertEquals(1, p.inventory.getAmount(Items.POT_OF_QUICKLIME_3214))
            useWith(p, Items.POT_OF_QUICKLIME_3214, Items.BARREL_OF_NAPHTHA_3221)
            assertEquals(1, p.inventory.getAmount(Items.NAPHTHA_MIX_3223))
            assertEquals(1, p.inventory.getAmount(Items.EMPTY_POT_1931))   // the pot comes back
            useWith(p, Items.GROUND_SULPHUR_3215, Items.NAPHTHA_MIX_3223)
            assertEquals(1, p.inventory.getAmount(Items.BARREL_BOMB_3218))
            useWith(p, Items.STRIP_OF_CLOTH_3224, Items.BARREL_BOMB_3218)
            // Then one fused barrel bomb
            assertEquals(1, p.inventory.getAmount(Items.BARREL_BOMB_3219))
            assertEquals(0, p.inventory.getAmount(Items.BARREL_BOMB_3218) + p.inventory.getAmount(Items.STRIP_OF_CLOTH_3224))
        }
    }

    @Test
    fun the_catapult_fires_once_the_guard_is_fed_and_the_camp_burns() {
        TestUtils.getMockPlayer("reg-catapult").use { p ->
            stage(p, Regicide.BOMB_PLAN)
            p.inventory.add(Item(Items.BARREL_BOMB_3219), Item(Items.TINDERBOX_590))
            val catapult = Location(2185, 3183, 0)
            // The guard is still watching: nothing happens
            useOn(p, Items.BARREL_BOMB_3219, 3976, catapult)
            assertEquals(1, p.inventory.getAmount(Items.BARREL_BOMB_3219))
            assertEquals(Regicide.BOMB_PLAN, Regicide.stage(p))
            // Fed, he looks away; the bomb flies and Tyras dies
            setAttribute(p, Regicide.ATTR_GUARD_FED, true)
            useOn(p, Items.BARREL_BOMB_3219, 3976, catapult)
            TestUtils.advanceTicks(20)
            assertEquals(0, p.inventory.getAmount(Items.BARREL_BOMB_3219))
            assertEquals(Regicide.TYRAS_DEAD, Regicide.stage(p))
        }
    }

    @Test
    fun arandars_gate_opens_only_with_iorwerths_leave() {
        TestUtils.getMockPlayer("reg-gate").use { p ->
            stage(p, Regicide.TYRAS_DEAD)
            val gate = Location(2384, 3334, 0)
            p.location = Location(2385, 3333, 0)
            InteractionListeners.run(3945, IntType.SCENERY, "enter", p, getScenery(gate) ?: Scenery(3945, gate))
            TestUtils.advanceTicks(6, false)
            assertEquals(3333, p.location.y)
            stage(p, Regicide.HAVE_LETTER)
            InteractionListeners.run(3945, IntType.SCENERY, "enter", p, getScenery(gate) ?: Scenery(3945, gate))
            TestUtils.advanceTicks(6, false)
            assertEquals(3335, p.location.y)
        }
    }

    @Test
    fun king_lathas_pays_three_points_the_coins_the_agility_and_the_config_says_complete() {
        TestUtils.getMockPlayer("reg-done").use { p ->
            stage(p, Regicide.LETTER_READ)
            val points = p.questRepository.points
            val xp = p.skills.getExperience(Skills.AGILITY)
            finishQuest(p, Quests.REGICIDE)
            assertTrue(isQuestComplete(p, Quests.REGICIDE))
            assertEquals(points + 3, p.questRepository.points)
            assertEquals(15000, p.inventory.getAmount(Items.COINS_995))
            assertTrue(p.skills.getExperience(Skills.AGILITY) >= xp + 13750.0)
            assertEquals(Regicide.VARP_COMPLETE, getVarp(p, Regicide.VARP))
        }
    }
}
