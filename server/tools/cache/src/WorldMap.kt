package academy.cache

import io.netty.buffer.ByteBuf
import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.openrs2.cache.Cache
import org.openrs2.crypto.SymmetricKey
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path

/** The world map (the full map interface): archive 23, group "main", whose file "loc" holds its walls, locs and map icons. */
const val WORLD_MAP = 23

/**
 * The world map's "loc" file (the client's WorldMap.readLocs): blocks, each a region (or one 8x8 chunk of it) at
 * region coordinates [rx], [ry]; for every tile, x outer and y inner, a flag byte, then a wall byte (flag 1), a loc id
 * (flag 2, 3 bytes) and a map-function loc id + 1 (flag 4, 3 bytes). Each tile is kept as its raw bytes.
 */
class WorldMapBlock(val chunk: Pair<Int, Int>?, val rx: Int, val ry: Int, val tiles: MutableList<ByteArray>) {
    /** The tile index of world tile [x], [y] in this block, or -1. */
    fun indexOf(x: Int, y: Int): Int {
        val lx = x - rx * 64; val ly = y - ry * 64
        if (lx !in 0..63 || ly !in 0..63) return -1
        if (chunk == null) return lx * 64 + ly
        val (cx, cy) = chunk
        if (lx shr 3 != cx || ly shr 3 != cy) return -1
        return (lx and 7) * 8 + (ly and 7)
    }

    companion object {
        fun decode(b: ByteArray): List<WorldMapBlock> {
            var o = 0
            fun u8() = b[o++].toInt() and 0xff
            val out = ArrayList<WorldMapBlock>()
            while (o < b.size) {
                val chunk = if (u8() == 1) u8() to u8() else null
                val rx = u8(); val ry = u8()
                val tiles = ArrayList<ByteArray>()
                repeat(if (chunk == null) 4096 else 64) {
                    val start = o
                    val flags = u8()
                    if (flags and 1 != 0) o += 1
                    if (flags and 2 != 0) o += 3
                    if (flags and 4 != 0) o += 3
                    tiles.add(b.copyOfRange(start, o))
                }
                out.add(WorldMapBlock(chunk, rx, ry, tiles))
            }
            return out
        }

        fun encode(blocks: List<WorldMapBlock>): ByteArray {
            val out = ByteArrayOutputStream()
            for (bl in blocks) {
                if (bl.chunk == null) out.write(0) else { out.write(1); out.write(bl.chunk.first); out.write(bl.chunk.second) }
                out.write(bl.rx); out.write(bl.ry)
                bl.tiles.forEach { out.write(it) }
            }
            return out.toByteArray()
        }

        /** [tile] with its map icon set to loc [id]. */
        fun withIcon(tile: ByteArray, id: Int): ByteArray {
            val flags = tile[0].toInt() and 0xff
            val keep = 1 + (if (flags and 1 != 0) 1 else 0) + (if (flags and 2 != 0) 3 else 0)
            val v = id + 1
            return byteArrayOf((flags or 4).toByte()) + tile.copyOfRange(1, keep) + byteArrayOf((v shr 16).toByte(), (v shr 8).toByte(), v.toByte())
        }

        /** The map-icon loc id a tile holds, or -1. */
        fun iconOf(tile: ByteArray): Int {
            val flags = tile[0].toInt() and 0xff
            if (flags and 4 == 0) return -1
            val at = tile.size - 3
            return (((tile[at].toInt() and 0xff) shl 16) or ((tile[at + 1].toInt() and 0xff) shl 8) or (tile[at + 2].toInt() and 0xff)) - 1
        }
    }
}

/**
 * Puts every map icon in [LOC_ADDITIONS] (a loc of shape 22, a map function's marker) on the world map as well: the
 * minimap draws icons from the region's map, the world map only from its own "loc" file. Rerunning is a no-op.
 */
