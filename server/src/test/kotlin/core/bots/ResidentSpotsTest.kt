package core.bots

import TestUtils
import core.game.node.entity.skill.Skills
import platform.bots.minigames.Scan
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.bots.world.WorldBots
import platform.bots.world.BankApproach

/** Residents log in and stand only where a person can walk to: never behind a bank's booths. */
class ResidentSpotsTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun draynorWoodcuttersHaveSeveralWillowsByTheWater() {
        val trip = WorldBots.HOMES.single { it.name == "draynor" }.trips.single { it.skill == Skills.WOODCUTTING }
        val at = trip.at
        val r = trip.radius
        val trees = Scan.objects(at.x - r, at.y - r, at.x + r, at.y + r, at.z) { it.name.contains("willow", true) }
        assertTrue(trees.map { it.location }.distinct().size >= 2)
        assertTrue(trip.minLevel >= 30)
    }

    @Test fun everyHomesSpotsAreWalkedToFromItsBank() {
        for (home in WorldBots.HOMES) {
            assertTrue(RegionManager.isTeleportPermitted(home.origin), "${home.name}: ${home.origin} is open floor")
            val spots = List(30) { home.spot() }
            for (at in spots) assertTrue(at == home.origin || home.area.insideBorder(at) && home.standable(at), "${home.name}: $at")
            assertTrue(spots.count { it != home.origin } >= 20, "${home.name}: spots found, not the bank each time")
        }
        val falador = WorldBots.HOMES.first { it.name == "falador" }
        assertFalse(falador.standable(Location(3009, 3353, 0)), "behind the booths")
    }

    @Test fun publicBankApproachesStayClearAndChangeAfterPacing() {
        for (home in WorldBots.HOMES.filter { it.origin.z == it.bank.z }) {
            val trip = BankApproach(home.bank)
            val a = home.bank
            val b = a.transform(1, 0, 0)
            val first = requireNotNull(trip.choose(10, 2) { it != a && it != b && home.free(it) }) { home.name }
            assertTrue(first == trip.choose(11, 2) { home.free(it) })
            listOf(a, b, a, b).forEachIndexed { i, at -> assertFalse(trip.observe(at, 11 + i)) }
            assertTrue(trip.observe(a, 15))
            assertTrue(trip.choose(16, 2) { true } == null)
            val other = requireNotNull(trip.choose(30, 2) { home.free(it) }) { home.name }
            assertTrue(other != first && home.standable(other))
        }
    }

    @Test fun bankWaitsForSpaceAndYieldsAClaimedTile() {
        val home = WorldBots.HOMES.single { it.name == "falador" }
        val trip = BankApproach(home.bank)
        assertTrue(trip.choose(1, 2) { false } == null)
        val at = requireNotNull(trip.choose(20, 2) { home.free(it) })
        assertTrue(trip.choose(21, 2) { it != at } == null)
        assertTrue(trip.destination == null)
        val other = requireNotNull(trip.choose(40, 2) { home.free(it) })
        assertTrue(at != other)
    }
}
