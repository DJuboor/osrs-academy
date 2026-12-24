package platform.live

import core.ServerConstants
import core.api.StartupListener
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.node.entity.player.info.PlayerMonitor
import core.tools.Log
import org.json.simple.JSONValue
import platform.accounts.Characters
import platform.accounts.LoginGuard
import platform.integrations.sqlite.SQLiteProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.sql.Connection
import java.time.Instant
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * academy: every new account and character told to the staff in a Discord channel, where `new_account_posts` is on under
 * [world] (off, the default: nothing is recorded, no file is made and nothing is sent).
 *
 * A post says who was made and how, how many accounts and characters come from the same address and how many of them were
 * made in the last hour and [RECENT_H] hours, and which others those are; its colour is how suspicious that looks ([Level])
 * and its picture whether it is an account or a character. An account and its character of the same name are two posts,
 * and one name in every count.
 * It never says the address itself. It names a player's other accounts, so the channel is one for staff alone.
 *
 * What counts as from one address ([LoginGuard.net]: an IPv6 /64 is one): the names made from it as kept here
 * (data/logs/newaccounts.db, for `player_log_days` days), those that signed in from it (the player log, as long) and those
 * that last played from it (the account store). An address many share or that tells no home ([Moderation.shared]: this
 * machine's, a private network's) is not judged. Nothing here acts on a player.
 *
 * Made by a person's own act only: the client's create window (AccountRegister), the website (Signup) and an account's
 * new character (Characters.create); not the agent layer's first-use accounts nor the world's own.
 *
 * The channel's webhook address is a secret: the one line of data/academy/new-accounts.webhook, read at each post, never
 * logged. Looking up and posting are done on one thread of its own, so a slow Discord holds up no login and no tick;
 * what it could not take is tried again each [RETRY_S] seconds, after a restart too, for [KEEP_H] hours.
 * `new_account_site` under [world] is the website whose /icon/ pictures the posts show (none: no pictures).
 */
object NewAccounts {
    const val RECENT_H = 48
    const val KEEP_H = 24
    private const val RETRY_S = 60L
    private const val HOUR = 3_600_000L
    private const val PER_MESSAGE = 10 // Discord's own limit of embeds in a message
    private const val NAMED = 12 // others named in a post at most
    /** How a character is made: what tells its row from an account's, whose own character has the same name. */
    const val CHARACTER = "for an account"

    private fun text(key: String): String = try { ServerConfigParser.tomlData?.getString("world.$key") ?: "" } catch (_: Exception) { "" }

    @Volatile var on: () -> Boolean = { try { ServerConfigParser.tomlData?.getBoolean("world.new_account_posts") == true } catch (_: Exception) { false } }
    @Volatile var site: () -> String = { text("new_account_site").trimEnd('/').takeIf { it.startsWith("https://") } ?: "" }
    @Volatile var hook: () -> String = { File(ServerConstants.DATA_PATH ?: "data", "academy/new-accounts.webhook").takeIf { it.isFile }?.readText()?.trim() ?: "" }
    @Volatile var path: () -> String = { (ServerConstants.LOGS_PATH ?: "data/logs/") + "newaccounts.db" }
        set(value) { field = value; provider = null }
    /** Sends a message to the webhook: Discord's answer, 0 when it was not reached (a test's own). */
    @Volatile var send: (String, String) -> Int = ::post
    /** Every name that signed in, with its address (a test's own). */
    @Volatile var signIns: () -> List<PlayerMonitor.SignIn> = PlayerMonitor::signIns

    // ---- how suspicious ----

    /** How an address looks, with the colour and the game's small icon a post of it wears. */
    enum class Level(val mark: String, val says: String, val colour: Int, val icon: String) {
        UNKNOWN("⚪", "Not judged", 0x95A5A6, "emotes"),
        NORMAL("🟢", "Looks normal", 0x2ECC71, "friends"),
        WATCH("🟡", "Keep an eye on", 0xF1C40F, "item/5733"),
        SUSPICIOUS("🟠", "Suspicious", 0xE67E22, "ignore"),
        ALARMING("🔴", "Very suspicious", 0xE74C3C, "item/964")
    }

