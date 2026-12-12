package platform.live

import org.json.simple.JSONValue
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ln
import kotlin.math.log10

/**
 * Every finished fight rated, whoever fought it (one eval layer for every kind of entrant; research/rl/rs_rl/ratings.py
 * is the same for a log offline). An entrant is who controlled a side: `rl:<checkpoint>` for an RL arena character,
 * else `<actor kind>:<name>` (person, copilot, resident, bot). A task is what was fought: `duel[<rules>]`, `wild`,
 * `game:<minigame>`. Each task keeps every pair's wins and draws (the fights log keeps only its latest fights), saved
 * to data/logs/live/ratings.json; a task's ratings are a Bradley-Terry fit on the Elo scale with one entrant at 1000
 * and 95% intervals from resampling each pair's games, fitted when asked and cached until its next fight.
 */
object Ratings {
    private val file = File("data/logs/live/ratings.json")
    /** task -> "a\tb" (a before b) -> [a's wins, b's wins, draws] */
    private val pairs = ConcurrentHashMap<String, MutableMap<String, IntArray>>()
    /** task -> fights seen, and how many had no winner (an escape, a broken-off duel: counted, not rated) */
    private val seen = ConcurrentHashMap<String, IntArray>()
    private val cache = ConcurrentHashMap<String, Map<String, Any?>>()
    @Volatile private var savedAt = 0L
    @Volatile private var dirty = false
    private const val SAVE_MS = 60_000L
    private const val REPS = 100

    init { load() }

    /** Who a side was: an RL character's checkpoint, every scripted bot one entrant ("bot"), anyone else their kind
     *  and name. Each bot rated by its name made a pair a pair of names, and bots' names come and go: 81,551 pairs on
     *  live and 186,714 on the dev world in a few days, nearly all bot against bot. Pooled, a bot's fight with a
     *  bot is an entrant against itself and is not rated, and a person's against a bot is against the bots' level. */
    fun entrant(rec: Map<String, Any?>, name: String): String {
        val play = (rec["plays"] as? Map<*, *>)?.get(name)
        val kind = (rec["actors"] as? Map<*, *>)?.get(name) ?: "unknown"
        return if (play != null) "rl:$play" else if (kind == "bot") "bot" else "$kind:$name"
    }

    /** An entrant as rated now ([entrant]): a file from before bots were pooled has "bot:<name>". */
    private fun pooled(e: String) = if (e.startsWith("bot:")) "bot" else e

    /** A task's pairs as a file holds them ("x\ty" -> [x's wins, y's wins, draws]) with every bot pooled: a pair of two
     *  bots dropped, a bot's pairs with one entrant summed, each key in name order. */
    fun pooledPairs(m: Map<String, List<Number>>): ConcurrentHashMap<String, IntArray> {
        val into = ConcurrentHashMap<String, IntArray>()
        for ((k, v) in m) {
            val x = pooled(k.substringBefore('\t')); val y = pooled(k.substringAfter('\t'))
            if (x == y) continue
            val c = into.getOrPut(if (x < y) "$x\t$y" else "$y\t$x") { IntArray(3) }
            c[if (x < y) 0 else 1] += v[0].toInt(); c[if (x < y) 1 else 0] += v[1].toInt(); c[2] += v[2].toInt()
        }
        return into
    }

    /** A duel fought in a kit on both sides (Fights' `kit`: "task": the arena's champion and its challenger, or two people
     *  the Group Finder matched) is a task of its own per kit, `duel[<rules>]/kit:<kit>` (pure, tribrid, nh, main: Fights'
     *  `kit_name`): the ladder's task, which rs_rl.table joins onto the ladder's scale. Tribrid, NH and Main share their
     *  rules, so the rules alone could not tell them apart (one rating per kit). A record from before
     *  `kit_name` is its rules' kit ([kitOf]). */
    fun task(rec: Map<String, Any?>): String = when (val kind = rec["kind"] as? String ?: "fight") {
        "duel" -> ((rec["rules"] as? List<*>)?.map { it.toString() }?.sorted() ?: emptyList()).let { r -> "duel" + (if (r.isEmpty()) "" else r.joinToString(",", "[", "]")) +
            (if (rec["kit"] == "task") "/kit:" + ((rec["kit_name"] as? String) ?: kitOf(r)) else "") }
        "game" -> "game:${rec["game"]}"
        else -> kind
    }

    /** The kit a kit duel's [rules] were fought in when its record does not say: the one build fought under exactly those
     *  rules (Pure's melee only), else tribrid, the kit most of the arena's kit duels were (Tribrid, NH and Main share theirs). */
    fun kitOf(rules: List<String>): String {
        val r = rules.sorted()
        return platform.rl.Duel.builds.values.filter { b -> b.arenaRules.map { Fights.ruleName(it) }.sorted() == r }.map { it.name }.singleOrNull() ?: "tribrid"
    }

