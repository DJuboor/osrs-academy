package content.minigame.questing

import org.json.simple.JSONValue
import platform.live.Http
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Statement
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * The runs and the points, in the account database the Questing world shares with live (tables questing_runs,
 * questing_points, questing_awards, and the shop's questing_unlocks and the saved builds' questing_builds), so both
 * worlds read and spend one ledger. Every run row keeps what makes a
 * board and the trophy times computable: account, quest, category, source, kit with its value and bracket, ticks,
 * splits, guide version, build, the dials' hash, the world and when it finished. Writes go through one thread.
 *
 * Points (notes.md, Questing design): the first clear of a quest in any category 5; in Standard each trophy tier once
 * per quest (bronze 10, silver 30, gold 80, platinum 200, diamond 0); a later Standard clear under bronze that wins no
 * tier 1, at most 10 a day; a personal best nothing.
 */
object QuestingStore {
    const val RUNS = "questing_runs"
    const val POINTS = "questing_points"
    const val AWARDS = "questing_awards"
    /** What an account owns of the shop's (bought, claimed, or a holiday item earned on the main world): one row an item. */
    const val UNLOCKS = "questing_unlocks"
    const val BUILDS = "questing_builds"
    /** The season's price sheet Open kits are valued by: live's guide prices, frozen when the season starts ([freeze]). */
    const val PRICES = "questing_prices"
    val TIERS = listOf("bronze", "silver", "gold", "platinum", "diamond")
    val TIER_POINTS = listOf(10, 30, 80, 200, 0)
    const val FIRST_CLEAR = 5
    const val REPEAT = 1
    const val REPEATS_A_DAY = 10
    /** Untimed quests: diamond is the best Standard run of the first [WINDOW_DAYS] x 1.1, the other tiers by OSRS's ratios to it. */
    const val WINDOW_DAYS = 14L
    val TIER_RATIOS = listOf(2.0, 1.6, 1.3, 1.15, 1.0)

