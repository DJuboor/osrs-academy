package platform.agent

import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.net.packet.`in`.Packet
import platform.live.Live
import java.util.concurrent.ConcurrentHashMap

/**
 * What the AI Spectator (the client's plugin, net.runelite.client.plugins.aispectator) shows a player watching their
 * own AI play their character: each click it makes, the route it walks, what it said, and the counts of its play. The
 * client reads it as the co-pilot tab reads its panel, GET /api/copilot/spectate?player= on the agent layer with the
 * player's session key ([read]): a player's own only, and only while a co-pilot session runs or is paused on them.
 *
 * A watch starts when a session first holds the character after a login and keeps counting until the player logs
 * out, so its stats span every goal of the evening, not one. XP, levels and kills count while the AI has the controls
 * (as Copilot.gained counts the hiscores' share), its clicks are the packets the agent layer sends for it
 * (Copilot.mark), and the items are everything held (inventory, worn and bank) against the watch's start, which the
 * client prices. The view is built on the game thread each tick while a client reads it ([READ_MS]), what is held every
 * [HELD_EVERY] ticks, and a client reads it at most once every [MIN_READ_MS].
 */
object Spectate {
    /** The clicks a view carries, newest last. */
    const val ACTIONS = 8
    /** The `say` lines a view carries. */
    const val SAID = 3
    /** The route's points a view carries at most (corners only: a straight run is its two ends). */
    const val POINTS = 120
    /** Item kinds the held change carries at most, the largest first. */
    const val ITEMS = 40
    const val HELD_EVERY = 5
    const val READ_MS = 10_000L
    const val MIN_READ_MS = 300L

    /** One click: a walk (option "Walk here") or an option on an NPC, object, ground item, player or item, with where. */
    class Action(val seq: Long, val t: Long, val kind: String, val option: String, val target: String, val x: Int, val y: Int, val z: Int,
                 val npc: Int = -1, val id: Int = -1) {
        val label: String get() = if (target.isEmpty()) option else "$option $target"
        fun view() = linkedMapOf("seq" to seq, "t" to t, "kind" to kind, "label" to label, "x" to x, "y" to y, "z" to z, "npc" to npc, "id" to id)
    }

    class Watch(val player: Player, internal var start: Map<Int, Long>, internal var tickedAt: Long) {
        val since = System.currentTimeMillis()
        val xp = DoubleArray(Skills.SKILL_NAME.size)
        @Volatile var levels = 0
        val kills = ConcurrentHashMap<String, Int>()
        @Volatile var clicks = 0
        @Volatile var playedMs = 0L
        private var seq = 0L
        private val recent = ArrayDeque<Action>()
        @Volatile internal var held: Map<Int, Long> = start
        @Volatile var view: Map<String, Any?>? = null
        @Volatile internal var readAt = 0L

        @Synchronized fun add(kind: String, option: String, target: String, at: Location, npc: Int = -1, id: Int = -1) {
            recent.addLast(Action(++seq, System.currentTimeMillis(), kind, option, target, at.x, at.y, at.z, npc, id))
            while (recent.size > ACTIONS) recent.removeFirst()
            clicks++
        }

        @Synchronized fun actions(): List<Action> = recent.toList()
    }

    private val watches = ConcurrentHashMap<String, Watch>()
    private var ticks = 0

    /** [player]'s watch this login, when one has started. */
    fun of(player: String): Watch? = watches[Live.key(player)]

    /** Whether an AI has [p]'s controls now: a running co-pilot session, or a headless agent its player has not paused. */
    private fun running(p: Player) = if (p.session is AgentSession) paused(p) == false else Copilot.session(p.username)?.state == "running"

    /** A headless agent's pause (null: not one, or not watched). An agent run's (platform.accounts.AgentRuns) as this
     *  world last heard it: no database on the game thread. */
    private fun paused(p: Player): Boolean? = if (p.session !is AgentSession || !platform.live.Watch.watched(p)) null
        else platform.accounts.AgentRuns.known(platform.accounts.AgentRuns.id(p.username, platform.accounts.Characters.here()))?.cmd == platform.accounts.AgentRuns.Cmd.PAUSE

    /** What each headless agent said lately (`say`), newest last: a watched one's narration (a co-pilot's is its session's lines). */
    private val said = ConcurrentHashMap<String, ArrayDeque<Map<String, Any?>>>()

    /** PlayerMcp's `say`: [line] of [player]'s AI. */
    fun said(player: String, line: String) {
        val q = said.computeIfAbsent(Live.key(player)) { ArrayDeque() }
        synchronized(q) { q.addLast(mapOf("t" to System.currentTimeMillis(), "text" to line)); while (q.size > SAID) q.removeFirst() }
    }

