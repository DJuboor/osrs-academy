package platform.accounts

import com.google.protobuf.Message
import com.google.protobuf.Parser
import core.api.log
import core.tools.Log
import proto.management.ClanJoinNotification
import proto.management.ClanLeaveNotification
import proto.management.ClanMessage
import proto.management.PlayerStatusUpdate
import proto.management.PrivateMessage
import proto.management.RequestClanInfo
import java.sql.Connection
import java.util.concurrent.LinkedBlockingQueue

/**
 * ManagementEvents between the worlds of one account group. Upstream's management server carried them between worlds
 * until it was removed (2022, commit 204514337: the world handles its own events since, in-process); here the group's
 * shared database carries them. A world writes the events the others must see (a player's status, so friends see who
 * is online where; a private message; the Global channel's lines and members, platform.live.GlobalChannel) to academy_management_events, and reads the rows the others wrote every [POLL_MS],
 * handing each to [deliver] (ManagementEvents.receive, which handles it as its own without passing it on again).
 * Rows older than a minute are dropped. One thread and one connection do all of it.
 */
class GroupEvents(private val world: Int, private val connect: () -> Connection, private val deliver: (Message) -> Unit) {
    private val outbox = LinkedBlockingQueue<Message>()
    private var conn: Connection? = null
    private var lastId = -1L
    private var lastPrune = 0L

    /** Queues [event] for the group's other worlds, if it is a kind they handle. */
    fun send(event: Message) {
        if (event.javaClass.simpleName in PARSERS && platform.live.GlobalChannel.shared(event)) outbox.offer(event)
    }

    /** Writes what is queued, then hands over what the other worlds wrote since the last step; the number handed over. */
    fun step(): Int {
        val c = conn ?: open().also { conn = it }
        while (true) {
            val event = outbox.peek() ?: break
            c.prepareStatement("INSERT INTO $TABLE (world, type, payload, created) VALUES (?, ?, ?, ?)").use {
                it.setInt(1, world); it.setString(2, event.javaClass.simpleName); it.setBytes(3, event.toByteArray())
                it.setLong(4, System.currentTimeMillis()); it.executeUpdate()
            }
            outbox.poll()
        }
        var handed = 0
        c.prepareStatement("SELECT id, type, payload FROM $TABLE WHERE id > ? AND world <> ? ORDER BY id").use { s ->
            s.setLong(1, lastId); s.setInt(2, world)
            s.executeQuery().use { r ->
                while (r.next()) {
                    lastId = r.getLong(1)
                    val parser = PARSERS[r.getString(2)] ?: continue
                    deliver(parser.parseFrom(r.getBytes(3)))
                    handed++
                }
            }
        }
        val now = System.currentTimeMillis()
        if (now - lastPrune > 60_000) {
            lastPrune = now
            c.prepareStatement("DELETE FROM $TABLE WHERE created < ?").use { it.setLong(1, now - 60_000); it.executeUpdate() }
        }
        return handed
    }

    /** The connection, the table made if missing, and the reading starting after what is already there. */
    private fun open(): Connection {
        val c = connect()
        core.tools.LegacyNames.renameTables(c, TABLE)
        val id = if (c.metaData.databaseProductName == "SQLite") "INTEGER PRIMARY KEY AUTOINCREMENT" else "BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY"
        c.createStatement().use { it.executeUpdate("CREATE TABLE IF NOT EXISTS $TABLE (id $id, world INT NOT NULL, type VARCHAR(64) NOT NULL, payload BLOB NOT NULL, created BIGINT NOT NULL)") }
        if (lastId < 0) {
            lastId = c.createStatement().use { s -> s.executeQuery("SELECT COALESCE(MAX(id), 0) FROM $TABLE").use { r -> r.next(); r.getLong(1) } }
        }
        return c
    }

    /** Steps every [POLL_MS] on its own thread; a lost connection is opened again on the next step. */
    fun start() {
        Thread({
            while (true) {
                try {
                    step()
                } catch (e: Exception) {
                    log(GroupEvents::class.java, Log.ERR, "group events: ${e.message}")
                    try { conn?.close() } catch (_: Exception) {}
                    conn = null
                }
                Thread.sleep(POLL_MS)
            }
        }, "GroupEvents").apply { isDaemon = true }.start()
    }

    companion object {
        const val TABLE = "academy_management_events"
        const val POLL_MS = 250L
        private val PARSERS: Map<String, Parser<out Message>> = mapOf(
            "PlayerStatusUpdate" to PlayerStatusUpdate.parser(),
            "PrivateMessage" to PrivateMessage.parser(),
            "ClanMessage" to ClanMessage.parser(),
            "ClanJoinNotification" to ClanJoinNotification.parser(),
            "ClanLeaveNotification" to ClanLeaveNotification.parser(),
            "RequestClanInfo" to RequestClanInfo.parser(),
        )

        /** This world's transport; null when no other world shares its account group. */
        @JvmStatic var instance: GroupEvents? = null
    }
}
