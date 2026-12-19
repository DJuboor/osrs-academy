package platform.live

import content.minigame.duel.DuelRule
import content.minigame.duel.DuelSession
import core.game.node.entity.player.Player
import core.game.world.GameWorld
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.HitMark
import org.json.simple.JSONValue
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Fights for the Fights page and the hiscores' Fights tab: "a fight is any two characters hitting each other", a
 * staked duel in the arena, a fight inside a minigame (with the game and its war or match: [Games.of]) or a wilderness
 * fight. Each side's [Actor] is on the record. Watched each tick at the end of the update sequence (the hits are
 * in that tick's masks): a fight starts when one player targets another, records every hit with its tick, and ends
 * when one dies (the other wins, a KO) or when neither has hit or targeted the other for 30 ticks (an escape, no
 * winner). Finished fights are appended to data/logs/live/fights.jsonl. A duel's rules and stake come from the
 * engine's DuelSession (a player extension), read each tick; a challenge not yet answered and a duel being set up
 * are the pending list. Scripted bots fight each other all day in the minigames: such a fight is recorded and shown
 * like any other, but it puts no line on the rail or in the day's chat log (those lines were nearly all of the live
 * world's 750 MB a day), and the kept past holds at most [KEEP_BOTS] of them so they never push the people's and
 * residents' fights out.
 */
object Fights {
    private const val QUIET_TICKS = 30
    /** A replay's longest: 3000 ticks, half an hour at the live world's 600 ms. */
    private const val MAX_FRAMES = 3000
    /** The player attribute that names who plays an RL duellist (Env's labels). */
    const val PLAYS = "rl:plays"
    private val file = File("data/logs/live/fights.jsonl")

    class Fight(val id: String, val a: String, val b: String, val x: Int, val y: Int, val z: Int, val kind: String, val start: Long, val startTick: Int,
        /** who plays each side ([Actor]), by name */
        val actors: Map<String, String> = emptyMap(),
        /** the minigame it is in and that game's war or match ([Games.of]); null for a duel or a wilderness fight */
        val game: String? = null, val match: String? = null) {
        val hits = ArrayList<Map<String, Any?>>()
        val hp = ConcurrentHashMap<String, List<Int>>()
        var lastActive = startTick
        var weapon = HashMap<String, String?>()
        var rules: List<String> = emptyList()
        var stake: Long? = null
        /** Kept for a replay: any fight with someone in it who is not a scripted bot, and the RL duellists' (bots by actor). */
        var record = false
        /** Who plays each side when an RL checkpoint does ("u1500", "baseline": the arena's label). */
        val plays = HashMap<String, String>()
        /** A fight with the arena's champion: "task" when its challenger fought in the task's kit (platform.rl.Seat), as
         *  the champion always does, so it is the ladder's task; "own" in their own; null for any other fight. */
        var kit: String? = null
        /** With [kit] "task": the kit's name (pure, tribrid, nh, main: the build the seated side fought in), which Ratings
         *  keys kit duels by, since Tribrid, NH and Main share their rules. */
        var kitName: String? = null
        /** The replay: each tick both fighters as the feed draws them, and a fighter's kit on the ticks it changed. */
        val frames = ArrayList<Map<String, Any?>>()
        val kits = HashMap<String, Map<String, Any?>>()
        val tally = HashMap<String, Tally>()
    }
    /** What stood out of one fighter's side, counted as the kit changes. */
    class Tally { var eats = 0; var specs = 0; var switches = 0; var prayed = false; var specIntoPrayer = 0 }

    /** A duel being arranged: "challenged" (asked, not answered) or "setup" (rules and stakes open). */
    class Pending(val a: String, val b: String, val x: Int, val y: Int, val z: Int, val since: Long) {
        var state = "challenged"
        var rules: List<String> = emptyList()
        var stake: Long? = null
        var actors: Map<String, String> = emptyMap()
    }
    private var pending: Map<String, Pending> = emptyMap()
    /** When each standing challenge was first seen: the engine leaves the request in place, so one older than a minute is dropped. */
    private val asked = HashMap<String, Long>()
    private const val CHALLENGE_MS = 60_000L

    private val live = ConcurrentHashMap<String, Fight>()
    /** The past fights kept in memory and, at most, in the file: the page shows the latest. */
    private const val KEEP = 500
    /** How many of those may be fights between two scripted bots. */
    private const val KEEP_BOTS = 150
    /** The file is cut back to its last [KEEP] fights when it passes this size. */
    private const val MAX_FILE_BYTES = 8L * 1024 * 1024

