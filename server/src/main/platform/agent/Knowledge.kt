package platform.agent

import core.ServerConstants
import core.api.log
import core.tools.Log
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/**
 * The knowledge store (wiki/knowledge/build.py: facts from this world's data and code, prose from the 2009-02-01
 * wiki checked against them), served as `lookup` and `wiki`. The search and the page rendering are LostCity's
 * (lab/agent/lookup.ts): stemmed words over the title (weight 4), keywords and kind (3) and examine/prose (1); a page
 * whose whole name is in the query wins; ties go to the page with more places and links.
 */
object Knowledge {
    class Page(val json: JSONObject) {
        val slug = json["slug"] as String
        val kind = json["kind"] as String
        val title = json["title"] as String
        val name = (json["name"] as? String) ?: title
        @Suppress("UNCHECKED_CAST") val facts = (json["facts"] as? Map<String, Any?>) ?: emptyMap()
        @Suppress("UNCHECKED_CAST") val where = ((json["where"] as? JSONArray) ?: JSONArray()) as List<Map<String, Any?>>
        @Suppress("UNCHECKED_CAST") val links = ((json["links"] as? JSONArray) ?: JSONArray()) as List<Map<String, Any?>>
        @Suppress("UNCHECKED_CAST") val wiki = json["wiki"] as? Map<String, Any?>
        lateinit var fields: List<Pair<List<String>, Int>>
        val size get() = where.sumOf { ((it["count"] as? Number)?.toInt() ?: 1) } + links.size
    }

    val KIND_WORDS = mapOf("item" to "item", "items" to "item", "npc" to "npc", "npcs" to "npc", "monster" to "npc", "loc" to "loc", "scenery" to "loc",
        "object" to "loc", "shop" to "shop", "store" to "shop", "quest" to "quest")
    private val REL = mapOf("sold_at" to "sold at", "sells" to "sells", "shopkeeper" to "shopkeeper", "shop" to "runs shop", "drops" to "drops",
        "dropped_by" to "dropped by", "use_on" to "use on", "use_with" to "use with", "gives" to "gives", "obtained_from" to "obtained from",
        "needs" to "needs", "needed_for" to "needed for", "start" to "started by", "starts_quest" to "starts quest", "involves" to "involves", "in_quest" to "in quest")

    private var pages: List<Page>? = null

    /**
     * Places the map's labels misname (the Theatre of Blood's rooms are Old School RuneScape's, with no label here): the Mage Training Arena's rooms lie 6,400 tiles north of the Duel Arena, not
     * under it, and are reached only through the Arena's portals. The Exiled Kalphite Hive with the King's lair, and Rise of
     * the Six's arena, tunnel and graveyard, are 2013's squares laid where the map has no label of its own (its nearest
     * was Isafdar's).
     */
    private val AREAS = listOf(Triple(3328..3391, 9600..9727, "Mage Training Arena"),
        Triple(1920..1983, 2176..2303, "Exiled Kalphite Hive"),
        Triple(1920..2047, 2304..2495, "Rise of the Six")) +
        content.minigame.theatreofblood.Theatre.PLACES.map { it.square }.map { Triple(it.southWestX until it.northEastX, it.southWestY until it.northEastY, "Theatre of Blood") }

    /** Where [l] is: an instance's tile (a copied region) is named by the tile it copies; a house's, which copies no tile, by
     *  its town, as [viewer]'s own or another's (by its coordinates it was the nearest label to them, Isafdar). */
    fun place(l: core.game.world.map.Location, viewer: core.game.node.entity.player.Player? = null): Map<String, Any?> {
        val copy = core.game.world.map.RegionManager.forId(l.regionId) as? core.game.world.map.build.DynamicRegion ?: return place(l.x, l.y)
        val copied = copy.regionId
        if (copied < 0) {
            val house = (listOfNotNull(viewer?.houseManager) + core.game.world.repository.Repository.players.map { it.houseManager })
                .firstOrNull { it.houseRegion === copy || it.dungeonRegion === copy }
            val name = when {
                house == null -> "an instance"
                house === viewer?.houseManager -> "your house in ${house.location.getName()}"
                else -> "a house in ${house.location.getName()}"
            }
            return mapOf("name" to name, "instance" to true)
        }
        return place((((copied shr 8) and 0xFF) shl 6) + (l.x and 63), ((copied and 0xFF) shl 6) + (l.y and 63)) + ("instance" to true)
    }

