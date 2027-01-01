package academy.cache

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset

private val CP1252 = Charset.forName("windows-1252")

/**
 * A 530 obj (item) definition as its opcode stream, like [Loc]: the name (2) and inventory options (35-39) are
 * understood, every other opcode is carried byte for byte. New objs are made with [lookalike], options set with [withOptions]. Field lengths follow the server's
 * ItemDefinition.parseDefinition; an opcode it does not know stops the tool rather than guess.
 */
class Obj(val id: Int, val ops: List<Pair<Int, ByteArray>>) {
    val name: String? get() = ops.firstOrNull { it.first == 2 }?.let { readString(ByteBuffer.wrap(it.second)) }

    val options: List<String?>
        get() {
            val out = arrayOfNulls<String>(5)
            for ((op, payload) in ops) if (op in 35..39) out[op - 35] = readString(ByteBuffer.wrap(payload))
            return out.toList()
        }

    /**
     * A new obj that looks like this one (its model, zoom, rotation, offsets and recolours) and has [name] and
     * [options], members-only when [members] (opcode 16); notes, lending, stacking, value and equipment are left out.
     */
    fun lookalike(name: String, options: List<String?>, members: Boolean = true, ground: Map<Int, String> = emptyMap()): ByteArray {
        val out = ByteArrayOutputStream()
        for ((op, payload) in ops) if (op in LOOK) {
            out.write(op)
            out.write(payload)
        }
        out.write(2)
        out.write(name.toByteArray(CP1252))
        out.write(0)
        options.forEachIndexed { slot, text ->
            if (text != null) {
                out.write(35 + slot)
                out.write(text.toByteArray(CP1252))
                out.write(0)
            }
        }
        for ((slot, text) in ground) { out.write(30 + slot); out.write(text.toByteArray(CP1252)); out.write(0) }
        if (members) out.write(16)
        out.write(0)
        return out.toByteArray()
    }

    /** The definition with OSRS's [look] in place of its own (models, zoom, rotation, offsets, recolours) and its worn models. */
    fun withOsrsLook(look: OsrsLook): ByteArray {
        val out = ByteArrayOutputStream()
        for ((op, value) in listOf(1 to look.model, 4 to look.zoom, 5 to look.xan, 6 to look.yan, 95 to look.zan, 7 to look.xoff, 8 to look.yoff, 23 to look.male, 25 to look.female, 90 to look.maleHead, 91 to look.femaleHead)) {
            if (op in WORN_MODELS && value < 0) continue
            val to = if (op == 1 || op in WORN_MODELS) modelOp(op, listOf(value)) else op
            out.write(to)
            out.modelId(to, value)
        }
        look.maleShift?.let { out.shift(125, it) }
        look.femaleShift?.let { out.shift(126, it) }
        for ((op, payload) in ops) if (op !in LOOK && op !in WORN_MODELS && op !in WORN_SHIFTS) {
            out.write(op)
            out.write(payload)
        }
        out.write(0)
        return out.toByteArray()
    }

    /** The definition with [colours] (opcode 40, find to replace) as its recolours, in place of any it had. */
    fun withRecolour(colours: Map<Int, Int>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((op, payload) in ops) if (op != 40) {
            out.write(op)
            out.write(payload)
        }
        out.write(40)
        out.write(colours.size)
        for ((find, replace) in colours) out.write(byteArrayOf((find ushr 8).toByte(), find.toByte(), (replace ushr 8).toByte(), replace.toByte()))
        out.write(0)
        return out.toByteArray()
    }

    /** The definition with [value] (opcode 12) as its price. */
    fun withValue(value: Int): ByteArray {
        val out = ByteArrayOutputStream()
        for ((op, payload) in ops) if (op != 12) {
            out.write(op)
            out.write(payload)
        }
        out.write(12)
        out.write(ByteBuffer.allocate(4).putInt(value).array())
        out.write(0)
        return out.toByteArray()
    }

