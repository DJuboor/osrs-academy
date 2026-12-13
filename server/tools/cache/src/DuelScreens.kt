package academy.cache

import io.netty.buffer.Unpooled
import java.nio.file.Path

// ---- the Ladder's rated duels at the Duel Arena: the challenge's third row and the four screens it leads to ----

/**
 * The rated duel's screens, new interfaces past the cache's last (1191): the duel-kits screen (530's duel options look,
 * its frame and paperdoll), the kit builder and the seal (OSRS's Equip Your Character and Items Kept on Death look, as
 * the client draws 667 and 102), and the kit's pack in the side panel. The server fills them
 * (content.minigame.duel.RatedDuel, which mirrors the component numbers this prints).
 */
const val RATED_KITS = 1192
const val KIT_BUILDER = 1193
const val KIT_SEAL = 1194
const val KIT_PACK = 1195

/** The duel type dialog: Friendly Duel, Staked Duel and now Rated Duel, the third row one row's height below the second. */
const val DUEL_TYPE = 640
const val ROW = 46

/** A colour of 530's duel screens: their rule labels. */
private const val DIM = 0xc8a028
private const val ORANGE = 0xff981f
private const val WHITE = 0xffffff
private const val HOVER = 0x80000003.toInt() // a hook's argument: the component it runs for

/** An interface being built: its components in order, and the ones the server fills by name. */
class IfBuild(val id: Int) {
    val comps = ArrayList<ByteArray>()
    val named = LinkedHashMap<String, Int>()
    fun add(b: ByteArray, name: String? = null): Int = comps.size.also { comps.add(b); if (name != null) named[name] = it }
}

/**
 * An if3 component (Component.decodeIf3): [type] 0 layer, 3 rectangle, 4 text, 5 sprite, 9 line, with [body] its type's
 * fields; [ops] its options; [hooks] by index (0 onLoad, 1 onMouseOver, 2 onMouseLeave, 9 onOp), each a script and its
 * arguments; [cc] the client code (328: the local player's model).
 */
fun comp(type: Int, x: Int, y: Int, w: Int, h: Int, parent: Int, body: ByteArray, ops: List<String> = emptyList(), hidden: Boolean = false,
    hooks: Map<Int, List<Any>> = emptyMap(), cc: Int = 0): ByteArray {
    val o = java.io.ByteArrayOutputStream()
    fun u8(v: Int) = o.write(v)
    fun u16(v: Int) { o.write(v ushr 8); o.write(v) }
    fun i32(v: Int) { o.write(v ushr 24); o.write(v ushr 16); o.write(v ushr 8); o.write(v) }
    fun str(t: String) { o.write(t.toByteArray(Charsets.ISO_8859_1)); o.write(0) }
    u8(255); u8(type); u16(cc); u16(x); u16(y); u16(w); u16(h); repeat(4) { u8(0) }; u16(parent); u8(if (hidden) 1 else 0)
    o.write(body)
    val flags = ops.indices.fold(0) { m, i -> m or (1 shl (i + 1)) }
    u8(flags ushr 16); u8(flags ushr 8); u8(flags); u8(0)
    str(""); u8(ops.size); ops.forEach { str(it) }
    repeat(3) { u8(0) }; str("")
    for (i in 0 until 20) {
        val h = hooks[i]
        if (h == null) { u8(0); continue }
        u8(h.size)
        for (v in h) if (v is String) { u8(1); str(v) } else { u8(0); i32(v as Int) }
    }
    repeat(5) { u8(0) }
    return o.toByteArray()
}

private fun layerBody(scrollV: Int = 0) = byteArrayOf(0, 0, (scrollV ushr 8).toByte(), scrollV.toByte(), 0)
private fun spriteBody(sprite: Int, tile: Boolean, vflip: Boolean = false) =
    java.nio.ByteBuffer.allocate(15).putInt(sprite).putShort(0).put(if (tile) 1 else 0).put(0).put(0).putInt(0).put(if (vflip) 1 else 0).put(0).array()
