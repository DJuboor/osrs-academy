package content

import TestUtils
import content.data.Quests
import content.quest.thegiantdwarf.ConsortiumMeetingCutscene
import content.quest.thegiantdwarf.MinitaskGiver
import content.quest.thegiantdwarf.TheGiantDwarf
import content.quest.thegiantdwarf.TheGiantDwarfListeners
import content.quest.thegiantdwarf.TradeTasks
import core.api.finishQuest
import core.api.getAttribute
import core.api.getVarbit
import core.api.isQuestComplete
import core.api.setAttribute
import core.api.setVarbit
import core.api.startQuest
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

/** The Giant Dwarf: the statue's varbits, the spinning machine, the axe's hilt, the companies' orders and the rewards. */
class TheGiantDwarfTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            if (QuestRepository.getQuests()[Quests.THE_GIANT_DWARF] == null) QuestRepository.register(TheGiantDwarf())
            TheGiantDwarfListeners().defineListeners()
        }
    }

    private fun stage(p: Player, stage: Int) {
        p.questRepository.setStageNonmonotonic(p.questRepository.getQuest(Quests.THE_GIANT_DWARF), stage)
        TheGiantDwarf.sync(p)
    }
    private fun skilled(p: Player) {
        for (s in intArrayOf(Skills.CRAFTING, Skills.FIREMAKING, Skills.MAGIC, Skills.THIEVING)) p.skills.setStaticLevel(s, 40)
    }
    /** The use-with handler, run as it is when the player has walked to the machine (the walk itself is the engine's). */
    private fun useOnMachine(p: Player, item: Int) {
        InteractionListeners.get(item, TheGiantDwarfListeners.SPINNING_MACHINE, IntType.SCENERY.ordinal)!!
            .invoke(p, Item(item), Scenery(TheGiantDwarfListeners.SPINNING_MACHINE, Location(2885, 10188, 0)))
        TestUtils.advanceTicks(2, false)
    }

    @Test
    fun the_boat_ride_starts_the_quest_at_its_varbit_value_and_breaks_the_statue() {
        TestUtils.getMockPlayer("gd-start").use { p ->
            assertFalse(startQuest(p, Quests.THE_GIANT_DWARF))
            skilled(p)
            assertTrue(startQuest(p, Quests.THE_GIANT_DWARF))
            assertEquals(TheGiantDwarf.ARRESTED, TheGiantDwarf.stage(p))
            assertEquals(TheGiantDwarf.ARRESTED, getVarbit(p, TheGiantDwarf.VARBIT))
            assertEquals(1, getVarbit(p, TheGiantDwarf.VB_STATUE_GONE))
            assertEquals(TheGiantDwarf.NO_COMPANY, getVarbit(p, TheGiantDwarf.VB_STATUE_HEAD))
        }
    }

    @Test
    fun coal_and_logs_then_a_tinderbox_start_the_spinning_machine() {
        TestUtils.getMockPlayer("gd-machine").use { p ->
            skilled(p)
            stage(p, TheGiantDwarf.GATHER)
            setAttribute(p, TheGiantDwarf.ATTR_CLOTHES, 3)
            p.inventory.add(Item(TheGiantDwarf.COAL), Item(1511), Item(TheGiantDwarf.TINDERBOX))
            useOnMachine(p, TheGiantDwarf.TINDERBOX)
            assertEquals(3, getAttribute(p, TheGiantDwarf.ATTR_CLOTHES, 0))
            useOnMachine(p, TheGiantDwarf.COAL)
            assertEquals(4, getAttribute(p, TheGiantDwarf.ATTR_CLOTHES, 0))
            assertEquals(0, p.inventory.getAmount(1511))
            useOnMachine(p, TheGiantDwarf.TINDERBOX)
            assertEquals(5, getAttribute(p, TheGiantDwarf.ATTR_CLOTHES, 0))
        }
    }

    @Test
    fun three_sapphires_set_the_hilt_of_the_rusty_axe() {
        TestUtils.getMockPlayer("gd-axe").use { p ->
            skilled(p)
            p.inventory.add(Item(TheGiantDwarf.AXE_RUSTY), Item(TheGiantDwarf.SAPPHIRE, 3))
            InteractionListeners.run(Item(TheGiantDwarf.SAPPHIRE), Item(TheGiantDwarf.AXE_RUSTY), IntType.ITEM, p)
            TestUtils.advanceTicks(2, false)
            assertEquals(1, p.inventory.getAmount(TheGiantDwarf.AXE_SAPPHIRES))
            assertEquals(0, p.inventory.getAmount(TheGiantDwarf.SAPPHIRE))
        }
    }

    @Test
    fun five_orders_for_a_secretary_and_two_for_the_director_earn_a_place_in_the_company() {
        TestUtils.getMockPlayer("gd-tasks").use { p ->
            val company = TheGiantDwarf.Company.BLUE_OPAL
            for (director in listOf(false, false, false, false, false, true, true)) {
                TradeTasks.offer(p, company, director)
                TradeTasks.accept(p, company, director)
                assertTrue(TradeTasks.hasTask(p))
                assertEquals(director, TradeTasks.fromDirector(p))
                assertFalse(TradeTasks.deliver(p))
                p.inventory.add(Item(getAttribute(p, TheGiantDwarf.ATTR_TASK_ITEM, 0), 5))
                assertTrue(TradeTasks.deliver(p))
                p.inventory.clear()
            }
            assertEquals(TheGiantDwarf.SECRETARY_TASKS, getAttribute(p, TheGiantDwarf.ATTR_SEC_TASKS, 0))
            assertEquals(TheGiantDwarf.DIRECTOR_TASKS, getAttribute(p, TheGiantDwarf.ATTR_DIR_TASKS, 0))
            TradeTasks.join(p, company)
            assertEquals(company, TheGiantDwarf.company(p))
        }
    }

    @Test
    fun a_delivered_order_pays_coins_or_experience_and_every_company_has_a_director_at_the_meeting() {
        TestUtils.getMockPlayer("gd-pay").use { p ->
            val company = TheGiantDwarf.Company.WHITE_CHISEL
            TradeTasks.offer(p, company, false)
            assertEquals(null, TradeTasks.orderItems(p))
            TradeTasks.accept(p, company, false)
            // quest_helper's hook names the order in hand as the step's items
            val order = TradeTasks.orderItems(p)!!.single()
            assertEquals(getAttribute(p, TheGiantDwarf.ATTR_TASK_ITEM, 0), order["id"])
            assertEquals(getAttribute(p, TheGiantDwarf.ATTR_TASK_AMOUNT, 0), order["count"])
            p.inventory.add(Item(getAttribute(p, TheGiantDwarf.ATTR_TASK_ITEM, 0), 5))
            assertTrue(TradeTasks.deliver(p))
            assertTrue(p.inventory.getAmount(TheGiantDwarf.COINS) in 200..600 || p.skills.getExperience(Skills.MINING) >= 500.0)
            assertEquals(7, TheGiantDwarf.Company.values().map { ConsortiumMeetingCutscene.director(it) }.toSet().size)
        }
    }

    @Test
    fun a_shopkeepers_minitask_is_not_a_company_order_and_dropping_it_clears_it() {
        TestUtils.getMockPlayer("gd-mini").use { p ->
            val giver = MinitaskGiver.of(2161)!!
            assertEquals(Skills.CRAFTING, giver.skill)
            setAttribute(p, TheGiantDwarf.ATTR_TASK_ITEM, giver.goods[0])
            setAttribute(p, TradeTasks.ATTR_TASK_NPC, giver.npc)
            assertFalse(TradeTasks.hasTask(p))
            TradeTasks.drop(p)
            assertEquals(0, getAttribute(p, TheGiantDwarf.ATTR_TASK_ITEM, 0))
            assertEquals(0, getAttribute(p, TradeTasks.ATTR_TASK_NPC, 0))
        }
    }

    @Test
    fun finishing_gives_the_2009_rewards_and_the_statue_the_directors_head() {
        TestUtils.getMockPlayer("gd-finish").use { p ->
            skilled(p)
            stage(p, TheGiantDwarf.MEETING)
            setVarbit(p, TheGiantDwarf.VB_COMPANY, TheGiantDwarf.Company.SILVER_COG.id, true)
            val points = p.questRepository.points
            finishQuest(p, Quests.THE_GIANT_DWARF)
            TheGiantDwarf.sync(p)
            assertTrue(isQuestComplete(p, Quests.THE_GIANT_DWARF))
            assertEquals(points + 2, p.questRepository.points)
            assertEquals(TheGiantDwarf.VARBIT_COMPLETE, getVarbit(p, TheGiantDwarf.VARBIT))
            assertEquals(0, getVarbit(p, TheGiantDwarf.VB_STATUE_GONE))
            assertEquals(TheGiantDwarf.Company.SILVER_COG.id, getVarbit(p, TheGiantDwarf.VB_STATUE_HEAD))
            assertTrue(p.skills.getExperience(Skills.MINING) >= 2500.0)
        }
    }
}
