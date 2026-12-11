package tests

import TestUtils
import core.cache.def.impl.ItemDefinition
import content.system.CollectionLog
import content.skill.construction.HouseStyles
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Each minigame's reward shop sells something worth having at its level that is an unlock or untradeable,
 * never a tradeable best-in-slot. The collection log's minigame categories are the shops' lists (CollectionLogTest
 * keeps them equal to the code that hands them out).
 */
class MinigameRewardsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun items(name: String) = CollectionLog.CATEGORIES.single { it.name == name }.items

    @Test
    fun every_reward_shop_sells_an_unlock_or_an_untradeable() {
        for (shop in listOf("Castle Wars", "Stealing Creation", "Pest Control", "Barbarian Assault", "Fist of Guthix")) {
            val untradeable = items(shop).filter { !ItemDefinition.forId(it).isTradeable }
            assertTrue(untradeable.isNotEmpty(), "$shop sells nothing untradeable")
        }
        // Castle Wars's unlock: the Wilderness house style's blueprints
        assertTrue(HouseStyles.ANNIHILATION_BLUEPRINTS in items("Castle Wars"))
    }
}
