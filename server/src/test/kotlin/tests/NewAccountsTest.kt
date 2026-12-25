package tests

import TestUtils
import core.auth.Auth
import core.auth.ProductionAuthenticator
import core.auth.UserAccountInfo
import core.game.node.entity.player.info.PlayerMonitor
import core.storage.InMemoryStorageProvider
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.accounts.Characters
import platform.accounts.LoginTokens
import platform.accounts.WorldRow
import platform.live.Guesses
import platform.live.Moderation
import platform.live.NewAccounts
import platform.live.NewAccounts.Evidence
import platform.live.NewAccounts.Known
import platform.live.NewAccounts.Level
import platform.live.Signup
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import java.sql.Timestamp

/** Each new account and character told to staff on Discord, coloured by its address (NewAccounts, world.new_account_posts). */
class NewAccountsTest {
    companion object { init { TestUtils.preTestSetup() }; private const val HOUR = 3_600_000L; private const val AT = "203.0.113.7" }

    private val store = InMemoryStorageProvider()
    private val auth = ProductionAuthenticator().also { it.configureFor(store) }
    private val was = try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }
    private val wasStore = try { Auth.storageProvider } catch (e: UninitializedPropertyAccessException) { null }
    private val wasModeration = Moderation.connect
    private val wasChars = Characters.here to Characters.rows
    private val wasOn = NewAccounts.on; private val wasHook = NewAccounts.hook; private val wasPath = NewAccounts.path
    private val wasSend = NewAccounts.send; private val wasSite = NewAccounts.site; private val wasSignIns = NewAccounts.signIns
    private val wasHourly = Signup.hourly; private val wasAsks = Signup.asks
    private val dir = Files.createTempDirectory("newaccounts").toFile()
    private val file = File(dir, "newaccounts.db")
    private val sent = ArrayList<String>()
    private var answer = 204
    private var seen: List<PlayerMonitor.SignIn> = emptyList()

    @BeforeEach fun fresh() {
        Auth.authenticator = auth; Auth.storageProvider = store
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${File(dir, "accounts.db").path}") }
        Moderation.connect = LoginTokens.connect!!
        Characters.here = { 6 }
        Characters.rows = { listOf(WorldRow(6, "Express", "127.0.0.1", "Express", "live", false, false, false, 2)) }
        NewAccounts.path = { file.path }
        NewAccounts.on = { true }; NewAccounts.site = { "https://example.org" }
        NewAccounts.hook = { "https://discord.com/api/webhooks/1/secret" }
        NewAccounts.send = { _, message -> sent += message; answer }
        NewAccounts.signIns = { seen }
        Signup.hourly = Guesses(Int.MAX_VALUE, 2000, HOUR); Signup.asks = Guesses(30, Int.MAX_VALUE, 60_000L)
    }

    @AfterEach fun back() {
        NewAccounts.settle()
        was?.let { Auth.authenticator = it }; wasStore?.let { Auth.storageProvider = it }
        LoginTokens.connect = null; Moderation.connect = wasModeration
        Characters.here = wasChars.first; Characters.rows = wasChars.second
        NewAccounts.on = wasOn; NewAccounts.hook = wasHook; NewAccounts.path = wasPath
        NewAccounts.send = wasSend; NewAccounts.site = wasSite; NewAccounts.signIns = wasSignIns
        Signup.hourly = wasHourly; Signup.asks = wasAsks
        dir.deleteRecursively()
    }

    private fun account(name: String, ageHours: Long = 0, bannedUntil: Long = 0) {
        auth.createAccountWith(UserAccountInfo.createDefault().also { it.username = name; it.password = "hunter22" })
        store.getAccountInfo(name).let { it.joinDate = Timestamp(System.currentTimeMillis() - ageHours * HOUR); it.banEndTime = bannedUntil }
    }
    @Suppress("UNCHECKED_CAST") private fun posts(): List<Map<String, Any?>> {
        NewAccounts.settle()
        return sent.flatMap { (JSONValue.parse(it) as Map<String, Any?>)["embeds"] as List<Map<String, Any?>> }
    }
    @Suppress("UNCHECKED_CAST") private fun Map<String, Any?>.field(name: String) = (this["fields"] as List<Map<String, Any?>>).firstOrNull { it["name"] == name }?.get("value") as String?

    private fun names(n: Int, accounts: Int = 1, ageHours: Long = 1000) = (1..n).map { Known("n$it", "a${minOf(it, accounts)}", 2000 * HOUR - ageHours * HOUR, false) }
    private fun level(vararg k: List<Known>, addressBanned: Boolean = false) = Evidence(k.toList().flatten(), 2000 * HOUR, addressBanned = addressBanned).level

    @Test fun offNothingIsKeptOrSent() {
        NewAccounts.on = { false }
        account("zander"); NewAccounts.made("zander", AT, "in the game client")
        assertEquals(0, posts().size)
        assertFalse(file.exists())
        assertEquals(0, NewAccounts.prune(30)); NewAccounts.forget("zander")
        assertFalse(file.exists())
    }

    @Test fun theLevelRisesWithWhatTheAddressMade() {
        assertEquals(Level.NORMAL, level(names(1, ageHours = 0)))
        assertEquals(Level.NORMAL, level(names(3, accounts = 3))) // a household's, made long ago
        assertEquals(Level.WATCH, level(names(3, ageHours = 30)))
        assertEquals(Level.WATCH, level(names(4, accounts = 4)))
        assertEquals(Level.SUSPICIOUS, level(names(3, ageHours = 0)))
        assertEquals(Level.SUSPICIOUS, level(names(5, ageHours = 30)))
        assertEquals(Level.SUSPICIOUS, level(names(6, accounts = 6)))
        assertEquals(Level.ALARMING, level(names(8, ageHours = 30)))
        assertEquals(Level.ALARMING, level(names(10, accounts = 10)))
        assertEquals(Level.ALARMING, level(names(1), listOf(Known("bad", "bad", 0, true))))
        assertEquals(Level.ALARMING, level(names(1), addressBanned = true))
        assertEquals(Level.NORMAL, level(names(40))) // one account's many old characters are its own business
    }

    @Test fun anAccountMadeOnTheWebsiteIsToldWithoutItsAddress() {
        assertEquals(201, Signup.create("Iron Bob", "hunter22", AT).first)
        val p = posts().single()
        assertEquals("🚪 New account: Iron Bob", p["title"])
        assertEquals("A new account, made on the website.", p["description"])
        assertEquals(Level.NORMAL.colour.toLong(), p["color"])
        assertEquals("1 account, 1 character", p.field("From this address"))
        assertEquals("1 made", p.field("Last 48 hours"))
        assertEquals(null, p.field("Why"))
        assertEquals("https://example.org/icon/logout.png", (p["thumbnail"] as Map<*, *>)["url"])
        assertFalse(sent.any { AT in it || "secret" in it || "hunter22" in it }, sent.toString())
        assertTrue("\"allowed_mentions\":{\"parse\":[]}" in sent.single(), sent.single())
    }

    @Test fun aCharacterIsToldUnderItsAccount() {
        account("zander", 500)
        seen = listOf(PlayerMonitor.SignIn("zander", AT, 1L))
        Characters.create("zander", 6, "zan alt", AT)
        val p = posts().single()
        assertEquals("⚔️ New character: Zan Alt", p["title"])
        assertEquals("A new character on **Zander**'s account.", p["description"])
        assertEquals("1 account, 2 characters", p.field("From this address"))
        assertEquals("Zander", p.field("Also from this address"))
    }

    @Test fun anAccountAndItsCharacterOfTheSameNameAreToldApart() {
        assertEquals(201, Signup.create("Victor G", "hunter22", AT).first)
        Characters.create("victor_g", 6, "victor_g", AT)
        val (a, c) = posts()
        assertEquals(listOf("🚪 New account: Victor G", "⚔️ New character: Victor G"), listOf(a["title"], c["title"]))
        assertEquals("The account's own character, with the same name.", c["description"])
        assertEquals(listOf("logout", "equipment"), listOf(a, c).map { (it["thumbnail"] as Map<*, *>)["url"].toString().substringAfterLast('/').removeSuffix(".png") })
        assertEquals("1 account, 1 character", c.field("From this address"))
        assertEquals("1 made", c.field("Last 48 hours")) // one name, not two
        assertEquals(null, c.field("Also from this address"))
        assertTrue((a["footer"] as Map<*, *>)["text"].toString().startsWith("1 account, 0 characters made on "))
        assertTrue((c["footer"] as Map<*, *>)["text"].toString().startsWith("1 account, 1 character made on "))
        assertTrue((c["footer"] as Map<*, *>)["icon_url"].toString().endsWith("/icon/friends.png"))
    }

    @Test fun aBannedPlayersAddressIsRedAndNamesThem() {
        account("mrbad", 90, Long.MAX_VALUE); account("other", 90); account("stranger", 90)
        seen = listOf(PlayerMonitor.SignIn("mrbad", AT, 1L), PlayerMonitor.SignIn("other", AT, 1L), PlayerMonitor.SignIn("stranger", "198.51.100.1", 1L), PlayerMonitor.SignIn("deleted", AT, 1L))
        account("fresh"); NewAccounts.made("fresh", AT, "in the game client")
        val p = posts().single()
        assertEquals(Level.ALARMING.colour.toLong(), p["color"])
        assertEquals("• 1 banned player from this address", p.field("Why"))
        assertEquals("Mrbad (banned), Other", p.field("Also from this address"))
        assertEquals("3 accounts, 3 characters", p.field("From this address"))
    }

    @Test fun oneIPv6HomeIsOneAddressAndALocalOneIsNotJudged() {
        account("one"); NewAccounts.made("one", "2001:db8:1:2::5", "in the game client")
        account("two"); NewAccounts.made("two", "2001:db8:1:2:9::1", "in the game client")
        for (n in listOf("home1", "home2", "home3")) { account(n); NewAccounts.made(n, "192.168.1.5", "in the game client") }
        account("none"); NewAccounts.made("none", null, "in the game client")
        val p = posts()
        assertEquals("2 accounts, 2 characters", p[1].field("From this address"))
        for (q in p.drop(2)) { assertEquals(Level.UNKNOWN.colour.toLong(), q["color"]); assertEquals(null, q.field("From this address")) }
        assertEquals(6, p.size)
        assertTrue((p[5]["footer"] as Map<*, *>)["text"].toString().startsWith("6 accounts, 0 characters made on "))
    }

    @Test fun whatDiscordDidNotTakeWaitsAndGoesOutOnceInOrder() {
        answer = 0
        account("one"); NewAccounts.made("one", AT, "in the game client")
        NewAccounts.settle()
        assertEquals(1, sent.size)
        sent.clear(); answer = 204
        account("two"); NewAccounts.made("two", AT, "in the game client")
        assertEquals(listOf("🚪 New account: One", "🚪 New account: Two"), posts().map { it["title"] })
        sent.clear()
        account("three"); NewAccounts.made("three", AT, "in the game client")
        assertEquals(listOf("🚪 New account: Three"), posts().map { it["title"] })
    }

    @Test fun oldNewsIsNotToldAndRowsGo() {
        account("late"); NewAccounts.made("late", AT, "in the game client", now = System.currentTimeMillis() - 25 * HOUR)
        assertEquals(0, posts().size)
        assertEquals(0, NewAccounts.prune(30)); assertEquals(1, NewAccounts.prune(1))
        account("gone"); NewAccounts.made("gone", AT, "in the game client"); NewAccounts.settle()
        NewAccounts.forget("gone")
        assertEquals(0, NewAccounts.prune(1, System.currentTimeMillis() + 100 * HOUR))
    }

    @Test fun onlyDiscordsOwnWebhooksAreSentTo() {
        assertTrue(NewAccounts.isDiscord("https://discord.com/api/webhooks/1/x"))
        for (a in listOf("", "http://discord.com/api/webhooks/1/x", "https://discord.com.evil.org/api/webhooks/1/x", "https://evil.org/api/webhooks/1/x", "https://a@discord.com/api/webhooks/1/x", "https://discord.com/login"))
            assertFalse(NewAccounts.isDiscord(a), a)
        NewAccounts.hook = { "https://evil.org/hook" }
        account("zander"); NewAccounts.made("zander", AT, "in the game client")
        assertEquals(0, posts().size)
    }

    @Test fun aPostIsSentAsJsonInUtf8() {
        val got = java.util.concurrent.ArrayBlockingQueue<String>(1)
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex -> got.put("${ex.requestMethod} ${ex.requestHeaders.getFirst("Content-Type")} ${String(ex.requestBody.readBytes())}"); ex.sendResponseHeaders(204, -1); ex.close() }
        server.start()
        try {
            assertEquals(204, wasSend("http://127.0.0.1:${server.address.port}/hook", "{\"a\":\"🟢\"}"))
            assertEquals("POST application/json {\"a\":\"🟢\"}", got.poll(5, java.util.concurrent.TimeUnit.SECONDS))
        } finally { server.stop(0) }
        assertEquals(0, wasSend("http://127.0.0.1:${server.address.port}/hook", "{}")) // nobody there
    }
}
