package tests

import TestUtils
import com.moandjiezana.toml.Toml
import core.api.utils.WeightBasedTable
import core.api.utils.WeightedItem
import core.game.system.config.ServerConfigParser
import platform.scaling.Drops
import platform.scaling.Preset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Drops: allow-listed entries x the preset's multiplier, capped at 1 in 4, clues floored; the table still sums to its total. */
class DropsTest {
    // the world's item values (Values.apply, the Grand Exchange's startup): what a rare's worth is judged by
    companion object { init { TestUtils.preTestSetup(); if (platform.market.Values.version == null) platform.market.Values.apply() } }

    private fun <T> at(preset: String, block: () -> T): T =
        try { Preset.apply(Toml().read("[world]\npreset = \"$preset\"")); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    private fun chances(vararg entries: Pair<Int, Double>): List<Double> {
        val items = entries.map { WeightedItem(it.first, 1, 1, it.second) }
        val total = entries.sumOf { it.second }
        val w = Drops.weights(items, total) ?: return entries.map { it.second / total }
        assertEquals(total, w.sum(), 1e-9)
        return w.map { it / total }
    }

    @Test fun expressBoostsRaresUpToTheCap() = at("express") {
        // a whip at 1/512 among bones: 10 times as often, the bones give it up
        val (whip, bones) = chances(Items.ABYSSAL_WHIP_4151 to 1.0, Items.BONES_526 to 511.0)
        assertEquals(10.0 / 512, whip, 1e-9)
        assertEquals(1 - 10.0 / 512, bones, 1e-9)
        // coins keep their rate, rare or not: coin_drops (the amount) is the whole of the coin dial
        assertEquals(0.1, chances(Items.COINS_995 to 1.0, Items.BONES_526 to 9.0)[0], 1e-9)
        assertEquals(1.0 / 512, chances(Items.COINS_995 to 1.0, Items.BONES_526 to 511.0)[0], 1e-9)
        // a clue at 1/1000 is floored at 1/32
        assertEquals(1.0 / 32, chances(WeightBasedTable.SLOT_CLUE_HARD to 1.0, Items.BONES_526 to 999.0)[0], 1e-9)
        // a charm table's "nothing" (0) is not boosted, its charms are
        val (nothing, gold) = chances(0 to 90.0, Items.GOLD_CHARM_12158 to 10.0)
        assertEquals(0.25, gold, 1e-9)
        assertEquals(0.75, nothing, 1e-9)
    }

    /** [item]'s chance in [npc]'s table at the current preset, and its base chance. */
    private fun inTable(npc: Int, item: Int): Pair<Double, Double> {
        val table = core.cache.def.impl.NPCDefinition.forId(npc).dropTables.table
        val i = table.indexOfFirst { it.id == item }
        val w = Drops.weights(table, table.totalWeight)
        return (w?.get(i) ?: table[i].weight) / table.totalWeight to table[i].weight / table.totalWeight
    }

    @Test fun expressBoostsBossUniquesNearOneInAHundred() = at("express") {
        // the spear (K'ril) and the Saradomin sword (Zilyana) sit at 1 in 90: valuable, so rares, 10 times as often
        for ((npc, item) in listOf(6203 to Items.ZAMORAKIAN_SPEAR_11716, 6247 to Items.SARADOMIN_SWORD_11730)) {
            val (now, base) = inTable(npc, item)
            assertEquals(1.0 / 90, base, 1e-4)
            assertEquals(10 * base, now, 1e-9)
        }
        // and the room they take leaves every general's godsword shards at 1 in 54
        for (npc in listOf(6203, 6247, 6222, 6260)) for (shard in listOf(Items.GODSWORD_SHARD_1_11710, Items.GODSWORD_SHARD_2_11712, Items.GODSWORD_SHARD_3_11714))
            assertEquals(1.0 / 54, inTable(npc, shard).first, 1e-5)
        // raw lobster at 1 in 64 among the Chaos Tunnels' dagannoths stays a common: it gives up share, never gains
        val (lobster, base) = inTable(2887, Items.RAW_LOBSTER_377)
        assertEquals(1.0 / 64, base, 1e-9)
        assertTrue(lobster <= base)
    }

    @Test fun aRareTheTableHasNoRoomToBoostKeepsItsRate() = at("express") {
        // eight whips at 1 in 100: five boosts to 1 in 10 fill half the rest, a sixth comes from the bones' room (they
        // keep 41%); the other two keep 1 in 100, not less
        val c = chances(*Array(8) { Items.ABYSSAL_WHIP_4151 to 1.0 }, Items.BONES_526 to 92.0)
        for (i in 0 until 6) assertEquals(0.1, c[i], 1e-9)
        for (i in 6 until 8) assertEquals(0.01, c[i], 1e-9)
    }

    /** The weights before uniques counted by value: what no boosted entry may fall below. */
    private fun before(items: List<WeightedItem>, total: Double): DoubleArray {
        val p = DoubleArray(items.size) { items[it].weight / total }
        val special = setOf(Items.GOLD_CHARM_12158, Items.GREEN_CHARM_12159, Items.CRIMSON_CHARM_12160, Items.BLUE_CHARM_12163,
            WeightBasedTable.SLOT_CLUE_EASY, WeightBasedTable.SLOT_CLUE_MEDIUM, WeightBasedTable.SLOT_CLUE_HARD, WeightBasedTable.SLOT_RDT)
        val clues = setOf(WeightBasedTable.SLOT_CLUE_EASY, WeightBasedTable.SLOT_CLUE_MEDIUM, WeightBasedTable.SLOT_CLUE_HARD)
        val order = items.indices.filter { val id = items[it].id; id != 0 && id != Items.COINS_995 && (p[it] <= Drops.RARE || id in special) }
            .sortedByDescending { if (items[it].id in special) Long.MAX_VALUE else core.cache.def.impl.ItemDefinition.forId(items[it].id).value.toLong() }
        val target = p.copyOf(); val boosted = BooleanArray(items.size)
        var gained = 0.0; var share = 0.0
        for (i in order) {
            var t = maxOf(p[i], minOf(p[i] * Drops.multiplier, if (Drops.cap > 0) 1.0 / Drops.cap else 1.0))
            if (items[i].id in clues && Drops.clueFloor > 0) t = maxOf(t, 1.0 / Drops.clueFloor)
            val g = t - p[i]
            if (g <= 0 || gained + g > 0.5 * (1.0 - share - p[i])) continue
            boosted[i] = true; target[i] = t; gained += g; share += p[i]
        }
        val rest = 1.0 - share
        if (gained <= 0 || rest <= gained) return p
        return DoubleArray(items.size) { if (boosted[it]) target[it] else p[it] * (rest - gained) / rest }
    }

    @Test fun noBoostedEntryComesLessOftenThanBefore() = at("express") {
        // every NPC's main, charm and tertiary table: an entry boosted before keeps at least that rate
        val parts = listOf("charmDrops", "tertiaryDrops").map { core.api.utils.NPCDropTable::class.java.getDeclaredField(it).apply { isAccessible = true } }
        val tables = core.cache.def.impl.NPCDefinition.getDefinitions().values.map { it.dropTables.table }.distinct()
            .flatMap { t -> listOf<WeightBasedTable>(t) + parts.map { it.get(t) as WeightBasedTable } }.filter { it.totalWeight > 0 }
        assertTrue(tables.size > 300)
        for (t in tables) {
            val was = before(t, t.totalWeight)
            val now = Drops.weights(t, t.totalWeight)?.map { it / t.totalWeight } ?: t.map { it.weight / t.totalWeight }
            for (i in t.indices) if (was[i] > t[i].weight / t.totalWeight * (1 + 1e-9))
                assertTrue(now[i] >= was[i] * (1 - 1e-9), "${t[i].id} at 1 in ${1 / was[i]} now 1 in ${1 / now[i]}")
        }
    }

    @Test fun raresRolledOutsideTablesAreBoosted() {
        at("express") {
            assertEquals(10.0 / 50, Drops.chance(50), 1e-9) // a defender: 1 in 5
            assertEquals(10.0 / 102, Drops.chance(102), 1e-9) // a Barrows piece with all six brothers
        }
        at("authentic") { assertEquals(1.0 / 50, Drops.chance(50), 1e-9) }
    }

    @Test fun expressDropsTenTimesTheCoins() = at("express") {
        assertEquals(1000, Drops.coins(core.game.node.item.Item(org.rs09.consts.Items.COINS_995, 100)).amount)
        assertEquals(100, Drops.coins(core.game.node.item.Item(org.rs09.consts.Items.BONES_526, 100)).amount)
    }

    /** A table built mid-episode (Pickpockets', first used at a Talk-to) leaves gameplay's seeded generator where it was. */
    @Test fun buildingATableDrawsNothingFromGameplaysGenerator() {
        val rng = core.tools.RandomFunction.RANDOM
        rng.setSeed(42L); val expected = rng.nextLong()
        rng.setSeed(42L)
        WeightBasedTable.create(WeightedItem(Items.BONES_526, 1, 1, 10.0), WeightedItem(Items.COINS_995, 1, 5, 5.0), WeightedItem(Items.ABYSSAL_WHIP_4151, 1, 1, 1.0))
        assertEquals(expected, rng.nextLong())
    }

    @Test fun aDropsAmountReachesItsMost() {
        val rolled = (1..400).map { WeightedItem(Items.COINS_995, 1, 3, 1.0).getItem().amount }.toSet()
        assertEquals(setOf(1, 2, 3), rolled)
    }

    @Test fun authenticLeavesTablesAlone() = at("authentic") {
        assertNull(Drops.weights(listOf(WeightedItem(Items.ABYSSAL_WHIP_4151, 1, 1, 1.0), WeightedItem(Items.BONES_526, 1, 1, 511.0)), 512.0))
    }
}
