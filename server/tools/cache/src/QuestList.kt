package academy.cache

import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.openrs2.cache.Cache
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.file.Path

private val CP1252 = Charset.forName("windows-1252")

/**
 * A quest added to the quest list (interface 274) as 530 lists its own: a text row of 274 (one of its hidden holiday
 * rows, as the academy client lays 274 out only with its 166 components), shown, named and given the members' rows'
 * mouse-leave hook (script9(index)); enum 209 maps [index] to the row and enum 504 the row to the name it sorts by;
 * script5 answers the row's colour from [varbit] (complete at [complete]); scripts 7 and 1411 count to the last index.
 */
data class QuestRow(val index: Int, val component: Int, val name: String, val varbit: Int, val complete: Int)

/** The quests' rows: (index, button) for the Quest constructor are (164 + i, component). */
val QUEST_ROWS = listOf(
    QuestRow(131, 7, "The Tale of the Muspah", 5826, 100),
    QuestRow(132, 8, "Missing My Mummy", 5827, 100),
    QuestRow(133, 10, "The Curse of Arrav", 5858, 100),
    QuestRow(134, 11, "The Temple at Senntisten", 5859, 100),
)

private const val QUEST_LIST = 274
private const val ENUMS = 17
private const val ENUM_ROWS = 209
private const val ENUM_SORT = 504
private const val LAST_530 = 130

/** An if3 component: the bytes it is made of, cut where an edit changes them (the RT4 client's Component.decodeIf3). */
private class If3(val bytes: ByteArray) {
    var hiddenAt = -1; var textAt = -1; var textEnd = -1; var hooksAt = -1
    val hooks = ArrayList<List<Any>?>()
    var tail = ByteArray(0)

    init {
        val b = ByteBuffer.wrap(bytes)
        fun u8() = b.get().toInt() and 0xff
        fun u16() = b.short.toInt() and 0xffff
        fun str(): String { val f = b.position(); while (b.get() != 0.toByte()) Unit; return String(bytes, f, b.position() - f - 1, CP1252) }
        check(u8() == 255) { "not an if3 component" }
        var type = u8()
        if (type and 0x80 != 0) { type = type and 0x7f; str() }
        b.position(b.position() + 16) // client code, x, y, width, height, the four modes, the layer
        hiddenAt = b.position(); u8()
        check(type == 4) { "not a text component" }
        u16(); textAt = b.position(); str(); textEnd = b.position()
        b.position(b.position() + 8) // padding, aligns, shadow, colour
        val flags = (u8() shl 16) or u16()
        var key = u8()
        while (key != 0) { u8(); b.position(b.position() + 2); key = u8() }
        str()
        val opFlags = u8()
        repeat(opFlags and 0xf) { str() }
        if (opFlags shr 4 > 0) { u8(); u16() }
        if (opFlags shr 4 > 1) { u8(); u16() }
        b.position(b.position() + 3)
        str()
        if ((flags shr 11) and 0x7f != 0) b.position(b.position() + 6)
        hooksAt = b.position()
        repeat(20) {
            val n = u8()
            hooks += if (n == 0) null else List(n) { if (u8() == 0) b.int else str() }
        }
        tail = bytes.copyOfRange(b.position(), bytes.size)
    }

    fun edited(text: String, mouseLeave: List<Any>): ByteArray {
        val out = ByteArrayOutputStream()
        val d = DataOutputStream(out)
        d.write(bytes, 0, hiddenAt); d.write(0)
        d.write(bytes, hiddenAt + 1, textAt - hiddenAt - 1)
        d.write(text.toByteArray(CP1252)); d.write(0)
        d.write(bytes, textEnd, hooksAt - textEnd)
        hooks.forEachIndexed { i, h ->
            val hook = if (i == 2) mouseLeave else h
            d.write(hook?.size ?: 0)
            hook?.forEach { v -> if (v is Int) { d.write(0); d.writeInt(v) } else { d.write(1); d.write((v as String).toByteArray(CP1252)); d.write(0) } }
        }
        d.write(tail)
        return out.toByteArray()
    }

