package tests

import TestUtils
import content.boss.early.EarlyBosses
import content.skill.cooking.CookableItems
import content.area.livingrock.LivingRock
import content.boss.kalphiteking.KalphiteKing
import content.boss.nex.NexLoot
import content.item.tier90.Tier90
import content.minigame.riseofthesix.RiseOfTheSix
import content.skill.farming.Plantable
import content.skill.hunter.Traps
import core.ServerConstants
import core.cache.def.impl.ItemDefinition
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tests.knowledge.KnowledgeDumpTest
import java.io.File

/**
 * Every added item a player can trade has a way to get it, and so does everything it is made from, all the way down
 * ("the recipe exists" is not a source until a player can get every input, the extremes' grenwall
 * spikes and ground mud runes among them). A source is a drop (an NPC's table or a shared one), a shop, a ground
 * spawn, a rock, tree, fishing spot, trap or farming patch, loot handed out in code, or a recipe (the knowledge dump's)
 * whose inputs all have one. A potion's doses are one item (decanting).
 */
class ItemSourcesTest {
    companion object {
        init { TestUtils.preTestSetup() }
        private val DOSE = Regex("""(.+)\(\d\)""")
        /** OSRS's Trollheim tablet: OSRS makes it from a house tablet and a scroll of redirection, which this world lacks; held for the owner's call. */
        private const val HELD_TROLLHEIM_TABLET = content.travel.Trollheim.TABLET
    }

    private fun json(name: String) = JSONParser().parse(File(ServerConstants.CONFIG_PATH + name).readText())

    /** What the world hands out without making it. */
    private fun gathered(): Set<Int> {
        val ids = HashSet<Int>()
        fun rows(v: Any?) { if (v is JSONArray) v.forEach { r -> ((r as? JSONObject)?.get("id"))?.toString()?.toIntOrNull()?.let(ids::add) } }
        (json("drop_tables.json") as JSONArray).forEach { t -> (t as JSONObject).values.forEach(::rows) }
        File(ServerConstants.CONFIG_PATH, "shared_tables").listFiles()!!.forEach { f -> Regex("""<item[^>]*\bid="(\d+)"""").findAll(f.readText()).forEach { ids += it.groupValues[1].toInt() } }
        (json("shops.json") as JSONArray).forEach { s -> Regex("""\{(\d+),""").findAll((s as JSONObject)["stock"].toString()).forEach { ids += it.groupValues[1].toInt() } }
        (json("ground_spawns.json") as JSONArray).forEach { g -> ids += (g as JSONObject)["item_id"].toString().toInt() }
        val skilling = KnowledgeDumpTest().skilling()
        for (k in listOf("mining", "woodcutting")) (skilling[k] as JSONArray).forEach { ids += ((it as JSONObject)["reward"] as Int) }
        (skilling["fishing"] as JSONArray).forEach { s -> ((s as JSONObject)["options"] as JSONArray).forEach { o -> ((o as JSONObject)["fish"] as JSONArray).forEach { ids += (it as JSONObject)["id"] as Int } } }
        Traps.values().forEach { t -> t.nodes.forEach { n -> n.rewards.forEach { ids += it.id } } }
        Plantable.values().forEach { ids += it.harvestItem }
        // loot handed out in code: Nex's uniques, the King's drygores, Rise of the Six's kiteshields and unstable energy,
        // the Barrows chest's totem (RewardChest), the Living Rock Caverns' minerals, and the broken pieces wear leaves
        ids += NexLoot.UNIQUES.map { it.first } + KalphiteKing.DRYGORES.toList() + RiseOfTheSix.REWARDS.toList() + Tier90.UNSTABLE_ENERGY
        ids += listOf(Tier90.TOTEM, LivingRock.LIVING_MINERALS) + Tier90.BROKEN.toList()
        // and the giants' chests (Lair): Obor's club, Bryophyta's essence; a t-bone steak burns
        ids += listOf(EarlyBosses.HILL_GIANT_CLUB, EarlyBosses.BRYOPHYTAS_ESSENCE, CookableItems.T_BONE.burnt)
        return ids
    }

    @Test fun everyAddedTradeableItemAndEveryInputBelowItHasASource() {
        val recipes = KnowledgeDumpTest().recipes().map { it as JSONObject }
            .map { (it["product"] as Int) to (it["inputs"] as JSONArray).map { i -> ((i as JSONArray)[0] as Int) } }
        val doses = ItemDefinition.getDefinitions().values.filter { it.isUnnoted && it.name?.matches(DOSE) == true }.groupBy({ it.name!!.replace(DOSE, "$1") }, { it.id })
        val sourced = gathered().toHashSet()
        do {
            val before = sourced.size
            recipes.filter { (p, ins) -> p !in sourced && sourced.containsAll(ins) }.forEach { sourced += it.first }
            doses.values.filter { d -> d.any { it in sourced } }.forEach { sourced += it }
        } while (sourced.size > before)
        val made = recipes.groupBy({ it.first }, { it.second })
        // the items to answer for: the added tradeables, then everything any recipe for one of them takes
        val need = ItemDefinition.getDefinitions().values.filter { it.id >= MarketAuditTest.FIRST_ADDED && it.isUnnoted && it.isTradeable && it.name != null }.map { it.id }.toMutableSet()
        val queue = ArrayDeque(need)
        while (queue.isNotEmpty()) made[queue.removeFirst()].orEmpty().flatten().filter { need.add(it) }.forEach(queue::add)
        // a made item without a source fails through the input that has none, named once
        val missing = need.filter { it !in sourced && it !in made && it != HELD_TROLLHEIM_TABLET }.sorted().map { "${ItemDefinition.forId(it).name} ($it)" }
        assertEquals(emptyList<String>(), missing)
    }
}
