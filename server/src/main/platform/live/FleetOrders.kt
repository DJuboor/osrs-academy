package platform.live

import com.sun.net.httpserver.HttpExchange
import core.ServerConstants
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.repository.Repository
import org.json.simple.JSONValue
import platform.accounts.AgentRuns
import platform.accounts.Characters
import platform.agent.AgentSession
import platform.agent.Agents
import platform.agent.Copilot
import platform.agent.Fights
import platform.agent.Knowledge
import platform.agent.PlayerMcp
import platform.agent.Tools
import platform.agent.nav.Nav
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * The Fleet view's Command page: one account's characters in this world as a list ([board]), and its player's orders to
 * several of them at once ([order]). An order reaches a character by whatever plays it: a co-pilot session at a client
 * (Copilot), an agent run (AgentRuns: told at its next beat), or any MCP client playing it with no game client, which
 * has neither. That last kind is held here: while a character is held ([Hold]) its driver's actions are refused as
 * "paused" (PlayerMcp) and its copilot_wait parks; what its player tells it rides on its next result.
 */
object FleetOrders {
    /** A held character: [text] is the line the board shows; [to] the tile it is being walked to; [stopped]: its AI was let go. */
    class Hold(@Volatile var text: String, @Volatile var to: Location? = null, val run: Boolean = false, val stopped: Boolean = false, val at: Long = System.currentTimeMillis())
    /** A question an AI asked its player with `ask`. */
    class Question(val text: String, val at: Long)
    /** A character whose AI stopped calling and which left the world for it: where it last stood. */
    class Gone(val at: Location, val since: Long)

    private val holds = ConcurrentHashMap<String, Hold>()
    private val words = ConcurrentHashMap<String, MutableList<String>>()
    /** Resumed since its AI last waited: the next copilot_wait says so. */
    private val resumed = ConcurrentHashMap.newKeySet<String>()
    private val questions = ConcurrentHashMap<String, Question>()
    private val gone = ConcurrentHashMap<String, Gone>()

    const val ORDER_MAX = 50
    const val TEXT_MAX = 200
    private const val WORDS_MAX = 20
    /** An AI silent, or its character idle, this long needs its player. */
    const val QUIET_MS = 180_000L
    const val IDLE_S = 120L
    /** How long a stopped character's AI may not simply log it in again, and how long one that went quiet stays on the board. */
    const val STOPPED_MS = 2 * 60_000L
    const val GONE_MS = 60 * 60_000L
    /** A walk ends at most this many trips after it began (a trip is [TRIP_TICKS] at most). */
    private const val TRIPS = 40
    private const val TRIP_TICKS = 200
    val ORDERS = setOf("pause", "resume", "stop", "tell", "send", "retreat")

    private fun key(name: String) = Live.key(name)

    /** [name]'s hold; one that stopped its AI ends by itself. */
    fun held(name: String, now: Long = System.currentTimeMillis()): Hold? {
        val k = key(name)
        val h = holds[k] ?: return null
        if (h.stopped && now - h.at > STOPPED_MS) { holds.remove(k, h); return null }
        return h
    }

    // ---- the AI's side (PlayerMcp) ----

    /** Why [name]'s AI may not act now ({code, message}), or null. */
    fun refusal(name: String): Pair<String, String>? = held(name)?.let {
        if (it.stopped) "stopped" to "stopped by your player: stop playing ${key(name)}"
        else "paused" to "paused by your player; call copilot_wait to wait for them"
    }

    /** What its player told [name]'s AI since it last heard, while it is free to act. */
    fun heard(name: String): List<String> {
        val k = key(name)
        if (holds.containsKey(k)) return emptyList()
        return words[k]?.let { l -> synchronized(l) { l.toList().also { l.clear() } } }.orEmpty()
    }

    /** copilot_wait's answer for a [name] held, just freed or told something, or null for none of these; [out]: the wait is over. */
    fun waited(name: String, out: Boolean): Map<String, Any?>? {
        val k = key(name)
        val h = held(k)
        if (h != null && !out) return null
        val goal = PlayerMcp.said(k).orEmpty()
        if (h != null) return mapOf("state" to (if (h.stopped) "stopped" else "paused"), "goal" to goal, "instructions" to emptyList<String>(),
            "next" to if (h.stopped) "stopped by your player: stop playing" else "paused by your player: call copilot_wait again to wait for them")
        val was = resumed.remove(k)
        val told = heard(k)
        if (!was && told.isEmpty()) return null
        return mapOf("state" to "running", "goal" to goal, "instructions" to told, "next" to if (was) "resumed: carry on from where your character stands" else "do what they say, then go on")
    }

