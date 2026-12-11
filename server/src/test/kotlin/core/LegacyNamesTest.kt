package core

import core.tools.LegacyNames
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager

/** What was written under the project's old name (lab) is found under the new one (core.tools.LegacyNames). */
class LegacyNamesTest {
    /** A host's world folder after the first deploy of the rename: the build's files laid into data/academy, the
     *  world's own still in data/lab. */
    @Test fun aWorldsDataLabMovesIntoDataAcademyKeepingTheBuildsFiles() {
        val data = Files.createTempDirectory("data").toFile()
        try {
            File(data, "lab/copilot").mkdirs()
            File(data, "lab/world-preset.json").writeText("the owner's")
            File(data, "lab/copilot/zander.json").writeText("goals")
            File(data, "lab/presets.json").writeText("old build")
            File(data, "academy").mkdirs()
            File(data, "academy/presets.json").writeText("new build")
            LegacyNames.moveDataFolder(data)
            assertEquals("the owner's", File(data, "academy/world-preset.json").readText())
            assertEquals("goals", File(data, "academy/copilot/zander.json").readText())
            assertEquals("new build", File(data, "academy/presets.json").readText())
            assertFalse(File(data, "lab").exists())
            LegacyNames.moveDataFolder(data) // and again at the next start: nothing to do
            assertEquals("the owner's", File(data, "academy/world-preset.json").readText())
        } finally { data.deleteRecursively() }
    }

    /** The GE's values marker under its old name: taken up, so a world does not apply its remap again. */
    @Test fun aFileUnderItsOldNameIsRenamed() {
        val dir = Files.createTempDirectory("eco").toFile()
        try {
            File(dir, "lab-values-version").writeText("v3")
            assertEquals("v3", LegacyNames.file(dir, "academy-values-version", "lab-values-version").readText())
            assertFalse(File(dir, "lab-values-version").exists())
        } finally { dir.deleteRecursively() }
    }

    /** An account group's database from before the rename: its lab_ tables become academy_ with their rows. */
    @Test fun aGroupsOldTablesAreRenamedWithTheirRows() {
        val db = File.createTempFile("group", ".db")
        try {
            DriverManager.getConnection("jdbc:sqlite:${db.path}").use { c ->
                c.createStatement().use { it.executeUpdate("CREATE TABLE lab_web_sessions (hash TEXT)"); it.executeUpdate("INSERT INTO lab_web_sessions VALUES ('h')") }
                LegacyNames.renameTables(c, "academy_web_sessions", "academy_login_tokens")
                LegacyNames.renameTables(c, "academy_web_sessions") // a second world of the group, at once: done already
                c.createStatement().use { s ->
                    s.executeQuery("SELECT hash FROM academy_web_sessions").use { assertTrue(it.next()); assertEquals("h", it.getString(1)) }
                }
                assertFalse(c.metaData.getTables(null, null, "lab_web_sessions", null).use { it.next() })
                assertFalse(c.metaData.getTables(null, null, "academy_login_tokens", null).use { it.next() }, "none made where none was")
            }
        } finally { db.delete() }
    }
}