private fun rectBody(rgb: Int, filled: Boolean, alpha: Int) = java.nio.ByteBuffer.allocate(6).putInt(rgb).put(if (filled) 1 else 0).put(alpha.toByte()).array()
private fun textBody(text: String, rgb: Int, font: Int, halign: Int, valign: Int, vpad: Int = 0): ByteArray {
    val o = java.io.ByteArrayOutputStream()
    o.write(font ushr 8); o.write(font); o.write(text.toByteArray(Charsets.ISO_8859_1)); o.write(0)
    o.write(vpad); o.write(halign); o.write(valign); o.write(1)
    o.write(rgb ushr 24); o.write(rgb ushr 16); o.write(rgb ushr 8); o.write(rgb)
    return o.toByteArray()
}

private fun IfBuild.layer(x: Int, y: Int, w: Int, h: Int, parent: Int, name: String? = null, scrollV: Int = 0, ops: List<String> = emptyList(),
    hooks: Map<Int, List<Any>> = emptyMap(), hidden: Boolean = false) = add(comp(0, x, y, w, h, parent, layerBody(scrollV), ops, hidden, hooks), name)
private fun IfBuild.sprite(x: Int, y: Int, w: Int, h: Int, parent: Int, sprite: Int, tile: Boolean = false, name: String? = null,
    ops: List<String> = emptyList(), hooks: Map<Int, List<Any>> = emptyMap(), hidden: Boolean = false, vflip: Boolean = false) =
    add(comp(5, x, y, w, h, parent, spriteBody(sprite, tile, vflip), ops, hidden, hooks), name)
private fun IfBuild.item(x: Int, y: Int, parent: Int, name: String?, ops: List<String> = emptyList()) = sprite(x, y, 36, 32, parent, -1, name = name, ops = ops)
private fun IfBuild.rect(x: Int, y: Int, w: Int, h: Int, parent: Int, rgb: Int, alpha: Int = 0, filled: Boolean = true, name: String? = null, hidden: Boolean = false) =
    add(comp(3, x, y, w, h, parent, rectBody(rgb, filled, alpha), hidden = hidden), name)
private fun IfBuild.text(x: Int, y: Int, w: Int, h: Int, parent: Int, text: String, rgb: Int, font: Int = 495, halign: Int = 0, valign: Int = 1,
    name: String? = null, ops: List<String> = emptyList(), hooks: Map<Int, List<Any>> = emptyMap(), vpad: Int = 0) =
    add(comp(4, x, y, w, h, parent, textBody(text, rgb, font, halign, valign, vpad), ops, hooks = hooks), name)

/** A button as 530's: a layer with [ops], its stone frame drawn by scripts 92 and 94 (hovered) round the backing or a
 *  [face] (black: the duel screens' Accept), a dark veil the server shows when it is the one chosen, and its word. */
private fun IfBuild.button(x: Int, y: Int, w: Int, h: Int, parent: Int, label: String, rgb: Int, name: String, ops: List<String>, font: Int = 495, over: Int? = null,
    face: Int? = null) {
    val b = layer(x, y, w, h, parent, name, ops = ops)
    if (face != null) rect(2, 2, w - 4, h - 4, b, face)
    frame(0, 0, w, h, b, hover = true)
    rect(3, 3, w - 6, h - 6, b, 0, alpha = 140, name = "$name.chosen", hidden = true)
    text(0, 0, w, h, b, label, rgb, font, halign = 1, name = "$name.text",
        hooks = if (over == null) emptyMap() else mapOf(1 to listOf(45, HOVER, over), 2 to listOf(45, HOVER, rgb)))
}

/** 530's stone frame (scripts 92, and 94 hovered), as its buttons have. */
private fun IfBuild.frame(x: Int, y: Int, w: Int, h: Int, parent: Int, hover: Boolean = false) =
    layer(x, y, w, h, parent, hooks = if (hover) mapOf(0 to listOf(92, HOVER), 1 to listOf(94, HOVER), 2 to listOf(92, HOVER)) else mapOf(0 to listOf(92, HOVER)))

/** A sunken box, as the duel screens' stake boxes: OSRS's groove round [w] x [h] (172 upright, 173 turned over, both dark
 *  side up and left as the 2007 boxes are), the backing showing through. */
private fun IfBuild.groove(x: Int, y: Int, w: Int, h: Int, parent: Int) {
    sprite(x - 15, y, 36, h, parent, OSRS + 172, tile = true)
    sprite(x + w - 21, y, 36, h, parent, OSRS + 172, tile = true)
    sprite(x, y - 15, w, 36, parent, OSRS + 173, tile = true, vflip = true)
    sprite(x, y + h - 21, w, 36, parent, OSRS + 173, tile = true, vflip = true)
}

