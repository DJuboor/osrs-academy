package core.cache

import TestUtils
import core.ServerConstants
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.CRC32

class OlderCachesTest {
    @TempDir lateinit var tmp: File
    private var clock = 0L

    private fun crc(b: ByteArray, n: Int = b.size) = CRC32().apply { update(b, 0, n) }.value.toInt()
    /** A file as the cache holds it, uncompressed, its version at the end. */
    private fun packed(text: String) = ByteBuffer.allocate(5 + text.length + 2).put(0).putInt(text.length).put(text.toByteArray()).putShort(1).array()

    /** A cache of one archive (id 1, archive 0 missing) with [files]. */
    private fun cache(name: String, files: Map<Int, String>): File {
        val dir = File(tmp, name).apply { mkdirs() }
        var data = ByteArray(520)
        fun store(archive: Int, id: Int, b: ByteArray, index: ByteArray): ByteArray {
            val at = data.size / 520
            data += ByteArray(520).also { s -> ByteBuffer.wrap(s).putShort(id.toShort()).putShort(0).put(0).putShort(0).put(archive.toByte()).put(b) }
            return index.copyOf(maxOf(index.size, id * 6 + 6)).also { ByteBuffer.wrap(it, id * 6, 6).put(0).putShort(b.size.toShort()).put(0).putShort(at.toShort()) }
        }
        var index = ByteArray(0)
        for ((id, text) in files) index = store(1, id, packed(text), index)
        val ids = files.keys.sorted()
        val t = ByteBuffer.allocate(400).put(5).put(0).putShort(ids.size.toShort())
        ids.forEachIndexed { i, id -> t.putShort((id - if (i == 0) 0 else ids[i - 1]).toShort()) }
        ids.forEach { t.putInt(crc(packed(files[it]!!), packed(files[it]!!).size - 2)) }
        ids.forEach { _ -> t.putInt(1) }
        ids.forEach { _ -> t.putShort(1) }
        ids.forEach { _ -> t.putShort(0) }
        val table = ByteBuffer.allocate(5 + t.position()).put(0).putInt(t.position()).put(t.array(), 0, t.position()).array()
        File(dir, "main_file_cache.idx255").writeBytes(store(255, 1, table, ByteArray(0)))
        File(dir, "main_file_cache.idx1").writeBytes(index)
        File(dir, "main_file_cache.dat2").writeBytes(data)
        return dir
    }

    /** The client's side of it (Js5NetQueue, client.js5Connect): a wrong file closes the connection, the next has a key, the fourth failure ends the game. */
    private inner class Client(val on: OlderCaches, val has: Map<Int, String>, val address: String = "a") {
        var keyed = false; var errors = 0
        var asker = OlderCaches.Asker()
        fun starts() = apply { assertNull(on.file(asker, address, keyed, 255, 255)) }
        fun drops() { on.closed(asker, address); asker = OlderCaches.Asker() }
        fun failed() { drops(); keyed = true; errors++; clock += 5_000; assertTrue(errors < 4, "js5crc") }
        fun reads(id: Int, own: Map<Int, String>) {
            while (true) {
                val b = on.file(asker, address, keyed, 1, id) ?: own[id]?.let { packed(it) }
                if (b != null && b.contentEquals(packed(has[id]!!))) { errors = 0; return }
                failed()
            }
        }
    }

    private val old = mapOf(0 to "same", 1 to "a dragon", 2 to "a sword", 9 to "taken out")
    private val new = mapOf(0 to "same", 1 to "a dragon that moves", 2 to "a better sword", 3 to "new")

    @Test fun aClientThatPlaysOnGetsTheFilesOfTheCacheItStartedWith() {
        val caches = OlderCaches(listOf(cache("new", new), cache("old", old)), { clock })
        assertEquals(4, caches.files, "the table and files 1, 2 and 9")
        // Given fifty clients at one address, each with the old index
        val all = List(50) { Client(caches, old) }
        for (id in listOf(0, 1, 2, 9, 1)) all.forEach { it.reads(id, new) }
        // Then one failure told which cache is theirs
        assertTrue(all.all { it.keyed })
        // And a connection that drops for another reason costs a try or two, never the game
        all.forEach { it.drops(); it.reads(2, new) }
    }

    @Test fun aClientThatStartsHereGetsThisServersFilesThoughItOnceHadABrokenOne() {
        val caches = OlderCaches(listOf(cache("new", new), cache("old", old)), { clock })
        val c = Client(caches, new).starts()
        c.reads(1, new)
        assertFalse(c.keyed)
        c.failed() // a file broken on its way
        c.reads(1, new); c.reads(2, new); c.reads(3, new)
        c.drops(); c.starts().reads(2, new)
        assertEquals(0, c.errors)
    }

    @Test fun clientsOfThreeCachesAtOneAddressAllPlayOn() {
        val middle = old + (1 to "a dragon that turns") - 9
        val caches = OlderCaches(listOf(cache("new", new), cache("middle", middle), cache("old", old)), { clock })
        val a = Client(caches, old); val b = Client(caches, middle); val c = Client(caches, new).starts()
        for (id in listOf(1, 2)) { a.reads(id, new); b.reads(id, new); c.reads(id, new) }
        assertFalse(c.keyed)
    }

    @Test fun aClientThatSaysWhichCacheItReadsByNeverGetsAnothersFile() {
        val caches = OlderCaches(listOf(cache("new", new), cache("old", old)), { clock })
        for ((name, has) in caches.names zip listOf(new, old)) {
            val c = Client(caches, has)
            for (id in listOf(1, 2)) { caches.reads(c.asker, name); c.reads(id, new) }
            assertFalse(c.keyed)
            c.failed() // a file broken on its way
            caches.reads(c.asker, name); c.reads(1, new)
            assertEquals(0, c.errors)
        }
        // And one that goes on to this server's cache, as it hops worlds, has the new one from its master index on
        Client(caches, new).also { caches.reads(it.asker, caches.names[1]) }.starts().reads(1, new)
    }

    @Test fun aCachesNameIsWhatAClientMakesOfItsMasterIndex() {
        TestUtils.preTestSetup()
        val master = CRC32().apply { update(Cache.generateReferenceData()) }.value.toInt() and 0xFFFFFF
        assertEquals(listOf(master), OlderCaches(listOf(File(ServerConstants.CACHE_PATH!!))).names)
    }

    @Test fun cachesThatAreTheSameCostNothing() {
        assertEquals(0, OlderCaches(listOf(cache("new", new), cache("again", new)), { clock }).files)
    }
}
