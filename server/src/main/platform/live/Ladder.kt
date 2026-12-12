package platform.live

import org.json.simple.JSONValue
import platform.accounts.Characters
import platform.accounts.LoginTokens
import platform.agent.Tool
import platform.agent.ToolError
import platform.rl.Duel
import java.io.File
import java.sql.Connection
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * The Ladder: a head-to-head benchmark of bots in the duel champions' kits, one ladder a kit (pure, tribrid, nh, main:
 * platform.rl.Duel.builds). Each bot runs on its entrant's own machine; the world never runs an entrant's code or weights.
 *
 * An entrant is an account's, and what plays is one of its versions ([enter]): frozen, its driver kind, declared model,
 * harness, code (a tag or hash of its prompt or bot) and budget, and its declared spend a game (dollars, tokens,
 * GPU-seconds). Any change to those is a new version, which starts unrated; every version stays listed, each rated on its
 * own, and an entrant plays at most [MAX_VERSIONS] of them on a ladder a season ([mayPlay]). Versions are kept beside the
 * accounts ([TABLE]).
 *
 * Each match's result comes in by [record] and is kept per ladder for the [SEASON] (data/logs/live/ladder-season-<n>.json:
 * every pair's wins and draws, the live ratings and the latest matches). A version's live rating is Glicko's ([glicko]: a
 * rating and its deviation, moved by each result as it comes in); the season's standing is the Bradley-Terry fit of every
 * result at once, the duel ratings' (Ratings.fitPairs, research/rl/rs_rl/record.py's elo and elo_ci), with 95% intervals.
 * The scripted duel bots' anchor ([SCRIPTED]) is 1000 in both.
 */
object Ladder {
    const val TABLE = "academy_ladder_entrants"
    /** Entrants an account holds. */
    const val MAX = 10
    /** The season: its tables and its version cap are its own. */
    const val SEASON = 1
    /** Versions of one entrant that play on one ladder a season. */
    const val MAX_VERSIONS = 3
    /** An entrant's driver kinds, by the key it registers with. */
    val KINDS = linkedMapOf("bot" to "written bot", "policy" to "trained policy", "model" to "live model")
    private val NAME = Regex("[a-z0-9][a-z0-9 _-]{0,23}")
    private const val FIELD = 80

    /** One anchor of the season's frozen panel: its entrant id, its name and what drives it. */
    class Anchor(val id: String, val name: String, val kind: String, val model: String, val harness: String)
    const val SCRIPTED = "anchor:scripted"
    const val MODEL = "anchor:model"
    val ANCHORS = listOf(
        Anchor(SCRIPTED, "Scripted bots", "scripted bot", "none", "the Duel Arena bots' fighter, elite, in the kit"),
        Anchor(MODEL, "Released model", "our RL", platform.agent.Fights.MODEL, "the seat server"),
    )

    /** What a version spends a game, as declared: dollars, tokens, GPU-seconds (null: not said). */
    data class Spend(val dollars: Double?, val tokens: Long?, val gpuSeconds: Double?) {
        fun view(): Map<String, Any?> = linkedMapOf("dollars" to dollars, "tokens" to tokens, "gpu_seconds" to gpuSeconds)
    }

    /** One version of an entrant, frozen: what it is and what it declares. */
    class Entrant(val account: String, val name: String, val version: Int, val kind: String, val model: String, val harness: String, val code: String,
                  val budget: String, val spend: Spend, val created: Long) {
        /** The entrant, whatever the version. */
        val entrant get() = "$account/$name"
        /** This version, as the tables rate it. */
        val id get() = "$entrant@$version"
        fun same(o: Entrant) = kind == o.kind && model == o.model && harness == o.harness && code == o.code && budget == o.budget && spend == o.spend
        fun view(): Map<String, Any?> = linkedMapOf("entrant" to id, "name" to name, "version" to version, "account" to account, "kind" to KINDS[kind],
            "declared" to linkedMapOf("model" to model, "harness" to harness, "code" to code, "budget" to budget), "spend_per_game" to spend.view())
    }

    // ---- entrants and their versions: beside the accounts (the login tokens' database) ----

