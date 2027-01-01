package academy.cache

import io.netty.buffer.Unpooled
import org.openrs2.crypto.SymmetricKey
import java.io.ByteArrayOutputStream
import java.nio.file.Path

/**
 * An OSRS map square ([from], by default the same square) ported whole into region [region] of this cache: its terrain and every loc placed on it, as
 * osrs_cache.py's export_region wrote them under server/tools/cache/osrs (map/, loc/, floor/ and the models). Each OSRS
 * loc becomes a new 530 loc, [firstLoc] onward in OSRS id order, its definition translated opcode by opcode (so its
 * clipping is OSRS's) and its models ported to [firstModel] onward; [locs] instead sends an OSRS loc to one of this
 * world's own (a door or altar the content drives), or leaves it out (-1), and [ids] ports one into a given id (one the
 * content names) rather than the next free. [environment] names a 530 region whose environment (the HD client's fog,
 * light colour and direction, after the tiles) the port takes: OSRS's map has none 530's client reads, and without one
 * the HD client fogs the whole square to black. [planes] keeps only those planes' locs: a dungeon's plane 1, drawn at
 * ground level, is its ceiling and the tops of its walls, which OSRS's roof removal hides and 530's client can't, so
 * they black the scene out. A multiloc becomes its first child: 530 has
 * none of OSRS's varbits. Floors keep their ids, which both games share, but for one this cache hasn't got or has
 * in another colour, which takes 530's nearest. The port is rebuilt from the files each run, so rerunning is a no-op.
 * [add] puts this cache's own locs on the port, each in place of what OSRS has on that tile in the same shape.
 * [extra] ports OSRS locs the square does not place (ones the content spawns), into [ids] like the rest; [shows] has a
 * multiloc shown as another of its children (or its default) than the first. [square] makes a loc that many tiles a side:
 * one OSRS defines as a single tile and lets the monster standing in it block the rest.
 * With [rects] (world tiles, x by y) only those rectangles are OSRS's, every plane's tiles and the locs placed there
 * (by their south-west tile), and the rest of this cache's square is kept as it was, its environment too: a merge
 * into a square both games have, rebuilt from 530's tiles outside the rectangles each run, so rerunning is a no-op.
 * [view] is a square to look at from the one beside it: none of its ground can be walked on. The ground floor's rows
 * [bare] (local y) are left empty.
 */
data class OsrsRegion(val region: Int, val firstLoc: Int, val firstModel: Int, val maxLocs: Int = 100, val locs: Map<Int, Int> = emptyMap(), val ids: Map<Int, Int> = emptyMap(), val from: Int = region,
    val environment: Int? = null, val planes: Set<Int>? = null, val extra: Set<Int> = emptySet(), val shows: Map<Int, Int> = emptyMap(), val square: Map<Int, Int> = emptyMap(), val rects: List<Pair<IntRange, IntRange>>? = null,
    val add: List<MapLoc> = emptyList(), val view: Boolean = false, val bare: IntRange? = null,
    /** Keep its locs' own sounds (a fire's crackle): OSRS's ambient sounds as 530's, each of which 530 must have. */
    val sounds: Boolean = false)

val OSRS_REGIONS = listOf(
    // the Ancient Prison (content.boss.nex): OSRS's own, in place of the Corporeal Beast's cave; its ancient barrier and
    // altar ported into the ids the content handles (NexIds.BARRIER, ALTAR); plane 0 only (the ceiling is plane 1)
    OsrsRegion(11601, firstLoc = 46000, firstModel = 52000, ids = mapOf(42967 to 45000, 42965 to 45001), environment = 11602, planes = setOf(0)), // the God Wars Dungeon's
    // Zulrah's shrine (content.boss.zulrah), the two map squares the island straddles: a template copied per player, so
    // put off the world map (empty sea, x 1920, which the instances never reach); 530's own 9008 is Regicide's lake
    OsrsRegion(7720, from = 9007, firstLoc = 46200, firstModel = 52200, environment = 9008), // the poisoned lake's
    OsrsRegion(7721, from = 9008, firstLoc = 46300, firstModel = 52300, environment = 9008),
    // Zul-Andra (content.boss.zulrah.ZulAndra) where OSRS has it, south of Port Tyras: 530's map has neither square (its
    // swamp stops at y 3072), so nothing of 530's is overwritten; 8495 carries the coast path's last stretch into the
    // village (the rest is OSRS_WALKABLE's). The sacrificial boat and the deposit chest are this world's own
    // (ZulAndra.BOAT, CHEST) on OSRS's tiles.
    OsrsRegion(8751, firstLoc = 46400, firstModel = 52400, locs = mapOf(10068 to 44700, 10661 to 44702), environment = 8752), // the swamp's to the north
    OsrsRegion(8495, firstLoc = 46500, firstModel = 52500, environment = 8752), // 8496, the coast to its north, has none
) + INFERNO_REGIONS + TOB_REGIONS + EARLY_REGIONS // the Inferno and Mor Ul Rek (Inferno.kt), the Theatre of Blood (TheatreOfBlood.kt), the early bosses' lairs (EarlyBosses.kt)


