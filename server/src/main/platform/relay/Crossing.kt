package platform.relay

import content.system.groupfinder.PartyStatus
import core.api.log
import core.game.ge.GrandExchange
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.system.SystemManager
import core.game.system.SystemState
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.net.IoSession
import core.tools.Log
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.BufferedReader
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * An update nobody notices: the next build's server boots beside this one and the players go over to it as they play
 * ([Passage]), each at the first tick nothing of theirs is half done. The two talk over the loopback port [port] (PASSAGE_PORT)
 * the next one listens on, a line of JSON at a time:
 * - `boot`: it passes its hold (platform.live.Standby) and boots on; `up` once it ticks. Until then nothing here has changed,
 *   and whatever fails leaves this server as it was ([state] says why).
 * - `try`: everyone as they are now, made there and dropped again, until it does so quickly; `ready`. One who can't be made there
 *   ends the update with nobody moved. The bots about them come with it and stay (platform.bots.Along).
 * - `rest`: the next one is between two ticks, `until` then. Both game threads stand still while players go, so they go in a
 *   rest of both, as many as it has room for ([room]), and nobody's tick is late. Said only to a server whose `boot` asks for
 *   it; to a next one that never says it they go as they are ready, and not in the middle of what it can't go on with ([Doing]).
 * - `world`, with the first players, or a tick before them where they are many: the shared state goes whole ([Common]) and is the next server's from there on; each bot is
 *   where it stands now. The agents' port goes with it; what a client asks of one still here is asked at `pages` (platform.agent.Mcp).
 * - `players`: those who go this tick. It makes them, answers `here`, and waits: only on `go` do they live there, and only after
 *   `go` are they gone here, so at every moment one server has a player. Both game threads stand still between the two.
 * - `parties`: to or from a server that knows no `pages`: what those still here are told of their group, for their Party Panel.
 * - `left`: those who logged out here meanwhile, so they may log in there; `end`: nobody is left here.
 * The one before is an older build: what it does not know to send is missing, and the next one does without.
 */
object Crossing {
    /** The port this server listens on for the one before it; 0: a server of today's kind, which never crosses. */
    @JvmField val port = System.getenv("PASSAGE_PORT")?.toIntOrNull() ?: 0
    /** How long the next server may take to boot, and one step of a tick's exchange. */
    private const val BOOT_MS = 180_000
    private const val STEP_MS = 5_000
    private const val TRY_MS = 60_000
    private const val TRIES = 3
    private const val TRYING_MS = 4_000L
    /** How many are written down in one tick for the try. */
    private const val PACKED = 50
    private const val WARM_MS = 40_000L
    /** A monster of so many life points is no quick kill, and the next server would have it anew. */
    private const val LONG_FIGHT = 200
    /** How long the move waits to begin for the fights of characters the AIs play: some never stop fighting. */
    internal const val AIS_MS = 600_000L

    enum class State { NONE, BOOTING, MOVING, DONE, FAILED }
    @Volatile var state = State.NONE; internal set
    /** Whether this server's players are on their way to the next: no visitor or random event comes to keep one waiting. */
    @JvmStatic val leaving get() = !coming && (state == State.BOOTING || state == State.MOVING)
    @Volatile var why = ""; private set
    /** What GET /api/update says of it. */
    fun status(): Map<String, Any?> = mapOf("handover" to when (state) { State.NONE -> "none"; State.BOOTING, State.MOVING -> "moving"; State.DONE -> "done"; State.FAILED -> "failed: $why" },
        "left" to if (coming) theirs.size else Repository.players.count { it != null && !it.isArtificial }, "waiting" to waiting)
    /** What those not yet asked are in the middle of ([Passage.busy]), and how many. */
    @Volatile private var waiting = emptyMap<String, Int>()

    /** On the old server: the shared state is the next one's. Nothing here writes it. */
    @Volatile @JvmField var handed = false
    /** On the game thread: whether [name]'s login ends on this server. Once the world is the next one's, that one takes the logins, but for those on their way in here as it went. */
    @JvmStatic fun takes(name: String): Boolean = !handed || name in here
    /** Whether [p] must wait to use what is shared (the exchange, a group's storage): told so. */
    @JvmStatic fun closed(p: Player): Boolean = handed.also { if (it) core.api.sendMessage(p, "That's busy for a moment. Close this window and try again.") }

