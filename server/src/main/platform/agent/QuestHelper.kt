package platform.agent

import content.data.Quests
import core.ServerConstants
import core.api.getVarbit
import core.api.getVarp
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/**
 * quest_helper on 2009scape: LostCity's step guides (lab/agent/questhelper.ts), from the wiki's guide pages
 * (wiki/pages/<Quest>/Quick guide.wikitext, served at /api/guide/<slug>); a draft at the world's
 * data/academy/quest-helper/drafts/<player>/<slug>.json applies to that player only. A quest's
 * progress is its stage in QuestRepository (0 not started, 100 done); a step applies when its `when` holds (stage,
 * varps, varbits, items had or lacked or worn, an area, an NPC or ground item near), the first such step is current,
 * and its route's next leg is the first not yet behind the player. The quest_step event (Agent.watch) fires when the
 * step or leg changes.
 */
object QuestHelper {
    private fun dir() = File(ServerConstants.DATA_PATH, "academy/quest-helper")
    private val cache = HashMap<String, Pair<Long, JSONObject?>>()

    private fun noQuest(name: String) = ToolError("no quest \"$name\"" + Names.near(name, Quests.values().map { it.questName }))

    fun quest(name: String): Quests {
        val want = name.lowercase().replace(Regex("[^a-z0-9]"), "").removePrefix("quest")
        return Quests.values().firstOrNull { it.questName.lowercase().replace(Regex("[^a-z0-9]"), "") == want || it.name.lowercase().replace("_", "") == want }
            ?: Quests.values().firstOrNull { it.questName.lowercase().replace(Regex("[^a-z0-9]"), "").contains(want) }
            ?: throw noQuest(name)
    }
    /** A required quest's state; the Barcrawl is a miniquest the quest list lacks (its own BarcrawlManager), and a name
     *  neither knows is reported rather than failing the whole helper. */
    fun requiredQuest(p: Player, name: String): Map<String, Any?> {
        if (name.lowercase().contains("barcrawl")) {
            val b = content.area.barcrawl.BarcrawlManager.getInstance(p)
            return mapOf("quest" to "Alfred Grimhand's Barcrawl", "state" to when { b.isFinished && !b.isStarted -> "done"; b.isStarted -> "in progress"; else -> "not started" })
        }
        if (name.equals("Enter the Abyss", true)) { // the other miniquest: the Zamorak mage's stage, 4 once done
            val v = core.api.getVarp(p, platform.scaling.Errands.ABYSS_VARP)
            return mapOf("quest" to "Enter the Abyss", "state" to when { v >= 4 -> "done"; v > 0 -> "in progress"; else -> "not started" })
        }
        return try { val rq = quest(name); mapOf("quest" to rq.questName, "state" to state(stage(p, rq))) }
        catch (e: ToolError) {
            // a part of a quest (Recipe for Disaster's guests, for the part that comes after them)
            part(name, p.username)?.let { (q, s) -> mapOf("quest" to name, "state" to partState(p, guide(s, p.username)!!, stage(p, q))) }
                ?: mapOf("quest" to name, "state" to "unknown")
        }
    }

    fun slug(q: Quests) = slug(q.questName)
    private fun slug(name: String) = name.lowercase().replace("'", "").replace(Regex("[^a-z0-9]+"), "-").trim('-')
    /** What a name asks for: the quest and its guide's slug, or only a slug when the quest list lacks the name: a miniquest
     *  or an activity, which is served from its guide alone (wiki/GUIDES.md). */
    fun named(name: String, player: String? = null): Pair<Quests?, String> = try { quest(name).let { it to slug(it) } } catch (e: ToolError) { part(name, player) ?: (null to slug(name)) }

    // ---- parts: a guide's `parts` (wiki/GUIDES.md), each helped with on its own; one's slug is <quest>#<part id> ----
    @Suppress("UNCHECKED_CAST")
    private fun parts(g: JSONObject?) = (g?.get("parts") as? List<Map<String, Any?>>).orEmpty()
    /** The quest that held each part last asked for, so a part asked for every second is not looked for in every guide. */
    private val partQuest = java.util.concurrent.ConcurrentHashMap<String, Quests>()

    /** The quest and slug of the part called [name] in a guide already fetched, or null. */
    private fun part(name: String, player: String?): Pair<Quests, String>? {
        fun of(q: Quests) = parts(guide(slug(q), player)).firstOrNull { it["name"].toString().equals(name.trim(), true) }?.let { q to "${slug(q)}#${it["id"]}" }
        partQuest[name]?.let { q -> of(q)?.let { return it } }
        return Quests.values().firstNotNullOfOrNull { of(it) }?.also { if (partQuest.size < 1_000) partQuest[name] = it.first }
    }

    /** One part of guide [g] as a guide of its own: its name, requirements and conditions, and only its steps, which stay in the guide's order. */
    private fun partGuide(g: JSONObject, id: String): JSONObject? {
        val part = parts(g).firstOrNull { it["id"] == id } ?: return null
        val ids = (part["steps"] as List<*>).toSet()
        return JSONObject(g - setOf("parts", "requirements", "order", "steps", "differences") + part + mapOf("part" to id, "order" to part["steps"], "steps" to steps(g).filter { it["id"] in ids }))
    }

    @Suppress("UNCHECKED_CAST")
    private fun partState(p: Player, g: JSONObject, stage: Int) = when {
        holds(p, g["done"] as Map<String, Any?>, stage) -> "done"
        holds(p, g["started"] as Map<String, Any?>, stage) -> "in progress"
        else -> "not started"
    }

    fun stage(p: Player, q: Quests): Int = p.questRepository.getStage(q)
    fun state(stage: Int) = when { stage <= 0 -> "not started"; stage >= 100 -> "done"; else -> "in progress" }
    private fun implemented(q: Quests) = try { p0quest(q) != null } catch (e: Exception) { false }
    private fun p0quest(q: Quests) = core.game.node.entity.player.link.quest.QuestRepository.getQuests()[q]

    fun draftDir(player: String) = File(dir(), "drafts/${player.lowercase()}")
    /** A player's draft file for a guide; what was read from it before is forgotten, so a rewrite within one mtime tick is still read. */
    @Synchronized
    fun draftFile(player: String, s: String): File = File(draftDir(player), "$s.json").also { cache.remove(it.path) }

    /**
     * Fetches what [guide] will read for [name] (a quest, a guide outside the quest list, or every quest when null) from
     * the wiki, on the calling thread: a tool or route calls this on its HTTP thread before it takes its turn on the
     * game thread, where [guide] reads only what is already fetched.
     */
    fun fetch(name: String?) {
        val (q, s) = if (name == null) null to "" else named(name)
        if (q != null) WikiClient.guide(slug(q))
        // a name no quest has may be a part of one: its guide is known only once the guides are read
        else { if (name != null) WikiClient.guide(s); for (each in Quests.values()) WikiClient.guide(slug(each)) }
    }

