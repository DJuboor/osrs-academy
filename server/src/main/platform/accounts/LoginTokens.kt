package platform.accounts

import com.sun.net.httpserver.HttpExchange
import platform.live.Access
import platform.live.Http
import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.Connection

/**
 * "Remember me" on the login screen: a per-device login token in place of a stored password. After a login the client
 * asks for one with its session key and its login secret (POST /api/login-token?player=; Access.requireLogin), keeps it, and later sends it in the login's password
 * field (20 base62 characters, about 119 bits, inside the RSA block like any password, so the protocol is 530's).
 * The world keeps only each token's SHA-256, in the account group's database (academy_login_tokens), so a hop to a world
 * sharing the accounts takes it too. The client's "Remove from this computer" revokes its token
 * (POST /api/login-token/revoke, the token itself the proof); a password change revokes all of the account's.
 * No database (a world without persist_accounts): no tokens, and the routes say so.
 */
object LoginTokens {
    const val TABLE = "academy_login_tokens"
    const val LENGTH = 20
    /** Tokens kept per account, the newest; an older one stops working (a device that logs in with it is asked for the password). */
    const val PER_ACCOUNT = 10
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private val SHAPE = Regex("[0-9A-Za-z]{$LENGTH}")
    private val random = SecureRandom()

    /** The account database's connection (Auth.configure, or a test's); null: tokens are off. */
    @Volatile var connect: (() -> Connection)? = null
        set(value) { field = value; made = false }
    @Volatile private var made = false

    private fun key(account: String) = account.trim().lowercase().replace(' ', '_')

    private fun hash(token: String) = MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Whether [s] could be a token: a password of another shape never costs a lookup. */
    fun looksLike(s: String) = SHAPE.matches(s)

    private fun <T> db(block: (Connection) -> T): T? {
        val c = connect ?: return null
        return c().use { conn ->
            if (!made) {
                core.tools.LegacyNames.renameTables(conn, TABLE)
                conn.createStatement().use { it.executeUpdate("CREATE TABLE IF NOT EXISTS $TABLE (hash CHAR(64) NOT NULL PRIMARY KEY, account VARCHAR(12) NOT NULL, device VARCHAR(64) NOT NULL, created BIGINT NOT NULL, last_used BIGINT NOT NULL)") }
                made = true
            }
            block(conn)
        }
    }