    /** `ask`: a question for the player, on the board until they answer. */
    fun ask(name: String, text: String): Map<String, Any?> {
        val line = Tools.ascii(text).replace(Regex("\\s+"), " ").trim().take(TEXT_MAX)
        if (line.isEmpty()) return mapOf("ok" to false, "why" to "ask something")
        questions[key(name)] = Question(line, System.currentTimeMillis())
        return mapOf("ok" to true, "next" to "their answer comes after a tool result as \"your player says: \", or from copilot_wait; carry on meanwhile if you can")
    }

    /** [name]'s player spoke to its AI: its question is answered. */
    fun answered(name: String) { questions.remove(key(name)) }

    /** [p] left the world because its AI went quiet: the board keeps it a while. */
    fun wentQuiet(p: Player) { gone[key(p.username)] = Gone(p.location, System.currentTimeMillis()) }

    /** [name] is let go for good (its AI logged it out, or its player took it back). */
    fun left(name: String) { val k = key(name); questions.remove(k); words.remove(k); resumed.remove(k) }

    // ---- the orders ----

    /**
     * [what] for each of [names] (this account's, in this world): {done: names, refused: {name: why}}. Off the game
     * thread (an agent run's word goes to the database).
     */
    fun order(account: String, names: List<String>, what: String, text: String = "", to: Location? = null): Map<String, Any?> {
        val done = ArrayList<String>(); val refused = LinkedHashMap<String, String>()
        val all = names.distinct()
        // several sent to one tile stand about it, not each on it
        val reach = Math.ceil(Math.sqrt(all.size.toDouble())).toInt().coerceIn(3, 8)
        val runs = AgentRuns.of(account).map { it.character }.toSet()
        // side by side: each takes a tick or two of the game's, which many share
        all.map { n -> n to pool.submit(java.util.concurrent.Callable { try { one(account, key(n), what, text, to, reach, runs) } catch (e: Exception) { e.message ?: "it did not work" } }) }
            .forEach { (n, f) -> val why = f.get(); if (why == null) done.add(n) else refused[n] = why }
        return mapOf("order" to what, "done" to done, "refused" to refused)
    }

    private val pool = java.util.concurrent.ThreadPoolExecutor(ORDER_MAX, ORDER_MAX, 30, TimeUnit.SECONDS, java.util.concurrent.LinkedBlockingQueue()) { r ->
        Thread(r, "fleet-orders").also { it.isDaemon = true } }.also { it.allowCoreThreadTimeOut(true) }