    /** A name of an address: the account it belongs to, when it was made, and whether it is banned now. */
    class Known(val name: String, val account: String, val made: Long, val banned: Boolean)

    /** What is known of an address at [now]: its [names], the new one among them. [judged] false: an address that tells no home. */
    class Evidence(val names: List<Known>, val now: Long, val judged: Boolean = true, val addressBanned: Boolean = false) {
        val accounts = names.map { it.account }.distinct().size
        val recent = names.count { it.made > now - RECENT_H * HOUR }
        val hour = names.count { it.made > now - HOUR }
        val banned = names.filter { it.banned }

        /** Each thing that raises the level, with the level it asks for, the strongest first. */
        val reasons: List<Pair<Level, String>> = if (!judged) emptyList() else listOfNotNull(
            (Level.ALARMING to "This address is banned").takeIf { addressBanned },
            (Level.ALARMING to "${count(banned.size, "banned player")} from this address").takeIf { banned.isNotEmpty() },
            step(recent, 3, 5, 8)?.let { it to "$recent made in $RECENT_H hours" },
            step(accounts, 4, 6, 10)?.let { it to "$accounts separate accounts from this address" },
            (Level.SUSPICIOUS to "$hour made within an hour").takeIf { hour >= 3 }).sortedByDescending { it.first }

        val level: Level = if (!judged) Level.UNKNOWN else reasons.firstOrNull()?.first ?: Level.NORMAL

        private fun step(n: Int, watch: Int, suspicious: Int, alarming: Int) = when {
            n >= alarming -> Level.ALARMING; n >= suspicious -> Level.SUSPICIOUS; n >= watch -> Level.WATCH; else -> null
        }
    }

    private fun net(address: String) = LoginGuard.net(address.trim())

    /** Whether [address], as [net] writes it, tells one home from another. */
    private fun home(address: String) = !Moderation.shared(address.substringBefore('/'))

    /** What is known of [address] when [row]'s name was made. */
    private fun evidence(row: Row): Evidence {
        val self = Known(row.name, row.account, row.time, false)
        if (!home(row.address)) return Evidence(listOf(self), row.time, judged = false)
        val store = GameWorld.authenticator.storageProvider
        val made = db { c -> c.rows("SELECT * FROM made WHERE address = ? AND time <= ?", row.address, row.time) }.associate { it.name to it.time }
        val others = (made.keys + signIns().filter { net(it.address) == row.address }.map { it.player } + store.getUsernamesWithIP(row.address).map(Characters::key)).toSet() - row.name
        val there = if (others.isEmpty()) emptySet() else store.takenOf(others) // a renamed or deleted name is no other account
        val known = there.mapNotNull { n ->
            val info = store.getAccountInfo(n)
            val at = made[n] ?: info.joinDate.time
            if (at > row.time) null else Known(n, Characters.owner(n), at, info.banEndTime > System.currentTimeMillis())
        }
        return Evidence(known + self, row.time, addressBanned = Moderation.addressBanned(row.address))
    }

    // ---- the post ----

    /** A name as the game shows it (iron_bob: Iron Bob); names hold only letters, digits and underscores. */
    private fun shown(name: String) = name.split('_').filter { it.isNotEmpty() }.joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
    private fun count(n: Int, one: String) = "$n $one${if (n == 1) "" else "s"}"

