package platform.beta

import org.json.simple.JSONValue
import java.util.concurrent.ConcurrentHashMap

/**
 * The tests Beta lists are GitHub issues on the repository, as notes.md's table has them. The world
 * holds no GitHub key: the developer's machine pushes the open ones to it
 * (`deploy/issues/tests.py push`, POST /api/beta/issues, the operator's), each as GitHub's issue JSON plus `holds` (whether this
 * world's build holds its **Covers:** commit, from git on the Mac) and, for an in-game report, its files' `report_setup`
 * (state.json's) and `report_repro` (repro.json); the world keeps the last push in data/beta/issues.json.
 *
 * - **Check**: an open `manual-test` issue, written by `deploy/issues/tests.py new` (its body: **Check:**, **Covers:**, **Area:**,
 *   **Where:**, optional **On:**, `### Steps` numbered, `### Setup` a fenced JSON block in the agent layer's setup form);
 *   with `failed` it shows greyed, waiting on a fix.
 * - **Verify a fix**: an open `verify` issue: a Check or an in-game report a shipped fix named (`fixes #n`).
 * - **Help reproduce**: an open `needs-repro` issue: an in-game report the repro runner could not repeat.
 *
 * A Check or a Verify is listed only once its **Covers:** commit is in this world's build. A body that does not parse is
 * left out. On **On:** the orb a test is GitHub's only; on another world (World 6) it is listed without Set up. A
 * result goes to the outbox ([Beta]), which the Mac applies to the issue (`deploy/issues/tests.py apply`).
 */
object TestIssues {
    const val CHECK = "check"
    const val VERIFY = "verify"
    const val REPRODUCE = "reproduce"
    const val MANUAL = "manual-test"
    const val NEEDS_REPRO = "needs-repro"
    const val FAILED = "failed"
    const val REPRODUCED = "reproduced"
    const val CANT_REPRO = "cant-repro"
    const val SETUP_ERROR = "setup-error"
    /** Couldn't reproduce from this many different players moves an issue to cant-repro. */
    const val COULDNT_LIMIT = 3

    const val PASS = "pass"
    const val NIT = "nit"
    const val FAIL = "fail"
    /** A player's AI could not run the test (Beta.aiResult). */
    const val COULDNT = "couldnt"

    /** One test as Beta shows it. [setup] null: nothing to set up (the step says where to go, or it is off this world). */
    class TestIssue(val number: Int, val title: String, val kind: String, val labels: Set<String>, val check: String, val covers: String?,
                    val area: String, val where: String, val on: String?, val steps: List<String>, val setup: Map<String, Any?>?,
                    val report: String? = null, val filedOn: String? = null, val createdAt: String? = null) {
        val failed get() = FAILED in labels
        /** Set up is offered: a setup, on this world. */
        val settable get() = setup != null && on == null
        fun view(): Map<String, Any?> = linkedMapOf("number" to number, "title" to title, "kind" to kind, "check" to check, "covers" to covers,
            "area" to area, "where" to where, "on" to on, "steps" to steps, "setup" to setup, "settable" to settable, "failed" to failed,
            "report" to report, "filedOn" to filedOn, "createdAt" to createdAt)
    }

    // ---- the body ----

    private fun field(body: String, name: String): String? =
        Regex("^\\*\\*$name:\\*\\*[ \\t]*(.*)$", RegexOption.MULTILINE).find(body)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    private fun section(body: String, name: String): String? {
        val m = Regex("^### $name[ \\t]*$", RegexOption.MULTILINE).find(body) ?: return null
        val rest = body.substring(m.range.last + 1)
        val next = Regex("^### ", RegexOption.MULTILINE).find(rest)?.range?.first ?: rest.length
        return rest.substring(0, next)
    }

    /** The numbered steps of a body's `### Steps`. */
    fun steps(body: String): List<String> = section(body, "Steps")?.lines().orEmpty()
        .mapNotNull { Regex("^\\s*\\d+\\.\\s+(.*)$").find(it)?.groupValues?.get(1)?.trim() }

    /** The JSON object in a body's `### Setup` fence (`{}`: Set up only keeps the character); null when there is none. */
    @Suppress("UNCHECKED_CAST")
    fun setup(body: String): Map<String, Any?>? {
        val s = section(body, "Setup") ?: return null
        val json = Regex("```(?:json)?\\s*\\n(.*?)\\n\\s*```", RegexOption.DOT_MATCHES_ALL).find(s)?.groupValues?.get(1) ?: return null
        return JSONValue.parse(json) as? Map<String, Any?>
    }

    /** An in-game report's own text: its body (less a ship's **Covers:** line) up to the screenshot or the relay's table. */
    fun reportText(body: String): String =
        (if (body.startsWith("**Covers:**")) body.substringAfter("\n\n") else body).split("\n\n![screen]", "\n\n| |").first().trim()