    /** The guide for slug [s], on the game thread: it never waits on the wiki (WikiClient.guideCached); see [fetch]. */
    @Synchronized
    fun guide(s: String, player: String?): JSONObject? {
        if ('#' in s) return guide(s.substringBefore('#'), player)?.let { partGuide(it, s.substringAfter('#')) }
        val draft = player?.let { File(draftDir(it), "$s.json") }
        // the wiki's guide page (the wiki, <Quest>/Quick guide) is the guide; a player's draft overrides it for that player
        if (draft == null || !draft.exists()) WikiClient.guideCached(s)?.let { return it }
        val f = if (draft != null && draft.exists()) draft else File(dir(), "$s.json")
        val mtime = if (f.exists()) f.lastModified() else 0L
        cache[f.path]?.let { if (it.first == mtime) return it.second }
        val g = if (mtime == 0L) null else f.reader().use { JSONParser().parse(it) as JSONObject }
        cache[f.path] = mtime to g
        return g
    }

    private fun journal(q: Quests, stage: Int): String {
        val page = try { Knowledge.lookup("", "quest", "quest/${slug(q)}", 1, null) } catch (e: Exception) { return "" }
        @Suppress("UNCHECKED_CAST")
        val stages = (page["stages"] as? List<Map<String, Any?>>) ?: return ""
        return stages.filter { ((it["stage"] as? Number)?.toInt() ?: 0) <= stage }.maxByOrNull { (it["stage"] as Number).toInt() }?.get("text")?.toString() ?: ""
    }

    // ---- items ----
    private class Spec(val item: String, val id: Int?, val count: Int, val worn: Boolean, val alt: List<Spec>, val note: String?, val consumed: Boolean?, val from: String?, val food: Boolean = false, val noted: Boolean = true)

    private fun spec(s: Any?): Spec = when (s) {
        is String -> Spec(s, null, 1, false, emptyList(), null, null, null)
        is Map<*, *> -> Spec(s["item"].toString(), (s["id"] as? Number)?.toInt() ?: s["id"]?.toString()?.toIntOrNull(), (s["count"] as? Number)?.toInt() ?: 1,
            s["worn"] == true, (s["alt"] as? List<*>).orEmpty().map { spec(it) }, s["note"]?.toString(), s["consumed"] as? Boolean,
            (s["from"] as? Map<*, *>)?.let { f -> listOfNotNull(f["how"], f["name"], f["x"]?.let { "${f["x"]},${f["y"]},${f["z"]}" }).joinToString(" @ ") },
            s["food"] == true, s["noted"] != false)
        else -> throw ToolError("bad item spec $s")
    }

    private fun count(p: Player, s: Spec, where: Set<String>): Int {
        val conts = (if (s.worn) where.intersect(setOf("worn")) else where).map { when (it) { "inv" -> p.inventory; "worn" -> p.equipment; else -> p.bank } }
        var n = 0
        for (c in conts) for (it in c.toArray()) {
            if (it == null) continue
            // "food": any food counts (the guide names one only so setup can bank something)
            val match = if (s.food) content.data.consumables.Consumables.getConsumableById(it.id)?.consumable is core.game.consumable.Food
                // "noted": false counts only the unnoted item (Drezel takes unnoted essence only)
                else if (s.id != null) it.id == s.id || (s.noted && ItemDefinition.forId(s.id).noteId == it.id) else it.name.equals(s.item, true) && (s.noted || it.definition.isUnnoted)
            if (match) n += it.amount
        }
        return n + s.alt.sumOf { count(p, Spec(it.item, it.id, it.count, it.worn || s.worn, it.alt, null, null, null, noted = it.noted && s.noted), where) }
    }

    private fun report(p: Player, raw: Any?): Map<String, Any?> {
        // {attr:...} first: an item the quest picks per player and keeps as an id (Forgettable Tale's Rowdy dwarf) is named here
        val s = spec(fill(p, raw)).let { s -> s.item.toIntOrNull()?.let { id -> Spec(ItemDefinition.forId(id).name, id, s.count, s.worn, s.alt, s.note, s.consumed, s.from, s.food, s.noted) } ?: s }
        val have = count(p, s, setOf("inv", "worn"))
        val bank = count(p, Spec(s.item, s.id, s.count, false, s.alt, null, null, null, noted = s.noted), setOf("bank"))
        // RuneLite's quest helper colours: carried (green), in the bank (yellow), still to collect (red)
        // an item the step wants worn that lies in the pack is neither missing nor banked: "unworn" (it read as missing,
        // and a script went back to a bank that no longer held it)
        val pack = if (s.worn) count(p, Spec(s.item, s.id, s.count, false, s.alt, null, null, null, noted = s.noted), setOf("inv")) else 0
        val status = when { have >= s.count -> "carried"; have + pack >= s.count -> "unworn"; have + pack + bank >= s.count -> "bank"; else -> "missing" }
        return linkedMapOf<String, Any?>("item" to if (s.food) "Food (${s.item} or better)" else s.item, "need" to s.count, "have" to have, "bank" to bank, "ok" to (have >= s.count), "status" to status).apply {
            s.note?.let { put("note", it) }; if (s.worn) put("worn", true)
            // an alternative of the item's own name (the two cups of tea) counts and is not said twice
            s.alt.map { it.item }.distinct().filter { !it.equals(s.item, true) }.let { if (it.isNotEmpty()) put("or", it) }
            if (s.consumed == false) put("consumed", false); s.from?.let { put("from", it) }
        }
    }

    // ---- conditions ----
    private fun num(v: Any?) = (v as? Number)?.toInt()
    private fun inRange(v: Int, r: Any?): Boolean = when (r) {
        is List<*> -> v >= num(r[0])!! && v <= num(r[1])!!
        is Number -> v == r.toInt()
        else -> true
    }
    private fun cheb(ax: Int, ay: Int, bx: Int, by: Int) = max(abs(ax - bx), abs(ay - by))