    /** A task as a file from before the kits were apart names it (`duel[<rules>]/kit`), in today's form ([kitOf]); any other as it is. */
    fun migrate(task: String): String {
        if (!task.endsWith("/kit")) return task
        val rules = task.removePrefix("duel").removeSuffix("/kit").removeSurrounding("[", "]").split(",").filter { it.isNotEmpty() }
        return "$task:${kitOf(rules)}"
    }

    /** A finished fight (Fights.end's record). */
    fun record(rec: Map<String, Any?>) {
        val t = task(rec)
        val s = seen.computeIfAbsent(t) { IntArray(2) }
        synchronized(s) { s[0]++ }
        val winner = rec["winner"] as? String
        if (winner == null) { synchronized(s) { s[1]++ }; return }
        val a = rec["a"] as? String ?: return
        val b = rec["b"] as? String ?: return
        val ew = entrant(rec, winner)
        val el = entrant(rec, if (winner == a) b else a)
        if (ew == el) return // a checkpoint against itself says nothing of it
        val m = pairs.computeIfAbsent(t) { ConcurrentHashMap() }
        val key = if (ew < el) "$ew\t$el" else "$el\t$ew"
        val c = m.computeIfAbsent(key) { IntArray(3) }
        synchronized(c) { c[if (ew < el) 0 else 1]++ }
        cache.remove(t)
        dirty = true
        // written off the game thread: the file grows with every pair (bots' minigames: 180,000 on the dev world), and its
        // write in the tick held the world for 2-3 s a minute on live and 11-19 s on the dev world
        if (System.currentTimeMillis() - savedAt > SAVE_MS) { savedAt = System.currentTimeMillis(); saver.execute { save() } }
    }

