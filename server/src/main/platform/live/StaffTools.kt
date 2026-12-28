package platform.live

import core.ServerConstants
import core.api.LoginListener
import core.api.LogoutListener
import core.api.ShutdownListener
import core.api.TickListener
import core.game.node.entity.player.Player
import core.game.world.repository.Repository
import core.tools.Log
import org.json.simple.JSONValue
import platform.integrations.sqlite.SQLiteProvider
import java.sql.Connection
import java.sql.ResultSet
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * academy: the staff portal's Overview, Players, Bot watch, Gold and Economy tabs (the website's /admin), where world.staff_tools is on:
 * who needs a look today ([Attention]), every account and what may be done about it ([AccountDesk]), who plays like a script ([BotWatch]), and what each
 * player is worth, where it came from and whom it went to ([GoldWatch]) and what came from nowhere or too fast ([EconomyWatch]). An administrator reads and acts; the settings,
 * a deletion, a rename and a two-factor reset are an owner's. Nothing here acts on a player by itself: it only shows and flags.
 *
 * What it keeps is this world's own file, data/logs/staffwatch.db: written on one thread of its own, never the game's
 * ([work]), rows older than `keep_days` dropped daily ([prune], platform.live.Retention) and a deleted character's at once
 * ([forget], Erasure). Off (the default), nothing is recorded, no file is made, the actions are not found and the tabs
 * are not shown.
 */
object StaffTools {
    @JvmStatic val on: Boolean get() = ServerConstants.STAFF_TOOLS

    /** A setting staff change on the page: what it starts as, the least and most it takes, and what it says beside it. */
    class Setting(val group: String, val label: String, val start: Int, val least: Int, val most: Int, val about: String)

