package tests

import TestUtils
import core.auth.Auth
import core.auth.ProductionAuthenticator
import core.auth.UserAccountInfo
import core.storage.InMemoryStorageProvider
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.accounts.LoginGuard
import platform.accounts.LoginTokens
import platform.accounts.TwoFactor
import platform.accounts.WebSessions
import platform.live.Account
import platform.live.Guesses
import platform.live.Moderation
import platform.live.Staff
import platform.live.WorldPreset
import java.io.File
import java.sql.DriverManager

/**
 * Two-factor for the staff portal's sign-in (platform.accounts.TwoFactor, platform.live.Staff): the codes are
 * RFC 6238's, a sign-in is answered nothing without one once it is on, recovery codes work once, wrong codes are
 * counted, owners and administrators must have it beside other staff, and the operator resets it.
 */
class TwoFactorTest {
    companion object {
        init { TestUtils.preTestSetup() }

        /** The bytes of an authenticator secret as [TwoFactor.begin] says it. */
        fun unbase32(text: String): ByteArray {
            val bits = text.map { "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(it).toString(2).padStart(5, '0') }.joinToString("")
            return ByteArray(bits.length / 8) { bits.substring(it * 8, it * 8 + 8).toInt(2).toByte() }
        }
    }

    private val store = InMemoryStorageProvider()
    private val auth = ProductionAuthenticator().also { it.configureFor(store) }
    private val was = try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }
    private val wasStore = try { Auth.storageProvider } catch (e: UninitializedPropertyAccessException) { null }
    private val wasModeration = Moderation.connect
    private val wasStaff = WorldPreset.staffList
    private val wasWrong = LoginGuard.wrong
    private val db = File.createTempFile("twofactor", ".db")
    private val names = mutableListOf<String>()
    private val secrets = HashMap<String, ByteArray>()
    private var now = 1_800_000_000_000L

    @BeforeEach fun fresh() {
        Auth.authenticator = auth; Auth.storageProvider = store
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Moderation.connect = LoginTokens.connect!!
        LoginGuard.wrong = Guesses(LoginGuard.PER_ADDRESS, Int.MAX_VALUE, LoginGuard.WINDOW_MS)
        WorldPreset.staffList = { names.filter { store.getAccountInfo(it).rights > 0 }.map { mapOf("account" to it, "rights" to store.getAccountInfo(it).rights) } }
        WorldPreset.forgetGrants()
        TwoFactor.clock = { now }
    }

    @AfterEach fun back() {
        was?.let { Auth.authenticator = it }; wasStore?.let { Auth.storageProvider = it }
        LoginTokens.connect = null; Moderation.connect = wasModeration; WorldPreset.staffList = wasStaff
        LoginGuard.wrong = wasWrong
        TwoFactor.clock = System::currentTimeMillis
        WorldPreset.forgetGrants()
        db.delete()
    }

    private fun account(name: String, rights: Int = 0): String {
        auth.createAccountWith(UserAccountInfo.createDefault().also { it.username = name; it.password = "hunter22"; it.rights = rights })
        names += name
        return name
    }

    private fun owner(name: String): String {
        Moderation.record(Moderation.By.OPERATOR, "owner", account(name), 1, ""); WorldPreset.forgetGrants()
        return name
    }

    private fun act(who: String, session: String, action: String, vararg fields: Pair<String, Any?>) = Staff.act(who, action, mapOf(*fields) + ("session" to session))
    private fun signIn(who: String) = WebSessions.issue(who)!!
    /** [who]'s app's code now; each call is a step later, as a code works once. */
    private fun code(who: String): String { now += 30_000; return TwoFactor.code(secrets[who]!!, now / 30_000) }

    /** [who] turns two-factor on from [session]: its recovery codes. */
    @Suppress("UNCHECKED_CAST")
    private fun enrol(who: String, session: String): List<String> {
        val begun = act(who, session, "totp_begin")
        assertEquals(200, begun.first, begun.toString())
        secrets[who] = unbase32(begun.second["secret"] as String)
        val on = act(who, session, "totp_confirm", "code" to code(who))
        assertEquals(200, on.first, on.toString())
        return on.second["recovery"] as List<String>
    }

