package platform.agent

import core.ServerConstants
import platform.live.Live
import core.game.node.entity.player.Player
import core.game.world.repository.Repository
import core.net.packet.`in`.Packet
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File
import java.util.Collections
import java.util.IdentityHashMap

/**
 * Co-pilot (LostCity's lab/agent/copilot.ts, ported): a player at a real client hands their own character to an agent
 * with `/copilot <what to do>` (the client's slash palette sends it as `::copilot ...`; "/copilot ..." typed in public
 * chat works too, and /mcp is the old name of both). The request waits for a dispatcher (the harness), which claims it
 * with copilot_attach, or for the player's own AI (PlayerMcp), which may also take the controls by acting ([take]); it
 * plays through the ordinary player tools while the human watches. Any click or walk of theirs pauses the agent at once
 * (it keeps its context); `/copilot resume` continues, `/copilot <text>` sends it a message, `/copilot stop` ends it,
 * `/copilot status` shows it.
 * The co-pilot tab's own forms start with # (#save, #start n, #forget n, #edit n text, #goal text). Saved goals and
 * the handoff note a finished session leaves let a later start continue the work.
 *
 * State changes happen on the game thread (commands, packets, the tick) or under this object's lock (the tools).
 *
 * Rule M7: the command works for the world's owners and staff ([allowed]), and for every account on a world
 * whose config says `copilot_for_all = true` under [world]. The agent that claims a session gets a key that acts as
 * the requesting player only (AgentKeys), the goal is that player's words and nothing more, and the time a character
 * spends with an agent at the controls is counted per account ([seconds]) for the hiscores.
 */
object Copilot {
    class Session(val id: String, val player: String, @Volatile var goal: String, val saved: Int, @Volatile var note: String?) {
        @Volatile var state = "requested"
            set(v) { field = v; core.game.world.repository.Repository.getPlayerByName(player)?.let(platform.live.GlobalChannel::changed) }
        val createdAt = System.currentTimeMillis()
        @Volatile var startedAt: Long? = null
        @Volatile var pausedAt: Long? = null
        @Volatile var endedAt: Long? = null
        val instructions = ArrayList<String>()
        @Volatile var status = ""
        @Volatile var summary: String? = null
        /** every status line, in full (the co-pilot tab shows these) */
        val lines = ArrayList<Map<String, Any?>>()
        @Volatile var agent: Agent? = null
        /** While an agent has the controls: when its time was last added to the account's total ([count]). */
        @Volatile var countedFrom: Long? = null
        /** Whether the player's name icon was last sent as the co-pilot's (platform.bots.NameIcon; [tick]). */
        var iconShown = false
        /** The player's own AI plays it, through their MCP token (PlayerMcp): no dispatcher is offered it. */
        @Volatile var own = false
        /** Resumed since the AI last waited: its next copilot_wait says "resumed: continue <goal>". */
        @Volatile var resumed = false
        /** Ended by its player's /copilot stop: their own AI does not take the controls again until they give it a goal. */
        @Volatile var stoppedByOwner = false

        fun view(): Map<String, Any?> = linkedMapOf("id" to id, "player" to player, "goal" to goal, "state" to state, "createdAt" to createdAt,
            "startedAt" to startedAt, "pausedAt" to pausedAt, "endedAt" to endedAt, "instructions" to synchronized(instructions) { instructions.toList() },
            "status" to status, "note" to note, "summary" to summary)
    }

    private val sessions = java.util.concurrent.ConcurrentHashMap<String, Session>()
    @Volatile private var lastPoll = 0L
    /** A game message's room after "Co-pilot: " (PacketDispatch cuts a message at 255). */
    private const val MESSAGE_MAX = 240
    private const val GOALS_MAX = 20
    private const val USAGE = "usage: /copilot <what to do, or a message> | /copilot status | /copilot pause | /copilot resume | /copilot stop"

    /** One server-log line per command and state change, so a session can be followed afterwards. */
    private fun note(player: String, what: String) = core.api.log(Copilot::class.java, core.tools.Log.INFO, "$player: $what")

    fun session(player: String): Session? = sessions[Live.key(player)]

    // ---- packets: the agent's own are marked, so whatever else reaches a running session's player is the human's ----

    private val injected: MutableSet<Packet> = Collections.synchronizedSet(Collections.newSetFromMap(IdentityHashMap()))
    /** A co-pilot's interface clicks at a person's client, until processed ([mark], [seen]). */
    private val clicks: MutableSet<Packet> = Collections.synchronizedSet(Collections.newSetFromMap(IdentityHashMap()))
    /** Whose co-pilot's click the packet being processed is (the game thread's), or null for a person's own. */
    @Volatile private var clicking: Player? = null

    /** Whose packet this is, when it is one that pauses a session: a walk or an act on the world. Null for the rest. */
    private fun actor(pkt: Packet): Player? = when (pkt) {
        is Packet.WorldspaceWalk -> pkt.player; is Packet.MinimapWalk -> pkt.player; is Packet.InteractWalk -> pkt.player
        is Packet.NpcAction -> pkt.player; is Packet.SceneryAction -> pkt.player; is Packet.PlayerAction -> pkt.player
        is Packet.GroundItemAction -> pkt.player; is Packet.ItemAction -> pkt.player
        is Packet.UseWithNpc -> pkt.player; is Packet.UseWithPlayer -> pkt.player; is Packet.UseWithItem -> pkt.player
        is Packet.UseWithScenery -> pkt.player; is Packet.UseWithGroundItem -> pkt.player
        is Packet.ComponentPlayerAction -> pkt.player; is Packet.ComponentItemAction -> pkt.player
        is Packet.ComponentNpcAction -> pkt.player; is Packet.ComponentSceneryAction -> pkt.player
        is Packet.ComponentGroundItemAction -> pkt.player
        else -> null
    }

