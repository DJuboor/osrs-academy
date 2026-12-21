package tests

import TestUtils
import content.interfaces.BankedHerblore
import content.skill.herblore.FinishedPotion
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class BankedHerbloreTest {
    companion object { init { TestUtils.preTestSetup() } }
    private val player = TestUtils.getMockPlayer("herbplan")

    @BeforeEach fun reset() {
        player.bank.clear()
        player.skills.setStaticLevel(Skills.HERBLORE, 80)
    }

    @Test fun shareSnapeGrassAndWaterAndRespectPriority() {
        for (id in listOf(227, 257, 261, 231)) player.bank.add(Item(id, 4))
        val fishing = BankedHerblore.plan(player, 81, null, 1.0)
        assertEquals(mapOf(FinishedPotion.FISHING_POTION to 4), fishing.batches)
        val prayer = BankedHerblore.plan(player, 81, FinishedPotion.PRAYER_POTION, 2.0)
        assertEquals(mapOf(FinishedPotion.PRAYER_POTION to 4), prayer.batches)
        assertEquals(700.0, prayer.xp)
        assertEquals(setOf(257, 227, 231), prayer.short.keys)
        assertEquals(4, player.bank.getAmount(231))
    }

    @Test fun unfinishedNeedsNoVialAndCleaningCountsOnce() {
        player.bank.add(Item(91, 3))
        player.bank.add(Item(199))
        player.bank.add(Item(221, 5))
        val plan = BankedHerblore.plan(player, 80, null, 1.0)
        assertEquals(77.5, plan.xp)
        assertEquals(3, plan.batches[FinishedPotion.ATTACK_POTION])
        assertEquals(0, plan.extra)
    }
}