    /**
     * The file's last [KEEP] lines, read from its end. Reading the whole file once killed the live world: it had
     * grown to 4 GB (seven million records) and filled the heap at startup.
     */
    internal fun tail(f: File, keep: Int = KEEP, maxBytes: Long = 64L shl 20): List<String> {
        if (!f.isFile) return emptyList()
        java.io.RandomAccessFile(f, "r").use { raf ->
            val size = raf.length()
            var span = minOf(size, 1L shl 20)
            while (true) {
                raf.seek(size - span)
                val bytes = ByteArray(span.toInt()); raf.readFully(bytes)
                var lines = String(bytes, Charsets.UTF_8).split('\n').filter { it.isNotBlank() }
                if (span < size && lines.isNotEmpty()) lines = lines.drop(1) // the first may be cut in the middle
                if (lines.size >= keep || span >= size || span >= maxBytes) return lines.takeLast(keep)
                span = minOf(size, maxBytes, span * 4)
            }
        }
    }

    private fun botsOnly(rec: Map<String, Any?>) = (rec["actors"] as? Map<*, *>)?.let { a -> a.isNotEmpty() && a.values.all { it == Actor.BOT } } == true

    /** The newest [KEEP] of [all] (oldest first), counting at most [KEEP_BOTS] fights between two bots that were not recorded for a replay. */
    internal fun kept(all: List<Map<String, Any?>>): List<Map<String, Any?>> {
        val out = ArrayList<Map<String, Any?>>()
        var bots = 0
        for (rec in all.asReversed()) {
            if (botsOnly(rec) && rec["replay"] != true && ++bots > KEEP_BOTS) continue // a recorded fight (the RL duellists') is kept like a person's
            out.add(rec)
            if (out.size >= KEEP) break
        }
        return out.asReversed()
    }

    private val past: MutableList<Map<String, Any?>> = java.util.Collections.synchronizedList(ArrayList<Map<String, Any?>>().also { list ->
        // the whole file when it is its usual size (it is cut back at MAX_FILE_BYTES), so the people's fights among the bots' are found
        try { @Suppress("UNCHECKED_CAST") list.addAll(kept(tail(file, 20_000, 2 * MAX_FILE_BYTES).mapNotNull { JSONValue.parse(it) as? Map<String, Any?> })) } catch (_: Exception) {}
    })

    private fun key(a: String, b: String) = if (a < b) "$a|$b" else "$b|$a"

    /** The duel arena's fighting grounds (the six arenas south of the lobby). */
    private fun inArena(x: Int, y: Int) = x in 3332..3390 && y in 3205..3259

    fun ruleName(r: DuelRule) = if (r == DuelRule.ENABLE_SUMMONING) "summoning" else r.name.lowercase().replace('_', ' ')

    /** The rules and the pot (both sides' stakes at item value) of a duel session; a friendly duel's pot is null. */
    private fun terms(s: DuelSession): Pair<List<String>, Long?> {
        val rules = s.rules.filterNotNull().map { ruleName(it) }
        if (!s.isStaked) return rules to null
        val pot = listOfNotNull(s.playerContainer, s.targetContainer).sumOf { c -> c.toArray().filterNotNull().sumOf { Academy.value(it.id) * it.amount } }
        return rules to pot
    }

    private fun arranging(players: List<Player>) {
        val now = System.currentTimeMillis()
        val seen = HashMap<String, Pending>()
        val asking = HashSet<String>()
        for (p in players) {
            val s = p.getExtension<DuelSession>(DuelSession::class.java)
            val a = Live.key(p)
            if (s != null) {
                if (s.player !== p || s.fightState != 0) continue
                val b = Live.key(s.other)
                val d = pending[key(a, b)] ?: Pending(a, b, p.location.x, p.location.y, p.location.z, now)
                val (rules, stake) = terms(s)
                d.state = "setup"; d.rules = rules; d.stake = stake; d.actors = mapOf(a to Actor.of(p), b to Actor.of(s.other))
                seen[key(a, b)] = d
                continue
            }
            val other = p.getAttribute<Player?>("duel:partner", null) ?: continue
            if (p.requestManager.target !== other || other.getExtension<DuelSession>(DuelSession::class.java) != null) continue
            val k = key(a, Live.key(other))
            val first = asked.getOrPut(k) { now }
            asking.add(k)
            if (now - first < CHALLENGE_MS) seen[k] = pending[k]?.takeIf { it.state == "challenged" } ?: Pending(a, Live.key(other), p.location.x, p.location.y, p.location.z, first).also { it.actors = mapOf(a to Actor.of(p), Live.key(other) to Actor.of(other)) }
        }
        asked.keys.retainAll(asking)
        pending = seen
    }

