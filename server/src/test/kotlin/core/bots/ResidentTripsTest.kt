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
            Nav.init(listOf(12850, 12594, 12849, 12593, 12851, 12595, 11061, 11317, 12084, 12598, 12338, 13105, 12342))
        }
    }

    @AfterEach fun clear() = WorldBots.clear()

    /** An update's next server (platform.relay.Crossing) has the residents of the one before it, not others in their places. */
    @Test fun theNextServerHasTheSameResidents() {
        val home = WorldBots.HOMES.single { it.name == "catherby" }
        WorldBots.clear() // another class's
        val old = List(12) { WorldBots.spawn() } + WorldBots.spawn(home.trips.first().at)
        old.last().memory.let { it["w:home"] = home; it["w:trip"] = home.trips[1]; it["w:leg"] = "back"; it["w:to"] = WorldBots.HOMES.first() }
        fun items(c: core.game.container.Container) = c.toArray().map { it?.id to it?.amount }
        fun who(b: platform.bots.minigames.MinigameBot) = listOf(b.name, b.player.location, b.player.direction, b.profile, items(b.player.equipment), items(b.player.inventory),
            b.player.appearance.gender, b.player.appearance.appearanceCache.map { it.look to it.color }, b.player.properties.currentCombatLevel,
            WorldBots.home(b), b.memory["w:trip"], b.memory["w:to"], b.memory["w:leg"], platform.bots.BotTrade.keeps(b), platform.bots.BotTrade.wants(b))
        val were = old.map { who(it) }
        val written = WorldBots.written().map { org.json.simple.parser.JSONParser().parse(it.toJSONString()) as org.json.simple.JSONObject }
        WorldBots.clear()
        val others = List(3) { WorldBots.spawn() }
        platform.bots.minigames.MinigameBots.enabledOverride = true
        try { WorldBots.comeAlong(written) } finally { platform.bots.minigames.MinigameBots.enabledOverride = null }
        assertEquals(were, WorldBots.bots.map { who(it) })
        assertTrue(others.none { it.player.isActive || it.player in core.game.world.repository.Repository.players }, "those it began with have gone")
        assertTrue(WorldBots.bots.all { it.player in core.game.world.repository.Repository.players })
    }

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

    @Test fun aWoodcutterGivesTheWillowToAPlayer() {
        val home = WorldBots.HOMES.single { it.name == "draynor" }
        val trip = home.trips.first { it.skill == Skills.WOODCUTTING }
        val bot = WorldBots.spawn(trip.at)
        val p = bot.player
        p.skills.setStaticLevel(Skills.WOODCUTTING, 30)
        p.skills.setLevel(Skills.WOODCUTTING, 30)
        p.inventory.clear()
        p.inventory.add(Item(1351))
        bot.memory["w:trip"] = trip
        WorldBots.organise()
        WorldBots.skill(bot, home)
        val first = requireNotNull(bot.memory["w:nodeAt"] as? Location)
        assertTrue((bot.memory["w:node"] as core.game.node.scenery.Scenery).name.contains("willow", true))
        TestUtils.getMockPlayer("WillowVisitor").use { visitor ->
            visitor.location = (-1..1).flatMap { x -> (-1..1).map { y -> first.transform(x, y, 0) } }
                .first { core.game.world.map.RegionManager.isTeleportPermitted(it) }
            WorldBots.organise()
            WorldBots.releaseSpot(bot)
            assertNull(bot.memory["w:node"])
            WorldBots.skill(bot, home)
            val next = requireNotNull(bot.memory["w:nodeAt"] as? Location)
            assertNotEquals(first, next)
            assertFalse(next.withinDistance(visitor.location, 2))
        }
        WorldBots.organise()
    }

    @Test fun theMinerSmeltsTheHaulBanksUpstairsAndReturnsWithAPick() {
        val home = WorldBots.HOMES.single { it.name == "lumbridge" }
        val trip = home.trips.single { it.skill == Skills.MINING }
        val bot = WorldBots.spawn(trip.at)
        val p = bot.player
        bot.memory["w:trip"] = trip
        p.skills.setStaticLevel(Skills.SMITHING, 40)
        p.skills.setLevel(Skills.SMITHING, 40)
        p.inventory.clear()
        p.inventory.add(Item(1265))
        platform.bots.BotTrade.keeps(bot).add(1265)
        repeat(13) { p.inventory.add(Item(436)); p.inventory.add(Item(438)) }
        p.inventory.add(Item(436))
        var smelted = false
        var banked = false
        for (tick in 0..1000) {
            if (banked && p.location.z == 0 && p.location.withinDistance(trip.at, trip.radius)) break
            if (bot.memory["w:leg"] == "back") WorldBots.rememberStairs(bot)
            if (!bot.busy()) WorldBots.skill(bot, home)
            if (p.inventory.getAmount(2349) == 13) smelted = true
            if (bot.memory["w:leg"] == "rest" && p.location.z == 2) banked = true
            TestUtils.advanceTicks(1, false)
        }
        val details = "${bot.task} at ${p.location}, ${bot.memory["w:leg"]}, banked=$banked"
        assertTrue(smelted, details)
        assertTrue(banked, details)
        assertEquals(13, p.bank.getAmount(2349) + p.inventory.getAmount(2350), details)
        assertTrue(p.inventory.contains(1265, 1))
        assertEquals(0, p.location.z, details)
        assertTrue(p.location.withinDistance(trip.at, trip.radius), details)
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

    @Test fun whatIsCookedOrSmeltedIsWorkedFromWhereAPersonWould() {
        for (home in WorldBots.HOMES) for (trip in home.trips) {
            val m = trip.make ?: continue
            val station = requireNotNull(WorldBots.station(m)) { "${home.name}: nothing to work at ${m.at}" }
            val bot = WorldBots.spawn(home.bank.takeIf { it.z == 0 } ?: m.at)
            val p = bot.player
            for (skill in listOf(Skills.COOKING, Skills.SMITHING)) { p.skills.setStaticLevel(skill, 99); p.skills.setLevel(skill, 99) }
            p.inventory.clear()
            if (m.skill == Skills.COOKING) p.inventory.add(Item(317, 5)) else repeat(5) { p.inventory.add(Item(436)); p.inventory.add(Item(438)) }
            bot.memory["w:trip"] = trip; bot.memory["w:leg"] = "make"
            val raw = if (m.skill == Skills.COOKING) 317 else 436
            for (tick in 0..300) { if (p.inventory.getAmount(raw) < 5) break; if (!bot.busy()) WorldBots.skill(bot, home); TestUtils.advanceTicks(1, false) }
            val way = core.game.world.map.path.Pathfinder.find(p, station, false, core.game.world.map.path.Pathfinder.SMART)
            val end = way.points.peekLast()
            assertTrue(p.inventory.getAmount(raw) < 5, "${home.name}: ${bot.task} at ${p.location}, ${station.location}")
            assertTrue(way.isSuccessful && !way.isMoveNear && (end == null || end.x == p.location.x && end.y == p.location.y),
                "${home.name}: ${station.name} ${station.location} worked from ${p.location}")
        }
    }
}
