package core.game.system.config

import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.map.Location
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import core.ServerConstants
import core.api.log
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.tools.Log
import java.io.*

class GroundSpawnLoader {
    /** A taken spawn on its way back. */
    private class Respawn(val spawn: GroundSpawn) : Pulse(spawn.respawnDuration) {
        override fun pulse(): Boolean {
            waiting.remove(this)
            GroundItemManager.create(spawn)
            return true
        }
    }

    companion object {
        private val waiting = ArrayList<Respawn>()

        /** academy: the taken spawns [where] holds no longer come back on their own timers: a place laid again whole. */
        fun forget(where: (Location) -> Boolean): List<GroundSpawn> {
            val gone = waiting.filter { where(it.spawn.location) }
            gone.forEach { it.stop() }
            waiting.removeAll(gone)
            return gone.map { it.spawn }
        }

        /** academy: the taken spawns [where] holds back on the ground now (a minigame's arena put back for its next game). */
        fun restore(where: (Location) -> Boolean) = forget(where).forEach { GroundItemManager.create(it) }
    }

    val parser = JSONParser()
    var reader: FileReader? = null

    fun load() {
        var count = 0
        reader = FileReader(ServerConstants.CONFIG_PATH + "ground_spawns.json")
        var configs = parser.parse(reader) as JSONArray
        for(config in configs){
            try {
                val e = config as JSONObject
                val datas = e["loc_data"].toString().split("-")
                val id = e["item_id"].toString().toInt()
                for(d in datas){
                    if (d.isNullOrEmpty()) continue
                    val tokens = d.replace("{", "").replace("}", "").split(",".toRegex()).toTypedArray()
                    val spawn = GroundSpawn(tokens[4].toInt(), Item(id, tokens[0].toInt()), Location(Integer.valueOf(tokens[1]), Integer.valueOf(tokens[2]), Integer.valueOf(tokens[3])))
                    if (!platform.rl.PlayArea.spawns(spawn.location)) continue // academy: a play-area world lays only its areas'
                    spawn.init()
                    count++
                }
            } catch (e: Exception) {
                val sw = StringWriter()
                val pw = PrintWriter(sw)
                e.printStackTrace(pw)
                log(this::class.java, Log.ERR, "Error parsing config entry ${config.toString()}: $sw")
            }
        }
        log(this::class.java, Log.FINE,  "Initialized $count ground items.")
    }
    class GroundSpawn
    /**
     * Constructs a new `GroundItemParser` `Object`.
     * @param item the item.
     * @param location the location.
     */(
            /**
             * Represents the rate at which a ground item will respawn.
             */
            var respawnRate: Int, item: Item?, location: Location?) : GroundItem(item, location) {
        /**
         * Gets the respawn rate.
         * @return the rate.
         */

        override fun toString(): String {
            return "GroundSpawn [name=" + getName() + ", respawnRate=" + respawnRate + ", loc=" + getLocation() + "]"
        }

        /**
         * Method used to initialize this spawn.
         */
        fun init(): GroundItem {
            if (respawnRate shr 16 == 0) respawnRate = respawnRate or (respawnRate shl 16)
            return GroundItemManager.create(this)
        }

        override fun isActive(): Boolean {
            return true
        }

        override fun isPrivate(): Boolean {
            return false
        }

        override fun isAutoSpawn(): Boolean {
            return true
        }

        override fun respawn() {
            GameWorld.Pulser.submit(Respawn(this).also { waiting.add(it) })
        }

        /**
         * Gets the current respawn duration (in ticks).
         * @return The respawn duration.
         */
        val respawnDuration: Int
            get() {
                val minimum = respawnRate and 0xFFFF
                val maximum = respawnRate shr 16 and 0xFFFF
                val playerRatio = maxOf(1.0, ServerConstants.RESPAWN_FULL_WORLD / Repository.players.size.toDouble())
                return platform.scaling.Scaling.respawn((minimum + (maximum - minimum) / playerRatio).toInt()) // academy: faster x the preset's respawn
            }

    }
}
