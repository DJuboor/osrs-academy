package platform.accounts

import com.sun.net.httpserver.HttpExchange
import org.json.simple.JSONValue
import platform.live.Http
import java.sql.Connection
import java.util.concurrent.ConcurrentHashMap

/**
 * The world is the hub of an account's agents: every agent run (the agent CLI's, on whichever
 * machine) says what it is doing here, and any machine of the account lists them, says something to one, pauses or
 * stops one through here. Kept in the account group's database beside the agents (AccountAgents), so every world of the
 * group answers the same:
 * - [RUNS]: one row a character an agent plays now (`name@worldId`), or a machine serving co-pilot requests
 *   (`copilot:<machine>`): its agent, machine, goal, model, state, XP/h, when it started and last said so, and what its
 *   player asked of it ([Cmd]: pause, stop).
 * - [LINES]: what each run did and said, newest last (the terminal stream of `just agent watch`, from any machine).
 * - [INBOX]: what its player said to it (`just agent say`), taken by the run at its next beat.
 *
 * A run beats every few seconds ([beat]: POST /api/agents/beat with its agent token, or a machine's for its co-pilot), and
 * its answer carries the player's word: stop, pause, and messages. A run that has not beaten for [STALE_MS] is gone
 * (its process died); its row is swept at the next beat of the account. Who is listed or told is the account's
 * machines' business only (manager tokens: AccountAgents.handle).
 */
object AgentRuns {
    const val RUNS = "academy_agent_runs"
    const val LINES = "academy_agent_lines"
    const val INBOX = "academy_agent_inbox"
    /** A run silent this long is gone. */
    const val STALE_MS = 90_000L
    /** Lines kept a run. */
    const val KEEP = 200
    const val TEXT_MAX = 240
    /** How long a character's pause or stop is trusted on its own world without asking the database again. */
    private const val CACHE_MS = 3_000L

    enum class Cmd { NONE, PAUSE, STOP }

    /** What this world last knew of a run (its own characters'), for PlayerMcp and the AI Spectator: no database on the game thread. */
    class Known(val cmd: Cmd, val goal: String?, val at: Long)
    private val known = ConcurrentHashMap<String, Known>()

    @Volatile private var made: Any? = null

    private fun key(name: String) = name.trim().lowercase().replace(' ', '_')

    private fun <T> db(block: (Connection) -> T): T? {
        val connect = LoginTokens.connect ?: return null
        return connect().use { c ->
            if (made !== connect) {
                c.createStatement().use {
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $RUNS (runkey VARCHAR(40) NOT NULL PRIMARY KEY, account VARCHAR(12) NOT NULL, agent VARCHAR(24), machine VARCHAR(32) NOT NULL, goal VARCHAR($TEXT_MAX) NOT NULL, model VARCHAR(96) NOT NULL, state VARCHAR(16) NOT NULL, xph BIGINT NOT NULL, started BIGINT NOT NULL, beat BIGINT NOT NULL, cmd VARCHAR(8) NOT NULL)")
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $LINES (runkey VARCHAR(40) NOT NULL, account VARCHAR(12) NOT NULL, t BIGINT NOT NULL, said VARCHAR($TEXT_MAX) NOT NULL)")
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $INBOX (runkey VARCHAR(40) NOT NULL, t BIGINT NOT NULL, said VARCHAR($TEXT_MAX) NOT NULL)")
                }
                made = connect
            }
            block(c)
        }
    }

    /** A run's row as the hub shows it. */
    class Run(val character: String, val account: String, val agent: String?, val machine: String, val goal: String, val model: String,
              val state: String, val xph: Long, val started: Long, val beat: Long, val cmd: Cmd) {
        val copilot get() = character.startsWith("copilot:")
        /** name@world as players write it (the world's list name), or the machine's co-pilot. */
        fun shown(): String = if (copilot) character else character.substringBefore('@') + "@" + Characters.worldName(character.substringAfter('@').toIntOrNull() ?: 0)
        fun view(now: Long) = linkedMapOf("character" to shown(), "agent" to agent, "machine" to machine, "goal" to goal, "model" to model,
            "state" to (if (cmd == Cmd.PAUSE && state != "stopping") "paused" else if (cmd == Cmd.STOP) "stopping" else state), "xph" to xph,
            "started" to started, "beat" to beat, "seconds" to (now - beat) / 1000)
    }

