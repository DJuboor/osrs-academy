package core.live

import TestUtils
import core.ServerConstants
import core.auth.Auth
import core.auth.AuthResponse
import core.auth.ProductionAuthenticator
import core.auth.UserAccountInfo
import core.game.node.entity.skill.Skills
import core.game.system.communication.Contact
import core.game.world.repository.Repository
import core.storage.InMemoryStorageProvider
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import platform.accounts.LoginTokens
import platform.accounts.McpTokens
import platform.accounts.Rename
import platform.accounts.TwoFactor
import platform.agent.Agents
import platform.live.Actor
import platform.live.Erasure
import platform.live.Hiscores
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager

/** The operator's rename (platform.accounts.Rename): the name changes, nothing it owns is left behind. */
class RenameTest {
    companion object { init { TestUtils.preTestSetup() } }

    private val db = File.createTempFile("rename", ".db").also { it.deleteOnExit() }
    private val saves = Files.createTempDirectory("saves").toFile()
    private val kept = Files.createTempDirectory("renames").toFile()
    private val cache = File(saves, "hiscores.tsv")
    private val store = InMemoryStorageProvider()
    private val auth = ProductionAuthenticator().also { it.configureFor(store) }
    private val was = try { Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }
    private val wasSaves = ServerConstants.PLAYER_SAVE_PATH
    private val wasBackups = Rename.backups
    private val wasSnapshots = Erasure.snapshots
    @Volatile private var ticking = true
    private val ticker = Thread { while (ticking) { Agents.tick(); Thread.sleep(5) } }

    @BeforeEach fun fresh() {
        Auth.authenticator = auth
        LoginTokens.connect = { DriverManager.getConnection("jdbc:sqlite:${db.path}") }
        ServerConstants.PLAYER_SAVE_PATH = saves.path
        Rename.backups = { kept }
        Erasure.snapshots = { File(saves, "snapshots") }
        ticker.start()
    }

    @AfterEach fun back() {
        ticking = false; ticker.join()
        was?.let { Auth.authenticator = it }
        LoginTokens.connect = null; db.delete(); saves.deleteRecursively(); kept.deleteRecursively()
        ServerConstants.PLAYER_SAVE_PATH = wasSaves; Rename.backups = wasBackups; Erasure.snapshots = wasSnapshots
    }

    private fun account(name: String, contacts: String = "") = assertTrue(auth.createAccountWith(UserAccountInfo.createDefault().also { it.username = name; it.password = "hunter22"; it.contacts = contacts }))

    @Suppress("UNCHECKED_CAST")
    private fun found(name: String) = Hiscores.view(Hiscores.table, -1, Hiscores.EVERYONE, 1, 50, name)["found"] as Map<String, Any?>?

    /** The new name logs in with the password and the Remember-me token, plays the AI token, stands in a friend's list
     *  (offline in the database, online in memory) and on the hiscores with its XP and rank; the old name is free. */
    @Test fun aRenamedCharacterKeepsItsLoginTokensFriendsAndRank() {
        account("oldname"); account("friend", contacts = "{oldname,2}~{other,0}"); account("rival")
        val n = Skills.SKILL_NAME.size
        val save = File(saves, "oldname.json").apply { writeText("{}") }
        val rivalSave = File(saves, "rival.json").apply { writeText("{}") }
        Hiscores.write(cache, listOf(Hiscores.Row("oldname", Actor.PERSON, IntArray(n) { 60 }, IntArray(n) { 300_000 }, save.lastModified()),
            Hiscores.Row("rival", Actor.PERSON, IntArray(n) { 70 }, IntArray(n) { 900_000 }, rivalSave.lastModified())))
        Hiscores.refresh(saves, cache) { emptyList() }
        assertEquals(2, found("oldname")!!["rank"])
        File(saves, "snapshots").mkdirs(); File(saves, "snapshots/2026-12-08.json").writeText("{\"oldname\":{\"total\":1380}}")
        val remember = LoginTokens.issue("oldname", "laptop")!!
        val ai = McpTokens.issue("oldname", "claude")!!
        TwoFactor.confirm("oldname", TwoFactor.code(tests.TwoFactorTest.unbase32(TwoFactor.begin("oldname", "test")!!.first), System.currentTimeMillis() / 30_000))!!
        val pal = TestUtils.getMockPlayer("pal")
        pal.details.communication.contacts["oldname"] = Contact("oldname")
        try {
            val out = Rename.apply("Oldname", "Mod Ada")
            assertEquals(AuthResponse.Success, auth.checkLogin("mod_ada", "hunter22").first)
            assertEquals(AuthResponse.Success, auth.checkLogin("mod_ada", remember).first, "the Remember-me token")
            assertEquals("mod_ada", McpTokens.account(ai))
            assertTrue(TwoFactor.on("mod_ada") && !TwoFactor.on("oldname"), "its two-factor at the staff portal")
            assertFalse(store.checkUsernameTaken("oldname"), "the old name is free")
            assertEquals(AuthResponse.InvalidCredentials, auth.checkLogin("oldname", "hunter22").first)
            assertEquals("{mod_ada,2}~{other,0}", store.getAccountInfo("friend").contacts, "an offline friend's list, the rank kept")
            assertTrue("mod_ada" in pal.details.communication.contacts && "oldname" !in pal.details.communication.contacts, "an online friend's list")
            assertTrue(File(saves, "mod_ada.json").isFile && !save.exists())
            assertEquals(2, found("Mod Ada")!!["rank"]); assertEquals(null, found("oldname"))
            Hiscores.refresh(saves, cache) { emptyList() }
            assertEquals(2, found("Mod Ada")!!["rank"], "and after the next build")
            assertEquals(300_000L * n, Hiscores.table.rows.first { it.name == "mod_ada" }.totalXp)
            assertTrue("\"mod_ada\"" in File(saves, "snapshots/2026-12-08.json").readText())
            assertTrue(File(out["backup"].toString(), "players/oldname.json").isFile, "the save was copied first")
        } finally { Repository.removePlayer(pal) }
    }

    /** Refused: the character logged in, a name taken, a name the game does not allow. A staff name is allowed here. */
    @Test fun anOnlineCharacterOrATakenNameIsRefused() {
        account("oldname"); account("taken")
        val p = TestUtils.getMockPlayer("oldname")
        try { assertTrue("logged in" in assertThrows(Rename.Refused::class.java) { Rename.apply("oldname", "Mod Ada") }.message!!) }
        finally { Repository.removePlayer(p) }
        assertTrue("taken" in assertThrows(Rename.Refused::class.java) { Rename.check("oldname", "Taken") }.message!!)
        assertTrue("taken" in assertThrows(Rename.Refused::class.java) { Rename.apply("oldname", "Taken") }.message!!)
        assertThrows(Rename.Refused::class.java) { Rename.check("oldname", "Thirteen chars") }
        assertEquals(true, Rename.check("oldname", "Mod Ada")["ok"])
        assertTrue(store.checkUsernameTaken("oldname"))
    }
}
