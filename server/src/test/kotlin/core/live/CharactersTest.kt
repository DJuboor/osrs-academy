package core.live

import MockSession
import TestUtils
import core.api.utils.PlayerStatsCounter
import core.game.ge.GEDB
import core.ServerConstants
import core.auth.Auth
import core.auth.AuthResponse
import core.auth.ProductionAuthenticator
import core.auth.UserAccountInfo
import core.game.system.config.ServerConfigParser
import core.storage.InMemoryStorageProvider
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.accounts.AccountEmail
import platform.accounts.Characters
import platform.accounts.LoginGuard
import platform.accounts.LoginTokens
import platform.accounts.WorldRow
import platform.agent.Agents
import platform.accounts.McpTokens
import platform.agent.Mcp
import platform.live.Access
import platform.live.Account
import platform.live.Erasure
import platform.live.Guesses
import platform.live.Hiscores
import platform.live.Academy
import platform.live.Signup
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.sql.DriverManager

/** One login, many characters, each on one world (platform.accounts.Characters; the website's side: platform.live.Account). */
class CharactersTest {
    companion object {
        init { TestUtils.preTestSetup() }
        val served: Unit by lazy { Mcp.start(0); Mcp.context("/api/mcp-token") { McpTokens.handle(it) }; Mcp.context("/api/characters") { Characters.handle(it) }; Mcp.context("/api/login-token") { LoginTokens.handle(it) } }
    }

