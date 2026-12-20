package platform.live

import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.zone.impl.WildernessZone
import core.game.world.repository.Repository
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.ChatMessage
import core.game.world.update.flag.context.Graphics
import core.game.world.update.flag.context.HitMark
import org.json.simple.JSONValue
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * The website's live map, five minutes behind (/api/map/players, /api/map/player): every tick, every player and NPC as a
 * client is shown them (where they stand, the animation and spot animation they play, whom or where they face, whom they
 * fight, their hitsplats, health and overhead icons, what they say, their look as it changes) and the projectiles sent,
 * in the frames a League replay keeps (LeagueReplays, the map's Replay); and each character's skills, worn items and
 * backpack, sampled every [PANEL_MS] and kept only when they changed. Nothing is served sooner than [DELAY_MS] after it
 * happened, so the map shows the world but never where to find someone now. A character who keeps their bank private
 * (/bankprivacy, [Profiles.bankPrivate]) shows their skills only, from the moment they ask. Nobody in the Wilderness is
 * on the map ([wild]): where a player was five minutes ago, and what they carry, is enough to hunt them by.
 *
 * A viewer asks for the part of the world it looks at: the frames carry the entities in its box (and whom it follows),
 * an entity only on a tick it changed or showed something, so a busy world costs a viewer what is in view. Memory is
 * bounded: the ticks of the last [DELAY_MS] + [WINDOW_MS], each holding the entities that changed (an unchanged one is the
 * same [Snap] from tick to tick), and every [KEY_MS] a key of everyone's state, from which a request's first frame is
 * worked out. Captured on the game thread (Feed.capture, before the masks are reset), served from HTTP threads.
 */
object LiveMap {
    const val DELAY_MS = 5 * 60_000L
    const val PANEL_MS = 5_000L
    /** The most one answer carries: the page plays it back at its own pace and asks again well before it runs out. */
    const val WINDOW_MS = 10_000L
    /** How often everyone's whole state is kept, for a request's first frame. */
    const val KEY_MS = 5_000L
    /** How often a player's kind is looked up again (it changes when a co-pilot takes over, not tick by tick). */
    private const val KIND_MS = 1_000L

    /** A player's row as the map lists it: its kind (Actor.kind), combat level and look, and when it changed. */
    class Row(val kind: String, val combat: Int, val look: Map<String, Any?>, val at: Long)

    /** An entity between ticks that change it: [npc] its type (-1 a player, whose [row] says the rest), where it stands
     *  and faces ([dir]), its hitpoints, whom it fights ([target]), whom ([face]) or which tile ([faceX], [faceY]) it
     *  faces as a new observer is told, and a player's overhead prayer and skull. */
    data class Snap(val n: String, val npc: Int, val name: String?, val x: Int, val y: Int, val z: Int, val dir: String?,
        val hp: Int, val maxHp: Int, val target: String?, val face: String?, val faceX: Int, val faceY: Int,
        val head: Int, val skull: Int, val row: Row?)

    /** One tick: the entities that changed and what each showed ([shown]: JSON members, or null), who left, the
     *  projectiles sent. */
    class Tick(val t: Long, val snaps: Array<Snap>, val shown: Array<String?>, val gone: Array<Snap>, val shots: List<Map<String, Any?>>, val doors: Int)
    /** Everyone as they stood at the end of the tick at [t], and who was playing then by kind (Actor.counts). */
    class Key(val t: Long, val snaps: Array<Snap>, val counts: Map<String, Int>)

    /** [skills]: each skill's level and boosted level in turn; [xp] each skill's; [inventory], [worn] and the familiar's
     *  [pack]: each slot's item id and count in turn, -1 for an empty slot; [familiar] the familiar's NPC id, -1 for none. */
    class Panel(val t: Long, val combat: Int, val skills: IntArray, val xp: IntArray, val inventory: IntArray, val worn: IntArray,
                val familiar: Int = -1, val pack: IntArray = IntArray(0)) {
        fun same(o: Panel) = combat == o.combat && skills.contentEquals(o.skills) && xp.contentEquals(o.xp) && inventory.contentEquals(o.inventory) &&
            worn.contentEquals(o.worn) && familiar == o.familiar && pack.contentEquals(o.pack)
    }

    private val lock = Any()
    private val ticks = ArrayDeque<Tick>()
    private val keys = ArrayDeque<Key>()
    private val panels = HashMap<String, ArrayDeque<Panel>>()
    /** Each character's bank privacy as last sampled: it takes effect at once, never five minutes late. */
    private val private = HashMap<String, Boolean>()
    private var panelAt = 0L
    private var keyAt = 0L
    private var kindAt = 0L

    // the game thread's own: everyone as last captured, each player's row and the look's stamp it was made from, the
    // kinds as last looked up, the keys by username and NPC index (made once, not every tick)
    private val now = HashMap<String, Snap>()
    private val rows = HashMap<String, Row>()
    private val stamps = HashMap<String, Long>()
    private val kinds = HashMap<String, String>()
    private val names = HashMap<String, String>()
    private var npcKeys = arrayOfNulls<String>(0)
    private val shots = ConcurrentLinkedQueue<Map<String, Any?>>()

    @Volatile private var tickedAt = 0L

    /** Projectile.send: kept for the tick it flies in (none where no tick takes them, as in a test's world). */
    @JvmStatic fun projectile(p: core.game.node.entity.impl.Projectile) {
        if (System.currentTimeMillis() - tickedAt > KEY_MS) return
        LeagueReplays.shot(p)?.let { shots.add(it) }
    }

    /** A test's clean slate. */
    internal fun clear() = synchronized(lock) { ticks.clear(); keys.clear(); panels.clear(); private.clear(); now.clear(); rows.clear(); stamps.clear(); kinds.clear(); panelAt = 0; keyAt = 0; kindAt = 0; shots.clear() }

    private fun key(p: Player) = names.getOrPut(p.username) { Live.key(p) }
    private fun key(n: NPC): String {
        if (n.index >= npcKeys.size) npcKeys = npcKeys.copyOf(maxOf(n.index + 1, npcKeys.size * 2))
        return npcKeys[n.index] ?: "#${n.index}".also { npcKeys[n.index] = it }
    }
    /** [e]'s key, read only (the render's threads ask it of whom an entity fights or faces): as [key] makes it. */
    private fun keyOf(e: Any?): String? = when (e) { is Player -> names[e.username] ?: Live.key(e); is NPC -> npcKeys.getOrNull(e.index) ?: "#${e.index}"; else -> null }

    /** In the Wilderness or its dungeons: no player there is shown, nor an NPC or projectile a fight with one would show. */
    private fun wild(l: Location) = WildernessZone.isInZone(l)
    private fun wild(x: Any?, y: Any?) = x is Int && y is Int && wild(Location.create(x, y, 0))
    /** Where the world's `map_hide_wilderness` is on: also whom the game itself flags as in the Wilderness (the places
     *  it treats as Wilderness for fighting: Bounty Hunter's craters, the PvP minigames), and the website checks every
     *  answer against the zone's borders again (web/maphide.py). */
    @Volatile var hideFlagged: () -> Boolean = { try { core.game.system.config.ServerConfigParser.tomlData?.getBoolean("world.map_hide_wilderness") == true } catch (e: Exception) { false } }
    private fun flagged(p: Player) = p.skullManager.isWilderness && hideFlagged()

    /** The game thread, every tick: everyone's state and what they showed, and the panels once a [PANEL_MS]. A staff
     *  member hidden in the world is never on the map. */
    fun tick(online: List<Player>, at: Long = System.currentTimeMillis(), npcs: List<NPC> = Repository.renderableNpcs,
             doors: Int = if (content.minigame.castlewars.CastleWarsGame.running) platform.rl.Castle.openDoors() else 0) {
        tickedAt = System.currentTimeMillis()
        val kindsDue = at - kindAt !in 0 until KIND_MS
        if (kindsDue) kindAt = at
        val changed = ArrayList<Snap>()
        val shown = ArrayList<String?>()
        val seen = HashSet<String>(online.size + npcs.size)
        val visible = online.filter { !it.isInvisible && !wild(it.location) && !flagged(it) }
        val awake = npcs.filter { it.isActive && !it.isInvisible && !wild(it.location) }
        // the keys and players' rows here (they keep this thread's maps); each entity's snap and what it showed, which only
        // read it, on the render's threads (most of a world's are its thousands of NPCs: a quarter of a quiet world's
        // tick thread one by one); then each captured here in the order they were listed
        val ids = arrayOfNulls<String>(visible.size + awake.size)
        val playerRows = arrayOfNulls<Row>(visible.size)
        for ((i, p) in visible.withIndex()) {
            val k = key(p)
            ids[i] = k
            seen.add(k)
            if (kindsDue || k !in kinds) kinds[k] = Actor.kind(p)
            val stamp = p.updateMasks.appearanceStamp
            val was = rows[k]
            val combat = p.properties.currentCombatLevel
            playerRows[i] = if (was == null || stamps[k] != stamp || was.combat != combat || was.kind != kinds[k]) {
                val look = Feed.look(p)
                stamps[k] = stamp
                (if (was != null && was.look == look && was.combat == combat && was.kind == kinds[k]) was else Row(kinds.getValue(k), combat, look, at)).also { rows[k] = it }
            } else was
        }
        for ((i, n) in awake.withIndex()) key(n).also { ids[visible.size + i] = it; seen.add(it) }
        val snaps = arrayOfNulls<Snap>(ids.size)
        val shows = arrayOfNulls<String>(ids.size)
        core.game.world.update.RenderPass.forEach(ids.size, 64) { i ->
            val e: Entity = if (i < visible.size) visible[i] else awake[i - visible.size]
            snaps[i] = snap(e, ids[i]!!, playerRows.getOrNull(i))
            shows[i] = shown(e)
        }
        for (i in ids.indices) capture(snaps[i]!!, shows[i], changed, shown)
        val gone = now.values.filter { it.n !in seen }
        for (g in gone) { now.remove(g.n); if (g.npc < 0) { rows.remove(g.n); stamps.remove(g.n); kinds.remove(g.n) } }
        val sent = generateSequence { shots.poll() }.filter { !wild(it["x"], it["y"]) && !wild(it["toX"], it["toY"]) }.toList()
        val tick = Tick(at, changed.toTypedArray(), shown.toTypedArray(), gone.toTypedArray(), sent, doors)
        val key = if (at - keyAt !in 0 until KEY_MS) Key(at, now.values.toTypedArray(), Actor.counts(online)).also { keyAt = at } else null
        val sampled = if (at - panelAt !in 0 until PANEL_MS) visible.map { key(it) to panel(it, at) }.also { panelAt = at } else null
        val privacy = sampled?.let { visible.associate { key(it) to Profiles.bankPrivate(it) } }
        synchronized(lock) {
            ticks.addLast(tick)
            key?.let { keys.addLast(it) }
            val keep = at - DELAY_MS - WINDOW_MS
            while (ticks.isNotEmpty() && ticks.first().t < keep - KEY_MS) ticks.removeFirst()
            // the newest key at or before the oldest moment asked for stays, so a first frame is always worked out from one
            while (keys.size >= 2 && keys[1].t <= keep) keys.removeFirst()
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
                    while (q.size >= 2 && q[1].t <= at - DELAY_MS) q.removeFirst()
                    if (q.last().t < at - DELAY_MS - WINDOW_MS && sampled.none { s -> s.first == k }) { it.remove(); private.remove(k) }
                }
            }
        }
    }

    private fun capture(s: Snap, what: String?, changed: MutableList<Snap>, shown: MutableList<String?>) {
        val was = now[s.n]
        val snap = if (was != null && was == s) was else s.also { now[s.n] = it }
        if (snap !== was || what != null) { changed.add(snap); shown.add(what) }
    }

    /** Each direction's name as a frame has it, made once (every entity's every tick asks). */
    private val DIRECTIONS = core.game.world.map.Direction.values().map { it.name.lowercase() }

    private fun snap(e: Entity, k: String, row: Row? = null): Snap {
        val m = e.updateMasks
        val face = if (m.hasSynced()) m.academySynced(EntityFlag.FaceEntity) else null
        val at = if (m.hasSynced()) m.academySynced(EntityFlag.FaceLocation) as? Location else null
        val p = e as? Player
        val n = e as? NPC
        return Snap(k, n?.id ?: -1, n?.name, e.location.x, e.location.y, e.location.z, e.direction?.let { DIRECTIONS[it.ordinal] },
            e.skills.lifepoints, e.skills.maximumLifepoints, keyOf(e.properties.combatPulse.getVictim()), keyOf(face), at?.x ?: -1, at?.y ?: -1,
            p?.appearance?.headIcon ?: -1, p?.appearance?.skullIcon ?: -1, row)
    }

    /** What this tick's masks showed of [e], as JSON members (the replay frames' names), or null for nothing. */
    private fun shown(e: Entity): String? {
        if (!e.updateMasks.isUpdateRequired) return null
        val out = StringBuilder()
        fun put(name: String, value: Any?) { if (out.isNotEmpty()) out.append(','); out.append('"').append(name).append("\":").append(JSONValue.toJSONString(value)) }
        val hits = ArrayList<Map<String, Int>>(2)
        for ((flag, ctx) in e.updateMasks.academyFlags()) when (flag) {
            EntityFlag.Animate -> (ctx as? Animation)?.let { put("anim", it.id) }
            EntityFlag.SpotAnim -> (ctx as? Graphics)?.let { put("gfx", it.id); put("gfxH", it.height); put("gfxD", it.delay) }
            EntityFlag.PrimaryHit, EntityFlag.SecondaryHit -> (ctx as? HitMark)?.let { hits.add(mapOf("damage" to it.damage, "type" to it.type)) }
            EntityFlag.Chat -> (ctx as? ChatMessage)?.let { put("chat", it.text) }
            EntityFlag.ForceChat -> (ctx as? String)?.let { put("chat", it) }
            EntityFlag.FaceEntity -> put("face", keyOf(ctx))
            EntityFlag.FaceLocation -> (ctx as? Location)?.let { put("faceAt", listOf(it.x, it.y)) }
            else -> {}
        }
        if (hits.isNotEmpty()) put("hits", hits)
        return out.takeIf { it.isNotEmpty() }?.toString()
    }

    private fun items(a: Array<Item?>) = IntArray(a.size * 2) { i -> a[i / 2]?.let { if (i % 2 == 0) it.id else it.amount } ?: -1 }

    internal fun panel(p: Player, now: Long): Panel {
        val n = Skills.SKILL_NAME.size
        val f = p.familiarManager.takeIf { it.hasFamiliar() }?.familiar
        return Panel(now, p.properties.currentCombatLevel,
            IntArray(n * 2) { i -> if (i % 2 == 0) p.skills.getStaticLevel(i / 2) else p.skills.getLevel(i / 2) },
            IntArray(n) { p.skills.getExperience(it).toInt() }, items(p.inventory.toArray()), items(p.equipment.toArray()),
            f?.id ?: -1, (f as? content.skill.summoning.BurdenBeast)?.container?.toArray()?.let(::items) ?: IntArray(0))
    }

    /** The part of the world a viewer asks for: a box of tiles (x0..x1, y0..y1) and whom it follows. */
    class Area(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val follow: String?) {
        fun has(s: Snap) = s.x in x0..x1 && s.y in y0..y1 || s.n == follow
        fun has(x: Int, y: Int) = x in x0..x1 && y in y0..y1
    }

    /**
     * /api/map/players: everyone's place five minutes ago (`roster`, with [roster], as `[key, x, y, z]`) and the kinds'
     * counts; with an [area], the frames of the ticks after [after] (ms, the world's time; at most [WINDOW_MS] of them)
     * up to [DELAY_MS] ago, `end` the last of them. A frame is a replay's (`t`, players `e`, NPCs `n`, projectiles `p`):
     * the first is `full`, every entity in the area as it stood; each after carries an entity only on a tick it changed
     * or showed something (whole when it came into the area), and `gone` those that left it. `players` has the rows
     * (name, kind, combat, look) of the players that came in whole and whose row changed after [since] (0: all of them);
     * a row that changes later is the frame's `look` and `combat`. Empty for the first five minutes after the world starts.
     */
    fun players(area: Area?, after: Long = 0, since: Long = 0, roster: Boolean = true, at: Long = System.currentTimeMillis()): String {
        val end = at - DELAY_MS
        val start = maxOf(after, end - WINDOW_MS)
        val (key, window) = synchronized(lock) {
            val key = keys.lastOrNull { it.t <= start } ?: keys.firstOrNull { it.t <= end }
            // from the key's own tick: a key past [start] is the first frame (its tick again changes nothing of it)
            key to if (key == null) emptyList() else ticks.filter { it.t >= key.t && it.t <= end }
        }
        val state = HashMap<String, Snap>()
        key?.snaps?.forEach { state[it.n] = it }
        val out = StringBuilder(4096)
        var last = 0L
        val listed = LinkedHashMap<String, Row>()
        if (area != null) {
            out.append("\"frames\":[")
            val inside = HashSet<String>()
            var frames = 0
            var first = true
            var previousDoors = 0
            for (t in window) {
                val before = HashMap<String, Snap>(t.snaps.size)
                for (s in t.snaps) state.put(s.n, s)?.let { before[s.n] = it }
                for (g in t.gone) state.remove(g.n)
                if (t.t <= start) continue
                last = t.t
                val e = StringBuilder(); val n = StringBuilder(); val gone = ArrayList<String>()
                fun entry(s: Snap, body: String) { val to = if (s.npc < 0) e else n; if (to.isNotEmpty()) to.append(','); to.append(body) }
                if (first) {
                    val what = HashMap<String, String?>()
                    for (i in t.snaps.indices) what[t.snaps[i].n] = t.shown[i]
                    for (s in state.values) if (area.has(s)) { inside.add(s.n); entry(s, whole(s, what[s.n])); s.row?.let { r -> if (r.at > since) listed[s.n] = r } }
                } else {
                    for (i in t.snaps.indices) {
                        val s = t.snaps[i]
                        val was = s.n in inside
                        if (!area.has(s)) { if (was) { inside.remove(s.n); gone.add(s.n) }; continue }
                        if (!was) { inside.add(s.n); entry(s, whole(s, t.shown[i])); s.row?.let { r -> if (r.at > since) listed[s.n] = r }; continue }
                        delta(before[s.n], s, t.shown[i])?.let { entry(s, it) }
                    }
                    for (g in t.gone) if (inside.remove(g.n)) gone.add(g.n)
                }
                val shot = t.shots.filter { area.has(it["x"] as Int, it["y"] as Int) || it["from"] == area.follow || it["at"] == area.follow }
                if (!first && e.isEmpty() && n.isEmpty() && gone.isEmpty() && shot.isEmpty() && previousDoors == t.doors) continue
                previousDoors = t.doors
                if (frames++ > 0) out.append(',')
                out.append("{\"t\":").append(t.t).append(",\"e\":[").append(e).append("],\"n\":[").append(n).append(']')
                if (first) out.append(",\"full\":1")
                if (gone.isNotEmpty()) out.append(",\"gone\":").append(JSONValue.toJSONString(gone))
                if (t.doors != 0) out.append(",\"doors\":").append(t.doors)
                if (shot.isNotEmpty()) out.append(",\"p\":").append(JSONValue.toJSONString(shot))
                out.append('}')
                first = false
            }
            out.append("],")
        } else for (t in window) { for (s in t.snaps) state[s.n] = s; for (g in t.gone) state.remove(g.n); last = t.t }
        val people = state.values.filter { it.npc < 0 }
        val counts = key?.counts ?: Actor.counts(emptyList(), emptyList())
        out.append("\"now\":").append(at).append(",\"delay\":").append(DELAY_MS).append(",\"end\":").append(maxOf(last, after))
        out.append(",\"counts\":").append(JSONValue.toJSONString(counts))
        out.append(",\"players\":").append(JSONValue.toJSONString(listed.map { (k, r) -> mapOf("n" to k, "name" to Views.title(k), "kind" to r.kind, "combat" to r.combat, "look" to r.look) }))
        if (roster) out.append(",\"roster\":").append(JSONValue.toJSONString(people.map { listOf(it.n, it.x, it.y, it.z) }))
        return "{$out}"
    }

    private fun StringBuilder.member(name: String, value: Any?): StringBuilder { append(",\"").append(name).append("\":").append(JSONValue.toJSONString(value)); return this }

    /** An entity whole: where it stands and faces, its hitpoints, whom it fights and faces, its icons, and what it showed. */
    private fun whole(s: Snap, shown: String?): String {
        val b = StringBuilder("{\"n\":").append(JSONValue.toJSONString(s.n))
        b.member("x", s.x).member("y", s.y).member("z", s.z).member("hp", s.hp).member("maxHp", s.maxHp)
        if (s.dir != null) b.member("dir", s.dir)
        if (s.npc >= 0) b.member("id", s.npc).member("name", s.name)
        if (s.target != null) b.member("target", s.target)
        if (s.face != null) b.member("face", s.face)
        if (s.faceX >= 0) b.member("faceAt", listOf(s.faceX, s.faceY))
        if (s.head >= 0) b.member("head", s.head)
        if (s.skull >= 0) b.member("skull", s.skull)
        if (shown != null) b.append(',').append(shown)
        return b.append('}').toString()
    }

    /** What changed of an entity since [was], and what it showed; null for nothing. */
    private fun delta(was: Snap?, s: Snap, shown: String?): String? {
        if (was == null) return whole(s, shown)
        val b = StringBuilder("{\"n\":").append(JSONValue.toJSONString(s.n))
        b.member("x", s.x).member("y", s.y).member("z", s.z)
        val moved = was.x != s.x || was.y != s.y || was.z != s.z
        var any = moved || shown != null
        if (was.hp != s.hp || was.maxHp != s.maxHp) { b.member("hp", s.hp).member("maxHp", s.maxHp); any = true }
        if (was.target != s.target) { b.member("target", s.target); any = true }
        if (was.npc != s.npc) { b.member("id", s.npc).member("name", s.name); any = true }
        if (was.head != s.head) { b.member("head", s.head.takeIf { it >= 0 }); any = true }
        if (was.skull != s.skull) { b.member("skull", s.skull.takeIf { it >= 0 }); any = true }
        if (was.row !== s.row && s.row != null) {
            if (was.row?.look != s.row.look) b.member("look", s.row.look)
            b.member("combat", s.row.combat).member("kind", s.row.kind)
            any = true
        }
        if (!any) return null
        if (shown != null) b.append(',').append(shown)
        return b.append('}').toString()
    }

    /**
     * /api/map/player: one character's panels as they were [DELAY_MS] ago (skills with level, boosted level and xp,
     * combat level and total; `worn` and `inventory` as the side panel has them, and the `familiar` out with what it
     * carries (`items` null for one that is no beast of burden), unless the character keeps its bank private: then `private` and none), or null for a character not on the
     * map then. Never the bank.
     */
    fun player(name: String, now: Long = System.currentTimeMillis()): Map<String, Any?>? {
        val key = Live.key(name)
        val (p, hidden) = synchronized(lock) {
            if (keys.lastOrNull { it.t <= now - DELAY_MS }?.snaps?.none { it.n == key } != false) return null
            (panels[key]?.lastOrNull { it.t <= now - DELAY_MS } ?: return null) to (private[key] ?: true)
        }
        val skills = Skills.SKILL_NAME.indices.associate { i -> Views.skillName(i) to mapOf("level" to p.skills[2 * i], "boosted" to p.skills[2 * i + 1], "xp" to p.xp[i]) }
        val out = linkedMapOf<String, Any?>("n" to key, "name" to Views.title(key), "t" to p.t, "combat" to p.combat,
            "total" to Skills.SKILL_NAME.indices.sumOf { p.skills[2 * it] }, "skills" to skills, "private" to hidden)
        if (!hidden) {
            fun item(a: IntArray, slot: Int) = a[2 * slot].takeIf { it >= 0 }?.let { mapOf("id" to it, "name" to Academy.itemName(it), "count" to a[2 * slot + 1]) }
            out["worn"] = Views.SLOTS.mapValues { (_, slot) -> item(p.worn, slot) }
            out["inventory"] = (0 until p.inventory.size / 2).mapNotNull { s -> item(p.inventory, s)?.let { mapOf("slot" to s) + it } }
            // a beast of burden's store, null for a familiar with none (only a BurdenBeast has slots in [Panel.pack])
            if (p.familiar >= 0) out["familiar"] = mapOf("id" to p.familiar, "name" to core.cache.def.impl.NPCDefinition.forId(p.familiar).name,
                "items" to p.pack.takeIf { it.isNotEmpty() }?.let { a -> (0 until a.size / 2).mapNotNull { s -> item(a, s)?.let { mapOf("slot" to s) + it } } })
        }
        return out
    }
}