    /** RFC 6238 Appendix B's SHA-1 rows (its eight digits; six are their last six), and RFC 4648's base32. */
    @Test fun theCodesAreRfc6238s() {
        val secret = "12345678901234567890".toByteArray()
        val rows = mapOf(59L to "94287082", 1111111109L to "07081804", 1111111111L to "14050471", 1234567890L to "89005924", 2000000000L to "69279037", 20000000000L to "65353130")
        for ((time, code) in rows) {
            assertEquals(code, TwoFactor.code(secret, time / 30, 8), "at $time")
            assertEquals(code.takeLast(6), TwoFactor.code(secret, time / 30), "at $time")
        }
        assertEquals("MZXW6YTBOI", TwoFactor.base32("foobar".toByteArray()))
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", TwoFactor.base32(secret))
        assertEquals("12345678901234567890", String(unbase32(TwoFactor.base32(secret))))
    }

    /** A passkey: a key pair, and what a browser and a device say for it. */
    internal class Device(val site: String = "https://example.org", val host: String = "example.org") {
        val pair = java.security.KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()!!
        val id = platform.accounts.Passkeys.text(ByteArray(16) { it.toByte() })
        fun client(type: String, challenge: Any?) = """{"type":"$type","challenge":"$challenge","origin":"$site","crossOrigin":false}""".toByteArray()
        fun data(flags: Int = 0x05, uses: Int = 0) = java.security.MessageDigest.getInstance("SHA-256").digest(host.toByteArray()) + byteArrayOf(flags.toByte(), 0, 0, 0, uses.toByte())
        fun made(challenge: Any?) = arrayOf<Pair<String, Any?>>("site" to "https://example.org", "device" to "Safari on a Mac", "id" to id, "client" to text(client("webauthn.create", challenge)), "data" to text(data(0x45)), "key" to text(pair.public.encoded))
        fun signed(challenge: Any?, data: ByteArray = data()): Map<String, Any?> {
            val said = client("webauthn.get", challenge)
            val signature = java.security.Signature.getInstance("SHA256withECDSA").run { initSign(pair.private); update(data); update(java.security.MessageDigest.getInstance("SHA-256").digest(said)); sign() }
            return mapOf("site" to "https://example.org", "id" to id, "client" to text(said), "data" to text(data), "signature" to text(signature))
        }
        private fun text(b: ByteArray) = platform.accounts.Passkeys.text(b)
    }

    private fun asked() = Staff.enter("passkey_ask", mapOf("site" to "https://example.org"), "203.0.113.9").second["challenge"]
    private fun enter(answer: Map<String, Any?>) = Staff.enter("passkey_login", answer, "203.0.113.9")

    /** A passkey is added past a fresh code, and signs in alone; a challenge works once, and a copy, another site's or one
     *  whose holder was not checked never does. */
    @Test fun aPasskeySignsInInPlaceOfThePasswordAndTheCode() {
        val mod = account("moddy", 1); val session = signIn(mod); val device = Device()
        enrol(mod, session)
        now += 11 * 60_000L
        assertEquals("fresh", act(mod, session, "passkey_begin", "site" to "https://example.org").second["error"], "an old sign-in gives a code again")
        val begun = act(mod, session, "passkey_begin", "site" to "https://example.org", "code" to code(mod))
        assertEquals(200, begun.first, begun.toString())
        val made = device.made(begun.second["challenge"])
        assertEquals(200, act(mod, session, "passkey_add", *made).first)
        assertEquals(400, act(mod, session, "passkey_add", *made).first, "a challenge works once")

        val answer = device.signed(asked())
        val entered = enter(answer)
        assertEquals(200, entered.first, entered.toString())
        assertEquals(200, act(mod, entered.second["session"] as String, "me").first, "no code asked")
        assertEquals(401, enter(answer).first, "the same answer again")
        assertEquals(401, enter(device.signed(asked(), device.data(flags = 0x01))).first, "its holder was not checked")
        assertEquals(401, enter(device.signed(begun.second["challenge"])).first, "a challenge for something else")
        assertEquals(401, enter(device.signed(asked()) + ("site" to "https://other.org")).first, "another site's")
        assertEquals(401, enter(Device().signed(asked())).first, "another key under its id")
        assertEquals(401, enter(Device("https://example.org.evil.net").signed(asked())).first)
        assertEquals(200, enter(device.signed(asked(), device.data(uses = 5))).first)
        assertEquals(401, enter(device.signed(asked(), device.data(uses = 5))).first, "a device that counts never repeats")
        store.getAccountInfo(mod).let { it.rights = 0; store.update(it) }
        assertEquals(401, enter(device.signed(asked(), device.data(uses = 6))).first, "staff no more")
        store.getAccountInfo(mod).let { it.rights = 1; store.update(it) }
        TwoFactor.reset(mod)
        assertEquals(0, platform.accounts.Passkeys.list(mod).size, "a reset takes the passkeys too")
    }

