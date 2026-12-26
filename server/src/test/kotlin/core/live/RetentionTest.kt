package core.live

import TestUtils
import core.ServerConstants
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.PlayerMonitor
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import java.time.LocalDate
import kotlin.concurrent.thread

import platform.live.Academy
import platform.live.Retention
class RetentionTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** Day files older than the days kept go; the rest, and files that are not a day's, stay; 0 keeps everything. */
    @Test fun oldDayFilesAreRemoved() {
        val dir = Files.createTempDirectory("chat").toFile()
        val today = LocalDate.of(2026, 11, 17)
        for (n in listOf("2026-11-01.jsonl", "2026-11-03.jsonl", "2026-11-04.jsonl", "2026-11-17.jsonl", "notes.txt")) File(dir, n).writeText("x")
        assertEquals(0, Retention.sweep(dir, 0, today))
        assertEquals(1, Retention.sweep(dir, 14, today.minusDays(1)), "the 1st is more than 14 days before the 16th")
        assertEquals(setOf("2026-11-03.jsonl", "2026-11-04.jsonl", "2026-11-17.jsonl", "notes.txt"), dir.list()!!.toSet())
        dir.deleteRecursively()
    }

    /** The player log database loses the rows older than the days kept, and only those. */
    @Test fun oldPlayerLogRowsArePruned() {
        val p = TestUtils.getMockPlayer("retention")
        PlayerMonitor.logChat(p, "public", "hello")
        PlayerMonitor.flushRemainingEventsImmediately()
        assertEquals(0, PlayerMonitor.prune(0), "0 keeps everything")
        PlayerMonitor.prune(30) // rows other runs left
        assertEquals(0, PlayerMonitor.prune(30), "a row written just now is kept")
        assertTrue(PlayerMonitor.prune(30, System.currentTimeMillis() + 31 * 86_400_000L) >= 1, "31 days on, it goes")
    }

    private fun rows(p: Player): Int = DriverManager.getConnection("jdbc:sqlite:${ServerConstants.LOGS_PATH}playerlogs.db").use { c ->
        c.createStatement().use { s -> s.executeQuery("SELECT COUNT(*) FROM chat_logs WHERE uid = ${p.details.uid} AND message = 'kept'").use { it.next(); it.getInt(1) } }
    }

    /** Two servers write the player log during an update's crossing: a row the other's write holds out is written after it. */
    @Test fun aRowTheDatabaseWasTooBusyForIsWrittenLater() {
        val p = TestUtils.getMockPlayer("busylog"); p.details.accountInfo.uid = 990_001
        PlayerMonitor.forget(p.details.uid)
        DriverManager.getConnection("jdbc:sqlite:${ServerConstants.LOGS_PATH}playerlogs.db").use { other ->
            other.createStatement().use { it.execute("BEGIN IMMEDIATE") }
            repeat(3) { PlayerMonitor.logChat(p, "public", "kept") }
            val release = thread { Thread.sleep(4000); other.createStatement().use { it.execute("COMMIT") } } // past the 3 seconds a write waits
            PlayerMonitor.flushRemainingEventsImmediately()
            release.join()
        }
        assertEquals(3, rows(p))
        PlayerMonitor.forget(p.details.uid)
    }

    /** A row that can never be written is left out, and those behind it are written. */
    @Test fun aRowThatFailsHoldsUpNoneBehindIt() {
        val p = TestUtils.getMockPlayer("badrow"); p.details.accountInfo.uid = 990_002
        PlayerMonitor.forget(p.details.uid)
        log { it.execute("CREATE TRIGGER IF NOT EXISTS badrow BEFORE INSERT ON xp_gains WHEN NEW.uid = 990002 BEGIN SELECT RAISE(ABORT, 'never'); END") }
        try {
            PlayerMonitor.logXpGains(p, listOf(Skills.ATTACK to 1.0))
            PlayerMonitor.logChat(p, "public", "kept")
            PlayerMonitor.flushRemainingEventsImmediately()
            assertEquals(1, rows(p))
        } finally { log { it.execute("DROP TRIGGER IF EXISTS badrow") } }
        PlayerMonitor.forget(p.details.uid)
    }

    private fun <T> log(use: (java.sql.Statement) -> T): T = DriverManager.getConnection("jdbc:sqlite:${ServerConstants.LOGS_PATH}playerlogs.db").use { c -> c.createStatement().use(use) }

    /** What a player gained in every skill is in the skill's own column, their name as it is written. */
    @Test fun everySkillsExperienceHasItsColumn() {
        val p = TestUtils.getMockPlayer("o'xp"); p.details.accountInfo.uid = 990_003
        PlayerMonitor.forget(p.details.uid)
        PlayerMonitor.logXpGains(p, Skills.SKILL_NAME.indices.map { it to it + 0.5 })
        PlayerMonitor.flushRemainingEventsImmediately()
        val row = log { s -> s.executeQuery("SELECT * FROM xp_gains WHERE uid = 990003").use { r -> assertTrue(r.next(), "written"); (listOf("player") + Skills.SKILL_NAME).map { r.getObject(it.lowercase()) } } }
        assertEquals(listOf<Any>(p.name) + Skills.SKILL_NAME.indices.map { it + 0.5 }, row)
        PlayerMonitor.forget(p.details.uid)
    }

    /** A log file made before a skill was gets the skill's column, its rows kept. */
    @Test fun anOlderLogGetsTheColumnsItLacks() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { c ->
            c.createStatement().use { s ->
                s.execute(PlayerMonitor.expectedTables["xp_gains"]!!.replace(", \"dungeoneering\" INTEGER", ""))
                s.execute("INSERT INTO xp_gains(player, summoning) VALUES ('old', 7)")
                repeat(2) { PlayerMonitor.addSkills(c) } // the second finds nothing to do
                s.execute("UPDATE xp_gains SET dungeoneering = 9")
                s.executeQuery("SELECT player, summoning, dungeoneering FROM xp_gains").use { it.next(); assertEquals(listOf("old", 7, 9), (1..3).map(it::getObject)) }
            }
        }
    }

    /** The hiscores parse a save once and again only when the file changes. */
    @Test fun aSaveIsParsedOncePerChange() {
        val f = File.createTempFile("saved", ".json")
        f.writeText("""{"skills":[{"id":"0","static":"40","experience":"37224.0"}],"core_data":{"location":"3222,3218,0"}}""")
        val first = Academy.savedOnce(f)!!
        assertEquals(40, first.levels[0])
        assertSame(first, Academy.savedOnce(f))
        f.writeText("""{"skills":[{"id":"0","static":"41","experience":"41171.0"}],"core_data":{"location":"3222,3218,0"}}""")
        f.setLastModified(f.lastModified() + 5000)
        val second = Academy.savedOnce(f)!!
        assertNotSame(first, second)
        assertEquals(41, second.levels[0])
        f.delete()
    }
}
