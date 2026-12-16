package platform.live

import java.io.File

/**
 * The RL duel runs the trainer and the arena service (research/rl/rs_rl/duel.py, arena.py) write under data/rl-runs (the
 * host's <data_dir>/rl-runs, mounted into each world read-only): where their ladders are read, and their checkpoints'
 * names as people read them.
 */
object Arena {
    val root = File("data/rl-runs")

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
}
