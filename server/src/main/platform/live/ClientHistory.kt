package platform.live

import com.sun.net.httpserver.HttpExchange
import core.ServerConstants
import org.json.simple.JSONValue
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

/**
 * What the client's plugins gathered for a character (loot, XP, farming, its banks), a copy for each computer or browser it is
 * played from (the client's AcademyHistory), so that a lost settings file, a reinstalled Windows or a new computer does not lose it.
 * GET /api/player/history?name= answers {"copies": [newest first], "restored": {id: copy}}; PUT {"device", "keys"} keeps that
 * computer's. At data/academy/client-history/<character>/<device>.json, with the last copy of each of its [DAYS] earlier days
 * under old/; restored-<id>.json is the operator's, put there by hand: every client of the character adds it to its own once.
 */
object ClientHistory {
    /** The most one copy may be: 500 monsters' loot is about 150 KB. */
    const val MAX_BYTES = 512 * 1024
    const val DEVICES = 8
    const val DAYS = 2
    private val DEVICE = Regex("[0-9a-f]{16}")
    private val NAME = Regex("[a-z0-9_]{1,12}")
    private val RESTORED = Regex("restored-([a-z0-9-]{1,40})\\.json")

    @Volatile var dir: () -> File = { File(ServerConstants.DATA_PATH ?: "data", "academy/client-history") }

    private fun devices(d: File) = d.listFiles { f -> DEVICE.matches(f.name.removeSuffix(".json")) && f.name.endsWith(".json") }.orEmpty().sortedByDescending { it.lastModified() }

    private fun parse(f: File): Map<*, *>? = try { JSONValue.parse(f.readText()) as? Map<*, *> } catch (_: Exception) { null }

    fun read(name: String): Map<String, Any?> {
        val d = File(dir(), name)
        return mapOf("copies" to devices(d).mapNotNull { parse(it) },
            "restored" to d.listFiles().orEmpty().mapNotNull { f -> RESTORED.matchEntire(f.name)?.let { m -> parse(f)?.let { m.groupValues[1] to it } } }.toMap())
    }

    /** Keeps [json]'s keys as its device's copy of [name]; the error otherwise, null when kept. */
    @Synchronized fun write(name: String, json: String, now: Long = System.currentTimeMillis()): String? {
        if (json.toByteArray().size > MAX_BYTES) return "history is at most $MAX_BYTES bytes"
        val m = JSONValue.parse(json) as? Map<*, *> ?: return "history is a JSON object"
        val device = (m["device"] as? String)?.takeIf { DEVICE.matches(it) } ?: return "device?"
        val keys = m["keys"] as? Map<*, *> ?: return "keys?"
        if (keys.values.any { it !is String }) return "keys are text"
        val d = File(dir(), name)
        val f = File(d, "$device.json")
        d.mkdirs()
        val day = SimpleDateFormat("yyyyMMdd")
        if (f.isFile && day.format(Date(f.lastModified())) != day.format(Date(now))) {
            val old = File(d, "old")
            f.copyTo(File(old, "$device-${day.format(Date(f.lastModified()))}.json"), overwrite = true)
            old.listFiles { o -> o.name.startsWith("$device-") }.orEmpty().sortedByDescending { it.name }.drop(DAYS).forEach { it.delete() }
        }
        val part = File(d, "${f.name}.part")
        part.writeText(JSONValue.toJSONString(keys))
        java.nio.file.Files.move(part.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        for (gone in devices(d).filter { it != f }.drop(DEVICES - 1)) {
            gone.delete()
            File(d, "old").listFiles { o -> o.name.startsWith(gone.name.removeSuffix(".json") + "-") }.orEmpty().forEach { it.delete() }
        }
        return null
    }

    /** A renamed character keeps its copies, now under [new] (platform.accounts.Rename); whether it had any. */
    @Synchronized fun rename(old: String, new: String): Boolean = File(dir(), old).let { it.isDirectory && it.renameTo(File(dir(), new)) }

    /** A deleted character's are gone: a later one of that name starts with none. */
    @Synchronized fun forget(name: String) { if (NAME.matches(name)) File(dir(), name).deleteRecursively() }

    /** The route, once Live has checked the asker is [name]'s own client. */
    fun handle(ex: HttpExchange, name: String) {
        if (!NAME.matches(name)) return Http.json(ex, mapOf("error" to "no such player"), 400)
        when (ex.requestMethod) {
            "GET" -> Http.json(ex, read(name))
            "PUT", "POST" -> {
                val error = write(name, String(ex.requestBody.readNBytes(MAX_BYTES + 1)))
                if (error != null) Http.json(ex, mapOf("error" to error), 400) else Http.json(ex, mapOf("ok" to true))
            }
            else -> Http.json(ex, mapOf("error" to "GET or PUT"), 405)
        }
    }
}
