package platform.accounts

import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.Connection
import java.util.Base64

/**
 * An account's optional email, and the links mailed to it. Both live beside the accounts (the login tokens' database,
 * so every world of the account group reads the same rows; no database: none of this, [on] says so):
 * - academy_account_email: one row an account that has an address (lower case, when it was set, when its owner last proved
 *   it by opening a link mailed there; 0: not yet). Not unique: one person's address may stand on several accounts.
 *   Nothing in the game reads it and no public route answers with it (platform.live.Account: the website's token only).
 * - academy_account_links: the single-use links, a reset (30 minutes) or a confirmation (a day). A link is 32 random bytes;
 *   only its SHA-256 is kept, with the address it was mailed to. An account has one live link of a kind: a new one ends
 *   the last.
 */
object AccountEmail {
    const val TABLE = "academy_account_email"
    const val LINKS = "academy_account_links"
    const val RESET = "reset"
    const val CONFIRM = "confirm"
    const val RESET_MS = 30 * 60_000L
    const val CONFIRM_MS = 24 * 3_600_000L
    /** A plain address (the website's own check), at most 254 characters: no comma, bracket or quote, so a mail server
     *  reads one recipient where the limits count one. */
    private val SHAPE = Regex("[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9.-]{1,189}\\.[A-Za-z]{2,}")
    private val random = SecureRandom()

    class Held(val email: String, val verifiedAt: Long)
    class Link(val account: String, val email: String)

    @Volatile private var made: Any? = null

    private fun key(account: String) = account.trim().lowercase().replace(' ', '_')
    private fun hash(token: String) = MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }

    fun on() = LoginTokens.connect != null
    fun valid(email: String) = email.length <= 254 && SHAPE.matches(email)

    private fun <T> db(block: (Connection) -> T): T? {
        val connect = LoginTokens.connect ?: return null
        return connect().use { c ->
            if (made !== connect) {
                core.tools.LegacyNames.renameTables(c, TABLE, LINKS)
                c.createStatement().use {
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $TABLE (account VARCHAR(12) NOT NULL PRIMARY KEY, email VARCHAR(254) NOT NULL, set_at BIGINT NOT NULL, verified_at BIGINT NOT NULL)")
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $LINKS (hash CHAR(64) NOT NULL PRIMARY KEY, account VARCHAR(12) NOT NULL, kind VARCHAR(8) NOT NULL, email VARCHAR(254) NOT NULL, expires BIGINT NOT NULL)")
                }
                made = connect
            }
            block(c)
        }
    }

    /** [account]'s address; null when it has none. */
    fun of(account: String): Held? = db { c ->
        c.prepareStatement("SELECT email, verified_at FROM $TABLE WHERE account = ?").use { s ->
            s.setString(1, key(account))
            s.executeQuery().use { r -> if (r.next()) Held(r.getString(1), r.getLong(2)) else null }
        }
    }

    /** Sets [account]'s address ("": none), unproven; every link mailed to the last one ends. */
    fun set(account: String, email: String, now: Long = System.currentTimeMillis()) {
        db { c ->
            c.prepareStatement("DELETE FROM $TABLE WHERE account = ?").use { it.setString(1, key(account)); it.executeUpdate() }
            if (email.isNotEmpty()) c.prepareStatement("INSERT INTO $TABLE (account, email, set_at, verified_at) VALUES (?, ?, ?, 0)").use {
                it.setString(1, key(account)); it.setString(2, email.lowercase()); it.setLong(3, now); it.executeUpdate()
            }
        }
        unlink(account)
    }

    /** [account]'s owner opened a link mailed to [email]: proven, if that is still its address. */
    fun proven(account: String, email: String, now: Long = System.currentTimeMillis()) {
        db { c -> c.prepareStatement("UPDATE $TABLE SET verified_at = ? WHERE account = ? AND email = ?").use { it.setLong(1, now); it.setString(2, key(account)); it.setString(3, email); it.executeUpdate() } }
    }

    /** The accounts that carry [email], at most [limit]. */
    fun accounts(email: String, limit: Int = 10): List<String> = db { c ->
        c.prepareStatement("SELECT account FROM $TABLE WHERE email = ? ORDER BY account").use { s ->
            s.setString(1, email.lowercase())
            s.executeQuery().use { r -> generateSequence { if (r.next()) r.getString(1) else null }.take(limit).toList() }
        }
    } ?: emptyList()

    /** Ends [account]'s live links of [kind] (null: all of them). */
    fun unlink(account: String, kind: String? = null) {
        db { c ->
            c.prepareStatement("DELETE FROM $LINKS WHERE account = ?" + if (kind != null) " AND kind = ?" else "").use {
                it.setString(1, key(account)); if (kind != null) it.setString(2, kind); it.executeUpdate()
            }
        }
    }

    /** A new link of [kind] for [account], mailed to [email] and good for [ttl] ms; the account's last of that kind ends. */
    fun link(account: String, kind: String, email: String, ttl: Long, now: Long = System.currentTimeMillis()): String? {
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { random.nextBytes(it) })
        unlink(account, kind)
        return db { c ->
            c.prepareStatement("DELETE FROM $LINKS WHERE expires <= ?").use { it.setLong(1, now); it.executeUpdate() }
            c.prepareStatement("INSERT INTO $LINKS (hash, account, kind, email, expires) VALUES (?, ?, ?, ?, ?)").use {
                it.setString(1, hash(token)); it.setString(2, key(account)); it.setString(3, kind); it.setString(4, email); it.setLong(5, now + ttl); it.executeUpdate()
            }
            token
        }
    }

    /** Whose live link of [kind] [token] is, without using it. */
    fun peek(token: String, kind: String, now: Long = System.currentTimeMillis()): Link? = db { c ->
        c.prepareStatement("SELECT account, email FROM $LINKS WHERE hash = ? AND kind = ? AND expires > ?").use { s ->
            s.setString(1, hash(token)); s.setString(2, kind); s.setLong(3, now)
            s.executeQuery().use { r -> if (r.next()) Link(r.getString(1), r.getString(2)) else null }
        }
    }

    /** Uses [token]: whose link it was, once; null for a link that is used, ended, expired or never was. */
    fun take(token: String, kind: String, now: Long = System.currentTimeMillis()): Link? {
        val link = peek(token, kind, now) ?: return null
        val mine = db { c -> c.prepareStatement("DELETE FROM $LINKS WHERE hash = ?").use { it.setString(1, hash(token)); it.executeUpdate() } } == 1
        return link.takeIf { mine }
    }
}
