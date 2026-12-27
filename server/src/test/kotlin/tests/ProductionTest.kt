package tests

import TestUtils
import content.item.SmithingPlugin
import content.skill.smithing.BarType
import content.skill.smithing.Bars
import content.skill.smithing.SmithingBuilder
import content.skill.smithing.SmithingPulse
import content.skill.smithing.SmithingType
import content.skill.smithing.Bar
import content.skill.smithing.SmeltingPulse
import core.cache.def.impl.SceneryDefinition
import core.api.getVarp
import core.api.setVarp
import core.game.dialogue.SkillDialogueHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import content.skill.Anvil
import content.skill.MakeX
import content.skill.Menus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** OSRS's Make-X menu (content.skill.MakeX) and anvil (Anvil): the quantity buttons, what a click makes, the menus 530 drew itself. */
class ProductionTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            content.skill.fletching.LogCraftableListeners().defineListeners()
        }
    }

    private val player = TestUtils.getMockPlayer("production")
    private val made = mutableListOf<Pair<Int, Int>>()

    @BeforeEach fun beforeEach() {
        made.clear()
        player.inventory.clear()
        player.pulseManager.clear()
        player.interfaceManager.closeChatbox()
        player.interfaceManager.close()
        setVarp(player, MakeX.VARP_QTY, 0, true)
        setVarp(player, MakeX.VARP_X, 0, true)
    }

    private fun menu(vararg items: Int) = MakeX.Menu(items.map { Item(it) }, all = { 7 + it }, make = { i, n -> made += i to n })

    @Test fun anItemClickMakesTheChosenQuantityAndCloses() {
        MakeX.open(player, menu(Items.ARROW_SHAFT_52, Items.SHORTBOW_U_50))
        assertNotNull(player.interfaceManager.getComponent(MakeX.IFACE), "the button packet finds the menu, so its clicks reach the listener")
        assertEquals(2, getVarp(player, MakeX.VARP_MENU))
        assertEquals(Items.SHORTBOW_U_50 or (1 shl 16), getVarp(player, MakeX.VARP_ITEM + 1))
        assertTrue(MakeX.button(player, MakeX.QTY + 2)) // 10
        assertTrue(MakeX.button(player, MakeX.ITEM + 1))
        assertEquals(listOf(1 to 10), made)
        assertNull(MakeX.menu(player), "the menu closes once something is made")
        assertFalse(MakeX.button(player, MakeX.ITEM), "a closed menu makes nothing")
    }

    @Test fun allAndTheCustomAmount() {
        MakeX.open(player, menu(Items.ARROW_SHAFT_52, Items.SHORTBOW_U_50))
        MakeX.button(player, MakeX.QTY + 5) // All
        assertEquals(MakeX.Quantity.ALL, MakeX.quantity(player))
        MakeX.button(player, MakeX.QTY + 3) // Other, with no custom amount yet: nothing to choose
        assertEquals(MakeX.Quantity.ALL, MakeX.quantity(player))
        MakeX.custom(player, 23)
        assertEquals(MakeX.Quantity.OTHER, MakeX.quantity(player), "entering X chooses Other")
        assertTrue(player.saveVarp[MakeX.VARP_QTY] == true && player.saveVarp[MakeX.VARP_X] == true, "the choice is saved with the player")
        MakeX.button(player, MakeX.ITEM)
        MakeX.open(player, menu(Items.ARROW_SHAFT_52, Items.SHORTBOW_U_50))
        MakeX.button(player, MakeX.QTY + 5)
        MakeX.button(player, MakeX.ITEM + 1)
        assertEquals(listOf(0 to 23, 1 to 8), made, "Other makes the custom amount; All asks the menu")
        assertEquals(5000, MakeX.amountOf("5k"))
        assertEquals(12, MakeX.amountOf(12))
    }

    @Test fun anItemWhoseRecipeIsntMetMakesNothingAndTheMenuStays() {
        player.skills.setStaticLevel(Skills.SMITHING, 35)
        player.inventory.add(Item(Items.MITHRIL_ORE_447), Item(Items.COAL_453, 4))
        Menus.smelting(player)
        val mithril = MakeX.menu(player)!!.items.indexOfFirst { it.id == Items.MITHRIL_BAR_2359 }
        val recipe = MakeX.menu(player)!!.recipes[mithril]!!
        assertEquals("${Skills.SMITHING}:50;${Items.MITHRIL_ORE_447}:1,${Items.COAL_453}:4", recipe.encode(player), "what the client greys it by")
        assertFalse(recipe.met(player), "the ores are there, the level isn't")
        assertTrue(MakeX.button(player, MakeX.ITEM + mithril))
        assertNotNull(MakeX.menu(player), "the menu stays open for the client to show what it needs")
        assertNull(player.pulseManager.current as? SmeltingPulse)
        player.skills.setStaticLevel(Skills.SMITHING, 50)
        assertTrue(recipe.met(player))
    }

    @Test fun threadOnTheToolbeltMeetsALeatherRecipe() {
        player.skills.setStaticLevel(Skills.CRAFTING, 99)
        player.setAttribute("slayer-manager", content.skill.slayer.SlayerManager(player))
        player.inventory.add(Item(Items.RED_DRAGON_LEATHER_2507, 3))
        val body = MakeX.Recipe(Skills.CRAFTING, 77, listOf(Item(Items.RED_DRAGON_LEATHER_2507, 3), Item(Items.THREAD_1734)))
        assertFalse(body.met(player), "no thread")
        content.skill.slayer.GearTiers.setTier(player, content.skill.slayer.Gear.TOOLBELT, 1)
        content.skill.slayer.SlayerRewards.of(player).tools.add(Items.THREAD_1734)
        assertTrue(body.met(player), "the belt's thread counts, as the crafting itself takes it")
        assertEquals("${Skills.CRAFTING}:77;${Items.RED_DRAGON_LEATHER_2507}:3,${Items.THREAD_1734}:1:1", body.encode(player), "the client counts it held")
        content.skill.slayer.SlayerRewards.of(player).tools.remove(Items.THREAD_1734)
        content.skill.slayer.GearTiers.setTier(player, content.skill.slayer.Gear.TOOLBELT, 0)
        player.inventory.clear()
    }

    @Test fun aSkillDialogueOpensAsTheMenu() {
        val handler = object : SkillDialogueHandler(player, SkillDialogue.TWO_OPTION, Item(Items.UNFIRED_POT_1787), Item(Items.UNFIRED_PIE_DISH_1789)) {
            override fun create(amount: Int, index: Int) { made += index to amount }
            override fun getAll(index: Int) = 3
            override fun recipeOf(index: Int) = if (index == 1) MakeX.Recipe(Skills.CRAFTING, 7, listOf(Item(Items.SOFT_CLAY_1761))) else null
        }
        handler.open()
        val m = MakeX.menu(player)!!
        assertEquals(listOf("Pot", "Pie Dish"), m.names.map { it.trim() }, "530's names, without Unfired")
        assertEquals(listOf(null, "${Skills.CRAFTING}:7;${Items.SOFT_CLAY_1761}:1"), m.recipes.map { it?.encode(player) }, "the dialogue's recipes reach the menu")
        MakeX.button(player, MakeX.QTY + 5)
        MakeX.button(player, MakeX.ITEM)
        assertEquals(listOf(0 to 3), made)
    }

    /** Making something on the way somewhere does both, as in OSRS; a new walk click ends the making. */
    @Test fun aWalkGoesOnWhileLogsAreCarvedAndANewClickStopsTheCarving() = TestUtils.getMockPlayer("carver").use { p ->
        val from = core.game.world.map.Location.create(3222, 3218, 0)
        fun walk(x: Int) = core.net.packet.PacketProcessor.enqueue(core.net.packet.`in`.Packet.WorldspaceWalk(p, x, 3218, false))
        fun until(what: String, done: () -> Boolean) { repeat(12) { if (!done()) TestUtils.advanceTicks(1, false) }; assertTrue(done(), "$what: at ${p.location}") }
        p.interfaceManager.openDefaultTabs()
        p.location = from
        repeat(20) { p.inventory.add(Item(Items.LOGS_1511)) }
        walk(3232)
        until("on the way") { p.location != from }
        content.skill.fletching.CraftItemWithLogScript(p, content.skill.fletching.LogCraftInfo.ARROW_SHAFT, 20).invoke()
        TestUtils.advanceTicks(4, false)
        assertTrue(p.inventory.contains(Items.ARROW_SHAFT_52, 15), "carved on the way")
        assertTrue(p.walkingQueue.hasPath(), "and still walking")
        walk(3222)
        TestUtils.advanceTicks(1, false)
        val left = p.inventory.getAmount(Items.LOGS_1511)
        TestUtils.advanceTicks(8, false)
        assertEquals(left, p.inventory.getAmount(Items.LOGS_1511), "a walk click ends it")
    }

    @Test fun aKnifeOnLogsShowsFifteenArrowShafts() {
        player.inventory.add(Item(Items.KNIFE_946), Item(Items.LOGS_1511))
        assertTrue(InteractionListeners.run(player.inventory[0], player.inventory[1], IntType.ITEM, player))
        assertEquals(Items.ARROW_SHAFT_52 or (15 shl 16), getVarp(player, MakeX.VARP_ITEM), "a log's 15 shafts on the card, as OSRS's menu")
        assertEquals(Items.SHORTBOW_U_50 or (1 shl 16), getVarp(player, MakeX.VARP_ITEM + 1))
    }

    /** OSRS's table: 15 shafts and 5 xp more with every wood, 15 levels apart. */
    @Test fun betterLogsCutIntoMoreArrowShafts() {
        val logs = listOf(Items.LOGS_1511, Items.OAK_LOGS_1521, Items.WILLOW_LOGS_1519, Items.MAPLE_LOGS_1517, Items.YEW_LOGS_1515, Items.MAGIC_LOGS_1513)
        logs.forEachIndexed { i, log ->
            TestUtils.getMockPlayer("shafts$i").use { p ->
                val level = maxOf(1, 15 * i)
                p.inventory.add(Item(Items.KNIFE_946), Item(log))
                p.skills.setStaticLevel(Skills.FLETCHING, level); p.skills.setLevel(Skills.FLETCHING, level)
                val xp = p.skills.getExperience(Skills.FLETCHING)
                assertTrue(InteractionListeners.run(p.inventory[0], p.inventory[1], IntType.ITEM, p))
                assertEquals(Items.ARROW_SHAFT_52 or (15 * (i + 1) shl 16), getVarp(p, MakeX.VARP_ITEM), "log $log: shafts first on the menu")
                assertEquals(level, MakeX.menu(p)!!.recipes[0]!!.level, "log $log")
                MakeX.button(p, MakeX.QTY)
                MakeX.button(p, MakeX.ITEM)
                TestUtils.advanceTicks(4, false)
                assertEquals(15 * (i + 1), p.inventory.getAmount(Items.ARROW_SHAFT_52), "log $log")
                assertEquals(5.0 * (i + 1), p.skills.getExperience(Skills.FLETCHING) - xp, 0.01, "log $log")
            }
        }
    }

    @Test fun theFurnaceListsItsBarsAndAllIsWhatTheOresMake() {
        player.skills.setStaticLevel(Skills.SMITHING, 99)
        Menus.smelting(player)
        val m = MakeX.menu(player)!!
        assertFalse(m.items.any { it.id == Items.BLURITE_BAR_9467 }, "Blurite only after The Knight's Sword")
        assertEquals(Items.BRONZE_BAR_2349, m.items[0].id)
        player.inventory.add(Item(Items.COPPER_ORE_436, 3), Item(Items.TIN_ORE_438, 2))
        assertEquals(2, m.all(0))
        MakeX.button(player, MakeX.QTY + 5)
        MakeX.button(player, MakeX.ITEM)
        assertTrue(player.pulseManager.current is SmeltingPulse)
    }

    @Test fun theChurnIsAMenuWhoseRecipesUseTheDairyCarried() {
        player.skills.setStaticLevel(Skills.COOKING, 40)
        player.inventory.add(Item(Items.POT_OF_CREAM_2130, 2))
        Menus.churning(player)
        val m = MakeX.menu(player)!!
        assertEquals(listOf(Items.POT_OF_CREAM_2130, Items.PAT_OF_BUTTER_6697, Items.CHEESE_1985), m.items.map { it.id })
        assertEquals(listOf(false, true, false), m.recipes.map { it!!.met(player) }, "no milk for cream; butter from the cream; cheese needs 48")
        assertEquals(2, m.all(2))
    }

    @Test fun everySmithingTypeHasACell() {
        val cells = SmithingType.values().filter { it != SmithingType.TYPE_OIL_LANTERN }.map { Anvil.cell(it) }
        assertEquals((0 until Anvil.CELLS).toList(), cells.sorted(), "one cell each (the oil lantern shares the bullseye's)")
        val bronze = Anvil.cells(BarType.BRONZE)
        assertEquals(Bars.BRONZE_DAGGER, bronze[0])
        assertEquals(Bars.BRONZE_PLATEBODY, bronze[15])
    }

    @Test fun theAnvilSendsItsCellsAndACellSmithsTheChosenQuantity() {
        player.skills.setStaticLevel(Skills.SMITHING, 5)
        player.inventory.add(Item(Items.BRONZE_BAR_2349, 4), Item(Items.HAMMER_2347))
        SmithingBuilder(Item(Items.BRONZE_BAR_2349)).build(player)
        assertNotNull(player.interfaceManager.getComponent(Anvil.IFACE))
        assertEquals(Items.BRONZE_BAR_2349, getVarp(player, Anvil.VARP))
        assertEquals(Anvil.pack(Items.BRONZE_DAGGER_1205, 1, 1), getVarp(player, Anvil.VARP_CELL))
        val platebody = Anvil.recipe(Bars.BRONZE_PLATEBODY)
        assertEquals("${Skills.SMITHING}:18;${Items.BRONZE_BAR_2349}:5", platebody.encode(player))
        assertFalse(platebody.met(player), "Smithing 5 is too low for a platebody, and four bars aren't five")
        assertTrue(Anvil.button(player, Anvil.CELL + 15))
        assertNull(player.pulseManager.current as? SmithingPulse, "a greyed cell smiths nothing")
        MakeX.choose(player, MakeX.Quantity.ALL)
        assertTrue(Anvil.button(player, Anvil.CELL))
        assertTrue(player.pulseManager.current is SmithingPulse)
        assertEquals(4, Anvil.amount(player, Bars.BRONZE_DAGGER), "All: what the bars make")
        assertFalse(Anvil.button(player, 17), "530's own buttons go on to 530's handler")
    }

    @Test fun anvilsSmithTheBestBarCarriedThatTheLevelAllows() {
        val bars = intArrayOf(Items.BRONZE_BAR_2349, Items.RUNITE_BAR_2363, Items.IRON_BAR_2351, Items.GOLD_BAR_2357)
        assertEquals(Bar.IRON, SmithingPlugin.smithableBar(84, bars), "runite needs 85; gold isn't smithed")
        assertEquals(Bar.RUNITE, SmithingPlugin.smithableBar(85, bars))
        assertNull(SmithingPlugin.smithableBar(99, intArrayOf(Items.GOLD_BAR_2357, Items.HAMMER_2347)), "Nothing interesting happens")
        // and when nothing can be smithed, the anvil says why: the bar's level, or that there is no bar
        assertEquals("You need a smithing level of at least 85 to work runite bars.", SmithingPlugin.whyNotSmithing(intArrayOf(Items.RUNITE_BAR_2363, Items.HAMMER_2347)))
        assertEquals("You have no bars to smith.", SmithingPlugin.whyNotSmithing(intArrayOf(Items.HAMMER_2347)))
        for (id in SmithingPlugin.ANVILS) assertEquals("Smith", SceneryDefinition.forId(id).options[0], "anvil $id")
    }
}
