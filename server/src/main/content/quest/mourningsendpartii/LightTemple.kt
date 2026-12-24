package content.quest.mourningsendpartii

import core.api.getAttribute
import core.api.getVarbit
import core.api.setAttribute
import core.api.setVarbit
import core.game.node.entity.player.Player
import core.game.world.map.Location

/**
 * The Temple of Light's beam, per player (rule M3: two players in the temple each see their own mirrors and light).
 *
 * What a player has put in the temple's 34 pillars is one saved string; everything drawn is worked out from it and
 * written to that player's varbits, which are the cache's own: every run of beam between two pillars is an object
 * drawn from a 3-bit varbit (0 dark, 1 red, 2 yellow, 3 green, 4 cyan, 5 blue, 6 magenta, 7 white: varps 580 to 585),
 * every pillar glows from one (varps 586 to 590), the tiles where a beam crosses a floor with no pillar are drawn from
 * a 5-bit one (north-south, east-west, vertical or all three, times the seven colours: varps 591 and 592) and every
 * light door from a bit of varp 579.
 *
 * Light is three bits (red 1, green 2, blue 4). The source is the crystal under pillar 9 of the middle floor. An empty
 * pillar lets light straight through, a mirror turns whatever reaches it the way it faces, a coloured crystal lets
 * through only its own colours, a fractured crystal takes light through its clear side and sends it out of the other
 * three. A door opens while light of the colour it lacks falls on it (yellow light on a blue door, white on the black).
 */
object LightTemple {
    const val N = 0; const val E = 1; const val S = 2; const val W = 3; const val U = 4; const val D = 5
    val DIR_NAME = arrayOf("north", "east", "south", "west", "up", "down")
    private val DX = intArrayOf(0, 1, 0, -1, 0, 0)
    private val DY = intArrayOf(1, 0, -1, 0, 0, 0)

    const val RED = 1; const val GREEN = 2; const val YELLOW = 3; const val BLUE = 4; const val MAGENTA = 5; const val CYAN = 6; const val WHITE = 7
    /** The varbit value that draws each mix of red, green and blue. */
    private val COLOUR = intArrayOf(0, 1, 3, 2, 5, 6, 4, 7)

    // What a pillar holds
    const val EMPTY = 0
    const val MIRROR = 1            // 1..6: a mirror facing N, E, S, W, up, down
    const val CRYSTAL = 10          // 10 + the crystal's colour bits
    const val FRACTURED_NS = 20     // clear side north: takes light travelling south
    const val FRACTURED_EW = 21     // clear side east: takes light travelling west

    const val HAND_MIRROR = 6639
    const val FRACTURED_1 = 6646
    const val FRACTURED_2 = 6647
    /** Crystal item -> the colours it lets through. */
    val CRYSTAL_ITEMS = mapOf(6640 to RED, 6641 to YELLOW, 6642 to GREEN, 6643 to CYAN, 6644 to BLUE, 6645 to MAGENTA)

    /**
     * A pillar: its object, tile, glow varbit and name (floor_number, the cache's own numbering). [fixed] is what is
     * built into it: a fused crystal, or a mirror that can be turned but not taken. [cross] pillars open on all four
     * sides; only they take a fractured crystal.
     */
    class Pillar(val index: Int, val obj: Int, val x: Int, val y: Int, val z: Int, val glow: Int, val name: String, val fixed: Int = EMPTY, val cross: Boolean = false) {
        val loc: Location get() = Location.create(x, y, z)
    }

