package core.live

import core.auth.Auth
import core.auth.ProductionAuthenticator
import core.auth.UserAccountInfo
import core.storage.InMemoryStorageProvider
import org.json.simple.JSONValue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.accounts.LoginTokens
import platform.live.Moderation
import platform.live.ReportOutbox
import platform.live.PlayerReports
import platform.live.Staff
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import java.util.Base64

/**
 * The staff portal's Player reports tab (platform.live.PlayerReports, world.player_reports): an administrator or owner
 * lists the world's bug reports and feature requests, opens one whole, downloads its zip and marks it handled (out of
 * the outbox, logged); a moderator or player is refused; with the dial off the actions are not found.
 */
class PlayerReportsTest {
    private val store = InMemoryStorageProvider()
    private val auth = ProductionAuthenticator().also { it.configureFor(store) }
    private val was = try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }
    private val wasStore = try { Auth.storageProvider } catch (e: UninitializedPropertyAccessException) { null }
    private val wasModeration = Moderation.connect
    private val wasDir = ReportOutbox.dir
    private val db = File.createTempFile("prstaff", ".db")
    private val root = Files.createTempDirectory("prdata").toFile()

    @BeforeEach fun fresh() {
        core.ServerConstants.PLAYER_REPORTS = true
        Auth.authenticator = auth; Auth.storageProvider = store
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        Moderation.connect = LoginTokens.connect!!
        ReportOutbox.dir = File(root, "reports")
    }

    @AfterEach fun back() {
        core.ServerConstants.PLAYER_REPORTS = false
        was?.let { Auth.authenticator = it }; wasStore?.let { Auth.storageProvider = it }
        LoginTokens.connect = null; Moderation.connect = wasModeration; ReportOutbox.dir = wasDir
        db.delete(); root.deleteRecursively()
    }

    private fun account(name: String, rights: Int) =
        name.also { auth.createAccountWith(UserAccountInfo.createDefault().also { it.username = name; it.password = "hunter22"; it.rights = rights }) }

    private fun report(id: String, kind: String, player: String, text: String) {
        ReportOutbox.dir.mkdirs()
        val json = JSONValue.toJSONString(mapOf("id" to id, "kind" to kind, "player" to player, "text" to text, "time" to "2026-12-13T01:02:03Z"))
        File(ReportOutbox.dir, "$id.zip").writeBytes(ReportOutbox.zip(linkedMapOf("report.json" to json.toByteArray(),
            "screen.jpg" to byteArrayOf(1, 2, 3), "client.log" to "line one\nline two".toByteArray(), "state.json" to "{\"x\":1}".toByteArray())))
    }

    @Suppress("UNCHECKED_CAST")
    private fun list(r: Pair<Int, Map<String, Any?>>) = (r.second["reports"] as List<Map<String, Any?>>)

    @Test fun anAdministratorReadsAndHandlesReports() {
        val admin = account("admin", 2)
        report("20261212-090000-alice", "bug", "alice", "the door is stuck")
        report("20261213-010203-bob", "feature", "bob", "more bank space " + "y".repeat(400))
        File(ReportOutbox.dir, ".20261213-020000-c.zip.part").writeText("half")
        File(ReportOutbox.dir, "test-1-x.zip").writeBytes(ReportOutbox.zip(mapOf("report.json" to "{}".toByteArray())))

        val l = Staff.act(admin, "bugreports", emptyMap<String, Any?>())
        assertEquals(200, l.first)
        assertEquals(listOf("20261213-010203-bob", "20261212-090000-alice"), list(l).map { it["id"] }, "newest first, no part or Beta result")
        assertEquals("feature", list(l)[0]["kind"])
        assertTrue((list(l)[0]["text"] as String).length <= PlayerReports.PREVIEW + 3)

        val one = Staff.act(admin, "bugreport", mapOf("target" to "20261213-010203-bob")).second
        @Suppress("UNCHECKED_CAST") val files = (one["files"] as List<Map<String, Any?>>).associateBy { it["name"] }
        assertEquals("bob", (one["report"] as Map<*, *>)["player"])
        assertEquals("image/jpeg", files["screen.jpg"]!!["type"])
        assertEquals(listOf<Byte>(1, 2, 3), Base64.getDecoder().decode(files["screen.jpg"]!!["data"] as String).toList())
        assertEquals("line one\nline two", files["client.log"]!!["text"])

        val zip = Staff.act(admin, "bugreport_zip", mapOf("target" to "20261213-010203-bob")).second
        assertTrue(Base64.getDecoder().decode(zip["data"] as String).contentEquals(File(ReportOutbox.dir, "20261213-010203-bob.zip").readBytes()))

        // handled: out of the outbox (whose size counts against the world's cap), listed only with handled, logged
        assertEquals(true, Staff.act(admin, "bugreport_done", mapOf("target" to "20261213-010203-bob")).second["ok"])
        assertFalse(File(ReportOutbox.dir, "20261213-010203-bob.zip").exists())
        assertTrue(File(PlayerReports.handled(), "20261213-010203-bob.zip").exists())
        assertEquals(listOf("20261212-090000-alice"), list(Staff.act(admin, "bugreports", emptyMap<String, Any?>())).map { it["id"] })
        val all = list(Staff.act(admin, "bugreports", mapOf("handled" to true)))
        assertEquals(listOf(true, false), all.map { it["handled"] })
        assertEquals(true, Staff.act(admin, "bugreport", mapOf("target" to "20261213-010203-bob")).second["handled"])
        val log = Moderation.log(5, null, listOf("bugreport"))
        assertEquals(listOf(Triple("admin", "bob", "handled 20261213-010203-bob")), log.map { Triple(it["actor"], it["target"], it["reason"]) })

        // and open again
        Staff.act(admin, "bugreport_done", mapOf("target" to "20261213-010203-bob", "open" to true))
        assertTrue(File(ReportOutbox.dir, "20261213-010203-bob.zip").exists())
    }

    @Test fun onlyAPlainReportNameIsRead() {
        val admin = account("admin", 2)
        File(root, "secret.zip").writeBytes(ReportOutbox.zip(mapOf("report.json" to "{}".toByteArray())))
        for (bad in listOf("../secret", "test-1-x", "", ".hidden", "a/b"))
            assertEquals(400, Staff.act(admin, "bugreport", mapOf("target" to bad)).first, bad)
        // a zip larger than the world writes is never read, nor sent
        ReportOutbox.dir.mkdirs()
        File(ReportOutbox.dir, "20261213-010203-big.zip").writeBytes(ByteArray((PlayerReports.ZIP_MAX + 1).toInt()))
        assertEquals(400, Staff.act(admin, "bugreport", mapOf("target" to "20261213-010203-big")).first)
        assertEquals(400, Staff.act(admin, "bugreport_zip", mapOf("target" to "20261213-010203-big")).first)
        // a zip with a path in it is refused, not unpacked
        File(ReportOutbox.dir, "20261213-010203-evil.zip").outputStream().use { o ->
            java.util.zip.ZipOutputStream(o).use { z -> z.putNextEntry(java.util.zip.ZipEntry("../report.json")); z.write("{}".toByteArray()); z.closeEntry() } }
        assertEquals(400, Staff.act(admin, "bugreport", mapOf("target" to "20261213-010203-evil")).first)
    }

    @Test fun moderatorsAndPlayersAreRefused() {
        report("20261213-010203-bob", "bug", "bob", "x")
        for (who in listOf(account("moddy", 1), account("pleb", 0)))
            for (a in PlayerReports.ACTIONS.keys)
                assertEquals(403, Staff.act(who, a, mapOf("target" to "20261213-010203-bob")).first, "$who $a")
        assertTrue(File(ReportOutbox.dir, "20261213-010203-bob.zip").exists())
    }

    @Test fun theActionsAreAnAdministratorsOffTheGameThreadAndGoneWithTheDialOff() {
        val admin = account("admin", 2)
        for (a in PlayerReports.ACTIONS.keys) {
            assertEquals(2, Staff.MAY[a], a)
            assertTrue(a in Staff.OFF_TICK, "$a reads files: never on the game thread")
        }
        core.ServerConstants.PLAYER_REPORTS = false
        for (a in PlayerReports.ACTIONS.keys) {
            assertFalse(a in Staff.MAY, a)
            assertEquals(404, Staff.act(admin, a, emptyMap<String, Any?>()).first, a)
        }
        @Suppress("UNCHECKED_CAST") val may = Staff.act(admin, "me", emptyMap<String, Any?>()).second["may"] as List<String>
        assertFalse("bugreports" in may, "the portal hides the tab")
    }
}
