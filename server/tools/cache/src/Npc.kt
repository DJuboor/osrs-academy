package academy.cache

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset

private val CP1252 = Charset.forName("windows-1252")

/**
 * A 530 NPC definition as its opcode stream. NPCs share locs' name (2) and option (30-34) opcodes, so it decodes to a
 * [Loc] for [Loc.options] and [Loc.withOptions]; every other opcode is carried through byte for byte. Field lengths
 * follow the client's NpcType.decode; an opcode it does not know stops the tool rather than guess.
 */
object Npc {
    fun decode(id: Int, data: ByteArray): Loc = Loc(id, ops(id, data))

    /**
     * A new NPC's definition from [data] (another NPC's): [name], combat [level], [scale] percent of its size (opcodes
     * 97 and 98, on top of any it had) and [recolour] (opcode 40, find to replace) in place of its recolours. Its models,
     * animations, size and options stay, so the server can drive it as the NPC it copies; [options] (slots 1-5, null
     * an empty slot), when given, replace the options.
     */
    fun lookalike(id: Int, data: ByteArray, name: String, level: Int, scale: Int, recolour: Map<Int, Int>, options: List<String?>? = null,
                  look: NpcLook? = null, resize: Pair<Int, Int>? = null): ByteArray {
        val ops = ops(id, data)
        fun had(op: Int) = if (look != null) null else ops.firstOrNull { it.first == op }?.second?.let { ((it[0].toInt() and 0xff) shl 8) or (it[1].toInt() and 0xff) }
        val out = ByteArrayOutputStream()
        fun short(op: Int, value: Int) { out.write(op); out.write(value ushr 8); out.write(value) }
        // a look of its own (OSRS's models) drops [from]'s models, chat heads and size, and its render animation when it brings one
        val dropped = if (look == null) emptySet() else setOf(1, 12, 60, 1 + WIDE, 60 + WIDE) + (if (look.bas != null) setOf(127) else emptySet()) +
            if (look.turn != null) setOf(103) else emptySet()
        for ((op, payload) in ops) if (op !in setOf(2, 40, 95, 97, 98) && op !in dropped && (options == null || op !in 30..34)) {
            out.write(op)
            out.write(payload)
        }
        if (look != null) {
            modelOp(1, look.models).let { op -> out.write(op); out.write(look.models.size); look.models.forEach { out.modelId(op, it) } }
            if (look.heads.isNotEmpty()) modelOp(60, look.heads).let { op -> out.write(op); out.write(look.heads.size); look.heads.forEach { out.modelId(op, it) } }
            out.write(12); out.write(look.size)
            look.bas?.let { short(127, it) }
            look.turn?.let { short(103, it) }
        }
        out.write(2)
        out.write(name.toByteArray(CP1252))
        out.write(0)
        options?.forEachIndexed { i, o ->
            if (o != null) {
                out.write(30 + i)
                out.write(o.toByteArray(CP1252))
                out.write(0)
            }
        }
        short(95, level)
        short(97, resize?.first ?: ((had(97) ?: 128) * scale / 100))
        short(98, resize?.second ?: ((had(98) ?: 128) * scale / 100))
        out.write(40)
        out.write(recolour.size)
        for ((find, replace) in recolour) out.write(byteArrayOf((find ushr 8).toByte(), find.toByte(), (replace ushr 8).toByte(), replace.toByte()))
        out.write(0)
        return out.toByteArray()
    }

    /** [data] with the render animation [bas] (opcode 127) added, all else as it was; null when it has that one already. */
    fun withStance(id: Int, data: ByteArray, bas: Int): ByteArray? {
        val own = ops(id, data).firstOrNull { it.first == 127 }?.second?.let { ((it[0].toInt() and 0xff) shl 8) or (it[1].toInt() and 0xff) }
        if (own == bas) return null
        check(own == null) { "npc $id: has BAS $own of its own" }
        return data.copyOf(data.size - 1) + byteArrayOf(127, (bas ushr 8).toByte(), bas.toByte(), 0)
    }

    private fun ops(id: Int, data: ByteArray): List<Pair<Int, ByteArray>> {
        val buf = ByteBuffer.wrap(data)
        val ops = mutableListOf<Pair<Int, ByteArray>>()
        while (true) {
            check(buf.hasRemaining()) { "npc $id: definition ends without opcode 0" }
            val op = buf.get().toInt() and 0xff
            if (op == 0) break
            val start = buf.position()
            skip(id, op, buf)
            ops += op to data.copyOfRange(start, buf.position())
        }
        check(!buf.hasRemaining()) { "npc $id: ${buf.remaining()} bytes after opcode 0" }
        return ops
    }

    private fun skip(id: Int, op: Int, buf: ByteBuffer) {
        fun u8() = buf.get().toInt() and 0xff
        fun skip(n: Int) = buf.position(buf.position() + n)
        fun string() { while (buf.get() != 0.toByte()) Unit }
        when (op) {
            1, 60 -> skip(u8() * 2)
            1 + WIDE, 60 + WIDE -> skip(u8() * 4)
            2, in 30..34 -> string()
            12, 100, 101, 119, 125, 128 -> skip(1)
            95, 97, 98, 102, 103, 122, 123, 126, 127, 137 -> skip(2)
            114, 115 -> skip(2)
            135, 136 -> skip(3)
            113 -> skip(4)
            134 -> skip(9)
            40, 41 -> skip(u8() * 4)
            42 -> skip(u8())
            121 -> skip(u8() * 4)
            106, 118 -> { skip(if (op == 118) 6 else 4); skip((u8() + 1) * 2) }
            93, 99, 107, 109, 111 -> Unit
            249 -> repeat(u8()) { val isString = u8() == 1; skip(3); if (isString) string() else skip(4) }
            else -> error("npc $id: unknown opcode $op")
        }
    }
}

/**
 * An NPC's own look, in place of the NPC it copies: [models] (from [NEW_MODELS] or 530's), chat [heads], [size] in tiles,
 * its render animation [bas] ([NEW_BAS]; none keeps [from]'s, as a person's look on a person's stance does) and its
 * [turn] speed (opcode 103; none keeps [from]'s, 0 never turns: the client draws it facing south).
 */
data class NpcLook(val models: List<Int>, val heads: List<Int> = emptyList(), val size: Int = 1, val bas: Int? = null, val turn: Int? = null)

