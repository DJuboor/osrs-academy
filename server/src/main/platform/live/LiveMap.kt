package platform.live

import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item

/**
 * The website's live map, five minutes behind (/api/map/players, /api/map/player): where everyone stood and how they
 * looked, sampled once a second, and each character's skills, worn items and backpack, sampled every [PANEL_MS] and
 * kept only when they changed. Nothing is served sooner than [DELAY_MS] after it happened, so the map shows the world
 * but never where to find someone now. A character who keeps their bank private (/bankprivacy, [Profiles.bankPrivate])
 * shows their skills only, from the moment they ask. Memory is bounded: the frames are a ring of [DELAY_MS] +
 * [WINDOW_MS] of samples (looks shared while unchanged), the panels a few changes a character over the same time.
 * The frames draw at most [MAX_PLAYERS] (their looks are the weight); everyone else is in them by tile alone, so the
 * roster (the map's list and dots) has the whole world. Sampled on the game thread (Feed.capture), served from HTTP
 * threads.
 */
object LiveMap {
    const val DELAY_MS = 5 * 60_000L
    const val SAMPLE_MS = 1_000L
    const val PANEL_MS = 5_000L
    /** The frames one answer carries: the page plays them back at its own pace and asks again well before they run out. */
    const val WINDOW_MS = 10_000L
    private const val MAX_PLAYERS = 400

    class Row(val key: String, val kind: String, val combat: Int, val x: Int, val y: Int, val z: Int, val look: Map<String, Any?>)
    /** One beyond the drawn cap: where they stand, no look. */
    class Spot(val key: String, val x: Int, val y: Int, val z: Int)
    class Frame(val t: Long, val rows: List<Row>, val rest: List<Spot> = emptyList())
    /** [skills]: each skill's level and boosted level in turn; [xp] each skill's; [inventory] and [worn]: each slot's
     *  item id and count in turn, -1 for an empty slot. */
    class Panel(val t: Long, val combat: Int, val skills: IntArray, val xp: IntArray, val inventory: IntArray, val worn: IntArray) {
        fun same(o: Panel) = combat == o.combat && skills.contentEquals(o.skills) && xp.contentEquals(o.xp) && inventory.contentEquals(o.inventory) && worn.contentEquals(o.worn)
    }

    private val lock = Any()
    private val frames = ArrayDeque<Frame>()
    private val panels = HashMap<String, ArrayDeque<Panel>>()
    /** Each character's bank privacy as last sampled: it takes effect at once, never five minutes late. */
    private val private = HashMap<String, Boolean>()
    private var sampledAt = 0L
    private var panelAt = 0L
    /** The look last sampled per character (game thread): an unchanged look is the same object in every frame. */
    private val looks = HashMap<String, Map<String, Any?>>()

    /** The game thread, every tick: a frame once a [SAMPLE_MS], the panels once a [PANEL_MS]. A staff member hidden in
     *  the world is never on the map. */
    fun tick(online: List<Player>, now: Long = System.currentTimeMillis(), max: Int = MAX_PLAYERS) {
        if (now - sampledAt in 0 until SAMPLE_MS) return
        sampledAt = now
        val visible = online.filter { !it.isInvisible }
        val shown = Feed.capped(visible, max)
        val rest = if (shown.size == visible.size) emptyList() else shown.toHashSet().let { drawn ->
            visible.filter { it !in drawn }.map { Spot(Live.key(it), it.location.x, it.location.y, it.location.z) }
        }
        val rows = shown.map { p ->
            val k = Live.key(p)
            val look = Feed.look(p).let { l -> looks[k]?.takeIf { it == l } ?: l.also { looks[k] = it } }
            Row(k, group(Actor.kind(p)), p.properties.currentCombatLevel, p.location.x, p.location.y, p.location.z, look)
        }
        if (looks.size > rows.size * 2) looks.keys.retainAll(rows.mapTo(HashSet()) { it.key })
        val sampled = if (now - panelAt !in 0 until PANEL_MS) shown.map { Live.key(it) to panel(it, now) }.also { panelAt = now } else null
        val privacy = sampled?.let { shown.associate { Live.key(it) to Profiles.bankPrivate(it) } }
        synchronized(lock) {
            frames.addLast(Frame(now, rows, rest))
            while (frames.isNotEmpty() && frames.first().t < now - DELAY_MS - WINDOW_MS - SAMPLE_MS) frames.removeFirst()
            if (sampled != null) {
                for ((k, p) in sampled) {
                    val q = panels.getOrPut(k) { ArrayDeque() }
                    if (q.lastOrNull()?.same(p) != true) q.addLast(p)
                }
                private.putAll(privacy!!)
                // each keeps the last panel at or before the delay and those since; one not seen for longer goes
                val it = panels.entries.iterator()
                while (it.hasNext()) {
                    val (k, q) = it.next()
                    while (q.size >= 2 && q[1].t <= now - DELAY_MS) q.removeFirst()
                    if (q.last().t < now - DELAY_MS - WINDOW_MS && sampled.none { s -> s.first == k }) { it.remove(); private.remove(k) }
                }
            }
        }
    }

