import platform.integrations.sqlite.SQLiteProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files

class SQLiteProviderTest {
    @Test fun aDatabaseIsKeptInWriteAheadLogMode() {
        val dir = Files.createTempDirectory("sqlite")
        val db = SQLiteProvider(dir.resolve("t.db").toString(), hashMapOf("a" to "CREATE TABLE a (x INTEGER)"))
        db.initTables()
        var mode = ""
        db.run { c -> c.createStatement().executeQuery("PRAGMA journal_mode").use { r -> r.next(); mode = r.getString(1) } }
        assertEquals("wal", mode, "another world's write must not hold this world's reads")
    }

    private fun db() = SQLiteProvider(Files.createTempDirectory("sqlite").resolve("t.db").toString(), hashMapOf("a" to "CREATE TABLE a (x INTEGER)")).also { it.initTables() }
    private fun SQLiteProvider.sum(): Int { var n = 0; run { c -> n = c.createStatement().executeQuery("SELECT COALESCE(SUM(x), 0) FROM a").let { it.next(); it.getInt(1) } }; return n }

    /** A thousand reads, as the bots' price checks make in a tick, open the file once. */
    @Test fun callsShareOneConnection() {
        val db = db(); val before = db.opened
        repeat(1000) { db.sum() }
        assertTrue(db.opened - before <= 1, "${db.opened - before} connections for 1,000 reads")
    }

    /** A read left unfinished by one call does not hold the next to the data as it stood: another world's write is seen. */
    @Test fun aReadLeftOpenHidesNoLaterWrite() {
        val file = Files.createTempDirectory("sqlite").resolve("t.db").toString()
        val (here, there) = List(2) { SQLiteProvider(file, hashMapOf("a" to "CREATE TABLE a (x INTEGER)")).also { it.initTables() } }
        here.run { c -> c.createStatement().execute("INSERT INTO a VALUES (1), (2), (3)") }
        here.run { c -> c.createStatement().executeQuery("SELECT x FROM a").next() } // one row of three, never closed
        there.run { c -> c.createStatement().execute("INSERT INTO a VALUES (10)") }
        assertEquals(16, here.sum())
        here.run { c -> c.createStatement().execute("INSERT INTO a VALUES (100)") } // and it can still write
        assertEquals(116, there.sum())
    }

    /** A transaction a call leaves open, or throws out of, is undone, and the next call is its own. */
    @Test fun aTransactionLeftOpenIsUndone() {
        val db = db()
        db.run { c -> c.autoCommit = false; c.createStatement().execute("INSERT INTO a VALUES (5)") }
        assertEquals(0, db.sum())
        assertThrows(IllegalStateException::class.java) { db.run { c -> c.autoCommit = false; c.createStatement().execute("INSERT INTO a VALUES (5)"); error("stopped") } }
        assertEquals(0, db.sum())
        db.run { c -> c.createStatement().execute("INSERT INTO a VALUES (7)") }
        assertEquals(7, db.sum())
    }

    /** A caller that comes while another makes call after call waits for the one running, not for the last of them (the game thread, behind the price list). */
    @Test fun aLoopOfCallsLetsAnotherIn() {
        val db = db(); val calls = java.util.concurrent.atomic.AtomicInteger(); var most = 0
        repeat(20) {
            val from = calls.get()
            val loop = kotlin.concurrent.thread { repeat(50) { db.run { calls.incrementAndGet(); Thread.sleep(1) } } }
            while (calls.get() == from) Thread.onSpinWait()
            val asked = calls.get()
            db.run { most = maxOf(most, calls.get() - asked) }
            loop.join()
        }
        assertTrue(most <= 3, "let in after $most more calls of 50")
    }
}
