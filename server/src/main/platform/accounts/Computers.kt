package platform.accounts

import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.Connection

/**
 * The computers an account gave a two-factor code on ([TwoFactor.signIn]): each is asked for one once. A computer (the
 * game client, or a browser on the website) keeps a random token, [LENGTH] base62 characters drawn here, and shows it
 * with the right password in place of a code; it opens nothing by itself. One token serves every account of the
 * computer, so it names none of them. Only its SHA-256 is kept, in the account group's database ([TABLE]), with the
 * Remember-me token last given there ([LoginTokens]), so removing a computer ends both.
 * [list] is every place the account is remembered: these, and the Remember-me tokens given without a code.
 */
object Computers {
    const val TABLE = "academy_computers"
    const val LENGTH = 32
    /** Computers kept an account, the last used; an older one is asked for a code again. */
    const val PER_ACCOUNT = 20
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    private val SHAPE = Regex("[0-9A-Za-z]{$LENGTH}")
    private val random = SecureRandom()
    @Volatile private var made: Any? = null

    private fun key(account: String) = account.trim().lowercase().replace(' ', '_')
    internal fun hash(token: String) = MessageDigest.getInstance("SHA-256").digest(token.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun <T> db(block: (Connection) -> T): T? {
        val connect = LoginTokens.connect ?: return null
        return connect().use { c ->
            if (made !== connect) {
                c.createStatement().use { it.executeUpdate("CREATE TABLE IF NOT EXISTS $TABLE (hash CHAR(64) NOT NULL, account VARCHAR(12) NOT NULL, name VARCHAR(64) NOT NULL, created BIGINT NOT NULL, last_used BIGINT NOT NULL, login CHAR(64), PRIMARY KEY (hash, account))") }
                made = connect
            }
            block(c)
        }
    }

    /** Whether [account] gave a code on the computer that holds [token]; a hit is marked used. */
    fun known(account: String, token: String, now: Long = System.currentTimeMillis()): Boolean = SHAPE.matches(token) && db { c ->
        c.prepareStatement("UPDATE $TABLE SET last_used = ? WHERE hash = ? AND account = ?").use {
            it.setLong(1, now); it.setString(2, hash(token)); it.setString(3, key(account)); it.executeUpdate() == 1
        }
    } == true

    /** [account] gave a code on the computer [name], which holds [token] ("": none yet): the token for it to keep, its
     *  own where the world gave it that one (for another account), else a new one. */
    fun keep(account: String, token: String, name: String, now: Long = System.currentTimeMillis()): String? = db { c ->
        val ours = SHAPE.matches(token) && c.prepareStatement("SELECT 1 FROM $TABLE WHERE hash = ?").use { s -> s.setString(1, hash(token)); s.executeQuery().use { it.next() } }
        val mine = if (ours) token else String(CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })
        delete(c, account, hash(mine))
        c.prepareStatement("INSERT INTO $TABLE (hash, account, name, created, last_used) VALUES (?, ?, ?, ?, ?)").use {
            it.setString(1, hash(mine)); it.setString(2, key(account)); it.setString(3, name.take(64)); it.setLong(4, now); it.setLong(5, now); it.executeUpdate()
        }
        rows(c, account).drop(PER_ACCOUNT).forEach { delete(c, account, it.hash) }
        mine
    }

    /** The computer that holds [token] was given the Remember-me token [login] of [account]. */
    fun remembered(account: String, token: String, login: String) {
        if (SHAPE.matches(token)) db { c ->
            c.prepareStatement("UPDATE $TABLE SET login = ? WHERE hash = ? AND account = ?").use { it.setString(1, hash(login)); it.setString(2, hash(token)); it.setString(3, key(account)); it.executeUpdate() }
        }
    }

    private class Row(val hash: String, val name: String, val created: Long, val used: Long, val login: String?)

    /** [account]'s, the last used first. */
    private fun rows(c: Connection, account: String): List<Row> = c.prepareStatement("SELECT hash, name, created, last_used, login FROM $TABLE WHERE account = ? ORDER BY last_used DESC, created DESC").use { s ->
        s.setString(1, key(account))
        s.executeQuery().use { r -> generateSequence { if (r.next()) Row(r.getString(1), r.getString(2), r.getLong(3), r.getLong(4), r.getString(5)) else null }.toList() }
    }

    private fun delete(c: Connection, account: String, hash: String) {
        c.prepareStatement("DELETE FROM $TABLE WHERE hash = ? AND account = ?").use { it.setString(1, hash); it.setString(2, key(account)); it.executeUpdate() }
    }

    /** Where [account] is remembered, the last used first: each one's id (the start of its hash), name, times and whether
     *  it logs in to the game by itself (Remember me); `here` for the one that holds [token]. Never a token. */
    fun list(account: String, token: String = ""): List<Map<String, Any?>> {
        val logins = LoginTokens.rows(account)
        val own = db { rows(it, account) }.orEmpty()
        val given = own.mapNotNull { it.login }.toSet()
        return (own.map { r ->
            val login = logins.firstOrNull { it.hash == r.login }
            mapOf("id" to r.hash.take(12), "name" to r.name, "created" to r.created, "lastUsed" to maxOf(r.used, login?.used ?: 0L), "game" to (login != null), "here" to (token.isNotEmpty() && hash(token) == r.hash))
        } + logins.filter { it.hash !in given }.map { mapOf("id" to it.hash.take(12), "name" to it.device, "created" to it.created, "lastUsed" to it.used, "game" to true, "here" to false) })
            .sortedByDescending { it["lastUsed"] as Long }
    }

    /** [account]'s computer [id] (from [list]) is forgotten: its code and its password are asked again. Whether it was one. */
    fun remove(account: String, id: String): Boolean {
        if (!Regex("[0-9a-f]{12}").matches(id)) return false
        val row = db { c -> rows(c, account).firstOrNull { it.hash.startsWith(id) }?.also { delete(c, account, it.hash) } }
        val login = if (row != null) row.login else LoginTokens.rows(account).firstOrNull { it.hash.startsWith(id) }?.hash
        return (login != null && LoginTokens.forget(account, login)) || row != null
    }

    /** Every computer of [account] but the one that holds [except]. */
    fun removeAll(account: String, except: String = "") {
        db { c -> rows(c, account).filter { it.hash != hash(except) }.forEach { delete(c, account, it.hash) } }
    }
}
