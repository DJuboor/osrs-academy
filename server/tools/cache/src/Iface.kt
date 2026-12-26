package academy.cache

import io.netty.buffer.Unpooled
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.file.Path

/** Interfaces are archive 3, a group per interface, a file per component. */
const val IFACES = 3

/** A component type's flag that its model ids are 4 bytes (the client's Component.WIDE_MODELS). */
const val WIDE_MODELS = 0x40

private val CP1252 = Charset.forName("windows-1252")

/**
 * A 530 if1 component (the RT4 client's Component.decodeIf1), read only as far as finding the fields an edit
 * changes: its y (bytes 6-7), a layer's scroll height, a text's string and a model's id. Every other byte is carried
 * through, and a component the reader doesn't cover (an inventory, an if3 component) stops the tool.
 */
class If1(val bytes: ByteArray) {
    var scrollAt = -1; private set
    var textAt = -1; private set
    var textEnd = -1; private set
    var modelAt = -1; private set
    /** Its model ids are 4 bytes (type flag 0x40, the client's Component.WIDE_MODELS): a model past 65535. */
    val wide = bytes[0].toInt() and 0xff != 255 && bytes[0].toInt() and WIDE_MODELS != 0
    val type = (bytes[0].toInt() and 0xff).let { if (wide) it and WIDE_MODELS.inv() else it }

    init {
        check(type != 255) { "an if3 component" }
        val b = ByteBuffer.wrap(bytes)
        fun u8() = b.get().toInt() and 0xff
        fun u16() = b.short.toInt() and 0xffff
        fun skip(n: Int) = b.position(b.position() + n)
        fun str() { while (b.get() != 0.toByte()) Unit }
        val menu = bytes[1].toInt() and 0xff
        skip(17) // type, menu, content type, x, y, width, height, alpha, parent, hovered sibling
        repeat(u8()) { skip(3) } // cs1 comparisons
        repeat(u8()) { skip(u16() * 2) } // cs1 instructions
        if (type == 0) { scrollAt = b.position(); skip(3) }
        if (type == 1) skip(3)
        check(type != 2) { "an inventory component" }
        if (type == 3) skip(1)
        if (type == 1 || type == 4) skip(6)
        if (type == 4) { textAt = b.position(); str(); textEnd = b.position(); str() }
        if (type == 1 || type == 3 || type == 4) skip(4)
        if (type == 3 || type == 4) skip(12)
        if (type == 5) skip(8)
        if (type == 6) { modelAt = b.position(); skip(if (wide) 18 else 14) }
        if (type == 8) str()
        if (menu == 2) { str(); str(); skip(2) }
        if (menu in listOf(1, 4, 5, 6)) str()
        check(b.position() == bytes.size) { "if1 component: ${bytes.size - b.position()} bytes past what it reads" }
    }

    /** A copy moved down [dy], with [text] (a text component) and [model] (a model component) in place of its own. */
    fun copy(dy: Int, text: String? = null, model: Int? = null): ByteArray {
        var out = bytes.copyOf()
        val y = ((out[6].toInt() and 0xff) shl 8 or (out[7].toInt() and 0xff)).toShort() + dy
        out[6] = (y shr 8).toByte(); out[7] = y.toByte()
        if (model != null) {
            check(modelAt >= 0) { "not a model component" }
            if (wide) ByteBuffer.wrap(out).putInt(modelAt, model)
            else if (model <= 0xFFFF) { out[modelAt] = (model shr 8).toByte(); out[modelAt + 1] = model.toByte() }
            else { // widen both model ids (the model, the active model; 65535 was none, -1 in 4 bytes)
                val active = ((out[modelAt + 2].toInt() and 0xff) shl 8 or (out[modelAt + 3].toInt() and 0xff)).let { if (it == 0xFFFF) -1 else it }
                out[0] = (out[0].toInt() or WIDE_MODELS).toByte()
                out = out.copyOfRange(0, modelAt) + ByteBuffer.allocate(8).putInt(model).putInt(active).array() + out.copyOfRange(modelAt + 4, out.size)
            }
        }
        if (text != null) {
            check(textAt >= 0) { "not a text component" }
            out = out.copyOfRange(0, textAt) + text.toByteArray(CP1252) + byteArrayOf(0) + out.copyOfRange(textEnd, out.size)
        }
        return out
    }

