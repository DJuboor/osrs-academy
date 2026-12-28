package platform.live

import core.auth.Auth
import core.game.world.repository.Repository
import platform.live.StaffTools.DAY
import platform.live.StaffTools.HOUR
import platform.live.StaffTools.put
import platform.live.StaffTools.rows
import java.time.Instant

/**
 * academy: the staff portal's Overview, where world.staff_tools is on: the players worth a look, the most
 * pressing first, each with the reasons in words, so nobody has to go through the players one by one. It gathers what
 * [BotWatch] flagged, what [EconomyWatch] found unexplained or too fast, and what [GoldWatch] kept over the last week. What honest play does all the time (a friend's gift,
 * a good week, a fast hour) puts nobody here by itself: it is told on the card of a player who is here for a [Reason] that is
 * [Reason.alone] enough. "Nothing wrong" takes a player off until something new happens ([handled]); nothing here acts on a player.
 */
object Attention {
    /** Coins that came from nothing a player had before; a shop, an alchemy or the exchange only turns one thing into another. */
    private val FOUND = setOf("drops", "kill_coins", "clues", "thieving", "coinshare", "starting_coins", "graves", "quests", "minigames", "chests", "random_events", "activities", "holiday", "kills")
    private const val WEEK = 7 * DAY

    /** How many times a dial's sum (Big movement, Big week) is out of the ordinary by itself. */
    private const val HUGE = 10

    /** One reason: a few words, the rest of it, the other players it names, how much it weighs, and whether it is enough [alone] to list a player. */
    private class Reason(val label: String, val text: String, val players: List<String>, val weight: Int, val money: Long, val alone: Boolean)
    private class Move(val time: Long, val a: Int, val aName: String, val b: Int, val bName: String, val gave: Long, val back: Long)
    private class Deal(val name: String, var net: Long = 0, var times: Int = 0)