    /**
     * Marks a packet the agent layer sends for a co-pilot player, so it does not pause the session. Only a packet that
     * could pause one, for a player whose session is running: [seen] takes each such mark off again (else every agent's
     * every packet would be kept from the first session on, for good).
     */
    fun mark(packet: Packet) {
        // an interface button a co-pilot presses at a person's client (it pauses nothing, as theirs does not): kept so a
        // button that waits for the person can tell its click from theirs ([holdsBack])
        if (packet is Packet.IfAction && packet.player.session !is AgentSession && sessions[Live.key(packet.player.username)]?.state == "running") clicks.add(packet)
        val p = actor(packet) ?: return
        // a headless agent's click while its player watches it (platform.live.Watch): no session to pause, only to show
        if (p.session is AgentSession) { if (platform.live.Watch.watched(p)) Spectate.acted(p, packet); return }
        if (sessions.isEmpty()) return
        if (sessions[Live.key(p.username)]?.state != "running") return
        injected.add(packet)
        Spectate.acted(p, packet) // the click its player watches it make (the AI Spectator)
    }

    /**
     * PacketProcessor.process, before handling: the owner walking or acting on the world (an NPC, object, ground item
     * or player; using, eating or wielding an item; a spell on something) pauses the agent. Looking around does not
     *: tabs, interface buttons, moving items in the inventory, dialogue clicks; the camera never reaches the server.
     */
    @JvmStatic fun seen(pkt: Packet) {
        clicking = if (pkt is Packet.IfAction && clicks.remove(pkt)) pkt.player else null
        if (sessions.isEmpty()) return
        val p = actor(pkt) ?: return
        if (injected.remove(pkt)) return
        val s = sessions[Live.key(p.username)] ?: return
        if (s.state == "running") pause(s, "you took the controls")
    }

    // ---- the human's commands ----

    /**
     * Every account may use co-pilot (botting by players is allowed here, part of the game's easy
     * AFK play) on a world whose config says `copilot_for_all = true`; a world that does not say so keeps it to its
     * owners and staff (a fresh world's default).
     */
    internal val forAll: Boolean get() = core.game.system.config.ServerConfigParser.tomlData?.getBoolean("world.copilot_for_all") == true

    /** Co-pilot plays a character for its player: the world's owners and staff, and everyone where the world opens it (rule M7). */
    fun allowed(p: Player, forAll: Boolean = this.forAll): Boolean =
        forAll || platform.live.AdminOnly.inForce(p.details.accountInfo.rights) != 0 || platform.live.WorldPreset.ownerName(p.username) // the account's rights, not those in force: [driven]

    /** Whether an AI is driving this character: logged in by an agent with no client, or at a client while a co-pilot
     *  session has the controls. A staff character's rights are not in force then (PlayerDetails.getRights). */
    @JvmStatic fun driven(d: core.game.node.entity.player.info.PlayerDetails): Boolean =
        d.session is AgentSession || sessions[Live.key(d.username)]?.state == "running"

    /** What a co-pilot may give away in one trade, or put up in one stake, without its person's own Accept (gp). */
    const val GIVE_MAX = 100_000L

    /**
     * Whether an Accept that hands over [given] (against [got] coming back; none for a stake, where all of it is at risk)
     * waits for the person: the click is a co-pilot's at their client ([clicking]) and gives more than [GIVE_MAX] away.
     * They are at the client, so the screen is in front of them: their own click accepts it. A clientless login is its
     * own player's, and is not held. [what] names it in the messages.
     */
    @JvmStatic fun holdsBack(p: Player, given: core.game.container.Container?, got: core.game.container.Container?, what: String): Boolean {
        if (clicking !== p) return false
        val away = worth(given) - worth(got)
        if (away <= GIVE_MAX) return false
        p.sendMessage("Co-pilot: this $what gives away about ${"%,d".format(away)} gp: your player accepts it themselves, at their client.")
        return true
    }

    /** What a container's items are worth: the greater of the item's own value and its exchange price (coins 1 each). */
    private fun worth(c: core.game.container.Container?): Long = c?.toArray()?.filterNotNull()?.sumOf { i ->
        val unnoted = if (i.definition.isUnnoted) i.id else i.definition.noteId
        val each = if (i.id == 995) 1L else maxOf(i.definition.value.toLong(), try { core.game.ge.PriceIndex.getValue(unnoted).toLong() } catch (e: Exception) { 0L })
        each * i.amount
    } ?: 0L

    private fun tell(p: Player?, text: String) { p?.sendMessages(*messages(text).toTypedArray()) }

    /** [text] whole as co-pilot game messages: one, or several past one message's room; the client wraps each to the chat's width. */
    fun messages(text: String): List<String> = core.api.splitLines(Tools.ascii(text), MESSAGE_MAX).map { "Co-pilot: $it" }

