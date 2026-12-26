package content

import content.interfaces.banksort.BankPlan
import content.interfaces.banksort.Block
import content.interfaces.banksort.Cell
import content.interfaces.banksort.Piece
import content.interfaces.banksort.Setup
import content.interfaces.banksort.Tab
import content.interfaces.banksort.Tabs
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.random.Random

/**
 * Where Sort puts a bank (content.interfaces.banksort.BankPlan), against the approved design's own answers for its bank of 383 items
 * (src/test/resources/banksort/bank-plan.json: the items' facts, and 54 setups with every tab, block and cell), and over random banks.
 */
class BankPlanTest {
    /** One setup of the design's bank and what it answers, for the pieces [piece] makes of its items (an item's index in the data, its facts, whether it is owned); [ids]: an index to that piece's id. */
    class Case(val name: String, private val json: JSONObject, items: List<List<Any?>>, private val ids: (Int) -> Int, piece: (Int, List<Any?>, Boolean) -> Piece) {
        private fun map(of: JSONObject, key: String) = (of[key] as? JSONObject).orEmpty().map { (k, v) -> k.toString() to v }.toMap()
        private val asked = json["setup"] as JSONObject
        private val only = (json["only"] as? JSONArray)?.map { (it as Long).toInt() }?.toSet()
        val pieces = items.mapIndexedNotNull { i, item ->
            val state = item[8]
            if (state == "l" && json["all"] != true || only != null && i !in only && state != "n") null else piece(i, item, state != "n")
        }
        val setup: Setup = BankPlan.style(listOf("combat", "skills", "wall", "value").indexOf(asked["style"]), pieces, Setup(auto = asked["auto"] == true, missing = asked["miss"] == true)).apply {
            (json["own"] as? JSONArray)?.forEachIndexed { i, groups ->
                ownTabs.tabs.add(Tab(100 + i, groups = (groups as JSONArray).map { it.toString() }.toMutableList()))
                ownTabs.free.removeAll(ownTabs.tabs.last().groups)
            }
            layout.clear()
            map(asked, "shape").forEach { (k, v) -> layout[k] = (v as Long).toInt() }
            map(asked, "dir").forEach { (k, v) -> if (v == true) turned.add(k) }
            map(asked, "best").forEach { (k, v) -> gold[k] = v == 1L }
            map(asked, "moved").forEach { (k, v) -> moved[ids(k.toInt())] = v.toString() }
            map(asked, "pins").forEach { (k, v) -> pins[k] = (v as JSONObject).map { (i, to) -> ids(i.toString().toInt()) to (to as Long).toInt() }.toMap().toMutableMap() }
        }

        /** How [answer]'s tabs, blocks and cells differ from the design's, a line each; none when they agree. */
        fun differences(): List<String> {
            val index = (0 until 383).associateBy(ids)
            val out = ArrayList<String>()
            fun same(what: String, expected: Any?, actual: Any?) { if (expected != actual) out.add("$name, $what:\n  expected $expected\n  was      $actual") }
            same("tabs", (json["tabs"] as JSONArray).toList(), setup.tabs.tabs.map { it.groups.joinToString(" ") })
            same("free", json["free"], setup.tabs.free.joinToString(" "))
            val expected = (json["sections"] as JSONArray).map { it as JSONArray }
            val plan = BankPlan.plan(pieces, setup).filter { it.tab != null || setup.tabs.free.isNotEmpty() }
            same("sections", expected.size, plan.size)
            expected.zip(plan).forEachIndexed { s, (blocks, section) ->
                same("section $s blocks", blocks.map { (it as JSONObject)["groups"] }, section.blocks.map { it.groups.joinToString(" ") })
                blocks.zip(section.blocks).forEach { (block, was) ->
                    val rows = (block as JSONObject)["cells"].toString().split(" ").filter { it.isNotEmpty() }.chunked(10)
                    val mine = was.cells.map { token(it, index) }.chunked(10)
                    for (r in 0 until maxOf(rows.size, mine.size)) same("section $s \"${block["groups"]}\" row $r", rows.getOrNull(r)?.joinToString(" "), mine.getOrNull(r)?.joinToString(" "))
                }
            }
            return out
        }

        private fun token(cell: Cell, index: Map<Int, Int>): String {
            val piece = cell.piece
            val by = if (piece == null) "_" else index[piece.id].toString() + (if (cell.copy) "c" else "") + (if (!piece.owned) "o" else "") +
                (if (!cell.copy && setup.pins.values.any { piece.id in it }) "p" else "")
            return by + (cell.edge ?: "")
        }
    }

