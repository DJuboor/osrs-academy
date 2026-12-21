package platform.agent.nav

/** A plan's legs: walk a run of tiles, or take one crossing. */
sealed class Leg {
    class Walk(val tiles: IntArray) : Leg() {
        override fun toString() = "walk ${tiles.size - 1} tiles to ${keyX(tiles.last())},${keyY(tiles.last())},${keyZ(tiles.last())}"
    }
    class Cross(val edge: Edge) : Leg() {
        override fun toString() = edge.toString()
    }
}

/**
 * A planner answer. With a route: [legs] and [cost] (tiles walked plus crossing costs). Without: [reason] says why;
 * [blockers] are the requirements unmet on the best route that ignores them (TSPS's diagnostic), [avoided] the failed
 * crossings that route needs, [locked] the crossings with their own scripts on it (often a quest or key lock).
 */
class Plan(
    val legs: List<Leg>?, val cost: Int, val expansions: Int, val millis: Long,
    val reason: String? = null, val blockers: List<String> = emptyList(), val avoided: List<String> = emptyList(), val locked: List<String> = emptyList()
) {
    val found get() = legs != null
    override fun toString() = if (legs != null) "cost $cost, ${legs.size} legs, $expansions expansions, $millis ms" else "no route ($reason), $expansions expansions, $millis ms"
}

// the tile cap bounds the work; the clock is a safety net (at 600 ms a busy server turned long trips into false no_routes)
class Caps(val expansions: Int = 400_000, val millis: Long = 3_000, val excludeWilderness: Boolean = false)

/** Tile-level A* over the collision copy plus the transport edges; touches no engine state, so it runs off the game thread. */
class Planner(val map: Collision, val graph: TransportGraph) {

    private class Search(val found: Int, val g: HashMap<Int, Int>, val parent: HashMap<Int, Int>, val via: HashMap<Int, Edge>, val expansions: Int, val capped: Boolean)

    private fun fold(y: Int) = if (y >= UNDERGROUND) y - UNDERGROUND else y

    /** [free]: the [Danger.zone]s the trip starts or ends in, where a crossing into them costs what it costs; any other trip pays [Danger.ZONE_COST] to go into one. */
    /** [teleports]: edges from [from] only, a trip's possible first leg. */
    private fun search(from: Int, goal: (Int) -> Boolean, h: (Int) -> Int, view: PlayerView, avoid: Set<String>, caps: Caps, free: Int = -1, costs: (Map<Int, Int>) -> Unit = {}, teleports: List<Edge> = emptyList()): Search {
        val g = HashMap<Int, Int>()
        costs(g)
        val parent = HashMap<Int, Int>()
        val via = HashMap<Int, Edge>()
        val closed = HashSet<Int>()
        val open = LongHeap()
        // in a stepped world (Nav.stepped) only the tile cap bounds a search: the clock would make a route depend on the machine
        var deadline = if (Nav.stepped) Long.MAX_VALUE else System.currentTimeMillis() + caps.millis
        // a planner thread steps aside while the tick's work is on every core (RenderPass.waitOut), its clock stopped meanwhile
        val yields = !Nav.stepped && Thread.currentThread().name == Nav.THREAD
        g[from] = 0
        open.push(h(from), from)
        var expansions = 0
        fun relax(cur: Int, next: Int, cost: Int, e: Edge?) {
            if (next in closed) return
            if (caps.excludeWilderness && Danger.zone(keyX(next), keyY(next)) == Danger.WILDERNESS) return
            val t = g[cur]!! + cost
            val known = g[next]
            if (known != null && t >= known) return
            g[next] = t
            parent[next] = cur
            if (e != null) via[next] = e else via.remove(next)
            open.push(t + h(next), next)
        }
        while (open.size > 0) {
            if ((expansions and 1023) == 0 && yields) deadline += core.game.world.update.RenderPass.waitOut()
            if (expansions >= caps.expansions || (expansions and 1023) == 0 && System.currentTimeMillis() > deadline) return Search(-1, g, parent, via, expansions, true)
            val cur = open.pop()
            if (!closed.add(cur)) continue
            expansions++
            if (goal(cur)) return Search(cur, g, parent, via, expansions, false)
            val x = keyX(cur)
            val y = keyY(cur)
            val z = keyZ(cur)
            // on ice a step is a whole slide, to where the content stops it: a plan that turned on a tile the slide runs
            // past sent the walker on past it and back (the Land of Snow's first cavern)
            if (cur in view.ice) for (dx in -1..1) for (dy in -1..1) {
                if (dx == 0 && dy == 0) continue
                val end = view.slideTo!!(x, y, z, dx, dy)
                if (end != cur && (end in view.slides || end in view.ice)) relax(cur, end, maxOf(Math.abs(keyX(end) - x), Math.abs(keyY(end) - y)), null)
            } else for (dx in -1..1) for (dy in -1..1) {
                // a never-walked tile that is this player's own safe floor: stepped onto straight, never diagonally (the
                // engine's walk would cut the corner over a trap), except along ice, where a step is a slide in its
                // direction and the answer's lines run diagonally too
                if ((dx != 0 || dy != 0) && (map.canStep(x, y, z, dx, dy) || (dx == 0 || dy == 0) && tileKey(x + dx, y + dy, z) in view.floor ||
                        cur in view.slides && tileKey(x + dx, y + dy, z) in view.slides)) relax(cur, tileKey(x + dx, y + dy, z), Danger.step(x + dx, y + dy, z, view) + into(x, y, x + dx, y + dy, free), null)
            }
            for (e in if (cur == from) graph.from(cur) + teleports else graph.from(cur)) {
                if (!e.usable(view) || e.crossing in avoid) continue
                // a lever, ladder or cave mouth (or a walk) into the Wilderness or the Underground Pass is no short cut
                // between two places outside it: taken only when nothing else leads there
                relax(cur, e.to, e.cost + into(x, y, keyX(e.to), keyY(e.to), free), e)
            }
        }
        return Search(-1, g, parent, via, expansions, false)
    }

