package core.game.node.entity.player.info

import core.ServerConstants
import core.api.getItemName
import core.game.container.Container
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import platform.integrations.discord.Discord
import platform.integrations.sqlite.SQLiteProvider
import core.tools.Log
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import java.sql.Connection
import java.sql.SQLException
import java.util.concurrent.LinkedBlockingQueue
import kotlin.math.abs

object PlayerMonitor {
    private val eventQueue = LinkedBlockingQueue<LogEvent>()
    private var activeTask: Job? = null
    private lateinit var db: SQLiteProvider

    /** xp_gains' column for each skill, by its id. */
    private val SKILLS = Skills.SKILL_NAME.map { it.lowercase() }

    var expectedTables = hashMapOf(
        "chat_logs" to """
            CREATE TABLE "chat_logs" ( "player" TEXT, "uid" INTEGER, "type" TEXT, "message" TEXT, "timestamp" NUMERIC );
            """,
        "misc_logs" to """
            CREATE TABLE "misc_logs" ( "player" TEXT, "uid" INTEGER, "type" TEXT, "details" TEXT , "timestamp" NUMERIC); 
            """,
        "trade_logs" to """
            CREATE TABLE "trade_logs" ( "player_a" TEXT, "player_b" TEXT, "uid_a" INTEGER, "uid_b" INTEGER, "items_a" TEXT, "items_b" TEXT, "timestamp" NUMERIC ); 
            """,
        "xp_gains" to """
            CREATE TABLE "xp_gains" ( "player" TEXT, "uid" INTEGER, ${SKILLS.joinToString { "\"$it\" INTEGER" }}, "timestamp" NUMERIC) 
            """,
        "wealth_logs" to """
            CREATE TABLE "wealth_logs" ( "player" TEXT, "uid" INTEGER, "total" NUMERIC, "diff" NUMERIC, "timestamp" NUMERIC ) 
            """
    )

    @JvmStatic fun logWealthChange(player: Player, totalWealth: Long, diff: Long) {
        val event = LogEvent.WealthLog(
                player.name,
                player.details.uid,
                totalWealth,
                diff,
                System.currentTimeMillis()
        )
        dispatch(event)
        if (abs(diff) >= 500_000L)
            Discord.postPlayerAlert(player.name, "Dubious change in wealth: $diff, total wealth: $totalWealth")
    }

    @JvmStatic fun logChat(player: Player, type: String, message: String) {
        val event = LogEvent.ChatLog(
                player.name,
                player.details.uid,
                type,
                message,
                System.currentTimeMillis()
        )
        checkForFlaggedText(player.name, message)
        dispatch(event)
    }

    @JvmStatic fun logTrade(player1: Player, player2: Player, container1: Container, container2: Container) {
        val container1String = StringBuilder()
        val container2String = StringBuilder()

        for (item in container1.toArray()) {
            item ?: continue
            container1String.append(getItemName(item.id) + "(${item.amount}), ")
        }

        for (item in container2.toArray()) {
            item ?: continue
            container2String.append(getItemName(item.id) + "(${item.amount}), ")
        }

        val event = LogEvent.TradeLog(
                player1.name,
                player1.details.uid,
                player2.name,
                player2.details.uid,
                container1String.toString(),
                container2String.toString(),
                System.currentTimeMillis()
        )
        dispatch(event)
    }

    @JvmStatic fun logPrivateChat(sender: Player, receiver: String, message: String) {
        val event = LogEvent.ChatLog(
                sender.name,
                sender.details.uid,
                "private",
                "=> $receiver: $message",
                System.currentTimeMillis()
        )
        checkForFlaggedText(sender.name, message)
        dispatch(event)
    }

    @JvmStatic fun log(player: Player, type: LogType, details: String) {
        val event = LogEvent.MiscLog(
            player.name,
            player.details.uid,
            type.token,
            details,
            System.currentTimeMillis()
        )
        dispatch(event)
    }

    @JvmStatic fun logXpGains(player: Player, xpDiff: List<Pair<Int,Double>>) {
        if (player.isArtificial) return
        if (xpDiff.isEmpty()) return
        dispatch(LogEvent.XpLog(player.name, player.details.uid, xpDiff, System.currentTimeMillis()))
    }

    private fun dispatch(event: LogEvent) {
        eventQueue.put(event)
        if (eventQueue.size >= 50) {
            processQueuedEvents()
        }
    }

