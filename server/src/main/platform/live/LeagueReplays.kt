package platform.live

import com.sun.net.httpserver.HttpExchange
import core.game.node.entity.player.Player
import core.game.world.GameWorld
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.repository.Repository
import org.json.simple.JSONValue
import platform.agent.Agents
import platform.agent.Tool
import platform.agent.ToolError
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * The League's replays, for the website's live map (its Replays tab: Picks, Ladder, Bench and Bots). Three kinds of
 * League match end here: a Ladder match ([ladder], from Ladder.record: its duel's replay is Fights'), a Duel Tournament's
 * match (a Ladder match its bracket named with [tournament]) and a Bench confirmation run on the engine ([tools]'
 * league_bench: a [Scene], every player and NPC around its seats each tick).
 *
 * What is kept, under data/logs/live/league/: every result, forever (results.jsonl, one line a match: who, the arena,
 * the winner, both ratings before it, its length; [MEMORY] of them read back from the file's end at a start), and a
 * match's replay (replays/<id>.json.gz) while it is reachable ([keep]): one of a bot's five picks ([botPicks]), a
 * tournament's, among an entrant's last [LAST], a Bench run its task's latest, or opened by someone through the public
 * route (an open marks it). The rest go a [WEEK] after their match, and past [CAP_BYTES] on disk the oldest go first,
 * the unreachable before the reachable.
 *
 * Public, read-only and rate-limited by address (rule M1: nothing of an account; a duel's kit is the Ladder's, not the
 * character's own):
 *   GET /api/league/replays?view=picks|ladder|bench|bot&name=<bot>&format=<ladder>&tournament=<id>
 *     {live, items: [{id, title, why, icon, arena, a, b, winner, at, ticks}], bracket?, tournaments?, bot?}
 *     ladder (brackets, its older name, too): its 1v1s (`items`, a format's rated anytime matches, newest first) and its
 *     tournaments (`tournaments`, the one running first, then newest first, each a row: its number, kit, seats, winner,
 *     second and thirds, pot and how long it plays), of one format (`format`: a Ladder ladder, "duel-kits" or
 *     "duel-byok/10m") or all; with `tournament`, that one's whole `bracket` ([bracket]: every round's every pair).
 *     `live` (every view): the matches on now, each with its kit and stage chips, and a tournament just won.
 *   GET /api/league/replay?id=<id>: the replay's body (the match, `league` (source, arena, sides) and `frames`:
 *     {t, e: [players], n: [NPCs], k: {name: kit}}), 404 for anything not a kept League replay. A scene's frames keep only
 *     what changed: a player's look on the tick it first stands there or changes, a seat's kit whole on its first tick
 *     and after that only its parts that changed, a team game's score (s), a dungeon's wave (w) and the Inferno's rocky
 *     supports (r) when they changed (the viewer carries each forward). `target` is whom an entity fights, `face` whom
 *     it turns to while it fights no one.
 */
object LeagueReplays {
    @Volatile internal var root = File("data/logs/live/league")
    private val resultsFile get() = File(root, "results.jsonl")
    private val dir get() = File(root, "replays")
    private val openedFile get() = File(root, "opened.txt")
    /** The scenes being recorded: each one's frames so far, a line each (gzipped), off the heap: an Inferno run's are
     *  tens of thousands. */
    private val scenesDir get() = File(root, "scenes")
    const val WEEK = 7 * 86_400_000L
    /** What the kept replays may take on disk, all together. */
    @Volatile internal var CAP_BYTES = 1L shl 30
    /** The results held in memory, the newest: the listing's and the keep rules' window. */
    const val MEMORY = 20_000
    const val PICKS = 10
    const val LAST = 10
    /** The unnumbered tournaments (Tournaments: the house's own that do not count) whose replays stay reachable: the latest. */
    const val EXHIBITIONS = 10
    /** The numbered tournaments whose replays stay reachable: the latest, as many as the Ladder tab lists. */
    const val TOURNAMENTS = 20
    /** A rating gap that makes a win an upset. */
    const val UPSET = 100.0
    /** The hitpoints left that make a win close. */
    const val CLOSE = 15
    /** A scene's longest: the Bench's longest task's whole budget (the Inferno's, rs_rl.grade.INFERNO_TICKS) and its
     *  fall, so a run that ends short of a kill (a death, the budget) plays to its end. */
    const val MAX_SCENE_FRAMES = 80_000 + 10
    /** How far from a seat a scene keeps a player or an NPC: a client's view. */
    const val RADIUS = 16
    /** The ticks a scene keeps after its fight ends (its seats dead, or the foe it names killed): the fall. */
    const val FALL = 6
    private val ID = Regex("[A-Za-z0-9._-]{1,120}")

    /** Which of a bot's seeds a Bench run is on: the private seeds' median or best, or a public practice seed's (the
     *  practice seeds are public: environment/practice/seeds.json). */
    val WHICH = setOf("median", "best", "practice")

    /** The Bench's tasks, as rs_rl.grade names them. */
    val BENCH = listOf("duel-kits", "duel-byok", "bounty-hunter", "wilderness", "fist-of-guthix", "castle-wars", "stealing-creation", "clan-wars", "fight-pit",
        "jad", "zuk", "graardor", "zilyana", "corp", "kalphite-king", "rise-of-the-six")

    /** An arena's item for the list: the whip for the kit duels, coins for one's own kit, the obsidian cape for the Fight
     *  Pit, a Castle Wars hood, sacred clay, the Fist of Guthix's token, and a boss's drop for its Bench task. */
    fun icon(arena: String): Int = when (arena.substringBefore('/')) {
        "duel-kits" -> 4151; "duel-byok" -> 995; "fight-pit" -> 6568; "castle-wars" -> 4513; "stealing-creation" -> 14118
        "fist-of-guthix" -> 12852; "bounty-hunter" -> 1215; "wilderness" -> 4718; "jad" -> 6570; "zuk" -> 6529
        "graardor" -> 11724; "zilyana" -> 11730; "corp" -> 13750; "rise-of-the-six" -> 4716; "kalphite-king" -> 3140
        else -> 4151
    }

    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "league-replays").apply { isDaemon = true } }
    private val lock = Any()
    private val results = ArrayList<Map<String, Any?>>()
    private val opened = HashSet<String>()
    /** The replays on disk: id -> [its match's end, its bytes]. */
    private val have = HashMap<String, LongArray>()
    /** A tournament's match as its bracket named it: the tournament's id, its number, the round, its place in the round
     *  (bracket order, from 0) and the bracket's seats. */
    class Tag(val id: String, val no: Int, val round: String, val slot: Int? = null, val seats: Int? = null)
    /** Ladder match id -> its [Tag]. */
    private val tags = ConcurrentHashMap<String, Tag>()
    @Volatile private var loaded: File? = null
    @Volatile private var swept = 0L

    private fun ready() {
        if (loaded == root) return
        synchronized(lock) {
            if (loaded == root) return
            results.clear(); opened.clear(); have.clear()
            try {
                scenesDir.listFiles()?.forEach { it.delete() } // a recording a restart cut short: its scene is gone
                @Suppress("UNCHECKED_CAST")
                // a lobby champion's matches stay in the file, not in the lists: champions are no Ladder entrants
                results.addAll(Fights.tail(resultsFile, MEMORY).mapNotNull { JSONValue.parse(it) as? Map<String, Any?> }
                    .filter { r -> listOf(r["a"], r["b"]).none { Ladder.champion(it?.toString() ?: "") } })
                if (openedFile.isFile) openedFile.readLines().filter { ID.matches(it) }.toCollection(opened) // rewritten at each sweep to the kept ones
                val ends = results.associate { it["id"].toString() to ((it["at"] as? Number)?.toLong() ?: 0L) }
                dir.listFiles { f -> f.name.endsWith(".json.gz") }?.forEach { f ->
                    val id = f.name.removeSuffix(".json.gz")
                    have[id] = longArrayOf(ends[id] ?: f.lastModified(), f.length())
                }
            } catch (e: Exception) { e.printStackTrace() }
            loaded = root
        }
    }

    /** Everything forgotten and read again from [root] (tests). */
    internal fun reload() { writer.submit {}.get(); synchronized(lock) { loaded = null }; tags.clear(); scenes.clear(); pending.clear(); cache.clear(); ready() }

    /** The file a kept replay is in, or null. */
    fun file(id: String): File? = id.takeIf { ID.matches(it) }?.let { File(dir, "$it.json.gz") }?.takeIf { it.isFile }

    // ---- results ----

    /** [r] (a result) on the record: in memory and appended to the file, its replay's body moved in with it. */
    private fun add(r: Map<String, Any?>) {
        ready()
        synchronized(lock) { results.add(r); while (results.size > MEMORY) results.removeAt(0) }
        cache.clear()
        writer.execute {
            try { resultsFile.parentFile.mkdirs(); resultsFile.appendText(JSONValue.toJSONString(r) + "\n") } catch (e: Exception) { e.printStackTrace() }
        }
    }

    /** [match]'s place in a tournament's bracket: [round] of [tournament], number [no], the [slot]th pair of a bracket of
     *  [seats] (Tournaments, as it starts the match). */
    fun tournament(match: String, tournament: String, no: Int, round: String, slot: Int? = null, seats: Int? = null) { tags[match] = Tag(tournament, no, round, slot, seats) }

    /** A Ladder match's result (Ladder.record): [a] against [b] on [kit], [winner] or a draw, its ratings before it ([ra],
     *  [rb]: null for an unrated version), its fight's replay when Fights kept one. On the game thread. */
    fun ladder(kit: String, a: String, b: String, winner: String?, ticks: Int, replay: String?, at: Long, detail: Map<String, Any?>, ra: Double?, rb: Double?) {
        val tag = detail["match"]?.toString()?.let { tags.remove(it) }
        val id = replay ?: "m-${detail["match"] ?: at}"
        val r = linkedMapOf<String, Any?>("id" to id, "source" to if (tag != null) "tournament" else "ladder", "arena" to kit, "a" to a, "b" to b, "winner" to winner,
            "at" to at, "ticks" to ticks, "replay" to (replay != null), "ra" to ra, "rb" to rb, "left" to (detail["left"] as? Number)?.toInt(),
            "tournament" to tag?.id, "tournament_no" to tag?.no, "round" to tag?.round, "slot" to tag?.slot, "seats" to tag?.seats, "sides" to detail["sides"])
        add(r)
        if (replay != null) Replays.take(replay, File(dir, "$replay.json.gz"), { body -> publicBody(body, r) }) { bytes -> writer.execute { kept(replay, at, bytes) } }
    }

    private fun kept(id: String, at: Long, bytes: Long) {
        synchronized(lock) { have[id] = longArrayOf(at, bytes) }
        cache.clear()
        sweep()
    }

    private val SHOWN = setOf("id", "a", "b", "winner", "ko", "kind", "game", "match", "rules", "x", "y", "z", "start", "end", "hits", "weapon", "plays",
        "kit", "kit_name", "marks", "left", "counts", "ticks", "frames", "copy", "chunks", "scenery", "seats", "info", "task", "labels")

    /** A replay's body as anyone may see it: the match and its frames, with the League's names for its sides; nothing
     *  of who plays a character (its actor kind) or what was staked. */
    internal fun publicBody(body: Map<String, Any?>, r: Map<String, Any?>): Map<String, Any?> =
        body.filterKeys { it in SHOWN } + ("tickMs" to core.ServerConstants.TICK_MS) + ("ratings" to ratingsOf(r)) + ("league" to linkedMapOf("source" to r["source"], "arena" to r["arena"], "a" to name(r["a"]), "b" to name(r["b"]),
            "winner" to name(r["winner"]), "tournament" to r["tournament"], "round" to r["round"], "seed" to r["seed"], "which" to r["which"], "score" to r["score"]))

    /** Each fighter's rating before the match, by the character the frames name ([publicBody]): an unrated side has none. */
    private fun ratingsOf(r: Map<String, Any?>): Map<String, Long> = (r["sides"] as? Map<*, *>).orEmpty().mapNotNull { (ch, e) ->
        val s = if (e == r["a"]) "a" else if (e == r["b"]) "b" else null
        s?.let { d(r["r$it"]) }?.let { ch.toString() to Math.round(it) }
    }.toMap()

    // ---- names: an entrant's, never its account's ----

    /** The bot an entrant id stands for, across its versions: "<account>/<name>@<v>" -> its name; an anchor its id. */
    internal fun bot(id: String?): String? = id?.let { if (it.startsWith("anchor:") || '/' !in it) it else it.substringAfter('/').substringBeforeLast('@') }

    /** What an entrant id is called in public: its name, whatever the version, an anchor's name (the model anchor its
     *  release's run, "r39-v22-s1-u00168", which the map says as its version), a Bench bot as it is. */
    internal fun name(id: Any?): String? {
        val s = id?.toString() ?: return null
        if (s == Ladder.MODEL) return platform.agent.Fights.MODEL
        Ladder.ANCHORS.firstOrNull { it.id == s }?.let { return it.name }
        return if ('/' in s) Ladder.shown(s) else s
    }

    // ---- the picks and the keep rules (pure: tests call them) ----

    class Pick(val r: Map<String, Any?>, val why: String, val score: Double)

    private fun d(x: Any?) = (x as? Number)?.toDouble()
    private fun id(r: Map<String, Any?>) = r["id"].toString()
    private fun at(r: Map<String, Any?>) = (r["at"] as? Number)?.toLong() ?: 0L
    private fun won(r: Map<String, Any?>, key: String) = bot(r["winner"]?.toString()) == key
    private fun side(r: Map<String, Any?>, key: String) = if (bot(r["a"]?.toString()) == key) "a" else "b"
    private fun foe(r: Map<String, Any?>, key: String) = if (side(r, key) == "a") "b" else "a"
    /** A side's rating before the match; an unrated version stands where a new one does. */
    private fun rating(r: Map<String, Any?>, s: String) = d(r["r$s"]) ?: 1000.0
    /** The winner's rating gap under the loser's (positive: an upset's size). */
    private fun gap(r: Map<String, Any?>): Double? {
        val w = r["winner"] ?: return null
        val ws = if (w == r["a"]) "a" else "b"
        return rating(r, if (ws == "a") "b" else "a") - rating(r, ws)
    }

    /** Why [r] is worth watching and how much: a tournament's final, an upset (a win over a rating [UPSET] or more
     *  higher), the closest (a win on [CLOSE] hitpoints or fewer), the top pair (two high ratings), a Bench run, a new
     *  entrant (a version's first match), the longest; the best reason it has, worth less as it ages (half in 3 days). */
    internal fun interest(r: Map<String, Any?>, now: Long): Pick? {
        val reasons = ArrayList<Pair<String, Double>>()
        if (r["round"] == "final") reasons.add("final" to 3.0)
        gap(r)?.let { if (it >= UPSET) reasons.add("upset" to 1 + it / 100) }
        (r["left"] as? Number)?.toInt()?.let { if (r["winner"] != null && it in 1..CLOSE) reasons.add("closest" to 1 + 2.0 * (CLOSE - it) / CLOSE) }
        val ra = d(r["ra"]); val rb = d(r["rb"])
        if (ra != null && rb != null && minOf(ra, rb) >= 1100) reasons.add("top pair" to (minOf(ra, rb) - 1000) / 200)
        when (r["which"]) { "best" -> reasons.add("best run" to 1.2); "median" -> reasons.add("median run" to 0.8) }
        if (r["source"] != "bench" && listOf("a", "b").any { r["r$it"] == null && r[it]?.toString()?.startsWith("anchor:") == false }) reasons.add("new entrant" to 1.0)
        ((r["ticks"] as? Number)?.toInt() ?: 0).let { if (it >= 600) reasons.add("longest" to it / 600.0) }
        val (why, score) = reasons.maxByOrNull { it.second } ?: return null
        return Pick(r, why, score * Math.pow(0.5, (now - at(r)).coerceAtLeast(0) / (3 * 86_400_000.0)))
    }

    /** At most [PICKS] of [rs] (each with its replay) ranked by [interest]; a Bench run only while it is its task's latest
     *  for its bot and seeds (a run made again stands for it, as in the Bench view). */
    internal fun picks(rs: List<Map<String, Any?>>, now: Long): List<Pick> {
        val latest = rs.filter { it["source"] == "bench" }.groupBy { listOf(it["arena"], it["a"], it["which"], it["note"]) }.values.map { g -> id(g.maxByOrNull { at(it) }!!) }.toSet()
        return rs.filter { it["source"] != "bench" || id(it) in latest }.mapNotNull { interest(it, now) }.sortedByDescending { it.score }.take(PICKS)
    }

    /** A bot's five picks from [rs] (newest last), by rule: its latest, its best win (over the highest rating), its worst
     *  loss (to the lowest), its closest (the fewest hitpoints left at the end) and an upset (a win over a rating [UPSET]
     *  higher, else a loss to one as much lower); each match once, a rule with none left out. Bench runs are not matches. */
    internal fun botPicks(key: String, rs: List<Map<String, Any?>>): List<Pick> {
        val mine = rs.filter { it["source"] != "bench" && (bot(it["a"]?.toString()) == key || bot(it["b"]?.toString()) == key) }.sortedByDescending { at(it) }
        val out = LinkedHashMap<String, Pick>()
        fun put(r: Map<String, Any?>?, why: String) { if (r != null && id(r) !in out) out[id(r)] = Pick(r, why, 0.0) }
        put(mine.firstOrNull(), "latest")
        put(mine.filter { won(it, key) }.maxByOrNull { rating(it, foe(it, key)) }, "best win")
        put(mine.filter { it["winner"] != null && !won(it, key) }.minByOrNull { rating(it, foe(it, key)) }, "worst loss")
        put(mine.filter { it["winner"] != null && it["left"] != null }.minByOrNull { (it["left"] as Number).toInt() }, "closest")
        put(mine.filter { r -> r["winner"] != null && (gap(r) ?: 0.0) >= UPSET }.maxByOrNull { gap(it)!! }, "upset")
        return out.values.toList()
    }

    /** The replays of [rs] (those in [files]: id -> [end, bytes]) to keep at [now]: a bot's five picks, the latest
     *  [TOURNAMENTS] numbered tournaments' and the latest [EXHIBITIONS] unnumbered ones', among an entrant's last [LAST], a Bench run its task's
     *  latest (each bot, each of its runs), one [opened]; the rest for a [WEEK]. Past [cap] bytes the oldest go, the
     *  week's young before the reachable. */
    internal fun keep(rs: List<Map<String, Any?>>, files: Map<String, LongArray>, opened: Set<String>, now: Long, cap: Long = CAP_BYTES): Set<String> {
        val live = rs.filter { id(it) in files }
        val reach = HashSet<String>()
        reach += opened.filter { it in files }
        val (numbered, shown) = live.filter { it["tournament"] != null }.partition { ((it["tournament_no"] as? Number)?.toInt() ?: 0) > 0 }
        for ((of, n) in listOf(numbered to TOURNAMENTS, shown to EXHIBITIONS))
            reach += of.groupBy { it["tournament"] }.values.sortedByDescending { t -> t.maxOf { at(it) } }.take(n).flatten().map { id(it) }
        val bots = live.flatMap { listOf(bot(it["a"]?.toString()), bot(it["b"]?.toString())) }.filterNotNull().toSet()
        for (k in bots) {
            reach += botPicks(k, live).map { id(it.r) }
            reach += live.filter { it["source"] != "bench" && (bot(it["a"]?.toString()) == k || bot(it["b"]?.toString()) == k) }.sortedByDescending { at(it) }.take(LAST).map { id(it) }
        }
        reach += live.filter { it["source"] == "bench" }.groupBy { listOf(it["arena"], it["a"], it["which"], it["note"]) }.values.map { g -> id(g.maxByOrNull { at(it) }!!) }
        val young = files.filter { (k, v) -> k !in reach && now - v[0] < WEEK }.keys
        val out = (reach + young).filterTo(HashSet()) { it in files }
        var bytes = out.sumOf { files.getValue(it)[1] }
        if (bytes > cap) for (k in out.sortedWith(compareBy({ it in reach }, { files.getValue(it)[0] }))) {
            if (bytes <= cap) break
            out.remove(k); bytes -= files.getValue(k)[1]
        }
        return out
    }

    /** The keep rules applied on disk, at most every ten minutes (on the writer's thread). */
    private fun sweep(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - swept < 600_000L) return
        swept = now
        val (rs, files, op) = synchronized(lock) { Triple(results.toList(), HashMap(have), opened.toSet()) }
        val keep = keep(rs, files, op, now)
        val gone = files.keys - keep
        for (k in gone) File(dir, "$k.json.gz").delete()
        synchronized(lock) {
            have.keys.removeAll(gone); opened.retainAll(have.keys)
            try { root.mkdirs(); openedFile.writeText(opened.joinToString("") { "$it\n" }) } catch (_: Exception) {}
        }
        if (gone.isNotEmpty()) cache.clear()
    }

    /** The keep rules applied now (tests, and once at a start). */
    internal fun sweepNow() { ready(); writer.submit { sweep(true) }.get() }

    // ---- scenes: a team game's or a boss fight's every player and NPC ----

    /** One recording: its seats (the players it follows), what it is ([meta]: the Bench's task, bot and seed), and each
     *  tick every player within [RADIUS] of a seat (its look when it changed), every NPC there, the projectiles sent there, and
 *  the parts of a seat's kit that changed,
     *  until [FALL] ticks after its fight ends: every seat dead, or the NPC its opponent names killed. */
    class Scene(val id: String, val seats: List<String>, val meta: Map<String, Any?>, val startTick: Int) {
        /** the frames kept so far, written to [file] off the game thread */
        var count = 0
        internal var file: File? = null
        internal var out: java.io.Writer? = null
        val kits = HashMap<String, Map<String, Any?>>()
        /** each player's look as last kept */
        val looks = HashMap<String, Any?>()
        /** the first instance a seat stood in: where its copy stands and which region it copies (every frame's places are kept in the region their own copy is of, where a map draws them: [homeShift]) */
        var copy: Map<String, Any?>? = null
        /** an arena built chunk by chunk from a template (Stealing Creation's), which no map holds as it stands: each
         *  chunk's place and the template chunk it is, [x, y, z, fromX, fromY, fromZ, rotation] in tiles and quarter turns */
        var chunks: List<List<Int>>? = null
        /** the scenery the server put over that arena's templates once built, which the client is sent as changes */
        var scenery: Map<String, Any>? = null
        /** the team game's score kept last */
        var score: Map<String, Int>? = null
        /** the team game's standards kept last ([standards]) */
        var standards: Map<String, Map<String, Any>>? = null
        /** a Castle Wars run's tunnel mouths' rocks kept last ([mouths]) */
        var mouths: List<Int>? = null
        /** a dungeon run's wave kept last ([wave]) */
        var stores: List<List<List<Int>>>? = null
        var barriers: List<List<Int>>? = null
        var wave: Int? = null
        /** an Inferno run's rocky supports kept last ([supports]) */
        var supports: List<List<Int>>? = null
        var start = System.currentTimeMillis()
        /** the frame count it stops at once the fight is over ([FALL] past it) */
        var stopAt = Int.MAX_VALUE
        var lastFrame = -1
        var gap = false
    }

    private val scenes = ConcurrentHashMap<String, Scene>()
    private val started = java.util.concurrent.atomic.AtomicLong()

    /** Whether [character] is a seat of a confirmation run of a model's bot (not scripted) now: what it plays is never
     *  learned from (Ladder.benchPlays). */
    fun modelSeat(character: String): Boolean = scenes.isNotEmpty() && scenes.values.any { it.meta["scripted"] != true && character in it.seats }

    fun record(seats: List<String>, meta: Map<String, Any?>): Scene {
        ready()
        val s = Scene("bench-${System.currentTimeMillis()}-${started.incrementAndGet()}", seats.map { Live.key(it) }, meta, GameWorld.ticks)
        s.file = File(scenesDir, "${s.id}.jsonl.gz")
        scenes[s.id] = s
        return s
    }

    private val flying = java.util.concurrent.ConcurrentLinkedQueue<Map<String, Any?>>()

    /** Projectile.send: a projectile as clients get it (its graphic, from and to, heights, delay and speed), kept for the
     *  scenes it flies in; with none recording, nothing. */
    @JvmStatic fun projectile(p: core.game.node.entity.impl.Projectile) {
        if (scenes.isEmpty()) return
        shot(p)?.let { flying.add(it) }
    }

    private val splats = java.util.concurrent.ConcurrentLinkedQueue<Map<String, Any?>>()

    /** Graphics.send: a graphic on a tile as clients get it (its spot animation, height, and the client cycles until it
     *  shows), kept as [projectile]s are. */
    @JvmStatic fun splat(g: core.game.world.update.flag.context.Graphics, at: core.game.world.map.Location) {
        if (scenes.isNotEmpty()) splats.add(linkedMapOf("id" to g.id, "x" to at.x, "y" to at.y, "z" to at.z, "h" to g.height, "delay" to g.delay))
    }

    /** A projectile as clients get it, as a replay and the live map keep it; null for one from nowhere. */
    internal fun shot(p: core.game.node.entity.impl.Projectile): Map<String, Any?>? {
        val from = p.sourceLocation ?: return null
        val to = p.endLocation ?: p.victim?.location
        fun who(e: core.game.node.entity.Entity?) = when (e) { null -> null; is Player -> Live.key(e); else -> "#${e.index}" }
        return linkedMapOf<String, Any?>("id" to p.projectileId, "x" to from.x, "y" to from.y, "z" to from.z, "toX" to to?.x, "toY" to to?.y,
            "from" to who(p.source), "at" to who(p.victim), "startH" to p.startHeight, "endH" to p.endHeight, "delay" to p.startDelay,
            "speed" to p.speed, "angle" to p.angle, "distance" to p.distance)
            .also { if (p.asideX != 0 || p.asideY != 0) it["aside"] = listOf(p.asideX, p.asideY) } // half tiles off its source's middle
    }

    /** Changed scores only. A graded replay follows its tape even when it has no score data. */
    private fun score(s: Scene, seated: List<Player>): Map<String, Int>? {
        val task = s.meta["task"]
        if (task != "castle-wars" && task != "stealing-creation" && task != "fist-of-guthix") return null
        val now = if (platform.rl.Playback.plays(s.seats)) platform.rl.Playback.score(s.seats) else when (task) {
            "castle-wars" -> if (!content.minigame.castlewars.CastleWarsGame.running) null else
                content.minigame.castlewars.CastleWarsTeam.values().associate { it.teamName to content.minigame.castlewars.CastleWarsGame.score.getValue(it) }
            "stealing-creation" -> content.minigame.stealingcreation.StealingCreationGame.of(seated[0])?.let { g ->
                content.minigame.stealingcreation.StealingCreationGame.Team.values().associate { it.label to g.teamScore(it) }
            }
            else -> content.minigame.fistofguthix.FogMatch.of(seated[0])?.let { g ->
                listOf(g.first, g.second).associate { Live.key(it) to g.charges(it) }
            }
        }
        return now?.takeIf { it != s.score }?.also { s.score = it }
    }

    /** A Castle Wars run's standards by team (Saradomin's first) on the tick one changed, else null: each on its stand
     *  (`{"state": "stand"}`), carried (`{"state": "carried", "by": <the carrier's entity name>}`) or dropped on a tile
     *  (`{"state": "dropped", "x", "y", "z"}`). */
    private fun standards(s: Scene): Map<String, Map<String, Any>>? {
        if (s.meta["task"] != "castle-wars") return null
        val g = content.minigame.castlewars.CastleWarsGame
        val now = platform.rl.Playback.standards(s.seats) ?: content.minigame.castlewars.CastleWarsTeam.values().associate { t -> t.teamName to when (g.flagState.getValue(t)) {
            content.minigame.castlewars.FlagState.SAFE -> mapOf<String, Any>("state" to "stand")
            content.minigame.castlewars.FlagState.TAKEN -> g.flagCarrier[t]?.let { mapOf<String, Any>("state" to "carried", "by" to Live.key(it)) } ?: mapOf("state" to "stand")
            content.minigame.castlewars.FlagState.DROPPED -> g.droppedAt(t)?.let { mapOf<String, Any>("state" to "dropped", "x" to it.x, "y" to it.y, "z" to it.z) } ?: mapOf("state" to "stand")
        } }
        return now.takeIf { it != s.standards }?.also { s.standards = it }
    }

    /** A Castle Wars run's tunnel mouths' rocks (CastleWars.rockSites' order) on the tick one changed, else null: each 0
     *  whole (the rocks' loc), 1 loosened (the weakened rocks'), 2 cleared (none). */
    private fun mouths(s: Scene): List<Int>? {
        if (s.meta["task"] != "castle-wars") return null
        val c = content.minigame.castlewars.CastleWars
        val now = platform.rl.Playback.mouths(s.seats) ?: c.rockSites.map { when (core.api.getScenery(it)?.id) { c.tunnelRocks -> 0; c.tunnelRocksWeakened -> 1; else -> 2 } }
        return now.takeIf { it != s.mouths }?.also { s.mouths = it }
    }

    /** A dungeon run's wave (the Fight Caves', the Inferno's) on the tick it changed, else null. */
    private fun wave(s: Scene, seated: List<Player>): Int? {
        val p = seated[0]
        val tape = platform.rl.Playback.view(s.seats)
        val now = if (tape != null) tape.wave ?: return null else when (s.meta["task"]) {
            "jad" -> p.getAttribute("fc_wave", 0)
            "zuk" -> content.minigame.inferno.Inferno.run(p)?.wave ?: 0
            else -> return null
        }
        return now.takeIf { it > 0 && it != s.wave }?.also { s.wave = it }
    }

    /** An Inferno run's rocky supports standing on the tick they changed, else null: each [loc, x, y, z], its loc as worn
     *  down so far on its south-west tile, the scenery a run puts in its arena and takes away, which no map holds. */
    private fun supports(s: Scene, seated: List<Player>): List<List<Int>>? {
        if (s.meta["task"] != "zuk") return null
        val tape = platform.rl.Playback.view(s.seats)
        val now = if (tape != null) tape.visible.mapNotNull { (e, tile) ->
            if (e !is core.game.node.entity.npc.NPC || e.id != content.minigame.inferno.Inferno.SUPPORT) return@mapNotNull null
            val (dx, dy) = homeShift(tile.x, tile.y)
            val hp = tape.life[e] ?: return@mapNotNull null
            if (hp <= 0) return@mapNotNull null
            val maximum = tape.maximum[e] ?: e.skills.maximumLifepoints
            val state = (3 - hp * 4 / maximum.coerceAtLeast(1)).coerceIn(0, 3)
            listOf(content.minigame.inferno.Inferno.SUPPORT_LOC + state, tile.x + dx, tile.y + dy, tile.z)
        } else (content.minigame.inferno.Inferno.run(seated[0]) ?: return null).supports.map { val (dx, dy) = homeShift(it.sw.x, it.sw.y); listOf(it.loc.id, it.sw.x + dx, it.sw.y + dy, it.sw.z) }
        return now.takeIf { it != s.supports }?.also { s.supports = it }
    }

    /** [r] and the built regions in its borders. */
    private fun built(r: DynamicRegion): List<DynamicRegion> {
        val b = r.borders ?: return emptyList()
        return ((b.southWestX shr 6)..(b.northEastX shr 6)).flatMap { rx ->
            ((b.southWestY shr 6)..(b.northEastY shr 6)).mapNotNull { ry -> RegionManager.forId((rx shl 8) or ry) as? DynamicRegion }
        }
    }

    /** The chunks of a built arena: [r] and the regions in its borders, each chunk taken from a template. */
    internal fun chunks(r: DynamicRegion): List<List<Int>> {
        val out = ArrayList<List<Int>>()
        for (region in built(r)) {
            val rx = region.x; val ry = region.y
            for (cx in 0 until 8) for (cy in 0 until 8) for (z in 0 until 4) {
                val c = region.chunks[cx][cy][z] ?: continue
                val from = c.base ?: continue
                val x = (rx shl 6) + cx * 8; val y = (ry shl 6) + cy * 8
                if (from.x == x && from.y == y && from.z == z) continue // the arena's own void, no template's
                out.add(listOf(x, y, z, from.x, from.y, from.z, c.rotation))
            }
        }
        return out
    }

    /**
     * The scenery a built arena holds that its template chunks do not ([chunks]): what the server swapped in once it built
     * them (Stealing Creation's team-coloured force fields, its Fog, the exit portals), which the client is sent as
     * changes. "added": each such object, [id, x, y, z, type, rotation]; "gone": the templates' ids none of the arena keeps.
     */
    internal fun scenery(r: DynamicRegion, chunks: List<List<Int>>): Map<String, Any> {
        val templates = HashMap<Int, Set<Int>>() // a chunk's template ids, by the chunk's place
        val all = HashSet<Int>()
        for (c in chunks) {
            val t = RegionManager.forId(((c[3] shr 6) shl 8) or (c[4] shr 6))
            val ids = t.assembleObjectList(c[5]).filter { it.location.x in c[3] until c[3] + 8 && it.location.y in c[4] until c[4] + 8 }.map { it.id }.toSet()
            templates[(c[0] shl 16) or (c[1] shl 2) or c[2]] = ids
            all += ids
        }
        val held = built(r).flatMap { reg -> (0 until 4).flatMap { reg.assembleObjectList(it) } }
        val added = held.filter { o ->
            val l = o.location
            o.id !in (templates[((l.x and 7.inv()) shl 16) or ((l.y and 7.inv()) shl 2) or l.z] ?: emptySet())
        }.map { listOf(it.id, it.location.x, it.location.y, it.location.z, it.type, it.rotation) }
        return mapOf("added" to added, "gone" to (all - held.map { it.id }.toSet()).sorted())
    }

    fun captureArea() {
        if (scenes.isNotEmpty()) tick(Repository.players.filterNotNull().filter { it.isActive })
    }

    /** Feed.capture's tick, on the game thread: each scene's frame. */
    fun tick(online: List<Player>) {
        val shot = generateSequence { flying.poll() }.toList()
        val splat = generateSequence { splats.poll() }.toList()
        if (scenes.isEmpty()) return
        val byName = online.associateBy { Live.key(it) }
        for (s in scenes.values) if (s.count < minOf(MAX_SCENE_FRAMES, s.stopAt)) s.seats.mapNotNull { byName[it] }.takeIf { it.isNotEmpty() }?.let { frame(s, it, online, shot, splat) }
    }

    private fun near(a: core.game.world.map.Location, b: core.game.world.map.Location) = a.z == b.z && Math.abs(a.x - b.x) <= RADIUS && Math.abs(a.y - b.y) <= RADIUS

    /** One tick of [s]: [seated] (its seats online), the players of [online] near any of them, and the NPCs near them (a
     *  boss task's bystanders only those in its room: [room]). */
    internal fun frame(s: Scene, seated: List<Player>, online: List<Player>, shot: List<Map<String, Any?>> = emptyList(), splat: List<Map<String, Any?>> = emptyList()) {
        val room = room(seated)
        val tape = platform.rl.Playback.view(s.seats)
        if (s.meta["tape"] == true) {
            // A fast world may advance between RPCs. Never encode that delay as the bot standing still.
            if (tape == null || (s.lastFrame == tape.frame && s.stopAt == Int.MAX_VALUE)) return
            if (s.lastFrame != tape.frame && tape.frame != s.lastFrame + 1) s.gap = true
            s.lastFrame = tape.frame
        }
        val around = if (tape != null) seated.filter { it in tape.visible } else (seated + online.filter { p -> seated.any { near(it.location, p.location) } && room?.invoke(p) != false }).distinct()
        val npcs = if (tape != null) tape.visible.keys.filterIsInstance<core.game.node.entity.npc.NPC>() else Repository.renderableNpcs.filter { n -> n.isActive && !n.isInvisible && seated.any { near(it.location, n.location) } && room?.invoke(n) != false }
        val kits = HashMap<String, Map<String, Any?>>()
        for (p in seated) {
            val k = tape?.kit(p) ?: Views.kit(p)
            val was = s.kits[Live.key(p)]
            if (was != k) { s.kits[Live.key(p)] = k; kits[Live.key(p)] = if (was == null) k else k.filterKeys { was[it] != k[it] } }
        }
        if (s.copy == null) (RegionManager.forId(seated[0].location.regionId) as? DynamicRegion)?.takeIf { it.regionId >= 0 }?.let { r ->
            s.copy = mapOf("x" to (r.x shl 6), "y" to (r.y shl 6), "of_x" to ((r.regionId shr 8) shl 6), "of_y" to ((r.regionId and 0xFF) shl 6))
        }
        if (s.copy == null && s.chunks == null) (RegionManager.forId(seated[0].location.regionId) as? DynamicRegion)?.takeIf { it.regionId < 0 }?.let { s.chunks = chunks(it); s.scenery = scenery(it, s.chunks!!) }
        // an instance's tiles are a copy's, which no map holds: each place moved back to the region its own copy is of (a
        // run's every reset builds a new copy elsewhere, and a seat steps outside between them)
        fun home(m: Map<String, Any?>): Map<String, Any?> {
            val (dx, dy) = homeShift(m["x"] as Int, m["y"] as Int)
            val to = (m["toX"] as? Int)?.let { tx -> (m["toY"] as? Int)?.let { ty -> homeShift(tx, ty) } } ?: (0 to 0)
            if (dx == 0 && dy == 0 && to.first == 0 && to.second == 0) return m
            return m + listOfNotNull("x" to (m["x"] as Int) + dx, "y" to (m["y"] as Int) + dy,
                (m["toX"] as? Int)?.let { "toX" to it + to.first }, (m["toY"] as? Int)?.let { "toY" to it + to.second })
        }
        fun look(m: Map<String, Any?>): Map<String, Any?> = if ("look" in m && s.looks.put(m["n"].toString(), m["look"]) == m["look"]) m - "look" else m
        fun draw(e: core.game.node.entity.Entity, data: Map<String, Any?>) = home(tape?.draw(e, data, s.stopAt != Int.MAX_VALUE) ?: data)
        keep(s, mapOf("t" to (if (s.meta["tape"] == true) s.count else GameWorld.ticks - s.startTick), "e" to around.map { look(draw(it, Feed.frame(it) + facing(it))) }, "n" to npcs.map { draw(it, npc(it)) },
            // a shot that starts or lands near a seat: a big boss's leave its middle, past the scene's edge (Zuk's)
            "p" to shot.filter { p -> seated.any { near(it.location, core.game.world.map.Location.create(p["x"] as Int, p["y"] as Int, p["z"] as Int)) ||
                p["toX"] != null && near(it.location, core.game.world.map.Location.create(p["toX"] as Int, p["toY"] as Int, p["z"] as Int)) } }.map(::home).ifEmpty { null },
            "g" to splat.filter { g -> seated.any { near(it.location, core.game.world.map.Location.create(g["x"] as Int, g["y"] as Int, g["z"] as Int)) } }.map(::home).ifEmpty { null },
            "k" to kits.ifEmpty { null }, "s" to score(s, seated), "f" to standards(s), "m" to mouths(s), "doors" to when {
                s.meta["task"] != "castle-wars" -> null
                platform.rl.Playback.plays(s.seats) -> platform.rl.Playback.doors(s.seats)
                else -> platform.rl.Castle.openDoors()
            }, "stores" to tape?.stores?.takeIf { it != s.stores }?.also { s.stores = it },
            "barriers" to tape?.barriers?.takeIf { it != s.barriers }?.also { s.barriers = it },
            "w" to wave(s, seated), "r" to supports(s, seated)))
        val foe = s.meta["opponent"]?.toString()
        // A recorded team can wipe and respawn many times within the same graded attempt.
        if (s.stopAt == Int.MAX_VALUE && !platform.rl.Playback.plays(s.seats) && (seated.all { it.skills.lifepoints <= 0 } || npcs.any { it.skills.lifepoints <= 0 && it.name.equals(foe, true) }))
            s.stopAt = s.count + FALL
    }

    /** [frame] put at the end of [s]'s frames on disk (the writer's thread: one after another, in order). */
    private fun keep(s: Scene, frame: Map<String, Any?>) {
        s.count++
        writer.execute {
            try {
                val w = s.out ?: s.file!!.let { it.parentFile.mkdirs(); GZIPOutputStream(it.outputStream()).bufferedWriter().also { o -> s.out = o } }
                JSONValue.writeJSONString(frame, w) // a string's line breaks escaped: a frame a line
                w.write("\n")
            } catch (e: Exception) { e.printStackTrace() }
        }
    }

    /** How far tile ([x], [y]) moves to stand where a map draws it: from a copy of a region to the region it copies; none
     *  for a tile of the map itself or of an arena built of template chunks ([chunks]). */
    internal fun homeShift(x: Int, y: Int): Pair<Int, Int> {
        val r = RegionManager.regionCache[((x shr 6) shl 8) or (y shr 6)] as? DynamicRegion ?: return 0 to 0
        if (r.regionId < 0) return 0 to 0
        return (((r.regionId shr 8) shl 6) - (r.x shl 6)) to (((r.regionId and 0xFF) shl 6) - (r.y shl 6))
    }

    /** A boss task's room: its own team, their familiars, and an NPC while it is one of a seat's fight (its boss and the
     *  others its room holds, a staged fight's as they come) or stands in a general's chamber; null where no seat fights
     *  a boss (every NPC near a seat), so a trip's walk past the dungeon's other monsters keeps none of them. */
    private fun room(seated: List<Player>): ((core.game.node.entity.Entity) -> Boolean)? =
        seated.mapNotNull { platform.rl.Env.episode(it.username.lowercase().replace(' ', '_'))?.fight }.takeIf { it.isNotEmpty() }?.let { inRoom(it, seated) }

    /** Whether a player or NPC is in one of [fights]' rooms: a player only if one of [seats] (another set at the same
     *  chamber is another fight), a familiar only if a seat's, and another NPC if one of a fight's own anywhere, else in
     *  a general's chamber or a team stage's instance (its boss's region). */
    internal fun inRoom(fights: List<platform.rl.Boss.Fight>, seats: List<Player>): (core.game.node.entity.Entity) -> Boolean = { e ->
        when (e) {
            is Player -> seats.any { it === e }
            is content.skill.summoning.Familiar -> seats.any { it === e.owner }
            else -> fights.any { f -> f.npcs.any { it === e } || if (f.g.stage == null) f.chamber.insideBorder(e.location) else f.npcs[0]?.location?.regionId == e.location.regionId }
        }
    }

    /** An NPC as a replay keeps it: the feed's row, which way it faces and whom it fights. */
    private fun npc(n: core.game.node.entity.npc.NPC): Map<String, Any?> = Feed.npc(n) + listOfNotNull(
        n.direction?.let { "dir" to it.name.lowercase() },
        n.properties.combatPulse.getVictim()?.let { "target" to if (it is Player) Live.key(it) else "#${it.index}" }) + facing(n)

    /** Whom [e] faces as a client is told, where it fights no one by the combat pulse: a boss run by its own tick (the
     *  Kalphite King) turns to his target himself. */
    private fun facing(e: core.game.node.entity.Entity): Map<String, Any?> {
        if (e.properties.combatPulse.getVictim() != null || !e.updateMasks.hasSynced()) return emptyMap()
        return when (val f = e.updateMasks.academySynced(core.game.world.update.flag.EntityFlag.FaceEntity)) {
            is Player -> mapOf("face" to Live.key(f))
            is core.game.node.entity.npc.NPC -> mapOf("face" to "#${f.index}")
            else -> emptyMap()
        }
    }

    /** [id]'s run told it is over: its scene keeps [FALL] ticks more at most (the hit that ended it lands, the death
     *  plays), then [finish]. The ticks it still has to keep, or null for no such recording. On the game thread. */
    internal fun closing(id: String): Int? {
        val s = scenes[id] ?: return null
        if (s.stopAt == Int.MAX_VALUE) s.stopAt = s.count + FALL
        return (minOf(s.stopAt, MAX_SCENE_FRAMES) - s.count).coerceAtLeast(0)
    }

    // Fixture-only graded exports stay outside the replay directory and results index until the
    // caller verifies the exact compressed file. A restart removes abandoned files with the scenes.
    private class Pending(val file: File, val result: Map<String, Any?>, val at: Long)
    private val pending = ConcurrentHashMap<String, Pending>()

    private fun accept(id: String) {
        val p = pending.remove(id) ?: throw ToolError("no staged replay $id")
        val dest = File(dir, "$id.json.gz")
        try {
            dir.mkdirs()
            java.nio.file.Files.move(p.file.toPath(), dest.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            add(p.result)
            kept(id, p.at, dest.length())
        } finally {
            p.file.delete()
        }
    }

    /** A failed export must never become a replay. Discard queued writes in order on the writer thread. */
    internal fun discard(id: String) {
        val scene = scenes.remove(id)
        writer.execute {
            pending.remove(id)?.file?.delete()
            if (scene == null) return@execute
            try { scene.out?.close() } finally { scene.file?.delete() }
        }
    }

    /** [id]'s scene over: its replay kept and its result put on the record, a Bench run's ([winner] of its sides, a
     *  [score] and what the engine said of each seat's end, [info]). */
    fun finish(id: String, winner: String?, score: Double?, info: Any?, stage: Boolean = false): Map<String, Any?> {
        val s = scenes.remove(id) ?: throw ToolError("no recording $id")
        val now = System.currentTimeMillis()
        val m = s.meta
        val r = linkedMapOf<String, Any?>("id" to s.id, "source" to "bench", "arena" to m["task"], "a" to m["bot"], "b" to m["opponent"],
            "winner" to winner, "at" to now, "ticks" to s.count, "replay" to (s.count > 0), "seed" to m["seed"], "which" to m["which"], "note" to m["note"],
            "bracket" to m["bracket"], "tier" to m["tier"], "score" to score, "scripted" to m["scripted"], "driver" to m["driver"], "model" to m["model"])
        if (!stage) add(r)
        val body = linkedMapOf<String, Any?>("id" to s.id, "kind" to "bench", "task" to m["task"], "seats" to s.seats, "start" to s.start, "end" to now,
            "ticks" to s.count, "copy" to s.copy, "chunks" to s.chunks, "scenery" to s.scenery, "info" to info) +
            ((m["names"] as? List<*>)?.let { n -> listOf("labels" to s.seats.zip(n.map { it.toString() }).toMap()) } ?: emptyList())
        writer.execute {
            try {
                s.out?.close()
                val frames = s.file!!
                if (s.count > 0) {
                    dir.mkdirs()
                    val f = File(if (stage) scenesDir else dir, "${s.id}.json.gz")
                    val tmp = File(f.parentFile, "${s.id}.json.gz.tmp")
                    // the body, its frames copied in a line at a time: never all of them in memory
                    GZIPOutputStream(tmp.outputStream()).bufferedWriter().use { w ->
                        w.write(JSONValue.toJSONString(publicBody(body, r)).removeSuffix("}"))
                        w.write(",\"frames\":[")
                        GZIPInputStream(frames.inputStream()).bufferedReader().useLines { ls -> ls.forEachIndexed { i, l -> if (i > 0) w.write(","); w.write(l) } }
                        w.write("]}")
                    }
                    java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
                    if (stage) pending[s.id] = Pending(f, r, now) else kept(s.id, now, f.length())
                }
                frames.delete()
            } catch (e: Exception) { e.printStackTrace() }
        }
        return mapOf("id" to s.id, "ticks" to s.count, "result" to r)
    }

    /** Waits until everything handed to the writer is on disk (tests, and the bench tool's answer). */
    internal fun flush() { writer.submit {}.get(10, TimeUnit.SECONDS) }

    // ---- the public routes ----

    private val asks = Guesses(240, Int.MAX_VALUE, 60_000L)
    private val bodies = Guesses(60, Int.MAX_VALUE, 60_000L)
    private val cache = ConcurrentHashMap<String, Pair<Long, Map<String, Any?>>>()

    private fun limited(ex: HttpExchange, g: Guesses): Boolean {
        val who = Access.address(ex)
        if (g.blocked(who)) { Http.json(ex, mapOf("error" to "too many requests: slow down"), 429); return true }
        g.wrong(who)
        return false
    }

    /** GET /api/league/replay?id= */
    fun serve(ex: HttpExchange) {
        if (ex.requestURI.path != "/api/league/replay") return Http.notFound(ex)
        if (limited(ex, bodies)) return
        ready()
        val id = Http.query(ex)["id"] ?: ""
        val f = file(id)?.takeIf { synchronized(lock) { id in have } } ?: return Http.json(ex, mapOf("error" to "no League replay of that id"), 404)
        if (synchronized(lock) { opened.add(id) }) writer.execute { try { openedFile.appendText("$id\n") } catch (_: Exception) {} }
        Http.jsonGz(ex, f.readBytes())
    }

    /** GET /api/league/replays */
    fun list(ex: HttpExchange) {
        if (ex.requestURI.path != "/api/league/replays") return Http.notFound(ex)
        if (limited(ex, asks)) return
        val q = Http.query(ex)
        Http.json(ex, view(q["view"] ?: "picks", q["name"]?.take(40), q["tournament"]?.take(120), format = q["format"]?.take(40)))
    }

    /** One item of a list, as the map's panel shows it: with the winner's hitpoints [left] and an upset's rating [gap]
     *  where the match has them (how close it was). */
    private fun item(r: Map<String, Any?>, why: String): Map<String, Any?> {
        val a = name(r["a"]); val b = name(r["b"]); val w = name(r["winner"])
        val arena = r["arena"]?.toString() ?: ""
        val title = when {
            r["source"] == "bench" -> "${taskName(arena)}: $a" + (if (b != null) " v $b" else "")
            w == null -> "$a and $b drew"
            else -> "$w beat ${if (w == a) b else a}"
        }
        return linkedMapOf("id" to r["id"], "title" to title, "why" to why, "icon" to icon(arena), "arena" to arena, "a" to a, "b" to b, "winner" to w,
            "at" to r["at"], "ticks" to r["ticks"]) + listOfNotNull(r["tournament"]?.let { "tournament" to it }, r["tournament_no"]?.let { "tournament_no" to it }, r["round"]?.let { "round" to it },
            r["score"]?.let { "score" to it }, r["seed"]?.let { "seed" to it }, r["bracket"]?.let { "bracket" to it }, r["tier"]?.let { "tier" to it }, r["left"]?.let { "left" to it },
            gap(r)?.takeIf { it > 0 }?.let { "gap" to Math.round(it) }).toMap()
    }

    /** Why a Bench run is listed: which of its seeds it is (a practice seed's by its number). */
    private fun benchWhy(r: Map<String, Any?>): String = r["which"]?.toString()?.let { if (it == "practice") "practice seed ${r["seed"] ?: ""}".trim() else it }.let { listOfNotNull(r["note"]?.toString(), it) }
        .joinToString(", ").ifEmpty { "run" }

    private fun taskName(t: String) = t.split('-').joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }

    /** How long a finished tournament's winner stays on Live now. */
    const val WON_MS = 5 * 60_000L

    /** The tournaments that ended within [WON_MS], newest first, each with its winner, its kit ("Tribrid kits") and the
     *  pot it paid out (none for the house's own). */
    @Suppress("UNCHECKED_CAST")
    private fun justWon(now: Long): List<Map<String, Any?>> = (Tournaments.view()["recent"] as? List<Map<String, Any?>>).orEmpty()
        .filter { t -> t["winner"] != null && now - ((t["ended"] as? Number)?.toLong() ?: 0L) < WON_MS }
        .map { t -> linkedMapOf("title" to "${name(t["winner"])} won the tournament", "why" to (t["format"] ?: t["about"]), "kit" to t["format"], "winner" to name(t["winner"]),
            "pot" to (t["paid"] as? Map<String, Number>)?.values?.sumOf { it.toLong() }?.takeIf { it > 0 },
            "arena" to t["ladder"], "icon" to icon(t["ladder"]?.toString() ?: ""), "tournament" to t["id"], "ended" to t["ended"]) }

    /** A tournament round's stage as said: "Final", "Semifinals", "Quarterfinals", "Round of 16" ([round] as tagged, of a
     *  bracket of [seats]). */
    internal fun stage(round: String?, seats: Int?): String {
        if (round == "final") return "Final"
        val r = round?.removePrefix("round ")?.toIntOrNull() ?: return round ?: ""
        val pairs = (seats ?: return "Round $r") shr r
        return when (pairs) { 1 -> "Final"; 2 -> "Semifinals"; 4 -> "Quarterfinals"; else -> "Round of ${pairs * 2}" }
    }

    /** The matches being fought now worth a look: a tournament's rounds, and the [n] top-rated pairs; each says its kit
     *  and stage ("Final", or "1v1" for an anytime match) and a tournament's its pot; and before them each tournament that
     *  just ended, its winner ([justWon]). */
    private fun liveNow(n: Int = 3): List<Map<String, Any?>> {
        if (!Ladder.on) return emptyList()
        return justWon(Tournaments.clock()) + try {
            Agents.onGame {
                val rated = Ladder.ratings()
                val ms = Ladder.now().map { m -> m to (rated[m.ladder].orEmpty().let { r -> minOf(r[m.a.entrant] ?: 1000.0, r[m.b.entrant] ?: 1000.0) }) }
                val tour = ms.filter { tags.containsKey(it.first.id) }
                (tour + ms.filter { it !in tour }.sortedByDescending { it.second }.take(n)).map { (m, top) ->
                    val p = Repository.getPlayerByName(m.a.character)
                    val tag = tags[m.id]
                    val t = tag?.let { Tournaments.find(it.id) }
                    val stage = tag?.let { stage(it.round, it.seats ?: (t?.get("size") as? Number)?.toInt()) } ?: "1v1"
                    linkedMapOf("title" to "${name(m.a.entrant)} v ${name(m.b.entrant)}", "why" to stage, "stage" to stage, "kit" to kitOf(t, m.ladder),
                        "pot" to (t?.get("pot") as? Number)?.toLong()?.takeIf { it > 0 },
                        "a" to m.a.character, "b" to m.b.character, "match" to m.id, "arena" to m.ladder, "icon" to icon(m.ladder), "rating" to Math.round(top), "fighting" to (m.fightAt != 0),
                        "tournament" to tag?.id, "round" to tag?.round, "x" to p?.location?.x, "y" to p?.location?.y, "z" to p?.location?.z)
                }
            }.get(2, TimeUnit.SECONDS)
        } catch (_: Exception) { emptyList() }
    }

    /** A tournament's heading: "Tournament #N · <10M" ([r] one of its matches), "Exhibition · <10M" for one with no number. */
    private fun tournamentTitle(r: Map<String, Any?>): String {
        val format = r["arena"]?.toString()?.let { a -> try { if (a == Ladder.KITS) "Kits" else Ladder.tab(a) } catch (_: ToolError) { a } }
        val no = (r["tournament_no"] as? Number)?.toInt()?.takeIf { it > 0 }
        return (no?.let { "Tournament #$it" } ?: "Exhibition") + (format?.let { " · $it" } ?: "")
    }

    /** A tournament's kit as its chip says it: "Tribrid kits", or an own-kit bracket's tab ("<10M"). */
    private fun kitOf(t: Map<String, Any?>?, arena: String?): String? = t?.get("format")?.toString()
        ?: arena?.let { a -> try { if (a == Ladder.KITS) "Kits" else Ladder.tab(a) } catch (_: ToolError) { a } }

    /** Round [r] of a bracket of [rounds] rounds, as its matches are tagged: "round 1", ..., "final". */
    private fun roundTag(r: Int, rounds: Int) = if (r == rounds) "final" else "round $r"

    /** Tournament [id]'s whole bracket: [t] Tournaments' view of it (running, or one of its last finished; null once it
     *  has left that: then [ms] alone, each placed by its slot, or in the order fought where it has none), [ms] its kept
     *  matches. `rounds`: the first round first, each every pair of seats in bracket order (`a` the upper), with its
     *  winner once decided, `walkover` for one decided without a fight, its replay's row where one was kept; `seats`,
     *  `kit`, the `pot` (what it paid out, or holds while it runs; none for the house's own), `live` while it runs, the
     *  winner, `second` (the final's loser) and `third` (both semifinals' losers), and `time_s`: how long its kept
     *  matches play, back to back at the world's tick (what Replay plays). Names are the entrants' ([name]). */
    @Suppress("UNCHECKED_CAST")
    internal fun bracket(id: String, t: Map<String, Any?>?, ms: List<Map<String, Any?>>): Map<String, Any?> {
        val arena = t?.get("ladder")?.toString() ?: ms.firstOrNull()?.get("arena")?.toString()
        fun roundOf(r: Map<String, Any?>) = r["round"]?.toString()
        val seats = (t?.get("size") as? Number)?.toInt() ?: ms.firstNotNullOfOrNull { (it["seats"] as? Number)?.toInt() }
            ?: (1 shl ((ms.mapNotNull { roundOf(it)?.removePrefix("round ")?.toIntOrNull() }.maxOrNull() ?: 0) + 1)).coerceAtLeast(2)
        val n = Integer.numberOfTrailingZeros(seats)
        val byId = ms.associateBy { id(it) }
        val rounds = ArrayList<List<Map<String, Any?>>>()
        fun row(r: Map<String, Any?>?, round: String, a: String?, b: String?) = (r?.let { item(it, round) } ?: emptyMap()) + linkedMapOf("a" to a, "b" to b)
        if (t != null) {
            val seeds = (t["seeds"] as? List<Map<String, Any?>?>).orEmpty()
            val log = (t["matches"] as? List<Map<String, Any?>>).orEmpty()
            var alive: List<Map<String, Any?>?> = Tournaments.order(seats).map { seeds.getOrNull(it - 1) }
            for (r in 1..n) {
                val tag = roundTag(r, n)
                val through = ArrayList<Map<String, Any?>?>()
                rounds += (0 until alive.size / 2).map { i ->
                    val x = alive[2 * i]; val y = alive[2 * i + 1]
                    val names = listOf(x?.get("name"), y?.get("name"))
                    val e = log.firstOrNull { (it["round"] as? Number)?.toInt() == r && (it["slot"] as? Number)?.toInt() == i }
                        ?: log.firstOrNull { (it["round"] as? Number)?.toInt() == r && it["slot"] == null && listOf(it["a"], it["b"]).sortedBy { s -> s?.toString() } == names.sortedBy { s -> s?.toString() } }
                    val w = e?.let { if (it["through"] == null) null else if (it["through"] == x?.get("name")) x else y }
                    through += w
                    val ex = x?.get("entrant")?.toString(); val ey = y?.get("entrant")?.toString()
                    val rec = (e?.get("replay")?.toString()?.let { byId[it] })
                        ?: ms.firstOrNull { roundOf(it) == tag && setOf(it["a"], it["b"]) == setOf(ex, ey) }
                    val how = e?.get("how")?.toString() ?: ""
                    row(rec, tag, name(ex), name(ey)) + linkedMapOf("winner" to w?.let { name(it["entrant"]) }, "decided" to (e != null),
                        "walkover" to (how.startsWith("a walkover") || how.startsWith("neither")))
                }
                alive = through
            }
        } else for (r in 1..n) {
            val tag = roundTag(r, n)
            val slots = arrayOfNulls<Map<String, Any?>>(seats shr r)
            val mine = ms.filter { roundOf(it) == tag }.sortedBy { at(it) }
            for (m in mine) ((m["slot"] as? Number)?.toInt()?.takeIf { it in slots.indices && slots[it] == null } ?: slots.indexOfFirst { it == null }.takeIf { it >= 0 })?.let { slots[it] = m }
            rounds += slots.map { m -> row(m, tag, name(m?.get("a")), name(m?.get("b"))) + linkedMapOf("winner" to name(m?.get("winner")), "decided" to (m != null), "walkover" to false) }
        }
        fun loser(m: Map<String, Any?>?) = m?.takeIf { it["decided"] == true && it["winner"] != null }?.let { if (it["winner"] == it["a"]) it["b"] else it["a"] }
        val final = rounds.lastOrNull()?.firstOrNull()
        val paid = (t?.get("paid") as? Map<String, Number>)?.values?.sumOf { it.toLong() }
        val pot = (if (t?.get("state") == "done") paid else (t?.get("pot") as? Number)?.toLong())?.takeIf { it > 0 }
        val first = ms.firstOrNull()
        return linkedMapOf("id" to id, "no" to ((t?.get("no") ?: first?.get("tournament_no")) as? Number)?.toInt()?.takeIf { it > 0 },
            "title" to first?.let { tournamentTitle(it) }, "arena" to arena, "kit" to kitOf(t, arena), "seats" to seats, "pot" to pot, "live" to (t?.get("state") == "running"),
            "winner" to final?.takeIf { it["decided"] == true }?.get("winner"), "second" to loser(final),
            "third" to rounds.getOrNull(n - 2)?.mapNotNull { loser(it) }.orEmpty(),
            "time_s" to ms.sumOf { (it["ticks"] as? Number)?.toLong() ?: 0L } * core.ServerConstants.TICK_MS / 1000,
            "at" to (ms.maxOfOrNull { at(it) } ?: (t?.get("starts_at") as? Number)?.toLong() ?: 0L), "matches" to ms.size, "rounds" to rounds)
    }

    /** Tournament [id] as Tournaments still holds it (a world with the Ladder on), else null. */
    private fun held(id: String): Map<String, Any?>? = if (Ladder.on) try { Tournaments.find(id) } catch (_: Exception) { null } else null

    /** The tournaments running now on [format] (or every format), as Tournaments holds them. */
    @Suppress("UNCHECKED_CAST")
    private fun running(format: String?): List<Map<String, Any?>> = if (!Ladder.on) emptyList() else
        (Tournaments.view()["running"] as? List<Map<String, Any?>>).orEmpty().filter { format == null || it["ladder"] == format }

    /** The Replays tab's lists ([GET /api/league/replays]). */
    fun view(view: String, name: String?, tournament: String?, now: Long = System.currentTimeMillis(), format: String? = null): Map<String, Any?> {
        val key = "$view|$name|$tournament|$format"
        cache[key]?.let { (at, body) -> if (now - at < 5_000L) return body }
        ready()
        val rs = synchronized(lock) { results.filter { id(it) in have } }
        val out = linkedMapOf<String, Any?>("live" to liveNow())
        when (view) {
            "picks" -> out["items"] = picks(rs, now).map { item(it.r, it.why) }
            "ladder", "brackets" -> {
                val mine = rs.filter { it["source"] != "bench" && (format == null || it["arena"] == format) }
                // each tournament a row (the one running first): its seats, kit, winner, second and thirds, and how long it plays;
                // one neither running nor won (a world stopped in it, its number then taken again) has no row
                val tour = mine.filter { it["tournament"] != null }.groupBy { it["tournament"].toString() }
                val on = running(format).associateBy { it["id"].toString() }
                out["tournaments"] = (tour.keys + on.keys).map { t -> bracket(t, on[t] ?: held(t), tour[t].orEmpty()) - "rounds" }
                    .filter { it["live"] == true || it["winner"] != null }
                    .sortedWith(compareBy({ it["live"] != true }, { -(it["at"] as Long) })).take(20)
                out["items"] = mine.filter { it["source"] == "ladder" }.sortedByDescending { at(it) }.take(50).map { item(it, "1v1") }
                if (tournament != null) {
                    val ms = rs.filter { it["tournament"] == tournament }
                    val t = held(tournament)
                    if (ms.isNotEmpty() || t != null) out["bracket"] = bracket(tournament, t, ms)
                }
            }
            "bench" -> out["items"] = rs.filter { it["source"] == "bench" }.groupBy { listOf(it["arena"], it["a"], it["which"], it["note"]) }.values
                .map { g -> g.maxByOrNull { at(it) }!! }.sortedWith(compareBy({ BENCH.indexOf(it["arena"]) }, { it["a"] == "baseline" }, { it["a"].toString() })) // a task's link opens its first
                .map { item(it, benchWhy(it)) }
            "bot" -> {
                val k = name?.trim()?.lowercase() ?: return out + ("error" to "name: a bot's name")
                val all = synchronized(lock) { results.toList() }
                val key = all.asReversed().flatMap { listOf(it["a"], it["b"]) }.map { it?.toString() }.firstOrNull { bot(it) == k || name(it)?.lowercase() == k }?.let { bot(it) } ?: k
                out["items"] = botPicks(key, rs).map { item(it.r, it.why) }
                out["bot"] = botView(key, all, rs)
            }
            else -> return mapOf("error" to "view: picks, ladder, bench or bot")
        }
        if (cache.size > 200) cache.clear()
        cache[key] = now to out
        return out
    }

    /** A bot's panel: its latest version's rating on its latest ladder, its wins and losses, its picks and Bench runs, and
     *  the bots rated nearest it there. */
    private fun botView(key: String, all: List<Map<String, Any?>>, rs: List<Map<String, Any?>>): Map<String, Any?> {
        val mine = all.filter { it["source"] != "bench" && (bot(it["a"]?.toString()) == key || bot(it["b"]?.toString()) == key) }
        val last = mine.maxByOrNull { at(it) }
        val ladder = last?.get("arena")?.toString()
        val version = last?.let { r -> listOf(r["a"], r["b"]).map { it.toString() }.first { bot(it) == key } }
        val ratings = ladder?.let { Ladder.ratings()[it] }.orEmpty()
        val wins = mine.count { won(it, key) }; val losses = mine.count { it["winner"] != null && !won(it, key) }
        fun wl(k: String) = all.filter { it["source"] != "bench" && (bot(it["a"]?.toString()) == k || bot(it["b"]?.toString()) == k) }.let { xs -> "${xs.count { won(it, k) }}-${xs.count { it["winner"] != null && !won(it, k) }}" }
        val me = version?.let { ratings[it] }
        val near = if (me == null) emptyList() else ratings.filterKeys { bot(it) != key }.entries.sortedBy { Math.abs(it.value - me) }.take(4).sortedByDescending { it.value }
            .map { (v, r) -> linkedMapOf("name" to name(v), "rating" to Math.round(r), "wl" to wl(bot(v)!!)) }
        return linkedMapOf("name" to (version?.let { name(it) } ?: key), "ladder" to ladder, "rating" to me?.let { Math.round(it) }, "wl" to "$wins-$losses",
            "picks" to botPicks(key, rs).map { item(it.r, it.why) },
            "bench" to rs.filter { it["source"] == "bench" && bot(it["a"]?.toString()) == key }.sortedByDescending { at(it) }.map { item(it, benchWhy(it)) },
            "near" to near)
    }

    // ---- the Bench's confirmation runs: the operator's tool ----

    private fun s(d: String) = mapOf("type" to "string", "description" to d)

    val tools: List<Tool> = listOf(
        Tool("league_bench", "Fixture worlds only (the dev world): records a Bench confirmation run as a League replay. start: `players` (the run's seats, " +
            "env_reset's characters), `task` (a Bench task: ${BENCH.joinToString()}), `bot` (its name on the board), `opponent` (the panel bot it meets, for a match or a round), " +
            "`seed` (the seed's index in its seeds), `which` (median or best of the private seeds, or practice: a public practice seed), `model` (who wrote the bot, as declared), `scripted` (true for a " +
            "hand-written bot), `note` (what sets this run apart from the bot's others on the task, as duel-byok's brackets and what each side's kit is worth: listed with it, and each note's latest run is kept), `bracket` and `tier` (a bracket task's: its budget as the list shows it, \"<10M\" or \"Max\", and its place among the task's brackets from 0, the scarcest), `names` (each seat's name in the replay: its side's bot) -> the recording's id; from then every tick keeps every player within $RADIUS tiles of a seat, every NPC there, the projectiles and each seat's kit, until $FALL ticks after every seat is dead or the opponent (an NPC's name) is killed. " +
            "finish: `id`, with `winner` (the bot's name, the opponent's, or none), `score` and `info` (each seat's last step's info): the scene keeps $FALL ticks more, then -> its result, which " +
            "/api/league/replays?view=bench lists. With stage, finish returns gzip data in base64 for verification. Accept or discard its id. The run's bot is code (rs_rl.confirm): no model plays it.",
            mapOf("start" to mapOf("type" to "boolean"), "tape" to mapOf("type" to "boolean"), "discard" to s("an unfinished or staged recording's id"),
                "stage" to mapOf("type" to "boolean"), "accept" to s("a verified recording's id"),
                "expected_frames" to mapOf("type" to "integer"), "finish" to s("a recording's id"), "players" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                "task" to s("a Bench task"), "bot" to s("the bot's name"), "opponent" to s("the panel bot it meets"), "seed" to mapOf("type" to "integer"),
                "which" to s("median, best or practice"), "model" to s("who wrote the bot"), "note" to s("what sets this run apart, at most 80 characters"),
                "bracket" to s("its budget as the list shows it, at most 12 characters"), "tier" to mapOf("type" to "integer"), "scripted" to mapOf("type" to "boolean"),
                "names" to mapOf("type" to "array", "items" to mapOf("type" to "string")),
                "winner" to s("the winner's name"), "score" to mapOf("type" to "number"), "info" to mapOf("type" to "array")), emptyList()) { args ->
            platform.agent.Fixtures.check()
            args["discard"]?.toString()?.let { id ->
                Agents.onGame { discard(id) }.get(10, TimeUnit.SECONDS)
                return@Tool mapOf("discarded" to id)
            }
            args["accept"]?.toString()?.let { id ->
                writer.submit { accept(id) }.get(10, TimeUnit.SECONDS)
                flush()
                return@Tool mapOf("accepted" to id)
            }
            args["finish"]?.toString()?.let { id ->
                val stage = args["stage"] == true
                val expected = (args["expected_frames"] as? Number)?.toInt()
                if (expected != null) Agents.onGame {
                    val scene = scenes[id] ?: throw ToolError("no recording $id")
                    if (scene.gap || scene.count != expected || scene.lastFrame != expected - 1) {
                        discard(id)
                        throw ToolError("incomplete recording: ${scene.count} frames of $expected")
                    }
                }.get(10, TimeUnit.SECONDS)
                // a run ends on the tick it sees its end (a death decided by the swing that rolls it): the fall after is kept
                val left = Agents.onGame { closing(id) }.get(10, TimeUnit.SECONDS) ?: 0
                if (platform.rl.Lockstep.on) platform.rl.Lockstep.step(left) else Thread.sleep((left + 1) * core.ServerConstants.TICK_MS)
                val out = Agents.onGame { finish(id, args["winner"]?.toString()?.takeIf { it.isNotBlank() }, (args["score"] as? Number)?.toDouble(), args["info"], stage) }.get(10, TimeUnit.SECONDS)
                flush()
                if (stage) {
                    val file = pending[id]?.file ?: throw ToolError("failed to stage recording $id")
                    return@Tool out + ("gzip" to java.util.Base64.getEncoder().encodeToString(file.readBytes()))
                }
                return@Tool out
            }
            if (args["start"] != true) throw ToolError("start: true with players, task and bot; or finish: a recording's id")
            val players = (args["players"] as? List<*>)?.map { it.toString() }?.takeIf { it.isNotEmpty() } ?: throw ToolError("players: the run's seats")
            val task = args["task"]?.toString()?.takeIf { it in BENCH } ?: throw ToolError("task: one of ${BENCH.joinToString()}")
            val bot = args["bot"]?.toString()?.trim()?.lowercase()?.takeIf { it.matches(Regex("[a-z0-9][a-z0-9 ._@-]{0,39}")) } ?: throw ToolError("bot: its name, 1-40 letters, digits, spaces, . @ - _")
            val names = (args["names"] as? List<*>)?.map { it.toString().trim().lowercase() }?.also { n ->
                if (n.size != players.size || n.any { !it.matches(Regex("[a-z0-9][a-z0-9 ._@-]{0,39}")) }) throw ToolError("names: one a player, each 1-40 letters, digits, spaces, . @ - _")
            }
            val which = args["which"]?.toString()?.also { if (it !in WHICH) throw ToolError("which: ${WHICH.joinToString()}") }
            val meta = linkedMapOf<String, Any?>("task" to task, "tape" to (args["tape"] == true), "bot" to bot, "opponent" to args["opponent"]?.toString()?.trim()?.lowercase()?.take(40), "seed" to (args["seed"] as? Number)?.toInt(),
                "which" to which, "model" to args["model"]?.toString()?.take(80), "scripted" to (args["scripted"] == true), "driver" to "bot", "names" to names, "note" to args["note"]?.toString()?.trim()?.take(80)?.ifEmpty { null },
                "bracket" to args["bracket"]?.toString()?.trim()?.take(12)?.ifEmpty { null }, "tier" to (args["tier"] as? Number)?.toInt()?.takeIf { it in 0..9 })
            mapOf("id" to record(players, meta).id)
        },
    )
}
