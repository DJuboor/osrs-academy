package tests.knowledge

import TestUtils
import content.scenery.DoorManagingPlugin
import content.scenery.LadderManagingPlugin
import core.game.world.map.Location
import core.plugin.ClassScanner
import platform.agent.nav.Caps
import platform.agent.nav.Nav
import platform.agent.nav.PlayerView
import platform.agent.nav.key
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * academy: walking distances for the training guides (`just knowledge-walks`). Reads the sites wiki/knowledge/build.py lists
 * (a training site and, per kind of station, the nearest few banks, furnaces, anvils or ranges in a straight line) and
 * writes, per site and kind, the station the agents' own planner reaches first and its walk cost in tiles, for a
 * player with no levels, quests or coins (free routes only). Runs only with -Dknowledge.sites and -Dknowledge.walks.
 */
class KnowledgeWalkTest {
    @Test
    fun walks() {
        val sites = System.getProperty("knowledge.sites")
        val out = System.getProperty("knowledge.walks")
        assumeTrue(sites != null && out != null, "set -Dknowledge.sites and -Dknowledge.walks")
        TestUtils.preTestSetup()
        ClassScanner.definePlugins(DoorManagingPlugin(), LadderManagingPlugin())
        Nav.init()
        val planner = Nav.planner!!
        val map = Nav.map!!
        val result = JSONObject()
        val list = File(sites!!).reader().use { JSONParser().parse(it) } as JSONArray
        val started = System.currentTimeMillis()
        for (s in list) {
            s as JSONObject
            val at = (s["from"] as List<*>).map { (it as Number).toInt() }
            // a rock, tree or bank booth stands on a solid tile, and the walkable tile beside it can be the wrong side of a
            // counter: try the walkable tiles around it, nearest first, until one reaches a goal
            val starts = (0..3).asSequence().flatMap { r -> (-r..r).asSequence().flatMap { dx -> (-r..r).asSequence().map { dy -> Location(at[0] + dx, at[1] + dy, at[2]) } } }
                .filter { map.walkable(it.x, it.y, it.z) }.distinct().take(6).toList()
            if (starts.isEmpty()) continue
            val kinds = JSONObject()
            for ((kind, goals) in s["goals"] as JSONObject) {
                val tiles = (goals as List<*>).map { g -> (g as List<*>).map { (it as Number).toInt() }.let { Location(it[0], it[1], it[2]) } }
                val costs = starts.asSequence().map { planner.walkCosts(it.key(), tiles.map { t -> t.key() }, PlayerView.NOBODY, Caps(150_000, 1500)) }
                    .firstOrNull { c -> c.any { it >= 0 } } ?: continue
                val best = costs.indices.filter { costs[it] >= 0 }.minByOrNull { costs[it] } ?: continue
                kinds[kind] = JSONObject().apply { this["at"] = JSONArray().apply { add(tiles[best].x); add(tiles[best].y); add(tiles[best].z) }; this["walk"] = costs[best] }
            }
            result[s["key"]] = kinds
        }
        File(out!!).writeText(result.toJSONString())
        println("walks: ${result.size} of ${list.size} sites in ${System.currentTimeMillis() - started} ms")
    }
}
