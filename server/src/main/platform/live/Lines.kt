package platform.live

import core.game.node.entity.player.Player
import core.game.world.GameWorld
import platform.agent.Agents
import org.json.simple.JSONValue
import java.io.File
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * The world chat rail's lines (/api/chat, the `line` events of /api/live/stream): public chat said anywhere, the
 * Bots channel as agents hear it, agents' own lines (POST /api/live/agent) and events (levels, deaths, fights).
 * Kept in a ring for the page and appended to data/logs/chat/YYYY-MM-DD.jsonl for the moments wall and replays.
 * The shape is LostCity's chatlog: {id, at, tick, kind, who, actor, text, ...extra}; `actor` is who plays the speaker
 * ([Actor]), and a line about several characters (a fight, a game's result) carries `actors` instead.
 */
object Lines {
    private const val RING = 400
    private val ring = ArrayDeque<Map<String, Any?>>()
    /** The same, without the quiet lines: the rail's history (a busy world's bots' games pushed everything else out of [ring]). */
    private val loud = ArrayDeque<Map<String, Any?>>()
    // ids stay unique across restarts (the moments wall rates lines by id): milliseconds at start, then counting
    private var next = System.currentTimeMillis() * 10
    private val lock = Object()
    private val subscribers = CopyOnWriteArrayList<Http.Stream>()
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "live-lines").apply { isDaemon = true } }
    private val dir = File("data/logs/chat")
    private val recentBots = ArrayDeque<Pair<String, Int>>() // the Bots channel is heard by every agent: one line per message

    fun subscribe(s: Http.Stream) { subscribers.add(s) }

    fun add(kind: String, who: String, text: String, extra: Map<String, Any?> = emptyMap()): Map<String, Any?> {
        if (platform.rl.Lean.on) return emptyMap() // no rail and no chat log in a lean world
        val line: Map<String, Any?>
        // the RL arena's duellists are quiet on the rail (in its Events only): their kit's levels and each attack would flood it
        val quiet = kind == "event" && core.game.world.repository.Repository.getPlayerByName(who)?.let { platform.rl.Duel.arenaCharacter(it) } == true
        synchronized(lock) {
            line = linkedMapOf<String, Any?>("id" to next++, "at" to System.currentTimeMillis(), "tick" to GameWorld.ticks, "kind" to kind, "who" to who) +
                (if ("actor" in extra || "actors" in extra) extra else extra + ("actor" to Actor.of(who))) + ("text" to text) +
                (if (quiet) mapOf("quiet" to true) else emptyMap())
            ring.addLast(line)
            while (ring.size > RING) ring.removeFirst()
            if (line["quiet"] != true) { loud.addLast(line); while (loud.size > RING) loud.removeFirst() }
        }
        val json = JSONValue.toJSONString(line)
        writer.execute {
            for (s in subscribers) if (!s.send("line", json)) subscribers.remove(s)
            try {
                dir.mkdirs()
                File(dir, "${LocalDate.now()}.jsonl").appendText(json + "\n")
            } catch (_: Exception) {}
        }
        return line
    }

    /** Waits for the lines added so far to reach the day's file (for a test of what is written). */
    internal fun flush(): File { writer.submit {}.get(); return File(dir, "${LocalDate.now()}.jsonl") }

    fun since(id: Long): List<Map<String, Any?>> = synchronized(lock) { ring.filter { (it["id"] as Long) > id } }

    /** [since] without the quiet lines, from their own ring. */
    fun loudSince(id: Long): List<Map<String, Any?>> = synchronized(lock) { loud.filter { (it["id"] as Long) > id } }
    val last: Long get() = synchronized(lock) { next - 1 }

    /** PacketProcessor, on the game thread: a player said something in public. */
    @JvmStatic
    fun publicChat(p: Player, text: String) {
        add("public", Live.key(p), text, mapOf("actor" to Actor.of(p), "x" to p.location.x, "y" to p.location.y, "z" to p.location.z))
    }

    /** A Bots-channel message heard by an agent; every agent hears it, so one line per (who, text) in 10 ticks. */
    fun botsChat(from: String, text: String) {
        val key = "$from\u0000$text"
        synchronized(recentBots) {
            while (recentBots.isNotEmpty() && GameWorld.ticks - recentBots.first().second > 10) recentBots.removeFirst()
            if (recentBots.any { it.first == key }) return
            recentBots.addLast(key to GameWorld.ticks)
        }
        add("bots", from, text)
    }

    private val seen = HashMap<String, Long>()

    /** Each tick (LiveLayer): the agents' new events that belong on the rail. */
    fun tick() {
        for (a in Agents.online.values) {
            val from = seen[a.name] ?: a.log.last.also { seen[a.name] = it } // only what happens after the page's layer saw it
            val events = a.log.since(from)
            if (events.isEmpty()) continue
            seen[a.name] = events.last().seq
            for (e in events) when (e.kind) {
                "level_up" -> add("event", a.name, "reached ${e.data["stat"]} ${e.data["level"]}", mapOf("event" to "level_up"))
                "died" -> add("event", a.name, "died at ${e.data["x"]},${e.data["y"]}", mapOf("event" to "died", "x" to e.data["x"], "y" to e.data["y"], "z" to e.data["z"]))
                "chat" -> if (e.data["channel"] == "bots") botsChat(e.data["from"].toString(), e.data["text"].toString())
            }
        }
    }
}