    fun init () {
        if (!this::db.isInitialized) {
            var path = ServerConstants.LOGS_PATH + "playerlogs.db"
            db = SQLiteProvider(path, expectedTables)
            db.initTables()
            db.run { addSkills(it) }
        }
    }

    // academy: a file made before a skill was gets its column. Two test JVMs sharing the file may both find it missing.
    internal fun addSkills(conn: Connection) = conn.createStatement().use { st ->
        fun missing() = SKILLS - st.executeQuery("PRAGMA table_info(xp_gains)").use { r -> generateSequence { if (r.next()) r.getString("name") else null }.toSet() }
        for (skill in missing()) try { st.execute("ALTER TABLE xp_gains ADD COLUMN \"$skill\" INTEGER") } catch (e: SQLException) { if (skill in missing()) throw e }
    }

    // academy: rows older than [days] days leave every table (platform.live.Retention, off the tick thread); the tables' timestamp
    // is in milliseconds, which SQLiteProvider.pruneOldData (seconds, a `ts` column) does not fit. Returns the rows removed.
    @JvmOverloads fun prune(days: Int, now: Long = System.currentTimeMillis()): Int {
        if (days <= 0) return 0
        init()
        var rows = 0
        val cutoff = now - days * 86_400_000L
        db.run { conn -> conn.createStatement().use { st -> for (table in expectedTables.keys) rows += st.executeUpdate("DELETE FROM $table WHERE timestamp <= $cutoff") } }
        return rows
    }

    // academy: a deleted character's rows (platform.live.Erasure): every log that names it, a trade's whole row included
    fun forget(uid: Int): Int {
        init()
        var rows = 0
        db.run { conn ->
            for (table in expectedTables.keys) {
                val where = if (table == "trade_logs") "uid_a = ? OR uid_b = ?" else "uid = ?"
                conn.prepareStatement("DELETE FROM $table WHERE $where").use { st -> st.setInt(1, uid); if (table == "trade_logs") st.setInt(2, uid); rows += st.executeUpdate() }
            }
        }
        return rows
    }

    // academy: who signed in, from where, and when last, as the staff portal's Players page reads it (platform.live.Visitors)
    class SignIn(val player: String, val address: String, val last: Long)
    private const val NAME = "REPLACE(LOWER(player), ' ', '_')"

    fun signIns(): List<SignIn> = rows("SELECT $NAME, details, MAX(timestamp) FROM misc_logs WHERE type = 'login_ip' GROUP BY 1, 2") { SignIn(it.getString(1), it.getString(2) ?: "", it.getLong(3)) }

    /** Each name with each day (since 1970, UTC) it signed in on, from [since] on. */
    fun signInDays(since: Long): List<Pair<String, Long>> = rows("SELECT DISTINCT $NAME, CAST(timestamp AS INTEGER) / 86400000 FROM misc_logs WHERE type = 'login_ip' AND timestamp >= $since") { it.getString(1) to it.getLong(2) }

    private fun <T> rows(query: String, row: (java.sql.ResultSet) -> T): List<T> {
        processQueuedEvents()
        val got = ArrayList<T>()
        db.run { c -> c.createStatement().use { s -> s.executeQuery(query).use { while (it.next()) got += row(it) } } }
        return got
    }

    fun processQueuedEvents() {
        init()
        if (activeTask?.isActive == true)
            return

        activeTask = db.runAsync { write(it) }
    }

    // academy: what is queued, oldest first. A row the database is too busy to take (another server's, over the same file) stays
    // first in the queue for the next time; one that fails for any other reason is left out, so those behind it are written.
    // One writer at a time: the background one may still be at it when the last flush comes.
    @Synchronized private fun write(conn: Connection) {
        while (true) {
            val event = eventQueue.peek() ?: return
            try { process(event, conn) } catch (e: SQLException) {
                if (e.errorCode == SQLITE_BUSY) return
                core.api.log(this::class.java, Log.ERR, "a ${event.javaClass.simpleName} row was not written: ${e.message}")
            }
            eventQueue.remove()
        }
    }

    @JvmStatic fun flushRemainingEventsImmediately() {
        core.api.log(this::class.java, Log.FINE,  "Flushing player log events...")
        init()
        if (activeTask != null)
            activeTask?.cancel("Interrupted by shutdown. This is probably fine.")
        for (i in 1..FLUSHES) if (eventQueue.isNotEmpty()) db.run { write(it) } // academy: nothing writes a row left after these
        if (eventQueue.isNotEmpty()) core.api.log(this::class.java, Log.ERR, "${eventQueue.size} player log events were not written: the database stayed busy")
    }