    /** `::copilot <line>` or "/copilot <line>" in chat (or the old /mcp), on the game thread. */
    @JvmStatic fun command(p: Player, line: String) {
        if (AiPlay.off()) return core.game.system.command.PlayerCommands.unknown(p, "/copilot") // no co-pilot on this world
        // a headless agent's character, watched (the AI Spectator's Pause / Resume / Stop): its run is told through the
        // hub, as `just agent stop` tells it (platform.accounts.AgentRuns); it has no co-pilot session
        if (p.session is AgentSession && line.trim().lowercase() in setOf("pause", "resume", "stop")) return headless(p, line.trim().lowercase())
        if (!allowed(p)) return p.sendMessage("Co-pilot is not available on this world.")
        val text = line.trim()
        note(Live.key(p.username), "command \"$text\" (session ${sessions[Live.key(p.username)]?.state ?: "none"})")
        if (text.isEmpty()) return tell(p, USAGE)
        val word = text.split(Regex("\\s+"))[0].lowercase()
        val arg = text.substring(word.length).trim()
        val s = sessions[Live.key(p.username)]
        val live = s != null && (s.state == "running" || s.state == "paused")
        // at the client themselves: what the Fleet view held goes on by their word here
        if (word == "resume" || word == "#goal" || (word[0] != '#' && word != "pause" && word != "stop")) platform.live.FleetOrders.release(p.username)
        when (word) {
            "#goal" -> {
                if (arg.isEmpty()) return
                if (live) {
                    s!!.goal = arg
                    instruct(s, "The owner changed the goal. Your goal is now: $arg")
                    tell(p, "goal updated")
                } else request(p, arg)
            }
            "#save" -> {
                val goal = arg.ifEmpty { s?.goal ?: "" }
                val goals = savedGoals(p.username)
                if (goal.isNotEmpty() && goals.none { it["goal"] == goal }) {
                    goals.add(0, linkedMapOf("goal" to goal, "note" to (if (s?.goal == goal) s.note else null), "savedAt" to System.currentTimeMillis(), "usedAt" to null))
                    writeGoals(p.username, goals)
                }
            }
            "#edit" -> {
                val m = Regex("^(\\d+)\\s+([\\s\\S]+)$").find(arg) ?: return
                val goals = savedGoals(p.username)
                val g = goals.getOrNull(m.groupValues[1].toInt()) ?: return
                g["goal"] = m.groupValues[2].trim()
                writeGoals(p.username, goals)
            }
            "#forget" -> {
                val goals = savedGoals(p.username)
                val n = arg.toIntOrNull() ?: return
                if (n in goals.indices) { goals.removeAt(n); writeGoals(p.username, goals) }
            }
            "#start" -> {
                val goals = savedGoals(p.username)
                val n = arg.toIntOrNull() ?: return
                val g = goals.getOrNull(n) ?: return
                if (live) return tell(p, "stop the current task first (/copilot stop)")
                g["usedAt"] = System.currentTimeMillis()
                writeGoals(p.username, goals)
                val note = g["note"] as String?
                request(p, if (note != null) "${g["goal"]} (Where you left off: $note)" else g["goal"].toString(), n, note)
            }
            "help" -> tell(p, USAGE)
            "status" -> if (!live) tell(p, if (s?.note != null) "not running; last note: ${s.note}" else "not running")
                else tell(p, "${s!!.state}: ${s.goal}${if (s.status.isNotEmpty()) " | ${s.status}" else ""}")
            "stop" -> when {
                live -> { s!!.stoppedByOwner = true; end(s, "stopped by the owner"); tell(p, "stopped; you have the controls") }
                s?.state == "requested" -> { end(s, "cancelled by the owner"); tell(p, "cancelled before an agent took over") }
                else -> tell(p, "nothing to stop")
            }
            "pause" -> if (s?.state != "running") tell(p, "not running") else pause(s, "paused by the owner")
            "resume" -> when {
                s?.state == "paused" -> resume(s)
                s?.state == "running" -> tell(p, "already running")
                s?.note != null -> request(p, "Continue the earlier task. Your previous note: ${s.note}")
                s?.own == true && PlayerMcp.connected(s.player) -> request(p, s.goal) // their own AI, stopped: it takes the same goal again
                else -> tell(p, "nothing to resume; give an instruction: /copilot <what to do>")
            }
            else -> if (live) { instruct(s!!, text); tell(p, if (s.own) "sent to your AI: \"$text\"" else "noted: \"$text\"") } else request(p, text)
        }
    }

    /** [word] (pause, resume, stop) for the agent run playing headless [p]: the database off the game thread; a stop also
     *  logs the character out now. */
    private fun headless(p: Player, word: String) {
        val name = Live.key(p.username)
        note(name, "headless agent: $word")
        Thread({
            // its agent run, or an AI with none (an MCP client's login): the Fleet view's orders reach both
            val said = try { platform.live.FleetOrders.order(platform.accounts.Characters.owner(name), listOf(name), word)["refused"] } catch (e: Exception) { e.message }
            if (said is Map<*, *> && said.isEmpty()) return@Thread
            note(name, "$word refused: $said")
        }, "agent-command").apply { isDaemon = true }.start()
    }

    internal fun instruct(s: Session, text: String) {
        platform.live.FleetOrders.answered(s.player)
        synchronized(s.instructions) { s.instructions.add(text) }
        if (s.state == "paused") resume(s)
    }

    private fun request(p: Player, goal: String, saved: Int = -1, note: String? = null) {
        // a boss's chamber kills a player waiting there for an agent's first turn (dead within six seconds); asked from outside, the fight tool walks them in and seats them in one go
        platform.rl.Boss.chamberOf(p, platform.rl.Episodes.task(platform.rl.Boss.TRIP_TASK))?.let {
            return tell(p, "step out of ${it.title}'s chamber first and ask again: the agent's fight walks you in and starts at once.")
        }
        val prev = sessions[Live.key(p.username)]
        val s = Session("${Live.key(p.username)}-${java.lang.Long.toString(System.currentTimeMillis(), 36)}", Live.key(p.username), goal, saved,
            if (saved >= 0) note else prev?.note)
        sessions[s.player] = s
        // the player's own AI is connected (it called within the last minute): the task is its, not a dispatcher's
        s.own = PlayerMcp.connected(s.player) || PlayerMcp.served(s.player) // or a machine of theirs serves its requests (just copilot)
        if (s.own) tell(p, "queued \"$goal\"; your own AI takes it from here. Clicking pauses it.")
        else if (System.currentTimeMillis() - lastPoll > 60_000) {
            val ago = if (lastPoll > 0) "last seen ${(System.currentTimeMillis() - lastPoll) / 60_000} min ago" else "none since the world started"
            tell(p, if (forAll) "queued \"$goal\", but your AI is not connected: add it in the Co-pilot tab's Connect, then ask it to call copilot_wait." else "queued \"$goal\", but no agent dispatcher is running ($ago).")
        } else tell(p, "queued \"$goal\"; an agent takes over shortly. Clicking pauses it.")
    }

