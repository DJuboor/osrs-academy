package tests

import MockSession
import TestUtils
import core.auth.Auth
import core.auth.AuthResponse
import core.auth.ProductionAuthenticator
import core.auth.UserAccountInfo
import core.net.event.LoginReadEvent
import core.net.packet.IoBuffer
import core.storage.InMemoryStorageProvider
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.accounts.AccountAgents
import platform.accounts.AccountEmail
import platform.accounts.AgentRuns
import platform.accounts.Characters
import platform.accounts.Computers
import platform.accounts.LoginGuard
import platform.accounts.LoginKey
import platform.accounts.LoginTokens
import platform.accounts.McpTokens
import platform.accounts.OAuth
import platform.accounts.TwoFactor
import platform.accounts.WebSessions
import platform.agent.Agents
import platform.agent.Mcp
import platform.live.Access
import platform.live.Account
import platform.live.Guesses
import platform.live.Moderation
import platform.live.Staff
import platform.live.WorldPreset
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.sql.DriverManager

/**
 * Two-factor where a password signs in (platform.accounts.TwoFactor.signIn and game, Computers, platform.live.Account):
 * the code is asked after the right password, once a computer, at the game client's sign-in, the game port, the website
 * and an AI's sign-in; nobody without it notices; and the ways back in.
 */
class SignInCodeTest {
    companion object {
        init { TestUtils.preTestSetup() }
        private const val PW = "hunter22"
        private const val SERVER_KEY = 0x0102030405060708L
    }

