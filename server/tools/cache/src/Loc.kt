package academy.cache

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset

private val CP1252 = Charset.forName("windows-1252")

/** The opcodes that make a loc's look: models (1, 5 and their [WIDE] twins), size (14, 15), lighting (29, 39), recolours (40) and retextures (41). */
val LOOK = setOf(1, 5, 1 + WIDE, 5 + WIDE, 14, 15, 29, 39, 40, 41)

/** A loc's model opcodes: 1 (each model with its shape), 5 (models alone) and their [WIDE] twins. */
private val MODEL_OPS = setOf(1, 5, 1 + WIDE, 5 + WIDE)

/**
 * A 530 loc definition as its opcode stream. Only the options (opcodes 30-34) and the name (2) are understood; every
 * other opcode is carried through byte for byte, so an edit cannot disturb anything else. Field lengths follow the
 * server's SceneryDefinition.parseDefinition; an opcode it does not know stops the tool rather than guess.
 */
class Loc(val id: Int, private val ops: List<Pair<Int, ByteArray>>) {
    val name: String? get() = ops.firstOrNull { it.first == 2 }?.let { readString(ByteBuffer.wrap(it.second)) }

    val options: List<String?>
        get() {
            val out = arrayOfNulls<String>(5)
            for ((op, payload) in ops) if (op in 30..34) {
                out[op - 30] = readString(ByteBuffer.wrap(payload)).takeUnless { it.equals("hidden", true) }
            }
            return out.toList()
        }

    /** The definition re-encoded with [newOptions]; option opcodes go where the first one was. */
    fun withOptions(newOptions: List<String?>): ByteArray {
        val out = ByteArrayOutputStream()
        val at = ops.indexOfFirst { it.first in 30..34 }.let { if (it < 0) ops.size else it }
        fun writeOptions() = newOptions.forEachIndexed { slot, text ->
            if (text != null) {
                out.write(30 + slot)
                out.write(text.toByteArray(CP1252))
                out.write(0)
            }
        }
        ops.forEachIndexed { i, (op, payload) ->
            if (i == at) writeOptions()
            if (op !in 30..34) {
                out.write(op)
                out.write(payload)
            }
        }
        if (at == ops.size) writeOptions()
        out.write(0)
        return out.toByteArray()
    }

    /** The definition re-encoded with [from]'s look ([LOOK]) in place of its own; the look goes where its first look opcode was. */
    fun withLook(from: Loc): ByteArray {
        val out = ByteArrayOutputStream()
        val kept = ops.filter { it.first !in LOOK }
        val at = ops.indexOfFirst { it.first in LOOK }.let { if (it < 0) 0 else ops.take(it).count { op -> op.first !in LOOK } }
        fun write(op: Pair<Int, ByteArray>) { out.write(op.first); out.write(op.second) }
        kept.forEachIndexed { i, op -> if (i == at) from.ops.filter { it.first in LOOK }.forEach(::write); write(op) }
        if (at == kept.size) from.ops.filter { it.first in LOOK }.forEach(::write)
        out.write(0)
        return out.toByteArray()
    }

    /**
     * The definition byte for byte with its animation (opcode 24) set to [anim], in place of any it had, started on its
     * first frame (opcode 89) as the cache's own animated locs are, so a row of them plays in step.
     */
    fun withAnim(anim: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(24); out.write(anim ushr 8); out.write(anim and 0xff)
        out.write(89)
        for ((op, payload) in ops) if (op != 24 && op != 89) { out.write(op); out.write(payload) }
        out.write(0)
        return out.toByteArray()
    }

    /** The definition byte for byte with its map icon (opcode 60) [icon]. */
    fun withMapIcon(icon: Int): ByteArray {
        check(ops.count { it.first == 60 } == 1) { "loc $id has no map icon" }
        val out = ByteArrayOutputStream()
        for ((op, payload) in ops) { out.write(op); out.write(if (op == 60) byteArrayOf((icon ushr 8).toByte(), icon.toByte()) else payload) }
        out.write(0)
        return out.toByteArray()
    }

