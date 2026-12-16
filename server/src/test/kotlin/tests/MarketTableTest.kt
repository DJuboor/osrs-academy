package tests

import TestUtils
import com.moandjiezana.toml.Toml
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.ge.PriceIndex
import core.game.shops.Shops
import core.plugin.ClassScanner
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import platform.market.BotMarket
import platform.market.BuyLimit
import platform.market.Classes
import platform.scaling.Batching
import platform.scaling.Preset
import java.io.File

/**
 * The economy Bench's item table (research/rl/rs_rl/market_items.json), read from the server's own rules on a new
 * Express world: for each item of the Bench's market ([ITEMS]) its value, guide, buy limit, the bots' classes, a coin
 * shop's price, the batch's cap on what the bots pay (Batching.faucet), alchemy, and the backstop's bid, ask and hourly
 * cap at the starting guide, what the world uses of it over what it makes (platform.market.Flows); Express's market dials; and every recipe (platform.market.Recipes, at Express's batch, doses
 * and rune saving) whose inputs and outputs are all in the market. Written to target/market-items.json; the simulator
 * (rs_rl.market) reads the copy beside it and checks its backstop prices against the ones here.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS) class MarketTableTest {
    companion object {
        private const val DB = "market_table_test.db"
        private const val GE = "market_table_ge/"
        /** The Bench's market: food, logs and bows, ores and bars, a herb's chain, gems, dragonhide, runes, bones and arrows. */
        val ITEMS = listOf(
            383, 385, 377, 379, 7944, 7946, 371, 373,
            1515, 1513, 66, 70, 855, 859, 1777, 1779,
            440, 453, 447, 449, 451, 2353, 2359, 2361, 2363, 2, 1127,
            207, 257, 227, 99, 231, 2434,
            1623, 1607, 1617, 1601, 1631, 1615,
            1753, 1745, 1135, 1065, 1099,
            561, 563, 560, 565, 554, 556,
            536, 532,
            892, 44, 53, 52, 314,
        )
        val DIALS = listOf("tick_ms", "batch", "potion_doses", "rune_saving", "ge_bot_bid", "ge_bot_premium", "ge_bot_hourly_cap", "ge_tax", "payout_cap")
        init {
            TestUtils.preTestSetup()
            ClassScanner.scanClasspath(); ClassScanner.loadPureInterfaces(); ClassScanner.loadSideEffectfulPlugins()
            if (Shops.shopsById.isEmpty()) Shops().startup()
            File(DB).delete(); GEDB.init(DB)
            File(GE).deleteRecursively(); core.ServerConstants.GRAND_EXCHANGE_DATA_PATH = GE
            Preset.apply(Toml().read("[world]\npreset = \"express\""))
            // GrandExchange.startup's steps on a new Express world
            platform.market.Values.apply(); content.skill.herblore.Overload.price(); Batching.apply(); platform.market.Values.ensureGuides(); platform.market.Values.resetGuides()
            BotMarket.correctOutliers()
            Classes.valuesChanged()
        }
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete(); File(GE).deleteRecursively() }
    }

    private fun item(id: Int): Map<String, Any?> {
        val def = ItemDefinition.forId(id)
        return linkedMapOf(
            "id" to id, "name" to def.name, "value" to def.value, "guide" to PriceIndex.getValue(id), "limit" to BuyLimit.limit(id),
            "kind" to BotMarket.cls(id).name.lowercase(), "kind_buying" to BotMarket.cls(id, buying = true).name.lowercase(),
            "shop" to Classes.shopPrice[id], "faucet" to Batching.faucet(id), "batched" to (id in Batching.priced && Batching.batch > 1),
            "high_alch" to def.getAlchemyValue(true), "low_alch" to def.getAlchemyValue(false),
            "bid" to BotMarket.bid(id), "ask" to BotMarket.ask(id), "cap_per_hour" to BotMarket.capPerHour(id),
            "balance" to platform.market.Flows.balance(id),
        )
    }

    @Test fun table() {
        val market = ITEMS.toSet()
        val items = ITEMS.map { item(it) }
        val recipes = platform.market.Recipes.all.filter { r -> r.inputs.all { it.id == 995 || it.id in market } && r.made().all { it.first in market } }.map { r ->
            linkedMapOf("name" to r.name, "level" to r.level, "ticks" to r.ticks(),
                "inputs" to r.used().map { listOf(it.first, it.second) }, "outputs" to r.made().map { listOf(it.first, it.second) })
        }
        val doc = linkedMapOf("preset" to "express", "dials" to DIALS.associateWith { Preset.dials[it] }, "items" to items, "recipes" to recipes)
        File("target").mkdirs()
        File("target/market-items.json").writeText(JSONValue.toJSONString(doc) + "\n")
        for (i in items) {
            assertTrue((i["guide"] as Int) > 0 && (i["limit"] as Int) > 0, "${i["name"]} (${i["id"]}) is listed on the exchange: $i")
            assertEquals("commodity", i["kind"], "${i["name"]} (${i["id"]}) is a commodity to the bots")
        }
        assertTrue(recipes.size >= 10, "recipes within the market: ${recipes.size}")
        // the world's makers and users split each item's flow its own way: a raw material many recipes take leans to its users, a finished good to its makers
        val balance = items.associate { it["id"] as Int to it["balance"] as Double }
        println("balance: " + items.joinToString { "${it["name"]} ${"%.2f".format(it["balance"])}" })
        assertTrue(balance.values.all { it in platform.market.Flows.LOW..platform.market.Flows.HIGH } && balance.values.toSet().size > 5, "balances $balance")
        assertTrue(balance[453]!! > 1 && balance[1127]!! < 1, "coal ${balance[453]}, rune platebody ${balance[1127]}")
    }
}
