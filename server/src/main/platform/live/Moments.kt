package platform.live

import org.json.simple.JSONValue
import java.io.File
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/**
 * The moments wall (/api/moments): lines from the rail's daily logs (data/logs/chat) that someone rated or hearted,
 * topped up with the latest agent and public lines while few are rated, each with the lines around it and what
 * happened to its speaker next; and a day card per day: the line of the day, the death of the day (the last thing
 * said before dying), the number of the day, and the day's counts. Ratings, hearts and hides are kept in
 * data/logs/live/moments.json; a hand rating outranks the judge's.
 */
object Moments {
    private val chatDir = File("data/logs/chat")
    private val ratingsFile = File("data/logs/live/moments.json")
    private val ratings = ConcurrentHashMap<String, MutableMap<String, Any?>>().also { m ->
        try { if (ratingsFile.isFile) (JSONValue.parse(ratingsFile.readText()) as Map<*, *>).forEach { (k, v) -> @Suppress("UNCHECKED_CAST") m[k.toString()] = HashMap(v as Map<String, Any?>) } } catch (_: Exception) {}
    }
    private const val TOP_UP = 30
    private val SAYING = setOf("agent", "public", "bots", "copilot")
    /** The most of a day's chat a view reads: its last lines. */
    private const val DAY_LINES = 50_000

    private fun save() = try { ratingsFile.parentFile.mkdirs(); ratingsFile.writeText(JSONValue.toJSONString(ratings)) } catch (_: Exception) {}

    @Suppress("UNCHECKED_CAST")
    private fun day(d: LocalDate): List<Map<String, Any?>> = try {
        // from the file's end, bounded: a day of bot chatter is 750 MB on the live world, and read whole it would fill the heap
        // quiet lines (bots' games, the RL arena's duellists' kit level-ups) are no moment
        Fights.tail(File(chatDir, "$d.jsonl"), DAY_LINES).mapNotNull { (JSONValue.parse(it) as? Map<String, Any?>)?.takeIf { l -> l["quiet"] != true } }
    } catch (e: Exception) { emptyList() }

    private fun rated(l: Map<String, Any?>): Map<String, Any?> {
        val r = ratings[l["id"].toString()] ?: emptyMap<String, Any?>()
        // a line from before lines said who plays the speaker is classified by its name as it stands now
        return l + (if ("actor" in l || "actors" in l) emptyMap() else mapOf("actor" to Actor.of(l["who"].toString()))) + mapOf("score" to ((r["score"] as? Number)?.toDouble() ?: 0.0), "why" to r["why"], "hearts" to ((r["hearts"] as? Number)?.toInt() ?: 0), "hidden" to (r["hidden"] == true))
    }

    /** What happened to the speaker in the two minutes after: its next event line. */
    private fun next(lines: List<Map<String, Any?>>, i: Int): Map<String, Any?>? {
        val l = lines[i]
        val at = (l["at"] as Number).toLong()
        return lines.drop(i + 1).takeWhile { (it["at"] as Number).toLong() - at < 120_000 }
            .firstOrNull { it["kind"] == "event" && it["who"] == l["who"] }
            ?.let { mapOf("text" to it["text"], "event" to it["event"], "after" to ((it["at"] as Number).toLong() - at) / 1000) }
    }

    fun view(days: Int): Map<String, Any?> {
        val dates = (0 until days).map { LocalDate.now().minusDays(it.toLong()) }
        val byDay = dates.associateWith { day(it) }
        val moments = ArrayList<Map<String, Any?>>()
        for ((_, lines) in byDay) lines.forEachIndexed { i, l ->
            if (l["kind"] !in SAYING) return@forEachIndexed
            val r = rated(l)
            if ((r["score"] as Double) > 0 || (r["hearts"] as Int) > 0) moments.add(r + mapOf("context" to lines.subList(maxOf(0, i - 5), i), "next" to next(lines, i)))
        }
        if (moments.size < TOP_UP) {
            val have = moments.map { it["id"] }.toSet()
            val recent = byDay.values.flatMap { lines -> lines.mapIndexedNotNull { i, l -> if (l["kind"] in setOf("agent", "public") && l["id"] !in have) Triple(lines, i, l) else null } }
                .sortedByDescending { (it.third["at"] as Number).toLong() }.take(TOP_UP - moments.size)
            for ((lines, i, l) in recent) moments.add(rated(l) + mapOf("context" to lines.subList(maxOf(0, i - 5), i), "next" to next(lines, i)))
        }
        return mapOf(
            "days" to dates.mapNotNull { d -> byDay[d]?.takeIf { it.isNotEmpty() }?.let { card(d, it) } },
            "moments" to moments.filter { it["hidden"] != true }.sortedByDescending { (it["at"] as Number).toLong() },
        )
    }

    private fun card(d: LocalDate, lines: List<Map<String, Any?>>): Map<String, Any?> {
        val said = lines.filter { it["kind"] in SAYING }
        val line = said.map { rated(it) }.maxWithOrNull(compareBy<Map<String, Any?>> { it["score"] as Double }.thenBy { it["hearts"] as Int }.thenBy { if (it["kind"] == "agent") 1 else 0 })
        // the death of the day: the last thing a character said before it died
        val death = lines.withIndex().filter { it.value["event"] == "died" }.mapNotNull { (i, ev) ->
            lines.subList(0, i).lastOrNull { it["who"] == ev["who"] && it["kind"] in SAYING }?.let { it to ev }
        }.maxByOrNull { (l, _) -> rated(l)["score"] as Double }
        // the number of the day: the line an agent said most often, else the most level-ups by one character
        val repeated = said.filter { it["kind"] == "agent" }.groupBy { it["who"].toString() to it["text"].toString() }.maxByOrNull { it.value.size }
        val levels = lines.filter { it["event"] == "level_up" }.groupBy { it["who"].toString() }.maxByOrNull { it.value.size }
        val number = when {
            repeated != null && repeated.value.size >= 3 -> mapOf("text" to "${repeated.value.size} times: ${repeated.key.second}", "who" to repeated.key.first)
            levels != null -> mapOf("text" to "${levels.value.size} level-ups", "who" to levels.key)
            else -> null
        }
        return mapOf(
            "day" to d.toString(), "line" to line,
            "death" to death?.let { (l, ev) -> l + mapOf("diedAt" to ev["at"], "after" to ((ev["at"] as Number).toLong() - (l["at"] as Number).toLong()) / 1000) },
            "number" to number,
            "counts" to mapOf("deaths" to lines.count { it["event"] == "died" }, "levelUps" to lines.count { it["event"] == "level_up" },
                "public" to lines.count { it["kind"] == "public" }, "bots" to lines.count { it["kind"] == "bots" }, "agent" to lines.count { it["kind"] == "agent" },
                "fights" to lines.count { it["event"] == "fight_end" }),
        )
    }

    /** POST /api/moments/rate {id, score, why, by}: the judge's rating never replaces a hand one. */
    fun rate(id: String, score: Double, why: String?, by: String) {
        val r = ratings.getOrPut(id) { HashMap() }
        if (by == "judge" && r["by"] != null && r["by"] != "judge") return
        r["score"] = score; r["why"] = why; r["by"] = by
        save()
    }

    fun heart(id: String) { val r = ratings.getOrPut(id) { HashMap() }; r["hearts"] = ((r["hearts"] as? Number)?.toInt() ?: 0) + 1; save() }
    fun hide(id: String) { ratings.getOrPut(id) { HashMap() }["hidden"] = true; save() }
}
