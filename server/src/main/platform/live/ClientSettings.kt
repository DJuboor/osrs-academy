package platform.live

import com.sun.net.httpserver.HttpExchange
import core.ServerConstants
import org.json.simple.JSONValue
import java.io.File

/**
 * A player's client settings, one copy on the world for every client they log in from (the desktop's and the
 * phone's: the client's AcademySync): All Settings, the RuneLite plugins' config and the menu swaps, as the client sent them.
 * GET /api/player/settings?name= answers the copy ({} before the first); PUT (or POST) replaces it. The player's own
 * route (Access: their client's session key), kept at data/academy/client-settings/<account>.json: the copy is the
 * account's, one for all its characters (a joined character's own copy was a second, stale one: logging in as it
 * switched the account's key remapping off).
 */
object ClientSettings {
    /** The most a copy may be: a desktop's whole RuneLite file is about 60 KB, and only what differs from a default comes. */
    const val MAX_BYTES = 512 * 1024

    @Volatile var dir: () -> File = { File(ServerConstants.DATA_PATH ?: "data", "academy/client-settings") }

    /** The account a character's settings are kept under. */
    @Volatile var ownerOf: (String) -> String = { platform.accounts.Characters.owner(it) }

    private fun file(name: String) = File(dir(), "$name.json")

    /** [name]'s copy as JSON text, "{}" when none was ever sent. */
    fun read(name: String): String = file(name).takeIf { it.isFile }?.readText() ?: "{}"

    /** Keeps [json] as [name]'s copy: an object of at most [MAX_BYTES]; the error otherwise, null when kept. */
    @Synchronized fun write(name: String, json: String): String? {
        if (json.length > MAX_BYTES) return "settings are at most $MAX_BYTES bytes"
        if (JSONValue.parse(json) !is Map<*, *>) return "settings are a JSON object"
        val f = file(name)
        f.parentFile.mkdirs()
        val part = File(f.parentFile, "${f.name}.part")
        part.writeText(json)
        if (!part.renameTo(f)) { f.delete(); part.renameTo(f) }
        return null
    }

    /** The route, once Live has checked the asker is [name]'s own client (or the operator). */
    fun handle(ex: HttpExchange, name: String) {
        if (!Regex("[a-z0-9_]{1,12}").matches(name)) return Http.json(ex, mapOf("error" to "no such player"), 400)
        val account = ownerOf(name)
        when (ex.requestMethod) {
            "GET" -> Http.json(ex, JSONValue.parse(read(account)))
            "PUT", "POST" -> {
                val body = String(ex.requestBody.readNBytes(MAX_BYTES + 1))
                val error = write(account, body)
                if (error != null) Http.json(ex, mapOf("error" to error), 400) else Http.json(ex, mapOf("ok" to true))
            }
            else -> Http.json(ex, mapOf("error" to "GET or PUT"), 405)
        }
    }
}