    val SETTINGS = linkedMapOf(
        "bots" to Setting("bots", "Watch for botting", 1, 0, 1, "1 on, 0 off: no clicks are looked at."),
        "flag_points" to Setting("bots", "Points for a flag", 3, 1, 10, "A player is flagged at this many points; of each kind of sign the strongest counts, with the points listed below."),
        "window_minutes" to Setting("bots", "Minutes looked at", 20, 5, 60, "How far back the clicks are judged."),
        "min_clicks" to Setting("bots", "Fewest clicks to judge", 100, 30, 400, "With fewer in those minutes, click signs say nothing."),
        "steady_pct" to Setting("bots", "Steady clicks, %", 90, 50, 100, "This share of clicks the same time apart, to a twentieth of a second."),
        "spot_pct" to Setting("bots", "Same spot, %", 90, 50, 100, "This share of clicks on one pixel."),
        "pattern_pct" to Setting("bots", "Repeated pattern, %", 80, 50, 100, "This share of clicks repeating the same places, to the pixel, in the same order."),
        "rapid_clicks" to Setting("bots", "Rapid clicks a minute", 240, 60, 1200, "At least this many in each of five minutes on end."),
        "no_click_actions" to Setting("bots", "Actions without clicks", 60, 20, 1000, "This many actions with hardly a mouse click: a program playing without the mouse."),
        "no_break_hours" to Setting("bots", "Hours without a break", 6, 1, 48, "Playing this long with no five minutes' pause."),
        "long_day_hours" to Setting("bots", "Hours in a day", 16, 4, 24, "Playing this many of the last 24 hours, in any number of sittings."),
        "week_hours" to Setting("bots", "Hours in a week", 84, 20, 168, "Playing this many of the last 7 days' 168 hours."),
        "rest_hours" to Setting("bots", "Shortest rest, hours", 4, 1, 12, "Over two days with 24 hours or more played, never this long away: no person's sleep."),
        "round_clock_pct" to Setting("bots", "Round the clock, %", 12, 1, 25, "The quietest six hours of the day hold this share of a week's play. A sleeper's hold nearly none, a script's up to 25."),
        "train_hours" to Setting("bots", "Hours on one skill", 10, 3, 24, "Training one skill this many of the last 24 hours."),
        "vary_pct" to Setting("bots", "Least variation, %", 5, 1, 30, "Hours that differ by no more than this in actions, in XP or in the waits between clicks are too alike. A higher number flags more."),
        "vary_hours" to Setting("bots", "Hours compared", 8, 3, 20, "How many hours of play in a row must be that alike."),
        "even_pct" to Setting("bots", "Waits too even, %", 150, 110, 250, "Nineteen in twenty waits are no longer than this share of the middle one: a person now and then takes far longer."),
        "schedule_days" to Setting("bots", "Days on a timetable", 5, 3, 7, "Beginning within the same six minutes on this many of 7 days, or playing exactly as long this many times."),
        "quiet_days" to Setting("bots", "Days quiet after Clear", 7, 0, 90, "A player you cleared is not flagged again for this long."),
        "gold" to Setting("gold", "Record gold", 1, 0, 1, "1 on, 0 off: nothing is recorded."),
        "keep_from" to Setting("gold", "Smallest kept, gp", 10_000, 0, 1_000_000_000, "A trade, drop, stake or sale between players worth less is not recorded."),
        "big_move" to Setting("gold", "Big movement, gp", 1_000_000, 1_000, 2_000_000_000, "One this large or larger, more one way than back, is marked. Ten times this lists its taker on the Overview."),
        "big_rise" to Setting("gold", "Big rise, gp", 5_000_000, 1_000, 2_000_000_000, "A net worth that rose this much within an hour or so is listed as a movement of its own."),
        "big_week" to Setting("gold", "Big week, gp", 10_000_000, 1_000, 2_000_000_000, "Coins found in a week, or a week's rise nothing explains, of this much or more, are told on an Overview card. Ten times such a rise lists a player there."),
        "nowhere_coins" to Setting("economy", "Coins from nowhere, gp", 1_000_000, 1_000, 2_000_000_000, "A player who holds this many more coins than anything on record explains is listed."),
        "dear_item" to Setting("economy", "Valuable item, gp", 1_000_000, 10_000, 2_000_000_000, "Items worth this much each are counted one by one: gains without a record, and how many the world has."),
        "fast_hour" to Setting("economy", "Too fast, gp an hour", 20_000_000, 100_000, 2_000_000_000, "An hour that makes less is never listed, rare drops and gifts left out. Set it above the best a player can honestly make here."),
        "times_usual" to Setting("economy", "Times the usual", 5, 2, 100, "An hour is too fast at this many times what nineteen in twenty hours make, and a coin source stands out at this many times its middle hour (and at the Gold tab's big rise)."),
        "keep_days" to Setting("both", "Days kept", 30, 1, 365, "Older records are deleted daily. The upstream privacy page promises 30 days for play logs: change the page too if you keep more."))