    @Synchronized fun pause(s: Session, reason: String) {
        if (s.state != "running") return
        note(s.player, "paused: $reason")
        s.state = "paused"
        s.pausedAt = System.currentTimeMillis()
        count(s); save()
        val p = s.agent?.player
        // the agent's walk or action stops here, and a fight it handed off (Fights) with it; a human click being processed next starts its own
        p?.let { it.pulseManager.clear(); it.walkingQueue.reset() }
        Fights.stop(s.player)
        tell(p, "paused${if (reason.startsWith("paused")) "" else " ($reason)"}. /copilot resume or /copilot stop.")
    }

    @Synchronized internal fun resume(s: Session) {
        if (s.state != "paused") return
        note(s.player, "resumed")
        s.state = "running"
        s.pausedAt = null
        s.countedFrom = now()
        s.resumed = true
        tell(s.agent?.player, if (s.own) "resuming; your AI has the controls" else "resuming; the agent has the controls")
    }

    @Synchronized fun end(s: Session, why: String, summary: String? = null, note: String? = null) {
        if (s.state == "stopped") return
        note(s.player, "ended: $why")
        if (s.state == "running") s.agent?.player?.let { it.pulseManager.clear(); it.walkingQueue.reset() }
        Fights.stop(s.player)
        s.state = "stopped"
        count(s); save()
        if (s.agent != null) AgentKeys.revoke(s.player) // the co-pilot's key ends with its session
        s.endedAt = System.currentTimeMillis()
        s.summary = summary ?: why
        if (note != null) {
            s.note = note
            // a saved goal remembers where the agent left off, so starting it again continues
            if (s.saved >= 0) savedGoals(s.player).let { goals -> goals.getOrNull(s.saved)?.let { it["note"] = note; writeGoals(s.player, goals) } }
        }
        s.agent?.let { a -> Agents.online.remove(a.name, a) }
        s.agent = null
    }

    // ---- the dispatcher's side (the MCP tools) ----

    /** Every session, without counting as a dispatcher's poll (for the roster, platform.live.Live). */
    fun active(): List<Map<String, Any?>> = sessions.values.map { it.view() }

    /** A dispatcher's poll; [model] is its last look at its model (whether the model answered), when it sends one. */
    fun requests(model: Boolean? = null): List<Map<String, Any?>> {
        lastPoll = System.currentTimeMillis()
        if (model != null) { modelAnswered = model; modelAt = lastPoll }
        return sessions.values.filter { !it.own }.map { it.view() }
    }

    // ---- whether a co-pilot can run now: GET /api/copilot/health ----
    // The world cannot reach the model (vLLM listens on the host's loopback and the services' own network), so the
    // dispatcher, which can, looks every 15 s and says so on its poll; its word is kept 30 s.

    @Volatile private var modelAnswered = false
    @Volatile private var modelAt = 0L
    private const val HEALTH_MS = 30_000L

    /** online: a dispatcher polled and its model answered within the last 30 s. */
    fun health(now: Long = System.currentTimeMillis()): Map<String, Any?> {
        val dispatcher = now - lastPoll < HEALTH_MS
        val model = modelAnswered && now - modelAt < HEALTH_MS
        return mapOf("online" to (dispatcher && model), "dispatcher" to dispatcher, "model" to model)
    }

    /** Claims a requested session: the player's own character becomes an agent, on their live connection. On the game thread. */
    @Synchronized fun attach(id: String): Map<String, Any?> {
        val s = sessions.values.firstOrNull { it.id == id } ?: throw ToolError("no request $id")
        if (s.state != "requested") throw ToolError("request $id is ${s.state}")
        if (s.own) throw ToolError("request $id is for the player's own AI")
        val p = Repository.getPlayerByName(s.player)
        if (p == null || !p.isActive) { end(s, "player offline"); throw ToolError("the player is no longer online") }
        claim(s, p)
        // the key acts as this player only, and replaces any the character had
        return mapOf("session" to s.view(), AgentKeys.ARG to AgentKeys.issue(s.player))
    }

    /** [p]'s character becomes [s]'s agent, on their live connection. */
    private fun claim(s: Session, p: Player) {
        if (p.session is AgentSession) { end(s, "not a client"); throw ToolError("${s.player} is a headless agent, not a player at a client; co-pilot is for a human's own character") }
        if (!allowed(p)) { end(s, "not allowed"); throw ToolError("co-pilot is for this world's owners and staff") }
        Agents.online[s.player]?.let { if (it.player?.session is AgentSession) throw ToolError("that player is already an agent") }
        // what a staff character's person left open (an input prompt, a dialogue of a staff-only flow) is closed before
        // the AI has the controls: its callback was made with their rights and would run on the AI's answer
        if (p.details.accountInfo.rights != 0) p.interfaceManager.close()
        val a = Agent(s.player, live = true)
        Agents.online[s.player] = a
        s.agent = a
        s.state = "running"
        s.startedAt = System.currentTimeMillis()
        s.countedFrom = now()
        note(s.player, "attached: ${s.goal}")
        tell(p, if (s.own) "your AI has the controls: ${s.goal}. Click to take over." else "an agent has the controls: \"${s.goal}\". Clicking pauses it.")
    }