    @Suppress("UNCHECKED_CAST")
    fun holds(p: Player, c: Map<String, Any?>?, stage: Int): Boolean {
        if (c == null) return true
        if (c.containsKey("stage") && !inRange(stage, c["stage"])) return false
        if (c["dialogue"] == true && Tools.dialogueBox(p) == null) return false
        // diary: [name, level] or [name, level, task]: an achievement diary tier, or one task of it, is complete
        (c["diary"] as? List<Any?>)?.let { d ->
            val diary = p.achievementDiaryManager.getDiary(core.game.node.entity.player.link.diary.DiaryType.values().first { it.getName().equals(d[0].toString(), true) })
            if (!(if (d.size > 2) diary.isComplete(num(d[1])!!, num(d[2])!!) else diary.isComplete(num(d[1])!!))) return false
        }
        // attribute: a saved player attribute the quest's code keeps (a tracker spoken to, a cog placed); true, false or a number or range,
        // or null for one not set at all (a clue drawn as 0 reads like no clue drawn yet)
        (c["attribute"] as? Map<String, Any?>)?.forEach { (k, want) ->
            val v = p.getAttribute<Any?>(k, null)
            val ok = when (want) {
                null -> v == null
                is Boolean -> ((v == true) || (v is Number && v.toInt() != 0)) == want
                else -> inRange((v as? Number)?.toInt() ?: if (v == true) 1 else 0, want)
            }
            if (!ok) return false
        }
        // dragonslayer: Dragon Slayer's saved flags (ship, memorized, repaired, ned, poured), kept in QuestData rather than
        // attributes or varps; QuestData compares names by identity, so the key is interned
        (c["dragonslayer"] as? Map<String, Any?>)?.forEach { (k, want) -> if (p.savedData.questData.getDragonSlayerAttribute(k.intern()) != want) return false }
        // weight: what the player carries and wears, in whole kilograms rounded up (Murphy dives with 27 kg at most)
        c["weight"]?.let { if (!inRange(kotlin.math.ceil(p.settings.weight).toInt(), it)) return false }
        // follower: a pet or familiar following the player (Murphy will not dive with one)
        (c["follower"] as? Boolean)?.let { if ((p.familiarManager.familiar?.isActive == true) != it) return false }
        // swamp_rope: the rope tied in Lumbridge Swamp's dark hole, kept in the player's global data
        (c["swamp_rope"] as? Boolean)?.let { if (p.savedData.globalData.hasTiedLumbridgeRope() != it) return false }
        (c["varp"] as? Map<String, Any?>)?.forEach { (k, r) -> if (!inRange(getVarp(p, k.toInt()), r)) return false }
        (c["varbit"] as? Map<String, Any?>)?.forEach { (k, r) -> if (!inRange(getVarbit(p, k.toInt()), r)) return false }
        (c["varpbit"] as? List<List<Any?>>)?.forEach { (v, bit, want) -> if (((getVarp(p, num(v)!!) shr num(bit)!!) and 1) != num(want)) return false }
        (c["has"] as? List<Any?>)?.forEach { if (count(p, spec(it), setOf("inv", "worn")) < spec(it).count) return false }
        // lacks: nowhere, the bank included (an item in the bank is fetched, not obtained again)
        (c["lacks"] as? List<Any?>)?.forEach { val s = spec(it); if (count(p, Spec(s.item, s.id, s.count, false, s.alt, null, null, null), setOf("inv", "worn", "bank")) > 0) return false }
        (c["worn"] as? List<Any?>)?.forEach { val s = spec(it); if (count(p, Spec(s.item, s.id, s.count, true, s.alt, null, null, null), setOf("worn")) < 1) return false }
        (c["area"] as? List<Any?>)?.let { a ->
            val (x1, y1) = local(p, num(a[0])!!, num(a[1])!!)
            val (x2, y2) = local(p, num(a[2])!!, num(a[3])!!)
            val l = p.location
            if (l.x < minOf(x1, x2) || l.x > maxOf(x1, x2) || l.y < minOf(y1, y2) || l.y > maxOf(y1, y2) || (a.size > 4 && num(a[4]) != l.z)) return false
        }
        (c["near"] as? Map<String, Any?>)?.let { n ->
            val r = num(n["radius"]) ?: 10
            val name = n["npc"]?.toString()?.substringAfterLast('/')?.replace('-', ' ')
            if (name != null && RegionManager.getLocalNPCs(p.location, r).none { it.name.equals(name, true) || it.getShownNPC(p).name.equals(name, true) }) return false // or the form this player is shown (a varbit child)
            // loc: an object of that name (the fire just lit); item: one on the ground this player can see
            val loc = n["loc"]?.toString()?.substringAfterLast('/')?.replace('-', ' ')
            if (loc != null && (-r..r).none { dx -> (-r..r).any { dy -> RegionManager.getObject(p.location.x + dx, p.location.y + dy, p.location.z)?.getChild(p)?.name.equals(loc, true) } }) return false
            n["item"]?.let { i -> if (core.game.node.item.GroundItemManager.getItems().toTypedArray().none { g -> g != null && g.id == num(i) && g.location.withinDistance(p.location, r) && (!g.isPrivate || g.droppedBy(p)) }) return false }
        }
        // unarmed: nothing worn or carried that Entrana refuses (weapons, armour, a familiar), as the law rift checks it
        // level: a skill's current level (drained or boosted), e.g. the prayer points Rum Deal's blessing needs
        (c["level"] as? Map<String, Any?>)?.forEach { (k, r) -> if (!inRange(Skills.SKILL_NAME.indexOfFirst { it.equals(k, true) }.let { if (it < 0) 0 else if (it == Skills.PRAYER) p.skills.prayerPoints.toInt() else p.skills.getLevel(it) }, r)) return false }
        // loc: the object this player is shown at a tile, by id (a rope another player tied to Watchtower's branch)
        (c["loc"] as? Map<String, Any?>)?.let { l ->
            val (x, y) = local(p, num(l["x"])!!, num(l["y"])!!)
            val (z, id) = (num(l["z"]) ?: 0) to num(l["id"])!!
            if (RegionManager.getObject(x, y, z, id) == null && RegionManager.getObject(x, y, z)?.getChild(p)?.id != id) return false
        }
        (c["unarmed"] as? Boolean)?.let { if (core.cache.def.impl.ItemDefinition.canEnterEntrana(p, true) != it) return false }
        (c["any"] as? List<Map<String, Any?>>)?.let { any -> if (any.none { holds(p, it, stage) }) return false }
        (c["not"] as? Map<String, Any?>)?.let { if (holds(p, it, stage)) return false }
        return true
    }

    @Suppress("UNCHECKED_CAST")
    private fun maxStage(c: Map<String, Any?>?): Int {
        if (c == null) return Int.MAX_VALUE
        c["stage"]?.let { r -> return if (r is List<*>) num(r[1])!! else num(r)!! }
        (c["any"] as? List<Map<String, Any?>>)?.let { return it.maxOf { a -> maxStage(a) } }
        return Int.MAX_VALUE
    }

    /** The last value of the saved attribute [key] (a part's `progress`) that [c] holds at. */
    private fun maxProgress(c: Map<String, Any?>?, key: String): Int = when (val r = (c?.get("attribute") as? Map<*, *>)?.get(key)) {
        is List<*> -> num(r[1])!!
        is Number -> r.toInt()
        else -> Int.MAX_VALUE
    }

