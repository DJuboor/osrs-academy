package tests

import TestUtils
import content.boss.kalphiteking.KalphiteKing
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The rooms taken whole from RuneScape's 2013 map (server/tools/cache Rs2013Map.kt): they load, and block where 2013's block. */
class Rs2013RoomsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun walks(from: Location, to: Location) = Pathfinder.find(from, to).let { it.isSuccessful && !it.isMoveNear }

    /** Every tile a walk reaches from [from] by the server's own blocking (Pathfinder's masks) while [within] holds: Pathfinder itself gives up on long walks. */
    private fun reach(from: Location, within: (Location) -> Boolean): Set<Location> {
        val seen = hashSetOf(from)
        val todo = ArrayDeque(listOf(from))
        val steps = listOf(Triple(0, 1, Pathfinder.PREVENT_NORTH), Triple(1, 0, Pathfinder.PREVENT_EAST), Triple(0, -1, Pathfinder.PREVENT_SOUTH), Triple(-1, 0, Pathfinder.PREVENT_WEST))
        while (todo.isNotEmpty()) {
            val at = todo.removeFirst()
            for ((dx, dy, mask) in steps) {
                val n = at.transform(dx, dy, 0)
                if (n in seen || !within(n) || RegionManager.getClippingFlag(n.z, n.x, n.y) and mask != 0) continue
                seen += n; todo += n
            }
        }
        return seen
    }

    /** Rise of the Six's arena (7716) and its shadow copy (7717): 2013's square (36, 92) moved 25 east and 12 north. */
    @Test fun theArenaIsTwoHalvesWithTheChasmShutBetweenThem() {
        for (region in listOf(7716, 7717)) {
            Region.load(RegionManager.forId(region))
            val base = Location.create((region shr 8) * 64, (region and 0xff) * 64, 0)
            fun at(x: Int, y: Int) = base.transform(x, y, 0)
            for (x in 41..44) for (y in 22..43) assertFalse(RegionManager.isTeleportPermitted(at(x, y)), "$region: the chasm at $x, $y is no place to stand")
            // each half's corners, the brothers' spawns, the players' arrival and the tiles beside the portal
            val west = listOf(28 to 23, 40 to 22, 28 to 41, 40 to 41, 36 to 36, 35 to 30, 36 to 24, 33 to 30, 37 to 31, 40 to 31)
            val east = listOf(45 to 23, 57 to 23, 45 to 42, 57 to 42, 49 to 36, 49 to 30, 48 to 24, 52 to 30, 45 to 31)
            for ((x, y) in west + east) assertTrue(RegionManager.isTeleportPermitted(at(x, y)), "$region: $x, $y is floor")
            for ((x, y) in west.drop(1)) assertTrue(walks(at(28, 23), at(x, y)), "$region: the west half is one floor (to $x, $y)")
            for ((x, y) in east.drop(1)) assertTrue(walks(at(45, 23), at(x, y)), "$region: the east half is one floor (to $x, $y)")
            for (y in listOf(23, 31, 41)) assertFalse(walks(at(40, y), at(45, y)), "$region: no walk across the chasm at y $y")
            assertFalse(walks(at(28, 23), at(26, 23)), "$region: no walk out through the west wall")
            assertEquals(44811, RegionManager.getObject(at(41, 30))?.id, "$region: the shadow portal stands on the chasm")
        }
    }

    /** The Kalphite King's chamber (7715): 2013's square (46, 27) where it lies, one floor with the tunnel out to its south. */
    @Test fun theKingsChamberIsOneFloorWithItsTunnelOut() {
        Region.load(RegionManager.forId(7715))
        val base = Location.create(1920, 2240, 0)
        fun at(x: Int, y: Int) = base.transform(x, y, 0)
        // the arrival before the tunnel, the floor's corners, the marauders' tiles and the King's five by five in the middle
        val floor = listOf(30 to 19, 28 to 18, 16 to 21, 16 to 39, 18 to 46, 46 to 46, 46 to 19, 17 to 30, 17 to 26, 18 to 34, 17 to 22) +
            (29..33).flatMap { x -> (30..34).map { y -> x to y } }
        for ((x, y) in floor) assertTrue(RegionManager.isTeleportPermitted(at(x, y)), "$x, $y is floor")
        // from the middle: a walk is found only within ServerConstants.MAX_PATHFIND_DISTANCE (25 tiles), less than corner to corner
        for ((x, y) in floor.filter { it != 31 to 32 }) assertTrue(walks(at(31, 32), at(x, y)), "the chamber is one floor (the middle to $x, $y)")
        for (x in 28..32) for (y in 13..17) assertFalse(RegionManager.isTeleportPermitted(at(x, y)), "the tunnel at $x, $y is no place to stand")
        assertEquals(58900, RegionManager.getObject(at(28, 13))?.id, "the tunnel out stands south of the floor")
        assertFalse(walks(at(16, 30), at(14, 30)), "no walk out through the west wall")
        assertFalse(walks(at(30, 46), at(30, 48)), "no walk out through the north wall")
    }

    /** The hive and the squares round it that hold its edges (Rs2013Map.kt's RS2013_SQUARES), loaded. */
    private fun loadHive() {
        for (r in listOf(7714, 7457, 7458, 7459, 7713, 7969, 7970, 7971, 7715)) Region.load(RegionManager.forId(r))
    }

    /**
     * The hive (7714): 2013's square (46, 25) where it lies, the wall's tunnel and the pit where the King's way needs them;
     * its edge rooms run 3 tiles into the squares round it, and the ring past those is shut.
     */
    @Test fun theHiveHasTheWaysLocsOnItsFloor() {
        loadHive()
        fun at(x: Int, y: Int) = Location.create(x, y, 0)
        // west: the ramp's foot (the arrival) and the tunnel's west end; east: its east end and the pit's side
        val west = listOf(at(1925, 2235), at(1937, 2234))
        val east = listOf(at(1943, 2234), at(1947, 2232), at(1948, 2231), at(1950, 2226))
        for (t in west + east) assertTrue(RegionManager.isTeleportPermitted(t), "$t is floor")
        assertTrue(walks(west[0], west[1]), "the ramp's foot walks to the tunnel")
        for (t in east.drop(1)) assertTrue(walks(east[0], t), "the pit's cave is one floor (to $t)")
        for ((id, t) in listOf(58901 to at(1920, 2233), 58902 to at(1945, 2233), 58903 to at(1938, 2234), 58904 to at(1934, 2237)))
            assertEquals(id, RegionManager.getObject(t)?.id, "loc $id at $t")
        for (i in -3..66) for (t in listOf(at(1920 + i, 2173), at(1920 + i, 2242), at(1917, 2176 + i), at(1986, 2176 + i)))
            assertFalse(RegionManager.isTeleportPermitted(t), "the ring past the hive's edges at $t is shut")
    }

    /**
     * Every exile of the shared hive (KalphiteKing.HIVE_SPAWNS and the graveyard's) stands with its whole footprint on
     * floor walked to from the ramp's foot or the wall tunnel's east end, but the workers in 2013's tunnels shut off from
     * the rest (the wiki's worker page: they "escape into the inaccessible parts of the hive"); no walk leaves the hive.
     */
    @Test fun theHivesRoomsHaveTheirExilesAndNoWayOut() {
        loadHive()
        val inside = { l: Location -> l.x in 1918..1985 && l.y in 2174..2241 }
        val walked = reach(KalphiteKing.HIVE_ARRIVE) { it.x in 1910..1993 && it.y in 2166..2249 } +
            reach(KalphiteKing.SQUEEZE_EAST) { it.x in 1910..1993 && it.y in 2166..2249 }
        walked.firstOrNull { !inside(it) }?.let { throw AssertionError("a walk leaves the hive at $it") }
        val spawns = KalphiteKing.HIVE_SPAWNS + (KalphiteKing.MARAUDER to KalphiteKing.HIVE_SPAWNS[KalphiteKing.MARAUDER]!! + KalphiteKing.GRAVEYARD_MARAUDERS)
        assertEquals(setOf(KalphiteKing.GUARDIAN, KalphiteKing.MARAUDER, KalphiteKing.WORKER, KalphiteKing.SOLDIER, KalphiteKing.PARAGON), spawns.keys)
        for ((id, tiles) in spawns) {
            val size = core.cache.def.impl.NPCDefinition.forId(id).size
            for (t in tiles) for (dx in 0 until size) for (dy in 0 until size) {
                val f = t.transform(dx, dy, 0)
                assertTrue(RegionManager.isTeleportPermitted(f), "npc $id (${size}x$size) at $t: $f is floor")
                if (id != KalphiteKing.WORKER) assertTrue(f in walked, "npc $id (${size}x$size) at $t: $f is walked to")
            }
        }
        assertTrue(spawns[KalphiteKing.WORKER]!!.count { it in walked } >= 7, "the west halls have their workers")
        // the rooms the reports found empty: the big east hall and the north-east, each with its exiles
        assertTrue(spawns.values.flatten().count { it.x in 1960..1980 && it.y in 2190..2210 } >= 3, "the east hall has its exiles")
        assertTrue(spawns.values.flatten().count { it.x in 1960..1980 && it.y in 2215..2235 } >= 8, "the north-east has its soldiers and paragons")
    }

    /**
     * Rise of the Six's dungeon (content.minigame.riseofthesix.Dungeon): a corridor laid from 2013's rooms (7973) walks
     * from the rope to every pad and nowhere off the rooms it was laid on, however it turns; the graveyard (7972) walks
     * from where the well puts a player to where the graves stand.
     */
    @Test fun theSixsCorridorJoinsUpHoweverItIsLaid() {
        for (seed in 1L..12L) {
            val d = content.minigame.riseofthesix.Dungeon(seed)
            try {
                assertTrue(RegionManager.isTeleportPermitted(d.start), "seed $seed: the rope's room has floor at ${d.start}")
                assertEquals(4, d.pads.size)
                val base = d.corridor.baseLocation
                val walked = reach(d.start) { it.regionId == d.corridor.id }
                for (pad in d.pads.keys) assertTrue(pad in walked, "seed $seed (${d.path}): a walk from the rope to the pad at $pad")
                assertEquals(d.path.toSet(), walked.map { (it.x - base.x) / 16 to (it.y - base.y) / 16 }.toSet(), "seed $seed: the walk goes through every room laid and off none")
                assertTrue(RegionManager.isTeleportPermitted(d.grave), "seed $seed: the graves' tile is floor")
                assertTrue(d.grave in reach(d.graveyardArrival) { it.regionId == d.graveyard.id }, "seed $seed: the graveyard walks from its arrival to the graves")
            } finally { d.corridor.flagInactive(true); d.graveyard.flagInactive(true) }
        }
    }

    /** The hive's graveyard, where a death to the King leaves its grave: floor, walked to from the ramp's foot and from the wall's tunnel on the way back from him; its four marauders stand on its floor. */
    @Test fun theHivesGraveyardIsFloorOnTheWayInAndOut() {
        Region.load(RegionManager.forId(7714))
        val grave = KalphiteKing.GRAVEYARD
        assertTrue(RegionManager.isTeleportPermitted(grave), "$grave is floor")
        for (from in listOf(KalphiteKing.HIVE_ARRIVE, KalphiteKing.SQUEEZE_WEST)) assertTrue(walks(from, grave), "a walk from $from to the graveyard")
        val size = core.cache.def.impl.NPCDefinition.forId(KalphiteKing.MARAUDER).size
        for (t in KalphiteKing.GRAVEYARD_MARAUDERS) {
            assertTrue((0 until size).all { dx -> (0 until size).all { dy -> RegionManager.isTeleportPermitted(t.transform(dx, dy, 0)) } }, "a marauder (${size}x$size) stands at $t")
            assertTrue(walks(grave, t), "the graveyard's floor reaches its guard at $t")
        }
    }

    /**
     * Every model, loc and floor the packs bring is in the cache as its pack has it, at the id the cache tool pinned it to
     * (tools/cache/ids/2013.txt), a loc naming its models' pinned ids: no other port's id took its place (the Six's arena
     * once drew Daemonheim's Abandoned pieces, whose locs had taken its ids).
     */
    @Test fun everyPackEntryIsInTheCacheAtItsPinnedId() {
        val pins = java.io.File("tools/cache/ids/2013.txt").takeIf { it.exists() }?.readLines().orEmpty()
            .filter { it.isNotBlank() && !it.startsWith("#") }.associate { l -> l.split(' ').let { (k, _, src, ours) -> (k to src.toInt()) to ours.toInt() } }
        fun ours(kind: String, id: Int) = pins[kind to id] ?: id
        val wrong = ArrayList<String>()
        var entries = 0
        for (pack in java.io.File("tools/cache/rs2013/map").listFiles { f -> f.name.endsWith(".pack") }!!.sorted()) {
            val raw = java.util.zip.GZIPInputStream(pack.inputStream()).use { it.readBytes() }
            val input = java.io.DataInputStream(raw.inputStream(8, raw.size - 8))
            while (input.available() > 0) {
                val kind = input.readUnsignedByte(); val id = input.readInt()
                val data = ByteArray(input.readInt()).also { input.readFully(it) }
                val now = when (kind) {
                    0 -> core.cache.Cache.getIndexes()[7].getFileData(ours("model", id), 0)
                    1 -> ours("loc", id).let { core.cache.Cache.getIndexes()[16].getFileData(it ushr 8, it and 0xff) }
                    2, 3 -> core.cache.Cache.getIndexes()[2].getFileData(if (kind == 2) 1 else 4, id)
                    else -> continue
                }
                entries++
                val same = when {
                    now == null -> false
                    kind == 1 -> {
                        val want = core.cache.def.impl.SceneryDefinition.parseDefinition(id, java.nio.ByteBuffer.wrap(data))
                        val have = core.cache.def.impl.SceneryDefinition.parseDefinition(id, java.nio.ByteBuffer.wrap(now))
                        have.name == want.name && have.options.contentEquals(want.options) && have.sizeX == want.sizeX && have.sizeY == want.sizeY &&
                            (want.modelIds?.map { ours("model", it) } ?: emptyList<Int>()) == (have.modelIds?.toList() ?: emptyList<Int>())
                    }
                    else -> now.contentEquals(data)
                }
                if (!same) wrong += "${pack.nameWithoutExtension}: ${listOf("model", "loc", "underlay", "overlay")[kind]} $id"
            }
        }
        assertTrue(entries > 9000, "the packs hold $entries entries")
        assertEquals(emptyList<String>(), wrong.take(20), "${wrong.size} of $entries pack entries are not in the cache as their pack has them")
    }

    /**
     * Every model the squares brought (Rs2013Map.kt's RS2013_MODELS, 170000 on) is one the software client draws:
     * SoftwareModel holds 4,096 vertices and faces, and draws nothing of a model whose depth reaches 1,600 buckets: twice its radius about its upright axis
     * against its height, at the worst camera pitch. The cache tool refuses such a model in a pack (SoftwareLimits).
     */
    @Test fun everyPieceIsOneTheSoftwareClientDraws() {
        val models = core.cache.Cache.getIndexes()[7]
        var pieces = 0
        for (id in 170000..179999) {
            val b = models.getFileData(id, 0) ?: continue
            fun u8(o: Int) = b[o].toInt() and 0xff
            fun u16(o: Int) = (u8(o) shl 8) or u8(o + 1)
            // 530's old format: the counts in the last 18 bytes; vertex flags first, the coordinates after the face data
            val f = b.size - 18
            val vertices = u16(f); val faces = u16(f + 2)
            assertTrue(vertices <= 4096 && faces <= 4096, "model $id: $vertices vertices, $faces faces")
            var at = vertices + faces
            if (u8(f + 6) == 255) at += faces
            if (u8(f + 8) == 1) at += faces
            if (u8(f + 5) == 1) at += faces
            if (u8(f + 9) == 1) at += vertices
            if (u8(f + 7) == 1) at += faces
            at += u16(f + 16) + faces * 2 + u8(f + 4) * 6
            val ends = intArrayOf(at, at + u16(f + 10), at + u16(f + 10) + u16(f + 12))
            fun next(axis: Int): Int { val o = ends[axis]; return if (u8(o) < 128) (u8(o) - 64).also { ends[axis] = o + 1 } else (u16(o) - 49152).also { ends[axis] = o + 2 } }
            var x = 0; var y = 0; var z = 0
            var radius = 0L; var low = Int.MAX_VALUE; var high = Int.MIN_VALUE
            for (v in 0 until vertices) {
                if (u8(v) and 1 != 0) x += next(0)
                if (u8(v) and 2 != 0) y += next(1)
                if (u8(v) and 4 != 0) z += next(2)
                radius = maxOf(radius, x.toLong() * x + z.toLong() * z); low = minOf(low, y); high = maxOf(high, y)
            }
            val r = (Math.sqrt(radius.toDouble()) + 0.99).toInt()
            val depth = Math.sqrt(4.0 * r * r + (high - low).toDouble() * (high - low)).toInt() + 3
            assertTrue(depth < 1600, "model $id: depth $depth (radius $r, height ${high - low})")
            pieces++
        }
        assertTrue(pieces > 1000, "the squares' pieces are in the cache ($pieces)")
    }
}