    /** The definition stackable (opcode 11) with [counts] as its stack looks (opcodes 100 on): the objs shown for a stack of 2, 3, ... */
    fun withStack(counts: List<Int>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((op, payload) in ops) if (op != 11 && op !in 100..109) {
            out.write(op)
            out.write(payload)
        }
        out.write(11)
        counts.forEachIndexed { i, obj ->
            out.write(100 + i)
            out.write(byteArrayOf((obj ushr 8).toByte(), obj.toByte(), 0, (i + 2).toByte()))
        }
        out.write(0)
        return out.toByteArray()
    }

    /** The definition with obj [note] (opcode 97) as its noted form. */
    fun withNote(note: Int): ByteArray {
        val out = ByteArrayOutputStream()
        for ((op, payload) in ops) if (op != 97) {
            out.write(op)
            out.write(payload)
        }
        out.write(byteArrayOf(97, (note ushr 8).toByte(), note.toByte(), 0))
        return out.toByteArray()
    }

    /** The woman's worn models' shift (opcode 126), or null for none. */
    val femaleShift: Triple<Int, Int, Int>? get() = ops.firstOrNull { it.first == 126 }?.second?.let { (x, y, z) -> Triple(x.toInt(), y.toInt(), z.toInt()) }

    /** The definition with [shift] as the woman's worn models' (opcode 126). */
    fun withFemaleShift(shift: Triple<Int, Int, Int>): ByteArray {
        val out = ByteArrayOutputStream()
        for ((op, payload) in ops) if (op != 126) {
            out.write(op)
            out.write(payload)
        }
        out.shift(126, shift)
        out.write(0)
        return out.toByteArray()
    }

    /** The definition with [newName] (opcode 2) where its name was. */
    fun withName(newName: String): ByteArray {
        val out = ByteArrayOutputStream()
        for ((op, payload) in ops) {
            out.write(op)
            if (op == 2) {
                out.write(newName.toByteArray(CP1252))
                out.write(0)
            } else out.write(payload)
        }
        out.write(0)
        return out.toByteArray()
    }

    /** The definition flagged for the Grand Exchange search (opcode 65), the flag last. */
    fun withStockMarket(): ByteArray {
        val out = ByteArrayOutputStream()
        for ((op, payload) in ops) if (op != 65) {
            out.write(op)
            out.write(payload)
        }
        out.write(65)
        out.write(0)
        return out.toByteArray()
    }

    /** The definition re-encoded with [newOptions]; option opcodes go where the first one was. */
    fun withOptions(newOptions: List<String?>): ByteArray {
        val out = ByteArrayOutputStream()
        val at = ops.indexOfFirst { it.first in 35..39 }.let { if (it < 0) ops.size else it }
        fun writeOptions() = newOptions.forEachIndexed { slot, text ->
            if (text != null) {
                out.write(35 + slot)
                out.write(text.toByteArray(CP1252))
                out.write(0)
            }
        }
        ops.forEachIndexed { i, (op, payload) ->
            if (i == at) writeOptions()
            if (op !in 35..39) {
                out.write(op)
                out.write(payload)
            }
        }
        if (at == ops.size) writeOptions()
        out.write(0)
        return out.toByteArray()
    }

    /** The opcodes other than the inventory options, for checking an edit touched nothing else. */
    fun rest(): List<String> = ops.filter { it.first !in 35..39 }.map { "${it.first}:${it.second.contentToString()}" }

