package tests

import TestUtils
import core.auth.Auth
import core.auth.ProductionAuthenticator
import core.auth.UserAccountInfo
import core.game.system.config.ServerConfigParser
import core.storage.InMemoryStorageProvider
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import core.game.system.command.Command
import core.game.system.command.CommandMapping
import core.game.system.command.Privilege
import platform.accounts.LoginTokens
import platform.accounts.TwoFactor
import platform.accounts.WebSessions
import platform.agent.Agents
import platform.agent.Mcp
import platform.live.Account
import platform.live.Guesses
import platform.live.Live
import platform.live.Moderation
import platform.live.Reports
import platform.live.Signup
import platform.live.Staff
import platform.live.WorldPreset
import platform.scaling.Preset
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.sql.DriverManager
import java.util.concurrent.CompletableFuture

/**
 * The staff portal's side in the world (platform.live.Staff): who may do what by role, owners granted and
 * taken with who did it, the report queue, the world's settings, and every change in the one log.
 */
class StaffTest {
    companion object {
        init { TestUtils.preTestSetup() }
        val served: Unit by lazy { Live.register(); Mcp.start(0) }
    }

    private val store = InMemoryStorageProvider()
    private val auth = ProductionAuthenticator().also { it.configureFor(store) }
    private val was = try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }
    private val wasStore = try { Auth.storageProvider } catch (e: UninitializedPropertyAccessException) { null }
    private val wasModeration = Moderation.connect
    private val wasReports = Reports.file
    private val db = File.createTempFile("staff", ".db")
    private val reports = File.createTempFile("reports", ".jsonl").also { it.delete() }

    @BeforeEach fun fresh() {
        Auth.authenticator = auth; Auth.storageProvider = store
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Moderation.connect = LoginTokens.connect!!
        Reports.file = { reports }
        Account.guesses = Guesses(10, Int.MAX_VALUE, 600_000L)
        WorldPreset.forgetGrants()
    }

    @AfterEach fun back() {
        was?.let { Auth.authenticator = it }; wasStore?.let { Auth.storageProvider = it }
        LoginTokens.connect = null; Moderation.connect = wasModeration; Reports.file = wasReports
        WorldPreset.forgetGrants()
        db.delete(); reports.delete()
    }

    private fun account(name: String, rights: Int = 0): String {
        auth.createAccountWith(UserAccountInfo.createDefault().also { it.username = name; it.password = "hunter22"; it.rights = rights })
        return name
    }

    private fun act(who: String, action: String, vararg fields: Pair<String, Any?>) = Staff.act(who, action, mapOf(*fields) + ("session" to sessions[who]))

    /** [name] with two-factor on and a sign-in that has given its code: what granting a role beside other staff takes. */
    private val sessions = HashMap<String, String?>()
    private fun twoFactor(name: String) {
        val secret = TwoFactorTest.unbase32(TwoFactor.begin(name, "test")!!.first)
        TwoFactor.confirm(name, TwoFactor.code(secret, System.currentTimeMillis() / 30_000))!!
        sessions[name] = WebSessions.issue(name)!!.also { TwoFactor.pass(it, name) }
    }

    /** /api/world/staff's password path, which the public proxy passes, asks an owner with two-factor for the code as
     *  every other sign-in does: the password alone grants no role. */
    @Test fun theStaffRoutesPasswordPathAsksTheOwnerForTheCode() {
        served
        val boss = account("codeboss")
        Moderation.record(Moderation.By.OPERATOR, "owner", boss, 1, ""); WorldPreset.forgetGrants()
        val secret = TwoFactorTest.unbase32(TwoFactor.begin(boss, "test")!!.first)
        TwoFactor.confirm(boss, TwoFactor.code(secret, System.currentTimeMillis() / 30_000))!!
        fun post(body: String): Int {
            val c = URL("http://127.0.0.1:${Mcp.port}/api/world/staff").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true
            c.outputStream.use { it.write(body.toByteArray()) }
            return c.responseCode
        }
        assertEquals(401, post("""{"username":"codeboss","password":"hunter22","account":"codeboss","rights":2}"""), "the password alone")
        assertEquals(0, store.getAccountInfo(boss).rights)
        val code = TwoFactor.code(secret, System.currentTimeMillis() / 30_000 + 1)
        assertEquals(200, post("""{"username":"codeboss","password":"hunter22","code":"$code"}"""), "the password and the code")

        // an owner whose second step is a passkey: nothing here can ask for one
        val keyed = account("keyboss"); val site = "site" to "https://example.org"
        Moderation.record(Moderation.By.OPERATOR, "owner", keyed, 1, ""); WorldPreset.forgetGrants()
        assertEquals(200, post("""{"username":"keyboss","password":"hunter22"}"""))
        sessions[keyed] = WebSessions.issue(keyed)
        val begun = act(keyed, "passkey_begin", site)
        assertEquals(200, act(keyed, "passkey_add", *TwoFactorTest.Device().made(begun.second["challenge"])).first, begun.toString())
        assertEquals(403, post("""{"username":"keyboss","password":"hunter22","account":"keyboss","rights":2}"""))
        assertEquals(0, store.getAccountInfo(keyed).rights)
    }

    /** A player is refused everything; a moderator moderates but sets no role and no preset; each change is logged by name. */
    @Test fun eachRoleDoesOnlyWhatItMayAndEveryChangeIsLogged() {
        val pleb = account("pleb"); val mod = account("moddy", 1); val admin = account("admin", 2); val rude = account("rude")
        assertEquals(403 to "staff", act(pleb, "me").let { it.first to it.second["error"] })
        assertEquals(403, act(pleb, "mute", "target" to rude, "duration" to "1h").first)
        assertEquals(listOf("me", "staff", "visitors", "log", "reports", "dismiss", "chat", "settings", "mute", "unmute", "ban", "unban", "kick", "account", "controls", "verify", "totp_begin", "totp_confirm", "passkey_begin", "passkey_add", "passkey_remove"), act(mod, "me").second["may"])

        assertEquals(200, act(mod, "mute", "target" to rude, "duration" to "1h", "reason" to "spam").first)
        assertTrue(store.getAccountInfo(rude).muteEndTime > System.currentTimeMillis())
        assertEquals(400, act(mod, "ban", "target" to rude, "duration" to "perm").first, "a moderator's ban is at most 7 days")
        assertEquals(400, act(mod, "mute", "target" to admin, "duration" to "1h").first, "nor on staff")
        assertEquals(403 to "role", act(mod, "role", "account" to pleb, "role" to "moderator").let { it.first to it.second["error"] })
        assertEquals(403, act(admin, "preset", "preset" to "classic").first)
        assertEquals(0, store.getAccountInfo(pleb).rights)

        @Suppress("UNCHECKED_CAST") val log = act(admin, "log").second["log"] as List<Map<String, Any?>>
        assertEquals(listOf(Triple("moddy", "mute", "rude")), log.map { Triple(it["actor"], it["action"], it["target"]) })
        assertEquals("spam", log[0]["reason"])
        // a banned moderator is no longer staff
        act(admin, "ban", "target" to mod, "duration" to "1d")
        assertEquals(403, act(mod, "me").first)
        // an owner ranks above an administrator whatever its rights (the portal's grant leaves them as they were)
        val boss = account("boss")
        Moderation.record(Moderation.By("operator", 4), "owner", boss, 1, ""); WorldPreset.forgetGrants()
        twoFactor(admin) // beside an owner, an administrator works at the portal only with two-factor on
        assertEquals(400, act(admin, "ban", "target" to boss, "duration" to "1h").first)
        assertEquals(0L, store.getAccountInfo(boss).banEndTime)
    }

    /** An owner grants and takes roles, owner included; the staff list says who granted an owner, and the history every change. */
    @Test fun anOwnerGrantsAndTakesRolesAndTheHistorySaysWho() {
        val boss = account("boss"); val newbie = account("newbie")
        Moderation.record(Moderation.By("operator", 3), "owner", boss, 1, "the first") // as an owner made outside the portal would be
        WorldPreset.forgetGrants()
        assertEquals("owner", act(boss, "me").second["role"])
        twoFactor(boss); twoFactor(newbie)
        assertEquals(400, act(boss, "role", "account" to "ghost", "role" to "moderator").first)
        assertEquals(400, act(boss, "role", "account" to newbie, "role" to "king").first)

        assertEquals(200, act(boss, "role", "account" to newbie, "role" to "administrator").first)
        assertEquals(2, store.getAccountInfo(newbie).rights)
        assertEquals(200, act(boss, "role", "account" to newbie, "role" to "owner", "reason" to "co-owner").first)
        assertEquals("owner", act(newbie, "me").second["role"])
        assertTrue(WorldPreset.ownerName(newbie), "an owner here is an owner in the game's owner panel too")
        @Suppress("UNCHECKED_CAST") val owners = act(boss, "staff").second["owners"] as List<Map<String, Any?>>
        assertEquals(mapOf("account" to newbie, "source" to "granted", "by" to boss), owners.first { it["account"] == newbie }.filterKeys { it != "at" })

        assertEquals(200, act(newbie, "role", "account" to newbie, "role" to "moderator").first)
        assertFalse(WorldPreset.ownerName(newbie))
        assertEquals(1, store.getAccountInfo(newbie).rights)
        @Suppress("UNCHECKED_CAST") val history = act(boss, "staff").second["history"] as List<Map<String, Any?>>
        assertEquals(listOf("newbie:rights:1", "newbie:owner:0", "boss:owner:1", "boss:rights:2", "operator:owner:1"),
            history.map { "${it["actor"]}:${it["action"]}:${it["until"]}" })
    }

    /** The Controls page's list is the code's own: the game's commands as registered, the operator's actions as its
     *  route takes them, and this portal's actions; none is listed that is not there to use. */
    @Test fun theControlsAreReadFromTheCodesOwnLists() {
        val mod = account("moddy", 1); val boss = account("boss")
        Moderation.record(Moderation.By.OPERATOR, "owner", boss, 1, ""); WorldPreset.forgetGrants()
        CommandMapping.register(Command("zzzcheck", Privilege.ADMIN, "::zzzcheck <lt>player<gt>", "Checks a thing.") { _, _ -> })
        val (status, c) = act(mod, "controls")
        assertEquals(200, status, c.toString())
        @Suppress("UNCHECKED_CAST") fun list(k: String) = c[k] as List<Map<String, Any?>>
        assertEquals(mapOf("name" to "zzzcheck", "who" to "administrator", "staff" to false, "usage" to "::zzzcheck <player>", "what" to "Checks a thing."), list("commands").single { it["name"] == "zzzcheck" })
        assertEquals(CommandMapping.getCommands().size, list("commands").size)
        assertEquals(Staff.ACTIONS.keys.toList(), list("portal").map { it["action"] })
        assertEquals("owner", list("portal").single { it["action"] == "delete" }["who"])
        assertEquals(Moderation.OPERATOR.keys.toList(), list("operator").map { it["action"] })
        assertTrue(list("portal").all { it["what"].toString().isNotBlank() } && list("operator").all { it["what"].toString().isNotBlank() })
        // every action listed is one the portal and the operator's route take
        for (a in Staff.ACTIONS.keys) assertTrue(act(boss, a).first != 404, a)
        for (a in Moderation.OPERATOR.keys) {
            val no = runCatching { Moderation.operate(mapOf("action" to a)) }.exceptionOrNull()
            assertFalse(no is Moderation.Refused && no.message.orEmpty().startsWith("actions:"), a)
        }
        assertTrue(runCatching { Moderation.operate(mapOf("action" to "nothing")) }.exceptionOrNull()?.message.orEmpty().startsWith("actions: mute"))
    }

    /** A report stays open until its player is muted, banned, kicked or the report dismissed; a look at chat is logged and opens nothing. */
    @Test fun theReportQueueClosesWhenStaffActAndChatLooksAreLogged() {
        val mod = account("moddy", 1); val rude = account("rude"); val other = account("other")
        Reports.add("victim", rude, "Offensive language", false, chat = listOf("12:00:00 something rude"))
        Reports.add("victim", other, "Spamming", false, chat = emptyList())
        Thread.sleep(5)
        @Suppress("UNCHECKED_CAST") fun queue() = (act(mod, "reports").second["reports"] as List<Map<String, Any?>>).associate { it["target"] to it["open"] }
        assertEquals(mapOf(other to true, rude to true), queue())
        assertEquals(200, act(mod, "chat", "target" to rude).first)
        assertEquals(mapOf(other to true, rude to true), queue())
        act(mod, "mute", "target" to rude, "duration" to "1h")
        act(mod, "dismiss", "target" to other, "reason" to "not spam")
        assertEquals(mapOf(other to false, rude to false), queue())
        @Suppress("UNCHECKED_CAST") val log = act(mod, "log").second["log"] as List<Map<String, Any?>>
        assertEquals(listOf("dismiss", "mute", "chat"), log.map { it["action"] })
    }

    /** An owner saves a preset with minigame switches for the next start; it is logged with what changed. */
    @Test fun anOwnersWorldSettingsAreSavedAndLogged() = try {
        val boss = account("boss")
        Moderation.record(Moderation.By("operator", 3), "owner", boss, 1, ""); WorldPreset.forgetGrants()
        @Suppress("UNCHECKED_CAST") val flags = act(boss, "settings").second["flags"] as List<Map<String, Any?>>
        assertEquals(Preset.FLAGS.keys.toList(), flags.map { it["key"] })
        assertEquals(400, act(boss, "preset", "preset" to "fast").first)
        val (status, saved) = act(boss, "preset", "preset" to "classic", "overrides" to mapOf("xp_multiplier" to 12.0), "flags" to mapOf("enable_castle_wars" to false))
        assertEquals(200, status, saved.toString())
        assertEquals(mapOf("preset" to "classic", "overrides" to mapOf("xp_multiplier" to 12.0), "flags" to mapOf("enable_castle_wars" to false)), Preset.owner())
        val line = Moderation.log(1).single()
        assertEquals(listOf("boss", "preset", "classic"), listOf(line["actor"], line["action"], line["target"]))
        assertTrue(line["reason"].toString().contains("xp_multiplier") && line["reason"].toString().contains("enable_castle_wars"), line.toString())
    } finally { Preset.forget(); Preset.apply(ServerConfigParser.tomlData!!) }

    /** Capacity is an owner's with two-factor on; each change is logged before the website asks the host agent, a list is not. */
    @Test fun capacityIsAnOwnersWithTwoFactorAndEveryChangeIsLogged() {
        val boss = account("boss")
        Moderation.record(Moderation.By("operator", 3), "owner", boss, 1, ""); WorldPreset.forgetGrants()
        // an owner alone, whom nothing else holds to two-factor, is refused here without it
        assertEquals(400, act(boss, "capacity", "op" to "list").first)
        val admin = account("admin", 2); twoFactor(admin)
        assertEquals(403 to "role", act(admin, "capacity", "op" to "list").let { it.first to it.second["error"] })
        twoFactor(boss)
        // a sign-in that has not given its code is answered nothing
        assertEquals(401 to "code", Staff.act(boss, "capacity", mapOf("op" to "list", "session" to WebSessions.issue(boss))).let { it.first to it.second["error"] })
        assertEquals(200, act(boss, "capacity", "op" to "list").first)
        assertEquals(400, act(boss, "capacity", "op" to "reboot").first)
        assertEquals(200, act(boss, "capacity", "op" to "add", "role" to "express", "preset" to "classic").first)
        assertEquals(200, act(boss, "capacity", "op" to "stop", "target" to "express10").first)
        @Suppress("UNCHECKED_CAST") val log = act(boss, "log").second["log"] as List<Map<String, Any?>>
        assertEquals(listOf("boss:capacity:express10:stop", "boss:capacity:express:add: role express, preset classic"),
            log.filter { it["action"] == "capacity" }.map { "${it["actor"]}:${it["action"]}:${it["target"]}:${it["reason"]}" })
    }

    /** The route answers only the website's token and a live session, whose account the world reads itself. */
    @Test fun theRouteNeedsTheWebsitesTokenAndASession() {
        served
        val mod = account("moddy", 1)
        val file = File.createTempFile("signup", ".token").apply { writeText("w3bsite\n") }
        val wasFile = Signup.file
        fun post(path: String, body: Map<String, Any?>, token: String? = "w3bsite"): Pair<Int, Map<*, *>> {
            val call = CompletableFuture.supplyAsync {
                val c = URL("http://127.0.0.1:${Mcp.port}$path").openConnection() as HttpURLConnection
                token?.let { c.setRequestProperty(Signup.HEADER, it) }
                c.requestMethod = "POST"; c.doOutput = true
                c.outputStream.use { it.write(JSONValue.toJSONString(body).toByteArray()) }
                c.responseCode to (JSONValue.parse((if (c.responseCode < 400) c.inputStream else c.errorStream).bufferedReader().readText()) as Map<*, *>)
            }
            while (!call.isDone) { Agents.tick(); Thread.sleep(5) }
            return call.get()
        }
        try {
            Signup.file = { file }
            val session = WebSessions.issue(mod)!!
            assertEquals(403, post("/api/staff/me", mapOf("session" to session), null).first)
            assertEquals(401, post("/api/staff/me", mapOf("session" to "f".repeat(64), "address" to "198.51.100.7")).first)
            assertEquals(200 to "moderator", post("/api/staff/me", mapOf("session" to session, "name" to "boss")).let { it.first to it.second["role"] })
            assertEquals(404, post("/api/staff/nothing", mapOf("session" to session)).first)
        } finally { Signup.file = wasFile; file.delete() }
    }
}
