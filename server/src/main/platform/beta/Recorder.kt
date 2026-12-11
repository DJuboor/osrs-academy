package platform.beta

import core.api.LoginListener
import core.api.LogoutListener
import core.api.sendMessage
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.SceneryDefinition
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.net.packet.`in`.Packet
import java.util.concurrent.ConcurrentHashMap

/**
 * What Beta records of a player, on Beta only (disclosed on the login line and in the world list):
 * every menu action (its option, target, id and tile), walk, item action, item used on something, interface button and
 * dialogue choice, each with its tick; the game messages and the chat they got and sent; and their tile each tick it
 * changed. It is held in memory: the last [KEEP_MS] of each player, or everything since a test's Set up while one
 * runs, written nowhere unless the player files a report or a test's result, and dropped at logout. No other world
 * records anything but live's buffer ([live]).
 *
 * Live (world.action_buffer) keeps a report-only buffer: the same actions, no chat, messages,
 * commands or trail, each player's last [LIVE_MS] and always at least their last [LIVE_MIN], at most [LIVE_CAP], in
 * memory only. It goes with a bug report that player files (BugReports: repro.json) and nowhere else, and a logout drops
 * it ([ActionBuffer], which also says so at login). Beside it live keeps a snapshot of each player's state every
 * [SNAP_MS] (BugReports.setup's form), at most [SNAPS], so a report's replay starts from the newest one before the
 * buffer's first action and replays every action since ([start], [liveRepro]); they live and go with the buffer.
 *
 * From the actions and a setup it writes a repro script ([repro]): a list of agent-layer calls (`setup`, then each
 * action as its tool, `wait_event` for the long gaps, and `expect`: what the actions changed), which `deploy/issues/bugs.py
 * repro` replays on the dev world.
 */
object Recorder {
    const val KEEP_MS = 5 * 60_000L
    /** At most this many entries a list, whatever the test's length. */
    const val CAP = 20_000
    /** A gap between two actions of at least this many ticks is a wait_event in the script. */
    const val WAIT_GAP = 10
    /** The dialogue interfaces of 2 to 5 options: their child 2 is option 1 (530's 228, 230, 232, 234). */
    private val OPTIONS = setOf(228, 230, 232, 234)
    private const val INVENTORY = 149
    private const val WORN = 387

    const val LIVE_MS = 90_000L
    const val LIVE_MIN = 20
    const val LIVE_CAP = 300
    const val LIVE_LINE = "<col=a00000>Your last 90 seconds of actions go with a bug report you file, and nowhere else.</col>"
    const val SNAP_MS = 60_000L
    const val SNAPS = 3

    /** Live's buffer: a world with world.action_buffer that is not Beta (Beta records as it always has). */
    val live: Boolean get() = !Beta.on && ServerConfigParser.tomlData?.getBoolean("world.action_buffer") == true
    val on: Boolean get() = Beta.on || live

    class Book {
        val actions = ArrayDeque<Map<String, Any?>>()
        val messages = ArrayDeque<Map<String, Any?>>()
        val trail = ArrayDeque<Map<String, Any?>>()
        var last: Triple<Int, Int, Int>? = null
        /** Live: the next action's number (its entry's "n") and the snapshots, oldest first. */
        var n = 0L
        val snaps = ArrayDeque<Snap>()
        /** The items a random event gave or took (its reward is the event's, not the actions'): a script's `expect`
         *  leaves them out. [held] is the backpack and worn counts while one runs, [after] the ticks it is still watched. */
        val eventItems = HashSet<Int>()
        var held: Map<Int, Int>? = null
        var after = 0
    }

    /** A snapshot on live: [n] is the number of the first action after it, [setup] the player in setup form. */
    class Snap(val n: Long, val ms: Long, val setup: Map<String, Any?>)

    internal val books = ConcurrentHashMap<String, Book>()
    @Volatile var now: () -> Long = System::currentTimeMillis

    private fun key(p: Player) = p.username.lowercase().replace(' ', '_')