    val PILLARS: List<Pillar> = listOf(
        // ground floor
        Triple(9941, intArrayOf(1860, 4665, 0, 1181), "1_1"), Triple(9942, intArrayOf(1898, 4665, 0, 1183), "1_3"),
        Triple(9943, intArrayOf(1898, 4650, 0, 1185), "1_6"), Triple(9944, intArrayOf(1909, 4650, 0, 1186), "1_7"),
        Triple(9945, intArrayOf(1887, 4628, 0, 1187), "1_10"), Triple(9946, intArrayOf(1898, 4628, 0, 1188), "1_11"),
        Triple(9947, intArrayOf(1909, 4628, 0, 1189), "1_12"), Triple(9948, intArrayOf(1860, 4613, 0, 1190), "1_13"),
        Triple(9949, intArrayOf(1887, 4613, 0, 1191), "1_14"), Triple(9950, intArrayOf(1915, 4613, 0, 1193), "1_16"),
        Triple(9939, intArrayOf(1881, 4639, 0, -1), "1_B"),
        // middle floor
        Triple(9951, intArrayOf(1887, 4665, 1, 1214), "2_2"), Triple(9952, intArrayOf(1898, 4665, 1, 1215), "2_3"),
        Triple(9953, intArrayOf(1887, 4650, 1, 1216), "2_5"), Triple(9954, intArrayOf(1898, 4650, 1, 1217), "2_6"),
        Triple(9955, intArrayOf(1909, 4650, 1, 1218), "2_7"), Triple(9956, intArrayOf(1909, 4639, 1, 1220), "2_9"),
        Triple(9957, intArrayOf(1887, 4628, 1, 1221), "2_10"), Triple(9958, intArrayOf(1898, 4628, 1, 1222), "2_11"),
        Triple(9959, intArrayOf(1898, 4613, 1, 1226), "2_15"), Triple(9960, intArrayOf(1915, 4613, 1, 1227), "2_16"),
        // top floor
        Triple(9961, intArrayOf(1860, 4665, 2, 1252), "3_1"), Triple(9962, intArrayOf(1887, 4665, 2, 1253), "3_2"),
        Triple(9963, intArrayOf(1898, 4665, 2, 1254), "3_3"), Triple(9964, intArrayOf(1887, 4650, 2, 1255), "3_5"),
        Triple(9965, intArrayOf(1898, 4650, 2, 1256), "3_6"), Triple(9966, intArrayOf(1860, 4639, 2, 1258), "3_8"),
        Triple(9967, intArrayOf(1887, 4628, 2, 1260), "3_10"), Triple(9968, intArrayOf(1898, 4628, 2, 1261), "3_11"),
        Triple(9969, intArrayOf(1909, 4628, 2, 1262), "3_12"), Triple(9970, intArrayOf(1860, 4613, 2, 1263), "3_13"),
        Triple(9971, intArrayOf(1898, 4613, 2, 1265), "3_15"), Triple(9972, intArrayOf(1915, 4613, 2, 1266), "3_16"),
    ).mapIndexed { i, (obj, v, name) ->
        val fixed = when (name) {
            "2_10" -> CRYSTAL + GREEN       // "There is a green crystal fused into the pillar."
            "3_2" -> CRYSTAL + MAGENTA      // the purple crystal the 2009 walkthrough sends yellow and cyan light through
            "1_1", "1_13", "1_B" -> MIRROR + E   // the mirrors behind the yellow, cyan and black doors: turned, never taken
            else -> EMPTY
        }
        Pillar(i, obj, v[0], v[1], v[2], v[3], name, fixed, name.endsWith("_6") || name.endsWith("_11"))
    }
    private val BY_TILE = PILLARS.associateBy { key(it.x, it.y, it.z) }
    val BY_NAME = PILLARS.associateBy { it.name }
    fun pillarAt(loc: Location): Pillar? = BY_TILE[key(loc.x, loc.y, loc.z)]
    private fun key(x: Int, y: Int, z: Int) = (z shl 28) or (x shl 14) or y

    /** A run of beam objects on one floor between two ends (pillars, fixed mirrors, doors or walls), drawn from [vb]. */
    private class Seg(val vb: Int, val z: Int, val x1: Int, val y1: Int, val x2: Int, val y2: Int)