/** The game's 1-px rule, as under Items Kept on Death's "Information:". */
private fun IfBuild.rule(x: Int, y: Int, w: Int, parent: Int) = rect(x, y, w, 1, parent, 0x726451)

/** 530's close button (535, hovered 536), as Equip Your Character's. */
private fun IfBuild.close(x: Int, y: Int, parent: Int, face: Int = 535) =
    sprite(x, y, 26, 23, parent, face, name = "close", ops = listOf("Close"), hooks = mapOf(1 to listOf(44, HOVER, face + 1), 2 to listOf(44, HOVER, face), 9 to listOf(29)))

/** 530's scrollbar (script 63 draws it, as Items Kept on Death's) for the layer [content]. */
private fun IfBuild.scrollbar(x: Int, y: Int, h: Int, parent: Int, content: Int) =
    layer(x, y, 16, h, parent, hooks = mapOf(0 to listOf(63, HOVER, (id shl 16) or content, 792, 789, 790, 791, 773, 788)))

/** The worn slots as the duel screens and Equip Your Character place them: equipment slot, x, y, silhouette (530's). */
private val DOLL = listOf(listOf(0, 61, 3, 156), listOf(1, 20, 42, 157), listOf(2, 61, 42, 158), listOf(13, 102, 42, 166), listOf(3, 5, 81, 159),
    listOf(4, 61, 81, 161), listOf(5, 117, 81, 162), listOf(7, 61, 121, 163), listOf(9, 5, 161, 164), listOf(10, 61, 161, 165), listOf(12, 117, 161, 160))

/** OSRS's slot places in Equip Your Character (the client's AcademyOsrsUi.SLOTS): equipment slot, x, y, silhouette. */
private val OSRS_DOLL = listOf(listOf(0, 56, 0, 156), listOf(1, 15, 39, 157), listOf(2, 56, 39, 158), listOf(13, 97, 39, 166), listOf(3, 0, 78, 159),
    listOf(4, 56, 78, 161), listOf(5, 112, 78, 162), listOf(7, 56, 118, 163), listOf(9, 0, 158, 164), listOf(10, 56, 158, 165), listOf(12, 112, 158, 160))

private const val OSRS = 30000 // the client's OSRS sprites: id 30000 + OSRS's

/**
 * The duel-kits screen: 530's duel options frame round the 2007 staked screen's layout. Left, on the stone, your rating
 * and won-lost, then the kits as radio rows with your record in each, the drawn kit first and ticked; the drawn kit
 * worn on the paperdoll; its pack in a sunken box the screen's full height on the right; the
 * opponent and their rating in the title; Accept and Decline. Mock coordinates are the window's (10, 9).
 */