/** Zul-Andra's squares, which the world map lacks too ([editWorldMapSquares]). */
val ZUL_ANDRA_SQUARES = listOf(8751, 8495)

/**
 * The animations of the locs [OSRS_REGIONS] place (their opcode 24), each OSRS's own seq ported whole ([OsrsAnim]) so
 * it moves the ported model's labels as in OSRS: 530's seq of the same id is another animation or none (its fire, 475,
 * is a 64-frame HD remake on another framebase). A seq [NEW_ANIMS] already ports (the fairy ring's 9845) is taken from
 * there; one in neither stops the tool. Seqs 11330-11347, framesets 2850-2867, framebases 2540-2557.
 */
val OSRS_LOC_ANIMS = listOf(
    OsrsAnim(11330, osrs = 473, frameset = 2850, base = 2540), // torch flames (Zul-Andra's torches, the shrine's 11698)
    OsrsAnim(11331, osrs = 475, frameset = 2851, base = 2541), // fires
    OsrsAnim(11332, osrs = 480, frameset = 2852, base = 2542), // the swamp's bubbles (3961)
    OsrsAnim(11333, osrs = 522, frameset = 2853, base = 2543), // the shrine's swamp (2016, 2018)
    OsrsAnim(11334, osrs = 523, frameset = 2854, base = 2544), // the swamp's (3966)
    OsrsAnim(11335, osrs = 1071, frameset = 2855, base = 2545), // the coast's (60421-60423)
    OsrsAnim(11336, osrs = 1363, frameset = 2856, base = 2546), // Zul-Andra's 10659
    OsrsAnim(11337, osrs = 1727, frameset = 2857, base = 2547), // rocks in the surf
    OsrsAnim(11338, osrs = 3743, frameset = 2858, base = 2548), // the poisoned lake's stones
    OsrsAnim(11339, osrs = 7001, frameset = 2859, base = 2549), // the Ancient Prison's snowfall
    OsrsAnim(11340, osrs = 9203, frameset = 2860, base = 2550), // its ancient barrier
    OsrsAnim(11341, osrs = 13160, frameset = 2861, base = 2551), // strong rapids
    OsrsAnim(11342, osrs = 13536, frameset = 2862, base = 2552), // the shrine's 60360
    OsrsAnim(11343, osrs = 13537, frameset = 2863, base = 2553), // the water's (60356)
    OsrsAnim(11344, osrs = 13538, frameset = 2864, base = 2554), // the water's (60357)
    OsrsAnim(11345, osrs = 13539, frameset = 2865, base = 2555), // the poison spill
    OsrsAnim(11346, osrs = 13561, frameset = 2866, base = 2556), // buoys
    OsrsAnim(11347, osrs = 13564, frameset = 2867, base = 2557), // Zul-Andra's 60452
)

/**
 * Plane 0 tiles of 530's map square [region] within world tiles [x] by [y] that take OSRS's walkability: each tile's
 * blocked setting (bit 1 of the settings, terrain opcodes 50-81) set or cleared as the same tile of OSRS's square
 * (server/tools/cache/osrs/map/<region>.terrain.dat, export_region's terrain file) has it, its water ([OSRS_WATER])
 * blocked; everything else stays 530's.
 * For a path OSRS opened on land both games draw alike, where porting the square whole would overwrite 530's.
 */
data class OsrsWalkable(val region: Int, val x: IntRange, val y: IntRange)