    fun withScrollHeight(h: Int): ByteArray {
        check(scrollAt >= 0) { "not a layer" }
        return bytes.copyOf().also { it[scrollAt] = (h shr 8).toByte(); it[scrollAt + 1] = h.toByte() }
    }
}

/** A new component [to] of interface [iface]: component [from] moved down [dy], with [text] or [model] changed. */
data class IfCopy(val iface: Int, val from: Int, val to: Int, val dy: Int, val text: String? = null, val model: Int? = null)

/** Layer [component]'s scroll height set to [height]. */
data class IfScroll(val iface: Int, val component: Int, val height: Int)

/** Text [from], a whole null-ended string of [file] in [group] of [archive], reads [to]: a component's text, option or name, or a script's string. */
data class TextEdit(val archive: Int, val group: Int, val file: Int, val from: String, val to: String) {
    /** [bytes] with every [from] a [to]: strings end in a null in both formats, and nothing in them counts their bytes. */
    fun apply(bytes: ByteArray): ByteArray {
        val text = String(bytes, Charsets.ISO_8859_1)
        check("$from\u0000" in text) { "no \"$from\" in $archive:$group:$file" }
        return text.replace("$from\u0000", "$to\u0000").toByteArray(Charsets.ISO_8859_1)
    }
}

/** An if3 component [to] of interface [iface] added: [from] whole, with every null-ended string of [texts] the one it maps to. */
data class If3Copy(val iface: Int, val from: Int, val to: Int, val texts: Map<String, String>)

/** Applies [CONTACT_COPIES]; a component already so is left alone, another in its place stops the tool. */
fun editContactWindow(root: Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        for (c in CONTACT_COPIES) {
            val bytes = c.texts.entries.fold(cache.read(IFACES, c.iface, c.from).bytes()) { b, (was, now) -> TextEdit(IFACES, c.iface, c.from, was, now).apply(b) }
            if (cache.exists(IFACES, c.iface, c.to)) {
                check(cache.read(IFACES, c.iface, c.to).bytes().contentEquals(bytes)) { "interface ${c.iface}:${c.to} is another component" }
                println("interface ${c.iface}:${c.to} (unchanged)")
                continue
            }
            println("interface ${c.iface}:${c.to}: ${c.iface}:${c.from}, ${c.texts.values}")
            if (!dryRun) cache.write(IFACES, c.iface, c.to, Unpooled.wrappedBuffer(bytes))
        }
    }
}

/** Applies [TEXT_EDITS] and [BODY_TAB] to the base's own components and scripts. */
fun editTexts(root: Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        for ((at, edits) in TEXT_EDITS.groupBy { Triple(it.archive, it.group, it.file) }) {
            val bytes = edits.fold(cache.read(at.first, at.second, at.third).bytes()) { b, e -> e.apply(b) }
            for (e in edits) println("text ${at.first}:${at.second}:${at.third}: \"${e.from}\" reads \"${e.to}\"")
            if (!dryRun) cache.write(at.first, at.second, at.third, Unpooled.wrappedBuffer(bytes))
        }
        val (iface, component, art) = BODY_TAB
        val tab = cache.read(IFACES, iface, component).bytes() // if3: its sprite's id is bytes 19-22
        check(ByteBuffer.wrap(tab).getInt(19) == art.first) { "interface $iface:$component isn't sprite ${art.first}" }
        ByteBuffer.wrap(tab).putInt(19, art.second)
        println("interface $iface:$component: sprite ${art.second}")
        if (!dryRun) cache.write(IFACES, iface, component, Unpooled.wrappedBuffer(tab))
    }
}

