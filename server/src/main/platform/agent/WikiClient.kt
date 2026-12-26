package platform.agent

import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * The wiki, the academy's one source of reference text (wiki/ in this repo): the 2009 articles, the academy's pages and the
 * quest step guides. The tools read it over HTTP at WIKI_URL (default this machine's port 7810) with short timeouts and a
 * small cache, so a slow or stopped wiki costs a tool call at most a second and a half and then falls back; the game
 * thread reads only what is already fetched ([cached]). One wiki
 * serves every world: each request carries world=<this server's world id>, so its numbers are this world's.
 */
object WikiClient {
    private val base = (System.getenv("WIKI_URL")?.takeIf { it.isNotBlank() } ?: "http://localhost:7810").trimEnd('/')
    private const val TIMEOUT_MS = 1500
    private const val TTL_MS = 5 * 60_000L
    private const val DOWN_MS = 30_000L
    private const val CACHE_MAX = 2_000
    /** The answers kept, the least recently used dropped past [CACHE_MAX]: what the tools ask for is not bounded. */
    private val cache = object : LinkedHashMap<String, Pair<Long, JSONObject?>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, JSONObject?>>) = size > CACHE_MAX
    }
    @Volatile internal var downUntil = 0L
    private val refresher = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "wiki-refresh").apply { isDaemon = true } }
    private val refreshing = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** The request itself: [path]'s JSON, null for a 404, an exception when the wiki is down or slow. Tests replace it. */
    internal var fetch: (String) -> JSONObject? = { path ->
        val c = URL(base + withWorld(path, world())).openConnection() as HttpURLConnection
        c.connectTimeout = TIMEOUT_MS
        c.readTimeout = TIMEOUT_MS
        if (c.responseCode == 404) null else c.inputStream.reader(Charsets.UTF_8).use { JSONParser().parse(it) as JSONObject }
    }

    /** [path] with world=[world] added: whose dials (xp rate, curve, tick) the wiki fills its numbers with. */
    fun withWorld(path: String, world: Int): String = path + (if ('?' in path) "&" else "?") + "world=$world"

    private fun world(): Int = core.game.world.GameWorld.settings?.worldId ?: 6

    fun enc(s: String): String = URLEncoder.encode(s.trim().replace(' ', '_'), "UTF-8").replace("+", "%20").replace("%2F", "/")

    /** GET [path] as JSON; null when the wiki answers 404, is down or is slow (and for a while after it failed).
     *  It waits on the network: never call it on the game thread ([cached] is for that). */
    fun get(path: String): JSONObject? {
        if (platform.rl.Lean.on) return null // a lean world calls nothing outside itself
        val now = System.currentTimeMillis()
        synchronized(cache) { cache[path]?.let { if (now - it.first < TTL_MS) return it.second } }
        if (now < downUntil) return null
        val body: JSONObject? = try { fetch(path) } catch (e: Exception) {
            downUntil = now + DOWN_MS
            return null
        }
        synchronized(cache) { cache[path] = now to body }
        return body
    }

    /**
     * [path]'s JSON as last fetched, without waiting: for the game thread, where a slow wiki once held a tick for three
     * seconds. A path never fetched, or fetched more than five minutes ago, is fetched on a thread of its own, so the
     * next ask has it; until then the answer is the old one, or null.
     */
    fun cached(path: String): JSONObject? {
        val entry = synchronized(cache) { cache[path] }
        if ((entry == null || System.currentTimeMillis() - entry.first >= TTL_MS) && refreshing.add(path))
            refresher.execute { try { get(path) } finally { refreshing.remove(path) } }
        return entry?.second
    }

    fun url(title: String) = base + withWorld("/w/${enc(title)}", world())
    fun page(title: String) = get("/api/page/${enc(title)}")
    /** The titles of the pages a search finds, one found by a row of a table ("Gold accumulator: Points: 150; ...") with its section and that row. */
    fun search(q: String): List<Any> = (get("/api/search?q=${URLEncoder.encode(q, "UTF-8")}")?.get("results") as? List<*>)
        ?.mapNotNull { r -> (r as? Map<*, *>)?.let { if (it["row"] == null) it["title"]?.toString() else mapOf("title" to it["title"], "section" to it["section"], "row" to it["row"].toString().take(400)) } }.orEmpty()
    fun guide(slug: String) = get("/api/guide/${enc(slug)}")
    fun guideCached(slug: String) = cached("/api/guide/${enc(slug)}")
}
