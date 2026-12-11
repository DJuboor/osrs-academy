package content

import TestUtils
import content.data.Quests
import content.quest.inpyreneed.InPyreNeed
import content.quest.inpyreneed.PhoenixLair
import core.ServerStore
import core.api.finishQuest
import core.api.getVarbit
import core.api.isQuestComplete
import core.api.setAttribute
import core.api.startQuest
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/** In Pyre Need's stages on the cache's own varbit, and the Phoenix Lair's once-a-day reward. */
class InPyreNeedTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            QuestRepository.register(InPyreNeed())
        }
    }

    private fun stage(p: Player, stage: Int) = p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.IN_PYRE_NEED), stage)
    private fun level(p: Player, skill: Int, level: Int) { p.skills.setStaticLevel(skill, level); p.skills.setLevel(skill, level) }
    /** A visit with nothing behind it but its bookkeeping: no copy of the map is made. */
    private fun visit(p: Player, mode: PhoenixLair.Mode): PhoenixLair.Run {
        val run = PhoenixLair.Run(Location.create(0, 0, 0), ZoneBorders(0, 0, 128, 64), mode, intArrayOf(0, 1, 2, 3, 4))
        setAttribute(p, PhoenixLair.ATTR_RUN, run)
        return run
    }

    @Test
    fun the_quest_starts_at_one_and_completes_at_thirty_on_its_varbit() {
        TestUtils.getMockPlayer("pyre-stages").use { p ->
            level(p, Skills.FIREMAKING, 55); level(p, Skills.FLETCHING, 53); level(p, Skills.CRAFTING, 52)
            assertTrue(InPyreNeed.meetsLevels(p))
            startQuest(p, Quests.IN_PYRE_NEED)
            assertEquals(InPyreNeed.STARTED, InPyreNeed.stage(p))
            assertEquals(1, getVarbit(p, InPyreNeed.VARBIT))
            // the reborn phoenix gives her quills once, and the priest then ends the quest
            stage(p, InPyreNeed.REBORN)
            PhoenixLair.thank(p)
            PhoenixLair.thank(p)
            assertEquals(InPyreNeed.THANKED, InPyreNeed.stage(p))
            assertEquals(InPyreNeed.QUILLS, p.inventory.getAmount(Items.PHOENIX_QUILL_14616))
            assertFalse(InPyreNeed.canMakePouch(p))
            finishQuest(p, Quests.IN_PYRE_NEED)
            assertTrue(isQuestComplete(p, Quests.IN_PYRE_NEED))
            assertEquals(InPyreNeed.VARBIT_COMPLETE, getVarbit(p, InPyreNeed.VARBIT))
            assertEquals(1, getVarbit(p, InPyreNeed.VARBIT_BRIAN))
            assertTrue(InPyreNeed.canMakePouch(p))
        }
    }

    @Test
    fun twigs_are_fletched_at_53_and_never_leave_the_lair() {
        TestUtils.getMockPlayer("pyre-twigs").use { p ->
            p.inventory.add(Item(Items.CEDAR_TWIGS_14609), Item(Items.MASTIC_TWIGS_14610))
            level(p, Skills.FLETCHING, 52)
            PhoenixLair.fletch(p, Items.CEDAR_TWIGS_14609)
            assertEquals(0, p.inventory.getAmount(Items.CEDAR_WEAVING_RIBBON_14614))
            level(p, Skills.FLETCHING, 53)
            PhoenixLair.fletch(p, Items.CEDAR_TWIGS_14609)
            assertEquals(1, p.inventory.getAmount(Items.CEDAR_WEAVING_RIBBON_14614))
            visit(p, PhoenixLair.Mode.QUEST)
            PhoenixLair.end(p, false)
            assertNull(PhoenixLair.current(p))
            assertEquals(0, p.inventory.getAmount(Items.CEDAR_WEAVING_RIBBON_14614) + p.inventory.getAmount(Items.MASTIC_TWIGS_14610))
        }
    }

    @Test
    fun the_reward_locks_the_lair_until_the_daily_reset() {
        TestUtils.getMockPlayer("pyre-daily").use { p ->
            // Given a player with the Slayer level, who has beaten and burned the phoenix
            level(p, Skills.SLAYER, 50)
            assertNotNull(PhoenixLair.dailyRefusal(p))
            level(p, Skills.SLAYER, 51)
            assertNull(PhoenixLair.dailyRefusal(p))
            val run = visit(p, PhoenixLair.Mode.DAILY)
            assertFalse(PhoenixLair.owedReward(p))
            run.reborn = true
            assertFalse(PhoenixLair.mayAskForEgg(p)) // not the first time
            // When she is asked for the reward, twice
            PhoenixLair.reward(p, false)
            PhoenixLair.reward(p, false)
            // Then it is given once, and the lair is closed until the day turns
            assertEquals(InPyreNeed.QUILLS, p.inventory.getAmount(Items.PHOENIX_QUILL_14616))
            assertEquals(1, PhoenixLair.completions(p))
            assertTrue(PhoenixLair.doneToday(p))
            assertNotNull(PhoenixLair.dailyRefusal(p))
            ServerStore.clearDailyEntries()
            assertNull(PhoenixLair.dailyRefusal(p))
            // and the next victory may ask for an egg
            PhoenixLair.end(p, false)
            visit(p, PhoenixLair.Mode.DAILY).reborn = true
            assertTrue(PhoenixLair.mayAskForEgg(p))
        }
    }

    @Test
    fun one_egg_of_each_kind_and_the_story_once_an_egg_is_found() {
        TestUtils.getMockPlayer("pyre-eggs").use { p ->
            assertFalse(PhoenixLair.mayFindEgg(p)) // no victory yet
            setAttribute(p, PhoenixLair.ATTR_COMPLETIONS, 1)
            assertTrue(PhoenixLair.mayFindEgg(p))
            assertFalse(PhoenixLair.owesStory(p))
            // a cute eggling in the bank and a cracked egg in the pack: both kinds are spoken for
            p.bank.add(Item(Items.PHOENIX_EGGLING_14627))
            assertTrue(PhoenixLair.ownsEggling(p, false))
            assertFalse(PhoenixLair.ownsEggling(p, true))
            assertTrue(PhoenixLair.mayFindEgg(p))
            p.inventory.add(Item(Items.CRACKED_PHOENIX_EGG_14630))
            assertFalse(PhoenixLair.mayFindEgg(p))
            setAttribute(p, PhoenixLair.ATTR_EGG_FOUND, true)
            assertTrue(PhoenixLair.owesStory(p))
            setAttribute(p, PhoenixLair.ATTR_SIMORGH, true)
            assertFalse(PhoenixLair.owesStory(p))
        }
    }

    @Test
    fun a_reborn_stands_on_four_tiles_and_trees_stand_under_the_light() {
        val npc = core.game.node.entity.npc.NPC.create(NPCs.LESSER_REBORN_WARRIOR_8557, Location.create(3466, 5240, 0))
        assertTrue(PhoenixLair.stands(npc, Location.create(3467, 5241, 0)))
        assertFalse(PhoenixLair.stands(npc, Location.create(3468, 5240, 0)))
        assertFalse(PhoenixLair.stands(npc, Location.create(3466, 5240, 1)))
        // the light shafts 41840 of the five caves
        assertEquals(listOf(Location.create(3481, 5241, 0), Location.create(3473, 5209, 0), Location.create(3514, 5205, 0), Location.create(3503, 5236, 0), Location.create(3535, 5242, 0)), PhoenixLair.CAVES.map { it.tree })
        // the familiar's rising burns harder the more hurt she was
        assertEquals(30, content.skill.summoning.PhoenixNPC.riseHit(153, 153))
        assertEquals(50, content.skill.summoning.PhoenixNPC.riseHit(0, 153))
        assertEquals(content.skill.summoning.SummoningPouch.PHOENIX_POUCH, content.skill.summoning.SummoningPouch.forSlot(151))
    }

    @Test
    fun the_helper_names_the_way_on_and_then_the_tree_for_this_runs_order_of_caves() {
        // each cave of the map has its own onward entrance, an Enter 41901 on the map
        val doors = PhoenixLair.ONWARD
        assertTrue(doors.toSet().size == 5 && doors.all { core.game.world.map.RegionManager.getObject(it.x, it.y, 0, org.rs09.consts.Scenery.CAVE_ENTRANCE_41901, -1) != null }, "$doors")
        TestUtils.getMockPlayer("pyre-helper").use { p ->
            assertNull(PhoenixLair.treeMove(p, 1)) // not in the lair
            val run = PhoenixLair.Run(Location.create(6400, 6400, 0), ZoneBorders(6400, 6400, 6528, 6464), PhoenixLair.Mode.QUEST, intArrayOf(3, 0, 4, 1, 2))
            setAttribute(p, PhoenixLair.ATTR_RUN, run)
            val on = PhoenixLair.treeMove(p, 1)!!
            assertEquals(mapOf("option" to "Enter"), on["action"])
            assertEquals(run.local(doors[3]).x, (on["target"] as Map<*, *>)["x"])
            run.cave = 1
            val tree = PhoenixLair.treeMove(p, 1)!!["target"] as Map<*, *>
            assertEquals("Sassafras tree", tree["name"])
            assertEquals(run.local(PhoenixLair.CAVES[0].tree).x, tree["x"])
            run.cave = 2
            assertNull(PhoenixLair.treeMove(p, 1))
        }
    }

    @Test
    fun the_helper_names_the_way_on_to_the_roost_until_the_player_is_in_it() {
        // the weave and light steps happen in the roost: from any cave the way on is that cave's onward entrance
        TestUtils.getMockPlayer("pyre-roost").use { p ->
            assertNull(PhoenixLair.roostMove(p)) // not in the lair
            val run = PhoenixLair.Run(Location.create(6400, 6400, 0), ZoneBorders(6400, 6400, 6528, 6464), PhoenixLair.Mode.QUEST, intArrayOf(3, 0, 4, 1, 2))
            setAttribute(p, PhoenixLair.ATTR_RUN, run)
            run.cave = 4
            val on = PhoenixLair.roostMove(p)!!
            assertEquals(mapOf("option" to "Enter"), on["action"])
            assertEquals(run.local(PhoenixLair.ONWARD[2]).x, (on["target"] as Map<*, *>)["x"])
            run.cave = PhoenixLair.ROOST
            assertNull(PhoenixLair.roostMove(p))
        }
    }

    @Test
    fun deeper_caves_hold_more_of_the_greater_reborn() {
        assertEquals(NPCs.LESSER_REBORN_WARRIOR_8557, PhoenixLair.guardianId(PhoenixLair.Mode.DAILY, 0, 0))
        assertEquals(NPCs.GREATER_REBORN_WARRIOR_8559, PhoenixLair.guardianId(PhoenixLair.Mode.DAILY, 1, 0))
        assertEquals(NPCs.LESSER_REBORN_RANGER_8561, PhoenixLair.guardianId(PhoenixLair.Mode.DAILY, 1, 1))
        assertEquals(NPCs.GREATER_REBORN_MAGE_8567, PhoenixLair.guardianId(PhoenixLair.Mode.DAILY, 4, 2))
        assertEquals(NPCs.LESSER_REBORN_MAGE_8573, PhoenixLair.guardianId(PhoenixLair.Mode.QUEST, 0, 2))
    }
}