fun ratedKitsComponents(rows: Int = 6): IfBuild = IfBuild(RATED_KITS).apply {
    val root = layer(0, 0, 512, 334, 65535)
    val X0 = 8; val Y0 = 4; val W = 496; val H = 318 // the backing, wide enough that the boxes sit whole inside the frame
    fun x(v: Int) = v + 10
    fun y(v: Int) = v + 9
    sprite(X0, Y0, W, H, root, 297, tile = true)
    sprite(X0 - 17, Y0 + 13, 23, H - 26, root, 821, tile = true)
    sprite(X0 + W - 16, Y0 + 13, 28, H - 28, root, 823, tile = true)
    sprite(X0 + 6, Y0 + H - 20, W - 12, 27, root, 822, tile = true)
    sprite(X0 + 5, Y0 - 15, W - 15, 28, root, 820, tile = true)
    sprite(X0 - 4, Y0 - 2, 32, 32, root, 824); sprite(X0 + W - 28, Y0 - 2, 32, 32, root, 825)
    sprite(X0 - 4, Y0 + H - 32, 32, 32, root, 826); sprite(X0 + W - 28, Y0 + H - 32, 32, 32, root, 827)
    sprite(X0 + 5, Y0 + 12, W - 10, 26, root, 828, tile = true); sprite(X0 - 4, Y0 + 14, 32, 32, root, 829); sprite(X0 + W - 28, Y0 + 14, 32, 32, root, 830)
    // the title
    text(x(8), Y0 + 6, 100, 18, root, "Rated duel with:", ORANGE)
    text(x(110), Y0 + 6, 98, 18, root, "", WHITE, name = "foe")
    text(x(210), Y0 + 6, 78, 18, root, "Their rating:", ORANGE)
    text(x(290), Y0 + 6, 60, 18, root, "", 0xff0000, name = "foe.rating")
    close(X0 + W - 34, Y0 + 4, root)
    // you: rating and won-lost over the game's 1-px rule, then a radio row per kit (the drawn one first and ticked)
    // with your record in it, under small headers
    text(x(14), y(43), 70, 16, root, "Rating", ORANGE); text(x(84), y(43), 72, 16, root, "", WHITE, halign = 2, name = "you.rating")
    text(x(14), y(59), 70, 16, root, "Won-lost", ORANGE); text(x(84), y(59), 72, 16, root, "", WHITE, halign = 2, name = "you.record")
    rule(x(14), y(80), 143, root)
    text(x(45), y(85), 40, 16, root, "Kit", DIM, font = 494)
    text(x(86), y(85), 70, 16, root, "Your record", DIM, font = 494, halign = 2)
    for (i in 0 until rows) {
        sprite(x(21), y(107 + 31 * i), 15, 15, root, if (i == 0) 1135 else 1134)
        text(x(45), y(106 + 31 * i), 85, 16, root, "", if (i == 0) ORANGE else DIM, name = "kit$i")
        text(x(116), y(106 + 31 * i), 40, 16, root, "", WHITE, halign = 2, name = "kit$i.record")
    }
    // the paperdoll
    val doll = layer(x(174), y(32), 159, 196, root)
    sprite(62, 21, 32, 158, doll, 841, tile = true)
    sprite(6, 99, 32, 80, doll, 841, tile = true)
    sprite(118, 99, 32, 80, doll, 841, tile = true)
    sprite(38, 43, 82, 32, doll, 828, tile = true)
    sprite(23, 82, 112, 32, doll, 828, tile = true)
    for ((slot, sx, sy, icon) in DOLL) {
        sprite(sx, sy, 36, 36, doll, 170)
        sprite(sx + 2, sy + 2, 32, 32, doll, icon, name = "slot$slot.empty")
        item(sx, sy + 2, doll, "slot$slot")
    }
    // Accept and Decline span the paperdoll's width, Decline's right edge on the ring slot's
    button(x(180), y(232), 68, 44, root, "Accept", 0x00cc00, "accept", listOf("Accept"), over = 0x00aa00, face = 0)
    button(x(257), y(232), 68, 44, root, "Decline", 0xcc0000, "decline", listOf("Decline"), over = 0xab0000, face = 0)
    text(x(168), y(278), 166, 20, root, "", 0xaaaaaa, font = 494, halign = 1, name = "status")
    // the drawn kit's pack, the box the screen's full height
    groove(x(335), y(28), 154, 273, root)
    for (i in 0 until 28) item(x(340 + Math.round(35.7 * (i % 4)).toInt()), y(37 + 37 * (i / 4)), root, "pack$i")
}

/** OSRS's steel-framed window (the client's AcademyOsrsUi.window) at ([wx], [wy]), [w] x [h], from its pieces; its title, its close. */
private fun IfBuild.osrsWindow(root: Int, wx: Int, wy: Int, w: Int, h: Int, title: String) {
    sprite(wx, wy, w, h, root, OSRS + 297, tile = true)
    sprite(wx + 6, wy + 16, w - 12, 36, root, OSRS + 2546, tile = true)
    sprite(wx + 25, wy - 15, w - 50, 36, root, OSRS + 314, tile = true)
    sprite(wx + 25, wy + h - 21, w - 50, 36, root, OSRS + 173, tile = true)
    sprite(wx - 15, wy + 30, 36, h - 60, root, OSRS + 172, tile = true)
    sprite(wx + w - 21, wy + 30, 36, h - 60, root, OSRS + 315, tile = true)
    sprite(wx, wy, 25, 30, root, OSRS + 310); sprite(wx + w - 25, wy, 25, 30, root, OSRS + 311)
    sprite(wx, wy + h - 30, 25, 30, root, OSRS + 312); sprite(wx + w - 25, wy + h - 30, 25, 30, root, OSRS + 313)
    text(wx, wy + 9, w, 14, root, title, ORANGE, font = 496, halign = 1, name = "title")
    close(wx + w - 33, wy + 6, root, OSRS + 535)
}

