package content

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * A projectile's start and end are client cycles counted from its packet, and the client drops one whose end comes
 * before its start before it is drawn (rt4 ScriptRunner.updateSceneProjectiles). Every projectile the server sends as it
 * is made, with its cycles written out, ends after it starts: `create`'s end where it is given, `ranged`'s 46 plus five a
 * tile and `magic`'s 46 plus ten (one tile at least). A template aimed later (transform, copy) gets its end there.
 */
class ProjectileTimingTest {
    private val call = Regex("""Projectile\.(create|magic|ranged)\s*\(""")

    /** The call's arguments at the top level and where its closing parenthesis is. */
    private fun args(s: String, open: Int): Pair<List<String>, Int> {
        var depth = 0
        val out = ArrayList<String>()
        val cur = StringBuilder()
        for (j in open until s.length) {
            val c = s[j]
            if (c in "([{") depth++
            if (c in ")]}") depth--
            if (depth == 0) { out.add(cur.toString().trim()); return out to j }
            if (c == ',' && depth == 1) { out.add(cur.toString().trim()); cur.clear() } else if (j > open) cur.append(c)
        }
        return out to s.length
    }

    @Test
    fun everyProjectileSentAsItIsMadeEndsAfterItStarts() {
        val bad = ArrayList<String>()
        var sent = 0
        File("src/main").walkTopDown().filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }.forEach { f ->
            val s = f.readText()
            for (m in call.findAll(s)) {
                val (a, end) = args(s, m.range.last)
                if (!Regex("""^\s*\.\s*send\s*\(""").containsMatchIn(s.substring(end + 1, minOf(s.length, end + 20)))) continue
                sent++
                val start = a.getOrNull(5)?.toIntOrNull() ?: continue
                val last = when {
                    m.groupValues[1] == "magic" -> 56
                    m.groupValues[1] == "ranged" || a.size == 6 -> 51
                    a.size >= 7 -> a[6].toIntOrNull() ?: continue
                    else -> continue
                }
                if (last <= start) bad.add("${f.path}:${s.substring(0, m.range.first).count { it == '\n' } + 1} starts at $start, ends at $last")
            }
        }
        assertTrue(sent > 100, "only $sent projectiles sent where they are made: the sweep reads the wrong folder")
        assertEquals(emptyList<String>(), bad, "projectiles the client never draws")
    }
}