    private val TABLES = hashMapOf(
        "settings" to "CREATE TABLE settings(name TEXT PRIMARY KEY, value INTEGER)",
        "activity" to "CREATE TABLE activity(uid INTEGER, hour INTEGER, minutes INTEGER, clicks INTEGER, actions INTEGER, gap INTEGER, long INTEGER, PRIMARY KEY (uid, hour))",
        "training" to "CREATE TABLE training(uid INTEGER, hour INTEGER, skill INTEGER, xp INTEGER, minutes INTEGER, PRIMARY KEY (uid, hour, skill))",
        "sessions" to "CREATE TABLE sessions(uid INTEGER, start INTEGER, finish INTEGER, PRIMARY KEY (uid, start))",
        "flags" to "CREATE TABLE flags(id INTEGER PRIMARY KEY AUTOINCREMENT, uid INTEGER, name TEXT, first INTEGER, last INTEGER, points INTEGER, signs TEXT, clicks TEXT, place TEXT, state TEXT, actor TEXT, note TEXT, closed INTEGER)",
        "moves" to "CREATE TABLE moves(id INTEGER PRIMARY KEY AUTOINCREMENT, time INTEGER, kind TEXT, a INTEGER, a_name TEXT, b INTEGER, b_name TEXT, a_value INTEGER, b_value INTEGER, a_items TEXT, b_items TEXT)",
        "income" to "CREATE TABLE income(uid INTEGER, hour INTEGER, source TEXT, amount INTEGER, PRIMARY KEY (uid, hour, source))",
        "sales" to "CREATE TABLE sales(uid INTEGER, day INTEGER, item INTEGER, sold INTEGER, bots INTEGER, amount INTEGER, coins INTEGER, PRIMARY KEY (uid, day, item, sold, bots))",
        "seen" to "CREATE TABLE seen(uid INTEGER PRIMARY KEY, time INTEGER)",
        "worth" to "CREATE TABLE worth(uid INTEGER, time INTEGER, total INTEGER, coins INTEGER)",
        // the Economy tab's: each player's last look, what the game told of since (by way), what their offers hold, what nothing
        // explained, what each made by the hour, the world's sums by the hour, and valuable items held now and counted by day
        "looks" to "CREATE TABLE looks(uid INTEGER PRIMARY KEY, name TEXT, time INTEGER, staff INTEGER, items TEXT)",
        "owed" to "CREATE TABLE owed(uid INTEGER, way TEXT, item INTEGER, n INTEGER, PRIMARY KEY (uid, way, item))",
        "boxes" to "CREATE TABLE boxes(uid INTEGER, item INTEGER, n INTEGER, PRIMARY KEY (uid, item))",
        "nowhere" to "CREATE TABLE nowhere(id INTEGER PRIMARY KEY AUTOINCREMENT, uid INTEGER, name TEXT, since INTEGER, time INTEGER, kind TEXT, coins INTEGER, items TEXT, value INTEGER, staff INTEGER)",
        "pace" to "CREATE TABLE pace(uid INTEGER, hour INTEGER, made INTEGER, PRIMARY KEY (uid, hour))",
        "totals" to "CREATE TABLE totals(hour INTEGER PRIMARY KEY, total INTEGER, coins INTEGER)",
        "dear" to "CREATE TABLE dear(uid INTEGER, item INTEGER, n INTEGER, PRIMARY KEY (uid, item))",
        "rares" to "CREATE TABLE rares(day INTEGER, item INTEGER, n INTEGER, fresh INTEGER, PRIMARY KEY (day, item))",
        "holdings" to "CREATE TABLE holdings(uid INTEGER PRIMARY KEY, name TEXT, time INTEGER, total INTEGER, coins INTEGER, places TEXT, top TEXT, ledger TEXT)")
    private val INDEXES = listOf("CREATE INDEX IF NOT EXISTS moves_time ON moves(time)", "CREATE INDEX IF NOT EXISTS moves_a ON moves(a)", "CREATE INDEX IF NOT EXISTS moves_b ON moves(b)",
        "CREATE INDEX IF NOT EXISTS worth_uid ON worth(uid, time)", "CREATE INDEX IF NOT EXISTS flags_uid ON flags(uid)", "CREATE INDEX IF NOT EXISTS income_hour ON income(hour)", "CREATE INDEX IF NOT EXISTS nowhere_time ON nowhere(time)")

    /** Where the file is (a test's own). */
    @Volatile var path: () -> String = { (ServerConstants.LOGS_PATH ?: "data/logs/") + "staffwatch.db" }
        set(value) { field = value; provider = null; chosen = null }
    @Volatile private var provider: SQLiteProvider? = null

    @Synchronized private fun open(): SQLiteProvider = provider ?: SQLiteProvider(path(), TABLES).also { p ->
        p.initTables()
        p.run { c -> c.createStatement().use { s -> INDEXES.forEach(s::executeUpdate) } }
        provider = p
    }

    internal fun <T> db(block: (Connection) -> T): T {
        var out: T? = null
        open().run { c -> out = block(c) }
        @Suppress("UNCHECKED_CAST") return out as T
    }

