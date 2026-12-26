package academy.cache

import io.netty.buffer.ByteBuf
import io.netty.buffer.Unpooled
import java.io.ByteArrayOutputStream
import java.nio.file.Path

/** The sprite index and the name of its group that holds the maps' icons, one a map function (a loc's opcode 60). */
private const val SPRITES = 8
private const val ICON_GROUP = "mapfunction"

/**
 * The Skilling master's icon on the minimap and the world map, as every Slayer master has the skull: the Skills tab's
 * three bars on 530's grey disc. [SKILLING_ICON] is its map function (the frame after 530's 98; the client names it in
 * AcademyWorldMap) and [SKILLING_ICON_LOC] the ground decoration that shows it, which [LOC_ADDITIONS] puts by him.
 */
const val SKILLING_ICON = 98
const val SKILLING_ICON_LOC = 42260
private const val SLAYER_ICON_LOC = 5118

private val SKILLING_ICON_ART = listOf(
    "     kkkkk     ",
    "   kk.....kk   ",
    "  k...ooo...k  ",
    " k...orRRo...k ",
    " k...orRRooo.k ",
    "k..ooorRRobBo.k",
    "k.ogGorRRobBo.k",
    "k.ogGorRRobBo.k",
    "k.ogGorRRobBo.k",
    "k.ogGorRRobBo.k",
    " kogGorRRobBok ",
    " kogGorRRobBok ",
    "  koo.ooo.ook  ",
    "   kk.....kk   ",
    "     kkkkk     ")

/** The art's colours; black is 1, as a sprite's 0 is see-through. The outline and the disc are the Slayer master's. */
private val ART_COLOURS = mapOf('k' to 0x000001, '.' to 0xc0c0c0, 'o' to 0x3d3e3f,
    'g' to 0x7be06a, 'G' to 0x3fae32, 'r' to 0xf07060, 'R' to 0xd0352a, 'b' to 0x7ba0ff, 'B' to 0x3560d8)

/**
 * A group of [frames] sprites with one more, [art], at its end: the frames' pixels, the palette (all but its first, see-through
 * colour), then the footer: width, height, palette size - 1, each frame's x, y, width and height, and how many.
 */
fun withSprite(group: ByteArray, frames: Int, art: List<String>): ByteArray {
    fun u8(at: Int) = group[at].toInt() and 0xff
    fun u16(at: Int) = (u8(at) shl 8) or u8(at + 1)
    check(u16(group.size - 2) == frames) { "sprite group: ${u16(group.size - 2)} frames, not $frames" }
    val footer = group.size - 7 - frames * 8
    val width = u16(footer); val height = u16(footer + 2)
    check(art.size == height && art.all { it.length == width }) { "sprite: not $width by $height" }
    val paletteAt = footer - u8(footer + 4) * 3
    val palette = (paletteAt until footer step 3).map { (u8(it) shl 16) or (u8(it + 1) shl 8) or u8(it + 2) }.toMutableList()
    val pixels = art.joinToString("").map { c ->
        if (c == ' ') 0 else ART_COLOURS.getValue(c).let { colour ->
            if (colour !in palette) palette += colour
            palette.indexOf(colour) + 1
        }
    }
    check(palette.size <= 255) { "sprite group: ${palette.size} colours" }
    val out = ByteArrayOutputStream()
    fun w16(v: Int) { out.write(v ushr 8); out.write(v) }
    out.write(group, 0, paletteAt)
    out.write(0) // rows, no alpha
    pixels.forEach(out::write)
    palette.forEach { out.write(it shr 16); out.write(it shr 8); out.write(it) }
    w16(width); w16(height); out.write(palette.size)
    for ((field, value) in listOf(0, 0, width, height).withIndex()) {
        out.write(group, footer + 5 + field * frames * 2, frames * 2)
        w16(value)
    }
    w16(frames + 1)
    return out.toByteArray()
}

/** Adds [SKILLING_ICON] and its loc; a cache that has them is left alone. */
fun editMapIcons(root: Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        val group = cache.read(SPRITES, ICON_GROUP, 0).bytes()
        val frames = ((group[group.size - 2].toInt() and 0xff) shl 8) or (group.last().toInt() and 0xff)
        if (frames > SKILLING_ICON) println("map icon $SKILLING_ICON (unchanged)")
        else {
            val bytes = withSprite(group, SKILLING_ICON, SKILLING_ICON_ART)
            println("map icon $SKILLING_ICON: the Skilling master's")
            if (!dryRun) cache.write(SPRITES, ICON_GROUP, 0, Unpooled.wrappedBuffer(bytes))
        }
        val from = Loc.decode(SLAYER_ICON_LOC, cache.read(LOCS, SLAYER_ICON_LOC ushr 8, SLAYER_ICON_LOC and 0xff).bytes())
        val loc = from.withMapIcon(SKILLING_ICON)
        val have = cache.read(LOCS, SKILLING_ICON_LOC ushr 8, SKILLING_ICON_LOC and 0xff).bytes()
        if (have.contentEquals(loc)) { println("loc $SKILLING_ICON_LOC (unchanged)"); return }
        check(have.size == 1) { "loc $SKILLING_ICON_LOC is another loc" } // empty, holding its place
        println("loc $SKILLING_ICON_LOC: map icon $SKILLING_ICON")
        if (!dryRun) cache.write(LOCS, SKILLING_ICON_LOC ushr 8, SKILLING_ICON_LOC and 0xff, Unpooled.wrappedBuffer(loc))
    }
}