    private fun add(p: Player, list: Book.() -> ArrayDeque<Map<String, Any?>>, entry: Map<String, Any?>) {
        val b = books.getOrPut(key(p)) { Book() }
        synchronized(b) {
            val q = b.list()
            q.addLast(linkedMapOf<String, Any?>("tick" to GameWorld.ticks, "ms" to now()) + entry + (if (live) mapOf("n" to b.n++) else emptyMap<String, Any?>()))
            if (live) return keep(b)
            val keepFrom = Beta.runs[key(p)]?.startMs?.coerceAtMost(now() - KEEP_MS) ?: (now() - KEEP_MS)
            while (q.isNotEmpty() && ((q.first()["ms"] as Long) < keepFrom || q.size > CAP)) q.removeFirst()
        }
    }

    /** A packet the player's client sent (the game thread, before it is handled). */
    fun seen(pkt: Packet) {
        if (!on) return
        val p = when (pkt) {
            is Packet.ItemAction -> pkt.player; is Packet.NpcAction -> pkt.player; is Packet.SceneryAction -> pkt.player
            is Packet.GroundItemAction -> pkt.player; is Packet.UseWithItem -> pkt.player; is Packet.UseWithNpc -> pkt.player
            is Packet.UseWithScenery -> pkt.player; is Packet.UseWithGroundItem -> pkt.player; is Packet.IfAction -> pkt.player
            is Packet.ContinueOption -> pkt.player; is Packet.WorldspaceWalk -> pkt.player; is Packet.MinimapWalk -> pkt.player
            is Packet.InteractWalk -> pkt.player; is Packet.ChatMessage -> pkt.player; is Packet.PrivateMessage -> pkt.player
            is Packet.Command -> pkt.player
            else -> return
        }
        if (p.session is platform.agent.AgentSession) return // a resident or the harness: not a person's play
        action(pkt)?.takeIf { !live || it["kind"] != "command" }?.let { add(p, { actions }, it) }
        if (live) return // live's buffer: the actions alone
        if (pkt is Packet.PrivateMessage) add(p, { messages }, mapOf("kind" to "pm", "to" to pkt.username, "text" to pkt.message))
    }

    /** Public chat [from] anyone, a person, a resident or a bot (UpdateMasks, as it goes over their head): each person
     *  within 15 tiles on Beta has it in their record. */
    @JvmStatic fun chat(from: Player, text: String) {
        if (!Beta.on) return
        val line = mapOf("kind" to "chat", "from" to key(from), "text" to text)
        for (other in RegionManager.getLocalPlayers(from.location, 15)) if (other.session !is platform.agent.AgentSession) add(other, { messages }, line)
    }

    /** A game message sent to [p] (PacketDispatch.sendMessage). */
    @JvmStatic fun message(p: Player, text: String) {
        if (Beta.on && p.session !is platform.agent.AgentSession) add(p, { messages }, mapOf("kind" to "game", "text" to text))
    }

    /** Each tick: on Beta a player's tile when it changed; on live a snapshot of each player whose newest is [SNAP_MS] old. */
    fun tick() {
        if (!on) return
        events()
        if (live) return snapshots()
        for (p in Repository.players) {
            if (p == null || !p.isActive || p.session is platform.agent.AgentSession) continue
            val at = Triple(p.location.x, p.location.y, p.location.z)
            val b = books.getOrPut(key(p)) { Book() }
            if (b.last != at) { b.last = at; add(p, { trail }, mapOf("x" to at.first, "y" to at.second, "z" to at.third)) }
        }
    }

    /** Ticks a random event's reward is still watched for after its NPC has gone (a reward is handed over as it leaves). */
    const val EVENT_AFTER = 10

    /** Each tick: the items that change in a person's backpack or worn gear while a random event runs, and [EVENT_AFTER] after. */
    private fun events() {
        for (p in Repository.players) {
            if (p == null || !p.isActive || p.session is platform.agent.AgentSession) continue
            val running = p.getAttribute<Any?>(core.game.system.timer.impl.AntiMacro.EVENT_NPC, null) != null
            val b = books[key(p)] ?: if (running) books.getOrPut(key(p)) { Book() } else continue
            synchronized(b) {
                if (running) b.after = EVENT_AFTER else if (b.held == null) return@synchronized else if (--b.after <= 0) { b.held = null; return@synchronized }
                val now = HashMap<Int, Int>()
                for (c in listOf(p.inventory, p.equipment)) for (it in c.toArray()) if (it != null) now.merge(it.id, it.amount, Int::plus)
                b.held?.let { was -> (was.keys + now.keys).filterTo(b.eventItems) { was[it] != now[it] } }
                b.held = now
            }
        }
    }