    private val SEGS = listOf(
        // ground floor
        Seg(1163, 0, 1860, 4665, 1863, 4665), Seg(1164, 0, 1860, 4662, 1860, 4665), Seg(1165, 0, 1863, 4665, 1898, 4665),
        Seg(1166, 0, 1898, 4665, 1918, 4665), Seg(1167, 0, 1898, 4650, 1898, 4665), Seg(1168, 0, 1883, 4650, 1898, 4650),
        Seg(1169, 0, 1898, 4650, 1909, 4650), Seg(1170, 0, 1898, 4628, 1898, 4650), Seg(1171, 0, 1887, 4628, 1898, 4628),
        Seg(1172, 0, 1887, 4613, 1887, 4628), Seg(1173, 0, 1898, 4628, 1909, 4628), Seg(1174, 0, 1898, 4610, 1898, 4628),
        Seg(1175, 0, 1860, 4613, 1860, 4616), Seg(1176, 0, 1860, 4613, 1863, 4613), Seg(1177, 0, 1887, 4613, 1912, 4613),
        Seg(1178, 0, 1863, 4613, 1887, 4613), Seg(1179, 0, 1915, 4613, 1915, 4616), Seg(1180, 0, 1912, 4613, 1915, 4613),
        Seg(1249, 0, 1881, 4639, 1885, 4639), Seg(1250, 0, 1869, 4639, 1881, 4639), Seg(1251, 0, 1865, 4639, 1869, 4639),
        Seg(1235, 0, 1869, 4639, 1869, 4650), Seg(1243, 0, 1869, 4628, 1869, 4639),
        // middle floor
        Seg(1194, 1, 1857, 4665, 1887, 4665), Seg(1195, 1, 1887, 4665, 1898, 4665), Seg(1196, 1, 1887, 4650, 1887, 4665),
        Seg(1197, 1, 1898, 4665, 1912, 4665), Seg(1198, 1, 1898, 4658, 1898, 4665), Seg(1199, 1, 1887, 4650, 1898, 4650),
        Seg(1200, 1, 1898, 4650, 1898, 4657), Seg(1201, 1, 1898, 4650, 1909, 4650), Seg(1202, 1, 1898, 4628, 1898, 4650),
        Seg(1203, 1, 1909, 4639, 1909, 4650), Seg(1204, 1, 1909, 4634, 1909, 4639), Seg(1205, 1, 1887, 4628, 1898, 4628),
        Seg(1206, 1, 1898, 4628, 1913, 4628), Seg(1207, 1, 1898, 4613, 1898, 4628), Seg(1209, 1, 1898, 4613, 1912, 4613),
        Seg(1210, 1, 1857, 4613, 1898, 4613), Seg(1211, 1, 1915, 4613, 1915, 4616), Seg(1212, 1, 1912, 4613, 1915, 4613),
        // top floor
        Seg(1228, 2, 1860, 4665, 1887, 4665), Seg(1229, 2, 1860, 4639, 1860, 4665), Seg(1230, 2, 1887, 4665, 1898, 4665),
        Seg(1231, 2, 1887, 4650, 1887, 4665), Seg(1232, 2, 1898, 4665, 1918, 4665), Seg(1233, 2, 1898, 4659, 1898, 4665),
        Seg(1234, 2, 1887, 4650, 1898, 4650), Seg(1235, 2, 1869, 4650, 1887, 4650), Seg(1236, 2, 1898, 4650, 1898, 4657),
        Seg(1237, 2, 1898, 4650, 1913, 4650), Seg(1238, 2, 1898, 4628, 1898, 4650), Seg(1239, 2, 1860, 4639, 1881, 4639),
        Seg(1240, 2, 1860, 4613, 1860, 4639), Seg(1241, 2, 1887, 4628, 1898, 4628), Seg(1242, 2, 1887, 4611, 1887, 4628),
        Seg(1243, 2, 1869, 4628, 1887, 4628), Seg(1244, 2, 1898, 4628, 1909, 4628), Seg(1245, 2, 1898, 4613, 1898, 4628),
        Seg(1246, 2, 1860, 4613, 1898, 4613), Seg(1247, 2, 1898, 4613, 1915, 4613), Seg(1248, 2, 1915, 4613, 1915, 4668),
    )

