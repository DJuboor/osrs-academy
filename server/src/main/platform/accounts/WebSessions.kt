package platform.accounts

import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.Connection

/**
 * The website's sign-in (the top menu shows who is signed in): a sign-in on the Account
 * page gets a session token for [TTL_MS], which the website keeps in an HttpOnly cookie and sends with the account
 * page's everyday actions (its characters, a new one, the email) in place of the password. The world keeps only its
 * SHA-256 (academy_web_sessions, the account group's database), so the website holds no password and no table of its own;
 * sign-out ends it, and a new password or the account's deletion ends every one. Deleting, adding a character and
 * changing the password still take the password.
 */
object WebSessions {
    const val TABLE = "academy_web_sessions"
    const val TTL_MS = 4 * 3_600_000L
    private val random = SecureRandom()
    @Volatile private var made: Any? = null

    private fun key(account: String) = account.trim().lowercase().replace(' ', '_')
    private fun hash(token: String) = MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun <T> db(block: (Connection) -> T): T? {
        val connect = LoginTokens.connect ?: return null
        return connect().use { c ->
            if (made !== connect) {
                core.tools.LegacyNames.renameTables(c, TABLE)
                c.createStatement().use { it.executeUpdate("CREATE TABLE IF NOT EXISTS $TABLE (hash CHAR(64) NOT NULL PRIMARY KEY, account VARCHAR(12) NOT NULL, expires BIGINT NOT NULL)") }
                made = connect
            }
            block(c)
        }
    }

    /** A new session for [account]; null when this world keeps no accounts. Expired ones are swept as it goes. */
    fun issue(account: String, now: Long = System.currentTimeMillis()): String? {
        val token = ByteArray(32).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        return db { c ->
            c.prepareStatement("DELETE FROM $TABLE WHERE expires < ?").use { it.setLong(1, now); it.executeUpdate() }
            c.prepareStatement("INSERT INTO $TABLE (hash, account, expires) VALUES (?, ?, ?)").use {
                it.setString(1, hash(token)); it.setString(2, key(account)); it.setLong(3, now + TTL_MS); it.executeUpdate()
            }
            token
        }
    }

    /** The account [token] signs in, or null (unknown, ended or expired). */
    fun account(token: String, now: Long = System.currentTimeMillis()): String? {
        if (!Regex("[0-9a-f]{64}").matches(token)) return null
        return db { c ->
            c.prepareStatement("SELECT account FROM $TABLE WHERE hash = ? AND expires >= ?").use { s ->
                s.setString(1, hash(token)); s.setLong(2, now); s.executeQuery().use { r -> if (r.next()) r.getString(1) else null }
            }
        }
    }

    fun end(token: String) {
        db { c -> c.prepareStatement("DELETE FROM $TABLE WHERE hash = ?").use { it.setString(1, hash(token)); it.executeUpdate() } }
    }

    /** Every sign-in of [account] but [except]. */
    fun endAll(account: String, except: String = "") {
        db { c -> c.prepareStatement("DELETE FROM $TABLE WHERE account = ? AND hash <> ?").use { it.setString(1, key(account)); it.setString(2, hash(except)); it.executeUpdate() } }
    }
}
