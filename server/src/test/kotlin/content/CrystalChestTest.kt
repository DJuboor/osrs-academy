package content

import TestUtils
import content.area.taverley.CrystalChestPlugin
import content.area.taverley.CrystalChestPlugin.Reward
import core.ServerConstants
import core.cache.def.impl.SceneryDefinition
import core.game.interaction.OptionHandler
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The crystal chest's rewards against the OSRS wiki's Crystal chest page. */
class CrystalChestTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val before = ServerConstants.OSRS_CRYSTAL_CHEST

    @AfterEach
    fun putBack() { ServerConstants.OSRS_CRYSTAL_CHEST = before }

    private fun items(r: Reward) = r.items.map { it.id to it.amount }

    @Test
    fun oddsAreOsrsOutOf128() {
        ServerConstants.OSRS_CRYSTAL_CHEST = true
        val osrs = mapOf(
            Reward.SPINACH_ROLL to 34.0, Reward.DRAGONSTONE_ONLY to 17.0, Reward.RUNES to 12.0, Reward.GEMS to 12.0, Reward.RUNITE_BARS to 12.0,
            Reward.TOOTH_HALF to 5.0, Reward.LOOP_HALF to 5.0, Reward.IRON_ORE to 10.0, Reward.COAL to 10.0, Reward.SWORDFISH to 8.0,
            Reward.ADAMANT_SQ_SHIELD to 2.0, Reward.RUNE_PLATELEGS to 0.5, Reward.RUNE_PLATESKIRT to 0.5
        )
        assertEquals(osrs, Reward.values().associateWith { it.chance })
        assertEquals(128.0, Reward.values().sumOf { it.chance })
    }

    @Test
    fun everyRewardIsRolledAtItsOdds() {
        for (osrs in listOf(true, false)) {
            ServerConstants.OSRS_CRYSTAL_CHEST = osrs
            val total = Reward.values().sumOf { it.chance }
            val rolls = 1_000_000
            val seen = HashMap<Reward, Int>()
            repeat(rolls) { seen.merge(Reward.getReward(), 1, Int::plus) }
            for (r in Reward.values()) {
                val expected = r.chance / total
                val share = (seen[r] ?: 0) / rolls.toDouble()
                assertTrue(Math.abs(share - expected) < 6 * Math.sqrt(expected / rolls), "$r with osrs=$osrs: $share, not $expected")
            }
        }
    }

    @Test
    fun alwaysADragonstoneAndTheRunesOfOsrs() {
        for (r in Reward.values()) assertEquals(1631 to 1, items(r).first(), "$r")
        assertEquals(listOf(1631 to 1), items(Reward.DRAGONSTONE_ONLY))
        assertEquals(
            setOf(1631 to 1, 556 to 50, 555 to 50, 557 to 50, 554 to 50, 559 to 50, 558 to 50, 562 to 10, 560 to 10, 564 to 10, 561 to 10, 563 to 10),
            items(Reward.RUNES).toSet()
        )
    }

    /** Opens the chest over and over: a key each, and what the chest holds never changes by being handed out. */
    @Test
    fun aKeyAnOpening() = TestUtils.getMockPlayer("crystalchest").use { p ->
        val held = Reward.values().associateWith { items(it) }
        CrystalChestPlugin().newInstance(null)
        val open = SceneryDefinition.forId(172).handlers["option:open"] as OptionHandler
        val chest = Scenery(172, p.location)
        open.handle(p, chest, "open")
        assertEquals(0, p.inventory.itemCount())
        repeat(300) {
            p.inventory.clear()
            p.inventory.add(Item(989, 1))
            open.handle(p, chest, "open")
            assertEquals(0, p.inventory.getAmount(989))
            assertEquals(1, p.inventory.getAmount(1631))
        }
        assertEquals(held, Reward.values().associateWith { items(it) })
    }
}
