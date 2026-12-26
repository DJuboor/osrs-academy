package academy.cache

// ---- Dungeoneering: the floor's map (601's interface 942) ----

/**
 * The dungeon map, 601's (interface 942: two halves of a parchment, 2830 and its mirror, around a 256 by 256 map whose
 * rooms 601's scripts drew at run time), rebuilt for 530's client, which has no scripts to draw it: every room a cell
 * of 32 by 32 holds is a component of its own, hidden until the server shows it (content.minigame.dungeoneering
 * .DungeonMapView, which mirrors these numbers). 601's map sprites (2790-2833: a room of each shape of doorways, twice,
 * an unknown room with the doorway it was seen through, the party's five markers, the parchment, the ladder and the
 * boss) go in at their own ids, which 530 leaves empty, as [DG_SPRITES] does.
 */
const val DG_MAP = 1173

/** 601's room shapes in its sprite order, each the sides with a doorway (N, E, S, W): from 2791 and again from 2810. */
val MAP_SHAPES = listOf("S", "W", "N", "E", "SW", "NW", "NE", "ES", "NSW", "NEW", "NES", "ESW", "NESW", "NS", "EW")

/** An unknown room ("?") seen through a doorway on its N, E, S or W side. */
val MAP_UNKNOWN = listOf(2808, 2809, 2806, 2807)

const val MAP_X = 131
const val MAP_Y = 38
const val MAP_CELL = 32
/** Each cell's components: the 15 shapes from 2791, the 15 from 2810, the four unknowns. */
const val MAP_VARIANTS = 34
const val MAP_FIRST_CELL = 4
const val MAP_KEY_SLOTS = 16

/** Its components in order; DungeonMapView's numbers are these indices. */
fun dgMapComponents(): List<ByteArray> {
    val c = ArrayList<ByteArray>()
    c += if3Layer(0, 0, 512, 334, 0xffff) // 0
    c += if3Graphic(91, 2, 170, 330, 0, 2830) // 1 the parchment's left half
    c += if3Graphic(261, 2, 170, 330, 0, 2830, hflip = true) // 2 its right
    c += if3Graphic(404, 14, 16, 16, 0, 831, listOf("Close")) // 3
    for (cell in 0 until 64) {
        val x = MAP_X + MAP_CELL * (cell % 8); val y = MAP_Y + MAP_CELL * (cell / 8)
        for (i in 0 until 15) c += if3Graphic(x, y, MAP_CELL, MAP_CELL, 0, 2791 + i, hidden = true)
        for (i in 0 until 15) c += if3Graphic(x, y, MAP_CELL, MAP_CELL, 0, 2810 + i, hidden = true)
        for (s in MAP_UNKNOWN) c += if3Graphic(x, y, MAP_CELL, MAP_CELL, 0, s, hidden = true)
    }
    check(c.size == MAP_FIRST_CELL + 64 * MAP_VARIANTS)
    c += if3Graphic(MAP_X, MAP_Y, MAP_CELL, MAP_CELL, 0, 2831, hidden = true) // 2180 the start room's ladder
    c += if3Graphic(MAP_X, MAP_Y, MAP_CELL, MAP_CELL, 0, 2833, hidden = true) // 2181 the boss
    for (i in 0 until 5) c += if3Graphic(MAP_X, MAP_Y, 11, 11, 0, 2825 + i, hidden = true) // 2182-2186 the party's markers
    // the keys the party holds, eight down each side of the map in the parchment's margins; hard mode above it
    for (i in 0 until MAP_KEY_SLOTS) c += if3Graphic(if (i < 8) 99 else 391, MAP_Y + 32 * (i % 8), 32, 32, 0, -1, hidden = true) // 2187-2202
    c += if3Text(MAP_X, 16, 256, 20, 0, "Hard Mode!", 0xb01010) // 2203
    // guide mode's way to the boss: 601's map sprite 2832 (a boot and an arrow, which no other part of the map uses), in
    // the middle of each cell (ours: 601's scripts drew the route, and none survives)
    for (cell in 0 until 64) c += if3Graphic(MAP_X + MAP_CELL * (cell % 8) + 6, MAP_Y + MAP_CELL * (cell / 8) + 9, 20, 13, 0, 2832, hidden = true) // 2204-2267
    return c
}