    @Volatile private var made: Any? = null
    private val known = ConcurrentHashMap<String, Pair<Entrant?, Long>>()
    private const val CACHE_MS = 60_000L

    private fun <T> db(block: (Connection) -> T): T? {
        val connect = LoginTokens.connect ?: return null
        return connect().use { c ->
            if (made !== connect) {
                c.createStatement().use { it.executeUpdate("CREATE TABLE IF NOT EXISTS $TABLE (account VARCHAR(12) NOT NULL, name VARCHAR(24) NOT NULL, version INT NOT NULL, kind VARCHAR(8) NOT NULL, model VARCHAR($FIELD) NOT NULL, harness VARCHAR($FIELD) NOT NULL, code VARCHAR($FIELD) NOT NULL, budget VARCHAR($FIELD) NOT NULL, dollars DOUBLE, tokens BIGINT, gpu_seconds DOUBLE, created BIGINT NOT NULL, PRIMARY KEY (account, name, version))") }
                made = connect
            }
            block(c)
        }
    }

    private fun row(r: java.sql.ResultSet): Entrant {
        fun <T> maybe(v: T) = if (r.wasNull()) null else v
        return Entrant(r.getString(1), r.getString(2), r.getInt(3), r.getString(4), r.getString(5), r.getString(6), r.getString(7), r.getString(8),
            Spend(maybe(r.getDouble(9)), maybe(r.getLong(10)), maybe(r.getDouble(11))), r.getLong(12))
    }
    private const val COLUMNS = "account, name, version, kind, model, harness, code, budget, dollars, tokens, gpu_seconds, created"

    /** [account]'s entrants, every version, oldest first. */
    fun entrants(account: String): List<Entrant> = db { c ->
        c.prepareStatement("SELECT $COLUMNS FROM $TABLE WHERE account = ? ORDER BY name, version").use { s ->
            s.setString(1, Live.key(account)); s.executeQuery().use { r -> generateSequence { if (r.next()) row(r) else null }.toList() }
        }
    } ?: emptyList()

    /** The version [id] ("<account>/<name>@<version>"), or null. */
    fun entrant(id: String, now: Long = System.currentTimeMillis()): Entrant? {
        known[id]?.let { (e, at) -> if (now - at < CACHE_MS) return e }
        val e = id.substringAfterLast('@').toIntOrNull()?.let { v ->
            db { c ->
                c.prepareStatement("SELECT $COLUMNS FROM $TABLE WHERE account = ? AND name = ? AND version = ?").use { s ->
                    s.setString(1, id.substringBefore('/')); s.setString(2, id.substringAfter('/').substringBeforeLast('@')); s.setInt(3, v)
                    s.executeQuery().use { r -> if (r.next()) row(r) else null }
                }
            }
        }
        known[id] = e to now
        return e
    }

    /** Registers [raw] for [account]: its latest version when what it declares is unchanged, else a new version (the
     *  first, or the next), frozen and unrated. Why not: a [ToolError]. */
    fun enter(account: String, raw: String, kind: String, model: String, harness: String, code: String, budget: String, spend: Spend,
              now: Long = System.currentTimeMillis()): Entrant {
        val name = raw.trim().lowercase()
        if (!NAME.matches(name)) throw ToolError("an entrant's name is 1-24 letters, digits, spaces, - and _")
        if (kind !in KINDS) throw ToolError("kind is one of ${KINDS.keys.joinToString()} (${KINDS.entries.joinToString { "${it.key}: ${it.value}" }})")
        for ((k, v) in mapOf("model" to model, "harness" to harness, "code" to code, "budget" to budget)) if (v.length > FIELD) throw ToolError("$k: at most $FIELD characters")
        if (listOfNotNull(spend.dollars, spend.tokens?.toDouble(), spend.gpuSeconds).any { it < 0 || it.isNaN() }) throw ToolError("a spend is a number, 0 or more")
        val acct = Live.key(account)
        val have = entrants(acct)
        val latest = have.filter { it.name == name }.maxByOrNull { it.version }
        if (latest == null && have.map { it.name }.distinct().size >= MAX) throw ToolError("an account has at most $MAX entrants")
        val e = Entrant(acct, name, (latest?.version ?: 0) + 1, kind, model.trim(), harness.trim(), code.trim(), budget.trim(), spend, now)
        if (latest != null && latest.same(e)) return latest
        db { c ->
            c.prepareStatement("INSERT INTO $TABLE ($COLUMNS) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)").use {
                it.setString(1, acct); it.setString(2, name); it.setInt(3, e.version); it.setString(4, kind); it.setString(5, e.model); it.setString(6, e.harness)
                it.setString(7, e.code); it.setString(8, e.budget)
                if (spend.dollars == null) it.setNull(9, java.sql.Types.DOUBLE) else it.setDouble(9, spend.dollars)
                if (spend.tokens == null) it.setNull(10, java.sql.Types.BIGINT) else it.setLong(10, spend.tokens)
                if (spend.gpuSeconds == null) it.setNull(11, java.sql.Types.DOUBLE) else it.setDouble(11, spend.gpuSeconds)
                it.setLong(12, now)
                it.executeUpdate()
            }
        } ?: throw ToolError("this world keeps no accounts")
        known[e.id] = e to now
        return e
    }