    /**
     * The definition byte for byte with each model of opcodes 1 and 5 that [swap] names replaced, and its recolours
     * (opcode 40) replaced by [recolour] when that is given.
     */
    fun withModels(swap: Map<Int, Int>, recolour: Map<Int, Int>): ByteArray {
        val out = ByteArrayOutputStream()
        fun w16(v: Int) { out.write(v ushr 8); out.write(v) }
        fun writeRecolour() { out.write(40); out.write(recolour.size); recolour.forEach { (from, to) -> w16(from); w16(to) } }
        for ((op, payload) in ops) when {
            op in MODEL_OPS -> {
                val shaped = op % WIDE == 1
                val models = modelIds(op, payload, if (shaped) 1 else 0).map { swap[it] ?: it }
                val width = if (op > WIDE) 4 else 2
                val to = modelOp(op % WIDE, models)
                out.write(to); out.write(models.size)
                models.forEachIndexed { i, m ->
                    out.modelId(to, m)
                    if (shaped) out.write(payload[1 + i * (width + 1) + width].toInt())
                }
            }
            op == 40 && recolour.isNotEmpty() -> writeRecolour()
            else -> { out.write(op); out.write(payload) }
        }
        if (recolour.isNotEmpty() && ops.none { it.first == 40 }) writeRecolour()
        out.write(0)
        return out.toByteArray()
    }

    /** The multiloc's child locs by state (opcode 77 or 92), 65535 for none. */
    val children: List<Int> get() = ops.firstOrNull { it.first == 77 || it.first == 92 }?.let { (op, p) ->
        val at = if (op == 92) 6 else 4
        (0..(p[at].toInt() and 0xff)).map { u16(p, at + 1 + it * 2) }
    } ?: emptyList()

    /** The definition byte for byte with its multiloc's children at [states] (state to child loc) set, the list grown with none (65535) to reach them. */
    fun withStates(states: Map<Int, Int>): ByteArray {
        val (multi, p) = ops.first { it.first == 77 || it.first == 92 }
        val at = if (multi == 92) 6 else 4
        val kids = children.toMutableList()
        while (kids.size <= states.keys.max()) kids += 65535
        states.forEach { (state, loc) -> kids[state] = loc }
        check(kids.size <= 256) { "loc $id: ${kids.size} states, past a multiloc's 256" }
        val out = ByteArrayOutputStream()
        for ((op, payload) in ops) {
            out.write(op)
            if (op != multi) { out.write(payload); continue }
            out.write(payload, 0, at); out.write(kids.size - 1); kids.forEach { out.write(it ushr 8); out.write(it and 0xff) }
        }
        out.write(0)
        return out.toByteArray()
    }

    /** The models of opcode 5 (models with no shape) or else 1 (each with its shape), either [WIDE] or not, the size (14, 15), the animation (24) and the scale (65-67). */
    val models: List<Int> get() = ops.firstOrNull { it.first % WIDE == 5 && it.first in MODEL_OPS }?.let { (op, m) -> modelIds(op, m) }
        ?: ops.firstOrNull { it.first % WIDE == 1 && it.first in MODEL_OPS }?.let { (op, m) -> modelIds(op, m, after = 1) } ?: emptyList()
    val size: Pair<Int, Int> get() = (ops.firstOrNull { it.first == 14 }?.second?.get(0)?.toInt() ?: 1) to (ops.firstOrNull { it.first == 15 }?.second?.get(0)?.toInt() ?: 1)
    val recolour: Map<Int, Int> get() = ops.firstOrNull { it.first == 40 }?.second?.let { r -> (0 until (r[0].toInt() and 0xff)).associate { u16(r, 1 + it * 4) to u16(r, 3 + it * 4) } } ?: emptyMap()
    val anim: Int? get() = ops.firstOrNull { it.first == 24 }?.second?.let { u16(it, 0) }
    /** Opcode [op]'s payload, or null if the definition lacks it. */
    fun payload(op: Int): ByteArray? = ops.firstOrNull { it.first == op }?.second
    val scale: List<Int> get() = (65..67).map { op -> ops.firstOrNull { it.first == op }?.second?.let { u16(it, 0) } ?: 128 }