    /** The account database's connection (QuestingStartup, or a test's); null: no runs are kept. */
    @Volatile var connect: (() -> Connection)? = null
        set(value) { field = value; made = false }
    @Volatile private var made = false
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "questing-store").apply { isDaemon = true } }

    class Record(val account: String, val quest: String, val category: String, val source: String, val kit: Map<String, Any?>, val value: Long,
                 val bracket: String, val ticks: Int, val splits: List<Questing.Split>, val guide: String?, val key: String? = null, val multi: Boolean = false)

    class Result(val id: Long, val awards: List<Pair<String, Int>>, val balance: Int) {
        fun view() = linkedMapOf("run" to id, "awards" to awards.map { mapOf("for" to it.first, "points" to it.second) }, "points" to balance)
    }

    internal fun <T> db(block: (Connection) -> T): T {
        val c = connect ?: throw IllegalStateException("this world keeps no quest runs (no account database)")
        return c().use { conn ->
            if (!made) {
                val id = if (conn.metaData.databaseProductName == "SQLite") "INTEGER PRIMARY KEY AUTOINCREMENT" else "BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY"
                conn.createStatement().use { s ->
                    s.executeUpdate("CREATE TABLE IF NOT EXISTS $RUNS (id $id, account VARCHAR(32) NOT NULL, quest VARCHAR(64) NOT NULL, category VARCHAR(16) NOT NULL, " +
                        "source VARCHAR(16) NOT NULL, kit TEXT NOT NULL, kit_value BIGINT NOT NULL, bracket VARCHAR(8) NOT NULL, ticks INT NOT NULL, splits TEXT NOT NULL, " +
                        "guide VARCHAR(16), build VARCHAR(40), rules VARCHAR(16), world INT NOT NULL, finished BIGINT NOT NULL, run_key VARCHAR(48))")
                    s.executeUpdate("CREATE TABLE IF NOT EXISTS $POINTS (account VARCHAR(32) NOT NULL PRIMARY KEY, earned INT NOT NULL, spent INT NOT NULL)")
                    s.executeUpdate("CREATE TABLE IF NOT EXISTS $AWARDS (account VARCHAR(32) NOT NULL, quest VARCHAR(64) NOT NULL, kind VARCHAR(16) NOT NULL, " +
                        "points INT NOT NULL, run BIGINT NOT NULL, day VARCHAR(10) NOT NULL, at BIGINT NOT NULL)")
                    s.executeUpdate("CREATE TABLE IF NOT EXISTS $UNLOCKS (account VARCHAR(32) NOT NULL, item INT NOT NULL, points INT NOT NULL, world INT NOT NULL, at BIGINT NOT NULL)")
                    s.executeUpdate("CREATE TABLE IF NOT EXISTS $BUILDS (account VARCHAR(32) NOT NULL, quest VARCHAR(64) NOT NULL, slot INT NOT NULL, name VARCHAR(48) NOT NULL, " +
                        "kit TEXT NOT NULL, at BIGINT NOT NULL)")
                }
                conn.createStatement().use { it.executeUpdate("CREATE TABLE IF NOT EXISTS $PRICES (season VARCHAR(8) NOT NULL, item INT NOT NULL, guide INT NOT NULL, PRIMARY KEY (season, item))") }
                // a table from before the multi tag gets its column (SQLite has no ADD COLUMN IF NOT EXISTS)
                if (!hasColumn(conn, RUNS, "multi"))
                    conn.createStatement().use { it.executeUpdate("ALTER TABLE $RUNS ADD COLUMN multi INT NOT NULL DEFAULT 0") }
                made = true
            }
            block(conn)
        }
    }

    private fun hasColumn(c: Connection, table: String, column: String): Boolean =
        c.prepareStatement("SELECT * FROM $table WHERE 1 = 0").use { s -> s.executeQuery().use { r -> (1..r.metaData.columnCount).any { r.metaData.getColumnLabel(it).equals(column, true) } } }

    private fun rows(r: ResultSet): List<Map<String, Any?>> {
        val m = r.metaData
        val out = ArrayList<Map<String, Any?>>()
        while (r.next()) out.add((1..m.columnCount).associate { m.getColumnLabel(it).lowercase() to r.getObject(it) })
        return out
    }

    internal fun query(c: Connection, sql: String, vararg args: Any?): List<Map<String, Any?>> = c.prepareStatement(sql).use { s ->
        args.forEachIndexed { i, a -> s.setObject(i + 1, a) }
        s.executeQuery().use { rows(it) }
    }

    /** Writes run [r] (finished at [now]) and its points; the future holds the row's id, what it earned and the balance. */
    fun record(r: Record, now: Long = platform.clock.GameClock.wallMillis()): Future<Result> = writer.submit<Result> {
        db { c ->
            val id = c.prepareStatement("INSERT INTO $RUNS (account, quest, category, source, kit, kit_value, bracket, ticks, splits, guide, build, rules, world, finished, run_key, multi) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS).use { s ->
                val build = platform.live.Build.current()
                val rules = "%08x".format(platform.scaling.Preset.dials.toSortedMap().toString().hashCode())
                listOf(r.account, r.quest, r.category, r.source, JSONValue.toJSONString(r.kit), r.value, r.bracket, r.ticks,
                    JSONValue.toJSONString(r.splits.map { mapOf("id" to it.id, "ticks" to it.ticks) }), r.guide, build, rules,
                    core.game.world.GameWorld.settings?.worldId ?: 0, now, r.key, if (r.multi) 1 else 0).forEachIndexed { i, a -> s.setObject(i + 1, a) }
                s.executeUpdate()
                s.generatedKeys.use { k -> k.next(); k.getLong(1) }
            }
            val awards = awards(c, r, now)
            val day = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate().toString()
            for ((kind, points) in awards) c.prepareStatement("INSERT INTO $AWARDS (account, quest, kind, points, run, day, at) VALUES (?, ?, ?, ?, ?, ?, ?)").use { s ->
                listOf(r.account, r.quest, kind, points, id, day, now).forEachIndexed { i, a -> s.setObject(i + 1, a) }
                s.executeUpdate()
            }
            val earned = awards.sumOf { it.second }
            val updated = c.prepareStatement("UPDATE $POINTS SET earned = earned + ? WHERE account = ?").use { it.setInt(1, earned); it.setString(2, r.account); it.executeUpdate() }
            if (updated == 0) c.prepareStatement("INSERT INTO $POINTS (account, earned, spent) VALUES (?, ?, 0)").use { it.setString(1, r.account); it.setInt(2, earned); it.executeUpdate() }
            Result(id, awards, balance(c, r.account))
        }
    }

    private fun awards(c: Connection, r: Record, now: Long): List<Pair<String, Int>> {
        val had = query(c, "SELECT kind FROM $AWARDS WHERE account = ? AND quest = ?", r.account, r.quest).map { it["kind"] }.toSet()
        val out = ArrayList<Pair<String, Int>>()
        if ("first" !in had) out.add("first" to FIRST_CLEAR)
        if (r.category != Kits.STANDARD) return out
        val times = Kits.standard()[Kits.quest(r.quest)]?.trophies ?: derived(c, r.quest, now) ?: return out
        for ((i, tier) in TIERS.withIndex()) if (r.ticks <= times[i] && tier !in had) out.add(tier to TIER_POINTS[i])
        if (out.isEmpty() && r.ticks <= times[0]) {
            val day = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate().toString()
            val today = query(c, "SELECT COUNT(*) AS n FROM $AWARDS WHERE account = ? AND kind = 'repeat' AND day = ?", r.account, day).single()["n"] as Number
            if (today.toInt() < REPEATS_A_DAY) out.add("repeat" to REPEAT)
        }
        return out
    }

    /** A quest's trophy times in ticks, bronze to diamond: the kit's (OSRS's), else derived from its first two weeks. */
    fun trophies(quest: String, now: Long = platform.clock.GameClock.wallMillis()): List<Int>? =
        Kits.standard()[Kits.quest(quest)]?.trophies ?: derivedTrophies(quest, now)

    /** Diamond = the best Standard run of the quest's first [WINDOW_DAYS] (runs by people, residents, RL and co-pilots;
     *  never scripted ones) x 1.1, the other tiers by [TIER_RATIOS]; null until that window has closed. */
    fun derivedTrophies(quest: String, now: Long = platform.clock.GameClock.wallMillis()): List<Int>? = db { c -> derived(c, quest, now) }

    private fun derived(c: Connection, quest: String, now: Long): List<Int>? {
        val where = "quest = ? AND category = '${Kits.STANDARD}' AND source <> 'scripted'"
        val first = (query(c, "SELECT MIN(finished) AS t FROM $RUNS WHERE $where", quest).single()["t"] as? Number)?.toLong() ?: return null
        val end = first + WINDOW_DAYS * 86_400_000L
        if (now < end) return null
        val best = (query(c, "SELECT MIN(ticks) AS t FROM $RUNS WHERE $where AND finished < ?", quest, end).single()["t"] as Number).toInt()
        val diamond = Math.round(best * 1.1)
        return TIER_RATIOS.map { Math.round(diamond * it).toInt() }
    }

    /** Every untimed quest's derived trophy times at once (two queries, not two a quest): those whose window has closed. */
    fun derivedAll(now: Long = platform.clock.GameClock.wallMillis()): Map<String, List<Int>> = db { c ->
        val where = "category = '${Kits.STANDARD}' AND source <> 'scripted'"
        val ends = query(c, "SELECT quest, MIN(finished) AS t FROM $RUNS WHERE $where GROUP BY quest").associate {
            it["quest"].toString() to (it["t"] as Number).toLong() + WINDOW_DAYS * 86_400_000L
        }.filterValues { now >= it }
        if (ends.isEmpty()) return@db emptyMap()
        val rows = query(c, "SELECT quest, ticks, finished FROM $RUNS WHERE $where")
        ends.mapNotNull { (quest, end) ->
            rows.filter { it["quest"] == quest && (it["finished"] as Number).toLong() < end }.minOfOrNull { (it["ticks"] as Number).toInt() }
                ?.let { best -> quest to Math.round(best * 1.1).let { d -> TIER_RATIOS.map { r -> Math.round(d * r).toInt() } } }
        }.toMap()
    }

    fun balance(account: String): Int = db { balance(it, account) }
    private fun balance(c: Connection, account: String): Int =
        query(c, "SELECT earned - spent AS n FROM $POINTS WHERE account = ?", account).firstOrNull()?.let { (it["n"] as Number).toInt() } ?: 0

    internal fun parsed(row: Map<String, Any?>) = runner(row) + mapOf("kit" to JSONValue.parse(row["kit"].toString()), "splits" to JSONValue.parse(row["splits"].toString()))

    /** A run as the boards say who ran it: an agent's run on a character a person plays (seen at a game client, or played by
     *  its person's own AI) is the person's, never a resident's, by the hiscores' rule ([platform.live.Hiscores.who]). */
    internal fun runner(row: Map<String, Any?>): Map<String, Any?> =
        if (row["source"] == "resident" && platform.live.Hiscores.who(row["account"].toString(), platform.live.Actor.RESIDENT) == platform.live.Actor.PERSON)
            row + ("source" to "player") else row

    /** An account's runs, newest first. */
    fun runs(account: String): List<Map<String, Any?>> = db { c -> query(c, "SELECT * FROM $RUNS WHERE account = ? ORDER BY id DESC", account).map(::parsed) }

    /** An account's awards, oldest first. */
    fun awards(account: String): List<Map<String, Any?>> = db { c -> query(c, "SELECT * FROM $AWARDS WHERE account = ? ORDER BY at, run", account) }

    /**
     * A board: each account's best run of [quest] in [category] (and Open's [bracket]), fastest first, the first [limit],
     * each with its kit and splits. [source] keeps one kind of runner; without it every kind is listed but scripted runs.
     */
    fun board(quest: String, category: String, bracket: String?, source: String?, limit: Int): List<Map<String, Any?>> = db { c ->
        val args = arrayListOf<Any?>(quest, category)
        var sql = "SELECT * FROM $RUNS WHERE quest = ? AND category = ?"
        if (bracket != null) { sql += " AND bracket = ?"; args.add(bracket) }
        if (source != null) { sql += " AND source = ?"; args.add(source) } else sql += " AND source <> 'scripted'"
        var rank = 0
        query(c, "$sql ORDER BY ticks, finished, id", *args.toTypedArray()).distinctBy { it["account"] }.take(limit.coerceIn(1, 100))
            .map { row -> linkedMapOf<String, Any?>("rank" to if (category == Kits.STANDARD && multi(row)) null else ++rank) + parsed(row) }
    }

    /** The season a price sheet is frozen for: the calendar quarter, in UTC ("2026-q4"). */
    fun season(now: Long = platform.clock.GameClock.wallMillis()): String {
        val d = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate()
        return "${d.year}-q${(d.monthValue - 1) / 3 + 1}"
    }

    /** [guides] as [season]'s sheet, unless it has one already (the first world to write it wins); true when written. */
    fun freeze(season: String, guides: Map<Int, Int>): Boolean = db { c ->
        if (query(c, "SELECT COUNT(*) AS n FROM $PRICES WHERE season = ?", season).single()["n"].let { (it as Number).toInt() } > 0) return@db false
        val auto = c.autoCommit
        c.autoCommit = false
        try {
            c.prepareStatement("INSERT INTO $PRICES (season, item, guide) VALUES (?, ?, ?)").use { s ->
                for ((item, guide) in guides) { s.setString(1, season); s.setInt(2, item); s.setInt(3, guide); s.addBatch() }
                s.executeBatch()
            }
            c.commit()
            true
        } catch (e: java.sql.SQLException) {
            c.rollback()
            false // another world wrote it at the same moment
        } finally { c.autoCommit = auto }
    }

    /** [season]'s price sheet, by item id; empty until a world has frozen it. */
    fun sheet(season: String): Map<Int, Int> = db { c ->
        query(c, "SELECT item, guide FROM $PRICES WHERE season = ?", season).associate { (it["item"] as Number).toInt() to (it["guide"] as Number).toInt() }
    }

    /** A run row tagged multi (a Standard board lists it without a rank). */
    fun multi(row: Map<String, Any?>): Boolean = (row["multi"] as? Number)?.toInt() == 1

    /** A run row by its id, with its kit and splits; null when there is none. */
    fun run(id: Long): Map<String, Any?>? = db { c -> query(c, "SELECT * FROM $RUNS WHERE id = ?", id).firstOrNull()?.let(::parsed) }

    /** Each quest's best time of [account] in [category] (any bracket; scripted runs count for their own account). */
    fun bests(account: String, category: String): Map<String, Int> = db { c ->
        query(c, "SELECT quest, MIN(ticks) AS t FROM $RUNS WHERE account = ? AND category = ? GROUP BY quest", account, category)
            .associate { it["quest"].toString() to (it["t"] as Number).toInt() }
    }

    /** Each quest's record in [category]: its fastest run's account and ticks (scripted runs aside). */
    fun records(category: String): Map<String, Pair<String, Int>> =
        recordRuns(category).associate { it["quest"].toString() to (it["account"].toString() to (it["ticks"] as Number).toInt()) }

    /** The same records as rows, by quest name, each with who ran it and when it finished: the website's overall board. */
    fun recordRuns(category: String): List<Map<String, Any?>> = db { c ->
        query(c, "SELECT quest, account, source, ticks, finished FROM $RUNS WHERE category = ? AND source <> 'scripted'${if (category == Kits.STANDARD) " AND multi = 0" else ""} ORDER BY ticks, finished, id", category)
            .distinctBy { it["quest"] }.sortedBy { it["quest"].toString() }.map(::runner)
    }

    /** [account]'s place on [quest]'s board in [category] (and Open's [bracket]): its rank and how many are ranked; null unranked. */
    fun place(account: String, quest: String, category: String, bracket: String?): Pair<Int, Int>? {
        val board = board(quest, category, bracket, null, 100)
        val rank = board.firstOrNull { it["account"] == account }?.get("rank") as? Int ?: return null
        return rank to board.count { it["rank"] != null }
    }

    /** Every quest [account] has a Standard time on, by name: its best run as that quest's board lists it (its rank, null for a run it does not
     *  rank, and the day it finished), with how many are ranked there. */
    fun places(account: String): List<Map<String, Any?>> = bests(account, Kits.STANDARD).entries.sortedBy { it.key }.map { (quest, ticks) ->
        val board = board(quest, Kits.STANDARD, null, null, 100)
        val own = board.firstOrNull { it["account"] == account }
        mapOf("quest" to quest, "ticks" to ticks, "rank" to own?.get("rank"), "of" to board.count { it["rank"] != null },
            "finished" to own?.get("finished"), "source" to own?.get("source"), "multi" to own?.get("multi"))
    }

    /** What [account] owns of the shop's items. */
    fun unlocks(account: String): List<Int> = db { c -> query(c, "SELECT item FROM $UNLOCKS WHERE account = ?", account).map { (it["item"] as Number).toInt() } }

    /**
     * Spends [points] of [account]'s balance on [items] in one transaction: the balance is taken only where it covers
     * the price (one conditional update), and the items are recorded as owned. False, with nothing changed, when it
     * doesn't. [points] 0 records them free (a claimed trophy, a holiday item earned on the main world).
     */
    fun spend(account: String, items: List<Int>, points: Int, now: Long = platform.clock.GameClock.wallMillis()): Boolean = db { c ->
        val auto = c.autoCommit
        c.autoCommit = false
        try {
            if (points > 0) {
                val n = c.prepareStatement("UPDATE $POINTS SET spent = spent + ? WHERE account = ? AND earned - spent >= ?").use {
                    it.setInt(1, points); it.setString(2, account); it.setInt(3, points); it.executeUpdate()
                }
                if (n == 0) { c.rollback(); return@db false }
            }
            val world = core.game.world.GameWorld.settings?.worldId ?: 0
            for ((i, item) in items.withIndex()) c.prepareStatement("INSERT INTO $UNLOCKS (account, item, points, world, at) VALUES (?, ?, ?, ?, ?)").use {
                listOf(account, item, if (i == 0) points else 0, world, now).forEachIndexed { k, a -> it.setObject(k + 1, a) }
                it.executeUpdate()
            }
            c.commit()
            true
        } catch (e: Exception) {
            c.rollback()
            throw e
        } finally { c.autoCommit = auto }
    }

    /** The boards' read-only routes on the world's agent layer: GET /api/questing/board?quest=&category=&bracket=&source=&limit=,
     *  GET /api/questing/records?category= (every quest's record: [recordRuns]) and GET /api/questing/runner?name= (one runner's: [places]). */
    fun routes() {
        platform.agent.Mcp.context("/api/questing/records") { ex ->
            try {
                val category = Http.query(ex)["category"] ?: Kits.STANDARD
                Http.json(ex, mapOf("category" to category, "tickMs" to core.ServerConstants.TICK_MS, "records" to recordRuns(category)))
            } catch (e: Exception) { Http.json(ex, mapOf("error" to e.toString()), 500) }
        }
        platform.agent.Mcp.context("/api/questing/board") { ex ->
            try {
                val q = Http.query(ex)
                val quest = q["quest"] ?: return@context Http.json(ex, mapOf("error" to "quest?", "quests" to Kits.standard().keys.map { it.questName }), 400)
                val name = Kits.quest(quest).questName
                Http.json(ex, mapOf("quest" to name, "category" to (q["category"] ?: Kits.STANDARD), "trophies" to trophies(name),
                    "tickMs" to core.ServerConstants.TICK_MS,
                    "runs" to board(name, q["category"] ?: Kits.STANDARD, q["bracket"], q["source"], q["limit"]?.toIntOrNull() ?: 10)))
            } catch (e: IllegalArgumentException) { Http.json(ex, mapOf("error" to e.message), 400) }
            catch (e: Exception) { Http.json(ex, mapOf("error" to e.toString()), 500) }
        }
        platform.agent.Mcp.context("/api/questing/runner") { ex ->
            try {
                val name = Http.query(ex)["name"]?.let(platform.live.Live::key)?.takeIf { it.length in 1..12 } ?: return@context Http.json(ex, mapOf("error" to "name?"), 400)
                val runs = places(name).ifEmpty { return@context Http.json(ex, mapOf("error" to "no runs"), 404) }
                Http.json(ex, mapOf("account" to name, "tickMs" to core.ServerConstants.TICK_MS, "runs" to runs))
            } catch (e: Exception) { Http.json(ex, mapOf("error" to e.toString()), 500) }
        }
        // the player's own run, for the client's timer panel (the client's QuestingPlugin): GET /api/questing/run?player=
        platform.agent.Mcp.context("/api/questing/run") { ex ->
            try {
                val player = Http.query(ex)["player"]?.let(platform.live.Live::key) ?: return@context Http.json(ex, mapOf("error" to "player?"), 400)
                if (!platform.live.Access.requirePlayer(ex, player)) return@context
                Http.json(ex, panel(player) ?: mapOf("run" to null))
            } catch (e: Exception) { Http.json(ex, mapOf("error" to e.toString()), 500) }
        }
    }

    /** The account's best run of [quest] in [category] on [guide]'s version (any guide when null), with its splits. */
    private fun bestRun(c: Connection, account: String?, quest: String, category: String, guide: String?): Map<String, Any?>? {
        val args = arrayListOf<Any?>(quest, category)
        var sql = "SELECT * FROM $RUNS WHERE quest = ? AND category = ? AND source <> 'scripted'"
        if (account != null) { sql += " AND account = ?"; args.add(account) }
        if (guide != null) { sql += " AND guide = ?"; args.add(guide) }
        return query(c, "$sql ORDER BY ticks, finished, id", *args.toTypedArray()).firstOrNull()?.let(::parsed)
    }

    /**
     * The timer panel's view of [account]'s run (mockup d): the quest, category, elapsed ticks, each guide step's name
     * and the tick its split was passed, the account's best and the record (same category, same guide version) split by
     * split, and the next trophy tier with its time. Null with no run.
     */
    fun panel(account: String): Map<String, Any?>? {
        val run = Questing.runs[account] ?: return null
        val quest = run.kit.quest.questName
        val (best, record) = db { c -> bestRun(c, account, quest, run.kit.category, run.guide) to bestRun(c, null, quest, run.kit.category, run.guide) }
        fun splits(r: Map<String, Any?>?) = (r?.get("splits") as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.associate { it["id"].toString() to (it["ticks"] as Number).toInt() }
        // the guide's steps in its order (what a route does first), else as the guide lists them, else the splits so far
        val order = (platform.agent.QuestHelper.guide(platform.agent.QuestHelper.slug(run.kit.quest), account)?.get("order") as? List<*>)?.map { it.toString() }
        // a recovery step (Dragon Slayer's "Maze exit", first in its order) is a line only once the run is on it or past
        // it: listed always, it stood above Start
        val recovery = run.steps.orEmpty().filter { it["kind"] == "recovery" }.mapNotNull { it["id"]?.toString() }.toSet()
        val ids = (order ?: run.steps?.mapNotNull { it["id"]?.toString() } ?: run.splits.map { it.id })
            .filter { it !in recovery || it == run.step || run.splits.any { s -> s.id == it } }
        val times = trophies(quest)
        val ticks = run.ticks()
        val next = times?.withIndex()?.lastOrNull { ticks <= it.value }?.let { (i, t) -> mapOf("tier" to TIERS[i], "ticks" to t) }
        return linkedMapOf("quest" to quest, "category" to run.category(), "ticks" to ticks, "tickMs" to core.ServerConstants.TICK_MS, "step" to run.step,
            "steps" to ids, "splits" to run.splits.associate { it.id to it.ticks },
            "best" to best?.let { mapOf("ticks" to it["ticks"], "splits" to splits(it)) },
            "record" to record?.let { mapOf("ticks" to it["ticks"], "by" to QuestingBuilds.display(it["account"].toString()), "splits" to splits(it)) },
            "nextTrophy" to next)
    }
}
