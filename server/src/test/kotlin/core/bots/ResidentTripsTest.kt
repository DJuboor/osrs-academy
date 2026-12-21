package core.bots

import TestUtils
import content.scenery.DoorManagingPlugin
import content.scenery.LadderManagingPlugin
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.agent.nav.Nav
import platform.agent.nav.NavTicker
import platform.bots.minigames.Route
import platform.bots.minigames.Scan
import platform.bots.world.WorldBots
import platform.bots.world.BankApproach

class ResidentTripsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            core.game.ge.GEDB.init(java.io.File.createTempFile("residents", ".db").apply { deleteOnExit() }.absolutePath)
            ClassScanner.definePlugins(DoorManagingPlugin(), LadderManagingPlugin())
            ClassScanner.loadContentInterface(NavTicker())
            Nav.init(listOf(12850, 12594, 12849, 12593, 12851, 12595, 11061, 11317, 12084, 12598))
        }
    }

    @AfterEach fun clear() = WorldBots.clear()

    @Test fun aMovingFishingSpotDoesNotKeepItsOldClaim() {
        val home = WorldBots.HOMES.single { it.name == "catherby" }
        val at = home.trips.first().at
        val bot = WorldBots.spawn(at)
        val spot = NPC.create(333, at)
        spot.init()
        try {
            bot.memory["w:node"] = spot
            bot.memory["w:nodeAt"] = at
            WorldBots.releaseSpot(bot)
            assertSame(spot, bot.memory["w:node"])
            spot.location = at.transform(4, 0, 0)
            WorldBots.releaseSpot(bot)
            assertNull(bot.memory["w:node"])
            assertNull(bot.memory["w:nodeAt"])
        } finally { spot.clear() }
    }

    @Test fun afterTheSpotMovesTheFisherFinishesTheCatchCooksAndBanks() {
        content.skill.fishing.FishingListener().defineListeners()
        val home = WorldBots.HOMES.single { it.name == "catherby" }
        val trip = home.trips.first { it.make != null }
        val at = Location(2836, 3431, 0)
        val bot = WorldBots.spawn(at.transform(0, 1, 0))
        val p = bot.player
        for (skill in listOf(Skills.FISHING, Skills.COOKING)) {
            p.skills.setStaticLevel(skill, 99)
            p.skills.setLevel(skill, 99)
        }
        p.inventory.clear()
        p.inventory.add(Item(303))
        platform.bots.BotTrade.keeps(bot).add(303)
        repeat(26) { p.inventory.add(Item(317)) }
        bot.memory["w:trip"] = trip
        val spot = NPC(316, at).also { it.isNeverWalks = true; it.init() }
        try {
            WorldBots.skill(bot, home)
            assertSame(spot, bot.memory["w:node"])
            spot.location = at.transform(4, 0, 0)
            WorldBots.releaseSpot(bot)
            assertNull(bot.memory["w:node"])
            var reclaimed = false
            var cooked = false
            for (tick in 0..850) {
                if (bot.memory["w:leg"] == "rest") break
                if (!bot.busy()) WorldBots.skill(bot, home)
                if (bot.memory["w:nodeAt"] == spot.location) reclaimed = true
                TestUtils.advanceTicks(1, false)
                if (p.inventory.contains(315, 1)) cooked = true
            }
            val details = "${bot.task} at ${p.location}, ${bot.memory["w:leg"]} with ${p.inventory.freeSlots()} free"
            assertTrue(reclaimed, details)
            assertTrue(cooked, details)
            assertEquals("rest", bot.memory["w:leg"], details)
            assertTrue(p.inventory.contains(303, 1))
            assertFalse(p.inventory.contains(317, 1))
            assertFalse(p.inventory.contains(315, 1))
            assertTrue(p.location.withinDistance(home.bank, 3), details)
        } finally { spot.clear() }
    }

    @Test fun visitorsCanTakeAResidentsDestinationBeforeItGetsThere() {
        TestUtils.getMockPlayer("BoothVisitor").use { visitor ->
            for (home in WorldBots.HOMES.filter { it.name == "ge" || it.name == "falador" }) {
                val start = (-5..5).flatMap { x -> (-5..5).map { y -> home.bank.transform(x, y, 0) } }
                    .first { home.free(it) && !it.withinMaxnormDistance(home.bank, 2) }
                val bot = WorldBots.spawn(start)
                assertFalse(home.approach(bot, home.bank, 2))
                val trip = requireNotNull(BankApproach.of(bot))
                val target = requireNotNull(trip.destination)
                core.api.teleport(visitor, target)
                TestUtils.advanceTicks(2, false)
                assertFalse(home.free(target, bot), home.name)
                BankApproach.watch(bot)
                assertNull(trip.destination, home.name)
                assertFalse(bot.player.walkingQueue.isMoving)
                TestUtils.advanceTicks(15, false)
                home.approach(bot, home.bank, 2)
                assertNotEquals(target, requireNotNull(trip.destination), home.name)
            }
        }
    }

    @Test fun minersResumeOnTheRightFloorAfterTheReturnWalkIsInterrupted() {
        val home = WorldBots.HOMES.single { it.name == "lumbridge" }
        val stairs = Scan.objects(3201, 3206, 3213, 3232, 1) { it.id == 36777 }
        assertTrue(stairs.isNotEmpty())
        for (stair in stairs) {
            val bot = WorldBots.spawn(stair.location.transform(1, 0, 0))
            bot.player.inventory.clear()
            bot.player.inventory.add(Item(1265))
            bot.memory["w:trip"] = home.trips.single { it.skill == Skills.MINING }
            WorldBots.rememberStairs(bot)
            assertEquals(stair.location, bot.memory["w:stairs"])
            bot.player.location = home.bank
            var interrupted = false
            for (tick in 0..90) {
                if (bot.player.location.z == 0) break
                if (!interrupted && bot.player.location.z == 1) {
                    interrupted = true
                    Route.stop(bot)
                    bot.player.walkingQueue.reset()
                    assertTrue(kotlin.math.abs(stair.location.y - bot.player.location.y) <= 3)
                }
                if (!bot.busy()) WorldBots.skill(bot, home)
                TestUtils.advanceTicks(1, false)
            }
            assertTrue(interrupted, "Stair ${stair.location} ended at ${bot.player.location}")
            assertEquals(0, bot.player.location.z, "return from ${stair.location} stopped at ${bot.player.location}")
            assertTrue(kotlin.math.abs(stair.location.y - bot.player.location.y) <= 3)
            assertTrue(bot.player.inventory.contains(1265, 1))
        }
    }
}
