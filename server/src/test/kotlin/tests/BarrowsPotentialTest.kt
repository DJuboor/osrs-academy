package tests

import TestUtils
import content.item.tier90.Tier90
import content.minigame.barrows.BarrowsActivityPlugin
import content.minigame.barrows.BarrowsPotential
import content.minigame.barrows.RewardChest
import core.ServerConstants
import core.api.getVarp
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.interaction.Option
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** The Barrows chest by OSRS's reward potential, a host's switch (ServerConstants.OSRS_BARROWS_CHEST). */
class BarrowsPotentialTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val barrows = BarrowsActivityPlugin()
    private val spot = Location.create(3551, 9690, 0)
    private val chest get() = Scenery(6775, Location.create(3551, 9695, 0))

    @BeforeEach fun switchOn() { ServerConstants.OSRS_BARROWS_CHEST = true }
    @AfterEach fun switchOff() { ServerConstants.OSRS_BARROWS_CHEST = false; ServerConstants.AUTHENTIC_BARROWS_TOTEMS = false }

    private fun Player.kill(id: Int, times: Int = 1) = repeat(times) { barrows.death(NPC(id, spot), this) }
    private fun Player.brothers(vararg slain: Int) { for (i in slain) savedData.activityData.barrowBrothers[i] = true }
    private fun Player.all() = brothers(0, 1, 2, 3, 4, 5)
    private fun Player.search() = barrows.interact(this, chest, Option("Search", 0))
    private fun Player.empty() { inventory.clear(); interfaceManager.close() }

    @Test fun thePotentialIsTheLevelsKilledAndTwoABrother() = TestUtils.getMockPlayer("barrowspotential").use { p ->
        assertEquals(0, BarrowsPotential.of(p))
        for ((id, level) in listOf(2031 to 52, 2032 to 43, 2033 to 76, 2034 to 56, 2035 to 79, 2036 to 77, 2037 to 77)) {
            p.kill(id)
            assertEquals(level, BarrowsPotential.of(p), "OSRS's level of ${NPC(id).name}")
            BarrowsPotential.reset(p)
        }
        p.brothers(0); assertEquals(100, BarrowsPotential.of(p))
        p.all(); assertEquals(668, BarrowsPotential.of(p))
        p.kill(2036); assertEquals(745, BarrowsPotential.of(p))
        assertEquals(746, getVarp(p, 3590), "the client's, one more")
        p.kill(2036, 30); assertEquals(1012, BarrowsPotential.of(p))
    }

    @Test fun eachNumberGivesWhatTheWikiSays() {
        val rows = (1..BarrowsPotential.MAX).map { BarrowsPotential.loot(it) }.groupBy { it.id }
        fun row(id: Int, count: Int, least: Int, most: Int) {
            assertEquals(count, rows[id]!!.size); assertEquals(least, rows[id]!!.minOf { it.amount }); assertEquals(most, rows[id]!!.maxOf { it.amount })
        }
        row(Items.COINS_995, 380, 2, 774)
        row(Items.MIND_RUNE_558, 125, 253, 336)
        row(Items.CHAOS_RUNE_562, 125, 112, 139)
        row(Items.DEATH_RUNE_560, 125, 70, 83)
        row(Items.BLOOD_RUNE_565, 125, 37, 43)
        row(Items.BOLT_RACK_4740, 125, 35, 40)
        row(Items.LOOP_HALF_OF_A_KEY_987, 3, 1, 1)
        row(Items.TOOTH_HALF_OF_A_KEY_985, 3, 1, 1)
        row(Items.DRAGON_MED_HELM_1149, 1, 1, 1)
        assertEquals(9, rows.size)
    }

    @Test fun theBrothersAloneNeverGiveBloodRunesOrBetter() = TestUtils.getMockPlayer("barrowsbrothers").use { p ->
        val seen = HashSet<Int>()
        repeat(1500) { p.all(); RewardChest.reward(p); p.inventory.toArray().filterNotNull().forEach { seen.add(it.id) }; p.empty() }
        assertTrue(Items.DEATH_RUNE_560 in seen && Tier90.TOTEM in seen)
        for (id in listOf(Items.BLOOD_RUNE_565, Items.BOLT_RACK_4740, Items.LOOP_HALF_OF_A_KEY_987, Items.TOOTH_HALF_OF_A_KEY_985, Items.DRAGON_MED_HELM_1149)) assertFalse(id in seen)
    }

    /** The share of [n] chests with [slain] killed that hold totems. */
    private fun Player.withTotems(n: Int, vararg slain: Int): Double {
        var with = 0
        repeat(n) { brothers(*slain); RewardChest.reward(this); if (inventory.contains(Tier90.TOTEM, 1)) with++; empty() }
        return with.toDouble() / n
    }

    @Test fun totemsAtRuneScape3sRateAreOneInTwentyLessTheBrothers() {
        TestUtils.getMockPlayer("barrowstotems").use { p ->
            assertEquals(0.437, p.withTotems(20_000, 0, 1, 2, 3, 4, 5), 0.02, "off, the table's share")
        }
        ServerConstants.AUTHENTIC_BARROWS_TOTEMS = true
        for (osrs in listOf(true, false)) {
            ServerConstants.OSRS_BARROWS_CHEST = osrs
            TestUtils.getMockPlayer("barrowstotems1$osrs").use { p ->
                assertEquals(1 - Math.pow(1 - 391.0 / 392 / 19, 2.0), p.withTotems(20_000, 2), 0.01)
            }
            TestUtils.getMockPlayer("barrowstotems6$osrs").use { p ->
                assertEquals(0.4016, p.withTotems(20_000, 0, 1, 2, 3, 4, 5), 0.02)
            }
        }
    }

    @Test fun aChestWithNothingKilledIsEmptyAndStaysToBeLooted() = TestUtils.getMockPlayer("barrowsnothing").use { p ->
        assertTrue(p.search())
        assertEquals(0, p.inventory.itemCount())
        assertFalse(p.getAttribute("barrow:looted", false))
        p.kill(2032)
        p.search()
        assertEquals(1, p.inventory.itemCount(), "one kill, one roll")
        assertTrue(p.getAttribute("barrow:looted", false))
    }

    @Test fun leavingALootedChestStartsOverAndLoggingOutDoesNot() = TestUtils.getMockPlayer("barrowsleave").use { p ->
        p.brothers(1); p.kill(2036)
        val was = BarrowsPotential.of(p)
        barrows.leave(p, false); assertEquals(was, BarrowsPotential.of(p), "not looted yet")
        p.setAttribute("barrow:looted", true)
        barrows.leave(p, true); assertEquals(was, BarrowsPotential.of(p))
        barrows.leave(p, false); assertEquals(0, BarrowsPotential.of(p))
    }

    @Test fun offTheChestIsAsItWas() = TestUtils.getMockPlayer("barrowsoff").use { p ->
        ServerConstants.OSRS_BARROWS_CHEST = false
        BarrowsActivityPlugin.sendConfiguration(p)
        assertEquals(0, getVarp(p, 3590))
        p.search()
        assertEquals(1, p.inventory.itemCount(), "a roll of the whole table with nothing killed")
    }
}