/**
 * The kit builder: Equip Your Character as the client draws it (OSRS's), the kit worn on the paperdoll and the
 * character, the bonuses' column an item search (the Ladder's list, the Grand Exchange's prices), the kit slots with
 * Save, Select and Delete, and the Withdraw quantities; the weight line the kit's worth against the budget. Mock
 * coordinates are the window's (6, 5).
 */
fun kitBuilderComponents(model: ByteArray, results: Int = 24): IfBuild = IfBuild(KIT_BUILDER).apply {
    val root = layer(0, 0, 512, 334, 65535)
    fun x(v: Int) = v + 6
    fun y(v: Int) = v + 5
    osrsWindow(root, 6, 5, 500, 324, "Build your kit")
    // the paperdoll, OSRS's
    val grid = layer(x(16), y(61), 148, 194, root)
    sprite(56, 18, 36, 124, grid, OSRS + 172, tile = true)
    sprite(0, 114, 36, 45, grid, OSRS + 172, tile = true)
    sprite(112, 114, 36, 45, grid, OSRS + 172, tile = true)
    sprite(35, 77, 78, 36, grid, OSRS + 173, tile = true)
    sprite(50, 38, 48, 36, grid, OSRS + 173, tile = true)
    for ((slot, sx, sy, icon) in OSRS_DOLL) {
        sprite(sx, sy, 36, 36, grid, OSRS + 170)
        sprite(sx + 2, sy + 2, 32, 32, grid, OSRS + icon, name = "slot$slot.empty")
        item(sx, sy + 2, grid, "slot$slot", listOf("Remove"))
    }
    // the kit's worth centred under the paperdoll, where the weight was, and its bar: a black rim, a dark track, a lit fill
    text(x(10), y(261), 158, 16, root, "", ORANGE, halign = 1, name = "worth")
    rect(x(29), y(280), 120, 10, root, 0x000000)
    rect(x(30), y(281), 118, 8, root, 0x201e1b)
    val bar = layer(x(30), y(281), 118, 8, root, name = "bar")
    val fill = layer(0, 0, 118, 8, bar, name = "bar.fill")
    rect(0, 0, 118, 1, fill, 0x60f060)
    rect(0, 1, 118, 6, fill, 0x0dc10d)
    rect(0, 7, 118, 1, fill, 0x067806)
    // the character, Equip Your Character's own model (the local player)
    add(model, "character")
    // the search: its words on the stone over the rule; the results in a sunken box. The buttons below sit on one grid
    // from 330 to 490.
    text(x(332), y(43), 50, 16, root, "Search:", ORANGE)
    text(x(384), y(43), 104, 16, root, "", WHITE, name = "query")
    rule(x(330), y(60), 160, root)
    groove(x(330), y(66), 160, 138, root)
    val found = layer(x(336), y(72), 132, 86, root, scrollV = (results / 4) * 40 + 6) // two whole rows in view
    scrollbar(x(468), y(72), 126, root, found)
    for (i in 0 until results) {
        item(33 * (i % 4), 10 + 40 * (i / 4), found, "result$i", listOf("Add"))
        text(2 + 33 * (i % 4), 6 + 40 * (i / 4), 33, 14, found, "", 0xffff00, font = 494, name = "result$i.price")
    }
    text(x(338), y(185), 120, 16, root, "", DIM, font = 494, name = "found")
    for (i in 1..4) button(x(330 + 26 * (i - 1)), y(213), 22, 21, root, "$i", WHITE, "kit$i", listOf("Choose"))
    text(x(440), y(215), 50, 16, root, "", ORANGE, name = "kit")
    text(x(330), y(246), 58, 16, root, "Withdraw:", ORANGE, font = 494)
    for ((i, q) in listOf("1", "4", "X", "All").withIndex()) button(x(390 + 24 * i), y(243), if (q == "All") 28 else 21, 21, root, q, WHITE, "qty$i", listOf("Withdraw-$q"))
    for ((i, s) in listOf("Save", "Select", "Delete").withIndex()) button(x(330 + 54 * i), y(273), 52, 31, root, s, ORANGE, s.lowercase(), listOf(s), font = 496, over = WHITE)
}

