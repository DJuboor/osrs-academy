import platform.integrations.sqlite.SQLiteProvider
import org.junit.jupiter.api.Assertions.assertEquals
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
}