    private fun watch(p: Player): Watch {
        val key = Live.key(p.username)
        watches[key]?.takeIf { it.player === p }?.let { return it }
        return Watch(p, held(p), System.currentTimeMillis()).also { watches[key] = it }
    }

    // ---- what the AI does (the engine's hooks) ----

    /** Copilot.mark: a packet the agent layer sends for [p] while its session runs, as the click it is. */
    fun acted(p: Player, pkt: Packet) {
        if (p.session is AgentSession && !platform.live.Watch.watched(p)) return // a character with no client has nobody watching unless a watcher does
        val w = watch(p)
        val z = p.location.z
        when (pkt) {
            is Packet.WorldspaceWalk -> w.add("walk", "Walk here", "", Location(pkt.destX, pkt.destY, z))
            is Packet.MinimapWalk -> w.add("walk", "Walk here", "", Location(pkt.destX, pkt.destY, z))
            is Packet.NpcAction -> npc(pkt.npcIndex)?.let { npc ->
                val shown = npc.getShownNPC(p)
                w.add("npc", shown.interaction[pkt.optIndex]?.name ?: "Click", shown.name, npc.location, npc = pkt.npcIndex, id = shown.id)
            }
            is Packet.SceneryAction -> RegionManager.getObject(pkt.x, pkt.y, z, pkt.id, -1)?.getChild(p).let { o ->
                w.add("object", o?.interaction?.get(pkt.optIndex)?.name ?: "Click", o?.name ?: "", Location(pkt.x, pkt.y, z), id = pkt.id)
            }
            is Packet.GroundItemAction -> {
                val at = Location(pkt.x, pkt.y, z)
                w.add("ground", GroundItemManager.get(pkt.id, at, p)?.interaction?.get(pkt.optIndex)?.name ?: "Take", ItemDefinition.forId(pkt.id).name, at, id = pkt.id)
            }
            is Packet.PlayerAction -> other(pkt.otherIndex)?.let { o ->
                w.add("player", o.interaction[pkt.optIndex]?.name ?: "Click", o.username.replace('_', ' '), o.location)
            }
            is Packet.ItemAction -> w.add("item", p.inventory[pkt.slot]?.takeIf { it.id == pkt.itemId }?.interaction?.get(pkt.optIndex)?.name ?: "Use",
                ItemDefinition.forId(pkt.itemId).name, p.location, id = pkt.itemId)
            is Packet.UseWithItem -> w.add("item", "Use", "${name(pkt.usedId)} on ${name(pkt.usedWithId)}", p.location, id = pkt.usedId)
            is Packet.UseWithNpc -> npc(pkt.npcIndex)?.let { npc ->
                w.add("npc", "Use", "${name(pkt.itemId)} on ${npc.getShownNPC(p).name}", npc.location, npc = pkt.npcIndex, id = npc.getShownNPC(p).id)
            }
            is Packet.UseWithScenery -> w.add("object", "Use", "${name(pkt.itemId)} on ${RegionManager.getObject(pkt.x, pkt.y, z, pkt.sceneryId, -1)?.getChild(p)?.name ?: "it"}",
                Location(pkt.x, pkt.y, z), id = pkt.sceneryId)
            is Packet.UseWithGroundItem -> w.add("ground", "Use", "${name(pkt.usedId)} on ${name(pkt.withId)}", Location(pkt.x, pkt.y, z), id = pkt.withId)
            is Packet.UseWithPlayer -> other(pkt.otherIndex)?.let { o -> w.add("player", "Use", "${name(pkt.itemId)} on ${o.username.replace('_', ' ')}", o.location) }
            is Packet.ComponentNpcAction -> npc(pkt.npcIndex)?.let { npc ->
                w.add("npc", "Cast on", npc.getShownNPC(p).name, npc.location, npc = pkt.npcIndex, id = npc.getShownNPC(p).id)
            }
            is Packet.ComponentSceneryAction -> w.add("object", "Cast on", RegionManager.getObject(pkt.x, pkt.y, z, pkt.sceneryId, -1)?.getChild(p)?.name ?: "it", Location(pkt.x, pkt.y, z), id = pkt.sceneryId)
            is Packet.ComponentGroundItemAction -> w.add("ground", "Cast on", name(pkt.itemId), Location(pkt.x, pkt.y, z), id = pkt.itemId)
            is Packet.ComponentPlayerAction -> other(pkt.otherIndex)?.let { o -> w.add("player", "Cast on", o.username.replace('_', ' '), o.location) }
            is Packet.ComponentItemAction -> w.add("item", "Cast on", name(pkt.itemId), p.location, id = pkt.itemId)
            else -> {}
        }
    }

