package tests

import TestUtils
import core.cache.Cache
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Every map square's records after its tiles read as the 530 client in HD reads them (SceneGraph.readTerrain and
 * readDynamicTerrain): occlusion 129, then environments (0) and lights (1) to the end, anything else throws. A later
 * build's square ported in its own format crashed HD on Daemonheim and in its dungeons (server/tools/cache Rs575.kt tail530).
 */
class MapTailsTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun everySquareReadsInHd() {
        val index = Cache.getIndexes()[5]
        val wrong = ArrayList<String>()
        var read = 0
        for (rx in 0 until 256) for (ry in 0 until 256) {
            val id = index.getArchiveId("m${rx}_$ry")
            if (id < 0) continue
            val b = index.cacheFile.getContainerUnpackedData(id) ?: continue
            var o = 0
            fun u8() = b[o++].toInt() and 0xff
            repeat(4 * 64 * 64) {
                while (true) {
                    val op = u8()
                    if (op == 0) break
                    if (op == 1) { o++; break }
                    if (op <= 49) o++
                }
            }
            if (o < b.size && b[o].toInt() and 0xff == 129) { o++; repeat(4) { if (u8() == 1) o += 256 } }
            val problem = runCatching {
                while (o < b.size) when (val op = u8()) {
                    0 -> { val flag = u8(); o += listOf(0x1 to 4, 0x2 to 2, 0x4 to 2, 0x8 to 2, 0x10 to 6, 0x20 to 4, 0x40 to 2).sumOf { (bit, n) -> if (flag and bit != 0) n else 0 } }
                    1 -> repeat(u8()) { o += 7; val radius = u8(); o += 2 * (2 * radius + 1) + 2; if (u8() and 0x1f == 31) o += 2 }
                    else -> return@runCatching "record $op at ${o - 1} of ${b.size}"
                }
                if (o != b.size) "runs to $o of ${b.size}" else null
            }.getOrElse { "runs off its end" }
            if (problem != null) wrong += "m${rx}_$ry: $problem"
            read++
        }
        assertTrue(read > 1000, "read $read squares")
        assertEquals(emptyList<String>(), wrong)
    }
}
