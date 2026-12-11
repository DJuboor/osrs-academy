package content

import TestUtils
import content.minigame.tbwcleanup.SaftaMachete
import content.minigame.tbwcleanup.TbwCleanup
import content.minigame.tbwcleanup.TbwCleanup.Refusal
import content.minigame.tbwcleanup.TbwCleanup.Villager
import content.minigame.tbwcleanup.TbwJungle
import core.api.setAttribute
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Tai Bwo Wannai Cleanup: favour, the villagers' trading sticks, My Arm's gate, the jungle's numbers, Safta Doc. */
class TbwCleanupTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    private fun worker(p: Player) {
        setAttribute(p, TbwCleanup.ATTR_STARTED, true)
        setAttribute(p, TbwCleanup.ATTR_FENCE, true)
    }

    /** Leaving the hardwood grove walked a player onto the door's own tile, which the inside test missed, so
     *  the doors asked the entry fee of someone leaving. Leaving never charges. */
    @Test
    fun the_grove_doors_let_you_out_from_their_own_tile_without_the_fee() {
        content.minigame.tbwcleanup.TbwVillagers().defineListeners()
        val door = core.game.world.map.RegionManager.getObject(core.game.world.map.Location(2817, 3084, 0))!!
        assertEquals(0, door.rotation, "the doors' wall is on the west edge of their tile: the tile is the grove's")
        TestUtils.getMockPlayer("tbw-grove").use { p ->
            p.location = core.game.world.map.Location(2817, 3084, 0)
            p.inventory.add(Item(Items.TRADING_STICKS_6306, 100), Item(Items.TEAK_LOGS_6333))
            core.game.interaction.InteractionListeners.get(door.id, core.game.interaction.IntType.SCENERY.ordinal, "open")!!.invoke(p, door)
            assertNull(p.dialogueInterpreter.dialogue, "no fee dialogue for someone leaving with logs")
            assertEquals(100, p.inventory.getAmount(Items.TRADING_STICKS_6306))
        }
    }

    @Test
    fun favour_counts_only_after_murcaily_explains_and_stops_at_100() {
        TestUtils.getMockPlayer("tbw-favour").use { p ->
            TbwCleanup.award(p, 30)
            assertEquals(0, TbwCleanup.favour(p))
            setAttribute(p, TbwCleanup.ATTR_STARTED, true)
            TbwCleanup.award(p, 3)
            assertEquals(3, TbwCleanup.favour(p))
            TbwCleanup.award(p, 5000)
            assertEquals(TbwCleanup.MAX_FAVOUR, TbwCleanup.favour(p))
        }
    }

    @Test
    fun murcaily_pays_first_ten_sticks_a_percent_then_waits() {
        TestUtils.getMockPlayer("tbw-sticks").use { p ->
            worker(p)
            setAttribute(p, TbwCleanup.ATTR_FAVOUR, 250)
            assertEquals(Refusal.MURCAILY_FIRST, TbwCleanup.refusal(p, Villager.GABOOTY))
            assertNull(TbwCleanup.refusal(p, Villager.MURCAILY))
            assertEquals(100, TbwCleanup.claim(p, Villager.MURCAILY))
            assertEquals(100, p.inventory.getAmount(Items.TRADING_STICKS_6306))
            assertEquals(150, TbwCleanup.favour(p))
            assertEquals(Refusal.ALREADY_PAID, TbwCleanup.refusal(p, Villager.MURCAILY))
            assertNull(TbwCleanup.refusal(p, Villager.GABOOTY))
            assertEquals(100, TbwCleanup.claim(p, Villager.GABOOTY))
            assertEquals(50, TbwCleanup.favour(p))
        }
    }

    @Test
    fun nobody_pays_before_the_fence_is_mended() {
        TestUtils.getMockPlayer("tbw-nofence").use { p ->
            setAttribute(p, TbwCleanup.ATTR_STARTED, true)
            setAttribute(p, TbwCleanup.ATTR_FAVOUR, 500)
            assertEquals(Refusal.NO_FENCE, TbwCleanup.refusal(p, Villager.MURCAILY))
            assertEquals(0, TbwCleanup.claim(p, Villager.MURCAILY))
        }
    }

    @Test
    fun my_arm_reads_the_favour_earned() {
        TestUtils.getMockPlayer("tbw-myarm-new").use { p ->
            assertEquals(0, TbwCleanup.myArmFavour(p))
            setAttribute(p, TbwCleanup.ATTR_STARTED, true)
            setAttribute(p, TbwCleanup.ATTR_FAVOUR, 700)
            assertEquals(70, TbwCleanup.myArmFavour(p))
            TbwCleanup.myArmSpend(p, 60)
            assertEquals(10, TbwCleanup.myArmFavour(p))
        }
    }

    @Test
    fun hacking_cycle_shortens_with_level_and_success_follows_the_chart() {
        assertEquals(16, TbwJungle.cycleLength(10))
        assertEquals(15, TbwJungle.cycleLength(20))
        assertEquals(8, TbwJungle.cycleLength(90))
        assertEquals(8, TbwJungle.cycleLength(99))
        assertTrue((1..200).all { TbwJungle.success(99, 255, 255) })
        assertFalse((1..200).any { TbwJungle.success(1, -1, -1) })
    }

    @Test
    fun safta_doc_makes_an_opal_machete_from_mixed_gems_a_tuber_and_sticks() {
        TestUtils.getMockPlayer("tbw-safta").use { p ->
            p.inventory.add(Item(Items.OPAL_1609, 1), Item(Items.UNCUT_OPAL_1625, 2), Item(Items.GOUT_TUBER_6311), Item(Items.TRADING_STICKS_6306, 299))
            assertEquals("sticks", SaftaMachete.missing(p, SaftaMachete.OPAL))
            p.inventory.add(Item(Items.TRADING_STICKS_6306, 1))
            assertNull(SaftaMachete.missing(p, SaftaMachete.OPAL))
            SaftaMachete.make(p, SaftaMachete.OPAL)
            assertEquals(1, p.inventory.getAmount(Items.OPAL_MACHETE_6313))
            assertEquals(0, p.inventory.getAmount(Items.TRADING_STICKS_6306))
            assertEquals(0, p.inventory.getAmount(Items.GOUT_TUBER_6311))
            assertEquals(0, p.inventory.getAmount(Items.OPAL_1609) + p.inventory.getAmount(Items.UNCUT_OPAL_1625))
        }
    }
}