    fun arenas(): List<String> = Duel.builds.keys.toList()

    // ---- the results and the ratings ----

    @Volatile internal var file = File("data/logs/live/ladder-season-$SEASON.json")
    /** kit -> "x\ty" (x before y) -> [x's wins, y's wins, draws] */
    private val pairs = HashMap<String, HashMap<String, IntArray>>()
    private val past = ArrayList<Map<String, Any?>>()
    private const val KEEP = 500
    private val fits = HashMap<String, Map<String, Any?>>()
    /** kit -> version -> [rating, deviation]: the live ratings (Glicko), each result applied as it comes in */
    private val live = HashMap<String, HashMap<String, DoubleArray>>()
    /** A new version's rating deviation, and the least any reaches (the scripted anchor's, fixed at 1000). */
    const val START_RD = 350.0
    const val MIN_RD = 30.0
    private val saver = Executors.newSingleThreadExecutor { r -> Thread(r, "ladder").apply { isDaemon = true } }

    internal fun key(x: String, y: String) = if (x < y) "$x\t$y" else "$y\t$x"

    init { load() }

    /** Glicko's update of (r, rd) after one game against (rj, rdj) scored [s] (1 a win, 0.5 a draw, 0 a loss). */
    internal fun glicko(r: Double, rd: Double, rj: Double, rdj: Double, s: Double): DoubleArray {
        val q = Math.log(10.0) / 400
        val g = 1 / Math.sqrt(1 + 3 * q * q * rdj * rdj / (Math.PI * Math.PI))
        val e = 1 / (1 + Math.pow(10.0, -g * (r - rj) / 400))
        val inv = 1 / (rd * rd) + q * q * g * g * e * (1 - e)
        return doubleArrayOf(r + q / inv * g * (s - e), maxOf(MIN_RD, Math.sqrt(1 / inv)))
    }

    /** The versions of [entrant] ("<account>/<name>") with a result on [kit]'s ladder this season. */
    fun versionsIn(kit: String, entrant: String): Set<String> = synchronized(this) {
        pairs[kit].orEmpty().keys.flatMap { it.split('\t') }.filter { it.substringBeforeLast('@') == entrant && !it.startsWith("anchor:") }.toSet()
    }

    /** Whether [e] may play on [kit]'s ladder: one of the [MAX_VERSIONS] of its entrant there this season. */
    fun mayPlay(kit: String, e: Entrant): Boolean = versionsIn(kit, e.entrant).let { e.id in it || it.size < MAX_VERSIONS }

