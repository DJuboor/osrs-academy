package platform.bots.minigames

import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager

/** Finding scenery the way a player sees it: every object on a tile (a stile shares its tile with the fence). */
object Scan {
    fun objects(x1: Int, y1: Int, x2: Int, y2: Int, z: Int, pred: (Scenery) -> Boolean): List<Scenery> {
        val out = ArrayList<Scenery>()
        var loaded = -1
        for (x in x1..x2) for (y in y1..y2) {
            val l = Location(x, y, z)
            // a region nobody has stood in yet has no objects to find: the camp's east stiles are one region over from
            // its west ones, and a scan before that region loaded found (and cached) only the west
            if (l.regionId != loaded) { loaded = l.regionId; core.game.world.map.Region.load(RegionManager.forId(loaded)) }
            val chunk = RegionManager.getRegionChunk(l)
            for (o in chunk.getObjects(x and 7, y and 7)) if (o != null && o.isRenderable && o.location.x == x && o.location.y == y && pred(o)) out.add(o)
        }
        return out
    }

    /** The nearest object of [ids] within [r] tiles of [at], on its floor. */
    fun nearest(at: Location, r: Int, vararg ids: Int): Scenery? =
        objects(at.x - r, at.y - r, at.x + r, at.y + r, at.z) { it.id in ids }.minByOrNull { it.location.getDistance(at) }
}
