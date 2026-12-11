package core.game.world.map

/**
 * academy: the map's flags by chunk (RegionManager's clipping and projectile flags), each chunk's 64 tiles in an IntArray,
 * found by a chunk id ((z shl 22) or (absolute chunk x shl 11) or absolute chunk y) through two array lookups: the
 * region's, then the chunk's within it. A HashMap<Int, IntArray> here boxed every id the pathfinder read a tile by and
 * was a third of a crowd's searches (TickBenchTest).
 */
class FlagTable(private val fill: Int) {
    private val regions = arrayOfNulls<Array<IntArray?>>(65536)

    private fun region(chunkId: Int) = (((chunkId shr 11) and 0x7ff) shr 3 shl 8) or ((chunkId and 0x7ff) shr 3)
    private fun slot(chunkId: Int) = (((chunkId shr 22) and 3) shl 6) or ((((chunkId shr 11) and 7)) shl 3) or (chunkId and 7)

    /** The chunk's flags, or null where none were ever made. */
    operator fun get(chunkId: Int): IntArray? = regions[region(chunkId)]?.get(slot(chunkId))

    /** The chunk's flags, made (every tile [fill]) where none were. */
    fun getOrMake(chunkId: Int): IntArray {
        val r = regions[region(chunkId)] ?: arrayOfNulls<IntArray>(256).also { regions[region(chunkId)] = it }
        return r[slot(chunkId)] ?: IntArray(64) { fill }.also { r[slot(chunkId)] = it }
    }

    /** Drops the chunk's flags (a region given back: platform.agent.nav.Collision.release). */
    fun remove(chunkId: Int) { regions[region(chunkId)]?.set(slot(chunkId), null) }
}