    /** A tile with no pillar where beams cross a floor: tile, varbit, and whether it only ever shows a vertical beam. */
    private class Filler(val x: Int, val y: Int, val z: Int, val vb: Int, val verticalOnly: Boolean = false)
    private val FILLERS = listOf(
        Filler(1887, 4665, 0, 1267), Filler(1887, 4650, 0, 1268), Filler(1898, 4613, 0, 1269), Filler(1860, 4665, 1, 1270),
        Filler(1909, 4628, 1, 1271), Filler(1860, 4613, 1, 1272), Filler(1887, 4613, 1, 1273), Filler(1915, 4665, 2, 1274),
        Filler(1909, 4650, 2, 1275), Filler(1887, 4613, 2, 1276), Filler(1860, 4639, 1, 1219, true),
    )
    private val FILLER_AT = FILLERS.withIndex().associate { key(it.value.x, it.value.y, it.value.z) to it.index }

    /** The three mirrors built into the last room's ceiling and floor: tile -> the way light must travel in, the way it leaves. */
    private val FIXED_MIRRORS = mapOf(
        key(1869, 4650, 2) to (W to D), key(1869, 4650, 0) to (D to S),
        key(1869, 4628, 2) to (W to D), key(1869, 4628, 0) to (D to N),
        key(1881, 4639, 2) to (E to D),
    )
    private val FINAL = key(1869, 4639, 0)

    /** A light door: its object, tile, open varbit, and the colour that is missing from it (the light that opens it is the rest). */
    class Door(val obj: Int, val x: Int, val y: Int, val z: Int, val vb: Int, val colour: Int)
    val DOORS = listOf(
        Door(9776, 1860, 4662, 0, 1149, YELLOW), Door(9777, 1863, 4665, 0, 1150, YELLOW),
        Door(9778, 1860, 4616, 0, 1152, CYAN), Door(9779, 1863, 4613, 0, 1153, CYAN),
        Door(9780, 1915, 4616, 0, 1154, YELLOW), Door(9781, 1912, 4613, 0, 1155, MAGENTA),
        Door(9787, 1885, 4639, 0, 1157, CYAN), Door(9788, 1865, 4639, 0, 1158, 0),
        Door(9782, 1912, 4665, 1, 1159, MAGENTA), Door(9783, 1915, 4662, 1, 1160, MAGENTA),
        Door(9784, 1915, 4616, 1, 1161, BLUE), Door(9785, 1912, 4613, 1, 1162, BLUE),
    )
    private val DOOR_AT = DOORS.withIndex().associate { key(it.value.x, it.value.y, it.value.z) to it.index }

    private const val ATTR = "/save:mep2:pillars"
    private val SOURCE = BY_NAME["2_9"]!!

    /** What each pillar holds for this player (the fixed ones included). */
    fun contents(player: Player): IntArray {
        val saved = getAttribute(player, ATTR, "")
        return IntArray(PILLARS.size) { i ->
            val p = PILLARS[i]
            val c = if (i < saved.length) saved[i] - 'a' else EMPTY
            when {
                p.fixed >= CRYSTAL -> p.fixed
                p.fixed != EMPTY -> if (c in MIRROR..MIRROR + 5) c else p.fixed
                else -> c
            }
        }
    }

    fun get(player: Player, pillar: Pillar) = contents(player)[pillar.index]

    fun set(player: Player, pillar: Pillar, content: Int) {
        val c = contents(player)
        c[pillar.index] = content
        setAttribute(player, ATTR, String(CharArray(c.size) { 'a' + c[it] }))
        refresh(player)
    }

    /** The temple as finishing the quest leaves it, for a player given the quest who never touched a pillar: the light on
     *  the black door, so the way out from the Death Altar is open, and past it the last mirror, which turns the light to the next door. */
    fun solve(player: Player) {
        if (getAttribute(player, ATTR, "").isNotEmpty()) return
        val c = contents(player)
        for (w in SOLUTIONS["black-door"]!!) c[BY_NAME[w.pillar]!!.index] = w.content
        c[BY_NAME["1_B"]!!.index] = MIRROR + W
        setAttribute(player, ATTR, String(CharArray(c.size) { 'a' + c[it] }))
        refresh(player)
    }