    /**
     * The session in which [p], at their client, has handed their character to their own AI (PlayerMcp: a call with the
     * player's MCP token): the running or paused one, or their waiting request, claimed now. Null when there is none:
     * the AI's next action takes the controls ([take]). On the game thread.
     */
    @Synchronized fun own(p: Player): Session? {
        val s = sessions[Live.key(p.username)] ?: return null
        if (s.agent != null && (s.state == "running" || s.state == "paused")) return s
        if (s.state != "requested") return null
        s.own = true
        claim(s, p)
        return s
    }

    /**
     * [p]'s own AI acts while its player is at the client with no session: it takes the controls as a co-pilot session
     * on [goal]. The person still wins:
     * their click pauses it and /copilot stop ends it, and after their stop it waits for their next goal. On the game thread.
     */
    @Synchronized fun take(p: Player, goal: String): Session {
        val key = Live.key(p.username)
        if (sessions[key]?.let { it.state == "stopped" && it.stoppedByOwner } == true)
            throw ToolError("your player stopped you (/copilot stop): call copilot_wait for their next goal")
        val s = Session("$key-${java.lang.Long.toString(System.currentTimeMillis(), 36)}", key, goal, -1, sessions[key]?.note)
        s.own = true
        sessions[key] = s
        claim(s, p)
        return s
    }

    /** Characters whose own AI was playing them with no client when their player's client logged in (PlayerMcp.yieldTo),
     *  with the AI's goal and when: the client's character is handed to the AI as a running session at once ([tick]). */
    private val handovers = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Long>>()
    const val HANDOVER_MS = 120_000L

    fun handOver(player: String, goal: String) { handovers[Live.key(player)] = goal to System.currentTimeMillis() }

    /** Whether [player]'s client is taking the character from their AI ([handOver]), or coming back to a session kept
     *  over a restart ([keep]), and has not come in yet. */
    fun handingOver(player: String): Boolean = Live.key(player).let { k ->
        handovers[k]?.let { System.currentTimeMillis() - it.second <= HANDOVER_MS } == true || rejoins[k]?.let { System.currentTimeMillis() - it.second <= HANDOVER_MS } == true }

    // ---- a restart (Restart): the sessions not stopped are kept, and each comes back as its person's client rejoins ----

    /** The sessions not stopped, as a restart keeps them: a dispatcher's that has the controls with its key. */
    internal fun kept(): List<Map<String, Any?>> = sessions.values.filter { it.state != "stopped" }.map { s ->
        mapOf("id" to s.id, "player" to s.player, "goal" to s.goal, "state" to s.state, "saved" to s.saved, "note" to s.note, "own" to s.own,
            "status" to s.status, "instructions" to synchronized(s.instructions) { s.instructions.toList() }, "seq" to s.agent?.log?.last,
            "key" to (if (!s.own && s.agent != null) AgentKeys.keyOf(s.player) else null))
    }

    /** Sessions a restart kept, by player, with when the world came back: each waits [HANDOVER_MS] for its person's
     *  client (which rejoins by itself, the client's AcademyRejoin), and [tick] gives it back as it comes in. */
    private val rejoins = java.util.concurrent.ConcurrentHashMap<String, Pair<Map<String, Any?>, Long>>()

    internal fun keep(kept: List<Map<String, Any?>>) { for (v in kept) rejoins[Live.key(v["player"].toString())] = v to System.currentTimeMillis() }

    /**
     * [p]'s client is back after the restart: the session [v] kept comes back with its goal, its note and what its person
     * typed. Their own AI's has the controls again at once (paused, if it was), and the AI's next copilot_wait says
     * "resumed: continue <goal>"; so does a dispatcher's that had them, with the key it was given (copilot_attach), so
     * the dispatcher's next call with that key carries on and nothing is attached again. A request no one had taken up
     * is a request again.
     */
    @Suppress("UNCHECKED_CAST")
    private fun rejoin(p: Player, v: Map<String, Any?>) {
        val key = Live.key(p.username)
        val s = Session(v["id"].toString(), key, v["goal"].toString(), (v["saved"] as? Number)?.toInt() ?: -1, v["note"]?.toString())
        s.own = v["own"] == true
        s.status = v["status"]?.toString() ?: ""
        synchronized(s.instructions) { s.instructions.addAll((v["instructions"] as? List<Any?>).orEmpty().map { it.toString() }) }
        sessions[key] = s
        note(key, "kept over the restart: ${v["state"]} \"${s.goal}\"")
        val agentKey = v["key"] as? String
        if (v["state"] == "requested" || (!s.own && agentKey == null)) return tell(p, "your task is kept after the update: \"${s.goal}\"")
        // the key and "resumed" before the session runs: its AI is calling all along, and the first call to find it running must pass
        agentKey?.let { AgentKeys.restore(key, it) }
        s.resumed = true
        try { claim(s, p) } catch (e: ToolError) {
            if (agentKey != null) AgentKeys.revoke(key)
            return note(key, "not given back: ${e.message}")
        }
        (v["seq"] as? Number)?.let { s.agent?.log?.resume(it.toLong()) } // its AI's `since` reads on
        if (v["state"] == "paused") pause(s, "paused by the owner")
    }

    /** What [player]'s player typed to their own AI since it last heard, while its session is running: the next tool
     *  result carries it, so the AI can change course mid-turn. */
    fun heard(player: String): List<String> {
        val s = sessions[Live.key(player)]?.takeIf { it.own && it.state == "running" } ?: return emptyList()
        return synchronized(s.instructions) { s.instructions.toList().also { s.instructions.clear() } }
    }

