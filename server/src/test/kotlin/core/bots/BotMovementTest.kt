package core.bots

import TestUtils
import content.bots.Adventurer
import core.game.bots.WalkProgress
import core.game.node.entity.combat.CombatStyle
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class BotMovementTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun repeatedReversalsCountButPausesAndDetoursDoNot() {
        val guard = WalkProgress()
        val a = Location(3222, 3218, 0)
        val b = a.transform(1, 0, 0)
        repeat(7) { assertFalse(guard.pacing(if (it % 2 == 0) a else b)) }
        repeat(10) { assertFalse(guard.pacing(a)) }
        assertTrue(guard.pacing(b))
        guard.reset()
        repeat(7) { assertFalse(guard.pacing(if (it % 2 == 0) a else b)) }
        assertFalse(guard.pacing(b.transform(0, 1, 0)))
        assertFalse(guard.pacing(a))
    }

    @Test fun everyCityHasALandingAndExchangeLandingsAreReachableFromTheStreet() {
        val bot = Adventurer(CombatStyle.MELEE)
        val street = Location(3169, 3490, 0)
        for (city in Adventurer.cities) repeat(5) {
            val tile = requireNotNull(bot.landing(city)) { "no landing near $city" }
            assertTrue(RegionManager.isTeleportPermitted(tile))
            if (city in Adventurer.cityLocationsGE) {
                val path = Pathfinder.find(street, tile)
                assertTrue(path.isSuccessful && !path.isMoveNear, "$city to $tile")
            }
        }
    }
}