    private fun one(account: String, k: String, what: String, text: String, to: Location?, reach: Int, runs: Set<String>): String? {
        val run = AgentRuns.id(k, Characters.here()).takeIf { it in runs }
        fun tell(cmd: AgentRuns.Cmd) { if (run != null) AgentRuns.command(account, run, cmd) }
        val s = Copilot.session(k)?.takeIf { it.state == "running" || it.state == "paused" }
        val p = Repository.getPlayerByName(k)?.takeIf { it.isActive }
        val headless = p?.session is AgentSession
        if (what == "resume" && p == null) { // held, and gone from the world since
            gone.remove(k)
            return if (holds.remove(k) != null) null else "it is not in this world"
        }
        if (what == "stop" && p == null && gone.remove(k) != null) { holds.remove(k); return null }
        if (p == null) return "it is not in this world"
        if (s == null && !headless) return "no AI plays it now"
        when (what) {
            "pause" -> { hold(p, s, "Paused by you"); tell(AgentRuns.Cmd.PAUSE) }
            "resume" -> {
                release(k)
                if (s != null) game { Copilot.resume(s) }
                tell(AgentRuns.Cmd.NONE)
            }
            "stop" -> {
                Fights.stop(k)
                answered(k)
                tell(AgentRuns.Cmd.STOP)
                if (headless) holds[k] = Hold("Stopped by you", stopped = true) else holds.remove(k)
                PlayerMcp.letGo(k, Characters.here())
                if (s != null && !s.own) game { Copilot.end(s, "stopped by the owner") }
            }
            "tell" -> {
                val line = Tools.ascii(text).trim().take(TEXT_MAX)
                if (line.isEmpty()) return "say something"
                if (s == null && !PlayerMcp.hears(k)) return "its script reads no messages"
                answered(k)
                when {
                    s != null -> { holds.remove(k); game { Copilot.instruct(s, line) } }
                    else -> {
                        if (run == null || !AgentRuns.say(account, run, line))
                            words.computeIfAbsent(k) { ArrayList() }.let { l -> synchronized(l) { if (l.size < WORDS_MAX) l.add(line) } }
                        if (release(k)) tell(AgentRuns.Cmd.NONE)
                    }
                }
            }
            "send" -> {
                if (Nav.planner == null) return "the world is still starting; try again shortly"
                hold(p, s, "Walking where you sent it", to ?: return "say where"); walk(k, reach)
            }
            "retreat" -> {
                if (Nav.planner == null) return "the world is still starting; try again shortly"
                val banks = game { (Knowledge.places("bank", p.location.let { Knowledge.From(it.x, it.y, it.z) }, 6)["bank"] as List<*>).map { it as Map<*, *> } }
                val tiles = banks.map { Location.create(it["x"] as Int, it["y"] as Int, it["z"] as Int) }
                val costs = game { Nav.walkCosts(p.location, tiles, p) }.get(10, TimeUnit.SECONDS)
                val i = tiles.indices.filter { costs[it] >= 0 }.minByOrNull { costs[it] } ?: return "it knows no way to a bank from there"
                hold(p, s, "Retreating to the bank", tiles[i], run = true); walk(k, 3)
            }
            else -> return "no such order"
        }
        return null
    }

    private fun <T> game(block: () -> T): T = Agents.onGame(block).get(10, TimeUnit.SECONDS)

    /** [p] held where it stands: its AI's walk, action and fight end. */
    private fun hold(p: Player, s: Copilot.Session?, text: String, to: Location? = null, run: Boolean = false) {
        val k = key(p.username)
        Fights.stop(k)
        holds[k] = Hold(text, to, run)
        game {
            if (s != null) Copilot.pause(s, "paused by the owner")
            if (Nav.planner != null) Nav.halt(p, "your player gave an order")
            p.pulseManager.clear(); p.walkingQueue.reset()
        }
    }

    /** Whether [p] is on its way where its player sent it: it walks on when hit and does not hit back. */
    @JvmStatic fun walks(p: Player): Boolean = holds.isNotEmpty() && holds[key(p.username)]?.to != null

    /** [name] is free again: whether it was held. */
    fun release(name: String): Boolean {
        val k = key(name)
        val was = holds.remove(k) ?: return false
        if (was.to != null) Agents.onGame { Repository.getPlayerByName(k)?.let { if (Nav.planner != null) Nav.halt(it, "your player let it go on") } }
        if (Copilot.session(k)?.state != "paused") resumed.add(k) // a session says so itself
        return true
    }

    /** Walks [k] to its hold's tile, trip after trip, until it is there, there is no way, or the hold ends or changes. */
    private fun walk(k: String, reach: Int, left: Int = TRIPS) {
        val h = holds[k] ?: return
        val to = h.to ?: return
        Agents.onGame { Repository.getPlayerByName(k)?.takeIf { it.isActive }?.let { Nav.travel(it, to, TRIP_TICKS, reach, h.run, ordered = true) } }.whenComplete { trip, _ ->
            trip?.whenComplete { r, _ ->
                if (holds[k] !== h) return@whenComplete
                when {
                    r == null -> h.end("Stopped on the way")
                    r.result == "arrived" -> h.end("Waiting where you sent it")
                    r.result == "in_progress" && left > 1 -> walk(k, reach, left - 1)
                    else -> h.end("Can't get there: ${r.reason ?: r.result}".take(TEXT_MAX))
                }
            }
        }
    }

    private fun Hold.end(line: String) { text = line; to = null }

    // ---- the board ----

