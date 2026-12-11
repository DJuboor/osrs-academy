package academy.cache

import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.openrs2.cache.Cache
import org.openrs2.crypto.SymmetricKey
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.GZIPInputStream

/**
 * Map squares taken whole from RuneScape's December 2013 cache (OpenRS2's 465, build 788): Rise of the Six's arena
 * and its shadow realm (7716, 7717), the Kalphite King's chamber (7715) and the hive above it (7714) with the edge of
 * the hive's walls and floor that 2013 has in the squares round it (3 tiles into 7457-7459, 7713, 7969-7971 and the
 * chamber square's void rows 0-2: the archive's rs2013-cache465/tools/rooms/hive13.py), and the team's
 * dungeon on the way to the arena (2013's 37,94 and 38,94): its graveyard (7972, 2013's upper floor brought to the ground)
 * and its corridor's rooms (7973, a palette of 16-tile rooms the server lays out a team's corridor from). Their
 * squares were empty in 530's map.
 * 2013 builds a room from a few models of thousands of faces, drawn with a depth buffer and textures; 530's software
 * client holds 4,096 vertices and faces a model, draws none whose depth span reaches 1,600 and sorts by tile. So each
 * square is baked outside the tool (the archive's rs2013-cache465/tools/rooms/squares13.py) into rs2013/map/<region>.pack:
 * its terrain, and all that stands in a tile's column as one ground decoration of that tile, lit and coloured as
 * 2013 shows it (2013's black lids over the void too: the client culls back faces, so a wall seen from above would
 * show what is behind it); what blocks is the tiles' flags and each solid loc as a loc with no model; a loc that is clicked
 * stays one model under a definition of its own (58900 on: the chamber's tunnel out). A tile 2013 gives no floor
 * takes 530's unseen overlay (41): the client draws a tile's ground decoration only where the tile has a floor. 2013's
 * environment (sun, fog) is left out: the HD client would light by it colours that already carry it. A pack is gzip of
 * "RS13MAP1" and entries of kind (a byte), id and length (ints) and 530 bytes; this step writes them where they differ.
 */
val RS2013_SQUARES = listOf(7716, 7717, 7715, 7714, 7972, 7973, 7457, 7458, 7459, 7713, 7969, 7970, 7971)

/** The packs: one a square, surface.pack, 2013's pieces that stand in squares of our own map (their models and
 * definitions, and the Barrows square's terrain with the water pump's mound levelled and the well's mouth cut), and
 * worldmap.pack, the hive's own world map (the archive's rs2013-cache465/tools/rooms/hivemap13.py: its walked floor, the
 * area that opens on it there). */
private val RS2013_PACKS = RS2013_SQUARES.map { "$it" } + "surface" + "worldmap"

/**
 * Our ids for the packs' models and locs. The packs were baked onto ids that later ports took (Daemonheim's 601 floors,
 * whose locs drew in the Six's arena), so each pack model and loc goes to one of these, pinned in ids/2013.txt (kind,
 * 2013, its pack id, ours); the clicked pieces the server names (58900-58914: the tunnels, the obelisk, the rope, the
 * well) keep their ids.
 */
val RS2013_MODELS = 170000..179999
val RS2013_LOCS = 70000..79999
private val RS2013_KEPT_LOCS = 58900..58914

/** A pack loc definition with its models' ids through [model]: opcode 1 (u16 ids) becomes 151 (u32 ids), shapes kept. */
private fun remapLocModels(d: ByteArray, model: (Int) -> Int): ByteArray {
    val out = ByteArrayOutputStream()
    var o = 0
    fun u8() = d[o++].toInt() and 0xff
    while (o < d.size) {
        val op = u8()
        if (op == 1 || op == 151) {
            val n = u8()
            out.write(151); out.write(n)
            repeat(n) {
                val m = if (op == 1) (u8() shl 8) or u8() else (u8() shl 24) or (u8() shl 16) or (u8() shl 8) or u8()
                val to = model(m)
                for (s in intArrayOf(24, 16, 8, 0)) out.write(to ushr s and 0xff)
                out.write(u8())
            }
            continue
        }
        out.write(op)
        val len = when (op) {
            0 -> 0
            2, in 30..34 -> d.indexOf(0.toByte(), o) - o + 1
            14, 15, 19, 29, 39 -> 1
            17, 18, 21, 22, 23, 27, 64, 73, 74, 88 -> 0
            else -> error("a pack loc's opcode $op")
        }
        out.write(d, o, len); o += len
    }
    return out.toByteArray()
}

/** The hand-built locs 2013's pieces replace (the Barrows' well, the desert's spikes and burrows): never placed again. */
val RS2013_REPLACED = setOf(44810, 44808, 44809, 44817)

