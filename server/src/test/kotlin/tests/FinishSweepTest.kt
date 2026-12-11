package tests

import TestUtils
import content.minigame.bountyhunter.BountyHunterActivity
import content.minigame.bountyhunter.CraterType
import content.minigame.castlewars.CastleWars
import content.minigame.castlewars.CastleWarsListeners
import content.minigame.castlewars.CastleWarsTeam
import core.cache.def.impl.ItemDefinition
import core.game.bots.AIPlayer
import core.game.ge.GEDB
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.Scan
import platform.bots.minigames.castlewars.CwBrains
import content.item.GroundStacks
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import java.io.File

/** Small engine fixes. */
class FinishSweepTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun anItemUsedOnSceneryStandsWhereItsIdOnlyDestinationSays() {
        val ice = 41665 // Land of Snow's ice, reached from where you stand (LandOfSnow.defineDestinationOverrides)
        InteractionListeners.addDestOverride(IntType.SCENERY.ordinal, ice) { e, _ -> e.location }
        var used = false
        InteractionListeners.add(Items.ROPE_954, ice, IntType.SCENERY.ordinal) { _, _, _ -> used = true; true }
        TestUtils.getMockPlayer("usewith-dest").use { p ->
            val stand = Location.create(3222, 3218, 0)
            p.location = stand
            InteractionListeners.run(Item(Items.ROPE_954), Scenery(ice, stand.transform(6, 0, 0)), IntType.SCENERY, p)
            TestUtils.advanceTicks(2, false)
            Assertions.assertTrue(used, "the override's tile is the player's own, so there is no walk first")
            Assertions.assertEquals(stand, p.location)
        }
    }

    @Test fun aNewExchangeDatabaseGetsItsPriceIndexInOneTransaction() {
        val db = "finish_sweep_ge_test.db"
        File(db).delete()
        try {
            val start = System.currentTimeMillis()
            GEDB.init(db)
            val took = System.currentTimeMillis() - start
            var rows = 0
            GEDB.run { conn -> conn.createStatement().executeQuery("SELECT COUNT(*) FROM price_index").use { it.next(); rows = it.getInt(1) } }
            Assertions.assertEquals(ItemDefinition.getDefinitions().values.count { platform.market.Values.onExchange(it) }, rows, "a row for every item the exchange lists")
            Assertions.assertTrue(took < 20_000, "one commit, not one a row (80-125 s): took $took ms")
        } finally { File(db).delete() }
    }

    @Test fun aGroundStackPastThePacketsLimitIsCountedOnExamine() {
        TestUtils.getMockPlayer("bigpile").use { p ->
            p.location = Location.create(3222, 3218, 0)
            Assertions.assertNull(GroundStacks.examine(p, Items.COINS_995))
            val pile = GroundItemManager.create(Item(Items.COINS_995, 1_234_567), p.location, p)
            Assertions.assertEquals("The pile on the ground holds 1,234,567.", GroundStacks.examine(p, Items.COINS_995))
            GroundItemManager.destroy(pile)
            val small = GroundItemManager.create(Item(Items.COINS_995, 65_535), p.location, p)
            Assertions.assertNull(GroundStacks.examine(p, Items.COINS_995), "the client shows this one truly")
            GroundItemManager.destroy(small)
        }
    }

    @Test fun aCastleWarsUtilityBotTakesItsWholeLoadFromTheTable() {
        val team = CastleWarsTeam.SARADOMIN
        val ids = CastleWars.cwTableItemRewardMap.filterValues { it == CastleWars.cwBarricade }.keys
        if (InteractionListeners.get(ids.first(), IntType.SCENERY.ordinal, "take-from") == null) CastleWarsListeners().defineListeners()
        val c = team.castle
        val table = (0..1).firstNotNullOf { z -> Scan.objects(c.southWestX, c.southWestY, c.northEastX, c.northEastY, z) { it.id in ids }.firstOrNull() }
        val l = table.location
        val stand = (-1..1).flatMap { dx -> (-1..1).map { dy -> l.transform(dx, dy, 0) } }.first {
            it != l && !RegionManager.isClipped(it) && Pathfinder.find(it, table).let { path -> path.isSuccessful && !path.isMoveNear && path.points.size <= 1 }
        }
        val bot = MinigameBot(AIPlayer(stand, "cw utility"), BotProfile("UTILITY", emptyMap(), 0, 0.5, Competence.AVERAGE))
        try {
            bot.memory["job"] = "barricades"
            for (tick in 0 until 8) {
                if (bot.player.inventory.getAmount(CastleWars.cwBarricade) >= 3) break
                CwBrains.utility(bot, team)
                TestUtils.advanceTicks(2, false)
            }
            Assertions.assertEquals(3, bot.player.inventory.getAmount(CastleWars.cwBarricade), "three barricades, one take a tick")
        } finally { bot.player.clear() }
    }

    @Test fun theHighCraterLandsOnOpenGroundAndHasItsExits() {
        val offsets = BountyHunterActivity::class.java.getDeclaredField("EXIT_OFFSETS").apply { isAccessible = true }.get(null) as Array<core.game.world.map.Point>
        fun exits(c: CraterType) = c.zone.let { z -> Scan.objects(z.southWestX, z.southWestY, z.northEastX, z.northEastY, 0) { it.id == 28122 } }
            .map { it.location.x - c.zone.southWestX to it.location.y - c.zone.southWestY }.toSet()
        val high = CraterType.HIGH_LEVEL
        fun blocked(c: CraterType) = offsets.map { Location.create(c.zone.southWestX + it.x, c.zone.southWestY + it.y, 0) }.filter { RegionManager.isClipped(it) }
            .map { it.x - c.zone.southWestX to it.y - c.zone.southWestY }
        Assertions.assertEquals(blocked(CraterType.LOW_LEVEL), blocked(high), "an entry blocked in the high crater alone")
        Assertions.assertTrue(exits(high).isNotEmpty(), "the high crater has its exit tunnels")
        Assertions.assertEquals(exits(CraterType.LOW_LEVEL), exits(high), "the same exits as the low crater, tile for tile")
    }
}