    /** The items random events gave or took from [p] while recorded. */
    fun eventItems(p: Player): Set<Int> = books[key(p)]?.let { synchronized(it) { it.eventItems.toSet() } } ?: emptySet()

    fun drop(p: Player) { books.remove(key(p)) }

    /** [p]'s record from [from] (ms) on: actions, messages, trail. */
    fun take(p: Player, from: Long = 0): Map<String, List<Map<String, Any?>>> {
        val b = books[key(p)] ?: return mapOf("actions" to emptyList(), "messages" to emptyList(), "trail" to emptyList())
        return synchronized(b) { mapOf("actions" to b.actions.filter { (it["ms"] as Long) >= from }, "messages" to b.messages.filter { (it["ms"] as Long) >= from },
            "trail" to b.trail.filter { (it["ms"] as Long) >= from }) }
    }

    /** How many of [q]'s oldest actions are before live's window: the last [LIVE_MS], at least the last [LIVE_MIN], at most [LIVE_CAP]. */
    private fun outside(q: ArrayDeque<Map<String, Any?>>): Int {
        var i = 0
        while (q.size - i > LIVE_CAP || (q.size - i > LIVE_MIN && (q[i]["ms"] as Long) < now() - LIVE_MS)) i++
        return i
    }

    /** Live's window alone. */
    private fun trim(q: ArrayDeque<Map<String, Any?>>) = repeat(outside(q)) { q.removeFirst() }

    private val Map<String, Any?>.n get() = this["n"] as Long

    /**
     * Live's book kept to what a report uses: the window, the snapshot a replay starts from (the newest before the
     * window's first action) and every action since it; of the later snapshots the newest, [SNAPS] in all. Past twice
     * [LIVE_CAP] actions the oldest go, and with each the snapshots before it (a replay from one would miss it).
     */
    private fun keep(b: Book) {
        val q = b.actions
        val s = b.snaps
        val w = outside(q)
        val first = q.getOrNull(w)?.n ?: b.n
        while (s.size > 1 && s[1].n <= first) s.removeFirst()
        val from = s.firstOrNull()?.n?.takeIf { it <= first } ?: Long.MAX_VALUE
        repeat(w) { if (q.first().n < from) q.removeFirst() }
        while (q.size > 2 * LIVE_CAP) { val gone = q.removeFirst().n; while (s.isNotEmpty() && s.first().n <= gone) s.removeFirst() }
        while (s.size > SNAPS) s.removeAt(1)
    }

    /** Live: a snapshot of each person online whose newest is [SNAP_MS] old (or who has none), on the game thread. */
    private fun snapshots() {
        for (p in Repository.players) {
            if (p == null || !p.isActive || p.isArtificial || p.session is platform.agent.AgentSession) continue
            val b = books.getOrPut(key(p)) { Book() }
            if (synchronized(b) { b.snaps.lastOrNull()?.let { now() - it.ms < SNAP_MS } } == true) continue
            val setup = platform.live.BugReports.setup(p)
            synchronized(b) { b.snaps.addLast(Snap(b.n, now(), setup)); keep(b) }
        }
    }

    /** Live: the snapshot a replay of [p]'s report starts from and every action since it; null with no snapshot yet. */
    fun start(p: Player): Pair<Snap, List<Map<String, Any?>>>? {
        val b = books[key(p)]?.takeIf { live } ?: return null
        return synchronized(b) {
            keep(b)
            b.snaps.firstOrNull()?.let { s -> s to b.actions.filter { it.n >= s.n } }
        }
    }

    /** [p]'s live buffer as a report takes it: the window as of now. */
    fun buffer(p: Player): List<Map<String, Any?>> {
        val b = books[key(p)] ?: return emptyList()
        return synchronized(b) { ArrayDeque(b.actions).also(::trim).toList() }
    }