    /** [row]'s post; [accounts] and [characters]: how many were made in the whole world in the last [RECENT_H] hours. */
    fun embed(row: Row, e: Evidence, accounts: Int, characters: Int, site: String): Map<String, Any?> {
        val level = e.level
        val about = if (!row.character) "A new account, made ${row.via}." else if (row.account == row.name) "The account's own character, with the same name."
            else "A new character on **${shown(row.account)}**'s account."
        val fields = ArrayList<Map<String, Any?>>()
        fun field(name: String, value: String, inline: Boolean = true) { fields += linkedMapOf("name" to name, "value" to value.take(1024), "inline" to inline) }
        field("Suspicion", "${level.mark} ${level.says}")
        if (e.judged) {
            field("From this address", "${count(e.accounts, "account")}, ${count(e.names.size, "character")}")
            field("Last $RECENT_H hours", "${e.recent} made" + if (e.hour > 1) " (${e.hour} in the last hour)" else "")
            if (e.reasons.isNotEmpty()) field("Why", e.reasons.joinToString("\n") { "• ${it.second}" }, false)
            val others = e.names.filter { it.name != row.name }.sortedWith(compareByDescending<Known> { it.banned }.thenByDescending { it.made })
            if (others.isNotEmpty()) field("Also from this address", others.take(NAMED).joinToString(", ") { shown(it.name) + if (it.banned) " (banned)" else "" } +
                if (others.size > NAMED) " and ${others.size - NAMED} more" else "", false)
        } else field("Address", "A local or unknown one, so not compared")
        val picture = if (site.isEmpty()) emptyMap() else mapOf("thumbnail" to mapOf("url" to "$site/icon/${if (row.character) "equipment" else "logout"}.png"))
        return linkedMapOf<String, Any?>("title" to "${if (row.character) "⚔️ New character" else "🚪 New account"}: ${shown(row.name)}", "description" to about, "color" to level.colour,
            "fields" to fields, "timestamp" to Instant.ofEpochMilli(row.time).toString(),
            "footer" to (mapOf("text" to "${count(accounts, "account")}, ${count(characters, "character")} made on ${GameWorld.settings?.name ?: ServerConstants.SERVER_NAME} in $RECENT_H hours") +
                if (site.isEmpty()) emptyMap() else mapOf("icon_url" to "$site/icon/${level.icon}.png"))) + picture
    }

    private val DISCORD = setOf("discord.com", "discordapp.com", "ptb.discord.com", "canary.discord.com")
    /** Whether [address] is one of Discord's own webhooks: nothing is sent anywhere else. */
    fun isDiscord(address: String): Boolean = try {
        URI(address).let { it.scheme == "https" && it.host in DISCORD && it.userInfo == null && it.port == -1 && it.path.startsWith("/api/webhooks/") }
    } catch (_: Exception) { false }

    private fun post(address: String, message: String): Int = try {
        val c = URI(address).toURL().openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.instanceFollowRedirects = false
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("User-Agent", "rs-new-accounts")
        c.outputStream.use { it.write(message.toByteArray()) }
        c.responseCode.also { c.disconnect() }
    } catch (_: Exception) { 0 } // the exception's words may hold the address

    // ---- what is kept ----

    /** One made name: [account] is the one it belongs to (its own when it is an account), [via] how it was made. */
    class Row(val id: Long, val time: Long, val name: String, val account: String, val address: String, val via: String) { val character get() = via == CHARACTER }

    @Volatile private var provider: SQLiteProvider? = null
    @Synchronized private fun open(): SQLiteProvider = provider ?: SQLiteProvider(path(), hashMapOf(
        "made" to "CREATE TABLE made(id INTEGER PRIMARY KEY AUTOINCREMENT, time INTEGER, name TEXT, account TEXT, address TEXT, via TEXT, sent INTEGER)")).also { it.initTables(); provider = it }

    private fun <T> db(block: (Connection) -> T): T {
        var out: T? = null
        open().run { c -> out = block(c) }
        @Suppress("UNCHECKED_CAST") return out as T
    }
    private fun Connection.put(sql: String, vararg v: Any?): Int = prepareStatement(sql).use { s -> v.forEachIndexed { i, x -> s.setObject(i + 1, x) }; s.executeUpdate() }
    private fun Connection.rows(sql: String, vararg v: Any?): List<Row> = prepareStatement(sql).use { s ->
        v.forEachIndexed { i, x -> s.setObject(i + 1, x) }
        s.executeQuery().use { r -> generateSequence { if (r.next()) Row(r.getLong("id"), r.getLong("time"), r.getString("name"), r.getString("account"), r.getString("address"), r.getString("via")) else null }.toList() }
    }

