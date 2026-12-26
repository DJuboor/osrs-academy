package platform.live

import core.cache.def.impl.ItemDefinition
import core.game.container.Container
import core.game.ge.GEDB
import core.game.ge.OfferState
import core.game.ge.PriceIndex
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.repository.Repository
import platform.live.StaffTools.DAY
import platform.live.StaffTools.HOUR
import platform.live.StaffTools.put
import platform.live.StaffTools.rows
import platform.market.Prices
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * academy: what each player is worth, where it came from and whom it went to (the staff portal's Gold tab and a player's
 * page, [StaffTools]). Four records, all valued at the exchange's guide prices:
 * - `moves`: what passed from one player to another: a trade, a dropped item another picked up, a stake, a player's
 *   kill, a sale between two people on the exchange; and a net worth that rose by [StaffTools]'s big_rise between two looks;
 * - `income`: coins made and spent by where they came from or went (platform.market.CoinFlow's sources), by the hour;
 * - `sales`: what each player sold and bought on the exchange, by item and day;
 * - `worth` and `holdings`: each player's net worth an hour (and at login and logout), and what it is made of now.
 * The game thread only copies what it hands over; the prices and the file are the staff tools' own thread's.
 */
object GoldWatch {
    private const val COINS = 995
    val KINDS = linkedMapOf("trade" to "Trade", "drop" to "Drop picked up", "stake" to "Stake", "kill" to "Player kill", "exchange" to "Exchange sale", "rise" to "Net worth rose")
    private val watching get() = StaffTools.on && StaffTools.setting("gold") == 1

    // ---- prices ----

    @Volatile private var guides: Pair<Long, Map<Int, Int>> = 0L to emptyMap()
    /** The guide prices, read again every ten minutes (a test's own). */
    @Volatile internal var prices: () -> Map<Int, Int> = {
        val now = System.currentTimeMillis()
        guides.let { (at, m) -> if (now - at < 600_000L) m else PriceIndex.allValues().also { guides = now to it } }
    }
    private fun worth(items: List<Pair<Int, Int>>): Long = Prices.worth(items, prices())
    private fun stacks(c: Container?): List<Pair<Int, Int>> = c?.toArray()?.filterNotNull()?.map { it.id to it.amount } ?: emptyList()
    private fun named(items: List<*>): List<Map<String, Any?>> = items.map { i -> (i as List<*>).let { val id = (it[0] as Number).toInt(); mapOf("id" to id, "name" to ItemDefinition.forId(id).name, "amount" to it[1]) } }

    // ---- what passes between players ----

    /** A side of a movement: a bot's uid is negative and its name says so, the house's own characters' too. */
    private class Side(val uid: Int, val name: String)
    private fun side(p: Player) = if (StaffTools.person(p)) Side(p.details.uid, Live.key(p)) else Side(-Math.abs(p.details.uid), Live.key(p) + " (bot)")

    private fun move(kind: String, a: Side, b: Side, gave: List<Pair<Int, Int>>, back: List<Pair<Int, Int>>, aValue: Long? = null, bValue: Long? = null) {
        val now = System.currentTimeMillis()
        StaffTools.work {
            val (x, y) = (aValue ?: worth(gave)) to (bValue ?: worth(back))
            if (maxOf(x, y) < StaffTools.setting("keep_from")) return@work
            fun list(l: List<Pair<Int, Int>>) = StaffTools.json(l.map { listOf(it.first, it.second) })
            StaffTools.db { c -> c.put("INSERT INTO moves(time, kind, a, a_name, b, b_name, a_value, b_value, a_items, b_items) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                now, kind, a.uid, a.name, b.uid, b.name, x, y, list(gave), list(back)) }
        }
    }

    /** [from] gave [items] to [to] as [kind], and [back] came the other way. Between two bots it is nobody's business. */
    @JvmStatic @JvmOverloads fun passed(kind: String, from: Player?, to: Player?, items: Container?, back: Container? = null) {
        if (from == null || to == null || !watching || !StaffTools.person(from) && !StaffTools.person(to)) return
        EconomyWatch.passed(to, items, 1); EconomyWatch.passed(from, items, -1); EconomyWatch.passed(from, back, 1); EconomyWatch.passed(to, back, -1)
        move(kind, side(from), side(to), stacks(items), stacks(back))
    }

    /** [to] picked up what [from] had dropped, or died with ([kind] "kill"). */
    @JvmStatic fun picked(kind: String, from: Player?, to: Player?, items: List<Item>) {
        if (from == null || to == null || items.isEmpty() || from.details.uid == to.details.uid || !watching || !StaffTools.person(from) && !StaffTools.person(to)) return
        move(kind, side(from), side(to), items.map { it.id to it.amount }, emptyList())
    }

    /**
     * [amount] of [item] sold on the exchange at [price] each, the seller paid less [tax]; a side that is the bots' is null or the house's.
     * Between two people it is a movement too: the item against the coins, so a price far from the guide shows as a gift.
     */
    @JvmStatic fun sold(sellerUid: Int?, buyerUid: Int?, item: Int, amount: Int, price: Int, tax: Int) {
        if (!watching || amount < 1) return
        val coins = amount.toLong() * price
        val (seller, buyer) = listOf(sellerUid, buyerUid).map { u -> u?.takeIf { it > 0 && it !in StaffTools.house } }
        EconomyWatch.sold(seller, buyer, item, amount, coins, tax)
        val day = System.currentTimeMillis() / DAY
        val people = seller != null && buyer != null
        StaffTools.work { StaffTools.db { c ->
            fun book(uid: Int?, sold: Int, coins: Long) {
                if (uid == null) return
                c.put("INSERT OR IGNORE INTO sales VALUES (?, ?, ?, ?, ?, 0, 0)", uid, day, item, sold, if (people) 0 else 1)
                c.put("UPDATE sales SET amount = amount + ?, coins = coins + ? WHERE uid = ? AND day = ? AND item = ? AND sold = ? AND bots = ?", amount, coins, uid, day, item, sold, if (people) 0 else 1)
            }
            book(seller, 1, coins - tax); book(buyer, 0, coins)
        } }
        if (people && seller != buyer) StaffTools.work {
            val (s, b) = name(seller!!) to name(buyer!!)
            // coins past a stack's most are written as the most; their value is the sale's own
            move("exchange", Side(seller, s), Side(buyer, b), listOf(item to amount), listOf(COINS to coins.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()), null, coins)
        }
    }

    /** [uid]'s name as last seen here, else its number. */
    private fun name(uid: Int): String = StaffTools.db { c -> c.rows("SELECT name FROM holdings WHERE uid = ?", uid) { it.getString(1) }.firstOrNull() } ?: "account $uid"

    // ---- coins made and spent ----

    private val made = ConcurrentHashMap<Triple<Int, Long, String>, Long>()

    /** Coins [uid] gained or lost outside the players, by [source] (platform.market.CoinFlow): gathered here, written once a minute. */
    @JvmStatic fun coins(uid: Int, source: String, amount: Long, gained: Boolean) {
        if (amount <= 0 || uid <= 0 || uid in StaffTools.house || !watching) return
        made.merge(Triple(uid, System.currentTimeMillis() / HOUR, (if (gained) "in:" else "out:") + source), amount, Long::plus)
    }

    fun flush() {
        val now = made.keys.toList().mapNotNull { k -> made.remove(k)?.let { k to it } }
        if (now.isNotEmpty()) StaffTools.work { StaffTools.db { c ->
            for ((k, n) in now) {
                c.put("INSERT OR IGNORE INTO income VALUES (?, ?, ?, 0)", k.first, k.second, k.third)
                c.put("UPDATE income SET amount = amount + ? WHERE uid = ? AND hour = ? AND source = ?", n, k.first, k.second, k.third)
            }
        } }
    }

    // ---- net worth ----

    private val looked = ConcurrentHashMap<Int, Long>()

    /** A minute's turn (game thread): the coins written, and each player on looked at once an hour. */
    fun turn(people: List<Player>, now: Long) {
        flush()
        if (watching) for (p in people) if (now - (looked[p.details.uid] ?: 0L) >= HOUR) snapshot(p)
    }

    /** What [p] owns now, copied on the game thread and valued and kept on the staff tools'; in a kit lent for a fight, at the next look after it. */
    fun snapshot(p: Player) {
        if (!watching || !StaffTools.person(p) || platform.rl.Seat.seated(p)) return
        val (uid, name, now) = Triple(p.details.uid, Live.key(p), System.currentTimeMillis())
        looked[uid] = now
        val places = linkedMapOf("bank" to stacks(p.bankPrimary) + stacks(p.bankSecondary), "carried" to stacks(p.inventory), "worn" to stacks(p.equipment))
        val ledger = StaffTools.json(Progress.ledger(p))
        StaffTools.work { keep(uid, name, now, places, ledger) }
    }

    private const val TOP = 60

    /** [uid]'s holdings written, its net worth's line, and a movement when it rose by big_rise since the last look. */
    internal fun keep(uid: Int, name: String, now: Long, places: Map<String, List<Pair<Int, Int>>>, ledger: String) {
        val all = places + ("exchange" to offers(uid).flatMap { it.held })
        val values = all.mapValues { worth(it.value) }
        val total = values.values.sum()
        val coins = all.values.flatten().filter { it.first == COINS }.sumOf { it.second.toLong() }
        val top = all.flatMap { (place, l) -> l.map { listOf(it.first, it.second, worth(listOf(it)), place) } }.sortedByDescending { it[2] as Long }.take(TOP)
        StaffTools.db { c ->
            val before = c.rows("SELECT total FROM holdings WHERE uid = ?", uid) { it.getLong(1) }.firstOrNull()
            c.put("INSERT OR REPLACE INTO holdings VALUES (?, ?, ?, ?, ?, ?, ?, ?)", uid, name, now, total, coins, StaffTools.json(values), StaffTools.json(top), ledger)
            c.put("INSERT INTO worth VALUES (?, ?, ?, ?)", uid, now, total, coins)
            if (before != null && total - before >= StaffTools.setting("big_rise"))
                c.put("INSERT INTO moves(time, kind, a, a_name, b, b_name, a_value, b_value, a_items, b_items) VALUES (?, 'rise', 0, '', ?, ?, ?, 0, '[]', '[]')", now, uid, name, total - before)
        }
    }

    /** One exchange offer of a player's, and what it still holds of theirs: unsold items, unspent coins, what waits to be collected. */
    class Offer(val item: Int, val sell: Boolean, val price: Int, val amount: Int, val done: Int, val state: String, val at: Long, val held: List<Pair<Int, Int>>)

    /** [uid]'s offers not yet cleared (a state past the last is cleared), read whether or not the player is on. */
    fun offers(uid: Int): List<Offer> {
        if (!GEDB.ready()) return emptyList()
        val out = ArrayList<Offer>()
        GEDB.run { c ->
            c.prepareStatement("SELECT item_id, is_sale, offered_value, amount_total, amount_complete, offer_state, time_stamp, withdraw_items FROM player_offers WHERE player_uid = ? AND offer_state < 6 ORDER BY slot_index").use { s ->
                s.setInt(1, uid)
                s.executeQuery().use { r -> while (r.next()) {
                    val (item, sell, price) = Triple(r.getInt(1), r.getInt(2) == 1, r.getInt(3))
                    val (amount, done, state) = Triple(r.getInt(4), r.getInt(5), OfferState.values().getOrNull(r.getInt(6)))
                    val box = r.getString(8).orEmpty().split(":").mapNotNull { w -> w.split(",").takeIf { it.size == 3 }?.let { it[1].toIntOrNull()?.let { id -> id to (it[2].toIntOrNull() ?: 0) } } }
                    val left = (amount - done).coerceAtLeast(0)
                    // an aborted or finished offer's leftovers are in its box already
                    val rest = if (state == OfferState.ABORTED || state == OfferState.COMPLETED || left == 0) emptyList() else if (sell) listOf(item to left)
                        else listOf(COINS to (left.toLong() * price).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                    out += Offer(item, sell, price, amount, done, state?.name?.lowercase().orEmpty(), r.getLong(7), box + rest)
                } }
            }
        }
        return out
    }

    fun forget(uid: Int) { looked.remove(uid); made.keys.removeIf { it.first == uid } }

    // ---- the pages ----

    private fun at(ms: Long) = Instant.ofEpochMilli(ms).toString()
    private fun span(days: Int) = days.coerceIn(1, 365)
    private const val MOVE = "SELECT id, time, kind, a_name, b_name, a_value, b_value, a_items, b_items, a, b FROM moves"
    private fun moveRow(r: java.sql.ResultSet): Map<String, Any?> {
        val (x, y) = r.getLong(6) to r.getLong(7)
        return linkedMapOf("id" to r.getLong(1), "at" to at(r.getLong(2)), "kind" to r.getString(3), "label" to (KINDS[r.getString(3)] ?: r.getString(3)), "from" to r.getString(4), "to" to r.getString(5),
            "gave" to x, "back" to y, "gaveItems" to named(StaffTools.parse(r.getString(8)) as List<*>), "backItems" to named(StaffTools.parse(r.getString(9)) as List<*>),
            "big" to (Math.abs(x - y) >= StaffTools.setting("big_move")), "fromPlayer" to (r.getInt(10) > 0), "toPlayer" to (r.getInt(11) > 0))
    }

    /** Coins in and out by source since [hour], a player's ([uid]) or everyone's: the most first. */
    private fun income(hour: Long, uid: Int?): Map<String, Any?> {
        val by = StaffTools.db { c -> if (uid == null) c.rows("SELECT source, SUM(amount) FROM income WHERE hour >= ? GROUP BY source", hour) { it.getString(1) to it.getLong(2) }
            else c.rows("SELECT source, SUM(amount) FROM income WHERE hour >= ? AND uid = ? GROUP BY source", hour, uid) { it.getString(1) to it.getLong(2) } }
        fun side(k: String) = by.filter { it.first.startsWith(k) }.sortedByDescending { it.second }.map { mapOf("source" to it.first.removePrefix(k), "amount" to it.second) }
        return mapOf("in" to side("in:"), "out" to side("out:"))
    }

    /** The Gold tab: the richest, who rose the most, the movements of the last [days] of [kind] (empty: all) worth [least] or more, and the coins made and spent. */
    fun view(days: Int, kind: String, least: Long): Map<String, Any?> {
        val from = System.currentTimeMillis() - span(days) * DAY
        flush(); StaffTools.settle()
        return StaffTools.db { c ->
            val held = c.rows("SELECT uid, name, time, total, coins FROM holdings ORDER BY total DESC") { r -> listOf(r.getInt(1), r.getString(2), r.getLong(3), r.getLong(4), r.getLong(5)) }
            val first = c.rows("SELECT w.uid, w.total FROM worth w JOIN (SELECT uid, MIN(time) AS t FROM worth WHERE time >= ? GROUP BY uid) f ON w.uid = f.uid AND w.time = f.t", from) { it.getInt(1) to it.getLong(2) }.toMap()
            fun row(h: List<Any>) = linkedMapOf("name" to h[1], "seen" to at(h[2] as Long), "total" to h[3], "coins" to h[4], "change" to first[h[0] as Int]?.let { (h[3] as Long) - it })
            linkedMapOf("ok" to true, "recording" to (StaffTools.setting("gold") == 1), "days" to span(days), "bigMove" to StaffTools.setting("big_move"),
                "players" to held.size, "total" to held.sumOf { it[3] as Long }, "coins" to held.sumOf { it[4] as Long },
                "richest" to held.take(25).map(::row), "risen" to held.map(::row).filter { (it["change"] as Long? ?: 0L) > 0 }.sortedByDescending { it["change"] as Long }.take(25),
                "kinds" to KINDS.map { (k, v) -> mapOf("kind" to k, "label" to v) },
                "moves" to if (kind in KINDS) c.rows("$MOVE WHERE time >= ? AND kind = ? AND MAX(a_value, b_value) >= ? ORDER BY ABS(a_value - b_value) DESC, MAX(a_value, b_value) DESC LIMIT 200", from, kind, least, row = ::moveRow)
                    else c.rows("$MOVE WHERE time >= ? AND MAX(a_value, b_value) >= ? ORDER BY ABS(a_value - b_value) DESC, MAX(a_value, b_value) DESC LIMIT 200", from, least, row = ::moveRow))
        } + ("income" to income(from / HOUR, null))
    }

    /**
     * One player's gold over [days]: what it is worth and in what, its offers, and where the change came from: coins made and
     * spent by source, what other players gave and were given, what it sold and bought; `other` is the change none of those say
     * (items found, made or used up, and prices that moved).
     */
    fun of(uid: Int, days: Int): Map<String, Any?> {
        val from = System.currentTimeMillis() - span(days) * DAY
        Repository.players.toList().filterNotNull().firstOrNull { it.details.uid == uid && it.isActive }?.let { p ->
            try { platform.agent.Agents.onGame { snapshot(p) }.get(5, java.util.concurrent.TimeUnit.SECONDS) } catch (e: Exception) { /* the last look stands */ }
        }
        flush(); StaffTools.settle()
        val held = StaffTools.db { c -> c.rows("SELECT time, total, coins, places, top, ledger FROM holdings WHERE uid = ?", uid) { r ->
            linkedMapOf("seen" to at(r.getLong(1)), "total" to r.getLong(2), "coins" to r.getLong(3), "places" to StaffTools.parse(r.getString(4)),
                "top" to (StaffTools.parse(r.getString(5)) as List<*>).map { i -> (i as List<*>).let { named(listOf(it)).single() + mapOf("value" to it[2], "place" to it[3]) } },
                "ledger" to (StaffTools.parse(r.getString(6)) as? Map<*, *>)?.entries?.map { mapOf("source" to it.key, "amount" to it.value) }?.sortedByDescending { (it["amount"] as Number).toLong() }) }.firstOrNull() }
        val line = StaffTools.db { c -> c.rows("SELECT time, total FROM worth WHERE uid = ? AND time >= ? ORDER BY time", uid, from) { listOf(it.getLong(1), it.getLong(2)) } }
        val income = income(from / HOUR, uid)
        val (given, got) = StaffTools.db { c ->
            // only what passed between two sides: a rise is no one's gift; the coins of a sale to a player are the exchange's line
            c.rows("SELECT COALESCE(SUM(CASE WHEN a = ? THEN a_value ELSE b_value END), 0), COALESCE(SUM(CASE WHEN a = ? THEN b_value ELSE a_value END), 0) FROM moves WHERE kind <> 'rise' AND time >= ? AND (a = ? OR b = ?)", uid, uid, line.firstOrNull()?.get(0) ?: from, uid, uid) { it.getLong(1) to it.getLong(2) }.first() }
        val sales = StaffTools.db { c -> c.rows("SELECT item, sold, bots, SUM(amount), SUM(coins) FROM sales WHERE uid = ? AND day >= ? GROUP BY item, sold, bots ORDER BY SUM(coins) DESC LIMIT 60", uid, from / DAY) { r ->
            mapOf("id" to r.getInt(1), "name" to ItemDefinition.forId(r.getInt(1)).name, "sold" to (r.getInt(2) == 1), "bots" to (r.getInt(3) == 1), "amount" to r.getLong(4), "coins" to r.getLong(5)) } }
        val partners = StaffTools.db { c -> c.rows("SELECT CASE WHEN a = ? THEN b_name ELSE a_name END AS who, COUNT(*), SUM(CASE WHEN a = ? THEN b_value ELSE a_value END), SUM(CASE WHEN a = ? THEN a_value ELSE b_value END) FROM moves " +
            "WHERE kind <> 'rise' AND time >= ? AND (a = ? OR b = ?) GROUP BY who ORDER BY MAX(SUM(a_value), SUM(b_value)) DESC LIMIT 30", uid, uid, uid, from, uid, uid) { mapOf("name" to it.getString(1), "times" to it.getInt(2), "got" to it.getLong(3), "gave" to it.getLong(4)) } }
        return linkedMapOf("days" to span(days), "held" to held, "worth" to thin(line), "change" to if (line.size > 1) line.last()[1] - line.first()[1] else null, "income" to income,
            "got" to got, "gave" to given, "partners" to partners, "sales" to sales,
            "moves" to StaffTools.db { c -> c.rows("$MOVE WHERE time >= ? AND (a = ? OR b = ?) ORDER BY id DESC LIMIT 100", from, uid, uid, row = ::moveRow) },
            "offers" to offers(uid).map { mapOf("id" to it.item, "name" to ItemDefinition.forId(it.item).name, "sell" to it.sell, "price" to it.price, "amount" to it.amount, "done" to it.done, "state" to it.state, "at" to at(it.at)) })
    }

    /** At most 300 points of a line, its first and last kept. */
    private fun thin(l: List<List<Long>>): List<List<Long>> = if (l.size <= 300) l else (0 until 300).map { l[(it.toLong() * (l.size - 1) / 299).toInt()] }
}