/** What 2013's pieces take the place of in our own squares. */
val RS2013_LOC_REMOVALS = listOf(
    // the Barrows' water pump, its paving and posts, and the well built by hand beside it
    LocRemoval(0, 3540..3544, 3309..3313, setOf(6827, 6786, 6787, 32021, 44810)),
    // the desert round the hive's spire: the spikes built by hand, and the hive's pit used as a burrow
    LocRemoval(0, 3205..3240, 2855..2879, setOf(44808, 44809, 44817)),
)

/** 2013's pieces in our own squares: the Barrows' well where 2013 has it (its stonework 88116, three by three about
 * 3542, 3311, and its torch 88137), and round the hive's spire 2013's small burrows (75945, 75946) and spikes (75954-75956) at 2013's
 * places from it (2013's spire stands at 3236, 2856; ours at 3222, 2870). */
val RS2013_LOC_ADDITIONS = listOf(
    LocAddition(58905, 0, 3541, 3310), LocAddition(58906, 0, 3543, 3311, rotation = 3),
    LocAddition(58910, 0, 3229, 2872, rotation = 1),
    LocAddition(58911, 0, 3218, 2873, rotation = 2), LocAddition(58911, 0, 3221, 2868, rotation = 3), LocAddition(58911, 0, 3228, 2869, rotation = 2),
    LocAddition(58912, 0, 3220, 2875), LocAddition(58913, 0, 3227, 2876), LocAddition(58914, 0, 3220, 2871),
)

private const val MODEL = 0
private const val LOC = 1
private const val UNDERLAY = 2
private const val OVERLAY = 3
private const val TERRAIN = 4
private const val LOCFILE = 5
/** A world map file (archive 23): its group's and its own name (0-ended strings), then its bytes. */
private const val WORLDMAP_FILE = 6
/** A world map area (a file of group "details", the client's Map): it replaces the one of the same group, or is added. */
private const val WORLDMAP_AREA = 7

/** What the software client can draw of a model (SoftwareModel's arrays and its depth buckets). */
object SoftwareLimits {
    const val VERTICES = 4096
    const val FACES = 4096
    const val DEPTH = 1600

    /**
     * Null, or why the client would not draw [vertices] (x, y, z triples) with [faces] faces: SoftwareModel.render asks
     * its buckets for twice the radius about the upright axis times the pitch's cosine plus the height times its sine,
     * plus 2, and draws nothing at [DEPTH]; the most over every pitch is the two's hypotenuse.
     */
    fun fault(vertices: IntArray, faces: Int): String? {
        val n = vertices.size / 3
        if (n > VERTICES || faces > FACES) return "$n vertices, $faces faces: the client holds $VERTICES and $FACES"
        if (n == 0) return null
        var radius = 0L
        var minY = Int.MAX_VALUE
        var maxY = Int.MIN_VALUE
        for (i in 0 until n) {
            val x = vertices[i * 3].toLong(); val y = vertices[i * 3 + 1]; val z = vertices[i * 3 + 2].toLong()
            radius = maxOf(radius, x * x + z * z); minY = minOf(minY, y); maxY = maxOf(maxY, y)
        }
        val r = (Math.sqrt(radius.toDouble()) + 0.99).toInt()
        val span = Math.sqrt((4.0 * r * r) + (maxY - minY).toDouble() * (maxY - minY)).toInt() + 3
        return if (span >= DEPTH) "depth span $span (radius $r, height ${maxY - minY}): the client draws nothing at $DEPTH" else null
    }

    /** [fault] of a model in 530's old format (its last 18 bytes the counts), as the packs' models are. */
    fun faultOld(b: ByteArray): String? {
        fun u16(o: Int) = (b[o].toInt() and 0xff shl 8) or (b[o + 1].toInt() and 0xff)
        val f = b.size - 18
        val n = u16(f); val faces = u16(f + 2); val textured = b[f + 4].toInt() and 0xff
        var o = n + faces
        if (b[f + 6].toInt() and 0xff == 255) o += faces
        if (b[f + 8].toInt() == 1) o += faces
        if (b[f + 5].toInt() == 1) o += faces
        if (b[f + 9].toInt() == 1) o += n
        if (b[f + 7].toInt() == 1) o += faces
        o += u16(f + 16) + faces * 2 + textured * 6
        var px = o; var py = px + u16(f + 10); var pz = py + u16(f + 12)
        fun smart(at: Int): Pair<Int, Int> { val v = b[at].toInt() and 0xff; return if (v < 128) v - 64 to at + 1 else (v shl 8 or (b[at + 1].toInt() and 0xff)) - 49152 to at + 2 }
        val v = IntArray(n * 3)
        var x = 0; var y = 0; var z = 0
        for (i in 0 until n) {
            val flag = b[i].toInt()
            if (flag and 1 != 0) smart(px).let { x += it.first; px = it.second }
            if (flag and 2 != 0) smart(py).let { y += it.first; py = it.second }
            if (flag and 4 != 0) smart(pz).let { z += it.first; pz = it.second }
            v[i * 3] = x; v[i * 3 + 1] = y; v[i * 3 + 2] = z
        }
        return fault(v, faces)
    }
}