    // ---- the thread it works on ----

    private val worker = ScheduledThreadPoolExecutor(1) { r -> Thread(r, "academy-new-accounts").apply { isDaemon = true } }
    private var again = false // a retry waits (the worker's own)
    private var saidAt = 0L

    private fun work(block: () -> Unit) = worker.execute { try { block() } catch (e: Exception) { say("${e.javaClass.simpleName}: ${e.message}"); later() } }
    /** Everything handed to the thread so far is done (the tests). */
    internal fun settle() { worker.submit {}.get(30, TimeUnit.SECONDS) }
    private fun say(what: String) {
        val now = System.currentTimeMillis()
        if (now - saidAt > HOUR) { saidAt = now; core.api.log(NewAccounts::class.java, Log.WARN, "new accounts: $what") }
    }

    /**
     * [name] was just made from [address]: an account of its own, or a character of [account]'s. Never throws and never
     * waits: the caller is a login check or a page's answer.
     */
    @JvmStatic @JvmOverloads fun made(name: String, address: String?, via: String, account: String = name, now: Long = System.currentTimeMillis()) {
        try {
            if (!on()) return
            work {
                db { c -> c.put("INSERT INTO made(time, name, account, address, via, sent) VALUES (?, ?, ?, ?, ?, 0)", now, Characters.key(name), Characters.key(account), net(address ?: ""), via) }
                flush()
            }
        } catch (_: Exception) {}
    }

    /** Posts what waits, oldest first; the worker's own. */
    private fun flush(now: Long = System.currentTimeMillis()) {
        db { c -> c.put("UPDATE made SET sent = 1 WHERE sent = 0 AND time < ?", now - KEEP_H * HOUR) } // too old to be news
        while (true) {
            val batch = db { c -> c.rows("SELECT * FROM made WHERE sent = 0 ORDER BY id LIMIT $PER_MESSAGE") }
            if (batch.isEmpty()) return
            val address = hook()
            if (!isDiscord(address)) { say("no Discord webhook in data/academy/new-accounts.webhook: ${batch.size} or more wait"); return later() }
            val embeds = batch.map { r ->
                val everyone = db { c -> c.rows("SELECT * FROM made WHERE time > ? AND time <= ?", r.time - RECENT_H * HOUR, r.time) }.groupBy { it.character }.mapValues { (_, l) -> l.distinctBy { it.name }.size }
                embed(r, evidence(r), everyone[false] ?: 0, everyone[true] ?: 0, site())
            }
            val status = send(address, JSONValue.toJSONString(mapOf("embeds" to embeds, "allowed_mentions" to mapOf("parse" to emptyList<String>()))))
            if (status == 400) say("Discord refused a post (400): passed over") // it would refuse it for ever
            else if (status !in 200..299) { say("Discord did not take a post ($status): tried again"); return later() }
            db { c -> for (r in batch) c.put("UPDATE made SET sent = 1 WHERE id = ?", r.id) }
        }
    }

    private fun later() {
        if (again) return
        again = true
        worker.schedule({ again = false; work { flush() } }, RETRY_S, TimeUnit.SECONDS)
    }

    /** Rows older than [days] go (Retention, daily; 0 keeps them). Returns how many. */
    fun prune(days: Int, now: Long = System.currentTimeMillis()): Int =
        if (days <= 0 || !File(path()).isFile) 0 else db { c -> c.put("DELETE FROM made WHERE time < ?", now - days * 24 * HOUR) }

    /** A deleted name's rows go (Erasure). */
    fun forget(name: String) {
        if (File(path()).isFile) db { c -> c.put("DELETE FROM made WHERE name = ?", Characters.key(name)) }
    }

    /** What a stop left unposted goes out once the world is up. */
    class Hooks : StartupListener {
        override fun startup() { if (on()) work { later() } }
    }
}
