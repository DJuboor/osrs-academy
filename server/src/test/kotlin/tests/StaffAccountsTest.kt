package tests

import TestUtils
import core.ServerConstants
import core.auth.Auth
import core.auth.ProductionAuthenticator
import core.auth.UserAccountInfo
import core.storage.InMemoryStorageProvider
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.accounts.AccountEmail
import platform.accounts.Characters
import platform.accounts.LoginTokens
import platform.accounts.WebSessions
import platform.accounts.WorldRow
import platform.agent.Agents
import platform.live.Account
import platform.live.Guesses
import platform.live.Moderation
import platform.live.Signup
import platform.live.Staff
import platform.live.WorldPreset
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager

/**
 * The staff portal's accounts (platform.live.Staff): a lookup that never carries a secret, a reset link that
 * goes only to a confirmed address, and a deletion that is an owner's with the name typed again and a reason; each logged.
 */
class StaffAccountsTest {
    companion object {
        init { TestUtils.preTestSetup() }
    }

    private val store = InMemoryStorageProvider()
    private val auth = ProductionAuthenticator().also { it.configureFor(store) }
    private val was = try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }
    private val wasStore = try { Auth.storageProvider } catch (e: UninitializedPropertyAccessException) { null }
    private val wasModeration = Moderation.connect
    private val wasChars = Triple(Characters.here, Characters.rows, Characters.forward)
    private val wasSaves = ServerConstants.PLAYER_SAVE_PATH
    private val wasSignup = Signup.file
    private val signup = File.createTempFile("signup", ".token").apply { writeText("site-secret"); deleteOnExit() }
    private val db = File.createTempFile("staffaccounts", ".db")
    private val saves = Files.createTempDirectory("saves").toFile()
    @Volatile private var ticking = true
    private val ticker = Thread { while (ticking) { Agents.tick(); Thread.sleep(5) } }

    @BeforeEach fun fresh() {
        Auth.authenticator = auth; Auth.storageProvider = store
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Moderation.connect = LoginTokens.connect!!
        Account.perAccount = Guesses(3, Int.MAX_VALUE, 3_600_000L)
        Characters.here = { 6 }
        Characters.rows = { listOf(WorldRow(5, "Normal", "127.0.0.1", "Normal", "live", false, true, false, 1), WorldRow(6, "Express", "127.0.0.1", "Express", "live", false, false, false, 2)) }
        Characters.forward = { _, _, _, _ -> 200 to "{\"ok\":true}" }
        ServerConstants.PLAYER_SAVE_PATH = saves.path
        Signup.file = { signup } // a character on another world is dropped there with the website's token
        WorldPreset.forgetGrants()
        ticker.start()
    }

    @AfterEach fun back() {
        ticking = false; ticker.join()
        was?.let { Auth.authenticator = it }; wasStore?.let { Auth.storageProvider = it }
        LoginTokens.connect = null; Moderation.connect = wasModeration
        Characters.here = wasChars.first; Characters.rows = wasChars.second; Characters.forward = wasChars.third
        ServerConstants.PLAYER_SAVE_PATH = wasSaves; Signup.file = wasSignup
        WorldPreset.forgetGrants()
        db.delete(); saves.deleteRecursively()
    }

    private fun account(name: String, rights: Int = 0, email: String = "", confirmed: Boolean = false): String {
        auth.createAccountWith(UserAccountInfo.createDefault().also { it.username = name; it.password = "hunter22"; it.rights = rights })
        if (email.isNotEmpty()) { AccountEmail.set(name, email); if (confirmed) AccountEmail.proven(name, email) }
        return name
    }

    private fun act(who: String, action: String, vararg fields: Pair<String, Any?>) = Staff.act(who, action, mapOf(*fields))
    @Suppress("UNCHECKED_CAST")
    private fun logged() = Moderation.log(1).single().let { listOf(it["actor"], it["action"], it["target"], it["reason"]) }

    /** A lookup says what staff need of an account and is logged; no hash, token or email address is in it, and the
     *  address it last played from is an administrator's to see. */
    @Test fun aLookupShowsTheAccountAndNeverItsSecrets() {
        val mod = account("moddy", 1); val admin = account("admin", 2); val pleb = account("pleb")
        val zan = account("zander", email = "zan@example.org", confirmed = true)
        Characters.seen(zan, 6); Characters.seen(zan, 5)
        store.getAccountInfo(zan).also { it.lastUsedIp = "203.0.113.50"; it.lastLogin = 1_800_000_000_000L; it.muteEndTime = System.currentTimeMillis() + 3_600_000L }
        val session = WebSessions.issue(zan)!!
        val remembered = LoginTokens.issue(zan, "phone")

        assertEquals(403, act(pleb, "account", "target" to zan).first)
        assertEquals(400, act(mod, "account", "target" to "ghost").first)
        val (status, seen) = act(mod, "account", "target" to "Zander")
        assertEquals(200, status, seen.toString())
        assertEquals(listOf(zan, zan, "player", "confirmed", "2027-01-15T08:00:00Z", false), listOf(seen["account"], seen["login"], seen["role"], seen["email"], seen["lastLogin"], seen["twofactor"]))
        assertEquals(listOf("zander@express", "zander@normal"), (seen["characters"] as List<*>).map { (it as Map<*, *>)["character"].toString() }.sorted())
        assertTrue(seen["muted"] != null && seen["banned"] == null && seen["created"].toString().endsWith("Z"), seen.toString())
        assertNull(seen["address"], "a moderator does not see addresses")
        assertEquals(listOf(mod, "lookup", zan, "looked the account up"), logged())
        assertEquals(setOf("ok", "account", "login", "names", "role", "created", "lastLogin", "muted", "banned", "email", "twofactor", "characters", "address", "log"), seen.keys)

        val full = act(admin, "account", "target" to zan).second
        assertEquals("203.0.113.50", full["address"])
        val text = JSONValue.toJSONString(full)
        for (secret in listOfNotNull(store.getAccountInfo(zan).password, session, remembered, "zan@example.org", "hunter22")) assertFalse(text.contains(secret), secret)
    }

    /** An administrator has a reset link mailed, only ever to an address the account's owner confirmed; the link is
     *  the player's own recovery link, and no more go in an hour than the player could ask for. */
    @Test fun aResetLinkGoesOnlyToAConfirmedAddress() {
        val mod = account("moddy", 1); val admin = account("admin", 2)
        val plain = account("plain"); val unsure = account("unsure", email = "typo@example.org"); val sure = account("sure", email = "sure@example.org", confirmed = true)
        assertEquals(403 to "role", act(mod, "reset", "target" to sure).let { it.first to it.second["error"] })
        for (name in listOf(plain, unsure, "ghost")) {
            val no = act(admin, "reset", "target" to name)
            assertEquals(400, no.first, name)
            assertNull(no.second["mail"])
        }
        val (status, sent) = act(admin, "reset", "target" to "Sure", "reason" to "asked on Discord, ticket 12")
        assertEquals(200, status, sent.toString())
        @Suppress("UNCHECKED_CAST") val mail = (sent["mail"] as List<Map<String, Any?>>).single()
        assertEquals(listOf("sure@example.org", "reset", sure), listOf(mail["to"], mail["kind"], mail["name"]))
        assertEquals(200 to sure, Account.link(mail["token"] as String, "198.51.100.7").let { it.first to it.second["name"] })
        assertEquals(listOf(admin, "reset", sure, "asked on Discord, ticket 12"), logged())
        assertTrue(auth.checkPassword(sure, "hunter22"), "nothing changes until the player opens the link")

        repeat(2) { assertEquals(200, act(admin, "reset", "target" to sure).first) }
        assertEquals(400, act(admin, "reset", "target" to sure).first, "three an hour, as the player's own asks")
    }

    /** A granted owner's name, once its account has gone, is never registered again: the grant is in the log by name, so
     *  whoever took the name would be an owner. */
    @Test fun aGrantedOwnersNameIsNotFreedByItsDeletion() {
        val boss = account("boss")
        Moderation.record(Moderation.By.OPERATOR, "owner", boss, 1, ""); WorldPreset.forgetGrants()
        assertEquals(200, Account.erase(boss).first)
        assertFalse(store.checkUsernameTaken(boss))
        assertFalse(auth.canCreateAccountWith(UserAccountInfo.createDefault().also { it.username = boss }))
    }

    /** Only an owner deletes an account, with its name typed again and the player's request as the reason; never staff. */
    @Test fun aDeletionNeedsAnOwnerTheNameTypedAgainAndAReason() {
        val admin = account("admin", 2); val leaver = account("leaver", email = "bye@example.org", confirmed = true)
        val boss = account("boss")
        Moderation.record(Moderation.By.OPERATOR, "owner", boss, 1, ""); WorldPreset.forgetGrants()
        Characters.seen(leaver, 6); Characters.seen(leaver, 5)
        val save = File(saves, "leaver.json").also { it.writeText("{}") }

        assertEquals(403 to "role", act(admin, "delete", "target" to leaver, "confirm" to leaver, "reason" to "asked").let { it.first to it.second["error"] })
        assertEquals(400, act(boss, "delete", "target" to leaver, "confirm" to "leave", "reason" to "asked by email 12-09").first)
        assertEquals(400, act(boss, "delete", "target" to leaver, "confirm" to leaver, "reason" to " ").first)
        assertEquals(400, act(boss, "delete", "target" to admin, "confirm" to admin, "reason" to "asked").first, "staff: its role is taken first")
        assertTrue(store.checkUsernameTaken(leaver) && store.checkUsernameTaken(admin) && save.exists())

        val (status, done) = act(boss, "delete", "target" to leaver, "confirm" to "Leaver", "reason" to "asked by email 12-09")
        assertEquals(200, status, done.toString())
        assertFalse(store.checkUsernameTaken(leaver)); assertFalse(save.exists())
        assertEquals(emptyList<Any>(), Characters.of(leaver)); assertNull(AccountEmail.of(leaver))
        assertEquals(listOf(boss, "delete", leaver, "asked by email 12-09"), logged())
    }
}