    companion object {
        private val data = JSONParser().parse(File("src/test/resources/banksort/bank-plan.json").readText()) as JSONObject
        val items: List<List<Any?>> = (data["items"] as JSONArray).map { (it as JSONArray).toList() }
        fun cases(ids: (Int) -> Int, piece: (Int, List<Any?>, Boolean) -> Piece) = (data["cases"] as JSONArray).map { it as JSONObject }.map { Case(it["name"].toString(), it, items, ids, piece) }

        private fun int(value: Any?) = (value as Number).toInt()
        /** An item of the design's, as its own facts say. */
        fun piece(i: Int, x: List<Any?>, owned: Boolean) = Piece(i, x[0].toString(), int(x[1]), x[2].toString(), x[3].toString(), int(x[4]), int(x[5]), int(x[6]), (x[7] as Number).toDouble(),
            int(x[9]), int(x[10]), int(x[11]), owned)
        val all = items.mapIndexed { i, x -> piece(i, x, x[8] != "n") }
    }

    @Test fun everyCellIsWhereTheDesignPutsIt() {
        val cases = cases({ it }, ::piece)
        assertEquals(54, cases.size)
        val wrong = cases.map { it.differences() }
        println("bank plan: ${wrong.count { it.isEmpty() }} of ${cases.size} setups agree")
        assertTrue(wrong.all { it.isEmpty() }) { "\n" + wrong.flatten().take(40).joinToString("\n") }
    }

    // ---- what holds for any bank

    /** Some of the design's items, with more of the same kinds under other names (sets of many pieces, several capes of a skill). */
    private fun bank(random: Random, size: Int): List<Piece> = (0 until size).map { i ->
        val like = all[random.nextInt(all.size)]
        Piece(1000 + i, like.name, random.nextInt(1, 5000), like.kind, like.set, like.slot, like.level, like.price, like.order + random.nextInt(3), like.melee, like.ranged, like.magic, random.nextInt(12) > 0)
    }

    private fun setup(random: Random, pieces: List<Piece>): Setup {
        val style = random.nextInt(4)
        val groups = BankPlan.groups(style)
        val setup = BankPlan.style(style, pieces, Setup(style, random.nextBoolean(), random.nextBoolean()))
        for (group in groups) {
            if (random.nextInt(3) == 0) setup.layout[group.key] = random.nextInt(group.layouts.size)
            if (random.nextInt(5) == 0) setup.turned.add(group.key)
        }
        for (style in listOf("melee", "ranged", "magic")) setup.gold[style] = random.nextInt(4) > 0
        repeat(random.nextInt(5)) {
            val groups = (0 until random.nextInt(1, 5)).mapNotNull { setup.ownTabs.free.randomOrNull(random)?.also(setup.ownTabs.free::remove) }
            setup.ownTabs.tabs.add(Tab(100 + it, groups = groups.toMutableList()))
        }
        val tabs = setup.tabs.tabs.map { "@" + it.key } + "@0" + "@77" // the last: a tab that is gone
        repeat(random.nextInt(6)) { setup.moved[pieces.random(random).id] = if (random.nextBoolean()) groups.random(random).key else tabs.random(random) }
        return setup
    }

    private fun forRandomBanks(times: Int, check: (Random, List<Piece>, Setup, (Piece) -> Int) -> Unit) = repeat(times) { seed ->
        val random = Random(seed)
        val pieces = bank(random, random.nextInt(1, 497))
        val setup = setup(random, pieces)
        val keys = setup.ownTabs.tabs.map { it.key } + 0
        val at = pieces.associateWith { keys.random(random) }
        try { check(random, pieces, setup, at::getValue) } catch (e: Throwable) { throw AssertionError("bank $seed: ${e.message}", e) }
    }

    private fun cells(pieces: List<Piece>, setup: Setup, now: (Piece) -> Int) = BankPlan.plan(pieces, setup, now).flatMap { it.blocks }.flatMap(Block::cells)

    @Test fun everyOwnedPieceIsInOneCellAndNoRowTrailsOff() = forRandomBanks(400) { _, pieces, setup, now ->
        val plan = BankPlan.plan(pieces, setup, now)
        val real = plan.flatMap { it.blocks }.flatMap(Block::cells).filter { it.piece != null && !it.copy }.map { it.piece!! }
        assertEquals(pieces.filter { it.owned }.map { it.id }.sorted(), real.filter { it.owned }.map { it.id }.sorted())
        assertEquals(real.size, real.toSet().size, "an outline stands once too")
        if (!setup.missing) assertTrue(real.all { it.owned }, "outlines only with Missing on")
        for (block in plan.flatMap { it.blocks }) assertTrue(block.cells.isEmpty() || block.cells.last().piece != null, "no empty cells at a block's end")
        for (cell in plan.flatMap { it.blocks }.flatMap(Block::cells)) if (cell.piece != null && !cell.copy) assertEquals(BankPlan.groupOf(cell.piece!!, setup, pieces), cell.group)
    }