    /** Empties every pillar the player filled and turns the built-in mirrors back; returns the items that were in them. */
    fun reset(player: Player): List<Int> {
        val c = contents(player)
        val out = PILLARS.filter { it.fixed == EMPTY && c[it.index] != EMPTY }.map { itemOf(c[it.index]) }
        setAttribute(player, ATTR, "")
        refresh(player)
        return out
    }

    fun itemOf(content: Int): Int = when (content) {
        in MIRROR..MIRROR + 5 -> HAND_MIRROR
        FRACTURED_NS -> FRACTURED_1
        FRACTURED_EW -> FRACTURED_2
        else -> CRYSTAL_ITEMS.entries.firstOrNull { it.value == content - CRYSTAL }?.key ?: -1
    }

    fun contentOf(item: Int): Int = when (item) {
        HAND_MIRROR -> MIRROR + N
        FRACTURED_1 -> FRACTURED_NS
        FRACTURED_2 -> FRACTURED_EW
        else -> CRYSTAL_ITEMS[item]?.let { CRYSTAL + it } ?: EMPTY
    }

    /** How many of [item] this player has standing in pillars. */
    fun placed(player: Player, item: Int): Int {
        val c = contents(player)
        return PILLARS.count { it.fixed == EMPTY && c[it.index] != EMPTY && itemOf(c[it.index]) == item }
    }

    /** The light a set of pillar contents makes: colour bits per segment varbit, pillar, filler (N-S, E-W, vertical) and door. */
    class Light {
        val seg = HashMap<Int, Int>()
        val glow = IntArray(PILLARS.size)
        val filler = Array(FILLERS.size) { IntArray(3) }
        val door = IntArray(DOORS.size)
        var final = 0
        fun colour(vb: Int) = COLOUR[seg[vb] ?: 0]
        fun open(d: Int): Boolean = door[d] != 0 && door[d] == (WHITE xor DOORS[d].colour)
    }

