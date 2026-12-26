package platform.live

import com.sun.net.httpserver.HttpExchange
import core.auth.Auth
import core.game.node.entity.player.info.Rights
import core.game.system.SystemManager
import core.game.system.SystemState
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.repository.Repository
import core.storage.SQLStorageProvider
import platform.agent.Agents
import platform.scaling.Preset
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * The world owner's settings (server/data/academy/presets.json). The owners are the accounts named in the world's config
 * (world.owners); each POST is an owner's: the client's, signed with the owner's session key and login secret
 * ([Access.requireLogin], X-Academy-Key and X-Academy-Login, the body's `username` naming the player: the client never sends the
 * password), or a script's with the username and game password. Being an owner grants nothing in the game itself. An owner is an account that already
 * exists: a name on the list is never registered from the network ([ownerName], AuthProvider.canCreateAccountWith), so
 * nobody becomes an owner by logging in first under that name; wrong passwords are counted per address ([Access]).
 * - GET /api/world/preset: the table, the preset in force (dials, overrides, planned dials, source) and the owner's saved
 *   choice, with restartPending when it isn't in force yet.
 * - POST /api/world/preset {username, password, preset, overrides, restart}: saves the choice for the next start
 *   ([Preset.save]); restart true starts the game's own update countdown ([COUNTDOWN_S]: players see it, everything
 *   saves) and the process exits after, for Docker to start it again.
 * - POST /api/world/preset {username, password, reset: true, restart}: the saved choice goes and the config decides again.
 * - POST /api/world/staff {username, password}: the owners, every account with moderator or administrator rights and
 *   the latest Report Abuse reports ([Reports]) (owners only: a GET is refused).
 * - POST /api/world/staff {username, password, account, rights}: sets an account's rights (0 player, 1 moderator,
 *   2 administrator), at once if it's online.
 * Each password call also takes `code`, the owner's two-factor code when it is on (401 asks for it); an owner who is
 * staff where two-factor is required turns it on first. The owner's own client sends its session instead.
 */
object WorldPreset {
    const val COUNTDOWN_S = 60
    @Volatile private var pending = false

    /** The world's owners named in its config (world.owners), by account name: the staff portal can neither grant nor take these. */
    val owners: List<String> get() = ServerConfigParser.tomlData?.getList<String>("world.owners").orEmpty().map { it.trim().lowercase() }

    /** Whether [name] is one of the config's owners, as a login or a registration would spell it (never registered from the network). */
    @JvmStatic fun listed(name: String): Boolean = name.trim().lowercase().replace('_', ' ').let { n -> owners.any { it.replace('_', ' ') == n } }

    /** Whether [name] is an owner: the config's, or one granted at the staff portal ([granted]). */
    @JvmStatic fun ownerName(name: String): Boolean = listed(name) || name.trim().lowercase().replace(' ', '_') in granted().keys

    const val GRANTS_MS = 10_000L
    @Volatile private var grants: Pair<Long, Map<String, Map<String, Any?>>> = 0L to emptyMap()

    /** The owners granted at the staff portal (platform.live.Staff), each with its grant's log line: the moderation log's
     *  latest "owner" line per account (until 1 granted, 0 taken), read again every [GRANTS_MS] so every world of the
     *  account group follows; the last read while the log cannot be read. */
    fun granted(now: Long = System.currentTimeMillis()): Map<String, Map<String, Any?>> {
        grants.let { (at, map) -> if (now - at in 0 until GRANTS_MS) return map }
        val map = try { Moderation.latest("owner").filterValues { it["until"] == 1L } } catch (e: Exception) { grants.second }
        grants = now to map
        return map
    }

    /** The grants read again at the next ask (a grant made here, a test's new log). */
    fun forgetGrants() { grants = 0L to emptyMap() }

    fun handle(ex: HttpExchange) {
        if (ex.requestMethod != "POST") return Http.json(ex, view())
        val b = Http.body(ex)
        if (!authorised(ex, b)) return
        val (status, answer) = choose(b)
        Http.json(ex, answer, status)
    }

    /** An owner's choice, {preset, overrides, flags?, restart} or {reset: true, restart}: kept for the next start, the
     *  restart's countdown begun when asked. (status, answer) */
    fun choose(b: Map<*, *>): Pair<Int, Map<String, Any?>> {
        val restart = b["restart"] == true
        if (b["reset"] == true) {
            // back to the world's config: the saved choice goes, and the config decides from the next start
            Preset.forget()
            pending = Preset.source == "owner"
            if (restart && pending) restart()
            return 200 to mapOf("ok" to true, "reset" to true, "restartIn" to if (restart && pending) COUNTDOWN_S else null)
        }
        val saved = try { Preset.save(b["preset"]?.toString() ?: "", b["overrides"] as? Map<*, *> ?: emptyMap<Any, Any>(), flags = b["flags"] as? Map<*, *>) }
            catch (e: IllegalArgumentException) { return 400 to mapOf("error" to e.message) }
        pending = true
        if (restart) restart()
        return 200 to mapOf("ok" to true, "preset" to saved["preset"], "overrides" to saved["overrides"], "flags" to saved["flags"], "restartIn" to if (restart) COUNTDOWN_S else null)
    }