    internal fun Connection.put(sql: String, vararg v: Any?): Int = prepareStatement(sql).use { s -> v.forEachIndexed { i, x -> s.setObject(i + 1, x) }; s.executeUpdate() }
    internal fun <T> Connection.rows(sql: String, vararg v: Any?, row: (ResultSet) -> T): List<T> =
        prepareStatement(sql).use { s -> v.forEachIndexed { i, x -> s.setObject(i + 1, x) }; s.executeQuery().use { r -> generateSequence { if (r.next()) row(r) else null }.toList() } }

    // ---- the thread it writes on ----

    /** One thread and a bounded line: a disk that stalls costs records, never the game's memory or its tick. */
    private val worker = ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(20_000), { r -> Thread(r, "academy-staffwatch").apply { isDaemon = true } }, ThreadPoolExecutor.DiscardPolicy())
    @Volatile private var saidAt = 0L

    internal fun work(block: () -> Unit) = worker.execute {
        try { block() } catch (e: Exception) {
            val now = System.currentTimeMillis()
            if (now - saidAt > 60_000L) { saidAt = now; core.api.log(StaffTools::class.java, Log.ERR, "staff tools: $e") }
        }
    }

    /** Everything handed to the thread so far is done (a stop, a page that must read what was just written, the tests). */
    internal fun settle(seconds: Long = 5): Boolean = try { worker.submit {}.get(seconds, TimeUnit.SECONDS); true } catch (e: Exception) { false }

    // ---- settings ----

    @Volatile private var chosen: Map<String, Int>? = null

    private fun chosen(): Map<String, Int> = chosen ?: try {
        db { c -> c.rows("SELECT name, value FROM settings") { it.getString(1) to it.getInt(2) }.toMap() }.also { chosen = it }
    } catch (e: Exception) {
        // the game thread asks too: a file that cannot be read is not tried again at every click. What was saved holds from the next start or save
        core.api.log(StaffTools::class.java, Log.ERR, "staff tools: the settings cannot be read, so they are as they start: $e")
        emptyMap<String, Int>().also { chosen = it }
    }

    private fun start(name: String) = if (name == "bots" && !ServerConstants.BOT_WATCH) 0 else SETTINGS.getValue(name).start

    /** Setting [name] as chosen on the page, else what it starts as. */
    fun setting(name: String): Int = SETTINGS.getValue(name).let { s -> (chosen()[name] ?: start(name)).coerceIn(s.least, s.most) }

    /** The page's [wanted] settings saved, those not named kept: what changed, for the audit log. */
    fun choose(by: Moderation.By, wanted: Map<*, *>): String {
        val new = wanted.entries.associate { (k, v) ->
            val s = SETTINGS[k.toString()] ?: throw Moderation.Refused("No setting \"$k\".")
            val n = (v as? Number)?.toDouble()?.takeIf { it == Math.floor(it) } ?: throw Moderation.Refused("${s.label}: a whole number.")
            if (n < s.least || n > s.most) throw Moderation.Refused("${s.label}: ${s.least} to ${s.most}.")
            k.toString() to n.toInt()
        }.filter { (k, v) -> v != setting(k) }
        if (new.isEmpty()) return "Nothing changed."
        val said = new.entries.joinToString(", ") { (k, v) -> "$k ${setting(k)} to $v" }
        db { c -> for ((k, v) in new) c.put("INSERT OR REPLACE INTO settings VALUES (?, ?)", k, v) }
        chosen = null
        if (new["gold"] == 0) EconomyWatch.stopped()
        Moderation.record(by, "stafftools", "settings", 0, said)
        return "Saved: $said."
    }

    // ---- the actions ----

    val ACTIONS = linkedMapOf(
        "attention" to Staff.Action(2, "The players worth a look, the most pressing first, and why (Overview tab)."),
        "handled" to Staff.Action(2, "Takes a player off the Overview, a bot flag cleared, until something new. Logged."),
        "players" to Staff.Action(2, "The players' accounts by name, last login or state, and ours apart (Account records tab)."),
        "player" to Staff.Action(2, "One player whole: the account, its flags, its net worth and where it came from. Looking is logged."),
        "alts" to Staff.Action(2, "The other accounts that last played from a player's address. Logged."),
        "note" to Staff.Action(2, "Writes a note about an account in the audit log."),
        "signout" to Staff.Action(2, "Signs an account out everywhere: the game, the website and every remembered computer."),
        "sendhome" to Staff.Action(2, "Moves a player who is on and not fighting to the world's home."),
        "ipban" to Staff.Action(2, "Bans the address a player last used: no login and no new account from it."),
        "unipban" to Staff.Action(2, "Lifts an address ban."),
        "rename" to Staff.Action(3, "Gives a logged out character a new name; it keeps everything."),
        "twofactor_reset" to Staff.Action(3, "Turns a player's two-factor off after a lost device. Never staff's: that is the host's operator's."),
        "delete_character" to Staff.Action(3, "Deletes one logged out character: its save, hiscores entry and records. It cannot be undone."),
        "botwatch" to Staff.Action(2, "Who is flagged as a likely bot and who is on, with the signs (Bot watch tab)."),
        "botflag" to Staff.Action(2, "Clears a flag or confirms it. Confirming does nothing to the player. Logged."),
        "gold" to Staff.Action(2, "The richest players, the biggest movements and where coins came from (Gold tab)."),
        "economy" to Staff.Action(2, "Coins and items from nowhere, gains too fast, and the whole economy (Economy tab)."),
        "tool_settings" to Staff.Action(2, "What Bot watch, Gold and Economy look for."),
        "tool_save" to Staff.Action(3, "Changes what Bot watch, Gold and Economy look for. Logged."))

    /** One of [ACTIONS] for [by] (Staff.act has checked the role and the two-factor), off the game thread. */
    fun act(by: Moderation.By, action: String, b: Map<*, *>): Map<String, Any?> = when (action) {
        "attention" -> Attention.view()
        "botwatch" -> BotWatch.view()
        "botflag" -> BotWatch.close(by, (b["id"] as? Number)?.toLong() ?: 0L, b["verdict"].toString(), b["reason"]?.toString()?.trim().orEmpty().take(255))
        "gold" -> GoldWatch.view((b["days"] as? Number)?.toInt() ?: 7, b["kind"]?.toString().orEmpty(), (b["least"] as? Number)?.toLong() ?: 0L)
        "economy" -> EconomyWatch.view((b["days"] as? Number)?.toInt() ?: 7)
        "tool_settings" -> mapOf("ok" to true, "settings" to SETTINGS.map { (k, s) -> linkedMapOf("name" to k, "group" to s.group, "label" to s.label, "about" to s.about,
            "value" to setting(k), "start" to start(k), "least" to s.least, "most" to s.most) }, "signs" to BotWatch.SIGNS.map { (_, s) -> mapOf("label" to s.label, "points" to s.points, "kind" to BotWatch.KINDS[s.kind]) })
        "tool_save" -> mapOf("ok" to true, "message" to choose(by, b["settings"] as? Map<*, *> ?: emptyMap<String, Any?>()))
        else -> AccountDesk.act(by, action, b)
    }

    // ---- kept and dropped ----

    /** Rows older than keep_days go (Retention, daily); an open flag stays until it is answered. Returns how many. */
    fun prune(now: Long = System.currentTimeMillis()): Int {
        if (!on) return 0
        val from = now - setting("keep_days") * DAY
        return db { c -> c.put("DELETE FROM activity WHERE hour < ?", from / HOUR) + c.put("DELETE FROM training WHERE hour < ?", from / HOUR) + c.put("DELETE FROM sessions WHERE finish < ?", from) + c.put("DELETE FROM flags WHERE state <> 'open' AND last < ?", from) + c.put("DELETE FROM moves WHERE time < ?", from) +
            c.put("DELETE FROM income WHERE hour < ?", from / HOUR) + c.put("DELETE FROM sales WHERE day < ?", from / DAY) + c.put("DELETE FROM worth WHERE time < ?", from) +
            c.put("DELETE FROM nowhere WHERE time < ?", from) + c.put("DELETE FROM pace WHERE hour < ?", from / HOUR) + c.put("DELETE FROM totals WHERE hour < ?", from / HOUR) + c.put("DELETE FROM rares WHERE day < ?", from / DAY) }
    }

    /** A deleted character's rows go (Erasure), a movement's whole row included. Where the file was never made there are none. */
    fun forget(uid: Int) {
        if (!on && !java.io.File(path()).isFile) return
        BotWatch.forget(uid); GoldWatch.forget(uid); EconomyWatch.forget(uid)
        settle()
        db { c -> c.drop(uid); c.put("DELETE FROM moves WHERE a = ? OR b = ?", uid, uid) }
    }
    private fun Connection.drop(uid: Int) {
        for (t in listOf("activity", "training", "sessions", "flags", "income", "sales", "worth", "holdings", "seen", "looks", "owed", "boxes", "nowhere", "pace", "dear")) put("DELETE FROM $t WHERE uid = ?", uid)
    }

    /** Once a start: what was kept of a character before it was known as the house's own goes; what passed between it and a player stays, as a bot's. */
    internal fun tidy() = work { db { c ->
        for ((uid, name) in c.rows("SELECT uid, name FROM holdings") { it.getInt(1) to it.getString(2) }) if (Visitors.house(name)) {
            c.drop(uid)
            for (side in listOf("a", "b")) c.put("UPDATE moves SET $side = -$side, ${side}_name = ${side}_name || ' (bot)' WHERE $side = ?", uid)
        }
        c.put("DELETE FROM moves WHERE a <= 0 AND b < 0") // a rise of its own, or a deal with another bot
    } }

    /** A renamed character's rows carry its [new] name, so they still lead to it. */
    internal fun renamed(old: String, new: String) {
        settle()
        db { c -> for ((t, n) in listOf("flags" to "name", "holdings" to "name", "looks" to "name", "nowhere" to "name", "moves" to "a_name", "moves" to "b_name")) c.put("UPDATE $t SET $n = ? WHERE $n = ?", new, old) }
    }

    const val MINUTE = 60_000L
    const val HOUR = 3_600_000L
    const val DAY = 86_400_000L
    internal fun json(v: Any?): String = JSONValue.toJSONString(v)
    internal fun parse(s: String?): Any? = s?.let(JSONValue::parse)

    /** Whether [p]'s play and gold are watched: a person's character, not a bot's, the RL arena's or the house's own ([Visitors.house]: a resident, a model that plays the Bench). */
    internal fun person(p: Player) = !p.isArtificial && !platform.rl.Duel.arenaCharacter(p) && !Visitors.house(Live.key(p))
    /** The uids of the house's characters seen on: where a record has a uid alone (an exchange offer's owner, coins by the hour). */
    internal val house: MutableSet<Int> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** The game's own calls: a login, a logout, a minute's turn and a stop. */
    class Hooks : LoginListener, LogoutListener, TickListener, ShutdownListener {
        override fun login(player: Player) { if (on) player.details.uid.let { if (person(player)) house.remove(it) else house.add(it) }; if (on && person(player)) { GoldWatch.snapshot(player); if (platform.relay.Passage.mutes(player)) EconomyWatch.arrived(player) else EconomyWatch.look(player) } }
        override fun logout(player: Player) { if (on && person(player)) { GoldWatch.snapshot(player); EconomyWatch.look(player); BotWatch.left(player) } }
        override fun tick() {
            if (!on) return
            val now = System.currentTimeMillis()
            if (now - turned < MINUTE) return
            if (turned == 0L) tidy()
            turned = now
            val people = Repository.players.filter { it != null && it.isActive && person(it) }
            BotWatch.turn(people, now)
            GoldWatch.turn(people, now)
            EconomyWatch.turn(people, now)
        }
        override fun shutdown() { if (on) { GoldWatch.flush(); EconomyWatch.flush(); settle() } }
    }
    private var turned = 0L
}