    /** The two ends of the line between the servers. */
    private class Line(val socket: Socket) {
        val input: BufferedReader = socket.getInputStream().bufferedReader()
        val output = socket.getOutputStream().buffered(1 shl 16)
        fun say(what: String, vararg with: Pair<String, Any?>) { output.write(line(JSONObject(mapOf("t" to what, *with)))); output.flush() }
        /** Through a writer: toJSONString copies the text so far for every key it adds. */
        private fun line(o: JSONObject): ByteArray = java.io.StringWriter(1 shl 14).also { o.writeJSONString(it); it.write("\n") }.toString().toByteArray()
        /** The [players] follow the line, a line each: hundreds are written and read on every core. */
        fun say(what: String, players: List<JSONObject>, vararg with: Pair<String, Any?>) {
            val each = players.parallelStream().map(::line).collect(java.util.stream.Collectors.toList())
            say(what, "lines" to each.size, *with)
            each.forEach { output.write(it) }; output.flush()
        }
        /** Fails when the other server is gone: a line with nothing to read says nothing of it. */
        fun alive() {
            if (input.ready()) return
            socket.soTimeout = 1; input.mark(1)
            try { if (input.read() < 0) throw java.io.EOFException("the other server is gone") } catch (_: java.net.SocketTimeoutException) { return }
            input.reset()
        }
        /** Until when the other server rests between two ticks, by the host's clock; 0: it has not said. */
        var rests = 0L; private set
        /** What it has said since, unasked: when it rests, and nothing else. */
        fun listen() { socket.soTimeout = STEP_MS; while (input.ready()) read().let { check(rest(it)) { it["why"]?.toString() ?: "'${it["t"]}' unasked" } } }
        private fun rest(m: JSONObject) = (m["t"] == "rest").also { if (it) { rests = (m["until"] as Number).toLong(); Doing.known = true } }
        private fun read() = JSONParser().parse(line()) as JSONObject
        private fun line() = input.readLine() ?: throw java.io.IOException("the other server closed the line")
        @Suppress("UNCHECKED_CAST")
        fun hear(within: Int): JSONObject {
            socket.soTimeout = within
            var m = read()
            while (rest(m)) m = read()
            (m["lines"] as? Number)?.let { n -> (m as MutableMap<String, Any?>)["players"] = List(n.toInt()) { line() }.parallelStream().map { JSONParser().parse(it) as JSONObject }.collect(java.util.stream.Collectors.toList()) }
            return m
        }
        fun expect(what: String, within: Int): JSONObject = hear(within).also { check(it["t"] == what) { it["why"]?.toString() ?: "'${it["t"]}' for '$what'" } }
    }

    // ---- the old server ----

    private var line: Line? = null
    /** [handled]: all their client sent this server was here before the last tick's packets were, and so is done. */
    private class Asked(val p: Player, val session: IoSession) { var handled = false }
    private val asked = ArrayList<Asked>()
    private var here = emptyMap<String, Int>()

