package platform.integrations.sqlite

import core.api.log
import core.tools.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.sqlite.SQLiteDataSource
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.sql.Connection
import java.sql.SQLException
import java.sql.Statement
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

class SQLiteProvider (private val path: String, private val expectedTables: HashMap<String,String>? = null) {
    /**
     * The one connection, kept open from call to call: opening the file took milliseconds, and the bots' price checks did it
     * hundreds of times in a tick of the game thread, a second's freeze. A [run] leaves nothing on it ([tidy]).
     */
    private var connection: Connection? = null
    private var shown: Connection? = null
    private val made = ArrayList<Statement>()
    private var connectionRefs = 0
    /** Connections opened so far. */
    var opened = 0
        private set
    /** academy: how long [run] waits for the database before failing the call (tests shorten it). */
    var lockWaitMs = 10000L
    /** Fair, so a caller waits for the call that is running: else a loop of calls takes it again each time, and the game thread waits for the whole loop. */
    private val dbRunLock = ReentrantLock(true)
    private val coroutineScope = CoroutineScope(Dispatchers.IO)
    private lateinit var sqlitePath: String

    fun initTables(tableCreatedCallback: ((String) -> Unit)? = null) {
        val pathTokens = File(path).absolutePath.split(File.separator)
        val file = pathTokens.last()
        val parentDir = pathTokens.dropLast(1).joinToString(File.separator)

        if (!File(parentDir).exists())
            File(parentDir).mkdirs()
        sqlitePath = parentDir + File.separator + file
        if (expectedTables?.isEmpty() != false) return
        run {
            with(it.prepareStatement(TABLE_CHECK)) {
                for ((table, create) in expectedTables) {
                    setString(1, table)
                    val res = executeQuery()
                    if (!res.next())
                        with(it.createStatement()) { execute(create.replaceFirst("CREATE TABLE ", "CREATE TABLE IF NOT EXISTS ")); tableCreatedCallback?.invoke(table) } // academy: test JVMs sharing one file race between the check and the create
                }
            }
        }
    }

    fun pruneOldData (daysToKeep: Int, timestampFieldName: String = "ts") {
        if (expectedTables?.isEmpty() != false) return
        val timeDiff = daysToKeep * 24 * 60 * 60
        val nowTime = System.currentTimeMillis() / 1000
        run {
            with (it.createStatement()) {
                for ((table, _) in expectedTables) {
                    execute("DELETE FROM $table WHERE $timestampFieldName <= ${nowTime - timeDiff};")
                }
            }
        }
    }

    fun runAsync (closure: (conn: Connection) -> Unit) : Job {
        return coroutineScope.launch { run (closure) }
    }

    fun run (closure: (conn: Connection) -> Unit) {
        // academy: the lock's result is honoured: a caller that cannot have the database in [lockWaitMs] fails with a clear
        // error instead of going on without the lock (and then unlocking a lock it does not hold); a wait over 50 ms is
        // logged; and the lock is given back when the closure throws, not left held for good
        val waited = System.currentTimeMillis()
        if (!dbRunLock.tryLock(lockWaitMs, TimeUnit.MILLISECONDS))
            throw IllegalStateException("database $path is busy: no lock within $lockWaitMs ms")
        try {
            (System.currentTimeMillis() - waited).let { if (it > 50) log(this::class.java, Log.WARN, "waited $it ms for the lock on $path (${Thread.currentThread().name})") }
            connectionRefs++
            var whole = false
            try {
                closure.invoke(connect())
                whole = true
            } finally {
                connectionRefs--
                if (connectionRefs == 0) tidy(whole)
            }
        } finally {
            dbRunLock.unlock()
        }
    }

    // academy: only ever called from [run], which holds dbRunLock (a second lock here had its result ignored too)
    private fun connect(): Connection
    {
        if (connection == null || connection!!.isClosed || connectionRefs == 1 && !File(sqlitePath).exists())
        {
            connection?.close()
            val ds = SQLiteDataSource()
            ds.url = "jdbc:sqlite:$sqlitePath"
            // academy: write-ahead log: the worlds share these files, and with the rollback journal one world's write held
            // every other world's reads (a game-thread call among them) for up to half a second
            ds.setJournalMode("WAL")
            connection = ds.connection
            opened++
            shown = watched(connection!!)
        }
        return shown!!
    }

    /** [con] as a closure sees it: what statements it makes are noted ([made]). */
    private fun watched(con: Connection): Connection = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Connection::class.java)) { _, method, args ->
        try { method.invoke(con, *(args ?: emptyArray())).also { if (it is Statement) made += it } }
        catch (e: InvocationTargetException) { throw e.targetException }
    } as Connection

    /**
     * After a [run]: its statements are closed, for a read left unfinished would hold every later read to the data as it stood
     * then (the worlds share these files), and a transaction left open is undone. One whose closure threw ([whole] false)
     * loses its connection.
     */
    private fun tidy(whole: Boolean) {
        val con = connection ?: return
        try {
            for (statement in made) statement.close()
            if (!con.isClosed && !con.autoCommit) { con.rollback(); con.autoCommit = true }
            if (!whole) con.close()
        } catch (e: SQLException) {
            con.close()
        } finally { made.clear() }
    }

    companion object {
        const val TABLE_CHECK = "SELECT name FROM sqlite_master WHERE type='table' AND name=?;"
    }
}