    /**
     * A player's own AI waiting for its player: blocks (an HTTP thread) while there is nothing for it to do (no task, a
     * stopped one, or a paused one with no new instruction), for at most [maxMs]. A waiting request is claimed. Returns
     * the state, the goal and what the owner typed since the last call.
     */
    fun waitOwn(player: String, maxMs: Long): Any {
        val key = Live.key(player)
        if (sessions[key]?.state == "running") return owned(key)
        // parked (Waits): checked once a tick on the game thread, where a requested session is taken; while it waits the
        // tab shows the AI ready (panel's "own"), however long it has waited
        waiting.merge(key, 1, Int::plus)
        val parked = Waits.park(System.currentTimeMillis() + maxMs) { out ->
            val state = sessions[key]?.state
            if (state == "requested") Repository.getPlayerByName(key)?.takeIf { it.isActive }?.let { own(it) }
            // a character no client is in has no session: its player speaks to it from the Fleet view
            if (state != "running" && state != "requested") platform.live.FleetOrders.waited(key, out)?.let { return@park it }
            if (out || state == "running" || state == "requested") owned(key) else null
        }
        parked.future.whenComplete { _, _ -> waiting.computeIfPresent(key) { _, n -> (n - 1).takeIf { it > 0 } } }
        return parked
    }

    private fun owned(key: String): Map<String, Any?> {
        val s = sessions[key] ?: return mapOf("state" to "none", "goal" to "", "instructions" to emptyList<String>(), "next" to "no task: wait again, or act and you take the controls")
        val got = synchronized(s.instructions) { s.instructions.toList().also { s.instructions.clear() } }
        val next = when (s.state) {
            "running" -> if (s.resumed) "resumed: continue ${s.goal}" else "go: ${s.goal}"
            "paused" -> "paused by your player: call copilot_wait again to wait for them"
            else -> if (s.stoppedByOwner) "stopped by your player: wait for their next goal" else "no task: wait again, or act and you take the controls"
        }
        if (s.state == "running") s.resumed = false
        return mapOf("state" to s.state, "goal" to s.goal, "instructions" to got, "next" to next)
    }

    /** Until the session leaves paused, has instructions, or stops, for at most [maxMs]: at once, or parked (Waits). */
    fun waitFor(player: String, maxMs: Long): Any {
        val s = sessions[Live.key(player)] ?: return mapOf("state" to "stopped", "instructions" to emptyList<String>(), "pausedForSeconds" to null, "goal" to "")
        fun waiting() = s.state == "paused" && synchronized(s.instructions) { s.instructions.isEmpty() }
        fun answer(): Map<String, Any?> {
            val got = synchronized(s.instructions) { s.instructions.toList().also { s.instructions.clear() } }
            return mapOf("state" to s.state, "instructions" to got, "pausedForSeconds" to s.pausedAt?.let { (System.currentTimeMillis() - it) / 1000 }, "goal" to s.goal)
        }
        if (!waiting()) return answer()
        return Waits.park(System.currentTimeMillis() + maxMs) { out -> if (out || !waiting()) answer() else null }
    }

    /** The agent's status line; [say] also puts it in the owner's chat, whole. False when there is no session. */
    fun setStatus(player: String, text: String, say: Boolean): Boolean {
        val s = sessions[Live.key(player)]?.takeIf { it.state != "stopped" } ?: return false
        s.status = text
        synchronized(s.lines) {
            s.lines.add(mapOf("t" to System.currentTimeMillis(), "text" to text))
            if (s.lines.size > 200) s.lines.subList(0, s.lines.size - 200).clear()
        }
        platform.live.Lines.add("copilot", s.player, text)
        if (say) tell(s.agent?.player, text)
        return true
    }

    fun finish(player: String, summary: String, note: String?): Boolean {
        val s = sessions[Live.key(player)]?.takeIf { it.state != "stopped" } ?: return false
        val p = s.agent?.player
        end(s, "the agent finished", summary, note)
        tell(p, "done: $summary")
        return true
    }

    /** Each tick: a session whose player logged out (or changed) ends; a handed-over character's client login is the AI's. */
    fun tick() {
        if (rejoins.isNotEmpty()) for ((key, r) in rejoins) {
            if (System.currentTimeMillis() - r.second > HANDOVER_MS) { rejoins.remove(key); continue }
            val p = Repository.getPlayerByName(key)?.takeIf { it.isActive && it.isPlaying && it.session !is AgentSession } ?: continue
            rejoins.remove(key)
            if (sessions[key]?.state.let { it == "running" || it == "paused" || it == "requested" }) continue
            rejoin(p, r.first)
        }
        if (handovers.isNotEmpty()) for ((key, h) in handovers) {
            if (System.currentTimeMillis() - h.second > HANDOVER_MS) { handovers.remove(key); continue }
            val p = Repository.getPlayerByName(key)?.takeIf { it.isActive && it.isPlaying && it.session !is AgentSession } ?: continue
            handovers.remove(key)
            if (sessions[key]?.state.let { it == "running" || it == "paused" }) continue
            try { take(p, h.first) } catch (e: ToolError) { note(key, "handover refused: ${e.message}") }
        }
        var live = false
        for (s in sessions.values) {
            // the name icon shows the co-pilot while it holds the controls: the appearance goes out again as that changes
            if ((s.state == "running") != s.iconShown) { s.iconShown = !s.iconShown; Repository.getPlayerByName(s.player)?.updateAppearance() }
            if (s.state == "stopped") continue
            val p = Repository.getPlayerByName(s.player)
            if (p == null || !p.isActive || (s.agent != null && Agents.online[s.player] !== s.agent)) end(s, "player logged out")
            else live = true
        }
        if (!live && injected.isNotEmpty()) injected.clear() // a mark whose packet was never processed goes with the last session
        Spectate.tick(sessions.values)
        // a long session's time, and the XP an AI gained (a resident has no session), reach the files about once a
        // minute, so a restart loses little of them
        if (++ticks % 100 == 0) { if (live) sessions.values.forEach { count(it) }; save() }
    }