    val text get() = String(bytes, textAt, textEnd - textAt - 1, CP1252)
    val hidden get() = bytes[hiddenAt].toInt() != 0
}

/** An enum (config group 17): its opcodes, the int or string map kept as pairs in their order. */
private class Enum(bytes: ByteArray) {
    val head = ArrayList<Pair<Int, ByteArray>>()
    var mapOp = 0; var mapAt = -1
    val entries = LinkedHashMap<Int, Any>()

    init {
        val b = ByteBuffer.wrap(bytes)
        fun str(): String { val f = b.position(); while (b.get() != 0.toByte()) Unit; return String(bytes, f, b.position() - f - 1, CP1252) }
        while (true) {
            val op = b.get().toInt() and 0xff
            when (op) {
                0 -> break
                1, 2 -> head += op to byteArrayOf(b.get())
                3 -> head += op to (str().toByteArray(CP1252) + 0)
                4 -> head += op to ByteArray(4).also { b.get(it) }
                5, 6 -> { mapOp = op; mapAt = head.size; repeat(b.short.toInt() and 0xffff) { val k = b.int; entries[k] = if (op == 5) str() else b.int } }
                else -> error("enum opcode $op")
            }
        }
    }

    fun encode(): ByteArray {
        val out = ByteArrayOutputStream()
        val d = DataOutputStream(out)
        fun map() {
            d.write(mapOp); d.writeShort(entries.size)
            for ((k, v) in entries) { d.writeInt(k); if (v is Int) d.writeInt(v) else { d.write((v as String).toByteArray(CP1252)); d.write(0) } }
        }
        head.forEachIndexed { i, (op, p) -> if (i == mapAt) map(); d.write(op); d.write(p) }
        if (mapAt == head.size) map()
        d.write(0)
        return out.toByteArray()
    }
}

private val BRANCHES = setOf(6, 7, 8, 9, 10, 31, 32)