    private fun name(id: Int) = ItemDefinition.forId(id).name
    private fun npc(i: Int) = if (i in 1 until core.ServerConstants.MAX_NPCS) Repository.npcs[i] else null
    private fun other(i: Int) = if (i in 1 until core.ServerConstants.MAX_PLAYERS) Repository.players[i] else null

    /** Copilot.gained: [amount] XP in [slot] reached [p] (the levels it makes are not yet the player's: Skills.addExperience). */
    fun gained(p: Player, slot: Int, amount: Double) {
        if (amount <= 0 || !running(p)) return
        val w = watches[Live.key(p.username)]?.takeIf { it.player === p } ?: return
        synchronized(w) { w.xp[slot] += amount }
        w.levels += maxOf(0, p.skills.getStaticLevelByExperience(slot) - p.skills.getStaticLevel(slot))
    }

    /** An NPC [p] killed (Agent's kill hook: the co-pilot's live agent hears its player's kills). */
    fun killed(p: Player, npc: String) {
        if (!running(p)) return
        watches[Live.key(p.username)]?.takeIf { it.player === p }?.kills?.merge(npc, 1, Int::plus)
    }

    // ---- the tick (Copilot.tick, on the game thread) ----

    fun tick(sessions: Collection<Copilot.Session>, now: Long = System.currentTimeMillis()) {
        ticks++
        for (s in sessions) {
            if (s.state != "running" && s.state != "paused") continue
            val p = Repository.getPlayerByName(s.player)?.takeIf { it.isActive && it.session !is AgentSession } ?: continue
            watch(p)
        }
        // a headless agent's character while a watcher shows it (platform.live.Watch): the same overlays as a co-pilot's
        for (w in platform.live.Watch.watchers()) {
            val p = w.target
            if (p.isActive && p.session is AgentSession) watch(p)
        }
        if (watches.isEmpty()) return
        val it = watches.entries.iterator()
        while (it.hasNext()) {
            val (key, w) = it.next()
            if (!w.player.isActive || Repository.getPlayerByName(key) !== w.player) { it.remove(); continue }
            val s = Copilot.session(key)
            val headless = paused(w.player)
            if (s?.state == "running" || headless == false) w.playedMs += now - w.tickedAt
            w.tickedAt = now
            if (now - w.readAt > READ_MS) continue
            if (ticks % HELD_EVERY == 0) w.held = held(w.player)
            w.view = if (headless != null) headlessView(key, w, headless, now) else view(key, w, s, now)
        }
    }

    /** Everything [p] holds by item (a note as its item): inventory, worn and bank. */
    fun held(p: Player): Map<Int, Long> {
        val out = HashMap<Int, Long>()
        for (c in listOf(p.inventory, p.equipment, p.bank)) for (item in c.toArray()) {
            if (item == null) continue
            val def = item.definition
            out.merge(if (def.isUnnoted) item.id else def.noteId, item.amount.toLong(), Long::plus)
        }
        return out
    }

    /** What is held now against [start]: each item that changed and by how much, the largest [ITEMS] changes. */
    fun change(start: Map<Int, Long>, now: Map<Int, Long>): Map<Int, Long> =
        (start.keys + now.keys).associateWith { (now[it] ?: 0L) - (start[it] ?: 0L) }.filterValues { it != 0L }
            .entries.sortedByDescending { Math.abs(it.value) }.take(ITEMS).associate { it.key to it.value }

    /** A walk's tiles down to their corners: the ends, and every tile where the direction changes. */
    fun corners(tiles: List<Location>): List<Location> {
        if (tiles.size <= 2) return tiles
        val out = ArrayList<Location>()
        out += tiles.first()
        for (i in 1 until tiles.size - 1) {
            val a = tiles[i - 1]; val b = tiles[i]; val c = tiles[i + 1]
            if (b.x - a.x != c.x - b.x || b.y - a.y != c.y - b.y || a.z != c.z) out += b
        }
        out += tiles.last()
        return out
    }

    /** The steps [p]'s walking queue holds: the engine's own path, the tiles the character really walks next. The queue's
     *  head is where the walk started (WalkingQueue.reset): only the steps still ahead count. */
    fun queued(p: Player): List<Location> =
        p.walkingQueue.queue.filter { it.x != p.location.x || it.y != p.location.y }.map { Location(it.x, it.y, p.location.z) }

    /**
     * The tiles a walk has ahead from [at]: the [queued] steps, then [plan]'s tiles past the one nearest where they end. A
     * trip walks its planned leg in spans the engine paths itself, so within a span the character takes the engine's
     * tiles, not the planner's: the line follows those, and the plan only beyond them.
     */
    fun ahead(at: Location, queued: List<Location>, plan: List<Location>): List<Location> {
        val end = queued.lastOrNull() ?: at
        val i = plan.indices.minByOrNull { maxOf(Math.abs(plan[it].x - end.x), Math.abs(plan[it].y - end.y)) } ?: return listOf(at) + queued
        return listOf(at) + queued + plan.drop(if (plan[i] == end) i + 1 else i)
    }

