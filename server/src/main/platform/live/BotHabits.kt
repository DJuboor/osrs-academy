package platform.live

import core.game.node.entity.skill.Skills
import platform.live.BotWatch.Shown
import platform.live.StaffTools.DAY
import platform.live.StaffTools.HOUR
import platform.live.StaffTools.MINUTE
import platform.live.StaffTools.put
import platform.live.StaffTools.rows
import java.time.Instant
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * academy: how a player plays over hours and days ([BotWatch]'s other half). A script written to click like a person,
 * with every wait and place varied, still does not sleep, keep odd hours by accident, tire, wander off or speed up: its
 * hours are as alike as its waits are different. So what is kept of each hour is how long was played, how many actions
 * and clicks it had, how the waits between them were spread and what was trained; and what is judged is the time played,
 * the rest taken, the hours of the day, and how little one hour differs from the next.
 *
 * Kept by the staff tools' own thread (the tables activity, training and sessions) and judged there.
 */
object BotHabits {
    /** One hour (epoch) of play: minutes, actions, clicks, and the middle and the long (nine in ten are shorter) wait between clicks, 0 where too few. */
    class Hour(val hour: Long, val minutes: Int, val actions: Int, val clicks: Int, val gap: Int, val long: Int)
    class Trained(val hour: Long, val skill: Int, val xp: Long, val minutes: Int)
    class Session(val start: Long, val end: Long)

    /** Away this long, the next minute of play begins another session. */
    private const val APART = 30 * MINUTE
    /** An hour is compared with others when it was played nearly whole. */
    private const val WHOLE = 50

    // ---- kept ----

    /** The minute from [at] was played by [uid]: [gained] is the XP by skill, [gaps] the hour's waits so far. */
    internal fun note(uid: Int, at: Long, clicks: Int, actions: Int, gained: Map<Int, Int>, gaps: List<Int>) = StaffTools.db { c ->
        val hour = at / HOUR
        val sorted = gaps.filter { it >= 0 }.sorted()
        val (gap, long) = if (sorted.size < 50) 0 to 0 else sorted[sorted.size / 2] to sorted[sorted.size * 9 / 10]
        c.put("INSERT OR IGNORE INTO activity VALUES (?, ?, 0, 0, 0, 0, 0)", uid, hour)
        c.put("UPDATE activity SET minutes = minutes + 1, clicks = clicks + ?, actions = actions + ?, gap = ?, long = ? WHERE uid = ? AND hour = ?", clicks, actions, gap, long, uid, hour)
        for ((skill, xp) in gained) {
            c.put("INSERT OR IGNORE INTO training VALUES (?, ?, ?, 0, 0)", uid, hour, skill)
            c.put("UPDATE training SET xp = xp + ?, minutes = minutes + 1 WHERE uid = ? AND hour = ? AND skill = ?", xp, uid, hour, skill)
        }
        if (c.put("UPDATE sessions SET finish = ? WHERE uid = ? AND start = (SELECT MAX(start) FROM sessions WHERE uid = ?) AND finish >= ?", at + MINUTE, uid, uid, at - APART) == 0)
            c.put("INSERT OR REPLACE INTO sessions VALUES (?, ?, ?)", uid, at, at + MINUTE)
    }

    /** What [uid] shows at [now] by what is kept of it. */
    fun of(uid: Int, now: Long): List<Shown> {
        val hour = now / HOUR
        val (hours, trained, sessions) = StaffTools.db { c -> Triple(
            c.rows("SELECT hour, minutes, actions, clicks, gap, long FROM activity WHERE uid = ? AND hour > ? ORDER BY hour", uid, hour - 30 * 24) { Hour(it.getLong(1), it.getInt(2), it.getInt(3), it.getInt(4), it.getInt(5), it.getInt(6)) },
            c.rows("SELECT hour, skill, xp, minutes FROM training WHERE uid = ? AND hour > ? ORDER BY hour", uid, hour - 24) { Trained(it.getLong(1), it.getInt(2), it.getLong(3), it.getInt(4)) },
            c.rows("SELECT start, finish FROM sessions WHERE uid = ? AND start > ? ORDER BY start", uid, now - 7 * DAY) { Session(it.getLong(1), it.getLong(2)) }) }
        return judge(hours, trained, sessions, now)
    }

    /** The minutes [uid] played in each of the last 168 hours, the oldest first, and the first one's time: a week at a glance. */
    fun week(uid: Int, now: Long = System.currentTimeMillis()): Map<String, Any?> {
        val first = now / HOUR - 167
        val by = StaffTools.db { c -> c.rows("SELECT hour, minutes FROM activity WHERE uid = ? AND hour >= ?", uid, first) { it.getLong(1) to it.getInt(2) } }.toMap()
        return mapOf("from" to first * HOUR, "minutes" to (0L until 168L).map { by[first + it] ?: 0 })
    }

    // ---- judged ----

    /** [hours] are the last 30 days', [trained] the last 24 hours', [sessions] the last 7 days', each the oldest first. */
    fun judge(hours: List<Hour>, trained: List<Trained>, sessions: List<Session>, now: Long): List<Shown> {
        val out = ArrayList<Shown>()
        val set = StaffTools::setting
        val hour = now / HOUR
        val day = hours.filter { it.hour > hour - 24 }
        val week = hours.filter { it.hour > hour - 7 * 24 }

        // how long, and when
        val today = day.sumOf { it.minutes }
        if (today >= set("long_day_hours") * 60) out += Shown("long_day", "played ${today / 60} of the last 24 hours")
        val whole = week.sumOf { it.minutes }
        if (whole >= set("week_hours") * 60) out += Shown("long_week", "played ${whole / 60} hours in the last 7 days, ${"%.1f".format(Locale.ROOT, whole / 420.0)} a day")
        val lately = hours.filter { it.hour > hour - 48 }.associate { it.hour to it.minutes }
        if (lately.values.sum() >= 24 * 60) {
            var run = 0; var rest = 0
            for (t in hour - 47..hour) { run = if ((lately[t] ?: 0) < 10) run + 1 else 0; rest = maxOf(rest, run) }
            if (rest < set("rest_hours")) out += Shown("no_rest", "played ${lately.values.sum() / 60} of the last 48 hours; the longest rest was under ${rest + 1} hours")
        }
        // whoever sleeps leaves some six hours of the clock nearly empty, wherever they live
        if (whole >= 40 * 60 && week.map { it.hour / 24 }.distinct().size >= 4) {
            val clock = clock(week)
            val quiet = (0 until 24).minOf { h -> (0 until 6).sumOf { clock[(h + it) % 24] } }
            val share = 100 * quiet / whole
            if (share >= set("round_clock_pct")) out += Shown("round_clock", "even the quietest 6 hours of the day hold $share% of the week's play: no time of day it sleeps")
        }
        val before = hours.filter { it.hour <= hour - 24 }
        val played = before.sumOf { it.minutes }
        if (played >= 30 * 60 && before.last().hour - before.first().hour >= 10 * 24) {
            val clock = clock(before)
            val odd = day.filter { clock[(it.hour % 24).toInt()] * 100 < played }.sumOf { it.minutes }
            if (odd >= 180) out += Shown("odd_hours", "played ${odd / 60} hours today at times of day it hardly ever played before")
        }
        // hitpoints come with every fight: the skill beside them says what was trained
        trained.filter { it.skill != Skills.HITPOINTS }.groupBy { it.skill }.mapValues { (_, l) -> l.sumOf { it.minutes } }.maxByOrNull { it.value }?.takeIf { it.value >= set("train_hours") * 60 }?.let { (skill, minutes) ->
            out += Shown("long_training", "trained ${Skills.SKILL_NAME[skill]} for ${minutes / 60} of the last 24 hours") }

        // how little one hour differs from the next
        val most = set("vary_pct"); val need = set("vary_hours")
        val full = day.filter { it.minutes >= WHOLE }
        alike(full.filter { it.actions >= 3 * it.minutes }.map { it.actions.toDouble() / it.minutes }, need)?.takeIf { it <= most }?.let {
            out += Shown("same_pace", "$need hours of play each with the same number of actions, within ${said(it)}%") }
        val minutes = full.associate { it.hour to it.minutes }
        trained.filter { it.skill != Skills.HITPOINTS && it.minutes >= 30 && it.hour in minutes }.groupBy { it.skill }
            .mapNotNull { (skill, l) -> alike(l.map { it.xp.toDouble() / minutes.getValue(it.hour) }, need)?.let { skill to it } }.minByOrNull { it.second }?.takeIf { it.second <= most }?.let { (skill, by) ->
                out += Shown("same_xp", "$need hours of ${Skills.SKILL_NAME[skill]} each at the same XP an hour, within ${said(by)}%") }
        val waits = full.filter { it.gap > 0 }
        if (waits.size >= need) waits.windowed(need).minOf { w -> maxOf(vary(w.map { it.gap.toDouble() }), vary(w.map { it.long.toDouble() })) }.takeIf { it <= most }?.let {
            out += Shown("same_waits", "$need hours of play with the waits between clicks spread the same way, within ${said(it)}%: no tiring, no speeding up") }

        // a timetable: begun at the same minute, or as long to the minute, day after day
        val days = set("schedule_days")
        val real = sessions.filter { it.end - it.start >= APART }
        real.map { s -> s to real.filter { abs((it.start - s.start + DAY / 2).mod(DAY) - DAY / 2) <= 3 * MINUTE }.map { it.start / DAY }.distinct().size }.maxByOrNull { it.second }?.takeIf { it.second >= days }?.let { (s, n) ->
            out += Shown("timetable", "began to play within 3 minutes of ${Instant.ofEpochMilli(s.start).toString().substring(11, 16)} UTC on $n of 7 days") }
            // the one still being played has no length yet
            ?: real.filter { it.end - it.start >= HOUR && now - it.end > APART }.map { it.end - it.start }.let { l -> l.map { a -> a to l.count { abs(it - a) * 100 <= a * 2 } }.maxByOrNull { it.second } }?.takeIf { it.second >= days }?.let { (length, n) ->
                out += Shown("timetable", "$n times played for the same ${length / HOUR} h ${length % HOUR / MINUTE} min, within 2%") }
        return out
    }

    private fun clock(hours: List<Hour>) = IntArray(24).also { for (h in hours) it[(h.hour % 24).toInt()] += h.minutes }
    /** How far [l] spreads about its mean, in % of it (the standard deviation). */
    internal fun vary(l: List<Double>): Double { val mean = l.average(); return if (mean <= 0) 100.0 else 100 * sqrt(l.sumOf { (it - mean) * (it - mean) } / l.size) / mean }
    /** The least that [need] of [l] in a row vary; null with fewer. */
    private fun alike(l: List<Double>, need: Int): Double? = if (l.size < need) null else l.windowed(need).minOf(::vary)
    private fun said(pct: Double) = "%.1f".format(Locale.ROOT, pct)
}