    /** The world map's own labels (towns size 1, landmarks 0), as the knowledge build names places with them. */
    class Label(val name: String, val x: Int, val y: Int, val size: Int)
    private var labels: List<Label> = emptyList()

    /**
     * Where [x],[y] is, by the world map's labels, as the knowledge store names "near": the nearest label, a town winning
     * a near tie with a landmark; underground (y >= 6400) by the surface above. Its distance says how near.
     */
    fun place(x: Int, y: Int): Map<String, Any?> {
        AREAS.firstOrNull { (xs, ys, _) -> x in xs && y in ys }?.let { return mapOf("name" to it.third, "tiles" to 0) }
        load()
        if (y in 4000 until 6400) return mapOf("name" to "off the main map")
        val under = y >= 6400
        val sy = if (under) y - 6400 else y
        val best = labels.minByOrNull { l -> val dx = (l.x - x).toDouble(); val dy = (l.y - sy).toDouble(); (dx * dx + dy * dy) * (if (l.size == 1) 0.5 else 1.0) }
            ?: return mapOf("name" to "unknown")
        val d = maxOf(kotlin.math.abs(best.x - x), kotlin.math.abs(best.y - sy))
        return mapOf("name" to best.name, "tiles" to d) + (if (under) mapOf("underground" to true) else emptyMap())
    }
    private var bySlug: Map<String, Page> = emptyMap()

    fun file(): File = File(ServerConstants.DATA_PATH, "wiki/knowledge.json")

    @Synchronized
    fun load(): List<Page> {
        pages?.let { return it }
        val f = file()
        if (!f.exists()) throw ToolError("no knowledge store at ${f.path}: build it with wiki/knowledge/build.py and deploy it with the world")
        val root = f.reader().use { JSONParser().parse(it) } as JSONObject
        val list = (root["pages"] as JSONArray).map { Page(it as JSONObject) }
        for (p in list) {
            val examine = p.facts["examine"]?.toString() ?: ""
            p.fields = listOf(tokens(p.title) to 4, tokens(((p.json["keywords"] as? List<*>)?.joinToString(" ") ?: "") + " " + p.kind + (if (p.kind == "loc") " scenery object" else "")) to 3,
                tokens(examine) to 1)
        }
        pages = list
        bySlug = list.associateBy { it.slug }
        @Suppress("UNCHECKED_CAST")
        labels = ((root["labels"] as? JSONArray) ?: JSONArray()).map { it as Map<String, Any?> }
            .map { Label(it["name"].toString(), (it["x"] as Number).toInt(), (it["y"] as Number).toInt(), (it["size"] as? Number)?.toInt() ?: 0) }
        log(this::class.java, Log.INFO, "knowledge: ${list.size} pages")
        return list
    }

    // ---- words ----
    private fun stem(t: String): String = when {
        t.length > 4 && t.endsWith("ies") -> t.dropLast(3) + "y"
        t.length > 4 && Regex("(s|x|z|ch|sh)es$").containsMatchIn(t) -> t.dropLast(2)
        t.length > 3 && t.endsWith("s") && !t.endsWith("ss") -> t.dropLast(1)
        else -> t
    }
    fun tokens(s: String): List<String> = s.lowercase().replace(Regex("['’]"), "").split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.map(::stem)
    private fun norm(s: String) = tokens(s).joinToString(" ")

    private fun score(p: Page, q: List<String>): Pair<Int, Double> {
        var covered = 0; var total = 0.0
        for (t in q) {
            var best = 0.0
            for ((words, w) in p.fields) for (word in words) {
                val m = if (word == t) 1.0 else if (t.length >= 3 && word.startsWith(t)) 0.6 else if (word.length >= 4 && t.startsWith(word)) 0.5 else 0.0
                if (m * w > best) best = m * w
            }
            if (best > 0) covered++
            total += best
        }
        return covered to total
    }