    fun trace(contents: IntArray): Light {
        val light = Light()
        val seen = HashSet<Long>()
        // light arriving at a tile, travelling [dir], of colour [mask]
        val queue = ArrayDeque<IntArray>()
        queue.add(intArrayOf(SOURCE.x, SOURCE.y, SOURCE.z, U, WHITE))

        fun emit(x: Int, y: Int, z: Int, dir: Int, mask: Int) {
            if (dir >= U) {
                var zz = z
                while (true) {
                    zz += if (dir == U) 1 else -1
                    if (zz !in 0..2) return
                    val k = key(x, y, zz)
                    if (k in BY_TILE || k in FIXED_MIRRORS) { queue.add(intArrayOf(x, y, zz, dir, mask)); return }
                    val f = FILLER_AT[k]
                    if (f != null) light.filler[f][2] = light.filler[f][2] or mask
                    else if (x != 1869 && !(x == 1881 && y == 4639)) return   // the last room's shafts cross the middle floor
                }
            }
            // the run that starts at this tile and leaves it the way the light is going
            fun leaves(ox: Int, oy: Int) = Integer.signum(ox - x) == DX[dir] && Integer.signum(oy - y) == DY[dir]
            val s = SEGS.firstOrNull { it.z == z && ((it.x1 == x && it.y1 == y && leaves(it.x2, it.y2)) || (it.x2 == x && it.y2 == y && leaves(it.x1, it.y1))) } ?: return
            light.seg[s.vb] = (light.seg[s.vb] ?: 0) or mask
            for ((i, f) in FILLERS.withIndex()) {
                if (f.z != z || f.verticalOnly) continue
                if (f.x in (s.x1 + 1) until s.x2 && f.y == s.y1 && s.y1 == s.y2) light.filler[i][1] = light.filler[i][1] or mask
                if (f.y in (s.y1 + 1) until s.y2 && f.x == s.x1 && s.x1 == s.x2) light.filler[i][0] = light.filler[i][0] or mask
            }
            val (ex, ey) = if (s.x1 == x && s.y1 == y) s.x2 to s.y2 else s.x1 to s.y1
            val k = key(ex, ey, z)
            DOOR_AT[k]?.let { light.door[it] = light.door[it] or mask; return }
            if (k in BY_TILE || k in FIXED_MIRRORS || k == FINAL) queue.add(intArrayOf(ex, ey, z, dir, mask))
        }

        while (queue.isNotEmpty()) {
            val (x, y, z, dir, mask) = queue.removeFirst()
            val k = key(x, y, z)
            if (!seen.add((k.toLong() shl 8) or (dir.toLong() shl 4) or mask.toLong())) continue
            if (k == FINAL) { light.final = light.final or mask; continue }
            FIXED_MIRRORS[k]?.let { (inDir, outDir) -> if (dir == inDir) emit(x, y, z, outDir, mask); }
            val pillar = BY_TILE[k] ?: continue
            light.glow[pillar.index] = light.glow[pillar.index] or mask
            when (val c = contents[pillar.index]) {
                EMPTY -> emit(x, y, z, dir, mask)
                in MIRROR..MIRROR + 5 -> { val f = c - MIRROR; if (f != opposite(dir)) emit(x, y, z, f, mask) }
                FRACTURED_NS -> if (dir == S) { emit(x, y, z, S, mask); emit(x, y, z, E, mask); emit(x, y, z, W, mask) }
                FRACTURED_EW -> if (dir == W) { emit(x, y, z, W, mask); emit(x, y, z, N, mask); emit(x, y, z, S, mask) }
                else -> { val m = mask and (c - CRYSTAL); if (m != 0) emit(x, y, z, dir, m) }
            }
        }
        // the final pillar joins whatever reaches it and sends it at the black door
        if (light.final != 0) {
            light.seg[1251] = light.final
            val black = DOORS.indexOfFirst { it.obj == 9788 }
            light.door[black] = light.final
        }
        // the magenta room's second door has no beam of its own: it stands open with the first
        light.door[DOORS.indexOfFirst { it.obj == 9783 }] = light.door[DOORS.indexOfFirst { it.obj == 9782 }]
        return light
    }

    private fun opposite(dir: Int) = when (dir) { N -> S; S -> N; E -> W; W -> E; U -> D; else -> U }

    fun light(player: Player) = trace(contents(player))

    /** Every varbit the temple draws from, with the value [light] gives it. */
    fun varbits(light: Light): Map<Int, Int> {
        val out = LinkedHashMap<Int, Int>()
        for (s in SEGS) out[s.vb] = light.colour(s.vb)
        for (p in PILLARS) if (p.glow > 0) out[p.glow] = COLOUR[light.glow[p.index]]
        for ((i, f) in FILLERS.withIndex()) {
            val (ns, ew, v) = light.filler[i]
            out[f.vb] = when {
                f.verticalOnly -> COLOUR[v]
                listOf(ns, ew, v).count { it != 0 } > 1 -> 21 + COLOUR[if (v != 0) v else ns]
                v != 0 -> 14 + COLOUR[v]
                ew != 0 -> 7 + COLOUR[ew]
                ns != 0 -> COLOUR[ns]
                else -> 0
            }
        }
        for ((i, d) in DOORS.withIndex()) out[d.vb] = if (light.open(i)) 1 else 0
        return out
    }

    /** Redraws the temple for this player. */
    fun refresh(player: Player) {
        for ((vb, value) in varbits(light(player))) if (getVarbit(player, vb) != value) setVarbit(player, vb, value)
    }

    fun doorOpen(player: Player, door: Door): Boolean = light(player).open(DOORS.indexOf(door))

    // ---- the solution, for quest_helper (the server knows each puzzle's answer, so the tools carry it) ----

