package tests

import TestUtils
import content.interfaces.StatsTabInterface
import content.skill.slayer.Tasks
import core.cache.Cache
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.NPCDefinition
import core.game.node.entity.skill.Skills
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tests.knowledge.KnowledgeDumpTest
import java.io.File

/**
 * The in-game skill guides (interface 499) list what a skill unlocks (Edits.kt's GUIDE_ROWS): cavefish and rocktail
 * were caught and cooked but missing from Fishing's and Cooking's guides, and every 2010 addition with them.
 */
class SkillGuideTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** Each skill's guide script: script 14 calls it for the skill's guide id (StatsTabInterface.SkillConfig's configID). */
    private val scripts: Map<Int, Int> by lazy {
        val ops = ops(14).first
        val byMenu = ops.indices.filter { ops[it].first == 40 }.associate { ops[it - 5].second as Int to ops[it].second as Int }
        StatsTabInterface.SkillConfig.values().associate { it.skillID to byMenu.getValue(it.configID) }
    }

    /**
     * Every added item (past 530's own) that a skill's table makes or catches at a level: the knowledge dump's recipes and
     * gathering, the tables the wiki and the agents read. Magic's guide lists spells, not what they make (Enchant
     * Crossbow Bolt is one row for every gem's bolts), so a spell's products are left to it.
     */
    private fun unlocks(): List<Triple<Int, Int, Int>> {
        val dump = KnowledgeDumpTest()
        val made = dump.recipes().map { it as JSONObject }.filter { it["skill"] != "" && it["skill"] != "Magic" }
            .map { Triple(Skills.SKILL_NAME.indexOf(it["skill"]), it["level"] as Int, it["product"] as Int) }
        val skilling = dump.skilling()
        val caught = (skilling["fishing"] as JSONArray).flatMap { s -> ((s as JSONObject)["options"] as JSONArray).flatMap { o -> ((o as JSONObject)["fish"] as JSONArray).map { f -> f as JSONObject } } }
            .map { Triple(Skills.FISHING, it["level"] as Int, it["id"] as Int) }
        val mined = (skilling["mining"] as JSONArray).map { it as JSONObject }.map { Triple(Skills.MINING, it["level"] as Int, it["reward"] as Int) }
        // content.area.livingrock: the remains' living minerals, mined in that listener's code
        return (made + caught + mined + Triple(Skills.MINING, 73, content.area.livingrock.LivingRock.LIVING_MINERALS))
            .filter { it.third >= MarketAuditTest.FIRST_ADDED }.distinct()
    }

    /** An item's name without its dose, so any dose of a potion stands for it (the guides show the (3)). */
    private fun base(id: Int) = ItemDefinition.forId(id).name.replace(Regex("""\s*\(\d\)$"""), "")

    @Test fun everyAddedItemASkillMakesOrCatchesIsInItsGuide() {
        val missing = unlocks().filter { (skill, _, id) ->
            guide(scripts.getValue(skill)).values.flatten().none { (_, obj, _) -> obj is Int && obj > 0 && base(obj) == base(id) }
        }.map { (skill, level, id) -> "${Skills.SKILL_NAME[skill]} $level: ${ItemDefinition.forId(id).name} ($id)" }
        assertEquals(emptyList<String>(), missing)
    }

    /** The added monsters (NPC ids past 530's 8590) that need a Slayer level, by name. */
    private val addedSlayerMonsters by lazy { Tasks.values().filter { it.levelReq > 1 && it.ids.any { id -> id >= 8591 } }.map { NPCDefinition.forId(it.ids[0]).name } }

    @Test fun everyAddedSlayerMonsterWithALevelIsInTheSlayerGuide() {
        val names = guide(scripts.getValue(Skills.SLAYER)).values.flatten().map { it.third.toString().lowercase().removePrefix("members: ") }
        val missing = addedSlayerMonsters
            .filter { it.lowercase() !in names }
        assertEquals(emptyList<String>(), missing)
    }

    /** The academy's wiki pages by title, case folded (they replace the 2009 snapshot's wholesale), a redirect as its target's title. */
    private val pages: Map<String, String> by lazy {
        val root = File("../wiki/pages")
        root.walk().filter { it.extension == "wikitext" }.associate { it.relativeTo(root).path.removeSuffix(".wikitext").lowercase() to it.readText() }
    }
    private fun page(title: String): Pair<String, String>? = pages[title.lowercase()]?.let { text ->
        Regex("""^\s*#REDIRECT\s*\[\[([^\]|#]+)""", RegexOption.IGNORE_CASE).find(text)?.let { page(it.groupValues[1].trim()) } ?: (title to text)
    }
    private fun names(text: String, title: String) = Regex("""\[\[\s*${Regex.escape(title)}\s*[\]|#]""", RegexOption.IGNORE_CASE).containsMatchIn(text)

    /**
     * Each added thing with its own wiki page (or a redirect to one) is linked from its skill's page, which must be an academy
     * page (the 2009 snapshot's predates it), and named on its training page ("a thing with its own
     * page that its skill's page leaves out is a gap").
     */
    private fun onSkillPages(skill: String, thing: String): List<String> {
        val (title) = page(thing) ?: return emptyList()
        return listOfNotNull(
            "$skill: no [[$title]]".takeIf { page(skill)?.second?.let { names(it, title) || names(it, thing) } != true },
            "$skill training: no $title".takeIf { page("$skill training")?.second?.let { it.contains(title, true) || it.contains(thing, true) } == false },
        )
    }

    @Test fun everyAddedThingWithAPageIsOnItsSkillsWikiPages() {
        val things = unlocks().map { (skill, _, id) -> Skills.SKILL_NAME[skill] to base(id) } +
            addedSlayerMonsters.map { "Slayer" to it }
        assertEquals(emptyList<String>(), things.distinct().flatMap { (skill, thing) -> onSkillPages(skill, thing) }.distinct())
    }

    @Test fun eachGuideIconIsAnItemWithAModel() {
        val icons = scripts.values.flatMap { guide(it).values.flatten() }.mapNotNull { it.second as? Int }.filter { it >= MarketAuditTest.FIRST_ADDED }.toSet()
        assertEquals(emptyList<Int>(), icons.filter { ItemDefinition.forId(it)?.interfaceModelId ?: 0 <= 0 })
    }
}

