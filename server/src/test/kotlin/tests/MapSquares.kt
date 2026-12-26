package tests

import core.cache.Cache
import core.cache.misc.buffer.ByteBufferUtils
import core.game.system.config.XteaParser
import java.nio.ByteBuffer

/**
 * Every map square's objects as the cache places them, decoded as LandscapeParser does: an object on a tile whose
 * floor-1 settings have the bridge bit (2) sits one floor lower.
 */
object MapSquares {
    /** One square's objects, flat [id, x, y, z, ...]; [clean] false when its decode broke partway (a square whose keys
     * we don't have decodes to garbage), so what came before the error may hold ids the map does not. */
    class Square(val rx: Int, val ry: Int, val objects: IntArray, val clean: Boolean)

    /** Read once a JVM: it is most of a slow test's time, and ListenerIdsOnMapTest asks more than once. */
    val all: List<Square> by lazy { read() }

    private fun read(): List<Square> {
        val out = ArrayList<Square>()
        val index = Cache.getIndexes()[5]
        for (rx in 0 until 256) for (ry in 0 until 256) {
            val landId = index.getArchiveId("l${rx}_$ry")
            if (landId < 0) continue
            val settings = Array(4) { Array(64) { ByteArray(64) } }
            val mapId = index.getArchiveId("m${rx}_$ry")
            if (mapId >= 0) {
                val m = ByteBuffer.wrap(index.cacheFile.getContainerUnpackedData(mapId) ?: continue)
                for (z in 0 until 4) for (x in 0 until 64) for (y in 0 until 64) {
                    while (true) {
                        val v = m.get().toInt() and 0xFF
                        if (v == 0) break
                        if (v == 1) { m.get(); break }
                        if (v <= 49) m.get() else if (v <= 81) settings[z][x][y] = (v - 49).toByte()
                    }
                }
            }
            val land = try { index.getFileData(landId, 0, XteaParser.getRegionXTEA((rx shl 8) or ry)) } catch (e: Throwable) { null }
            if (land == null || land.size < 4) { out.add(Square(rx, ry, IntArray(0), false)); continue }
            val b = ByteBuffer.wrap(land)
            val objects = ArrayList<Int>()
            var clean = true
            var objectId = -1
            try {
                while (true) {
                    val idOff = ByteBufferUtils.getBigSmart(b)
                    if (idOff == 0) break
                    objectId += idOff
                    var loc = 0
                    while (true) {
                        val off = ByteBufferUtils.getSmart(b)
                        if (off == 0) break
                        loc += off - 1
                        val ly = loc and 0x3f
                        val lx = (loc shr 6) and 0x3f
                        b.get()
                        var z = loc shr 12
                        if ((settings[1][lx][ly].toInt() and 0x2) == 2) z--
                        if (z < 0 || z > 3) continue
                        objects.add(objectId); objects.add((rx shl 6) + lx); objects.add((ry shl 6) + ly); objects.add(z)
                    }
                }
            } catch (e: Throwable) {
                clean = false
            }
            out.add(Square(rx, ry, objects.toIntArray(), clean))
        }
        return out
    }
}