    /** The projectiles sent since the last tick while a fight is recorded, as a replay keeps them. */
    private val flying = java.util.concurrent.ConcurrentLinkedQueue<Map<String, Any?>>()

    /** Projectile.send: kept for a recorded fight's next frame. */
    @JvmStatic fun projectile(p: core.game.node.entity.impl.Projectile) {
        if (live.values.any { it.record }) LeagueReplays.shot(p)?.let { flying.add(it) }
    }

    /** UpdateSequence.end via Feed.capture, on the game thread. */
    fun tick(players: List<Player>) {
        val tick = GameWorld.ticks
        val shot = generateSequence { flying.poll() }.toList()
        val byName = players.associateBy { Live.key(it) }
        arranging(players)
        for (p in players) {
            val v = p.properties.combatPulse.getVictim() as? Player ?: continue
            val a = Live.key(p); val b = Live.key(v)
            // someone at 0 hitpoints starts nothing: after an RL match's knockout both stay in the ring aiming at each other
            // until the next match is kitted, and each tick of that opened (and ended) a fight of its own
            if (!live.containsKey(key(a, b)) && (p.skills.lifepoints <= 0 || v.skills.lifepoints <= 0)) continue
            val f = live.getOrPut(key(a, b)) {
                val actors = mapOf(a to Actor.of(p), b to Actor.of(v))
                val game = Games.of(p)
                if (actors.values.any { it != Actor.BOT }) Lines.add("event", a, "started a fight with $b", mapOf("event" to "fight", "actors" to actors.values.distinct(),
                    "game" to game?.first, "match" to game?.second, "x" to p.location.x, "y" to p.location.y, "z" to p.location.z))
                val kind = if (inArena(p.location.x, p.location.y) || p.getExtension<DuelSession>(DuelSession::class.java) != null) "duel" else if (game != null) "game" else "wild"
                Fight("${System.currentTimeMillis()}-${a}-${b}", a, b, p.location.x, p.location.y, p.location.z, kind, System.currentTimeMillis(), tick, actors, game?.first, game?.second)
            }
            f.lastActive = tick
            // kept for a replay: a person's fight, an RL duellist's, and a tournament round's (its replay plays every round)
            if (!f.record && (f.actors.values.any { it != Actor.BOT } || platform.rl.Duel.arenaCharacter(p) || platform.rl.Duel.arenaCharacter(v) ||
                    Ladder.matchOf(p.username)?.then != null)) f.record = true
            f.weapon[a] = p.equipment[3]?.name
            p.getExtension<DuelSession>(DuelSession::class.java)?.let { s -> val (rules, stake) = terms(s); f.rules = rules; f.stake = stake }
        }
        for ((k, f) in live) {
            val pa = byName[f.a]; val pb = byName[f.b]
            for ((who, other) in listOf(pa to f.b, pb to f.a)) {
                who ?: continue
                f.hp[Live.key(who)] = listOf(who.skills.lifepoints, who.skills.maximumLifepoints)
                who.getAttribute<String?>(PLAYS, null)?.let { f.plays[Live.key(who)] = it }
                if (platform.rl.Seat.seated(who)) { f.kit = "task"; platform.rl.Seat.build(who)?.let { f.kitName = it } } else if (f.kit == null && who.getAttribute<String?>(platform.rl.Env.CHAMPION, null) != null) f.kit = "own"
                for ((flag, ctx) in who.updateMasks.academyFlags()) if ((flag == EntityFlag.PrimaryHit || flag == EntityFlag.SecondaryHit) && ctx is HitMark) {
                    f.hits.add(mapOf("t" to tick - f.startTick, "who" to other, "on" to Live.key(who), "d" to ctx.damage))
                    f.lastActive = tick
                }
            }
            if (f.record && f.frames.size < MAX_FRAMES) frame(f, tick, pa, pb, shot)
            val deadA = pa == null || pa.skills.lifepoints <= 0
            val deadB = pb == null || pb.skills.lifepoints <= 0
            val winner = when { deadA && !deadB && pa != null -> f.b; deadB && !deadA && pb != null -> f.a; else -> null }
            if (winner != null || tick - f.lastActive > QUIET_TICKS || pa == null || pb == null) {
                live.remove(k)
                end(f, winner)
            }
        }
    }

