package platform.live

import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.net.packet.`in`.Packet
import platform.live.StaffTools.DAY
import platform.live.StaffTools.HOUR
import platform.live.StaffTools.MINUTE
import platform.live.StaffTools.put
import platform.live.StaffTools.rows
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * academy: who plays like a script (the staff portal's Bot watch tab, [StaffTools]). Three kinds of evidence:
 * - hours: how long is played, when, and whether there is ever a rest a person needs;
 * - rhythm: how little the play varies, from one wait to the next and from one hour to the next;
 * - hands: clicks no hand makes (the crude scripts).
 * A script that varies its clicks to look like a person's shows itself in the first two ([BotHabits]). Of each kind only
 * the strongest sign counts, so a flag takes one thing no person does, or two kinds that agree.
 *
 * The client tells the world of every mouse press, where on the window and how long since the last one, counted by the
 * client itself in twentieths of a second, so the network's delays do not blur it. A player's latest presses are kept in
 * memory and each hour's sums in the file; once a minute each player on is judged by [SIGNS], and one with enough points
 * is flagged for staff with the signs in words.
 *
 * A person's own play only: while an AI holds the controls (platform.live.Actor) nothing is noted.
 */
object BotWatch {
    class Sign(val label: String, val points: Int, val kind: String)
    val KINDS = linkedMapOf("hours" to "Hours", "rhythm" to "Rhythm", "hands" to "Hands")
    val SIGNS = linkedMapOf(
        "no_rest" to Sign("Never rests", 3, "hours"),
        "round_clock" to Sign("Round the clock", 2, "hours"),
        "long_day" to Sign("Long day", 2, "hours"),
        "long_week" to Sign("Long week", 2, "hours"),
        "long_training" to Sign("Trains one skill for too long", 2, "hours"),
        "odd_hours" to Sign("Unusual hours", 1, "hours"),
        "no_break" to Sign("No break", 1, "hours"),
        "same_pace" to Sign("Same pace every hour", 2, "rhythm"),
        "same_xp" to Sign("Same XP every hour", 2, "rhythm"),
        "same_waits" to Sign("Same waits every hour", 2, "rhythm"),
        "timetable" to Sign("Keeps a timetable", 2, "rhythm"),
        "even_waits" to Sign("Waits too even", 1, "rhythm"),
        "pattern" to Sign("Repeated pattern", 3, "hands"),
        "no_clicks" to Sign("Actions without clicks", 3, "hands"),
        "steady" to Sign("Steady clicks", 3, "hands"),
        "rapid" to Sign("Rapid clicks", 2, "hands"),
        "spot" to Sign("Same spot", 1, "hands"))

    /** One mouse press: when the world had it, twentieths of a second since the one before by the client's clock (-1: after a pause), where. */
    class Press(val at: Long, val gap: Int, val x: Int, val y: Int)

    /** The client's units of a gap, in milliseconds. */
    const val UNIT = 50
    /** Presses kept a player. */
    const val KEPT = 800
    /** A pause this long is a break. */
    const val BREAK = 5 * MINUTE
    /** The server reads a gap's low 11 bits (102 seconds): a longer one is told by its own clock, and is no gap. */
    private const val LONGEST = 100_000L
    /** Presses closer together than this (0.4 s) are too near the client's unit to call steady: that is "rapid"'s. */
    private const val STEADY_FROM = 8
    /** Waits needed to say they are too even. */
    private const val EVEN_FROM = 200

    /** What a player's hand did, in memory while the world runs: written by the game thread, read by the page and the minute's turn. */
    class Hand(val uid: Int) {
        internal val presses = ArrayDeque<Press>()
        /** By minute (epoch), the last hour: presses and actions. */
        internal val clicks = HashMap<Long, Int>(); internal val actions = HashMap<Long, Int>()
        @Volatile var last = 0L; internal set
        /** Since when it has played without a [BREAK]. */
        @Volatile var since = 0L; internal set
        internal var noted = 0L

        private fun input(now: Long) { if (now - last >= BREAK) since = now; last = now }
        @Synchronized fun press(now: Long, gap: Int, x: Int, y: Int) {
            val before = presses.lastOrNull()?.at ?: 0L
            presses.addLast(Press(now, if (now - before > LONGEST) -1 else gap, x, y))
            while (presses.size > KEPT) presses.removeFirst()
            clicks.merge(now / MINUTE, 1, Int::plus); input(now)
        }
        @Synchronized fun action(now: Long) { actions.merge(now / MINUTE, 1, Int::plus); input(now) }
        @Synchronized fun recent(from: Long): List<Press> = presses.filter { it.at >= from }
        @Synchronized fun count(of: Map<Long, Int>, from: Long, to: Long): Int = (from..to).sumOf { of[it] ?: 0 }
        @Synchronized internal fun trim(minute: Long) { clicks.keys.removeIf { it < minute - 60 }; actions.keys.removeIf { it < minute - 60 } }
    }

    private val hands = ConcurrentHashMap<Int, Hand>()
    fun hand(uid: Int): Hand = hands.computeIfAbsent(uid) { Hand(it) }

    /** Every packet, as the game takes it (PacketProcessor). A click that walks up to something sends its walk beside the action: one action. */
    @JvmStatic fun seen(pkt: Packet) {
        if (!StaffTools.on) return
        val p = when (pkt) {
            is Packet.TrackingMouseClick -> pkt.player
            is Packet.ItemAction -> pkt.player; is Packet.NpcAction -> pkt.player; is Packet.SceneryAction -> pkt.player
            is Packet.PlayerAction -> pkt.player; is Packet.GroundItemAction -> pkt.player; is Packet.UseWithItem -> pkt.player
            is Packet.UseWithNpc -> pkt.player; is Packet.UseWithScenery -> pkt.player; is Packet.UseWithGroundItem -> pkt.player
            is Packet.UseWithPlayer -> pkt.player; is Packet.WorldspaceWalk -> pkt.player; is Packet.MinimapWalk -> pkt.player
            else -> return
        }
        if (!StaffTools.person(p) || Actor.of(p) != Actor.PERSON || StaffTools.setting("bots") == 0) return
        val now = System.currentTimeMillis()
        val h = hand(p.details.uid)
        // the packet's word is the window's y above its x: the decoder's names for them are the other way round
        if (pkt is Packet.TrackingMouseClick) h.press(now, pkt.delay, pkt.y, pkt.x) else h.action(now)
    }

    /** A sign [h] shows now, in words. */
    class Shown(val sign: String, val text: String)

    /** What [h]'s presses and actions show at [now]. */
    fun judge(h: Hand, now: Long): List<Shown> {
        val out = ArrayList<Shown>()
        val set = StaffTools::setting
        val window = set("window_minutes")
        val presses = h.recent(now - window * MINUTE)
        val n = presses.size
        fun pct(part: Int, of: Int) = if (of == 0) 0 else 100 * part / of
        if (n >= set("min_clicks")) {
            val gaps = presses.map { it.gap }.filter { it >= 0 }
            val middle = gaps.sorted().getOrElse(gaps.size / 2) { 0 }
            val steady = pct(gaps.count { it in middle - 1..middle + 1 }, n)
            if (middle >= STEADY_FROM && steady >= set("steady_pct")) out += Shown("steady", "$steady% of $n clicks came ${seconds(middle)} seconds apart")
            else if (middle >= STEADY_FROM && gaps.size >= EVEN_FROM) gaps.sorted().let { g ->
                // a person's waits have a long tail (a look away, a drink, a message) and some quick pairs: a random wait
                // between two bounds has neither, however wide it is
                val (short, long) = g[g.size / 20] to g[g.size * 19 / 20]
                if (long * 100 <= middle * set("even_pct") && short * 2 >= middle) out += Shown("even_waits", "of $n waits between clicks hardly one was under ${seconds(short)} or over ${seconds(long)} seconds: no pauses, no quick pairs")
            }
            val spots = presses.groupingBy { it.x to it.y }.eachCount()
            val spot = pct(spots.values.max(), n)
            if (spot >= set("spot_pct")) out += Shown("spot", "$spot% of $n clicks were on one pixel")
            // a round of places, two or more, gone through again and again: each press where the one a round before was
            else (2..40).filter { n >= 5 * it }.map { round -> round to pct((round until n).count { presses[it].x == presses[it - round].x && presses[it].y == presses[it - round].y && moved(presses, it, round) }, n - round) }
                .maxByOrNull { it.second }?.takeIf { it.second >= set("pattern_pct") }?.let { (round, share) -> out += Shown("pattern", "$share% of $n clicks repeated the same $round places in the same order, to the pixel") }
        }
        val minute = now / MINUTE
        val rapid = (minute - window until minute).windowed(5).filter { w -> w.all { h.count(h.clicks, it, it) >= set("rapid_clicks") } }
        if (rapid.isNotEmpty()) out += Shown("rapid", "${rapid.last().minOf { h.count(h.clicks, it, it) }} clicks a minute or more, five minutes on end")
        val acts = h.count(h.actions, minute - window, minute); val clicks = h.count(h.clicks, minute - window, minute)
        if (acts >= set("no_click_actions") && clicks * 4 < acts) out += Shown("no_clicks", "$acts actions with $clicks mouse clicks in $window minutes")
        val on = if (now - h.last < BREAK && h.since > 0) now - h.since else 0L
        if (on >= set("no_break_hours") * HOUR) out += Shown("no_break", "played ${on / HOUR} hours without a five-minute pause")
        return out
    }

    /** Whether the round of [round] presses that ends at [i] was on more than one place: standing still is "spot"'s. */
    private fun moved(presses: List<Press>, i: Int, round: Int) = (i - round + 1 until i).any { presses[it].x != presses[i].x || presses[it].y != presses[i].y }
    private fun seconds(units: Int) = "%.2f".format(java.util.Locale.ROOT, units * UNIT / 1000.0)
    /** The strongest sign of each kind, added up. */
    fun points(shown: List<Shown>) = shown.map { SIGNS.getValue(it.sign) }.groupBy { it.kind }.values.sumOf { l -> l.maxOf { it.points } }

    /** A minute's turn (game thread): who is on and where, judged on the staff tools' own thread. */
    fun turn(people: List<Player>, now: Long) {
        if (StaffTools.setting("bots") == 0) return
        for (p in people) {
            val (uid, name) = p.details.uid to Live.key(p); val place = "${p.location.x}, ${p.location.y}, ${p.location.z}"
            val gained = gained(p) // while an AI plays, what it trains is not the player's
            StaffTools.work { minute(uid, name, place, now, if (Actor.of(p) == Actor.PERSON) gained else emptyMap()) }
        }
    }

    /** Each skill's XP when last looked at (game thread). */
    private val had = ConcurrentHashMap<Int, IntArray>()
    /** The XP [p] gained since the last look, by skill. */
    private fun gained(p: Player): Map<Int, Int> {
        val now = IntArray(Skills.NUM_SKILLS) { p.skills.getExperience(it).toInt() }
        val was = had.put(p.details.uid, now) ?: return emptyMap()
        return now.indices.filter { now[it] > was[it] }.associateWith { now[it] - was[it] }
    }

    /** [uid]'s minute: its activity kept, its signs judged, a flag raised or added to. */
    internal fun minute(uid: Int, name: String, place: String, now: Long, gained: Map<Int, Int> = emptyMap()) {
        val h = hand(uid)
        val m = now / MINUTE - 1 // the last whole minute
        if (h.noted < m) {
            // training that needs no hand for a while is play too
            if (now - h.last < BREAK || gained.isNotEmpty())
                BotHabits.note(uid, m * MINUTE, h.count(h.clicks, m, m), h.count(h.actions, m, m), gained, h.recent(m * MINUTE / HOUR * HOUR).map { it.gap })
            h.noted = m; h.trim(m)
        }
        if (now - h.last >= BREAK && gained.isEmpty()) return
        val shown = shown(h, now)
        if (points(shown) >= StaffTools.setting("flag_points")) flag(h, name, place, shown, now)
    }

    private fun shown(h: Hand, now: Long) = (judge(h, now) + BotHabits.of(h.uid, now)).sortedBy { SIGNS.keys.indexOf(it.sign) }

    /** The minutes [uid] played in the last 24 hours. */
    private fun day(uid: Int, now: Long): Int = StaffTools.db { c -> c.rows("SELECT COALESCE(SUM(minutes), 0) FROM activity WHERE uid = ? AND hour > ?", uid, now / HOUR - 24) { it.getInt(1) }.first() }

    /** One open flag a player: seen again, it keeps the most points and every sign shown, each in its latest words. */
    private fun flag(h: Hand, name: String, place: String, shown: List<Shown>, now: Long) = StaffTools.db { c ->
        val open = c.rows("SELECT id, points, signs FROM flags WHERE uid = ? AND state = 'open'", h.uid) { Triple(it.getLong(1), it.getInt(2), it.getString(3)) }.firstOrNull()
        val signs = LinkedHashMap<String, Any?>()
        (StaffTools.parse(open?.third) as? Map<*, *>)?.forEach { (k, v) -> signs[k.toString()] = v }
        shown.forEach { signs[it.sign] = it.text }
        val clicks = StaffTools.json(h.recent(0).takeLast(200).map { listOf(it.gap, it.x, it.y) })
        if (open != null) {
            if (points(shown) >= open.second) c.put("UPDATE flags SET clicks = ?, place = ? WHERE id = ?", clicks, place, open.first)
            c.put("UPDATE flags SET name = ?, last = ?, points = ?, signs = ? WHERE id = ?", name, now, maxOf(open.second, points(shown)), StaffTools.json(signs), open.first)
        } else {
            val quiet = now - StaffTools.setting("quiet_days") * DAY
            if (c.rows("SELECT 1 FROM flags WHERE uid = ? AND state = 'cleared' AND closed > ?", h.uid, quiet) { 1 }.isNotEmpty()) return@db
            c.put("INSERT INTO flags(uid, name, first, last, points, signs, clicks, place, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'open')", h.uid, name, now, now, points(shown), StaffTools.json(signs), clicks, place)
        }
    }

    /** Logged out: its presses stay (a script logs in again); one not back within a day is dropped here. */
    fun left(p: Player) { val now = System.currentTimeMillis(); had.remove(p.details.uid); hands.values.removeIf { it.uid != p.details.uid && now - it.last > DAY } }
    fun forget(uid: Int) { hands.remove(uid); had.remove(uid) }

    /** Staff's answer to flag [id]: "cleared" (not flagged again for quiet_days) or "confirmed" (what follows is theirs to do). */
    fun close(by: Moderation.By, id: Long, verdict: String, note: String): Map<String, Any?> {
        if (verdict !in setOf("cleared", "confirmed")) throw Moderation.Refused("cleared or confirmed.")
        val name = StaffTools.db { c ->
            c.rows("SELECT name FROM flags WHERE id = ? AND state = 'open'", id) { it.getString(1) }.firstOrNull()?.also {
                c.put("UPDATE flags SET state = ?, actor = ?, note = ?, closed = ? WHERE id = ?", verdict, by.name, note, System.currentTimeMillis(), id) }
        } ?: throw Moderation.Refused("That flag is answered already.")
        Moderation.record(by, "botflag", name, 0, "$verdict${if (note.isEmpty()) "" else ": $note"}")
        return mapOf("ok" to true, "message" to if (verdict == "cleared") "$name is cleared." else "$name is confirmed. Nothing was done to the account.")
    }

    private val FLAG = "SELECT id, name, first, last, points, signs, clicks, place, state, actor, note, uid FROM flags"
    private fun flagRow(r: java.sql.ResultSet) = linkedMapOf("id" to r.getLong(1), "name" to r.getString(2), "first" to at(r.getLong(3)), "last" to at(r.getLong(4)), "points" to r.getInt(5),
        "signs" to (StaffTools.parse(r.getString(6)) as Map<*, *>).entries.sortedBy { SIGNS.keys.indexOf(it.key) }.map { (k, v) -> mapOf("label" to (SIGNS[k]?.label ?: k), "text" to v) },
        "clicks" to StaffTools.parse(r.getString(7)), "place" to r.getString(8), "state" to r.getString(9), "actor" to r.getString(10), "note" to r.getString(11), "uid" to r.getInt(12))
    private fun at(ms: Long) = Instant.ofEpochMilli(ms).toString()

    /** [uid]'s flags, newest first. */
    fun flags(uid: Int) = StaffTools.db { c -> c.rows("$FLAG WHERE uid = ? ORDER BY id DESC LIMIT 20", uid, row = ::flagRow) }

    /** What [uid] shows now: the numbers behind the signs, and the signs. */
    fun now(uid: Int, now: Long = System.currentTimeMillis()): Map<String, Any?> {
        val h = hands[uid] ?: Hand(uid)
        val minute = now / MINUTE; val window = StaffTools.setting("window_minutes")
        val day = day(uid, now)
        val shown = shown(h, now)
        return linkedMapOf("clicks" to h.count(h.clicks, minute - window, minute), "actions" to h.count(h.actions, minute - window, minute), "minutes" to window,
            "straight" to (h.takeIf { now - it.last < BREAK && it.since > 0 }?.let { (now - it.since) / MINUTE } ?: 0L), "day" to day, "points" to points(shown),
            "signs" to shown.map { mapOf("label" to SIGNS.getValue(it.sign).label, "text" to it.text) })
    }

    /** The flags waiting, the most points first, each with its week of play. */
    fun open(): List<Map<String, Any?>> = StaffTools.db { c -> c.rows("$FLAG WHERE state = 'open' ORDER BY points DESC, last DESC LIMIT 100", row = ::flagRow) }.map { it + ("week" to BotHabits.week(it["uid"] as Int)) }

    /** The Bot watch tab: the flags waiting, those answered lately, and everyone on. */
    fun view(): Map<String, Any?> {
        val on = core.game.world.repository.Repository.players.toList().filterNotNull().filter { it.isActive && StaffTools.person(it) }.map { it.details.uid to Live.key(it) }
        return mapOf("ok" to true, "watching" to (StaffTools.setting("bots") == 1), "needed" to StaffTools.setting("flag_points"),
            "open" to open(),
            "answered" to StaffTools.db { c -> c.rows("$FLAG WHERE state <> 'open' ORDER BY closed DESC LIMIT 50", row = ::flagRow) }.map { it - "clicks" },
            "online" to on.map { (uid, name) -> mapOf<String, Any?>("name" to name) + now(uid) }.sortedByDescending { it["points"] as Int }.take(300))
    }
}