    // ---- time with an agent at the controls, per account: data/academy/copilot-time.json (name -> milliseconds) ----

    /** The clock the time is counted on (a test moves it). */
    internal var now: () -> Long = System::currentTimeMillis
    private var ticks = 0
    private val timeFile get() = File(ServerConstants.DATA_PATH, "academy/copilot-time.json")
    private val botted: java.util.concurrent.ConcurrentHashMap<String, Long> by lazy {
        java.util.concurrent.ConcurrentHashMap<String, Long>().also { m ->
            try { (JSONParser().parse(timeFile.readText()) as Map<*, *>).forEach { (k, v) -> m[k.toString()] = (v as Number).toLong() } } catch (e: Exception) {}
        }
    }
    @Volatile private var unsaved = false

    /** Adds what a session has run since it was last counted to its account's total; it goes on counting only while running. */
    @Synchronized private fun count(s: Session) {
        val from = s.countedFrom ?: return
        val t = now()
        botted.merge(s.player, t - from, Long::plus)
        s.countedFrom = if (s.state == "running") t else null
        unsaved = true
    }

    /** A deleted character's time and XP under an AI, and its saved goals, go (platform.live.Erasure). */
    @Synchronized fun forget(player: String) {
        val k = Live.key(player)
        goalsFile(k).delete()
        if ((botted.remove(k) != null) or (gained.remove(k) != null) or (scripts.remove(k) != null) or (kills.counts.remove(k) != null) or (items.counts.remove(k) != null)) { unsaved = true; save() }
    }

    /** A renamed character keeps its time and XP under an AI and its saved goals, under [new] (platform.accounts.Rename). */
    @Synchronized fun rename(old: String, new: String) {
        val (o, n) = Live.key(old) to Live.key(new)
        goalsFile(o).takeIf { it.isFile }?.renameTo(goalsFile(n))
        val time = botted.remove(o); val xp = gained.remove(o); val script = scripts.remove(o)
        time?.let { botted[n] = it }; xp?.let { gained[n] = it }; script?.let { scripts[n] = it }
        val killed = kills.counts.remove(o)?.also { kills.counts[n] = it }; val logged = items.counts.remove(o)?.also { items.counts[n] = it }
        if (time != null || xp != null || script != null || killed != null || logged != null) { unsaved = true; save() }
    }

    /** Writes the time and the XP counted since the last save: at a pause, at an end, and about once a minute between. */
    private fun save() {
        if (!unsaved) return
        unsaved = false
        try {
            timeFile.parentFile.mkdirs()
            timeFile.writeText(JSONObject.toJSONString(botted.toMap()))
            writeXp()
        } catch (e: Exception) { unsaved = true }
    }

    // ---- progress with an agent at the controls, per account and skill: data/academy/copilot-xp.json
    //      ({"since": ms, "accounts": {name: [xp per skill]}}). Counted from the day the file was first written
    //      ([xpSince]): XP an agent earned before that is not known, so an older account's share starts at 0. ----

    private val xpFile get() = File(ServerConstants.DATA_PATH, "academy/copilot-xp.json")
    private val gained = java.util.concurrent.ConcurrentHashMap<String, DoubleArray>()
    /** The same of a player's own script ("scripts": PlayerMcp.scriptPlays), a bot's and not a model's; a script that does
     *  not say so is counted in [gained]. */
    private val scripts = java.util.concurrent.ConcurrentHashMap<String, DoubleArray>()
    /** When the counting began (ms): the hiscores say "since" it beside the share. */
    @Volatile var xpSince = 0L; private set
    private fun skills() = core.game.node.entity.skill.Skills.SKILL_NAME.size

    // ---- boss kills and collection log items with an agent at the controls, per account, in the same file: "kills"
    //      ({"since": ms, "accounts": {name: {boss: n}}}) and "log" (the same by item id), each counted from the day it
    //      was first written (a file from before has none, and starts them then). ----

    /** A count per account and key made with an AI at the controls, since [since] (ms). */
    class Tally {
        @Volatile var since = 0L; internal set
        internal val counts = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.ConcurrentHashMap<String, Int>>()
        /** [player]'s counts by key; empty when none. */
        fun of(player: String): Map<String, Int> = counts[Live.key(player)].orEmpty()
        internal fun json() = mapOf("since" to since, "accounts" to counts)
        internal fun read(d: Any?, now: Long) {
            counts.clear()
            since = ((d as? Map<*, *>)?.get("since") as? Number)?.toLong() ?: now
            ((d as? Map<*, *>)?.get("accounts") as? Map<*, *>)?.forEach { (k, v) ->
                counts[k.toString()] = java.util.concurrent.ConcurrentHashMap((v as Map<*, *>).entries.associate { (key, n) -> key.toString() to (n as Number).toInt() }) }
        }
    }
    /** Boss kills by the boss's name on the hiscores page (platform.live.Profiles). */
    val kills = Tally()
    /** Collection log items by item id. */
    val items = Tally()

    private fun tally(t: Tally, p: Player, key: String, n: Int) {
        if (n <= 0 || p.isArtificial || !Driver.isAi(p)) return
        t.counts.getOrPut(Live.key(p.username)) { java.util.concurrent.ConcurrentHashMap() }.merge(key, n, Int::plus)
        unsaved = true
    }

    /** A kill of [boss] counted for [p] (BossKillCounter, Zulrah): the AI's when one holds the controls ([Driver.isAi]). */
    @JvmStatic fun killed(p: Player, boss: String) = tally(kills, p, boss, 1)

