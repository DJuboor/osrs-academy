package academy.cache

import io.netty.buffer.ByteBufUtil
import org.openrs2.cache.Cache
import org.openrs2.crypto.SymmetricKey
import java.nio.file.Files
import java.nio.file.Path

/**
 * `--compare=<other cache>`: every entry that differs between the cache and [other], by archive, group and file: a group
 * or file in one only, or a file whose bytes differ. Versions and CRCs are counted apart, per archive, and are no difference:
 * a group whose either one moved is downloaded again by every client. Map groups are matched by name (l<x>_<y>, m<x>_<y>), as the server and client look them up, not by
 * the group id each cache gave them, and read with their keys from configs/xteas.json. Returns the number of differences.
 */
fun compareCaches(root: Path, other: Path): Int {
    val xteas = Files.readString(root.toAbsolutePath().parent.resolve("configs/xteas.json"))
    val mapNames = (0..255).flatMap { x -> (0..255).flatMap { y -> listOf("l${x}_$y", "m${x}_$y") } }.associateBy { it.hashCode() }
    // a map's locs group (l<x>_<y>) is encrypted with its region's key; its terrain (m<x>_<y>) is not
    fun key(name: String?): SymmetricKey {
        if (name == null || !name.startsWith("l")) return SymmetricKey.ZERO
        val region = name.drop(1).split('_').let { (x, y) -> (x.toInt() shl 8) or y.toInt() }
        val m = Regex("\"regionId\":\\s*\"$region\",\\s*\"keys\":\\s*\"([^\"]+)\"").find(xteas) ?: return SymmetricKey.ZERO
        val k = m.groupValues[1].split(',').map { it.trim().toInt() }
        return SymmetricKey(k[0], k[1], k[2], k[3])
    }
    var differences = 0
    fun differ(line: String) { differences++; println(line) }
    openCache(root).use { a ->
        openCache(other).use { b ->
            val archives = (a.list().asSequence() + b.list().asSequence()).toSortedSet()
            for (archive in archives) {
                if (!a.exists(archive) || !b.exists(archive)) { differ("archive $archive: only in ${if (a.exists(archive)) "this" else "the other"}"); continue }
                fun groups(c: Cache) = c.list(archive).asSequence().associateBy { if (archive == MAPS) it.nameHash else it.id }
                val ga = groups(a); val gb = groups(b)
                val before = differences
                var stamps = 0
                for (g in (ga.keys + gb.keys).toSortedSet()) {
                    val x = ga[g]; val y = gb[g]
                    val name = if (archive == MAPS) mapNames[g] ?: "named $g" else "$g"
                    if (x == null || y == null) {
                        val (c, only) = if (x != null) a to x else b to y!!
                        val k = key(mapNames[only.nameHash].takeIf { archive == MAPS })
                        val sizes = c.list(archive, only.id).asSequence().map { f -> c.read(archive, only.id, f.id, k).let { try { it.readableBytes() } finally { it.release() } } }.toList()
                        differ("$archive/$name: only in ${if (x != null) "this" else "the other"} (${sizes.size} files, ${sizes.count { it == 1 }} of them 1 byte)")
                        continue
                    }
                    if (x.nameHash != y.nameHash) differ("$archive/$name: named ${x.nameHash} here, ${y.nameHash} in the other")
                    if (x.version != y.version || x.checksum != y.checksum) stamps++
                    if (x.checksum == y.checksum && x.length == y.length) continue
                    val k = key(mapNames[x.nameHash].takeIf { archive == MAPS })
                    val fa = a.list(archive, x.id).asSequence().map { it.id }.toSortedSet()
                    val fb = b.list(archive, y.id).asSequence().map { it.id }.toSortedSet()
                    for (f in (fa + fb).toSortedSet()) {
                        fun read(c: Cache, group: Int) = c.read(archive, group, f, k).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
                        // its size tells an empty definition holding a gap (1 byte) from content
                        if (f !in fa) { differ("$archive/$name/$f: only in the other (${read(b, y.id).size} bytes)"); continue }
                        if (f !in fb) { differ("$archive/$name/$f: only in this (${read(a, x.id).size} bytes)"); continue }
                        val ba = read(a, x.id); val bb = read(b, y.id)
                        if (!ba.contentEquals(bb)) differ("$archive/$name/$f: differs (${ba.size} bytes here, ${bb.size} in the other)")
                    }
                }
                println("archive $archive: ${ga.size} groups here, ${gb.size} in the other, ${differences - before} differences, $stamps with another version or CRC")
            }
        }
    }
    println("$differences differences")
    return differences
}