    /** What about a character needs its player, the most urgent first: danger, ask, idle, quiet; null: nothing. */
    fun need(danger: Boolean, asks: Boolean, ai: Boolean, held: Boolean, idleS: Long, silentMs: Long): String? = when {
        danger -> "danger"
        asks -> "ask"
        !ai || held -> null
        silentMs >= QUIET_MS -> "quiet"
        idleS >= IDLE_S -> "idle"
        else -> null
    }

    /** The Command page's feed: each of [names] in this world, and those that left it with their AI silent or held. On the game thread. */
    fun board(names: List<String>, now: Long = System.currentTimeMillis()): List<Map<String, Any?>> {
        val vitals = Watch.vitals(names)
        return names.distinct().mapNotNull { n ->
            val k = key(n)
            val p = Repository.getPlayerByName(k)?.takeIf { it.isActive }
            val h = held(k, now)?.takeIf { p != null || !it.stopped }
            if (p == null) {
                val g = gone[k]?.takeIf { if (now - it.since < GONE_MS) true else { gone.remove(k); false } }
                if (g == null && h == null) return@mapNotNull null
                return@mapNotNull linkedMapOf("name" to k, "here" to false, "ai" to true, "held" to (h != null),
                    "x" to g?.at?.x, "y" to g?.at?.y, "z" to g?.at?.z, "place" to g?.let { placeName(it.at) },
                    "need" to if (h == null) "quiet" else null, "silent" to g?.let { (now - it.since) / 1000 }, "line" to (h?.text ?: "Left the world: its AI went quiet"))
            }
            gone.remove(k)
            val at = p.location
            val v = vitals[n].orEmpty()
            val ai = Watch.aiPlays(p)
            val s = Copilot.session(k)?.takeIf { it.state == "running" || it.state == "paused" }
            val held = h != null || s?.state == "paused"
            val q = questions[k]
            val idle = Agents.get(k)?.idle?.view(now, ServerConstants.TICK_MS).orEmpty()
            val idleS = (idle["idleNow"] as? Number)?.toLong() ?: 0L
            val last = PlayerMcp.lastCall(k)
            val silent = if (last == null) 0L else now - last
            val danger = FleetAlerts.danger(p.skills.lifepoints, p.skills.maximumLifepoints, p.skullManager.isWilderness)
            linkedMapOf<String, Any?>("name" to k, "here" to true, "x" to at.x, "y" to at.y, "z" to at.z, "place" to placeName(at),
                "ai" to ai, "held" to held, "need" to need(danger, q != null, ai, held, idleS, silent), "question" to q?.text,
                "hears" to PlayerMcp.hears(k), "fault" to PlayerMcp.fault(k),
                "foe" to p.properties.combatPulse.getVictim()?.takeIf { it.isActive }?.name, "silent" to silent / 1000,
                "idleNow" to idleS, "hourIdle" to idle["hourIdle"], "hourTicks" to idle["hourTicks"],
                "line" to (h?.text ?: if (s?.state == "paused") "Paused by you" else if (ai) Watch.line(k) else null)) + v
        }
    }

    private fun placeName(at: Location): String? = try { Knowledge.place(at)["name"]?.toString() } catch (e: Exception) { null }

    // ---- the player's groups ----

    const val GROUPS_MAX = 9
    const val GROUP_NAME_MAX = 14
    @Volatile var dir: () -> File = { File(ServerConstants.DATA_PATH ?: "data", "academy/fleet-groups") }
    private val saved = ConcurrentHashMap<String, List<Map<String, Any?>>>()

    /** [account]'s own groups, in order: [{name, characters}]. */
    @Suppress("UNCHECKED_CAST")
    fun groups(account: String): List<Map<String, Any?>> = saved.computeIfAbsent(key(account)) { a ->
        try { JSONValue.parse(File(dir(), "$a.json").readText()) as? List<Map<String, Any?>> } catch (e: Exception) { null } ?: emptyList()
    }