val OSRS_WALKABLE = listOf(
    // the west coast south of Port Tyras, land 530 blocks and OSRS walks (Zulrah's 2015 update), down to Zul-Andra's
    // 8495. West of x 2156 the last two rows stay 530's: OSRS's sand there is water in 530's floors.
    OsrsWalkable(8496, 2144..2175, 3074..3118),
    OsrsWalkable(8496, 2156..2175, 3072..3073),
)

/**
 * OSRS overlays (definition ids) that are water: its sea and swamp floors drawn with the water textures (1, 130-133,
 * 170-176). OSRS's current map leaves those tiles unblocked in their settings, where 530's blocks its water; a port
 * blocks them, as without it the sea round Zul-Andra was walkable.
 */
val OSRS_WATER = setOf(441, 444, 447, 450, 453, 564, 567, 570, 573, 576, 579, 582)

object OsrsMap {
    /**
     * OSRS's terrain file (u16 opcodes, u16 overlays) as 530's (u8 both), floors renumbered by [under] and [over]; a
     * tile of [OSRS_WATER] gets the blocked setting (a settings opcode after the others, which the decoder keeps), and
     * one whose x and y are [roofed] the settings that lift what is over it for who is under: 4 on the ground, no 8 above.
     */
    fun terrain(b: ByteArray, under: (Int) -> Int, over: (Int) -> Int, roofed: (Int, Int) -> Boolean = { _, _ -> false }): List<ByteArray> {
        var o = 0
        fun u16(): Int = ((b[o++].toInt() and 0xff) shl 8) or (b[o++].toInt() and 0xff)
        return List(4 * 64 * 64) {
            val out = ByteArrayOutputStream()
            var settings = 0
            var water = false
            val lifts = roofed(it / 64 % 64, it % 64)
            while (true) {
                val op = u16()
                if (op == 0 || op == 1) {
                    if (water && settings and 1 == 0) out.write(49 + (settings or 1))
                    if (lifts) (if (it < 64 * 64) settings or 4 else settings and 8.inv()).let { s -> if (s != 0) out.write(49 + s) }
                    out.write(op); if (op == 1) out.write(b[o++].toInt())
                    break
                }
                when {
                    op <= 49 -> { val raw = u16(); water = raw - 1 in OSRS_WATER; val id = over(raw); check(id in 0..255) { "overlay $id" }; out.write(op); out.write(id) }
                    op <= 81 -> { settings = op - 49; if (!lifts) out.write(op) }
                    else -> { val id = under(op - 81); check(id in 0..174) { "underlay $id" }; out.write(81 + id) }
                }
            }
            out.toByteArray()
        }
    }

    /**
     * The environment record of 530 terrain file [b] (after its tiles: a 0, then the RT4 client's Environment, a flag
     * whose set bits say which of screen colour 4, ambient 2, two diffuses 2 each, light direction 6, fog colour 4 and
     * fog depth 2 bytes follow, as rt4.Environment reads it), its tag included; its lights, which are placed for that square, are left behind.
     */
    fun environment(b: ByteArray): ByteArray {
        var o = 0
        repeat(4 * 64 * 64) {
            while (true) {
                val op = b[o++].toInt() and 0xff
                if (op == 0) break
                if (op == 1) { o++; break }
                if (op <= 49) o++
            }
        }
        check(o < b.size && b[o].toInt() == 0) { "no environment after the tiles" }
        val flag = b[o + 1].toInt() and 0xff
        val sizes = listOf(0x1 to 4, 0x2 to 2, 0x4 to 2, 0x8 to 2, 0x10 to 6, 0x20 to 4, 0x40 to 2)
        val n = 2 + sizes.sumOf { (bit, size) -> if (flag and bit != 0) size else 0 }
        return b.copyOfRange(o, o + n)
    }

    /** OSRS's locs file (ids as chained smarts, as 530's are read) to [MapLoc]s. */
    fun locs(b: ByteArray): List<MapLoc> {
        var o = 0
        fun smart(): Int = if (b[o].toInt() and 0xff < 128) b[o++].toInt() and 0xff else ((b[o++].toInt() and 0xff shl 8) or (b[o++].toInt() and 0xff)) - 32768
        fun big(): Int { var t = 0; var v = smart(); while (v == 32767) { t += 32767; v = smart() }; return t + v }
        val out = mutableListOf<MapLoc>()
        var id = -1
        while (true) {
            val d = big()
            if (d == 0) break
            id += d
            var pos = 0
            while (true) {
                val p = smart()
                if (p == 0) break
                pos += p - 1
                val attr = b[o++].toInt() and 0xff
                out += MapLoc(id, pos shr 12, pos shr 6 and 63, pos and 63, attr shr 2, attr and 3)
            }
        }
        return out
    }