    fun staff(ex: HttpExchange) {
        if (ex.requestMethod != "POST") return Http.json(ex, mapOf("error" to "POST {username, password} as a world owner"), 403)
        val b = Http.body(ex)
        if (!authorised(ex, b)) return
        if (b["account"] == null && b["rights"] == null) return Http.json(ex, mapOf("owners" to owners, "staff" to staffList(), "reports" to Reports.latest()))
        val account = b["account"]?.toString()?.trim()?.lowercase().orEmpty()
        val rights = (b["rights"] as? Number)?.toInt()
        if (rights !in 0..2) return Http.json(ex, mapOf("error" to "rights: 0 player, 1 moderator, 2 administrator"), 400)
        if (account.isEmpty() || !Auth.storageProvider.checkUsernameTaken(account)) return Http.json(ex, mapOf("error" to "no account \"$account\""), 400)
        setRights(account, rights!!)
        Moderation.record(Moderation.By(b["username"].toString().trim().lowercase().replace(' ', '_'), 3), "rights", account, rights.toLong(), "")
        Http.json(ex, mapOf("ok" to true, "account" to account, "rights" to rights))
    }

    fun view() = linkedMapOf("table" to Preset.table(), "preset" to Preset.name, "dials" to Preset.dials, "overrides" to Preset.overrides,
        "planned" to Preset.planned, "source" to Preset.source, "saved" to Preset.owner(), "restartPending" to pending, "flags" to flags())

    /** The minigame switches in force now, each with its label ([Preset.FLAGS]). */
    fun flags(): List<Map<String, Any?>> {
        val s = GameWorld.settings
        val now = mapOf("enable_castle_wars" to s?.enable_castle_wars, "enable_stealing_creation" to s?.enable_stealing_creation,
            "enable_fist_of_guthix" to s?.enable_fist_of_guthix, "minigame_bots" to platform.bots.minigames.MinigameBots.enabled, "minigames_solo" to s?.minigames_solo)
        return Preset.FLAGS.map { (k, label) -> mapOf("key" to k, "label" to label, "on" to (now[k] == true)) }
    }

    /** One of the world's owners, with its game password (the online check is skipped: the owner may be playing). */
    fun owner(username: String, password: String): Boolean {
        val name = username.trim().lowercase().replace(' ', '_')
        if (name.isEmpty() || password.isEmpty() || !ownerName(name) || !Auth.storageProvider.checkUsernameTaken(name)) return false
        val info = Auth.storageProvider.getAccountInfo(name)
        return info.password.isNotEmpty() && SystemManager.getEncryption().checkPassword(password, info.password)
    }

    private fun authorised(ex: HttpExchange, b: Map<*, *>): Boolean {
        if (Access.throttled(ex)) return false
        if (Access.header(ex, Access.LOGIN_HEADER) != null) { // the owner's own client: its session, no password
            val name = b["username"]?.toString()?.trim().orEmpty()
            if (!Access.requireLogin(ex, name)) return false
            if (ownerName(name)) return true
            Http.json(ex, mapOf("error" to "only a world owner may"), 403)
            return false
        }
        // counted by the owner's name as well as by address, as the game's logins are
        val name = b["username"]?.toString() ?: ""
        if (!platform.accounts.LoginGuard.mayTry(name, Access.address(ex))) { Http.json(ex, mapOf("error" to "too many attempts; wait a few minutes"), 429); return false }
        if (!owner(name, b["password"]?.toString() ?: "")) {
            Access.guesses.wrong(Access.address(ex))
            Http.json(ex, mapOf("error" to "a world owner's username and password are needed"), 403)
            return false
        }
        // the public proxy passes this route: the password is a sign-in like any other, so it asks for the owner's code
        val login = name.trim().lowercase().replace(' ', '_')
        if (Staff.mustTurnOn(login)) { Http.json(ex, mapOf("error" to "turn two-factor on for this account first"), 403); return false }
        if (Staff.keyed(login)) { Http.json(ex, mapOf("error" to "this account has a passkey: use the staff portal, or turn codes on there"), 403); return false }
        if (!platform.accounts.McpTokens.coded(ex, b, login, "the owner's two-factor code is needed: send it as code")) return false
        platform.accounts.LoginGuard.succeeded(name, Access.address(ex))
        return true
    }

    /** An online player's rights change on the game thread and are written through; an offline account's in its row. */
    private fun setRights(account: String, rights: Int) {
        val online = Agents.onGame {
            Repository.getPlayerByName(account)?.also { p -> p.details.rights = Rights.forId(rights); Auth.storageProvider.update(p.details.accountInfo) } != null
        }.get(5, TimeUnit.SECONDS)
        if (!online) Auth.storageProvider.getAccountInfo(account).also { it.rights = rights; Auth.storageProvider.update(it) }
    }

    /** Every account with moderator or administrator rights (a test's own). */
    @Volatile internal var staffList: () -> List<Map<String, Any>> = {
        (Auth.storageProvider as? SQLStorageProvider)?.getConnection()?.use { c ->
            val r = c.createStatement().executeQuery("SELECT username, rights FROM members WHERE rights > 0 ORDER BY username")
            generateSequence { if (r.next()) mapOf("account" to r.getString(1), "rights" to r.getInt(2)) else null }.toList()
        } ?: emptyList()
    }

    private fun restart() {
        if (SystemManager.isUpdating()) return
        SystemManager.getUpdater().setCountdown((COUNTDOWN_S * 1000 / core.ServerConstants.TICK_MS).toInt())
        SystemManager.flag(SystemState.UPDATING)
        // the update ends in the game's termination, which saves everything but leaves the process up
        Thread {
            while (!SystemManager.isTerminated()) Thread.sleep(1000)
            Thread.sleep(10_000)
            exitProcess(0)
        }.apply { isDaemon = true }.start()
    }
}
