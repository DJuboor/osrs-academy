package core.cache

import core.ServerConstants
import core.api.log
import core.cache.misc.ContainersInformation
import core.tools.Log
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.zip.CRC32

/**
 * The game caches players' clients may still have the index of. One that plays on through a move between servers
 * (platform.relay.Crossing) keeps the index it started with, and a file this server's cache has changed fails its checksum
 * there: it closes its file connection, comes back with a key (JS5 opcode 4) and asks again, and the fourth failure in a row
 * ends its game ("js5crc"). So the caches before this one are kept (data/caches, deploy/stack.sh) and such a client is given
 * the file as its own cache had it.
 *
 * Which cache that is a client says as its connection opens (JS5 opcode 10); one from before that never does. A connection without a key, or one that asks for the master index (a client that starts),
 * has this server's. A new key says the last answer was wrong: the next older cache's file then, and after the oldest this
 * one's again. What an address was last given when its connection closed says which was wrong; a connection keeps its cache.
 *
 * [dirs]: this server's cache, then the older ones, the newest first.
 */
class OlderCaches(dirs: List<File>, private val now: () -> Long = System::currentTimeMillis) {
    private class Kept(dir: File) {
        private val sector = ByteArray(520)
        private val data = RandomAccessFile(File(dir, "main_file_cache.dat2"), "r")
        private val count = (File(dir, "main_file_cache.idx255").length() / 6).toInt()
        private val tables = CacheFile(255, RandomAccessFile(File(dir, "main_file_cache.idx255"), "r"), data, 1000000, sector)
        private val archives = (0 until 255).map { a -> File(dir, "main_file_cache.idx$a").takeIf { it.length() > 0 }?.let { CacheFile(a, RandomAccessFile(it, "r"), data, 1000000, sector) } }
        fun file(archive: Int, group: Int): ByteArray? = (if (archive == 255) tables else archives[archive])?.getContainerData(group)
        /** What a client reads its files by: the low 24 bits of the master index's checksum ([Cache.generateReferenceData]). */
        var name = 0; private set
        /** Every file's checksum, the archives' own tables among them. */
        fun checksums(): HashMap<Long, Int> {
            val all = HashMap<Long, Int>()
            val master = ByteBuffer.allocate(count * 8)
            for (a in archives.indices) {
                val table = file(255, a)?.takeIf { archives[a] != null }?.let { ContainersInformation(it) }
                if (a < count) master.putInt(table?.informationContainer?.crc ?: if (a == 24) 609698396 else 0).putInt(table?.revision ?: 0)
                if (table == null) continue
                all[key(255, a)] = table.informationContainer.crc
                for (g in table.containersIndexes) all[key(a, g)] = table.containers[g]!!.crc
            }
            name = CRC32().apply { update(master.array()) }.value.toInt() and 0xFFFFFF
            return all
        }
    }

    /** What one file connection is given: which cache's files, once that matters. */
    class Asker { internal var cache = -1; internal var given = false }

    private val caches: List<Kept>
    /** The files that are not the same in every cache: each cache's checksum of it, null where it has none. */
    private val differ = HashMap<Long, Array<Int?>>()

    init {
        val kept = dirs.map { Kept(it) }
        val sums = kept.map { it.checksums() }
        val own = sums.first()
        val used = kept.indices.filter { i -> i == 0 || sums[i].any { (k, crc) -> own[k] != crc } }
        caches = used.map { kept[it] }
        for (i in used) for ((k, crc) in sums[i]) if (own[k] != crc) differ.getOrPut(k) { Array(used.size) { sums[used[it]][k] } }
    }
    val files get() = differ.size
    internal val names = caches.map { it.name }

    private class Wrong(val cache: Int, val at: Long)
    /** By address: the caches its connections were given files of when they closed. */
    private val wrong = HashMap<String, ArrayDeque<Wrong>>()

    /** The file as this connection's client has it in its index; null: the same in every cache, or in none. */
    @Synchronized fun file(asker: Asker, address: String, keyed: Boolean, archive: Int, group: Int): ByteArray? {
        if (archive == 255 && group == 255) { asker.cache = 0; return null }
        val sums = differ[key(archive, group)] ?: return null
        if (asker.cache < 0) {
            val last = if (keyed) wrong[address]?.removeLastOrNull()?.takeIf { now() - it.at < WRONG_MS }?.cache ?: 0 else -1
            asker.cache = if (last < 0) 0 else (1..caches.size).map { (last + it) % caches.size }.first { it == last || sums[it] != null && sums[it] != sums[last] }
        }
        asker.given = true
        val from = if (sums[asker.cache] != null) asker.cache else sums.indexOfFirst { it != null }
        return caches[from].file(archive, group)
    }

    /** The client says which cache it reads by, one of [names]; one that is not kept is given this server's. */
    @Synchronized fun reads(asker: Asker, name: Int) { asker.cache = names.indexOf(name).coerceAtLeast(0) }

    /** The connection closed. */
    @Synchronized fun closed(asker: Asker, address: String) {
        if (!asker.given) return
        asker.given = false
        val at = now()
        if (wrong.size >= ADDRESSES) wrong.values.removeIf { it.isEmpty() || at - it.last().at >= WRONG_MS }
        if (wrong.size >= ADDRESSES && address !in wrong) return
        wrong.getOrPut(address) { ArrayDeque() }.apply { addLast(Wrong(asker.cache, at)); if (size > 64) removeFirst() }
    }

    companion object {
        /** A client comes back within its longest wait between two tries. */
        private const val WRONG_MS = 60_000L
        private const val ADDRESSES = 4096
        private fun key(archive: Int, group: Int) = archive.toLong() shl 32 or group.toLong()

        /** This server's; null: no older cache is kept, or none that differs. */
        @JvmStatic var here: OlderCaches? = null; private set

        @JvmStatic fun open() {
            val cache = File(ServerConstants.CACHE_PATH!!).absoluteFile
            val older = File(cache.parentFile, "caches").listFiles { f -> f.isDirectory && f.name.toLongOrNull() != null }.orEmpty().sortedByDescending { it.name.toLong() }
            here = try { if (older.isEmpty()) null else OlderCaches(listOf(cache) + older).takeIf { it.files > 0 } }
            catch (e: Exception) { log(OlderCaches::class.java, Log.ERR, "The older game caches can't be read: $e"); null }
            here?.let { log(OlderCaches::class.java, Log.INFO, "Clients of ${it.caches.size - 1} older game caches are served too: ${it.files} files differ") }
        }
    }
}
