package platform.live

import org.json.simple.JSONValue
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64

/**
 * academy: the staff portal's Player reports tab (the website's /admin), where world.player_reports is on. Players' bug reports and feature requests stay
 * on the host (config.yaml names no reports_s3, so deploy/host/reports.sh never moves them): each is one zip in the
 * world's outbox, data/reports/<id>.zip ([ReportOutbox]). Here an administrator or owner lists them, opens one (its text,
 * its screenshot and every file in it), downloads the original zip, and marks one handled: it moves to
 * data/reports-handled/, out of the outbox, whose size the world counts against its daily cap (100 MB waiting and no
 * report is taken), or back. Marking is logged in the audit log ([Moderation]).
 *
 * Players wrote these, so: a report is found only by a plain id (letters, digits, - and _), never a path; its files only
 * by the plain names [ReportOutbox.unzip] allows; a zip larger than the world writes is not read; a picture is sent only
 * as a JPEG or PNG by its name, every other file as text the page shows as text (static/player-reports.js never
 * puts a report's words in as HTML).
 *
 * Staff lists the actions (an administrator's) and runs them off the game thread; off, they are not found and the tab is
 * not shown.
 */
object PlayerReports {
    val ACTIONS = linkedMapOf(
        "bugreports" to Staff.Action(2, "Players' bug reports and feature requests on this world, open or handled (Player reports tab)."),
        "bugreport" to Staff.Action(2, "One player report: its text, screenshot and every file in it."),
        "bugreport_zip" to Staff.Action(2, "One player report's original zip, to download."),
        "bugreport_done" to Staff.Action(2, "Marks a player report handled (out of the outbox) or open again. Logged."))

    /** The newest this many are listed. */
    const val LIST_MAX = 500
    /** A report's text in the list is cut to this. */
    const val PREVIEW = 300
    /** A text file is shown up to this; the zip holds all of it. */
    const val TEXT_SHOWN = 512 shl 10
    /** A zip bigger than any the world writes ([ReportOutbox.REPORT_MAX]) is never read here. */
    const val ZIP_MAX = ReportOutbox.REPORT_MAX.toLong() * 2
    private val ID = Regex("[A-Za-z0-9_-]{1,80}")
    private val TEXT = setOf("json", "jsonl", "log", "txt")
    private val IMAGE = mapOf("jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png")

    fun open(): File = ReportOutbox.dir
    fun handled(): File = File(ReportOutbox.dir.absoluteFile.parentFile, "reports-handled")