/** Applies [QUEST_ROWS]; what is already so is left alone. */
fun editQuestList(root: Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        fun read(a: Int, g: Int, f: Int) = cache.read(a, g, f).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
        fun write(what: String, a: Int, g: Int, f: Int, have: ByteArray, bytes: ByteArray) {
            if (have.contentEquals(bytes)) { println("$what (unchanged)"); return }
            println(what)
            if (!dryRun) cache.write(a, g, f, Unpooled.wrappedBuffer(bytes))
        }
        val last = QUEST_ROWS.maxOf { it.index }
        for (row in QUEST_ROWS) {
            val have = read(IFACES, QUEST_LIST, row.component)
            val c = If3(have)
            val bytes = c.edited(row.name, listOf(9, row.index))
            If3(bytes).also { check(it.text == row.name && !it.hidden && it.hooks[2] == listOf(9, row.index)) { "274:${row.component}: encoding" } }
            write("interface 274:${row.component}: \"${c.text}\" -> \"${row.name}\", shown, mouse-leave script9(${row.index})", IFACES, QUEST_LIST, row.component, have, bytes)
        }
        for ((id, value) in listOf(ENUM_ROWS to { r: QuestRow -> (QUEST_LIST shl 16) or r.component }, ENUM_SORT to { r: QuestRow -> r.name })) {
            val have = read(ENUMS, id ushr 8, id and 0xff)
            val e = Enum(have)
            check(Enum(have).encode().contentEquals(have)) { "enum $id: re-encoding changed it: ${have.take(24).joinToString(" ") { "%02x".format(it) }} vs ${Enum(have).encode().take(24).joinToString(" ") { "%02x".format(it) }}" }
            for (row in QUEST_ROWS) if (id == ENUM_ROWS) e.entries[row.index] = value(row) else e.entries[(QUEST_LIST shl 16) or row.component] = value(row)
            write("enum $id: the quest rows", ENUMS, id ushr 8, id and 0xff, have, e.encode())
        }
        // script5: a row's colour, a case per index (as In Pyre Need's, 530's index 129) before its closing return -1
        run {
            val have = read(SCRIPTS, 5, 0)
            val cs = Cs2(have)
            check(cs.encode().contentEquals(have)) { "clientscript 5: re-encoding changed it" }
            val ret = (cs.ops.size - 4).also { check(cs.ops[it] == 0 && cs.operands[it] == -1 && cs.ops[it + 1] == 21) { "clientscript 5: no closing return -1" } }
            val start = (0 until ret).first { cs.ops[it] == 33 && cs.ops[it + 1] == 0 && cs.operands[it + 1] == 129 }
            val template = (start until start + 20).also { check(cs.ops[it.last] == 21 && cs.ops[it.first + 4] == 25 && cs.ops[it.first + 6] == 8) { "clientscript 5: In Pyre Need's case isn't as it was" } }
            val missing = QUEST_ROWS.filter { r -> (0 until ret).none { cs.ops[it] == 33 && cs.ops[it + 1] == 0 && cs.operands[it + 1] == r.index } }
            val ops = ArrayList<Int>(); val operands = ArrayList<Any>()
            for (r in missing) for (i in template) {
                ops += cs.ops[i]
                operands += when (i - template.first) { 1 -> r.index; 4, 11 -> r.varbit; 5 -> r.complete; else -> cs.operands[i] }
            }
            for (i in 0 until ret) if (cs.ops[i] in BRANCHES && i + 1 + (cs.operands[i] as Int) > ret) cs.operands[i] = (cs.operands[i] as Int) + ops.size
            cs.ops.addAll(ret, ops); cs.operands.addAll(ret, operands)
            write("clientscript 5: cases ${missing.map { it.index }}", SCRIPTS, 5, 0, have, cs.encode())
        }
        // scripts 7 (colours) and 1411 (order): their loops over the members' rows end at the last index
        for (script in listOf(7, 1411)) {
            val have = read(SCRIPTS, script, 0)
            val cs = Cs2(have)
            for (i in cs.ops.indices) if (cs.ops[i] == 0 && cs.operands[i] == LAST_530) cs.operands[i] = last
            write("clientscript $script: members' rows to $last", SCRIPTS, script, 0, have, cs.encode())
        }
        // 530 keeps hidden rows for its holiday events and a script each that paints its row green, called by the list's
        // colouring (7) and the holiday rows' mouse-leave (396, 397), so a quest on such a row would read complete for
        // everyone until the mouse left its name. Each becomes a bare return, the row keeping the colour script 5 gives it
        for ((script, component) in HOLIDAY_GREEN) {
            if (QUEST_ROWS.none { it.component == component }) continue
            val have = read(SCRIPTS, script, 0)
            val cs = Cs2(have)
            if (cs.ops == listOf(RETURN)) { println("clientscript $script: a bare return (unchanged)"); continue }
            check(cs.ops == listOf(0, 0, IF_SETCOLOUR, RETURN, RETURN) && cs.operands[0] == GREEN && cs.operands[1] == (QUEST_LIST shl 16 or component)) {
                "clientscript $script isn't 530's green for 274:$component: ${cs.ops} ${cs.operands}"
            }
            cs.ops.clear(); cs.operands.clear()
            cs.ops.add(RETURN); cs.operands.add(0)
            write("clientscript $script: no green on 274:$component", SCRIPTS, script, 0, have, cs.encode())
        }
    }
}

/** 530's holiday rows' green: script to the row of 274 it paints. */
private val HOLIDAY_GREEN = mapOf(398 to 7, 399 to 10)
private const val GREEN = 0x00ff00
private const val IF_SETCOLOUR = 2101
private const val RETURN = 21
