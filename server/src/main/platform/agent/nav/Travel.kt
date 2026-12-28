package platform.agent.nav

import content.quest.monkeymadness.JailCorridorArea
import content.quest.monkeymadness.MonkeyMadness
import content.quest.monkeymadness.MonkeyMadnessListeners
import content.quest.undergroundpass.UndergroundPassListeners
import content.quest.undergroundpass.UndergroundPassWallTraps
import core.api.StartupListener
import core.api.TickListener
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

/** One leg of a trip as the result reports it. */
data class LegReport(val leg: String, val result: String, val reason: String? = null)

/**
 * What [Nav.travel] answers, in LostCity's terms. [result] is arrived, no_route, blocked, in_danger, interrupted (a quest door started a dialogue or fight), stuck or
 * in_progress (the budget ran out on the way; call again to resume). [hitsTaken] counts the ticks the player lost
 * hitpoints on the way. [ahead] is the plan's legs not yet finished when the trip stopped, the current one first.
 */
data class TravelResult(
    val result: String, val reason: String?, val legs: List<LegReport>, val walkedTiles: Int, val hitsTaken: Int,
    val at: Location, val ticks: Int, val hitpoints: Int, val maxHitpoints: Int, val ahead: List<String> = emptyList()
)

/**
 * The world planner's API for the MCP layer. [init] copies the map and builds the transport graph (at startup, or
 * from a test before ticking); plans run on one planner thread; [travel] walks a plan with the player's own client
 * packets, advanced once a tick by [NavTicker].
 */
object Nav {
    const val AVOID_TICKS = 300
    /** Ticks into a crossing its option menu may take to show the option the trip picks, before the choice is handed back. */
    const val PICK_WAIT = 8
    /** Ticks a running action may hold the player in place before a trip walks on regardless. */
    const val STALLED = 8
    /** Ticks a trip waits for the Ape Atoll jail guards to clear its way before handing back. */
    const val GUARD_WAIT = 100
    /** The columns of Nora T. Hagg's garden path (Witch's House). */
    val NORA_PATH = 2904..2930
    private const val WALK_SPAN = 14

    @Volatile var map: Collision? = null; private set
    @Volatile var graph: TransportGraph? = null; private set
    @Volatile var planner: Planner? = null; private set
    var buildMillis = 0L; private set
    var released = 0; private set
    var preloaded = 0; private set