/** The kit's pack in the side panel, as the inventory lays its 28 slots out. */
fun kitPackComponents(): IfBuild = IfBuild(KIT_PACK).apply {
    val root = layer(0, 0, 190, 261, 65535)
    for (i in 0 until 28) item(16 + 42 * (i % 4), 8 + 36 * (i / 4), root, "pack$i", listOf("Remove-1", "Remove-All"))
}

/**
 * The seal: Items Kept on Death as the client draws it (OSRS's), the kit worn and its pack where the kept and lost items
 * were, the bracket and the worth against the budget in its information, and Seal kit in place of the kept count.
 */
fun kitSealComponents(): IfBuild = IfBuild(KIT_SEAL).apply {
    val root = layer(0, 0, 512, 334, 65535)
    fun x(v: Int) = v + 6
    fun y(v: Int) = v + 5
    osrsWindow(root, 6, 5, 500, 324, "Seal your kit")
    rect(x(12), y(41), 316, 270, root, 0x000000, alpha = 200) // Items Kept on Death's shaded item area
    sprite(x(317), y(36), 36, 282, root, OSRS + 172, tile = true)
    text(x(16), y(43), 200, 16, root, "Worn in the fight:", ORANGE)
    for (i in 0 until 11) item(x(14 + 38 * (i % 8)), y(62 + 38 * (i / 8)), root, "worn$i")
    text(x(16), y(145), 200, 16, root, "In the pack:", ORANGE)
    for (i in 0 until 28) item(x(14 + 38 * (i % 8)), y(164 + 36 * (i / 8)), root, "pack$i")
    // the information panel: its header and rule as Items Kept on Death has them, the words the kit's; nothing scrolls.
    // The worth where the lost items' was and Seal kit (the challenge dialog's stone button) where the kept count was,
    // centred in the panel.
    text(x(340), y(42), 130, 16, root, "Information:", ORANGE)
    rule(x(340), y(59), 101, root)
    text(x(342), y(63), 140, 156, root, "", ORANGE, font = 494, valign = 0, vpad = 13, name = "info")
    text(x(338), y(224), 150, 16, root, "Kit is worth:", ORANGE, halign = 1)
    text(x(338), y(237), 150, 16, root, "", ORANGE, halign = 1, name = "worth")
    button(x(358), y(266), 110, 31, root, "Seal kit", ORANGE, "seal", listOf("Seal kit"), font = 496, over = WHITE)
}

/** Component [file]'s bytes with ([dx], [dy]) added to its place and [dh] to its height (an if3 component, a name or not). */
fun moved(b: ByteArray, dy: Int = 0, dh: Int = 0): ByteArray {
    check(b[0] == 0xff.toByte())
    val at = 2 + (if (b[1].toInt() and 0x80 != 0) (2 until b.size).first { b[it] == 0.toByte() } - 1 else 0)
    val out = b.copyOf()
    fun add(i: Int, d: Int) { val v = (((out[i].toInt() and 0xff) shl 8) or (out[i + 1].toInt() and 0xff)).toShort() + d; out[i] = (v ushr 8).toByte(); out[i + 1] = v.toByte() }
    add(at + 4, dy); add(at + 8, dh)
    return out
}

/** The duel type dialog's script on varp 283 (varbit 4157: 1 friendly, 2 staked, 3 rated): it ticks the chosen radio. */
const val TYPE_LAYOUT = 561
private const val TYPE_VARBIT = 4157

/** The dialog's labels (Friendly Duel, Staked Duel, Rated Duel) by the varbit's value that chooses each. */
private val LABELS = mapOf(18 to 1, 19 to 2, 31 to 3)

/** A hook's bytes: the script and its int arguments, as [comp] writes them. */
private fun hook(vararg v: Int) = java.io.ByteArrayOutputStream().also { o ->
    o.write(v.size); for (x in v) { o.write(0); for (s in listOf(24, 16, 8, 0)) o.write(x ushr s) }
}.toByteArray()

