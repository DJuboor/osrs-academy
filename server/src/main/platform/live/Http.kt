package platform.live

import com.sun.net.httpserver.HttpExchange
import org.json.simple.JSONValue
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.URLDecoder

/**
 * The live page's HTTP plumbing on the agent layer's server: JSON, files (with ranges, for the 92 MB cache) and
 * server-sent event streams. Every response carries the cross-origin isolation headers the renderer needs for
 * SharedArrayBuffer (its workers share the cache).
 */
object Http {
    private val TYPES = mapOf(
        "html" to "text/html; charset=utf-8", "js" to "text/javascript", "css" to "text/css", "json" to "application/json",
        "png" to "image/png", "webp" to "image/webp", "wasm" to "application/wasm", "map" to "application/json", "txt" to "text/plain",
        "ico" to "image/x-icon", "woff" to "font/woff", "woff2" to "font/woff2", "ttf" to "font/ttf", "zip" to "application/zip",
    )

    fun isolate(ex: HttpExchange) {
        ex.responseHeaders.set("Cross-Origin-Opener-Policy", "same-origin")
        ex.responseHeaders.set("Cross-Origin-Embedder-Policy", "require-corp")
        ex.responseHeaders.set("Cross-Origin-Resource-Policy", "same-origin")
    }

    fun query(ex: HttpExchange): Map<String, String> =
        (ex.requestURI.rawQuery ?: "").split("&").filter { it.isNotEmpty() }.associate {
            val (k, v) = (it.split("=", limit = 2) + "").take(2)
            URLDecoder.decode(k, "UTF-8") to URLDecoder.decode(v, "UTF-8")
        }

    /** Every value of a repeatable query param, in order. */
    fun all(ex: HttpExchange, key: String): List<String> =
        (ex.requestURI.rawQuery ?: "").split("&").map { it.split("=", limit = 2) }.filter { URLDecoder.decode(it[0], "UTF-8") == key }
            .map { URLDecoder.decode(it.getOrElse(1) { "" }, "UTF-8") }

    /** A request's JSON body; at most a megabyte of it is read (some routes take a body from anyone). */
    fun body(ex: HttpExchange): Map<*, *> = try { JSONValue.parse(String(ex.requestBody.readNBytes(1 shl 20))) as? Map<*, *> ?: emptyMap<Any, Any>() } catch (e: Exception) { emptyMap<Any, Any>() }

    /** Whether the asker takes gzip: every response the page reads is compressed then (nothing was: the hiscores' grid
     *  went out as 1.4 MB of plain JSON, the feed at ~200 KB/s). */
    fun gzips(ex: HttpExchange) = ex.requestHeaders.getFirst("Accept-Encoding")?.contains("gzip") == true

    private fun gzip(bytes: ByteArray): ByteArray = java.io.ByteArrayOutputStream(bytes.size / 4 + 64).also { b -> java.util.zip.GZIPOutputStream(b).use { it.write(bytes) } }.toByteArray()

    /** [bytes] as the body, gzipped when worth it and taken. */
    private fun send(ex: HttpExchange, status: Int, bytes: ByteArray) {
        val z = bytes.size > 1024 && gzips(ex)
        val out = if (z) gzip(bytes) else bytes
        if (z) ex.responseHeaders.set("Content-Encoding", "gzip")
        ex.responseHeaders.add("Vary", "Accept-Encoding")
        ex.sendResponseHeaders(status, out.size.toLong())
        ex.responseBody.use { it.write(out) }
    }

    fun json(ex: HttpExchange, body: Any?, status: Int = 200) {
        val bytes = JSONValue.toJSONString(body).toByteArray()
        isolate(ex)
        ex.responseHeaders.set("Content-Type", "application/json")
        ex.responseHeaders.set("Cache-Control", "no-cache")
        send(ex, status, bytes)
    }

    /** JSON already written as text. */
    fun jsonText(ex: HttpExchange, text: String, status: Int = 200) {
        isolate(ex)
        ex.responseHeaders.set("Content-Type", "application/json")
        ex.responseHeaders.set("Cache-Control", "no-cache")
        send(ex, status, text.toByteArray())
    }

