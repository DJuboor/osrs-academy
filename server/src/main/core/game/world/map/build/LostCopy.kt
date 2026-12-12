package core.game.world.map.build

import core.ServerConstants
import core.api.log
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.tools.Log

/**
 * A player standing in a copy of a region (a house, a boss's lair) that RegionManager no longer holds for its id: taken down
 * under them, or its id given to another copy. Every tile around them is then another copy's map or none (no object, no
 * path, no way out), so they are sent back where they came from (original-loc, a house's town), else home, at once.
 */
object LostCopy {
    /** The copy the player was last seen standing in. */
    private const val IN = "copy:standing-in"

    /** Once a tick for each player (Player.tick). */
    @JvmStatic fun check(p: Player) {
        val l = p.location ?: return
        val here = RegionManager.forId(l.regionId)
        val was = p.getAttribute<DynamicRegion?>(IN, null)
        if (was === here) return
        // gone from under them: they stand where the old copy put them (its chunk lists them) and never moved into what holds
        // the id now (a move puts a player in the chunk of the region there)
        if (was != null && was.id == here.id && listed(was, p, l) && !listed(here, p, l)) return lost(p, was)
        if (here is DynamicRegion) p.setAttribute(IN, here) else if (was != null) p.removeAttribute(IN)
    }

    private fun listed(r: Region, p: Player, l: Location) = r.chunks[l.chunkX][l.chunkY][l.z].players.contains(p)

    private fun lost(p: Player, copy: DynamicRegion) {
        p.removeAttribute(IN)
        val back = p.getAttribute<Location?>("/save:original-loc", null) ?: ServerConstants.HOME_LOCATION!!
        log(this::class.java, Log.WARN, "returned ${p.username} from ${p.location} to $back: the copy there (${copy.borders}) is gone from RegionManager")
        p.properties.teleportLocation = back
    }
}
