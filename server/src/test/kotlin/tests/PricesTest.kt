package tests

import TestUtils
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.ge.GrandExchangeOffer
import core.game.ge.OfferState
import core.game.ge.PriceIndex
import core.game.node.item.Item
import platform.agent.Agents
import platform.agent.Mcp
import platform.agent.Tools
import platform.live.Live
import platform.market.BotMarket
import platform.market.Prices
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.rs09.consts.Items
import java.io.File
import java.net.URL
import java.util.concurrent.CompletableFuture

/** /api/prices and the price and value tools read the exchange's index and the bots' rules live. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class PricesTest {
    companion object {
        private const val DB = "prices_test.db"
        init {
            TestUtils.preTestSetup(); File(DB).delete(); GEDB.init(DB)
            for ((id, value) in listOf(Items.LOBSTER_379 to 200, Items.SHARK_385 to 900, Items.LOBSTER_POT_301 to 40, Items.NATURE_RUNE_561 to 250, Items.RED_PARTYHAT_1038 to 2_000_000)) {
                PriceIndex.allowItem(id)
                GEDB.run { it.createStatement().executeUpdate("UPDATE price_index SET value = $value WHERE item_id = $id") }
            }
            Prices.categories = mapOf(Items.LOBSTER_379 to listOf("Fish", "Food"), Items.SHARK_385 to listOf("Fish", "Food", "Members"),
                Items.LOBSTER_POT_301 to listOf("Tools"), Items.NATURE_RUNE_561 to listOf("Members", "Runes"), Items.RED_PARTYHAT_1038 to listOf("Rares", "Tools"))
        }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete() }
    }

    private fun offer(item: Int, price: Int, sell: Boolean) = GrandExchangeOffer().also {
        it.offerState = OfferState.REGISTERED; it.itemID = item; it.offeredValue = price; it.amount = 5
        it.timeStamp = platform.clock.GameClock.millis(); it.index = 0; it.isBot = false; it.playerUID = 4343; it.sell = sell
        it.writeNew()
    }

    @Suppress("UNCHECKED_CAST")
    private fun items(m: Map<String, Any?>) = m["items"] as List<Map<String, Any?>>

    @Test fun aPotionsDoseIsNoItemId() {
        assertEquals(setOf("Prayer potion(4)"), items(Prices.lookup("Prayer potion(4)")).map { it["name"] }.toSet())
        assertEquals(listOf(Items.SHARK_385), items(Prices.lookup("Shark (385)")).map { it["id"] })
    }

    /** The exchange is shut to an Iron Man on every path, the agents' tools too; what an offer already holds can still come out. */
    @Test fun anIronmanPlacesAndModifiesNoOffer() {
        TestUtils.getMockPlayer("ge-iron", core.game.node.entity.player.link.IronmanMode.STANDARD).use { p ->
            p.inventory.add(Item(Items.COINS_995, 10_000))
            val o = GrandExchangeOffer().also { it.itemID = Items.LOBSTER_379; it.amount = 5; it.offeredValue = 200; it.player = p }
            assertEquals(content.interfaces.StockMarket.OfferConfirmResult.Ironman, content.interfaces.StockMarket().confirmOffer(p, o, 0))
            assertEquals(10_000, p.inventory.getAmount(Items.COINS_995), "no coins taken")
            assertEquals("You can't do that as an Ironman.", platform.market.OsrsExchange.modify(p, 0, 6, 200))
        }
    }

    @Test fun anItemsEntryIsTheIndexAndTheBotsRules() {
        offer(Items.LOBSTER_379, 300, true); offer(Items.LOBSTER_379, 320, true); offer(Items.LOBSTER_379, 150, false)
        val (lobster, noted, shark) = items(Prices.of(listOf(Items.LOBSTER_379, Items.LOBSTER_380, Items.SHARK_385)))
        val def = ItemDefinition.forId(Items.LOBSTER_379)
        assertEquals(mapOf("id" to Items.LOBSTER_379, "name" to "Lobster", "guide" to 200, "botBuy" to BotMarket.buys(Items.LOBSTER_379, 200, true),
            "botSell" to BotMarket.sells(Items.LOBSTER_379, 200, true, 0), "highAlch" to def.getAlchemyValue(true), "lowAlch" to def.getAlchemyValue(false),
            "ask" to 300, "bid" to 150, "tradeable" to true), lobster)
        assertEquals(Items.LOBSTER_380, noted["id"]); assertEquals(200, noted["guide"], "a note is priced as its item")
        assertEquals(null, shark["ask"]); assertEquals(null, shark["bid"])

        val unlisted = items(Prices.of(listOf(Items.BARCRAWL_CARD_455))).single()
        assertEquals(false, unlisted["tradeable"]); assertEquals(null, unlisted["guide"]); assertEquals(null, unlisted["botBuy"])
    }

    @Test fun nameSearchIsExactFirstThenPrefix() {
        val ids = items(Prices.search("LOBSTER")).map { it["id"] }
        assertEquals(Items.LOBSTER_379, ids.first(), "the exact, listed name first")
        assertEquals(true, Items.LOBSTER_POT_301 in ids, "then names starting with it")
        assertEquals(false, Items.LOBSTER_380 in ids, "no notes")
        assertEquals(true, items(Prices.search("a")).size == 20, "at most 20")
    }

    @Test fun theFullListIsCompact() {
        val shark = items(Prices.all()).single { it["id"] == Items.SHARK_385 }
        assertEquals(setOf("id", "guide", "botBuy", "botSell", "highAlch"), shark.keys)
        assertEquals(900, shark["guide"])
    }

    @Test fun theFullListHasWhatTheSmugglerPays() {
        val pays = Prices.all()["smuggler"] as? Map<*, *>
        assertEquals(content.minigame.dungeoneering.Smuggler.pays(content.minigame.dungeoneering.Supplies.byName.getValue("Fire staff")),
            pays?.get("${content.minigame.dungeoneering.Supplies.byName.getValue("Fire staff")}"))
        assertEquals(null, pays?.get("${content.minigame.dungeoneering.Smuggler.COINS}"), "he does not buy his own coins")
        val tiers = Prices.all()["dungeonTiers"] as Map<*, *>
        assertEquals(1, tiers["${content.minigame.dungeoneering.Supplies.byName.getValue("Novite platebody")}"])
        assertEquals(11, tiers["${content.minigame.dungeoneering.Supplies.byName.getValue("Primal platebody")}"])
    }

    private fun ids(m: Map<String, Any?>) = items(m).map { it["id"] }
    private fun row(id: Int) = items(Prices.all()).single { it["id"] == id }
    private fun cost(id: Int) = (row(id)["botSell"] ?: row(id)["guide"]) as Int

    @Test fun queryMatchesPartOfTheNameAnyCase() {
        val hits = items(Prices.query(q = "OBSTE", limit = 500))
        assertEquals(true, hits.map { it["id"] }.containsAll(listOf(Items.LOBSTER_379, Items.LOBSTER_POT_301)))
        assertEquals(true, hits.all { "obste" in (it["name"] as String).lowercase() })
        assertEquals(false, Items.LOBSTER_380 in hits.map { it["id"] }, "no notes")
    }

    @Test fun queryCategoriesAreAnded() {
        assertEquals(setOf(Items.LOBSTER_379, Items.SHARK_385), ids(Prices.query(categories = listOf("Fish", "Food"))).toSet())
        assertEquals(listOf(Items.SHARK_385), ids(Prices.query(categories = listOf("Fish", "Members"))))
        assertEquals(emptyList<Any>(), ids(Prices.query(categories = listOf("Fish", "Tools"))))
    }

    @Test fun alchProfitIsHighAlchLessANatureRuneAndTheItemAtTheBotsSellPriceElseTheGuide() {
        val lobster = items(Prices.query(q = "lobster", sort = "alchProfit")).single { it["id"] == Items.LOBSTER_379 }
        assertEquals((row(Items.LOBSTER_379)["highAlch"] as Int).toLong() - cost(Items.NATURE_RUNE_561) - row(Items.LOBSTER_379)["botSell"] as Int, lobster["alchProfit"])
        assertEquals(null, row(Items.RED_PARTYHAT_1038)["botSell"], "the bots don't sell a rare")
        val hat = items(Prices.query(categories = listOf("Rares"), sort = "alchProfit")).single()
        assertEquals((hat["highAlch"] as Int).toLong() - cost(Items.NATURE_RUNE_561) - 2_000_000, hat["alchProfit"])
    }

    @Test fun marginIsBotBuyLessBotSell() {
        val shark = items(Prices.query(q = "shark", sort = "margin")).single { it["id"] == Items.SHARK_385 }
        assertEquals((shark["botBuy"] as Int).toLong() - shark["botSell"] as Int, shark["margin"])
    }

    @Test fun nullsGoLastEitherOrder() {
        for (desc in listOf(true, false))
            assertEquals(listOf(Items.LOBSTER_POT_301, Items.RED_PARTYHAT_1038), ids(Prices.query(categories = listOf("Tools"), sort = "botSell", desc = desc)), "desc=$desc")
        assertEquals(listOf(Items.SHARK_385, Items.LOBSTER_379), ids(Prices.query(categories = listOf("Fish"), sort = "guide")))
        assertEquals(listOf(Items.LOBSTER_379, Items.SHARK_385), ids(Prices.query(categories = listOf("Fish"), sort = "guide", desc = false)))
    }

    @Test fun minAndMaxFilterTheSortField() {
        assertEquals(listOf(Items.LOBSTER_379), ids(Prices.query(categories = listOf("Fish"), sort = "guide", min = 100, max = 500)))
        assertEquals(emptyList<Any>(), ids(Prices.query(categories = listOf("Rares"), sort = "botSell", min = 0)), "a null sort field fails a bound")
    }

    @Test fun pagingKeepsTheTotal() {
        val page = Prices.query(categories = listOf("Fish"), sort = "guide", limit = 1, offset = 1)
        assertEquals(2, page["total"]); assertEquals(listOf(Items.LOBSTER_379), ids(page))
    }

    @Test fun categoriesListLeavesOutMembers() {
        assertEquals(listOf(mapOf("name" to "Fish", "count" to 2), mapOf("name" to "Food", "count" to 2), mapOf("name" to "Tools", "count" to 2),
            mapOf("name" to "Rares", "count" to 1), mapOf("name" to "Runes", "count" to 1)), Prices.categoryCounts()["categories"])
    }

    @Test fun theEndpointServesTheShape() {
        Live.register()
        Mcp.start(0)
        val body = JSONValue.parse(URL("http://127.0.0.1:${Mcp.port}/api/prices?name=shark").readText()) as Map<*, *>
        val shark = (body["items"] as List<*>).first() as Map<*, *>
        assertEquals(900L, shark["guide"])
        assertEquals(true, body.containsKey("world"))
        val byId = JSONValue.parse(URL("http://127.0.0.1:${Mcp.port}/api/prices?ids=385,379").readText()) as Map<*, *>
        assertEquals(listOf(385L, 379L), (byId["items"] as List<*>).map { (it as Map<*, *>)["id"] })
        val full = JSONValue.parse(URL("http://127.0.0.1:${Mcp.port}/api/prices?full=1").readText()) as Map<*, *>
        assertEquals(900L, (full["items"] as List<*>).map { it as Map<*, *> }.single { it["id"] == 385L }["guide"])
        val bare = JSONValue.parse(URL("http://127.0.0.1:${Mcp.port}/api/prices").readText()) as Map<*, *>
        assertEquals(900L, bare["385"], "bare /api/prices stays {\"<id>\": guide}")
        val q = JSONValue.parse(URL("http://127.0.0.1:${Mcp.port}/api/prices?category=Fish&category=Members&sort=margin").readText()) as Map<*, *>
        assertEquals(1L, q["total"]); assertEquals(setOf("id", "name", "guide", "botBuy", "botSell", "highAlch", "categories", "margin"),
            ((q["items"] as List<*>).single() as Map<*, *>).keys)
        val cats = JSONValue.parse(URL("http://127.0.0.1:${Mcp.port}/api/prices/categories").readText()) as Map<*, *>
        assertEquals("Fish", ((cats["categories"] as List<*>).first() as Map<*, *>)["name"])
    }

    @Test fun priceAndValueTools() {
        @Suppress("UNCHECKED_CAST")
        val r = Tools.all.first { it.name == "price" }.run(mapOf("item" to "Shark (385)")) as Map<String, Any?>
        assertEquals(900, items(r).single()["guide"])
        @Suppress("UNCHECKED_CAST")
        val query = Tools.all.first { it.name == "price" }.run(mapOf("category" to listOf("Fish"), "sort" to "highAlch", "order" to "asc")) as Map<String, Any?>
        assertEquals(listOf(Items.LOBSTER_379, Items.SHARK_385), ids(query))
        assertEquals(listOf("name", "id", "guide", "botBuy", "botSell", "highAlch"), items(query).first().keys.toList())
        assertEquals(Prices.categoryCounts()["categories"], Tools.all.first { it.name == "price_categories" }.run(emptyMap()))

        val p = TestUtils.getMockPlayer("pricecheck")
        p.inventory.add(Item(Items.SHARK_385, 2)); p.inventory.add(Item(995, 50))
        p.bank.add(Item(Items.LOBSTER_380, 10))
        val call = CompletableFuture.supplyAsync { Tools.all.first { it.name == "value" }.run(mapOf("player" to "pricecheck")) }
        while (!call.isDone) { Agents.tick(); Thread.sleep(5) }
        assertEquals(mapOf("player" to "pricecheck", "inventory" to 1850L, "bank" to 2000L, "total" to 3850L, "ledger" to emptyMap<String, Any?>()), call.get())
    }

    /** The whole list reads the items' books on a few connections, not one or more an item (17 s a list on a live world). */
    @Test fun theWholeListOpensFewConnections() {
        val before = GEDB.db.opened; val start = System.nanoTime()
        Prices::class.java.getDeclaredField("list").apply { isAccessible = true }.set(null, null)
        val n = (Prices.all()["items"] as List<*>).size
        val opened = GEDB.db.opened - before
        println("price list: $n items, $opened connections, ${(System.nanoTime() - start) / 1_000_000} ms")
        assertTrue(n > 100 && opened < n / 10 + 10, "$opened connections for $n items")
    }
}
