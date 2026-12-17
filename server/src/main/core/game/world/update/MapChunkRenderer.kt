package core.game.world.update

import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionChunk
import core.game.world.map.RegionManager
import core.net.packet.IoBuffer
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
    private const val MAP_TILES = 256 * 64

    /**
     * Sends the map chunk rendering packet.
     * @param player The player.
     * @param send academy: false keeps the viewport and the regions it holds awake but builds no packets (a headless player's)
     */
    @JvmStatic
    @JvmOverloads
    fun render(player: Player, send: Boolean = true, built: List<IoBuffer>? = null) {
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
            if (send && kept.any { it.flaggedChunks > 0 }) { // academy: nothing to send from regions with no flagged chunk
                if (built != null) for (packet in built) player.session.write(packet)
                else for (row in last) for (chunk in row) chunk?.update(player)
            }
            for (region in kept) if (!region.isActive) region.flagActive()
            return
        }
        val updated = Collections.newSetFromMap(IdentityHashMap<RegionChunk, Boolean>()) // academy: sets, not a list and a scan of 169 for each of 169 (a third of a crowded render)
        val current = List(BUILD_AREA_SIZE) { x ->
            val dcx = x - BUILD_AREA_DEPTH // so it becomes -6..+6 instead of 0..12
            List(BUILD_AREA_SIZE) { y ->
                val dcy = y - BUILD_AREA_DEPTH
                // academy: none past the map's edge, which a view in an instance beside it reaches: the blank region a
                // location there gives stands at 0, 0, and its chunks, new ones each time, cleared the real ones there
                // from the client (a Daemonheim floor's locked doors, keys and drops, gone as the view moved)
                center.transform(dcx * RegionChunk.SIZE, dcy * RegionChunk.SIZE, 0).takeIf { it.x in 0 until MAP_TILES && it.y in 0 until MAP_TILES }?.chunk
            }
        }
        val inCurrent = Collections.newSetFromMap(IdentityHashMap<RegionChunk, Boolean>()).apply { current.forEach { row -> row.forEach { if (it != null) add(it) } } }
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
        // academy: the regions come awake before their chunks are sent: one that slept loads its map as it wakes, and what its
        // load puts up or takes down (object_overrides.json) was never told to the first to see it, sent its chunks empty
        for (row in current) for (chunk in row) if (chunk != null) currentRegions.add(chunk.currentBase.region)
        for (region in currentRegions) {
            if (!previousRegions.contains(region)) {
                region.incrementViewAmount(player.name)
            }
            if (!region.isActive) {
                region.flagActive()
            }
        }
        sizeX = current.size
        for (x in 0 until sizeX) {
            val sizeY: Int = current[x].size
            for (y in 0 until sizeY) {
                val chunk = current[x][y]
                last[x][y] = chunk
                if (chunk == null) continue
                if (send) {
                    if (updated.contains(chunk)) {
                        chunk.update(player)
                    } else {
                        chunk.synchronize(player)
                    }
                }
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
        flags.viewRegions = currentRegions
        flags.viewCenter = center
        flags.viewEpoch = epoch
    }

    /** Tests: the still views' chunk updates built ahead ([built]), or each sent as [render] comes to it. */
    @JvmStatic var ahead = true

    /**
     * academy: what [render] sends [player] from a still view, built ahead on the render's threads (RenderPass.end): its
     * chunks' update packets in the order [render] writes them; null where the view is not still (a rebuild, with its
     * clears and full chunks, is [render]'s on the game thread). Reads only. [render] takes them only while no chunk's
     * flags changed since (RegionChunk.flagChanges) and the view is still still, so they are the packets it would build.
     */
    @JvmStatic
    fun built(player: Player): List<IoBuffer>? {
        if (!ahead) return null
        val flags = player.playerFlags
        val kept = flags.viewRegions ?: return null
        val anchor = flags.lastSceneGraph ?: player.location
        if (Location.create(anchor.x, anchor.y, player.location.z) != flags.viewCenter) return null
        val epoch = RegionManager.regionEpoch(anchor.x - VIEW_TILES, anchor.y - VIEW_TILES, anchor.x + VIEW_TILES + 7, anchor.y + VIEW_TILES + 7)
        if (epoch != flags.viewEpoch) return null
        if (kept.none { it.flaggedChunks > 0 }) return emptyList()
        val out = ArrayList<IoBuffer>()
        for (row in flags.lastViewport) for (chunk in row) chunk?.updatePacket(player)?.let { out += it }
        return out
    }
}
