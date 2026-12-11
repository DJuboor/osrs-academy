package academy.cache

import io.netty.buffer.ByteBuf
import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.openrs2.cache.Cache
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.file.Path

/** Clientscripts are archive 12, a group (of one file) each. */
const val SCRIPTS = 12

private val CP1252 = Charset.forName("windows-1252")

/**
 * A 530 clientscript as the RT4 client's ClientScript decode reads it: its name, its instructions (an opcode and an
 * operand: a string for 3, a byte for 21, 38, 39 and opcodes from 100, an int otherwise), its locals and arguments,
 * and its switch tables (a value to a jump from the instruction after the switch).
 */
class Cs2(bytes: ByteArray) {
    private val name: ByteArray
    val ops = ArrayList<Int>()
    val operands = ArrayList<Any>()
    private val locals: ByteArray
    val switches = ArrayList<LinkedHashMap<Int, Int>>()
    /** Whether the script has a switch block, even an empty one (a count of 0, as 530's script 5). */
    private val switchBlock: Boolean

    init {
        val b = ByteBuffer.wrap(bytes)
        val switchLength = b.getShort(bytes.size - 2).toInt() and 0xffff
        val end = bytes.size - 2 - switchLength - 12
        val count = b.getInt(end)
        locals = bytes.copyOfRange(end + 4, end + 12)
        b.position(end + 12)
        switchBlock = switchLength > 0
        if (switchLength > 0) repeat(b.get().toInt() and 0xff) {
            switches += LinkedHashMap<Int, Int>().also { t -> repeat(b.short.toInt() and 0xffff) { t[b.int] = b.int } }
        }
        fun str(): String { val from = b.position(); while (b.get() != 0.toByte()) Unit; return String(bytes, from, b.position() - from - 1, CP1252) }
        b.position(0)
        str()
        name = bytes.copyOfRange(0, b.position())
        while (b.position() < end) {
            val op = b.short.toInt() and 0xffff
            ops += op
            operands += when {
                op == 3 -> str()
                op < 100 && op != 21 && op != 38 && op != 39 -> b.int
                else -> b.get().toInt() and 0xff
            }
        }
        check(ops.size == count) { "clientscript: ${ops.size} instructions read, $count declared" }
    }