    private fun itemName(id: Int) = ItemDefinition.forId(id)?.name ?: "item $id"

    /** A packet as an action entry: what it was, with names resolved now (they may be gone later); null for no action. */
    fun action(pkt: Packet): Map<String, Any?>? = when (pkt) {
        is Packet.NpcAction -> Repository.npcs[pkt.npcIndex]?.let { n ->
            mapOf("kind" to "npc", "option" to n.interaction[pkt.optIndex]?.name, "target" to n.name, "id" to n.id, "x" to n.location.x, "y" to n.location.y, "z" to n.location.z) }
        is Packet.SceneryAction -> {
            val s = RegionManager.getObject(pkt.x, pkt.y, pkt.player.location.z, pkt.id, -1)
            mapOf("kind" to "scenery", "option" to s?.interaction?.get(pkt.optIndex)?.name, "target" to (s?.name ?: SceneryDefinition.forId(pkt.id)?.name), "id" to pkt.id,
                "x" to pkt.x, "y" to pkt.y, "z" to pkt.player.location.z)
        }
        is Packet.GroundItemAction -> mapOf("kind" to "ground", "option" to (ItemDefinition.forId(pkt.id)?.groundOptions?.getOrNull(pkt.optIndex) ?: "Take"),
            "target" to itemName(pkt.id), "id" to pkt.id, "x" to pkt.x, "y" to pkt.y, "z" to pkt.player.location.z)
        is Packet.ItemAction -> mapOf("kind" to "item", "option" to Item(pkt.itemId).interaction[pkt.optIndex]?.name, "item" to itemName(pkt.itemId), "id" to pkt.itemId,
            "slot" to pkt.slot, "interface" to pkt.iface, "component" to pkt.child, "optIndex" to pkt.optIndex)
        is Packet.UseWithItem -> mapOf("kind" to "use", "item" to itemName(pkt.usedId), "id" to pkt.usedId, "target" to itemName(pkt.usedWithId), "targetId" to pkt.usedWithId)
        is Packet.UseWithNpc -> Repository.npcs[pkt.npcIndex]?.let { n ->
            mapOf("kind" to "use", "item" to itemName(pkt.itemId), "id" to pkt.itemId, "target" to n.name, "targetId" to n.id, "x" to n.location.x, "y" to n.location.y) }
        is Packet.UseWithScenery -> mapOf("kind" to "use", "item" to itemName(pkt.itemId), "id" to pkt.itemId, "target" to SceneryDefinition.forId(pkt.sceneryId)?.name,
            "targetId" to pkt.sceneryId, "x" to pkt.x, "y" to pkt.y)
        is Packet.UseWithGroundItem -> mapOf("kind" to "use", "item" to itemName(pkt.usedId), "id" to pkt.usedId, "target" to itemName(pkt.withId), "targetId" to pkt.withId, "x" to pkt.x, "y" to pkt.y)
        is Packet.IfAction -> mapOf("kind" to "button", "interface" to pkt.iface, "component" to pkt.child, "option" to pkt.optIndex, "slot" to pkt.slot, "item" to pkt.itemId, "opcode" to pkt.opcode)
        is Packet.ContinueOption -> mapOf("kind" to "dialogue", "interface" to pkt.iface, "component" to pkt.child, "choice" to if (pkt.iface in OPTIONS) pkt.child - 1 else null)
        is Packet.WorldspaceWalk -> walk(pkt.player, pkt.destX, pkt.destY)
        is Packet.MinimapWalk -> walk(pkt.player, pkt.destX, pkt.destY)
        is Packet.InteractWalk -> null // the action that follows it walks there itself
        is Packet.Command -> mapOf("kind" to "command", "text" to pkt.commandLine)
        else -> null
    }

    private fun walk(p: Player, x: Int, y: Int) = mapOf("kind" to "walk", "x" to x, "y" to y, "z" to p.location.z, "fromX" to p.location.x, "fromY" to p.location.y)

    // ---- the repro script ----