    /** The map's kinds: people, AI (residents, players' own and co-pilots), RL and bots. */
    private fun group(kind: String) = when (kind) { "copilots", "residents", "own" -> "ai"; else -> kind }

    private fun items(a: Array<Item?>) = IntArray(a.size * 2) { i -> a[i / 2]?.let { if (i % 2 == 0) it.id else it.amount } ?: -1 }

    internal fun panel(p: Player, now: Long): Panel {
        val n = Skills.SKILL_NAME.size
        return Panel(now, p.properties.currentCombatLevel,
            IntArray(n * 2) { i -> if (i % 2 == 0) p.skills.getStaticLevel(i / 2) else p.skills.getLevel(i / 2) },
            IntArray(n) { p.skills.getExperience(it).toInt() }, items(p.inventory.toArray()), items(p.equipment.toArray()))
    }

    /**
     * /api/map/players: the frames of the [WINDOW_MS] that ended [DELAY_MS] ago, each `{t, p: [[i, x, y, z], ...]}` with
     * `i` a row of `players` (`n` the key, `name`, `kind`, `combat`, `look`: as the last of those frames had them), and
     * the kinds' counts and `roster` (everyone, drawn or past the cap, as `[key, x, y, z]`) in the last frame. Empty for
     * the first five minutes after the world starts.
     */
    fun players(now: Long = System.currentTimeMillis()): Map<String, Any?> {
        val window = synchronized(lock) { frames.filter { it.t > now - DELAY_MS - WINDOW_MS && it.t <= now - DELAY_MS } }
        val index = LinkedHashMap<String, Int>()
        val latest = HashMap<String, Row>()
        for (f in window) for (r in f.rows) { index.getOrPut(r.key) { index.size }; latest[r.key] = r }
        val counts = linkedMapOf("people" to 0, "ai" to 0, "rl" to 0, "bots" to 0)
        val last = window.lastOrNull()
        last?.rows?.forEach { counts[it.kind] = (counts[it.kind] ?: 0) + 1 }
        val roster = last?.let { f -> f.rows.map { listOf(it.key, it.x, it.y, it.z) } + f.rest.map { listOf(it.key, it.x, it.y, it.z) } } ?: emptyList()
        return mapOf(
            "now" to now, "delay" to DELAY_MS, "counts" to counts, "roster" to roster,
            "players" to index.keys.map { k -> latest.getValue(k).let { r -> mapOf("n" to k, "name" to Views.title(k), "kind" to r.kind, "combat" to r.combat, "look" to r.look) } },
            "frames" to window.map { f -> mapOf("t" to f.t, "p" to f.rows.map { r -> listOf(index.getValue(r.key), r.x, r.y, r.z) }) },
        )
    }

    /**
     * /api/map/player: one character's panels as they were [DELAY_MS] ago (skills with level, boosted level and xp,
     * combat level and total; `worn` and `inventory` as the side panel has them, unless the character keeps its bank
     * private: then `private` and neither), or null for a character not on the map then. Never the bank.
     */
    fun player(name: String, now: Long = System.currentTimeMillis()): Map<String, Any?>? {
        val key = Live.key(name)
        val (p, hidden) = synchronized(lock) { (panels[key]?.lastOrNull { it.t <= now - DELAY_MS } ?: return null) to (private[key] ?: true) }
        val skills = Skills.SKILL_NAME.indices.associate { i -> Views.skillName(i) to mapOf("level" to p.skills[2 * i], "boosted" to p.skills[2 * i + 1], "xp" to p.xp[i]) }
        val out = linkedMapOf<String, Any?>("n" to key, "name" to Views.title(key), "t" to p.t, "combat" to p.combat,
            "total" to Skills.SKILL_NAME.indices.sumOf { p.skills[2 * it] }, "skills" to skills, "private" to hidden)
        if (!hidden) {
            fun item(a: IntArray, slot: Int) = a[2 * slot].takeIf { it >= 0 }?.let { mapOf("id" to it, "name" to Academy.itemName(it), "count" to a[2 * slot + 1]) }
            out["worn"] = Views.SLOTS.mapValues { (_, slot) -> item(p.worn, slot) }
            out["inventory"] = (0 until p.inventory.size / 2).mapNotNull { s -> item(p.inventory, s)?.let { mapOf("slot" to s) + it } }
        }
        return out
    }
}
