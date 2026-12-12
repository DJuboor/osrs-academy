package core.game.system.config

import core.ServerConstants
import core.api.log
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.Log
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.FileReader

class ObjectOverrideParser {
    val parser = JSONParser()
    var reader: FileReader? = null
    fun load() {
        var count = 0
        FileReader(ServerConstants.CONFIG_PATH + "object_overrides.json").use { reader ->
            val overridelist = parser.parse(reader) as JSONArray
            for (entry in overridelist) {
                val e = entry as JSONObject

                // Mandatory fields
                val mode = e["mode"].toString()
                val id = e["id"].toString().toInt()
                val loc = Location.fromString(e["location"].toString())

                // Optional fields
                val type = e["type"]?.toString()?.toInt() ?: 10
                val direction = e["direction"]?.toString() ?: "n"

                // Now create a Scenery object and assign it to its region
                val obj = Scenery(id, loc, type, rotation(direction))
                val region = RegionManager.forId(loc.regionId)
                when (mode) {
                    "remove" -> if (obj !in region.removeSceneries) region.removeSceneries.add(obj) // type and rotation are currently ignored, but this can be changed in Region.java if needed
                    "add" -> if (obj !in region.addSceneries) region.addSceneries.add(obj)
                    else -> log(this::class.java, Log.ERR, "Ignored unknown ObjectOverride mode $mode!")
                }
                count++
            }
        }
        log(this::class.java, Log.FINE, "Parsed $count object overrides.")
    }

    companion object {
        /** A map loc's rotation (0-3) for an entry's direction, as the map draws them: a wall on its tile's west, north,
         *  east or south side (w, n, e, s), a corner or diagonal at its north-west, north-east, south-east or south-west
         *  (nw, ne, se, sw); an object of type 10 turns a quarter clockwise a step from its model's own facing (w). */
        fun rotation(direction: String): Int = when (direction) {
            "w", "nw" -> 0
            "e", "se" -> 2
            "s", "sw" -> 3
            else -> 1
        }
    }
}