    /** A passkey needs no authenticator app: it is added right after signing in (later the password is asked again), and from then the password alone opens nothing here. */
    @Test fun aPasskeyAloneIsASecondStep() {
        val boss = owner("boss"); val pal = account("pal"); val site = "site" to "https://example.org"; val device = Device()
        fun said(r: Pair<Int, Map<String, Any?>>) = listOf(r.first, r.second["error"], r.second["ask"])
        val old = WebSessions.issue(boss, System.currentTimeMillis() - 11 * 60_000L)!!; val session = signIn(boss)
        assertEquals(listOf(400, "fresh", "password"), said(act(boss, old, "passkey_begin", site)))
        assertEquals(listOf(401, "login", null), said(act(boss, old, "passkey_begin", site, "password" to "hunter23")))
        assertEquals(200, act(boss, old, "passkey_begin", site, "password" to "hunter22").first)
        assertEquals(400, act(boss, session, "role", "account" to pal, "role" to "moderator").first, "a second person is made staff past a second step")
        val begun = act(boss, session, "passkey_begin", site)
        assertEquals(200, act(boss, session, "passkey_add", *device.made(begun.second["challenge"])).first, begun.toString())
        assertEquals(200, act(boss, session, "role", "account" to pal, "role" to "moderator").first, "whoever added it goes on")

        // the password alone: nothing here, and no codes turned on at the Account page to get past the passkey
        for (action in listOf("me", "log", "verify", "totp_begin", "passkey_begin", "passkey_remove")) assertEquals(listOf(401, "passkey_due", null), said(act(boss, signIn(boss), action, site)), action)
        assertEquals(409, Account.beginTwoFactor(boss, "hunter22", "203.0.113.9").first)
        val begunBefore = TwoFactor.begin(boss, "test")!!.first
        assertEquals(409, Account.confirmTwoFactor(boss, signIn(boss), TwoFactor.code(unbase32(begunBefore), now / 30_000), "", "", "203.0.113.9").first)
        assertFalse(TwoFactor.on(boss))

        val entered = enter(device.signed(asked())); assertEquals(200, entered.first, entered.toString())
        val mine = entered.second["session"] as String
        assertEquals(200, act(boss, mine, "me").first); assertEquals(200, act(boss, mine, "passkey_begin", site).first)
        now += 11 * 60_000L
        assertEquals(listOf(400, "fresh", "passkey"), said(act(boss, mine, "passkey_begin", site)))

        // codes beside it: either will do, and turning them off leaves the passkey
        enrol(boss, mine)
        assertEquals(listOf(401, "code", null), said(act(boss, signIn(boss), "me"))); assertEquals(200, enter(device.signed(asked())).first)
        assertEquals(200, Account.dropTwoFactor(boss, "hunter22", code(boss), "", "203.0.113.9").first)
        val again = enter(device.signed(asked())).second["session"] as String
        assertEquals("passkey_due", act(boss, signIn(boss), "me").second["error"])
        assertEquals(200, act(boss, again, "passkey_remove", "target" to platform.accounts.Passkeys.list(boss).single().hash).first)
        assertEquals(403 to "twofactor", act(boss, signIn(boss), "log").let { it.first to it.second["error"] }, "an owner beside other staff adds one again before anything else")

        val last = signIn(boss); act(boss, last, "passkey_add", *device.made(act(boss, last, "passkey_begin", site).second["challenge"]))
        assertTrue(TwoFactor.reset(boss), "the operator's reset takes a passkey that stood alone")
        assertEquals(0, platform.accounts.Passkeys.list(boss).size)
    }