    // several searches at once: one thread queued every agent's plans behind each other, and a trip that ran out of
    // budget left its plan in the queue, so with many agents travelling the queue outran the budget and nobody moved.
    // A search only reads the map and the graph. Half the cores at most: four searching on a world's four cores (100
    // players' AIs travelling) took them all, and the tick, which waits on its own work spread over every core, ran
    // two to four times its length. They step aside while the tick's work is on every core (RenderPass.waitOut), so a
    // larger host's cores take up to eight
    val PLANNERS = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 8)
    /** The planner threads' name: a search on one waits out the tick's work on every core (Planner). */
    const val THREAD = "nav-planner"
    /** Searches waiting for a planner thread at most: one more is refused at once ([Busy]), never queued. A search that
     *  runs to its caps takes seconds, and with no bound 400 players' AIs on a 4-core world queue thousands of them, each
     *  holding its player's view, until the heap is full; a route that far back is hours from starting. */
    val QUEUED = PLANNERS * 8
    internal val pool = java.util.concurrent.ThreadPoolExecutor(PLANNERS, PLANNERS, 0L, java.util.concurrent.TimeUnit.MILLISECONDS,
        java.util.concurrent.ArrayBlockingQueue(QUEUED)) { r -> Thread(r, THREAD).apply { isDaemon = true } }
    /** A search refused because [QUEUED] wait already. */
    class Busy : IllegalStateException("the route planner is busy with other players' routes; try again in a few seconds")
    /** [search] on a planner thread (where the world is [stepped], here and now), or failed with [Busy] at once. */
    private fun <T> search(search: () -> T): CompletableFuture<T> =
        try { CompletableFuture.supplyAsync(search, thread) } catch (e: java.util.concurrent.RejectedExecutionException) { CompletableFuture.failedFuture(Busy()) }
    /** Whether a search asked for now would be taken. */
    private fun room(): Boolean = stepped || pool.queue.remainingCapacity() > 0
    /** A world whose ticks are stepped (lockstep), or that no tick loop runs (a test's advanceTicks): there a search runs
     *  where it is asked for, on the game thread, with no clock of its own, and is finished before the tick goes on, so
     *  how fast the machine is never decides the tick a route is ready on, nor whether it is found. */
    val stepped: Boolean get() = platform.rl.Lockstep.on || !GameWorld.majorUpdateWorker.started
    private val thread: java.util.concurrent.Executor get() = if (stepped) java.util.concurrent.Executor { it.run() } else pool
    /** The last plans' search times in ms, for `/api/world` (platform.live.Health): searches waiting, and their 95th percentile. */
    private val planMs = java.util.concurrent.atomic.AtomicLongArray(128)
    private val plans = java.util.concurrent.atomic.AtomicInteger()
    private fun <T> timed(search: () -> T): T {
        val start = System.nanoTime()
        try { return search() } finally { planMs.set(Math.floorMod(plans.getAndIncrement(), planMs.length()), (System.nanoTime() - start) / 1_000_000) }
    }
    fun plannerQueue(): Int = pool.queue.size
    fun planP95(): Long {
        val n = minOf(plans.get(), planMs.length())
        return if (n <= 0) 0 else LongArray(n) { planMs.get(it) }.sorted()[(n * 95 / 100).coerceAtMost(n - 1)]
    }
    private val trips = ConcurrentHashMap<String, Trip>()
    private val starting = ConcurrentLinkedQueue<Trip>()
    /** Failed crossings per player (username to crossing to the tick it failed), avoided for [AVOID_TICKS]. */
    private val failed = ConcurrentHashMap<String, MutableMap<String, Int>>()
    /** Hitpoint warnings already given per player: 1 below half, 2 below a quarter; reset above half. */
    private val warned = ConcurrentHashMap<String, Int>()

    /** Must run where the engine's map may be touched: at startup or on the game thread. */
    @Synchronized fun init(regions: List<Int> = Collision.regionIds()) {
        if (planner != null) return
        val start = System.currentTimeMillis()
        val cached = RegionManager.regionCache.keys.toSet()
        val loaded = regions.filter { RegionManager.regionCache[it]?.isLoaded == true }.toSet()
        val scan = TransportGraph.Scan()
        val gone = HashSet<Int>()
        // where the time goes, logged with the build's total: the map loaded and copied, the transport scan, the regions given back, the graph and planner made
        var scanning = 0L; var releasing = 0L
        fun <T> timed(add: (Long) -> Unit, f: () -> T): T { val t = System.nanoTime(); try { return f() } finally { add((System.nanoTime() - t) / 1_000_000) } }
        // each column given back as the build moves on, then everything else it touched once the graph is made
        fun release(ids: List<Int>) { timed({ releasing += it }) { gone.addAll(Collision.release(ids, cached)) } }
        val m = Collision.build(regions, { id -> timed({ scanning += it }) { scan.region(id) } }) { x -> release(RegionManager.regionCache.keys.filter { it shr 8 == x && it !in loaded }) }
        val mapped = System.currentTimeMillis() - start - scanning - releasing
        var graphing = 0L
        val g = timed({ graphing += it }) { scan.finish(m, regions) }
        release(RegionManager.regionCache.keys.filter { it !in loaded })
        released = gone.size
        preloaded = loaded.size
        map = m
        graph = g
        planner = timed({ graphing += it }) { Planner(m, g) }
        buildMillis = System.currentTimeMillis() - start
        core.api.log(Nav::class.java, core.tools.Log.INFO, "travel planner built in $buildMillis ms: map $mapped, transport scan $scanning, regions given back $releasing, graph and planner $graphing")
    }

    /**
     * The startup's planner: the snapshot of the last build with the same inputs ([NavSnapshot]), else [init], whose
     * result is saved for the next boot off the startup's path.
     */
    @Synchronized fun boot() {
        if (planner != null) return
        val start = System.currentTimeMillis()
        val file = NavSnapshot.file()
        val key = NavSnapshot.key()
        val hashed = System.currentTimeMillis() - start
        val s = key?.let { NavSnapshot.read(file, it) }
        if (s != null) {
            map = s.map; graph = s.graph; released = s.released; preloaded = s.preloaded
            planner = Planner(s.map, s.graph)
            buildMillis = System.currentTimeMillis() - start
            core.api.log(Nav::class.java, core.tools.Log.INFO, "travel planner loaded from its snapshot in $buildMillis ms (inputs hashed in $hashed ms)")
            return
        }
        init()
        if (key == null) return
        val m = map!!; val g = graph!!; val r = released; val p = preloaded
        Thread({
            try { platform.live.Standby.awaitGo(); val t = System.currentTimeMillis(); NavSnapshot.write(file, key, m, g, r, p); core.api.log(Nav::class.java, core.tools.Log.INFO, "travel planner snapshot saved in ${System.currentTimeMillis() - t} ms (${file.length() / 1024} KB)") }
            catch (e: Exception) { core.api.log(Nav::class.java, core.tools.Log.WARN, "travel planner snapshot not saved: $e") }
        }, "nav-snapshot").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    private fun ready(): Planner = planner ?: error("Nav.init() has not run")

    fun avoided(player: Player): Set<String> {
        val m = failed[player.username] ?: return emptySet()
        val now = GameWorld.ticks
        m.entries.removeIf { now - it.value > AVOID_TICKS }
        return m.keys.toSet()
    }

    /** Marks a crossing failed for this player, as the executor does when a click doesn't get it across. */
    fun fail(player: Player, crossing: String) {
        failed.getOrPut(player.username) { ConcurrentHashMap() }[crossing] = GameWorld.ticks
    }

    /** A route from [from] to within [reach] tiles of [to], with [player]'s requirements (none met when null). */
    fun plan(from: Location, to: Location, reach: Int = 0, player: Player? = null): CompletableFuture<Plan> {
        val p = ready()
        val view = player?.let { PlayerView.of(it) } ?: PlayerView.NOBODY
        val avoid = player?.let { avoided(it) } ?: emptySet()
        return search { timed { p.plan(from.key(), to.key(), reach, view, avoid) } }
    }

    /** Compare routes without injecting clicks. Only immutable snapshots go to the planner pool. */
    fun preview(player: Player, goal: Location, spells: List<Teleport>, excludeWilderness: Boolean) =
        preview(player, goal, spells, excludeWilderness, PlayerView.of(player))

    fun preview(player: Player, goal: Location, spells: List<Teleport>, excludeWilderness: Boolean, view: PlayerView): CompletableFuture<Pair<Plan, Plan>> {
        val p = ready()
        val avoid = avoided(player)
        val from = player.location.key()
        val to = goal.key()
        val caps = Caps(200_000, 1500, excludeWilderness)
        return search { timed {
            fun route(starts: List<Teleport>) = p.plan(from, to, 1, view, avoid, caps, previewStarts = starts)
            val walk = route(emptyList())
            val options = view.teleports + spells
            walk to if (options.isEmpty()) walk else route(options)
        } }
    }

    /** Planned walk cost from [from] to each goal (-1 when out of reach), for find's ranking. */
    fun walkCosts(from: Location, goals: List<Location>, player: Player? = null): CompletableFuture<IntArray> {
        val p = ready()
        val view = player?.let { PlayerView.of(it) } ?: PlayerView.NOBODY
        return search { p.walkCosts(from.key(), goals.map { it.key() }, view) }
    }

    /**
     * Walks [player] toward [goal] for at most [budget] ticks. The future completes on the game thread when the trip
     * ends; a later call picks up from wherever the player stands. A new call replaces a trip still running.
     */
    /** [run] runs every step (ctrl-click); otherwise the player's run toggle decides, as for a player's clicks. [ordered]: the
     *  character's player sent it (the Fleet view), so neither harm on the way nor the pause of its AI ends the trip. */
    fun travel(player: Player, goal: Location, budget: Int = 100, reach: Int = 0, run: Boolean = false, ordered: Boolean = false): CompletableFuture<TravelResult> {
        ready()
        val shift = copyShift(player.location)
        // a goal in the copy is moved onto the region's own map; one outside it (the way out, to the furnace in Al
        // Kharid) is already a tile of the world
        val inside = shift != null && goal.region is core.game.world.map.build.DynamicRegion
        val trip = Trip(player, if (!inside) goal else Location(goal.x - shift!!.first, goal.y - shift.second, goal.z), budget, reach, run, ordered)
        starting.add(trip)
        return trip.done
    }

    /** Ends [player]'s trip under way, or starting, where they stand, its call answered "stopped" with [why]. On the game thread. */
    fun halt(player: Player, why: String) {
        starting.removeIf { it.player === player }
        trips.remove(player.username)?.finish("stopped", why)
        player.walkingQueue.reset()
    }

    /** Whether [player] has a trip under way, or one starting at the next tick. */
    fun travelling(player: Player): Boolean = trips[player.username]?.done?.isDone == false || starting.any { it.player === player }

    /** What a trip still has ahead, as the AI Spectator draws it (platform.agent.Spectate): [pieces] of tiles to walk in
     *  order, each from where the last crossing lands; [stops] each leg's end, a crossing's with its label. */
    class Route(val goal: Location, val pieces: List<List<Location>>, val stops: List<Pair<Location, String?>>)

    /** The route [player]'s running trip has ahead, in the copy they stand in; null with no trip. On the game thread. */
    fun route(player: Player): Route? = trips[player.username]?.takeIf { !it.done.isDone && it.player === player }?.route()

    /** Advances every trip by one tick; called by [NavTicker] on the game thread. */
    fun tick() {
        while (true) {
            val t = starting.poll() ?: break
            trips.put(t.player.username, t)?.finish("in_progress", "replaced by a new travel call")
        }
        val it = trips.values.iterator()
        while (it.hasNext()) {
            val t = it.next()
            try { t.tick() } catch (e: Exception) { t.finish("stuck", "error: ${e.message}") }
            if (t.done.isDone) it.remove()
        }
    }

    /**
     * At a restart's stop (platform.agent.Restart): each trip under way as the restart keeps it, its player's goal and
     * the ticks left of its budget, and the trip ends now, so its call is answered (in_progress, which the restart's own
     * answer replaces). A trip in a copy of a region is not kept: the copy goes with the world.
     */
    fun stopping(): List<Map<String, Any?>> = trips.values.filter { !it.done.isDone }.mapNotNull { t ->
        // a bot's trip is its controller's to start again: no agent waits on it
        val kept = if (t.shift != null || t.player.isArtificial) null else mapOf("player" to t.player.username, "x" to t.goal.x, "y" to t.goal.y, "z" to t.goal.z,
            "reach" to t.reach, "run" to t.run, "budget" to (t.budget - t.ticks).coerceAtLeast(1))
        t.finish("in_progress", "the world is restarting for an update")
        kept
    }

    /** Interfaces a crossing opens to warn, and the button that goes on. */
    val CONFIRMS = mapOf(565 to 17, content.quest.observatoryquest.ObservatoryQuest.dungeonWarning to 17) // the desert; the Observatory dungeon stairs

    /**
     * A player in a copy of a region (a quest's private instance: Icthlarin's pyramid memory, a store room) stands
     * [first, second] tiles off the region's own map: the trip plans on that map and walks and clicks in the copy.
     * Null outside a copy.
     */
    fun copyShift(at: Location): Pair<Int, Int>? {
        val r = at.region as? core.game.world.map.build.DynamicRegion ?: return null
        return (r.baseLocation.x - (((r.regionId shr 8) and 0xFF) shl 6)) to (r.baseLocation.y - ((r.regionId and 0xFF) shl 6))
    }

    /**
     * [goal] and every tile of the trip are the region's own (see [copyShift]); [shift] puts them in the copy the
     * player stands in now, so a trip carries on out of a copy (or into one) on the same map.
     */
    private class Trip(val player: Player, val goal: Location, val budget: Int, val reach: Int, val run: Boolean, val ordered: Boolean = false) {
        val shift: Pair<Int, Int>? get() = copyShift(player.location)
        fun inCopy(x: Int, y: Int, z: Int) = shift.let { if (it == null) Location(x, y, z) else Location(x + it.first, y + it.second, z) }
        fun walkTo(l: Location) = platform.agent.Agents.inject(Packet.WorldspaceWalk(player, inCopy(l.x, l.y, l.z).x, inCopy(l.x, l.y, l.z).y, run))
        val done = CompletableFuture<TravelResult>()
        val legsDone = ArrayList<LegReport>()
        var ticks = 0
        var walked = 0
        var hits = 0
        var lastHp = player.skills.lifepoints
        var last: Location = here()
        var pending: CompletableFuture<Plan>? = null
        var legs: ArrayDeque<Leg> = ArrayDeque()
        var replans = 0
        // the current leg's progress
        var legTicks = 0
        var sent = false
        var thenSent = false
        var fightingAtClick = false
        var idle = 0
        var waypoint: Location? = null
        var floor: Set<Int> = emptySet()
        var ice: Set<Int> = emptySet()
        var held = 0
        var searchedAt = -10

        /** A copy: the player's own Location is updated in place as it walks. */
        fun here() = player.location.let { l -> shift.let { if (it == null) Location(l.x, l.y, l.z) else Location(l.x - it.first, l.y - it.second, l.z) } }

        fun finish(result: String, reason: String? = null) {
            if (done.isDone) return
            pending?.cancel(false) // a queued search for a finished trip never runs
            pending = null
            val s = player.skills
            done.complete(TravelResult(result, reason, legsDone.toList(), walked, hits, player.location.let { Location(it.x, it.y, it.z) }, ticks, s.lifepoints, s.maximumLifepoints, legs.map { it.toString() }))
        }

        /**
         * Why a trip stopped on its budget, naming what is still ahead: a stopped trip in the Taverley tunnel looked
         * like the wrong place, and bram abandoned a correct route.
         */
        fun outOfBudget(): String {
            val crossings = legs.filterIsInstance<Leg.Cross>().map { val e = it.edge; "${e.name} (${e.click.option}) at ${keyX(e.from)},${keyY(e.from)},${keyZ(e.from)}" }
            val next = when {
                legs.isEmpty() -> "the route is still being planned"
                crossings.isEmpty() -> "on course, walking the rest of the way"
                else -> "on course; still ahead: " + crossings.take(3).joinToString(", ") + (if (crossings.size > 3) " and ${crossings.size - 3} more crossings" else "")
            }
            return "the budget of $budget ticks ran out ${cheb(here(), goal)} tiles from ${goal.x},${goal.y},${goal.z} ($next; the legs are in ahead): call again to keep going"
        }

        /** [Nav.route]: the walk under way from the player's tile, then every leg after it. */
        fun route(): Route {
            fun shown(k: Int) = keyLoc(k).let { inCopy(it.x, it.y, it.z) }
            val pieces = ArrayList<List<Location>>()
            val stops = ArrayList<Pair<Location, String?>>()
            for ((i, leg) in legs.withIndex()) when (leg) {
                is Leg.Walk -> {
                    val tiles = leg.tiles.map { shown(it) }
                    // the leg under way: the steps the engine queued for this span, then the plan past them
                    pieces += if (i == 0) platform.agent.Spectate.ahead(player.location, platform.agent.Spectate.queued(player), tiles) else tiles
                    stops += tiles.last() to null
                }
                is Leg.Cross -> leg.edge.let { e ->
                    stops += (if (e.teleport != null) shown(e.from) else inCopy(e.click.x, e.click.y, e.click.z)) to (e.teleport?.name ?: "${e.click.option} ${e.name}")
                }
            }
            return Route(inCopy(goal.x, goal.y, goal.z), pieces, stops)
        }

        fun arrived(at: Location = here()) = at.z == goal.z && cheb(at, goal) <= reach &&
            (reach != 1 || Nav.map?.reaches(at.x, at.y, goal.x, goal.y, goal.z) != false)

        /** Whether the trip began inside an instance (a copy of a region); one that starts later is a cutscene's. */
        val startedInInstance = player.location.region is core.game.world.map.build.DynamicRegion

        fun tick() {
            if (!player.isActive) return finish("stuck", "the player is not in the world")
            // a cutscene moved the player into its instance (Delrith's summoning): walking on would close its dialogue
            if (!startedInInstance && player.location.region is core.game.world.map.build.DynamicRegion && !homeForTeleport()) {
                player.walkingQueue.reset()
                return finish("interrupted", "a cutscene took over (the player is in an instance now): continue its dialogue, then travel again once it ends")
            }
            if (!ordered && platform.agent.Copilot.session(player.username)?.state == "paused") return finish("paused", "the owner took the controls; call copilot_wait")
            // harm: count hits, hand back below half and again below a quarter
            val hp = player.skills.lifepoints
            val max = player.skills.maximumLifepoints
            // poison ticking down with nothing attacking isn't a hit: travelling on (to a cure, or out) is the answer
            if (hp < lastHp && (player.inCombat() || !core.api.isPoisoned(player))) hits++
            lastHp = hp
            val level = warned[player.username] ?: 0
            if (hp * 2 > max) warned.remove(player.username)
            else if (!ordered && hits > 0 && (level == 0 || (level == 1 && hp * 4 < max))) {
                warned[player.username] = if (hp * 4 < max) 2 else 1
                return finish("in_danger", "hit on the way, down to $hp/$max hitpoints; still ${cheb(here(), goal)} tiles from ${goal.x},${goal.y}: call travel again to keep going, or fight, eat or go elsewhere")
            }
            val here = here()
            if (player.location == stillAt && !player.walkingQueue.hasPath()) still++ else { still = 0; stillAt = player.location }
            // walking moves at most 2 tiles a tick (a little more between two reads); more is a teleport
            if (here != last) { if (here.z == last.z && cheb(here, last) <= 4) walked += cheb(here, last); last = here }
            if (arrived()) return finish("arrived")
            if (ticks >= budget) return finish("in_progress", outOfBudget())
            ticks++

            val p = pending
            if (p != null) {
                if (!p.isDone) return
                pending = null
                // refused for a full queue after all (another player's search took the last place): asked again next tick
                if (p.isCompletedExceptionally && runCatching { p.join() }.exceptionOrNull()?.cause is Busy) { replans--; return }
                val plan = p.get()
                if (!plan.found) return finish(if (plan.blockers.isEmpty() && plan.avoided.isEmpty()) "no_route" else "blocked", plan.reason)
                legs = ArrayDeque(plan.legs!!)
                startLeg()
            }
            if (legs.isEmpty()) {
                // the planner's queue full: asked again next tick, the trip's budget still running
                if (!room()) return
                if (++replans > 6) return finish("stuck", "re-planned $replans times without arriving")
                // read the player here, on the game thread; only the search runs on the planner thread
                val from = here().key()
                val view = PlayerView.of(player)
                floor = view.floor
                ice = view.ice
                val avoid = avoided(player)
                pending = search { timed { ready().plan(from, goal.key(), reach, view, avoid) } }
                return
            }
            legTicks++
            when (val leg = legs.first()) {
                is Leg.Walk -> walk(leg)
                is Leg.Cross -> cross(leg.edge)
            }
        }

        fun startLeg() { legTicks = 0; sent = false; thenSent = false; fightingAtClick = false; idle = 0; waypoint = null; searchedAt = -10 }

        fun nextLeg(report: LegReport) {
            legsDone.add(report)
            legs.removeFirst()
            startLeg()
        }

        fun replan(report: LegReport) {
            legsDone.add(report)
            legs.clear()
            startLeg()
        }

        // an action that keeps running without moving the player (an interaction whose target it can't reach) is
        // not movement after a few ticks: the trip waited on it forever ("acting", frozen); a walk click ends it, as a
        // player's would
        var stillAt: Location? = null
        var still = 0
        fun moving() = !retaliating() && (player.walkingQueue.hasPath() || (player.pulseManager.hasPulseRunning() && still < STALLED))
        /** Auto-retaliate took the player off the trip: a hit while they stood a tick (a span's end, a click on a door) starts
         *  their attack, which stops the walk, and its chase is no walk of the trip's. A person clicks on at once, and the
         *  walk stops the fight. */
        fun retaliating() = (player.pulseManager.current as? core.game.node.entity.combat.CombatPulse)?.isRunning == true

        /** Walks a leg in spans the engine's pathfinder takes (it clamps a walk to 24 tiles). */
        fun walk(leg: Leg.Walk) {
            val end = keyLoc(leg.tiles.last())
            if (here() == end) return nextLeg(LegReport(leg.toString(), "done"))
            if (moving()) { idle = 0; return }
            if (here().key() in ice && player.locks.isMovementLocked) { idle = 0; return } // a slide runs until it stops
            if (retaliating()) waypoint = null // clicked on from here, now
            val wp = waypoint
            if (wp != null && here() != wp && ++idle < 3) return
            if (wp != null && here() != wp && idle >= 3) {
                // the engine's walk stopped short of the waypoint: the snapshot and the live map disagree here
                return replan(LegReport(leg.toString(), "replanned", "stopped at ${here().x},${here().y} short of ${wp.x},${wp.y}"))
            }
            val here = here()
            var at = leg.tiles.indexOfFirst { keyLoc(it) == here }
            if (at < 0) at = leg.tiles.indices.minByOrNull { cheb(keyLoc(leg.tiles[it]), here) } ?: 0
            // on ice the leg's tiles are the slides' ends, farther apart than the walk below takes: each is clicked in
            // turn (the first step starts the slide, which stops there). A click on the tile beside slid on and back.
            if (here.key() in ice && keyLoc(leg.tiles[at]) == here && at + 1 < leg.tiles.size) {
                waypoint = keyLoc(leg.tiles[at + 1])
                idle = 0
                return walkTo(waypoint!!)
            }
            var next = at
            while (next + 1 < leg.tiles.size && cheb(keyLoc(leg.tiles[next + 1]), here) <= WALK_SPAN) next++
            // on or onto a player's own safe floor (the grid of stones) one tile at a time: the engine's own path between
            // farther waypoints would cut across the traps
            if ((at..next).any { leg.tiles[it] in floor }) next = minOf(next, at + 1)
            // beside a trap no plan steps on (an Isafdar leaf trap) too: the engine's path to a waypoint farther on walked
            // onto one and dropped the player into its pit
            if ((at..next).any { keyLoc(leg.tiles[it]).let { t -> Collision.nearTrap(t.x, t.y, t.z) } }) next = minOf(next, at + 1)
            // a wall trap ahead whose markings this player hasn't disarmed: walk to the tile before its column and
            // search them from there (again after a failed search), then walk on
            for (i in at + 1..next) {
                val marking = armedTrap(keyLoc(leg.tiles[i - 1]), keyLoc(leg.tiles[i])) ?: continue
                if (i > at + 1) { next = i - 1; break }
                if (legTicks - searchedAt >= 3) {
                    searchedAt = legTicks
                    val index = marking.interaction.options.indexOfFirst { it != null && it.name.equals("Search", true) }
                    platform.agent.Agents.inject(Packet.SceneryAction(player, index, marking.id, marking.location.x, marking.location.y))
                }
                return
            }
            val ahead = (at + 1..next).map { keyLoc(leg.tiles[it]) }
            if (guardOnTheWay(ahead)) return hold()
            // past her garden's whole stretch, not this span's tiles only: a span that ended in her stretch left the
            // player standing in her sight as she came back
            if (noraOnTheWay(ahead + (next + 1 until leg.tiles.size).asSequence().map { keyLoc(leg.tiles[it]) }.takeWhile { it.x in NORA_PATH })) return hold("Nora T. Hagg", "pass", "out of her sight")
            held = 0
            val target = keyLoc(leg.tiles[next])
            waypoint = target
            idle = 0
            walkTo(target)
        }

        /** Takes a crossing by clicking its own object or NPC, then checks that the player got to its far side. */
        fun cross(e: Edge) {
            val to = keyLoc(e.to)
            // a teleport lands within a few tiles; a short crossing starts that close (the Shantay Pass, 3303,3115 ->
            // 3304,3117), so on one floor its far side must be nearer than where it started, or it is done before crossing
            val from = keyLoc(e.from)
            val near = if (e.kind == EdgeKind.DOOR) 0 else if (from.z == to.z) minOf(3, cheb(from, to) - 1) else 3
            if (here().z == to.z && cheb(here(), to) <= near) {
                // a crossing that moves the player itself (a lever's walk out, a forced walk) finishes first: the next
                // leg's walk click would cancel it
                if (sent && (player.walkingQueue.isMoving || player.locks.isMovementLocked)) return
                return nextLeg(LegReport(e.toString(), "done"))
            }
            // a destination picked on the interface the click opened (the glider map): press its button until the
            // flight takes the player (it locks them); a press in the tick the map opens is not always taken
            e.press?.let { (iface, button) ->
                if (sent && player.interfaceManager.opened?.id == iface && !player.locks.isMovementLocked) {
                    if (legTicks % 2 == 0) platform.agent.Agents.inject(Packet.IfAction(player, 155, 0, iface, button, -1))
                    return
                }
            }
            // a destination picked in the option menu the click opened (a spirit tree's list): the trip picks it, as it
            // presses the glider map's button. The menu can be a tick or two behind the click; a menu that never shows
            // the option is handed back below, as before (residents closed the tree's menu and looped: 157 trips). Lines
            // before the menu (Jarvald's question) and after it are clicked on, as a person reads them
            e.pick?.let { want ->
                if (sent && (player.dialogueInterpreter.dialogue != null || platform.agent.Tools.dialogueBox(player) != null)) { // a menu a listener sends on its own has no dialogue
                    val agent = platform.agent.Agents.get(player.name)
                    if (agent != null && (platform.agent.Tools.chooseOption(agent, player, want) || platform.agent.Tools.continueLine(agent, player))) return
                    if (legTicks <= PICK_WAIT) return
                }
            }
            if (e.answer != null && sent && (player.dialogueInterpreter.dialogue != null || player.interfaceManager.isOpened)) {
                legsDone.add(LegReport(e.toString(), "answer", e.answer))
                return finish("blocked", "${e.name} asks for an answer: ${e.answer}; then call travel again")
            }
            // a scripted crossing (a quest door) that started something of its own: a dialogue, or a monster on the
            // player. That is the quest, not a failed crossing: hand it back without avoiding the crossing
            // a toll a traveller pays: the Al Kharid gate's guard asks 10 coins (free after Prince Ali Rescue); the trip
            // answers his dialogue as a player would, choosing "Okay, I'll pay."
            val talk = player.dialogueInterpreter.dialogue
            if (sent && talk is content.area.alkharid.BorderGuardDialogue) { talk.handle(0, 1); return }
            // (a fight counts only when it began with the click: a monster already on the player is in_danger's business)
            val fight = player.inCombat() && !fightingAtClick
            if (sent && e.scripted && e.answer == null && legTicks > 1 && (player.dialogueInterpreter.dialogue != null || fight)) {
                legsDone.add(LegReport(e.toString(), "interrupted"))
                return finish("interrupted", "${e.name} started ${if (fight) "a fight" else "a dialogue"} of its own (a quest step): deal with it, then call travel again")
            }
            // the click was taken over by auto-retaliate (its walk to the door stopped by a hit): click again, as a person
            // would, without counting it against the crossing
            if (sent && retaliating() && e.teleport == null) { sent = false; thenSent = false; legTicks = 0 }
            if (legTicks > e.ticks + 10) {
                fail(player, e.crossing)
                return replan(LegReport(e.toString(), "failed", "did not get across in ${legTicks} ticks; avoiding it for $AVOID_TICKS ticks" +
                    if (e.scripted) " (it has its own handler, often a quest or key lock)" else ""))
            }
            e.teleport?.let { return teleport(e, it) }
            if (!sent) {
                if (guardOnTheWay(listOf(to))) { legTicks = 0; return hold() } // waiting is not a crossing failing
                held = 0
                // a door or gate someone has already opened is not at its closed tile: walk through it
                if (e.kind == EdgeKind.DOOR && !e.click.npc && inCopy(e.click.x, e.click.y, e.click.z).let { RegionManager.getObject(it.x, it.y, it.z, e.click.id, -1) } == null) {
                    walkTo(to)
                    sent = true
                    return
                }
                e.before?.invoke(player)
                if (!click(e)) {
                    // an open-then-climb crossing someone left open (a trapdoor): its open form offers the second click now
                    if (e.then != null && thenForm(e) != null) { sent = true; return }
                    fail(player, e.crossing)
                    return replan(LegReport(e.toString(), "failed", "its ${if (e.click.npc) "NPC" else "object"} (${e.click.id}) is not at ${e.click.x},${e.click.y} now"))
                }
                sent = true
                fightingAtClick = player.inCombat()
                return
            }
            // an NPC clicked in the tick the player came into its sight (off a ladder, a teleport) is not yet in the
            // player's view and the click is dropped: with nothing begun after a while, click again
            if (e.click.npc && legTicks % 8 == 0 && !moving() && !player.locks.isMovementLocked && player.interfaceManager.opened == null && player.dialogueInterpreter.dialogue == null) click(e)
            // the second click of an open-then-climb crossing: once the object on that spot offers it, use it
            if (e.then != null && !thenSent && !moving()) {
                val at = inCopy(e.click.x, e.click.y, e.click.z)
                val obj = thenForm(e)
                if (obj != null) {
                    val index = (obj.getChild(player) ?: obj).interaction.options.indexOfFirst { it != null && it.name.equals(e.then, true) }
                    platform.agent.Agents.inject(Packet.SceneryAction(player, index, obj.id, at.x, at.y))
                    thenSent = true
                    return
                }
            }
            // a warning the crossing opens on the way, which a player taking it on purpose accepts (the Shantay Pass's
            // desert warning: Proceed)
            player.interfaceManager.opened?.id?.let { open -> CONFIRMS[open]?.let { button ->
                platform.agent.Agents.inject(Packet.IfAction(player, 155, 0, open, button, -1)); return } }
            // a door opens in place: once it is open (or the player stopped next to it), step through
            if (e.kind == EdgeKind.DOOR && !moving()) {
                val door = inCopy(e.click.x, e.click.y, e.click.z).let { RegionManager.getObject(it.x, it.y, it.z, e.click.id, -1) }
                // a web still standing was not cut through: slash again (each try is a coin's toss)
                if (door != null && e.click.option == "Slash") { if (legTicks % 4 == 0 && !player.locks.isMovementLocked) click(e); return }
                if (door == null || legTicks % 4 == 0) walkTo(to)
            }
        }

        /** The object on [e]'s tile that offers its second click ([Edge.then]), in the form this player is shown (a varbit
         *  child: an opened trapdoor), or null. */
        fun thenForm(e: Edge): core.game.node.scenery.Scenery? {
            val at = inCopy(e.click.x, e.click.y, e.click.z)
            return RegionManager.getRegionChunk(at).getObjects(at.x and 7, at.y and 7)
                .firstOrNull { it != null && it.isRenderable && it.location.x == at.x && it.location.y == at.y && (it.getChild(player) ?: it).interaction.options.any { o -> o != null && o.name.equals(e.then, true) } }
        }

        /** The current leg is a teleport through the house and the player is in their own house, on its way. */
        fun homeForTeleport(): Boolean = (legs.firstOrNull() as? Leg.Cross)?.edge?.teleport?.piece != null && player.houseManager.isInHouse(player)

        /**
         * A teleport leg: its start (the cape's option, the tablet's Break, the spell) once; through the house, once
         * the player stands in it, a click on the piece, whose window or dialogue the press or pick above answers.
         */
        fun teleport(e: Edge, t: Teleport) {
            if (!sent) {
                // the last teleport's lock (a box's or nexus's, just landed): a click now is dropped, so wait it out
                if (player.locks.isInteractionLocked) return
                if (t.piece == null || !player.houseManager.isInHouse(player)) {
                    if (!t.start(player)) {
                        fail(player, if (t.piece != null) Teleports.HOUSE else e.crossing)
                        return replan(LegReport(e.toString(), "failed", "could not start ${t.name}"))
                    }
                }
                sent = true
                return
            }
            val piece = t.piece ?: return
            // the way home ran and its teleport is over (the lock it sets is off), yet the player is not in their own
            // house (refused, or an instance gone from under them): every way through the house is dropped at once,
            // not one piece after another, each waiting out its ticks and breaking a tablet
            if (!thenSent && legTicks > 3 && !player.locks.isMovementLocked && !player.houseManager.isInHouse(player)) {
                fail(player, Teleports.HOUSE)
                return replan(LegReport(e.toString(), "failed", "${t.name}: the teleport home did not land in the house; avoiding the house for $AVOID_TICKS ticks"))
            }
            if (thenSent || !player.houseManager.isInHouse(player) || player.locks.isMovementLocked || moving()) return
            val obj = housePiece(piece.ids)
            if (obj == null) {
                fail(player, e.crossing)
                return replan(LegReport(e.toString(), "failed", "no ${piece.option} piece (${piece.ids}) in the house"))
            }
            val index = obj.interaction.options.indexOfFirst { it != null && it.name.equals(piece.option, true) }
            platform.agent.Agents.inject(Packet.SceneryAction(player, index, obj.id, obj.location.x, obj.location.y))
            thenSent = true
        }

        /** The piece of furniture with one of [ids] in the player's own house, on the floor they stand on. */
        fun housePiece(ids: Set<Int>): core.game.node.scenery.Scenery? {
            val base = player.houseManager.houseRegion?.baseLocation ?: return null
            for (cx in 0 until 8) for (cy in 0 until 8) {
                val chunk = RegionManager.getRegionChunk(base.transform(cx * 8, cy * 8, player.location.z))
                for (x in 0 until 8) for (y in 0 until 8) chunk.getObjects(x, y).firstOrNull { it != null && it.id in ids }?.let { return it }
            }
            return null
        }

        /**
         * Underground Pass: the odd markings that arm the wall trap on the step from [from] to [to] (a step onto a
         * trapped column), unless this player disarmed them lately (UndergroundPassWallTraps).
         */
        fun armedTrap(from: Location, to: Location): core.game.node.scenery.Scenery? {
            if (to.x == from.x || !UndergroundPassWallTraps.BORDERS.insideBorder(to)) return null
            val marking = UndergroundPassWallTraps.TRAP_COLUMNS[to.x] ?: return null
            if (core.api.getAttribute(player, UndergroundPassListeners.DISARMED + marking, 0) > GameWorld.ticks) return null
            return (9673..9679).firstNotNullOfOrNull { y -> RegionManager.getObject(marking, y, to.z, org.rs09.consts.Scenery.ODD_MARKINGS_3234, -1) }
        }

        /**
         * Monkey Madness: a human stepping onto the jail corridor with Trefaji or Aberab a step away is knocked out and
         * put back in the cell (JailCorridorArea). Whether a guard, going on along his own walk, is that close to one of
         * [steps] when the player gets there.
         */
        fun guardOnTheWay(steps: List<Location>): Boolean {
            if (steps.none { JailCorridorArea.BORDERS.insideBorder(it) }) return false
            if (MonkeyMadnessListeners.isMonkey(player) || MonkeyMadness.stage(player) >= MonkeyMadness.COMPLETE) return false
            val guards = core.api.findLocalNPCs(player, JailCorridorArea.GUARDS, 16)
            val speed = if (run || player.walkingQueue.isRunning) 2 else 1
            return steps.withIndex().any { (i, tile) -> JailCorridorArea.BORDERS.insideBorder(tile) && guards.any { cheb(foreseen(it, i / speed + 1), tile) <= 1 } }
        }

        /** Witch's House: Nora T. Hagg would throw the player out on the way through her garden ([noraSees]). */
        fun noraOnTheWay(steps: List<Location>): Boolean {
            if (steps.none { it.x in NORA_PATH }) return false
            val nora = core.api.findLocalNPCs(player, intArrayOf(896), 32).firstOrNull() ?: return false
            if (!noraSees(nora.location, nora.direction, steps, if (run || player.walkingQueue.isRunning) 2 else 1)) return false
            // a wait where she would see the player anyway is no wait: on, then
            return !noraSees(nora.location, nora.direction, List(6) { player.location }, 1)
        }

        /** Where [npc] stands in [ticks]: a tile a tick along its walking queue, then where that ends. */
        fun foreseen(npc: NPC, ticks: Int): Location {
            val path = npc.walkingQueue.queue.toList().dropWhile { it.x == npc.location.x && it.y == npc.location.y }
            val p = path.getOrNull(ticks - 1) ?: path.lastOrNull() ?: return npc.location
            return Location(p.x, p.y, npc.location.z)
        }

        /** Holds the player where they stand this tick; hands the trip back once it has held for [GUARD_WAIT] ticks. */
        fun hold(who: String = "a jail guard (Trefaji or Aberab)", what: String = "pace off", other: String = "as a monkey (a greegree wielded)") {
            if (++held >= GUARD_WAIT) finish("blocked", "$who has stayed by the way for $GUARD_WAIT ticks: wait for her or him to $what, or go $other, then call travel again")
        }

        fun click(e: Edge): Boolean {
            val c = e.click
            val at = inCopy(c.x, c.y, c.z)
            val node: Node = if (c.npc) {
                RegionManager.getLocalNPCs(at, 16).filter { it.id == c.id }.minByOrNull { cheb(it.location, at) } ?: return false
            } else {
                shownObject(player, at.x, at.y, at.z, c.id) ?: return false
            }
            // the options the player sees: an object's or NPC's quest-state form (its varbit child) has its own, as the
            // server reads a click (PacketProcessor: Rellekka's Jarvald travels as his child)
            val options = ((node as? core.game.node.scenery.Scenery)?.getChild(player) ?: (node as? NPC)?.getShownNPC(player) ?: node).interaction.options
            val index = options.indexOfFirst { it != null && it.name.equals(c.option, true) }
            if (index < 0) return false
            platform.agent.Agents.inject(if (node is NPC) Packet.NpcAction(player, index, node.clientIndex) else Packet.SceneryAction(player, index, node.id, at.x, at.y))
            return true
        }
    }
}

