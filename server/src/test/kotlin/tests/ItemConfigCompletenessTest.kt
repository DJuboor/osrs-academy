package tests

import TestUtils
import core.ServerConstants
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.link.audio.Audio
import core.game.system.config.ItemConfigParser
import core.game.world.update.flag.context.Animation
import core.plugin.ClassScanner
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Item data lives only in server/data/configs/item_configs.json; code adds behaviour (specials, handlers), never data.
 * The definitions are read as the server reads them (the cache, then the file), then every listener loads: each named
 * item has an entry, and its data ([ItemConfigParser.DATA]) is the same after startup as the file gave it. On a failure
 * the entries as startup leaves them are written to target/item-configs-from-code.json, ready to go into the file.
 */
class ItemConfigCompletenessTest {
    /** A handler's value as the file writes it. */
    private fun text(v: Any?): String? = when (v) {
        null -> null
        is Animation -> v.id.toString()
        is IntArray -> v.joinToString(",")
        is Array<*> -> v.joinToString(",") { when (it) { is Audio -> it.id.toString(); is Animation -> it.id.toString(); else -> it.toString() } }
        is Map<*, *> -> if (v.isEmpty()) null else v.entries.sortedBy { (it.key as Int) }.joinToString("-") { "{${it.key},${it.value}}" }
        else -> v.toString()
    }

    private fun data(d: ItemDefinition): Map<String, String> = ItemConfigParser.DATA.mapNotNull { k -> text(d.handlers[k])?.let { k to it } }.toMap()

    @Test fun everyItemsDataIsInTheFile() {
        TestUtils.preTestSetup()
        val file = (JSONParser().parse(File(ServerConstants.CONFIG_PATH, "item_configs.json").reader()) as JSONArray).associate { (it as JSONObject)["id"].toString().toInt() to it }
        val before = ItemDefinition.getDefinitions().mapValues { data(it.value) }
        ClassScanner.scanClasspath(); ClassScanner.loadPureInterfaces(); ClassScanner.loadSideEffectfulPlugins()
        val faults = ArrayList<String>()
        val out = JSONArray()
        for ((id, d) in ItemDefinition.getDefinitions().toSortedMap()) {
            // a note or a lent copy is its item's; every other named item has an entry
            val named = d.name != null && d.name != "null" && d.isUnnoted && d.lendTemplateId < 0
            val after = data(d)
            val was = before[id].orEmpty()
            val set = after.keys.union(was.keys).filter { after[it] != was[it] }
            val missing = id !in file && (named || set.isNotEmpty())
            if (set.isEmpty() && !missing) continue
            faults.add("${d.name} ($id)${if (missing) " no entry;" else ""} ${set.joinToString { "$it ${was[it]} -> ${after[it]}" }}")
            out.add(JSONObject().apply {
                this["id"] = id.toString(); this["name"] = d.name
                for ((k, v) in after.toSortedMap()) if (k != "name") this[k] = v
            })
        }
        if (faults.isNotEmpty()) File("target/item-configs-from-code.json").apply { parentFile.mkdirs() }.writeText(out.toJSONString())
        assertEquals("", faults.joinToString("\n"), "${faults.size} items without an entry or whose data code sets after startup")
    }
}