    /** One tick of a replay: both fighters as the feed has them, each one's kit when it changed, and the projectiles
     *  either sent or was hit by. */
    private fun frame(f: Fight, tick: Int, pa: Player?, pb: Player?, shot: List<Map<String, Any?>>) {
        val kits = HashMap<String, Map<String, Any?>>()
        for (p in listOfNotNull(pa, pb)) {
            val n = Live.key(p)
            val k = Views.kit(p)
            val was = f.kits[n]
            if (was == k) continue
            val other = (if (p === pa) pb else pa)?.let { f.kits[Live.key(it)] }
            if (was != null) tally(f.tally.getOrPut(n) { Tally() }, was, k, other)
            else if ((k["prayer"] as Map<*, *>)["active"].let { it is List<*> && it.isNotEmpty() }) f.tally.getOrPut(n) { Tally() }.prayed = true
            f.kits[n] = k
            kits[n] = k
        }
        val sides = setOf(f.a, f.b)
        f.frames.add(mapOf("t" to tick - f.startTick, "e" to listOf(pa?.let { Feed.frame(it) }, pb?.let { Feed.frame(it) }), "k" to kits.ifEmpty { null },
            "p" to shot.filter { it["from"] in sides || it["at"] in sides }.ifEmpty { null }))
    }

    private fun tally(t: Tally, was: Map<String, Any?>, now: Map<String, Any?>, other: Map<String, Any?>?) {
        if ((now["food"] as Int) < (was["food"] as Int)) t.eats++
        if ((now["spec"] as Int) < (was["spec"] as Int)) {
            t.specs++
            if ((other?.get("prayer") as? Map<*, *>)?.get("active").let { it is List<*> && it.any { p -> p.toString().startsWith("Protect From Melee") } }) t.specIntoPrayer++
        }
        if ((now["equipment"] as Map<*, *>)["weapon"].let { (it as? Map<*, *>)?.get("id") } != (was["equipment"] as Map<*, *>)["weapon"].let { (it as? Map<*, *>)?.get("id") }) t.switches++
        if ((now["prayer"] as Map<*, *>)["active"].let { it is List<*> && it.isNotEmpty() }) t.prayed = true
    }

    /** What stood out, for the list: the losing side's food left, specs into a protection prayer, a side that never prayed, a close win. */
    private fun marks(f: Fight, winner: String?): List<String> {
        val out = ArrayList<String>()
        val loser = if (winner == f.a) f.b else if (winner == f.b) f.a else null
        val name = { n: String -> f.plays[n] ?: n }
        if (loser != null) ((f.kits[loser]?.get("food") as? Int) ?: 0).let { if (it > 0) out.add("${name(loser)} died with $it food") }
        for (n in listOf(f.a, f.b)) {
            val t = f.tally[n] ?: Tally()
            if (t.specIntoPrayer > 0) out.add("${name(n)} specced into protect melee ${if (t.specIntoPrayer == 1) "once" else "${t.specIntoPrayer} times"}")
            if (!t.prayed && f.kits[n] != null) out.add("${name(n)} never prayed")
        }
        if (winner != null) (f.kits[winner]?.get("hp") as? List<*>)?.let { (c, m) -> if ((c as Int) * 5 <= (m as Int)) out.add("close: ${name(winner)} won on $c hp") }
        return out
    }

    /** Whether a fight of [a] and [b] may reach RL training: neither plays a Bench bot (Ladder.benchPlays). */
    internal fun learnable(a: String, b: String): Boolean = !Ladder.benchPlays(a) && !Ladder.benchPlays(b)

