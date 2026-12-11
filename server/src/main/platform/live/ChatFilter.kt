package platform.live

import core.ServerConstants
import java.io.File

/**
 * The world's chat filter: the words of `data/academy/chat-filter.txt` (one a line, `#` comments; an operator edits it and
 * the world reads it again within [RECHECK_MS], no restart). Chat that holds one is delivered with the word starred out
 * ([censor]: public, clan and global chat, private messages); a name that holds one is refused ([hits]: usernames at
 * sign-up, clan names).
 *
 * A plain entry matches as a whole word; an entry starting `*` matches inside longer words too, so it is for words no
 * innocent word contains. Both see through the usual evasions: letters swapped for look-alike numbers and signs
 * ([LOOK_ALIKE]), letters repeated, and a word spelled out letter by letter with spaces or signs between. A match with
 * no letter in it is left alone (455 is a price, not a word).
 */
object ChatFilter {
    private const val RECHECK_MS = 5000L
    private const val GAP = "[^a-z0-9]"
    private val LOOK_ALIKE = mapOf('a' to "a4@", 'b' to "b8", 'e' to "e3", 'g' to "g9", 'i' to "i1!|", 'l' to "l1|", 'o' to "o0", 's' to "s5$", 't' to "t7+", 'u' to "uv")

    /** The word list's file (a test puts its own here). */
    @Volatile var file: () -> File = { File(ServerConstants.DATA_PATH ?: "data", "academy/chat-filter.txt") }
        set(value) { field = value; checkedAt = 0 }
    @Volatile private var checkedAt = 0L
    @Volatile private var stamp = -1L
    @Volatile private var pattern: Regex? = null

    private fun letter(c: Char) = "[" + (LOOK_ALIKE[c] ?: c.toString()).map { if (it.isLetterOrDigit()) "$it" else "\\$it" }.joinToString("") + "]"

    /** One entry's pattern; null for an entry with no letters. */
    internal fun compile(entry: String): String? {
        val anywhere = entry.startsWith("*")
        val word = entry.lowercase().filter { it in 'a'..'z' }
        if (word.isEmpty()) return null
        val run = word.map { letter(it) + "+" }.joinToString("")
        val spelled = "(?<![a-z0-9])" + word.map { "$it+" }.joinToString("$GAP+")
        return if (anywhere) "$run|$spelled" else "(?<![a-z0-9])$run(?![a-z0-9])|$spelled(?![a-z0-9])"
    }

    private fun words(): Regex? {
        val now = System.currentTimeMillis()
        if (now - checkedAt < RECHECK_MS) return pattern
        checkedAt = now
        val f = file()
        val at = if (f.isFile) f.lastModified() else 0L
        if (at == stamp) return pattern
        stamp = at
        val parts = if (at == 0L) emptyList() else f.readLines().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.mapNotNull { compile(it) }
        pattern = if (parts.isEmpty()) null else Regex(parts.joinToString("|"))
        return pattern
    }

    private fun lower(text: String) = String(CharArray(text.length) { text[it].lowercaseChar() })

    /** The filtered words in [text], by their place in it; a match with no letter in it (a price like 455) is none. */
    private fun found(text: String): List<IntRange> {
        val p = words() ?: return emptyList()
        val low = lower(text)
        return p.findAll(low).map { it.range }.filter { r -> r.any { low[it] in 'a'..'z' } }.toList()
    }

    /** Whether [text] holds a filtered word. */
    @JvmStatic fun hits(text: String): Boolean = found(text).isNotEmpty()

    /** [text] with each filtered word starred out, letter for letter. */
    @JvmStatic fun censor(text: String): String {
        val at = found(text)
        if (at.isEmpty()) return text
        val out = text.toCharArray()
        for (r in at) for (i in r) out[i] = '*'
        return String(out)
    }
}
