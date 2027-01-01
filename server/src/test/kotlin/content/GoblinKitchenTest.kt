package content

import TestUtils
import content.data.Quests
import content.quest.recipefordisaster.CauldronCutscene
import content.quest.recipefordisaster.GoblinGenerals
import content.quest.recipefordisaster.Guest
import content.quest.recipefordisaster.RfdGoblinListeners
import core.api.getVarbit
import core.api.getCutscene
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Mudknuckles' kitchen blows up: the scene, the burnt room, the hole in the village's roof and his odd ingredients. */
class GoblinKitchenTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            RfdGoblinListeners().defineListeners()
        }
    }

    private fun has(p: Player, id: Int) = p.inventory.getAmount(id)
    private fun at(stage: Int, p: Player) {
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.RECIPE_FOR_DISASTER), 30)
        p.setAttribute("rfd:goblins", stage)
    }
    private fun ladder(p: Player, at: Location, option: String) {
        val ladder = RegionManager.getObject(at)!!
        p.location = at.transform(0, -1, 0)
        InteractionListeners.run(ladder.id, IntType.SCENERY, option, p, ladder)
        TestUtils.advanceTicks(4, false)
    }

    @Test fun the_scene_plays_through_and_leaves_the_player_in_the_burnt_kitchen() {
        for (charcoal in GoblinGenerals.CHARCOAL) TestUtils.getMockPlayer("kitchen").use { p ->
            at(GoblinGenerals.CHARCOAL_ASKED, p)
            p.location = Location(2979, 9909, 0)
            p.inventory.add(Item(charcoal))
            GoblinGenerals.explode(p)
            assertEquals(0, has(p, charcoal))
            assertEquals(GoblinGenerals.EXPLODED, Guest.GOBLINS.stage(p), "saved before the scene, so a logout can't lose it")
            assertTrue(p.getCutscene() is CauldronCutscene)
            val roof = ArrayList<Int>(); val cauldron = LinkedHashSet<Int>()
            var ticks = 0
            while (p.getCutscene() != null && ticks++ < 250) {
                TestUtils.advanceTicks(1, false)
                roof.add(getVarbit(p, GoblinGenerals.ROOF_VARBIT))
                (p.getCutscene())?.let { c -> c.getObject(36, 54)?.let { cauldron.add(it.id) } }
            }
            assertNull(p.getCutscene(), "the scene ended")
            assertEquals(listOf(12400, 12401, 12402), cauldron.filter { it in 12400..12402 })
            assertEquals(listOf(0, 1, 2), roof.distinct())
            assertEquals(GoblinGenerals.CHARRED_ARRIVE, p.location)
        }
    }

    @Test fun logging_out_of_the_scene_keeps_the_progress() {
        TestUtils.getMockPlayer("kitchenout").use { p ->
            at(GoblinGenerals.CHARCOAL_ASKED, p)
            p.location = Location(2979, 9909, 0)
            p.inventory.add(Item(Items.CHARCOAL_973))
            GoblinGenerals.explode(p)
            TestUtils.advanceTicks(30, false)
            p.logoutListeners["cutscene"]!!.invoke(p)
            assertEquals(GoblinGenerals.CHARRED_ARRIVE, p.location)
            assertEquals(GoblinGenerals.EXPLODED, Guest.GOBLINS.stage(p))
        }
    }

    @Test fun the_ladders_lead_to_the_kitchen_as_the_player_left_it() {
        TestUtils.getMockPlayer("ladders").use { p ->
            at(GoblinGenerals.CHARCOAL_ASKED, p)
            ladder(p, GoblinGenerals.LADDER_DOWN, "climb-down")
            assertEquals(GoblinGenerals.CELLAR_ARRIVE, p.location)
            at(GoblinGenerals.EXPLODED, p)
            ladder(p, GoblinGenerals.LADDER_DOWN, "climb-down")
            assertEquals(GoblinGenerals.CHARRED_ARRIVE, p.location)
            ladder(p, GoblinGenerals.CHARRED_LADDER_UP, "climb-up")
            assertEquals(GoblinGenerals.LADDER_DOWN.transform(0, -1, 0), p.location)
            for (spot in listOf(GoblinGenerals.CHARRED_ARRIVE, GoblinGenerals.CHARRED_COOK, GoblinGenerals.CELLAR_ARRIVE))
                assertTrue(RegionManager.isTeleportPermitted(spot) && RegionManager.getClippingFlag(spot) and 0x12c0100 == 0, "$spot is free")
        }
    }

    @Test fun the_roof_follows_each_players_own_progress() {
        TestUtils.getMockPlayer("roof").use { p ->
            at(GoblinGenerals.CHARCOAL_ASKED, p); GoblinGenerals.sync(p)
            assertEquals(0, getVarbit(p, GoblinGenerals.ROOF_VARBIT))
            at(GoblinGenerals.EXPLODED, p)
            p.location = GoblinGenerals.CELLAR_ARRIVE   // logged out in the clean kitchen, before there was a burnt one
            GoblinGenerals.sync(p); TestUtils.advanceTicks(3, false)
            assertEquals(GoblinGenerals.ROOF_HOLE, getVarbit(p, GoblinGenerals.ROOF_VARBIT))
            assertEquals(GoblinGenerals.CHARRED_ARRIVE, p.location)
            at(100, p); GoblinGenerals.sync(p)
            assertEquals(GoblinGenerals.ROOF_HOLE, getVarbit(p, GoblinGenerals.ROOF_VARBIT), "the hole stays")
        }
    }

    private fun mix(p: Player, used: Int, with: Int) {
        p.inventory.clear(); p.inventory.add(Item(used)); p.inventory.add(Item(with))
        InteractionListeners.run(p.inventory.getItem(Item(used)), p.inventory.getItem(Item(with)), IntType.ITEM, p)
        TestUtils.advanceTicks(2, false)
    }

    @Test fun every_ingredient_of_the_original_works() {
        TestUtils.getMockPlayer("slop").use { p ->
            for (dye in listOf(Items.BLUE_DYE_1767, Items.GREEN_DYE_1771, Items.PURPLE_DYE_1773)) {
                mix(p, dye, Items.ORANGE_SLICES_2112)
                assertEquals(listOf(1, 0, 0, 0), listOf(Items.DYED_ORANGE_7514, dye, Items.ORANGE_SLICES_2112, Items.VIAL_229).map { has(p, it) })
            }
            for (dye in listOf(Items.RED_DYE_1763, Items.YELLOW_DYE_1765, Items.ORANGE_DYE_1769)) {
                mix(p, dye, Items.ORANGE_SLICES_2112)
                assertEquals(listOf(0, 1, 1), listOf(Items.DYED_ORANGE_7514, dye, Items.ORANGE_SLICES_2112).map { has(p, it) })
            }
            for (spice in listOf(Items.SPICE_2007, Items.GNOME_SPICE_2169)) {
                mix(p, spice, Items.FISHING_BAIT_313)
                assertEquals(listOf(1, 1, 0), listOf(Items.SPICY_MAGGOTS_7513, spice, Items.FISHING_BAIT_313).map { has(p, it) })
            }
            for ((water, empty) in listOf(1929 to 1925, 1937 to 1935, 1921 to 1923)) {
                mix(p, water, Items.BREAD_2309)
                assertEquals(listOf(1, 1, 0, 0), listOf(Items.SOGGY_BREAD_7512, empty, water, Items.BREAD_2309).map { has(p, it) })
            }
        }
    }
}