fun editWorldMap(root: Path, dryRun: Boolean) {
    val icons = LOC_ADDITIONS.filter { it.type == 22 && it.plane == 0 }
    if (icons.isEmpty()) return
    openCache(root).use { cache ->
        val bytes = cache.read(WORLD_MAP, "main", "loc").let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
        val blocks = WorldMapBlock.decode(bytes).toMutableList()
        check(WorldMapBlock.encode(blocks).contentEquals(bytes)) { "world map: re-encoding its locs changed them" }
        var changed = false
        for (icon in icons) {
            val block = blocks.firstOrNull { it.indexOf(icon.x, icon.y) >= 0 }
                ?: WorldMapBlock((icon.x and 63) shr 3 to ((icon.y and 63) shr 3), icon.x shr 6, icon.y shr 6, MutableList(64) { byteArrayOf(0) }).also { blocks.add(it) }
            val i = block.indexOf(icon.x, icon.y)
            if (WorldMapBlock.iconOf(block.tiles[i]) == icon.id) { println("world map: icon loc ${icon.id} at ${icon.x}, ${icon.y} (unchanged)"); continue }
            block.tiles[i] = WorldMapBlock.withIcon(block.tiles[i], icon.id)
            changed = true
            println("world map: icon loc ${icon.id} at ${icon.x}, ${icon.y}")
        }
        if (changed && !dryRun) cache.write(WORLD_MAP, "main", "loc", Unpooled.wrappedBuffer(WorldMapBlock.encode(blocks)))
    }
}

/**
 * The world map's surface ("main") drawn afresh for squares whose map a port changed: [DAEMONHEIM_SQUARES], Al
 * Kharid's jetty square and [ZUL_ANDRA_SQUARES]. Each square's block of the four files is rebuilt from our own map by the rules 530's own
 * blocks follow (rebuilding Al Kharid's, Rellekka's and Lumbridge's squares this way gives their blocks back but for a
 * few tiles): the underlay is plane 0's; the overlay (id, then shape << 2 | rotation) is plane 0's, or plane 1's where
 * that is a bridge; "overlay2" is the plane above that one where its tile is flagged 8; "loc" holds, on the plane the
 * player walks, each wall's line (a wall loc without a map scene: straight 1-4, corner 9-12, pillar 17-20 by rotation,
 * 4 more for an interactive one; diagonal 25-26) and each centrepiece's map scene (its id + 1, angle, width and length),
 * and on any plane a map function's loc (its id + 1). A square the map has no block for gets one.
 */
