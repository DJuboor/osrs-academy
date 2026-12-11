package academy.cache

import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path

// ---- Dungeoneering: 2013's Bound items setup (the 13 November 2012 binds) ----

/**
 * The Smuggler's Bound items setup, 2013's (OpenRS2 cache 465's interface 116, the wiki's 2013-09-11 screenshot of it),
 * rebuilt for 530's client: no scripts, so 2013's drag and drop becomes options, and the frame its scripts drew is
 * measured off the screenshot (its steel edge as lines; 465's own title banner, knotwork band and close button). The
 * server fills it (content.minigame.dungeoneering.BindSetup, which mirrors these component numbers).
 */
const val BIND_SETUP = 1171

/** 465's sprite groups it shows (rs2013/sprite, exported from cache 465), to ours (sprites 9170-9199, ours). */
val BIND_SPRITES = mapOf(1409 to 9170, 6355 to 9174, 6356 to 9175, 6357 to 9176, 14305 to 9177, 8364 to 9178, 8367 to 9179,
    14966 to 9180, 13994 to 9181, 5450 to 9182, 10870 to 9183)

/**
 * The slot ground (1409) as each loadout row shows it, 2013 tinting it in the client: the first row green, the second
 * olive, the third red (465's rows 24-26 tint it 92ff6f, fff583, ff7474). Per channel in 255ths, measured off the screenshot.
 */
val BIND_TINTS = mapOf(9171 to Triple(154, 366, 174), 9172 to Triple(266, 352, 208), 9173 to Triple(266, 166, 186))

/** A sprite group with each palette colour scaled per channel by [tint] (255ths, clipped). */
fun tinted(d: ByteArray, tint: Triple<Int, Int, Int>): ByteArray {
    val out = d.copyOf()
    val n = ((d[d.size - 2].toInt() and 0xff) shl 8) or (d[d.size - 1].toInt() and 0xff)
    val footer = d.size - 7 - n * 8
    val colours = d[footer + 4].toInt() and 0xff // the palette's size less the transparent entry
    val at = footer - colours * 3
    for (i in 0 until colours) for ((c, k) in listOf(tint.first, tint.second, tint.third).withIndex()) {
        val v = d[at + i * 3 + c].toInt() and 0xff
        out[at + i * 3 + c] = minOf(255, v * k / 255).toByte()
    }
    return out
}

/** A 530 if3 sprite: [sprite] (or -1, an obj the server sets) at ([x], [y]) in [layer], tiled or flipped as asked. */
fun if3Graphic(x: Int, y: Int, w: Int, h: Int, layer: Int, sprite: Int, ops: List<String> = emptyList(), tile: Boolean = false,
    hflip: Boolean = false, hidden: Boolean = false) =
    if3(5, x, y, w, h, layer, ByteBuffer.allocate(15).putInt(sprite).putShort(0).put(if (tile) 1 else 0).put(0).put(0).putInt(0)
        .put(0).put(if (hflip) 1 else 0).array(), ops, hidden)

/** A 530 if3 text: [text] in [font], centred both ways in its box, shadowed, [rgb]. */
fun if3Text(x: Int, y: Int, w: Int, h: Int, layer: Int, text: String, rgb: Int, font: Int = 496, ops: List<String> = emptyList()): ByteArray {
    val o = java.io.ByteArrayOutputStream()
    o.write(font ushr 8); o.write(font); o.write(text.toByteArray(Charsets.ISO_8859_1)); o.write(0)
    o.write(0); o.write(1); o.write(1); o.write(1)
    o.write(rgb ushr 24); o.write(rgb ushr 16); o.write(rgb ushr 8); o.write(rgb)
    return if3(4, x, y, w, h, layer, o.toByteArray(), ops)
}

/** A 530 if3 rectangle's outline. */
fun if3Line(x: Int, y: Int, w: Int, h: Int, layer: Int, rgb: Int) = if3(3, x, y, w, h, layer, ByteBuffer.allocate(6).putInt(rgb).put(0).put(0).array())

/** A 530 if3 layer. */
fun if3Layer(x: Int, y: Int, w: Int, h: Int, layer: Int) = if3(0, x, y, w, h, layer, byteArrayOf(0, 0, 0, 0, 0))

/**
 * Its components in order; BindSetup's numbers are these indices. The window is 284 by 321 as the screenshot's, at
 * (114, 6) in a root layer over the game screen (512 by 334).
 */