    /**
     * [osrs] as a 530 loc definition (the RT4 client's LocType): models renumbered by [model], everything 530 reads the
     * same way kept, OSRS's map scene (68) as 530's (102), its animation (24) renumbered by [anim]; its sounds, map
     * area, category, multiloc and params dropped. With [out] null it only walks the stream, collecting multiloc
     * children into [children].
     */
    fun translate(osrs: ByteArray, model: (Int) -> Int, out: ByteArrayOutputStream?, children: MutableList<Int>? = null, anim: (Int) -> Int = { it }, sounds: Boolean = false): ByteArray? {
        var o = 0
        fun u8() = osrs[o++].toInt() and 0xff
        fun u16() = (u8() shl 8) or u8()
        fun i32() = (u16() shl 16) or u16()
        fun s24(): Int { val v = (u8() shl 16) or (u8() shl 8) or u8(); return if (v and 0x800000 != 0) v - 0x1000000 else v }
        fun str(): ByteArray { val s = o; while (osrs[o].toInt() != 0) o++; o++; return osrs.copyOfRange(s, o) }
        fun w(vararg v: Int) { out?.let { o2 -> v.forEach { o2.write(it) } } }
        fun w16(v: Int) = w(v ushr 8 and 0xff, v and 0xff)
        while (true) {
            val op = u8()
            if (op == 0) break
            when (op) {
                1, 6 -> { val n = u8(); val ms = List(n) { (if (op == 1) u16() else i32()) to u8() }
                    val ids = ms.map { model(it.first) }; val to = modelOp(1, ids); w(to, n); ms.forEachIndexed { i, (_, t) -> out?.modelId(to, ids[i]); w(t) } }
                5, 7 -> { val n = u8(); val ms = List(n) { if (op == 5) u16() else i32() }
                    val ids = ms.map(model); val to = modelOp(5, ids); w(to, n); ids.forEach { out?.modelId(to, it) } }
                2 -> { val s = str(); w(2); out?.write(s) }
                in 30..34 -> { val s = str(); w(op); out?.write(s) }
                14, 15, 19, 28, 29, 39, 69, 75, 81 -> { val v = u8(); w(op, v) }
                17, 18, 21, 22, 23, 27, 62, 64, 73, 74 -> w(op)
                65, 66, 67, 70, 71, 72 -> { val v = u16(); w(op); w16(v) }
                68 -> {
                    val v = u16()
                    // Modern water decorations use mapscene sprites that are unrelated icons
                    // in 530. Keep the actual scenery and let the water floor colour the minimap.
                    if (v !in 205..207 && v !in 211..212 && v != 221) { w(102); w16(v) }
                }
                40 -> { val n = u8(); val pairs = List(n) { u16() to u16() }; w(40, n); pairs.forEach { (f, r) -> w16(f); w16(r) } }
                41 -> { val n = u8(); val pairs = List(n) { u16() to u16() }.mapNotNull { (f, r) ->
                        val a = OsrsModel.TEXTURES[f]; val b = OsrsModel.TEXTURES[r]; if (a != null && b != null) a to b else null }
                    if (pairs.isNotEmpty()) { w(41, pairs.size); pairs.forEach { (f, r) -> w16(f); w16(r) } } }
                24 -> { val v = u16(); if (v != 0xffff) { w(24); w16(anim(v)) } }
                42, 61, 82 -> u16()
                89, 90, 94 -> {}
                91, 95, 96 -> u8()
                // its sound and reach (OSRS's third number, whether it is heard through walls, 530 hasn't), or the sounds it plays now and then
                78 -> { val id = u16(); val reach = u8(); u8(); if (sounds) { w(78); w16(id); w(reach) } }
                79 -> { val least = u16(); val most = u16(); val reach = u8(); u8(); val ids = List(u8()) { u16() }
                    if (sounds) { w(79); w16(least); w16(most); w(reach, ids.size); ids.forEach(::w16) } }
                93 -> { u8(); u16(); u8(); u16() }
                77, 92 -> { u16(); u16(); if (op == 92) u16(); val n = u8(); repeat(n + 1) { u16().let { if (it != 0xffff) children?.add(it) } } }
                97, 98 -> { u16(); u16(); if (op == 98) s24(); val n = u8(); repeat(n + 1) { s24().let { if (it >= 0) children?.add(it) } } }
                100 -> { u8(); u8(); str() }
                101 -> { u8(); u16(); u16(); i32(); i32(); str() }
                102 -> { u8(); u16(); u16(); u16(); i32(); i32(); str() }
                249 -> repeat(u8()) { val s = u8(); o += 3; if (s == 1) str() else i32() }
                else -> error("OSRS loc opcode $op")
            }
        }
        w(0)
        return out?.toByteArray()
    }