    /** A match's result on [kit]'s ladder: [a] against [b] (versions' or anchors' ids), [winner] one of them or null for a
     *  draw, its length in [ticks] and its replay's id where one was kept. */
    fun record(kit: String, a: String, b: String, winner: String?, ticks: Int, replay: String? = null, now: Long = System.currentTimeMillis()) {
        require(kit in Duel.builds && a != b && (winner == null || winner == a || winner == b))
        val rec = linkedMapOf<String, Any?>("kit" to kit, "a" to a, "b" to b, "winner" to winner,
            "outcome" to if (winner == null) "draw" else "won by $winner", "ticks" to ticks, "replay" to replay, "end" to now)
        synchronized(this) {
            pairs.getOrPut(kit) { HashMap() }.getOrPut(key(a, b)) { IntArray(3) }.let { c -> if (winner == null) c[2]++ else c[if (winner == minOf(a, b)) 0 else 1]++ }
            val m = live.getOrPut(kit) { HashMap() }
            fun of(x: String) = if (x == SCRIPTED) doubleArrayOf(1000.0, MIN_RD) else m[x] ?: doubleArrayOf(1000.0, START_RD)
            val ra = of(a); val rb = of(b); val sa = if (winner == null) 0.5 else if (winner == a) 1.0 else 0.0
            if (a != SCRIPTED) m[a] = glicko(ra[0], ra[1], rb[0], rb[1], sa)
            if (b != SCRIPTED) m[b] = glicko(rb[0], rb[1], ra[0], ra[1], 1 - sa)
            past.add(rec); while (past.size > KEEP) past.removeAt(0)
            fits.remove(kit)
        }
        saver.execute { save() }
    }

    /** Everything forgotten (tests). */
    internal fun clear() { synchronized(this) { pairs.clear(); past.clear(); fits.clear(); live.clear() }; known.clear() }

    @Suppress("UNCHECKED_CAST")
    private fun load() {
        try {
            if (!file.isFile) return
            val d = JSONValue.parse(file.readText()) as Map<String, Any?>
            synchronized(this) {
                (d["pairs"] as? Map<String, Map<String, List<Number>>>)?.forEach { (kit, m) ->
                    pairs[kit] = HashMap(m.mapValues { (_, v) -> IntArray(3) { v[it].toInt() } })
                }
                (d["matches"] as? List<Map<String, Any?>>)?.let { past.addAll(it.takeLast(KEEP)) }
                (d["live"] as? Map<String, Map<String, List<Number>>>)?.forEach { (kit, m) ->
                    live[kit] = HashMap(m.mapValues { (_, v) -> doubleArrayOf(v[0].toDouble(), v[1].toDouble()) })
                }
            }
        } catch (e: Exception) { e.printStackTrace() }
    }

    private fun save() {
        try {
            val body = synchronized(this) { JSONValue.toJSONString(mapOf("pairs" to pairs.mapValues { (_, m) -> m.mapValues { (_, c) -> c.toList() } }, "matches" to past.toList(),
                "live" to live.mapValues { (_, m) -> m.mapValues { (_, v) -> v.toList() } })) }
            file.parentFile.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(body)
            tmp.renameTo(file)
        } catch (e: Exception) { e.printStackTrace() }
    }

    /** A ladder's table, best live rating first: rank, entrant, driver kind, declared model, harness and budget, the live
     *  rating with its deviation, the season's Bradley-Terry fit with its 95% interval, matches and wins, and its latest
     *  match's replay where one was kept. */
    @Suppress("UNCHECKED_CAST")
    fun table(kit: String): List<Map<String, Any?>> {
        val (fit, recent, now) = synchronized(this) {
            val m = pairs[kit].orEmpty()
            Triple(fits.getOrPut(kit) { Ratings.fitPairs(m, SCRIPTED.takeIf { s -> m.keys.any { it.split('\t').contains(s) } }) },
                past.filter { it["kit"] == kit }.reversed(), live[kit].orEmpty().mapValues { it.value.clone() })
        }
        val bt = (fit["entrants"] as List<Map<String, Any?>>).associateBy { it["entrant"].toString() }
        val ids = (bt.keys + recent.flatMap { listOf(it["a"].toString(), it["b"].toString()) }).distinct()
        fun liveOf(id: String) = if (id == SCRIPTED && id in bt) doubleArrayOf(1000.0, MIN_RD) else now[id]
        return ids.sortedWith(compareBy({ liveOf(it) == null }, { -(liveOf(it)?.get(0) ?: 0.0) })).mapIndexed { i, id ->
            val r = bt[id]; val g = liveOf(id)
            val who = ANCHORS.firstOrNull { it.id == id }?.let { a -> linkedMapOf("entrant" to a.id, "name" to a.name, "account" to null, "kind" to a.kind, "anchor" to true,
                "version" to null, "declared" to linkedMapOf("model" to a.model, "harness" to a.harness, "code" to null, "budget" to null), "spend_per_game" to null) } ?: entrant(id)?.view() ?: mapOf("entrant" to id, "name" to id)
            who + linkedMapOf("rank" to (if (g == null) null else i + 1), "rating" to g?.get(0), "rd" to g?.get(1),
                "elo" to r?.get("elo"), "lo" to r?.get("lo"), "hi" to r?.get("hi"), "matches" to (r?.get("games") ?: 0), "wins" to (r?.get("wins") ?: 0),
                "replay" to recent.firstOrNull { (it["a"] == id || it["b"] == id) && it["replay"] != null }?.get("replay"))
        }
    }

