package core.game.system.config

import core.ServerConstants
import core.api.log
import core.game.node.entity.npc.NPC
import core.game.world.map.Direction
import core.game.world.map.Location
import core.tools.Log
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.FileReader

class NPCSpawner {
    /** One line of npc_spawns.json's loc_data: an NPC, where it stands, whether it walks and which way it faces. */
    class Spawn(val id: Int, val location: Location, val walks: Boolean, val direction: Int) {
        fun spawn(): NPC {
            val npc = NPC.create(id, location)
            npc.isWalks = walks
            npc.direction = Direction.values()[direction]
            npc.setAttribute("spawned:npc", true)
            if (npc.definition.getConfiguration("facing_booth", false)) npc.setAttribute("facing_booth", true)
            npc.init()
            return npc
        }
    }

    fun load() {
        val all = spawns().filter { platform.rl.PlayArea.spawns(it.location) } // academy: a play-area world makes only its areas'
        // academy: a lean world makes a region's spawns when the region first wakes (Region.flagActive), not at boot:
        // the 15,000 NPCs and the 400-odd regions they made were half of its heap, and an episode sees a few regions
        if (platform.rl.Lean.on) {
            for (s in all) pending.getOrPut(s.location.regionId) { ArrayList() }.add(s)
            log(this::class.java, Log.FINE, "Deferred ${all.size} NPC spawns to their regions' first wake")
            return
        }
        for (s in all) s.spawn()
        log(this::class.java, Log.FINE, "Spawned ${all.size} NPCs")
    }

    companion object {
        /** npc_spawns.json, in its order. */
        @JvmStatic fun spawns(): List<Spawn> {
            val out = ArrayList<Spawn>()
            for (config in JSONParser().parse(FileReader(ServerConstants.CONFIG_PATH + "npc_spawns.json")) as JSONArray) {
                val e = config as JSONObject
                val id = e["npc_id"].toString().toInt()
                for (d in e["loc_data"].toString().split("-")) {
                    if (d.isEmpty()) continue
                    val t = d.replace("{", "").replace("}", "").split(",").map { it.trim() }
                    out.add(Spawn(id, Location.create(t[0].toInt(), t[1].toInt(), t[2].toInt()), t[3] == "1", t[4].toInt()))
                }
            }
            return out
        }

        /** A lean world's spawns not made yet, by region id, each region's in the file's order (game thread only). */
        @JvmField val pending = HashMap<Int, MutableList<Spawn>>()

        /** Makes [regionId]'s pending spawns, once: at the region's first wake. */
        @JvmStatic fun wake(regionId: Int) {
            if (pending.isEmpty()) return
            pending.remove(regionId)?.forEach { it.spawn() }
        }
    }
}
