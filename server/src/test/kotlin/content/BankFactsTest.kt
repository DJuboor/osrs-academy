package content

import TestUtils
import content.interfaces.banksort.BankFacts
import content.interfaces.banksort.BankPlan
import content.interfaces.banksort.Piece
import core.cache.def.impl.ItemDefinition
import core.game.ge.GEDB
import core.game.ge.PriceIndex
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.market.Prices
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

    private fun missing(vararg names: String) = BankFacts.missing(names.map(::fact)).map { it.name }.toSet()

    @Test fun aSetsMissingPiecesAreOneForEachSlot() {
        assertEquals(setOf("Infinity top", "Infinity gloves"), missing("Infinity hat", "Infinity bottoms", "Infinity boots"))
        assertEquals(setOf("Rune platebody", "Rune kiteshield", "Rune boots"), missing("Rune med helm", "Rune plateskirt"))
        assertEquals(setOf("Dharok's platelegs", "Dharok's greataxe"), missing("Dharok's helm 25", "Dharok's platebody"))
        assertEquals(setOf("Void knight gloves", "Void melee helm"), missing("Void knight top", "Void knight robe"))
        assertEquals(setOf("Grimy toadflax", "Clean irit"), missing("Clean toadflax", "Grimy irit", "Clean guam", "Grimy guam"))
        assertEquals(emptySet<String>(), missing("Bandos chestplate", "Abyssal whip", "Amulet of glory(4)", "Dragon boots"))
        assertEquals(emptySet<String>(), missing("Attack hood", "Attack cape(t)", "Max cape"))
        val capes = missing("Attack cape", "Cooking hood")
        assertEquals(24 * 2 + 2 + 2 - 2, capes.size, "$capes") // a hood and a cape for each skill, Dungeoneering and quest points, but for the two there are
        assertTrue(capes.containsAll(listOf("Attack hood", "Cooking cape(t)", "Dungeoneering hood", "Quest point cape", "Hunter cape(t)")) && "Attack cape(t)" !in capes, "$capes")
        assertTrue(BankFacts.missing(listOf(fact("Rune med helm"), fact("Rune plateskirt"))).none { it.owned })
    }

    @Test fun aVersionStandsWithItsWorkingOneTheBestFirst() {
        for (versions in listOf("Dharok's helm|Dharok's helm 100|Dharok's helm 25", "Dragon dagger(p++)|Dragon dagger(p)|Dragon dagger", "Rune platebody|Rune platebody (t)",
            "Chaotic rapier|Chaotic rapier (broken)", "Vesta's longsword|Vesta's longsword (deg)|Corrupt vesta's longsword", "Amulet of glory(4)|Amulet of glory(1)", "Saradomin brew(4)|Saradomin brew(1)",
            "Toxic blowpipe|Toxic blowpipe (empty)", "Crystal bow full|Crystal bow 1/10")) {
            val pieces = versions.split('|').map(::fact)
            assertEquals(1, pieces.map { "${it.kind} ${it.set} ${it.slot}" }.toSet().size, versions)
            assertEquals(pieces.map { it.name }, pieces.sortedBy { it.order }.map { it.name })
        }
    }

    /** The gold line of [style] for a bank of [names]. */
    private fun leads(style: String, vararg names: String): Set<String> {
        val pieces = names.map(::fact)
        val plan = BankPlan.plan(pieces, BankPlan.style(BankPlan.GEAR, pieces)).flatMap { it.blocks }.flatMap { it.cells }
        return plan.filter { it.edge != null && it.piece != null && it.group == style }.map { it.piece!!.name }.toSet()
    }

    @Test fun theBestGeneralGearLeads() {
        assertEquals(setOf("Torva full helm", "Bandos chestplate", "Dragon boots", "Chaotic rapier", "Dragonfire shield", "Amulet of fury"), leads("melee", "Bandos chestplate", "Torva full helm", "Dragon boots", "Bandos boots",
            "Chaotic rapier", "Abyssal whip", "Dragonfire shield", "Dragon defender", "Amulet of fury", "Amulet of strength", "Rune full helm", "Dharok's platebody", "Full slayer helmet", "Void knight top", "Proselyte hauberk", "Santa hat"))
        assertEquals(setOf("Rune full helm", "Rune platebody"), leads("melee", "Rune full helm", "Proselyte sallet", "Rune platebody", "Proselyte hauberk")) // prayer gear is not what one fights in
        assertEquals(setOf("Armadyl helmet", "Karil's leathertop", "Ranger boots", "Rune crossbow", "Diamond bolts (e)"), leads("ranged", "Armadyl helmet", "Karil's leathertop", "Black d'hide body", "Ranger boots",
            "Rune crossbow", "Diamond bolts (e)", "Adamant bolts", "Onyx dragon bolts (e)", "Magic shortbow"))
        assertEquals(setOf("Virtus mask", "Ahrim's robetop", "Staff of light"), leads("magic", "Virtus mask", "Ahrim's hood", "Ahrim's robetop", "Mystic robe top", "Staff of light", "Ancient staff", "Zamorak robe top"))
    }

    @Test fun thingsAreWhereAPlayerLooksForThem() {
        val wrong = listOf("melee offhand|Dragon defender|Avernic defender|Divine spirit shield|Chaotic kiteshield", "melee shared|Dragon boots|Berserker ring|Fighter torso|Obsidian cape", "melee weapons|Drygore rapier|Dragon claws",
            "ranged weapons|Toxic blowpipe|Morrigan's javelin|Dark bow", "ranged shared|Ava's accumulator|Zaryte vambraces|Ranger boots", "magic shared|Holy book|Unholy book|Book of balance|Arcane spirit shield|Zamorak cape",
            "magic weapons|Master wand|Trident of the swamp|Polypore staff|Air battlestaff", "ranged arrows|Dragon arrow|Rune arrow(p++)|Cannonball|Cannon base", "ranged bolts|Onyx dragon bolts (e)|Broad-tipped bolts", "melee Slayer|Black mask (10)|Ring of slaying(8)",
            "every shared|Fire cape|Infernal cape|Omniring|Amulet of fury", "every Max|Max cape|Fire max cape", "melee Dragon|Dragon chainbody|Corrupt dragon med helm", "ranged Blue d'hide|Blue d'hide vamb",
            "tools tools|Dragon pickaxe|Magic secateurs|Brawling gloves (mining)|Lockpick|Bullseye lantern|Candle|Impling jar|Specimen brush|Waterskin(4)", "tele jewellery|Games necklace(8)|Ring of kinship|Explorer's ring 3|Skull sceptre", "quest cosmetic|Santa hat|Zamorak robe top|Team-1 cape|Black cavalier|Sled",
            "melee Gilded|Gilded platebody", "ranged Saradomin|Saradomin d'hide", "quest quest|Ghostspeak amulet|Falador shield 3|Crystal key", "runes talismans|Air tiara|Air talisman", "pouch pouches|Looting bag|Coal bag",
            "junk junk|Burnt shark|Bucket|Bronze dagger", "food drinks|Beer|Cider", "food cooked|Watermelon", "potions Serum|Serum 207 (4)|Serum 208 (4)", "seeds other|Marigolds", "wood craft|Bow string|Sapphire ring|Sinew", "other other|Mithril seeds|Crystal seed").flatMap { line ->
            val (expected, names) = line.split('|').let { it[0] to it.drop(1) }
            names.filter { group(it) != expected }.map { "$it: expected $expected, was ${group(it)}" }
        }
        assertTrue(wrong.isEmpty()) { wrong.joinToString("\n") }
    }

    @Test fun pricesAreTheBanksOwnValue() {
        GEDB.init("ge_test.db")
        listOf(4151, 385, 561).forEach(PriceIndex::allowItem)
        val values = listOf(995, 4151, 385, 386, 561, 1511, 11694, 14484).associateWith(BankFacts::price)
        assertEquals(values.mapValues { Prices.worth(listOf(it.key to 1)).toInt() }, values)
        assertEquals(1, BankFacts.of(995, 5).price)
        assertTrue(values.getValue(4151) > 0)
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