    /** The ship's call: everyone goes to the server listening on [to]. Returns why not, or null. */
    fun start(to: Int, target: IoSessionTarget = IoSessionTarget { l, port -> RelayLine.move(l, port) }): String? = synchronized(this) {
        if (!RelayLine.on) return "this world has no relay"
        if (state == State.BOOTING || state == State.MOVING) return "under way already"
        state = State.BOOTING; why = ""; move = target; aisSince = 0L
        Thread({
            try {
                val l = Line(Socket().also { it.tcpNoDelay = true; it.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), to), STEP_MS) })
                val stores = onGame { Common.stores() }
                Doing.known = false // until it says a rest: a server that does knows what they are in the middle of too
                l.say("boot", "rests" to true, "ticks" to GameWorld.ticks, "clock" to platform.clock.GameClock.millis(), "stores" to stores,
                    "slots" to onGame { Repository.players.filter { it != null && !it.isArtificial }.map { it.index } })
                next = (l.expect("up", BOOT_MS)["port"] as Number).toInt()
                val everyone = onGame { Repository.players.filter { it != null && !it.isArtificial } }
                val npcs = onGame { Common.standing() }; val bots = onGame { platform.bots.Along.written() }
                var took = 0L // all of it: written down, sent and read, and there
                fun <T> timed(what: () -> T): T { val began = System.nanoTime(); return what().also { took += (System.nanoTime() - began) / 1_000_000 } }
                val all = everyone.chunked(PACKED).flatMap { some -> onGame { val held = Passage.held(); timed { some.filter { Passage.busy(it, held) == null }.map { Passage.pack(it) } } } } // a few a tick: people play on
                timed { l.say("try", all, "npcs" to npcs, *bots) }
                took += (l.expect("ready", TRY_MS)["ms"] as Number).toLong()
                atOnce = if (all.isEmpty()) 1 else fits(all.size, took)
                platform.agent.Mcp.aside()
                line = l
                state = State.MOVING
                log(Crossing::class.java, Log.INFO, "crossing: the next server is up at $next and takes $atOnce at once")
            } catch (e: Exception) { fail(e) }
        }, "crossing").apply { isDaemon = true }.start()
        null
    }

    fun interface IoSessionTarget { fun move(sessions: Collection<IoSession>, port: Int) }
    private var move = IoSessionTarget { l, port -> RelayLine.move(l, port) }
    private var next = 0
    /** How many go in half a tick, by how long the last ones took: more would hold everybody up. */
    @Volatile private var atOnce = Int.MAX_VALUE
    private fun fits(went: Int, ms: Long) = (went * (core.ServerConstants.TICK_MS / 2) / ms.coerceAtLeast(1)).toInt().coerceAtLeast(1)

    /**
     * How many of [want] go now: as many as there is time for before either server's next tick is due, once the next one is
     * between two of its own. Ticks on end without room, or a next one that says nothing of its rests: all of them.
     */
    private fun room(l: Line, want: Int): Int {
        val due = began + core.ServerConstants.TICK_MS - SPARE_MS
        while (want > 0 && l.rests != 0L && full < FULL) {
            val now = System.currentTimeMillis()
            val n = ((minOf(due, l.rests - SPARE_MS) - now) * atOnce / (core.ServerConstants.TICK_MS / 2)).toInt().coerceAtMost(want)
            if (n > 0) { full = 0; return n }
            if (now >= due) { full++; return 0 }
            Thread.sleep(1); l.listen()
        }
        full = 0
        return want
    }
    /** Ticks on end that had no room for anybody, and how many of them there are at most. */
    private var full = 0
    private const val FULL = 5
    /** Left of a rest once those who go in it are there. */
    private const val SPARE_MS = 30L

    private fun <T> onGame(what: () -> T): T = platform.agent.Agents.onGame(what).get(STEP_MS.toLong(), TimeUnit.MILLISECONDS)

    private fun fail(e: Exception) {
        why = e.message ?: e.toString()
        state = State.FAILED
        log(Crossing::class.java, Log.ERR, "crossing: failed, everyone stays: $e")
        try { line?.socket?.close() } catch (_: Exception) {}
        line = null
        asked.toList().forEach { back(it) }
        asked.clear()
    }

    /** At each tick's end, everything of it sent. */
    @JvmStatic fun tickEnd() {
        if (state != State.MOVING || coming) return
        val l = line ?: return
        try {
            l.listen(); l.alive()
            if (!handed && asked.isEmpty() && aisFight()) return
            val ready = asked.filter { it.handled }
            asked.removeAll(ready.toSet())
            asked.removeIf { !it.p.isActive }
            val held = Passage.held()
            val (go, stay) = ready.filter { it.p.isActive }.partition { Passage.busy(it.p, held) == null }
            stay.forEach { back(it) }
            val theirPort = handed && !ais
            if (theirPort) drop()
            val now = room(l, go.size)
            if (now > 0) cross(l, go.take(now))
            asked += go.drop(now)
            left(l)
            parties(l)
            if (theirPort) { ais = true; l.say("ais") }
            val pending = asked.mapTo(HashSet()) { it.p }
            val reasons = Repository.players.filter { it != null && !it.isArtificial && it !in pending }.map { it to Passage.busy(it, held) }
            val why = reasons.mapNotNull { it.second }.groupingBy { it }.eachCount()
            if (why != waiting) { waiting = why; if (why.isNotEmpty()) log(Crossing::class.java, Log.INFO, "crossing: waiting for $why") }
            val may = reasons.filter { it.second == null }.map { it.first }.sortedBy { it.location.regionId }.take((atOnce - asked.size).coerceAtLeast(0)) // neighbours together, and no more than the next rest has room for
            if (!handed && may.size > atOnce / 3) hand(l, emptyList()) // too many for one stop with the world: it goes alone, and they from the next tick on
            if (may.isNotEmpty()) {
                may.forEach(Passage::leave)
                asked += may.map { Asked(it, it.session) }
                move.move(may.map { it.session }, next)
            }
            if (asked.isEmpty() && Repository.players.none { it != null && !it.isArtificial && it.session !is platform.agent.AgentSession }) {
                if (!handed) hand(l, emptyList()) else if (ais) finish(l)
            }
        } catch (e: Exception) {
            if (!handed) fail(e)
            else if (e is java.io.IOException) lost(l, e)
            else { // some can't go yet: they play on here and are asked again
                why = e.message ?: e.toString()
                log(Crossing::class.java, Log.ERR, "crossing: $e")
                asked.toList().forEach { back(it) }; asked.clear()
            }
        }
    }

    /**
     * Whether the move waits for a character an AI plays, with no client, in a long fight or fighting in an instance. Such a one
     * goes by a logout the moment the world does ([drop]), and its fight would end there. Nobody has gone yet, so waiting costs
     * nobody anything; after [AIS_MS] it begins all the same.
     */
    internal fun aisFight(now: Long = System.currentTimeMillis()): Boolean {
        val fighting = Repository.players.filter { it != null && !it.isArtificial && it.session is platform.agent.AgentSession && longFight(it) }
        if (fighting.isEmpty()) return false
        if (aisSince == 0L) {
            aisSince = now
            log(Crossing::class.java, Log.INFO, "crossing: waiting for the fights of ${fighting.joinToString { it.name }}")
        }
        return now - aisSince < AIS_MS
    }
    private var aisSince = 0L

    private fun longFight(p: Player): Boolean = p.inCombat() && (p.location.region is core.game.world.map.build.DynamicRegion ||
        listOf(p.properties.combatPulse.getVictim(), p.getAttribute<Entity>("combat-attacker")).any { it is NPC && it.skills.maximumLifepoints >= LONG_FIGHT })

    /** The shared state goes, but for what belongs to those who stay: it goes with them. */
    private fun hand(l: Line, go: List<Player>) {
        val began = System.nanoTime(); fun ms() = (System.nanoTime() - began) / 1_000_000
        GrandExchange.stop()
        val stopped = ms()
        val stay = Repository.players.filter { it != null && !it.isArtificial && it !in go }
        platform.agent.Restart.stopping() // what the AIs were doing, for the next server to go on with
        platform.agent.Mcp.stop()
        handed = true
        RelayLine.give()
        val closed = ms()
        l.say("world", "began" to this.began, "ticks" to GameWorld.ticks, "clock" to platform.clock.GameClock.millis(), "world" to Common.pack(stay), *platform.bots.Along.written(), "theirs" to JSONObject(stay.associate { it.name to it.index }), "more" to go.isNotEmpty(), "pages" to platform.agent.Mcp.aside())
        val said = ms()
        here = stay.associate { it.name to it.index }
        l.expect("here", STEP_MS)
        log(Crossing::class.java, Log.INFO, "crossing: the world went in ${ms()} ms (the exchange stopped by $stopped, the agents' port by $closed, it was sent by $said)")
    }

    /** The AIs' port is the next server's, and so are the characters they play with no client: nobody here could play them,
     *  however long the last player stays. Saved and out, they log in there at once (Restart.restore). */
    private fun drop() {
        val began = System.nanoTime()
        val theirs = Repository.players.filter { it != null && !it.isArtificial && it.session is platform.agent.AgentSession }
        for (p in theirs) try { Repository.disconnectionQueue.now(p) } catch (e: Exception) { log(Crossing::class.java, Log.ERR, "crossing: ${p.name} did not leave: $e") }
        if (theirs.isNotEmpty()) log(Crossing::class.java, Log.INFO, "crossing: ${theirs.size} the AIs play left in ${(System.nanoTime() - began) / 1_000_000} ms")
    }
    private var ais = false

    private fun cross(l: Line, go: List<Asked>) {
        val players = go.map { it.p }
        val began = System.nanoTime()
        fun ms() = (System.nanoTime() - began) / 1_000_000
        val states = players.map { p -> Passage.pack(p) }
        val packed = ms()
        if (!handed) hand(l, players)
        val world = ms()
        l.say("players", states, "with" to Common.of(players))
        val said = ms(); val here: Long
        try {
            l.expect("here", STEP_MS); here = ms()
            PlayerSaver.after { }.get(STEP_MS.toLong(), TimeUnit.MILLISECONDS) // no save of theirs from here lands after one from there
            l.say("go")
        } catch (e: Exception) { go.forEach { back(it) }; throw e }
        for (p in players) Passage.gone(p)
        Common.gone(players)
        this.here -= players.map { it.name }.toSet()
        if (players.size >= 10) atOnce = fits(players.size, ms() - (world - packed)).coerceAtMost(atOnce * 3 / 2 + 1)
        log(Crossing::class.java, Log.INFO, "crossing: ${players.size} went in ${ms()} ms (written down by $packed, the world there by $world, they sent by $said, there by $here), ${this.here.size} still here")
    }

    /** Whether [name] has logged out, and their save is with the one who writes them. */
    internal fun out(name: String) = Repository.getPlayerByName(name) == null && Repository.disconnectionQueue.let { name !in it && name !in it.pendingSaves }

    /** Those who logged out here, their save written: they may log in there. */
    private fun left(l: Line) {
        if (!handed) return
        val gone = here.keys.filter(::out)
        if (gone.isEmpty()) return
        PlayerSaver.after { }.get(STEP_MS.toLong(), TimeUnit.MILLISECONDS)
        l.say("left", "names" to gone, "with" to Common.named(gone))
        here = here - gone.toSet()
    }

    /** What those still here are told of their group (PartyStatus), when it changed, to a server that never says it rests: such a one does not ask for it at `pages`. */
    private fun parties(l: Line) {
        if (!handed || l.rests != 0L) return
        val now = PartyStatus.told()
        if (now != told) { l.say("parties", "told" to now); told = now }
    }
    private var told = emptyMap<String, List<String?>>()

    /** One who can't go after all keeps their place: their connection comes back to this server. */
    private fun back(a: Asked) {
        val old = a.session
        if (!a.p.isActive || a.p.session !== old) return
        val new = old.again()
        a.p.details.session = new
        RelayLine.expect(new)
        move.move(listOf(old), RelayLine.port)
        old.leave()
    }

    /** The next server is gone, or no more to be understood, and the shared state with it: those here are saved and log in again, there or where the ship starts the world. */
    private fun lost(l: Line, e: Exception) {
        log(Crossing::class.java, Log.ERR, "crossing: the next server is lost ($e): this one saves who is here and ends")
        SystemManager.flag(SystemState.TERMINATED)
        try { l.socket.close() } catch (_: Exception) {} // only now: the next server lets them in from here on
        Thread.sleep(1_000)
        Runtime.getRuntime().halt(1)
    }

    /** Nobody at a client is left: this server ends. */
    private fun finish(l: Line) {
        SystemManager.flag(SystemState.TERMINATED)
        l.say("end")
        state = State.DONE
        log(Crossing::class.java, Log.INFO, "crossing: everyone is on the next server")
    }

    // ---- the new server ----

    /** This server was started to take over from one that still runs, and has not all of it yet. */
    @Volatile @JvmField var coming = false
    /** Those still on the other server: name to index. */
    @Volatile var theirs: Map<String, Int> = emptyMap(); private set
    /** Where the other server answers what a client asks of one of them (platform.agent.Mcp.aside); 0: it does not. */
    @Volatile @JvmField var pages = 0
    private val mine = CountDownLatch(1)
    private val aisCome = CountDownLatch(1)
    private var from: Line? = null
    private var up = false
    /** Whether the other server is to hear of the rests here, and the end of the one it last heard of. */
    private var asks = false
    private var rested = 0L
    /** The other server's bots are here ahead of its players (platform.bots.Along): these stand still until the world is this one's. */
    @Volatile @JvmField var ahead = false
    private var ticking = 0L

    /** At the hold: the port is open for the server before this one. */
    fun listen() {
        if (port == 0) return
        val at = ServerSocket(port, 1, InetAddress.getLoopbackAddress())
        Thread({
            try {
                val l = Line(at.accept().also { it.tcpNoDelay = true }); at.close()
                try {
                    val boot = l.expect("boot", STEP_MS)
                    asks = boot["rests"] == true
                    Common.stores(boot["stores"] as JSONObject)
                    align(boot)
                    Repository.players.reserved = (boot["slots"] as? List<*>).orEmpty().mapTo(HashSet()) { (it as Number).toInt() } // its bots leave these free
                    from = l
                    coming = true
                } catch (e: Exception) { l.socket.close(); throw e } // the other one need not wait for it
            } catch (e: Exception) { log(Crossing::class.java, Log.ERR, "crossing: not taken over: $e") }
        }, "crossing").apply { isDaemon = true }.start()
    }

    /** Both servers count the same ticks: a tick or a time written down there means the same here. */
    private fun align(o: JSONObject) {
        GameWorld.ticks = (o["ticks"] as Number).toInt()
        platform.clock.GameClock.reset((o["clock"] as Number).toLong())
    }

    /** What only one server may do (match offers) waits for the other to have stopped. */
    @JvmStatic fun awaitMine() { if (coming) mine.await() }
    /** Waits until the characters the AIs play have left the other server. */
    @JvmStatic fun awaitAis() { if (coming) aisCome.await() }
    /** [name] is still playing on the other server: no login here yet. */
    @JvmStatic fun elsewhere(name: String): Boolean = coming && theirs.keys.any { it.equals(name, true) }

    /** When this server's last tick began, by the host's clock. */
    @Volatile @JvmField var began = 0L
    /** When the next tick is due, where the world just came from a server whose last one began a moment ago. */
    private var due = 0L

    /** The time between two ticks: [ms], the players of the other server taken in as they come. */
    @JvmStatic fun rest(ms: Long) {
        if (from == null) return Thread.sleep(ms)
        var end = System.currentTimeMillis() + ms
        while (true) {
            if (try { from?.input?.ready() == true } catch (_: java.io.IOException) { true }) { // as in a tick: what it sends goes out together, once the connection is here
                IoSession.holdTickWrites()
                try { take(); core.net.packet.PacketWriteQueue.flush() } finally { IoSession.releaseTickWrites() }
            }
            if (due != 0L) { end = due; due = 0L }
            val until = if (ahead) end + STEP_MS else end // the world comes any moment, and a tick of nobody's would keep everybody waiting
            if (asks && up && until != rested) try { from?.say("rest", "until" to until); rested = until } catch (_: java.io.IOException) { } // the next look at its line says so
            val left = until - System.currentTimeMillis()
            if (left <= 0) return
            Thread.sleep(left.coerceIn(1, 2))
        }
    }

    /** Before each tick's work. */
    @JvmStatic fun tickStart() {
        for (a in asked) if (a.session.isAllRead) a.handled = true
        take(true)
    }

    /** What the other server sent. */
    @Suppress("UNCHECKED_CAST")
    private fun take(check: Boolean = false) {
        val l = from ?: return
        try {
            if (check) l.alive()
            if (!up) {
                if (RelayLine.port == 0) return
                if (ticking == 0L) ticking = System.currentTimeMillis()
                if (System.currentTimeMillis() - ticking < WARM_MS) return // a server's first ticks are its slowest, and its bots come in one by one: nobody is here for that
                up = true; l.say("up", "port" to RelayLine.port); return
            }
            while (from != null && (l.input.ready() || holding)) {
                val parts = StringBuilder(); var at = System.nanoTime()
                fun done(part: String) { val now = System.nanoTime(); parts.append(" $part ${(now - at) / 1_000_000},"); at = now }
                val m = l.hear(STEP_MS)
                holding = false
                when (m["t"]) {
                    "try" -> {
                        ahead = true
                        l.say("ready", "ms" to rehearse(m["players"] as List<JSONObject>, m))
                        due = System.currentTimeMillis()
                    }
                    "world" -> {
                        done("read")
                        align(m)
                        due = (m["began"] as Number).toLong() + core.ServerConstants.TICK_MS / 2 // half a tick from the other's: they never work at once, and one who comes as this rests is sent the next tick well within one
                        theirs = (m["theirs"] as Map<String, Number>).mapValues { it.value.toInt() }
                        Repository.players.reserved = theirs.values.toSet()
                        pages = (m["pages"] as? Number)?.toInt() ?: 0
                        Common.unpack(m["world"] as JSONObject, ::done)
                        state = State.MOVING
                        RelayLine.take(); done("connections")
                        Thread({ platform.agent.Mcp.start() }, "agent-port").start() // no player waits for it
                        platform.bots.Along.carryOn(m); ahead = false; done("bots")
                        platform.bots.BotExchange.sweep(); done("offers of bots") // its bots are not here to collect what they offered
                        mine.countDown()
                        l.say("here")
                        log(Crossing::class.java, Log.INFO, "crossing: the world was taken, in ms:$parts")
                        holding = m["more"] == true // the players come at once
                    }
                    "players" -> { done("read"); players(l, m, ::done); log(Crossing::class.java, Log.INFO, "crossing: ${(m["players"] as List<*>).size} came, in ms:$parts") }
                    "parties" -> PartyStatus.there = m["told"] as Map<String, List<String?>>
                    "left" -> { Common.add(m["with"] as JSONObject); not(m["names"] as List<String>) }
                    "ais" -> aisCome.countDown()
                    "end" -> {
                        theirs = emptyMap(); Repository.players.reserved = emptySet()
                        from = null; coming = false; state = State.DONE; aisCome.countDown()
                    }
                }
            }
        } catch (e: Exception) {
            // before the world came nothing is this server's, and the ship ends it; after, the other is gone and what it had is saved
            log(Crossing::class.java, Log.ERR, "crossing: the other server's line: $e"); e.printStackTrace()
            try { l.say("no", "why" to e.toString()) } catch (_: Exception) {}
            from = null; holding = false; ahead = false
            if (mine.count == 0L) { theirs = emptyMap(); Repository.players.reserved = emptySet(); coming = false; state = State.DONE; aisCome.countDown() }
        }
    }
    private var holding = false

    /** [states] arrive and are gone again, nothing of it kept but the bots, again and again until it goes quickly: what the last took, in ms. */
    private fun rehearse(states: List<JSONObject>, m: JSONObject): Long {
        val from = System.nanoTime(); var ms: Long; var tries = 0
        do {
            platform.bots.Along.carryOn(m)
            val began = System.nanoTime()
            Common.place(m["npcs"] as List<*>)
            val pulses = GameWorld.Pulser.currentPulses.size
            val came = Passage.arrive(states)
            ms = (System.nanoTime() - began) / 1_000_000
            came.forEach { Passage.gone(it) }
            GameWorld.Pulser.currentPulses.drop(pulses).forEach { it.stop() } // what a login leaves for the next tick: a thousand of them would fill it as the world comes (a zone's shared one starts again with who comes next: it asks whether it runs)
        } while (++tries < TRIES || states.isNotEmpty() && System.nanoTime() - from < TRYING_MS * 1_000_000)
        log(Crossing::class.java, Log.INFO, "crossing: ${states.size} tried $tries times, the last in $ms ms")
        return ms
    }

    @Suppress("UNCHECKED_CAST")
    private fun players(l: Line, m: JSONObject, done: (String) -> Unit) {
        val states = m["players"] as List<JSONObject>
        val came = ArrayList<Player>()
        try {
            came += Passage.arrive(states); done("made")
            came.forEach { RelayLine.expect(it.session) }
            l.say("here")
            l.expect("go", STEP_MS); done("their saves")
        } catch (e: Exception) { // they are the other server's still
            log(Crossing::class.java, Log.ERR, "crossing: ${states.size} stayed there: $e"); e.printStackTrace()
            for (st in states) Repository.players.firstOrNull { it != null && it.name == st["name"] }?.let { RelayLine.forget(it.session.relayId); Passage.gone(it) }
            l.say("no", "why" to e.toString())
            return
        }
        Common.add(m["with"] as JSONObject)
        not(came.map { it.name })
    }

    private fun not(names: Collection<String>) {
        theirs = theirs - names.toSet()
        Repository.players.reserved = theirs.values.toSet()
    }
}