    /** The route [p] is walking: travel_to's trip, else the steps a walk (walk_to, a click) has queued. */
    fun route(p: Player): Map<String, Any?>? {
        val trip = platform.agent.nav.Nav.route(p)
        val pieces: List<List<Location>>
        val stops: List<Pair<Location, String?>>
        val goal: Location
        if (trip != null) { pieces = trip.pieces; stops = trip.stops; goal = trip.goal }
        else {
            val steps = queued(p)
            if (steps.isEmpty()) return null
            pieces = listOf(listOf(p.location) + steps); stops = emptyList(); goal = steps.last()
        }
        return drawn(goal, pieces, stops, POINTS)
    }

    /** A route as the client draws it: its [pieces] down to at most [max] corners, and its [stops]. */
    fun drawn(goal: Location, pieces: List<List<Location>>, stops: List<Pair<Location, String?>>, max: Int): Map<String, Any?> {
        val path = ArrayList<List<Int>>()
        for (piece in pieces) for ((i, l) in corners(piece).withIndex()) if (path.size < max) path += listOf(l.x, l.y, l.z, if (i == 0) 1 else 0)
        return linkedMapOf("dest" to listOf(goal.x, goal.y, goal.z), "path" to path,
            "stops" to stops.take(max).map { (l, label) -> linkedMapOf("x" to l.x, "y" to l.y, "z" to l.z, "label" to label) },
            "next" to stops.firstOrNull { it.second != null }?.second)
    }

    private fun view(key: String, w: Watch, s: Copilot.Session?, now: Long): Map<String, Any?> {
        val live = s != null && (s.state == "running" || s.state == "paused")
        return linkedMapOf(
            "active" to live, "state" to (s?.state ?: "stopped"), "goal" to s?.goal, "waiting" to Copilot.waiting.containsKey(key), "busy" to (live && Tools.busy(w.player).isNotEmpty()), // academy: acting (a swing, a walk, a fight): not "Thinking" between tool calls
            "said" to (s?.let { synchronized(it.lines) { it.lines.takeLast(SAID) } } ?: emptyList<Any>()),
            "actions" to w.actions().map { it.view() }, "route" to if (live) route(w.player) else null,
            "now" to now, "since" to w.since, "playedMs" to w.playedMs, "clicks" to w.clicks, "levels" to w.levels,
            "xp" to synchronized(w) { Skills.SKILL_NAME.indices.filter { w.xp[it] > 0 }.associate { Skills.SKILL_NAME[it] to Math.round(w.xp[it]) } },
            "kills" to w.kills.toMap(),
            "items" to change(w.start, w.held).mapKeys { it.key.toString() })
    }

    /** A watched headless agent's view, as a co-pilot session's: its run's goal and pause (AgentRuns), its `say` lines. */
    private fun headlessView(key: String, w: Watch, paused: Boolean, now: Long): Map<String, Any?> = linkedMapOf(
        "active" to true, "state" to (if (paused) "paused" else "running"), "headless" to true,
        "goal" to (platform.accounts.AgentRuns.known(platform.accounts.AgentRuns.id(key, platform.accounts.Characters.here()))?.goal ?: PlayerMcp.said(key)),
        "waiting" to false, "busy" to (!paused && Tools.busy(w.player).isNotEmpty()),
        "said" to (said[key]?.let { synchronized(it) { it.toList() } } ?: emptyList<Any>()),
        "actions" to w.actions().map { it.view() }, "route" to if (paused) null else route(w.player),
        "now" to now, "since" to w.since, "playedMs" to w.playedMs, "clicks" to w.clicks, "levels" to w.levels,
        "xp" to synchronized(w) { Skills.SKILL_NAME.indices.filter { w.xp[it] > 0 }.associate { Skills.SKILL_NAME[it] to Math.round(w.xp[it]) } },
        "kills" to w.kills.toMap(),
        "items" to change(w.start, w.held).mapKeys { it.key.toString() })

    /** GET /api/copilot/spectate: [player]'s view, or inactive; null when asked again within [MIN_READ_MS] (429). */
    fun read(player: String, now: Long = System.currentTimeMillis()): Map<String, Any?>? {
        val w = watches[Live.key(player)] ?: return mapOf("active" to false)
        if (now - w.readAt < MIN_READ_MS) return null
        w.readAt = now
        return w.view ?: mapOf("active" to false)
    }

    /** A test's reset. */
    internal fun clear() { watches.clear(); said.clear() }
}
