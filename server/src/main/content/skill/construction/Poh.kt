package content.skill.construction

import content.skill.construction.HouseManager
import content.skill.construction.Room
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location
import java.util.WeakHashMap

/**
 * What a loaded house knows only while it stands: the dungeon's monsters, the throne lever's challenge mode, the
 * players caged by the throne room's floor and the games in play. It goes with the house instance (the owner leaving
 * tears the instance down, and a rebuild starts it afresh), so none of it is saved.
 */
class PohState {
    /** The guards, monsters and the treasure room's guardian spawned for the house (HouseGuards). */
    val npcs = ArrayList<NPC>()
    /** The treasure room's guardian, if built. */
    var guardian: NPC? = null
    /** The throne lever's challenge mode: [OFF], [CHALLENGE] or [PVP]. */
    var challenge = OFF
    /** Players held by the throne room's cage or magic circle. */
    val caged = LinkedHashSet<Player>()
    /** The games in play, by game ([GamesRoom]). */
    val games = HashMap<String, Any>()

    companion object {
        const val OFF = 0
        const val CHALLENGE = 1
        const val PVP = 2
    }
}

object Poh {
    private val states = WeakHashMap<HouseManager, PohState>()

    @JvmStatic fun state(house: HouseManager): PohState = synchronized(states) { states.getOrPut(house) { PohState() } }

    /** The house [player] stands in, owner or guest: null outside every house. */
    @JvmStatic fun houseAt(player: Player): HouseManager? {
        val house = player.getAttribute<HouseManager?>("poh_entry", null) ?: return null
        return if (inHouse(player, house)) house else null
    }

    @JvmStatic fun inHouse(player: Player, house: HouseManager): Boolean {
        if (!house.isLoaded) return false
        val id = player.location.regionId
        return id == house.houseRegion?.id || id == house.dungeonRegion?.id
    }

    @JvmStatic fun isOwner(player: Player, house: HouseManager) = player.houseManager === house

    @JvmStatic fun inDungeon(location: Location, house: HouseManager) = house.dungeonRegion != null && location.regionId == house.dungeonRegion.id

    /** The room under [location] in [house], dungeon included. */
    @JvmStatic fun roomAt(house: HouseManager, location: Location): Room? = house.getRoom(location)

    /** [location]'s tile inside its 8x8 room, 0..7 each way (as the client shows it, after the room's rotation). */
    @JvmStatic fun local(location: Location): IntArray = intArrayOf(location.chunkOffsetX, location.chunkOffsetY)

    /** The tile at room-local ([x], [y]) of the room that holds [location]. */
    @JvmStatic fun tile(location: Location, x: Int, y: Int): Location =
        location.transform(x - location.chunkOffsetX, y - location.chunkOffsetY, 0)
}