    /**
     * The issue as Beta lists it, or null when it is not one Beta lists or its body does not parse: [kind] by its labels
     * (verify before needs-repro before manual-test); a Check's fields from its body, a report's from the relay's.
     */
    fun parse(issue: Map<*, *>): TestIssue? {
        val number = (issue["number"] as? Number)?.toInt() ?: return null
        val labels = (issue["labels"] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.get("name")?.toString() ?: it as? String }.toSet()
        val body = issue["body"]?.toString().orEmpty().replace("\r\n", "\n")
        val kind = when { VERIFY in labels -> VERIFY; NEEDS_REPRO in labels -> REPRODUCE; MANUAL in labels -> CHECK; else -> return null }
        if (SETUP_ERROR in labels) return null
        val title = issue["title"]?.toString().orEmpty()
        val created = issue["created_at"]?.toString()
        val check = field(body, "Check")
        if (check != null) {
            val steps = steps(body)
            if (steps.isEmpty()) return null
            val on = field(body, "On")?.takeUnless { it.equals("Beta", true) }
            return TestIssue(number, title, kind, labels, check, field(body, "Covers"), field(body, "Area") ?: "Other", field(body, "Where") ?: "anywhere",
                on, steps, try { setup(body) } catch (e: Exception) { return null }, createdAt = created)
        }
        // an in-game report (the relay's body): its text, the world it came from; steps and setup come from its files
        if (kind == CHECK) return null
        val world = Regex("^\\| World \\| (\\d+)", RegexOption.MULTILINE).find(body)?.groupValues?.get(1)
        return TestIssue(number, title, kind, labels, reportText(body), field(body, "Covers"), "Reports", "", null, emptyList(), null,
            report = Regex("/tree/reports/reports/([\\w.-]+)").find(body)?.groupValues?.get(1), filedOn = world, createdAt = created)
    }

    // ---- what Beta lists ----

    @Volatile var listed: List<TestIssue> = emptyList()
    /** Issues a result took off the list, and when: the Mac's next push can show one open a while after. */
    private val gone = ConcurrentHashMap<Int, Long>()
    const val GONE_MS = 24 * 3_600_000L // a result reaches GitHub only when the Mac applies it

    /** Takes issue [n] off the list now, and keeps it off for [GONE_MS] whatever the Mac's push still lists. */
    fun drop(n: Int, now: Long = System.currentTimeMillis()) {
        gone[n] = now
        listed = listed.filter { it.number != n }
    }

    /** Whether a result's move takes an issue off Beta's list: closed, or out of verify or needs-repro. */
    fun leaves(m: Move) = m.close || m.remove.any { it == VERIFY || it == NEEDS_REPRO }

    /** The issues the Mac pushed last (GitHub's JSON, with holds, report_setup and report_repro). */
    @Volatile var source: List<Map<*, *>> = emptyList()

    /** Takes the Mac's push of [issues] (kept in [file] across a restart): what Beta lists is read from it again. */
    fun load(issues: List<Map<*, *>>, file: java.io.File? = null) {
        source = issues
        file?.let { it.parentFile.mkdirs(); it.writeText(JSONValue.toJSONString(issues)) }
    }

    /** The three kinds from the last push: a Check or Verify only once its covers is in the build ([holds]), a report's steps and setup from its files. */
    @Suppress("UNCHECKED_CAST")
    fun refresh(): List<TestIssue> {
        val now = System.currentTimeMillis()
        gone.entries.removeIf { now - it.value > GONE_MS }
        val shown = source.distinctBy { it["number"] }.mapNotNull { i -> parse(i)?.let { i to it } }.filter { (i, t) ->
            !gone.containsKey(t.number) && t.on?.contains("orb", true) != true &&
                (t.kind == REPRODUCE || t.covers == null && t.report != null || t.covers != null && i["holds"] == true)
        }.map { (i, t) ->
            if (t.report == null) t else {
                val steps = Recorder.describe((i["report_repro"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>())
                TestIssue(t.number, t.title, t.kind, t.labels, t.check, t.covers, t.area, t.where, t.on, steps, i["report_setup"] as? Map<String, Any?>, t.report, t.filedOn, t.createdAt)
            }
        }
        return shown.sortedBy { it.number }.also { listed = it }
    }

    fun find(number: Int): TestIssue? = listed.firstOrNull { it.number == number }

    // ---- the results ----

    /** What a result does to an issue's labels: added, taken off, closed, and a nits issue opened. */
    data class Move(val add: List<String>, val remove: List<String>, val close: Boolean, val nits: Boolean)

    /** The outcome of the steps' results: any fail is a fail; otherwise any nit is a pass with nits; otherwise a pass. */
    fun outcome(results: List<String>): String = when { FAIL in results -> FAIL; NIT in results -> NIT; else -> PASS }

    /**
     * The label moves of notes.md's table. A Check: pass closes, nits close and open an enhancement, fail adds `failed`.
     * A Verify: the same, but its fail swaps `verify` for `reproduced` and `failed`. Help reproduce: Reproduced swaps
     * `needs-repro` for `reproduced`; Couldn't reproduce ([outcome] [FAIL]) does so for `cant-repro` once [couldnt]
     * different players have said it.
     */
    fun move(kind: String, outcome: String, couldnt: Int = 0): Move = when (kind) {
        REPRODUCE -> if (outcome == PASS) Move(listOf(REPRODUCED), listOf(NEEDS_REPRO), false, false)
            else if (couldnt >= COULDNT_LIMIT) Move(listOf(CANT_REPRO), listOf(NEEDS_REPRO), false, false) else Move(emptyList(), emptyList(), false, false)
        VERIFY -> when (outcome) {
            FAIL -> Move(listOf(REPRODUCED, FAILED), listOf(VERIFY), false, false)
            else -> Move(emptyList(), listOf(VERIFY, FAILED), true, outcome == NIT)
        }
        else -> when (outcome) {
            FAIL -> Move(listOf(FAILED), emptyList(), false, false)
            else -> Move(emptyList(), listOf(FAILED), true, outcome == NIT)
        }
    }

    fun reset() { listed = emptyList(); source = emptyList(); gone.clear() }
}