    /** A new token for [account] on [device]; null when tokens are off. The account's oldest past [PER_ACCOUNT] go. */
    fun issue(account: String, device: String, now: Long = System.currentTimeMillis()): String? {
        val token = String(CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })
        return db { c ->
            c.prepareStatement("INSERT INTO $TABLE (hash, account, device, created, last_used) VALUES (?, ?, ?, ?, ?)").use {
                it.setString(1, hash(token)); it.setString(2, key(account)); it.setString(3, device.take(64))
                it.setLong(4, now); it.setLong(5, now); it.executeUpdate()
            }
            val old = c.prepareStatement("SELECT hash FROM $TABLE WHERE account = ? ORDER BY created DESC, last_used DESC").use { s ->
                s.setString(1, key(account))
                s.executeQuery().use { r -> generateSequence { if (r.next()) r.getString(1) else null }.toList() }
            }.drop(PER_ACCOUNT)
            for (h in old) c.prepareStatement("DELETE FROM $TABLE WHERE hash = ?").use { it.setString(1, h); it.executeUpdate() }
            token
        }
    }

    /** Whether [token] is one of [account]'s; a hit is marked used. */
    fun check(account: String, token: String, now: Long = System.currentTimeMillis()): Boolean {
        if (!looksLike(token)) return false
        return db { c ->
            c.prepareStatement("UPDATE $TABLE SET last_used = ? WHERE hash = ? AND account = ?").use {
                it.setLong(1, now); it.setString(2, hash(token)); it.setString(3, key(account)); it.executeUpdate() > 0
            }
        } ?: false
    }

    /** Revokes [token] if it is [account]'s; whether one went. */
    fun revoke(account: String, token: String): Boolean = db { c ->
        c.prepareStatement("DELETE FROM $TABLE WHERE hash = ? AND account = ?").use { it.setString(1, hash(token)); it.setString(2, key(account)); it.executeUpdate() > 0 }
    } ?: false

    /** A token of an account's as kept: its hash, the device it was given to and when, and when it last logged in. */
    class Row(val hash: String, val device: String, val created: Long, val used: Long)

    /** [account]'s tokens, as kept ([Computers.list]). */
    fun rows(account: String): List<Row> = db { c ->
        c.prepareStatement("SELECT hash, device, created, last_used FROM $TABLE WHERE account = ?").use { s ->
            s.setString(1, key(account))
            s.executeQuery().use { r -> generateSequence { if (r.next()) Row(r.getString(1), r.getString(2), r.getLong(3), r.getLong(4)) else null }.toList() }
        }
    } ?: emptyList()

    /** [account]'s token whose hash is [hash] goes; whether one went. */
    fun forget(account: String, hash: String): Boolean = db { c ->
        c.prepareStatement("DELETE FROM $TABLE WHERE hash = ? AND account = ?").use { it.setString(1, hash); it.setString(2, key(account)); it.executeUpdate() > 0 }
    } ?: false

    /** Every token of [account] (a password change). */
    fun revokeAll(account: String) {
        db { c -> c.prepareStatement("DELETE FROM $TABLE WHERE account = ?").use { it.setString(1, key(account)); it.executeUpdate() } }
    }

    /**
     * The routes (the agent layer's HTTP):
     * - POST /api/login-token?player=, signed with the player's session key and login secret: {"token"}. Body {"device"} names it.
     * - POST /api/login-token/password, body {"player", "password", "device"}: {"token", "account"}: the login screen's
     *   sign-in (over the world's HTTPS name), so an account shows its characters before any of them enters the world.
     *   A joined character's name with its account's password signs the account in. A refusal carries "kind"
     *   (credentials, disabled, wait, code, update, staff); one without it means "log in the old way". An account with
     *   two-factor on gives a "code" too, or the "computer" token this answered with when its code was given here
     *   ([TwoFactor.signIn]): asked only after the right password, with the kind "code". A client that sends no "code"
     *   field cannot ask for one: it is told to update ([OLD]).
     * - POST /api/login-token/revoke, body {"player", "token"}: {"revoked"}. The token is its own proof: whoever holds it
     *   may end it, and a guess at one is a guess at 119 bits.
     * - POST /api/login-token/handover?player=, signed as the first: {"ticket", "seconds"}, for another client to take the
     *   character over from this one ([platform.live.Handover]).
     */
    // the login box's lines, each within its width
    const val ASK = "Enter the code from your\nauthenticator app."
    const val WRONG = "That code is not right.\nEach works once: try the next one."
    const val WAIT = "Too many wrong codes.\nWait ten minutes."
    const val OLD = "Two-factor is on: update the game to log in.\nRestart it, or see the website's Download page."
    const val STAFF = "Staff accounts need two-factor: turn it\non at the website's Account page."

    /** The world's answer to [account] with [password] (a test puts its own here). */
    @Volatile var signIn: (String, String) -> core.auth.AuthResponse = { account, password ->
        // the RL environment's characters sign in nowhere but through it
        if (core.net.registry.AccountRegister.reserved(account)) core.auth.AuthResponse.InvalidCredentials
        else core.game.world.GameWorld.authenticator.checkLogin(account, password).first
    }

    fun handle(ex: HttpExchange) {
        if (ex.requestMethod != "POST") return Http.json(ex, mapOf("error" to "POST"), 405)
        if (ex.requestURI.path.endsWith("/handover")) return platform.live.Handover.handle(ex)
        if (ex.requestURI.path.endsWith("/revoke")) {
            val body = Http.body(ex)
            return Http.json(ex, mapOf("revoked" to revoke(body["player"]?.toString() ?: "", body["token"]?.toString() ?: "")))
        }
        if (ex.requestURI.path.endsWith("/password")) {
            val body = Http.body(ex)
            val typed = key(body["player"]?.toString() ?: "")
            val address = Access.address(ex)
            // the game login's own guard (LoginGuard): wrong guesses by address, and every check by account from
            // addresses it hasn't logged in from, so guesses spread over many addresses still slow down; an address the
            // account has logged in from keeps its own budget, so a guesser never locks the owner out at home
            if (LoginGuard.wrong.blocked(address)) return Http.json(ex, mapOf("error" to "Too many wrong attempts. Wait a few minutes.", "kind" to "wait"), 429)
            // a character joined to an account opens with the account's password, so a name signs its account in; the
            // account is named only to whoever gave its password (a wrong one is a plain wrong password)
            val account = Characters.owner(typed)
            if (!LoginGuard.mayTry(account, address)) return Http.json(ex, mapOf("error" to "Too many attempts on this account from new places. Wait a few minutes.", "kind" to "wait"), 429)
            val answer = try { signIn(account, body["password"]?.toString() ?: "") } catch (e: Exception) { null }
            return when (answer) {
                core.auth.AuthResponse.Success, core.auth.AuthResponse.AlreadyOnline -> {
                    LoginGuard.succeeded(account, address)
                    val device = body["device"]?.toString() ?: ""
                    val computer = body["computer"]?.toString() ?: ""
                    val step = TwoFactor.signIn(typed, body["code"]?.toString() ?: "", computer, device, address)
                    if (!step.open) return when (step.answer) {
                        TwoFactor.Answer.ASK -> if ("code" in body) Http.json(ex, mapOf("error" to ASK, "kind" to "code"), 401) else Http.json(ex, mapOf("error" to OLD, "kind" to "update"), 403)
                        TwoFactor.Answer.STAFF -> Http.json(ex, mapOf("error" to STAFF, "kind" to "staff"), 403)
                        TwoFactor.Answer.WAIT -> Http.json(ex, mapOf("error" to WAIT, "kind" to "wait"), 429)
                        else -> Http.json(ex, mapOf("error" to WRONG, "kind" to "code"), 401)
                    }
                    val token = try { issue(account, device) } catch (e: Exception) { null }
                    // no token store here: no "kind", so the client logs in with the password the old way
                    if (token == null) return Http.json(ex, mapOf("error" to "this world keeps no login tokens"), 503)
                    if (step.login != null) Computers.remembered(step.login, step.computer ?: computer, token)
                    Http.json(ex, mapOf("token" to token, "account" to account) + (step.computer?.let { mapOf("computer" to it) } ?: emptyMap()))
                }
                core.auth.AuthResponse.AccountDisabled -> Http.json(ex, mapOf("error" to "Your account has been disabled.", "kind" to "disabled"), 403)
                core.auth.AuthResponse.InvalidCredentials -> {
                    LoginGuard.wrong.wrong(address)
                    Http.json(ex, mapOf("error" to "Invalid username or password.", "kind" to "credentials"), 401)
                }
                // anything else (storage down, a login lock): no "kind", the client tries the game login, which says why
                else -> Http.json(ex, mapOf("error" to "the world could not check that login now"), 503)
            }
        }
        val player = Http.query(ex)["player"] ?: ""
        if (!Access.requireLogin(ex, player)) return
        val token = try { issue(player, Http.body(ex)["device"]?.toString() ?: "") } catch (e: Exception) { null }
        if (token == null) Http.json(ex, mapOf("error" to "this world keeps no login tokens"), 503)
        else Http.json(ex, mapOf("token" to token))
    }

}
