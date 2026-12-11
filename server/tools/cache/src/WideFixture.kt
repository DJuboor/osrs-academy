package academy.cache

import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.openrs2.cache.Cache
import org.openrs2.cache.DiskStore
import org.openrs2.cache.Store
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** The fixture's model past 65535, and one under it that the same definitions name. */
const val WIDE_MODEL = 70000
const val NARROW_MODEL = 5

/**
 * The model-id fixture (server/src/test/resources/wide-cache), read by the client's WideModelIdsTest and the server's
 * WideModelIdsTest: a cache made by this tool's own writers with model [WIDE_MODEL] (a copy of a 530 model) and loc,
 * npc, obj, spot and interface component 0 naming it. Usage: `WideFixture <530 cache> <out>`; the out folder is replaced.
 */
fun main(args: Array<String>) {
    val (source, out) = args.map { Paths.get(it) }
    if (Files.exists(out)) Files.walk(out).sorted(Comparator.reverseOrder()).forEach(Files::delete)
    Files.createDirectories(out)
    fun ByteArray.buf() = Unpooled.wrappedBuffer(this)
    Cache.open(source).use { src ->
        fun read(archive: Int, group: Int, file: Int) = ByteBufUtil.getBytes(src.read(archive, group, file))
        val obj = Obj.decode(1205, read(OBJS, 1205 ushr 8, 1205 and 0xff)) // bronze dagger: worn models to replace
        val model = read(MODELS, obj.ops.first { it.first == 1 }.second.let { ((it[0].toInt() and 0xff) shl 8) or (it[1].toInt() and 0xff) }, 0)
        val iface = src.list(IFACES).asSequence().flatMap { g -> src.list(IFACES, g.id).asSequence().map { g.id to it.id } }
            .map { (g, f) -> read(IFACES, g, f) }.first { it[0].toInt() and 0xff == 6 && runCatching { If1(it) }.isSuccess }
        Cache.open(DiskStore.create(out).also { it.create(Store.ARCHIVESET) }).use { cache ->
            for (archive in listOf(IFACES, MODELS, LOCS, NPCS, OBJS, SPOTS)) cache.create(archive)
            cache.writeModel(WIDE_MODEL, model)
            cache.write(LOCS, 0, 0, Loc.decode(1276, read(LOCS, 1276 ushr 8, 1276 and 0xff))
                .lookalike("Wide loc", listOf("Look", null, null, null, null), listOf(WIDE_MODEL, NARROW_MODEL), 1, null, 128, shape = 10).buf())
            cache.write(NPCS, 0, 0, Npc.lookalike(0, read(NPCS, 0, 1), "Wide npc", 2, 128, emptyMap(),
                look = NpcLook(listOf(WIDE_MODEL, NARROW_MODEL), heads = listOf(WIDE_MODEL))).buf())
            cache.write(OBJS, 0, 0, obj.withOsrsLook(OsrsLook(WIDE_MODEL, WIDE_MODEL, NARROW_MODEL, 1000, 0, 0, 0, 0, 0)).buf())
            cache.write(SPOTS, 0, 0, NewSpot(0, WIDE_MODEL, 0).encode().buf())
            cache.write(IFACES, 0, 0, If1(iface).copy(0, model = WIDE_MODEL).buf())
        }
    }
    // read back with this tool's own readers
    Cache.open(out).use { cache ->
        fun read(archive: Int) = ByteBufUtil.getBytes(cache.read(archive, 0, 0))
        check(Loc.decode(0, read(LOCS)).models == listOf(WIDE_MODEL, NARROW_MODEL))
        check(If1(read(IFACES)).let { it.wide && it.type == 6 })
        check(ByteBufUtil.getBytes(cache.read(MODELS, WIDE_MODEL, 0)).isNotEmpty())
    }
    println("wrote $out")
}
