package platform.live

import content.area.falador.ChestViewer
import content.minigame.duel.DuelSession
import core.cache.def.impl.ItemDefinition
import core.game.container.Container
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.request.trade.TradeModule
import core.game.node.item.Item
import platform.live.StaffTools.DAY
import platform.live.StaffTools.HOUR
import platform.live.StaffTools.put
import platform.live.StaffTools.rows
import java.sql.Connection
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * academy: wealth from nowhere, or too fast (the staff portal's Economy tab, beside [GoldWatch]'s, which says who holds what
 * and what passed between whom). A player's things are looked at at login, logout and every [EVERY], and each look is held
 * against the one before it and what the game said it gave and took between the two ([Way]): coins, or valuable items by
 * count, that nothing explains are a duplicate's sign, whatever made it, a save put back after its things were given away
 * too, as what was given is on file and the save is not. The same looks give what a player's things rose by in an hour; how
 * long anyone plays is no sign of anything.
 *
 * The game thread copies what it hands over; the prices, the sums and the file are the staff tools' own thread's. What is
 * given and taken is written once a minute, so a stop loses a minute of it at most. Nothing here acts on a player.
 */
object EconomyWatch {
    private const val COINS = 995
    const val EVERY = 10 * StaffTools.MINUTE
    private val watching get() = StaffTools.on && StaffTools.setting("gold") == 1

    // ---- what the game gives and takes ----

    /**
     * How things came or went. [held]: whether what the player holds changes by it; [box]: what their exchange offers hold, and
     * which way; [gift]: from or to other players, or their own stores, so not earned; [found]: a drop or a reward, whose
     * valuable items are luck and not a rate.
     */
    enum class Way(val held: Boolean, val box: Int = 0, val gift: Boolean = false, val found: Boolean = false) {
        PAID(true), FOUND(true, found = true), PASSED(true, gift = true),
        COLLECTED(true, box = -1), TRADED(false, box = 1), DEALT(false, gift = true)
    }
    private class Key(val uid: Int, val way: Way, val item: Int) {
        override fun hashCode() = (uid * 31 + way.ordinal) * 31 + item
        override fun equals(other: Any?) = other is Key && other.uid == uid && other.way == way && other.item == item
    }
    private val told = ConcurrentHashMap<Key, Long>()

    /** [n] of [item] came to [uid] by [way]; below zero, went. Any thread. */
    @JvmStatic fun flow(uid: Int, way: Way, item: Int, n: Long) { if (uid > 0 && n != 0L && uid !in StaffTools.house && watching) told.merge(Key(uid, way, item), n, Long::plus) }
    private fun flow(p: Player?, way: Way, item: Int, n: Long) { if (p != null && !p.isArtificial) flow(p.details.uid, way, item, n) }

    /** Coins or goods [p] got from the game for something of theirs, or paid it. */
    @JvmStatic fun paid(p: Player?, item: Int, n: Long) = flow(p, Way.PAID, item, n)
    /** A drop or a reward in [p]'s hands. */
    @JvmStatic fun found(p: Player?, item: Item) = flow(p, Way.FOUND, item.id, item.amount.toLong())
    /** [n] of [item] came to [p] from another player or a store of their own; below zero, went there. */
    @JvmStatic fun passed(p: Player?, item: Int, n: Long) = flow(p, Way.PASSED, item, n)
    @JvmStatic fun passed(p: Player?, items: Container?, sign: Int) { items?.toArray()?.forEach { if (it != null) passed(p, it.id, it.amount.toLong() * sign) } }
    /** [p] took [item] out of an exchange offer's box; below zero, put it in an offer. */
    @JvmStatic fun collected(p: Player?, item: Int, n: Long) = flow(p, Way.COLLECTED, item, n)

    /** A sale on the exchange (GoldWatch.sold): it changes what the two offers hold, and between two people is a gift as far as the price is off. */
    fun sold(seller: Int?, buyer: Int?, item: Int, amount: Int, coins: Long, tax: Int) {
        for (way in if (seller != null && buyer != null) listOf(Way.TRADED, Way.DEALT) else listOf(Way.TRADED)) {
            if (seller != null) { flow(seller, way, item, -amount.toLong()); flow(seller, way, COINS, coins - tax) }
            if (buyer != null) { flow(buyer, way, item, amount.toLong()); flow(buyer, way, COINS, -coins) }
        }
    }