    /** /api/ladder and ladder_standings: every ladder's table, the anchor panel and the latest matches. */
    fun view(): Map<String, Any?> = linkedMapOf("season" to SEASON, "max_versions" to MAX_VERSIONS,
        "arenas" to arenas().map { k -> linkedMapOf("arena" to k, "styles" to platform.rl.Env.styles(Duel.builds.getValue(k)), "entrants" to table(k)) },
        "anchors" to ANCHORS.map { mapOf("entrant" to it.id, "name" to it.name, "kind" to it.kind) },
        "anchor_rating" to 1000, "matches" to synchronized(this) { past.takeLast(20).reversed() })

    // ---- the tools ----

    private fun s(d: String) = mapOf("type" to "string", "description" to d)

    /** ladder_enter and ladder_standings are the account's (a player's AI: its token's account; the operator: `player`). */
    val ACCOUNT = setOf("ladder_enter", "ladder_standings")

    val tools: List<Tool> = listOf(
        Tool("ladder_enter", "Register a bot of your account on the Ladder (the duel kits' head-to-head benchmark), as a frozen version: its name, its driver kind (bot: a written bot; policy: a trained policy; model: a live model), the model, harness, code (a tag or hash of your prompt or bot) and budget it plays with, and what it spends a game (dollars, tokens, GPU-seconds), all shown on the tables as declared. Called again with the same fields it is the same version; any change makes a new version, which starts unrated (every version stays listed; at most $MAX_VERSIONS of an entrant's play on a ladder a season). Returns your entrants' versions.",
            mapOf("player" to s("the account"), "name" to s("the entrant's name, 1-24 letters, digits, spaces, - and _"), "kind" to s("bot, policy or model"),
                "model" to s("the model it plays with, as declared"), "harness" to s("its harness, as declared"), "code" to s("a tag or hash of its prompt or bot code, as declared"),
                "budget" to s("its budget, as declared"), "dollars" to mapOf("type" to "number", "description" to "what a game costs it in dollars, as declared"),
                "tokens" to mapOf("type" to "integer", "description" to "the model tokens a game takes, as declared"), "gpu_seconds" to mapOf("type" to "number", "description" to "the GPU-seconds a game takes, as declared")),
            listOf("player", "name", "kind")) { args ->
            val account = Characters.owner(args["player"].toString())
            fun num(k: String) = args[k]?.let { (it as? Number)?.toDouble() ?: it.toString().toDoubleOrNull() ?: throw ToolError("$k: a number") }
            val e = enter(account, args["name"].toString(), args["kind"].toString().trim().lowercase(), args["model"]?.toString() ?: "", args["harness"]?.toString() ?: "",
                args["code"]?.toString() ?: "", args["budget"]?.toString() ?: "", Spend(num("dollars"), num("tokens")?.toLong(), num("gpu_seconds")))
            mapOf("version" to e.view(), "entrants" to entrants(account).map { it.view() })
        },
        Tool("ladder_standings", "The Ladder's tables for the season: a ladder a kit (${arenas().joinToString()}), each version's rank, driver kind, declared model, harness, code, budget and spend a game, live rating (Glicko: rating and deviation) and the season's Bradley-Terry fit with its 95% interval (the scripted anchor at 1000 in both), matches and wins; the anchor panel; the latest matches; and your account's entrants with every version.",
            mapOf("player" to s("the account")), listOf("player")) { args ->
            view() + ("yours" to entrants(Characters.owner(args["player"].toString())).map { it.view() })
        },
    )
}
