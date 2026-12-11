package core.game.world.update

import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionChunk
import core.game.world.map.RegionManager
import core.net.packet.PacketRepository
import core.net.packet.context.ClearChunkContext
import core.net.packet.out.ClearRegionChunk
import java.util.*

/**
 * Handles the rendering of the player's surrounding map chunks.
 * @author Emperor
 */
object MapChunkRenderer {
    const val BUILD_AREA_DEPTH = 6
    const val BUILD_AREA_SIZE = 2 * BUILD_AREA_DEPTH + 1
    private const val VIEW_TILES = BUILD_AREA_DEPTH * 8

    /**
     * Sends the map chunk rendering packet.
     * @param player The player.
     * @param send academy: false keeps the viewport and the regions it holds awake but builds no packets (a headless player's)
     */
    @JvmStatic
    @JvmOverloads
    fun render(player: Player, send: Boolean = true) {
        val last = player.playerFlags.lastViewport
        val anchor = player.playerFlags.lastSceneGraph ?: player.location
        val center = Location.create(anchor.x, anchor.y, player.location.z) // z is correct, the client does not tear down the build area on z scene transitions (and WalkingQueue.java similarly does not invalidate the scene graph on z transitions, only on x/y transitions)
        // academy: a player whose anchor has not moved, with no region loaded, added or removed and no chunk replaced about
        // it since, has the same viewport as last tick: its chunks' updates go out in the same order and its regions are
        // kept awake, with no rebuild (the rebuild was ~9% of a shared world's game thread headless, and half a crowded
        // render drawn). "About it" is the regions under the view, by their own counts (RegionManager.regionEpoch): by the
        // world's one count of loads, each boss room made anywhere rebuilt every player's view that tick, and by the
        // regions' clipping, every tree felled rebuilt the views of all about it
        val flags = player.playerFlags
        val kept = flags.viewRegions
        val epoch = RegionManager.regionEpoch(center.x - VIEW_TILES, center.y - VIEW_TILES, center.x + VIEW_TILES + 7, center.y + VIEW_TILES + 7)
        if (kept != null && center == flags.viewCenter && epoch == flags.viewEpoch) {
            if (send && kept.any { it.flaggedChunks > 0 }) for (row in last) for (chunk in row) chunk?.update(player) // academy: nothing to send from regions with no flagged chunk
            for (region in kept) if (!region.isActive) region.flagActive()
            return
        }
        val updated = Collections.newSetFromMap(IdentityHashMap<RegionChunk, Boolean>()) // academy: sets, not a list and a scan of 169 for each of 169 (a third of a crowded render)
        val current = List(BUILD_AREA_SIZE) { x ->
            val dcx = x - BUILD_AREA_DEPTH // so it becomes -6..+6 instead of 0..12
            List(BUILD_AREA_SIZE) { y ->
                val dcy = y - BUILD_AREA_DEPTH
                center.transform(dcx * RegionChunk.SIZE, dcy * RegionChunk.SIZE, 0).chunk
            }
        }
        val inCurrent = Collections.newSetFromMap(IdentityHashMap<RegionChunk, Boolean>()).apply { current.forEach { addAll(it) } }
        val previousRegions = mutableSetOf<Region>()
        val currentRegions = mutableSetOf<Region>()
        var sizeX = last.size
        for (x in 0 until sizeX) {
            val sizeY: Int = last[x].size
            for (y in 0 until sizeY) {
                val previous = last[x][y] ?: continue
                previousRegions.add(previous.currentBase.region)
                if (!send) continue
                if (previous in inCurrent) {
                    updated.add(previous)
                } else {
                    PacketRepository.send(ClearRegionChunk::class.java, ClearChunkContext(player, previous))
                }
            }
        }
        sizeX = current.size
        for (x in 0 until sizeX) {
            val sizeY: Int = current[x].size
            for (y in 0 until sizeY) {
                val chunk = current[x][y]
                currentRegions.add(chunk.currentBase.region)
                if (send) {
                    if (updated.contains(chunk)) {
                        chunk.update(player)
                    } else {
                        chunk.synchronize(player)
                    }
                }
                last[x][y] = chunk
            }
        }
        for (region in previousRegions) {
            if (!currentRegions.contains(region)) {
                region.decrementViewAmount(player.name)
                if (region.isActive) {
                    region.checkInactive()
                }
            }
        }
        for (region in currentRegions) {
            if (!previousRegions.contains(region)) {
                region.incrementViewAmount(player.name)
            }
            if (!region.isActive) {
                region.flagActive()
            }
        }
        flags.viewRegions = currentRegions
        flags.viewCenter = center
        flags.viewEpoch = epoch
    }
}
