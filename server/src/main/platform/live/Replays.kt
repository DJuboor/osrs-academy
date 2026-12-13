package platform.live

import com.sun.net.httpserver.HttpExchange
import org.json.simple.JSONValue
import java.io.File
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Fights' replays: a fight with someone in it who is not a scripted bot, or the RL duellists, kept tick by tick
 * ([Fights.frame]: both fighters as the feed draws them, and their kits when they change) so the Fights page plays it
 * back in the game view with both backpacks and gear as they were. One gzipped file a fight under
 * data/logs/live/replays/, the newest [KEEP] kept; written off the game thread. A League match's replay leaves for
 * LeagueReplays' keeping ([take]), which keeps it by its own rules.
 *   GET /api/fights/replay?id=<fight id>
 */
object Replays {
    private val dir = File("data/logs/live/replays")
    private const val KEEP = 200
    private val ID = Regex("[A-Za-z0-9._-]{1,120}")
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "replays").apply { isDaemon = true } }

    fun save(id: String, body: Map<String, Any?>) = writer.execute {
        try {
            dir.mkdirs()
            write(File(dir, "$id.json.gz"), body)
            dir.listFiles { f -> f.name.endsWith(".json.gz") }?.sortedByDescending { it.lastModified() }?.drop(KEEP)?.forEach { it.delete() }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /** [body] gzipped into [f], written aside and moved into place whole: a reader (the page, the moment a fight ends)
     *  never sees half a file. */
    private fun write(f: File, body: Map<String, Any?>) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        GZIPOutputStream(tmp.outputStream()).bufferedWriter().use { JSONValue.writeJSONString(body, it) }
        java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
    }

    /** Fight [id]'s replay moved to [to] as [edit] makes it, after every save before it; [done] is told its bytes. */
    fun take(id: String, to: File, edit: (Map<String, Any?>) -> Map<String, Any?>, done: (Long) -> Unit) = writer.execute {
        try {
            val f = File(dir, "$id.json.gz").takeIf { ID.matches(id) && it.isFile } ?: return@execute
            @Suppress("UNCHECKED_CAST")
            val body = GZIPInputStream(f.inputStream()).bufferedReader().use { JSONValue.parse(it) } as Map<String, Any?>
            to.parentFile.mkdirs()
            write(to, edit(body))
            f.delete()
            done(to.length())
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun serve(ex: HttpExchange, id: String?) {
        val f = id?.takeIf { ID.matches(it) }?.let { File(dir, "$it.json.gz").takeIf { f -> f.isFile } ?: LeagueReplays.file(it) }
        if (f == null || !f.isFile) return Http.json(ex, mapOf("error" to "no replay of that fight"), 404)
        Http.jsonGz(ex, f.readBytes())
    }
}