    private fun named(p: Page, query: String): Boolean {
        val n = norm(p.name); val q = norm(query)
        return n.isNotEmpty() && " $q ".contains(" $n ") && n.split(" ").size >= (q.split(" ").size + 1) / 2
    }

    fun rank(query: String, want: String? = null): List<Page> {
        val q = tokens(query)
        if (q.isEmpty()) return emptyList()
        val tail = if (q.size > 1) KIND_WORDS[q.last()] else null
        val exact = norm(query)
        data class Hit(val p: Page, val covered: Int, val score: Double, val exact: Boolean)
        return load().asSequence().filter { want == null || it.kind == want }
            .map { val (c, s) = score(it, q); Hit(it, c, s, norm(it.title) == exact || norm(it.name) == exact || named(it, query)) }
            .filter { it.covered > 0 && it.covered >= (q.size + 1) / 2 }
            .sortedWith(compareByDescending<Hit> { it.exact }.thenByDescending { it.covered }
                .thenByDescending { tail != null && it.p.kind == tail }.thenByDescending { it.score }.thenByDescending { it.p.size })
            .map { it.p }.toList()
    }

    // ---- places ----
    data class From(val x: Int, val y: Int, val z: Int)
    private fun num(m: Map<String, Any?>, k: String) = (m[k] as? Number)?.toInt() ?: 0
    private fun dist(w: Map<String, Any?>, f: From): Int {
        val dz = if (num(w, "z") != f.z) 50 else 0
        val under = { y: Int -> if (y >= 6400) y - 6400 else y }
        val dy = abs(under(num(w, "y")) - under(f.y)) + (if ((num(w, "y") >= 6400) != (f.y >= 6400)) 30 else 0)
        return max(abs(num(w, "x") - f.x), dy) + dz
    }
    private fun nearestFirst(where: List<Map<String, Any?>>, f: From?) = if (f == null) where else where.sortedBy { dist(it, f) }
    private fun place(w: Map<String, Any?>, f: From?): String {
        val near = w["near"]?.toString() ?: ""
        val at = "${num(w, "x")},${num(w, "y")},${num(w, "z")}${if (near.isNotEmpty()) " near $near" else ""}"
        return if (f != null) "$at (~${dist(w, f)} tiles)" else at
    }

    /** What a thing's click offers, as its page lists it. */
    fun options(p: Page): List<String> = (p.facts["options"] as? List<*>).orEmpty().map { it.toString() }

    /** places: what a kind of place is called in the store (loc and NPC names). */
    val PLACE_KINDS = linkedMapOf(
        "bank" to listOf("Bank booth", "Banker", "Bank chest"), "furnace" to listOf("Furnace"), "anvil" to listOf("Anvil"),
        "range" to listOf("Range", "Cooking range", "Cooking pot"), "altar" to listOf("Altar", "Chaos altar"), "spinning wheel" to listOf("Spinning wheel"),
        "loom" to listOf("Loom"), "pottery" to listOf("Potter's wheel", "Pottery oven"), "water" to listOf("Fountain", "Well", "Sink", "Water pump"),
        "tannery" to listOf("Ellis", "Tanner"), "obelisk" to emptyList())

