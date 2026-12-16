package tests

import TestUtils
import com.moandjiezana.toml.Toml
import core.cache.def.impl.ItemDefinition
import core.game.system.config.ServerConfigParser
import platform.scaling.Batching
import platform.scaling.Preset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Batching: a making action yields the preset's batch (the extras noted), and a batched product's prices are per unit of the batch. */
class BatchingTest {
    companion object { init { TestUtils.preTestSetup(); core.game.ge.GEDB.init("ge_test.db") } } // the bots' guide is read from the exchange database (the suite's shared one)

    private fun <T> at(preset: String, block: () -> T): T =
        try { Preset.apply(Toml().read("[world]\npreset = \"$preset\"")); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    @Test fun aBatchOfBarsArrivesNoted() = at("express") {
        assertEquals(5, Batching.per(Items.IRON_BAR_2351))
        assertEquals(5, Batching.per(Items.ATTACK_POTION1_125)) // every dose
        assertEquals(1, Batching.per(Items.IRON_ORE_440))
        TestUtils.getMockPlayer("batcher").use { p ->
            p.inventory.add(core.game.node.item.Item(Items.IRON_BAR_2351))
            Batching.extra(p, Items.IRON_BAR_2351, 1)
            assertEquals(1, p.inventory.getAmount(Items.IRON_BAR_2351))
            assertEquals(4, p.inventory.getAmount(ItemDefinition.forId(Items.IRON_BAR_2351).noteId))
        }
    }

    @Test fun foodCooksABatchButABowlCooksOne() = at("express") {
        val range = core.game.node.scenery.Scenery(114, core.game.world.map.Location.create(3211, 3215, 0))
        fun cook(raw: Int, cooked: Int, name: String) = TestUtils.getMockPlayer(name).use { p ->
            p.inventory.add(core.game.node.item.Item(raw))
            content.skill.cooking.StandardCookingPulse(p, range, raw, cooked, 1).cook(p, range, false, raw, cooked)
            ItemDefinition.forId(cooked).noteId.let { note -> p.inventory.getAmount(cooked) + (if (note > -1) p.inventory.getAmount(note) else 0) }
        }
        assertEquals(5, cook(Items.RAW_SHRIMPS_317, Items.SHRIMPS_315, "shrimper"))
        // five teas from one bowl would empty into five bowls
        assertEquals(1, cook(Items.NETTLE_WATER_4237, Items.NETTLE_TEA_4239, "teamaker"))
        assertEquals(1, cook(Items.BOWL_OF_WATER_1921, Items.BOWL_OF_HOT_WATER_4456, "boiler"))
    }

    @Test fun expressMakesFourDosePotions() {
        at("express") { assertEquals(Items.ATTACK_POTION4_2428, Batching.dose(Items.ATTACK_POTION3_121)) }
        at("authentic") { assertEquals(Items.ATTACK_POTION3_121, Batching.dose(Items.ATTACK_POTION3_121)) }
    }

    @Test fun authenticMakesOne() = at("authentic") {
        assertEquals(1, Batching.per(Items.IRON_BAR_2351))
        TestUtils.getMockPlayer("onebar").use { p ->
            Batching.extra(p, Items.IRON_BAR_2351, 1)
            assertEquals(0, p.inventory.getAmount(ItemDefinition.forId(Items.IRON_BAR_2351).noteId))
        }
    }

    // the cache's alchemy, as the test world (batch 1) pays it
    private val cacheAlchemy = ItemDefinition.forId(Items.IRON_BAR_2351).let { it.getAlchemyValue(true) to it.getAlchemyValue(false) }

    @Test fun pricesArePerUnitOfTheBatch() = at("express") {
        val def = ItemDefinition.forId(Items.IRON_BAR_2351)
        val value = def.value
        val (high, low) = cacheAlchemy
        val saved = Batching.priced.mapNotNull { ItemDefinition.forId(it) }.map { Triple(it, it.value, HashMap(it.handlers)) }
        try {
            Batching.apply()
            assertEquals(value / 5, def.value)
            // alchemy: the cache's 60% and 40%, held a little under what one bar's ore costs (a fifth of an
            // ore from the bots or a shop), low alchemy two thirds of high when held; never the cache figure cut by the batch
            val oreValue = ItemDefinition.forId(Items.IRON_ORE_440).value.toDouble()
            val ore = (platform.market.Classes.shopPrice[Items.IRON_ORE_440]?.let { minOf(it.toDouble(), oreValue) } ?: oreValue * 1.25) / 5
            assertEquals(ore, Batching.unitCost(Items.IRON_BAR_2351)!!, 1e-9)
            val cap = maxOf(1, (0.9 * ore).toInt())
            assertEquals(minOf(high, cap), def.getAlchemyValue(true))
            assertEquals(if (high > cap) maxOf(1, cap * 2 / 3) else low, def.getAlchemyValue(false))
            assertEquals(def.getAlchemyValue(true), ItemDefinition.forId(def.noteId).getAlchemyValue(true))
            val oreDef = ItemDefinition.forId(Items.IRON_ORE_440) // not a batched product: the cache's own
            assertEquals(Math.rint(oreDef.cost * 0.6).toInt(), oreDef.getAlchemyValue(true))
            assertEquals(def.value, platform.market.BotMarket.guide(Items.IRON_BAR_2351)) // the bots trade it at the divided value, not the full guide
        } finally {
            for ((d, v, h) in saved) { d.value = v; d.handlers.clear(); d.handlers.putAll(h) }
        }
    }
}