    /** Which tiles of OSRS terrain file [b] (u16 opcodes) are blocked (settings bit 1, or [OSRS_WATER]), by [Landscape.index]. */
    fun blocked(b: ByteArray): BooleanArray {
        var o = 0
        fun u16(): Int = ((b[o++].toInt() and 0xff) shl 8) or (b[o++].toInt() and 0xff)
        return BooleanArray(4 * 64 * 64) {
            var blocked = false
            var water = false
            while (true) {
                val op = u16()
                if (op == 0) break
                if (op == 1) { o++; break }
                if (op <= 49) water = u16() - 1 in OSRS_WATER else if (op <= 81) blocked = (op - 49) and 1 != 0
            }
            blocked || water
        }
    }

    /** 530 tile [t] (its opcodes, as [Landscape] keeps them) with its settings' blocked bit [blocked], the rest as it was. */
    fun withBlocked(t: ByteArray, blocked: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        var o = 0
        var settings = 0
        while (true) {
            val op = t[o++].toInt() and 0xff
            when {
                op == 0 || op == 1 -> {
                    if ((settings and 1 != 0) == blocked) return t
                    val s = if (blocked) settings or 1 else settings and 1.inv()
                    if (s != 0) out.write(49 + s)
                    out.write(op); if (op == 1) out.write(t[o].toInt())
                    return out.toByteArray()
                }
                op <= 49 -> { out.write(op); out.write(t[o++].toInt()) }
                op <= 81 -> settings = op - 49
                else -> out.write(op)
            }
        }
    }

    fun children(osrs: ByteArray): List<Int> = mutableListOf<Int>().also { translate(osrs, { 0 }, null, it) }
    fun models(osrs: ByteArray): List<Int> = mutableListOf<Int>().also { ms -> translate(osrs, { ms += it; 0 }, null) }

    /**
     * A floor definition's colour: its secondary (opcode 7, what a textured or minimap overlay shows) where it has one,
     * else its colour (1); null for one with none. [kind] "under" or "over": an underlay's texture (2) is two bytes, an
     * overlay's one (the RT4 client's FluType and FloType; OSRS's use a subset of the same opcodes).
     */
    fun colour(def: ByteArray?, kind: String): Int? {
        if (def == null) return null
        var o = 0; var primary: Int? = null; var secondary: Int? = null
        fun rgb() = ((def[o++].toInt() and 0xff) shl 16) or ((def[o++].toInt() and 0xff) shl 8) or (def[o++].toInt() and 0xff)
        while (o < def.size) {
            val op = def[o++].toInt() and 0xff
            if (op == 0) break
            if (kind == "under") when (op) {
                1 -> primary = rgb()
                2, 3 -> o += 2
                4 -> {}
                else -> error("underlay opcode $op")
            } else when (op) {
                1 -> primary = rgb()
                7 -> secondary = rgb()
                13 -> rgb()
                2, 11, 14, 16 -> o += 1
                3, 9, 15 -> o += 2
                5, 8, 10, 12 -> {}
                else -> error("overlay opcode $op")
            }
        }
        return secondary ?: primary
    }