    /**
     * A new loc made from this one: its opcodes but the look ([LOOK]), animation (24), scale (65-67), name and
     * options, which come from the arguments, the look first: [size] by [sizeY] tiles and [recolour] (opcode 40, find
     * to replace), none unless given, as OSRS's models carry their own colours. The models have no shape (opcode 5,
     * drawn only as a centrepiece) unless [shape] gives them one (opcode 1).
     */
    fun lookalike(name: String, options: List<String?>, models: List<Int>, size: Int, anim: Int?, scale: Int, shape: Int? = null,
        sizeY: Int = size, recolour: Map<Int, Int> = emptyMap(), light: Pair<Int, Int>? = null, interactive: Boolean = false, anySide: Boolean = false): ByteArray {
        val out = ByteArrayOutputStream()
        fun u16(v: Int) { out.write(v ushr 8); out.write(v) }
        val op = modelOp(if (shape == null) 5 else 1, models)
        out.write(op); out.write(models.size)
        models.forEach { out.modelId(op, it); if (shape != null) out.write(shape) }
        if (size != 1 || sizeY != 1) { out.write(14); out.write(size); out.write(15); out.write(sizeY) }
        if (recolour.isNotEmpty()) { out.write(40); out.write(recolour.size); recolour.forEach { (from, to) -> u16(from); u16(to) } }
        if (light != null) { out.write(29); out.write(light.first); out.write(39); out.write(light.second) }
        if (anim != null) { out.write(24); u16(anim) }
        if (scale != 128) for (op in 65..67) { out.write(op); u16(scale) }
        for ((op, payload) in ops) if (op !in LOOK && op != 24 && op !in 65..67 && op != 2 && op !in 30..34 && !(interactive && op == 19) && !(anySide && op == 69)) {
            out.write(op)
            out.write(payload)
        }
        out.write(2)
        out.write(name.toByteArray(CP1252))
        out.write(0)
        options.forEachIndexed { slot, text ->
            if (text != null) {
                out.write(30 + slot)
                out.write(text.toByteArray(CP1252))
                out.write(0)
            }
        }
        out.write(0)
        return out.toByteArray()
    }

    /** The look opcodes ([LOOK]), as [rest] gives the others. */
    fun look(): List<String> = ops.filter { it.first in LOOK }.map { "${it.first}:${it.second.contentToString()}" }

    /** The opcodes other than the options, for checking an edit touched nothing else. */
    fun rest(): List<String> = ops.filter { it.first !in 30..34 }.map { "${it.first}:${it.second.contentToString()}" }

    companion object {
        fun decode(id: Int, data: ByteArray): Loc {
            val buf = ByteBuffer.wrap(data)
            val ops = mutableListOf<Pair<Int, ByteArray>>()
            while (true) {
                check(buf.hasRemaining()) { "loc $id: definition ends without opcode 0" }
                val op = buf.get().toInt() and 0xff
                if (op == 0) break
                val start = buf.position()
                skip(id, op, buf)
                ops += op to data.copyOfRange(start, buf.position())
            }
            check(!buf.hasRemaining()) { "loc $id: ${buf.remaining()} bytes after opcode 0" }
            return Loc(id, ops)
        }

        private fun skip(id: Int, op: Int, buf: ByteBuffer) {
            fun u8() = buf.get().toInt() and 0xff
            fun skip(n: Int) = buf.position(buf.position() + n)
            when (op) {
                1 -> skip(u8() * 3)
                5 -> skip(u8() * 2)
                1 + WIDE -> skip(u8() * 5)
                5 + WIDE -> skip(u8() * 4)
                2, in 30..34 -> readString(buf)
                14, 15, 19, 28, 29, 39, 69, 75, 81, 101 -> skip(1)
                24, 60, 65, 66, 67, 68, 70, 71, 72, 93, 102 -> skip(2)
                17, 18, 21, 22, 23, 27, 62, 64, 73, 74, 82, 88, 89, 90, 91, 94, 95, 96, 97 -> Unit
                40, 41 -> skip(u8() * 4)
                42 -> skip(u8())
                77, 92 -> { skip(if (op == 92) 6 else 4); skip((u8() + 1) * 2) }
                78 -> skip(3)
                79 -> { skip(5); skip(u8() * 2) }
                100 -> skip(3)
                249 -> repeat(u8()) { val isString = u8() == 1; skip(3); if (isString) readString(buf) else skip(4) }
                else -> error("loc $id: unknown opcode $op")
            }
        }

        private fun u16(b: ByteArray, at: Int) = ((b[at].toInt() and 0xff) shl 8) or (b[at + 1].toInt() and 0xff)

        private fun readString(buf: ByteBuffer): String {
            val start = buf.position()
            while (buf.get() != 0.toByte()) Unit
            return String(buf.array(), start, buf.position() - start - 1, CP1252)
        }
    }
}