    /** What a step or crossing from x,y into x2,y2 adds for going into a [Danger.zone] the trip neither starts nor ends in:
     *  on foot too, or the Wilderness Ditch (whose far side is short of the zone) let a walk north in for nothing. */
    private fun into(x: Int, y: Int, x2: Int, y2: Int, free: Int): Int {
        val zone = Danger.zone(x2, y2)
        return if (zone != 0 && zone and free == 0 && Danger.zone(x, y) != zone) Danger.ZONE_COST else 0
    }

    private fun legs(s: Search): List<Leg> {
        val path = ArrayList<Int>()
        var at: Int? = s.found
        while (at != null) { path.add(at); at = s.parent[at] }
        path.reverse()
        val legs = ArrayList<Leg>()
        val walk = ArrayList<Int>()
        walk.add(path[0])
        for (i in 1 until path.size) {
            val e = s.via[path[i]]
            if (e == null) { walk.add(path[i]); continue }
            if (walk.size > 1) legs.add(Leg.Walk(walk.toIntArray()))
            legs.add(Leg.Cross(e))
            walk.clear()
            walk.add(path[i])
        }
        if (walk.size > 1) legs.add(Leg.Walk(walk.toIntArray()))
        return legs
    }

    /** To within [reach] tiles of [to] on its plane, or to any of [targets] when given. */
    fun plan(from: Int, to: Int, reach: Int, view: PlayerView, avoid: Set<String> = emptySet(), caps: Caps = Caps(), targets: Set<Int>? = null,
             previewStarts: List<Teleport>? = null): Plan {
        val start = System.currentTimeMillis()
        val tx = keyX(to)
        val ty = fold(keyY(to))
        val tz = keyZ(to)
        val goal: (Int) -> Boolean = if (targets != null) { k -> k in targets } else { k -> keyZ(k) == tz && maxOf(Math.abs(keyX(k) - tx), Math.abs(keyY(k) - keyY(to))) <= reach &&
            // next to it means reaching it: not across a wall (a counter, a fence, the wall of the room it is in)
            (reach != 1 || map.reaches(keyX(k), keyY(k), tx, keyY(to), tz)) }
        val spread = targets?.maxOfOrNull { maxOf(Math.abs(keyX(it) - tx), Math.abs(fold(keyY(it)) - ty)) } ?: reach
        val line: (Int) -> Int = { k -> maxOf(0, maxOf(Math.abs(keyX(k) - tx), Math.abs(fold(keyY(k)) - ty)) - spread) }
        val aim = aims(to)
        val h: (Int) -> Int = if (aim == null) line else { k ->
            aim.within[k]?.let { maxOf(0, it - spread) } ?: if (offMap(keyY(k))) line(k)
                else aim.doors.minOf { (a, c) -> maxOf(Math.abs(keyX(k) - keyX(a)), Math.abs(fold(keyY(k)) - keyY(a))) + maxOf(0, c - spread) } }
        val free = Danger.zone(keyX(from), keyY(from)) or Danger.zone(tx, keyY(to))
        val s = search(from, goal, h, view, avoid, caps, free, teleports = teleports(from, previewStarts ?: view.teleports, avoid))
        if (s.found >= 0) return Plan(legs(s), s.g[s.found]!!, s.expansions, System.currentTimeMillis() - start)
        // a long way on foot ran the search out of tiles (Varrock to Eagles' Peak): once more leaning on the heuristic, which
        // finds a route a little longer than the best in far fewer tiles, before naming what some other route needs
        // A player preview must never fall back to the diagnostic search that ignores requirements.
        if (previewStarts != null) return Plan(null, 0, s.expansions, System.currentTimeMillis() - start, if (s.capped) "search limit" else "no path")
        val leaning = if (s.capped) search(from, goal, { k -> 3 * h(k) }, view, avoid, caps, free, teleports = teleports(from, previewStarts ?: view.teleports, avoid)) else null
        if (leaning != null && leaning.found >= 0) return Plan(legs(leaning), leaning.g[leaning.found]!!, s.expansions + leaning.expansions, System.currentTimeMillis() - start)
        if (targets == null && reach == 0 && !map.walkable(tx, keyY(to), tz)) {
            return Plan(null, 0, s.expansions, System.currentTimeMillis() - start, "$tx,${keyY(to)},$tz is not a walkable tile (water, a wall, inside an object or no floor)")
        }
        // a target nothing leads into: said at once and by name. The whole walkable world is over a million tiles, so
        // the search for such a target only ever ended at its cap, which read as a route too long to find
        if (targets == null) enclosed(tx, keyY(to), tz, reach)?.let { return Plan(null, 0, s.expansions, System.currentTimeMillis() - start, it) }
        // TSPS's diagnostic: the best route with every requirement met and nothing avoided names what blocks this one
        val open = search(from, goal, h, PlayerView.EVERYTHING, emptySet(), caps, free)
        if (open.found < 0) {
            val why = if (s.capped || open.capped) "the search hit its cap (${caps.expansions} tiles or ${caps.millis} ms) before reaching $tx,${keyY(to)},$tz"
                // nothing leads out of where the traveller stands (the past the enchanted key took them to, a cutscene's room)
                else pocket(keyX(from), keyY(from), keyZ(from), 0, out = true)?.let { area -> "you are in ${span(area)} that no door, stairs or known transport leads out of: " +
                    "the way out is the content's own (the way you came in, an item's option, a dialogue), so take that first" }
                ?: "no way there over the walkable map, doors and known transports"
            return Plan(null, 0, s.expansions + open.expansions, System.currentTimeMillis() - start, why)
        }
        val crossings = legs(open).filterIsInstance<Leg.Cross>().map { it.edge }
        val blockers = crossings.flatMap { e -> e.reqs.filter { !it.met(view) }.map { it.text } }.distinct()
        val avoided = crossings.filter { it.crossing in avoid }.map { it.toString() }.distinct()
        val locked = crossings.filter { it.scripted && (it.crossing in avoid) }.map { it.toString() }.distinct()
        // every crossing of that route is one this player may take: the player's own search only ran out of tiles first
        // (an unlit player's dark steps cost more, so it spreads wider: Juna's cave from the swamp)
        if (s.capped && blockers.isEmpty() && avoided.isEmpty()) return Plan(legs(open), open.g[open.found]!!, s.expansions + open.expansions, System.currentTimeMillis() - start)
        val why = buildList {
            if (blockers.isNotEmpty()) add((if (s.capped) "no way of yours found within the search's cap (travel to a place on the way first); the way found " else "") + "needs ${blockers.joinToString(", ")}")
            if (avoided.isNotEmpty()) add("the only way is through a crossing that failed recently: ${avoided.joinToString("; ")}")
            if (locked.isNotEmpty()) add("its handler is the content's own (often a quest or key lock), so retrying will not open it")
        }.joinToString("; ")
        return Plan(null, 0, s.expansions + open.expansions, System.currentTimeMillis() - start, why, blockers, avoided, locked)
    }