    /** The report zips of [dir]: never a part being written (".id.zip.part") or Beta's test results. */
    private fun zips(dir: File): List<File> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".zip") && !f.name.startsWith(".") && !f.name.startsWith("test-") && ID.matches(f.name.removeSuffix(".zip")) }?.toList() ?: emptyList()

    /** Report [id]'s zip and whether it is handled; refused when there is none. */
    private fun find(id: String): Pair<File, Boolean> {
        if (!ID.matches(id) || id.startsWith("test-")) throw Moderation.Refused("No report \"$id\".")
        File(open(), "$id.zip").takeIf { it.isFile }?.let { return it to false }
        File(handled(), "$id.zip").takeIf { it.isFile }?.let { return it to true }
        throw Moderation.Refused("No report \"$id\": it may have been marked handled or open again by someone else.")
    }

    private fun files(zip: File): Map<String, ByteArray> =
        if (zip.length() > ZIP_MAX) throw Moderation.Refused("Report ${zip.name} is larger than any the world writes: look at it on the host.")
        else try { ReportOutbox.unzip(zip.readBytes()) } catch (e: Exception) { throw Moderation.Refused("Report ${zip.name} cannot be read: ${e.message}") }

    private fun report(files: Map<String, ByteArray>): Map<*, *> =
        files["report.json"]?.let { JSONValue.parse(String(it, Charsets.UTF_8)) as? Map<*, *> } ?: emptyMap<String, Any?>()

    /** One line of the list: what report.json says, the zip's size, and whether it is handled. */
    private fun line(zip: File, done: Boolean): Map<String, Any?> {
        val id = zip.name.removeSuffix(".zip")
        val r = try { report(files(zip)) } catch (e: Moderation.Refused) { mapOf("text" to e.message) }
        val text = r["text"]?.toString().orEmpty()
        return linkedMapOf("id" to id, "kind" to (r["kind"]?.toString() ?: "bug"), "player" to (r["player"]?.toString() ?: ""),
            "source" to r["source"]?.toString(), "bot" to (r["bot"] as? Map<*, *>)?.get("name")?.toString(), "time" to (r["time"]?.toString() ?: ""),
            "text" to if (text.length > PREVIEW) text.take(PREVIEW) + "..." else text, "bytes" to zip.length(), "handled" to done)
    }

    fun list(withHandled: Boolean): Map<String, Any?> {
        val open = zips(open())
        val done = zips(handled())
        val shown = (open.map { it to false } + if (withHandled) done.map { it to true } else emptyList())
            .sortedByDescending { it.first.name }.take(LIST_MAX)
        return mapOf("ok" to true, "reports" to shown.map { (f, d) -> line(f, d) }, "open" to open.size, "handled" to done.size,
            "waiting_bytes" to open.sumOf { it.length() }, "waiting_max" to ReportOutbox.WORLD_BYTES_PER_DAY)
    }

    /** Report [id] whole: report.json, and each file with its size and, for a picture or a text, its contents. */
    fun one(id: String): Map<String, Any?> {
        val (zip, done) = find(id)
        val files = files(zip)
        val b64 = Base64.getEncoder()
        return mapOf("ok" to true, "id" to id, "handled" to done, "bytes" to zip.length(), "report" to report(files),
            "files" to files.map { (name, bytes) ->
                val ext = name.substringAfterLast('.', "").lowercase()
                linkedMapOf<String, Any?>("name" to name, "bytes" to bytes.size).also { f ->
                    when {
                        ext in IMAGE -> { f["type"] = IMAGE[ext]; f["data"] = b64.encodeToString(bytes) }
                        ext in TEXT -> { f["type"] = "text"; f["text"] = String(bytes, 0, minOf(bytes.size, TEXT_SHOWN), Charsets.UTF_8); f["cut"] = bytes.size > TEXT_SHOWN }
                        else -> f["type"] = "other"
                    }
                }
            })
    }

    fun zip(id: String): Map<String, Any?> {
        val (zip, _) = find(id)
        if (zip.length() > ZIP_MAX) throw Moderation.Refused("Report $id is larger than any the world writes: look at it on the host.")
        return mapOf("ok" to true, "id" to id, "name" to zip.name, "data" to Base64.getEncoder().encodeToString(zip.readBytes()))
    }

    /** Report [id] handled (out of the outbox) or, with [reopen], open again; logged with who did it. */
    fun done(by: Moderation.By, id: String, reopen: Boolean): Map<String, Any?> {
        val (zip, isDone) = find(id)
        if (isDone != reopen) return mapOf("ok" to true, "message" to if (isDone) "Report $id is already handled." else "Report $id is already open.")
        val to = if (reopen) open() else handled()
        to.mkdirs()
        Files.move(zip.toPath(), File(to, zip.name).toPath(), StandardCopyOption.ATOMIC_MOVE)
        val player = report(files(File(to, zip.name))).let { r -> (r["player"]?.toString() ?: "").ifEmpty { if (r["source"] == "bot") "not recorded" else "login screen" } }
        Moderation.record(by, "bugreport", player, 0, (if (reopen) "opened again " else "handled ") + id)
        return mapOf("ok" to true, "message" to if (reopen) "Report $id is open again." else "Report $id is marked handled.")
    }

    /** A Player reports action for [by] (Staff.act has checked the role and the two-factor). */
    fun act(by: Moderation.By, action: String, b: Map<*, *>): Map<String, Any?> {
        fun s(k: String) = b[k]?.toString()?.trim().orEmpty().take(80)
        return when (action) {
            "bugreports" -> list(b["handled"] == true)
            "bugreport" -> one(s("target"))
            "bugreport_zip" -> zip(s("target"))
            "bugreport_done" -> done(by, s("target"), b["open"] == true)
            else -> throw Moderation.Refused("No such report action.")
        }
    }
}
