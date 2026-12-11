package platform.rl

import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import kotlin.math.max

/**
 * The one-tile step and terrain view, shared by the seat (Boss) and the Fight Cave (Caves): what a safespot, a flinch
 * or a lure needs to be seen and taken. The tile head (none, then a step to the tile next to the player toward north,
 * north-east, east, south-east, south, south-west, west, north-west: [COMPASS], pvm_survival's step order) walks one
 * tile; it is open toward a tile the step can reach (DumbPathfinder's size-1 checks). The view: for where the player
 * stands and each of those eight tiles, [BITS] bits (the [COLUMNS]): the step there is open (1 where it stands), the foe
 * would melee a player there from where it stands (beside its footprint, Pathfinder.canInteract), its projectile reaches
 * there (CombatSwingHandler.isProjectileClipped), its dumb chase from where it stands toward that tile
 * (DumbPathfinder, as an NPC follows) ends beside it, and the player's attack reaches the foe from there (melee: as the
 * foe's; ranged: 1 to the kit's range tiles off its footprint with the projectile clear). Each is over the world's clip
 * flags, as research/rl/kernel's path::terrain is over its ground's copy of them; no draw, nothing changed.
 */
object Terrain {
    val COMPASS = listOf(0 to 1, 1 to 1, 1 to 0, 1 to -1, 0 to -1, -1 to -1, -1 to 0, -1 to 1)
    val TILES = listOf("here", "n", "ne", "e", "se", "s", "sw", "w", "nw")
    val BITS = listOf("open", "foe_melee", "foe_sight", "foe_walks", "reach")
    val COLUMNS = TILES.flatMap { t -> BITS.map { "${t}_$it" } }
    /** The tile head's options: none, then a step toward each of [COMPASS]. */
    const val HEAD = 9
    const val DOC = "the player's tile, then the eight a step away (north, north-east, east, south-east, south, south-west, west, " +
        "north-west), five bits each: the step there is open (1 where it stands), the foe (the boss; in the Fight Cave the monster the " +
        "player attacks, else the nearest) would melee a player there from where it stands, its projectile reaches there, its dumb " +
        "chase from where it stands toward that tile ends beside it (it gets there: 0 is a safespot from its melee), the player's " +
        "attack reaches it from there (melee: as the foe's; ranged: within the kit's range, the projectile clear); zeros past the open " +
        "bits with no foe standing"

    private const val N = 0x12c0120; private const val E = 0x12c0180; private const val S = 0x12c0102; private const val W = 0x12c0108
    private const val NE = 0x12c01e0; private const val SE = 0x12c0183; private const val SW = 0x12c010e; private const val NW = 0x12c0138

    private fun c(z: Int, x: Int, y: Int) = RegionManager.getClippingFlag(z, x, y)

    /** Whether a one-tile step from [at] by ([dx], [dy]) is open (DumbPathfinder's size-1 checks). */
    fun open(at: Location, dx: Int, dy: Int): Boolean {
        val z = at.z; val x = at.x; val y = at.y
        return when (dx to dy) {
            0 to 1 -> c(z, x, y + 1) and N == 0
            1 to 1 -> c(z, x + 1, y) and E == 0 && c(z, x, y + 1) and N == 0 && c(z, x + 1, y + 1) and NE == 0
            1 to 0 -> c(z, x + 1, y) and E == 0
            1 to -1 -> c(z, x + 1, y) and E == 0 && c(z, x, y - 1) and S == 0 && c(z, x + 1, y - 1) and SE == 0
            0 to -1 -> c(z, x, y - 1) and S == 0
            -1 to -1 -> c(z, x - 1, y) and W == 0 && c(z, x, y - 1) and S == 0 && c(z, x - 1, y - 1) and SW == 0
            -1 to 0 -> c(z, x - 1, y) and W == 0
            -1 to 1 -> c(z, x - 1, y) and W == 0 && c(z, x, y + 1) and N == 0 && c(z, x - 1, y + 1) and NW == 0
            else -> false
        }
    }

    /** The tile head's option [k] (1-8) from [at]: the tile a step that way when the step is open, else null. */
    fun tile(at: Location, k: Int): Location? {
        if (k !in 1..8) return null
        val (dx, dy) = COMPASS[k - 1]
        return if (open(at, dx, dy)) at.transform(dx, dy, 0) else null
    }

    /** The tile head's masks (none open; each step open when [on] and alive). */
    fun masks(at: Location, on: Boolean): List<Int> = listOf(1) + COMPASS.map { (dx, dy) -> if (on && open(at, dx, dy)) 1 else 0 }

    /** Tile ([tx], [ty]) is next to the footprint of [s] at ([fx], [fy]) on a side (not a corner, not under it). */
    private fun beside(tx: Int, ty: Int, fx: Int, fy: Int, s: Int): Boolean {
        val inX = tx >= fx && tx < fx + s; val inY = ty >= fy && ty < fy + s
        return (inX && (ty == fy - 1 || ty == fy + s)) || (inY && (tx == fx - 1 || tx == fx + s))
    }

    private fun off(t: Location, f: Location, s: Int) = max(max(0, max(f.x - t.x, t.x - (f.x + s - 1))), max(0, max(f.y - t.y, t.y - (f.y + s - 1))))

    /** Any tile of the one footprint to any of the other with the projectile's way open (isProjectileClipped, not close). */
    private fun sight(a: Location, sa: Int, b: Location, sb: Int): Boolean {
        for (x1 in 0 until sa) for (y1 in 0 until sa) for (x2 in 0 until sb) for (y2 in 0 until sb)
            if (Pathfinder.PROJECTILE.find(a.transform(x1, y1, 0), 1, b.transform(x2, y2, 0), 1, 1, 0, 0, 0, false, RegionManager::getClippingFlag).isSuccessful) return true
        return false
    }

    /** The view ([COLUMNS]) for a player at [me] against [foe] (its south-west tile and size; null: none standing), the
     *  player's attack reaching [range] tiles (0: melee). */
    fun view(me: Location, foe: Pair<Location, Int>?, range: Int): List<Double> {
        val out = ArrayList<Double>(COLUMNS.size)
        fun b(v: Boolean) = if (v) 1.0 else 0.0
        for (k in 0..8) {
            val t = if (k == 0) me else me.transform(COMPASS[k - 1].first, COMPASS[k - 1].second, 0)
            out.add(b(k == 0 || open(me, COMPASS[k - 1].first, COMPASS[k - 1].second)))
            if (foe == null) { repeat(4) { out.add(0.0) }; continue }
            val (f, s) = foe
            val melee = beside(t.x, t.y, f.x, f.y, s) && Pathfinder.canInteract(t.x, t.y, 1, f.x, f.y, s, s, 0, t.z, RegionManager::getClippingFlag)
            out.add(b(melee))
            out.add(b(sight(f, s, t, 1)))
            val end = Pathfinder.DUMB.find(f, s, t, 1, 1, 0, 0, 0, true, RegionManager::getClippingFlag).points.lastOrNull()
            out.add(b(beside(t.x, t.y, end?.x ?: f.x, end?.y ?: f.y, s)))
            out.add(b(if (range == 0) melee else off(t, f, s) in 1..range && sight(t, 1, f, s)))
        }
        return out
    }
}