    /** [amount] of collection log item [item] obtained by [p] (CollectionLog.obtain): the AI's when one holds the controls. */
    @JvmStatic fun obtained(p: Player, item: Int, amount: Int) = tally(items, p, item.toString(), amount)

    private fun writeXp() = xpFile.writeText(JSONObject.toJSONString(mapOf("since" to xpSince, "accounts" to gained.mapValues { it.value.toList() }, "scripts" to scripts.mapValues { it.value.toList() },
        "kills" to kills.json(), "log" to items.json())))

    /** Reads the file (at start, and in the test of a restart); a world without one starts counting now. */
    internal fun loadXp() {
        gained.clear(); scripts.clear()
        try {
            val d = JSONParser().parse(xpFile.readText()) as Map<*, *>
            xpSince = (d["since"] as Number).toLong()
            (d["accounts"] as Map<*, *>).forEach { (k, v) -> gained[k.toString()] = DoubleArray(skills()) { i -> ((v as List<*>).getOrNull(i) as? Number)?.toDouble() ?: 0.0 } }
            (d["scripts"] as? Map<*, *>)?.forEach { (k, v) -> scripts[k.toString()] = DoubleArray(skills()) { i -> ((v as List<*>).getOrNull(i) as? Number)?.toDouble() ?: 0.0 } }
            kills.read(d["kills"], System.currentTimeMillis()); items.read(d["log"], System.currentTimeMillis())
            if (d["kills"] == null || d["log"] == null) writeXp()
        } catch (e: Exception) {
            xpSince = System.currentTimeMillis()
            kills.read(null, xpSince); items.read(null, xpSince)
            try { xpFile.parentFile.mkdirs(); writeXp() } catch (_: Exception) {}
        }
    }
    init { loadXp() }

    /**
     * Skills.addExperience, on the game thread: [amount] XP in [slot] just reached [p]. It is the AI's when one holds
     * the controls ([Driver.isAi]: a running co-pilot session, or a character the agent layer logged in); paused (the
     * owner playing), requested or stopped, it is the player's own. A player's own script's is counted apart ([scripts]).
     * A scripted bot has no account and is not counted.
     */
    @JvmStatic fun gained(p: Player, slot: Int, amount: Double) {
        if (amount <= 0 || p.isArtificial || !Driver.isAi(p)) return
        (if (PlayerMcp.scriptPlays(p.username)) scripts else gained).getOrPut(Live.key(p.username)) { DoubleArray(skills()) }[slot] += amount
        unsaved = true
        Spectate.gained(p, slot, amount)
    }

    /** The same without a copy, for the website's rankings (read only); null when none was. */
    fun xpOf(player: String): DoubleArray? = gained[player]
    /** A player's own script's, the same way. */
    fun scriptXpOf(player: String): DoubleArray? = scripts[player]

    /** The XP per skill (by skill id) [player]'s character gained with a co-pilot at the controls. */
    fun xp(player: String): DoubleArray = gained[Live.key(player)]?.clone() ?: DoubleArray(skills())

    /** How long, in seconds, [player]'s character has been played by a co-pilot agent (the hiscores show it: rule M7). */
    fun seconds(player: String): Long =
        ((botted[Live.key(player)] ?: 0L) + (sessions[Live.key(player)]?.countedFrom?.let { now() - it } ?: 0L)) / 1000

    /** How many agent packets are marked and not yet seen (for the test of [mark]). */
    internal val marked: Int get() = injected.size

    // ---- the co-pilot tab: GET /api/copilot/panel?player= ----

    /** Characters whose own AI is blocked in copilot_wait right now: ready for a goal however long it has waited. */
    internal val waiting = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun panel(player: String): Map<String, Any?> {
        val s = sessions[Live.key(player)]
        return mapOf(
            "session" to s?.let { mapOf("state" to it.state, "goal" to it.goal, "status" to it.status, "note" to it.note, "summary" to it.summary,
                "saved" to it.saved, "lines" to synchronized(it.lines) { it.lines.takeLast(60) }) },
            "saved" to savedGoals(player),
            // the player's own AI counts as one: the tab's "no agent dispatcher running" is for a task nobody will take
            "own" to (PlayerMcp.connected(Live.key(player)) || PlayerMcp.served(player) || waiting.containsKey(Live.key(player))),
            // an AI token on the account: set up, but idle until the player asks it something (an MCP client only calls
            // when asked), so the tab tells them what to ask rather than "no AI"
            "linked" to (try { platform.accounts.McpTokens.list(platform.accounts.Characters.owner(Live.key(player))).isNotEmpty() } catch (e: Exception) { false }),
            "dispatcher" to (System.currentTimeMillis() - lastPoll < 60_000 || PlayerMcp.connected(Live.key(player)) || PlayerMcp.served(player) || waiting.containsKey(Live.key(player))))
    }

    // ---- saved goals: per player, data/academy/copilot/<player>.json ----

    private fun goalsFile(player: String) = File(ServerConstants.DATA_PATH, "academy/copilot/${Live.key(player).replace(Regex("[^a-z0-9_]"), "")}.json")

    @Suppress("UNCHECKED_CAST")
    fun savedGoals(player: String): MutableList<MutableMap<String, Any?>> = try {
        (JSONParser().parse(goalsFile(player).readText()) as JSONArray).map { HashMap(it as Map<String, Any?>) as MutableMap<String, Any?> }.toMutableList()
    } catch (e: Exception) { ArrayList() }

    private fun writeGoals(player: String, goals: List<Map<String, Any?>>) {
        val f = goalsFile(player)
        f.parentFile.mkdirs()
        f.writeText(JSONArray.toJSONString(goals.take(GOALS_MAX).map { JSONObject(it) }))
    }
}
