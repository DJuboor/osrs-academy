package content

import TestUtils
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.StartRoom
import content.minigame.dungeoneering.Supplies
import core.ServerConstants
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** world.dg_start_one_set: one set for the whole party on the start room's tables from complexity 4, no gear in a pack. */
class DungeonStartOneSetTest {
    companion object { init { TestUtils.preTestSetup() } }

    @AfterEach fun off() { ServerConstants.DG_START_ONE_SET = false }

    private fun levels(attack: Int = 1, strength: Int = 1, ranged: Int = 1, magic: Int = 1): (Int) -> Int = { s ->
        when (s) { Skills.ATTACK -> attack; Skills.STRENGTH -> strength; Skills.RANGE -> ranged; Skills.MAGIC -> magic; else -> 1 }
    }

    private fun tierOf(name: String): Int? = listOf(Supplies.METALS, Supplies.LEATHERS, Supplies.CLOTHS, Supplies.WOODS)
        .map { l -> l.indexOfFirst { name.startsWith(it) } }.firstOrNull { it >= 0 }

    @Test fun the_set_is_the_best_style_at_its_top_tier_and_a_lower_spare() {
        for (seed in 0 until 300) {
            val s = StartRoom.party(levels(attack = 70, strength = 75, ranged = 40, magic = 30), Random(seed))
            assertEquals(1, s.armour.size); assertTrue(s.armour[0].first.startsWith("Zephyrium"), "melee 75 at its cap: ${s.armour}")
            assertEquals(1, s.primary.size, "a melee roll is one weapon"); assertEquals(5, tierOf(s.primary[0].first))
            for ((n, _) in s.secondary) tierOf(n)?.let { assertTrue(it < 5, "the spare is a lower tier: $n") }
        }
    }

    @Test fun the_spare_is_one_the_party_can_use() {
        // a mage of 55 with Ranged and Attack 1: a ranged or melee spare is tier 1
        for (seed in 0 until 300) for ((n, _) in StartRoom.party(levels(magic = 55), Random(seed)).secondary) tierOf(n)?.let { assertEquals(0, it, n) }
    }

    @Test fun a_mage_rolls_runes_essence_and_a_staff_and_a_ranger_a_longbow_and_arrows() {
        for (seed in 0 until 200) {
            val p = StartRoom.party(levels(magic = 70), Random(seed)).primary
            assertTrue(p.filter { it.first.endsWith(" rune") }.let { r -> r.size in 2..3 && r.all { it.second in 20..40 } }, p.toString())
            assertEquals(1, p.count { it.first in StartRoom.ELEMENTAL_STAVES })
        }
        val r = StartRoom.party(levels(ranged = 99), Random(1)).primary
        assertEquals("Katagon arrows", r[1].first); assertTrue(r[1].second in 100..110)
    }

    /** Every obj name in the item configs (Supplies.byName needs the built cache, as DungeonPlayTest's own check does). */
    private val names: Set<String> by lazy {
        val f = listOf("data/configs/item_configs.json", "server/data/configs/item_configs.json").map { java.io.File(it) }.first { it.isFile }
        (org.json.simple.parser.JSONParser().parse(f.readText()) as org.json.simple.JSONArray).mapNotNull { (it as org.json.simple.JSONObject)["name"] as? String }.toSet()
    }

    @Test fun every_item_named_is_an_obj() {
        for (seed in 0 until 400) for (lv in listOf(1, 35, 64, 99)) {
            val rnd = Random(seed)
            val s = StartRoom.party(levels(lv, (1..lv).random(rnd), (1..lv).random(rnd), (1..lv).random(rnd)), rnd)
            for ((n, _) in s.armour + s.primary + s.secondary) assertTrue(n in names, n)
        }
    }

    @Test fun with_the_dial_a_pack_holds_no_arms_or_armour() {
        val p = TestUtils.getMockPlayer("dg-one-set")
        val s = DungeonSettings(1, 1, DungeonSize.SMALL, 1)
        val gear = { Supplies.kit(p, s).map { it.first }.filter { n -> tierOf(n) != null && "hatchet" !in n && "pickaxe" !in n } }
        assertTrue(gear().isNotEmpty(), "upstream's pack has tier-1 gear at complexity 1")
        ServerConstants.DG_START_ONE_SET = true
        assertEquals(emptyList<String>(), gear())
    }
}