fun editWorldMapSquares(root: Path, dryRun: Boolean) {
    val squares = DAEMONHEIM_SQUARES + AL_KHARID_JETTY_SQUARE + ZUL_ANDRA_SQUARES
    val xteas = Files.readString(root.toAbsolutePath().parent.resolve("configs/xteas.json"))
    fun key(region: Int): SymmetricKey {
        val m = Regex("\"regionId\":\\s*\"$region\",\\s*\"keys\":\\s*\"([^\"]+)\"").find(xteas) ?: return SymmetricKey.ZERO
        val k = m.groupValues[1].split(',').map { it.trim().toInt() }
        return SymmetricKey(k[0], k[1], k[2], k[3])
    }
    openCache(root).use { cache ->
        fun bytes(b: ByteBuf): ByteArray = try { ByteBufUtil.getBytes(b) } finally { b.release() }
        val locs = HashMap<Int, Loc>()
        fun loc(id: Int) = locs.getOrPut(id) { Loc.decode(id, bytes(cache.read(LOCS, id ushr 8, id and 0xff))) }
        // the client's: an explicit flag (19), else options, or models drawn as a centrepiece
        fun interactive(l: Loc): Boolean = l.payload(19)?.let { it[0].toInt() != 0 } ?: (l.options.any { it != null } ||
            l.payload(5) != null || l.payload(5 + WIDE) != null ||
            l.payload(1)?.let { it[0].toInt() != 0 && it[3].toInt() == 10 } == true || l.payload(1 + WIDE)?.let { it[0].toInt() != 0 && it[5].toInt() == 10 } == true)
        val files = listOf("underlay", "overlay", "overlay2", "loc")
        val blocks = files.associateWith { f -> worldMapBlocks(bytes(cache.read(WORLD_MAP, "main", f)), f) }
        for (region in squares) {
            val (rx, ry) = region shr 8 to (region and 0xff)
            val tiles = Landscape.decode(bytes(cache.read(MAPS, "m${rx}_$ry", 0, SymmetricKey.ZERO)), trailing = true)
            // per plane and tile (Landscape.index): underlay, overlay, its shape, settings
            val under = IntArray(tiles.size); val over = IntArray(tiles.size); val shape = IntArray(tiles.size); val flags = IntArray(tiles.size)
            tiles.forEachIndexed { i, t ->
                var o = 0
                while (o < t.size) {
                    val op = t[o++].toInt() and 0xff
                    when {
                        op == 0 || op == 1 -> break
                        op <= 49 -> { shape[i] = op - 2; over[i] = t[o++].toInt() and 0xff }
                        op <= 81 -> flags[i] = op - 49
                        else -> under[i] = op - 81
                    }
                }
            }
            fun bridge(x: Int, y: Int) = if (flags[Landscape.index(1, x, y)] and 2 != 0) 1 else 0
            val wall = HashMap<Int, Int>(); val scene = HashMap<Int, Int>(); val function = HashMap<Int, Int>()
            for (l in MapLocs.decode(bytes(cache.read(MAPS, "l${rx}_$ry", 0, key(region))))) {
                val def = loc(l.id)
                val tile = l.x * 64 + l.y
                if (def.payload(60) != null) function.putIfAbsent(tile, l.id + 1)
                if (l.plane - bridge(l.x, l.y) != 0) continue
                val mapScene = def.payload(102)?.let { ((it[0].toInt() and 0xff) shl 8) or (it[1].toInt() and 0xff) }
                val isWall = l.type == 0 || l.type == 2 || l.type == 3 || l.type == 9
                if (isWall && mapScene == null) wall[tile] = when (l.type) {
                    9 -> 25 + (l.rotation and 1) + if (interactive(def)) 2 else 0
                    else -> (if (l.type == 0) 1 else if (l.type == 2) 9 else 17) + l.rotation + if (interactive(def)) 4 else 0
                }
                if (!isWall && mapScene != null) {
                    val angle = if (def.payload(97) != null) (l.rotation + (def.payload(101)?.get(0)?.toInt() ?: 0)) and 3 else 0
                    val (w, h) = def.size
                    scene.putIfAbsent(tile, (mapScene + 1) or (angle shl 14) or (w shl 16) or (h shl 20))
                }
            }
            val out = files.associateWith { ByteArrayOutputStream().apply { write(0); write(rx); write(ry) } }
            for (x in 0 until 64) for (y in 0 until 64) {
                val tile = x * 64 + y
                val b = bridge(x, y)
                out.getValue("underlay").write(under[Landscape.index(0, x, y)])
                for ((f, plane) in listOf("overlay" to b, "overlay2" to b + 1)) {
                    val i = Landscape.index(plane, x, y)
                    val o = out.getValue(f)
                    if (over[i] != 0 && (f == "overlay" || flags[i] and 8 != 0)) { o.write(over[i]); o.write(shape[i]) } else o.write(0)
                }
                val o = out.getValue("loc")
                val w = wall[tile]; val s = scene[tile]; val fn = function[tile]
                o.write((if (w != null) 1 else 0) or (if (s != null) 2 else 0) or (if (fn != null) 4 else 0))
                if (w != null) o.write(w)
                for (v in listOfNotNull(s, fn)) { o.write(v shr 16); o.write(v shr 8); o.write(v) }
            }
            for (f in files) {
                val list = blocks.getValue(f)
                val mine = out.getValue(f).toByteArray()
                val i = list.indexOfFirst { it.first == rx to ry && it.second == null }
                val was = if (i >= 0) list[i].third else null
                if (was?.contentEquals(mine) == true) { println("world map $f $rx, $ry: unchanged"); continue }
                println("world map $f $rx, $ry: " + if (was == null) "added" else "drawn afresh")
                if (i >= 0) list[i] = Triple(rx to ry, null, mine) else list.add(Triple(rx to ry, null, mine))
            }
        }
        for (f in files) {
            val now = blocks.getValue(f).fold(ByteArrayOutputStream()) { o, b -> o.write(b.third); o }.toByteArray()
            if (!dryRun && !now.contentEquals(bytes(cache.read(WORLD_MAP, "main", f)))) cache.write(WORLD_MAP, "main", f, Unpooled.wrappedBuffer(now))
        }
    }
}

