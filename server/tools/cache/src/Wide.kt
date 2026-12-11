package academy.cache

import io.netty.buffer.Unpooled
import org.openrs2.cache.Cache
import org.openrs2.cache.Js5Index
import org.openrs2.cache.Js5Protocol
import java.io.ByteArrayOutputStream

/**
 * Model ids past 65535. 530 reads a model id in 2 bytes, so each definition opcode that names models (loc 1 and 5, npc
 * 1 and 60, obj 1, 23-26, 78, 79, 90-93, spot 1, idk 2 and 60-69) has a twin at [WIDE] past it, laid out the same with
 * every model id in 4 bytes (the client's RawModel.WIDE_OPCODE, the server's Definition.WIDE_MODEL_OPCODE). A twin is
 * written only when one of its ids needs it, so every definition 530 shipped is byte for byte as it was.
 */
const val WIDE = 150

/** [op], or its wide twin when one of [ids] is past 65535. */
fun modelOp(op: Int, ids: Collection<Int>): Int = if (ids.any { it > 0xFFFF }) op + WIDE else op

/** Model [id] as [op] carries it: 4 bytes in a wide twin (op past [WIDE]), else 2. */
fun ByteArrayOutputStream.modelId(op: Int, id: Int) {
    if (op > WIDE) { write(id ushr 24); write(id ushr 16) }
    write(id ushr 8)
    write(id)
}

/** The model ids of a model-list payload ([count] then ids, each followed by [after] bytes), 4 bytes each when [op] is a wide twin. */
fun modelIds(op: Int, payload: ByteArray, after: Int = 0): List<Int> {
    val width = if (op > WIDE) 4 else 2
    return (0 until (payload[0].toInt() and 0xff)).map { i ->
        val at = 1 + i * (width + after)
        (0 until width).fold(0) { v, k -> (v shl 8) or (payload[at + k].toInt() and 0xff) }
    }
}

/**
 * Writes model [id] (archive 7, a group of one file). Past 65534 the archive's reference table goes to protocol 7
 * (OpenRS2's "smart": group ids, counts and file ids past 65535; the client's Js5Index reads it), which 530's protocol
 * 6 can't hold; the store gives such a group OpenRS2's extended sector header, which the client and server read.
 */
fun Cache.writeModel(id: Int, bytes: ByteArray) {
    if (id >= 0xFFFF) smartIndex(MODELS)
    write(MODELS, id, 0, Unpooled.wrappedBuffer(bytes))
}

/** Puts [archive]'s reference table in protocol 7 when it is written next. OpenRS2 keeps an archive's index private, hence reflection. */
fun Cache.smartIndex(archive: Int) {
    val archives = Cache::class.java.getDeclaredField("archives").apply { isAccessible = true }.get(this) as Array<*>
    val holder = checkNotNull(archives[archive]) { "archive $archive doesn't exist" }
    val index = org.openrs2.cache.Archive::class.java.getDeclaredField("index").apply { isAccessible = true }.get(holder) as Js5Index
    if (index.protocol < Js5Protocol.SMART) index.protocol = Js5Protocol.SMART
}
