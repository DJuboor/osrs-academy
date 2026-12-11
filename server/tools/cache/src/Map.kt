package academy.cache

import io.netty.buffer.ByteBufUtil
import io.netty.buffer.Unpooled
import org.openrs2.cache.Cache
import org.openrs2.crypto.SymmetricKey
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path

/** The 530 cache keeps each region's locs in archive 5, group "l<x>_<y>", file 0, encrypted with the region's key. */
const val MAPS = 5

/** A loc placed in a region's map: [x] and [y] within the region (0-63), [type] and [rotation] as packed in its attribute byte. */
data class MapLoc(val id: Int, val plane: Int, val x: Int, val y: Int, val type: Int, val rotation: Int)

/** A region's loc file: ids ascending as deltas from -1 (smarts chained past 32766), each with its positions ascending as deltas (smarts). */
object MapLocs {
    fun decode(b: ByteArray): List<MapLoc> {
        var o = 0
        fun smart(): Int = if (b[o].toInt() and 0xff < 128) b[o++].toInt() and 0xff else ((b[o++].toInt() and 0xff shl 8) or (b[o++].toInt() and 0xff)) - 32768
        val out = mutableListOf<MapLoc>()
        fun big(): Int { var t = 0; var v = smart(); while (v == 32767) { t += 32767; v = smart() }; return t + v } // ids past 32766 chain, as the client and server read them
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

    fun encode(locs: List<MapLoc>): ByteArray {
        val out = ByteArrayOutputStream()
        fun smart(v: Int) = if (v < 128) out.write(v) else { out.write(v + 32768 shr 8); out.write(v + 32768 and 0xff) }
        var id = -1
        for ((locId, here) in locs.groupBy { it.id }.toSortedMap()) {
            var d = locId - id
            while (d >= 32767) { smart(32767); d -= 32767 }
            smart(d)
            id = locId
            var pos = 0
            for (l in here.sortedBy { it.plane shl 12 or (it.x shl 6) or it.y }) {
                val p = l.plane shl 12 or (l.x shl 6) or l.y
                smart(p - pos + 1)
                pos = p
                out.write(l.type shl 2 or l.rotation)
            }
            smart(0)
        }
        smart(0)
        return out.toByteArray()
    }
}

/** Applies [LOC_REMOVALS] and [LOC_ADDITIONS]; a region already as edited is left alone, so rerunning is a no-op. */
fun editMaps(root: Path, dryRun: Boolean) {
    val xteas = Files.readString(root.toAbsolutePath().parent.resolve("configs/xteas.json"))
    fun key(region: Int): SymmetricKey {
        val m = Regex("\"regionId\":\\s*\"$region\",\\s*\"keys\":\\s*\"([^\"]+)\"").find(xteas) ?: return SymmetricKey.ZERO
        val k = m.groupValues[1].split(',').map { it.trim().toInt() }
        return SymmetricKey(k[0], k[1], k[2], k[3])
    }
    val removalsBy = LOC_REMOVALS.groupBy { (it.x.first shr 6 shl 8) or (it.y.first shr 6) }
    val additionsBy = LOC_ADDITIONS.groupBy { (it.x shr 6 shl 8) or (it.y shr 6) }
    openCache(root).use { cache ->
        for (region in (removalsBy.keys + additionsBy.keys).toSortedSet()) {
            val removals = removalsBy[region].orEmpty()
            val rx = region shr 8
            val ry = region and 0xff
            val group = "l${rx}_$ry"
            val key = key(region)
            val bytes = cache.read(MAPS, group, 0, key).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
            val locs = MapLocs.decode(bytes)
            check(MapLocs.encode(locs).contentEquals(bytes)) { "$group: re-encoding its locs changed them" }
            val wanted = (additionsBy[region] ?: emptyList()).map { MapLoc(it.id, it.plane, it.x and 63, it.y and 63, it.type, it.rotation) }
            // an addition edited since (another rotation, say) replaces the one put in before
            val gone = locs.filter { l ->
                removals.any { r -> l.plane == r.plane && rx * 64 + l.x in r.x && ry * 64 + l.y in r.y && l.id in r.ids } ||
                    wanted.any { w -> w.id == l.id && w.plane == l.plane && w.x == l.x && w.y == l.y && w != l }
            }
            val added = wanted.filter { it !in locs }
            if (gone.isEmpty() && added.isEmpty()) {
                println("map $group: unchanged")
                continue
            }
            gone.forEach { println("map $group: remove loc ${it.id} at ${rx * 64 + it.x}, ${ry * 64 + it.y}, ${it.plane} (type ${it.type})") }
            added.forEach { println("map $group: add loc ${it.id} at ${rx * 64 + it.x}, ${ry * 64 + it.y}, ${it.plane} (type ${it.type}, rotation ${it.rotation})") }
            if (!dryRun) cache.write(MAPS, group, 0, Unpooled.wrappedBuffer(MapLocs.encode(locs - gone.toSet() + added)), key)
        }
    }
}

/**
 * A loc of a POH room template turned: loc [id] at [x], [y] of chunk [chunk] (chunk x, y within the region) in each of
 * [regions], on every plane, given [rotation]. Rerunning is a no-op.
 */
data class LocTurn(val regions: List<Int>, val chunk: Pair<Int, Int>, val x: Int, val y: Int, val id: Int, val rotation: Int)

fun editLocTurns(root: Path, dryRun: Boolean) {
    val xteas = Files.readString(root.toAbsolutePath().parent.resolve("configs/xteas.json"))
    fun key(region: Int): SymmetricKey {
        val m = Regex("\"regionId\":\\s*\"$region\",\\s*\"keys\":\\s*\"([^\"]+)\"").find(xteas) ?: return SymmetricKey.ZERO
        val k = m.groupValues[1].split(',').map { it.trim().toInt() }
        return SymmetricKey(k[0], k[1], k[2], k[3])
    }
    openCache(root).use { cache ->
        for (region in LOC_TURNS.flatMap { it.regions }.distinct()) {
            val group = "l${region shr 8}_${region and 0xff}"
            val key = key(region)
            val bytes = cache.read(MAPS, group, 0, key).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
            val locs = MapLocs.decode(bytes)
            val turned = locs.map { l ->
                val turn = LOC_TURNS.firstOrNull { region in it.regions && l.id == it.id && l.x == it.chunk.first * 8 + it.x && l.y == it.chunk.second * 8 + it.y }
                if (turn == null) l else l.copy(rotation = turn.rotation)
            }
            val changed = turned.zip(locs).count { (a, b) -> a != b }
            println("map $group: $changed locs turned" + if (changed == 0) " (unchanged)" else "")
            if (changed > 0 && !dryRun) cache.write(MAPS, group, 0, Unpooled.wrappedBuffer(MapLocs.encode(turned)), key)
        }
    }
}

/**
 * A region's landscape file ("m<x>_<y>", unencrypted): for each plane, x and y (0-63), the tile's opcodes up to its
 * end (0, or 1 and a height byte); 2-49 carry an overlay byte. Kept as each tile's raw bytes, so a copy is exact.
 */
object Landscape {
    /** [trailing] lets bytes follow the tiles (a map's lighting section, as the Corporeal Beast's has), read past and dropped. */
    fun decode(b: ByteArray, trailing: Boolean = false): List<ByteArray> {
        var o = 0
        val tiles = ArrayList<ByteArray>(4 * 64 * 64)
        repeat(4 * 64 * 64) {
            val start = o
            while (true) {
                val op = b[o++].toInt() and 0xff
                if (op == 0) break
                if (op == 1) { o++; break }
                if (op <= 49) o++
            }
            tiles += b.copyOfRange(start, o)
        }
        check(o == b.size || trailing) { "landscape: ${b.size - o} bytes after the tiles" }
        return tiles
    }

