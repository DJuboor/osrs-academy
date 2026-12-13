package platform.live

import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.game.world.update.UpdateSequence
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.ChatMessage
import core.game.world.update.flag.context.Graphics
import core.game.world.update.flag.context.HitMark
import platform.agent.Agents
import org.json.simple.JSONValue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * The per-tick feed (/api/live/feed): every player in the world and the NPCs and ground items near an agent, each with its tile and
 * what this tick showed of it (animation, spot animation, hits, overhead chat) as the 530 update masks carry it and a
 * player's overhead icons (prayer, skull), plus each player's look (gender, body parts as kits or worn items, colours, render animation) for the page's
 * models. Captured once a tick at the end of the update sequence, before the masks are reset
 * (UpdateSequence.end), and only while someone is watching. Which NPCs and ground items are near enough to send is
 * worked out once in [NEAR_MS], not every tick: a tick sends those NPCs' masks and the items as last found, and the
 * JSON is written off the game thread.
 */
object Feed {
    private val subscribers = CopyOnWriteArrayList<Http.Stream>()
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "live-feed").apply { isDaemon = true } }
    private const val NPC_RADIUS = 32
    private const val MAX_PLAYERS = 400
    private const val MAX_ITEMS = 500
    /** How long the set of nearby NPCs and ground items stands before the world is searched again. */
    private const val NEAR_MS = 2000L
    /** The side of a cell of the near search; a watcher covers its cell and two around it, so at least [NPC_RADIUS] tiles. */
    private const val CELL = 16
    private var nearAt = 0L
    private var nearNpcs: List<NPC> = emptyList()
    private var nearItems: List<Map<String, Any?>> = emptyList()

    /** Each player's look as last sent: a tick carries a look only when it changed, except a full tick (every
     *  [FULL_EVERY] and the one after someone subscribes), which carries every look for a page that has none yet. The
     *  looks were most of a tick's bytes (some 70 KB a tick with 400 players, ~200 KB/s a page). Game thread only. */
    private val sentLooks = HashMap<String, Map<String, Any?>>()
    private const val FULL_EVERY = 25
    @Volatile private var fullNext = true

    fun subscribe(s: Http.Stream) { subscribers.add(s); fullNext = true }

    /** academy: a test's reader of every tick (the boss fights' recorder, tests.BossReplays), called before the masks are reset. */
    @JvmField var tap: (() -> Unit)? = null

    private fun cell(x: Int, y: Int, z: Int): Long = (z.toLong() shl 40) or (x.toLong() shl 20) or y.toLong()

    /** The cells within reach of someone watched: one pass over the watchers, then one lookup per NPC or item. */
    internal fun cells(watched: List<Entity>): Set<Long> {
        val out = HashSet<Long>()
        for (w in watched) for (dx in -2..2) for (dy in -2..2) out.add(cell(w.location.x / CELL + dx, w.location.y / CELL + dy, w.location.z))
        return out
    }

    internal fun near(cells: Set<Long>, n: core.game.node.Node) = cell(n.location.x / CELL, n.location.y / CELL, n.location.z) in cells

    /** The NPCs and ground items near the watched, searched for at most once in [NEAR_MS]. */
    private fun refreshNear(players: List<Player>, now: Long) {
        if (now - nearAt < NEAR_MS) return
        nearAt = now
        val cells = cells(Agents.online.values.mapNotNull { it.player }.ifEmpty { players })
        nearNpcs = Repository.renderableNpcs.filter { it.isActive && near(cells, it) }
        nearItems = GroundItemManager.getItems().asSequence().filter { it.isActive && near(cells, it) }.take(MAX_ITEMS)
            .map { mapOf("id" to it.id, "name" to it.name, "count" to it.amount, "x" to it.location.x, "y" to it.location.y, "z" to it.location.z) }.toList()
    }

    /** The players the feed carries: all of them up to [max], and past that people before bots. */
    internal fun capped(online: List<Player>, max: Int = MAX_PLAYERS): List<Player> =
        if (online.size <= max) online else online.sortedBy { it.isArtificial }.take(max)

    /** UpdateSequence.end, on the game thread, before every entity's masks are reset. */
    @JvmStatic
    fun capture() {
        try {
            tap?.invoke()
            // every fight is watched, whoever is online; the feed's positions are capped, people before bots, so a busy
            // world's bots never crowd a person or a resident off the page
            val online = Repository.players.filterNotNull().filter { it.isActive }
            Fights.tick(online)
            LeagueReplays.tick(online)
            TickTimes.part("live_map") { LiveMap.tick(online) }
            if (subscribers.isEmpty()) return
            val players = capped(online)
            val now = System.currentTimeMillis()
            refreshNear(players, now)
            val full = fullNext || GameWorld.ticks % FULL_EVERY == 0
            fullNext = false
            if (full) sentLooks.keys.retainAll(players.mapTo(HashSet()) { Live.key(it) })
            val tick = mapOf(
                "tick" to GameWorld.ticks, "t" to now,
                "players" to players.map { player(it, full) },
                "npcs" to nearNpcs.filter { it.isActive }.map { npc(it) },
                "items" to nearItems,
            )
            writer.execute {
                val text = JSONValue.toJSONString(tick)
                for (s in subscribers) if (!s.send("tick", text)) subscribers.remove(s)
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /** What the masks carried this tick: anim, gfx, hits, chat; and a player's overhead icons while it has them (the
     *  prayer's and the skull's, each its frame in the client's head icon sprites). */
    private fun shown(e: Entity, out: MutableMap<String, Any?>) {
        if (e is Player) {
            if (e.appearance.headIcon >= 0) out["head"] = e.appearance.headIcon
            if (e.appearance.skullIcon >= 0) out["skull"] = e.appearance.skullIcon
        }
        val hits = ArrayList<Map<String, Int>>()
        for ((flag, ctx) in e.updateMasks.academyFlags()) when (flag) {
            EntityFlag.Animate -> (ctx as? Animation)?.let { out["anim"] = it.id }
            EntityFlag.SpotAnim -> (ctx as? Graphics)?.let { out["gfx"] = it.id; out["gfxH"] = it.height; out["gfxD"] = it.delay }
            EntityFlag.PrimaryHit, EntityFlag.SecondaryHit -> (ctx as? HitMark)?.let { hits.add(mapOf("damage" to it.damage, "type" to it.type)) }
            EntityFlag.Chat -> (ctx as? ChatMessage)?.let { out["chat"] = it.text }
            EntityFlag.ForceChat -> (ctx as? String)?.let { out["chat"] = it }
            else -> {}
        }
        if (hits.isNotEmpty()) out["hits"] = hits
    }

    /** A player's row; its look only when [full] or changed since it was last sent (the page keeps the last one). */
    internal fun player(p: Player, full: Boolean = true): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>(
            "n" to Live.key(p), "actor" to Actor.of(p), "x" to p.location.x, "y" to p.location.y, "z" to p.location.z,
            "hp" to p.skills.lifepoints, "maxHp" to p.skills.maximumLifepoints,
            "target" to p.properties.combatPulse.getVictim()?.name,
        )
        val look = look(p)
        val key = Live.key(p)
        if (full || sentLooks[key] != look) { out["look"] = look; sentLooks[key] = look }
        shown(p, out)
        return out
    }

    /** A player as a replay keeps it: the feed's row with its look every time and which way it faces, leaving [sentLooks] alone. */
    internal fun frame(p: Player): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>("n" to Live.key(p), "x" to p.location.x, "y" to p.location.y, "z" to p.location.z,
            "hp" to p.skills.lifepoints, "maxHp" to p.skills.maximumLifepoints, "target" to p.properties.combatPulse.getVictim()?.name, "look" to look(p))
        p.direction?.let { out["dir"] = it.name.lowercase() }
        shown(p, out)
        return out
    }

    internal fun npc(n: NPC): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>(
            "n" to "#${n.index}", "id" to n.id, "name" to n.name, "x" to n.location.x, "y" to n.location.y, "z" to n.location.z,
            "hp" to n.skills.lifepoints, "maxHp" to n.skills.maximumLifepoints,
        )
        shown(n, out)
        return out
    }

    /** The look as the page's renderer reads it: parts 0 (none), 256 + kit id, or 0x8000 + item id. */
    fun look(p: Player): Map<String, Any?> {
        val a = p.appearance
        if (a.npcId != -1) return mapOf("npc" to a.npcId)
        a.prepareBodyData(p) // the engine fills the parts only when it writes them to a client; agents have none
        val worn = p.equipment.toArray().filterNotNull()
        val parts = a.bodyParts.take(12).map { part ->
            when {
                part >= 0x8000 -> worn.firstOrNull { it.definition.equipId == part - 0x8000 }?.let { 0x8000 + it.id } ?: 0
                else -> part
            }
        }
        return mapOf(
            "female" to !a.isMale, "parts" to parts,
            "colors" to listOf(a.hair.color, a.torso.color, a.legs.color, a.feet.color, a.skin.color),
            "bas" to a.renderAnimation,
        )
    }
}
