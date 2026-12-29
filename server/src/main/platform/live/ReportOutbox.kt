package platform.live

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/**
 * Every world's bug reports (the worlds file nothing on GitHub; [BugReports.file] writes here). Each
 * is one zip of the report's files, data/reports/<id>.zip (written beside it first, then renamed), which
 * deploy/host/reports.sh moves every five minutes to config.yaml's reports_s3 as <reports_s3>/<world>/<id>.zip, where the
 * bucket's lifecycle drops it after 90 days. Beta's test results wait here too (test-<issue>-<stamp>.zip:
 * platform.beta.Beta). `just bugs inbox` lists them, `just bugs pull <id>` pulls one, `just bugs promote <id>` files it
 * as an issue from the developer's machine. Off only when the world's REPORTS_OUTBOX is 0.
 *
 * The caps, so a flood costs little: an account or an address files at most [PER_DAY] a day, or any number on a test world ([capped]); the
 * world takes [WORLD_PER_DAY] reports and [WORLD_BYTES_PER_DAY] bytes a UTC day, and none while its outbox already holds
 * that much (the uploads stuck); a report's zip is at most [REPORT_MAX]. The screenshot is a JPEG at most [SCREEN_WIDTH]
 * wide, dropped past [SCREEN_MAX] (or a PNG of more than [SCREEN_PIXELS] pixels, never decoded); each log keeps its
 * last [FILE_MAX] bytes, and the client's view is dropped past it.
 */
object ReportOutbox {
    const val PER_DAY = 20
    const val WORLD_PER_DAY = 300
    const val WORLD_BYTES_PER_DAY = 100L shl 20
    const val REPORT_MAX = 2 shl 20
    const val FILE_MAX = 256 shl 10
    const val SCREEN_MAX = 512 shl 10
    const val SCREEN_WIDTH = 1280
    const val SCREEN_PIXELS = 4096 * 4096
    private const val DAY = 86_400_000L
    private val LOGS = setOf("client.log", "server.log", "copilot.jsonl", "agent.jsonl")
    const val FULL = "the developers have all the reports they can take today: please try again tomorrow"

    @Volatile var on: Boolean = System.getenv("REPORTS_OUTBOX") != "0"
    @Volatile var dir = File("data/reports")
    /** Whether each account and address has its limit: not on a world with fixtures, whose players are testing it. */
    @Volatile var capped: () -> Boolean = { !platform.agent.Fixtures.enabled }
    @Volatile var now: () -> Long = System::currentTimeMillis

    /** Each account's ("a:<name>") and address's ("ip:<address>") reports in the last day, oldest first. */
    private val recent = HashMap<String, ArrayDeque<Long>>()
    private var day = -1L
    private var count = 0
    private var bytes = 0L

    @Synchronized fun reset() { recent.clear(); day = -1; count = 0; bytes = 0 }

    /** A new UTC day: the world's counts start again, and the keys with nothing in the last day go. */
    private fun roll(t: Long) {
        if (t / DAY == day) return
        day = t / DAY; count = 0; bytes = 0
        recent.values.forEach { q -> q.removeIf { it <= t - DAY } }
        recent.values.removeIf { it.isEmpty() }
    }

    /** Counts one report from [account] at [address] (null: none, a resident's), or [BugReports.Refused] at a cap. */
    @Synchronized fun take(account: String, address: String?) {
        val t = now()
        roll(t)
        if (count >= WORLD_PER_DAY) throw BugReports.Refused(FULL, 429)
        val keys = listOfNotNull("a:$account", address?.let { "ip:$it" })
        for (k in keys) {
            val q = recent.getOrPut(k) { ArrayDeque() }
            while (q.isNotEmpty() && q.first() <= t - DAY) q.removeFirst()
            if (capped() && q.size >= PER_DAY) throw BugReports.Refused("$PER_DAY reports a day: that was today's last", 429)
        }
        keys.forEach { recent.getValue(it).addLast(t) }
        count++
    }

    /** The report's files as the outbox keeps them: the screenshot a small JPEG (or none), each log its last [FILE_MAX] bytes. */
    fun shrink(files: Map<String, ByteArray>): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        for ((name, b) in files) when {
            name == "screen.png" -> jpeg(b)?.let { out["screen.jpg"] = it }
            name in LOGS && b.size > FILE_MAX -> out[name] = b.copyOfRange(b.size - FILE_MAX, b.size)
            else -> out[name] = b
        }
        return out
    }

    /** The client's view, or a note in its place when it is over [FILE_MAX] as JSON. */
    fun client(view: Map<*, *>?): Map<*, *>? =
        if (view != null && org.json.simple.JSONValue.toJSONString(view).length > FILE_MAX) mapOf("dropped" to "the client's view was over ${FILE_MAX shr 10} KB") else view

    /** Writes report [id]'s [files] as its zip; its size, or [BugReports.Refused] past the report's or the world's bytes. */
    @Synchronized fun write(id: String, files: Map<String, ByteArray>): Int {
        val zip = zip(files)
        roll(now())
        if (zip.size > REPORT_MAX) throw BugReports.Refused("a report is at most ${REPORT_MAX shr 20} MB", 413)
        val waiting = dir.listFiles()?.sumOf { it.length() } ?: 0L
        if (bytes + zip.size > WORLD_BYTES_PER_DAY || waiting + zip.size > WORLD_BYTES_PER_DAY) throw BugReports.Refused(FULL, 429)
        dir.mkdirs()
        val part = File(dir, ".$id.zip.part")
        part.writeBytes(zip)
        Files.move(part.toPath(), File(dir, "$id.zip").toPath(), StandardCopyOption.ATOMIC_MOVE)
        bytes += zip.size
        return zip.size
    }

    fun zip(files: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (name, b) -> z.putNextEntry(ZipEntry(name)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    /** A report's zip as its files; each at most [REPORT_MAX] once unpacked, plain names only. */
    fun unzip(zip: ByteArray): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zip)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                require(Regex("[\\w.-]+").matches(e.name) && !e.name.startsWith(".")) { "a report's file is a plain name, not ${e.name}" }
                val b = z.readNBytes(REPORT_MAX + 1)
                require(b.size <= REPORT_MAX) { "${e.name} is over ${REPORT_MAX shr 20} MB" }
                out[e.name] = b
            }
        }
        return out
    }

    /** [png] as a JPEG at most [SCREEN_WIDTH] wide; null when it is no image, too many pixels to decode, or still over [SCREEN_MAX]. */
    private fun jpeg(png: ByteArray): ByteArray? = try {
        val reader = ImageIO.getImageReadersByFormatName("png").next()
        val img = ImageIO.createImageInputStream(ByteArrayInputStream(png)).use { stream ->
            reader.input = stream
            if (reader.getWidth(0).toLong() * reader.getHeight(0) > SCREEN_PIXELS) null else reader.read(0)
        }.also { reader.dispose() }
        img?.let {
            val w = minOf(it.width, SCREEN_WIDTH)
            val h = maxOf(1, it.height * w / it.width)
            val rgb = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
            rgb.createGraphics().apply { setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR); drawImage(it, 0, 0, w, h, null); dispose() }
            val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
            val out = ByteArrayOutputStream()
            ImageIO.createImageOutputStream(out).use { o ->
                writer.output = o
                writer.write(null, IIOImage(rgb, null, null), writer.defaultWriteParam.apply { compressionMode = ImageWriteParam.MODE_EXPLICIT; compressionQuality = 0.75f })
            }
            writer.dispose()
            out.toByteArray().takeIf { b -> b.size <= SCREEN_MAX }
        }
    } catch (e: Exception) { null }
}
