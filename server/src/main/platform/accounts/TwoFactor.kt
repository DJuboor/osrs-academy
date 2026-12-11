package platform.accounts

import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.Connection
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Two-factor for the staff portal's sign-in (platform.live.Staff): a time-based one-time code (RFC 6238:
 * HMAC-SHA-1, [DIGITS] digits, a [STEP_S] s step, one step either side for a clock that is off) from an authenticator
 * app, and [RECOVERY] single-use recovery codes for a lost device. Kept beside the accounts (the login tokens'
 * database, so every world of the account group reads the same rows):
 * - [TABLE]: an account's secret, encrypted (AES-GCM under [key], which is on the host and not in the database, so a
 *   copy of the database does not hold it); when its first code confirmed it (0: begun, not on yet); and the last step
 *   a code was taken for, so a code seen over a shoulder is not taken twice.
 * - [CODES]: the recovery codes' SHA-256, each row gone when its code is used.
 * - [PASSED]: the website sign-ins (a session's SHA-256, as WebSessions keeps it) that have given a code, until they end.
 * The secret is said once, by [begin]; nothing here reads it out again. Who must have it on and what a wrong code costs
 * are Staff's.
 */
object TwoFactor {
    const val TABLE = "academy_staff_totp"
    const val CODES = "academy_staff_recovery"
    const val PASSED = "academy_staff_passed"
    const val DIGITS = 6
    const val STEP_S = 30L
    const val RECOVERY = 10
    private const val BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val PLAIN = "abcdefghjkmnpqrstuvwxyz23456789" // a recovery code's letters: none that reads as another
    private val random = SecureRandom()
    @Volatile private var made: Any? = null

    /** What the secrets are encrypted under: the website's token, which every world the portal reaches holds (a test's own). */
    @Volatile var key: () -> String = { platform.live.Signup.token() ?: "" }
    /** The time codes are checked at (a test's own). */
    @Volatile var clock: () -> Long = System::currentTimeMillis

    private fun name(account: String) = account.trim().lowercase().replace(' ', '_')
    private fun sha(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun <T> db(block: (Connection) -> T): T? {
        val connect = LoginTokens.connect ?: return null
        return connect().use { c ->
            if (made !== connect) {
                core.tools.LegacyNames.renameTables(c, TABLE, CODES, PASSED)
                c.createStatement().use {
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $TABLE (account VARCHAR(12) NOT NULL PRIMARY KEY, secret VARCHAR(128) NOT NULL, confirmed BIGINT NOT NULL, last_step BIGINT NOT NULL)")
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $CODES (account VARCHAR(12) NOT NULL, hash CHAR(64) NOT NULL, PRIMARY KEY (account, hash))")
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $PASSED (hash CHAR(64) NOT NULL PRIMARY KEY, account VARCHAR(12) NOT NULL, expires BIGINT NOT NULL)")
                }
                made = connect
            }
            block(c)
        }
    }

    // ---- the code (RFC 4226, RFC 6238) ----

    /** The code of [secret] at time step [step]. */
    fun code(secret: ByteArray, step: Long, digits: Int = DIGITS): String {
        val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(secret, "HmacSHA1")) }.doFinal(ByteArray(8) { (step ushr (56 - 8 * it)).toByte() })
        val at = mac.last().toInt() and 0x0f
        val bits = ((mac[at].toInt() and 0x7f) shl 24) or ((mac[at + 1].toInt() and 0xff) shl 16) or ((mac[at + 2].toInt() and 0xff) shl 8) or (mac[at + 3].toInt() and 0xff)
        var mod = 1; repeat(digits) { mod *= 10 }
        return (bits % mod).toString().padStart(digits, '0')
    }

    fun base32(bytes: ByteArray): String {
        val out = StringBuilder()
        var buffer = 0; var bits = 0
        for (b in bytes) {
            buffer = (buffer shl 8) or (b.toInt() and 0xff); bits += 8
            while (bits >= 5) { out.append(BASE32[(buffer shr (bits - 5)) and 31]); bits -= 5 }
        }
        if (bits > 0) out.append(BASE32[(buffer shl (5 - bits)) and 31])
        return out.toString()
    }

    /** The step within one of [now]'s that [typed] is [secret]'s code for, if it is later than [after]; else null. */
    private fun match(secret: ByteArray, typed: String, now: Long, after: Long): Long? {
        val at = now / 1000 / STEP_S
        return (at - 1..at + 1).firstOrNull { it > after && MessageDigest.isEqual(code(secret, it).toByteArray(), typed.toByteArray()) }
    }

    // ---- the secret at rest ----

    private fun cipher(mode: Int, iv: ByteArray) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(MessageDigest.getInstance("SHA-256").digest("staff two-factor|${key()}".toByteArray()), "AES"), GCMParameterSpec(128, iv))
    }

    private fun seal(secret: ByteArray): String {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        return Base64.getEncoder().encodeToString(iv + cipher(Cipher.ENCRYPT_MODE, iv).doFinal(secret))
    }

    /** Null for a secret sealed under another key (the website's token was changed): the operator resets it. */
    private fun open(sealed: String): ByteArray? = try {
        val raw = Base64.getDecoder().decode(sealed)
        cipher(Cipher.DECRYPT_MODE, raw.copyOfRange(0, 12)).doFinal(raw.copyOfRange(12, raw.size))
    } catch (e: Exception) { null }

    private class Row(val secret: String, val confirmed: Long, val step: Long)

    private fun row(c: Connection, account: String): Row? = c.prepareStatement("SELECT secret, confirmed, last_step FROM $TABLE WHERE account = ?").use { s ->
        s.setString(1, account)
        s.executeQuery().use { r -> if (r.next()) Row(r.getString(1), r.getLong(2), r.getLong(3)) else null }
    }

    // ---- turning it on ----

    /** Whether [account] has two-factor on (its first code confirmed). */
    fun on(account: String): Boolean = db { c -> (row(c, name(account))?.confirmed ?: 0L) > 0L } ?: false

    /**
     * A new secret for [account], not on until [confirm]: its base32 text and its otpauth:// address for an
     * authenticator app, said here once. One begun and never confirmed is replaced; null when it is on already.
     */
    fun begin(account: String, issuer: String): Pair<String, String>? {
        val a = name(account)
        val secret = ByteArray(20).also { random.nextBytes(it) }
        val fresh = db { c ->
            if ((row(c, a)?.confirmed ?: 0L) > 0L) return@db false
            c.prepareStatement("DELETE FROM $TABLE WHERE account = ?").use { it.setString(1, a); it.executeUpdate() }
            c.prepareStatement("INSERT INTO $TABLE (account, secret, confirmed, last_step) VALUES (?, ?, 0, 0)").use { it.setString(1, a); it.setString(2, seal(secret)); it.executeUpdate() }
            true
        } ?: false
        if (!fresh) return null
        val text = base32(secret)
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        return text to "otpauth://totp/${enc(issuer)}:${enc(a)}?secret=$text&issuer=${enc(issuer)}&algorithm=SHA1&digits=$DIGITS&period=$STEP_S"
    }

    /** [account]'s first code from its app turns two-factor on: its recovery codes, said here once. Null for a wrong code. */
    fun confirm(account: String, typed: String, now: Long = clock()): List<String>? {
        val a = name(account)
        val codes = List(RECOVERY) { String(CharArray(10) { PLAIN[random.nextInt(PLAIN.length)] }).chunked(5).joinToString("-") }
        return db { c ->
            val row = row(c, a)?.takeIf { it.confirmed == 0L } ?: return@db null
            val step = match(open(row.secret) ?: return@db null, typed.trim(), now, 0) ?: return@db null
            c.prepareStatement("UPDATE $TABLE SET confirmed = ?, last_step = ? WHERE account = ?").use { it.setLong(1, now); it.setLong(2, step); it.setString(3, a); it.executeUpdate() }
            c.prepareStatement("DELETE FROM $CODES WHERE account = ?").use { it.setString(1, a); it.executeUpdate() }
            for (code in codes) c.prepareStatement("INSERT INTO $CODES (account, hash) VALUES (?, ?)").use { it.setString(1, a); it.setString(2, sha(plain(code))); it.executeUpdate() }
            codes
        }
    }

    private fun plain(code: String) = code.lowercase().filter { it.isLetterOrDigit() }

    // ---- signing in ----

    /**
     * [typed] against [account]'s two-factor: "code" for its app's code now (each step's once), "recovery" for one of
     * its recovery codes, which is used up; null for anything else.
     */
    fun check(account: String, typed: String, now: Long = clock()): String? {
        val a = name(account)
        val text = typed.trim()
        return db { c ->
            val row = row(c, a)?.takeIf { it.confirmed > 0L } ?: return@db null
            if (Regex("\\d{$DIGITS}").matches(text)) {
                val step = match(open(row.secret) ?: return@db null, text, now, row.step) ?: return@db null
                // taken only if no other request took this step first
                val mine = c.prepareStatement("UPDATE $TABLE SET last_step = ? WHERE account = ? AND last_step < ?").use { it.setLong(1, step); it.setString(2, a); it.setLong(3, step); it.executeUpdate() } == 1
                return@db if (mine) "code" else null
            }
            val used = c.prepareStatement("DELETE FROM $CODES WHERE account = ? AND hash = ?").use { it.setString(1, a); it.setString(2, sha(plain(text))); it.executeUpdate() } == 1
            if (used) "recovery" else null
        }
    }

    /** How many recovery codes [account] has left. */
    fun left(account: String): Int = db { c ->
        c.prepareStatement("SELECT COUNT(*) FROM $CODES WHERE account = ?").use { s -> s.setString(1, name(account)); s.executeQuery().use { r -> r.next(); r.getInt(1) } }
    } ?: 0

    /** The website sign-in [session] of [account] has given a code: it is asked no more until it ends ([WebSessions.TTL_MS]). */
    fun pass(session: String, account: String, now: Long = clock()) {
        if (session.isEmpty()) return
        db { c ->
            c.prepareStatement("DELETE FROM $PASSED WHERE expires < ? OR hash = ?").use { it.setLong(1, now); it.setString(2, sha(session)); it.executeUpdate() }
            c.prepareStatement("INSERT INTO $PASSED (hash, account, expires) VALUES (?, ?, ?)").use { it.setString(1, sha(session)); it.setString(2, name(account)); it.setLong(3, now + WebSessions.TTL_MS); it.executeUpdate() }
        }
    }

    fun passed(session: String, account: String, now: Long = clock()): Boolean = session.isNotEmpty() && db { c ->
        c.prepareStatement("SELECT 1 FROM $PASSED WHERE hash = ? AND account = ? AND expires >= ?").use { s ->
            s.setString(1, sha(session)); s.setString(2, name(account)); s.setLong(3, now); s.executeQuery().use { it.next() }
        }
    } == true

    /** [account]'s two-factor goes: its secret, its recovery codes and the sign-ins that passed it. False when it had none. */
    fun reset(account: String): Boolean {
        val a = name(account)
        return db { c ->
            for (t in listOf(CODES, PASSED)) c.prepareStatement("DELETE FROM $t WHERE account = ?").use { it.setString(1, a); it.executeUpdate() }
            c.prepareStatement("DELETE FROM $TABLE WHERE account = ?").use { it.setString(1, a); it.executeUpdate() } == 1
        } ?: false
    }
}