    private val db = File.createTempFile("signincode", ".db")
    private val store = InMemoryStorageProvider()
    private val auth = ProductionAuthenticator().also { it.configureFor(store) }
    private val wasAuth = try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }
    private val wasStore = try { Auth.storageProvider } catch (e: UninitializedPropertyAccessException) { null }
    private val wasModeration = Moderation.connect
    private val wasStaff = WorldPreset.staffList
    private val wasGuards = listOf(LoginGuard.wrong, LoginGuard.tries, LoginGuard.ownTries)
    private val wasKey = TwoFactor.key
    private val names = ArrayList<String>()
    private val secrets = HashMap<String, ByteArray>()
    private var now = 1_800_000_000_000L
    private var addresses = 0
    private val from get() = "198.51.${addresses / 250}.${1 + addresses++ % 250}"
    @Volatile private var ticking = true
    private val ticker = Thread { while (ticking) { Agents.tick(); Thread.sleep(5) } }

    @BeforeEach fun fresh() {
        Auth.authenticator = auth; Auth.storageProvider = store
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Moderation.connect = LoginTokens.connect!!
        WorldPreset.staffList = { names.filter { store.getAccountInfo(it).rights > 0 }.map { mapOf("account" to it, "rights" to store.getAccountInfo(it).rights) } }
        WorldPreset.forgetGrants(); Staff.forgetRequire()
        TwoFactor.clock = { now }; TwoFactor.key = { "test key" }
        for (g in listOf<(Guesses) -> Unit>({ LoginGuard.wrong = it }, { LoginGuard.tries = it }, { LoginGuard.ownTries = it }, { McpTokens.guesses = it }, { McpTokens.targets = it },
            { Account.guesses = it }, { Account.asks = it }, { Account.asksNet = it }, { Account.perAccount = it }, { Account.confirms = it }, { Account.confirmsNet = it }, { Account.changes = it }))
            g(Guesses(1000, Int.MAX_VALUE, 600_000L))
        Access.trustedProxies = { "127.0.0.1" } // a request names its visitor as the TLS proxy does
        Mcp.start(0)
        Mcp.context("/api/login-token") { LoginTokens.handle(it) }
        Mcp.context("/api/characters") { Characters.handle(it) }
        Mcp.context("/api/mcp-token") { McpTokens.handle(it) }
        Mcp.context("/api/devices") { AgentRuns.device(it) }
        OAuth.routes { path, h -> Mcp.context(path) { ex -> h(ex) } }
        ticker.start()
    }

    @AfterEach fun back() {
        ticking = false; ticker.join()
        wasAuth?.let { Auth.authenticator = it }; wasStore?.let { Auth.storageProvider = it }
        LoginTokens.connect = null; Moderation.connect = wasModeration; WorldPreset.staffList = wasStaff
        LoginGuard.wrong = wasGuards[0]; LoginGuard.tries = wasGuards[1]; LoginGuard.ownTries = wasGuards[2]
        TwoFactor.clock = System::currentTimeMillis; TwoFactor.key = wasKey
        WorldPreset.forgetGrants(); Staff.forgetRequire()
        Access.trustedProxies = { "" }; OAuth.clear()
        db.delete()
    }

    private fun account(name: String, rights: Int = 0): String {
        assertTrue(auth.createAccountWith(UserAccountInfo.createDefault().also { it.username = name; it.password = PW; it.rights = rights }))
        names += name
        return name
    }

    /** [who]'s app's code now; each call is a step later, as a code works once. */
    private fun code(who: String): String { now += 30_000; return TwoFactor.code(secrets[who]!!, now / 30_000) }
    private fun session(who: String) = WebSessions.issue(who)!!

    /** [who] turns two-factor on at the Account page: the answer, with its recovery codes. */
    private fun enrol(who: String, session: String = session(who)): Map<String, Any?> {
        val begun = Account.beginTwoFactor(who, PW, from)
        assertEquals(200, begun.first, begun.toString())
        secrets[who] = TwoFactorTest.unbase32(begun.second["secret"] as String)
        val on = Account.confirmTwoFactor(who, session, code(who), "", "Firefox on Windows", from)
        assertEquals(200, on.first, on.toString())
        return on.second
    }
    @Suppress("UNCHECKED_CAST") private fun recovery(enrolled: Map<String, Any?>) = enrolled["codes"] as List<String>
    @Suppress("UNCHECKED_CAST") private fun computers(answer: Map<String, Any?>) = answer["computers"] as List<Map<String, Any?>>

    private fun post(path: String, body: String, type: String, address: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val c = URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false; c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("Content-Type", type); c.setRequestProperty("X-Forwarded-For", address); headers.forEach(c::setRequestProperty)
        c.outputStream.use { it.write(body.toByteArray()) }
        val status = c.responseCode
        return status to ((if (status < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "")
    }
    private fun json(path: String, vararg fields: Pair<String, Any?>, address: String = from): Pair<Int, Map<*, *>> =
        post(path, JSONValue.toJSONString(mapOf(*fields)), "application/json", address).let { (s, t) -> s to (JSONValue.parse(t) as Map<*, *>) }

    /** The game client's sign-in: a client that can ask for a code sends the field, empty before it has one. */
    private fun client(who: String, password: String = PW, code: String? = "", computer: String = "", address: String = from) =
        json("/api/login-token/password", "player" to who, "password" to password, "device" to "Mac OS X", *(if (code == null) emptyArray() else arrayOf("code" to code, "computer" to computer)), address = address)

    private class Client : MockSession("203.0.113.5") {
        val replies = ArrayList<Any>()
        override fun write(context: Any, instant: Boolean) { if (context !is IoBuffer) replies += context; super.write(context, instant) }
        override fun queue(buffer: ByteBuffer?) { buffer?.let { replies += it } }
        override fun isActive(): Boolean = !disconnected
    }

    /** The game port's whole login: the packet a client with [capabilities] sends, and the world's first reply (null: let in). */
    private fun port(who: String, password: String, capabilities: String = "PLC"): AuthResponse? {
        val plain = ByteArrayOutputStream()
        fun text(s: String) { plain.write(s.toByteArray(Charsets.ISO_8859_1)); plain.write(0) }
        plain.write(ByteBuffer.allocate(25).put(10).putInt(1).putInt(2).putLong(SERVER_KEY).putLong(core.tools.StringUtils.stringToLong(who)).array())
        text(password); text(""); text(""); text("0123456789abcdef0123456789abcdef"); text(capabilities)
        val sealed = BigInteger(plain.toByteArray()).modPow(BigInteger.valueOf(65537), LoginKey.key().modulus).toByteArray()
        // the fields before the block, as the load generator's login has them (LoginTests.aLoadGeneratorsLoginDecodes)
        val head = ("100125000002120001010102fd01f7" + "00".repeat(152)).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val bytes = head + byteArrayOf(sealed.size.toByte()) + sealed
        ByteBuffer.wrap(bytes).putShort(1, (bytes.size - 3).toShort())
        // a watch of a character that is not in the world: let in, its answer is that and nobody enters
        bytes[0] = platform.live.Watch.LOGIN.toByte()
        val c = Client().also { it.serverKey = SERVER_KEY; it.producer = core.net.producer.LoginEventProducer() }
        val buf = ByteBuffer.wrap(bytes)
        LoginReadEvent(c, buf).read(c, buf)
        val until = System.currentTimeMillis() + 10_000
        while (c.replies.isEmpty() && System.currentTimeMillis() < until) Thread.sleep(10)
        return (c.replies.single() as AuthResponse).takeIf { it != AuthResponse.NotInWorld }
    }

    /** An account without two-factor signs in as ever, on a client that can ask for a code and on one that cannot. */
    @Test fun anAccountWithoutItNoticesNothing() {
        account("plain")
        for (code in listOf("", null)) {
            val (status, answer) = client("plain", code = code)
            assertEquals(200, status)
            assertEquals(setOf("token", "account"), answer.keys, "nothing new in the answer")
            assertTrue(LoginTokens.check("plain", answer["token"].toString()))
        }
        for (caps in listOf("", "PL", "PLC")) assertNull(port("plain", PW, caps), caps)
        val site = Account.login("plain", PW, from)
        assertEquals(setOf("ok", "name", "email", "verified", "session"), site.second.keys)
        assertEquals(200, Account.setPassword("plain", PW, "newpass99", from).first)
    }

    /** A wrong password gets one answer, whether the account has two-factor, whether a code came with it, even the right one. */
    @Test fun theCodeIsAskedOnlyAfterTheRightPassword() {
        account("plain"); account("safe"); enrol("safe")
        for (code in listOf("", "123456", code("safe"))) {
            assertEquals(client("plain", "wrong", code), client("safe", "wrong", code))
            assertEquals(401, client("safe", "wrong", code).first)
            assertEquals(Account.login("plain", "wrong", from, code), Account.login("safe", "wrong", from, code))
        }
        assertEquals(AuthResponse.InvalidCredentials, port("safe", "wrong"))
        assertEquals(AuthResponse.InvalidCredentials, port("safe", "wrong\n" + code("safe")))
        // the right password, and only then
        val asked = client("safe")
        assertEquals(401 to "code", asked.first to asked.second["kind"])
        assertNull(asked.second["token"])
        assertEquals(401 to mapOf("error" to "code"), Account.login("safe", PW, from))
        assertEquals(AuthResponse.CodeNeeded, port("safe", PW))
    }

    /** The right code signs the client in, and that computer is not asked again, for this account only. */
    @Test fun aComputerGivesACodeOnce() {
        account("safe"); account("other"); enrol("safe"); enrol("other")
        val wrong = client("safe", code = "000000")
        assertEquals(401 to "code", wrong.first to wrong.second["kind"])
        val first = client("safe", code = code("safe"))
        assertEquals(200, first.first, first.toString())
        val computer = first.second["computer"].toString()
        assertTrue(Regex("[0-9A-Za-z]{32}").matches(computer))
        assertNull(port("safe", first.second["token"].toString()), "its Remember-me token is the game login")
        val again = client("safe", computer = computer)
        assertEquals(200, again.first, "the same computer, with the password alone")
        assertNull(again.second["computer"])
        assertEquals(401, client("safe").first, "another computer")
        assertEquals(401, client("other", computer = computer).first, "another account on this one")
        assertEquals(computer, client("other", code = code("other"), computer = computer).second["computer"], "one token a computer")
        // the website's browser the same way, and a recovery code in place of the app's
        val site = Account.login("safe", PW, from, code("safe"), "", "Safari on iPhone")
        assertEquals(200, site.first)
        assertEquals(200, Account.login("safe", PW, from, "", site.second["computer"].toString()).first)
        assertEquals(401, Account.login("safe", PW, from).first)
    }

    /** The game port: the code after the password, for a world whose sign-in is not private. */
    @Test fun theGamePortTakesTheCodeAfterThePassword() {
        account("safe"); enrol("safe")
        assertEquals(AuthResponse.CodeWrong, port("safe", "$PW\n000000"))
        val code = code("safe")
        assertNull(port("safe", "$PW\n$code"))
        assertEquals(AuthResponse.CodeWrong, port("safe", "$PW\n$code"), "once")
    }

    /** A client from before the code is told what to do: the sign-in says it, and the game port has it fetch its update. */
    @Test fun anOlderClientIsToldToUpdate() {
        account("safe"); enrol("safe")
        val (status, answer) = client("safe", code = null)
        assertEquals(403 to "update", status to answer["kind"])
        assertNull(answer["token"])
        assertTrue("Two-factor" in answer["error"].toString() && "update" in answer["error"].toString() && "Download page" in answer["error"].toString())
        assertTrue(answer["error"].toString().lines().all { it.length <= 48 }, "each line fits the login box")
        assertEquals(AuthResponse.Updated, port("safe", PW, "PL"))
        assertEquals(AuthResponse.Updated, port("safe", PW, ""))
        // and one that remembers the account still plays
        assertNull(port("safe", LoginTokens.issue("safe", "Mac OS X")!!, "PL"))
    }

    /** Five wrong codes of an account in ten minutes, wherever they are given: the game client, the game port, the website and an AI's sign-in share them. */
    @Test fun wrongCodesAreCountedTogether() {
        account("safe"); account("other"); enrol("safe"); enrol("other")
        assertEquals(401, client("safe", code = "000001").first)
        assertEquals(AuthResponse.CodeWrong, port("safe", "$PW\n000002"))
        assertEquals(401, Account.login("safe", PW, from, "000003").first)
        assertEquals(401, Account.setPassword("safe", PW, "newpass99", from, "000004").first)
        assertTrue("code is not right" in oauth("safe", "000005"))
        // the sixth is not checked, anywhere, though it is the right one
        val right = code("safe")
        assertEquals(429, client("safe", code = right).first)
        assertEquals(AuthResponse.TooManyIncorrectLogins, port("safe", "$PW\n$right"))
        assertEquals(429 to mapOf("error" to "code_wait"), Account.login("safe", PW, from, right))
        assertTrue("Too many wrong codes" in oauth("safe", right))
        assertTrue(TwoFactor.counted("safe", from) { 1 }.wait, "the staff portal's too")
        assertEquals(200, Account.login("other", PW, from, code("other")).first, "another account is not held back")
        // and they age out
        now += TwoFactor.WINDOW_MS
        assertEquals(200, client("safe", code = code("safe")).first)
    }

    /** Ten wrong codes from an address, over many accounts; fifty of an account in a day, over many addresses. A new password forgets an account's. */
    @Test fun wrongCodesAreCountedByAddressAndByTheDay() {
        LoginGuard.wrong = Guesses(1000, Int.MAX_VALUE, 600_000L)
        val all = (0..5).map { account("safe$it").also { n -> enrol(n) } }
        repeat(TwoFactor.PER_ADDRESS) { assertEquals(401, client(all[it % 5], code = "000000", address = "203.0.113.9").first) }
        assertEquals(429, client(all[5], code = code(all[5]), address = "203.0.113.9").first)
        assertEquals(200, client(all[5], code = code(all[5])).first, "from elsewhere")
        for (round in 1 until TwoFactor.PER_ACCOUNT_DAY / TwoFactor.PER_ACCOUNT) { now += TwoFactor.WINDOW_MS; repeat(TwoFactor.PER_ACCOUNT) { assertEquals(401, client(all[5], code = "000000").first) } }
        now += TwoFactor.WINDOW_MS
        repeat(TwoFactor.PER_ACCOUNT) { assertEquals(401, client(all[5], code = "000000").first) }
        now += TwoFactor.WINDOW_MS
        assertEquals(429, client(all[5], code = code(all[5])).first, "the day's")
        TwoFactor.forgive(all[5])
        assertEquals(200, client(all[5], code = code(all[5])).first)
    }

    /** Many wrong codes at once: no more than the account's five are checked. */
    @Test fun guessesAtOnceAreCountedToo() {
        account("safe"); enrol("safe")
        val checked = java.util.concurrent.atomic.AtomicInteger()
        (0 until 24).map { Thread { try { TwoFactor.counted<Any>("safe", from) { checked.incrementAndGet(); null } } catch (e: java.sql.SQLException) {} }.also { it.start() } }.forEach { it.join() }
        assertTrue(checked.get() <= TwoFactor.PER_ACCOUNT, "$checked checked")
    }

    /** A code works once, wherever it is given again, and a recovery code too; a phone a step off is let in, two steps is not. */
    @Test fun aCodeWorksOnceAndAStepOfSkewIsTaken() {
        account("safe"); val codes = recovery(enrol("safe"))
        val code = code("safe")
        assertEquals(200, Account.login("safe", PW, from, code).first)
        assertEquals(401, client("safe", code = code).first)
        assertEquals(AuthResponse.CodeWrong, port("safe", "$PW\n$code"))
        assertEquals(200, client("safe", code = codes[0]).first)
        assertEquals(401, Account.login("safe", PW, from, codes[0]).first)
        assertEquals(9, TwoFactor.left("safe"))
        now += 600_000
        fun at(step: Int) = TwoFactor.code(secrets["safe"]!!, now / 30_000 + step)
        for ((step, status) in listOf(-2 to 401, 2 to 401, -1 to 200, 1 to 200)) assertEquals(status, client("safe", code = at(step)).first, "$step steps off")
    }

    /** Turning it on signs nobody out: remembered computers, website sign-ins and a connected AI stay, until the player
     *  signs out everywhere else, which leaves the AI and this browser. */
    @Test fun whoIsSignedInStaysUntilSignedOutEverywhere() {
        account("safe")
        val game = LoginTokens.issue("safe", "Windows 11")!!; val ai = McpTokens.issue("safe", "Claude")!!
        val here = session("safe"); val elsewhere = session("safe")
        val on = enrol("safe", here)
        val browser = on["computer"].toString()
        assertNull(port("safe", game)); assertEquals("safe", McpTokens.account(ai)); assertEquals(200, Account.me("safe", elsewhere, from).first)
        assertEquals(200, Account.login("safe", PW, from, "", browser).first, "the browser that turned it on gave its code")

        val left = Account.act("signout_all", mapOf("name" to "safe", "session" to here, "computer" to browser), from)
        assertEquals(200, left.first)
        assertEquals(AuthResponse.InvalidCredentials, port("safe", game))
        assertEquals(401, Account.me("safe", elsewhere, from).first)
        assertEquals(listOf(true), computers(left.second).map { it["here"] })
        assertEquals(200, Account.me("safe", here, from).first)
        assertEquals("safe", McpTokens.account(ai), "a connected AI was let in by a sign-in")
    }

    /** The Account page lists every computer by name and time, never a token, and forgets them one by one. */
    @Test fun computersAreListedAndRemovedOneByOne() {
        account("safe")
        val before = LoginTokens.issue("safe", "Windows 11")!!
        val here = session("safe"); enrol("safe", here)
        val mac = client("safe", code = code("safe")).second
        fun page(action: String, id: String? = null) = Account.act(action, mapOf("name" to "safe", "session" to here, "id" to id), from).also { assertEquals(200, it.first, it.toString()) }.second
        val list = computers(page("security"))
        assertEquals(setOf("Windows 11", "Firefox on Windows", "Mac OS X"), list.map { it["name"] }.toSet())
        assertEquals(3, list.size, "the Mac's code and its Remember me are one computer")
        assertFalse(listOf(before, mac["token"], mac["computer"]).any { it.toString() in list.toString() })
        // kept as hashes
        val kept = DriverManager.getConnection("jdbc:sqlite:${db.path}").use { c -> listOf(Computers.TABLE, LoginTokens.TABLE, TwoFactor.CODES).joinToString { t -> c.createStatement().use { s -> s.executeQuery("SELECT hash FROM $t").use { r -> generateSequence { if (r.next()) r.getString(1) else null }.joinToString() } } } }
        assertFalse(listOf(before, mac["token"], mac["computer"]).any { it.toString() in kept })

        val after = computers(page("computer_remove", list.first { it["name"] == "Mac OS X" }["id"].toString()))
        assertEquals(setOf("Windows 11", "Firefox on Windows"), after.map { it["name"] }.toSet())
        assertEquals(AuthResponse.InvalidCredentials, port("safe", mac["token"].toString()), "its Remember me went with it")
        assertEquals(401, client("safe", computer = mac["computer"].toString()).first, "and it is asked for a code again")
        assertNull(port("safe", before), "the others stay")
        page("computer_remove", after.first { it["name"] == "Windows 11" }["id"].toString())
        assertEquals(AuthResponse.InvalidCredentials, port("safe", before))
        // another account's is not its to remove
        account("other"); val theirs = LoginTokens.issue("other", "theirs")!!
        page("computer_remove", Computers.hash(theirs).take(12))
        assertTrue(LoginTokens.check("other", theirs))
        assertNotEquals(mac["token"], mac["computer"])
    }

    /** Whatever takes the password takes a code after it: turning it off, a new password, the email, deleting. */
    @Test fun whatTakesThePasswordTakesACode() {
        account("safe"); enrol("safe")
        val asks: List<(String) -> Pair<Int, Map<String, Any?>>> = listOf({ c -> Account.dropTwoFactor("safe", PW, c, "", from) }, { c -> Account.setPassword("safe", PW, "newpass99", from, c) },
            { c -> Account.setEmail("safe", PW, "thief@example.org", from, code = c) }, { c -> Account.deleteCharacter("safe", PW, "safe@express", "safe", from, c) }, { c -> Account.deleteAccount("safe", PW, "safe", from, c) })
        for (ask in asks) { assertEquals(401 to "code", ask("").let { it.first to it.second["error"] }) }
        for (ask in asks.take(4)) assertEquals(401 to "code_wrong", ask("000000").let { it.first to it.second["error"] })
        assertTrue(TwoFactor.on("safe") && auth.checkPassword("safe", PW) && AccountEmail.of("safe") == null)
        // a sign-in's session alone does none of them, and the game's own command sends the player to the page
        assertEquals(401, Account.act("totp_off", mapOf("name" to "safe", "session" to session("safe")), from).first)
        assertEquals(200, Account.setPassword("safe", PW, "newpass99", from, code("safe")).first)
        assertTrue(TwoFactor.on("safe"), "a new password leaves it on")
        assertEquals(200, Account.dropTwoFactor("safe", "newpass99", code("safe"), "", from).first)
        assertFalse(TwoFactor.on("safe"))
        assertEquals(200, client("safe", "newpass99").first, "and the password alone signs in again")
    }

    /** A name with two-factor on joins another account only with its own code: on the website, the client and an AI's page. */
    @Test fun aProtectedNameJoinsAnAccountOnlyWithItsCode() {
        account("thief"); account("safe"); enrol("safe")
        val token = LoginTokens.issue("thief", "pc")!!
        fun attach(code: String) = Account.attach("thief", PW, "safe", PW, from, "", code)
        assertEquals(401 to "character_code", attach("").let { it.first to it.second["error"] })
        assertEquals(401 to "character_code_wrong", attach("000000").let { it.first to it.second["error"] })
        val inGame = json("/api/characters/link", "player" to "thief", "token" to token, "character" to "safe", "characterPassword" to PW)
        assertEquals(401, inGame.first)
        assertTrue("website's Account page" in inGame.second["error"].toString())
        assertEquals(401, json("/api/mcp-token/link", "player" to "thief", "password" to PW, "character" to "safe", "characterPassword" to PW).first)
        assertNull(McpTokens.ownerOf("safe"))
        assertEquals(200, attach(code("safe")).first)
        assertEquals("thief", McpTokens.ownerOf("safe"))

        // a character of a protected account is covered by the account's: its name asks for the account's code, and taking it off does too
        account("home"); enrol("home"); account("alt")
        assertEquals(401 to "code", Account.attach("home", PW, "alt", PW, from).let { it.first to it.second["error"] })
        assertEquals(200, Account.attach("home", PW, "alt", PW, from, code("home")).first)
        assertEquals(401, client("alt").first)
        assertEquals(AuthResponse.CodeNeeded, port("alt", PW))
        assertEquals(401, json("/api/mcp-token/unlink", "player" to "home", "password" to PW, "character" to "alt").first)
        assertEquals("home", McpTokens.ownerOf("alt"))
        assertEquals(true, json("/api/mcp-token/unlink", "player" to "home", "password" to PW, "character" to "alt", "code" to code("home")).second["unlinked"])
    }

    /** An AI is let in with a code: its sign-in, a machine approved in the game, a character handed to an agent. The
     *  token it has then keeps working. */
    @Test fun handingACharacterToAnAiTakesACode() {
        account("safe"); enrol("safe"); Characters.seen("safe")
        val here = session("safe"); AccountAgents.register("safe", "helper")
        val character = AccountAgents.playerCharacters("safe").single()
        fun give(code: String) = Account.act("agent_give", mapOf("name" to "safe", "session" to here, "character" to character, "agent" to "helper", "code" to code), from)
        assertEquals(401 to "code", give("").let { it.first to it.second["error"] })
        assertEquals(listOf(character), AccountAgents.playerCharacters("safe"))
        assertEquals(401, json("/api/mcp-token/give", "player" to "safe", "password" to PW, "character" to character, "agent" to "helper").first)
        assertEquals(200, give(code("safe")).first)
        assertEquals(listOf(character), AccountAgents.agentCharacters("safe", "helper"))

        // the AI page's list takes a code once, and its session from then
        assertEquals("code", json("/api/mcp-token/list", "player" to "safe", "password" to PW).second["kind"])
        val listed = json("/api/mcp-token/list", "player" to "safe", "password" to PW, "code" to code("safe"))
        assertEquals(200, listed.first)
        assertEquals(200, json("/api/mcp-token/list", "player" to "safe", "password" to PW, "session" to listed.second["session"]).first)
        // the game client's own key lists them too, and is given no sign-in whatever it sends as a code
        TestUtils.getMockPlayer("safe").use { p ->
            p.session.loginSecret = "0123456789abcdef0123456789abcdef"
            val headers = mapOf(Access.KEY_HEADER to Access.issue(p), Access.LOGIN_HEADER to p.session.loginSecret)
            val (status, text) = post("/api/mcp-token/list", JSONValue.toJSONString(mapOf("player" to "safe", "code" to "000000")), "application/json", from, headers)
            assertEquals(200, status, text)
            assertFalse("\"session\"" in text, text)
            Access.revoke(p)
        }
        assertTrue("Two-factor code" in oauth("safe", null) && "Allow" in oauth("safe", code("safe")))
    }

    /** A machine's code typed in the game lets it in for an account without two-factor; with it on, the game sends the
     *  player to the page that asks for the code. A no needs none. */
    @Test fun approvingAMachineInTheGameTakesTheSignInPage() {
        account("plain"); account("safe"); enrol("safe")
        fun begun() = (JSONValue.parse(post("/device_authorization", "client_id=${OAuth.AGENT}&scope=agents", "application/x-www-form-urlencoded", from).second) as Map<*, *>)["user_code"].toString()
        fun decide(who: String, what: String, code: String) = json("/api/devices/$what", "player" to who, "password" to PW, "code" to code)
        assertEquals(200, decide("plain", "approve", begun()).first)
        val waiting = begun()
        val refused = decide("safe", "approve", waiting)
        assertEquals(401, refused.first)
        assertTrue("open the address your machine shows" in refused.second["error"].toString())
        assertEquals(200, decide("safe", "deny", waiting).first, "and it was not let in: it still waited")
    }

    /** The game's own password command sends a player with two-factor on to the page that asks for a code. */
    @Test fun theGamesPasswordCommandChangesNoProtectedPassword() {
        account("safe"); enrol("safe")
        core.game.system.command.sets.SystemCommandSet().defineCommands()
        TestUtils.getMockPlayer("safe").use { p ->
            p.details.rights = core.game.node.entity.player.info.Rights.ADMINISTRATOR // a command's rank is another test's
            assertThrows(IllegalStateException::class.java) { core.game.system.command.CommandMapping.get("resetpassword")!!.attemptHandling(p, arrayOf("resetpassword")) }
        }
        assertTrue(auth.checkPassword("safe", PW))
    }

    /** Signs [who] in at an AI's sign-in page, with [code] unless null: the page it lands on. */
    private fun oauth(who: String, code: String?): String {
        fun form(vararg f: Pair<String, String>) = f.joinToString("&") { "${it.first}=${URLEncoder.encode(it.second, "UTF-8")}" }
        fun step(path: String, vararg f: Pair<String, String>) = post(path, form(*f), "application/x-www-form-urlencoded", from).second
        val user = (JSONValue.parse(step("/device_authorization", "client_id" to OAuth.AGENT)) as Map<*, *>)["user_code"].toString()
        val request = Regex("name=\"request\" value=\"([^\"]+)\"").find(step("/device", "user_code" to user))!!.groupValues[1]
        val asked = step("/device", "request" to request, "action" to "signin", "username" to who, "password" to PW)
        return if (code == null) asked else step("/device", "request" to request, "action" to "code", "code" to code)
    }

    /** The app and the codes lost: a mailed reset may ask for two-factor to go, three days on, with a mail that says so;
     *  a code given meanwhile keeps it; staff's goes by the operator only. */
    @Test fun aLostAppIsRecoveredByEmailAfterAWait() {
        account("safe"); enrol("safe")
        AccountEmail.set("safe", "safe@example.org", now); AccountEmail.proven("safe", "safe@example.org", now)
        @Suppress("UNCHECKED_CAST") fun mails(a: Pair<Int, Map<String, Any?>>) = a.second["mail"] as List<Map<String, Any?>>
        fun link() = mails(Account.forgot("safe", from, now)).single()["token"].toString()
        // a reset alone changes the password and leaves two-factor
        val first = link()
        assertEquals(listOf(true, true), Account.link(first, from, now).second.let { listOf(it["twofactor"], it["lost"]) })
        val plain = Account.reset(first, "newpass99", from, now)
        assertNull(plain.second["off"])
        assertEquals(401, client("safe", "newpass99").first)
        // with the app lost: the wait begins, the mail names its end, and a second ask does not shorten or lengthen it
        val asked = Account.reset(link(), "newpass98", from, now, lost = true)
        val end = now + TwoFactor.OFF_MS
        assertEquals(end, asked.second["off"])
        assertEquals(listOf("safe@example.org", "totp_lost", end), mails(asked).single { it["kind"] == "totp_lost" }.let { listOf(it["to"], it["kind"], it["when"]) })
        now += 60_000
        assertEquals(end, Account.reset(link(), "newpass97", from, now, lost = true).second["off"])
        assertEquals(401, client("safe", "newpass97").first, "still on while it waits")
        // its owner signs in with the app: it stays
        assertEquals(200, client("safe", "newpass97", code("safe")).first)
        now = end + 1
        assertTrue(TwoFactor.on("safe"))
        // and with no one to stop it, it goes
        Account.reset(link(), "newpass96", from, now, lost = true)
        now += TwoFactor.OFF_MS - 1
        assertEquals(401, client("safe", "newpass96").first)
        now += 2
        assertEquals(200, client("safe", "newpass96").first)
        assertFalse(TwoFactor.on("safe"))

        account("mod", 1); enrol("mod")
        AccountEmail.set("mod", "mod@example.org", now); AccountEmail.proven("mod", "mod@example.org", now)
        val staff = mails(Account.forgot("mod", from, now)).single()["token"].toString()
        assertEquals(false, Account.link(staff, from, now).second["lost"])
        assertNull(Account.reset(staff, "newpass99", from, now, lost = true).second["off"])
        assertNull(TwoFactor.offAt("mod"))
        // the operator's command is the way back in when everything is lost
        assertTrue("off" in Moderation.operate(mapOf("action" to "twofactor", "target" to "mod")).toString())
        assertEquals(200, client("mod", "newpass99").first)
    }

    /** The switch that requires it of staff: off at first, says what it does, goes on only when nobody is shut out, and
     *  then holds. */
    @Test fun theStaffSwitchIsOffAndShutsNobodyOut() {
        account("boss"); Moderation.record(Moderation.By.OPERATOR, "owner", "boss", 1, ""); WorldPreset.forgetGrants()
        account("mod", 1); account("plain")
        fun switch(want: String) = Moderation.operate(mapOf("action" to "twofactor_staff", "target" to want)).toString()
        assertFalse(Staff.required())
        assertEquals(200, client("mod").first)
        val said = switch("")
        assertTrue("not required" in said && "boss, mod" in said && "Account page" in said, said)
        enrol("boss")
        assertTrue("mod" in assertThrows(Moderation.Refused::class.java) { switch("on") }.message!!)
        assertFalse(Staff.required())
        enrol("mod")
        assertTrue("is required" in switch("on"))
        assertEquals(409, Account.dropTwoFactor("mod", PW, code("mod"), "", from).first, "staff cannot turn it off")
        assertEquals(200, client("plain").first, "players are asked nothing")
        // one the operator reset turns it on again on the Account page, and nowhere else first
        Moderation.operate(mapOf("action" to "twofactor", "target" to "mod"))
        for (code in listOf("", null)) assertEquals(403 to LoginTokens.STAFF, client("mod", code = code).let { it.first to it.second["error"] })
        assertEquals(AuthResponse.AccountLocked, port("mod", PW))
        assertTrue("Staff accounts need two-factor" in oauth("mod", null))
        val page = Account.login("mod", PW, from)
        assertEquals(200, page.first)
        enrol("mod", page.second["session"].toString())
        assertEquals(200, client("mod", code = code("mod")).first)
        switch("off")
        assertFalse(Staff.required())
    }

    /** No code, secret, recovery code or token is written to the world's output, right or wrong, nor kept as text. */
    @Test fun nothingOfItIsLogged() {
        val out = ByteArrayOutputStream(); val (wasOut, wasErr) = System.out to System.err
        val said = ArrayList<String>()
        System.setOut(PrintStream(out, true)); System.setErr(PrintStream(out, true))
        try {
            account("safe"); val on = enrol("safe")
            said += recovery(on); said += on["computer"].toString(); said += TwoFactor.base32(secrets["safe"]!!)
            for (c in listOf("918273", code("safe"))) {
                said += c
                client("safe", code = c).second.let { a -> listOf("token", "computer").forEach { k -> a[k]?.let { said += it.toString() } } }
                port("safe", "$PW\n$c"); oauth("safe", c)
            }
            TwoFactor.key = { "another key" } // a secret that does not open is no reason to print it
            port("safe", "$PW\n" + code("safe").also { said += it })
        } finally { System.setOut(wasOut); System.setErr(wasErr) }
        val text = out.toString()
        for (s in said) assertFalse(s in text, "a secret of ${s.length} characters is in the output")
        val rows = db.readBytes().toString(Charsets.ISO_8859_1)
        for (s in said.filter { it.length > 6 }) assertFalse(s in rows, "a secret of ${s.length} characters is in the database")
        assertNotNull(Moderation.log(5))
    }
}