    @Test fun aPieceWhoseGroupHasNoTabStaysInItsTab() = forRandomBanks(200) { _, pieces, setup, now ->
        val tabbed = setup.tabs.tabs.flatMap { it.groups }.toSet()
        for (section in BankPlan.plan(pieces, setup, now)) for (cell in section.blocks.flatMap(Block::cells)) {
            val piece = cell.piece ?: continue
            if (cell.copy || !piece.owned) continue
            val key = section.tab?.key ?: 0
            when {
                cell.group.startsWith("@") -> assertEquals(cell.group, "@$key")
                cell.group in tabbed -> assertTrue(cell.group in section.tab!!.groups)
                else -> assertEquals(if (setup.auto) 0 else now(piece), key, piece.name)
            }
        }
    }

    @Test fun aPieceMovedByHandIsAtItsCellAndTheSameBankGivesTheSamePlan() = forRandomBanks(200) { random, pieces, setup, now ->
        val before = cells(pieces, setup, now).filter { it.piece?.owned == true && !it.copy }
        val chosen = before.shuffled(random).distinctBy { it.run }.take(4) // one of a run each: two may ask for one cell
        for (cell in chosen) setup.pins.getOrPut(cell.run) { HashMap() }[cell.piece!!.id] = random.nextInt(before.count { it.run == cell.run })
        val after = cells(pieces, setup, now)
        for (cell in chosen) assertEquals(setup.pins.getValue(cell.run)[cell.piece!!.id], after.single { it.piece === cell.piece && !it.copy }.at, cell.piece!!.name)
        fun text(cells: List<Cell>) = cells.joinToString(" ") { "${it.piece?.id}${it.copy}${it.edge}${it.at}${it.run}" }
        assertEquals(text(after), text(cells(pieces, setup, now)))
    }

    /** Melee is split over two tabs: its gold line stands where most of it is, and shows what lies in the other as a copy. */
    @Test fun aSplitStyleLeadsWhereMostOfItIs() {
        val setup = Setup(auto = false, ownTabs = Tabs(mutableListOf(Tab(7), Tab(8)), BankPlan.groups(BankPlan.COMBAT).map { it.key }.toMutableList()))
        val melee = all.filter { it.kind == "melee" && it.owned && it.level < 80 }
        val whip = melee.single { it.name == "Abyssal whip" }
        val scimitar = melee.single { it.name == "Rune scimitar" }
        val plan = BankPlan.plan(melee, setup) { if (it === whip || it === scimitar) 8 else 7 }
        val main = plan[0].blocks.flatMap(Block::cells)
        assertTrue(main.single { it.piece === whip }.let { it.copy && it.edge == 'g' }, "the best weapon lies in another tab: a copy")
        assertEquals(listOf(whip to 'g', scimitar to null), plan[1].blocks.flatMap(Block::cells).map { it.piece to it.edge }, "and leads there, with no line of copies")
    }

    /** Someone who owns no better wears what is junk to a veteran. */
    @Test fun aBeginnersOnlyWeaponIsGear() {
        val dagger = all.single { it.name == "Iron dagger" }
        val scimitar = all.single { it.name == "Adamant scimitar" }
        val setup = BankPlan.style(BankPlan.COMBAT, listOf(dagger, scimitar))
        assertEquals(listOf("junk", "melee"), listOf(dagger, scimitar).map { BankPlan.groupOf(it, setup, listOf(dagger, scimitar)) })
        assertEquals("junk", BankPlan.groupOf(scimitar, setup, all.filter { it.owned }))
    }

    @Test fun aBankWithTooLittleForTabsHasEachGroupOnce() {
        for (n in 5..40) for (style in 0..3) {
            val made = BankPlan.style(style, bank(Random(n), n)).autoTabs
            assertEquals(BankPlan.groups(style).map { it.key }.sorted(), (made.tabs.flatMap { it.groups } + made.free).sorted(), "$n items, style $style")
        }
    }

    @Test fun aFullBankIsPlannedInAFewMilliseconds() {
        val pieces = bank(Random(1), 496)
        val setups = (0 until 40).map { setup(Random(it), pieces) }
        repeat(20) { for (setup in setups) BankPlan.plan(pieces, setup) }
        val times = (0 until 400).map { val t = System.nanoTime(); BankPlan.plan(pieces, setups[it % setups.size]); System.nanoTime() - t }.sorted()
        println("bank plan: 496 items in ${times[times.size / 2] / 1000} us, the slowest twentieth ${times[times.size * 19 / 20] / 1000} us")
        assertTrue(times[times.size / 2] < 5_000_000, "the middle time was ${times[times.size / 2] / 1000} us")
    }
}
