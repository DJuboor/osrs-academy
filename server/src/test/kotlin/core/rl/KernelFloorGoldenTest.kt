package core.rl

import core.api.utils.NPCDropTable
import core.api.utils.WeightBasedTable
import core.api.utils.WeightedItem
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.NPCDefinition
import org.junit.jupiter.api.Test

/**
 * The floor's drops: what every seat boss and bodyguard drops when it dies, as the engine rolls it on
 * Express (the live world's drop dials: Drops.weights reweighs each table), held against the kernel's port
 * (research/rl/kernel/src/floor.rs) on fixed kills. floor_data.txt: each NPC's three tables (charms, tertiary, main) in id order
 * with the weights Drops.weights rolls them by, each item's worth, whether it stacks and whether it is eaten or drunk,
 * and floor_slots.txt a sub-table slot's mean worth (the kernel lays one item of that worth for it). floor_kills.txt: [KILLS] kills of
 * each, each of its tables rolled on its own forced rolls (platform.rl.Rolls: a pair from the kill and the table), and the
 * kill's food and potions written (a sub-table's item is rolled after the rest of its table, so what comes before it
 * replays; the sub-tables themselves are not ported). Its own JVM: the preset and the tables' order are its own.
 */
class KernelFloorGoldenTest {
    companion object {
        init { KernelGoldenTest }
        @org.junit.jupiter.api.AfterAll @JvmStatic fun restore() = ReplayTest.restore()
        private const val KILLS = 200
        private const val ROLLS = 20261205L
        private val SLOTS = intArrayOf(WeightBasedTable.SLOT_RDT, WeightBasedTable.SLOT_CLUE_EASY, WeightBasedTable.SLOT_CLUE_MEDIUM, WeightBasedTable.SLOT_CLUE_HARD,
            WeightBasedTable.SLOT_CELEDT, WeightBasedTable.SLOT_USDT, WeightBasedTable.SLOT_HDT, WeightBasedTable.SLOT_GDT, WeightBasedTable.SLOT_RSDT, WeightBasedTable.SLOT_ASDT)
    }

    private val g = KernelGoldenTest()

    private val fields = listOf("charmDrops", "tertiaryDrops").map { n -> NPCDropTable::class.java.getDeclaredField(n).also { it.isAccessible = true } }
    private fun tables(t: NPCDropTable): List<WeightBasedTable> = fields.map { it.get(t) as WeightBasedTable } + listOf<WeightBasedTable>(t)

    /** Table [j] of [t] rolled once: the charms or the tertiary table, or the main table alone (NPCDropTable.roll with the
     *  other two put aside for it: empty tables draw nothing). */
    private fun rollOne(t: NPCDropTable, j: Int, p: core.game.node.entity.player.Player): List<core.game.node.item.Item> {
        if (j < 2) return tables(t)[j].roll(p, 1)
        val kept = fields.map { it.get(t) }
        try { for (f in fields) f.set(t, WeightBasedTable()); return t.roll(p, 1) } finally { for ((f, v) in fields.zip(kept)) f.set(t, v) }
    }

    private fun supply(id: Int) = ItemDefinition.forId(id).inventoryOptions?.any { it.equals("Eat", true) || it.equals("Drink", true) } == true