    /** Crossings by the tile they land on: the ways into a place, for [aims]. */
    private val into: Map<Int, List<Edge>> by lazy { graph.edges.groupBy { it.to } }

    private fun offMap(y: Int) = y in OFF_MAP until UNDERGROUND

    /** A target's [aims]: the walk and crossings back from it over its own place ([within], tile to cost), and the tiles
     *  on the map (x and folded y) its ways in start from, each with what is left from there ([doors]). */
    private class Aim(val within: Map<Int, Int>, val doors: List<Pair<Int, Int>>)

    /**
     * The search's estimate for a target off the map (y [OFF_MAP] up to the dungeons: the God Wars Dungeon, the
     * Corporeal Beast's cave, the King Black Dragon's and the Dagannoth Kings' lairs), walked back from [to] over its
     * floor and the crossings between its parts. Such a place lies nowhere near its way in, nor its parts near each other
     * (the Waterbirth dungeon's levels and the Kings' lair), and a straight line to it drew the search across the map, away
     * from the way in, until it ran out of tiles (Lumbridge to the Corporeal Beast's lair, to the God Wars Dungeon). Null
     * for a target on the map, or one whose way in is not found.
     */
    private fun aims(to: Int): Aim? {
        if (!offMap(keyY(to))) return null
        val within = HashMap<Int, Int>()
        val doors = HashMap<Int, Int>()
        val open = java.util.PriorityQueue<Long>()
        fun push(k: Int, d: Int) { if (d < (within[k] ?: Int.MAX_VALUE)) { within[k] = d; open.add((d.toLong() shl 32) or k.toLong()) } }
        push(to, 0)
        while (open.isNotEmpty() && within.size < AIM_MAX) {
            val top = open.poll()
            val d = (top ushr 32).toInt()
            val k = top.toInt()
            if (d > within[k]!!) continue
            val x = keyX(k); val y = keyY(k); val z = keyZ(k)
            // the tiles a step leads here from
            for (dx in -1..1) for (dy in -1..1) if ((dx != 0 || dy != 0) && map.canStep(x + dx, y + dy, z, -dx, -dy)) push(tileKey(x + dx, y + dy, z), d + 1)
            for (e in into[k].orEmpty()) {
                if (offMap(keyY(e.from))) push(e.from, d + e.cost)
                else tileKey(keyX(e.from), fold(keyY(e.from)), 0).let { f -> if (d + e.cost < (doors[f] ?: Int.MAX_VALUE)) doors[f] = d + e.cost }
            }
        }
        return if (doors.isEmpty()) null else Aim(within, doors.toList())
    }

