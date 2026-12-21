package tests

import TestUtils
import content.item.RunePackPlugin
import core.cache.def.impl.ItemDefinition
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShopPacksTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun buyingHerblorePacksCountsStockInPacksAndDeliversNotesEvenWithNoFreeSlots() {
        TestUtils.getMockPlayer("packnotes").use { p ->
            for (pack in listOf(16676, 16677)) {
                val shop = TestUtils.getMockShop("Herblore", false, false, Item(pack, 8))
                val stock = shop.getContainer(p)
                p.setAttribute("shop-cont", stock)
                val note = ItemDefinition.forId(RunePackPlugin.contents(pack)).noteId
                p.inventory.clear()
                p.inventory.add(Item(995, 100000), Item(note, 1), Item(2347, 26))
                assertEquals(0, p.inventory.freeSlots())
                assertTrue(shop.buy(p, 0, 3) is core.game.shops.Shop.TransactionStatus.Success)
                assertEquals(301, p.inventory.getAmount(note))
                assertEquals(5, stock[0].amount)
                assertEquals(0, p.inventory.getAmount(pack))
                assertTrue(p.inventory.getAmount(995) < 100000)
            }
        }
    }

    @Test fun packsOpenInFullBackpacks() {
        TestUtils.getMockPlayer("packshop").use { p ->
            for ((offset, id) in listOf(556, 555, 557, 554, 558, 562, 227, 221).withIndex()) {
                val pack = 16670 + offset
                val def = ItemDefinition.forId(pack)
                assertTrue(def.name.endsWith(" pack"), def.name)
                assertFalse(def.isStackable)
                p.inventory.clear()
                p.inventory.add(Item(pack, 2), Item(2347, 26))
                assertEquals(0, p.inventory.freeSlots())
                RunePackPlugin.open(p, pack, true)
                assertEquals(0, p.inventory.getAmount(pack))
                assertEquals(200, p.inventory.getAmount(if (offset < 6) id else ItemDefinition.forId(id).noteId))
            }
            assertEquals(-1, RunePackPlugin.contents(14740))
        }
    }

    @Test fun overflowingStackKeepsBothPacks() {
        TestUtils.getMockPlayer("packmax").use { p ->
            p.inventory.add(Item(16670, 2), Item(556, Int.MAX_VALUE - 100))
            RunePackPlugin.open(p, 16670, true)
            assertEquals(2, p.inventory.getAmount(16670))
            RunePackPlugin.open(p, 16670, false)
            assertEquals(1, p.inventory.getAmount(16670))
            assertEquals(Int.MAX_VALUE, p.inventory.getAmount(556))
        }
    }
}