/** A text label the world map's surface gains: [text] at tile [x], [y], drawn as 530's label [like] is (its flags and colour). */
data class WorldMapLabel(val text: String, val x: Int, val y: Int, val like: String)

/** Places 530's "main_labels" lack: 601's peninsula and OSRS's swamp village. */
val WORLD_MAP_LABELS = listOf(WorldMapLabel("Daemonheim", 3455, 3760, like = "Rellekka"), WorldMapLabel("Zul-Andra", 2197, 3058, like = "Lletya"))

/**
 * Adds [WORLD_MAP_LABELS] to the surface's labels (group "main_labels": one file per label, its text, flags, x and y as
 * u16s, and a colour as an i32; the client's MapElementList). A label with the same text is replaced. Rerunning is a no-op.
 */
fun editWorldMapLabels(root: Path, dryRun: Boolean) {
    openCache(root).use { cache ->
        fun bytes(b: ByteBuf): ByteArray = try { ByteBufUtil.getBytes(b) } finally { b.release() }
        val files = cache.list(WORLD_MAP, "main_labels").asSequence().map { it.id }.associateWith { bytes(cache.read(WORLD_MAP, "main_labels", it)) }
        fun text(b: ByteArray) = String(b, 0, b.indexOf(0), Charsets.ISO_8859_1)
        var next = files.keys.max() + 1
        for (l in WORLD_MAP_LABELS) {
            val like = files.values.single { text(it) == l.like }
            val style = like.copyOfRange(like.indexOf(0) + 1, like.size)
            val out = l.text.toByteArray(Charsets.ISO_8859_1) + 0 + style[0] +
                byteArrayOf((l.x shr 8).toByte(), l.x.toByte(), (l.y shr 8).toByte(), l.y.toByte()) + style.copyOfRange(5, 9)
            val file = files.entries.firstOrNull { text(it.value) == l.text }?.key ?: next++
            if (files[file]?.contentEquals(out) == true) { println("world map: label ${l.text} (unchanged)"); continue }
            println("world map: label ${l.text} at ${l.x}, ${l.y} as ${l.like}'s (flags ${style[0]}), file $file")
            if (!dryRun) cache.write(WORLD_MAP, "main_labels", file, Unpooled.wrappedBuffer(out))
        }
    }
}

/** A world map file's blocks as (region x, y; its 8x8 chunk or null; the block's bytes), in order; [file] says how a tile is laid out. */
private fun worldMapBlocks(b: ByteArray, file: String): MutableList<Triple<Pair<Int, Int>, Pair<Int, Int>?, ByteArray>> {
    var o = 0
    fun u8() = b[o++].toInt() and 0xff
    val out = mutableListOf<Triple<Pair<Int, Int>, Pair<Int, Int>?, ByteArray>>()
    while (o < b.size) {
        val start = o
        val chunk = if (u8() == 1) u8() to u8() else null
        val region = u8() to u8()
        repeat(if (chunk == null) 4096 else 64) {
            when (file) {
                "underlay" -> o++
                "loc" -> { val f = u8(); if (f and 1 != 0) o += 1; if (f and 2 != 0) o += 3; if (f and 4 != 0) o += 3 }
                else -> if (u8() != 0) o++
            }
        }
        out.add(Triple(region, chunk, b.copyOfRange(start, o)))
    }
    return out
}