/** [b] with its label's mouse-leave hook (script 45 back to orange) made [TYPE_LAYOUT], which colours it by the choice. */
private fun leaveByChoice(b: ByteArray): ByteArray {
    val from = hook(45, HOVER, ORANGE)
    val at = (0..b.size - from.size).filter { i -> from.indices.all { b[i + it] == from[it] } }.single()
    return b.copyOfRange(0, at) + hook(TYPE_LAYOUT) + b.copyOfRange(at + from.size, b.size)
}

/**
 * The duel type dialog's third row, Rated Duel with the player's rating: the dialog a row taller, its bottom, corners
 * and Challenge! button down a row, the staked row's lines again a row lower (25-28), a radio (29, ticked 30, which the
 * server shows), the row's label (31, Select as the others) and the rating (32, which the server sets). The labels are
 * white but the chosen one, orange ([typeLayout]); hovered, white.
 */
fun ratedRow(base: List<ByteArray>): List<ByteArray> {
    check(base.size == 25) { "interface $DUEL_TYPE: ${base.size} components, not 530's 25" }
    val out = base.toMutableList()
    for (i in listOf(18, 19)) out[i] = leaveByChoice(base[i])
    for (i in listOf(0, 1, 2, 4)) out[i] = moved(base[i], dh = ROW)
    for (i in listOf(6, 7, 9, 20, 23)) out[i] = moved(base[i], dy = ROW)
    for (i in listOf(12, 13, 16, 17)) out += moved(base[i], dy = ROW)
    out += comp(5, 188, 150 + ROW, 15, 15, 65535, spriteBody(1134, true), listOf("Ok"))
    out += comp(5, 188, 150 + ROW, 15, 15, 65535, spriteBody(1135, true), hidden = true)
    out += comp(4, 217, 150 + ROW, 64, 15, 65535, textBody("Rated Duel", WHITE, 494, 0, 1), listOf("Select"),
        hooks = mapOf(1 to listOf(45, HOVER, WHITE), 2 to listOf(TYPE_LAYOUT)))
    out += comp(4, 281, 150 + ROW, 47, 15, 65535, textBody("", 0xc8bfa8, 494, 2, 1))
    return out
}

private const val PUSH_INT = 0; private const val JUMP = 6; private const val IF_EQ = 8; private const val SWITCH = 51
private const val PUSH_VARBIT = 25; private const val IF_SETCOLOUR = 2101; private const val RETURN = 21

/** [TYPE_LAYOUT] with each label coloured by the choice (orange chosen, white not) before its return. */
fun typeLayout(cs: Cs2) {
    val ret = cs.ops.size - 1
    check(cs.ops[ret] == RETURN && cs.ops.count { it == RETURN } == 1) { "clientscript $TYPE_LAYOUT: not one closing return" }
    for ((label, choice) in LABELS) {
        val component = (DUEL_TYPE shl 16) or label
        val ops = listOf(PUSH_VARBIT, PUSH_INT, IF_EQ, PUSH_INT, PUSH_INT, IF_SETCOLOUR, JUMP, PUSH_INT, PUSH_INT, IF_SETCOLOUR)
        val operands = listOf<Any>(TYPE_VARBIT, choice, 4, WHITE, component, 0, 3, ORANGE, component, 0)
        cs.ops.addAll(cs.ops.size - 1, ops); cs.operands.addAll(cs.operands.size - 1, operands)
    }
}

/** The chat type of a rated duel offer (the client's ":duelrated:" line), past 530's last (21). */
const val CHAT_RATED = 22
/** The friendly duel offer's type, whose line, chat filter and Accept challenge the rated offer's copies. */
private const val CHAT_FRIENDLY = 15
/** The chatbox's line script, which draws a line and its options by type; the other scripts that switch on a line's type. */
const val CHAT_LINE = 84
val CHAT_TYPE_SCRIPTS = listOf(CHAT_LINE, 90, 192, 193)

/**
 * A rated offer's line as the friendly one's: in [CHAT_LINE]'s first switch a copy of the friendly case at the script's
 * end, "(rated)" for "(friendly)", jumping where it did; in every switch on a type, [CHAT_RATED] where [CHAT_FRIENDLY] goes.
 */