    private val db = File.createTempFile("characters", ".db").also { it.deleteOnExit() }
    private val saves = Files.createTempDirectory("saves").toFile()
    private val signup = File.createTempFile("signup", ".token").apply { writeText("site-secret"); deleteOnExit() }
    private val store = InMemoryStorageProvider()
    private val auth = ProductionAuthenticator().also { it.configureFor(store) }
    private val was = try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }
    private val wasChars = listOf(Characters.here, Characters.rows, Characters.free, Characters.makeLogin, Characters.forward)
    private val wasSaves = ServerConstants.PLAYER_SAVE_PATH
    private val wasToml = ServerConfigParser.tomlData
    private val wasSignup = Signup.file
    /** What was carried to another world: (world, path, body). */
    private val carried = mutableListOf<Triple<Int, String, Map<*, *>>>()
    @Volatile private var ticking = true
    private val ticker = Thread { while (ticking) { Agents.tick(); Thread.sleep(5) } }
    private val from = "198.51.100.7"
    private val rows = listOf(WorldRow(5, "Normal", "127.0.0.1", "Normal", "live", false, true, false, 1),
        WorldRow(6, "Express", "127.0.0.1", "Express", "live", false, false, false, 2),
        WorldRow(9, "Beta", "127.0.0.1", "Beta", "live", false, true, false, 4))

    @BeforeEach fun fresh() {
        Auth.authenticator = auth
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        LoginGuard.wrong = Guesses(LoginGuard.PER_ADDRESS, Int.MAX_VALUE, LoginGuard.WINDOW_MS)
        LoginGuard.tries = Guesses(LoginGuard.PER_ACCOUNT, Int.MAX_VALUE, LoginGuard.WINDOW_MS); LoginGuard.ownTries = Guesses(LoginGuard.PER_KNOWN_ADDRESS, Int.MAX_VALUE, LoginGuard.WINDOW_MS)
        Characters.here = { 6 }; Characters.rows = { rows }
        Characters.free = { !store.checkUsernameTaken(it) }
        Characters.makeLogin = { n -> auth.createAccountWith(UserAccountInfo.createDefault().also { it.username = n; it.password = "unknown-${System.nanoTime()}" }) }
        Characters.forward = { world, path, body, _ -> carried.add(Triple(world, path, JSONValue.parse(body) as Map<*, *>)); 200 to "{\"ok\":true}" }
        ServerConstants.PLAYER_SAVE_PATH = saves.path
        Signup.file = { signup }
        ticker.start()
    }

    @AfterEach fun back() {
        ticking = false; ticker.join()
        was?.let { Auth.authenticator = it }
        LoginTokens.connect = null; db.delete(); saves.deleteRecursively()
        Characters.here = wasChars[0] as () -> Int
        @Suppress("UNCHECKED_CAST") run {
            Characters.rows = wasChars[1] as () -> List<WorldRow>; Characters.free = wasChars[2] as (String) -> Boolean
            Characters.makeLogin = wasChars[3] as (String) -> Boolean
            Characters.forward = wasChars[4] as (Int, String, String, Map<String, String>) -> Pair<Int, String>?
        }
        ServerConstants.PLAYER_SAVE_PATH = wasSaves; Signup.file = wasSignup; ServerConfigParser.tomlData = wasToml
        platform.live.Access.trustedProxies = { "" }
    }

    private fun login(name: String, password: String = "hunter22") = assertTrue(auth.createAccountWith(UserAccountInfo.createDefault().also { it.username = name; it.password = password }))
    @Suppress("UNCHECKED_CAST")
    private fun listed(name: String, password: String = "hunter22") = (Account.characters(name, password, from).second["characters"] as List<Map<String, Any?>>).map { it["character"] }

    /** An account's characters on two worlds are both listed, each as name@world; one login plays every one it owns. */
    @Test fun anAccountListsItsCharactersOnEveryWorld() {
        login("zander")
        Characters.seen("zander", 6, now = 1000L); Characters.seen("zander", 5, now = 2000L)
        Characters.create("zander", 9, "Zan Alt", from)
        assertEquals(listOf("zander@express", "zander@normal", "zan_alt@beta"), listed("zander"))
        assertEquals(AuthResponse.Success, auth.checkLogin("zan_alt", "hunter22").first, "the account's password opens its made character")
        assertEquals(AuthResponse.InvalidCredentials, auth.checkLogin("zan_alt", "wrong").first)
    }

    /** One name on two worlds: name@world picks one, a bare name refuses and lists the choices; a name is one account's. */
    @Test fun aNameOnTwoWorldsResolvesOnlyByItsWorld() {
        login("zander"); login("woox")
        Characters.seen("zander", 6); Characters.seen("zander", 5)
        assertEquals("zander" to 5, Characters.resolve("zander", "Zander@Normal"))
        assertEquals("zander" to 6, Characters.resolve("zander", "zander@2"), "the world's number as players see it")
        val why = assertThrows(Characters.Refused::class.java) { Characters.resolve("zander", "zander") }.message!!
        assertTrue("zander@express" in why && "zander@normal" in why, why)
        assertThrows(Characters.Refused::class.java) { Characters.resolve("woox", "zander@normal") }
        assertEquals("zander is taken", assertThrows(Characters.Refused::class.java) { Characters.create("woox", 9, "zander", from) }.message)
    }

    /** The world's settings under [world], and nothing else. */
    private fun limits(settings: String) { ServerConfigParser.tomlData = com.moandjiezana.toml.Toml().read("[world]\n$settings\n") }

    /** At most `characters_max` characters an account (50 unset) and `characters_per_day` new a day (15 unset). */
    @Test fun creatingKeepsToTheWorldsCharacterLimits() {
        limits("")
        assertEquals(50 to 15, Characters.MAX to Characters.PER_DAY, "unset")
        limits("characters_max = 4\ncharacters_per_day = 2")
        login("maker")
        val day = 24 * 3_600_000L
        val t0 = 1_800_000_000_000L
        repeat(2) { Characters.create("maker", 6, "mk$it", "198.51.100.${it + 10}", t0 + it) }
        assertEquals("at most 2 new characters a day; try again tomorrow", assertThrows(Characters.Refused::class.java) { Characters.create("maker", 6, "mk2", "198.51.100.40", t0 + 10) }.message)
        repeat(2) { Characters.create("maker", 6, "mk${2 + it}", "198.51.100.${50 + it}", t0 + day + it) }
        assertEquals(4, Characters.of("maker").size)
        assertEquals("an account holds at most 4 characters", assertThrows(Characters.Refused::class.java) { Characters.create("maker", 5, "mk0", "198.51.100.90", t0 + 3 * day) }.message)
    }

    @Test fun charactersMadeAtOnceKeepToTheLimitToo() {
        limits("characters_per_day = 2")
        login("hasty")
        val make = Characters.makeLogin
        Characters.makeLogin = { n -> Thread.sleep(50); make(n) }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(6)
        try {
            val made = (0 until 6).map { n -> pool.submit<Boolean> { try { Characters.create("hasty", 6, "hst$n", from); true } catch (_: Characters.Refused) { false } } }
            assertEquals(2, made.count { it.get() })
            assertEquals(2, Characters.of("hasty").size)
        } finally { pool.shutdownNow() }
    }

    /** A signed-in account's new characters count against its own day's limit, not its address's new accounts: a crew of
     *  six agents is made from one machine. A removed name is made again cleanly. */
    @Test fun anAccountsCrewIsMadeFromOneAddressAndARemovedNameAgain() {
        limits("")
        login("crewboss")
        val one = "198.51.100.77"
        repeat(6) { Characters.create("crewboss", 6, "crew$it", one) }
        assertEquals(6, Characters.of("crewboss").size)
        Characters.remove("crew0", 6)
        Characters.create("crewboss", 6, "crew0", one)
        assertEquals(6, Characters.of("crewboss").size, "the removed name is made again")
    }

    /** Unset, an account's AIs at once follow how full the world is: 10 under 60% of its player_cap,
     *  stepping down linearly to 3 at 90% and over; `ai_at_once` fixes the number, 0 lifts it. */
    @Test fun theAiCapFollowsHowFullTheWorldIsUnlessSet() {
        val was = Characters.people to Characters.cap
        try {
            limits(""); Characters.cap = { 2000 }
            for ((people, most) in listOf(0 to 50, 1199 to 50, 1200 to 50, 1500 to 27, 1650 to 15, 1800 to 3, 2400 to 3)) {
                Characters.people = { people }
                assertEquals(most, Characters.AI_MAX, "$people of 2000")
            }
            limits("ai_at_once = 0"); assertEquals(Int.MAX_VALUE, Characters.AI_MAX); assertEquals("any number", Characters.aiAtMost())
            limits("ai_at_once = 4"); assertEquals(4, Characters.AI_MAX); assertEquals("at most 4", Characters.aiAtMost())
        } finally { Characters.people = was.first; Characters.cap = was.second }
    }

    @Test fun fiftyCharactersAcrossWorldsCanPlayButCannotRaceTheLastSlot() {
        limits("")
        val was = Characters.people to Characters.cap
        val pool = java.util.concurrent.Executors.newFixedThreadPool(6)
        try {
            Characters.people = { 0 }; Characters.cap = { 2000 }
            repeat(49) { Characters.drive("owner", "bot$it", 5 + it % 2) }
            val attempts = (50..55).map { n -> pool.submit<Boolean> {
                try { Characters.drive("owner", "bot$n", 5 + n % 2); true }
                catch (_: Characters.Refused) { false }
            } }
            assertEquals(1, attempts.count { it.get() })
        } finally { pool.shutdownNow(); Characters.people = was.first; Characters.cap = was.second }
    }

    /** The account's AI plays at most the world's cap at once (here `ai_at_once = 5`), on every world together; one let
     *  go makes room. */
    @Test fun anAiPastTheCapIsRefused() {
        limits("ai_at_once = 5")
        for (i in 1..5) Characters.drive("fleet", "fl$i", if (i % 2 == 0) 5 else 6)
        val why = assertThrows(Characters.Refused::class.java) { Characters.drive("fleet", "fl6", 9) }.message!!
        assertTrue(why.startsWith("your AI plays 5 characters already (at most 5 at once"), why)
        Characters.drive("fleet", "fl1", 6, System.currentTimeMillis() + 61_000) // one already driven goes on
        Characters.undrive("fl2", 5)
        Characters.drive("fleet", "fl6", 9)
        Characters.drive("other", "ot1", 6) // another account's are its own
    }

    /** Deleting a character takes the account's password and its name typed again, and it must be logged out; its save,
     *  its hiscores row and its record go at once. */
    @Test fun deletingACharacterTakesThePasswordAndItsNameAndLeavesTheHiscores() {
        login("zander")
        Characters.seen("zander", 6)
        val save = File(saves, "zander.json").apply { writeText("{}") }
        val kept = File(saves, "zander.json.bak").apply { writeText("{}") }
        val cache = File(saves, "hiscores.tsv")
        Hiscores.refresh(File(saves, "none"), cache) { listOf(Academy.Char("zander", true, IntArray(core.game.node.entity.skill.Skills.SKILL_NAME.size) { 50 }, DoubleArray(core.game.node.entity.skill.Skills.SKILL_NAME.size) { 1e5 }, emptyList(), emptyList(), emptyList(), 0, 0, 0, 0, 0)) }
        assertTrue(Hiscores.table.rows.any { it.name == "zander" })
        assertEquals(401, Account.deleteCharacter("zander", "wrong", "zander@express", "zander", from).first)
        assertEquals(400, Account.deleteCharacter("zander", "hunter22", "zander@express", "zandera", from).first)
        TestUtils.getMockPlayer("zander").use {
            val (code, body) = Account.deleteCharacter("zander", "hunter22", "zander@express", "Zander", from)
            assertEquals(409, code); assertTrue(body["why"].toString().contains("log it out"), body.toString())
        }
        assertEquals(200, Account.deleteCharacter("zander", "hunter22", "zander@express", "Zander", from).first)
        assertFalse(save.exists()); assertFalse(kept.exists(), "and the saver's one generation back")
        assertFalse(Hiscores.table.rows.any { it.name == "zander" })
        assertEquals(emptyList<Any>(), listed("zander"))
    }

    /** Deleting the account deletes every character, each on its own world, then every login it held. */
    @Test fun deletingTheAccountRemovesEverything() {
        login("owner")
        Characters.seen("owner", 6); Characters.seen("owner", 5)
        Characters.create("owner", 6, "owner alt", from)
        File(saves, "owner.json").writeText("{}")
        assertEquals(400, Account.deleteAccount("owner", "hunter22", "owner alt", from).first)
        assertEquals(200, Account.deleteAccount("owner", "hunter22", "Owner", from).first)
        assertEquals(listOf(Triple(5, "/api/account/drop", mapOf("name" to "owner", "world" to 5L))), carried.map { Triple(it.first, it.second, it.third.toMap()) })
        assertEquals(emptyList<Any>(), Characters.of("owner"))
        assertFalse(store.checkUsernameTaken("owner")); assertFalse(store.checkUsernameTaken("owner_alt"))
        assertFalse(File(saves, "owner.json").exists())
    }

    /** A deleted character leaves this world's records that name it: its Grand Exchange offers are cancelled (their
     *  items go nowhere), its kill counts go, and so do its milestone lines and daily snapshot entries; others' stay. */
    @Test fun deletingACharacterErasesItsOffersKillsAndLogs() {
        login("erased"); login("kept")
        store.getAccountInfo("erased").uid = 4242
        Characters.seen("erased", 6)
        GEDB.init(File(saves, "ge.db").path)
        PlayerStatsCounter(File(saves, "stats.db").path).startup()
        GEDB.run { c -> c.createStatement().use { it.executeUpdate("INSERT INTO player_offers(player_uid, item_id, amount_total, offer_state, is_sale) VALUES (4242, 4151, 1, 2, 1), (77, 4151, 1, 2, 1)") } }
        TestUtils.getMockPlayer("erased").use { p -> p.details.accountInfo.uid = 4242; PlayerStatsCounter.incrementKills(p, 50) }
        PlayerStatsCounter.flush()
        val milestones = File(saves, "milestones.jsonl").apply { writeText("{\"account\":\"erased\",\"milestone\":\"99 Cooking\"}\n{\"account\":\"kept\",\"milestone\":\"99 Cooking\"}\n") }
        val snaps = File(saves, "snapshots").apply { mkdirs() }
        File(snaps, "2026-12-08.json").writeText("{\"erased\":{\"total\":40},\"kept\":{\"total\":50}}")
        Erasure.snapshots = { snaps }

        assertEquals(200, Account.deleteCharacter("erased", "hunter22", "erased@express", "erased", from).first)
        Erasure.without(milestones, "erased", listOf("account")) // the world's own milestone file is Telemetry's, under its data
        fun count(sql: String): Int { var n = 0; GEDB.run { c -> c.createStatement().use { s -> s.executeQuery(sql).use { r -> r.next(); n = r.getInt(1) } } }; return n }
        assertEquals(0, count("SELECT COUNT(*) FROM player_offers WHERE player_uid = 4242"), "its offers are cancelled")
        assertEquals(1, count("SELECT COUNT(*) FROM player_offers WHERE player_uid = 77"), "another's stay")
        var kills = -1
        PlayerStatsCounter.db.run { c -> c.createStatement().use { s -> s.executeQuery("SELECT COUNT(*) FROM kills WHERE player_uid = 4242").use { r -> r.next(); kills = r.getInt(1) } } }
        assertEquals(0, kills)
        assertEquals(listOf("kept"), milestones.readLines().map { (JSONValue.parse(it) as Map<*, *>)["account"] })
        assertEquals(setOf("kept"), (JSONValue.parse(File(snaps, "2026-12-08.json").readText()) as Map<*, *>).keys)
    }

    /** A character made by create_character has a password nobody knows: it is not unlinked as it is, only with a
     *  password of its own set in the same step (then that password logs it in). */
    @Test fun aMadeCharacterIsUnlinkedOnlyWithAPasswordOfItsOwn() {
        served
        login("maker2")
        Characters.create("maker2", 6, "made one", from)
        fun unlink(extra: Map<String, Any?>): Pair<Int, Map<*, *>> {
            val c = URL("http://127.0.0.1:${Mcp.port}/api/mcp-token/unlink").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true
            c.outputStream.use { it.write(JSONValue.toJSONString(mapOf("player" to "maker2", "password" to "hunter22", "character" to "made_one") + extra).toByteArray()) }
            val text = (if (c.responseCode < 400) c.inputStream else c.errorStream).bufferedReader().readText()
            return c.responseCode to (JSONValue.parse(text) as Map<*, *>)
        }
        val (code, body) = unlink(emptyMap())
        assertEquals(409, code); assertEquals("delete it instead, or set its password first (characterPassword)", body["error"])
        assertEquals(listOf("maker2", "made_one"), Characters.names("maker2"), "still the account's")
        assertEquals(200, unlink(mapOf("characterPassword" to "itsown99")).first)
        assertEquals(listOf("maker2"), Characters.names("maker2"))
        assertEquals(AuthResponse.Success, auth.checkLogin("made_one", "itsown99").first)
    }

    /** The client adds a character you already have with the account's Remember-me token and the character's own
     *  password; one already joined to another account has no password of its own left to give. */
    @Test fun theClientAddsACharacterYouAlreadyHaveAndARefusalSaysWhose() {
        served
        login("zander"); login("lumbyfisher", "afkpass99"); login("greenthumb")
        Characters.seen("lumbyfisher", 6)
        val token = LoginTokens.issue("zander", "pc")!!
        fun link(account: String, accountToken: String, password: String): Pair<Int, Map<*, *>> {
            val c = URL("http://127.0.0.1:${Mcp.port}/api/characters/link").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true
            c.outputStream.use { it.write(JSONValue.toJSONString(mapOf("player" to account, "token" to accountToken, "character" to "lumbyfisher", "characterPassword" to password)).toByteArray()) }
            val text = (if (c.responseCode < 400) c.inputStream else c.errorStream).bufferedReader().readText()
            return c.responseCode to (JSONValue.parse(text) as Map<*, *>)
        }
        assertEquals(401, link("zander", token, "wrong").first)
        val (code, body) = link("zander", token, "afkpass99")
        assertEquals(200, code, body.toString())
        assertEquals(listOf("lumbyfisher@express"), (body["characters"] as List<*>).map { (it as Map<*, *>)["character"] })
        val other = LoginTokens.issue("greenthumb", "pc")!!
        // once joined, lumbyfisher's own password is spent: another account's try is a wrong password
        assertEquals(401, link("greenthumb", other, "afkpass99").first)
    }

    /** The login screen deletes a character with the account's Remember-me token and its password, as the website does. */
    @Test fun theClientDeletesACharacterWithTheTokenAndThePassword() {
        served
        login("zander")
        Characters.seen("zander", 6)
        val token = LoginTokens.issue("zander", "pc")!!
        fun delete(password: String): Pair<Int, Map<*, *>> {
            val c = URL("http://127.0.0.1:${Mcp.port}/api/characters/delete").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true
            c.outputStream.use { it.write(JSONValue.toJSONString(mapOf("player" to "zander", "token" to token, "password" to password, "character" to "zander@express", "confirm" to "zander")).toByteArray()) }
            val text = (if (c.responseCode < 400) c.inputStream else c.errorStream).bufferedReader().readText()
            return c.responseCode to (JSONValue.parse(text) as Map<*, *>)
        }
        assertEquals(401 to "login", delete("wrong").let { it.first to it.second["error"] })
        val (code, body) = delete("hunter22")
        assertEquals(200, code, body.toString())
        assertEquals(emptyList<Any>(), listed("zander"))
    }

    /** The login screen signs the account in (its characters show before any enters the world); a joined character
     *  has no password of its own: only its account's login opens it. */
    @Test fun theAccountSignsInAndAJoinedCharacterOpensOnlyWithIt() {
        served
        login("signacct"); login("signalt", "altpass99")
        assertEquals(null, McpTokens.link("signacct", "signalt"))
        fun signIn(player: String, password: String): Pair<Int, Map<*, *>> {
            val c = URL("http://127.0.0.1:${Mcp.port}/api/login-token/password").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true
            c.outputStream.use { it.write(JSONValue.toJSONString(mapOf("player" to player, "password" to password, "device" to "pc")).toByteArray()) }
            val text = (if (c.responseCode < 400) c.inputStream else c.errorStream).bufferedReader().readText()
            return c.responseCode to (JSONValue.parse(text) as Map<*, *>)
        }
        val (code, body) = signIn("signacct", "hunter22")
        assertEquals(200, code, body.toString())
        assertTrue(LoginTokens.check("signacct", body["token"].toString()))
        assertEquals(401, signIn("signacct", "wrong").first)
        // a joined name with its own old password is a plain wrong password: nothing says whose it is (cloud review)
        val (joined, why) = signIn("signalt", "altpass99")
        assertEquals(401, joined); assertEquals(null, why["account"]); assertEquals("credentials", why["kind"])
        // with its account's password, the joined name signs the account in
        val (viaAlt, alt) = signIn("signalt", "hunter22")
        assertEquals(200, viaAlt, alt.toString()); assertEquals("signacct", alt["account"])
        assertEquals(AuthResponse.InvalidCredentials, auth.checkLogin("signalt", "altpass99").first, "its own password no longer opens it")
        assertEquals(AuthResponse.Success, auth.checkLogin("signalt", "hunter22").first, "the account's password does")
        assertEquals(AuthResponse.Success, auth.checkLogin("signalt", body["token"].toString()).first, "and the account's token")
    }

    /** The sign-in uses the game login's guard: guesses at one account from many addresses run out
     *  even with the right password from a new address, while an address the account logged in from still signs in. */
    @Test fun theSignInSlowsGuessesSpreadOverAddresses() {
        served
        login("guarded")
        platform.live.Access.trustedProxies = { "127.0.0.1" } // the requests name their visitor as the TLS proxy does
        fun signIn(password: String, from: String): Int {
            val c = URL("http://127.0.0.1:${Mcp.port}/api/login-token/password").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty("X-Forwarded-For", from)
            c.outputStream.use { it.write(JSONValue.toJSONString(mapOf("player" to "guarded", "password" to password, "device" to "pc")).toByteArray()) }
            return c.responseCode
        }
        assertEquals(200, signIn("hunter22", "198.51.100.1"), "home, first")
        // the home sign-in above was itself a try from a then-unknown address: the strangers have the rest of the budget
        repeat(LoginGuard.PER_ACCOUNT - 1) { assertEquals(401, signIn("wrong", "203.0.113.${it + 1}")) }
        assertEquals(429, signIn("hunter22", "203.0.113.250"), "a new address: the account's budget for strangers is spent")
        assertEquals(200, signIn("hunter22", "198.51.100.1"), "home still signs in")
    }

    /** The website's sign-in: login gives a session that lists and makes characters without the password, for its own
     *  account only, until sign-out or a new password ends it; deleting still takes the password. */
    @Test fun aWebsiteSessionActsForItsAccountUntilItEnds() {
        login("signer"); login("other")
        val session = Account.login("signer", "hunter22", from).second["session"].toString()
        assertEquals(200, Account.characters("signer", "", from, session).first)
        assertEquals(201, Account.createCharacter("signer", "", "express", "signer alt", from, session).first)
        assertEquals(401, Account.characters("other", "", from, session).first, "another account's name")
        assertEquals(401, Account.deleteCharacter("signer", "", "signer_alt@express", "signer alt", from).first, "deleting takes the password")
        platform.accounts.WebSessions.end(session)
        assertEquals(401, Account.characters("signer", "", from, session).first)
    }

    /** A staff account owns characters like anyone: adding one to it is not an AI token. */
    @Test fun aStaffAccountAddsItsCharacters() {
        login("modme"); login("oldone", "oldpass99")
        store.getAccountInfo("modme").rights = 2
        Characters.seen("oldone", 6)
        assertEquals(200, Account.attach("modme", "hunter22", "oldone", "oldpass99", from).first)
        assertEquals(listOf("oldone@express"), listed("modme"))
    }

    /** A character not played since accounts shipped shows its save's combat and total, not a new one's. */
    @Test fun charactersShowTheirSavesLevelsAfterAStart() {
        login("greenthumb")
        Characters.seen("greenthumb", 6)
        val save = File(saves, "greenthumb.json").apply { writeText("{}") }
        val n = core.game.node.entity.skill.Skills.SKILL_NAME.size
        val cache = File(saves, "levels.tsv").apply { writeText("greenthumb\t${save.lastModified()}\t${List(n) { 60 }.joinToString(",")}\t${List(n) { 300000 }.joinToString(",")}\t0\t\t0\t${List(n) { 0 }.joinToString(",")}\t\n") }
        Hiscores.levelsFilled = false
        Hiscores.refresh(saves, cache) { emptyList() }
        @Suppress("UNCHECKED_CAST")
        val row = (Account.characters("greenthumb", "hunter22", from).second["characters"] as List<Map<String, Any?>>).single()
        assertEquals(84, row["combat"]); assertEquals(60 * n, row["total"])
    }

    /** An existing character joins an account only with its own password, once; from then the account's login opens it. */
    @Test fun attachingTakesTheCharactersPassword() {
        login("main"); login("oldalt", "swordfish9")
        Characters.seen("oldalt", 5)
        assertEquals(401, Account.attach("main", "hunter22", "oldalt", "hunter22", from).first)
        assertEquals(200, Account.attach("main", "hunter22", "oldalt", "swordfish9", from).first)
        assertEquals(listOf("oldalt@normal"), listed("main"))
        assertEquals(AuthResponse.Success, auth.checkLogin("oldalt", "hunter22").first, "the account's password plays it now")
        assertEquals(AuthResponse.InvalidCredentials, auth.checkLogin("oldalt", "swordfish9").first, "its own no longer does")
    }

    /** A name that joins an account is signed out of all it was signed in to: a login since then is the account's. */
    @Test fun aNameThatJoinsAnAccountIsSignedOut() {
        served
        login("main"); login("oldalt", "swordfish9")
        val token = LoginTokens.issue("oldalt", "pc")!!
        val session = Account.login("oldalt", "swordfish9", from).second["session"].toString()
        TestUtils.getMockPlayer("oldalt").use { p ->
            val secret = "0123456789abcdef0123456789abcdef"
            p.session.loginSecret = secret
            fun tokens(key: String): Int {
                val c = URL("http://127.0.0.1:${Mcp.port}/api/mcp-token/list").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true; c.setRequestProperty(Access.KEY_HEADER, key); c.setRequestProperty(Access.LOGIN_HEADER, secret)
                c.outputStream.use { it.write("""{"player":"oldalt"}""".toByteArray()) }
                return c.responseCode
            }
            val key = Access.issue(p)
            assertEquals(200, tokens(key))
            assertEquals(200, Account.attach("main", "hunter22", "oldalt", "swordfish9", from).first)
            assertEquals(401, tokens(key))
            Agents.onGame {}.get() // the sign-out before it
            assertTrue((p.session as MockSession).disconnected)
            assertFalse(LoginTokens.check("oldalt", token)); assertEquals(null, platform.accounts.WebSessions.account(session))
            assertEquals(200, tokens(Access.issue(p)), "a login since manages the account's")
        }
    }

    /** Nor does a joined name's old password or address open it on the website. */
    @Test fun aJoinedNameIsItsAccountsOnTheWebsiteToo() {
        login("main"); login("oldalt", "swordfish9")
        Characters.seen("oldalt", 6)
        val save = File(saves, "oldalt.json").apply { writeText("{}") }
        for ((n, email) in listOf("main" to "main@example.org", "oldalt" to "old@example.org")) { AccountEmail.set(n, email); AccountEmail.proven(n, email) }
        assertEquals(200, Account.attach("main", "hunter22", "oldalt", "swordfish9", from).first)
        assertEquals(409, Account.deleteAccount("oldalt", "swordfish9", "oldalt", from).first)
        assertEquals(409, Account.setPassword("oldalt", "swordfish9", "newpass99", from).first)
        assertTrue(save.exists() && store.checkUsernameTaken("oldalt")); assertEquals("main", McpTokens.ownerOf("oldalt"))
        @Suppress("UNCHECKED_CAST")
        val mails = Account.forgot("oldalt", "198.51.100.77").second["mail"] as List<Map<String, Any?>>
        assertEquals(listOf("main" to "main@example.org"), mails.map { it["name"] to it["to"] })
    }
}
