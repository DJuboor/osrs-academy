package platform.agent

import kotlin.math.max
import kotlin.math.min

/** The real names nearest a wrong one, for an answer to "Adamant bar" that says Adamantite bar. */
object Names {
    /** "; nearest: A, B, C" for the [names] most like [asked], or "" when none is. */
    fun near(asked: String, names: Collection<String>): String {
        val want = Knowledge.tokens(asked)
        if (want.isEmpty()) return ""
        val best = names.distinctBy { it.lowercase() }.map { it to alike(want, Knowledge.tokens(it)) }.filter { it.second >= LEAST }
            .sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenBy { it.first.length }.thenBy { it.first }).take(3)
        return if (best.isEmpty()) "" else "; nearest: ${best.joinToString { it.first }}"
    }

    /** How alike two names must be to be offered: half of their words, or near spellings of more. */
    private const val LEAST = 0.6

    /** The share of both names' words that the other has, a near spelling counting in part. */
    private fun alike(a: List<String>, b: List<String>): Double {
        if (b.isEmpty()) return 0.0
        fun one(x: List<String>, y: List<String>) = x.sumOf { w -> y.maxOf { word(w, it) } }
        return max((one(a, b) + one(b, a)) / (a.size + b.size), word(a.joinToString(""), b.joinToString(""))) // "Cow hide" is Cowhide
    }

    private fun word(a: String, b: String): Double {
        if (a == b) return 1.0
        val long = max(a.length, b.length)
        if (min(a.length, b.length) >= 3 && (a.startsWith(b) || b.startsWith(a))) return 0.5 + 0.5 * min(a.length, b.length) / long
        val same = 1 - edits(a, b).toDouble() / long
        return if (same >= 0.7) same else 0.0
    }

    private fun edits(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) * 5 > max(a.length, b.length) * 2) return max(a.length, b.length) // too far apart to matter
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1); next[0] = i
            for (j in 1..b.length) next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            row = next
        }
        return row[b.length]
    }
}
