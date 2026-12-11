package platform.live

import com.sun.net.httpserver.HttpExchange
import org.json.simple.JSONValue
import java.io.File
import java.util.concurrent.Executors
import java.util.zip.GZIPOutputStream

/**
 * Fights' replays: a fight with someone in it who is not a scripted bot, or the RL duellists, kept tick by tick
 * ([Fights.frame]: both fighters as the feed draws them, and their kits when they change) so the Fights page plays it
 * back in the game view with both backpacks and gear as they were. One gzipped file a fight under
 * data/logs/live/replays/, the newest [KEEP] kept; written off the game thread.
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
            // written aside and moved into place whole: a reader (the page, the moment a fight ends) never sees half a file
            val tmp = File(dir, "$id.json.gz.tmp")
            GZIPOutputStream(tmp.outputStream()).bufferedWriter().use { JSONValue.writeJSONString(body, it) }
            java.nio.file.Files.move(tmp.toPath(), File(dir, "$id.json.gz").toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            dir.listFiles { f -> f.name.endsWith(".json.gz") }?.sortedByDescending { it.lastModified() }?.drop(KEEP)?.forEach { it.delete() }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun serve(ex: HttpExchange, id: String?) {
        val f = id?.takeIf { ID.matches(it) }?.let { File(dir, "$it.json.gz") }
        if (f == null || !f.isFile) return Http.json(ex, mapOf("error" to "no replay of that fight"), 404)
        Http.jsonGz(ex, f.readBytes())
    }
}
