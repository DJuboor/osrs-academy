package content

import TestUtils
import content.data.EnchantedJewellery
import content.minigame.stealingcreation.StealingCreation
import content.minigame.stealingcreation.StealingCreation.Kind
import content.minigame.stealingcreation.StealingCreationGame
import content.minigame.stealingcreation.StealingCreationKiln
import content.minigame.stealingcreation.StealingCreationShop
import core.api.getAttribute
import core.api.setAttribute
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import content.item.JewelleryOptions
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.Scenery

/** Stealing Creation's windows and the camp's conveniences: the kiln's window, the reward shop, the bank chest, the necklace. */
class StealingCreationUiTest {
    companion object { init { TestUtils.preTestSetup(); content.scenery.BankChestListener().defineListeners() } }

    @Test fun aRequestRequiresRealClayAndADeliveryToTheRightBase() {
        TestUtils.getMockPlayer("sc-ask").use { buyer ->
            TestUtils.getMockPlayer("sc-shape", isBot = true).use { maker ->
                TestUtils.getMockPlayer("sc-other", isBot = true).use { other ->
                    val game = StealingCreationGame(listOf(buyer, maker), listOf(other))
                    buyer.location = game.base.transform(2, 2, 0)
                    assertFalse(game.request(buyer, Kind.BOW))
                    buyer.setAttribute(StealingCreationGame.ATTR, game)
                    assertFalse(game.request(buyer, Kind.CLAY))
                    assertTrue(game.request(buyer, Kind.BOW))
                    assertNull(game.orderFor(maker))
                    val clay = Kind.CLAY.item(1)
                    maker.inventory.add(Item(clay, 2))
                    other.inventory.add(Item(clay, 1))
                    assertNull(game.orderFor(other))
                    assertEquals(Kind.BOW, game.orderFor(maker))
                    assertEquals(0, buyer.inventory.getAmount(Kind.BOW.item(1)))
                    assertEquals(1, StealingCreationKiln.make(maker, game, Kind.BOW))
                    val id = Kind.BOW.item(1)
                    assertFalse(game.withdraw(buyer, id))
                    assertTrue(game.deposit(maker, id) > 0)
                    assertNull(game.orderFor(maker))
                    assertFalse(game.request(buyer, Kind.BOW))
                    assertFalse(game.withdraw(other, id))
                    val score = game.teamScore(StealingCreationGame.Team.BLUE)
                    assertTrue(game.withdraw(buyer, id))
                    assertTrue(game.teamScore(StealingCreationGame.Team.BLUE) < score)
                    assertEquals(1, buyer.inventory.getAmount(id))
                    assertTrue(game.request(buyer, Kind.FOOD))
                    game.ticksLeft -= 3 * core.tools.ticksPerMinute
                    assertNull(game.orderFor(maker))
                }
            }
        }
    }

    @Test
    fun the_kiln_window_makes_1_4_8_or_all_of_an_item_a_click() {
        val p = TestUtils.getMockPlayer("sc-kiln")
        try {
            val game = StealingCreationGame(listOf(p), emptyList())
            p.setAttribute(StealingCreationGame.ATTR, game)
            p.inventory.add(Item(Kind.CLAY.item(1), 20))
            StealingCreationKiln.Window.open(p)
            assertEquals(StealingCreationKiln.Window.IFACE, p.interfaceManager.opened?.id)
            val food = StealingCreationKiln.Window.ITEM + StealingCreationKiln.ITEMS.indexOf(Kind.FOOD)
            // Given each quantity button in turn, When food is clicked, Then that many clay become food
            for ((button, made) in listOf(0 to 1, 1 to 4, 2 to 8, 3 to 7)) {
                StealingCreationKiln.Window.click(p, StealingCreationKiln.Window.QTY + button)
                val before = p.inventory.getAmount(Kind.FOOD.item(1))
                StealingCreationKiln.Window.click(p, food)
                assertEquals(made, p.inventory.getAmount(Kind.FOOD.item(1)) - before, "quantity button $button")
            }
            assertEquals(0, p.inventory.getAmount(Kind.CLAY.item(1)), "All left clay behind")
            assertEquals(20 * StealingCreation.PROCESS_POINTS, game.score(p))
        } finally {
            p.close()
        }
    }