    /** One action as an agent-layer call ({tool, args}); null when it has no tool (a command). */
    fun call(a: Map<String, Any?>): Map<String, Any?>? {
        fun c(tool: String, vararg args: Pair<String, Any?>) = mapOf("tool" to tool, "args" to linkedMapOf(*args).filterValues { it != null })
        return when (a["kind"]) {
            "npc", "scenery", "ground" -> c("interact", "target" to if (a["kind"] == "scenery") "${a["target"]} (${a["id"]})" else a["target"], "option" to a["option"], "x" to a["x"], "y" to a["y"])
            "item" -> if (a["interface"] == INVENTORY || a["interface"] == WORN) c("inventory_option", "item" to a["item"], "option" to a["option"])
                else c("press_button", "interface" to a["interface"], "component" to a["component"], "option" to a["optIndex"], "slot" to a["slot"], "item" to a["id"])
            "use" -> c("use_item", "item" to a["item"], "target" to a["target"], "x" to a["x"], "y" to a["y"])
            "button" -> c("press_button", "interface" to a["interface"], "component" to a["component"], "option" to a["option"], "slot" to a["slot"], "item" to a["item"])
            "dialogue" -> if (a["choice"] != null) c("dialogue_choose", "option" to a["choice"].toString()) else c("dialogue_continue")
            "walk" -> {
                val far = maxOf(Math.abs((a["x"] as Int) - (a["fromX"] as Int)), Math.abs((a["y"] as Int) - (a["fromY"] as Int))) > 25
                c(if (far) "travel_to" else "walk_to", "x" to a["x"], "y" to a["y"])
            }
            else -> null
        }
    }

    /**
     * The repro script: `setup` ([setup], the state the actions began from), each action's call with a `wait_event` of
     * the gap before it when the player waited [WAIT_GAP] ticks or more, and `expect`: what differs between [before] and
     * [after] (BugReports.state's views), so a replay that ends the same reproduces it; the items in [ignore] (a random
     * event's, [eventItems]) are left out of it and listed as its `ignore`, which the replay leaves out of what it sees.
     */
    fun repro(setup: Map<String, Any?>?, actions: List<Map<String, Any?>>, before: Map<String, Any?>?, after: Map<String, Any?>?, ignore: Set<Int> = emptySet()): List<Map<String, Any?>> {
        val out = ArrayList<Map<String, Any?>>()
        if (setup != null) out.add(mapOf("tool" to "setup", "args" to setup))
        var tick: Int? = null
        for (a in actions) {
            val call = call(a) ?: continue
            val t = a["tick"] as Int
            if (tick != null && t - tick >= WAIT_GAP) out.add(mapOf("tool" to "wait_event", "args" to mapOf("maxTicks" to t - tick)))
            out.add(call)
            tick = t
        }
        if (before != null && after != null) leaveOut(expect(before, after), ignore).takeIf { it.isNotEmpty() }?.let { out.add(mapOf("tool" to "expect", "args" to it)) }
        return out
    }

    /** [e] without the items in [ignore], which it lists as `ignore` when one of them was in it. */
    private fun leaveOut(e: Map<String, Any?>, ignore: Set<Int>): Map<String, Any?> {
        if (ignore.isEmpty()) return e
        val out = LinkedHashMap(e)
        var left = false
        for (k in listOf("inventory", "equipment")) (e[k] as? List<*>)?.let { rows ->
            val kept = rows.filter { (it as Map<*, *>)["id"] !in ignore }
            if (kept.size != rows.size) left = true
            out[k] = kept
        }
        if (left) out["ignore"] = ignore.sorted()
        return out
    }

    /**
     * Live's repro script for [p]'s report: `setup` the snapshot it starts from ([start]), the actions since, and `expect`
     * [after] (BugReports.state at the report): its position and containers, and the quest stages and saved varps that
     * changed since the snapshot. With no snapshot yet: set up as [after], the window, no expect.
     */
    @Suppress("UNCHECKED_CAST")
    fun liveRepro(p: Player, after: Map<String, Any?>): List<Map<String, Any?>> {
        val (snap, actions) = start(p) ?: return repro(after["setup"] as Map<String, Any?>?, buffer(p), null, null)
        val s = snap.setup
        val before = mapOf("x" to s["x"], "y" to s["y"], "z" to s["z"], "inventory" to s["inventory"], "equipment" to s["worn"], "quests" to s["quests"], "setup" to s)
        val e = linkedMapOf<String, Any?>("x" to after["x"], "y" to after["y"], "z" to after["z"], "inventory" to items(after["inventory"]), "equipment" to items(after["equipment"]))
        e.putAll(expect(before, after))
        return repro(s, actions, null, null) + mapOf("tool" to "expect", "args" to leaveOut(e, eventItems(p)))
    }