    private val saver = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "ratings-save").apply { isDaemon = true } }

    /** The file's JSON, written straight into one buffer: json-simple's nested toJSONString builds and copies a string
     *  a level. Pairs keyed by task, then "a\tb", each [a's wins, b's wins, draws]; seen by task, [fights, unrated]. */
    fun json(): String {
        val sb = StringBuilder(1 shl 20)
        fun str(x: String) { sb.append('"').append(JSONValue.escape(x)).append('"') }
        fun ints(v: IntArray) { synchronized(v) { sb.append('['); v.forEachIndexed { i, n -> if (i > 0) sb.append(','); sb.append(n) }; sb.append(']') } }
        sb.append("{\"pairs\":{")
        var first = true
        for ((t, m) in pairs) {
            if (!first) sb.append(','); first = false
            str(t); sb.append(":{")
            var f2 = true
            for ((k, c) in m) { if (!f2) sb.append(','); f2 = false; str(k); sb.append(':'); ints(c) }
            sb.append('}')
        }
        sb.append("},\"seen\":{")
        first = true
        for ((t, v) in seen) { if (!first) sb.append(','); first = false; str(t); sb.append(':'); ints(v) }
        sb.append("}}")
        return sb.toString()
    }

    /** The tasks with their fight counts, and one task's table (default: the duel task with the most rated fights). */
    fun view(task: String?, anchor: String?): Map<String, Any?> {
        val tasks = seen.entries.map { (t, s) -> mapOf("task" to t, "fights" to s[0], "unrated" to s[1]) }.sortedByDescending { it["fights"] as Int }
        val t = task ?: pairs.keys.filter { it.startsWith("duel") }.maxByOrNull { k -> pairs[k]!!.values.sumOf { it[0] + it[1] + it[2] } }
            ?: tasks.firstOrNull()?.get("task") as String?
        return mapOf("tasks" to tasks, "task" to t) + (if (t == null) emptyMap() else fit(t, anchor))
    }

    /** A task's ratings: each entrant's rating, its 95% interval, games and wins, best first. */
    fun fit(task: String, anchor: String? = null): Map<String, Any?> {
        if (anchor == null) cache[task]?.let { return it }
        val m = pairs[task] ?: return mapOf("entrants" to emptyList<Any>())
        val res = fitPairs(m, anchor)
        if (anchor == null) cache[task] = res
        return res
    }

    /** [m]'s ratings ("a\tb" -> [a's wins, b's wins, draws]): each entrant's rating, its 95% interval, games and wins, best
     *  first, [anchor] (else the entrant with the most games) at 1000. The Academy League's arenas are fitted here too. */
    fun fitPairs(m: Map<String, IntArray>, anchor: String? = null): Map<String, Any?> {
        if (m.isEmpty()) return mapOf("entrants" to emptyList<Any>())
        val rows = m.entries.map { (k, c) -> Triple(k.substringBefore('\t'), k.substringAfter('\t'), synchronized(c) { c.copyOf() }) }
        val names = rows.flatMap { listOf(it.first, it.second) }.distinct().sorted()
        val ix = names.withIndex().associate { it.value to it.index }
        val games = IntArray(names.size); val wins = IntArray(names.size)
        for ((a, b, c) in rows) { games[ix[a]!!] += c.sum(); games[ix[b]!!] += c.sum(); wins[ix[a]!!] += c[0]; wins[ix[b]!!] += c[1] }
        val anc = ix[anchor] ?: games.indices.maxByOrNull { games[it] } ?: 0
        val pi = IntArray(rows.size) { ix[rows[it].first]!! }; val pj = IntArray(rows.size) { ix[rows[it].second]!! }
        val point = bt(names.size, pi, pj, rows.map { it.third }, anc)
        // the intervals: each pair's games drawn again from the fitted ratings' win probability, its draws at its own
        // share (rs_rl.record.elo_ci): drawn from a pair's own shares with half a win and a loss added,
        // they held the true rating 71% of the time on simulated ladders, these 95%
        val rng = java.util.Random(0)
        val draws = Array(names.size) { DoubleArray(REPS) }
        for (r in 0 until REPS) {
            val boot = rows.mapIndexed { k, (_, _, c) ->
                val n = c.sum(); val d = if (n == 0) 0.0 else c[2].toDouble() / n
                val pa = 1.0 / (1.0 + Math.pow(10.0, (point[pj[k]] - point[pi[k]]) / 400.0))
                val o = IntArray(3)
                repeat(n) { val u = rng.nextDouble(); o[if (u < d) 2 else if (u < d + (1 - d) * pa) 0 else 1]++ }
                o
            }
            val e = bt(names.size, pi, pj, boot, anc)
            for (i in names.indices) draws[i][r] = e[i]
        }
        val out = names.indices.map { i ->
            val d = draws[i].sorted()
            val lo = d[(0.025 * (REPS - 1)).toInt()]; val hi = d[(0.975 * (REPS - 1)).toInt()]
            mapOf("entrant" to names[i], "kind" to names[i].substringBefore(':'), "elo" to round1(point[i]), "lo" to round1(lo), "hi" to round1(hi),
                "games" to games[i], "wins" to wins[i])
        }.sortedByDescending { it["elo"] as Double }
        return mapOf("anchor" to names[anc], "entrants" to out)
    }

    /** Hunter's MM over the pairs played (+0.5 a side keeps an unbeaten or winless entrant finite), on the Elo scale
     *  with [anchor] at 1000: record.elo's fit. */
    internal fun bt(n: Int, pi: IntArray, pj: IntArray, c: List<IntArray>, anchor: Int, iters: Int = 200): DoubleArray {
        val wins = DoubleArray(n); val played = BooleanArray(n)
        for (k in c.indices) { wins[pi[k]] += c[k][0] + c[k][2] / 2.0; wins[pj[k]] += c[k][1] + c[k][2] / 2.0; if (c[k].sum() > 0) { played[pi[k]] = true; played[pj[k]] = true } }
        var p = DoubleArray(n) { 1.0 }
        repeat(iters) {
            val denom = DoubleArray(n)
            for (k in c.indices) { val g = c[k].sum(); if (g == 0) continue; val d = g / (p[pi[k]] + p[pj[k]]); denom[pi[k]] += d; denom[pj[k]] += d }
            val q = DoubleArray(n) { i -> if (played[i]) (wins[i] + 0.5) / (denom[i] + 1.0 / (p[i] + 1.0)) else p[i] }
            val g = Math.exp(q.sumOf { ln(it) } / n)
            p = DoubleArray(n) { q[it] / g }
        }
        val a = 400 * log10(p[anchor])
        return DoubleArray(n) { 400 * log10(p[it]) - a + 1000 }
    }

    private fun round1(x: Double) = Math.round(x * 10) / 10.0

    /** A saved file's tasks into memory, each under today's name ([migrate]): two old names that are one task now add up. */
    @Suppress("UNCHECKED_CAST")
    internal fun read(d: Map<String, Any?>) {
        (d["pairs"] as Map<String, Map<String, List<Number>>>).forEach { (t, m) ->
            pooledPairs(m).takeIf { it.isNotEmpty() }?.let { p ->
                val into = pairs.computeIfAbsent(migrate(t)) { ConcurrentHashMap() }
                for ((k, c) in p) into.merge(k, c) { x, y -> IntArray(3) { x[it] + y[it] } }
                cache.remove(migrate(t))
            }
        }
        (d["seen"] as Map<String, List<Number>>).forEach { (t, v) -> seen.merge(migrate(t), intArrayOf(v[0].toInt(), v[1].toInt())) { x, y -> intArrayOf(x[0] + y[0], x[1] + y[1]) } }
    }

    @Suppress("UNCHECKED_CAST")
    private fun load() {
        try {
            if (file.exists()) {
                val d = JSONValue.parse(file.readText()) as Map<String, Any?>
                read(d)
                dirty = true // written back pooled, under today's task names
            } else {
                // the first start: the fights the log still holds
                val log = File("data/logs/live/fights.jsonl")
                if (log.exists()) for (line in Fights.tail(log, 20_000)) (JSONValue.parse(line) as? Map<String, Any?>)?.let { record(it) }
                save()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    @Synchronized fun save() {
        savedAt = System.currentTimeMillis()
        if (!dirty && file.exists()) return
        dirty = false
        try {
            file.parentFile.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json())
            tmp.renameTo(file)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
