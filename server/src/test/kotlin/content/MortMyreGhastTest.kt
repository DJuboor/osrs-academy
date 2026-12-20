package content

import TestUtils
import content.area.morytania.MortMyreGhastNPC
import content.quest.naturespirit.NSUtils
import core.api.addItem
import core.api.amountInInventory
import core.game.world.map.Location
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs

class MortMyreGhastTest {
    init {
        TestUtils.preTestSetup()
    }

    private fun ghast(at: Location) = (MortMyreGhastNPC().construct(NPCs.GHAST_1052, at) as MortMyreGhastNPC).also { it.init() }

    @Test
    fun a_ghast_triggered_twice_before_it_shows_takes_one_charge_and_becomes_the_fighting_ghast() {
        TestUtils.getMockPlayer("ghast-twice").use { p ->
            p.location = Location.create(3440, 3370, 0)
            addItem(p, Items.DRUID_POUCH_2958, 3)
            val g = ghast(Location.create(3441, 3370, 0))
            try {
                assertTrue(NSUtils.activatePouch(p, g))
                assertTrue(NSUtils.activatePouch(p, g)) // its own next attack, or the pouch used on it, before it shows
                assertEquals(2, amountInInventory(p, Items.DRUID_POUCH_2958))
                TestUtils.advanceTicks(6, false)
                assertEquals(NPCs.GHAST_1053, g.id)
                assertTrue(NSUtils.activatePouch(p, g)) // a shown ghast is not woken again
                TestUtils.advanceTicks(6, false)
                assertEquals(NPCs.GHAST_1053, g.id)
                assertEquals(2, amountInInventory(p, Items.DRUID_POUCH_2958))
            } finally {
                g.clear()
            }
        }
    }

    @Test
    fun a_walk_that_arrives_after_the_ghast_shows_does_not_rot_food_or_take_a_charge() {
        TestUtils.getMockPlayer("ghast-late").use { p ->
            p.location = Location.create(3440, 3374, 0)
            addItem(p, Items.DRUID_POUCH_2958, 1)
            addItem(p, Items.SHRIMPS_315, 1)
            val g = ghast(Location.create(3441, 3374, 0))
            try {
                g.transform(NPCs.GHAST_1053)
                g.attemptLifeSiphon(p)
                assertEquals(1, amountInInventory(p, Items.DRUID_POUCH_2958))
                assertEquals(1, amountInInventory(p, Items.SHRIMPS_315))
            } finally {
                g.clear()
            }
        }
    }
}