    fun view(now: Long = System.currentTimeMillis()): Map<String, Any?> {
        val from = now - WEEK
        GoldWatch.flush(); EconomyWatch.flush(); StaffTools.settle()
        val big = StaffTools.setting("big_move").toLong(); val least = StaffTools.setting("keep_from").toLong(); val week = StaffTools.setting("big_week").toLong()
        val flags = BotWatch.open().associateBy { it["uid"] as Int }
        val odd = EconomyWatch.events(now, from).filter { it.uid > 0 && !it.staff }.groupBy { it.uid }
        val owners = Staff.ownersCharacters()
        val out = ArrayList<Pair<Int, Map<String, Any?>>>()
        val homes = HashMap<String, String>()
        fun home(name: String?) = if (name == null) null else homes.getOrPut(name) { platform.accounts.Characters.owner(name) }
        val played = StaffTools.db { c ->
            val seen = c.rows("SELECT uid, time FROM seen") { it.getInt(1) to it.getLong(2) }.toMap()
            fun since(uid: Int) = maxOf(from, seen[uid] ?: 0L)
            val names = c.rows("SELECT uid, name FROM holdings") { it.getInt(1) to it.getString(2) }.toMap(HashMap())
            flags.forEach { (uid, f) -> names[uid] = f["name"].toString() }
            odd.forEach { (uid, l) -> l[0].name?.let { names[uid] = it } }
            val moves = c.rows("SELECT time, a, a_name, b, b_name, a_value, b_value FROM moves WHERE time >= ? AND kind <> 'rise' ORDER BY id DESC LIMIT 50000", from) {
                Move(it.getLong(1), it.getInt(2), it.getString(3), it.getInt(4), it.getString(5), it.getLong(6), it.getLong(7)) }
            val worth = HashMap<Int, ArrayList<Pair<Long, Long>>>()
            c.rows("SELECT uid, time, total FROM worth WHERE time >= ? ORDER BY time", from) { r -> r.getInt(1).let { u -> if (r.getLong(2) >= since(u)) worth.getOrPut(u) { ArrayList() } += r.getLong(2) to r.getLong(3) } }
            val coins = HashMap<Int, HashMap<String, Long>>()
            c.rows("SELECT uid, hour, source, amount FROM income WHERE hour >= ? AND source LIKE 'in:%'", from / HOUR) { r -> r.getInt(1).let { u ->
                val source = r.getString(3).removePrefix("in:")
                if (r.getLong(2) * HOUR >= since(u) - HOUR && source in FOUND) coins.getOrPut(u) { HashMap() }.merge(source, r.getLong(4), Long::plus) } }

            // what each has from the others and gave them, by the other
            val deals = HashMap<Int, HashMap<Int, Deal>>()
            fun deal(me: Int, other: Int, name: String, net: Long, at: Long) { if (me > 0 && at > since(me)) deals.getOrPut(me) { HashMap() }.getOrPut(other) { Deal(name) }.let { it.net += net; it.times++ } }
            for (m in moves) {
                deal(m.b, m.a, m.aName, m.gave - m.back, m.time); deal(m.a, m.b, m.bName, m.back - m.gave, m.time)
                if (m.a > 0) names.putIfAbsent(m.a, m.aName); if (m.b > 0) names.putIfAbsent(m.b, m.bName)
            }

            for (uid in flags.keys + deals.keys + worth.keys + coins.keys + odd.keys) {
                if (names[uid] in owners) continue // whoever runs the world knows their own
                val reasons = ArrayList<Reason>()
                val flag = flags[uid]
                if (flag != null) reasons += Reason("Plays like a bot", "", emptyList(), 10 * (flag["points"] as Int), 0, true)
                // the Economy tab's, before all else
                odd[uid].orEmpty().forEach { reasons += Reason(it.label, "${gp(it.amount)}. ${it.text}", emptyList(), if (it.rank == 3) 60 else 40, it.amount, it.rank == 3) }
                val mine = deals[uid].orEmpty().filter { (other, d) -> maxOf(d.net, -d.net) < least || other < 0 || home(names[uid]) != home(d.name) }.values // between one person's own characters is nobody's gift
                val suspects = deals[uid].orEmpty().filterKeys { it in flags || odd[it].orEmpty().any { e -> e.rank == 3 } }.values.map { it.name }.toSet()
                val givers = mine.filter { it.net >= least }.sortedByDescending { it.net }
                val bigs = givers.filter { it.net >= big }
                for (g in bigs.take(3)) reasons += Reason("Was given wealth", "${gp(g.net)} more than went back, in ${times(g.times)}, from", listOf(g.name), 20, g.net, g.name in suspects || g.net >= big * HUGE)
                if (givers.size >= 3 && givers.sumOf { it.net } >= big) reasons += Reason("Collects from several players", "${gp(givers.sumOf { it.net })} from ${givers.size} players:", givers.take(6).map { it.name }, 15, givers.sumOf { it.net }, givers.sumOf { it.net } >= big * HUGE)
                // the giver of a big gift is named on the other's card, unless it is flagged itself: where a bot's gold goes
                if (flag != null) mine.filter { it.net <= -least }.sortedBy { it.net }.take(3).forEach { reasons += Reason("Passes wealth on", "${gp(-it.net)} in ${times(it.times)}, to", listOf(it.name), 15, -it.net, false) }
                val found = coins[uid].orEmpty()
                if (found.values.sum() >= week) found.maxByOrNull { it.value }!!.let { (source, n) -> reasons += Reason("Finds a lot of coins", "${gp(found.values.sum())} this week, most of it (${gp(n)}) from $source", emptyList(), 5, found.values.sum(), false) }
                worth[uid]?.takeIf { it.size > 1 }?.let { l ->
                    val rest = l.last().second - l.first().second - found.values.sum() - moves.filter { it.time >= l.first().first }.sumOf { if (it.b == uid) it.gave - it.back else if (it.a == uid) it.back - it.gave else 0L }
                    if (rest >= week) reasons += Reason("Grew without a clear source", "${gp(rest)} more than coins found and dealings with players explain: items found or made, a good trade with the exchange, or prices that moved", emptyList(), 10, rest, rest >= week * HUGE)
                }
                if (reasons.none { it.alone }) continue
                val weight = reasons.sumOf { it.weight }
                out += weight to linkedMapOf("name" to (names[uid] ?: continue), "first" to (weight >= 40), "money" to reasons.maxOf { it.money }, "flag" to flag,
                    "reasons" to reasons.map { mapOf("label" to it.label, "text" to it.text, "players" to it.players) })
            }
            // clicks are kept of hands alone, and not with that recording off; worth is noted at every login and logout
            c.rows("SELECT COUNT(*) FROM (SELECT uid FROM activity WHERE hour > ? UNION SELECT uid FROM worth WHERE time > ?)", now / HOUR - 24, now - DAY) { it.getInt(1) }.first()
        }
        return mapOf("ok" to true, "players" to out.sortedWith(compareByDescending<Pair<Int, Map<String, Any?>>> { it.first }.thenByDescending { it.second["money"] as Long }).take(50).map { it.second },
            "count" to out.size, "played" to played, "online" to Repository.players.toList().count { it != null && it.isActive && StaffTools.person(it) },
            "watching" to (StaffTools.setting("bots") == 1), "recording" to (StaffTools.setting("gold") == 1), "at" to Instant.ofEpochMilli(now).toString())
    }

    /** Staff looked at [name] and found nothing: an open flag is cleared and it is off the Overview until something new. */
    fun handled(by: Moderation.By, name: String, note: String): Map<String, Any?> {
        val uid = Auth.storageProvider.getAccountInfo(name).uid
        val now = System.currentTimeMillis()
        val flag = StaffTools.db { c ->
            c.put("INSERT OR REPLACE INTO seen VALUES (?, ?)", uid, now)
            c.put("UPDATE flags SET state = 'cleared', actor = ?, note = ?, closed = ? WHERE uid = ? AND state = 'open'", by.name, note, now, uid) > 0
        }
        Moderation.record(by, "handled", name, 0, listOf("nothing wrong" + if (flag) ", bot flag cleared" else "", note).filter { it.isNotEmpty() }.joinToString(": "))
        return mapOf("ok" to true, "message" to "$name is off the list until something new.")
    }

    private fun gp(n: Long) = when { n >= 1_000_000_000 -> "%.1fB".format(java.util.Locale.ROOT, n / 1e9); n >= 1_000_000 -> "%.1fM".format(java.util.Locale.ROOT, n / 1e6); else -> "${n / 1000}K" }
    private fun times(n: Int) = if (n == 1) "one go" else "$n goes"
}
