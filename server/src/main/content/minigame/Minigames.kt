package content.minigame

import content.minigame.greatorbproject.OrbProjLobby
import content.minigame.greatorbproject.OrbProjMinigame
import content.minigame.greatorbproject.OrbProjUtils
import content.quest.ratcatchers.RatPits
import core.api.MapArea
import core.game.node.entity.player.Player
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders

/**
 * Whether a player is in a minigame, its lobby and reward rooms included. Random events never come there
 * (content.event.random.RandomEventPlaces) and experience gained there brings no Christmas present
 * (content.event.holiday.Presents). The places:
 * - every map zone written in minigame code (content.minigame), Java zones and MapAreas alike, so a minigame added
 *   later is covered, and the [OTHER_ZONES] written elsewhere;
 * - [PLACES], named by hand: the minigames, or parts of them, that have no zone of their own;
 * - the rat pits.
 * The Great Orb Project's zone is the Runecrafting Guild and the altars, where anyone may craft runes: it counts only
 * for a player in a team or waiting for one. Experience a minigame gives outside its own place is given in [paying].
 */
object Minigames {
    class Place(val name: String, vararg val borders: ZoneBorders)

    /** Zones of minigames whose code is elsewhere, by the start of the class name. */
    private val OTHER_ZONES = listOf(
        "content.area.tzhaar.TzhaarFightCavesPlugin",
        "content.area.tzhaar.TzhaarFightPitsPlugin",
        "content.activity.cchallange.",
        "content.quest.tearsofguthix.",
        "content.skill.agility.BrimhavenArena",
    )

    @JvmField val PLACES: List<Place> = listOf(
        Place("Pyramid Plunder", ZoneBorders.forRegion(7749)),
        Place("Sorceress's Garden", ZoneBorders.forRegion(11605)),
        Place("Shades of Mort'ton: the town's pyres and shades, and the catacombs", ZoneBorders(3464, 3265, 3520, 3325), ZoneBorders.forRegion(13975)),
        Place("Barbarian Assault's lobby and waiting rooms", ZoneBorders.forRegion(10322)),
        Place("Soul Wars' camp", ZoneBorders(1856, 3136, 1919, 3199)),
        Place("Warriors' Guild, every floor", ZoneBorders(2837, 3533, 2877, 3557)),
        Place("Werewolf Skullball", ZoneBorders(3550, 9858, 3580, 9915)),
        Place("Ranging Guild's archery targets", ZoneBorders(2664, 3412, 2680, 3424)),
        Place("Gnome Restaurant", ZoneBorders(2443, 3496, 2455, 3514, 1)),
        Place("Burthorpe Games Room", ZoneBorders.forRegion(8781)),
    )

    /** [zone] is a minigame's own, for whoever stands in it. */
    @JvmStatic fun zone(zone: MapZone): Boolean {
        val owner: Any = MapArea.areas[zone] ?: zone
        if (owner is OrbProjMinigame) return false // only its players: [at]
        val name = owner.javaClass.name
        return name.startsWith("content.minigame.") || OTHER_ZONES.any { name.startsWith(it) }
    }

    /** [p] is in a minigame. */
    @JvmStatic fun at(p: Player): Boolean {
        val l = p.location
        return p.zoneMonitor.zones.any { zone(it.zone) } || PLACES.any { place -> place.borders.any { it.insideBorder(l) } } ||
            RatPits.pitAt(l) != null || p.getAttribute<Any?>(OrbProjUtils.ATTR_GOP_TEAM, null) != null ||
            p in OrbProjLobby.greenLobby || p in OrbProjLobby.yellowLobby
    }

    private var paid: Player? = null

    /** Gives [p] a minigame's experience away from its own place: [give] gives it. */
    fun paying(p: Player, give: () -> Unit) {
        val before = paid
        paid = p
        try { give() } finally { paid = before }
    }

    /** Whether experience [p] gains now is a minigame's. */
    @JvmStatic fun earning(p: Player): Boolean = paid === p || at(p)
}