    private fun end(f: Fight, winner: String?) {
        val rec = linkedMapOf<String, Any?>("id" to f.id, "a" to f.a, "b" to f.b, "winner" to winner, "ko" to (winner != null), "kind" to f.kind,
            "game" to f.game, "match" to f.match, "actors" to f.actors, "rules" to f.rules, "stake" to f.stake, "x" to f.x, "y" to f.y, "z" to f.z, "start" to f.start, "end" to System.currentTimeMillis(), "hits" to f.hits.toList(),
            "weapon" to f.weapon.toMap(), "plays" to f.plays.toMap().ifEmpty { null })
        f.kit?.let { rec["kit"] = it }
        f.kitName?.let { rec["kit_name"] = it }
        // two who only squared up, with no hit landed and nobody down, fought nothing: the Bounty Hunter crater's bots
        // made millions of these records
        if (winner == null && f.hits.isEmpty()) return
        // a Bench bot's fight is evaluated, never learned from: no RL reader takes a record marked so (rs_rl.tally)
        if (!learnable(f.a, f.b)) rec["learn"] = false
        Ratings.record(rec)
        if (f.record && f.frames.isNotEmpty()) {
            rec["replay"] = true
            rec["marks"] = marks(f, winner)
            rec["left"] = f.kits.mapValues { (it.value["hp"] as List<*>)[0] }
            rec["counts"] = f.tally.mapValues { (_, t) -> mapOf("eats" to t.eats, "specs" to t.specs, "switches" to t.switches) }
            rec["ticks"] = f.frames.size
            val body = rec + mapOf("frames" to f.frames.toList())
            Replays.save(f.id, body)
        }
        Ladder.fought(rec)
        val kept = synchronized(past) { past.add(rec); kept(past.toList()).also { past.clear(); past.addAll(it) } }
        // inside a game a knockout is one moment of it, not its result (a Fist of Guthix round's kill read as "beat" beside the game's tie)
        val loser = if (winner == f.a) f.b else f.a
        if (!botsOnly(rec)) Lines.add("event", winner ?: f.a, if (winner != null) (if (f.game != null) "$winner knocked out $loser" else "$winner beat $loser") else "${f.a} and ${f.b} broke off",
            mapOf("event" to "fight_end", "actors" to f.actors.values.distinct(), "game" to f.game, "match" to f.match, "x" to f.x, "y" to f.y, "z" to f.z))
        try {
            file.parentFile.mkdirs()
            if (file.length() > MAX_FILE_BYTES) file.writeText(kept.joinToString("") { JSONValue.toJSONString(it) + "\n" })
            else file.appendText(JSONValue.toJSONString(rec) + "\n")
        } catch (_: Exception) {}
    }

    /** /api/fights: live, pending (challenges and duels being set up), past (newest first, within [days]) and the games' results still on the rail. */
    /**
     * The fights page's data. [lite]: only who is fighting whom now (no hits, no past, no results), for the app bar's
     * count and the tiles' swords while the Fights view is closed: the full view is ~500 KB with a busy world's bots.
     */
    fun view(days: Int, lite: Boolean = false): Map<String, Any?> {
        if (lite) return mapOf("live" to live.values.map { f -> mapOf("id" to f.id, "a" to f.a, "b" to f.b, "kind" to f.kind, "game" to f.game, "actors" to f.actors, "start" to f.start, "plays" to f.plays.toMap()) },
            "pending" to emptyList<Any>(), "past" to emptyList<Any>(), "results" to emptyList<Any>())
        val from = System.currentTimeMillis() - days * 86_400_000L
        return mapOf(
            "live" to live.values.map { f ->
                mapOf("id" to f.id, "a" to f.a, "b" to f.b, "kind" to f.kind, "game" to f.game, "match" to f.match, "actors" to f.actors, "rules" to f.rules, "stake" to f.stake, "x" to f.x, "y" to f.y, "z" to f.z,
                    "start" to f.start, "hp" to f.hp.toMap(), "hits" to f.hits.takeLast(40), "weapon" to f.weapon.toMap(), "plays" to f.plays.toMap(), "record" to f.record)
            },
            "pending" to pending.values.map { d ->
                mapOf("a" to d.a, "b" to d.b, "actors" to d.actors, "state" to d.state, "rules" to d.rules, "stake" to d.stake, "x" to d.x, "y" to d.y, "z" to d.z, "since" to d.since)
            },
            "past" to synchronized(past) { past.filter { ((it["end"] as? Number)?.toLong() ?: 0L) > from }.reversed() },
            "results" to Lines.since(0).filter { it["event"] == "game_result" }.reversed(),
        )
    }

    /** A character's record: fights, wins (and how many of them over a scripted bot: rule A2), KOs, escapes, streak, favourite weapon. */
    fun stats(name: String): Map<String, Any?>? {
        val mine = synchronized(past) { past.filter { it["a"] == name || it["b"] == name } }
        if (mine.isEmpty()) return null
        val won = mine.count { it["winner"] == name }
        var streak = 0
        for (f in mine.reversed()) { if (f["winner"] == name) streak++ else break }
        val weapon = mine.mapNotNull { (it["weapon"] as? Map<*, *>)?.get(name)?.toString() }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        val wonBots = mine.count { it["winner"] == name && (it["actors"] as? Map<*, *>)?.get(if (it["a"] == name) it["b"] else it["a"]) == Actor.BOT }
        return mapOf("n" to mine.size, "won" to won, "wonBots" to wonBots, "ko" to mine.count { it["winner"] == name && it["ko"] == true },
            "escapes" to mine.count { it["winner"] == null }, "stakes" to mine.filter { it["winner"] == name }.sumOf { (it["stake"] as? Number)?.toLong() ?: 0L }, "streak" to streak, "weapon" to weapon)
    }

    fun liveCount() = live.size
}
