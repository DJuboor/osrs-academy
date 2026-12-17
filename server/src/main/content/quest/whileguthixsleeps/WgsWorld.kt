package content.quest.whileguthixsleeps

import core.api.StartupListener
import core.api.addScenery
import core.api.getScenery
import core.api.removeScenery
import core.game.world.map.Location

/**
 * The quest's objects this map does not place (they were drawn by the 2008 quest's own map edits or by varbits this
 * server does not set): each is added at start-up where the tile is empty.
 */
class WgsWorld : StartupListener {
    override fun startup() {
        place(W.PIT, W.PIT_SPOT, 0, 10)
        place(W.CARVED_TILE, W.BKF_BASEMENT_TILE, 0, 22)
        place(W.TABLE_SEARCHED, W.TABLE_SPOT, 0, 10, replace = W.TABLE)
        place(W.MYSTERIOUS_STONE, W.STONE_AT, 0, 10, replace = W.STONE_PLINTH)
    }

    private fun place(id: Int, at: Location, rot: Int, type: Int, replace: Int? = null) {
        val there = getScenery(at)
        if (there != null && there.id != replace) return
        // the replaced object goes (an added one beside it was never the one found on the tile), and both are kept in
        // the region's own lists: a region that sleeps is read again from the map, without what was done here
        val region = core.game.world.map.RegionManager.forId(at.regionId)
        if (there != null) { removeScenery(there); region.removeSceneries.add(there) }
        region.addSceneries.add(addScenery(id, at, rot, type))
    }
}