/**
 * The tiles (plane shl 12 or x shl 6 or y) of a 530 terrain file that have a floor, an overlay or an underlay: the
 * client draws a tile's ground decoration only there (SceneGraph: a plain or shaped tile, seen or not).
 */
private fun floored(terrain: ByteArray): Set<Int> {
    val out = HashSet<Int>()
    var o = 0
    for (plane in 0 until 4) for (x in 0 until 64) for (y in 0 until 64) {
        while (true) {
            val op = terrain[o++].toInt() and 0xff
            if (op == 0) break
            if (op == 1) { o++; break }
            if (op <= 49) o++
            if (op <= 49 || op > 81) out += (plane shl 12) or (x shl 6) or y
        }
    }
    return out
}

/** The 0-ended string at [at] in [b] (the client's gjstr). */
private fun cString(b: ByteArray, at: Int): String = String(b, at, b.indexOf(0, at) - at, Charsets.ISO_8859_1)

private fun ByteArray.indexOf(v: Byte, from: Int): Int = (from until size).first { this[it] == v }

/**
 * Applies the packs: models, loc definitions, floors, a square's terrain and locs; what is already there with the same
 * bytes is left alone. Every comparison is read before anything is written: OpenRS2 refuses to read back a group this
 * run has already rewritten ("out of date"), and one loc group holds two squares' definitions.
 */