    fun encode(tiles: List<ByteArray>): ByteArray = ByteArrayOutputStream().also { out -> tiles.forEach { out.write(it) } }.toByteArray()

    fun index(plane: Int, x: Int, y: Int) = (plane * 64 + x) * 64 + y
}

/** A loc a [RoomChunk] adds: [x] and [y] within the 8x8 chunk. */
data class ChunkLoc(val id: Int, val x: Int, val y: Int, val type: Int = 10, val rotation: Int = 0)

/**
 * A new POH room template: chunk [from] (chunk x, y within the region) copied to the free chunk [to] in each house
 * style's template region ([regions]), tiles and locs, on every plane whose [from] chunk has locs (a style each), but
 * for the locs in [drop] and [from]'s centrepieces (type 10) on the tiles in [clear]; [add] goes in on each of those
 * planes, a wall-type one (0-3, a door space) in place of the wall on its tile. [walls] rebuilds the room's sides: each
 * key tile's wall becomes a copy of the value tile's (the plane's own style of wall). With [ground], the tiles and ground
 * decoration (type 22, e.g. the garden's grass) are that chunk's instead of [from]'s. The copy is rebuilt from [from]
 * each run, so rerunning is a no-op and an edit here replaces the last.
 */
data class RoomChunk(val regions: List<Int>, val from: Pair<Int, Int>, val to: Pair<Int, Int>, val drop: Set<Int>, val add: List<ChunkLoc>,
    val walls: Map<Pair<Int, Int>, Pair<Int, Int>> = emptyMap(), val clear: Set<Pair<Int, Int>> = emptySet(), val ground: Pair<Int, Int>? = null)

fun editRoomChunks(root: Path, dryRun: Boolean) {
    val xteas = Files.readString(root.toAbsolutePath().parent.resolve("configs/xteas.json"))
    fun key(region: Int): SymmetricKey {
        val m = Regex("\"regionId\":\\s*\"$region\",\\s*\"keys\":\\s*\"([^\"]+)\"").find(xteas) ?: return SymmetricKey.ZERO
        val k = m.groupValues[1].split(',').map { it.trim().toInt() }
        return SymmetricKey(k[0], k[1], k[2], k[3])
    }
    openCache(root).use { cache ->
        fun bytes(group: String, key: SymmetricKey) = cache.read(MAPS, group, 0, key).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
        for (room in ROOM_CHUNKS) for (region in room.regions) {
            val rx = region shr 8
            val ry = region and 0xff
            val key = key(region)
            val locGroup = "l${rx}_$ry"
            val mapGroup = "m${rx}_$ry"
            val locBytes = bytes(locGroup, key)
            val locs = MapLocs.decode(locBytes)
            check(MapLocs.encode(locs).contentEquals(locBytes)) { "$locGroup: re-encoding its locs changed them" }
            val mapBytes = bytes(mapGroup, SymmetricKey.ZERO)
            val tiles = Landscape.decode(mapBytes).toMutableList()
            check(Landscape.encode(tiles).contentEquals(mapBytes)) { "$mapGroup: re-encoding its tiles changed them" }

            fun inChunk(l: MapLoc, c: Pair<Int, Int>) = l.x shr 3 == c.first && l.y shr 3 == c.second
            val planes = locs.filter { inChunk(it, room.from) }.map { it.plane }.toSortedSet()
            val groundFrom = room.ground ?: room.from
            fun kept(l: MapLoc) = l.id !in room.drop && !(l.type == 10 && ((l.x and 7) to (l.y and 7)) in room.clear) && (room.ground == null || l.type != 22)
            val copied = planes.flatMap { plane ->
                val here = (locs.filter { it.plane == plane && inChunk(it, room.from) && kept(it) } +
                    if (room.ground == null) emptyList() else locs.filter { it.plane == plane && inChunk(it, room.ground) && it.type == 22 })
                    .map { it.copy(x = room.to.first * 8 + (it.x and 7), y = room.to.second * 8 + (it.y and 7)) }
                fun wallAt(l: MapLoc, x: Int, y: Int) = l.type <= 3 && l.x and 7 == x && l.y and 7 == y
                val walls = room.walls.flatMap { (at, like) ->
                    here.filter { wallAt(it, like.first, like.second) }.map { it.copy(x = room.to.first * 8 + at.first, y = room.to.second * 8 + at.second) }
                }
                val replaced = room.walls.keys + room.add.filter { it.type <= 3 }.map { it.x to it.y }
                here.filterNot { l -> replaced.any { wallAt(l, it.first, it.second) } } + walls +
                    room.add.map { MapLoc(it.id, plane, room.to.first * 8 + it.x, room.to.second * 8 + it.y, it.type, it.rotation) }
            }
            val newLocs = locs.filterNot { inChunk(it, room.to) && it.plane in planes } + copied
            for (plane in planes) for (x in 0 until 8) for (y in 0 until 8) {
                tiles[Landscape.index(plane, room.to.first * 8 + x, room.to.second * 8 + y)] =
                    tiles[Landscape.index(plane, groundFrom.first * 8 + x, groundFrom.second * 8 + y)]
            }
            val newLocBytes = MapLocs.encode(newLocs)
            val newMapBytes = Landscape.encode(tiles)
            val label = "room chunk ${room.from} -> ${room.to} in region $region, planes $planes"
            if (newLocBytes.contentEquals(locBytes) && newMapBytes.contentEquals(mapBytes)) {
                println("$label (unchanged)")
                continue
            }
            println("$label: ${copied.size} locs, ${planes.size * 64} tiles")
            if (!dryRun) {
                cache.write(MAPS, locGroup, 0, Unpooled.wrappedBuffer(newLocBytes), key)
                cache.write(MAPS, mapGroup, 0, Unpooled.wrappedBuffer(newMapBytes), SymmetricKey.ZERO)
            }
        }
    }
}

/**
 * A house style's template plane (content.skill.construction.HousingStyle's region and plane): plane [fromPlane]
 * of the style template region [fromRegion] copied whole to plane [plane] of [region], tiles and locs, with its locs
 * swapped by [locs] (dropped where mapped to -1) and its tile overlays and underlays (as the map file holds them, a
 * definition's id + 1) by [overlays] and [underlays]. A region with no map yet gets one. The copy is rebuilt from its
 * source each run, so rerunning is a no-op, and it carries the room chunks [ROOM_CHUNKS] put in the source. [add] puts
 * locs into the copy (their plane is [plane]'s), after the swaps.
 */
data class StyleTemplate(val region: Int, val plane: Int, val fromRegion: Int, val fromPlane: Int,
    val locs: Map<Int, Int>, val overlays: Map<Int, Int> = emptyMap(), val underlays: Map<Int, Int> = emptyMap(), val add: List<MapLoc> = emptyList())

fun editStyleTemplates(root: Path, dryRun: Boolean) {
    val xteas = Files.readString(root.toAbsolutePath().parent.resolve("configs/xteas.json"))
    fun key(region: Int): SymmetricKey {
        val m = Regex("\"regionId\":\\s*\"$region\",\\s*\"keys\":\\s*\"([^\"]+)\"").find(xteas) ?: return SymmetricKey.ZERO
        val k = m.groupValues[1].split(',').map { it.trim().toInt() }
        return SymmetricKey(k[0], k[1], k[2], k[3])
    }
    openCache(root).use { cache ->
        fun bytes(group: String, key: SymmetricKey): ByteArray? =
            if (!cache.exists(MAPS, group)) null else cache.read(MAPS, group, 0, key).let { try { ByteBufUtil.getBytes(it) } finally { it.release() } }
        for ((region, styles) in STYLE_TEMPLATES.groupBy { it.region }) {
            val locGroup = "l${region shr 8}_${region and 0xff}"
            val mapGroup = "m${region shr 8}_${region and 0xff}"
            val key = key(region)
            val locBytes = bytes(locGroup, key)
            val mapBytes = bytes(mapGroup, SymmetricKey.ZERO)
            var locs = locBytes?.let { MapLocs.decode(it) } ?: emptyList()
            val tiles = (mapBytes?.let { Landscape.decode(it) } ?: List(4 * 64 * 64) { byteArrayOf(0) }).toMutableList()
            for (style in styles) {
                val fromKey = key(style.fromRegion)
                val fromLocs = MapLocs.decode(bytes("l${style.fromRegion shr 8}_${style.fromRegion and 0xff}", fromKey)!!)
                val fromTiles = Landscape.decode(bytes("m${style.fromRegion shr 8}_${style.fromRegion and 0xff}", SymmetricKey.ZERO)!!, trailing = true)
                locs = locs.filter { it.plane != style.plane } + fromLocs.filter { it.plane == style.fromPlane }
                    .mapNotNull { l -> (style.locs[l.id] ?: l.id).takeIf { it >= 0 }?.let { l.copy(id = it, plane = style.plane) } } +
                    style.add.map { it.copy(plane = style.plane) }
                for (x in 0 until 64) for (y in 0 until 64) {
                    tiles[Landscape.index(style.plane, x, y)] = retile(fromTiles[Landscape.index(style.fromPlane, x, y)], style)
                }
            }
            val newLocBytes = MapLocs.encode(locs)
            val newMapBytes = Landscape.encode(tiles)
            val label = "style templates in region $region, planes ${styles.map { it.plane }}"
            if (newLocBytes.contentEquals(locBytes) && newMapBytes.contentEquals(mapBytes)) {
                println("$label (unchanged)")
                continue
            }
            println("$label: ${locs.size} locs")
            if (!dryRun) {
                cache.write(MAPS, locGroup, 0, Unpooled.wrappedBuffer(newLocBytes), key)
                cache.write(MAPS, mapGroup, 0, Unpooled.wrappedBuffer(newMapBytes), SymmetricKey.ZERO)
            }
        }
    }
}

/** A tile's opcodes with its overlay (opcodes 2-49 carry it) and underlay (82 and up: opcode - 81) swapped by [style]'s maps. */
private fun retile(tile: ByteArray, style: StyleTemplate): ByteArray {
    val out = tile.copyOf()
    var o = 0
    while (o < out.size) {
        val op = out[o].toInt() and 0xff
        when {
            op == 0 -> return out
            op == 1 -> return out
            op <= 49 -> { val v = out[o + 1].toInt() and 0xff; style.overlays[v]?.let { out[o + 1] = it.toByte() }; o += 2 }
            op > 81 -> { style.underlays[op - 81]?.let { out[o] = (it + 81).toByte() }; o++ }
            else -> o++
        }
    }
    return out
}
