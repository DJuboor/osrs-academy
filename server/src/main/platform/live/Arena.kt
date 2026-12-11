package platform.live

import com.sun.net.httpserver.HttpExchange
import java.io.File

/**
 * The orb's arena view (#arena): the RL duel runs the trainer and the arena service (research/rl/rs_rl/duel.py, arena.py) write
 * under data/rl-runs (the host's <data_dir>/rl-runs, mounted into each world). This side only lists and serves those
 * files, and queues a match the arena service plays on the dev world:
 *   GET  /api/arena/board                      rl-runs/board.json, the one summary the page's Standings, Training and run
 *                                              pages draw from (research/rl/rs_rl/board.py rewrites it on the host): the tracks, the
 *                                              arms with their scored points, a run's stages and curves
 *   GET  /api/arena/runs                       each run: name, last write, its updates, fights kept, checkpoints
 *   GET  /api/arena/file/<run>/<path>          metrics.jsonl, behaviour.jsonl, reel/index.json, reel/<id>.json, ladder.json,
 *                                              matches/index.json, matches/<id>.json
 *   POST /api/arena/match {run, a, b, repeat}  a and b: checkpoint names from ladder.json ("u400", "baseline"); repeat: how
 *                                              many fights (1, 5; 0 until stopped), fought one after another as a series
 *   POST /api/arena/stop {run, series}         ends a series: its waiting fight is dropped and none follows
 *   GET  /api/arena/queue?run=<run>            the fights waiting
 */
object Arena {
    val root = File("data/rl-runs")
    private val NAME = Regex("[A-Za-z0-9._-]{1,64}")

    fun handle(ex: HttpExchange) {
        val path = ex.requestURI.path.removePrefix("/api/arena")
        when {
            path == "/board" -> Http.file(ex, root, "board.json")
            path == "/runs" -> Http.json(ex, runs())
            path.startsWith("/file/") -> Http.file(ex, root, path.removePrefix("/file/"))
            path == "/match" && ex.requestMethod == "POST" -> {
                val b = Http.body(ex)
                val (status, out) = queue(b["run"]?.toString(), b["a"]?.toString(), b["b"]?.toString(), (b["repeat"] as? Number)?.toInt() ?: 1)
                Http.json(ex, out, status)
            }
            path == "/stop" && ex.requestMethod == "POST" -> {
                val b = Http.body(ex)
                val run = b["run"]?.toString(); val series = b["series"]?.toString()
                if (run == null || series == null || !NAME.matches(run) || !NAME.matches(series)) return Http.json(ex, mapOf("error" to "run and series: names"), 400)
                val dir = File(root, "$run/matches")
                File(dir, "stop").mkdirs()
                File(dir, "stop/$series").writeText("")
                for (f in waiting(run)) if (f.second["series"] == series || f.second["id"] == series) f.first.delete()
                Http.json(ex, mapOf("stopped" to series))
            }
            path == "/queue" -> {
                val run = Http.query(ex)["run"]
                if (run == null || !NAME.matches(run)) return Http.json(ex, mapOf("error" to "run: a name"), 400)
                Http.json(ex, waiting(run).map { it.second })
            }
            else -> Http.notFound(ex)
        }
    }

    fun runs(): List<Map<String, Any?>> = (root.listFiles() ?: emptyArray()).filter { it.isDirectory && NAME.matches(it.name) }.map { d ->
        val metrics = File(d, "metrics.jsonl")
        linkedMapOf("name" to d.name, "modified" to (d.listFiles()?.maxOfOrNull { it.lastModified() } ?: d.lastModified()),
            "updates" to if (metrics.isFile) metrics.useLines { it.count() } else 0,
            "fights" to (File(d, "reel").listFiles()?.count { it.name != "index.json" } ?: 0),
            "checkpoints" to (File(d, "checkpoints").listFiles()?.count { it.extension == "pt" } ?: 0),
            "ladder" to File(d, "ladder.json").isFile,
            // what the run is called on the page (label.txt, written by hand), and its checkpoints' spacing in updates
            // (the trainer's --ckpt-every, from its manifest): a checkpoint shows as the run's label and generation
            "label" to File(d, "label.txt").takeIf { it.isFile }?.readText()?.trim()?.take(40),
            "every" to every(d))
    }.sortedByDescending { it["modified"] as Long }

    /** A checkpoint as people read it: "duel-tribrid-spr/u800" as "Tribrid v2 + SPR · gen 16" (the run's label.txt,
     *  else its folder; the generation is its update over the run's checkpoint spacing); a kit champion's
     *  "duel-macro-mixed-2/u800@pure" as "Macro mixed 2 · gen 32, Pure kit". */
    fun pretty(plays: String): String {
        val m = Regex("""^(?:([^/]+)/)?(x\d+)?u0*(\d+)(?:@(\w+))?$""").find(plays) ?: return plays
        val (run, x, n, kit) = m.destructured
        if (kit.isNotEmpty()) return pretty(plays.substringBefore('@')) + ", ${platform.rl.Gallery.kit("duel_$kit")} kit"
        val d = File(root, run)
        val every = if (run.isNotEmpty() && d.isDirectory) every(d) else 50
        val gen = n.toInt().let { if (it % every == 0) "gen ${it / every}" else "update $it" }
        val who = if (x.isNotEmpty()) "exploiter ${x.drop(1)}, $gen" else gen
        if (run.isEmpty()) return who
        val label = File(d, "label.txt").takeIf { it.isFile }?.readText()?.trim()?.take(40)
            ?: run.removePrefix("duel-").replace('-', ' ').replaceFirstChar { it.uppercase() }
        return "$label · $who"
    }

    private fun every(d: File): Int = try {
        val last = File(d, "manifest.jsonl").takeIf { it.isFile }?.readLines()?.lastOrNull()
        ((org.json.simple.JSONValue.parse(last ?: "{}") as? Map<*, *>)?.get("args") as? Map<*, *>)?.get("ckpt_every")?.toString()?.toInt() ?: 50
    } catch (_: Exception) { 50 }

    private fun waiting(run: String): List<Pair<File, Map<*, *>>> =
        (File(root, "$run/matches/queue").listFiles() ?: emptyArray()).sortedBy { it.name }.mapNotNull { f ->
            try { f to (org.json.simple.JSONValue.parse(f.readText()) as Map<*, *>) } catch (_: Exception) { null }
        }

    /** Writes the match request where the arena service polls (matches/queue/); (status, reply). */
    fun queue(run: String?, a: String?, b: String?, repeat: Int = 1): Pair<Int, Map<String, Any?>> {
        if (run == null || a == null || b == null || listOf(run, a, b).any { !NAME.matches(it) }) return 400 to mapOf("error" to "run, a and b: names")
        val dir = File(root, run)
        if (!dir.isDirectory) return 404 to mapOf("error" to "no run $run")
        val q = File(dir, "matches/queue")
        q.mkdirs()
        if ((q.listFiles()?.size ?: 0) >= 5) return 429 to mapOf("error" to "five matches are waiting already")
        val id = "m${System.currentTimeMillis()}"
        File(q, "$id.json").writeText(org.json.simple.JSONValue.toJSONString(mapOf("id" to id, "a" to a, "b" to b, "at" to System.currentTimeMillis(),
            "repeat" to repeat.coerceIn(0, 50), "series" to id)))
        return 200 to mapOf("id" to id)
    }
}
