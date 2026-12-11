package core.live

import MockSession
import TestUtils
import core.auth.Auth
import core.auth.AuthResponse
import core.auth.ProductionAuthenticator
import core.storage.InMemoryStorageProvider
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.accounts.AccountEmail
import platform.accounts.LoginGuard
import platform.accounts.LoginTokens
import platform.accounts.McpTokens
import platform.agent.Agents
import platform.agent.Mcp
import platform.live.Account
import platform.live.Guesses
import platform.live.Live
import platform.live.Moderation
import platform.live.Signup
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.sql.DriverManager

/** An account's optional email and password recovery by a mailed link (platform.live.Account, platform.accounts.AccountEmail). */
class AccountRecoveryTest {
    companion object {
        init { TestUtils.preTestSetup() }
        val served: Unit by lazy { Live.register(); Mcp.start(0); platform.agent.AgentLayer().startup() }
        private var n = 0
    }

    private val db = File.createTempFile("recovery", ".db").also { it.deleteOnExit() }
    private val store = InMemoryStorageProvider()
    private val auth = ProductionAuthenticator().also { it.configureFor(store) }
    private val was = try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }
    private val wasModeration = Moderation.connect
    private val wasWrong = LoginGuard.wrong
    private val T = 1_800_000_000_000L
    private val from: String get() = "198.51.100.${n++ % 250}"

    @BeforeEach fun fresh() {
        Auth.authenticator = auth
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Moderation.connect = LoginTokens.connect!!
        LoginGuard.wrong = Guesses(LoginGuard.PER_ADDRESS, Int.MAX_VALUE, LoginGuard.WINDOW_MS)
        LoginGuard.tries = Guesses(LoginGuard.PER_ACCOUNT, Int.MAX_VALUE, LoginGuard.WINDOW_MS); LoginGuard.ownTries = Guesses(LoginGuard.PER_KNOWN_ADDRESS, Int.MAX_VALUE, LoginGuard.WINDOW_MS)
        Signup.hourly = Guesses(Int.MAX_VALUE, Signup.HOURLY, 3_600_000L); Signup.asks = Guesses(30, Int.MAX_VALUE, 60_000L)
        Account.asks = Guesses(5, Int.MAX_VALUE, 3_600_000L); Account.asksNet = Guesses(20, Int.MAX_VALUE, 3_600_000L); Account.perAccount = Guesses(3, Int.MAX_VALUE, 3_600_000L)
        Account.guesses = Guesses(10, Int.MAX_VALUE, 600_000L); Account.changes = Guesses(5, Int.MAX_VALUE, 3_600_000L)
        Account.confirms = Guesses(3, Int.MAX_VALUE, 86_400_000L); Account.confirmsNet = Guesses(5, Int.MAX_VALUE, 86_400_000L)
    }

    @AfterEach fun back() {
        was?.let { Auth.authenticator = it }
        LoginTokens.connect = null; Moderation.connect = wasModeration; LoginGuard.wrong = wasWrong
        db.delete()
    }

    /** An account made on the website, with [email] when given, confirmed; its name. */
    private fun account(name: String, email: String = ""): String {
        val made = Signup.create(name, "hunter22", from, email)
        assertEquals(201, made.first)
        if (email.isNotEmpty()) assertEquals(200, Account.confirm(mails(made).single()["token"] as String, from).first)
        return name
    }

    @Suppress("UNCHECKED_CAST")
    private fun mails(answer: Pair<Int, Map<String, Any?>>) = (answer.second["mail"] as? List<Map<String, Any?>>) ?: emptyList()
    private fun rows(sql: String): List<String> = DriverManager.getConnection("jdbc:sqlite:${db.path}").use { c ->
        c.createStatement().use { s -> s.executeQuery(sql).use { r -> generateSequence { if (r.next()) r.getString(1) else null }.toList() } }
    }
    /** A reset link for [name], asked at [now]. */
    private fun resetLink(name: String, now: Long = T): String = mails(Account.forgot(name, from, now)).single()["token"] as String

    /** A banned account's sign-in on the website says the ban's reason and when it ends (the game's login answer is one
     *  byte and sends the player there); a player's own AI's login gets the same in its error. */
    @Test fun aBansReasonAndEndAreSaidToTheAccountsSignInAndItsAi() {
        val wasStore = try { Auth.storageProvider } catch (e: UninitializedPropertyAccessException) { null }
        Auth.storageProvider = store
        try {
            val name = account("banned${n++}")
            assertNull(Account.login(name, "hunter22", from).second["ban"], "not banned: nothing said")
            Moderation.ban(Moderation.By.OPERATOR, name, 2 * 86_400_000L, "gold selling")
            @Suppress("UNCHECKED_CAST") val ban = Account.login(name, "hunter22", from).second["ban"] as Map<String, Any?>
            assertEquals("gold selling", ban["reason"])
            assertEquals(store.getAccountInfo(name).banEndTime, ban["until"])
            val line = Moderation.banLine(name)
            assertTrue(line.startsWith("this account is banned until ") && line.endsWith("UTC: gold selling"), line)
            Moderation.ban(Moderation.By.OPERATOR, name, Moderation.PERMANENT_MS, "")
            assertEquals(0L, (Account.login(name, "hunter22", from).second["ban"] as Map<*, *>)["until"], "a permanent ban has no end")
            assertEquals("this account is banned permanently", Moderation.banLine(name))
        } finally { wasStore?.let { Auth.storageProvider = it } }
    }

    @Test fun anEmailIsSavedAtSignupConfirmedChangedAndDeleted() {
        // When a visitor signs up with an address, Then it is kept lower case, unconfirmed, and its confirmation is to be mailed there
        val made = Signup.create("mailer", "hunter22", from, " Mailer@Example.ORG ")
        assertEquals(201, made.first)
        val confirm = mails(made).single()
        assertEquals(listOf("mailer@example.org", "confirm", "mailer"), listOf(confirm["to"], confirm["kind"], confirm["name"]))
        val signedIn = Account.login("Mailer", "hunter22", from)
        assertEquals(200 to mapOf("ok" to true, "name" to "mailer", "email" to "mailer@example.org", "verified" to false), signedIn.first to (signedIn.second - "session"))
        assertTrue(signedIn.second["session"].toString().length == 64, "a sign-in carries the website's session (WebSessions)")
        // And an address that is not one makes no account
        assertEquals(400 to mapOf("error" to "email"), Signup.create("mailer2", "hunter22", from, "not an address"))
        assertFalse(store.checkUsernameTaken("mailer2"))
        // When the link is opened, Then the address is confirmed, once
        assertEquals(200, Account.confirm(confirm["token"] as String, from).first)
        assertEquals(true, Account.login("mailer", "hunter22", from).second["verified"])
        assertEquals(400 to mapOf("error" to "link"), Account.confirm(confirm["token"] as String, from))
        // When its owner changes it, Then the new one waits for its own confirmation and the old one is told
        val moved = Account.setEmail("mailer", "hunter22", "new@example.org", from)
        assertEquals(listOf(200, "new@example.org", false), listOf(moved.first, moved.second["email"], moved.second["verified"]))
        assertEquals(listOf("new@example.org" to "confirm", "mailer@example.org" to "changed"), mails(moved).map { it["to"] to it["kind"] })
        assertNull(mails(moved)[1]["token"])
        // And only with the account's password, and only to something that looks like an address
        assertEquals(401 to mapOf("error" to "login"), Account.setEmail("mailer", "hunter23", "thief@example.org", from))
        assertEquals(400 to mapOf("error" to "email"), Account.setEmail("mailer", "hunter22", "nope", from))
        // When it is deleted, Then nothing is kept and its links are gone; the address it had was never proven, so it is not told
        val gone = Account.setEmail("mailer", "hunter22", "", from)
        assertEquals("" to emptyList<Any?>(), gone.second["email"] to mails(gone).map { it["to"] to it["kind"] })
        assertEquals(emptyList<String>(), rows("SELECT account FROM ${AccountEmail.TABLE}") + rows("SELECT account FROM ${AccountEmail.LINKS}"))
        assertEquals(400 to mapOf("error" to "link"), Account.confirm(mails(moved)[0]["token"] as String, from))
    }

    @Test fun aResetLinkIsSingleUseExpiresAndIsKeptOnlyAsItsHash() {
        account("forgetful", "f@example.org")
        Account.perAccount = Guesses(100, Int.MAX_VALUE, 3_600_000L)
        // When a reset is asked for, Then the link is 32 random bytes and the database holds only its hash
        val sent = mails(Account.forgot("Forgetful", from, T)).single()
        val token = sent["token"] as String
        assertEquals(listOf("f@example.org", "reset", "forgetful"), listOf(sent["to"], sent["kind"], sent["name"]))
        assertEquals(32, java.util.Base64.getUrlDecoder().decode(token).size)
        val kept = rows("SELECT hash FROM ${AccountEmail.LINKS} WHERE kind = 'reset'").single()
        assertTrue(kept.length == 64 && kept != token && rows("SELECT account || kind || email FROM ${AccountEmail.LINKS}").none { token in it })
        assertEquals(200 to mapOf("ok" to true, "name" to "forgetful"), Account.link(token, from, T))
        // And a password the game would refuse leaves the link to try again with
        assertEquals(400 to mapOf("error" to "password_length"), Account.reset(token, "abc", from, T))
        assertEquals(400 to mapOf("error" to "password_name"), Account.reset(token, "forgetful", from, T))
        // When it is used, Then the game takes the new password and not the old, hashed as any password, and the address is proven
        assertEquals(200, Account.reset(token, "newpass99", from, T + 60_000).first)
        assertEquals(AuthResponse.Success, auth.checkLogin("forgetful", "newpass99").first)
        assertEquals(AuthResponse.InvalidCredentials, auth.checkLogin("forgetful", "hunter22").first)
        assertFalse(store.getAccountInfo("forgetful").password.contains("newpass99"))
        assertEquals(true, Account.login("forgetful", "newpass99", from).second["verified"])
        // And never a second time
        assertEquals(400 to mapOf("error" to "link"), Account.reset(token, "another11", from, T + 61_000))
        assertEquals(AuthResponse.Success, auth.checkLogin("forgetful", "newpass99").first)
        // An account has one live link: a new one ends the last
        val first = resetLink("forgetful", T)
        val second = resetLink("forgetful", T + 1000)
        assertNotEquals(first, second)
        assertEquals(400, Account.reset(first, "another11", from, T + 2000).first)
        // And a link is good for 30 minutes
        assertEquals(400 to mapOf("error" to "link"), Account.reset(second, "another11", from, T + 1000 + AccountEmail.RESET_MS))
        assertEquals(200, Account.reset(resetLink("forgetful", T), "another11", from, T + AccountEmail.RESET_MS - 1).first)
    }

    @Test fun aNewPasswordEndsTheAccountsTokensLinksAndSessions() {
        served
        for ((name, how) in listOf<Pair<String, (String) -> Int>>(
            "recreset" to { name: String -> Account.reset(resetLink(name), "newpass99", from, T).first },
            "recchange" to { name: String -> Account.setPassword(name, "hunter22", "newpass99", from).first })) {
            // Given an account with a remembered device, a token given to an AI, a reset link in the mail, and its player in the world
            account(name, "$name@example.org")
            val remembered = LoginTokens.issue(name, "Mac OS X")!!
            val ai = McpTokens.issue(name, "my ai")!!
            val stale = resetLink(name, T - 1000)
            TestUtils.getMockPlayer(name).use { p ->
                assertTrue(LoginTokens.check(name, remembered)); assertEquals(name, McpTokens.account(ai))
                // When its password is reset by a link, or changed on the Account page
                assertEquals(200, how(name))
                Agents.tick()
                // Then neither token opens it, no older link resets it, and the session is closed
                assertFalse(LoginTokens.check(name, remembered), name)
                assertNull(McpTokens.account(ai), name)
                assertEquals(400, Account.reset(stale, "another11", from, T).first, name)
                assertTrue((p.details.session as MockSession).disconnected, name)
                // And the other worlds of the group are told to close theirs
                assertEquals(listOf("kick"), rows("SELECT action FROM ${Moderation.LOG} WHERE target = '$name'"))
            }
        }
    }

    @Test fun askingForAResetSaysTheSameOfEveryAccount() {
        account("hasmail", "shared@example.org"); account("alsomail", "shared@example.org"); account("nomail")
        // When a reset is asked for an account with no address and for no account at all, Then the answers are the same: nothing to mail
        val none = 200 to mapOf("ok" to true, "mail" to emptyList<Any>())
        assertEquals(none, Account.forgot("nomail", from, T))
        assertEquals(none, Account.forgot("nobody_here", from, T))
        assertEquals(none, Account.forgot("nobody@example.org", from, T))
        assertEquals(none, Account.forgot("", from, T))
        // And an address its owner never confirmed is never mailed a reset (anyone can type anyone's address at signup)
        assertEquals(201, Signup.create("unproven", "hunter22", from, "victim@example.org").first)
        assertEquals(none, Account.forgot("unproven", from, T))
        assertEquals(none, Account.forgot("victim@example.org", from, T))
        assertFalse(store.checkUsernameTaken("nobody_here"), "asking makes no account")
        // And for an account with one the answer differs only in what the website is to mail, which no visitor sees
        val some = Account.forgot("hasmail", from, T)
        assertEquals(none.first to none.second - "mail", some.first to some.second - "mail")
        // An address names every account that carries it: a link each, by name
        assertEquals(listOf("alsomail", "hasmail"), mails(Account.forgot("Shared@Example.org", from, T)).map { it["name"] })
        // And a wrong password says the same of an account that exists and one that does not
        assertEquals(Account.login("nomail", "wrongpass", from), Account.login("nobody_here", "wrongpass", from))
    }

    @Test fun resetsLinksPasswordsAndChangesAreLimited() {
        account("limited", "l@example.org")
        val home = "192.0.2.50" // its owner has signed in from here
        assertEquals(200, Account.login("limited", "hunter22", home).first)
        // An address asks for five resets an hour: its sixth is refused whoever it names
        val one = "203.0.113.1"
        repeat(5) { assertEquals(200, Account.forgot("someone$it", one, T).first) }
        assertEquals(429 to mapOf("error" to "limit"), Account.forgot("limited", one, T))
        // An account is mailed three links an hour, from however many addresses; past that the answer is the same and nothing is mailed
        repeat(3) { assertEquals(1, mails(Account.forgot("limited", "203.0.113.1$it", T)).size) }
        assertEquals(200 to mapOf("ok" to true, "mail" to emptyList<Any>()), Account.forgot("Limited", "203.0.113.20", T))
        // Ten wrong links from an address, and its next is refused before it is looked at
        val guesser = "203.0.113.2"
        val real = resetLink("someoneelse".also { account(it, "s@example.org") })
        repeat(10) { assertEquals(400, Account.reset("guess$it", "newpass99", guesser, T).first) }
        assertEquals(429, Account.reset(real, "newpass99", guesser, T).first)
        assertEquals(429, Account.confirm(real, guesser, T).first)
        assertEquals(200, Account.link(real, from, T).first, "the link itself still stands")
        // Wrong passwords count with the game's logins: ten from an address, then even the right one waits
        val cracker = "203.0.113.3"
        repeat(LoginGuard.PER_ADDRESS) { assertEquals(401, Account.login("limited", "wrong$it", cracker).first) }
        assertEquals(429, Account.login("limited", "hunter22", cracker).first)
        assertEquals(429, Account.setPassword("limited", "hunter22", "newpass99", cracker).first)
        // An account's address changes five times an hour
        Account.confirms = Guesses(100, Int.MAX_VALUE, 86_400_000L)
        repeat(5) { assertEquals(200, Account.setEmail("limited", "hunter22", "l$it@example.org", home).first) }
        assertEquals(429, Account.setEmail("limited", "hunter22", "l9@example.org", home).first)
    }

    /** Confirmations are what anyone can have the site mail: three an account and five an address a day. The notices go
     *  only to an address its owner proved, a session alone never sets the address, and an address is one plain recipient. */
    @Test fun confirmationsAreCappedAndNoticesGoOnlyToAProvenAddress() {
        // An account is mailed three confirmations a day: its fourth new address is refused and not kept
        account("capped")
        repeat(3) { assertEquals("confirm", mails(Account.setEmail("capped", "hunter22", "c$it@example.org", from)).single()["kind"]) }
        assertEquals(429 to mapOf("error" to "limit"), Account.setEmail("capped", "hunter22", "c9@example.org", from))
        assertEquals("c2@example.org", AccountEmail.of("capped")?.email)
        // And one address has five mailed a day, over however many accounts; a signup it asks with an address makes nothing
        val one = "203.0.113.77"
        (0..5).forEach { account("net$it") }
        repeat(5) { assertEquals(200, Account.setEmail("net$it", "hunter22", "n$it@example.org", one).first) }
        assertEquals(429, Account.setEmail("net5", "hunter22", "n5@example.org", one).first)
        assertEquals(429 to mapOf("error" to "limit"), Signup.create("netsix", "hunter22", one, "n6@example.org"))
        assertFalse(store.checkUsernameTaken("netsix"))
        // An address typed at signup and never proven is told nothing: not a new password, a change or a deletion
        assertEquals(201, Signup.create("unproven", "hunter22", from, "victim@example.org").first)
        assertEquals(emptyList<Any?>(), mails(Account.setPassword("unproven", "hunter22", "newpass99", from)))
        assertEquals(listOf("confirm"), mails(Account.setEmail("unproven", "newpass99", "mine@example.org", from)).map { it["kind"] })
        // While a proven one is told of each
        account("proven", "p@example.org")
        assertEquals(listOf("p@example.org" to "password"), mails(Account.setPassword("proven", "hunter22", "newpass99", from)).map { it["to"] to it["kind"] })
        assertEquals("p@example.org" to "removed", mails(Account.setEmail("proven", "newpass99", "", from)).single().let { it["to"] to it["kind"] })
        // A sign-in's session is no password for the address a reset goes to
        val session = Account.login("proven", "newpass99", from).second["session"] as String
        assertEquals(401 to mapOf("error" to "login"), Account.setEmail("proven", "", "thief@example.org", from))
        assertEquals(200, Account.me("proven", session, from).first, "the session still stands for the everyday actions")
        // And an address is one plain recipient: no list, name or quoted part
        for (bad in listOf("x,victim@example.org", "Me <v@example.org>", "\"a b\"@example.org", "a@b@example.org")) assertFalse(AccountEmail.valid(bad), bad)
        assertTrue(AccountEmail.valid("first.last+rs@example.org"))
    }

    /** Guesses at one account count by account, from however many addresses; the owner's own address keeps a budget
     *  of its own, so a guesser slows strangers down and never locks the owner out. */
    @Test fun guessesAtOneAccountSlowStrangersButNeverItsOwner() {
        account("target")
        val home = "192.0.2.60"
        assertEquals(200, Account.login("target", "hunter22", home).first)
        repeat(LoginGuard.PER_ACCOUNT - 1) { assertEquals(401, Account.login("target", "wrong", "10.9.$it.1").first) }
        assertEquals(429, Account.login("target", "hunter22", "10.9.200.1").first, "a new address waits, right password and all")
        assertEquals(200, Account.login("target", "hunter22", home).first, "its owner at home does not")
    }

    /** No few addresses close resets for everyone, and an account's spellings are one account. */
    @Test fun resetLimitsAreByAddressNetworkAndAccountNeverOnEveryone() {
        account("foo_bar", "f@example.org")
        // Sixty networks asking five times each (the old cap on everyone was 300) leave the next player's reset standing
        for (n in 0 until 60) repeat(5) { Account.forgot("nobody$it", "10.$n.0.$it", T) }
        assertEquals(1, mails(Account.forgot("foo_bar", "192.0.2.1", T)).size)
        // An account is mailed three links an hour however its name is spelt
        assertEquals(1, mails(Account.forgot("Foo Bar", "192.0.2.2", T)).size)
        assertEquals(1, mails(Account.forgot("foo_b|ar", "192.0.2.3", T)).size)
        assertEquals(0, mails(Account.forgot(" FOO_BAR ", "192.0.2.4", T)).size, "the fourth, spelt otherwise again")
        // One network asks twenty times an hour from however many of its addresses
        repeat(20 - 4) { assertEquals(200, Account.forgot("nobody", "192.0.2.${10 + it}", T).first) }
        assertEquals(429, Account.forgot("nobody", "192.0.2.99", T).first)
        assertEquals(200, Account.forgot("nobody", "192.0.3.1", T).first, "the next network is not")
    }

    @Test fun theRoutesAnswerOnlyTheWebsitesTokenAndAWorldWithoutADatabaseSaysSo() {
        served
        account("routed", "r@example.org")
        val file = File.createTempFile("signup", ".token").apply { writeText("w3bsite\n") }
        val wasFile = Signup.file
        fun post(path: String, body: String, token: String? = "w3bsite"): Pair<Int, Map<*, *>> {
            val c = URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as HttpURLConnection
            token?.let { c.setRequestProperty(Signup.HEADER, it) }
            c.requestMethod = "POST"; c.doOutput = true
            c.outputStream.use { it.write(body.toByteArray()) }
            val text = (if (c.responseCode < 400) c.inputStream else c.errorStream).readBytes().decodeToString()
            return c.responseCode to (org.json.simple.JSONValue.parse(text) as Map<*, *>)
        }
        try {
            Signup.file = { file }
            // Given the website's token, Then a request without it or with another is refused and nothing is made
            assertEquals(403, post("/api/account/forgot", """{"account":"routed","address":"198.51.100.250"}""", null).first)
            assertEquals(403, post("/api/account/login", """{"name":"routed","password":"hunter22"}""", "guess").first)
            assertEquals(emptyList<String>(), rows("SELECT hash FROM ${AccountEmail.LINKS} WHERE kind = 'reset'"))
            // And with it the pages' actions answer
            assertEquals(200 to "r@example.org", post("/api/account/login", """{"name":"Routed","password":"hunter22","address":"198.51.100.250"}""").let { it.first to it.second["email"] })
            val sent = post("/api/account/forgot", """{"account":"routed","address":"198.51.100.250"}""")
            val token = ((sent.second["mail"] as List<*>).single() as Map<*, *>)["token"]
            assertEquals(200 to "routed", post("/api/account/link", """{"token":"$token","address":"198.51.100.250"}""").let { it.first to it.second["name"] })
            assertEquals(200, post("/api/account/reset", """{"token":"$token","password":"newpass99","address":"198.51.100.250"}""").first)
            assertEquals(AuthResponse.Success, auth.checkLogin("routed", "newpass99").first)
            assertEquals(404, post("/api/account/other", "{}").first)
            // A world that keeps no account database keeps no addresses: recovery is closed, said so, and sign-up still works
            LoginTokens.connect = null
            assertEquals(503 to "closed", post("/api/account/forgot", """{"account":"routed","address":"198.51.100.250"}""").let { it.first to it.second["error"] })
            assertEquals(201 to mapOf("ok" to true, "name" to "nodb"), Signup.create("nodb", "hunter22", from, "n@example.org"))
        } finally { Signup.file = wasFile; file.delete() }
    }
}
