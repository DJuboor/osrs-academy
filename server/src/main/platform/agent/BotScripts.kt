package platform.agent

import java.io.File

/**
 * The native bot scripts (content/bots), read-only, for the residents' skill authoring: the best matches for a
 * query with their name, description, source and the tiles they use. The server runs from server/, and the image
 * keeps the sources (Dockerfile's COPY), so the scripts are read from src/ where they are.
 */
object BotScripts {
    private val dir = File("src/main/content/bots")
    private val tile = Regex("""Location(?:\.create)?\(\s*(\d{3,4})\s*,\s*(\d{3,4})\s*(?:,\s*(\d)\s*)?\)""")
    private val area = Regex("""ZoneBorders\(\s*(\d{3,4})\s*,\s*(\d{3,4})\s*,\s*(\d{3,4})\s*,\s*(\d{3,4})""")

    private class Script(val file: String, val name: String, val description: String, val id: String, val source: String)

    private val scripts: List<Script> by lazy {
        dir.listFiles { f -> f.extension == "kt" }.orEmpty().sortedBy { it.name }.map { f ->
            val src = f.readText()
            fun ann(n: String) = Regex("""@$n\(([^)]*)\)""").find(src)?.groupValues?.get(1)?.let { Regex("\"([^\"]*)\"").findAll(it).joinToString(" ") { m -> m.groupValues[1] } } ?: ""
            Script(f.name, ann("ScriptName").ifEmpty { f.nameWithoutExtension }, ann("ScriptDescription"), ann("ScriptIdentifier"), src)
        }
    }

    fun search(query: String, limit: Int): Map<String, Any?> {
        if (scripts.isEmpty()) throw ToolError("no bot scripts at ${dir.absolutePath}")
        val words = query.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 1 }
        val ranked = scripts.map { s ->
            val head = "${s.name} ${s.description} ${s.id} ${s.file}".lowercase()
            val body = s.source.lowercase()
            s to words.sumOf { w -> (if (w in head) 5 else 0) + (if (w in body) 1 else 0) }
        }.filter { it.second > 0 }.sortedByDescending { it.second }
        return mapOf(
            "results" to ranked.take(limit).map { (s, score) ->
                mapOf("name" to s.name, "description" to s.description, "identifier" to s.id, "file" to s.file, "score" to score,
                    "tiles" to tile.findAll(s.source).map { m -> mapOf("x" to m.groupValues[1].toInt(), "y" to m.groupValues[2].toInt(), "z" to (m.groupValues[3].toIntOrNull() ?: 0)) }.distinct().toList(),
                    "areas" to area.findAll(s.source).map { m -> m.groupValues.drop(1).map(String::toInt) }.distinct().toList(),
                    "source" to s.source.take(6000), "truncated" to (s.source.length > 6000))
            },
            "scripts" to scripts.map { it.name },
        )
    }
}
