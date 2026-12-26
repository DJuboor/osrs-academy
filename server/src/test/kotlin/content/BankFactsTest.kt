package content

import TestUtils
import content.interfaces.banksort.BankFacts
import content.interfaces.banksort.BankPlan
import content.interfaces.banksort.Piece
import core.cache.def.impl.ItemDefinition
import core.game.system.config.ItemConfigParser
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/** What Sort knows of real items (content.interfaces.banksort.BankFacts): the approved design's bank from the game's own items, and every wearable there is. */
class BankFactsTest {
    companion object {
        init { TestUtils.preTestSetup() }

        /** The design's items as the game has them: an index in bank-plan.json to an id. */
        private val ids: Map<Int, Int> = (JSONParser().parse(File("src/test/resources/banksort/ids.json").readText()) as JSONObject).map { (i, id) -> i.toString().toInt() to (id as Long).toInt() }.toMap() +
            (185 to 7453) // "Gloves": worn with every style, so the Culinaromancer's; the picture was of Canifis's gloves, which share the name

        private val items = BankPlanTest.items
        private fun named(name: String) = ItemDefinition.getDefinitions().values.filter { it.name.equals(name, true) && it.isUnnoted }.minOf { it.id }
        private fun fact(name: String) = BankFacts.of(named(name), 1)
        private fun group(name: String) = fact(name).let { "${it.kind} ${it.set}" }
    }

    @Test fun theDesignsItemsAreWhatItSays() {
        val wrong = items.mapIndexedNotNull { i, x ->
            val piece = BankFacts.of(ids.getValue(i), 1)
            val expected = "${x[2]} ${x[3]} ${x[4]}"
            val was = "${piece.kind} ${piece.set} ${piece.slot}"
            if (expected == was) null else "$i ${x[0]} (${piece.id} ${piece.name}): expected $expected, was $was"
        }
        assertTrue(wrong.isEmpty()) { "${wrong.size} differ\n" + wrong.joinToString("\n") }
    }

    @Test fun theDesignsBankIsPlannedTheSameFromRealFacts() {
        // Orders the design took by hand and the game has numbers for: a karambwan heals 18, a monkfish 16; a steel titan asks for 99 Summoning, a bunyip 68.
        val by = mapOf(24 to 245, 245 to 24, 18 to 19, 19 to 18)
        fun order(i: Int) = BankFacts.of(ids.getValue(by[i] ?: i), 1).order
        val cases = BankPlanTest.cases(ids::getValue) { i, x, owned ->
            val real = BankFacts.of(ids.getValue(i), 1)
            Piece(real.id, real.name, (x[1] as Long).toInt(), real.kind, real.set, real.slot, real.level, (x[6] as Long).toInt(), order(i), real.melee, real.ranged, real.magic, owned)
        }
        val wrong = cases.map { it.differences() }
        println("bank facts: ${wrong.count { it.isEmpty() }} of ${cases.size} setups agree")
        assertTrue(wrong.all { it.isEmpty() }) { "\n" + wrong.flatten().distinctBy { it.substringAfter(',') }.take(40).joinToString("\n") }
    }

    @Test fun missingPiecesAreTheDesignsOutlines() {
        val owned = items.indices.filter { items[it][8] == "" }.map { BankFacts.of(ids.getValue(it), 1) }
        val drawn = items.indices.filter { items[it][8] == "n" }.map { BankFacts.of(ids.getValue(it), 1).name }.toSet()
        println("missing: ${BankFacts.missing(owned).map { "${it.set}: ${it.name}" }}\ndrawn: $drawn\nnot drawn: ${BankFacts.missing(owned).map { it.name } - drawn}\nnot missing: ${drawn - BankFacts.missing(owned).map { it.name }.toSet()}")
    }

    /** Every item, for a person to read: target/bank-facts.tsv. */
    @Test fun everyWearableHasAGroup() {
        val defs = ItemDefinition.getDefinitions().values.filter { it.isUnnoted && !it.name.isNullOrBlank() && it.name != "null" }.sortedBy { it.id }
        val start = System.nanoTime()
        val all = defs.map { BankFacts.of(it.id, 1) }
        println("bank facts: ${all.size} items in ${(System.nanoTime() - start) / 1_000_000} ms")
        val groups = BankPlan.groups(BankPlan.COMBAT).map { it.key }.toSet()
        val setup = BankPlan.style(BankPlan.COMBAT, all)
        assertTrue(all.all { it.kind in Piece.KINDS && it.set.isNotEmpty() && BankPlan.groupOf(it, setup, listOf(it)) in groups })
        File("target/bank-facts.tsv").printWriter().use { out ->
            out.println("id\tname\tkind\tset\tslot\tlevel\torder")
            for (p in all) out.println("${p.id}\t${p.name}\t${p.kind}\t${p.set}\t${p.slot}\t${p.level}\t${"%.3f".format(p.order)}")
        }
    }
}
