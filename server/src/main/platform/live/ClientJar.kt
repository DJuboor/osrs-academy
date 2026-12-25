package platform.live

import com.sun.net.httpserver.HttpExchange
import core.ServerConstants
import org.json.simple.JSONValue
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * The client jar `just ship` places in the world's data (academy/client/client.jar) and the deploy history beside it
 * (academy/client/ships.jsonl, a line a ship: time, sha, line, client, required, version, notes), for friends' clients that keep themselves
 * current (the client's AcademyUpdate): GET /api/client/version is the jar's build stamp, sha256 and size with the newest ship's
 * line as its note and the jar's signatures (base64, made by `just ship` with a key no world holds: a client stages only a
 * jar it signed): sig over the jar (client.jar.sig, for clients before build stamps) and stamp_sig over "<stamp>:<sha256>"
 * (client.jar.stamp.sig), the stamp the jar's commit time, so a client takes no older build; GET /api/client/jar is the jar; GET /api/client/notes?from=&to= the ship lines between two client
 * builds (a client's What's new); GET /api/client/download/windows and /mac the friends' zips the ship places beside the
 * jar (client/justfile friends-bundle), saved under their own names. Public: it is the client every player already runs.
 * A ship with `required` makes the world refuse the clients shipped before it at login ([refuses], core.net.packet.in.Login).
 */
object ClientJar {
    fun dir() = File(ServerConstants.DATA_PATH ?: "data", "academy/client")
    private fun file() = File(dir(), "client.jar")

    private var cached: Pair<String, Map<String, Any?>>? = null // hashed once per file version, not per request

    /** [jar]'s build (its academy-build.txt), sha256 and size; null when there is no jar. */
    @Synchronized fun version(jar: File = file()): Map<String, Any?>? {
        if (!jar.isFile) return null
        val key = "${jar.path} ${jar.lastModified()} ${jar.length()}"
        cached?.takeIf { it.first == key }?.let { return it.second }
        fun entry(name: String) = ZipFile(jar).use { z -> z.getEntry(name)?.let { z.getInputStream(it).readBytes().toString(Charsets.UTF_8).trim() } }
        val sha = MessageDigest.getInstance("SHA-256").digest(jar.readBytes()).joinToString("") { "%02x".format(it) }
        // stamp: the build's commit time (academy-stamp.txt), which a client's update must exceed (the client's AcademyUpdate.newer)
        val v = mapOf("build" to entry("academy-build.txt"), "sha256" to sha, "size" to jar.length(), "stamp" to entry("academy-stamp.txt")?.toLongOrNull())
        cached = key to v
        return v
    }

    /** The ship's signature over the jar (client.jar.sig beside it, base64), or null when the ship placed none. */
    fun sig(dir: File = dir(), name: String = "client.jar.sig"): String? = File(dir, name).takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }

    /** The deploy history, oldest first (the last thousand ships). */
    fun ships(file: File = File(dir(), "ships.jsonl")): List<Map<*, *>> = if (!file.isFile) emptyList() else
        file.readLines().takeLast(1000).mapNotNull { try { JSONValue.parse(it) as? Map<*, *> } catch (e: Exception) { null } }

    private fun last(ships: List<Map<*, *>>, build: String?): Int =
        build?.trim()?.removeSuffix("-dirty")?.takeIf { it.isNotEmpty() }?.let { b -> ships.indexOfLast { it["client"] == b } } ?: -1

    /** The newest of the ship lines a client moving from build [from] to [to] has not seen, at most [WHATS_NEW]: the panel takes
     *  no clicks and stays two minutes, and twenty lines covered half the screen (a player's report). */
    fun notes(from: String?, to: String?, ships: List<Map<*, *>> = ships()): List<String> {
        val end = last(ships, to).takeIf { it >= 0 } ?: ships.lastIndex
        val start = last(ships, from).takeIf { it >= 0 } ?: maxOf(-1, end - WHATS_NEW)
        return if (start >= end) emptyList() else ships.subList(start + 1, end + 1).mapNotNull { it["line"]?.toString() }.takeLast(WHATS_NEW)
    }
    const val WHATS_NEW = 5

    /**
     * Whether a client of [build] is refused at login: the newest required ship requires its client, and [build] is a
     * client shipped before it, or names none (a client older than the build stamp). A build the history never shipped
     * (a dev or test client) is let in.
     */
    fun refuses(build: String?, ships: List<Map<*, *>> = ships()): Boolean {
        val r = ships.indexOfLast { it["required"] == true }.takeIf { it >= 0 } ?: return false
        val required = ships[r]["client"]?.toString() ?: return false
        val b = build?.trim()?.removeSuffix("-dirty")?.takeIf { it.isNotEmpty() } ?: return true
        return b != required && ships.subList(0, r).any { it["client"] == b }
    }

    /** The friends' zips by the system a download names, by how their file's name ends (client/justfile friends-zips:
     *  <the client's brand>-windows-x64.zip, osrs-academy-mac.zip ...; Linux's with config's client_linux). */
    val DOWNLOADS = mapOf("windows" to "-windows-x64.zip", "mac" to "-mac.zip", "linux" to "-linux-x64.zip")

    /** The zip for [os] the last ship placed in [dir]: the newest file whose name ends as [DOWNLOADS] says; null: none. */
    fun zip(os: String, dir: File = dir()): File? =
        DOWNLOADS[os]?.let { end -> dir.listFiles { f -> f.isFile && f.name.endsWith(end) }?.maxByOrNull { it.lastModified() } }

    /** The zips the last ship placed in [dir], by system: {file, size, sha256 (the ship's <zip>.sha256; null without one)}. The website's download buttons are these. */
    fun downloads(dir: File = dir()): Map<String, Map<String, Any?>> =
        DOWNLOADS.keys.mapNotNull { k -> zip(k, dir)?.let { k to mapOf("file" to it.name, "size" to it.length(),
            "sha256" to File(dir, "${it.name}.sha256").takeIf { f -> f.isFile }?.readText()?.trim()?.takeIf { s -> SHA256.matches(s) }) } }.toMap()
    private val SHA256 = Regex("[0-9a-f]{64}")

    /** When client [build] first shipped (the ship's time), or null when the history does not name it. */
    fun shipped(build: String?, ships: List<Map<*, *>> = ships()): String? =
        build?.trim()?.removeSuffix("-dirty")?.let { b -> ships.firstOrNull { it["client"] == b }?.get("time")?.toString() }

    fun handle(ex: HttpExchange) {
        val os = ex.requestURI.path.removePrefix("/api/client/download/")
        if (os in DOWNLOADS) {
            val name = zip(os)?.name ?: return Http.notFound(ex)
            ex.responseHeaders.set("Content-Disposition", "attachment; filename=\"$name\"")
            return Http.file(ex, dir(), name)
        }
        if (ex.requestURI.path == "/api/client/notes") {
            val q = Http.query(ex)
            return Http.json(ex, mapOf("lines" to notes(q["from"], q["to"])))
        }
        if (ex.requestURI.path == "/api/client/updates") return Updates.handle(ex, null)
        val v = version() ?: return Http.notFound(ex)
        when (ex.requestURI.path) {
            "/api/client/version" -> ships().let { s -> Http.json(ex, v + mapOf("sig" to sig(), "stamp_sig" to sig(name = "client.jar.stamp.sig"), "note" to s.lastOrNull()?.get("line"), "shipped" to shipped(v["build"]?.toString(), s), "downloads" to downloads())) }
            "/api/client/jar" -> Http.file(ex, file().parentFile, "client.jar")
            else -> Http.notFound(ex)
        }
    }
}
