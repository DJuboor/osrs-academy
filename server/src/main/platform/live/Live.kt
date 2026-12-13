package platform.live

import com.sun.net.httpserver.HttpExchange
import core.api.StartupListener
import core.api.TickListener
import core.game.world.GameWorld
import core.game.world.repository.Repository
import platform.agent.Agents
import platform.agent.Copilot
import platform.agent.Mcp
import org.json.simple.JSONValue
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The /live page on the agent layer's HTTP server (same origin as the MCP, port 7790 + world id): the page
 * (the orb's web/), the renderer's build (renderer/build), the server's own cache in the layout the
 * renderer reads (/caches/), the exported sprites (/sprite/), and the data contract: /api/live (the roster),
 * /api/live/stream (the roster every 2 s and every rail line), /api/live/feed (a tick of positions and what each
 * tick showed), /api/hiscores/table (the website's rankings: [Hiscores]), /api/signup (the website's, with its own
 * token: [Signup]), /api/map/players|player (the website's live map, five minutes behind: [LiveMap]), /api/player/panel|bank, /api/chat (the rail's history), /api/playerpositions, /api/world (and /metrics:
 * the tick count and age, tick times, the game thread's queue, heap and planner, read off the game thread: [Health]), and
 * POST /api/live/agent for an agent's own lines and objective (the Agents daemon). Every row about a character says
 * who plays it ([Actor]: `actor`, or `actors` where there are several). Engine state is read on the game
 * thread through Agents.onGame. Each route is public, a player's own or the operator's ([Access]); a route registered
 * with [route] is the operator's, one with [open] is public or checks for itself.
 */
object Live {
    private const val CACHE = "rs2-530_2009scape"
    private val QUERY = listOf("q", "category", "sort", "order", "min", "max", "limit", "offset")
    /** The orb (the research half's: research/orb, published as academy-orb): the server runs in server/, and the image has
     *  the orb at ../orb when it was built with one (deploy/docker/Dockerfile's ORB_IMAGE), the repo at ../research/orb. With
     *  none, /live and its files are 404s. */
    internal var orb = listOf(File("../orb"), File("../research/orb")).firstOrNull { File(it, "web/index.html").isFile } ?: File("../orb")
    private val web get() = File(orb, "web")
    private val renderer get() = File(orb, "renderer/build")
    private val cacheDir = File("data/cache")
    private val sprites = File("data/academy/sprites")

    /** A player's name as the agents and the page key it: lower case, underscores for spaces. */
    /** A player's name as the world keys it (the account's username): trimmed, lower case, spaces as underscores. */
    fun key(name: String) = name.trim().lowercase().replace(' ', '_')
    fun key(p: core.game.node.entity.player.Player) = key(p.username)

    /** Each agent's objective as the daemon last posted it, kept in data/logs/live/objectives.json so a world restart
     *  does not blank the tiles until the daemon posts again. */
    private val objectivesFile = File("data/logs/live/objectives.json")
    val objectives = ConcurrentHashMap<String, String>().also { m ->
        try { if (objectivesFile.isFile) (JSONValue.parse(objectivesFile.readText()) as? Map<*, *>)?.forEach { (k, v) -> if (k != null && v != null) m[k.toString()] = v.toString() } } catch (_: Exception) {}
    }
    /** Each agent's next steps as its daemon last posted them (each with its measured progress), in memory: the daemon
     *  posts them again when they change and after each login. */
    val plans = ConcurrentHashMap<String, List<String>>()
    /** Each resident's account scorecard as its daemon last posted it ({score, gear, wealth, alts, ge, deaths}: whole
     *  numbers out of 100, a part not measured null), kept in data/logs/live/scores.json like the objectives. */
    private val scoresFile = File("data/logs/live/scores.json")
    private val SCORE_PARTS = listOf("score", "gear", "wealth", "alts", "ge", "deaths")
    val scores = ConcurrentHashMap<String, Map<String, Int?>>().also { m ->
        try { if (scoresFile.isFile) (JSONValue.parse(scoresFile.readText()) as? Map<*, *>)?.forEach { (k, v) -> if (k != null && v is Map<*, *>) m[k.toString()] = score(v) } } catch (_: Exception) {}
    }
    /** A posted scorecard reduced to its known parts, each a whole number in 0..100 or null. */
    fun score(raw: Map<*, *>): Map<String, Int?> = SCORE_PARTS.associateWith { k -> (raw[k] as? Number)?.toInt()?.coerceIn(0, 100) }
    private val lines = ConcurrentHashMap<String, ArrayDeque<Map<String, Any?>>>()
    private val since = ConcurrentHashMap<String, Long>()
    private val idleSince = ConcurrentHashMap<String, Long>()
    private val fighting = ConcurrentHashMap<String, String>()
    private val streams = CopyOnWriteArrayList<Http.Stream>()
    private val timer = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "live-roster").apply { isDaemon = true } }
    @Volatile private var roster: List<Map<String, Any?>> = emptyList()

    fun agentLines(name: String): List<Map<String, Any?>> = lines[name]?.let { synchronized(it) { it.toList() } } ?: emptyList()

    private val keys: String by lazy {
        try {
            val x = JSONValue.parse(File("data/configs/xteas.json").readText()) as Map<*, *>
            val out = (x["xteas"] as List<*>).associate { e -> e as Map<*, *>
                (e["regionId"].toString().toInt().toString()) to e["keys"].toString().split(",").map { it.trim().toLong() }
            }
            JSONValue.toJSONString(out)
        } catch (e: Exception) { "{}" }
    }

    /**
     * A route on the layer's server, the operator's unless [public] (platform.live.Access: only a world its config
     * runs open answers anyone on every route); a failure answers 500 with its message (the JDK server would drop it silently).
     */
    private fun route(path: String, public: Boolean = false, handler: (HttpExchange) -> Unit) = Mcp.context(path) { ex ->
        try { if (public || Access.requireOperator(ex)) handler(ex) } catch (e: Throwable) {
            e.printStackTrace()
            // the trace is in the log above, never in the answer
            try { Http.json(ex, mapOf("error" to "internal error"), 500) } catch (_: Exception) { ex.close() }
        }
    }

    /** A public route: the page's own files and data that says nothing of one player (or checks who asks itself). */
    private fun open(path: String, handler: (HttpExchange) -> Unit) = route(path, true, handler)

    private val clientLog = java.io.File("data/logs/live/client.jsonl")

    private val searches = java.util.concurrent.Semaphore(2)

    /** The map's place search as it is run: 64 characters and 8 words at most. Uncapped, a query of hundreds of KB of
     *  words cost words x fields x pages over the whole store, and a few of them pinned every core. */
    fun placeQuery(q: String): String = q.take(64).trim().split(Regex("\\s+")).take(8).joinToString(" ")

    fun register() {
        open("/live") { ex -> page(ex) }
        // the orb opens on the page; any other unknown path is still a 404
        open("/") { ex -> if (ex.requestURI.path == "/") Http.file(ex, web, "index.html") else Http.notFound(ex) }
        open("/caches/") { ex -> caches(ex) }
        // the renderer's sprite export (research/orb/renderer/src/academy/Export.ts, opened at /live/export) posts each file here
        route("/academy/sprites") { ex -> spriteExport(ex) }
        route("/lab/sprites") { ex -> spriteExport(ex) } // its old path
        // whether this world asks for the operator token and whether the asker has it: the page asks for the token once
        open("/api/access") { ex -> Http.json(ex, mapOf("enforced" to Access.enforced, "operator" to Access.operator(ex))) }
        // the map's images are versioned by their index (?v=), so they keep for a year; the index itself is always asked again
        open("/sprite/") { ex ->
            val path = ex.requestURI.path.removePrefix("/sprite/")
            Http.file(ex, sprites, path, if (path == "map/index.json") "no-cache" else if (path.startsWith("map/")) "max-age=31536000, immutable" else "max-age=3600")
        }
        route("/api/live") { ex -> api(ex) }
        // the website's live map, five minutes behind: everyone's place and look, and one character's panels (LiveMap)
        open("/api/map/") { ex ->
            when (ex.requestURI.path) {
                "/api/map/players" -> Http.query(ex).let { q ->
                    val box = q["box"]?.split(',')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 4 }
                    val area = box?.let { (x0, y0, x1, y1) -> LiveMap.Area(x0, y0, x1, y1, q["follow"]?.take(12)?.let { Live.key(it) }) }
                    Http.jsonText(ex, LiveMap.players(area, q["after"]?.toLongOrNull() ?: 0, q["since"]?.toLongOrNull() ?: 0, roster = area == null || q["roster"] != null))
                }
                "/api/map/player" -> LiveMap.player(Http.query(ex)["name"]?.take(12) ?: "")?.let { Http.json(ex, it) } ?: Http.json(ex, mapOf("error" to "not on the map"), 404)
                else -> Http.notFound(ex)
            }
        }
        open("/api/player/") { ex -> player(ex) } // the player's own, or the operator's (checked there)
        open("/api/bugreport") { ex -> Access.upload(ex) { BugReports.handle(ex) } } // the player's own client files one (checked there)
        route("/api/chat") { ex -> chat(ex) }
        route("/api/playerpositions") { ex -> Http.json(ex, game { Repository.players.filterNotNull().filter { it.isActive }.map { mapOf("name" to key(it), "actor" to Actor.of(it), "x" to it.location.x, "z" to it.location.y, "level" to it.location.z) } }) }
        route("/api/positions") { ex ->
            val from = Http.query(ex)["since"]?.toLongOrNull() ?: (System.currentTimeMillis() - 60 * 60 * 1000L)
            Http.json(ex, mapOf("now" to System.currentTimeMillis(), "tracks" to Positions.since(from), "events" to Lines.since(0).filter { it["x"] != null && (it["at"] as Long) > from }))
        }
        // the map's place search: knowledge-store pages with a place, best match first, each with its first places
        open("/api/places") { ex ->
            val q = placeQuery(Http.query(ex)["q"] ?: "")
            // a search reads every page of the store: two at once, so a flood of them can't take every core from the tick
            if (!searches.tryAcquire()) return@open Http.json(ex, mapOf("error" to "busy: try again in a moment"), 503)
            val hits = try { platform.agent.Knowledge.rank(q).filter { it.where.isNotEmpty() }.take(10) } catch (e: Exception) { emptyList() } finally { searches.release() }
            Http.json(ex, hits.map { p -> mapOf("name" to p.name, "kind" to p.kind, "slug" to p.slug,
                "where" to p.where.take(5).map { w -> mapOf("x" to w["x"], "y" to w["y"], "z" to (w["z"] ?: 0), "near" to w["near"]) }) })
        }
        // every wearable item's slot, bonuses, speed and weight, for the client's Item Stats tooltips (content.interfaces.EquipStats)
        open("/api/item-stats") { ex -> Http.json(ex, content.interfaces.EquipStats.itemStats()) }
        // the Grand Exchange's guide prices by item id ({"<id>": guide}), for the client's RuneLite plugins (ground items,
        // loot tracker); with ?ids=379,385, ?name=lobster or ?full=1, this world's prices in full; with ?q=, category=, sort=,
        // order=, min=, max=, limit=, offset= the query, and /api/prices/categories the categories (platform.market.Prices)
        open("/api/prices") { ex ->
            val q = Http.query(ex)
            if (ex.requestURI.path == "/api/prices/categories") return@open Http.json(ex, platform.market.Prices.categoryCounts())
            Http.json(ex, when {
                q["ids"] != null -> platform.market.Prices.of(q["ids"]!!.split(",").mapNotNull { it.trim().toIntOrNull() })
                q["name"] != null -> platform.market.Prices.search(q["name"]!!)
                q["full"] != null -> platform.market.Prices.all()
                QUERY.any { it in q } -> {
                    val sort = q["sort"] ?: "guide"
                    if (sort !in platform.market.Prices.SORTS) return@open Http.json(ex, mapOf("error" to "sort is one of ${platform.market.Prices.SORTS.joinToString()}"), 400)
                    platform.market.Prices.query(q["q"], Http.all(ex, "category"), sort, q["order"] != "asc", q["min"]?.toLongOrNull(), q["max"]?.toLongOrNull(),
                        q["limit"]?.toIntOrNull() ?: 50, q["offset"]?.toIntOrNull() ?: 0)
                }
                else -> core.game.ge.PriceIndex.allValues().mapKeys { it.key.toString() }
            })
        }
        route("/api/characters") { ex -> Http.json(ex, Academy.characters(Academy.everyone { game(it) }, roster)) }
        open("/api/hiscores/") { ex ->
            val q = Http.query(ex)
            when (ex.requestURI.path) {
                // anyone gets the levels and records; banks, best-owned gear and positions are the operator's
                "/api/hiscores/grid" -> Http.json(ex, Academy.gridOf(Academy.everyone { game(it) }, Access.operator(ex)))
                "/api/hiscores/history" -> Http.json(ex, Academy.history(q["name"] ?: "", (q["days"]?.toIntOrNull() ?: 7).coerceIn(1, 31))) // a day is a file read: anyone may ask, so a month at most
                // the website's: one page of one ranking, from the table built every few minutes (platform.live.Hiscores)
                "/api/hiscores/table" -> {
                    val skill = Hiscores.skill(q["skill"]) ?: return@open Http.json(ex, mapOf("error" to "skill is Overall or one of ${Academy.SKILLS.joinToString()}"), 400)
                    val who = (q["who"] ?: Hiscores.EVERYONE).takeIf { it in Hiscores.WHO } ?: return@open Http.json(ex, mapOf("error" to "who is one of ${Hiscores.WHO.joinToString()}"), 400)
                    Http.json(ex, Hiscores.view(Hiscores.table, skill, who, q["page"]?.toIntOrNull() ?: 1, q["size"]?.toIntOrNull() ?: 25, q["name"]))
                }
                // a character's own page: its skills, wealth and top slots, kill counts, collection log, speedruns (platform.live.Profiles)
                "/api/hiscores/player" -> {
                    val name = key(q["name"] ?: "").takeIf { it.isNotEmpty() && it.length <= 12 } ?: return@open Http.json(ex, mapOf("error" to "name?"), 400)
                    if (Hiscores.table.rows.none { it.name == name }) return@open Http.json(ex, mapOf("error" to "not ranked"), 404)
                    val details = try { Profiles.details(name, { game(it) }) } catch (e: Exception) { null }
                    Http.json(ex, Profiles.view(Hiscores.table, name, details, Profiles.speedruns(name)) ?: mapOf("error" to "not ranked"))
                }
                else -> Http.notFound(ex)
            }
        }
        open("/api/ladder") { ex -> Http.json(ex, Ladder.view()) } // the Ladder's tables (the website's /ladder)
        open("/api/league/replays") { ex -> LeagueReplays.list(ex) } // the League's replays, picked by rule (the website's map, Replays)
        open("/api/league/replay") { ex -> LeagueReplays.serve(ex) } // one kept League replay; anything else 404
        route("/api/fights/ratings") { ex -> Http.query(ex).let { q -> Http.json(ex, Ratings.view(q["task"], q["anchor"])) } }
        route("/api/fights/replay") { ex -> Replays.serve(ex, Http.query(ex)["id"]) }
        route("/api/fights") { ex -> Http.query(ex).let { q -> Http.json(ex, Fights.view(q["days"]?.toIntOrNull() ?: 7, q["lite"] != null)) } }
        route("/api/arena/") { ex -> Arena.handle(ex) } // the RL duel runs (platform.live.Arena)
        // how the page runs in a browser that has it open (web/telemetry.js), a line every 10 s, for finding what is slow
        // there: data/logs/live/client.jsonl, at most 20 MB (then the last 20 MB as client.1.jsonl)
        route("/api/client-log") { ex ->
            if (ex.requestMethod != "POST") return@route Http.notFound(ex)
            val line = String(ex.requestBody.readNBytes(64 shl 10)).replace('\n', ' ')
            synchronized(clientLog) {
                clientLog.parentFile.mkdirs()
                if (clientLog.length() > (20L shl 20)) clientLog.renameTo(java.io.File(clientLog.parentFile, "client.1.jsonl"))
                clientLog.appendText(line + "\n")
            }
            ex.sendResponseHeaders(204, -1); ex.close()
        }
        route("/api/moments") { ex ->
            if (ex.requestMethod == "POST") {
                val b = Http.body(ex)
                val id = b["id"]?.toString() ?: return@route Http.json(ex, mapOf("error" to "id?"), 400)
                when (ex.requestURI.path) {
                    "/api/moments/rate" -> Moments.rate(id, (b["score"] as? Number)?.toDouble() ?: 0.0, b["why"]?.toString(), b["by"]?.toString() ?: "owner")
                    "/api/moments/heart" -> Moments.heart(id)
                    "/api/moments/hide" -> Moments.hide(id)
                    else -> return@route Http.notFound(ex)
                }
                Http.json(ex, mapOf("ok" to true))
            } else Http.json(ex, Moments.view(Http.query(ex)["days"]?.toIntOrNull() ?: 7))
        }
        open("/api/world/preset") { ex -> WorldPreset.handle(ex) }
        open("/api/world/staff") { ex -> WorldPreset.staff(ex) }
        route("/api/moderation") { ex -> Moderation.handle(ex) } // the operator's: mutes, bans, rights, the log (`just mod`)
        route("/api/owner/rename") { ex -> platform.accounts.Rename.handle(ex) } // the operator's: a character's new name (`just owner rename`)
        // the shipped client jar and its build, for friends' clients that keep themselves current (platform.live.ClientJar)
        open("/api/client/") { ex -> ClientJar.handle(ex) }
        // time to 99 and to max per account, with the preset (platform.scaling.Telemetry): one JSON object a line
        route("/api/milestones") { ex -> Http.file(ex, platform.scaling.Telemetry.file.parentFile, platform.scaling.Telemetry.file.name) }
        open("/api/world") { ex -> Http.json(ex, mapOf("world" to GameWorld.settings?.worldId, "tickMs" to core.ServerConstants.TICK_MS, "players" to Repository.players.count { it != null && it.isActive }, "people" to Update.realPlayers(), "updating" to core.game.system.SystemManager.isUpdating(), "actors" to Actor.counts(), "fightsLive" to Fights.liveCount()) + TickTimes.view() + platform.market.CoinFlow.view() + Health.metrics()) }
        // the same numbers for a Prometheus scrape (the host already runs a node exporter)
        open("/metrics") { ex ->
            val bytes = Health.prometheus().toByteArray()
            ex.responseHeaders.set("Content-Type", "text/plain; version=0.0.4")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        timer.scheduleAtFixedRate({ refreshRoster() }, 2, 2, TimeUnit.SECONDS)
        Signup.register()
        Hiscores.start { game { Repository.players.filterNotNull().filter { it.isActive }.map { Academy.live(it) } } }
    }

    private fun <T> game(block: () -> T): T = Agents.onGame(block).get(5, TimeUnit.SECONDS)

    private fun page(ex: HttpExchange) {
        val p = ex.requestURI.path
        when {
            p == "/live" || p == "/live/" || p == "/live/index.html" -> Http.file(ex, web, "index.html")
            p.startsWith("/live/renderer/") -> Http.file(ex, renderer, p.removePrefix("/live/renderer/"), if (p.contains("/static/")) "max-age=86400" else "no-cache")
            // the export page is the renderer's own bundle, which picks Export.ts by this path
            p == "/live/export" -> Http.file(ex, renderer, "index.html")
            else -> Http.file(ex, web, p.removePrefix("/live/"))
        }
    }

    /** What the sprite export may write: item/, ui/ and map/ files the /sprite/ route serves. */
    private val EXPORT_PATH = Regex("""^(item|ui|map)/[A-Za-z0-9_./-]+\.(png|webp|json)$""")

    /**
     * POST /academy/sprites?path=item/995.png: one file of the renderer's export, written under data/academy/sprites (the operator's,
     * on a fixtures world only: a test world regenerates the sprites, and the repo's copy is taken from there).
     */
    private fun spriteExport(ex: HttpExchange) {
        if (ex.requestMethod != "POST") return Http.json(ex, mapOf("error" to "POST a file"), 405)
        if (!platform.agent.Fixtures.enabled) return Http.json(ex, mapOf("error" to "the sprite export runs on a fixtures world"), 403)
        val rel = Http.query(ex)["path"] ?: ""
        val target = File(sprites, rel).canonicalFile
        if (!EXPORT_PATH.matches(rel) || ".." in rel || !target.toPath().startsWith(sprites.canonicalFile.toPath()))
            return Http.json(ex, mapOf("error" to "not an export path: $rel"), 400)
        val bytes = ex.requestBody.readNBytes(64 shl 20)
        target.parentFile.mkdirs()
        target.writeBytes(bytes)
        Http.json(ex, mapOf("path" to rel, "bytes" to bytes.size))
    }

    private fun caches(ex: HttpExchange) {
        val p = ex.requestURI.path
        when {
            p == "/caches/caches.json" -> Http.json(ex, listOf(mapOf("name" to CACHE, "game" to "runescape", "environment" to "live", "revision" to 530,
                "timestamp" to "2009-02-01T00:00:00.000Z", "size" to File(cacheDir, "main_file_cache.dat2").length())))
            p == "/caches/$CACHE/keys.json" -> {
                val bytes = keys.toByteArray()
                Http.isolate(ex)
                ex.responseHeaders.set("Content-Type", "application/json")
                ex.responseHeaders.set("Cache-Control", "max-age=86400")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.use { it.write(bytes) }
            }
            p.startsWith("/caches/$CACHE/") -> Http.file(ex, cacheDir, File(p).name, "max-age=86400")
            else -> Http.notFound(ex)
        }
    }

    private fun api(ex: HttpExchange) {
        when (ex.requestURI.path) {
            "/api/live" -> Http.json(ex, roster)
            "/api/live/stream" -> {
                val s = Http.Stream(ex)
                streams.add(s)
                Lines.subscribe(s)
                s.send("bots", JSONValue.toJSONString(roster))
            }
            "/api/live/feed" -> Feed.subscribe(Http.Stream(ex))
            "/api/live/agent" -> agent(ex)
            else -> Http.notFound(ex)
        }
    }

    /** POST {name, line?, kind? (agent|copilot), objective?, plan?, score?}: an agent's own line on the rail and over its
     *  view, its objective, its next steps, and a resident's account scorecard. */
    private fun agent(ex: HttpExchange) {
        if (ex.requestMethod != "POST") return Http.json(ex, mapOf("error" to "POST {name, line?, objective?}"), 405)
        val b = Http.body(ex)
        val name = b["name"]?.toString()?.lowercase()?.replace(' ', '_') ?: return Http.json(ex, mapOf("error" to "name?"), 400)
        b["objective"]?.toString()?.let {
            if (objectives.put(name, it.take(200)) != it.take(200)) try { objectivesFile.parentFile.mkdirs(); objectivesFile.writeText(JSONValue.toJSONString(objectives.toMap())) } catch (_: Exception) {}
        }
        (b["plan"] as? List<*>)?.let { steps -> plans[name] = steps.take(3).map { it.toString().take(120) } }
        (b["score"] as? Map<*, *>)?.let {
            if (scores.put(name, score(it)) != score(it)) try { scoresFile.parentFile.mkdirs(); scoresFile.writeText(JSONValue.toJSONString(scores.toMap())) } catch (_: Exception) {}
        }
        b["line"]?.toString()?.takeIf { it.isNotBlank() }?.let { text ->
            val kind = if (b["kind"] == "copilot") "copilot" else "agent"
            val line = Lines.add(kind, name, text.take(300), mapOf("actor" to if (kind == "copilot") Actor.COPILOT else Actor.RESIDENT))
            val ring = lines.getOrPut(name) { ArrayDeque() }
            synchronized(ring) { ring.addLast(mapOf("at" to line["at"], "text" to (if (kind == "copilot") "Co-pilot: " else "Agent: ") + text)); while (ring.size > 20) ring.removeFirst() }
        }
        Http.json(ex, mapOf("ok" to true))
    }

    private fun player(ex: HttpExchange) {
        val name = Http.query(ex)["name"]?.lowercase()?.replace(' ', '_') ?: return Http.json(ex, mapOf("error" to "name?"), 400)
        if (!Access.requirePlayer(ex, name)) return
        if (ex.requestURI.path == "/api/player/settings") {
            // a write outlives the session (the client applies it at the next login), and a read hands over the plugins'
            // config: the login's secret too, not a sniffed session key alone
            if (!Access.requireLogin(ex, name)) return
            return ClientSettings.handle(ex, name)
        }
        val view: (core.game.node.entity.player.Player) -> Map<String, Any?> = when (ex.requestURI.path) {
            "/api/player/panel" -> Views::panel
            "/api/player/bank" -> Views::bank
            else -> return Http.notFound(ex)
        }
        val out = try { game { Repository.getPlayerByName(name)?.let(view) } } catch (e: Exception) { null }
        Http.json(ex, out ?: mapOf("error" to "$name is not online"))
    }

    /**
     * An observer's line in the Bots channel (a channel of the layer's own, not a Friends Chat): on the rail, and in
     * every online agent's log as a "chat" event on channel "bots". Null when there is nothing to say.
     */
    fun observerSays(name: String, text: String): Map<String, Any?>? {
        val who = name.trim().take(12).ifEmpty { "Observer" }
        val said = text.trim().take(160)
        if (said.isEmpty()) return null
        val line = Lines.add("bots", who, said, mapOf("observer" to true, "human" to true, "actor" to Actor.PERSON))
        for (a in Agents.online.values) a.log.add("chat", mapOf("channel" to "bots", "from" to who, "observer" to true, "text" to said, platform.agent.Agent.UNTRUSTED to true))
        return line
    }

    private fun chat(ex: HttpExchange) {
        if (ex.requestMethod == "POST") {
            val b = Http.body(ex)
            observerSays(b["name"]?.toString() ?: "", b["text"]?.toString() ?: "") ?: return Http.json(ex, mapOf("error" to "nothing to say"), 400)
            return Http.json(ex, mapOf("ok" to true))
        }
        val from = Http.query(ex)["since"]?.toLongOrNull() ?: 0
        // the rail's history leaves quiet lines out (a game only bots played, the RL arena's duellists): in a world of
        // bots they were every line it got, and its All view, which hides them, came up empty
        Http.json(ex, mapOf("lines" to Lines.loudSince(from), "last" to Lines.last))
    }

    /** The roster (/api/live, the stream's `bots`): each agent's place, health and what it is doing. A co-pilot's
     *  player is shown with its session from the request on (a live agent once claimed), never remembered as a resident. */
    private fun refreshRoster() {
        try {
            val now = System.currentTimeMillis()
            roster = game {
                // the agents' players, then a co-pilot request no dispatcher has claimed yet: the human's own player
                val shown = LinkedHashMap<String, Pair<core.game.node.entity.player.Player, Boolean>>()
                for (a in Agents.online.values) a.player?.let { shown[a.name] = it to !a.live }
                for (c in Copilot.active()) {
                    val name = c["player"].toString().lowercase().replace(' ', '_')
                    if (c["state"] != "stopped" && name !in shown) Repository.getPlayerByName(name)?.let { shown[name] = it to false }
                }
                shown.map { (name, entry) ->
                    val (p, resident) = entry
                    val victim = p.properties.combatPulse.getVictim()?.name
                    val moving = p.walkingQueue.isMoving
                    val busy = listOfNotNull(victim?.let { "fighting $it" }, if (moving) "moving" else null, if (!moving && victim == null && p.pulseManager.hasPulseRunning()) "busy" else null)
                    if (busy.isNotEmpty()) idleSince.remove(name) else idleSince.putIfAbsent(name, now)
                    since.putIfAbsent(name, now)
                    if (resident && !platform.agent.PlayerMcp.plays(name)) Academy.sawAgent(name) // a person's own AI is not a resident
                    Positions.record(name, p.location.x, p.location.y, p.location.z, now)
                    mapOf(
                        "username" to name, "actor" to Actor.of(p), "owner" to Academy.owner(name), "x" to p.location.x, "y" to p.location.y, "z" to p.location.z, "place" to try { platform.agent.Knowledge.place(p.location)["name"] } catch (e: Exception) { null },
                        "hitpoints" to p.skills.lifepoints, "maxHitpoints" to p.skills.maximumLifepoints, "busy" to busy, "combat" to victim,
                        "controlledBy" to null, "idleSeconds" to ((now - (idleSince[name] ?: now)) / 1000), "lastMessage" to (agentLines(name).lastOrNull()?.get("text") ?: ""),
                        "objective" to objectives[name], "plan" to plans[name], "score" to scores[name], "since" to since[name], "copilot" to Copilot.session(name)?.takeIf { it.state != "stopped" }?.view(), "arena" to platform.rl.Duel.arenaName(name),
                    )
                }
            }
            for (b in roster) {
                val who = b["username"].toString()
                val victim = b["combat"] as String?
                if (victim != null && fighting[who] != victim) Lines.add("event", who, "started fighting $victim", mapOf("event" to "fight", "actor" to b["actor"]))
                if (victim == null) fighting.remove(who) else fighting[who] = victim
            }
            val json = JSONValue.toJSONString(roster)
            for (s in streams) if (!s.send("bots", json)) streams.remove(s)
        } catch (e: Exception) {
            // the game thread was busy past the timeout; the next round tries again
        }
    }
}

/** Registers the page with the engine: its routes at startup, the rail's agent events each tick. */
@core.api.LiveStartup // academy: the live endpoints and the watchdog
class LiveLayer : StartupListener, TickListener {
    // a lean world (platform.rl.Lean) has no spectator page: no routes, roster, feed or rail
    override fun startup() {
        if (!platform.rl.Lean.on) { Live.register(); Update.register() }; Health.watch(); Retention.start()
        // the fight history and the ratings read their files when first touched, which was the first fight's tick: live's
        // ticks 4 and 14 after a start took 0.9 and 1.6 s. Touched here on a thread of their own instead
        Thread({ Fights.hashCode(); Ratings.hashCode() }, "live-warm").apply { isDaemon = true }.start()
    }
    override fun tick() { if (!platform.rl.Lean.on) { Lines.tick(); Update.tick() } }
}