fun bindSetupComponents(): List<ByteArray> {
    val c = ArrayList<ByteArray>()
    val bx = 114; val by = 6; val w = 284; val h = 321
    c += if3Layer(0, 0, 512, 334, 0xffff) // 0
    // the frame: its ground, its steel edge (the shot's colours from the outside in), the knotwork band, the banner
    c += if3Rect(bx + 4, by + 14, w - 8, h - 18, 0, 0x0f0f0f) // 1
    listOf(0x373632, 0x383733, 0xa8a8a6, 0x6b6c69, 0x000000).forEachIndexed { i, rgb -> c += if3Line(bx + i, by + 10 + i, w - 2 * i, h - 10 - 2 * i, 0, rgb) } // 2-6
    for (i in 0 until 5) c += if3Graphic(bx + 5 + 55 * i, by + 23, if (i < 4) 55 else w - 10 - 220, 17, 0, 9181) // 7-11
    c += if3Graphic(bx + 39, by, 208, 27, 0, 9180) // 12
    c += if3Text(bx + 39, by, 208, 27, 0, "Bound items setup", 0xffefd3) // 13
    c += if3Graphic(bx + w - 22, by + 15, 16, 15, 0, 9182, listOf("Close")) // 14
    c += if3Text(bx, by + 44, w, 16, 0, "Bound Items", 0xffefd3) // 15
    for (i in 0 until 10) c += if3Graphic(bx + 42 + 40 * (i % 5), by + 62 + 40 * (i / 5), 40, 40, 0, 9170) // 16-25 the pool's grounds
    for (i in 0 until 10) c += if3Graphic(bx + 46 + 40 * (i % 5), by + 66 + 40 * (i / 5), 32, 32, 0, -1,
        listOf("Loadout 1", "Loadout 2", "Loadout 3", "Destroy"), hidden = true) // 26-35 its items
    c += if3Graphic(bx + 238, by + 109, 25, 25, 0, 9177, listOf("Help")) // 36 the trash can
    c += if3Text(bx, by + 144, w, 16, 0, "Loadouts", 0xffefd3) // 37
    c += if3Graphic(bx + 245, by + 143, 18, 18, 0, 9183, listOf("Help")) // 38 the question mark
    for (tint in 9171..9173) for (i in 0 until 15) // 39-53 green, 54-68 olive, 69-83 red
        c += if3Graphic(bx + 42 + 40 * (i % 5), by + 162 + 40 * (i / 5), 40, 40, 0, tint, hidden = true)
    for (i in 0 until 15) c += if3Graphic(bx + 46 + 40 * (i % 5), by + 166 + 40 * (i / 5), 32, 32, 0, -1, listOf("Clear"), hidden = true) // 84-98
    for (r in 0 until 3) c += if3Graphic(bx + 20, by + 172 + 40 * r, 19, 19, 0, 9178, listOf("Start-with")) // 99-101
    for (r in 0 until 3) c += if3Graphic(bx + 20, by + 172 + 40 * r, 19, 19, 0, 9179, listOf("Start-with"), hidden = true) // 102-104
    for (r in 0 until 3) c += if3Graphic(bx + 246, by + 174 + 40 * r, 16, 16, 0, 1172, listOf("Use"), hflip = true) // 105-107
    val dx = bx + 92; val dy = by + 280
    c += if3Graphic(dx + 10, dy, 80, 28, 0, 9175, tile = true) // 108
    c += if3Graphic(dx, dy, 28, 28, 0, 9174) // 109
    c += if3Graphic(dx + 72, dy, 28, 28, 0, 9176) // 110
    c += if3Text(dx, dy, 100, 28, 0, "Done", 0xffffff, ops = listOf("Done")) // 111
    // the pool's sixth column (465's 41 and 47, 53 and 59), shown once twelve are held: the Hard Daemonheim Tasks' aura
    for (r in 0 until 2) c += if3Graphic(bx + 242, by + 62 + 40 * r, 40, 40, 0, 9170, hidden = true) // 112-113
    for (r in 0 until 2) c += if3Graphic(bx + 246, by + 66 + 40 * r, 32, 32, 0, -1, listOf("Loadout 1", "Loadout 2", "Loadout 3", "Destroy"), hidden = true) // 114-115
    return c
}

/** Writes [BIND_SPRITES], [BIND_TINTS] and [BIND_SETUP] from [dir] (rs2013); the number written. */
fun portBindSetup(dir: Path, write: (Int, Int, Int, ByteArray) -> Unit) {
    for ((from, to) in BIND_SPRITES) write(8, to, 0, Files.readAllBytes(dir.resolve("sprite/$from.dat")))
    val ground = Files.readAllBytes(dir.resolve("sprite/1409.dat"))
    for ((to, tint) in BIND_TINTS) write(8, to, 0, tinted(ground, tint))
    bindSetupComponents().forEachIndexed { i, b -> write(INTERFACES, BIND_SETUP, i, b) }
    println("Bound items setup: interface $BIND_SETUP, ${bindSetupComponents().size} components")
}
