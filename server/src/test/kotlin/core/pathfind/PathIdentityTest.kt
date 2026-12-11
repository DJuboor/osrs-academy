package core.pathfind

import TestUtils
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import core.game.world.map.path.ClipMaskSupplier
import core.game.world.map.path.Path
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test

/**
 * The engine's pathfinders find exactly the paths they found before they were made cheaper: thousands of seeded searches
 * across towns, castles' upper floors, dungeons, doors and water, each compared point for point (and on its success and
 * move-near flags) with [LegacySmartPathfinder] reading flags the old way ([legacyFlags]), in both of SMART's modes (A*
 * and the breadth-first one), and DUMB's and PROJECTILE's with the engine's flags against the old way's.
 */
class PathIdentityTest {
    init { TestUtils.preTestSetup() }

    /** A tile's clipping flag the way RegionManager read it before. */
    private val legacyFlags = ClipMaskSupplier { z, x, y ->
        val region = RegionManager.forId((x shr 6 shl 8) or (y shr 6))
        Region.load(region)
        if (!region.isHasFlags) -1 else RegionManager.getFlags((z shl 22) or ((x shr 3) shl 11) or (y shr 3), false)[(x and 7) * 8 + (y and 7)]
    }
    private val legacyWater = ClipMaskSupplier { z, x, y ->
        val flag = legacyFlags.getClippingFlag(z, x, y)
        if (!RegionManager.isClipped(Location(x, y, z))) flag or 0x100 else flag and 0x200000.inv()
    }

    private val areas = listOf(
        3222 to 3218 to 0, 3208 to 3220 to 1, 3205 to 3217 to 2, 3253 to 3270 to 0, // Lumbridge, its castle's floors, the cow field
        3212 to 3428 to 0, 3212 to 3473 to 1, 3165 to 3487 to 0, 3082 to 3420 to 0, // Varrock, its palace upstairs, the GE, Barbarian Village
        2965 to 3380 to 0, 2965 to 3343 to 1, 3093 to 3245 to 0, 3108 to 3353 to 0, // Falador, its castle upstairs, Draynor, Draynor Manor
        3293 to 3174 to 0, 3012 to 3215 to 0, 2957 to 3214 to 0, 2809 to 3436 to 0, // Al Kharid, Port Sarim, Rimmington, Catherby
        2725 to 3485 to 0, 2662 to 3305 to 0, 2605 to 3093 to 0, 3493 to 3488 to 0, // Seers', Ardougne, Yanille, Canifis
        2460 to 3420 to 0, 2660 to 3660 to 0, 3100 to 3600 to 0, 3087 to 3228 to 0, // Gnome Stronghold, Rellekka, the Wilderness, Draynor's shore
        3097 to 9880 to 0, 2884 to 9798 to 0, 3168 to 9572 to 0, 3237 to 9866 to 0, // Edgeville, Taverley and Lumbridge Swamp dungeons, Varrock sewers
        1860 to 5243 to 0, 3007 to 9550 to 0, 2845 to 9560 to 0, 2524 to 3317 to 0, // Stronghold of Security, Asgarnian ice dungeon, Karamja volcano, West Ardougne
    ).map { (xy, z) -> Location(xy.first, xy.second, z) }

    private fun describe(p: Path) = "${p.isSuccessful} ${p.isMoveNear} " + p.points.joinToString(" ") { "${it.x},${it.y}" }

    @Test fun smartFindsTheSamePathsAsBefore() {
        val rng = java.util.Random(20261120)
        val legacy = LegacySmartPathfinder()
        val settings = GameWorld.settings!!
        val bfsBefore = settings.smartpathfinder_bfs
        var searches = 0; var succeeded = 0; var near = 0; var points = 0L
        val diffs = ArrayList<String>()
        try {
            for (area in areas) repeat(160) {
                val start = area.transform(rng.nextInt(41) - 20, rng.nextInt(41) - 20, 0)
                val reach = if (rng.nextInt(8) == 0) 34 else 16 // some past the longest path the engine plans (it truncates or gives up)
                val dest = start.transform(rng.nextInt(2 * reach + 1) - reach, rng.nextInt(2 * reach + 1) - reach, 0)
                val moverSize = intArrayOf(1, 1, 1, 1, 1, 2, 3)[rng.nextInt(7)]
                val moveNear = rng.nextInt(4) != 0
                val water = rng.nextInt(10) == 0
                val kind = rng.nextInt(4)
                val sizeXY = 1 + rng.nextInt(3)
                val type = 1 + rng.nextInt(11); val rotation = rng.nextInt(4); val walkFlag = rng.nextInt(16)
                // a real object near the destination: a door, a wall decoration or a big object, with the sizes the engine gives it
                val scenery: Scenery? = if (kind == 3) (0 until 49).asSequence().map { RegionManager.getObject(dest.z, dest.x + it % 7 - 3, dest.y + it / 7 - 3) }.firstOrNull { it != null } else null
                // DUMB and PROJECTILE kept their code: they are held to the flags read the old way
                for (mode in listOf("astar", "bfs", "dumb", "projectile")) {
                    settings.smartpathfinder_bfs = mode == "bfs"
                    val (finder, old) = when (mode) { "dumb" -> Pathfinder.DUMB to Pathfinder.DUMB; "projectile" -> Pathfinder.PROJECTILE to Pathfinder.PROJECTILE; else -> Pathfinder.SMART to legacy }
                    fun search(finder: Pathfinder, flags: ClipMaskSupplier): Path = when {
                        scenery != null -> Pathfinder.find(start, moverSize, scenery, moveNear, finder, flags)
                        kind == 0 -> finder.find(start, moverSize, dest, 0, 0, 0, 0, 0, moveNear, flags)
                        kind == 1 -> finder.find(start, moverSize, dest, sizeXY, sizeXY, 0, 0, 0, moveNear, flags)
                        else -> finder.find(start, moverSize, dest, sizeXY, sizeXY, rotation, type, walkFlag, moveNear, flags)
                    }
                    // the new code first: regions it loads mid-search must not leave it reading a stale flag
                    val now = describe(search(finder, if (water) ClipMaskSupplier(RegionManager::getWaterClipFlag) else ClipMaskSupplier(RegionManager::getClippingFlag)))
                    val before = describe(search(old, if (water) legacyWater else legacyFlags))
                    searches++
                    if (now != before) diffs.add("$start -> $dest size $moverSize kind $kind ${scenery?.let { "scenery ${it.id} type ${it.type} rot ${it.rotation}" } ?: ""} $mode:\n  before $before\n  now    $now")
                    if (before.startsWith("true")) succeeded++
                    if (before.split(' ')[1] == "true") near++
                    points += before.count { it == ',' }
                }
            }
        } finally { settings.smartpathfinder_bfs = bfsBefore }
        println("PathIdentityTest: $searches searches, $succeeded found a path ($near of them move-near), $points points, ${diffs.size} differ")
        Assertions.assertEquals(emptyList<String>(), diffs.take(5), "${diffs.size} of $searches searches differ")
    }
}
