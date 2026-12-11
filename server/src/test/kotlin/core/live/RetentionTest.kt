package core.live

import TestUtils
import core.game.node.entity.player.info.PlayerMonitor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate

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