    /** JSON kept gzipped (a fight's replay): sent as it is to a page that takes gzip, unpacked for one that does not. */
    fun jsonGz(ex: HttpExchange, gz: ByteArray) {
        isolate(ex)
        ex.responseHeaders.set("Content-Type", "application/json")
        ex.responseHeaders.set("Cache-Control", "max-age=86400")
        ex.responseHeaders.add("Vary", "Accept-Encoding")
        val out = if (gzips(ex)) gz.also { ex.responseHeaders.set("Content-Encoding", "gzip") } else java.util.zip.GZIPInputStream(gz.inputStream()).readBytes()
        ex.sendResponseHeaders(200, out.size.toLong())
        ex.responseBody.use { it.write(out) }
    }

    private val TEXT = setOf("html", "js", "css", "json", "map", "txt", "svg")
    /** Text files' gzipped bytes by path, kept while the file is unchanged (the renderer's bundle is megabytes). */
    private val zipped = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, ByteArray>>()

    fun notFound(ex: HttpExchange) {
        isolate(ex)
        ex.sendResponseHeaders(404, -1)
        ex.close()
    }

    /** The file [rel] names under [root], or null when it is not a file inside it (by path element: "web-old" is not inside "web"). */
    fun under(root: File, rel: String): File? =
        File(root, rel.trimStart('/')).canonicalFile.takeIf { it.toPath().startsWith(root.canonicalFile.toPath()) && it.isFile }

    /** A file under [root] (no escaping it), whole or the requested byte range. */
    fun file(ex: HttpExchange, root: File, rel: String, cache: String = "no-cache") {
        val f = under(root, rel) ?: return notFound(ex)
        isolate(ex)
        ex.responseHeaders.set("Content-Type", TYPES[f.extension.lowercase()] ?: "application/octet-stream")
        ex.responseHeaders.set("Cache-Control", cache)
        // a whole text file, gzipped once per version (a range, or anything binary, goes as it is below)
        if (f.extension.lowercase() in TEXT && ex.requestHeaders.getFirst("Range") == null && gzips(ex) && f.length() in 1024..(32L shl 20)) {
            val stamp = f.lastModified() xor f.length()
            val z = zipped[f.path]?.takeIf { it.first == stamp }?.second ?: gzip(f.readBytes()).also { zipped[f.path] = stamp to it }
            ex.responseHeaders.set("Content-Encoding", "gzip")
            ex.responseHeaders.add("Vary", "Accept-Encoding")
            ex.sendResponseHeaders(200, z.size.toLong())
            ex.responseBody.use { it.write(z) }
            return
        }
        ex.responseHeaders.set("Accept-Ranges", "bytes")
        val len = f.length()
        val range = Regex("bytes=(\\d+)-(\\d*)").find(ex.requestHeaders.getFirst("Range") ?: "")
        RandomAccessFile(f, "r").use { raf ->
            var start = 0L
            var end = len - 1
            if (range != null) {
                start = range.groupValues[1].toLong()
                if (range.groupValues[2].isNotEmpty()) end = minOf(range.groupValues[2].toLong(), len - 1)
                ex.responseHeaders.set("Content-Range", "bytes $start-$end/$len")
                ex.sendResponseHeaders(206, end - start + 1)
            } else ex.sendResponseHeaders(200, len)
            raf.seek(start)
            ex.responseBody.use { out -> copy(raf, out, end - start + 1) }
        }
    }

    private fun copy(raf: RandomAccessFile, out: OutputStream, n: Long) {
        val buf = ByteArray(1 shl 16)
        var left = n
        while (left > 0) {
            val r = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (r <= 0) break
            out.write(buf, 0, r)
            left -= r
        }
    }

    /** An open server-sent event stream; [send] returns false once the client has gone. */
    class Stream(private val ex: HttpExchange) {
        @Volatile var open = true
            private set
        /** gzip with a flush per event when the asker takes it: the feed's ticks are JSON that compresses ~10 times */
        private val out: OutputStream

        init {
            isolate(ex)
            ex.responseHeaders.set("Content-Type", "text/event-stream")
            ex.responseHeaders.set("Cache-Control", "no-cache")
            val z = gzips(ex)
            if (z) ex.responseHeaders.set("Content-Encoding", "gzip")
            ex.sendResponseHeaders(200, 0)
            out = if (z) java.util.zip.GZIPOutputStream(ex.responseBody, true) else ex.responseBody
        }

        @Synchronized
        fun send(event: String, data: String): Boolean {
            if (!open) return false
            return try {
                out.write("event: $event\ndata: $data\n\n".toByteArray())
                out.flush()
                true
            } catch (e: Exception) {
                open = false
                try { ex.close() } catch (_: Exception) {}
                false
            }
        }
    }
}
