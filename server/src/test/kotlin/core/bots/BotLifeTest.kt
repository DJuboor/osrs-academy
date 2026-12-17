package core.bots

import TestUtils
import core.game.ge.GEDB
import core.game.ge.GrandExchange
import core.game.ge.PriceIndex
import core.game.node.entity.player.link.request.RequestType
import core.game.node.entity.player.link.request.trade.TradeModule
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import platform.bots.minigames.BotBudget
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.world.WorldBots
import platform.market.BotMarket
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.File

import platform.bots.BotExchange
import platform.bots.BotTalk
import platform.bots.BotTrade
/** Bots trade for real from a purse within the world's trade budget, answer when spoken to, and residents place real exchange offers. */
class BotLifeTest {
    companion object {
        private const val DB = "bot_life_test.db"
        private const val LOBSTER = 379
        // quotes are kept for a while: one made under another class's exchange database (no lobster row: no quote) is forgotten
        init { TestUtils.preTestSetup(); File(DB).delete(); GEDB.init(DB); PriceIndex.allowItem(LOBSTER); BotTrade.forgetQuotes() }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete() }
        private val GE = Location(3165, 3480, 0)
    }

    /** Prices out of date never hold the tick: while another thread has the exchange's database the last known price is
     *  answered at once, and the new one read when it is free. */
    @Test fun aPriceOutOfDateIsReadAgainOffTheGameThread() {
        val old = BotTrade.quote(LOBSTER)
        core.game.world.GameWorld.ticks += 600
        val held = java.util.concurrent.CountDownLatch(1); val free = java.util.concurrent.CountDownLatch(1)
        val holder = Thread { GEDB.run { held.countDown(); free.await() } }.also { it.start() }
        held.await()
        try {
            val now = java.util.concurrent.CompletableFuture.supplyAsync { BotTrade.quote(LOBSTER) }.get(2, java.util.concurrent.TimeUnit.SECONDS)
            assertSame(old, now)
        } finally { free.countDown(); holder.join() }
        val end = System.currentTimeMillis() + 5000
        while (BotTrade.quote(LOBSTER) === old && System.currentTimeMillis() < end) Thread.sleep(10)
        assertTrue(BotTrade.quote(LOBSTER).at > old.at, "read again")
    }

    /** People first: the bots' populations shrink as people fill the world's player list, keeping slots free to log into. */
    @Test fun theBotsMakeRoomAsTheWorldFills() {
        assertEquals(1.0, MinigameBots.share(people = 200, others = 140, wanted = 500, slots = 1999), "an emptyish world has all its bots")
        assertEquals(0.5, MinigameBots.share(people = 1509, others = 140, wanted = 500, slots = 1999), "250 slots left for 500 bots, ${MinigameBots.PEOPLE_ROOM} kept free")
        assertEquals(0.0, MinigameBots.share(people = 1900, others = 0, wanted = 500, slots = 1999), "a full world has none")
        assertEquals(0.5, MinigameBots.share(people = 250, others = 140, wanted = 500, slots = 1999, yieldAt = 500), "bots_yield_players: half gone at half that many people")
        assertEquals(0.0, MinigameBots.share(people = 500, others = 140, wanted = 500, slots = 1999, yieldAt = 500))
        // a controller follows it: the surplus retires
        MinigameBots.enabledOverride = true; MinigameBots.countOverride["world"] = 4
        try {
            repeat(4) { WorldBots.spawn(GE) }
            MinigameBots.share = 0.5
            WorldBots.tick()
            assertEquals(2, WorldBots.bots.count { !it.retiring }, "half the bots stay in a half-full world")
        } finally { MinigameBots.share = 1.0; MinigameBots.enabledOverride = null; MinigameBots.countOverride.remove("world") }
    }

    @AfterEach
    fun tidy() {
        MinigameBots.controllers.forEach { it.clear() }
        BotBudget.TRADE.limitOverride = null; BotBudget.TRADE.reset()
        BotTalk.reset(); BotTrade.forgetQuotes()
        GrandExchange.pendingOffers.clear()
    }

    /** A resident at the Grand Exchange holding only [coins] and [lobsters] noted lobsters, wanting nothing. */
    private fun resident(coins: Int, lobsters: Int): MinigameBot = WorldBots.spawn(GE).also {
        it.player.inventory.clear()
        it.player.inventory.add(Item(BotTrade.COINS, coins), Item(BotTrade.carried(LOBSTER), lobsters))
        it.memory["trade:wants"] = emptyList<BotTrade.Good>()
    }

    private fun ticks(n: Int, bot: MinigameBot) = repeat(n) { GameWorld.pulse(); BotTrade.think(bot); BotTalk.tick() }

    @Test
    fun a_trade_completes_at_the_bots_prices_and_the_budget_moves() {
        val q = BotTrade.quote(LOBSTER)
        assertTrue(q.buy in 1 until q.guide && q.sell > q.guide, "buys under the guide, sells over it: ${q.buy} ${q.guide} ${q.sell}")
        assertTrue(q.sell > BotMarket.marketPrice(LOBSTER, true) && q.buy < BotMarket.marketPrice(LOBSTER, false), "no gain against the exchange's bots either way")
        TestUtils.getMockPlayer("lobbuyer").use { person ->
            person.location = GE.transform(1, 0, 0)
            val bot = resident(10_000, 50)
            BotBudget.TRADE.limitOverride = 1_000_000; BotBudget.TRADE.reset(); BotBudget.TRADE.draw(100_000)
            BotTrade.resetCap(person.details.uid)
            person.inventory.add(Item(BotTrade.COINS, q.sell * 10))
            person.requestManager.request(bot.player, RequestType.TRADE)
            ticks(8, bot)
            val mine = TradeModule.getExtension(person)
            assertNotNull(mine, "the bot did not accept the request")
            mine!!.container!!.offer(person.inventory.getSlot(Item(BotTrade.COINS)), q.sell * 10)
            ticks(6, bot)
            assertEquals(10, TradeModule.getExtension(bot.player)!!.container!!.getAmount(BotTrade.carried(LOBSTER)), "ten lobsters for ten lobsters' coins")
            mine.setAccepted(true, true)
            TradeModule.getExtension(person)!!.setAccepted(true, true)
            ticks(6, bot)
            assertEquals(10, person.inventory.getAmount(BotTrade.carried(LOBSTER)))
            assertEquals(0, person.inventory.getAmount(BotTrade.COINS))
            assertEquals(10_000 + q.sell * 10, bot.player.inventory.getAmount(BotTrade.COINS))
            assertEquals(40, bot.player.inventory.getAmount(BotTrade.carried(LOBSTER)))
            // ten lobsters at guide went out of the hour's budget, the coins taken in went back
            assertEquals(1_000_000L - 100_000 - 10L * q.guide + 10L * q.sell, BotBudget.TRADE.left)
            assertEquals(BotTrade.accountCap - 10L * q.guide, BotTrade.capLeft(person.details.uid))
        }
    }

    @Test
    fun a_crowd_bot_puts_its_purse_and_goods_aside_for_a_game_and_trades_again_after() {
        val bot = resident(10_000, 50)
        bot.memory["trade:on"] = true // a trader holding only what resident() gave it
        bot.player.inventory.add(Item(385, 4)) // its own food, unnoted, goes in with it
        // When it goes into Castle Wars, Then no coins or noted goods go with it and it is no trader
        BotTrade.stash(bot); BotTrade.stash(bot)
        assertEquals(0, bot.player.inventory.getAmount(BotTrade.COINS))
        assertEquals(0, bot.player.inventory.getAmount(BotTrade.carried(LOBSTER)))
        assertEquals(4, bot.player.inventory.getAmount(385))
        assertFalse(BotTrade.trader(bot))
        // When it is back in the lobby, Then it has them again and trades
        BotTrade.unstash(bot)
        assertEquals(10_000, bot.player.inventory.getAmount(BotTrade.COINS))
        assertEquals(50, bot.player.inventory.getAmount(BotTrade.carried(LOBSTER)))
        assertTrue(BotTrade.trader(bot))
    }

    @Test
    fun a_bot_declines_when_the_hours_trade_budget_is_spent() {
        TestUtils.getMockPlayer("lobbuyer2").use { person ->
            person.location = GE.transform(1, 0, 0)
            val bot = resident(10_000, 50)
            BotBudget.TRADE.limitOverride = 0
            person.requestManager.request(bot.player, RequestType.TRADE)
            ticks(8, bot)
            assertNull(TradeModule.getExtension(person), "a broke bot opened a trade")
            assertEquals(50, bot.player.inventory.getAmount(BotTrade.carried(LOBSTER)))
        }
    }

    @Test
    fun a_bot_answers_a_greeting_once() {
        TestUtils.getMockPlayer("greeter").use { person ->
            person.location = GE.transform(1, 0, 0)
            val bot = resident(0, 0)
            assertEquals(BotTalk.Intent.GREET, BotTalk.intent("Hey there"))
            BotTalk.heard(person, "hi")
            BotTalk.heard(person, "hi")
            assertEquals(1, BotTalk.queued(), "one answer to a greeting said twice")
            assertTrue(BotTalk.lines(bot, person, BotTalk.Intent.GREET, "hi").size > 1, "more than one way to say it")
            ticks(8, bot)
            assertEquals(0, BotTalk.queued(), "the answer was not said")
        }
    }

    @Test
    fun a_bot_in_a_copy_east_of_the_map_cannot_point_the_way() {
        // copies go east of the map once its west side is full: there x and y look like the overworld's
        val east = core.game.world.map.build.DynamicRegion.copy(12850, Location.create(64 shl 6, 2 shl 6, 0))
        TestUtils.getMockPlayer("asker").use { person ->
            val bot = resident(0, 0)
            assertFalse(BotTalk.lines(bot, person, BotTalk.Intent.WHERE, "where is varrock").any { "in here" in it }, "the Grand Exchange is no copy")
            bot.player.location = east.baseLocation.transform(20, 20, 0)
            assertTrue(BotTalk.lines(bot, person, BotTalk.Intent.WHERE, "where is varrock").all { "here" in it }, "it pointed the way from a copy")
        }
    }

    @Test
    fun one_bots_exception_is_logged_once_and_the_other_bots_still_think() {
        val thought = ArrayList<String>()
        val c = object : platform.bots.minigames.PopulationController("test") {
            override val spawnArea = core.game.world.map.zone.ZoneBorders(GE.x, GE.y, GE.x + 3, GE.y + 3)
            override fun peopleAround() = true
            override fun newProfile() = platform.bots.minigames.BotProfile("x", emptyMap(), 1, 0.5, platform.bots.minigames.Competence.AVERAGE)
            override fun committed(bot: MinigameBot) = true
            override fun think(bot: MinigameBot) { if (bot === bots[0]) throw IllegalStateException("a broken brain"); thought.add(bot.name) }
        }
        repeat(3) { c.spawn(GE) }
        MinigameBots.failures.clear()
        try {
            c.tick(); c.tick()
            assertEquals(4, thought.size, "the two bots after the broken one thought on both ticks")
            assertEquals(1, MinigameBots.failures.size, "one cause, logged once")
        } finally { c.clear() }
    }

    private fun level(bot: MinigameBot, skill: Int, lv: Int) { bot.player.skills.setStaticLevel(skill, lv); bot.player.skills.setLevel(skill, lv) }

    /** [step] whenever the bot is free, for [n] ticks. */
    private fun work(n: Int, bot: MinigameBot, step: () -> Unit) = repeat(n) { if (!bot.busy()) step(); TestUtils.advanceTicks(1, false) }

    @Test
    fun a_resident_smelts_its_ore_at_the_furnace_and_cooks_its_catch_on_the_range() {
        // Given a smith with five gold ore near the Al Kharid furnace, Then the furnace's own pulse makes five bars
        val furnace = WorldBots.Make(core.game.node.entity.skill.Skills.SMITHING, Location(3275, 3186, 0))
        val smith = WorldBots.spawn(Location(3276, 3183, 0)).also { it.player.inventory.clear(); it.player.inventory.add(Item(444, 5)); level(it, core.game.node.entity.skill.Skills.SMITHING, 99) }
        work(80, smith) { WorldBots.make(smith, furnace) }
        assertNotNull(furnace.station, "no furnace found at Al Kharid")
        assertEquals(5, smith.player.inventory.getAmount(2357), "gold bars: ${smith.task} at ${smith.player.location}, furnace ${furnace.station?.location}, leg ${smith.memory["w:leg"]}")
        assertEquals("back", smith.memory["w:leg"], "with nothing left to smelt it heads for the bank")
        // and a cook with five raw shrimps at the Al Kharid range cooks them all (some may burn)
        val range = WorldBots.Make(core.game.node.entity.skill.Skills.COOKING, Location(3272, 3181, 0))
        val cook = WorldBots.spawn(Location(3274, 3183, 0)).also { it.player.inventory.clear(); it.player.inventory.add(Item(317, 5)); level(it, core.game.node.entity.skill.Skills.COOKING, 99) }
        work(80, cook) { WorldBots.make(cook, range) }
        assertNotNull(range.station, "no range found at Al Kharid")
        assertEquals(0, cook.player.inventory.getAmount(317), "raw shrimps left: ${cook.task} at ${cook.player.location}, range ${range.station?.location} ${range.station?.id}")
        assertEquals(5, cook.player.inventory.getAmount(315) + cook.player.inventory.getAmount(7954), "cooked or burnt")
    }

    @Test
    fun a_traveller_walks_to_another_town_only_while_a_person_could_see_it() {
        val varrock = WorldBots.HOMES.first { it.name == "varrock" }
        val bot = WorldBots.spawn(varrock.centre)
        bot.memory["w:home"] = varrock
        bot.memory["w:stay"] = GameWorld.ticks - 1
        MinigameBots.enabledOverride = true; MinigameBots.countOverride["world"] = 0
        try {
            // Given its stay is over, Then it picks a town in walking reach, and with nobody about it stays put
            WorldBots.road(bot, varrock)
            val to = bot.memory["w:to"] as WorldBots.Home
            assertTrue(to !== varrock && to.centre.withinDistance(varrock.centre, 230), "bound for ${to.name}")
            repeat(10) { WorldBots.organise(); WorldBots.road(bot, varrock); TestUtils.advanceTicks(1, false) }
            assertEquals(varrock.centre, bot.player.location, "it walked with nobody to see it")
            // When a person is near, Then it sets off; and arrived, the other town is its home
            TestUtils.getMockPlayer("onlooker").use { person ->
                person.location = varrock.centre.transform(3, 0, 0)
                repeat(20) { WorldBots.organise(); WorldBots.road(bot, varrock); TestUtils.advanceTicks(1, false) }
                assertNotEquals(varrock.centre, bot.player.location, "it never set off")
                bot.player.location = to.centre; person.location = to.centre.transform(3, 0, 0)
                WorldBots.organise()
                bot.nextAct = 0
                WorldBots.road(bot, varrock)
                assertSame(to, WorldBots.home(bot))
            }
        } finally { MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear() }
    }

    /** The cost bound: residents nobody can see do nothing (no walk, no pulse), so a tick with the full population asleep is a loop over them. */
    @Test
    fun the_full_population_stands_still_while_nobody_is_near() {
        MinigameBots.enabledOverride = true; MinigameBots.countOverride["world"] = WorldBots.DEFAULT
        // players other tests left logged in stand wherever those tests put them, some near a home: nobody is near here
        core.game.world.repository.Repository.players.filter { !it.isArtificial }.forEach { it.location = core.game.world.map.Location.create(1900, 5000, 0) }
        try {
            repeat(400) { if (WorldBots.bots.size < WorldBots.DEFAULT) { WorldBots.tick(); TestUtils.advanceTicks(1, false) } }
            assertEquals(WorldBots.DEFAULT, WorldBots.bots.size)
            assertEquals(WorldBots.HOMES.size, WorldBots.bots.map { WorldBots.home(it) }.distinct().size, "every home has residents")
            val before = WorldBots.bots.associate { it.name to it.player.location }
            repeat(60) { WorldBots.tick(); TestUtils.advanceTicks(1, false) }
            for (b in WorldBots.bots) {
                assertEquals(before[b.name], b.player.location, "${b.name} (${b.profile.role}) moved with nobody near")
                assertFalse(b.player.pulseManager.hasPulseRunning(), "${b.name} (${b.profile.role}, ${WorldBots.home(b).name}) is doing something with nobody near: ${b.player.pulseManager.current?.javaClass?.name}")
            }
        } finally { MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear() }
    }

    @Test
    fun a_grand_exchange_resident_places_a_small_offer_within_the_budget() {
        val q = BotTrade.quote(LOBSTER)
        val bot = resident(0, 500)
        BotBudget.TRADE.limitOverride = 1_000_000; BotBudget.TRADE.reset()
        val placed = BotExchange.place(bot)
        assertNotNull(placed, "no offer placed")
        val o = placed!!.offer
        assertTrue(o.sell && o.itemID == LOBSTER && o.offeredValue == q.sell)
        assertTrue(o.amount in 1..500 && o.amount.toLong() * q.sell <= BotExchange.SMALL.coerceAtLeast(q.sell.toLong()), "a small offer: ${o.amount}")
        assertEquals(500 - o.amount, bot.player.inventory.getAmount(BotTrade.carried(LOBSTER)), "the lobsters left its pack")
        assertEquals(1_000_000L - o.amount.toLong() * q.guide, BotBudget.TRADE.left)
        assertTrue(GrandExchange.pendingOffers.contains(o), "the offer went to the exchange")
        // nothing left of the hour: no offer, and its goods stay
        BotBudget.TRADE.limitOverride = 0
        assertNull(BotExchange.place(bot))
        assertEquals(500 - o.amount, bot.player.inventory.getAmount(BotTrade.carried(LOBSTER)))
    }

    @Test
    fun a_crowd_resident_gives_up_a_spot_it_cannot_reach() {
        val bot = resident(0, 0)
        bot.memory["crowd:habit"] = platform.bots.minigames.Crowd.Habit.IDLER
        val nowhere = Location(3165, 3485, 1) // no way to it from the ground floor
        bot.memory["crowd:spot"] = nowhere; bot.memory["crowd:spotAt"] = GameWorld.ticks
        TestUtils.getMockPlayer("crowd-watcher").use { person ->
            person.location = GE
            val home = WorldBots.home(bot)
            repeat(platform.bots.minigames.Crowd.SPOT_TICKS + 80) { if (bot.memory["crowd:spot"] == nowhere) { home.crowd.think(bot, WorldBots, listOf(bot)); GameWorld.pulse() } }
            assertNotEquals(nowhere, bot.memory["crowd:spot"], "it still walks for a spot it cannot reach")
        }
    }

    /** The homes' trips were placed partly from memory: each mining or woodcutting trip has its rocks or trees, and each furnace or range is there. */
    @Test
    fun every_residents_trip_finds_its_rocks_trees_furnace_or_range() {
        for (h in WorldBots.HOMES) for (t in h.trips) {
            val nodes = platform.bots.minigames.Scan.objects(t.at.x - t.radius, t.at.y - t.radius, t.at.x + t.radius, t.at.y + t.radius, t.at.z) {
                when (t.skill) {
                    core.game.node.entity.skill.Skills.MINING -> content.skill.mining.MiningNode.forId(it.id) != null
                    core.game.node.entity.skill.Skills.WOODCUTTING -> content.skill.woodcutting.WoodcuttingNode.forId(it.id) != null
                    else -> true
                }
            }
            assertTrue(nodes.isNotEmpty(), "${h.name}: nothing for skill ${t.skill} within ${t.radius} of ${t.at}")
            t.make?.let { assertNotNull(WorldBots.station(it), "${h.name}: no ${if (it.skill == core.game.node.entity.skill.Skills.SMITHING) "furnace" else "range"} near ${it.at}") }
        }
    }
}