    companion object {
        /** Model (1, or its [WIDE] twin), zoom and rotation (4-6, 95), offsets (7, 8), recolour and retexture (40, 41). */
        private val LOOK = setOf(1, 1 + WIDE, 4, 5, 6, 7, 8, 40, 41, 95)

        fun decode(id: Int, data: ByteArray): Obj {
            val buf = ByteBuffer.wrap(data)
            val ops = mutableListOf<Pair<Int, ByteArray>>()
            while (true) {
                check(buf.hasRemaining()) { "obj $id: definition ends without opcode 0" }
                val op = buf.get().toInt() and 0xff
                if (op == 0) break
                val start = buf.position()
                skip(id, op, buf)
                ops += op to data.copyOfRange(start, buf.position())
            }
            check(!buf.hasRemaining()) { "obj $id: ${buf.remaining()} bytes after opcode 0" }
            return Obj(id, ops)
        }

        private fun skip(id: Int, op: Int, buf: ByteBuffer) {
            fun u8() = buf.get().toInt() and 0xff
            fun skip(n: Int) = buf.position(buf.position() + n)
            when (op) {
                2, 3, in 30..39 -> readString(buf)
                10, 11, 16, 65 -> Unit
                1, 4, 5, 6, 7, 8, 23, 24, 25, 26, 78, 79, 90, 91, 92, 93, 95, 97, 98, 110, 111, 112, 121, 122 -> skip(2)
                12, 1 + WIDE, in WORN_MODELS.map { it + WIDE } -> skip(4)
                96, 113, 114, 115 -> skip(1)
                40, 41 -> skip(u8() * 4)
                42 -> skip(u8())
                in 100..109 -> skip(4)
                125, 126, 127, 128, 129, 130 -> skip(3)
                249 -> repeat(u8()) { val isString = u8() == 1; skip(3); if (isString) readString(buf) else skip(4) }
                else -> error("obj $id: unknown opcode $op")
            }
        }

        private fun readString(buf: ByteBuffer): String {
            val start = buf.position()
            while (buf.get() != 0.toByte()) Unit
            return String(buf.array(), start, buf.position() - start - 1, CP1252)
        }
    }

    /** The params (opcode 249): key to an Int or a String. */
    val params: Map<Int, Any>
        get() {
            val payload = ops.firstOrNull { it.first == 249 }?.second ?: return emptyMap()
            val buf = ByteBuffer.wrap(payload)
            val out = linkedMapOf<Int, Any>()
            repeat(buf.get().toInt() and 0xff) {
                val isString = buf.get().toInt() == 1
                val key = (buf.get().toInt() and 0xff shl 16) or (buf.get().toInt() and 0xff shl 8) or (buf.get().toInt() and 0xff)
                out[key] = if (isString) readString(buf) else buf.int
            }
            return out
        }

    /** The definition re-encoded with [newParams] as its params (opcode 249), where they were or else at the end. */
    fun withParams(newParams: Map<Int, Any>): ByteArray {
        val out = ByteArrayOutputStream()
        val at = ops.indexOfFirst { it.first == 249 }.let { if (it < 0) ops.size else it }
        fun writeParams() {
            if (newParams.isEmpty()) return
            out.write(249)
            out.write(newParams.size)
            for ((key, value) in newParams) {
                out.write(if (value is String) 1 else 0)
                out.write(key ushr 16)
                out.write(key ushr 8)
                out.write(key)
                if (value is String) {
                    out.write(value.toByteArray(CP1252))
                    out.write(0)
                } else {
                    out.write(ByteBuffer.allocate(4).putInt(value as Int).array())
                }
            }
        }
        ops.forEachIndexed { i, (op, payload) ->
            if (i == at) writeParams()
            if (op != 249) {
                out.write(op)
                out.write(payload)
            }
        }
        if (at == ops.size) writeParams()
        out.write(0)
        return out.toByteArray()
    }

    /** The definition with [from]'s worn models added (male and female, their second and third, the heads) and their shifts: a new obj made wearable. */
    fun withWornModels(from: Obj): ByteArray {
        val out = ByteArrayOutputStream()
        for ((op, payload) in ops + from.ops.filter { it.first in WORN_MODELS || it.first in WORN_SHIFTS }) {
            out.write(op)
            out.write(payload)
        }
        out.write(0)
        return out.toByteArray()
    }
}

/** The worn models' opcodes: male and female, their second and third models, the head models; their [WIDE] twins. */
private val WORN_MODELS = setOf(23, 24, 25, 26, 78, 79, 90, 91, 92, 93).let { it + it.map { op -> op + WIDE } }

/** The worn models' shifts, male and female: x, y (down) and z. */
private val WORN_SHIFTS = 125..126

private fun ByteArrayOutputStream.shift(op: Int, by: Triple<Int, Int, Int>) {
    write(op)
    write(byteArrayOf(by.first.toByte(), by.second.toByte(), by.third.toByte()))
}
