package core.game.interaction

import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.ClipMaskSupplier
import core.game.world.map.path.Path
import core.game.world.map.path.SmartPathfinder
import core.game.world.update.RenderPass
import java.util.IdentityHashMap

/**
 * academy: a tick's walks found on all cores. A player's walk (a MovementPulse to a tile) asks the pathfinder for its
 * path in the tick's pulses, one walk after another on the game thread: at 3,000 people that was over half the tick
 * outside the render. Before the pulses run, [prefetch] finds, on the render's threads, the path each queued walk's
 * update is about to ask for, and the one a pulse that searched towards its entity last tick (a fighter closing on its
 * target) is likely to ask for again; each update then [take]s its path instead of searching, but only where the search
 * would read exactly what was read here: the same start, size and end (and the entity's size there), and the regions
 * under the tiles the search read unchanged since ([RegionManager.clipEpoch]: no flag set or cleared, no region loaded
 * or dropped). Anything else searches as before.
 * The search itself draws no random numbers and writes nothing but its own pathfinder's arrays, and a thread's read of
 * the map that would change it (loading a region) drops that walk from the prefetch, so a path taken is the path the
 * game thread would have found at that moment: the tick's outcome is the single-threaded one.
 * Off below [MIN] walks and in a lockstep world (whose few walks gain nothing).
 */
object PathPrefetch {
    /** Tests: off, or on even for a few walks. */
    @JvmStatic var mode = Mode.AUTO
    enum class Mode { AUTO, OFF, ALWAYS }

    /** Fewer walks than this are found on the game thread, as they come. */
    private const val MIN = 16

    /** A path found for a walk's next search: from [start] for a mover of [size] to [end] (up to an entity [around]
     *  tiles a side standing there, when not 0), reading the tiles in [read] (x0, y0, x1, y1) when their regions' change
     *  count was [epoch]. */
    private class Found(val start: Location, val size: Int, val end: Location, val around: Int = 0, val person: Boolean = false) {
        var path: Path? = null
        var read = IntArray(4)
        var epoch = 0L
    }

    private val ready = IdentityHashMap<MovementPulse, Found>()

    /** Tests: each path taken is also searched for as before, and a difference counted in [counts]. */
    @JvmStatic var verify = false

    /** Tests: the paths taken, refused and (with [verify]) found different since the last call. */
    private var taken = 0
    private var refused = 0
    private var differed = 0
    fun counts(): Triple<Int, Int, Int> = Triple(taken, refused, differed).also { taken = 0; refused = 0; differed = 0 }

    private val finders = ThreadLocal.withInitial { SmartPathfinder() }
    /** A person's walks search as Pathfinder.WALK does: across the scene, breadth-first. */
    private val walkFinders = ThreadLocal.withInitial { SmartPathfinder(core.game.world.map.path.Pathfinder.SCENE_REACH, true) }

    /** Before the tick's pulses run (PulseRunner.updateAll): the paths [pulses]' walks are about to ask for. */
    @JvmStatic fun prefetch(pulses: Collection<Pulse>) {
        ready.clear()
        if (mode == Mode.OFF || (mode == Mode.AUTO && platform.rl.Lockstep.on)) return
        val walks = ArrayList<Found>()
        val owners = ArrayList<MovementPulse>()
        for (q in pulses) {
            // a fight's own walk is its pulse's, not queued: a fighter closing on a target that moves searches every tick,
            // a third of the pulses' time at 5,000 characters with 800 bossing (WorldScaleBenchTest)
            val p = (q as? MovementPulse) ?: (q as? core.game.node.entity.combat.CombatPulse)?.followPulse() ?: continue
            val mover = p.getMover()
            val end = p.prefetchEnd()
            // copies: a Location can change in place
            val to: core.game.node.Node = end ?: p.prefetchFollow() ?: continue
            val person = p.searcher() === core.game.world.map.path.Pathfinder.WALK
            walks += if (to is Location) Found(Location.create(mover.location), mover.size(), Location.create(to), person = person) else Found(Location.create(mover.location), mover.size(), Location.create(to.location), to.size(), person)
            owners += p
        }
        if (walks.size < (if (mode == Mode.ALWAYS) 1 else MIN)) return
        try {
            RenderPass.forEach(walks.size, 1) { i -> find(walks[i]) }
        } catch (t: Throwable) { // the walks search as they come
            core.api.log(PathPrefetch::class.java, core.tools.Log.ERR, "Path prefetch failed: $t")
            return
        }
        for (i in walks.indices) {
            val f = walks[i]
            if (f.path == null) continue
            f.epoch = RegionManager.clipEpoch(f.read[0], f.read[1], f.read[2], f.read[3]) // on the game thread, as the map stood for the search
            ready[owners[i]] = f
        }
    }

    /** After the pulses ran: nothing kept for the next tick. */
    @JvmStatic fun clear() = ready.clear()

    /** The path [pulse]'s search from its mover's tile to [end] would find now, if one was found for it; else null. */
    @JvmStatic fun take(pulse: MovementPulse, end: Location): Path? = take(pulse, end, end, 0)

    /** The path [pulse]'s search from its mover's tile up to [to] would find now, if one was found for it; else null. */
    @JvmStatic fun take(pulse: MovementPulse, to: core.game.node.entity.Entity): Path? = take(pulse, to, to.location, to.size())?.also { takenToEntities++ }

    private fun take(pulse: MovementPulse, to: core.game.node.Node, end: Location, around: Int): Path? {
        val f = ready.remove(pulse) ?: return null
        val ok = f.epoch == RegionManager.clipEpoch(f.read[0], f.read[1], f.read[2], f.read[3]) && f.end == end && f.around == around && f.start == pulse.getMover().location && f.size == pulse.getMover().size()
        if (!ok) { refused++; return null }
        taken++
        if (verify) {
            val now = core.game.world.map.path.Pathfinder.find(pulse.getMover(), to, true, pulse.searcher())
            if (!same(now, f.path!!)) differed++
        }
        return f.path
    }

    /** Tests: the paths taken up to entities (a fighter's to its target) so far. */
    @JvmStatic var takenToEntities = 0

    private fun same(a: Path, b: Path) = a.isSuccessful == b.isSuccessful && a.isMoveNear == b.isMoveNear &&
        a.points.map { it.x to it.y } == b.points.map { it.x to it.y }

    /** [f]'s search, as Pathfinder.find runs a player's (SMART, near, the map's flags), with this thread's own
     *  pathfinder and the map read without changing it: its path and the tiles it read, or no path where it would have
     *  had to change the map. */
    private fun find(f: Found) {
        val peek = Peek()
        val path = (if (f.person) walkFinders else finders).get().find(f.start, f.size, f.end, f.around, f.around, 0, 0, 0, true, peek) // as Pathfinder.find: a tile, or up to an entity
        if (peek.unready) return
        f.path = path
        f.read = if (peek.x0 > peek.x1) intArrayOf(f.start.x, f.start.y, f.start.x, f.start.y) else intArrayOf(peek.x0, peek.y0, peek.x1, peek.y1)
    }

    /** The map's flags, read without changing it; the bounds of the tiles read. */
    private class Peek : ClipMaskSupplier {
        var unready = false
        var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = Int.MIN_VALUE; var y1 = Int.MIN_VALUE
        override fun getClippingFlag(z: Int, x: Int, y: Int): Int {
            if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
            val flag = RegionManager.peekClippingFlag(z, x, y)
            if (flag != RegionManager.UNREADY) return flag
            unready = true
            return -1
        }
    }
}