    @Test
    fun the_reward_shop_colours_what_the_points_cover_and_sells_a_reward() {
        val p = TestUtils.getMockPlayer("sc-shop")
        try {
            // the prices as 811 shows them: green when the points cover them, red when not
            assertEquals("<col=00ff00>20<br><col=00ff00>points.", StealingCreationShop.priceText(20, 25))
            assertEquals("<col=ff0000>30<br><col=ff0000>points.", StealingCreationShop.priceText(30, 25))
            assertEquals(StealingCreationShop.COLUMNS.values.toSet(), StealingCreation.SHOP.keys.filter { it in StealingCreationShop.COLUMNS.values }.toSet())
            // Given 25 points, When the morphic tool is selected and purchased, Then it is in the pack for 20
            setAttribute(p, StealingCreation.REWARD_POINTS, 25)
            StealingCreationShop.open(p)
            assertEquals(StealingCreationShop.IFACE, p.interfaceManager.opened?.id)
            StealingCreationShop.click(p, 22)
            StealingCreationShop.click(p, StealingCreationShop.PURCHASE)
            assertEquals(1, p.inventory.getAmount(StealingCreation.PROTO_TOOL))
            assertEquals(5, getAttribute(p, StealingCreation.REWARD_POINTS, 0))
            // and the body armour (30) is now out of reach
            StealingCreationShop.click(p, 23)
            StealingCreationShop.click(p, StealingCreationShop.PURCHASE)
            assertEquals(0, p.inventory.getAmount(Items.SACRED_CLAY_PLATEBODY_14094))
            assertEquals(5, getAttribute(p, StealingCreation.REWARD_POINTS, 0))
        } finally {
            p.close()
        }
    }

    @Test
    fun the_camps_bank_chest_opens_the_bank() {
        val p = TestUtils.getMockPlayer("sc-bank")
        try {
            assertNull(RegionManager.getObject(3138, 3628, 0, Scenery.BANK_DEPOSIT_BOX_39830), "the deposit box is still there")
            val chest = RegionManager.getObject(3138, 3628, 0, Scenery.BANK_CHEST_4483)
            assertNotNull(chest, "no bank chest by the Head mystic")
            p.location = Location.create(3137, 3628, 0)
            p.init()
            assertTrue(InteractionListeners.run(Scenery.BANK_CHEST_4483, IntType.SCENERY, "use", p, chest!!))
            TestUtils.advanceTicks(5, false)
            assertTrue(p.bank.isOpen, "the chest did not open the bank")
        } finally {
            p.close()
        }
    }

    @Test
    fun the_games_necklace_teleports_to_stealing_creation() {
        val p = TestUtils.getMockPlayer("sc-necklace")
        try {
            p.location = Location.create(3222, 3218, 0)
            p.init()
            p.equipment.replace(Item(Items.GAMES_NECKLACE8_3853), core.game.container.impl.EquipmentContainer.SLOT_AMULET)
            val index = JewelleryOptions.index(EnchantedJewellery.GAMES_NECKLACE, "Stealing Creation")
            assertEquals(StealingCreation.CAMP_EXIT, EnchantedJewellery.GAMES_NECKLACE.locations[index])
            JewelleryOptions.teleport(p, p.equipment[core.game.container.impl.EquipmentContainer.SLOT_AMULET]!!, EnchantedJewellery.GAMES_NECKLACE, index)
            TestUtils.advanceTicks(10, false)
            assertEquals(StealingCreation.CAMP_EXIT, p.location)
            assertEquals(Items.GAMES_NECKLACE7_3855, p.equipment[core.game.container.impl.EquipmentContainer.SLOT_AMULET]?.id)
        } finally {
            p.close()
        }
    }
}