    /** An overlay definition's texture (opcode 3), or null for one without. */
    fun overlayTexture(def: ByteArray?): Int? {
        if (def == null) return null
        var o = 0
        while (o < def.size) {
            when (def[o++].toInt() and 0xff) {
                0 -> return null
                3 -> return ((def[o].toInt() and 0xff) shl 8) or (def[o + 1].toInt() and 0xff)
                1, 7, 13 -> o += 3
                2, 11, 14, 16 -> o += 1
                9, 15 -> o += 2
            }
        }
        return null
    }

    /** An overlay's colour (opcode 1) for a tile that isn't drawn: what stands on it, or lies under it, is seen instead. */
    private const val HIDDEN = 0xff00ff

    /** Whether overlay definition [def] hides its tile; its secondary colour is then only the minimap's. */
    fun hides(def: ByteArray?): Boolean {
        if (def == null) return false
        var o = 0
        while (o < def.size) {
            when (def[o++].toInt() and 0xff) {
                0 -> return false
                1 -> return ((def[o].toInt() and 0xff) shl 16) or ((def[o + 1].toInt() and 0xff) shl 8) or (def[o + 2].toInt() and 0xff) == HIDDEN
                7, 13 -> o += 3
                2, 11, 14, 16 -> o += 1
                3, 9, 15 -> o += 2
            }
        }
        return false
    }

    private fun distance(a: Int, b: Int): Int {
        val dr = (a shr 16 and 0xff) - (b shr 16 and 0xff); val dg = (a shr 8 and 0xff) - (b shr 8 and 0xff); val db = (a and 0xff) - (b and 0xff)
        return dr * dr + dg * dg + db * db
    }

    /**
     * OSRS floor (as the map holds it, definition id + 1; [kind] "under" or "over") to this cache's: the same id where
     * this cache has it in a near colour, else the nearest colour under [max] (an underlay's map value stops at 174). An
     * overlay that [hides] its tile stays one that does, and one that doesn't never becomes one.
     */
    /** The overlay of [ours] (as the map holds it, id + 1, at most [max]) nearest [rgb]. */
    fun nearestOverlay(ours: Map<Int, ByteArray>, rgb: Int, max: Int): Int =
        ours.entries.filter { it.key + 1 <= max && it.key !in TOB_FLOORS }.mapNotNull { e -> colour(e.value, "over")?.let { e.key to distance(it, rgb) } }
            .minByOrNull { it.second }!!.first + 1

    fun floors(osrsDir: Path, kind: String, ours: Map<Int, ByteArray>, max: Int): (Int) -> Int = { raw ->
        val def = Pieces.read(osrsDir.resolve("floor/$kind/${raw - 1}.dat"))
        val want = colour(def, kind)
        val hidden = kind == "over" && hides(def)
        fun alike(id: Int) = kind == "under" || hides(ours[id]) == hidden
        val same = colour(ours[raw - 1], kind)
        when {
            want == null -> raw.also { check(raw - 1 in ours) { "$kind ${raw - 1}: no colour and none here" } }
            raw <= max && same != null && alike(raw - 1) && distance(same, want) <= 3 * 24 * 24 -> raw
            else -> ours.entries.filter { it.key + 1 <= max && it.key !in TOB_FLOORS && alike(it.key) }.mapNotNull { e -> colour(e.value, kind)?.let { e.key to distance(it, want) } }
                .minByOrNull { it.second }!!.first + 1
        }
    }
}