    /** The secret is said once, kept encrypted, and from then a sign-in is answered nothing until it gives a code, each code once. */
    @Test fun onceOnASignInIsAnsweredNothingWithoutItsCode() {
        val mod = account("moddy", 1); val rude = account("rude")
        val first = signIn(mod)
        assertEquals(false, (act(mod, first, "me").second["twofactor"] as Map<*, *>)["on"])
        val begun = act(mod, first, "totp_begin").second
        assertTrue(begun["uri"].toString().startsWith("otpauth://totp/") && begun["uri"].toString().contains("secret=${begun["secret"]}"), begun.toString())
        assertNotEquals(begun["secret"], act(mod, first, "totp_begin").second["secret"], "one begun and not confirmed is replaced")
        assertEquals(400, act(mod, first, "totp_confirm", "code" to "000000").first)
        assertFalse(TwoFactor.on(mod))
        assertEquals(10, enrol(mod, first).toSet().size)
        assertTrue(TwoFactor.on(mod))
        // the sign-in that turned it on has passed; the secret is never said again and is not in the table as text
        assertEquals(200, act(mod, first, "me").first)
        assertEquals(400, act(mod, first, "totp_begin").first)
        val kept = DriverManager.getConnection("jdbc:sqlite:${db.path}").use { c -> c.createStatement().use { s -> s.executeQuery("SELECT secret FROM ${TwoFactor.TABLE}").use { r -> r.next(); r.getString(1) } } }
        assertFalse(kept.contains(TwoFactor.base32(secrets[mod]!!)) || kept == java.util.Base64.getEncoder().encodeToString(secrets[mod]!!))

        // a new sign-in: nothing without a code, and no action is done
        val second = signIn(mod)
        assertEquals(401 to "code", act(mod, second, "me").let { it.first to it.second["error"] })
        assertEquals(401, act(mod, second, "mute", "target" to rude, "duration" to "1h").first)
        assertEquals(0L, store.getAccountInfo(rude).muteEndTime)
        assertEquals(401, act(mod, "", "log").first, "nor without a session")
        // the code that turned it on is used; the next one signs in
        assertEquals(400, act(mod, second, "verify", "code" to TwoFactor.code(secrets[mod]!!, now / 30_000)).first)
        val next = code(mod)
        assertEquals(200, act(mod, second, "verify", "code" to next).first)
        assertEquals(true, (act(mod, second, "me").second["twofactor"] as Map<*, *>)["on"])
        assertEquals(200, act(mod, second, "mute", "target" to rude, "duration" to "1h").first)
        // seen over a shoulder, it signs nobody else in
        assertEquals(400, act(mod, signIn(mod), "verify", "code" to next).first)
    }

    /** A recovery code signs in once, and its use is logged. */
    @Test fun aRecoveryCodeWorksOnce() {
        val mod = account("moddy", 1)
        val codes = enrol(mod, signIn(mod))
        val lost = signIn(mod)
        assertEquals(200 to 9, act(mod, lost, "verify", "code" to codes[3].uppercase()).let { it.first to it.second["recovery"] })
        assertEquals(200, act(mod, lost, "log").first)
        assertEquals(400, act(mod, signIn(mod), "verify", "code" to codes[3]).first)
        assertEquals(9, TwoFactor.left(mod))
        val line = Moderation.log(1).single()
        assertEquals(listOf(mod, "twofactor", mod), listOf(line["actor"], line["action"], line["target"]))
        assertTrue(line["reason"].toString().contains("recovery code: 9 left"), line.toString())
    }

