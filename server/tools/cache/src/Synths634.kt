package academy.cache

import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.openrs2.cache.Cache
import java.io.File
import java.nio.file.Path

/** Sound effects are archive 4, a group (of one file) each. */
const val SYNTHS = 4

/**
 * The sounds of 2009-2010's monsters (rs634/synth, as rs634_synth.py exported it) at their own ids, which 530 leaves free.
 * Runs before the 575, 601 and 634 ports, whose seqs then keep the sounds they name ([synthIds], Rs575Porter.sounds).
 */
fun editSynths(root: Path, dryRun: Boolean) {
    val dir = root.toAbsolutePath().parent.parent.resolve("tools/cache/rs634/synth").toFile() // server/data/cache -> server/tools/...
    val files = dir.listFiles().orEmpty().filter { it.name.endsWith(".dat") }.sortedBy { it.nameWithoutExtension.toInt() }
    check(files.isNotEmpty()) { "$dir: rs634_synth.py's export is missing" }
    openCache(root).use { cache ->
        var n = 0
        for (f in files) {
            val id = f.nameWithoutExtension.toInt()
            val bytes = f.readBytes()
            val have = if (cache.exists(SYNTHS, id, 0)) cache.read(SYNTHS, id, 0).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } } else null
            if (have != null) { check(have.contentEquals(bytes)) { "sound $id is taken" }; continue }
            if (!dryRun) cache.write(SYNTHS, id, 0, Unpooled.wrappedBuffer(bytes))
            n++
        }
        println("archive $SYNTHS: 2009-2010's monster sounds, ${files.size} (${if (n == 0) "unchanged" else "$n written"})")
    }
}

/** Every sound id [cache] holds. */
fun synthIds(cache: Cache): Set<Int> = cache.list(SYNTHS).asSequence().map { it.id }.toSet()

/** The sounds a seq's opcode 13 ([p]) names: a frame's sound and the ones it may play instead. */
fun soundsOf(p: ByteArray): Set<Int> {
    val ids = mutableSetOf<Int>()
    var at = 2
    repeat(((p[0].toInt() and 0xff) shl 8) or (p[1].toInt() and 0xff)) {
        val n = p[at++].toInt() and 0xff
        for (i in 0 until n) {
            ids += ((p[at].toInt() and 0xff) shl 8) or (p[at + 1].toInt() and 0xff)
            at += if (i == 0) 3 else 2 // the first carries its loops and radius
        }
    }
    check(at == p.size) { "a seq's sounds: ${p.size - at} bytes over" }
    return ids
}
