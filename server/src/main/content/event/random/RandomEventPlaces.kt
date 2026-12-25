package content.event.random

import content.minigame.Minigames
import content.minigame.allfiredup.AFUBeacon
import core.api.MapArea
import core.api.getAttribute
import core.cache.def.impl.SceneryDefinition
import core.game.activity.Cutscene
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction

/**
 * Where random events never come: in a quest's places, where being taken away can break the quest (the desert mining
 * camp above all: an event's teleport out with Ana in her barrel jails the player and puts The Tourist Trap back), and
 * in or close to a bank, and in a minigame. [blocked] is asked before an event is rolled (AntiMacro.canSpawn); an
 * event already following a player who walks into a quest place or a minigame or up to a bank leaves quietly, with no
 * penalty ([walkedInto], RandomEventNPC.tick). The places:
 * - every map zone written in quest code (content.quest), Java zones and MapAreas alike, so a quest added later is
 *   covered; less [NOT_QUEST_PLACES];
 * - [PLACES], named by hand (the desert mining camp with a margin, and its mine);
 * - an instance (a dynamic region), a zone that forbids teleports, a cutscene (for starting only);
 * - a minigame, its lobby and reward rooms ([Minigames]), and [BEACON_DISTANCE] tiles round an All Fired Up beacon;
 * - within [BANK_DISTANCE] tiles of a bank booth, bank chest, deposit box or banker, on the same floor.
 */
object RandomEventPlaces {
    /** Tiles from a bank booth, bank chest, deposit box or banker inside which no random event comes. */
    const val BANK_DISTANCE = 8

    /** Tiles from an All Fired Up beacon inside which no random event comes. */
    const val BEACON_DISTANCE = 5

    class Place(val name: String, val borders: ZoneBorders)

    /** Quest places named by hand, beside the quest code's own zones. */
    @JvmField val PLACES: List<Place> = listOf(
        Place("Desert mining camp, The Tourist Trap (the camp and its gate, 4 tiles round)", ZoneBorders(3270, 3010, 3309, 3045)),
        Place("Desert mining camp's mine, The Tourist Trap", ZoneBorders(3260, 9408, 3331, 9472)),
    )

    /** Zones in quest code that are no quest's place (by zone name): random events come there as anywhere. */
    @JvmField val NOT_QUEST_PLACES: Set<String> = setOf(
        "DMC Zone", // Dwarf Cannon's list of places a cannon may not stand (Dwarven Mine, Entrana, KBD...)
        "EnlightenedJourneyListenersMapArea", // all of Taverley; leaving it only remembers that Auguste's balloon moved
    )

    /** [zone] is a quest's own place. */
    @JvmStatic fun questPlace(zone: MapZone): Boolean {
        if (zone.name in NOT_QUEST_PLACES) return false
        val owner: Any = MapArea.areas[zone] ?: zone
        return owner.javaClass.name.startsWith("content.quest.")
    }

    /** No random event may start for [player] where they stand now. */
    @JvmStatic fun blocked(player: Player): Boolean {
        if (player.location.region is DynamicRegion) return true // an instance: taken out, it is gone
        if (player.zoneMonitor.isRestricted(ZoneRestriction.TELEPORT)) return true
        if (getAttribute<Any?>(player, Cutscene.ATTRIBUTE_CUTSCENE, null) != null) return true
        return walkedInto(player)
    }

    /** [player] stands in a quest place, in a minigame or near a bank: an event following them leaves. Not instances or teleport-free
     *  zones: the instanced random events (the maze, the drill demon...) are both. */
    @JvmStatic fun walkedInto(player: Player): Boolean {
        val l = player.location
        if (PLACES.any { it.borders.insideBorder(l) }) return true
        if (player.zoneMonitor.zones.any { questPlace(it.zone) }) return true
        if (Minigames.at(player) || AFUBeacon.values().any { it.location.withinDistance(l, BEACON_DISTANCE) }) return true
        return nearBank(l)
    }

    /** A bank booth, bank chest, deposit box or banker within [distance] tiles of [l], on its floor. Reads only regions
     *  already loaded (the player's own are). */
    @JvmStatic fun nearBank(l: Location, distance: Int = BANK_DISTANCE): Boolean {
        for (x in l.x - distance..l.x + distance) for (y in l.y - distance..l.y + distance) {
            val chunk = RegionManager.peekRegionChunk(Location(x, y, l.z)) ?: continue
            for (obj in chunk.getObjects(x and 7, y and 7)) if (obj != null && bankScenery(obj.definition)) return true
        }
        return RegionManager.getLocalNPCs(l, distance).any { it.location.z == l.z && it.definition?.hasAction("bank") == true }
    }

    private fun bankScenery(def: SceneryDefinition?): Boolean {
        if (def == null || !def.hasActions()) return false // a booth with no options is scenery only (closed booths)
        val name = def.name?.lowercase() ?: return false
        return "bank booth" in name || "bank chest" in name || "deposit box" in name || def.hasAction("bank") || def.hasAction("use-quickly")
    }
}