    /** The player's teleports as crossings from [from]: a teleport starts anywhere, so only a trip's first leg needs one. */
    private fun teleports(from: Int, starts: List<Teleport>, avoid: Set<String>): List<Edge> = starts.filter { it.piece == null || Teleports.HOUSE !in avoid }.map { t ->
        Edge(EdgeKind.TELEPORT, from, t.to.key(), t.cost, Click(false, t.piece?.ids?.first() ?: -1, keyX(from), keyY(from), keyZ(from), t.piece?.option ?: "teleport"),
            t.name, ticks = 30, press = t.piece?.press, pick = t.piece?.pick, teleport = t)
    }

    /**
     * The walkable tiles joined to (x,y,z) when that floor is closed off: up to [ENCLOSED_MAX] of them, with no crossing
     * landing among them from outside ([out]: with every crossing from them followed, still no more). Null when the
     * area is open or has such a crossing.
     */
    private fun pocket(x: Int, y: Int, z: Int, reach: Int, out: Boolean = false): Set<Int>? {
        val area = HashSet<Int>()
        val queue = ArrayDeque<Int>()
        for (dx in -reach..reach) for (dy in -reach..reach) if (map.walkable(x + dx, y + dy, z) && (reach != 1 || map.reaches(x + dx, y + dy, x, y, z))) { val k = tileKey(x + dx, y + dy, z); if (area.add(k)) queue.add(k) }
        if (area.isEmpty()) return null
        while (queue.isNotEmpty()) {
            if (area.size > ENCLOSED_MAX) return null
            val k = queue.removeFirst()
            for (dx in -1..1) for (dy in -1..1) if ((dx != 0 || dy != 0) && map.canStep(keyX(k), keyY(k), keyZ(k), dx, dy)) { val n = tileKey(keyX(k) + dx, keyY(k) + dy, keyZ(k)); if (area.add(n)) queue.add(n) }
            // the way out goes on through every crossing (the doors of the place's own rooms): closed off when all of it stays small
            if (out) for (e in graph.from(k)) if (area.add(e.to)) queue.add(e.to)
        }
        if (!out && graph.edges.any { it.to in area && it.from !in area }) return null
        return area
    }

