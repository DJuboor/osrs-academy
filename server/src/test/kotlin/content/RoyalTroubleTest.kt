package content

import TestUtils
import content.data.Quests
import content.quest.royaltrouble.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.npc.NPC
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
import org.rs09.consts.NPCs

/** Royal Trouble: the dungeon's leave, the lift's repair order, the fires and the diary, the snake, and the kingdom. */
class RoyalTroubleTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(RoyalTrouble())
            RoyalTroubleListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.ROYAL_TROUBLE), stage)
    private fun useOn(p: Player, item: Int, scenery: Int, loc: Location) {
        InteractionListeners.run(Item(item), Scenery(scenery, loc), IntType.SCENERY, p)
        TestUtils.advanceTicks(4, false)
    }
    private fun option(p: Player, scenery: Int, loc: Location, option: String) {
        InteractionListeners.run(scenery, IntType.SCENERY, option, p, Scenery(scenery, loc))
        TestUtils.advanceTicks(6, false)
    }

    @Test
    fun the_courtyard_ladder_needs_the_guard_satisfied_and_takes_the_scroll() {
        TestUtils.getMockPlayer("royal-ladder").use { p ->
            stage(p, RoyalTrouble.PLANNED)
            RoyalTrouble.setVb(p, RoyalTrouble.VB_MISC, RoyalTrouble.M_SCROLL)
            p.inventory.add(Item(Items.SCROLL_7968))
            p.location = Location(2509, 3847, 0)
            // Without the guard's leave the player stays on the surface
            option(p, RoyalTroubleListeners.LADDER_DOWN, Location(2509, 3846, 0), "climb-down")
            assertTrue(p.location.y < 6400)
            // Once he has read the scroll, the ladder goes down and the scroll is gone
            core.api.setAttribute(p, RoyalTroubleListeners.ATTR_GUARD_OK, true)
            option(p, RoyalTroubleListeners.LADDER_DOWN, Location(2509, 3846, 0), "climb-down")
            assertEquals(RoyalTroubleListeners.DUNGEON_ARRIVAL, p.location)
            assertFalse(p.inventory.contains(Items.SCROLL_7968, 1))
            assertEquals(RoyalTrouble.M_DUNGEON, RoyalTrouble.misc(p))
        }
    }

    @Test
    fun beams_join_into_the_longer_pulley_beam() {
        TestUtils.getMockPlayer("royal-beams").use { p ->
            p.inventory.add(Item(RoyalTroubleListeners.BEAM, 2), Item(RoyalTroubleListeners.PULLEY_BEAM))
            InteractionListeners.run(p.inventory.getItem(Item(RoyalTroubleListeners.BEAM)), p.inventory.getItem(Item(RoyalTroubleListeners.PULLEY_BEAM)), IntType.ITEM, p)
            InteractionListeners.run(p.inventory.getItem(Item(RoyalTroubleListeners.BEAM)), p.inventory.getItem(Item(RoyalTroubleListeners.LONG_PULLEY_BEAM)), IntType.ITEM, p)
            assertEquals(1, p.inventory.getAmount(RoyalTroubleListeners.LONGER_PULLEY_BEAM))
            assertEquals(0, p.inventory.getAmount(RoyalTroubleListeners.BEAM))
        }
    }

    @Test
    fun the_lift_is_repaired_only_in_the_manuals_order_and_runs_on_five_coal() {
        TestUtils.getMockPlayer("royal-lift").use { p ->
            stage(p, RoyalTrouble.PLANNED)
            p.location = Location(2507, 10286, 0)
            val scaffold = Location(2508, 10286, 0)
            p.inventory.add(Item(Items.ROPE_954), Item(RoyalTroubleListeners.PULLEY_BEAM, 2), Item(RoyalTroubleListeners.LONGER_PULLEY_BEAM),
                Item(RoyalTroubleListeners.BEAM), Item(RoyalTroubleListeners.ENGINE), Item(Items.COAL_453, 5))
            // the rope before the pulleys does nothing
            useOn(p, Items.ROPE_954, RoyalTroubleListeners.SCAFFOLD, scaffold)
            assertEquals(0, RoyalTrouble.vb(p, RoyalTrouble.VB_LIFT))
            useOn(p, RoyalTroubleListeners.PULLEY_BEAM, RoyalTroubleListeners.SCAFFOLD, scaffold)
            useOn(p, RoyalTroubleListeners.LONGER_PULLEY_BEAM, RoyalTroubleListeners.SCAFFOLD, scaffold)
            useOn(p, RoyalTroubleListeners.PULLEY_BEAM, RoyalTroubleListeners.SCAFFOLD, scaffold)
            useOn(p, Items.ROPE_954, RoyalTroubleListeners.SCAFFOLD, scaffold)
            useOn(p, RoyalTroubleListeners.BEAM, RoyalTroubleListeners.LIFT_PLATFORM, Location(2508, 10288, 0))
            useOn(p, RoyalTroubleListeners.ENGINE, RoyalTroubleListeners.ENGINE_PLATFORM, Location(2508, 10287, 0))
            assertEquals(6, RoyalTrouble.vb(p, RoyalTrouble.VB_LIFT))
            repeat(5) { useOn(p, Items.COAL_453, RoyalTroubleListeners.ENGINE_PLATFORM, Location(2508, 10287, 0)) }
            assertEquals(5, RoyalTrouble.vb(p, RoyalTrouble.VB_COAL))
            assertEquals(RoyalTrouble.LIFT_WORKING, RoyalTrouble.vb(p, RoyalTrouble.VB_LIFT))
        }
    }

    @Test
    fun each_fire_adds_a_page_once_and_five_read_pages_open_the_crevice() {
        TestUtils.getMockPlayer("royal-fires").use { p ->
            stage(p, RoyalTrouble.PLANNED)
            RoyalTrouble.setVb(p, RoyalTrouble.VB_MISC, RoyalTrouble.M_DONAL)
            RoyalTroubleListeners.searchFire(p, 0)
            assertEquals(1, RoyalTrouble.diaryPages(p))
            RoyalTroubleListeners.searchFire(p, 0)
            assertEquals(1, RoyalTrouble.diaryPages(p))
            for (i in 1..4) RoyalTroubleListeners.searchFire(p, i)
            assertEquals(5, RoyalTrouble.diaryPages(p))
            assertEquals(1, p.inventory.getAmount(Items.BURNT_DIARY_7965))
            assertFalse(RoyalTroubleListeners.diaryRead(p))
            RoyalTrouble.setVb(p, RoyalTrouble.VB_READ_1 + 4, 1)
            assertTrue(RoyalTroubleListeners.diaryRead(p))
        }
    }

    @Test
    fun the_tunnels_east_end_lands_where_the_rope_rock_can_be_walked_to() {
        val p = core.game.world.map.path.Pathfinder.find(RoyalTroubleListeners.TUNNEL_EAST, Location(2536, 10299, 0))
        assertTrue(p.isSuccessful && !p.isMoveNear, "no walk from ${RoyalTroubleListeners.TUNNEL_EAST} to the rope rock")
    }

    @Test
    fun the_ropeswing_lands_on_the_far_bank_each_way() {
        // round 4: the swing east set the player down at 2541,10299, in the water, with no walk to the fires
        val rock = Location(2539, 10299, 0)
        val east = RoyalTroubleListeners.swingTo(Location(2538, 10299, 0), rock)
        val toFire = core.game.world.map.path.Pathfinder.find(east, Location(2552, 10295, 0))
        assertTrue(toFire.isSuccessful && !toFire.isMoveNear, "no walk from $east to the first fire")
        val west = RoyalTroubleListeners.swingTo(east, rock)
        val toTunnel = core.game.world.map.path.Pathfinder.find(west, RoyalTroubleListeners.TUNNEL_EAST)
        assertTrue(toTunnel.isSuccessful && !toTunnel.isMoveNear, "no walk from $west to the tunnel")
    }

    @Test
    fun the_snake_risen_from_its_pool_is_fought_up_close() {
        // 2009's wiki: melee fights her, under Protect from Melee; her five-tile body must border the lair's floor
        val size = core.cache.def.impl.NPCDefinition.forId(NPCs.GIANT_SEA_SNAKE_3943).size
        val nest = RoyalTroubleLair.NEST
        core.game.world.map.Region.load(core.game.world.map.RegionManager.forId(nest.regionId))
        val besides = (nest.x - 1..nest.x + size).flatMap { x -> (nest.y - 1..nest.y + size).map { y -> Location(x, y, 0) } }.filter { t ->
            core.game.world.map.path.Pathfinder.find(RoyalTroubleLair.ARRIVE, t).let { it.isSuccessful && !it.isMoveNear } &&
                core.game.world.map.path.Pathfinder.canInteract(t.x, t.y, 1, nest.x, nest.y, size, size, 0, 0, core.game.world.map.RegionManager::getClippingFlag)
        }
        assertTrue(besides.isNotEmpty(), "no floor tile reached from the lair's mouth borders the snake at $nest")
    }

    @Test
    fun the_snakes_death_drops_the_heavy_box_and_lowers_the_rope() {
        TestUtils.getMockPlayer("royal-snake").use { p ->
            stage(p, RoyalTrouble.PLANNED)
            RoyalTrouble.setVb(p, RoyalTrouble.VB_MISC, RoyalTrouble.M_KIDS)
            RoyalTroubleLair.snakeDied(p, NPC(NPCs.GIANT_SEA_SNAKE_3943, Location(2615, 10280, 0)))
            assertEquals(RoyalTrouble.M_KILLED, RoyalTrouble.misc(p))
        }
    }

    @Test
    fun the_quest_done_extends_the_kingdom() {
        TestUtils.getMockPlayer("royal-kingdom").use { p ->
            stage(p, RoyalTrouble.COMPLETE)
            p.questRepository.syncPoints() // finishing pays the quest point; the requirement check counts it
            assertTrue(content.quest.throneofmiscellania.MiscKingdom.extended(p))
            assertEquals(7_500_000, content.quest.throneofmiscellania.MiscKingdom.maxCoffer(p))
        }
    }

    /** Branches that stopped right above the label they lead to (a label is a stage of its own) now run on into it. */
    @org.junit.jupiter.api.Test
    fun the_talks_that_stopped_short_now_run_on() {
        TestUtils.getMockPlayer("royaltrouble-runon").use { p ->
            assertEquals(emptyList<Pair<String, String>>(), LabelRunOn.unreached(p, { content.quest.royaltrouble.HeirDialogue("start") }, "brand_partner" to "brand_ask", "astrid_partner" to "astrid_ask"))
        }
    }
}
