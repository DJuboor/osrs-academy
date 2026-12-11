package core.game

import TestUtils
import core.game.container.Container
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** A container adds all of an item or none of it, and says which (not what fitted, saying true). */
class ContainerAddTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun moreThanFitsAddsNothingAndSaysSo() {
        val c = Container(3)
        assertFalse(c.add(Item(Items.LOBSTER_379, 5)), "five lobsters in three slots")
        assertEquals(0, c.getAmount(Items.LOBSTER_379))
        c.add(Item(Items.COINS_995, Int.MAX_VALUE - 10))
        assertFalse(c.add(Item(Items.COINS_995, 20)), "a stack past the most a stack holds")
        assertEquals(Int.MAX_VALUE - 10, c.getAmount(Items.COINS_995))
    }
}