    /** What was told so far, [uid]'s or everyone's, to the file. */
    fun flush(uid: Int? = null) {
        val now = told.keys.filter { uid == null || it.uid == uid }.mapNotNull { k -> told.remove(k)?.let { k to it } }
        if (now.isNotEmpty()) StaffTools.work { StaffTools.db { c -> c.whole {
            for ((k, n) in now) {
                c.put("INSERT OR IGNORE INTO owed VALUES (?, ?, ?, 0)", k.uid, k.way.name, k.item)
                c.put("UPDATE owed SET n = n + ? WHERE uid = ? AND way = ? AND item = ?", n, k.uid, k.way.name, k.item)
            }
        } } }
    }
    /** All of [block]'s writes or none. */
    private fun Connection.whole(block: () -> Unit) {
        autoCommit = false
        try { block(); commit() } catch (e: Exception) { rollback(); throw e } finally { autoCommit = true }
    }

    // ---- a look ----

    private val looked = ConcurrentHashMap<Int, Long>()

    /** Whether [p]'s things are not all in their own hands now: in a trade, a stake or the party chest's window, or a lent kit's over them. */
    private fun apart(p: Player) = TradeModule.getExtension(p) != null || p.getExtension<DuelSession>(DuelSession::class.java) != null || p.getExtension<ChestViewer>(ChestViewer::class.java) != null ||
        platform.rl.Seat.seated(p) || content.minigame.questing.QuestingRules.on

    /** A minute's turn (game thread). */
    fun turn(people: List<Player>, now: Long) {
        flush()
        if (!watching) return
        for (p in people) if (now - (looked[p.details.uid] ?: 0L) >= EVERY) look(p)
        StaffTools.work { world(now) }
    }

    /** [p] came from this world's server before this one, which still writes down what it saw of them: looked at once it has. */
    fun arrived(p: Player) { looked[p.details.uid] = System.currentTimeMillis() }

    /** What [p] holds now, copied on the game thread and held against the last look on the staff tools'. [given]: a test tool just set it. */
    @JvmStatic @JvmOverloads fun look(p: Player, given: Boolean = false) {
        if (!watching || !StaffTools.person(p) || apart(p)) return // what is not looked at now is at the next look, with what was told until then
        val (uid, name, now) = Triple(p.details.uid, Live.key(p), System.currentTimeMillis())
        looked[uid] = now
        flush(uid)
        val stacks = ArrayList<Pair<Int, Int>>()
        for (c in listOf(p.bankPrimary, p.bankSecondary, p.inventory, p.equipment, content.system.Collectors.of(p).loot)) for (i in c.toArray()) if (i != null && i.amount > 0) stacks += i.id to i.amount
        val staff = p.details.rights.ordinal >= 2
        StaffTools.work { keep(uid, name, now, stacks, staff, given) }
    }

    private fun unnoted(id: Int) = ItemDefinition.forId(id).let { if (it.isUnnoted) id else it.noteId }
    /** An item's name without its charge, wear or dose: a mended or charged one is the same thing. */
    private fun stem(id: Int) = ItemDefinition.forId(id).name.orEmpty().lowercase().replace(Regex("""\s*(\([^)]*\)|\d+)$"""), "")