    fun encode(): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        out.write(name)
        for ((op, v) in ops.zip(operands)) {
            out.writeShort(op)
            when {
                op == 3 -> { out.write((v as String).toByteArray(CP1252)); out.write(0) }
                op < 100 && op != 21 && op != 38 && op != 39 -> out.writeInt(v as Int)
                else -> out.write(v as Int)
            }
        }
        out.writeInt(ops.size)
        out.write(locals)
        val switchStart = bytes.size()
        if (switchBlock || switches.isNotEmpty()) {
            out.write(switches.size)
            for (t in switches) { out.writeShort(t.size); for ((k, jump) in t) { out.writeInt(k); out.writeInt(jump) } }
        }
        out.writeShort(bytes.size() - switchStart)
        return bytes.toByteArray()
    }

    /**
     * Adds [row] after its sub-menu's last row of its level or below (the rows after it move down one), as a copy of the
     * sub-menu's last plain row's case (one level-up line, no second requirement), or with a [GuideRow.note] its last
     * noted row's (a second line under the name: Herblore's ingredients, a helmet's other levels), with the level, obj,
     * name, note and level-up line's object (and, where given, its lead-in and tail) changed; false if a row of its obj and name
     * is there already.
     */
    fun addRow(row: GuideRow): Boolean {
        val outer = ops.indexOf(SWITCH)
        val case = outer + 1 + checkNotNull(switches[operands[outer] as Int][row.submenu]) { "guide ${row.script}: no sub-menu ${row.submenu}" }
        val inner = (case until case + 3).first { ops[it] == SWITCH }
        val rows = switches[operands[inner] as Int]
        val starts = rows.mapValues { inner + 1 + it.value }
        if (starts.values.any { ops[it] == 0 && operands[it + 1] == row.obj && operands[it + 2] == row.name }) return false
        val lastIndex = starts.keys.max()
        fun case(at: Int) = (at..(at until ops.size).first { ops[it] == RETURN }).toList()
        val shape = if (row.note == null) ROW_OPS else NOTED_ROW_OPS
        val last = starts.entries.sortedByDescending { it.key }.map { it.value }
            .firstOrNull { at -> case(at).map { ops[it] } == shape && operands[at + shape.size - 2] == 5 }
            ?: error("guide ${row.script}: sub-menu ${row.submenu} has no ${if (row.note == null) "plain" else "noted"} row")
        val at = if (row.note == null) PLAIN_AT else NOTED_AT
        val template = case(last)
        val index = 1 + (starts.filter { (_, at) -> ops[at] == 0 && operands[at] as Int <= row.level }.keys.maxOrNull() ?: -1)
        val jump = ops.size - (inner + 1)
        if (index <= lastIndex) {
            val moved = rows.entries.map { (k, j) -> (if (k >= index) k + 1 else k) to j }
            rows.clear()
            (moved + (index to jump)).sortedBy { it.first }.forEach { (k, j) -> rows[k] = j }
        } else rows[index] = jump
        for (op in template) {
            ops += ops[op]
            operands += when (op - last) {
                0 -> row.level; 1 -> row.obj; 2 -> row.name; at.note -> row.note!!; at.lead -> row.lead ?: operands[op]
                at.unlocks -> row.unlocks; at.tail -> row.tail ?: operands[op]
                else -> operands[op]
            }
        }
        return true
    }

    private companion object {
        const val SWITCH = 51
        const val RETURN = 21
        /** A plain row's case: its level, obj and name, then its level-up line joined from five strings, and return. */
        val ROW_OPS = listOf(0, 0, 3, 3, 3, 3, 3, 3, 37, 21)
        /** A noted row's: its level, obj, then its name, a line break and the note joined, then the level-up line, and return. */
        val NOTED_ROW_OPS = listOf(0, 0, 3, 3, 3, 37, 3, 3, 3, 3, 3, 37, 21)
        /** Where in a row's case its note (a plain row has none: -1), lead-in, level-up object and tail are. */
        class At(val note: Int, val lead: Int, val unlocks: Int, val tail: Int)
        val PLAIN_AT = At(-1, 3, 5, 7)
        val NOTED_AT = At(4, 6, 8, 10)
    }
}

/**
 * A row in sub-menu [submenu] of a skill guide (interface 499), after the last of its [level] or below: its clientscript
 * [script] returns a row's level, obj (the icon), [name] (with a [note] under it where given) and level-up line ("[lead]<col>[unlocks]</col>[tail]", the
 * sub-menu's last row's lead-in and tail where not given) by sub-menu and index, and script 23 lists the rows until one
 * returns obj -1.
 */
data class GuideRow(val script: Int, val submenu: Int, val level: Int, val obj: Int, val name: String, val unlocks: String,
    val lead: String? = null, val tail: String? = null, val note: String? = null)

/** Applies [GUIDE_ROWS]; a row whose obj and name its sub-menu already has is left alone. */
fun editGuides(root: Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        for ((script, rows) in GUIDE_ROWS.groupBy { it.script }) {
            val have = cache.read(SCRIPTS, script, 0).bytes()
            val cs = Cs2(have)
            check(cs.encode().contentEquals(have)) { "clientscript $script: re-encoding changed it" }
            for (row in rows) println("clientscript $script sub-menu ${row.submenu}: ${row.level} ${row.name} (${row.obj})" + if (cs.addRow(row)) "" else " (unchanged)")
            val bytes = cs.encode()
            check(Cs2(bytes).encode().contentEquals(bytes)) { "clientscript $script: encoding" }
            if (!dryRun && !bytes.contentEquals(have)) cache.write(SCRIPTS, script, 0, Unpooled.wrappedBuffer(bytes))
        }
    }
}

private fun ByteBuf.bytes(): ByteArray = try { ByteBufUtil.getBytes(this) } finally { release() }