    /** The last stage an item is needed at: its own "until", else the highest stage of the steps that use it (by id or
     *  name, in a step's or a leg's items or has/lacks); an item no step mentions is needed throughout. */
    @Suppress("UNCHECKED_CAST")
    internal fun neededUntil(raw: Any?, steps: List<Map<String, Any?>>, last: (Map<String, Any?>?) -> Int = ::maxStage): Int {
        (raw as? Map<*, *>)?.get("until")?.let { return num(it)!! }
        val s = spec(raw)
        val ids = (listOf(s) + s.alt).mapNotNull { it.id }.toSet(); val names = (listOf(s) + s.alt).map { it.item.lowercase() }.toSet()
        fun mentions(v: Any?): Boolean = when (v) {
            is Map<*, *> -> (num(v["id"])?.let { it in ids } ?: false) || (v["item"]?.toString()?.lowercase() in names) || v.values.any { mentions(it) }
            is List<*> -> v.any { mentions(it) }
            is String -> v.lowercase() in names
            else -> false
        }
        val using = steps.filter { st -> listOf(st["items"], st["when"], (st["route"] as? List<*>)?.map { (it as? Map<*, *>)?.get("items") }).any { mentions(it) } }
        if (using.isEmpty()) return Int.MAX_VALUE
        return using.maxOf { last(it["when"] as? Map<String, Any?>) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun steps(g: JSONObject) = (g["steps"] as List<Map<String, Any?>>)

    @Suppress("UNCHECKED_CAST")
    internal fun current(p: Player, steps: List<Map<String, Any?>>, stage: Int): Pair<Int, List<Map<String, Any?>>> {
        val optional = ArrayList<Map<String, Any?>>()
        for ((i, s) in steps.withIndex()) {
            if (!holds(p, s["when"] as? Map<String, Any?>, stage)) continue
            if (s["optional"] == true && steps.drop(i + 1).any { it["optional"] != true && holds(p, it["when"] as? Map<String, Any?>, stage) }) { optional.add(s); continue }
            return i to optional
        }
        // a stage no step names (a passing stage in the quest's code, or a restored account): the step for the stage below
        for (below in stage - 1 downTo 0) {
            val i = steps.indexOfFirst { it["optional"] != true && it["kind"] != "recovery" && holds(p, it["when"] as? Map<String, Any?>, below) }
            if (i >= 0) return i to optional
        }
        return -1 to optional
    }

    // ---- route legs (LostCity's nextLeg) ----
    private const val ROUTE_NEAR = 32
    private const val LEG_AREA = 64
    private fun tile(t: Any?): IntArray? = (t as? Map<*, *>)?.let { intArrayOf(num(it["x"]) ?: return null, num(it["y"]) ?: return null, num(it["z"]) ?: 0) }

    @Suppress("UNCHECKED_CAST")
    private fun nextLeg(p: Player, s: Map<String, Any?>, stage: Int): Int {
        val legs = (s["route"] as? List<Map<String, Any?>>).orEmpty()
        val me = intArrayOf(p.location.x, p.location.y, p.location.z)
        val close = { a: IntArray, b: IntArray -> a[2] == b[2] && cheb(a[0], a[1], b[0], b[1]) <= ROUTE_NEAR }
        for (i in legs.indices.reversed()) {
            val leg = legs[i]
            val after = tile(legs.getOrNull(i + 1)?.get("target")) ?: tile(s["target"])
            val lt = tile(leg["target"])
            val done = if (leg["done"] != null) holds(p, leg["done"] as Map<String, Any?>, stage) else after != null && lt != null && !close(lt, after) && close(me, after)
            if (done) return i + 1
        }
        val side = { t: IntArray -> "${t[2]}|${if (t[1] >= 6400) 1 else 0}" }
        val near = { t: IntArray -> side(t) == side(me) && cheb(t[0], t[1], me[0], me[1]) <= LEG_AREA }
        val on = legs.indexOfFirst { l -> tile(l["target"])?.let(near) == true }
        if (on == -1 && tile(s["target"])?.let(near) == true) return legs.size
        return max(0, on)
    }

    private fun at(t: Map<*, *>) = "${t["name"]?.let { "$it " } ?: ""}${t["x"]},${t["y"]},${t["z"] ?: 0}"
    private fun target(t: Map<*, *>) = linkedMapOf("kind" to when { t["npc"] != null -> "npc"; t["loc"] != null -> "object"; t["obj"] != null -> "item"; else -> "tile" },
        "name" to t["name"], "slug" to (t["npc"] ?: t["loc"] ?: t["obj"]), "x" to t["x"], "y" to t["y"], "z" to (t["z"] ?: 0)).apply { if (t["spawned"] == true) put("spawned", true) }
    private fun distance(p: Player, t: Any?): Int? = tile(t)?.let { if (it[2] == p.location.z) cheb(it[0], it[1], p.location.x, p.location.y) else null }
    private fun line(s: Map<String, Any?>) = "${if (s["optional"] == true) "(optional) " else ""}${s["text"]}${(s["target"] as? Map<*, *>)?.let { " @ ${at(it)}" } ?: ""}"

    @Suppress("UNCHECKED_CAST")
    /** A guide's {attr:name} written as this player's saved value (a per-player answer the quest's code keeps), blank if unset. */
    internal fun fill(p: Player, v: Any?): Any? = when (v) {
        is String -> ATTR.replace(v) { p.getAttribute<Any?>(it.groupValues[1], null)?.toString() ?: "" }
        is Map<*, *> -> v.mapValues { fill(p, it.value) }
        is List<*> -> v.map { fill(p, it) }
        else -> v
    }
    private val ATTR = Regex("""\{attr:([^}]+)}""")

    /** A guide's tile of a map the player stands in a copy of (a per-player instance: Death to the Dorgeshuun's store
     *  rooms, a Cabin Fever ship), as that copy's tile; a guide writes the map's own tiles. Any other tile is as written. */
    internal fun local(p: Player, x: Int, y: Int): Pair<Int, Int> {
        val here = p.location.region as? DynamicRegion ?: return x to y
        val dx = here.baseLocation.x - (((here.regionId shr 8) and 0xFF) shl 6)
        val dy = here.baseLocation.y - ((here.regionId and 0xFF) shl 6)
        val there = RegionManager.forId((((x + dx) shr 6) shl 8) or ((y + dy) shr 6)) as? DynamicRegion ?: return x to y
        return if (there.regionId == (((x shr 6) shl 8) or (y shr 6))) (x + dx) to (y + dy) else x to y
    }

    @Suppress("UNCHECKED_CAST")
    private fun inCopy(p: Player, s: Map<String, Any?>): Map<String, Any?> {
        if (p.location.region !is DynamicRegion) return s
        val moved = { t: Any? -> (t as? Map<String, Any?>)?.let { m -> val x = num(m["x"]); val y = num(m["y"])
            if (x == null || y == null) m else local(p, x, y).let { (lx, ly) -> m + mapOf("x" to lx, "y" to ly) } } }
        return s + listOfNotNull(s["target"]?.let { "target" to moved(it) },
            (s["route"] as? List<Map<String, Any?>>)?.let { legs -> "route" to legs.map { l -> l["target"]?.let { l + ("target" to moved(it)) } ?: l } })
    }

    private fun view(p: Player, written: Map<String, Any?>, stage: Int): Map<String, Any?> {
        val s = inCopy(p, written)
        val legs = (s["route"] as? List<Map<String, Any?>>).orEmpty()
        val n = nextLeg(p, s, stage)
        val leg = legs.getOrNull(n)
        val out = linkedMapOf<String, Any?>("id" to s["id"], "text" to s["text"])
        (s["target"] as? Map<*, *>)?.let { out["target"] = target(it) }
        // expect, fight and judgement are for a script running the guide (wiki/GUIDES.md); clicks written in a guide are a fixed sequence
        // input is the value an input box the step opens is answered with ("Enter amount:")
        for (k in listOf("kind", "action", "dialogue", "input", "clicks", "expect", "repeat", "fight", "judgement")) s[k]?.let { out[k] = it }
        if (leg != null) out["next"] = linkedMapOf<String, Any?>("leg" to n + 1, "of" to legs.size).apply {
            leg["text"]?.let { put("text", it) }
            (leg["target"] as? Map<*, *>)?.let { put("target", target(it)); put("distance", distance(p, it)) }
            for (k in listOf("action", "dialogue", "input", "note")) leg[k]?.let { put(k, it) }
        }
        // by a setting of the Temple of Light the server can solve for this player (Mourning's End Part II): the next
        // pillar to change, with its tile and what to put in it or which way to turn it
        (s["light"] as? String)?.let { content.quest.mourningsendpartii.LightTemple.nextMove(p, it) }?.let { out["light_next"] = it }
        // by a trap floor with this player's own safe tiles (the Underground Pass grid): the tiles to step on, for the
        // client to highlight
        val spots = listOfNotNull(tile(s["target"]), tile(leg?.get("target")), p.location.let { intArrayOf(it.x, it.y, it.z) })
        val safe = platform.agent.nav.Collision.NEVER_WALKED.filter { n -> n.safe != null && spots.any { n.near(it[0], it[1], it[2], 15) } }
            .flatMap { it.safe!!(p) }.sortedWith(compareByDescending<core.game.world.map.Location> { it.x }.thenBy { it.y })
        if (safe.isNotEmpty()) out["safe_tiles"] = safe.map { linkedMapOf("x" to it.x, "y" to it.y, "z" to it.z) }
        // by a puzzle whose answer the server holds for this player (the pyramid's tile door in Icthlarin's Little
        // Helper): the interface components still to click
        if (s["puzzle"] == "icthlarin-tile-door") content.quest.icthlarinslittlehelper.IcthlarinListeners.puzzleClicks(p)?.let { out["clicks"] = it }
        // the Burgher's call during the jester's show in The Fremennik Isles: the control that answers it
        // Oaknock's machine in The Eyes of Glouphrie: the disc clicks that open this player's lock or start the machine
        if (s["puzzle"] == "eyes-oaknock") content.quest.eyesofglouphrie.OaknockMachine.puzzleClicks(p)?.let { out["clicks"] = it }
        // Eagles' Peak's three feather caves and the stone door: the next objects to click or use an item on
        if (s["puzzle"] == "eagles-peak") content.quest.EaglesPeak.puzzleClicks(p)?.let { out["clicks"] = it; out.remove("action"); out.remove("target") } // the clicks name each cave's tiles
        // Yewnock's machine and the storeroom's monoliths in The Path of Glouphrie: the discs to insert, the pushes to make
        if (s["puzzle"] == "pog-machine") content.quest.pathofglouphrie.YewnockMachine.clicks(p)?.let { out["clicks"] = it }
        if (s["puzzle"] == "pog-monoliths") content.quest.pathofglouphrie.PathOfGlouphrieListeners.monolithClicks(p)?.let { out["clicks"] = it }
        // the cell's tumbler lock in King's Ransom, while it is on screen
        if (s["puzzle"] == "kings-ransom-lock") content.quest.kingsransom.KingsRansomListeners.lockClicks(p)?.let { out["clicks"] = it }
        // the torn page of The Slug Menace: the control that brings the next fragment home
        if (s["puzzle"] == "slug-page") content.quest.slugmenace.FragmentPuzzle.puzzleClicks(p)?.let { out["clicks"] = it }
        // where Bob the cat wanders today in A Tail of Two Cats: his live tile is the step's target, for travel to walk to
        if (s["puzzle"] == "twocats-bob") out["target"] = content.quest.tailoftwocats.TwoCatsBob.target()
        // where the Draugen hides for this player in The Fremennik Trials ("x,y", chosen by the talisman's first Locate)
        if (s["puzzle"] == "fremtrials-draugen") p.getAttribute<Any?>("fremtrials:draugen-loc", null)?.toString()?.split(",")?.mapNotNull { it.trim().toIntOrNull() }
            ?.takeIf { it.size == 2 }?.let { (x, y) -> out["target"] = linkedMapOf("kind" to "tile", "name" to "the Draugen's hiding place", "x" to x, "y" to y, "z" to 0) }
        // the balloon flight in Enlightened Journey (and each route it unlocks): the next control on the route's known answer
        // Fairytale II's four codes at the fairy ring: the dial to turn, or the teleport, toward the next code
        if (s["puzzle"] == "fairytale2-rings") content.quest.fairytale.FairytaleII.puzzleClicks(p)?.let { out["clicks"] = it }
        if (s["puzzle"] == "balloon-flight") content.travel.BalloonFlightInterface.puzzleClicks(p)?.let { out["clicks"] = it }
        // the witch's piano tune in Grim Tales: the next key to press
        if (s["puzzle"] == "grimtales-piano") content.quest.grimtales.GrimTalesListeners.puzzleClicks(p)?.let { out["clicks"] = it }
        // Defender of Varrock: the next object on the zombies' trail, or the descendant who names the Fitzharmons
        if (s["puzzle"] == "defender-varrock") content.quest.defenderofvarrock.DefenderListeners.puzzleAnswer(p)?.let { out["answer"] = it }
        if (s["puzzle"] == "fremisles-jester") content.quest.thefremennikisles.JesterShow.puzzleClicks(p)?.let { out["clicks"] = it }
        // Olaf's Quest: the picture wall's levers, and the gate's lock that fits the key the player carries
        if (s["puzzle"] == "olaf-wall") content.quest.olafsquest.OlafsQuestListeners.puzzleClicks(p)?.let { out["clicks"] = it }
        if (s["puzzle"] == "olaf-lock") content.quest.olafsquest.OlafsQuestListeners.lockClicks(p)?.let { out["clicks"] = it }
        // Cold War's secret greeting: this player's three penguin emotes, in order
        if (s["puzzle"] == "coldwar-greeting") content.quest.coldwar.Greeting.puzzleClicks(p)?.let { out["clicks"] = it }
        // the Tyras Camp catapult's builder and its test shots (Catapult Construction)
        if (s["puzzle"] == "catcon-repair") content.quest.catapultconstruction.CatapultBuilder.puzzleClicks(p)?.let { out["clicks"] = it }
        if (s["puzzle"] == "catcon-fire") content.quest.catapultconstruction.CatapultTesting.puzzleClicks(p)?.let { out["clicks"] = it }
        // the press's junction box in Elemental Workshop II: the pipe ends still to click
        if (s["puzzle"] == "ew2-junction-box") content.quest.elementalworkshop2.JunctionBoxInterface.puzzleClicks(p)?.let { out["clicks"] = it }
        if (s["puzzle"] == "summer-emotes") content.quest.spiritofsummer.SpiritFarm.puzzleClicks(p)?.let { out["clicks"] = it } // academy: Spirit of Summer's ring gestures
        if (s["puzzle"] == "dream-armament") content.quest.dreammentor.DreamArmament.puzzleClicks(p)?.let { out["clicks"] = it } // academy: Dream Mentor
        // Tower of Life's machines: the next valve, lever, piece or bar
        (s["puzzle"] as? String)?.takeIf { it.startsWith("tol-") }?.let { content.quest.toweroflife.TowerOfLifePuzzles.puzzleClicks(p, it) }?.let { out["clicks"] = it }
        // the tunnels under TzHaar City (TokTz-Ket-Dill): each damage still to fix, with the material it takes
        if (s["puzzle"] == "toktz-repairs") content.quest.toktzketdill.TokTzKetDillListeners.puzzleRepairs(p)?.let { out["repairs"] = it }
        // Rogue Trader's casket lock (Runedoku), once it is open: its buttons replace the step's own act, which would
        // close the lock and deal a new grid
        if (s["puzzle"] == "runedoku") content.area.alkharid.Runedoku.puzzleClicks(p)?.let { out["clicks"] = it; out.remove("action"); out.remove("target") }
        // Ghosts Ahoy's model ship: while its flag is not this player's wreck's, the step's act is the next dye to use
        // on it and the part to pick, instead of the talk the step ends with
        if (s["puzzle"] == "ahoy-flag") content.quest.ghostsahoy.GhostsAhoy.flagMove(p)?.let { out.putAll(it); out.remove("target") }
        // Death to the Dorgeshuun's store rooms: the guard to deal with, where to stand, and when to go or wait
        if (s["puzzle"] == "dttd-guards") content.quest.deathtothedorgeshuun.DttdStoreroom.guideMove(p)?.let { out.remove("action"); out.remove("target"); out.remove("dialogue"); out.putAll(it) }
        // Kennith's Concerns: the lure's next walk (a villager to gather, the church, out of it), then Kimberly
        if (s["puzzle"] == "kennith-lure") content.quest.kennith.WitchavenLure.move(p)?.let { out.putAll(it) }
        // The Giant Dwarf's company orders: the ore or bars of the order in hand, to fetch before the talk that delivers
        if (s["puzzle"] == "giantdwarf-order") content.quest.thegiantdwarf.TradeTasks.orderItems(p)?.let { out["items"] = it }
        // As a First Resort: a pool's fire pit, its missing fuels then the tinderbox
        (s["puzzle"] as? String)?.takeIf { it.startsWith("afr-") }?.let { content.quest.asafirstresort.AsAFirstResort.poolClicks(p, it.removePrefix("afr-")) }?.let { out["clicks"] = it; out.remove("action") }
        // Dealing with Scabaras: the smelly crate, step by step (Abigail's crate, the bronze distressed and put in)
        if (s["puzzle"] == "scab-golem") content.quest.scabaras.ScabarasStorehouse.golemMove(p)?.let { m -> out.remove("action"); out.remove("target"); out.remove("dialogue"); if (m.containsKey("clicks")) out.remove("action"); out.putAll(m) }
        if (s["puzzle"] == "scab-notes") content.quest.scabaras.ScabarasListeners.notesMove(p)?.let { out.remove("action"); out.remove("target"); out.putAll(it) }
        if (s["puzzle"] == "scab-crate") content.quest.scabaras.DealingWithScabaras.crateMove(p)?.let { out.remove("action"); out.remove("target"); out.putAll(it) }
        // the player's own pet as the target, by whatever it is called now (RFD's cat turns into a hellcat after seven hell-rats)
        if (s["puzzle"] == "own-pet") p.familiarManager.familiar?.takeIf { it.isActive }?.let { f ->
            out["target"] = linkedMapOf("name" to f.name, "x" to f.location.x, "y" to f.location.y, "z" to f.location.z) }
        // Kennith's Concerns' first cavern: the wooden door, the villagers' turns, the weak wall, the lever
        if (s["puzzle"] == "kennith-cavern") content.quest.kennith.KennithMine.cavernMove(p)?.let { out.remove("action"); out.remove("target"); out.putAll(it) }
        // The Feud's blackjack: Knock-Out the lured villager where no other sees, else lead him somewhere none does
        if (s["puzzle"] == "feud-blackjack") content.quest.thefeud.FeudListeners.blackjackMove(p)?.let { out.remove("action"); out.remove("target"); out.putAll(it) }
        if (s["puzzle"] == "glod") content.quest.grimtales.GlodCloud.move(p)?.let { out.remove("action"); out.remove("target"); out.putAll(it) }
        // RFD's stew: a dose at a time to Dave's recipe, then to Dave (whose tile the step keeps unless the move names another)
        if (s["puzzle"] == "rfd-stew") content.quest.recipefordisaster.EvilDave.stewMove(p)?.let { m -> out.remove("action"); if (m.containsKey("target") || (m["action"] as Map<*, *>).let { it.containsKey("on") || it.containsKey("item") }) out.remove("target"); out.remove("dialogue"); out.putAll(m) }
        // RFD's spices: a shaker a hell-rat dropped, picked up, else the cat after the hell-rats
        if (s["puzzle"] == "rfd-spices") content.quest.recipefordisaster.EvilDave.spiceMove(p)?.let { out.remove("action"); out.remove("target"); out.remove("dialogue"); out.putAll(it) }
        // a wandering NPC (Unferth round his house's rooms): the target's tile is where the one by that name near it stands
        // now, and the trip ends on it, so it goes through the doors to him (a tile beside him was behind a wall)
        if (s["puzzle"] == "live-npc") (out["target"] as? Map<*, *>)?.let { t ->
            val name = t["name"] as? String ?: return@let
            val at = core.game.world.map.Location.create((t["x"] as? Number ?: return@let).toInt(), (t["y"] as Number).toInt(), (t["z"] as? Number)?.toInt() ?: 0)
            // one that moves between places (Islwyn and Eluned in Isafdar) is looked for at the written target's `also` tiles too
            val also = ((s["target"] as? Map<*, *>)?.get("also") as? List<*>).orEmpty().mapNotNull { (it as? List<*>)?.let { l -> core.game.world.map.Location.create(num(l[0])!!, num(l[1])!!, num(l.getOrNull(2)) ?: 0) } }
            (listOf(at) + also).firstNotNullOfOrNull { spot -> core.game.world.map.RegionManager.getLocalNPCs(spot, 12).filter { it.name.equals(name, true) && it.isActive && it.location.z == spot.z }
                .minByOrNull { it.location.getDistance(spot) } }?.let { n -> out["target"] = LinkedHashMap(t) + mapOf("x" to n.location.x, "y" to n.location.y, "exact" to true) }
        }
        // The Tale of the Muspah: the way through the player's copy of the caves, the fire rafts' next move, Jhallan led to his rest
        when (s["puzzle"]) {
            "muspah-in" -> content.quest.taleofthemuspah.MuspahCave.wayIn(p)
            "muspah-out" -> content.quest.taleofthemuspah.MuspahCave.wayOut(p)
            "muspah-rafts" -> content.quest.taleofthemuspah.MuspahCave.raftMove(p)
            "muspah-rest" -> content.quest.taleofthemuspah.MuspahListeners.restMove(p)
            else -> null
        }?.let { out.remove("action"); out.remove("target"); out.remove("dialogue"); out.putAll(it) }
        // The Curse of Arrav: the vault's code, as this player's code key and decoder strips read
        if (s["puzzle"] == "coa-keypad") out["input"] = content.quest.curseofarrav.Heist.code(p)
        // Legacy of Seergaze: the bodyguard still standing, and which of the fight's two weapons he does not pray against
        if (s["puzzle"] == "seergaze-guards") content.quest.legacyofseergaze.SeergazeScenes.openGuard(p, (s["fight"] as Map<*, *>)["switch"] as Map<*, *>)?.let { out["fight"] = it; out.remove("action"); out.remove("target") }
        // TokTz-Ket-Dill: a pickaxe until its armour breaks, then a crushing weapon
        if (s["puzzle"] == "toktz-dill") content.quest.toktzketdill.DillTunnels.nextBlow(p, (s["fight"] as Map<*, *>)["switch"] as Map<*, *>)?.let { out["fight"] = it; out.remove("action"); out.remove("target") }
        // While Guthix Sleeps: the prayer against the Balance Elemental's form, the weapon a tormented demon does not pray against
        if (s["puzzle"] == "wgs-temple") content.quest.whileguthixsleeps.WgsFights.nextBlow(p, (s["fight"] as Map<*, *>)["switch"] as Map<*, *>)?.let { out["fight"] = it; out.remove("action"); out.remove("target") }
        // Death Plateau: Harold's bet, by what he holds now
        if (s["puzzle"] == "dp-bet") out["input"] = content.quest.deathplateau.HaroldDialogueFile.bet(p)
        // As a First Resort: the kebbit hunt's next move (deadfall, bait, lure, fetch, wait by the trap)
        if (s["puzzle"] == "contact-traps") content.quest.contact.ContactTunnels.trapMove(p)?.let { out.remove("action"); out.remove("target"); out.putAll(it) }
        if (s["puzzle"] == "afr-kebbits")content.quest.asafirstresort.AsAFirstResortListeners.kebbitMove(p)?.let { out.remove("action"); out.remove("target"); out.putAll(it) }
        if (s["puzzle"] == "afr-birds" || s["puzzle"] == "afr-platypodes") content.quest.asafirstresort.AsAFirstResortListeners.lureMove(p, s["puzzle"] == "afr-birds")?.let { out.remove("action"); out.remove("target"); out.putAll(it) }
        // Death Plateau: the stone balls still to take and put on their plates
        if (s["puzzle"] == "dp-balls") content.quest.deathplateau.DeathPlateauInteractionListener.ballClicks(p)?.let { out["clicks"] = it; out.remove("action") }
        // A Soul's Bane: the fear room's hole the reaper hides in, or the reaper
        if (s["puzzle"] == "soulsbane-fear") content.quest.asoulsbane.TolnasRift.fearClicks(p)?.let { out["clicks"] = it; out.remove("action"); out.remove("target") }
        if (s["puzzle"] == "soulsbane-confusion") content.quest.asoulsbane.TolnasRift.realBeast(p)?.let { out.putAll(it) }
        // Shades of Mort'ton: the temple wall section still to raise
        if (s["puzzle"] == "mortton-altar") content.minigame.shadesofmortton.MorttonTemple.altarMove(p)?.let { out.putAll(it) }
        if (s["puzzle"] == "slice-tunnel") content.quest.anothersliceofham.SliceInstances.tunnelMove(p)?.let { out.remove("action"); out.remove("target"); out.remove("dialogue"); out.putAll(it) }
        if (s["puzzle"] == "sigmund") content.quest.anothersliceofham.SliceInstances.sigmundMove(p)?.let { out.remove("action"); out.remove("target"); out.putAll(it) }
        if (s["puzzle"] == "slice-snipers") content.quest.anothersliceofham.SliceInstances.sniperMove(p)?.let { out.remove("action"); out.remove("target"); out.putAll(it) }
        if (s["puzzle"] == "shades-cremate") content.minigame.shadesofmortton.MorttonPyres.cremateMove(p)?.let { out.remove("action"); out.remove("target"); out.putAll(it) }
        if (s["puzzle"] == "mortton-walls") content.minigame.shadesofmortton.MorttonTemple.nextWall(p)?.let { out["clicks"] = it; out.remove("action") }
        // Sheep Herder: where to stand and Prod this flock's sheep, then the feed in the pen, then its bones to burn
        if (s["puzzle"]?.toString()?.startsWith("sheep-") == true) content.quest.sheepherder.SheepHerding.move(p, s["puzzle"].toString().removePrefix("sheep-"))?.let { out.putAll(it) }
        // In Pyre Need: the lair's caves come in a new order each visit; the way on to this step's tree, then the tree
        if (s["puzzle"]?.toString()?.startsWith("phoenix-") == true) content.quest.inpyreneed.PhoenixLair.let { lair ->
            (0..4).firstOrNull { lair.treeName(it) == s["puzzle"].toString().removePrefix("phoenix-") }?.let { lair.treeMove(p, it) }?.let { out.putAll(it) } }
        if (s["puzzle"] == "phoenix-roost") content.quest.inpyreneed.PhoenixLair.roostMove(p)?.let { out.putAll(it) } // the weave and the light, in the roost
        // Ratcatchers' mansion: the cat after a party rat in reach, else on toward the next a few tiles at a time unseen
        if (s["puzzle"] == "ratcatchers-mansion") content.quest.ratcatchers.Mansion.move(p)?.let { out.remove("action"); out.remove("target"); out.remove("dialogue"); out.putAll(it) }
        // the snake charm's tune in Ratcatchers: page by page, the note to play
        if (s["puzzle"] == "ratcatchers-flute") content.quest.ratcatchers.RatcatchersFlute.puzzleClicks(p)?.let { out["clicks"] = it }
        // Swept Away: the sand lines to sweep, the menagerie's moves and the crates' right labels
        if (s["puzzle"]?.toString()?.startsWith("swept-") == true) content.quest.sweptaway.SweptAwayListeners.puzzleClicks(p, s["puzzle"].toString())?.let { out["clicks"] = it }
        // items a move named (the crate's bronze, a spare load of pyre logs) reported like the step's own: carried, in the
        // bank or missing, so a runner fetches banked ones (a bare spec read as carried and was never withdrawn)
        (out["items"] as? List<*>)?.let { l -> out["items"] = l.map { if (it is Map<*, *> && !it.containsKey("status")) report(p, it) else it } }
        // an open puzzle the server holds the answer to: the next slots to click (solve_puzzle plays them all)
        Puzzles.hint(p)?.let { out["puzzle"] = it }
        @Suppress("UNCHECKED_CAST")
        return fill(p, out) as Map<String, Any?>
    }

    private fun levelOf(p: Player, skill: String): Int = Skills.SKILL_NAME.indexOfFirst { it.equals(skill, true) || (skill.equals("runecraft", true) && it == "Runecrafting") }.let { if (it < 0) 0 else p.skills.getStaticLevel(it) }

    // ---- the tools ----

    /** Every quest with the player's state; with [parts], a quest whose guide is in parts is a row for each part instead (the client's list). */
    fun list(p: Player, parts: Boolean = false): Map<String, Any?> {
        val all = Quests.values().map { q ->
            val st = stage(p, q)
            mapOf("quest" to q.questName, "slug" to "quest/${slug(q)}", "state" to state(st), "stage" to st, "implemented" to implemented(q),
                "helper" to guide(slug(q), p.username)?.let { if (it["verified"] != null && it["verified"] != false) "verified" else "unverified" })
        }
        return mapOf("player" to p.username, "questPoints" to p.questRepository.points, "done" to all.count { it["state"] == "done" },
            "inProgress" to all.count { it["state"] == "in progress" }, "quests" to if (!parts) all else Quests.values().zip(all).flatMap { (q, row) ->
                val s = slug(q)
                parts(guide(s, p.username)).mapIndexed { i, part ->
                    row + mapOf("quest" to part["name"], "of" to q.questName, "n" to i + 1, "state" to partState(p, guide("$s#${part["id"]}", p.username)!!, stage(p, q)))
                }.ifEmpty { listOf(row) }
            })
    }

    @Suppress("UNCHECKED_CAST")
    fun helper(p: Player, name: String): Map<String, Any?> {
        val (q, slug) = named(name, p.username)
        val found = guide(slug, p.username)
        val part = found?.get("part") != null
        if (q == null && found == null) throw noQuest(name)
        val st = q?.let { stage(p, it) } ?: 0
        val state = if (part) partState(p, found!!, st) else if (q != null) state(st) else looseState(p, found!!)
        val head = if (part) linkedMapOf<String, Any?>("quest" to found!!["name"], "of" to q!!.questName, "slug" to "quest/${slug(q)}", "state" to state, "stage" to st, "completeAt" to 100)
            else if (q != null) linkedMapOf<String, Any?>("quest" to q.questName, "slug" to "quest/$slug", "state" to state, "stage" to st, "completeAt" to 100, "journal" to journal(q, st))
            else linkedMapOf<String, Any?>("quest" to found!!["name"], "slug" to found["quest"], "state" to state).apply { (found["counter"] as? Map<String, Any?>)?.let { put("completions", counter(p, it)) } }
        if (q != null && !implemented(q)) head["note"] = "this quest is not implemented on this world"
        val g = found ?: return head + mapOf("helper" to null, "note" to (head["note"] ?: "no step guide for this quest yet; the journal text above is what the game says"))
        val req = (g["requirements"] as? Map<String, Any?>).orEmpty()
        val steps = steps(g)
        val (index, optional) = if (state == "done") -1 to emptyList() else current(p, steps, st)
        val step = steps.getOrNull(index)
        if (part && step == null && state != "done") head["note"] = head["note"] ?: "this part opens once the other parts among its requirements are finished"
        // how far a quest is, and the last such value a condition holds at: its stage, or a part's own saved progress
        val key = g["progress"] as? String
        val now = if (key != null) (p.getAttribute<Any?>(key, null) as? Number)?.toInt() ?: 0 else st
        val last: (Map<String, Any?>?) -> Int = if (key != null) { c -> maxProgress(c, key) } else ::maxStage
        val leg = step?.let { (it["route"] as? List<Map<String, Any?>>)?.getOrNull(nextLeg(p, it, st)) }
        // Fairytale I's three items are rolled per account from Mortifer's list: the step names the account's own
        val rolled = if (step?.get("puzzle") == "fairytale1-items") content.quest.fairytale.FairytaleI.servedItems(p) else emptyList()
        val items = ((leg?.get("items") as? List<Any?>).orEmpty() + (step?.get("items") as? List<Any?>).orEmpty() + rolled).map { report(p, it) }
        // only what is still needed from this stage on: an item stops being listed once no step at or past the stage uses it
        val required = if (state == "done") emptyList() else (req["items"] as? List<Any?>).orEmpty()
            .filter { neededUntil(it, steps, last) >= now && ((it as? Map<*, *>)?.get("spent") as? Map<String, Any?>)?.let { c -> holds(p, c, st) } != true }
            .map { report(p, it).toMutableMap().apply { neededUntil(it, steps, last).takeIf { u -> u != Int.MAX_VALUE && !part }?.let { u -> put("until", u) } } }
        val missing = (items + required).filter { it["ok"] == false }.distinctBy { it["item"] }.map { r ->
            "${r["item"]}${if ((r["need"] as Int) > 1) " x${r["need"]}" else ""}${if (r["worn"] == true) " (worn)" else ""}: have ${r["have"]}${if ((r["bank"] as Int) > 0) ", ${r["bank"]} in the bank" else ""}${r["from"]?.let { "; from $it" } ?: ""}"
        }
        // what the player already holds of the step's and the quest's items, and where: an agent skips fetching these
        val held = (items + required).filter { (it["have"] as Int) > 0 || (it["bank"] as Int) > 0 }.distinctBy { it["item"] }.map { r ->
            val at = listOfNotNull((r["have"] as Int).takeIf { it > 0 }?.let { "$it in your inventory or worn" }, (r["bank"] as Int).takeIf { it > 0 }?.let { "$it in your bank" })
            "${r["item"]}: ${at.joinToString(", ")}"
        }
        val current = step?.let { s ->
            view(p, s, st).toMutableMap().apply {
                put("n", (if (part) (g["order"] as List<*>).indexOf(s["id"]) else index) + 1); put("of", steps.size)
                if (!holds(p, s["when"] as? Map<String, Any?>, st)) put("approximate", "no step names stage $st; this is the step for the stage before it: check the journal")
                if (items.isNotEmpty()) put("items", items)
                for (k in listOf("teleports", "combat", "note")) s[k]?.let { put(k, fill(p, it)) }
                put("distance", distance(p, inCopy(p, s)["target"]))
            }
        }
        val byId = steps.associateBy { it["id"] }
        val seq = (g["order"] as? List<Any?>)?.mapNotNull { byId[it] } ?: steps
        val from = step?.let { seq.indexOf(it) } ?: -1
        return head + linkedMapOf(
            "verified" to (g["verified"] != null && g["verified"] != false),
            "step" to current,
            "optional" to optional.map { line(it) }.ifEmpty { null },
            "missing" to missing,
            "held" to held.ifEmpty { null },
            "requirements" to mapOf(
                "items" to required,
                "recommended" to (req["recommended"] as? List<Any?>).orEmpty().map { report(p, it) },
                "skills" to (req["skills"] as? Map<String, Any?>).orEmpty().map { (k, v) -> mapOf("skill" to k, "level" to v, "have" to levelOf(p, k), "ok" to (levelOf(p, k) >= num(v)!!)) },
                "quests" to (req["quests"] as? List<Any?>).orEmpty().map { r ->
                    // {quest, started: true}: one that only has to be under way
                    if (r is Map<*, *>) requiredQuest(p, r["quest"].toString()).let { q -> if (r["started"] == true) q + mapOf("need" to "started", "ok" to (q["state"] == "in progress" || q["state"] == "done")) else q }
                    else requiredQuest(p, r.toString())
                },
                "questPoints" to num(req["questPoints"])?.let { mapOf("need" to it, "have" to p.questRepository.points, "ok" to (p.questRepository.points >= it)) },
                "notes" to req["notes"]),
            "remaining" to if (state == "done" || step == null) emptyList() else seq.drop(from + 1).filter { it !== step && it["kind"] != "recovery" && last(it["when"] as? Map<String, Any?>) >= now }.map { line(it) },
            "differences" to g["differences"],
            "source" to g["source"],
        ).filterValues { it != null }
    }

    /** A guide with no quest behind it is over when its `complete` holds; with neither that nor a counter, when no step applies. */
    @Suppress("UNCHECKED_CAST")
    private fun looseState(p: Player, g: JSONObject): String {
        val done = (g["complete"] as? Map<String, Any?>)?.let { holds(p, it, 0) } ?: (g["counter"] == null && current(p, steps(g), 0).first == -1)
        return if (done) "done" else "in progress"
    }

    /** An activity's completions so far: its counter's value (a reward item's count, an attribute, a varbit or a varp). */
    private fun counter(p: Player, c: Map<String, Any?>): Int = when {
        c["item"] != null -> count(p, spec(c), setOf("inv", "worn", "bank"))
        c["attribute"] != null -> (p.getAttribute<Any?>(c["attribute"].toString(), null) as? Number)?.toInt() ?: 0
        c["varbit"] != null -> getVarbit(p, num(c["varbit"])!!)
        else -> getVarp(p, num(c["varp"])!!)
    }

    /** For the quest_step event: a key that changes when the step or its next leg does, and the compact view. */
    fun step(p: Player, watched: Pair<Quests?, String>): Pair<String, Map<String, Any?>> {
        val (q, slug) = watched
        val g = guide(slug, p.username)
        val st = q?.let { stage(p, it) } ?: 0
        val state = if (g?.get("part") != null) partState(p, g, st) else if (q != null) state(st) else g?.let { looseState(p, it) } ?: "done"
        val idx = if (state == "done" || g == null) -1 else current(p, steps(g), st).first
        val s = if (idx == -1) null else steps(g!!)[idx]
        val v = s?.let { view(p, it, st) }
        val leg = (v?.get("next") as? Map<*, *>)?.get("leg") ?: 0
        return "$st|${s?.get("id") ?: ""}|$leg" to (linkedMapOf<String, Any?>("quest" to (g?.takeIf { it["part"] != null }?.get("name") ?: q?.questName ?: g?.get("name")), "stage" to st, "state" to state, "step" to v) +
            (if (q != null && state != "done" && s == null) mapOf("journal" to journal(q, st)) else emptyMap()))
    }
}