    /** One pillar of a solution: its name and what it must hold. */
    class Want(val pillar: String, val content: Int)
    private fun m(pillar: String, dir: Int) = Want(pillar, MIRROR + dir)
    private fun c(pillar: String, colour: Int) = Want(pillar, CRYSTAL + colour)

    private val START = listOf(m("2_9", N), m("2_7", W))
    /** The six settings of the temple, in the order the doors open (the OSRS quest helper's, checked against this engine). */
    val SOLUTIONS: Map<String, List<Want>> = linkedMapOf(
        "blue-door" to START + listOf(m("2_6", S), c("2_11", YELLOW), m("2_15", E)),
        "magenta-door" to START + listOf(c("2_6", CYAN), m("2_5", N), m("2_2", E), c("2_3", YELLOW)),
        "yellow-door" to START + listOf(c("2_6", CYAN), m("2_5", N), m("2_2", E), m("2_3", U), m("3_3", W), m("3_1", D)),
        "cyan-door" to START + listOf(c("2_6", YELLOW), m("2_5", N), m("2_2", E), m("2_3", U), m("3_3", W), m("3_1", S), Want("3_8", EMPTY), m("3_13", D)),
        "magenta-yellow-doors" to START + listOf(m("2_6", U), Want("2_15", EMPTY), c("2_16", BLUE), m("3_6", S), Want("3_11", FRACTURED_NS),
            m("3_10", D), m("3_15", E), m("3_16", D), m("1_10", S), m("1_14", E), m("1_16", N)),
        "black-door" to listOf(m("2_9", N), m("2_7", D), m("1_7", W), Want("1_6", FRACTURED_EW), m("1_3", U), Want("1_11", FRACTURED_NS),
            m("1_10", U), m("1_12", U), c("2_3", YELLOW), m("3_3", W), m("3_10", W), m("3_12", W), m("3_11", N), m("3_6", W),
            c("3_5", BLUE), m("3_1", S), m("3_8", E)),
    )

    fun describe(content: Int): String = when (content) {
        EMPTY -> "nothing"
        in MIRROR..MIRROR + 5 -> "a hand mirror facing ${DIR_NAME[content - MIRROR]}"
        FRACTURED_NS -> "the fractured crystal whose clear side faces north"
        FRACTURED_EW -> "the fractured crystal whose clear side faces east"
        else -> "the " + arrayOf("", "red", "green", "yellow", "blue", "magenta", "cyan", "")[content - CRYSTAL] + " crystal"
    }

    /**
     * The next pillar to change to reach [solution] from what this player has set, or null when every pillar of it is
     * right: the tile, what to do there, and the item to carry.
     */
    fun nextMove(player: Player, solution: String): Map<String, Any?>? {
        val wants = SOLUTIONS[solution] ?: return null
        val have = contents(player)
        for (w in wants) {
            val p = BY_NAME[w.pillar]!!
            val now = have[p.index]
            if (now == w.content) continue
            val what = when {
                w.content == EMPTY -> "Search the pillar and take out ${describe(now)}."
                now != EMPTY && itemOf(now) != itemOf(w.content) -> "Search the pillar and take out ${describe(now)}, then put in ${describe(w.content)}."
                now != EMPTY -> "Search the pillar and choose Rotate mirror until it faces ${DIR_NAME[w.content - MIRROR]} (it faces ${DIR_NAME[now - MIRROR]})."
                w.content in MIRROR..MIRROR + 5 -> "Use a hand mirror on the pillar, then Search it and choose Rotate mirror until it faces ${DIR_NAME[w.content - MIRROR]} (a new mirror faces north)."
                else -> "Use ${describe(w.content)} on the pillar."
            }
            return linkedMapOf("pillar" to p.name, "x" to p.x, "y" to p.y, "z" to p.z, "do" to what,
                "item" to itemOf(w.content).takeIf { it > 0 && now == EMPTY }, "holds" to describe(now), "wants" to describe(w.content))
        }
        return null
    }
}
