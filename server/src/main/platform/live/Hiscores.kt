package platform.live

import core.game.ge.GEDB
import core.game.ge.PriceIndex
import core.game.node.entity.skill.Skills
import core.game.world.GameWorld
import platform.agent.Copilot
import platform.market.Prices
import org.json.simple.JSONValue
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The public hiscores (the website's): GET /api/hiscores/table?skill=&who=&page=&size=&name= is one page of one ranking,
 * overall (total level, then total XP), one skill's (XP) or the richest (skill=Wealth), among everyone ([EVERYONE], the
 * default, with the `ai` share as the signal), people, residents or bots alone (DESIGN.md A5), or ironmen alone
 * ([IRONMAN]). A character whose levels a staff command set ([Row.staffSet]) is on no board. A request reads a table held in memory and never a save: the table is rebuilt every [REFRESH_MS] on a thread of
 * its own from the saves that changed since the last build (a save's levels are parsed once per version of its file)
 * and the characters online, and each ranking is sorted once per table, when first asked for. The parsed rows are kept in
 * data/logs/live/hiscores.tsv, so a restart parses only what changed while the world was down. It says levels, XP,
 * the share of that XP an AI gained (`ai`, a percent: [Copilot.gained] counts it as it is granted, so XP from before the
 * count began is the person's; a resident's or an RL fighter's is 100, a scripted bot's none: it is no AI), the time played and in each skill
 * (`time`, seconds: [platform.scaling.Telemetry]; a scripted bot's none), wealth and its [TOP] most valuable stacks (the richest
 * board's top slots; none where its player keeps the bank private): never a whole bank or a place. A character's own page is [Profiles].
 *
 * Wealth is everything carried, worn and banked plus what stands on the Grand Exchange (an open offer's unsold items or
 * unspent coins, and its collection boxes), at the guide price ([Prices.worth]: coins 1 each, an item the exchange does
 * not list 0). A save's part is valued when the save is read; the exchange's part ([held]) at every build.
 */
object Hiscores {
    const val OVERALL = "Overall"
    /** The richest, asked for as a skill of this name. */
    const val WEALTH = "Wealth"
    const val BY_WEALTH = -2
    const val REFRESH_MS = 5 * 60_000L
    const val MAX_SIZE = 50
    /** How many of a character's most valuable stacks the richest board shows. */
    const val TOP = 5
    /** Every character, people, residents and bots together: the default ranking. */
    const val EVERYONE = "all"
    /** Ironman characters alone, whoever plays them. */
    const val IRONMAN = "ironman"
    /** Group Iron Men alone. */
    const val GROUP = "group"
    val WHO = listOf(EVERYONE, Actor.PERSON, Actor.RESIDENT, Actor.BOT, IRONMAN, GROUP)

    /** One character: who plays it, each skill's level and XP, its save's time when it was read (0: read live), and what
     *  it carries, wears and banks is worth. */
    class Row(val name: String, val who: String, val levels: IntArray, val xp: IntArray, val stamp: Long, val wealth: Long = 0,
              /** its [TOP] most valuable stacks, worn, carried or banked: item id to how many */
              val top: List<Pair<Int, Int>> = emptyList(),
              /** seconds played, and in each skill by id */
              val played: Long = 0, val skillSeconds: LongArray = LongArray(xp.size),
              /** it plays in an ironman mode */
              val ironman: Boolean = false,
              /** a staff command set its levels or XP (Profiles.STAFF_SET): it is ranked on no board */
              val staffSet: Boolean = false,
              /** it plays as a Group Iron Man */
              val group: Boolean = false) {
        val total = levels.sum()
        val totalXp = xp.sumOf { it.toLong() }
    }

    /** Every row as of one build; a ranking is the indices of its rows in order, sorted when first asked for. */
    class Table(val at: Long, val rows: List<Row>, internal val ge: Map<String, Long> = emptyMap(),
                /** the guide prices the rows were valued at */
                val guides: Map<Int, Int> = emptyMap()) {
        private val orders = ConcurrentHashMap<String, IntArray>()

        /** A character's wealth: its row's and what its account has on the Grand Exchange. */
        fun wealth(r: Row): Long = r.wealth + exchange(r)

        /** What a character's account has on the Grand Exchange. */
        fun exchange(r: Row): Long = ge[r.name] ?: 0L

        /** Each ranked character's place on everyone's overall board, from 1. */
        val ranks: Map<String, Int> by lazy { order(EVERYONE, -1).withIndex().associate { (i, r) -> rows[r].name to i + 1 } }

        /** The ranking of [who]'s characters by [skill] (-1: overall; [BY_WEALTH]). A skill ranks those with XP in it,
         *  wealth those with any. */
        fun order(who: String, skill: Int): IntArray = orders.getOrPut("$who $skill") {
            val by = when {
                skill == BY_WEALTH -> compareByDescending<Int> { wealth(rows[it]) }
                skill < 0 -> compareByDescending<Int> { rows[it].total }.thenByDescending { rows[it].totalXp }
                else -> compareByDescending<Int> { rows[it].xp[skill] }
            }
            rows.indices.filter { !rows[it].staffSet && (who == EVERYONE || rows[it].who == who || (who == IRONMAN && rows[it].ironman) || (who == GROUP && rows[it].group)) && (if (skill == BY_WEALTH) wealth(rows[it]) > 0 else skill < 0 || rows[it].xp[skill] > 0) }
                .sortedWith(by.thenBy { rows[it].name }).toIntArray()
        }
    }

    @Volatile var table = Table(0, emptyList())
        private set

    /** Who a character counts as here: the RL arena's and the scripted bots are bots; the world's agents residents, and
     *  with them the world owners' agents' own characters (platform.accounts.AccountAgents: made by or handed to one of
     *  an owner's agents, which plays it with its own token and no client) and a resident's "<owner> <role><n>" alts; the
     *  rest people. A character seen at a game client is a person's, and a person's own AI playing their character (any
     *  other account's agent's too) keeps it a person, its XP the share under an AI. */
    fun who(name: String, actor: String): String = when {
        actor == Actor.BOT || platform.rl.Duel.arenaName(name) -> Actor.BOT
        Academy.isPerson(name) -> Actor.PERSON
        actor == Actor.RESIDENT && !platform.agent.PlayerMcp.plays(name) -> Actor.RESIDENT
        agents(name) -> Actor.RESIDENT
        Academy.owner(name)?.let { o -> o != name && !Academy.isPerson(o) && (Academy.kind(o) == "resident" || agents(o)) } == true -> Actor.RESIDENT
        else -> Actor.PERSON
    }

    /** Whether [name] is one of the world owners' agents' own characters on this world. */
    private fun agents(name: String) = try {
        platform.accounts.AccountAgents.account(name, platform.accounts.Characters.here())?.let(WorldPreset::ownerName) == true
    } catch (_: Exception) { false }

    private fun row(c: Academy.Char, stamp: Long, guides: Map<Int, Int>) =
        Row(c.name, who(c.name, c.actor), c.levels.copyOf(), IntArray(c.xp.size) { c.xp[it].toInt() }, stamp, Prices.worth(c.owned + c.wornCounts, guides),
            shown(c, guides, TOP), c.played, if (c.skillSeconds.size == c.xp.size) c.skillSeconds.copyOf() else LongArray(c.xp.size), c.ironman, c.staffSet, c.group)

    /** [c]'s [n] most valuable stacks a page may show: of everything it owns, or none where its player keeps the bank
     *  private (its wealth still counts it all, so its rank stands). */
    fun shown(c: Academy.Char, guides: Map<Int, Int>, n: Int) = if (c.bankPrivate) emptyList() else top(c.owned + c.wornCounts, guides, n)

    /** The [n] most valuable stacks of [items] at [guides] (one stack an item, however many slots hold it), worth something. */
    fun top(items: List<Pair<Int, Int>>, guides: Map<Int, Int>, n: Int): List<Pair<Int, Int>> =
        items.groupBy({ it.first }, { it.second }).map { (id, counts) -> id to counts.sum() }
            .map { it to Prices.worth(listOf(it), guides) }.filter { it.second > 0 }.sortedByDescending { it.second }.take(n).map { it.first }

    /** A stack as a page shows it: id, name, how many, worth at [guides]. */
    fun item(id: Int, count: Int, guides: Map<Int, Int>): Map<String, Any?> =
        mapOf("id" to id, "name" to Academy.itemName(id), "count" to count, "value" to Prices.worth(listOf(id to count), guides))

    /** OfferState's ordinals of an offer still on the exchange: pending, registered, updated, outdated. */
    private val OPEN = setOf(0, 1, 3, 5)

    /**
     * What each account (by its uid) has on the Grand Exchange at [guides]: one read of the offers not yet cleared away.
     * An open offer holds its unsold items or its unspent coins; an aborted or finished one has moved them to its
     * collection boxes, which count for both.
     */
    fun held(guides: Map<Int, Int>): Map<Int, Long> {
        val out = HashMap<Int, Long>()
        GEDB.run { conn -> conn.createStatement().use { s ->
            s.executeQuery("SELECT player_uid, item_id, amount_total, amount_complete, offered_value, offer_state, is_sale, withdraw_items FROM player_offers WHERE offer_state < 6").use { r ->
                while (r.next()) {
                    val left = if (r.getInt("offer_state") in OPEN) (r.getInt("amount_total") - r.getInt("amount_complete")).coerceAtLeast(0) else 0
                    val boxes = r.getString("withdraw_items").orEmpty().split(':').mapNotNull { box ->
                        val t = box.split(',')
                        (t.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null) to (t.getOrNull(2)?.toIntOrNull() ?: return@mapNotNull null)
                    }
                    val standing = if (r.getInt("is_sale") == 1) Prices.worth(listOf(r.getInt("item_id") to left), guides) else left.toLong() * r.getInt("offered_value")
                    out.merge(r.getInt("player_uid"), standing + Prices.worth(boxes, guides), Long::plus)
                }
            }
        } }
        return out
    }

    private val uids = ConcurrentHashMap<String, Int>()
    /** An account's uid, asked of the account database once a name. */
    private fun uid(name: String): Int = uids.getOrPut(name) { GameWorld.accountStorage.getAccountInfo(name).uid }

    /**
     * A new table: [online] as they are, then every save of [dir], read again only where its file is newer than the row
     * [previous] holds for it. A save that does not parse keeps its old row, or has none. Items are valued at [guides];
     * [held] is the Grand Exchange's part by account uid, given to the accounts' rows through [uid].
     */
    fun build(dir: File, online: List<Academy.Char>, previous: Map<String, Row>, now: Long = System.currentTimeMillis(),
              guides: Map<Int, Int> = emptyMap(), held: Map<Int, Long> = emptyMap(), uid: (String) -> Int = ::uid): Table {
        val rows = LinkedHashMap<String, Row>()
        // the Ladder's house characters fight for a Duel Tournament entrant: no player, on no board
        for (c in online) if (!Ladder.house(c.name)) rows[c.name] = row(c, 0, guides)
        for (f in dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty()) {
            val name = f.name.removeSuffix(".json")
            if (name in rows || Ladder.house(name)) continue
            val stamp = f.lastModified()
            val old = previous[name]
            val r = if (old != null && old.stamp == stamp) old else Academy.saved(f)?.let { row(it, stamp, guides) } ?: old ?: continue
            // an agent's name is learned after its first save: who plays a kept row is asked again every build
            val w = who(name, if (Academy.kind(name) == "resident") Actor.RESIDENT else Actor.PERSON)
            rows[name] = if (r.who == w) r else Row(r.name, w, r.levels, r.xp, r.stamp, r.wealth, r.top, r.played, r.skillSeconds, r.ironman, r.staffSet, r.group)
        }
        // a scripted bot has no account, so nothing on the exchange is its own
        val ge = if (held.isEmpty()) emptyMap() else rows.values.filter { it.who != Actor.BOT }.mapNotNull { r -> held[uid(r.name)]?.let { r.name to it } }.toMap()
        return Table(now, rows.values.toList(), ge, guides)
    }

    private val file = File("data/logs/live/hiscores.tsv")

    /** The rows read from saves, a line each: name, the save's time, the levels, the XP, the wealth, the top stacks
     *  (id:count,...), the seconds played, the seconds in each skill, the flags (i: an ironman, s: levels set by staff, g: a Group Iron Man). */
    fun write(f: File, rows: Collection<Row>) {
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".new")
        tmp.bufferedWriter().use { w -> for (r in rows) if (r.stamp != 0L) w.write("${r.name}\t${r.stamp}\t${r.levels.joinToString(",")}\t${r.xp.joinToString(",")}\t${r.wealth}\t${r.top.joinToString(",") { "${it.first}:${it.second}" }}\t${r.played}\t${r.skillSeconds.joinToString(",")}\t${if (r.ironman) "i" else ""}${if (r.staffSet) "s" else ""}${if (r.group) "g" else ""}\n") }
        tmp.renameTo(f)
    }

    fun read(f: File): Map<String, Row> {
        if (!f.isFile) return emptyMap()
        val n = Skills.SKILL_NAME.size
        val out = HashMap<String, Row>()
        f.useLines { lines -> for (l in lines) try {
            val p = l.split('\t')
            val levels = p[2].split(',').map { it.toInt() }.toIntArray()
            val xp = p[3].split(',').map { it.toInt() }.toIntArray()
            // a line short of a column is left out: its save is read again
            val top = p[5].split(',').filter { it.isNotEmpty() }.map { s -> s.split(':').let { it[0].toInt() to it[1].toInt() } }
            val skillSeconds = p[7].split(',').map { it.toLong() }.toLongArray()
            if (levels.size == n && xp.size == n && skillSeconds.size == n) out[p[0]] = Row(p[0], Actor.PERSON, levels, xp, p[1].toLong(), p[4].toLong(), top, p[6].toLong(), skillSeconds, 'i' in p[8], 's' in p[8], 'g' in p[8])
        } catch (_: Exception) {} }
        return out
    }

    private var kept: Map<String, Row>? = null
    private var keptIn: File? = null
    /** Whether this start's first build has given every save's levels to the characters' list (a test's to reset). */
    @Volatile var levelsFilled = false

    /** One rebuild: the table from [dir] and the characters [online] gives (read on the game thread), and its file when a save moved. */
    @Synchronized fun refresh(dir: File = File("data/players"), cache: File = file, now: Long = System.currentTimeMillis(), online: () -> List<Academy.Char>) {
        val previous = (if (keptIn == cache) kept else null) ?: read(cache)
        keptIn = cache
        val guides = try { PriceIndex.allValues() } catch (e: Exception) { emptyMap() }
        val next = build(dir, try { online() } catch (e: Exception) { emptyList() }, previous, now, guides, try { held(guides) } catch (e: Exception) { emptyMap() })
        val saved = next.rows.filter { it.stamp != 0L }.associateBy { it.name }
        // someone online has no row from a save this time: the last one stands for when they log out before their file moves
        val keep = previous.filterKeys { it !in saved } + saved
        val moved = saved.filter { (k, v) -> previous[k] !== v }
        if (kept == null || moved.isNotEmpty()) try { write(cache, keep.values) } catch (_: Exception) {}
        // what an account's character list shows (platform.accounts.Characters): the levels of the saves that moved
        // (every save's, the first build after a start: a character not played since accounts shipped showed combat 3)
        val levels = if (levelsFilled) moved else saved
        try { platform.accounts.Characters.levels(levels.mapValues { (_, r) -> combat(r.levels) to r.total }); levelsFilled = true } catch (_: Exception) {}
        kept = keep
        val day = Math.floorDiv(now, DAY_MS)
        val dayFile = File(cache.absoluteFile.parentFile, "ranks-yesterday.tsv")
        if (yesterdayIn != dayFile) { yesterday = readDay(dayFile); yesterdayIn = dayFile }
        if (yesterday.first != day) {
            // the first build of a day: the last build's ranks are how yesterday ended (the first build ever: today's own)
            yesterday = day to (if (table.rows.isEmpty()) next else table).ranks
            try { writeDay(dayFile, yesterday) } catch (_: Exception) {}
        }
        table = next
    }

    private const val DAY_MS = 86_400_000L
    /** Everyone's overall rank when yesterday ended (UTC), with the day it was taken on: the Fleet panel's change since.
     *  Kept beside the table's cache, so a restart keeps it. */
    @Volatile private var yesterday: Pair<Long, Map<String, Int>> = -1L to emptyMap()
    private var yesterdayIn: File? = null

    /** [name]'s place on everyone's overall board now, and when yesterday ended; null: not ranked. */
    fun rank(name: String): Int? = table.ranks[name]
    fun rankYesterday(name: String): Int? = yesterday.second[name]

    private fun readDay(f: File): Pair<Long, Map<String, Int>> = try {
        val lines = f.readLines()
        lines.first().toLong() to lines.drop(1).associate { l -> l.split('\t').let { it[0] to it[1].toInt() } }
    } catch (_: Exception) { -1L to emptyMap() }

    private fun writeDay(f: File, d: Pair<Long, Map<String, Int>>) {
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".new")
        tmp.writeText(buildString { append(d.first).append('\n'); for ((n, r) in d.second) append(n).append('\t').append(r).append('\n') })
        tmp.renameTo(f)
    }

    private fun combat(levels: IntArray): Int = Academy.combat(Academy.Char("", false, levels, DoubleArray(levels.size), emptyList(), emptyList(), emptyList(), 0, 0, 0, 0, 0))

    /** A deleted character leaves the hiscores now, not at the next build. */
    @Synchronized fun forget(name: String, cache: File = keptIn ?: file) {
        val keep = (kept ?: read(cache)) - name
        kept = keep
        try { write(cache, keep.values) } catch (_: Exception) {}
        val t = table
        table = Table(t.at, t.rows.filter { it.name != name }, t.ge - name, t.guides)
    }

    /** A renamed character keeps its row, now under [new] (platform.accounts.Rename): its save moves too, its time kept. */
    @Synchronized fun rename(old: String, new: String, cache: File = keptIn ?: file) {
        fun Row.named() = if (name == old) Row(new, who, levels, xp, stamp, wealth, top, played, skillSeconds, ironman, staffSet, group) else this
        val was = kept ?: read(cache)
        kept = was.mapKeys { (k, _) -> if (k == old) new else k }.mapValues { (_, r) -> r.named() }
        try { write(cache, kept!!.values) } catch (_: Exception) {}
        val t = table
        table = Table(t.at, t.rows.map { it.named() }, t.ge.mapKeys { (k, _) -> if (k == old) new else k }, t.guides)
    }

    fun start(online: () -> List<Academy.Char>) {
        Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "academy-hiscores").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
            .scheduleWithFixedDelay({ try { refresh(online = online) } catch (e: Throwable) { e.printStackTrace() } }, 20_000, REFRESH_MS, TimeUnit.MILLISECONDS)
    }

    /** The skill a request names (any case; "Overall" or nothing: -1; "Wealth": [BY_WEALTH]), or null when there is none of that name. */
    fun skill(name: String?): Int? {
        if (name.isNullOrBlank() || name.equals(OVERALL, true)) return -1
        if (name.equals(WEALTH, true)) return BY_WEALTH
        return Academy.SKILLS.indexOfFirst { it.equals(name, true) }.takeIf { it >= 0 }
    }

    /** Whether [r] is a scripted bot: a bot that is not the RL arena's (whose trained fighters are an AI's). */
    fun scripted(r: Row) = r.who == Actor.BOT && !platform.rl.Duel.arenaName(r.name)

    /** [r]'s seconds played (skill -1) or in [skill]; null for a scripted bot, which is not counted. */
    fun time(r: Row, skill: Int): Long? = if (scripted(r)) null else if (skill < 0) r.played else r.skillSeconds.getOrElse(skill) { 0L }

    /** The percent of [r]'s XP in [skill] (-1: of all its XP) an AI gained, [ai] being its count per skill: a resident's
     *  or a bot's is all of it; a person's is what was counted, so XP from before the count is their own. */
    fun share(r: Row, skill: Int, ai: DoubleArray?): Int? {
        if (scripted(r)) return null
        if (r.who != Actor.PERSON) return 100
        return part(r, skill, ai)
    }

    /** The same of a player's own script ([script]: Copilot.scriptXpOf), a bot's play and not a model's: none of a
     *  resident's (a model plays it). */
    fun botShare(r: Row, skill: Int, script: DoubleArray?): Int? = if (scripted(r)) null else if (r.who != Actor.PERSON) 0 else part(r, skill, script)

    private fun part(r: Row, skill: Int, xp: DoubleArray?): Int {
        val part = if (xp == null) 0.0 else if (skill < 0) xp.sum() else xp[skill]
        val of = if (skill < 0) r.totalXp.toDouble() else r.xp[skill].toDouble()
        return if (part <= 0 || of <= 0) 0 else (100 * part / of).toInt().coerceIn(0, 100)
    }

    /**
     * One page of a ranking: {at, skill, who, total, page, pages, size, rows: [{rank, name, level, xp, time, ai, bot}], found}; the
     * richest's rows are {rank, name, wealth, ai, bot, top} (ai, bot: of all its XP; top: its most valuable stacks, [item]'s at the table's prices). With [name], the page is the one that character is on and `found` is its
     * {rank, page}, or null when it is not ranked. [ai] is an account's XP gained under an AI, per skill, and [script]
     * under its player's own script (lookups in memory, asked for the page's rows only).
     */
    fun view(t: Table, skill: Int, who: String, page: Int, size: Int, name: String?, ai: (String) -> DoubleArray? = Copilot::xpOf,
             script: (String) -> DoubleArray? = Copilot::scriptXpOf): Map<String, Any?> {
        val order = t.order(who, skill)
        val n = size.coerceIn(1, MAX_SIZE)
        val pages = maxOf(1, (order.size + n - 1) / n)
        val key = name?.takeIf { it.isNotBlank() }?.let { Live.key(it) }
        val at = key?.let { k -> order.indexOfFirst { t.rows[it].name == k } }?.takeIf { it >= 0 }
        val p = (if (at != null) at / n + 1 else page).coerceIn(1, pages)
        val rows = (((p - 1) * n) until minOf(order.size, p * n)).map { i ->
            val r = t.rows[order[i]]
            if (skill == BY_WEALTH) mapOf("rank" to i + 1, "name" to r.name, "wealth" to t.wealth(r), "ai" to share(r, -1, ai(r.name)),
                "bot" to botShare(r, -1, script(r.name)), "top" to r.top.map { (id, n) -> item(id, n, t.guides) })
            else mapOf("rank" to i + 1, "name" to r.name, "level" to (if (skill < 0) r.total else r.levels[skill]), "xp" to (if (skill < 0) r.totalXp else r.xp[skill].toLong()),
                "time" to time(r, skill), "ai" to share(r, skill, ai(r.name)), "bot" to botShare(r, skill, script(r.name)))
        }
        return mapOf("at" to t.at, "skill" to (when { skill == BY_WEALTH -> WEALTH; skill < 0 -> OVERALL; else -> Academy.SKILLS[skill] }), "skills" to listOf(OVERALL) + Academy.SKILLS, "who" to who,
            "total" to order.size, "page" to p, "pages" to pages, "size" to n, "rows" to rows,
            "found" to at?.let { mapOf("rank" to it + 1, "page" to p) })
    }
}