    private fun span(area: Set<Int>) = "a closed-off area of ${area.size} tiles (x ${area.minOf { keyX(it) }}-${area.maxOf { keyX(it) }}, y ${area.minOf { keyY(it) }}-${area.maxOf { keyY(it) }})"

    /** Why nothing reaches (x,y,z), when the floor around it is closed off (see [pocket]); null when it is not. */
    fun enclosed(x: Int, y: Int, z: Int, reach: Int): String? = pocket(x, y, z, reach)?.let { area ->
        "$x,$y,$z is in ${span(area)} that no door, stairs or known transport leads into: " +
            "the way in is the content's own (a quest's entrance, an item used on an object, a cutscene), so do that step first" }

    /**
     * Where to stand for something on floor nobody walks onto: a shopkeeper's or barman's strip behind a counter
     * (at most [COUNTER_MAX] tiles, closed off). The tile outside it within two of (x,y,z), across the counter (an
     * object's tile) before any other; null when (x,y,z) is not in such a strip.
     */
    fun acrossCounter(x: Int, y: Int, z: Int): Int? {
        val area = pocket(x, y, z, 0)?.takeIf { it.size <= COUNTER_MAX } ?: return null
        var best: Int? = null
        var bestScore = Int.MAX_VALUE
        for (dx in -2..2) for (dy in -2..2) {
            val k = tileKey(x + dx, y + dy, z)
            if (k in area || !map.walkable(x + dx, y + dy, z)) continue
            // two tiles off in a line with an object's tile between: the far side of the counter
            val counter = (dx % 2 == 0 && dy % 2 == 0) && map.at(x + dx / 2, y + dy / 2, z) and Collision.OBJECT != 0
            val score = (if (counter) 0 else 100) + dx * dx + dy * dy
            if (score < bestScore) { bestScore = score; best = k }
        }
        return best
    }

    /** Walk cost from [from] to each goal tile (-1 when not reached within the cap), for ranking search hits. */
    fun walkCosts(from: Int, goals: List<Int>, view: PlayerView, caps: Caps = Caps(80_000, 300), reach: Int = 2): IntArray {
        // a goal counts as reached from any tile within [reach] of it on its floor: hits are objects and NPCs, whose
        // own tile is often solid (a bank booth), and they are used from beside them
        val out = IntArray(goals.size) { -1 }
        val left = goals.indices.toMutableSet()
        var g: Map<Int, Int> = emptyMap()
        val s = search(from, { k ->
            val it = left.iterator()
            while (it.hasNext()) {
                val i = it.next()
                val goal = goals[i]
                if (keyZ(k) == keyZ(goal) && maxOf(kotlin.math.abs(keyX(k) - keyX(goal)), kotlin.math.abs(keyY(k) - keyY(goal))) <= reach) {
                    out[i] = g[k] ?: 0
                    it.remove()
                }
            }
            left.isEmpty()
        }, { 0 }, view, emptySet(), caps, costs = { g = it })
        // out of budget before reaching them says nothing about whether they can be reached
        if (s.capped) for (i in left) out[i] = NOT_SEARCHED
        return out
    }

    companion object {
        const val UNDERGROUND = 6400
        const val ENCLOSED_MAX = 8000
        const val COUNTER_MAX = 40
        /** Where the map's surface ends: from here to [UNDERGROUND], places reached only by a crossing ([aims]). */
        const val OFF_MAP = 4000
        /** The most tiles [aims] walks back over looking for a place's ways in. */
        const val AIM_MAX = 60_000
        /** walkCosts: the search ran out of budget before getting here (-1 means it looked everywhere and there is no way). */
        const val NOT_SEARCHED = -2
    }
}

/** A binary min-heap of (score, tile) packed in longs. */
private class LongHeap {
    private var a = LongArray(1024)
    var size = 0
        private set

    fun push(score: Int, key: Int) {
        if (size == a.size) a = a.copyOf(size * 2)
        val v = (score.toLong() shl 32) or (key.toLong() and 0xffffffffL)
        var i = size++
        while (i > 0) {
            val up = (i - 1) shr 1
            if (a[up] <= v) break
            a[i] = a[up]
            i = up
        }
        a[i] = v
    }

    fun pop(): Int {
        val top = a[0]
        val last = a[--size]
        var i = 0
        while (true) {
            var c = i * 2 + 1
            if (c >= size) break
            if (c + 1 < size && a[c + 1] < a[c]) c++
            if (a[c] >= last) break
            a[i] = a[c]
            i = c
        }
        a[i] = last
        return top.toInt()
    }
}