/** Clientscript [script]'s instructions (an opcode and its operand) and its switch tables. */
private fun ops(script: Int): Pair<List<Pair<Int, Any>>, List<Map<Int, Int>>> {
    val b = java.nio.ByteBuffer.wrap(Cache.getIndexes()[12].getFileData(script, 0))
    val switchLength = b.getShort(b.limit() - 2).toInt() and 0xffff
    val end = b.limit() - 2 - switchLength - 12
    b.position(end + 12)
    val switches = if (switchLength == 0) emptyList() else List(b.get().toInt() and 0xff) { (0 until (b.short.toInt() and 0xffff)).associate { b.int to b.int } }
    fun str() = buildString { while (true) { val c = b.get().toInt() and 0xff; if (c == 0) break; append(c.toChar()) } }
    b.position(0)
    str()
    val ops = ArrayList<Pair<Int, Any>>()
    while (b.position() < end) {
        val op = b.short.toInt() and 0xffff
        ops += op to when { op == 3 -> str(); op < 100 && op != 21 && op != 38 && op != 39 -> b.int; else -> b.get().toInt() and 0xff }
    }
    return ops to switches
}

/** A skill guide's rows by sub-menu (Edits.kt's GUIDE_ROWS): clientscript [script] returns each row's level, icon and name by sub-menu and index, in that order. */
internal fun guide(script: Int): Map<Int, List<Triple<Any, Any, Any>>> {
    val (ops, switches) = ops(script)
    val outer = ops.indexOfFirst { it.first == 51 }
    return switches[ops[outer].second as Int].toSortedMap().mapNotNull { (sub, jump) ->
        val case = outer + 1 + jump
        val inner = (case until minOf(case + 3, ops.size)).firstOrNull { ops[it].first == 51 } ?: return@mapNotNull null
        sub to switches[ops[inner].second as Int].toSortedMap().values.map { inner + 1 + it }.map { Triple(ops[it].second, ops[it + 1].second, ops[it + 2].second) }
    }.toMap()
}