    /** Wrong codes count against the account, whatever address they come from, and against the address as wrong passwords do. */
    @Test fun wrongCodesAreCountedByAccountAndByAddress() {
        val mod = account("moddy", 1); val other = account("other", 1)
        enrol(mod, signIn(mod)); enrol(other, signIn(other))
        val guess = signIn(mod)
        repeat(TwoFactor.PER_ACCOUNT) { assertEquals(400, act(mod, guess, "verify", "code" to "00000$it", "address" to "203.0.113.$it").first) }
        val refused = act(mod, guess, "verify", "code" to code(mod), "address" to "198.51.100.1")
        assertEquals(400, refused.first, "the right code is not checked while the account is past its wrong ones")
        assertTrue(refused.second["why"].toString().startsWith("Too many"), refused.toString())
        assertEquals(401, act(mod, guess, "me").first)

        // and by address: the game's own wrong-password count, so its guesses at another account are refused too
        LoginGuard.wrong = Guesses(2, Int.MAX_VALUE, LoginGuard.WINDOW_MS)
        val there = signIn(other)
        repeat(2) { assertEquals(400, act(other, there, "verify", "code" to "111111", "address" to "203.0.113.99").first) }
        assertTrue(LoginGuard.wrong.blocked("203.0.113.99"))
        assertEquals(400, act(other, there, "verify", "code" to code(other), "address" to "203.0.113.99").first)
        assertEquals(200, act(other, there, "verify", "code" to code(other), "address" to "198.51.100.2").first)
    }

    /** The first owner needs none alone; it turns it on before making anyone staff, and nobody is made more than a
     *  moderator without it. An owner or administrator the operator made beside other staff turns it on before anything else. */
    @Test fun ownersAndAdministratorsMustHaveItBesideOtherStaff() {
        val boss = owner("boss"); val newbie = account("newbie")
        val b = signIn(boss)
        assertEquals(false, (act(boss, b, "me").second["twofactor"] as Map<*, *>)["required"])
        assertEquals(200, act(boss, b, "staff").first, "alone, the first owner works without it")
        val early = act(boss, b, "role", "account" to newbie, "role" to "moderator")
        assertEquals(400, early.first)
        assertTrue(early.second["why"].toString().contains("two-factor on first"), early.toString())
        enrol(boss, b)
        assertEquals(400, act(boss, b, "role", "account" to newbie, "role" to "administrator").first, "newbie has none yet")
        assertEquals(0, store.getAccountInfo(newbie).rights)
        assertEquals(200, act(boss, b, "role", "account" to newbie, "role" to "moderator").first)
        val n = signIn(newbie)
        assertEquals(200, act(newbie, n, "log").first, "a moderator may go without")
        enrol(newbie, n)
        assertEquals(200, act(boss, b, "role", "account" to newbie, "role" to "owner").first)

        // the operator stands above the rule; the account it made then turns it on before anything else
        val old = account("old")
        Staff.setRole(Moderation.By.OPERATOR, old, 2, "")
        val o = signIn(old)
        assertEquals(200 to true, act(old, o, "me").let { it.first to (it.second["twofactor"] as Map<*, *>)["required"] })
        assertEquals(403 to "twofactor", act(old, o, "log").let { it.first to it.second["error"] })
        assertEquals(403, act(old, o, "ban", "target" to "rude", "duration" to "1h").first)
        enrol(old, o)
        assertEquals(200, act(old, o, "log").first)
    }

    /** `just mod twofactor <name>`: the operator resets a lost device's two-factor, and the log says so. */
    @Test fun theOperatorResetsIt() {
        val mod = account("moddy", 1)
        enrol(mod, signIn(mod))
        val locked = signIn(mod)
        assertEquals(401, act(mod, locked, "me").first)
        assertEquals("moddy's two-factor is off and its passkeys are removed: its password signs it in, and it turns two-factor on again at the Account page.", Moderation.operate(mapOf("action" to "twofactor", "target" to "Moddy", "reason" to "lost phone")))
        val line = Moderation.log(1).single()
        assertEquals(listOf("operator", "twofactor", mod, 0L, "lost phone"), listOf(line["actor"], line["action"], line["target"], line["until"], line["reason"]))
        assertFalse(TwoFactor.on(mod))
        assertEquals(200, act(mod, locked, "me").first)
        enrol(mod, locked)
        assertThrows(Moderation.Refused::class.java) { Moderation.operate(mapOf("action" to "twofactor", "target" to "nobody")) }
    }
}