    /** Places of a kind (or the nearest few of every kind) with their tiles and town, nearest [from] first. */
    fun places(kind: String?, from: From?, limit: Int): Map<String, Any?> {
        val kinds = if (kind == null) PLACE_KINDS.keys.toList() else listOf(PLACE_KINDS.keys.firstOrNull { it == kind.lowercase().trim().removeSuffix("s") || it.startsWith(kind.lowercase().trim()) }
            ?: throw ToolError("no kind \"$kind\"; kinds: ${PLACE_KINDS.keys.joinToString()}"))
        val all = load()
        return linkedMapOf<String, Any?>().apply {
            for (k in kinds) {
                val names = PLACE_KINDS[k]!!.map { it.lowercase() }
                val bankers = hashSetOf("Banker")
                // a bank is also whoever offers to open it, whatever the name: TzHaar-Ket-Zuh, the Nardah Banker, Magnus Gram
                fun banker(p: Page) = k == "bank" && p.kind == "npc" && (p.facts["options"] as? List<*>)?.contains("Bank") == true
                fun obelisk(p: Page) = k == "obelisk" && p.kind == "loc" && "Infuse-pouch" in options(p) // the small ones only renew points
                val spots = all.filter { (it.kind == "loc" || it.kind == "npc") && it.name.lowercase() in names || banker(it) || obelisk(it) }.flatMap { p ->
                    if (banker(p)) bankers += p.name
                    p.where.map { w -> mapOf("name" to p.name, "x" to num(w, "x"), "y" to num(w, "y"), "z" to num(w, "z"), "near" to w["near"]) +
                        (if (from != null) mapOf("distance" to dist(w, from)) else emptyMap()) }
                }.distinctBy { listOf(it["x"], it["y"], it["z"]) }.let { l -> if (from != null) l.sortedBy { it["distance"] as Int } else l.sortedBy { it["near"]?.toString() ?: "~" } }
                // a bank is a place the bank opens: the store also lists the booths with no option (a closed counter
                // on a bank's far wall, such as Draynor's 3096,3242), where bank_withdraw found nothing to open
                val open = if (k == "bank") spots.asSequence().filter { it["name"] in bankers || bankOpensAt(it["x"] as Int, it["y"] as Int, it["z"] as Int) } else spots.asSequence()
                put(k, open.take(if (kind == null) minOf(limit, 3) else limit).toList())
            }
        }
    }

    /** Whether the object on a tile has an option that opens the bank (Economy.openBankNear's). Reads the map: call on the game thread. */
    fun bankOpensAt(x: Int, y: Int, z: Int): Boolean =
        core.game.world.map.RegionManager.getObject(x, y, z)?.definition?.options?.any { it in Economy.BANK_OPTIONS } == true

    private fun brief(p: Page): String {
        val bits = ArrayList<String>()
        if (p.kind == "npc" && p.facts["level"] != null) bits.add("level ${p.facts["level"]}")
        if (p.kind == "item") { p.facts["examine"]?.let { bits.add(it.toString()) }; bits.add("value ${p.facts["value"]}") }
        if (p.kind == "shop") p.links.firstOrNull { it["rel"] == "shopkeeper" }?.let { l -> bits.add("shopkeeper ${bySlug[l["to"]]?.title}") }
        if (p.where.isNotEmpty()) bits.add("at ${place(p.where[0], null)}${if (p.where.size > 1) " (+${p.where.size - 1} more places)" else ""}")
        return bits.filter { it.isNotEmpty() }.joinToString("; ")
    }

    private fun linkLine(l: Map<String, Any?>, f: From?): String {
        val t = bySlug[l["to"]]
        val extra = l.filter { it.key != "rel" && it.key != "to" && it.value != null && it.value.toString().isNotEmpty() }
            .map { if (it.key == "effect") it.value.toString() else "${it.key} ${it.value}" }
        val placed = setOf("sold_at", "start", "shopkeeper", "shop", "dropped_by", "obtained_from")
        val where = if (t != null && l["rel"] in placed && t.where.isNotEmpty()) " at ${place(nearestFirst(t.where, f)[0], f)}" else ""
        return "${t?.title ?: l["to"]} [${l["to"]}]$where${if (extra.isNotEmpty()) " (${extra.joinToString("; ")})" else ""}"
    }