/**
 * The party's keys on screen while on a floor (in the look of the
 * plugins' panels): 601 has no such overlay (its keys showed on the map; the 2012 tool belt's keys tab came later), so ours, in
 * the plugins' look: a translucent brown box with a thin border, its title, and a key's icon for each the party holds,
 * four to a row, the box as tall as the rows in use (content.minigame.dungeoneering.DungeonKeyBag mirrors these numbers).
 * Then a boss's armour (28-36, hidden until it has any): a name over a bar that empties from the right, at the top middle, as a
 * video of the bulwark beast has it. 601's own overlay for it was not found; the sizes and colours are the video's.
 */
const val DG_KEYS = 1174
const val KEYS_ROWS = 4

fun dgKeysComponents(): List<ByteArray> {
    val w = 4 + 34 * 4 + 4
    fun rect(x: Int, y: Int, h: Int, filled: Boolean, rgb: Int, alpha: Int, hidden: Boolean) =
        if3(3, x, y, w, h, 1, java.nio.ByteBuffer.allocate(6).putInt(rgb).put(if (filled) 1 else 0).put(alpha.toByte()).array(), hidden = hidden)
    val c = ArrayList<ByteArray>()
    c += if3Layer(0, 0, 512, 334, 0xffff) // 0
    c += if3(0, 6, 24, w, 18 + 34 * KEYS_ROWS + 4, 0, byteArrayOf(0, 0, 0, 0, 0), hidden = true) // 1 the box, shown while keys are held, below the top left's mouse-over text
    c += rect(0, 0, 18, true, 0x463d32, 100, false) // 2 its title's band
    c += if3Text(0, 0, w, 18, 1, "Party keys", 0xff981f) // 3
    for (r in 0 until KEYS_ROWS) c += rect(0, 18 + 34 * r, 34, true, 0x463d32, 100, true) // 4-7 each row's band
    for (r in 0 until KEYS_ROWS) c += rect(0, 0, 18 + 34 * (r + 1) + 2, false, 0x382f23, 0, true) // 8-11 the border, one per height
    for (i in 0 until 4 * KEYS_ROWS) c += if3Graphic(4 + 34 * (i % 4) + 1, 18 + 34 * (i / 4) + 1, 32, 32, 1, -1, hidden = true) // 12-27
    fun part(x: Int, y: Int, w: Int, h: Int, layer: Int, filled: Boolean, rgb: Int, alpha: Int = 0) =
        if3(3, x, y, w, h, layer, java.nio.ByteBuffer.allocate(6).putInt(rgb).put(if (filled) 1 else 0).put(alpha.toByte()).array())
    c += if3(0, 180, 4, 152, 30, 0, byteArrayOf(0, 0, 0, 0, 0), hidden = true) // 28 the armour's box
    c += part(0, 0, 152, 30, 28, true, 0x14130c, 60) // 29
    c += part(0, 0, 152, 30, 28, false, 0x4c4a43) // 30
    c += if3Text(0, 1, 152, 11, 28, "", 0xd8d82a, font = 494) // 31 whose it is
    c += part(3, 12, 146, 14, 28, true, 0x000000) // 32
    c += if3Layer(4, 13, 144, 12, 28) // 33 the bar, which clips what slides out on its left
    c += if3Layer(0, 0, 144, 12, 33) // 34 what is left of it: slid left by what is gone
    c += part(0, 0, 144, 12, 34, true, 0xda7400) // 35
    c += part(0, 1, 144, 4, 34, true, 0xff960f) // 36
    return c
}

/** Writes [DG_MAP] (its sprites are [DG_SPRITES]) and [DG_KEYS]. */
fun portDgMap(write: (Int, Int, Int, ByteArray) -> Unit) {
    val c = dgMapComponents()
    c.forEachIndexed { i, b -> write(INTERFACES, DG_MAP, i, b) }
    val k = dgKeysComponents()
    k.forEachIndexed { i, b -> write(INTERFACES, DG_KEYS, i, b) }
    println("Dungeon map: interface $DG_MAP, ${c.size} components; the keys, $DG_KEYS, ${k.size}")
}
