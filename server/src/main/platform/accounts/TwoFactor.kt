package platform.accounts

import core.auth.AuthResponse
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
 * An account's two-factor, which any player may turn on (the website's Account page; the staff portal for staff): a
 * time-based one-time code (RFC 6238: HMAC-SHA-1, [DIGITS] digits, a [STEP_S] s step, one step either side for a clock
 * that is off) from an authenticator app, and [RECOVERY] single-use recovery codes for a lost device. Kept beside the
 * accounts (the login tokens' database, so every world of the account group reads the same rows):
 * - [TABLE]: an account's secret, encrypted (AES-GCM under [key], which is on the host and not in the database, so a
 *   copy of the database does not hold it); when its first code confirmed it (0: begun, not on yet); and the last step
 *   a code was taken for, so a code seen over a shoulder is not taken twice.
 * - [CODES]: the recovery codes' SHA-256, each row gone when its code is used.
 * - [PASSED]: the website sign-ins (a session's SHA-256, as WebSessions keeps it) that have given a code, until they end.
 * - [TRIES]: the wrong codes of the last day, by account and by address ([counted]).
 * - [OFF]: the accounts whose two-factor goes by itself, and when ([turnOffAt]).
 * The secret is said once, by [begin]; nothing here reads it out again.
 *
 * Where a password is taken, the account's code is asked after it, and only once it was right, so a wrong password says
 * nothing of two-factor ([signIn]): the game client's sign-in (LoginTokens), the game port ([game]), the website's
 * Account page (platform.live.Account) and an AI's sign-in (OAuth). The computer that gave one is asked no more
 * ([Computers]); a Remember-me token stands for a sign-in already made. A character's login is its account's, and so is
 * its two-factor ([guard]). Who among the staff must have it on is platform.live.Staff's.
 *
 * Getting back in without the app: a recovery code; a password reset by email, which may ask for two-factor to go
 * [OFF_MS] later, any code given meanwhile keeping it (not for staff); or the host's operator
 * (`just mod twofactor <name>`, [reset]).
 */
object TwoFactor {
    const val TABLE = "academy_staff_totp"
    const val CODES = "academy_staff_recovery"
    const val PASSED = "academy_staff_passed"
    const val TRIES = "academy_code_tries"
    const val OFF = "academy_twofactor_off"
    const val DIGITS = 6
    const val STEP_S = 30L
    const val RECOVERY = 10
    /** Wrong codes an account and an address may give in [WINDOW_MS], and an account in a day, on every world and the
     *  website together; past them no code is checked. The day's holds someone with the password to a small chance a year. */
    const val PER_ACCOUNT = 5
    const val PER_ADDRESS = 10
    const val PER_ACCOUNT_DAY = 50
    const val WINDOW_MS = 600_000L
    private const val DAY_MS = 86_400_000L
    /** From a mailed reset that asks for two-factor to go until it does: time for its owner to see the mail. */
    const val OFF_MS = 3 * DAY_MS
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
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $TRIES (id CHAR(16) NOT NULL, who VARCHAR(80) NOT NULL, at BIGINT NOT NULL, PRIMARY KEY (id, who))")
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $OFF (account VARCHAR(12) NOT NULL PRIMARY KEY, at BIGINT NOT NULL)")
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

    /** Null for a secret sealed under another key (the website's token was changed): a recovery code still signs in, and
     *  the operator resets it. */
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

    /** Whether [account] has two-factor on (its first code confirmed); one whose time to go has come ([OFF]) goes here. */
    fun on(account: String, now: Long = clock()): Boolean {
        if (db { c -> (row(c, name(account))?.confirmed ?: 0L) > 0L } != true) return false
        if ((offAt(account) ?: return true) > now) return true
        reset(account)
        return false
    }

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
            for (t in listOf(CODES, OFF)) c.prepareStatement("DELETE FROM $t WHERE account = ?").use { it.setString(1, a); it.executeUpdate() }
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
            fun kept() = c.prepareStatement("DELETE FROM $OFF WHERE account = ?").use { it.setString(1, a); it.executeUpdate() } // its owner is here
            if (Regex("\\d{$DIGITS}").matches(text)) {
                val step = match(open(row.secret) ?: return@db null, text, now, row.step) ?: return@db null
                // taken only if no other request took this step first
                val mine = c.prepareStatement("UPDATE $TABLE SET last_step = ? WHERE account = ? AND last_step < ?").use { it.setLong(1, step); it.setString(2, a); it.setLong(3, step); it.executeUpdate() } == 1
                return@db if (mine) "code".also { kept() } else null
            }
            val used = c.prepareStatement("DELETE FROM $CODES WHERE account = ? AND hash = ?").use { it.setString(1, a); it.setString(2, sha(plain(text))); it.executeUpdate() } == 1
            if (used) "recovery".also { kept() } else null
        }
    }

    /** What a code asked for came to: [OK]; [ASK], none was given; [WRONG]; [WAIT], past the wrong ones; [STAFF], none is
     *  asked, but this staff account must turn two-factor on first (platform.live.Staff.mustTurnOn). */
    enum class Answer { OK, ASK, WRONG, WAIT, STAFF }

    /** What [counted] came to: [got], or null for a wrong one; [wait] when none was checked. */
    class Counted<T>(val got: T?, val wait: Boolean)

    /**
     * [check] (null: wrong) as a code of [account]'s given from [address], within [PER_ACCOUNT], [PER_ADDRESS] and
     * [PER_ACCOUNT_DAY]. Each is written down before it is checked and struck out when it was right, so however many
     * come at once, on however many worlds, no more than those are checked.
     */
    fun <T : Any> counted(account: String, address: String, now: Long = clock(), check: () -> T?): Counted<T> {
        val a = name(account)
        val from = LoginGuard.net(address).take(64)
        if (LoginGuard.wrong.blocked(from)) return Counted(null, true)
        val id = ByteArray(8).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        fun strike() { db { c -> c.prepareStatement("DELETE FROM $TRIES WHERE id = ?").use { it.setString(1, id); it.executeUpdate() } } }
        val over = db { c ->
            c.prepareStatement("DELETE FROM $TRIES WHERE at <= ?").use { it.setLong(1, now - DAY_MS); it.executeUpdate() }
            for (who in listOf("account:$a", "address:$from")) c.prepareStatement("INSERT INTO $TRIES (id, who, at) VALUES (?, ?, ?)").use { it.setString(1, id); it.setString(2, who); it.setLong(3, now); it.executeUpdate() }
            fun since(who: String, ms: Long) = c.prepareStatement("SELECT COUNT(*) FROM $TRIES WHERE who = ? AND at > ?").use { s -> s.setString(1, who); s.setLong(2, now - ms); s.executeQuery().use { r -> r.next(); r.getInt(1) } }
            since("account:$a", WINDOW_MS) > PER_ACCOUNT || since("address:$from", WINDOW_MS) > PER_ADDRESS || since("account:$a", DAY_MS) > PER_ACCOUNT_DAY
        } ?: return Counted(null, true)
        if (over) { strike(); return Counted(null, true) }
        val got = check()
        if (got != null) strike() else LoginGuard.wrong.wrong(from)
        return Counted(got, false)
    }

    /** [account]'s wrong codes are forgotten (a new password, a reset). */
    fun forgive(account: String) {
        db { c -> c.prepareStatement("DELETE FROM $TRIES WHERE who = ?").use { it.setString(1, "account:${name(account)}"); it.executeUpdate() } }
    }

    /** [typed] as [account]'s code or recovery code from [address] ([counted]). */
    fun answer(account: String, typed: String, address: String): Answer {
        if (typed.isBlank()) return Answer.ASK
        val c = counted(account, address) { check(account, typed.take(32)) }
        return if (c.wait) Answer.WAIT else if (c.got == null) Answer.WRONG else Answer.OK
    }

    /** Whose code a sign-in by [name] gives: its account's (a character's login is the account's), or its own where only
     *  it has two-factor on; null for none. */
    fun guard(name: String): String? = if (LoginTokens.connect == null) null else listOf(Characters.owner(name), name(name)).firstOrNull { on(it) }

    /** A sign-in's step after its password: [login] is whose code was due (null: none is on), [computer] the token for
     *  its computer to keep, when a code was given on it, and [coded] whether one was. */
    class Step(val answer: Answer, val login: String? = null, val computer: String? = null, val coded: Boolean = false) { val open get() = answer == Answer.OK }

    /** [name]'s password was right: whether it may go on, with the code [typed] ("": none) from [address] on the computer
     *  called [device], which holds the token [computer] ("": none); [keep]: that computer is asked no more. */
    fun signIn(name: String, typed: String, computer: String, device: String, address: String, keep: Boolean = true): Step {
        val login = guard(name) ?: return Step(if (platform.live.Staff.mustTurnOn(name)) Answer.STAFF else Answer.OK)
        if (Computers.known(login, computer)) return Step(Answer.OK, login)
        val answer = answer(login, typed, address)
        return if (answer != Answer.OK) Step(answer, login) else Step(answer, login, if (keep) Computers.keep(login, computer, device) else null, true)
    }

    /**
     * The game port's login of [username], whose [password] (or Remember-me token) was right: null when it may go on,
     * else the world's answer. The client puts the code after the password ([SEPARATOR]). One that [asks] for a code
     * (Login.capabilities) is told one is due; an older one is told to update, which it does by itself.
     */
    fun game(username: String, password: String, code: String?, asks: Boolean, address: String): AuthResponse? {
        if (LoginTokens.looksLike(password) && (LoginTokens.check(username, password) || LoginTokens.check(Characters.owner(username), password))) return null
        return when (signIn(username, code ?: "", "", "", address, keep = false).answer) {
            Answer.OK -> null
            Answer.ASK -> if (asks || code != null) AuthResponse.CodeNeeded else AuthResponse.Updated
            Answer.WRONG -> AuthResponse.CodeWrong
            Answer.WAIT -> AuthResponse.TooManyIncorrectLogins
            Answer.STAFF -> AuthResponse.AccountLocked
        }
    }

    /** Between the password and the code in the game login's password field: no password holds it (AccountRegister's rule). */
    const val SEPARATOR = '\n'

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

    // ---- turning it off ----

    /** When [account]'s two-factor goes by itself, or null. */
    fun offAt(account: String): Long? = db { c ->
        c.prepareStatement("SELECT at FROM $OFF WHERE account = ?").use { s -> s.setString(1, name(account)); s.executeQuery().use { r -> if (r.next()) r.getLong(1) else null } }
    }

    /** [account]'s two-factor goes by itself at [at] (null: it stays), unless a code is given first. */
    fun turnOffAt(account: String, at: Long?) {
        db { c ->
            c.prepareStatement("DELETE FROM $OFF WHERE account = ?").use { it.setString(1, name(account)); it.executeUpdate() }
            if (at != null) c.prepareStatement("INSERT INTO $OFF (account, at) VALUES (?, ?)").use { it.setString(1, name(account)); it.setLong(2, at); it.executeUpdate() }
        }
    }

    /** [account]'s two-factor goes: its secret, its recovery codes, its wrong codes, its passkeys and the sign-ins and
     *  computers that passed it. False when it had none. */
    fun reset(account: String): Boolean {
        val a = name(account)
        forgive(a)
        Computers.removeAll(a)
        Passkeys.removeAll(a)
        return db { c ->
            for (t in listOf(CODES, PASSED, OFF)) c.prepareStatement("DELETE FROM $t WHERE account = ?").use { it.setString(1, a); it.executeUpdate() }
            c.prepareStatement("DELETE FROM $TABLE WHERE account = ?").use { it.setString(1, a); it.executeUpdate() } == 1
        } ?: false
    }
}