    /** A page as the agent reads it: facts, places nearest first, links grouped by relation, long lists cut. */
    fun render(p: Page, f: From?): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        out["slug"] = p.slug; out["kind"] = p.kind; out["title"] = p.title
        for ((k, v) in p.facts) {
            if (v == false || v == null || (v is List<*> && v.isEmpty())) continue
            out[k] = if (k == "stock" && v is List<*>) v.map { s -> (s as Map<*, *>).let { "${it["item"]} (${it["count"]})" } } else v
        }
        if (p.where.isNotEmpty()) {
            val places = nearestFirst(p.where, f).take(8).map { place(it, f) }.toMutableList()
            if (p.where.size > 8) places.add("+${p.where.size - 8} more places")
            out["where"] = places
        }
        val groups = LinkedHashMap<String, MutableList<Map<String, Any?>>>()
        for (l in p.links) { val rel = l["rel"].toString(); if (rel != "sells") groups.getOrPut(rel) { ArrayList() }.add(l) }
        for ((rel, list0) in groups) {
            val list = if (f == null) list0 else list0.sortedBy { l -> bySlug[l["to"]]?.where?.let { w -> if (w.isEmpty()) Int.MAX_VALUE else w.minOf { dist(it, f) } } ?: Int.MAX_VALUE }
            val lines = list.take(12).map { linkLine(it, f) }.toMutableList()
            if (list.size > 12) lines.add("+${list.size - 12} more")
            out[REL[rel] ?: rel] = lines
        }
        if (p.wiki != null) out["wiki"] = "this page has a description: wiki slug=\"${p.slug}\""
        return out
    }

    fun lookup(query: String, kind: String?, slug: String?, limit: Int, f: From?): Map<String, Any?> {
        load()
        val want = kind?.lowercase()?.let { KIND_WORDS[it] ?: it }
        if (slug != null) {
            val p = bySlug[slug] ?: load().firstOrNull { (want == null || it.kind == want) && (it.json["ids"] as? List<*>)?.contains(slug) == true }
                ?: throw ToolError("no page $slug; search with query")
            return render(p, f)
        }
        if (want == "shop") {
            val item = rank(query, "item").firstOrNull { named(it, query) }
            val sellers = item?.links?.filter { it["rel"] == "sold_at" }?.mapNotNull { bySlug[it["to"]] }.orEmpty()
            if (item != null && sellers.isNotEmpty()) {
                val sorted = if (f == null) sellers else sellers.sortedBy { s -> if (s.where.isEmpty()) Int.MAX_VALUE else s.where.minOf { dist(it, f) } }
                return mapOf("item" to item.title, "page" to render(sorted[0], f), "others" to sorted.drop(1).take(limit - 1).map { "${it.slug}: ${it.title} - ${brief(it)}" })
            }
        }
        var hits = rank(query, want)
        // the wiki's pages on the same words: concepts, guides, random events, what does not exist in 2009
        val wikiHits = if (want == null && query.isNotBlank()) WikiClient.search(query).take(3) else emptyList()
        val wikiPart = if (wikiHits.isEmpty()) emptyMap() else mapOf("wikiPages" to wikiHits, "wikiHint" to "read one with wiki {query: \"<title>\"}")
        if (hits.isEmpty()) return mapOf("results" to emptyList<Any>(), "hint" to "no game thing matches \"$query\"; try fewer or other words (item, NPC, scenery, shop or quest names)" + Names.near(query, load().filter { want == null || it.kind == want }.map { it.name })) + wikiPart
        // pages that share the best hit's name: the one with the nearest place wins
        if (f != null && hits.size > 1) {
            val n = norm(hits[0].name)
            val best = hits.filter { norm(it.name) == n }.minByOrNull { p -> if (p.where.isEmpty()) Int.MAX_VALUE else p.where.minOf { dist(it, f) } }!!
            hits = listOf(best) + hits.filter { it !== best }
        }
        val found = mapOf("page" to render(hits[0], f), "others" to hits.drop(1).take(limit - 1).map { "${it.slug}: ${it.title}${brief(it).let { b -> if (b.isNotEmpty()) " - $b" else "" }}" }) +
            (if (hits.size > limit) mapOf("more" to hits.size - limit) else emptyMap())
        // a thing with no page here, found by its row there: before the pages that share a word of its name
        return if (wikiHits.firstOrNull() is Map<*, *> && hits.none { named(it, query) }) wikiPart + found else found + wikiPart
    }

    private const val WIKI_TEXT = 5500  // a tool result is cut at 6,000 characters in the residents' context
    private const val WIKI_LEAD = 2500

    /**
     * A page of this world's wiki (the 2009 article with this world's notes, an academy page, a training or quest guide), by the
     * title of a game thing's page (slug from lookup), a page title or a query (its first search hit). A page that
     * fits comes whole; a longer one comes as its lead (academy notes first) and its sections with their sizes, and
     * [section] (a heading, or a word of one) reads one. Falls back to the store's own checked lead when the wiki is
     * unreachable.
     */
    /** The section a request names: the same heading, else one containing it, else the one sharing the most words with
     *  it (residents ask for "Getting started" where the page says "Starting out", or "drops" for "Drop table"). */
    fun pickSection(secs: List<Map<String, Any?>>, section: String): Map<String, Any?>? {
        val want = section.trim().lowercase()
        fun heading(s: Map<String, Any?>) = (s["heading"] as? String).orEmpty().lowercase()
        // a word's stem: its first five letters ("requirements" and "required" are one)
        fun words(t: String) = Regex("[a-z0-9']+").findAll(t).map { it.value.trimEnd('s').take(5) }.filter { it.length > 2 }.toSet()
        val asked = words(want)
        return secs.firstOrNull { heading(it) == want }
            ?: secs.firstOrNull { heading(it).isNotEmpty() && heading(it).contains(want) }
            ?: secs.filter { heading(it).isNotEmpty() }.map { it to (words(heading(it)) intersect asked).size }
                .filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }

    fun wiki(query: String?, slug: String?, section: String? = null): Map<String, Any?> {
        load()
        val p = slug?.let { bySlug[it] }
        val titles = listOfNotNull((p?.wiki?.get("title") as? String), p?.title, query?.trim()?.takeIf { it.isNotEmpty() })
        val page = titles.asSequence().mapNotNull { WikiClient.page(it) }.firstOrNull()
        if (page == null && !query.isNullOrBlank() && slug == null) {
            // no page by that title: say so, with the pages a search finds, rather than answer with one of them
            val hits = WikiClient.search(query).take(5)
            if (hits.isNotEmpty()) return linkedMapOf("noPage" to query, "searchResults" to hits,
                "hint" to "no page is titled \"$query\"; read one of these with wiki {query: \"<title>\"}")
        }
        if (page != null) {
            val title = page["title"].toString()
            @Suppress("UNCHECKED_CAST")
            val secs = (page["sections"] as? List<Map<String, Any?>>).orEmpty()
            val text = page["text"]?.toString() ?: ""
            val head = linkedMapOf<String, Any?>("title" to title, "url" to WikiClient.url(title))
            page["redirectedFrom"]?.let { head["redirectedFrom"] = it }
            val listing = secs.filter { (it["heading"] as? String).orEmpty().isNotEmpty() && ((it["text"] as? String)?.length ?: 0) > 0 }.map { "${it["heading"]} (${(it["text"] as? String)?.length ?: 0} chars)" }
            if (!section.isNullOrBlank()) {
                val s = pickSection(secs, section)
                    ?: return head + mapOf("error" to "no section \"$section\"", "sections" to listing)
                val body = s["text"].toString()
                return head + linkedMapOf("section" to s["heading"],
                    "text" to (if (body.length > WIKI_TEXT) body.take(WIKI_TEXT) + " ... (cut)" else body), "sections" to listing)
            }
            if (text.length <= WIKI_TEXT || secs.size <= 1) {
                return head + linkedMapOf("text" to (if (text.length > WIKI_TEXT) text.take(WIKI_TEXT) + " ... (cut; the whole page is at url)" else text),
                    "source" to page["source"]).filterValues { it != null }
            }
            val lead = secs.first().let { if ((it["heading"] as? String).isNullOrEmpty()) it["text"].toString() else "" }
            return head + linkedMapOf("lead" to (if (lead.length > WIKI_LEAD) lead.take(WIKI_LEAD) + " ..." else lead),
                "sections" to listing, "hint" to "a long page: read one part with wiki {query: \"$title\", section: \"<heading>\"}")
        }
        val local = p ?: query?.let { rank(it).firstOrNull() } ?: throw ToolError("no wiki page for ${slug ?: query}")
        val w = local.wiki ?: return mapOf("slug" to local.slug, "title" to local.title, "text" to null, "note" to "no description; lookup has the facts")
        return mapOf("slug" to local.slug, "title" to local.title, "text" to w["text"], "source" to w["url"], "revision" to w["revid"], "note" to "the wiki was unreachable: the store's short lead instead")
    }
}