fun ratedChatLine(script: Int, cs: Cs2) {
    val switches = cs.ops.indices.filter { cs.ops[it] == SWITCH }
    if (script == CHAT_LINE) {
        val at = switches.first()
        val start = at + 1 + checkNotNull(cs.switches[cs.operands[at] as Int][CHAT_FRIENDLY]) { "clientscript $script: no friendly case" }
        val end = (start until cs.ops.size).first { cs.ops[it] == JUMP }
        val friendly = " wishes to duel with you (friendly)."
        check((start until end).count { cs.operands[it] == friendly } == 1) { "clientscript $script: the friendly case has no \"$friendly\"" }
        val copy = cs.ops.size
        for (i in start..end) {
            cs.ops += cs.ops[i]
            cs.operands += when {
                cs.operands[i] == friendly -> " wishes to duel with you (rated)."
                i == end -> end + 1 + (cs.operands[end] as Int) - (copy + end - start + 1)
                else -> cs.operands[i]
            }
        }
        cs.switches[cs.operands[at] as Int][CHAT_RATED] = copy - (at + 1)
    }
    for (at in switches) {
        val table = cs.switches[cs.operands[at] as Int]
        if (CHAT_RATED !in table) table[CHAT_FRIENDLY]?.let { table[CHAT_RATED] = it }
    }
    check(switches.any { CHAT_RATED in cs.switches[cs.operands[it] as Int] }) { "clientscript $script: no switch on the friendly offer's type" }
}

/** Writes the rated duel's screens and the duel type dialog's third row; prints the components the server fills. */
fun editDuelScreens(root: Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        fun read(iface: Int, file: Int): ByteArray? = if (cache.exists(IFACES, iface, file)) cache.read(IFACES, iface, file).let { try { io.netty.buffer.ByteBufUtil.getBytes(it) } finally { it.release() } } else null
        var changed = 0
        fun put(iface: Int, comps: List<ByteArray>) {
            comps.forEachIndexed { i, b ->
                if (read(iface, i)?.contentEquals(b) == true) return@forEachIndexed
                changed++
                if (!dryRun) cache.write(IFACES, iface, i, Unpooled.wrappedBuffer(b))
            }
            if (cache.exists(IFACES, iface)) {
                val extra = cache.list(IFACES, iface).asSequence().map { it.id }.filter { it >= comps.size }.toList()
                changed += extra.size
                if (!dryRun) extra.forEach { cache.remove(IFACES, iface, it) }
            }
        }
        fun script(id: Int, edit: (Cs2) -> Unit) {
            val have = cache.read(SCRIPTS, id, 0).let { try { io.netty.buffer.ByteBufUtil.getBytes(it) } finally { it.release() } }
            val cs = Cs2(have)
            check(cs.encode().contentEquals(have)) { "clientscript $id: re-encoding changed it" }
            edit(cs)
            val bytes = cs.encode()
            check(Cs2(bytes).encode().contentEquals(bytes)) { "clientscript $id: encoding" }
            if (!bytes.contentEquals(have)) { changed++; if (!dryRun) cache.write(SCRIPTS, id, 0, Unpooled.wrappedBuffer(bytes)) }
        }
        script(TYPE_LAYOUT, ::typeLayout)
        for (s in CHAT_TYPE_SCRIPTS) script(s) { ratedChatLine(s, it) }
        val dialog = generateSequence(0) { it + 1 }.map { read(DUEL_TYPE, it) }.takeWhile { it != null }.map { it!! }.toList()
        put(DUEL_TYPE, ratedRow(dialog))
        val model = checkNotNull(read(667, 13)) { "Equip Your Character's model (667:13)" }
        check(model[1].toInt() == 6) { "667:13 is not a model" }
        // its own fields (the model, its origin, angles, zoom and animation), after the 19 bytes of its header, before its flags
        val character = comp(6, 181, 80, 112, 198, 0, model.copyOfRange(19, 19 + 22), cc = 328)
        for (b in listOf(ratedKitsComponents(), kitBuilderComponents(character), kitPackComponents(), kitSealComponents())) {
            put(b.id, b.comps)
            println("interface ${b.id}: ${b.comps.size} components; ${b.named.entries.joinToString { "${it.key}=${it.value}" }}")
        }
        println("rated duel screens: ${if (changed == 0) "nothing to change" else if (dryRun) "$changed would change" else "$changed changed"}")
    }
}