/** Applies [IF_COPIES] and [IF_SCROLLS]; a component already as edited is left alone. */
fun editInterfaceRows(root: Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        fun read(iface: Int, file: Int): ByteArray? = cache.readOrNull(IFACES, iface, file)
        val writes = sortedMapOf<Pair<Int, Int>, ByteArray>(compareBy({ it.first }, { it.second }))
        for (c in IF_COPIES) {
            val bytes = If1(checkNotNull(read(c.iface, c.from)) { "interface ${c.iface}:${c.from} doesn't exist" }).copy(c.dy, c.text, c.model)
            If1(bytes) // still reads whole
            if (read(c.iface, c.to)?.contentEquals(bytes) == true) { println("interface ${c.iface}:${c.to} (unchanged)"); continue }
            writes[c.iface to c.to] = bytes
            println("interface ${c.iface}:${c.to}: ${c.iface}:${c.from} moved down ${c.dy}" + (c.text?.let { ", \"$it\"" } ?: "") + (c.model?.let { ", model $it" } ?: ""))
        }
        for (s in IF_SCROLLS) {
            val have = checkNotNull(read(s.iface, s.component))
            val bytes = If1(have).withScrollHeight(s.height)
            if (have.contentEquals(bytes)) { println("interface ${s.iface}:${s.component} scroll ${s.height} (unchanged)"); continue }
            writes[s.iface to s.component] = bytes
            println("interface ${s.iface}:${s.component}: scroll height ${s.height}")
        }
        if (!dryRun) for ((at, bytes) in writes) cache.write(IFACES, at.first, at.second, Unpooled.wrappedBuffer(bytes))
    }
}

/**
 * The shop window's (620) tabs for a shop of several stocks: the Smuggler's Resources, Supplies and Tools
 * (core.game.shops.Shop shows and switches them, its TAB and TAB_NAMES mirror these). Each is 530's own Player Stock tab
 * (the layers 26 and 27, their sprites 17 and 30, their texts 19 and 31) one tab's step along from the last, hidden until
 * the server shows it: components 35-37 the tabs not chosen, 38-40 the chosen ones, 41-52 each layer's sprite and text.
 */
val SHOP_TABS = listOf("Resources", "Supplies", "Tools")
const val SHOP = 620
const val SHOP_TAB = 35

fun shopTabs(): Map<Int, ByteArray> {
    val out = sortedMapOf<Int, ByteArray>()
    val n = SHOP_TABS.size
    for ((i, name) in SHOP_TABS.withIndex()) for (chosen in listOf(false, true)) {
        val layer = SHOP_TAB + i + if (chosen) n else 0
        val art = SHOP_TAB + 2 * n + 2 * (layer - SHOP_TAB)
        out[layer] = if3(0, 23 + 107 * i, 58, 115, 25, 0xffff, byteArrayOf(0, 0, 0, 0, 0), listOf(name), hidden = true)
        out[art] = if3Graphic(0, 2, 115, 20, layer, if (chosen) 1015 else 1016)
        out[art + 1] = if3Text(3, 3, 103, 20, layer, name, if (chosen) 0xff981f else 0xbf751d, font = 495)
    }
    return out
}

/** Writes [shopTabs] after 530's 35 components; one already so is left alone, another in its place stops the tool. */
fun editShopTabs(root: Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        val tabs = shopTabs()
        val have = cache.list(IFACES, SHOP).asSequence().map { it.id }.filter { it >= SHOP_TAB }.toList()
        check(have.isEmpty() || have == tabs.keys.toList()) { "interface $SHOP holds $have, not the shop tabs'" }
        for ((component, bytes) in tabs) {
            if (have.isNotEmpty() && cache.read(IFACES, SHOP, component).bytes().contentEquals(bytes)) { println("interface $SHOP:$component (unchanged)"); continue }
            println("interface $SHOP:$component: a shop tab's")
            if (!dryRun) cache.write(IFACES, SHOP, component, Unpooled.wrappedBuffer(bytes))
        }
    }
}

