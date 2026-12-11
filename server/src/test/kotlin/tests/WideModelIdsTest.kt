package tests

import core.cache.Cache
import core.cache.CacheFile
import core.cache.CacheFileManager
import core.cache.def.impl.GraphicDefinition
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.NPCDefinition
import core.cache.def.impl.SceneryDefinition
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * Model ids past 65535, read by the server from the cache tool's fixture (src/test/resources/wide-cache, written by
 * tools/cache/src/WideFixture.kt; the client's WideModelIdsTest reads the same): archive 7's reference table in
 * protocol 7, model 70000 in extended sectors and served by JS5 under a wide header, and loc, npc, obj and spot 0
 * naming it in their wide opcodes. Reads the fixture alone, not the game's cache.
 */
class WideModelIdsTest {
    private val dir = File("src/test/resources/wide-cache")
    private val data = RandomAccessFile(File(dir, "main_file_cache.dat2"), "r")
    private fun file(archive: Int) = CacheFile(archive, RandomAccessFile(File(dir, "main_file_cache.idx$archive"), "r"), data, 1000000, ByteArray(520))

    init {
        fun set(name: String, value: Any) = Cache::class.java.getDeclaredField(name).apply { isAccessible = true }.set(null, value)
        set("referenceFile", file(255))
        set("cacheFileManagers", arrayOfNulls<CacheFileManager>(22).also { it[7] = CacheFileManager(file(7), true) })
    }

    private fun definition(archive: Int): ByteBuffer = ByteBuffer.wrap(checkNotNull(CacheFileManager(file(archive), true).getFileData(0, 0)) { "archive $archive's definition 0" })

    @Test fun archive7HoldsAndServesAModelPast65535() {
        val model = checkNotNull(Cache.getIndexes()[7].getFileData(WIDE, 0)) { "model $WIDE" }
        assertEquals(listOf<Byte>(-1, -1), model.takeLast(2), "a 530 model ends ff ff")
        val response = checkNotNull(Cache.getArchiveData(7, WIDE, true, 0)) { "JS5 7/$WIDE" }
        assertEquals(7 or 0x80, response.get().toInt() and 0xff, "a wide JS5 header: the archive with bit 7 set")
        assertEquals(WIDE, response.getInt())
    }

    @Test fun definitionsNameAModelPast65535() {
        assertArrayEquals(intArrayOf(WIDE, NARROW), SceneryDefinition.parseDefinition(0, definition(16)).modelIds)

        val npc = NPCDefinition(0)
        NPCDefinition::class.java.getDeclaredMethod("parse", ByteBuffer::class.java).apply { isAccessible = true }.invoke(npc, definition(18))
        assertArrayEquals(intArrayOf(WIDE, NARROW), npc.anIntArray868)
        assertArrayEquals(intArrayOf(WIDE), npc.anIntArray892)

        val obj = ItemDefinition.parseDefinition(0, definition(19))
        assertEquals(WIDE, obj.interfaceModelId)
        assertEquals(WIDE, obj.maleWornModelId1)
        assertEquals(NARROW, obj.maleWornModelId2) // opcode 25, 530's woman's model: the server names it so

        val spot = GraphicDefinition()
        val b = definition(21)
        while (true) { val op = b.get().toInt() and 0xff; if (op == 0) break; spot.readValues(b, op) }
        assertEquals(WIDE, spot.defaultModel)
    }

    private companion object {
        const val WIDE = 70000
        const val NARROW = 5
    }
}