    private fun items(v: Any?) = (v as? List<*>).orEmpty().map { (it as Map<*, *>).let { m -> mapOf("id" to m["id"], "count" to m["count"]) } }

    /** What changed from [before] to [after]: the position, the containers, quest stages and saved varps, as [after] has them. */
    fun expect(before: Map<String, Any?>, after: Map<String, Any?>): Map<String, Any?> {
        val e = linkedMapOf<String, Any?>()
        if (listOf("x", "y", "z").any { before[it] != after[it] }) { e["x"] = after["x"]; e["y"] = after["y"]; e["z"] = after["z"] }
        for (k in listOf("inventory", "equipment")) if (items(before[k]) != items(after[k])) e[k] = items(after[k])
        val q0 = before["quests"] as? Map<*, *> ?: emptyMap<Any, Any>(); val q1 = after["quests"] as? Map<*, *> ?: emptyMap<Any, Any>()
        (q0.keys + q1.keys).filter { q0[it] != q1[it] }.takeIf { it.isNotEmpty() }?.let { ks -> e["quests"] = ks.associate { it.toString() to (q1[it] ?: 0) } }
        // the saved varps only (the setup form's): the client's own (tabs, a bank's counters) change with every session
        fun saved(s: Map<String, Any?>) = (s["setup"] as? Map<*, *>)?.get("varps") as? Map<*, *> ?: emptyMap<Any, Any>()
        val v0 = saved(before); val v1 = saved(after)
        (v0.keys + v1.keys).filter { v0[it] != v1[it] }.takeIf { it.isNotEmpty() }?.let { ks -> e["varps"] = ks.associate { it.toString() to (v1[it] ?: 0) } }
        return e
    }

    /** A script's steps in words, for Help reproduce: each call but the setup and expect, at most [max]. */
    fun describe(script: List<Map<*, *>>, max: Int = 12): List<String> {
        val words = script.mapNotNull { c ->
            val a = c["args"] as? Map<*, *> ?: emptyMap<Any, Any>()
            fun at() = if (a["x"] != null) " at ${a["x"]}, ${a["y"]}" else ""
            when (c["tool"]) {
                "interact" -> "${a["option"] ?: "Click"} ${a["target"].toString().replace(Regex(" \\(\\d+\\)$"), "")}${at()}."
                "inventory_option" -> "${a["option"] ?: "Use"} ${a["item"]}."
                "use_item" -> "Use ${a["item"]} on ${a["target"]}."
                "walk_to", "travel_to" -> "Walk to ${a["x"]}, ${a["y"]}."
                "press_button" -> "Press button ${a["interface"]}:${a["component"]}${a["item"]?.takeIf { it != -1 }?.let { " on item $it" } ?: ""}."
                "dialogue_choose" -> "Choose option ${a["option"]}."
                "dialogue_continue" -> "Continue the dialogue."
                "wait_event" -> "Wait ${a["maxTicks"]} ticks."
                else -> null
            }
        }
        // a run of the same line is one line with a count
        val merged = ArrayList<String>()
        var i = 0
        while (i < words.size) {
            var j = i
            while (j + 1 < words.size && words[j + 1] == words[i]) j++
            merged.add(if (j > i) words[i].removeSuffix(".") + " (${j - i + 1} times)." else words[i])
            i = j + 1
        }
        return if (merged.size <= max) merged else merged.take(max - 1) + "... and ${merged.size - max + 1} more."
    }
}

/** Live's buffer: the login line says what it holds and what it is for; a logout drops it. */
class ActionBuffer : LoginListener, LogoutListener {
    override fun login(player: Player) { if (Recorder.live && player.session !is platform.agent.AgentSession) sendMessage(player, Recorder.LIVE_LINE) }
    override fun logout(player: Player) { if (Recorder.live) Recorder.drop(player) }
}
