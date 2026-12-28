package content

import TestUtils
import core.ServerConstants
import core.game.system.config.ObjectOverrideParser
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Scenery
import java.io.FileReader

/** Prison Pete stands on a tile of his own, and his prison's deposit box against a wall a player can walk up to. */
class PrisonPetePlaceTest {
    companion object { init { TestUtils.preTestSetup(); ObjectOverrideParser().load() } }

    private val pete = Location.create(2094, 4465, 0)
    private val box = Location.create(2090, 4460, 0)
    private val arrival = Location.create(2083, 4461, 0)

    private fun reached(to: Location) = Pathfinder.find(arrival, to).let { it.isSuccessful && !it.isMoveNear }

    @Test fun peteIsNotInTheDepositBox() {
        RegionManager.forId(pete.regionId).flagActive()
        assertTrue(RegionManager.getObject(pete) == null, "nothing stands on Pete's tile")
        val scenery = RegionManager.getObject(box)
        assertEquals(Scenery.BANK_DEPOSIT_BOX_36788, scenery?.id)
        assertEquals(2, scenery?.rotation, "its back to the south wall")
        assertTrue(reached(box.transform(0, 1, 0)), "a player walks up to the box")
        assertTrue(reached(pete), "Pete stands on open floor a player can reach")
        assertTrue(reached(Location.create(2086, 4460, 0)), "and to the locked door")
    }

    @Test fun noNpcSpawnsInAnAddedObject() {
        fun read(file: String) = FileReader(ServerConstants.CONFIG_PATH + file).use { JSONParser().parse(it) as JSONArray }.map { it as JSONObject }
        val tile = Regex("""\{(\d+),(\d+),(\d+)""")
        val spawns = read("npc_spawns.json").flatMap { e ->
            tile.findAll(e["loc_data"].toString()).map { it.groupValues.drop(1).joinToString(", ") to e["npc_id"] }
        }.toMap()
        val inside = read("object_overrides.json").filter { it["mode"] == "add" && it["location"] in spawns }
        assertEquals(emptyList<JSONObject>(), inside)
    }
}
