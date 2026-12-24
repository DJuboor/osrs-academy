package content.skill.runecrafting

import TestUtils
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import java.io.FileReader

/** The Abyss's outer ring (the copy the Mage of Zamorak sends players to): OSRS's leeches, guardians and walkers, each on open ground. */
class AbyssSpawnsTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun theOuterRingHasOsrssMonsters() {
        val spawns = (JSONParser().parse(FileReader("data/configs/npc_spawns.json")) as JSONArray).map { it as JSONObject }
        fun abyss(id: Int) = spawns.filter { it["npc_id"] == id.toString() }.flatMap { (it["loc_data"] as String).split("-").filter(String::isNotEmpty) }
            .map { it.trim('{', '}').split(",").map(String::toInt) }.filter { (x, y) -> x in 3008..3071 && y in 4800..4863 }
        val want = mapOf(2263 to 31, 2264 to 18, 2265 to 34) // leech, guardian, walker: the OSRS wiki's Abyss spawns
        for ((id, n) in want) {
            val at = abyss(id)
            Assertions.assertEquals(n, at.size, "npc $id")
            Assertions.assertEquals(5, core.cache.def.impl.NPCDefinition.forId(id).getConfiguration(core.game.system.config.NPCConfigParser.RESPAWN_DELAY, 17), "npc $id is back in 5 ticks (OSRS wiki)")
            for ((x, y, z) in at) Assertions.assertTrue(RegionManager.isTeleportPermitted(Location(x, y, z)), "npc $id on a blocked tile $x,$y")
        }
    }
}