/**
 * Witch's House: Nora T. Hagg, on [nora] walking [dir], paces her garden path (NORA_PATH, a tile a tick, turning at each
 * end) and throws out a player she can see in front of her in her stretch of it (NoraTHaggNPC.faces). Whether she would,
 * a tick either side of when a player moving [speed] tiles a tick gets to one of [steps].
 */
fun noraSees(nora: Location, dir: core.game.world.map.Direction, steps: List<Location>, speed: Int): Boolean {
    val ticks = steps.size / speed + 3
    var x = nora.x; var d = if (dir == core.game.world.map.Direction.WEST) -1 else 1
    val at = IntArray(ticks + 1); val facing = IntArray(ticks + 1)
    for (k in 0..ticks) {
        at[k] = x; facing[k] = d
        if (x >= Nav.NORA_PATH.last) d = -1 else if (x <= Nav.NORA_PATH.first) d = 1
        x += d
    }
    return steps.withIndex().any { (i, tile) ->
        (i / speed..minOf(ticks, i / speed + 2)).any { k ->
            val from = Location(at[k], nora.y, nora.z)
            content.quest.witchshouse.NoraTHaggNPC.faces(at[k], if (facing[k] < 0) core.game.world.map.Direction.WEST else core.game.world.map.Direction.EAST, tile.x) &&
                core.game.world.map.path.Pathfinder.PROJECTILE.find(from, 1, tile, 1, 1, 0, 0, 0, false, RegionManager::getClippingFlag).isSuccessful
        }
    }
}

/** The object a crossing clicks: [id] itself on the tile, or the map's wrapper that shows [player] [id] as its
 *  quest-state form (Legacy of Seergaze's basement wall 30621 is the stairway 30533 once the columbarium is open). */
fun shownObject(player: Player, x: Int, y: Int, z: Int, id: Int): core.game.node.scenery.Scenery? =
    RegionManager.getObject(x, y, z, id, -1)
        ?: (0..22).firstNotNullOfOrNull { type -> RegionManager.getObject(x, y, z, -1, type)?.takeIf { it.getChild(player)?.id == id } }

/** Builds the planner's map at server startup. */
class NavStartup : StartupListener {
    override fun startup() = Nav.boot()
}

/** Advances trips once a tick. */
class NavTicker : TickListener {
    override fun tick() = Nav.tick()
}