    private fun process(event: LogEvent, conn: Connection) {
        when (event) {
            is LogEvent.ChatLog -> {
                val stmt = conn.prepareStatement(CHAT_LOG_INSERT)
                stmt.setString(1, event.player)
                stmt.setInt(2, event.uid)
                stmt.setString(3, event.type)
                stmt.setString(4, event.message)
                stmt.setLong(5, event.timestamp)
                stmt.execute()
            }
            is LogEvent.TradeLog -> {
                val stmt = conn.prepareStatement(TRADE_LOG_INSERT)
                stmt.setString(1, event.player1)
                stmt.setString(2, event.player2)
                stmt.setInt(3, event.uid1)
                stmt.setInt(4, event.uid2)
                stmt.setString(5, event.items1)
                stmt.setString(6, event.items2)
                stmt.setLong(7, event.timestamp)
                stmt.execute()
            }
            is LogEvent.MiscLog -> {
                val stmt = conn.prepareStatement(MISC_LOG_INSERT)
                stmt.setString(1, event.player)
                stmt.setInt(2, event.uid)
                stmt.setString(3, event.type)
                stmt.setString(4, event.details)
                stmt.setLong(5, event.timestamp)
                stmt.execute()
            }
            is LogEvent.XpLog -> {
                val stmt = conn.prepareStatement("INSERT INTO xp_gains(player,uid,${event.gains.joinToString("") { SKILLS[it.first] + "," }}timestamp) VALUES (?,?,${"?,".repeat(event.gains.size)}?);")
                stmt.setString(1, event.player)
                stmt.setInt(2, event.uid)
                event.gains.forEachIndexed { i, (_, amount) -> stmt.setDouble(3 + i, amount) }
                stmt.setLong(3 + event.gains.size, event.timestamp)
                stmt.execute()
            }
            is LogEvent.WealthLog -> {
                val stmt = conn.prepareStatement(WEALTH_LOG_INSERT)
                stmt.setString(1, event.player)
                stmt.setInt(2, event.uid)
                stmt.setLong(3, event.total)
                stmt.setLong(4, event.diff)
                stmt.setLong(5, event.timeStamp)
                stmt.execute()
            }
        }
    }
    
    fun checkForFlaggedText(username: String, message: String) {
        if (message.contains("dupe") || message.contains("bug") || message.contains("exploit") || message.contains("glitch")) {
            Discord.postPlayerAlert(username, "Flagged Chat - $message")
        }
    }

    private sealed class LogEvent {
        data class ChatLog(val player: String, val uid: Int, val type: String, val message: String, val timestamp: Long) : LogEvent()
        data class TradeLog(val player1: String, val uid1: Int, val player2 : String, val uid2: Int, val items1: String, val items2: String, val timestamp: Long) : LogEvent()
        data class MiscLog(val player: String, val uid: Int, val type: String, val details: String, val timestamp: Long) : LogEvent()
        data class XpLog(val player: String, val uid: Int, val gains: List<Pair<Int, Double>>, val timestamp: Long) : LogEvent()
        data class WealthLog(val player: String, val uid: Int, val total: Long, val diff: Long, val timeStamp: Long) : LogEvent()
    }

    private const val SQLITE_BUSY = 5
    /** Tries at the last of the queue as the server stops, each up to the driver's 3 seconds for a busy database. */
    private const val FLUSHES = 5
    private const val CHAT_LOG_INSERT = "INSERT INTO chat_logs(player,uid,type,message,timestamp) VALUES (?,?,?,?,?);"
    private const val TRADE_LOG_INSERT = "INSERT INTO trade_logs(player_a,player_b,uid_a,uid_b,items_a,items_b,timestamp) VALUES (?,?,?,?,?,?,?);"
    private const val MISC_LOG_INSERT = "INSERT INTO misc_logs(player,uid,type,details,timestamp) VALUES (?,?,?,?,?);"
    private const val WEALTH_LOG_INSERT = "INSERT INTO wealth_logs(player,uid,total,diff,timestamp) VALUES (?,?,?,?,?);"

}

enum class LogType(val token: String) {
    DUPE_ALERT("dupe_warning"),
    DUEL_INFO("Duel"),
    PK("PK"),
    DROP_TRADE("DropTrade"),
    COMMAND("CommandUsed"),
    IP_LOG("login_ip")
}