    @Test fun theFloorsDropsAreTheGoldenFiles() {
        val preset = platform.scaling.Preset.name
        val p = TestUtils.getMockPlayer("floor")
        try {
            platform.scaling.Preset.apply(com.moandjiezana.toml.Toml().read("[world]\npreset = \"express\""))
            val npcs = platform.rl.Boss.ALL.flatMap { it.all + it.forms }.distinct().sorted()
                .filter { id -> tables(NPCDefinition.forId(id).dropTables.table).any { it.isNotEmpty() || it.guaranteedItems.isNotEmpty() } }
            val data = StringBuilder(); val kills = StringBuilder(); val items = sortedSetOf<Int>()
            for (id in npcs) {
                val ts = tables(NPCDefinition.forId(id).dropTables.table)
                // the tables in id order (the engine shuffles each as it loads: an order of its own every boot)
                for (t in ts) t.sortWith(compareBy<WeightedItem>({ it.id }, { it.weight }, { it.minAmt }, { it.maxAmt }))
                data.append("N $id ${NPCDefinition.forId(id).combatLevel}\n")
                for ((k, t) in ts.withIndex()) {
                    val w = platform.scaling.Drops.weights(t, t.totalWeight)
                    data.append("T ${"cxm"[k]} ${t.totalWeight}\n")
                    for (e in t.guaranteedItems) data.append("G ${e.id} ${e.minAmt} ${e.maxAmt}\n")
                    for ((i, e) in t.withIndex()) data.append("W ${e.id} ${e.minAmt} ${e.maxAmt} ${w?.get(i) ?: e.weight}\n")
                    for (e in t.guaranteedItems + t) if (e.id != 0 && e.id !in SLOTS) items.add(e.id)
                }
                for (k in 0 until KILLS) {
                    val got = ts.indices.map { j ->
                        platform.rl.Rolls.group(listOf(p), ROLLS + id, k * 3 + j)
                        platform.rl.Rolls.with(p) { rollOne(NPCDefinition.forId(id).dropTables.table, j, p) }
                    }.flatten().filter { it.id != 0 && supply(it.id) }
                    kills.append("K $id $k ${got.joinToString(",") { "${it.id}:${it.amount}" }.ifEmpty { "-" }}\n")
                }
            }
            for (id in items) {
                val d = ItemDefinition.forId(id)
                data.append("I $id ${core.game.node.item.Item(id).value} ${if (d.isStackable) 1 else 0} ${if (supply(id)) 1 else 0}\n")
            }
            // a sub-table's worth: the mean of 2,000 of its items (the tables loaded as the world's startup loads them); their
            // rolls are not all forced (the rare drop table shuffles with its own generator), so floor_slots.txt is held
            // within a quarter, not to the coin
            val slots = StringBuilder()
            listOf(content.data.tables.RareDropTable(), content.data.tables.GemDropTable(), content.data.tables.HerbDropTable(), content.data.tables.UncommonSeedDropTable(),
                content.data.tables.RareSeedDropTable(), content.data.tables.AllotmentSeedDropTable(), content.data.tables.CELEMinorTable()).forEach { it.startup() }
            for (s in SLOTS) {
                val one = arrayListOf(WeightedItem(s, 1, 1, 1.0))
                platform.rl.Rolls.group(listOf(p), ROLLS, 1_000_000 + s)
                val worth = platform.rl.Rolls.with(p) { (0 until 2000).sumOf { WeightBasedTable().convertWeightedItems(one, p).sumOf { it.value } } } / 2000
                slots.append("S $s $worth\n")
            }
            platform.rl.Rolls.group(listOf(p), null, 0)
            // Express's coin dials: a table's coins x coin_drops as they land, and kill_coins' pile from every kill (Drops.killCoins)
            data.append("P ${platform.scaling.Drops.coinMultiplier} ${if (platform.scaling.Preset.dials["kill_coins"] == true) 1 else 0}\n")
            g.hold("floor_data.txt", data.toString())
            g.hold("floor_kills.txt", kills.toString())
            val file = java.io.File(KernelGoldenTest.dir, "floor_slots.txt")
            if (KernelGoldenTest.regen) file.writeText(slots.toString())
            else for ((want, got) in file.readLines().zip(slots.lines())) {
                val (w, v) = want.split(" ")[2].toLong() to got.split(" ")[2].toLong()
                org.junit.jupiter.api.Assertions.assertTrue(kotlin.math.abs(w - v) <= w / 4 + 50, "floor_slots.txt: $got, held at $want")
            }
        } finally {
            platform.scaling.Preset.apply(com.moandjiezana.toml.Toml().read("[world]\npreset = \"$preset\""))
        }
    }
}
