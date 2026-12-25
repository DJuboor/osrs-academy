package platform.accounts

import org.json.simple.JSONValue
import java.net.URI
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.sql.Connection
import java.util.Base64

/**
 * Passkeys for the staff portal (WebAuthn): a staff account with two-factor on adds one at /admin's Security tab, and
 * signs in there with it alone, in place of its password and its code. The device checks who holds it (a fingerprint, a
 * face, its PIN), which every answer must say it did.
 * - [TABLE]: each passkey's public key, by the SHA-256 of its id. The private half never leaves the person's device.
 * - [ASKED]: the challenges given and not answered yet, each good once and for [ASK_MS]: a sign-in's, or an account's
 *   adding one.
 * The website says its own address with each request (its config's, never the visitor's): a passkey answers for that
 * site only. Turning two-factor off or resetting it takes an account's passkeys with it ([TwoFactor.reset]).
 */
object Passkeys {
    const val TABLE = "academy_passkeys"
    const val ASKED = "academy_passkey_asked"
    const val ASK_MS = 300_000L
    const val MOST = 10
    private const val PRESENT = 0x01
    private const val VERIFIED = 0x04
    private val random = SecureRandom()
    @Volatile private var made: Any? = null

    private fun key(account: String) = account.trim().lowercase().replace(' ', '_')
    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
    private fun hex(bytes: ByteArray) = sha(bytes).joinToString("") { "%02x".format(it) }
    fun text(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    private fun bytes(text: String): ByteArray = Base64.getUrlDecoder().decode(text)

    private fun <T> db(block: (Connection) -> T): T? {
        val connect = LoginTokens.connect ?: return null
        return connect().use { c ->
            if (made !== connect) {
                c.createStatement().use {
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $TABLE (hash CHAR(64) NOT NULL PRIMARY KEY, id TEXT NOT NULL, account VARCHAR(12) NOT NULL, public_key TEXT NOT NULL, uses BIGINT NOT NULL, label VARCHAR(60) NOT NULL, made BIGINT NOT NULL, used BIGINT NOT NULL)")
                    it.executeUpdate("CREATE TABLE IF NOT EXISTS $ASKED (hash CHAR(64) NOT NULL PRIMARY KEY, account VARCHAR(12) NOT NULL, expires BIGINT NOT NULL)")
                }
                made = connect
            }
            block(c)
        }
    }

    /** The site a passkey answers for: its origin, and its host as the passkey's own name for it. Null for no address. */
    class Site(val origin: String, val host: String)
    fun site(address: String): Site? = try {
        val u = URI(address.trim().lowercase())
        if (u.scheme !in setOf("http", "https") || u.host == null) null else Site("${u.scheme}://${u.rawAuthority}", u.host)
    } catch (e: Exception) { null }

    /** A challenge for [account] to add a passkey, or for a sign-in (""). Null when this world keeps no accounts. */
    fun ask(account: String = "", now: Long = TwoFactor.clock()): String? {
        val challenge = ByteArray(32).also { random.nextBytes(it) }
        return db { c ->
            c.prepareStatement("DELETE FROM $ASKED WHERE expires < ?").use { it.setLong(1, now); it.executeUpdate() }
            c.prepareStatement("INSERT INTO $ASKED (hash, account, expires) VALUES (?, ?, ?)").use { it.setString(1, hex(challenge)); it.setString(2, key(account)); it.setLong(3, now + ASK_MS); it.executeUpdate() }
            text(challenge)
        }
    }

    /** Whether the browser's word ([client]) is of [type] on [site], for a challenge given for [account], used up here. */
    private fun answered(client: ByteArray, type: String, site: Site, account: String, now: Long): Boolean {
        val said = JSONValue.parse(String(client, Charsets.UTF_8)) as? Map<*, *> ?: return false
        if (said["type"] != type || said["origin"] != site.origin || said["crossOrigin"] == true) return false
        val challenge = bytes(said["challenge"] as? String ?: return false)
        return db { c ->
            c.prepareStatement("DELETE FROM $ASKED WHERE hash = ? AND account = ? AND expires >= ?").use { it.setString(1, hex(challenge)); it.setString(2, key(account)); it.setLong(3, now); it.executeUpdate() } == 1
        } == true
    }

    /** Whether the device's word ([data]) is for [site], with its holder there and checked. */
    private fun vouched(data: ByteArray, site: Site): Boolean =
        data.size >= 37 && MessageDigest.isEqual(data.copyOfRange(0, 32), sha(site.host.toByteArray())) && (data[32].toInt() and (PRESENT or VERIFIED)) == (PRESENT or VERIFIED)

    private fun uses(data: ByteArray): Long = (33..36).fold(0L) { n, i -> (n shl 8) or (data[i].toLong() and 0xff) }

    /** The public key a browser gives (X.509): P-256, or RSA of at least 2048 bits; null for any other. */
    private fun publicKey(der: ByteArray): PublicKey? {
        for (kind in listOf("EC", "RSA")) {
            val k = try { KeyFactory.getInstance(kind).generatePublic(X509EncodedKeySpec(der)) } catch (e: Exception) { continue }
            return k.takeIf { (it is ECPublicKey && it.params.order.bitLength() == 256) || (it is RSAPublicKey && it.modulus.bitLength() >= 2048) }
        }
        return null
    }

    /** What a passkey's [id] is known by here: never its id, which only the browser needs. */
    class Kept(val hash: String, val id: String, val label: String, val made: Long, val used: Long)

    fun list(account: String): List<Kept> = db { c ->
        c.prepareStatement("SELECT hash, id, label, made, used FROM $TABLE WHERE account = ? ORDER BY made").use { s ->
            s.setString(1, key(account))
            s.executeQuery().use { r -> generateSequence { if (r.next()) Kept(r.getString(1), r.getString(2), r.getString(3), r.getLong(4), r.getLong(5)) else null }.toList() }
        }
    } ?: emptyList()

    /** [account]'s new passkey, as its browser made it for a challenge [ask] gave the account. False when it is not one. */
    fun add(account: String, site: Site, id: String, client: String, data: String, publicKey: String, label: String, now: Long = TwoFactor.clock()): Boolean = try {
        val raw = bytes(id); val vouch = bytes(data); val der = bytes(publicKey)
        raw.size in 1..1023 && answered(bytes(client), "webauthn.create", site, account, now) && vouched(vouch, site) && publicKey(der) != null && list(account).size < MOST && db { c ->
            c.prepareStatement("INSERT INTO $TABLE (hash, id, account, public_key, uses, label, made, used) VALUES (?, ?, ?, ?, ?, ?, ?, 0)").use {
                it.setString(1, hex(raw)); it.setString(2, text(raw)); it.setString(3, key(account)); it.setString(4, text(der))
                it.setLong(5, uses(vouch)); it.setString(6, label.take(60)); it.setLong(7, now); it.executeUpdate()
            } == 1
        } == true
    } catch (e: Exception) { false } // not base64, or one kept already

    /** The account whose passkey [id] signed a sign-in's challenge, or null. */
    fun check(site: Site, id: String, client: String, data: String, signature: String, now: Long = TwoFactor.clock()): String? = try {
        val hash = hex(bytes(id)); val said = bytes(client); val vouch = bytes(data)
        if (!answered(said, "webauthn.get", site, "", now) || !vouched(vouch, site)) null else db { c ->
            val (account, der) = c.prepareStatement("SELECT account, public_key FROM $TABLE WHERE hash = ?").use { s ->
                s.setString(1, hash); s.executeQuery().use { r -> if (r.next()) r.getString(1) to r.getString(2) else null }
            } ?: return@db null
            val public = publicKey(bytes(der)) ?: return@db null
            val right = Signature.getInstance(if (public is ECPublicKey) "SHA256withECDSA" else "SHA256withRSA").run { initVerify(public); update(vouch); update(sha(said)); verify(bytes(signature)) }
            // a device that counts its uses never counts back: one that does is a copy
            val count = uses(vouch)
            val mine = right && c.prepareStatement("UPDATE $TABLE SET uses = ?, used = ? WHERE hash = ? AND (uses < ? OR (uses = 0 AND ? = 0))").use {
                it.setLong(1, count); it.setLong(2, now); it.setString(3, hash); it.setLong(4, count); it.setLong(5, count); it.executeUpdate()
            } == 1
            account.takeIf { mine }
        }
    } catch (e: Exception) { null } // not base64, not a signature

    /** [account]'s passkey known by [hash] goes. */
    fun remove(account: String, hash: String): Boolean = db { c ->
        c.prepareStatement("DELETE FROM $TABLE WHERE account = ? AND hash = ?").use { it.setString(1, key(account)); it.setString(2, hash); it.executeUpdate() }
    } == 1

    fun removeAll(account: String) {
        db { c -> c.prepareStatement("DELETE FROM $TABLE WHERE account = ?").use { it.setString(1, key(account)); it.executeUpdate() } }
    }
}