    /** Keeps [given] as [account]'s groups: its own characters only ([mine]), each in one group, no empty group. */
    @Synchronized fun keepGroups(account: String, given: List<*>, mine: Collection<String>): List<Map<String, Any?>> {
        val taken = HashSet<String>()
        val kept = given.filterIsInstance<Map<*, *>>().mapNotNull { g ->
            val name = Tools.ascii(g["name"]?.toString() ?: "").replace(Regex("[<>]"), "").trim().take(GROUP_NAME_MAX)
            val its = (g["characters"] as? List<*>).orEmpty().map { key(it.toString()) }.filter { it in mine && taken.add(it) }
            if (name.isEmpty() || its.isEmpty()) null else mapOf("name" to name, "characters" to its)
        }.take(GROUPS_MAX)
        write(key(account), kept)
        return kept
    }

    private fun write(account: String, groups: List<Map<String, Any?>>) {
        val f = File(dir(), "$account.json")
        if (groups.isEmpty()) f.delete() else {
            f.parentFile.mkdirs()
            val part = File(f.parentFile, "${f.name}.part")
            part.writeText(JSONValue.toJSONString(groups))
            java.nio.file.Files.move(part.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
        saved[account] = groups
    }

    /** A deleted character ([to] null) leaves its account's groups, a renamed one is in them as [to]; an account's own file goes with its name. */
    @Synchronized fun moved(name: String, to: String?) {
        val k = key(name)
        left(k); holds.remove(k); gone.remove(k)
        val own = File(dir(), "$k.json")
        if (to == null) own.delete() else if (own.isFile) own.renameTo(File(dir(), "${key(to)}.json"))
        saved.clear()
        for (f in dir().listFiles { f -> f.name.endsWith(".json") }.orEmpty()) {
            val account = f.name.removeSuffix(".json")
            val all = groups(account)
            if (all.none { k in (it["characters"] as List<*>) }) continue
            write(account, all.map { g -> g + ("characters" to (g["characters"] as List<*>).mapNotNull { if (it == k) to?.let(::key) else it }) }
                .filter { (it["characters"] as List<*>).isNotEmpty() })
        }
    }

    // ---- over a restart (platform.agent.Restart) ----

    internal fun kept(): List<Map<String, Any?>> = holds.keys.mapNotNull { k -> held(k)?.takeIf { !it.stopped }?.let { h ->
        mapOf("name" to k, "text" to h.text, "x" to h.to?.x, "y" to h.to?.y, "z" to h.to?.z) } }

    /** [v]'s character is held again from the first call its AI can make. */
    internal fun keep(v: Map<String, Any?>) {
        fun n(f: String) = (v[f] as? Number)?.toInt()
        holds[key(v["name"].toString())] = Hold(v["text"].toString(), n("x")?.let { Location.create(it, n("y") ?: 0, n("z") ?: 0) })
    }

    /** [name]'s walk goes on, once it is back. */
    internal fun goOn(name: String) { if (holds[key(name)]?.to != null) walk(key(name), 3) }

    /** Tests: nobody held, asking or gone. */
    internal fun clear() { holds.clear(); words.clear(); resumed.clear(); questions.clear(); gone.clear(); saved.clear() }

    // ---- the routes (AccountAgents.mine, the asker checked) ----

    /** POST /api/agents/mine/order {characters: [name], order, text?, x?, y?}. */
    fun handleOrder(ex: HttpExchange, account: String, b: Map<*, *>) {
        val mine = Characters.names(account).map(::key).toSet()
        val names = (b["characters"] as? List<*>).orEmpty().map { key(it.toString()) }.distinct()
        val what = b["order"]?.toString() ?: ""
        if (what !in ORDERS) return Http.json(ex, mapOf("error" to "an order is ${ORDERS.joinToString()}"), 400)
        if (names.isEmpty() || names.size > ORDER_MAX) return Http.json(ex, mapOf("error" to "1 to $ORDER_MAX characters"), 400)
        names.firstOrNull { it !in mine }?.let { return Http.json(ex, mapOf("error" to "$it is not a character of yours"), 404) }
        fun n(k: String) = (b[k] as? Number)?.toInt()
        val x = n("x"); val y = n("y")
        if (what == "send" && (x == null || y == null || x !in 0..16383 || y !in 0..16383)) return Http.json(ex, mapOf("error" to "send takes x and y"), 400)
        Http.json(ex, order(account, names, what, b["text"]?.toString() ?: "", if (x != null && y != null) Location.create(x, y, 0) else null))
    }
}