    private fun cmdOf(s: String?) = when (s) { "pause" -> Cmd.PAUSE; "stop" -> Cmd.STOP; else -> Cmd.NONE }
    private fun word(c: Cmd) = when (c) { Cmd.PAUSE -> "pause"; Cmd.STOP -> "stop"; Cmd.NONE -> "" }

    private fun read(r: java.sql.ResultSet) = Run(r.getString(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getString(6),
        r.getString(7), r.getLong(8), r.getLong(9), r.getLong(10), cmdOf(r.getString(11)))
    private const val COLUMNS = "runkey, account, agent, machine, goal, model, state, xph, started, beat, cmd"

    /** [account]'s runs that beat within [STALE_MS]: its agents' characters and its machines' co-pilots. */
    fun of(account: String, now: Long = System.currentTimeMillis()): List<Run> = db { c ->
        c.prepareStatement("SELECT $COLUMNS FROM $RUNS WHERE account = ? AND beat > ? ORDER BY started").use { s ->
            s.setString(1, key(account)); s.setLong(2, now - STALE_MS); s.executeQuery().use { r -> generateSequence { if (r.next()) read(r) else null }.toList() }
        }
    } ?: emptyList()

    fun get(character: String): Run? = db { c ->
        c.prepareStatement("SELECT $COLUMNS FROM $RUNS WHERE runkey = ?").use { s -> s.setString(1, character); s.executeQuery().use { r -> if (r.next()) read(r) else null } }
    }

    /** The row's key of [name]@[world]. */
    fun id(name: String, world: Int) = "${key(name)}@$world"

    /**
     * A run's beat: its row written ([start]: a new run, whose player's earlier stop and pause no longer hold), its new
     * [lines] kept, and the player's word for it: (cmd, messages said since its last beat). A run that says it
     * [ended] goes, with its inbox. Null when this world keeps no accounts.
     */
    fun beat(account: String, character: String, agent: String?, machine: String, goal: String, model: String, state: String, xph: Long,
             lines: List<String>, start: Boolean, now: Long = System.currentTimeMillis()): Pair<Cmd, List<String>>? = db { c ->
        val acc = key(account)
        val was = c.prepareStatement("SELECT $COLUMNS FROM $RUNS WHERE runkey = ?").use { s -> s.setString(1, character); s.executeQuery().use { r -> if (r.next()) read(r) else null } }
        if (state == "stopped") {
            for (t in listOf(RUNS, INBOX)) c.prepareStatement("DELETE FROM $t WHERE runkey = ?").use { it.setString(1, character); it.executeUpdate() }
            known.remove(character)
            return@db Cmd.STOP to emptyList()
        }
        val cmd = if (start || was == null || was.account != acc) Cmd.NONE else was.cmd
        val started = if (start || was == null || was.account != acc) now else was.started
        c.prepareStatement("DELETE FROM $RUNS WHERE runkey = ? OR (account = ? AND beat <= ?)").use { it.setString(1, character); it.setString(2, acc); it.setLong(3, now - STALE_MS); it.executeUpdate() }
        c.prepareStatement("INSERT INTO $RUNS ($COLUMNS) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)").use {
            it.setString(1, character); it.setString(2, acc); it.setString(3, agent); it.setString(4, machine.take(32)); it.setString(5, goal.take(TEXT_MAX))
            it.setString(6, model.take(96)); it.setString(7, state.take(16)); it.setLong(8, xph); it.setLong(9, started); it.setLong(10, now); it.setString(11, word(cmd))
            it.executeUpdate()
        }
        if (start) c.prepareStatement("DELETE FROM $INBOX WHERE runkey = ?").use { it.setString(1, character); it.executeUpdate() }
        add(c, acc, character, lines, now)
        val said = c.prepareStatement("SELECT said FROM $INBOX WHERE runkey = ? ORDER BY t").use { s -> s.setString(1, character); s.executeQuery().use { r -> generateSequence { if (r.next()) r.getString(1) else null }.toList() } }
        if (said.isNotEmpty()) c.prepareStatement("DELETE FROM $INBOX WHERE runkey = ?").use { it.setString(1, character); it.executeUpdate() }
        if (!character.startsWith("copilot:")) known[character] = Known(cmd, goal, now)
        cmd to said
    }

    private fun add(c: Connection, account: String, character: String, lines: List<String>, now: Long) {
        if (lines.isEmpty()) return
        lines.takeLast(KEEP).forEachIndexed { i, text ->
            c.prepareStatement("INSERT INTO $LINES (runkey, account, t, said) VALUES (?, ?, ?, ?)").use {
                it.setString(1, character); it.setString(2, account); it.setLong(3, now * 100 + i); it.setString(4, text.take(TEXT_MAX)); it.executeUpdate()
            }
        }
        // the oldest past KEEP go
        val cut = c.prepareStatement("SELECT t FROM $LINES WHERE runkey = ? ORDER BY t DESC LIMIT 1 OFFSET $KEEP").use { s -> s.setString(1, character); s.executeQuery().use { r -> if (r.next()) r.getLong(1) else null } }
        if (cut != null) c.prepareStatement("DELETE FROM $LINES WHERE runkey = ? AND t <= ?").use { it.setString(1, character); it.setLong(2, cut); it.executeUpdate() }
    }

    /** [account]'s lines of [characters] (row keys) after [since] (a line's `t`), oldest first, at most [KEEP]. */
    fun lines(account: String, characters: List<String>, since: Long): List<Map<String, Any?>> {
        if (characters.isEmpty()) return emptyList()
        return db { c ->
            c.prepareStatement("SELECT runkey, t, said FROM $LINES WHERE account = ? AND t > ? AND runkey IN (${characters.joinToString(",") { "?" }}) ORDER BY t LIMIT $KEEP").use { s ->
                s.setString(1, key(account)); s.setLong(2, since); characters.forEachIndexed { i, ch -> s.setString(i + 3, ch) }
                s.executeQuery().use { r -> generateSequence { if (r.next()) linkedMapOf<String, Any?>("character" to r.getString(1), "t" to r.getLong(2), "text" to r.getString(3)) else null }.toList() }
            }
        } ?: emptyList()
    }

    /** Each of [characters]' (row keys) newest line, of [account]'s runs: the Agents panel's action line. */
    fun newest(account: String, characters: List<String>): Map<String, String> = if (characters.isEmpty()) emptyMap() else db { c ->
        c.prepareStatement("SELECT said FROM $LINES WHERE account = ? AND runkey = ? ORDER BY t DESC LIMIT 1").use { s ->
            characters.mapNotNull { ch ->
                s.setString(1, key(account)); s.setString(2, ch)
                s.executeQuery().use { r -> if (r.next()) ch to r.getString(1) else null }
            }.toMap()
        }
    } ?: emptyMap()

    /** The player said [text] to the run of [character]: false when no run of [account]'s plays it. */
    fun say(account: String, character: String, text: String, now: Long = System.currentTimeMillis()): Boolean = db { c ->
        val run = c.prepareStatement("SELECT account, beat FROM $RUNS WHERE runkey = ?").use { s -> s.setString(1, character); s.executeQuery().use { r -> if (r.next()) r.getString(1) to r.getLong(2) else null } }
        if (run == null || run.first != key(account) || run.second <= now - STALE_MS) return@db false
        c.prepareStatement("INSERT INTO $INBOX (runkey, t, said) VALUES (?, ?, ?)").use { it.setString(1, character); it.setLong(2, now); it.setString(3, text.take(TEXT_MAX)); it.executeUpdate() }
        add(c, key(account), character, listOf("you: $text"), now)
        true
    } ?: false

    /** The player's [cmd] for the run of [character] (none resumes a paused one): false when no run of [account]'s plays it. */
    fun command(account: String, character: String, cmd: Cmd, now: Long = System.currentTimeMillis()): Boolean = (db { c ->
        c.prepareStatement("UPDATE $RUNS SET cmd = ? WHERE runkey = ? AND account = ? AND beat > ?").use {
            it.setString(1, word(cmd)); it.setString(2, character); it.setString(3, key(account)); it.setLong(4, now - STALE_MS); it.executeUpdate() > 0
        }.also { if (it) add(c, key(account), character, listOf(when (cmd) { Cmd.PAUSE -> "paused by you"; Cmd.STOP -> "stopped by you"; Cmd.NONE -> "resumed by you" }), now) }
    } ?: false).also {
        if (!it) return@also
        known[character] = Known(cmd, known[character]?.goal, now)
        // resumed from any machine: the Fleet view's hold on it ends too
        if (cmd == Cmd.NONE && character == id(character.substringBefore('@'), Characters.here())) platform.live.FleetOrders.release(character.substringBefore('@'))
    }

    /** What [character] (a row key of this world) was last told, asked of the database at most every [CACHE_MS]: PlayerMcp
     *  refuses an agent's actions while its player paused or stopped it. Off the game thread. */
    fun cmd(character: String, now: Long = System.currentTimeMillis()): Cmd {
        known[character]?.let { if (now - it.at < CACHE_MS) return it.cmd }
        val run = try { get(character) } catch (e: Exception) { null }
        val k = Known(run?.cmd ?: Cmd.NONE, run?.goal, now)
        known[character] = k
        return k.cmd
    }

    /** What this world last knew of [character]'s run (its pause and goal), with no database: the AI Spectator's. */
    fun known(character: String): Known? = known[character]

    /** The machine a token's label names: "OSRS agent on spark" is spark's. */
    fun machine(label: String?): String = label?.substringAfter(" on ", label)?.trim()?.ifEmpty { null } ?: "this machine"

    /** The tests' clean start. */
    internal fun clear() { known.clear() }

    // ---- the game client's Connect page (the co-pilot tab's panel) ----

    /** A sign-in that called within this long shows as connected. */
    const val CONNECTED_MS = 120_000L

    /**
     * What the Connect page shows [player]'s account: `ais`, its signed-in AIs (a player grant by its app's name, a machine
     * by its own and the model its co-pilot runs), each connected when it called within [CONNECTED_MS]. No machine's
     * sign-in waits there to be clicked: the person types its code ([device]). Off the game thread.
     */
    fun panel(player: String, now: Long = System.currentTimeMillis()): Map<String, Any?> {
        val account = Characters.owner(player)
        val copilots = of(account, now).filter { it.copilot }
        val ais = McpTokens.list(account).filter { it["kind"] != McpTokens.Grant.AGENT }.map { t ->
            val manager = t["kind"] == McpTokens.Grant.MANAGER
            val name = if (manager) machine(t["label"]?.toString()) else t["label"]?.toString() ?: "Your AI"
            linkedMapOf("id" to t["id"], "name" to name, "kind" to t["kind"],
                "model" to (if (manager) copilots.firstOrNull { it.machine == name }?.model?.ifEmpty { null } else null),
                "connected" to (now - ((t["lastUsed"] as? Long) ?: 0L) < CONNECTED_MS))
        }
        return mapOf("ais" to ais)
    }

    /**
     * From the player's own client (its session key and login secret), with the code their machine's terminal shows:
     * POST /api/devices/approve {player, code, check: true} answers what that sign-in is ({device: {code, machine, what, from}}: what it
     * would be let do, the address it began from) and approves nothing, for the person to check before approving or denying it.
     */
    fun device(ex: HttpExchange) {
        if (ex.requestMethod != "POST") return Http.json(ex, mapOf("error" to "POST"), 405)
        val b = Http.body(ex)
        val account = Characters.owner(McpTokens.owner(ex, b) ?: return)
        val address = platform.live.Access.address(ex)
        val code = b["code"]?.toString() ?: ""
        val action = ex.requestURI.path.removePrefix("/api/devices/")
        if (action !in setOf("approve", "deny")) return Http.json(ex, mapOf("error" to "POST /api/devices/approve or /deny"), 404)
        if (action == "approve" && b["check"] == true) return OAuth.look(code, address).let { (d, why) -> if (d == null) Http.json(ex, mapOf("error" to why), 409) else Http.json(ex, mapOf("device" to d)) }
        val allow = action == "approve"
        // an AI let in is a sign-in: with two-factor on it gives a code, which the page the machine names asks for
        if (allow && !McpTokens.coded(ex, emptyMap<String, Any>(), account, "Two-factor is on: open the address your machine shows, and sign in there.")) return
        OAuth.decide(account, address, code, allow)?.let { return Http.json(ex, mapOf("error" to it), 409) }
        Http.json(ex, mapOf((if (allow) "approved" else "denied") to true))
    }

    // ---- the routes (AccountAgents.handle hands them here) ----

    /**
     * POST /api/agents/beat {character, goal, model, state, xph, lines, start} with an agent's token (a character of its
     * own), or a machine's (`copilot: true`: its co-pilot; or a character of the player's it serves as co-pilot):
     * {cmd: ""|pause|stop, messages: [...]}.
     */
    fun beat(ex: HttpExchange, account: String, grant: McpTokens.Grant, bearer: String) {
        val b = Http.body(ex)
        val label = McpTokens.labelOf(if (grant.kind == McpTokens.Grant.AGENT) grant.parent ?: "" else McpTokens.hash(bearer))
        val machine = machine(label)
        val character: String
        if (b["copilot"] == true) {
            if (grant.kind != McpTokens.Grant.MANAGER) return Http.json(ex, mapOf("error" to "a co-pilot beats with its machine's token"), 403)
            character = "copilot:" + machine.take(24)
        } else {
            val (n, w) = try { Characters.resolve(account, b["character"]?.toString()) } catch (e: Characters.Refused) { return Http.json(ex, mapOf("error" to e.message), 404) }
            val owner = AccountAgents.owner(n, w)
            val ok = if (grant.kind == McpTokens.Grant.AGENT) owner == grant.agent else grant.kind == McpTokens.Grant.MANAGER && owner == null
            if (!ok) return Http.json(ex, mapOf("error" to "$n@${Characters.worldName(w)} is not this token's to play", "code" to "out_of_scope"), 403)
            character = id(n, w)
        }
        val lines = (b["lines"] as? List<*>)?.map { it.toString() }.orEmpty()
        val (cmd, said) = beat(account, character, grant.agent, machine, b["goal"]?.toString() ?: "", b["model"]?.toString() ?: "",
            b["state"]?.toString() ?: "running", (b["xph"] as? Number)?.toLong() ?: 0L, lines, b["start"] == true)
            ?: return Http.json(ex, mapOf("error" to "this world keeps no accounts"), 503)
        Http.json(ex, mapOf("cmd" to word(cmd), "messages" to said))
    }

    /** POST /api/agents/say {character, text}: the player's word to that run. */
    fun say(ex: HttpExchange, account: String) {
        val b = Http.body(ex)
        val text = platform.agent.Tools.ascii(b["text"]?.toString() ?: "").replace(Regex("\\s+"), " ").trim().take(TEXT_MAX)
        if (text.isEmpty()) return Http.json(ex, mapOf("error" to "say what"), 400)
        val (n, w) = try { Characters.resolve(account, b["character"]?.toString()) } catch (e: Characters.Refused) { return Http.json(ex, mapOf("error" to e.message), 404) }
        if (!say(account, id(n, w), text)) return Http.json(ex, mapOf("error" to "no agent of yours is playing $n@${Characters.worldName(w)} now"), 404)
        Http.json(ex, mapOf("told" to "$n@${Characters.worldName(w)}"))
    }

    /**
     * POST /api/agents/stop {character} (and /pause, /resume): the run is told at its next beat, and a stop ends what its
     * agent was doing on the character's world now (its character logged out): here, or on the world it is on.
     */
    fun command(ex: HttpExchange, account: String, cmd: Cmd, bearer: String) {
        val b = Http.body(ex)
        val (n, w) = try { Characters.resolve(account, b["character"]?.toString()) } catch (e: Characters.Refused) { return Http.json(ex, mapOf("error" to e.message), 404) }
        val shown = "$n@${Characters.worldName(w)}"
        if (!command(account, id(n, w), cmd)) return Http.json(ex, mapOf("error" to "no agent of yours is playing $shown now"), 404)
        if (cmd == Cmd.STOP) {
            if (w == Characters.here()) platform.agent.PlayerMcp.letGo(n, w)
            else if (b["carried"] != true) try {
                Characters.forward(w, "/api/agents/stop", JSONValue.toJSONString(mapOf("character" to shown, "carried" to true)), mapOf("Authorization" to "Bearer $bearer"))
            } catch (_: Exception) {} // the run stops at its next beat all the same
        }
        Http.json(ex, mapOf(when (cmd) { Cmd.STOP -> "stopping"; Cmd.PAUSE -> "paused"; Cmd.NONE -> "resumed" } to shown))
    }

    /** GET /api/agents/lines?characters=a@express,b@normal&since=t: their lines after `since`, and the newest `t`. */
    fun lines(ex: HttpExchange, account: String) {
        val q = Http.query(ex)
        val ids = (q["characters"] ?: "").split(',').filter { it.isNotBlank() }.take(20).mapNotNull { c ->
            try { Characters.resolve(account, c).let { (n, w) -> id(n, w) } } catch (e: Characters.Refused) { null }
        }
        val got = lines(account, ids, q["since"]?.toLongOrNull() ?: 0L).map { l ->
            val ch = l["character"].toString()
            l + ("character" to ch.substringBefore('@') + "@" + Characters.worldName(ch.substringAfter('@').toIntOrNull() ?: 0))
        }
        Http.json(ex, mapOf("lines" to got, "since" to (got.lastOrNull()?.get("t") ?: q["since"]?.toLongOrNull() ?: 0L)))
    }
}