fun editRs2013Squares(root: Path, dryRun: Boolean) {
    val dir = root.toAbsolutePath().parent.parent.parent.resolve("server/tools/cache/rs2013/map")
    val xteas = Files.readString(root.toAbsolutePath().parent.resolve("configs/xteas.json"))
    fun key(region: Int): SymmetricKey {
        val m = Regex("\"regionId\":\\s*\"$region\",\\s*\"keys\":\\s*\"([^\"]+)\"").find(xteas) ?: return SymmetricKey.ZERO
        val k = m.groupValues[1].split(',').map { it.trim().toInt() }
        return SymmetricKey(k[0], k[1], k[2], k[3])
    }
    openCache(root).use { cache ->
        fun bytes(archive: Int, group: Int, file: Int): ByteArray? =
            if (!cache.exists(archive, group, file)) null else cache.read(archive, group, file).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
        fun mapBytes(group: String, key: SymmetricKey): ByteArray? =
            if (!cache.exists(MAPS, group)) null else cache.read(MAPS, group, 0, key).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
        val pieces = HashSet<Int>() // the packs' loc definitions that carry a model (opcode 1, or 151 past model 65535)
        val placedBy = HashMap<String, Pair<ByteArray?, ByteArray?>>() // a pack's terrain and locs, checked once every piece is known
        val writes = ArrayList<() -> Unit>()
        class Entry(val kind: Int, val id: Int, val data: ByteArray)
        val packs = RS2013_PACKS.associateWith { region ->
            val raw = GZIPInputStream(Files.newInputStream(dir.resolve("$region.pack"))).use { it.readAllBytes() }
            check(String(raw, 0, 8, Charsets.US_ASCII) == "RS13MAP1") { "$region.pack is not a map pack" }
            val input = DataInputStream(ByteArrayInputStream(raw, 8, raw.size - 8))
            buildList { while (input.available() > 0) add(Entry(input.readUnsignedByte(), input.readInt(), ByteArray(input.readInt()).also { input.readFully(it) })) }
        }
        // each pack model and loc to its pinned id, a new one to the first id of its range no pin holds
        val pinFile = dir.parent.parent.resolve("ids/2013.txt")
        val pins = IdPins(pinFile)
        fun ids(kind: Int, name: String, range: IntRange, kept: IntRange?): Map<Int, Int> {
            val out = LinkedHashMap<Int, Int>()
            val taken = HashSet<Int>()
            var next = range.first
            for (e in packs.values.flatten()) if (e.kind == kind && e.id !in out && (kept == null || e.id !in kept)) {
                out[e.id] = pins.get(name, 2013, e.id) ?: run {
                    while (next in taken || pins.held(name, next)) next++
                    check(next in range) { "2013's ${name}s overflow $range" }
                    next
                }
                taken += out.getValue(e.id)
            }
            return out
        }
        val models = ids(MODEL, "model", RS2013_MODELS, null)
        val locs = ids(LOC, "loc", RS2013_LOCS, RS2013_KEPT_LOCS)
        fun loc(id: Int) = locs[id] ?: id
        val pinText = "# Our ids of the 2013 packs' models and locs (Rs2013Map.kt): kind, 2013, its pack id, ours. Kept by the cache\n" +
            "# tool; a new one is added, none is renumbered. Not edited by hand.\n" +
            (models.map { "model 2013 ${it.key} ${it.value}\n" } + locs.map { "loc 2013 ${it.key} ${it.value}\n" }).joinToString("")
        if (!Files.exists(pinFile) || Files.readString(pinFile) != pinText) {
            println("id pins ${pinFile.fileName}: ${if (dryRun) "would change" else "changed"}")
            if (!dryRun) Files.writeString(pinFile, pinText)
        }
        for ((region, list) in packs) {
            var changed = 0
            var entries = 0
            var terrain: ByteArray? = null
            var placed: ByteArray? = null
            for (e in list) {
                val kind = e.kind
                val id = when (kind) { MODEL -> models.getValue(e.id); LOC -> loc(e.id); else -> e.id }
                val data = when (kind) {
                    LOC -> remapLocModels(e.data) { m -> models[m] ?: error("$region.pack loc ${e.id}: model $m is in no pack") }
                    LOCFILE -> MapLocs.encode(MapLocs.decode(e.data).map { it.copy(id = loc(it.id)) })
                    else -> e.data
                }
                entries++
                when (kind) {
                    MODEL, LOC, UNDERLAY, OVERLAY -> {
                        val (archive, group, file) = when (kind) {
                            MODEL -> Triple(MODELS, id, 0)
                            LOC -> Triple(LOCS, id ushr 8, id and 0xff)
                            UNDERLAY -> Triple(2, 1, id)
                            else -> Triple(2, 4, id)
                        }
                        if (kind == MODEL) SoftwareLimits.faultOld(data)?.let { error("$region.pack model $id: $it") }
                        if (kind == LOC && data.isNotEmpty() && (data[0].toInt() and 0xff) in setOf(1, 151)) pieces += id
                        if (bytes(archive, group, file)?.contentEquals(data) == true) continue
                        changed++
                        writes += { if (kind == MODEL) cache.writeModel(id, data) else cache.write(archive, group, file, Unpooled.wrappedBuffer(data)) }
                    }
                    TERRAIN, LOCFILE -> {
                        val group = (if (kind == TERRAIN) "m" else "l") + "${id shr 8}_${id and 0xff}"
                        val k = if (kind == TERRAIN) SymmetricKey.ZERO else key(id)
                        if (kind == TERRAIN) terrain = data else placed = data
                        if (mapBytes(group, k)?.contentEquals(data) == true) continue
                        changed++
                        writes += { cache.write(MAPS, group, 0, Unpooled.wrappedBuffer(data), k) }
                    }
                    WORLDMAP_FILE -> {
                        val group = cString(data, 0)
                        val name = cString(data, group.length + 1)
                        val bytes = data.copyOfRange(group.length + name.length + 2, data.size)
                        val now = if (cache.exists(WORLD_MAP, group, name)) cache.read(WORLD_MAP, group, name).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } } else null
                        if (now?.contentEquals(bytes) == true) continue
                        changed++
                        writes += { cache.write(WORLD_MAP, group, name, Unpooled.wrappedBuffer(bytes)) }
                    }
                    WORLDMAP_AREA -> {
                        val group = cString(data, 0)
                        val areas = cache.list(WORLD_MAP, "details").asSequence().map { it.id }.associateWith { file ->
                            cache.read(WORLD_MAP, "details", file).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
                        }
                        val same = areas.entries.firstOrNull { cString(it.value, 0) == group }
                        if (same?.value?.contentEquals(data) == true) continue
                        val file = same?.key ?: (areas.keys.maxOrNull()!! + 1)
                        changed++
                        writes += { cache.write(WORLD_MAP, "details", file, Unpooled.wrappedBuffer(data)) }
                    }
                    else -> error("$region.pack: entry of kind $kind")
                }
            }
            placedBy[region] = terrain to placed
            println("2013 pack $region: $entries entries: " + if (changed == 0) "unchanged" else "$changed new")
        }
        for ((region, tp) in placedBy) {
            val floors = tp.first?.let(::floored) ?: continue
            for (l in tp.second?.let(MapLocs::decode).orEmpty()) {
                if (l.type != 22 || l.id !in pieces) continue
                val tile = (l.plane shl 12) or (l.x shl 6) or l.y
                check(tile in floors) { "$region.pack: piece ${l.id} at ${l.x}, ${l.y}, ${l.plane} stands on a tile without a floor: the client would not draw it" }
            }
        }
        if (!dryRun) writes.forEach { it() }
    }
}