/** Applies [OSRS_REGIONS] (each region's models, loc definitions, terrain and locs) and [OSRS_WALKABLE]; what is already there with the same bytes is left alone. */
fun editOsrsRegions(root: Path, dryRun: Boolean) {
    val osrsDir = root.toAbsolutePath().parent.parent.parent.resolve("server/tools/cache/osrs")
    openCache(root).use { cache ->
        fun floors530(group: Int) = cache.list(2, group).asSequence().mapNotNull { f -> cache.readOrNull(2, group, f.id)?.let { f.id to it } }.toMap()
        val underlays530 = floors530(1)
        val overlays530 = floors530(4)
        if (!dryRun) for ((ours, osrs) in TOB_FLOORS) cache.write(2, 4, ours, Unpooled.wrappedBuffer(Pieces.read(osrsDir.resolve("floor/over/$osrs.dat"))))
        val keys = MapKeys(root)
        fun file(name: String) = Pieces.read(osrsDir.resolve(name))
        // each OSRS loc placed, a multiloc as its first child (or the one its port [OsrsRegion.shows])
        val shows = OSRS_REGIONS.flatMap { it.shows.entries }.associate { it.key to it.value }
        fun shown(id: Int): Int { shows[id]?.let { return it }; val c = OsrsMap.children(file("loc/$id.dat")); return if (c.isEmpty()) id else shown(c.first()) }
        val seqs = NEW_ANIMS.associate { it.osrs to it.seq }
        // one numbering across the ports: a loc or model two squares share is ported once
        val locIds = sortedMapOf<Int, Int>()
        val modelIds = sortedMapOf<Int, Int>()
        for (port in OSRS_REGIONS) {
            val (rx, ry) = port.region shr 8 to (port.region and 0xff)
            fun inRects(x: Int, y: Int) = port.rects == null || port.rects.any { (xs, ys) -> rx * 64 + x in xs && ry * 64 + y in ys }
            val placed = OsrsMap.locs(file("map/${port.from}.locs.dat")).filter { (port.planes == null || it.plane in port.planes) && inRects(it.x, it.y) }
            val ported = (placed.map { it.id } + port.extra).distinct().sorted()
            locIds.putAll(port.locs)
            var nextLoc = port.firstLoc
            for (osrs in ported) if (osrs !in locIds) locIds[osrs] = port.ids[osrs] ?: nextLoc++
            var nextModel = port.firstModel
            for (osrs in ported) if (osrs !in port.locs)
                for (m in OsrsMap.models(file("loc/${shown(osrs)}.dat")).sorted()) if (m !in modelIds) modelIds[m] = nextModel++
            check(nextLoc - port.firstLoc <= port.maxLocs && nextModel - port.firstModel <= 200) { "region ${port.region}: ${nextLoc - port.firstLoc} locs, ${nextModel - port.firstModel} models" }
            var changed = 0
            for ((osrs, id) in modelIds) {
                val b = OsrsModel.to530(file("$osrs.dat"))
                if (cache.readOrNull(MODELS, id, 0)?.contentEquals(b) == true) continue
                changed++
                if (!dryRun) cache.writeModel(id, b)
            }
            for (osrs in ported.filter { it !in port.locs }) {
                val id = locIds.getValue(osrs)
                val b = OsrsMap.translate(file("loc/${shown(osrs)}.dat"), modelIds::getValue, ByteArrayOutputStream(),
                    anim = { seqs[it] ?: error("OSRS loc $osrs: its seq $it is in neither OSRS_LOC_ANIMS nor NEW_ANIMS") }, sounds = port.sounds)!!
                    .let { d -> port.square[osrs]?.let { n -> d.copyOf(d.size - 1) + byteArrayOf(14, n.toByte(), 15, n.toByte(), 0) } ?: d }
                if (cache.readOrNull(LOCS, id ushr 8, id and 0xff)?.contentEquals(b) == true) continue
                changed++
                // an id the content names ([ids]) was put on the archive's end as a new loc is, the gap below it held
                if (id in port.ids.values && !cache.exists(LOCS, id ushr 8, id and 0xff) && !dryRun)
                    for (gap in cache.ids(LOCS, 8).gapBelow(id)) cache.write(LOCS, gap ushr 8, gap and 0xff, Unpooled.wrappedBuffer(byteArrayOf(0)))
                if (!dryRun) cache.write(LOCS, id ushr 8, id and 0xff, Unpooled.wrappedBuffer(b))
            }
            val under = OsrsMap.floors(osrsDir, "under", underlays530, 174)
            val over = OsrsMap.floors(osrsDir, "over", overlays530, 255)
            // Match the adjacent 530 water by material. Nearest RGB includes transparent
            // minimap-only overlays that leave a black void on tiles with no underlay.
            val osrsTiles = OsrsMap.terrain(file("map/${port.from}.terrain.dat"), under, roofed = { x, y -> port.region == 14642 && x in TOB_GATEHOUSE_X && y in TOB_GATEHOUSE_Y }, over = { raw ->
                when {
                    port.region in VER_SINHAZA_SQUARES + VER_SINHAZA_VIEW && raw - 1 in TOB_SEA -> 112 // sea, as south of Meiyerditch in 14385
                    port.region == 13382 && raw - 1 == 102 -> TOB_CARPET + 1
                    port.region == 13380 && raw - 1 == 93 -> TOB_MAZE_FLOOR + 1
                    raw - 1 !in OSRS_WATER -> over(raw)
                    port.region == 8495 && raw - 1 !in 579..582 -> 112 // sea, continuing 8496's overlay 111
                    port.region in setOf(8495, 8751, 7720, 7721) -> 85 // swamp, as in 8752 and 9008
                    else -> over(raw)
                }
            }).mapIndexed { i, t -> when {
                i >= 64 * 64 -> t
                port.bare != null && i % 64 in port.bare -> byteArrayOf(0)
                port.view -> OsrsMap.withBlocked(t, true)
                else -> t
            } }
            val osrsLocs = placed.filter { l -> port.add.none { it.plane == l.plane && it.x == l.x && it.y == l.y && it.type == l.type } }
                .mapNotNull { l -> locIds.getValue(l.id).takeIf { it >= 0 }?.let { l.copy(id = it) } } + port.add
            val key = keys(port.region)
            val oldLocs = if (!cache.exists(MAPS, "l${rx}_$ry")) null else cache.read(MAPS, "l${rx}_$ry", 0, key).bytes()
            val newMap: ByteArray
            val locs: List<MapLoc>
            if (port.rects == null) {
                val env = port.environment?.let { OsrsMap.environment(cache.mapOrNull("m${it shr 8}_${it and 0xff}", SymmetricKey.ZERO)!!) } ?: ByteArray(0)
                newMap = Landscape.encode(osrsTiles) + env
                locs = osrsLocs
            } else {
                // a merge: this cache's tiles and locs outside the rectangles, OSRS's inside, its environment kept
                val old = cache.mapOrNull("m${rx}_$ry", SymmetricKey.ZERO)!!
                val ours = Landscape.decode(old, trailing = true)
                // a square without an environment of its own takes the port's, as a whole one does
                val tail = old.copyOfRange(Landscape.encode(ours).size, old.size).let { t -> if (t.isNotEmpty() || port.environment == null) t else
                    OsrsMap.environment(cache.mapOrNull("m${port.environment shr 8}_${port.environment and 0xff}", SymmetricKey.ZERO)!!) }
                val merged = List(ours.size) { i -> if (inRects(i shr 6 and 63, i and 63)) osrsTiles[i] else ours[i] }
                newMap = Landscape.encode(merged) + tail
                locs = MapLocs.decode(oldLocs!!).filter { !inRects(it.x, it.y) } + osrsLocs
            }
            val newLocs = MapLocs.encode(locs)
            if (!cache.mapOrNull("m${rx}_$ry", SymmetricKey.ZERO).contentEquals(newMap)) { changed++; if (!dryRun) cache.write(MAPS, "m${rx}_$ry", 0, Unpooled.wrappedBuffer(newMap), SymmetricKey.ZERO) }
            if (!oldLocs.contentEquals(newLocs)) { changed++; if (!dryRun) cache.write(MAPS, "l${rx}_$ry", 0, Unpooled.wrappedBuffer(newLocs), key) }
            println("OSRS region ${port.region}: ${placed.map { it.id }.distinct().size} locs, ${locs.size} placed, new locs to ${nextLoc - 1}, models to ${nextModel - 1}: " +
                if (changed == 0) "unchanged" else "$changed groups new")
        }
        for (w in OSRS_WALKABLE) {
            val group = "m${w.region shr 8}_${w.region and 0xff}"
            val old = cache.mapOrNull(group, SymmetricKey.ZERO)!!
            val tiles = Landscape.decode(old).toMutableList()
            check(Landscape.encode(tiles).contentEquals(old)) { "$group: re-encoding its tiles changed them" }
            val osrs = OsrsMap.blocked(file("map/${w.region}.terrain.dat"))
            for (x in w.x) for (y in w.y) {
                val i = Landscape.index(0, x and 63, y and 63)
                tiles[i] = OsrsMap.withBlocked(tiles[i], osrs[i])
            }
            val new = Landscape.encode(tiles)
            val changed = !new.contentEquals(old)
            if (changed && !dryRun) cache.write(MAPS, group, 0, Unpooled.wrappedBuffer(new), SymmetricKey.ZERO)
            println("OSRS walkability in $group ${w.x} by ${w.y}: " + if (changed) "changed" else "unchanged")
        }
    }
}