    /** One look: [stacks] against the last, and what is left unexplained written down. */
    internal fun keep(uid: Int, name: String, now: Long, stacks: List<Pair<Int, Int>>, staff: Boolean = false, given: Boolean = false) {
        val prices = GoldWatch.prices()
        fun price(id: Int) = if (id == COINS) 1L else (prices[id] ?: 0).toLong()
        fun value(m: Map<Int, Long>) = m.entries.sumOf { (id, n) -> n * price(id) }
        val held = HashMap<Int, Long>()
        for ((id, n) in stacks) held.merge(unnoted(id), n.toLong(), Long::plus)
        val dear = StaffTools.setting("dear_item").toLong()
        StaffTools.db { c -> c.whole {
            val before = c.rows("SELECT time, items FROM looks WHERE uid = ?", uid) { it.getLong(1) to StaffTools.parse(it.getString(2)) }.firstOrNull()
            val owed = c.rows("SELECT way, item, n FROM owed WHERE uid = ?", uid) { Triple(Way.valueOf(it.getString(1)), unnoted(it.getInt(2)), it.getLong(3)) }
            c.put("DELETE FROM owed WHERE uid = ?", uid)
            c.put("INSERT OR REPLACE INTO looks VALUES (?, ?, ?, ?, ?)", uid, name, now, if (staff) 1 else 0, StaffTools.json(held.map { listOf(it.key, it.value) }))
            val day = now / DAY
            if (before == null) {
                c.put("DELETE FROM boxes WHERE uid = ?", uid)
                val box = HashMap<Int, Long>()
                for (o in GoldWatch.offers(uid)) for ((id, n) in o.held) box.merge(unnoted(id), n.toLong(), Long::plus)
                for ((id, n) in box) c.put("INSERT INTO boxes VALUES (?, ?, ?)", uid, id, n)
                if (!staff) dear(c, uid, held, box, dear, ::price)
                if (!staff) for ((id, n) in c.rows("SELECT item, n FROM dear WHERE uid = ?", uid) { it.getInt(1) to it.getLong(2) }) {
                    c.put("INSERT OR IGNORE INTO rares VALUES (?, ?, 0, 0)", day, id); c.put("UPDATE rares SET fresh = fresh + ? WHERE day = ? AND item = ?", n, day, id)
                }
                return@whole
            }
            fun sum(which: (Way) -> Boolean) = HashMap<Int, Long>().also { m -> for ((w, id, n) in owed) if (which(w)) m.merge(id, n, Long::plus) }

            // what the exchange holds of theirs, by what went in, what was traded and what came out: never less than nothing
            for ((w, id, n) in owed) if (w.box != 0) { c.put("INSERT OR IGNORE INTO boxes VALUES (?, ?, 0)", uid, id); c.put("UPDATE boxes SET n = n + ? WHERE uid = ? AND item = ?", n * w.box, uid, id) }
            val box = c.rows("SELECT item, n FROM boxes WHERE uid = ? AND n <> 0", uid) { it.getInt(1) to it.getLong(2) }.toMap()
            val short = box.filterValues { it < 0 }.mapValues { -it.value }
            fun note(kind: String, coins: Long, items: Map<Int, Long>) = c.put("INSERT INTO nowhere(uid, name, since, time, kind, coins, items, value, staff) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                uid, name, before.first, now, kind, coins, StaffTools.json(items.map { listOf(it.key, it.value) }), coins + value(items), if (staff) 1 else 0)
            if (short.isNotEmpty()) {
                if (value(short) >= StaffTools.setting("keep_from")) note("exchange", 0, short)
                c.put("UPDATE boxes SET n = 0 WHERE uid = ? AND n < 0", uid)
            }
            c.put("DELETE FROM boxes WHERE uid = ? AND n = 0", uid)

            // what they hold against the last look and what was told since
            val was = (before.second as List<*>).associate { r -> (r as List<*>).let { (it[0] as Number).toInt() to (it[1] as Number).toLong() } }
            val explained = sum { it.held }
            val change = (was.keys + held.keys).associateWith { (held[it] ?: 0L) - (was[it] ?: 0L) }
            val rest = (change.keys + explained.keys).associateWith { (change[it] ?: 0L) - (explained[it] ?: 0L) }.filterValues { it != 0L }
            val coins = (rest[COINS] ?: 0L).coerceAtLeast(0L)
            // a mended, charged or put together item took the place of what it was made of, worth as much: that is no gain
            val lost = rest.filterValues { it < 0 }
            val stems = lost.entries.groupingBy { stem(it.key) }.fold(0L) { n, e -> n - e.value }
            var items: Map<Int, Long> = rest.filter { (id, n) -> id != COINS && n > 0 && price(id) >= dear }.mapValues { (id, n) -> n - (stems[stem(id)] ?: 0L) }.filterValues { it > 0 }
            if (-value(lost) * 2 >= value(items)) items = emptyMap()
            if (given) { if (coins > 0 || items.isNotEmpty()) note("given", coins, items) }
            else if (coins >= StaffTools.setting("keep_from") || items.isNotEmpty()) note("held", coins, items)

            // what they made, at one price list: without what others gave, lucky finds and what is listed as from nowhere already
            val boxed = sum { it.box != 0 }.keys.sumOf { id -> price(id) * owed.filter { it.second == id }.sumOf { it.third * it.first.box } }
            val lucky = sum { it.found }.filterKeys { it != COINS && price(it) >= dear }
            val made = value(change) + boxed - value(sum { it.gift }) - value(lucky) - coins - value(items)
            if (!given && !staff && change.any { it.value != 0L }) {
                c.put("INSERT OR IGNORE INTO pace VALUES (?, ?, 0)", uid, now / HOUR)
                c.put("UPDATE pace SET made = made + ? WHERE uid = ? AND hour = ?", made, uid, now / HOUR)
            }
            dear(c, uid, if (staff) emptyMap() else held, if (staff) emptyMap() else box, dear, ::price)
        } }
    }

    /** How many of each valuable item [uid] has, in hand and on the exchange. */
    private fun dear(c: Connection, uid: Int, held: Map<Int, Long>, box: Map<Int, Long>, least: Long, price: (Int) -> Long) {
        c.put("DELETE FROM dear WHERE uid = ?", uid)
        for (id in held.keys + box.keys) if (id != COINS && price(id) >= least) ((held[id] ?: 0L) + maxOf(0L, box[id] ?: 0L)).let { if (it > 0) c.put("INSERT INTO dear VALUES (?, ?, ?)", uid, id, it) }
    }

    private const val PEOPLE = "FROM holdings h LEFT JOIN looks l ON l.uid = h.uid WHERE COALESCE(l.staff, 0) = 0"

    /** The world's sums, once an hour: everyone's wealth and coins, and how many there are of each valuable item. */
    internal fun world(now: Long) = StaffTools.db { c ->
        if (c.rows("SELECT 1 FROM totals WHERE hour = ?", now / HOUR) { 1 }.isNotEmpty()) return@db
        c.whole {
            c.put("INSERT INTO totals SELECT ?, COALESCE(SUM(h.total), 0), COALESCE(SUM(h.coins), 0) $PEOPLE", now / HOUR)
            for ((id, n) in c.rows("SELECT item, SUM(n) FROM dear GROUP BY item") { it.getInt(1) to it.getLong(2) }) {
                c.put("INSERT OR IGNORE INTO rares VALUES (?, ?, 0, 0)", now / DAY, id); c.put("UPDATE rares SET n = ? WHERE day = ? AND item = ?", n, now / DAY, id)
            }
        }
    }

    fun forget(uid: Int) { looked.remove(uid); told.keys.removeIf { it.uid == uid } }

    /** Recording stopped: what comes and goes unseen until it is on again must not count against anyone. */
    internal fun stopped() { told.clear(); looked.clear(); StaffTools.work { StaffTools.db { c -> for (t in listOf("looks", "owed", "boxes", "dear")) c.put("DELETE FROM $t") } } }

    // ---- the page ----

    /** Something that needs a look: whose (null: a source's), what, how much, from when to when, and why in words. */
    class Event(val uid: Int, val name: String?, val label: String, val amount: Long, val from: Long, val to: Long, val text: String, val items: List<List<Any?>>, val players: List<String>, val rank: Int, val staff: Boolean)
    private const val LEAST_HOURS = 12
    /** What an hour is measured against needs this many hours of others' play first. */
    private const val ENOUGH = 50

    private class Hour(val uid: Int, val hour: Long, val made: Long)
    private fun hours(c: Connection, from: Long) = c.rows("SELECT uid, hour, made FROM pace WHERE hour >= ?", from / HOUR) { Hour(it.getInt(1), it.getLong(2), it.getLong(3)) }
    /** What nineteen in twenty of the kept hours make at most, those too fast on their face left out; null while there are few. */
    private fun pace(all: List<Hour>): Long? = all.map { it.made }.filter { it > 0 && it < StaffTools.setting("fast_hour") }.sorted().let { l -> if (l.size < ENOUGH) null else l[(l.size - 1) * 19 / 20] }
    private fun fast(pace: Long?): Long = maxOf(StaffTools.setting("fast_hour").toLong(), (pace ?: 0L) * StaffTools.setting("times_usual"))

    /** A source's hours: all of it, the middle one, the highest, and whether that one stands out. */
    private class Source(val key: String, val sum: Long, val usual: Long, val peak: Long, val peakHour: Long, val high: Boolean)
    private fun sources(c: Connection, from: Long): List<Source> {
        val times = StaffTools.setting("times_usual"); val least = StaffTools.setting("big_rise")
        val kept = c.rows("SELECT source, hour, SUM(amount) FROM income GROUP BY source, hour") { Triple(it.getString(1), it.getLong(2), it.getLong(3)) }.groupBy { it.first }
        return kept.mapNotNull { (source, all) ->
            val now = all.filter { it.second >= from / HOUR }.ifEmpty { return@mapNotNull null }
            val usual = all.map { it.third }.sorted().let { it[(it.size - 1) / 2] }
            val top = now.maxByOrNull { it.third }!!
            Source(source, now.sumOf { it.third }, usual, top.third, top.second, all.size >= LEAST_HOURS && top.third >= least && top.third >= usual * times)
        }.sortedByDescending { it.sum }
    }

    /** Everything suspicious since [from], the worst first; what staff cleared before ([Attention.handled]) is out. */
    fun events(now: Long, from: Long): List<Event> = StaffTools.db { c ->
        val out = ArrayList<Event>()
        val seen = c.rows("SELECT uid, time FROM seen") { it.getInt(1) to it.getLong(2) }.toMap()
        class Row(val uid: Int, val name: String, val since: Long, val time: Long, val kind: String, val coins: Long, val items: List<List<Any?>>, val value: Long, val staff: Boolean)
        val rows = c.rows("SELECT uid, name, since, time, kind, coins, items, value, staff FROM nowhere WHERE time >= ? ORDER BY time", from) { r ->
            Row(r.getInt(1), r.getString(2), r.getLong(3), r.getLong(4), r.getString(5), r.getLong(6), list(r.getString(7)), r.getLong(8), r.getInt(9) == 1) }.filter { it.time > (seen[it.uid] ?: 0L) }
        fun together(l: List<Row>) = l.flatMap { it.items }.groupBy { it[0] }.map { (id, n) -> listOf(id, n.sumOf { (it[1] as Number).toLong() }) }
        for (l in rows.groupBy { it.uid to it.kind }.values) {
            val (a, z) = l.first() to l.last(); val staff = l.any { it.staff } || a.kind == "given"
            fun event(label: String, amount: Long, text: String, which: List<Row>, items: List<List<Any?>>) { out += Event(a.uid, z.name, label, amount, which.first().since, which.last().time, text, items, emptyList(), 3, staff) }
            val coins = l.filter { it.coins > 0 }; val sum = coins.sumOf { it.coins }; val goods = l.filter { it.items.isNotEmpty() }
            when (a.kind) {
                "exchange" -> if (l.sumOf { it.value } >= StaffTools.setting("nowhere_coins")) event("The exchange paid out too much", l.sumOf { it.value }, "Collected more than their offers put in or earned.", l, together(l))
                "given" -> event("Set by a test tool", l.sumOf { it.value }, "A test tool put this in their hands.", l, together(l) + if (sum > 0) listOf(listOf(COINS, sum)) else emptyList())
                else -> {
                    if (sum >= StaffTools.setting("nowhere_coins")) event("Coins from nowhere", sum, "More coins than everything on record explains" + (if (coins.size > 1) ", in ${coins.size} looks." else "."), coins, emptyList())
                    if (goods.isNotEmpty()) event("Items from nowhere", goods.sumOf { it.value - it.coins }, "No drop, reward, sale, trade or making on record explains them.", goods, together(goods))
                }
            }
        }
        val names = c.rows("SELECT uid, name FROM looks") { it.getInt(1) to it.getString(2) }.toMap()
        val all = hours(c, 0L); val pace = pace(all); val limit = fast(pace)
        for (h in all.filter { it.made >= limit && it.hour >= from / HOUR && (it.hour + 1) * HOUR > (seen[it.uid] ?: 0L) }.groupBy { it.uid }.values.map { l -> l.maxByOrNull { it.made }!! to l.size }) {
            val (top, n) = h
            out += Event(top.uid, names[top.uid] ?: continue, "Gained too fast", top.made, top.hour * HOUR, minOf(now, (top.hour + 1) * HOUR),
                "In one hour, without rare drops and gifts" + (pace?.takeIf { it > 0 }?.let { ": ${top.made / it} times what 19 in 20 hours here make" } ?: "") + (if (n > 1) ". $n such hours." else "."), emptyList(), emptyList(), 2, false)
        }
        for (s in sources(c, from).filter { it.high }) {
            val most = c.rows("SELECT i.uid, h.name, i.amount FROM income i JOIN holdings h ON h.uid = i.uid WHERE i.source = ? AND i.hour = ? ORDER BY i.amount DESC LIMIT 1", s.key, s.peakHour) { it.getString(2) to it.getLong(3) }.firstOrNull()
            out += Event(0, null, s.key, s.peak, s.peakHour * HOUR, minOf(now, (s.peakHour + 1) * HOUR), "In one hour, ${s.peak / maxOf(1L, s.usual)} times the usual ${"%,d".format(java.util.Locale.ROOT, s.usual)}." + (most?.let { " The most, ${"%,d".format(java.util.Locale.ROOT, it.second)}, by" } ?: ""),
                emptyList(), listOfNotNull(most?.first), 1, false)
        }
        out.sortedWith(compareByDescending<Event> { it.rank }.thenByDescending { it.amount })
    }

    private fun list(s: String): List<List<Any?>> = (StaffTools.parse(s) as List<*>).map { it as List<*> }
    private fun named(l: List<List<Any?>>) = l.map { val id = (it[0] as Number).toInt(); mapOf("id" to id, "name" to ItemDefinition.forId(id).name, "amount" to it[1]) }
    private fun at(ms: Long) = Instant.ofEpochMilli(ms).toString()

    /** What the page cannot see, said on it. */
    val BLIND = listOf(
        "A duplicate that never reaches a bank, a pack, worn items or the looting bag: things left on the ground, in a familiar, a group's storage or a player's house are seen when they are taken out, as coming from there.",
        "A pickup counts as explained: an item that lay on the ground twice shows only as a rise in the count of valuable items below, or on the one who dropped it if they still have it.",
        "Items worth less than the setting for a valuable item, unless they make an hour too fast.",
        "A gain hidden behind a loss of like value between the same two looks, ten minutes apart: it reads as one thing made into another.",
        "Coins from a reward that does not report itself show as from nowhere. Many small ones from many players on one day point to the reward, not to the players.",
        "Anything before a player's first look, and time with recording off.")

    fun view(days: Int): Map<String, Any?> {
        val now = System.currentTimeMillis(); val span = days.coerceIn(1, 365); val from = now - span * DAY
        GoldWatch.flush(); flush(); StaffTools.settle()
        val (staff, open) = events(now, from).partition { it.staff }
        fun row(e: Event) = linkedMapOf("name" to e.name, "label" to e.label, "amount" to e.amount, "from" to at(e.from), "to" to at(e.to), "text" to e.text, "items" to named(e.items), "players" to e.players, "first" to (e.rank == 3))
        return StaffTools.db { c ->
            val all = hours(c, 0L); val pace = pace(all)
            val names = c.rows("SELECT uid, name FROM looks") { it.getInt(1) to it.getString(2) }.toMap()
            val rich = c.rows("SELECT h.total, h.coins $PEOPLE ORDER BY h.total DESC") { it.getLong(1) to it.getLong(2) }
            val total = rich.sumOf { it.first }
            fun side(k: String) = sources(c, from).filter { it.key.startsWith(k) }.map { mapOf("source" to it.key.removePrefix(k), "amount" to it.sum, "usual" to it.usual, "peak" to it.peak, "peakAt" to at(it.peakHour * HOUR), "high" to it.high) }
            val nowhere = c.rows("SELECT uid, name, time, coins, items FROM nowhere WHERE time >= ? AND kind = 'held' AND staff = 0 ORDER BY time", from) { r -> listOf(r.getInt(1), r.getString(2), r.getLong(3), r.getLong(4), list(r.getString(5))) }.groupBy { it[0] }.values
            @Suppress("UNCHECKED_CAST") val gains = nowhere.map { l -> mapOf("name" to l.last()[1], "coins" to l.sumOf { it[3] as Long }, "at" to at(l.last()[2] as Long),
                "items" to named(l.flatMap { it[4] as List<List<Any?>> }.groupBy { it[0] }.map { (id, n) -> listOf(id, n.sumOf { (it[1] as Number).toLong() }) })) }
            linkedMapOf("ok" to true, "recording" to watching, "days" to span, "events" to open.map(::row), "staff" to staff.map(::row),
                "looks" to c.rows("SELECT COUNT(*) FROM looks WHERE time >= ?", from) { it.getInt(1) }.first(), "players" to names.size,
                "since" to c.rows("SELECT MIN(hour) FROM totals WHERE hour >= ?", from / HOUR) { it.getLong(1) }.first().let { at(if (it == 0L) now else maxOf(from, it * HOUR)) },
                "fast" to fast(pace), "pace" to pace, "nowhere" to gains.sortedByDescending { it["coins"] as Long }.take(50),
                "fastest" to all.filter { it.hour >= from / HOUR }.groupBy { it.uid }.mapNotNull { (uid, l) -> val top = l.maxByOrNull { it.made }!!; if (top.made <= 0) null else
                    mapOf("name" to (names[uid] ?: return@mapNotNull null), "gp" to top.made, "usual" to l.map { it.made }.sorted()[(l.size - 1) / 2], "hours" to l.size, "at" to at(top.hour * HOUR)) }.sortedByDescending { it["gp"] as Long }.take(15),
                "total" to total, "coins" to rich.sumOf { it.second }, "line" to c.rows("SELECT hour, total, coins FROM totals WHERE hour >= ? ORDER BY hour", from / HOUR) { listOf(it.getLong(1) * HOUR, it.getLong(2), it.getLong(3)) }.let { l -> if (l.size <= 300) l else (0 until 300).map { l[it * (l.size - 1) / 299] } },
                "shares" to listOf(1, 10).map { n -> mapOf("top" to n, "pct" to if (total > 0) Math.round(rich.take(n).sumOf { it.first } * 1000.0 / total) / 10.0 else 0.0) },
                "flows" to mapOf("in" to side("in:"), "out" to side("out:")), "rares" to rares(c, from), "blind" to BLIND)
        }
    }

    /** Each valuable item: how many there are, how that changed, and its largest rise in a day, what players first seen that day brought left out. */
    private fun rares(c: Connection, from: Long): List<Map<String, Any?>> {
        val prices = GoldWatch.prices()
        return c.rows("SELECT item, day, n, fresh FROM rares WHERE day >= ? ORDER BY day", from / DAY - 1) { listOf(it.getLong(1), it.getLong(2), it.getLong(3), it.getLong(4)) }.groupBy { it[0].toInt() }.map { (id, l) ->
            val top = l.zipWithNext().map { (a, b) -> Triple(b[2] - a[2] - b[3], b[1], a[2]) }.maxByOrNull { it.first }?.takeIf { it.first > 0 }
            mapOf("id" to id, "name" to ItemDefinition.forId(id).name, "now" to l.last()[2], "change" to l.last()[2] - l.first()[2], "rise" to (top?.first ?: 0L),
                "day" to (top?.let { java.time.LocalDate.ofEpochDay(it.second).toString() } ?: ""), "jump" to (top != null && top.first >= 2 && top.first * 4 >= top.third))
        }.filter { it["now"] as Long > 0 || it["change"] != 0L }.sortedWith(compareByDescending<Map<String, Any?>> { it["jump"] as Boolean }.thenByDescending { (prices[it["id"] as Int] ?: 0) }).take(40)
    }
}
