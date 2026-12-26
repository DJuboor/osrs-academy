package platform.live

import com.sun.net.httpserver.HttpExchange
import core.ServerConstants
import core.api.LogoutListener
import core.api.StartupListener
import core.api.log
import core.auth.Auth
import core.auth.UserAccountInfo
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.PlayerDetails
import core.game.node.entity.player.info.Rights
import core.game.system.SystemManager
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.storage.SQLStorageProvider
import core.tools.Log
import platform.accounts.TwoFactor
import platform.agent.Agents
import platform.clock.GameClock
import java.io.File
import java.net.InetAddress
import java.security.SecureRandom
import java.sql.Connection
import java.sql.DriverManager
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Moderation of a public world: mutes, bans, kicks, address bans, what each player last said (a report's evidence),
 * the chat flood limit, and the log of who did what to whom, when and why.
 *
 * Who may: an account's rights (0 player, 1 moderator, 2 administrator), kept in its row and never read from the
 * client; the host's operator (the operator token, [handle]) stands above all three. A moderator mutes, bans and kicks
 * players for at most [MOD_MAX_MS]; permanent ones, address bans and anything done to a moderator are an
 * administrator's; rights are set only by the operator here or a world owner (WorldPreset.staff). Every function checks
 * this itself, whatever let the caller in.
 *
 * Where it is kept: a mute and a ban are the account's own columns (members.muteTime, banTime), so they hold in every
 * world of the account group and across restarts, and end by the clock. Address bans ([ADDRESSES]) and the log ([LOG])
 * are tables beside the accounts (a world without the database keeps them in data/academy/moderation.db). Each world reads
 * the log's new rows every [POLL_MS] and applies the others' to its own players ([follow]): a ban in one world kicks
 * the player from another.
 */
object Moderation {
    const val LOG = "academy_moderation"
    const val ADDRESSES = "academy_address_bans"
    const val POLL_MS = 2000L
    val PERMANENT_MS: Long = TimeUnit.DAYS.toMillis(36500)
    val MOD_MAX_MS: Long = TimeUnit.DAYS.toMillis(7)
    /** Chat: at most [FLOOD_MAX] messages (public, clan, private together) in [FLOOD_MS]; the rest are dropped. */
    const val FLOOD_MAX = 6
    const val FLOOD_MS = 6000L
    /** A report's evidence: the reported player's last [SAID] lines. */
    const val SAID = 15
    /** Reports: one a minute from a player, and one an hour about the same player. */
    const val REPORT_MS = 60_000L
    const val REPORT_SAME_MS = 3_600_000L

    class Refused(message: String) : Exception(message)

    /** Who acts: an account with its rights, the host's operator, or the world itself (alerts). */
    class By(val name: String, val rights: Int) {
        companion object {
            val OPERATOR = By("operator", 4) // above the owners (3)
            val WORLD = By("world", 4)
            fun of(p: Player) = By(key(p.username), p.details.rights.ordinal)
        }
    }

    private fun key(name: String) = name.trim().lowercase().replace(' ', '_')
    private fun now() = GameClock.wallMillis()
    private val store get() = Auth.storageProvider
    private val clock = DateTimeFormatter.ofPattern("d MMM HH:mm").withZone(ZoneOffset.UTC)

    /** "30m", "12h", "7d", "2w" or "perm", in milliseconds. */
    fun duration(text: String): Long {
        if (text.lowercase() in setOf("perm", "permanent")) return PERMANENT_MS
        val m = Regex("(\\d{1,5})([smhdw])").matchEntire(text.lowercase()) ?: throw Refused("How long? 30m, 12h, 7d or perm.")
        val unit = when (m.groupValues[2]) { "s" -> 1000L; "m" -> 60_000L; "h" -> 3_600_000L; "d" -> 86_400_000L; else -> 604_800_000L }
        return (m.groupValues[1].toLong() * unit).coerceIn(1000L, PERMANENT_MS)
    }

    fun span(until: Long): String = if (until - now() > PERMANENT_MS / 2) "permanently" else "until ${clock.format(Instant.ofEpochMilli(until))} UTC"

    // ---- the tables ----

    /** The database beside the accounts ([Startup], or a test's); a world without one keeps its own file. */
    @Volatile var connect: () -> Connection = ::local
        set(value) { field = value; made = false }
    @Volatile private var made = false

    private fun local(): Connection {
        val f = File(ServerConstants.DATA_PATH ?: "data", "academy/moderation.db")
        f.parentFile?.mkdirs()
        return DriverManager.getConnection("jdbc:sqlite:${f.path}")
    }

    private fun <T> db(block: (Connection) -> T): T = connect().use { c ->
        if (!made) {
            core.tools.LegacyNames.renameTables(c, LOG, ADDRESSES)
            val id = if (c.metaData.databaseProductName == "SQLite") "INTEGER PRIMARY KEY AUTOINCREMENT" else "BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY"
            c.createStatement().use {
                it.executeUpdate("CREATE TABLE IF NOT EXISTS $LOG (id $id, at BIGINT NOT NULL, world INT NOT NULL, actor VARCHAR(32) NOT NULL, action VARCHAR(16) NOT NULL, target VARCHAR(64) NOT NULL, until BIGINT NOT NULL, reason VARCHAR(255) NOT NULL)")
                it.executeUpdate("CREATE TABLE IF NOT EXISTS $ADDRESSES (address VARCHAR(64) NOT NULL PRIMARY KEY, until BIGINT NOT NULL, actor VARCHAR(32) NOT NULL, reason VARCHAR(255) NOT NULL)")
            }
            made = true
        }
        block(c)
    }

    private val world get() = GameWorld.settings?.worldId ?: 0

    /** One line of the log: [by] did [action] to [target] (an account or an address), in force until [until] (0: none), because [reason]. */
    fun record(by: By, action: String, target: String, until: Long, reason: String) {
        db { c ->
            c.prepareStatement("INSERT INTO $LOG (at, world, actor, action, target, until, reason) VALUES (?, ?, ?, ?, ?, ?, ?)").use {
                it.setLong(1, now()); it.setInt(2, world); it.setString(3, by.name.take(32)); it.setString(4, action)
                it.setString(5, target.take(64)); it.setLong(6, until); it.setString(7, reason.take(255)); it.executeUpdate()
            }
        }
    }

    /** The log's latest [limit] lines, newest first; with [target], only those about that account or address; with [actions], only those. */
    fun log(limit: Int = 20, target: String? = null, actions: Collection<String>? = null): List<Map<String, Any?>> = db { c ->
        val where = listOfNotNull(target?.let { "target = ?" }, actions?.let { a -> "action IN (${a.joinToString { "?" }})" })
        c.prepareStatement("SELECT id, at, world, actor, action, target, until, reason FROM $LOG" + (if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")) + " ORDER BY id DESC LIMIT ?").use { s ->
            var i = 0
            if (target != null) s.setString(++i, if (isAddress(target)) target.trim() else key(target))
            actions?.forEach { s.setString(++i, it) }
            s.setInt(++i, limit.coerceIn(1, 200))
            s.executeQuery().use { r -> generateSequence { if (r.next()) row(r) else null }.toList() }
        }
    }

    /** Each target's latest line of [action] (the staff portal's owner grants: until 1 granted, 0 taken). */
    fun latest(action: String): Map<String, Map<String, Any?>> = db { c ->
        c.prepareStatement("SELECT id, at, world, actor, action, target, until, reason FROM $LOG WHERE action = ? ORDER BY id").use { s ->
            s.setString(1, action)
            s.executeQuery().use { r -> generateSequence { if (r.next()) row(r) else null }.associateBy { it["target"].toString() } }
        }
    }

    private fun row(r: java.sql.ResultSet) = linkedMapOf<String, Any?>("id" to r.getLong(1), "at" to Instant.ofEpochMilli(r.getLong(2)).toString(), "world" to r.getInt(3),
        "actor" to r.getString(4), "action" to r.getString(5), "target" to r.getString(6), "until" to r.getLong(7), "reason" to r.getString(8))

    /** A log line as a moderator reads it in the chatbox. */
    fun line(e: Map<String, Any?>): String {
        val until = e["until"] as Long
        val span = if (e["action"] in setOf("mute", "ban", "ipban") && until > 0) " " + span(until) else if (e["action"] == "rights") " to $until" else ""
        return "${e["at"].toString().substring(5, 16).replace('T', ' ')} ${e["actor"]}: ${e["action"]} ${e["target"]}$span${e["reason"].toString().let { if (it.isEmpty()) "" else " ($it)" }}"
    }

    // ---- the actions ----

    private class Target(val key: String, val info: UserAccountInfo, val online: Player?)

    /** The account [name] for [by] to act on; [lift] (ending a mute or ban) is allowed whatever the account's rank. */
    private fun target(by: By, name: String, lift: Boolean = false): Target {
        if (by.rights < 1) throw Refused("Only staff can do that.")
        val k = key(name)
        val online = Repository.getPlayerByName(k)
        if (online?.isArtificial == true) throw Refused("$k is a bot.")
        if (online == null && (k.isEmpty() || !store.checkUsernameTaken(k))) throw Refused("There is no account \"$k\".")
        val info = online?.details?.accountInfo ?: store.getAccountInfo(k)
        // an owner (the config's or the staff portal's) ranks above an administrator whatever its rights
        if (!lift && (if (WorldPreset.ownerName(k)) 3 else info.rights) >= by.rights) throw Refused("$k is staff: only a higher rank can do that.")
        return Target(k, info, online)
    }

    private fun capped(by: By, ms: Long): Long {
        if (by.rights < 2 && ms > MOD_MAX_MS) throw Refused("A moderator's mute or ban lasts at most 7 days; a longer one is an administrator's.")
        return now() + ms
    }

    private fun why(reason: String) = if (reason.isBlank()) "" else ": ${reason.trim()}"

    fun mute(by: By, name: String, ms: Long, reason: String): String {
        val t = target(by, name)
        val until = capped(by, ms)
        t.info.muteEndTime = until
        store.update(t.info)
        t.online?.sendMessage("You have been muted ${span(until)}${why(reason)}.")
        record(by, "mute", t.key, until, reason.trim())
        return "${t.key} is muted ${span(until)}."
    }

    fun unmute(by: By, name: String, reason: String = ""): String {
        val t = target(by, name, lift = true)
        t.info.muteEndTime = 0
        store.update(t.info)
        t.online?.sendMessage("Your mute has been lifted.")
        record(by, "unmute", t.key, 0, reason.trim())
        return "${t.key} is no longer muted."
    }

    fun ban(by: By, name: String, ms: Long, reason: String): String {
        val t = target(by, name)
        val until = capped(by, ms)
        t.info.banEndTime = until
        store.update(t.info)
        t.online?.let { drop(it) }
        record(by, "ban", t.key, until, reason.trim())
        return "${t.key} is banned ${span(until)}."
    }

    /** [name]'s ban now, as {reason, until} (until 0: permanent), its reason the log's latest ban of it; null when not banned. */
    fun banOf(name: String): Map<String, Any?>? {
        val k = key(name)
        val until = (try { store.getAccountInfo(k).banEndTime } catch (e: Exception) { 0L }).takeIf { it > now() } ?: return null
        val reason = try { log(1, k, listOf("ban")).firstOrNull()?.get("reason")?.toString().orEmpty() } catch (e: Exception) { "" }
        return mapOf("reason" to reason, "until" to if (until - now() > PERMANENT_MS / 2) 0L else until)
    }

    /** [address]'s ban now, as {reason, until, address: true} (until 0: permanent); null when it is not banned. */
    fun addressBanOf(address: String?): Map<String, Any?>? {
        if (address.isNullOrEmpty() || shared(address)) return null
        return try {
            db { c -> c.prepareStatement("SELECT until, reason FROM $ADDRESSES WHERE address = ?").use { s -> s.setString(1, address); s.executeQuery().use { r ->
                if (r.next() && r.getLong(1) > now()) mapOf("reason" to r.getString(2), "until" to r.getLong(1).let { if (it - now() > PERMANENT_MS / 2) 0L else it }, "address" to true) else null
            } } }
        } catch (e: Exception) { null }
    }

    /** The words a login refused by a ban gets (an AI's login): [name]'s ban, or [address]'s, with its reason and when it ends. */
    fun banLine(name: String, address: String? = null): String {
        val ban = banOf(name) ?: addressBanOf(address) ?: return "this account is disabled"
        val until = (ban["until"] as Long).takeIf { it > 0 }?.let { "until ${clock.format(Instant.ofEpochMilli(it))} UTC" } ?: "permanently"
        return "${if (ban["address"] == true) "your address" else "this account"} is banned $until${why(ban["reason"].toString())}"
    }

    fun unban(by: By, name: String, reason: String = ""): String {
        val t = target(by, name, lift = true)
        t.info.banEndTime = 0
        store.update(t.info)
        record(by, "unban", t.key, 0, reason.trim())
        return "${t.key} is no longer banned."
    }

    fun kick(by: By, name: String, reason: String = ""): String {
        val t = target(by, name)
        val p = t.online ?: throw Refused("${t.key} is not in this world.")
        drop(p)
        record(by, "kick", t.key, 0, reason.trim())
        return "${t.key} has been kicked."
    }

    /** Closes [name]'s session in every world of the account group: here now, in the others as they read the log (a new password). */
    fun signOut(name: String, reason: String) {
        val k = key(name)
        Agents.onGame { Repository.getPlayerByName(k)?.let(::drop) }
        try { record(By.WORLD, "kick", k, 0, reason) } catch (e: Exception) { log(Moderation::class.java, Log.ERR, "sign out $k: ${e.message}") }
    }

    /** The player's connection is closed at once; the character leaves the world as on any lost connection (not mid-fight). */
    private fun drop(p: Player) {
        p.packetDispatch.sendLogout()
        p.details.session?.disconnect("the world closed it: signed out by staff or a new password")
    }

    /** An account's rights (0 player, 1 moderator, 2 administrator), at once if it is online: the operator's alone. */
    fun rights(by: By, name: String, rights: Int, reason: String = ""): String {
        if (by.rights < 3) throw Refused("Rights are set by the world's owner or the host's operator.")
        if (rights !in 0..2) throw Refused("rights: 0 player, 1 moderator, 2 administrator")
        val t = target(by, name)
        t.online?.details?.rights = Rights.forId(rights)
        t.info.rights = rights
        store.update(t.info)
        record(by, "rights", t.key, rights.toLong(), reason.trim())
        return "${t.key} is now ${listOf("a player", "a moderator", "an administrator")[rights]}."
    }

    // ---- addresses ----

    fun isAddress(text: String) = text.contains('.') || text.contains(':')

    /** An address many people come from or none do: this machine's, a private network's (a proxy, the agents), or not an address. */
    internal fun shared(address: String): Boolean {
        val bare = address.removeSurrounding("[", "]") // an IPv6 address as a session spells it
        if (!Regex("[0-9a-fA-F:.]{2,45}").matches(bare)) return true
        val a = try { InetAddress.getByName(bare) } catch (e: Exception) { return true }
        return a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress || a.isAnyLocalAddress || (a.address.size == 16 && (a.address[0].toInt() and 0xfe) == 0xfc)
    }

    /** Bans an address, or the one an account last played from: no login and no new account from it, and its players are kicked. */
    fun banAddress(by: By, target: String, ms: Long, reason: String): String {
        if (by.rights < 2) throw Refused("An address ban is an administrator's.")
        val address = if (isAddress(target)) target.trim() else target(by, target).let { t -> (t.online?.details?.ipAddress ?: t.info.lastUsedIp).ifEmpty { throw Refused("${t.key} has not logged in from an address yet.") } }
        if (shared(address)) throw Refused("$address is this machine's or a private network's address: banning it would lock out everyone behind it.")
        val until = now() + ms
        db { c ->
            c.prepareStatement("DELETE FROM $ADDRESSES WHERE address = ?").use { it.setString(1, address); it.executeUpdate() }
            c.prepareStatement("INSERT INTO $ADDRESSES (address, until, actor, reason) VALUES (?, ?, ?, ?)").use {
                it.setString(1, address); it.setLong(2, until); it.setString(3, by.name.take(32)); it.setString(4, reason.trim().take(255)); it.executeUpdate()
            }
        }
        val dropped = dropAddress(address)
        record(by, "ipban", address, until, reason.trim())
        return "$address is banned ${span(until)}" + (if (dropped.isEmpty()) "." else "; kicked ${dropped.joinToString()}.")
    }

    private fun dropAddress(address: String): List<String> =
        Repository.players.filterNotNull().filter { !it.isArtificial && it.details.rights == Rights.REGULAR_PLAYER && it.details.ipAddress == address }.onEach { drop(it) }.map { key(it.username) }

    fun unbanAddress(by: By, address: String, reason: String = ""): String {
        if (by.rights < 2) throw Refused("An address ban is an administrator's.")
        val had = db { c -> c.prepareStatement("DELETE FROM $ADDRESSES WHERE address = ?").use { it.setString(1, address.trim()); it.executeUpdate() } }
        if (had == 0) throw Refused("${address.trim()} is not banned.")
        record(by, "unipban", address.trim(), 0, reason.trim())
        return "${address.trim()} is no longer banned."
    }

    @JvmStatic fun addressBanned(address: String): Boolean {
        if (shared(address)) return false
        return try {
            db { c -> c.prepareStatement("SELECT until FROM $ADDRESSES WHERE address = ?").use { s -> s.setString(1, address); s.executeQuery().use { r -> r.next() && r.getLong(1) > now() } } }
        } catch (e: Exception) {
            log(Moderation::class.java, Log.ERR, "address bans: ${e.message}")
            false
        }
    }

    private val alerted = HashMap<String, Long>()

    /**
     * A login that has passed its password (Login.proceedWith): true when its address is banned (staff excepted), which
     * the login answers as a disabled account. A login from the address a banned account last played from goes in the
     * log as an alert and to the staff online, once an hour for each account.
     */
    @JvmStatic fun refusesLogin(details: PlayerDetails): Boolean = refusesLogin(details, details.ipAddress)

    /** The same for a character that is in the world already and is come back to, or handed over, from [address] (Handover). */
    fun refusesLogin(details: PlayerDetails, address: String?): Boolean {
        if (address == null) return false
        if (shared(address)) return false
        if (details.rights == Rights.REGULAR_PLAYER && addressBanned(address)) return true
        try {
            val name = key(details.username)
            val banned = store.getUsernamesWithIP(address).map { key(it) }.filter { it != name }.take(20).filter { store.getAccountInfo(it).banEndTime > now() }
            val due = synchronized(alerted) { (alerted[name] ?: 0) < now() - 3_600_000L && banned.isNotEmpty().also { if (it) alerted[name] = now() } }
            if (due) {
                val text = "logged in from the address of banned ${banned.joinToString()}"
                record(By.WORLD, "alert", name, 0, text)
                Agents.onGame { staffNotice("[Alert] $name $text. ::alts $name") }
            }
        } catch (e: Exception) {
            log(Moderation::class.java, Log.ERR, "login alert: ${e.message}")
        }
        return false
    }

    /** The accounts that last played from [name]'s address, each with what holds it ("banned", "muted"); the address itself for an administrator. */
    fun alts(by: By, name: String): Map<String, Any?> {
        val t = target(by, name, lift = true)
        val address = t.online?.details?.ipAddress ?: t.info.lastUsedIp
        val names = if (address.isEmpty() || shared(address)) emptyList() else store.getUsernamesWithIP(address).map { key(it) }.filter { it != t.key }.take(50)
        val out = names.map { n -> store.getAccountInfo(n).let { i -> n + (if (i.banEndTime > now()) " (banned)" else if (i.muteEndTime > now()) " (muted)" else "") } }
        return linkedMapOf("account" to t.key, "address" to (if (by.rights >= 2) address else null), "addressBanned" to (address.isNotEmpty() && addressBanned(address)), "others" to out)
    }

    /** A message to every moderator and administrator in this world (game thread). */
    @JvmStatic fun staffNotice(text: String) {
        for (p in Repository.players.filterNotNull()) if (!p.isArtificial && p.details.rights != Rights.REGULAR_PLAYER) p.sendMessage("<col=7f0000>$text</col>")
    }

    // ---- chat: mutes, the flood limit, the filter, what was said ----

    private class Said(val at: Long, val to: String?, val text: String)
    private val sent = HashMap<String, ArrayDeque<Long>>()
    private val said = object : LinkedHashMap<String, ArrayDeque<Said>>(1024, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArrayDeque<Said>>?) = size > 20_000
    }

    /**
     * Why [p] may not send a line to other players now (muted, or over the flood limit), else null, the line counted
     * against the limit. Chat and anything else a player sends to others (a Group Finder invite) go through it.
     */
    @JvmStatic fun refuses(p: Player): String? {
        if (p.isArtificial) return null
        if (p.details.isMuted) return "You are muted ${span(p.details.muteTime)} and can't chat."
        val t = now()
        val recent = sent.getOrPut(key(p.username)) { ArrayDeque() }
        while (recent.isNotEmpty() && (recent.first() <= t - FLOOD_MS || recent.first() > t)) recent.removeFirst()
        if (recent.size >= FLOOD_MAX) return "You are sending messages too quickly. Please slow down."
        recent.addLast(t)
        return null
    }

    /**
     * Every chat message a player sends (PacketProcessor: public, clan and global chat; with [to], a private message):
     * null when it is not delivered (the player is muted, or over the flood limit, and is told so), else the text to
     * deliver, filtered ([ChatFilter]). What was typed is kept as the player's last lines for a report about them.
     */
    @JvmStatic @JvmOverloads fun chat(p: Player, text: String, to: String? = null): String? {
        if (p.isArtificial) return text
        refuses(p)?.let { p.sendMessage(it); return null }
        val name = key(p.username)
        val t = now()
        synchronized(said) { said.getOrPut(name) { ArrayDeque() }.let { q -> q.addLast(Said(t, to?.let { key(it) }, text)); while (q.size > SAID) q.removeFirst() } }
        return ChatFilter.censor(text)
    }

    /** What [target] last typed, oldest first, as a report's evidence: chat anyone could see and private messages to [reporter] only. */
    @JvmStatic fun evidence(target: String, reporter: String): List<String> {
        val who = key(reporter)
        val lines = synchronized(said) { said[key(target)]?.toList() }.orEmpty().filter { it.to == null || it.to == who }
        return lines.map { "${Instant.ofEpochMilli(it.at).toString().substring(11, 19)} ${if (it.to != null) "(private) " else ""}${it.text}" }
    }

    private val reported = HashMap<String, Long>()

    /** Why [reporter] can't report [target] just now ([REPORT_MS], [REPORT_SAME_MS]), or null: then the report counts as made. */
    @JvmStatic fun reportWait(reporter: String, target: String): String? {
        val t = now()
        val one = key(reporter)
        val pair = "$one>${key(target)}"
        if (reported.size > 50_000) reported.values.removeIf { it < t - REPORT_SAME_MS }
        if ((reported[one] ?: 0) > t - REPORT_MS) return "You can send one report a minute. Please wait before sending another."
        if ((reported[pair] ?: 0) > t - REPORT_SAME_MS) return "You have already reported that player. A moderator will look at it."
        reported[one] = t
        reported[pair] = t
        return null
    }

    /** The Report Abuse window's "mute" tick: it mutes only when the reporter is staff, whatever the client sent. */
    @JvmStatic fun reportMute(reporter: Player, target: String, rule: String): Boolean {
        if (reporter.details.rights == Rights.REGULAR_PLAYER) return false
        return try { reporter.sendMessage(mute(By.of(reporter), target, TimeUnit.HOURS.toMillis(48), "Report Abuse: $rule")); true }
        catch (e: Refused) { reporter.sendMessage(e.message ?: "Refused."); false }
    }

    /** A report as a moderator reads it in the chatbox ([Reports.latest]'s entry). */
    fun reportLine(n: Int, e: Map<*, *>): String =
        "#$n ${e["time"].toString().substring(5, 16).replace('T', ' ')} ${e["reporter"]} reported ${e["target"]}: ${e["rule"]} (${(e["chat"] as? List<*>)?.size ?: 0} lines)${if (e["muted"] == true) " [muted]" else ""}"

    // ---- between worlds ----

    /** Another world's log line, applied to this world's players (game thread). */
    internal fun apply(action: String, target: String, until: Long) {
        if (action == "ipban") { dropAddress(target); return }
        val p = Repository.getPlayerByName(target) ?: return
        when (action) {
            "mute", "unmute" -> p.details.accountInfo.muteEndTime = until
            "ban", "kick" -> drop(p)
            "rights" -> p.details.rights = Rights.forId(until.toInt())
        }
    }

    /** Reads the other worlds' new log lines every [POLL_MS] and applies them here, on its own thread. */
    private fun follow() {
        Thread({
            var last = -1L
            while (true) {
                try {
                    if (last < 0) last = db { c -> c.createStatement().use { s -> s.executeQuery("SELECT COALESCE(MAX(id), 0) FROM $LOG").use { r -> r.next(); r.getLong(1) } } }
                    val rows = db { c ->
                        c.prepareStatement("SELECT id, world, action, target, until FROM $LOG WHERE id > ? ORDER BY id").use { s ->
                            s.setLong(1, last)
                            s.executeQuery().use { r -> generateSequence { if (r.next()) listOf(r.getLong(1), r.getInt(2), r.getString(3), r.getString(4), r.getLong(5)) else null }.toList() }
                        }
                    }
                    for (r in rows) {
                        last = r[0] as Long
                        if (r[1] != world) Agents.onGame { apply(r[2] as String, r[3] as String, r[4] as Long) }
                    }
                } catch (e: Exception) {
                    log(Moderation::class.java, Log.ERR, "moderation log: ${e.message}")
                }
                Thread.sleep(POLL_MS)
            }
        }, "Moderation").apply { isDaemon = true }.start()
    }

    /**
     * At world start, with the SQL account store: the tables live beside the accounts and the other worlds' actions are
     * followed. And the default clan's holder account (upstream makes it an administrator named after the world, its
     * password the config's secret_key, which every 2009scape server ships with) stops being a way in: where that is
     * still its password it becomes a player with a random one.
     */
    @core.api.LiveStartup // academy: the database
    class Startup : StartupListener, LogoutListener {
        override fun startup() {
            val sql = Auth.storageProvider as? SQLStorageProvider ?: return
            connect = sql::getConnection
            follow()
            try { closeClanHolder() } catch (e: Exception) { log(Moderation::class.java, Log.ERR, "default clan account: ${e.message}") }
        }

        override fun logout(player: Player) { sent.remove(key(player.username)) }
    }

    internal fun closeClanHolder(): Boolean {
        val name = ServerConstants.SERVER_NAME.lowercase()
        if (name.isEmpty() || !store.checkUsernameTaken(name)) return false
        val info = store.getAccountInfo(name)
        if (info.password.isEmpty() || !SystemManager.getEncryption().checkPassword(ServerConstants.MS_SECRET_KEY, info.password)) return false
        info.rights = 0
        info.password = SystemManager.getEncryption().hashPassword(randomPassword())
        store.update(info)
        record(By.WORLD, "rights", name, 0, "the default clan's account: no rights, no known password")
        return true
    }

    @JvmStatic fun randomPassword(): String = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    // ---- the operator's route ----

    /** The operator's actions (`just mod <action> ...` on the host, [handle]): each with its arguments and what it does.
     *  The staff portal's Controls page lists these, and [operate] takes no action that is not here. */
    val OPERATOR = linkedMapOf(
        "mute" to ("<name> <time> [reason]" to "Mutes the account in every world of its group: no public, clan or private chat. Time: 30m, 12h, 7d, perm."),
        "unmute" to ("<name> [reason]" to "Lifts the account's mute."),
        "ban" to ("<name> <time> [reason]" to "Bans the account and kicks it from every world of its group."),
        "unban" to ("<name> [reason]" to "Lifts the account's ban."),
        "kick" to ("<name> [reason]" to "Disconnects the player from this world."),
        "ipban" to ("<name or address> <time> [reason]" to "Bans an address (a player's last one): no login and no new account from it."),
        "unipban" to ("<address> [reason]" to "Lifts an address ban."),
        "rights" to ("<name> player|moderator|administrator" to "Sets the account's rights, at once if it is online."),
        "role" to ("<name> player|moderator|administrator|owner" to "Sets the account's role, owner too: how the staff portal's first owner is made."),
        "twofactor" to ("<name> [reason]" to "Turns an account's two-factor off (a lost device): its password alone signs it in, until it turns it on again."),
        "twofactor_staff" to ("[on|off] [reason]" to "Whether every staff account must have two-factor on (off at first); alone, says how it stands and what it does."),
        "staff" to ("" to "The owners and every account with moderator or administrator rights."),
        "log" to ("[name]" to "The moderation log's latest lines; with a name, those about it."),
        "reports" to ("" to "The latest Report Abuse reports with what each reported player last said."),
        "alts" to ("<name>" to "The other accounts that last played from the account's address."))

    /** One operator action, {action, target, duration, reason, rights, role}: its message, or the list asked for (game thread). */
    internal fun operate(b: Map<*, *>): Any? {
        val target = b["target"]?.toString().orEmpty()
        val reason = b["reason"]?.toString().orEmpty()
        val by = By.OPERATOR
        val ms = { duration(b["duration"]?.toString() ?: throw Refused("How long? 30m, 12h, 7d or perm.")) }
        return when (b["action"].takeIf { it in OPERATOR }) {
            "mute" -> mute(by, target, ms(), reason)
            "unmute" -> unmute(by, target, reason)
            "ban" -> ban(by, target, ms(), reason)
            "unban" -> unban(by, target, reason)
            "kick" -> kick(by, target, reason)
            "ipban" -> banAddress(by, target, ms(), reason)
            "unipban" -> unbanAddress(by, target, reason)
            "rights" -> rights(by, target, (b["rights"] as? Number)?.toInt() ?: -1)
            "role" -> Staff.setRole(by, key(target), Staff.ROLES.indexOf(b["role"]?.toString() ?: ""), reason) // owner too: the portal's first owner beside the config's
            "twofactor" -> key(target).let { k ->
                if (!TwoFactor.reset(k)) throw Refused("$k has no two-factor to reset.")
                record(by, "twofactor", k, 0, reason.trim().ifEmpty { "reset" })
                "$k's two-factor is off and its passkeys are removed: its password signs it in, and it turns two-factor on again at the Account page."
            }
            "twofactor_staff" -> Staff.require(by, target.trim().lowercase(), reason)
            "staff" -> mapOf("owners" to WorldPreset.owners, "staff" to WorldPreset.staffList())
            "log" -> mapOf("log" to log((b["limit"] as? Number)?.toInt() ?: 20, target.ifEmpty { null }))
            "reports" -> mapOf("reports" to Reports.latest())
            "alts" -> alts(by, target)
            else -> throw Refused("actions: ${OPERATOR.keys.joinToString()}")
        }
    }

    /**
     * POST /api/moderation (the operator token; `just mod` on the host): {action, target, duration, reason, rights}, an
     * action of [OPERATOR]. Answers {ok, message} or the list asked for; a refusal is 400 {error}.
     */
    fun handle(ex: HttpExchange) {
        if (ex.requestMethod != "POST") return Http.json(ex, mapOf("error" to "POST {action, target, duration, reason}"), 405)
        val b = Http.body(ex)
        try {
            val out: Any? = Agents.onGame<Any?> { operate(b) }.get(10, TimeUnit.SECONDS)
            Http.json(ex, if (out is String) mapOf("ok" to true, "message" to out) else out)
        } catch (e: Exception) {
            val cause = generateSequence<Throwable>(e) { it.cause }.firstOrNull { it is Refused } ?: throw e
            Http.json(ex, mapOf("error" to cause.message), 400)
        }
    }
}
