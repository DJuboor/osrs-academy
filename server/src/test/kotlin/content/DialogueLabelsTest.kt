package content

import TestUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * A DialogueLabeller label is a stage of its own: the lines above it do not run on into it, the conversation ends
 * there. A block that stops right before its own continuation (label "start" then "start_opts" opening the options,
 * or an empty "talking" before "talking2") is a conversation cut short; it needs a goto.
 */
class DialogueLabelsTest {
    private val label = Regex("""^label\(\s*"([^"]+)"\s*\)\s*$""")
    // spoken lines, and the one-letter helpers the quest scripts wrap them in (b(...) for Brimstail, n(...), g(...))
    private val line = Regex("""^(npc|player|line|item|b|n|g|o|d|k|l|guard)\(""")

    /** A spoken line names the player by his own name: the transcripts write "Player" there (Kennith's Concerns said it). */
    @Test fun no_spoken_line_calls_the_player_player() {
        val said = Regex("""^(npc|player)\(.*"[^"]*(?<![A-Za-z${'$'}])Player[.,!?][^"]*"""")
        val hits = File("src/main/content").walkTopDown().filter { it.extension == "kt" && "DialogueLabeller" in it.readText() }
            .flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> if (said.containsMatchIn(l.trim())) "${f.path}:${i + 1}" else null } }.toList()
        assertEquals(emptyList<String>(), hits)
    }

    @Test fun no_block_stops_short_of_its_own_continuation() {
        val hits = ArrayList<String>()
        File("src/main/content").walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            val text = f.readText()
            if ("DialogueLabeller" !in text) return@forEach
            val code = text.lines().mapIndexed { i, l -> i + 1 to l.trim() }.filter { it.second.isNotEmpty() && !it.second.startsWith("//") }
            var block: String? = null
            var last: String? = null
            for ((i, row) in code.withIndex()) {
                val (n, t) = row
                val m = label.find(t)
                if (m == null) { if (t.startsWith("label(") || "DialogueLabeller()" in t) { block = null; last = null } else last = t; continue }
                val name = m.groupValues[1]
                val next = code.getOrNull(i + 1)?.second ?: ""
                val runsOn = block != null && name.length > block!!.length && name.startsWith(block!!) && name[block!!.length] in "_-0123456789" &&
                    (last == null || line.containsMatchIn(last!!) && next.startsWith("options("))
                if (runsOn) hits.add("${f.path}:$n \"$block\" stops before \"$name\"")
                block = name; last = null
            }
        }
        assertEquals(emptyList<String>(), hits)
    }

    /**
     * A branch that runs straight into the label its sibling branch just above jumps to was meant to go on there too, but
     * a label is a stage of its own and the talk ends (Simon's "Righto" before his supply options, the nurse's hat
     * before the vial). Not flagged: a target that is an empty end label, a branch ending on its options or on an exec
     * that jumps either way, and a deliberate end marked on its last line: "// ends here: <why>".
     */
    @Test fun no_branch_stops_short_of_where_its_sibling_goes() {
        val labelAt = Regex("""^label\(\s*"([^"]+)"\s*\)""")
        val hits = ArrayList<String>()
        File("src/main/content").walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            val lines = f.readLines()
            if (lines.none { "DialogueLabeller" in it }) return@forEach
            val labels = lines.mapIndexedNotNull { i, l -> labelAt.find(l.trim())?.let { i to it.groupValues[1] } }
            fun body(from: Int, to: Int) = lines.subList(from + 1, to).map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("//") }
            for (k in 2 until labels.size) {
                val (i, x) = labels[k]
                if (x == "end") continue
                val b = body(labels[k - 1].first, i)
                val a = body(labels[k - 2].first, labels[k - 1].first)
                if (b.isEmpty() || "goto(" in b.last() || "// ends here:" in b.last()) continue
                if (a.isEmpty() || "goto(\"$x\")" !in a.last()) continue
                val next = lines.drop(i + 1).map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("//") } ?: continue
                if (next.startsWith("}")) continue
                if (b.last().startsWith("options(") || (b.last() == ")" && b.any { it.startsWith("options(") })) continue
                val exec = b.indexOfLast { it.startsWith("exec") }
                if (exec >= 0) b.subList(exec, b.size).joinToString(" ").let { if ("loadLabel" in it && "else" in it) return@let null else it } ?: continue
                hits += "${f.path}:${i + 1} \"${labels[k - 1].second}\" stops before \"$x\""
            }
        }
        assertEquals(emptyList<String>(), hits, "goto the label, or mark the branch's last line // ends here: <why>")
    }

    /** A branch on conditions that jumps nowhere when none holds, right above a label, ends the conversation there. */
    @Test fun no_conditional_jump_falls_onto_a_label() {
        val jump = Regex("""^exec \{.*when \{.*loadLabel\(.*\) \} \}""")
        val hits = ArrayList<String>()
        File("src/main/content").walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            val lines = f.readLines().map { it.trim() }
            for (i in 0 until lines.size - 1) if (jump.containsMatchIn(lines[i]) && "else" !in lines[i] && lines[i + 1].startsWith("label(")) hits.add("${f.path}:${i + 1}")
        }
        assertEquals(emptyList<String>(), hits)
    }

    private val decl = Regex("""\blabel\(((?:\s*"[^"$]*"\s*,?)+)""")
    private val lit = Regex(""""((?:\\.|[^"\\])*)"""")
    private val dyn = Regex("""\$\{[^}]*}|\$\w+""")
    private val prefix = Regex(""""([^"\\ ]+)"(?:\s*\)?\s*\+|\s+else\b)""")
    private val suffix = Regex("""(?:\+|\))\s*"([^"\\ ]{3,})"""")
    private val VAR = "[A-Za-z0-9]+"

    /** Each name the lines build at run time, as a pattern with its count of fixed characters. */
    private fun built(lines: List<String>): List<Pair<Regex, Int>> = lines.flatMap { raw ->
        val l = decl.replace(raw, "")
        val templates = lit.findAll(l).map { it.groupValues[1] }.filter { '$' in it }.mapNotNull { s ->
            val fixed = dyn.replace(s, "")
            val head = s.first().let { it.isLetterOrDigit() || it == '_' || it == '-' }
            if (' ' in fixed || !(head || fixed.length >= 3)) null
            else Regex("^" + s.split(dyn).joinToString("[A-Za-z0-9_]+") { if (it.isEmpty()) "" else Regex.escape(it) } + "$") to fixed.length
        }
        val heads = prefix.findAll(l).map { Regex("^" + Regex.escape(it.groupValues[1]) + VAR + "$") to it.groupValues[1].length }
        val tails = suffix.findAll(l).map { Regex("^" + VAR + Regex.escape(it.groupValues[1]) + "$") to it.groupValues[1].length }
        (templates + heads + tails).toList()
    }

    /**
     * Every label is reached: a string in the source names it, exactly, as a template ("b${n}") or as part of a joined
     * name ("remark" + n, key + "_again"; from another file only with three or more fixed characters), or it is its
     * conversation's first label. A deliberate dead end says so on its line: "// unreached: <why>". (Perils of Ice
     * Mountain's snow vision, Abigail met through Kerner and Trufitus' Rogue's Purse line were such orphans.)
     */
    @Test fun every_label_is_reached() {
        val files = File("src/main").walkTopDown().filter { it.extension == "kt" }.associateWith { it.readLines() }
        val exact = files.values.flatMap { ls -> ls.flatMap { l -> lit.findAll(decl.replace(l, "")).map { it.groupValues[1] }.filter { '$' !in it }.toList() } }.toSet()
        val wide = files.values.flatMap { built(it) }.filter { it.second >= 3 }.map { it.first }
        val hits = ArrayList<String>()
        for ((f, lines) in files) {
            if (lines.none { decl.containsMatchIn(it) }) continue
            val near = built(lines).map { it.first }
            lines.forEachIndexed { i, l ->
                if (i > 0 && "addConversation" in (lines.subList(0, i).lastOrNull { it.isNotBlank() } ?: "")) return@forEachIndexed
                if ("// unreached:" in l) return@forEachIndexed
                decl.findAll(l).forEach { m ->
                    Regex(""""([^"]*)"""").findAll(m.groupValues[1]).map { it.groupValues[1] }.forEach { n ->
                        if (n !in exact && (near + wide).none { it.matches(n) }) hits += "${f.path}:${i + 1} $n"
                    }
                }
            }
        }
        assertEquals(emptyList<String>(), hits, "a label nothing jumps to: wire it, or mark it // unreached: <why>")
    }

    /**
     * A spoken line right above a label only that label's own branches lead back to ("Guess again."): the talk ends on
     * the line and never gets there. (The goblin temple's guards never guessed a name, Kragen never offered his deal.)
     * A name built at run time counts as reached, and so does one another file hands to a talk that takes its start.
     */
    @Test fun no_line_stops_above_a_label_only_that_label_leads_to() {
        val labelAt = Regex("""^label\(("[^)]*)\)""")
        val says = Regex("""^(npc|npcl|player|playerl|line|item|manual)\s*[({]""")
        val jumps = Regex("""DialogueOption\(|goto\(|loadLabel\(|-> *"""")
        val root = Regex("""^((private|override|internal) )*fun |^"[^"]*"(, *"[^"]*")* -> ?\{""")
        val klass = Regex("""^(?:\w+ )*(?:class|object) .*""", RegexOption.MULTILINE)
        fun names(s: String) = lit.findAll(s).map { it.groupValues[1] }.toSet()
        val files = File("src/main/content").walkTopDown().filter { it.extension == "kt" }.associateWith { it.readText() }
        val hits = ArrayList<String>()
        for ((f, text) in files) {
            if ("DialogueLabeller" !in text) continue
            val cuts = klass.findAll(text).map { it.range.first }.toList() + text.length
            for ((a, b) in cuts.zipWithNext()) {
                val body = text.substring(a, b)
                class Block(val names: Set<String>, val lines: ArrayList<String> = ArrayList())
                val blocks = arrayListOf(Block(emptySet()))
                val under = LinkedHashMap<String, Int>()
                var above = ""
                body.lines().forEachIndexed { i, raw ->
                    val l = raw.trim()
                    if (l.isEmpty() || l.startsWith("//") || l.startsWith("*") || l.startsWith("/*")) return@forEachIndexed
                    val m = labelAt.find(l)
                    if (m != null) {
                        blocks += Block(names(m.groupValues[1]), arrayListOf(l.substring(m.range.last + 1)))
                        if (says.containsMatchIn(above)) blocks.last().names.forEach { under[it] = text.substring(0, a).count { c -> c == '\n' } + i + 1 }
                    } else {
                        if (root.containsMatchIn(l)) blocks += Block(emptySet())
                        blocks.last().lines += l
                    }
                    above = l
                }
                val all = blocks.flatMap { it.names }.toSet()
                if (under.isEmpty()) continue
                val leads = blocks.map { k -> k.lines.filter { jumps.containsMatchIn(it) }.flatMap { names(it) }.toSet() intersect all }
                val handed = if (!Regex("""\(.*:""").containsMatchIn(body.lineSequence().first())) emptySet()
                    else files.filterKeys { it.parentFile == f.parentFile }.flatMap { (g, t) -> names(if (g == f) t.removeRange(a, b) else t) }.toSet() intersect all
                val starts = (blocks.indices.filter { blocks[it].names.isEmpty() }.flatMap { leads[it] } + handed).ifEmpty { blocks.first { it.names.isNotEmpty() }.names }
                val todo = ArrayDeque(starts + (all - leads.flatten().toSet()))
                val seen = HashSet<String>()
                while (todo.isNotEmpty()) todo.removeFirst().let { n -> if (seen.add(n)) blocks.indices.filter { n in blocks[it].names }.forEach { todo += leads[it] } }
                under.filterKeys { it !in seen }.forEach { (n, i) -> hits += "${f.path}:$i $n" }
            }
        }
        assertEquals(emptyList<String>(), hits, "goto the label: the line above it does not run on into it")
    }

    /**
     * The player asks something and the talk ends there, right above a label something else leads to: the answer is most
     * likely under that label. (Cut short there, My Arm never hands over the farming manual.) The ones that do end on the
     * question, by file and the label below:
     */
    private val endsOnAQuestion = setOf(
        "AsAFirstResortDialogues.kt after", "AsAFirstResortDialogues.kt light_it", "AsAFirstResortDialogues.kt none",
        "AsAFirstResortDialogues.kt random6", "AsAFirstResortDialogues.kt without_talking", "ColdWarDialogues.kt lumb_where",
        "ForgettableTaleScript.kt blocked", "RfdCookDialogue.kt other_quest",
        "SmokingKillsDialogues.kt teach", "TowerOfLifeDialogues.kt again", "UndergroundPassDialogues.kt mad",
        "UndergroundPassDialogues.kt robed2", "WatchtowerDialogues.kt relic",
    )

    @Test fun no_question_of_the_players_goes_unanswered_above_a_label() {
        val asks = Regex("""^playerl?\s*\(.*\?"\s*\)$""")
        val hits = ArrayList<String>()
        File("src/main/content").walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            val text = f.readText()
            if ("DialogueLabeller" !in text) return@forEach
            var above = ""
            text.lines().map { it.trim() }.filterNot { it.isEmpty() || it.startsWith("//") || it.startsWith("*") || it.startsWith("/*") }.forEach { l ->
                if (l.startsWith("label(\"") && asks.matches(above)) hits += "${f.name} ${lit.find(l)!!.groupValues[1]}"
                above = l
            }
        }
        assertEquals(endsOnAQuestion, hits.toSet(), "goto the label that answers; or, where the talk does end on the question, list it")
    }

    /** A title too long for the space between the options' near swords takes the pair that stands further apart. */
    @Test fun a_long_title_moves_its_swords_apart() {
        TestUtils.preTestSetup()
        assertFalse(core.game.dialogue.OptionTitle.wide("Select an Option"))
        assertTrue(core.game.dialogue.OptionTitle.wide("Difficulty: the party size the floor is made for"))
    }
}
