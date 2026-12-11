package content.quest.whileguthixsleeps

import core.api.StartupListener
import core.api.addScenery
import core.api.getScenery
import core.api.removeScenery
import core.game.node.entity.npc.NPC
import core.game.world.map.Location

/**
 * The quest's objects this map does not place (they were drawn by the 2008 quest's own map edits or by varbits this
 * server does not set): each is added at start-up where the tile is empty. Tiles marked "guessed" in [W] and here
 * have not been seen in game.
 */
class WgsWorld : StartupListener {
    override fun startup() {
        place(W.PIT, W.PIT_SPOT, 0, 10)
        place(W.CARVED_TILE, W.BKF_BASEMENT_TILE, 0, 22)
        place(W.HERB_PATCH, W.HERB_PATCH_SPOT, 0, 10)                       // guessed
        place(W.TABLE_SEARCHED, W.TABLE_SPOT, 0, 10, replace = W.TABLE)
        place(W.WEIGHT_STATUES[0], Location.create(2066, 4383, 1), 0, 10)    // guessed: the study, north of the stairs
        place(W.TILING, Location.create(2061, 4380, 1), 0, 22)
        place(W.SQUARE_HOLES[0], Location.create(2522, 5876, 0), 0, 10)     // guessed: the four recesses on the chasm floor
        place(W.SQUARE_HOLES[1], Location.create(2532, 5876, 0), 0, 10)
        place(W.SQUARE_HOLES[2], Location.create(2522, 5864, 0), 0, 10)
        place(W.SQUARE_HOLES[3], Location.create(2532, 5864, 0), 0, 10)
        place(W.BRAZIERS[2], Location.create(2517, 5880, 0), 0, 10)         // guessed: the open air and water braziers
        place(W.BRAZIERS[3], Location.create(2537, 5880, 0), 0, 10)
        place(W.STONE_TABLE, Location.create(2525, 5795, 0), 0, 10)         // guessed: the temple's stone table
        place(W.MYSTERIOUS_STONE[0], W.STONE_SPOT.transform(0, -2, 0), 0, 10) // guessed
        val cube = NPC.create(W.STONE_CUBE, Location.create(2527, 5845, 0))  // guessed: below the middle skull
        cube.isWalks = false
        cube.init()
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
