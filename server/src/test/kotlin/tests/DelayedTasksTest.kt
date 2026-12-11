package tests

import TestUtils
import core.api.runTask
import core.api.runWorldTask
import core.game.system.task.Pulse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * runTask takes the entity's one standard pulse slot: its next walk or click, or its next runTask, stops the task. A delay
 * that must happen (a timer, a regrowth or restock, a spawned thing's cleanup, the end of a scene) is a runWorldTask.
 */
class DelayedTasksTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test
    fun a_world_task_outlives_the_players_next_action_and_task_where_runtask_does_not() {
        TestUtils.getMockPlayer("delayed-tasks").use { p ->
            var first = false; var second = false; var world = false
            runTask(p, 3) { first = true }
            runTask(p, 4) { second = true }  // the second takes the slot: the first never runs
            runWorldTask(5) { world = true }
            p.pulseManager.run(object : Pulse(1) { override fun pulse() = true }) // the player's next action
            TestUtils.advanceTicks(8, false)
            assertFalse(first || second, "runTask is meant to be cancellable")
            assertTrue(world)
        }
    }

    /** A runTask whose delay is 10 ticks or more, or is worked out, carries "// cancellable: <why>" on its line. */
    @Test
    fun every_long_or_worked_out_runtask_is_marked_cancellable() {
        val call = Regex("""\brunTask\(\s*([^,()]+?)\s*,\s*([^,{]+?)\s*(?:,|\)\s*\{|\)\s*$)""")
        val found = File("src/main").walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.flatMap { f ->
            f.readLines().withIndex().filter { (_, l) ->
                "fun runTask(" !in l && "// cancellable" !in l &&
                    call.findAll(l).any { m -> m.groupValues[2].trim().toIntOrNull()?.let { it >= 10 } ?: true }
            }.map { (i, l) -> "${f.path.removePrefix("src/main/")}:${i + 1}: ${l.trim()}" }
        }.toList()
        assertEquals(emptyList<String>(), found, "make each a runWorldTask, or mark why the player's next action may stop it")
    }

    /**
     * Two runTasks on one entity in one block (not a when branch or an else), or a player's runTask inside a loop over
     * something else: the later takes the slot and the earlier never runs.
     */
    @Test
    fun no_two_runtasks_on_one_entity_share_a_block() {
        val call = Regex("""\brunTask\(\s*([\w.]+)!*\s*,""")
        val strip = Regex(""""(?:\\.|[^"\\])*"|//.*$""")
        val loop = Regex("""\b(forEach|forEachIndexed|for\s*\(|repeat\()""")
        val loopVar = Regex("""\{\s*\(?([\w, ]+?)\)?\s*->|for\s*\(\s*\(?([\w, ]+?)\)?\s+in\b""")
        val elseWord = Regex("""\belse\b""")
        val found = ArrayList<String>()
        for (f in File("src/main").walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }) {
            val path = f.path.removePrefix("src/main/")
            var depth = 0
            val seen = HashMap<Int, HashMap<String, Int>>() // depth -> entity -> line of its last runTask there
            val openers = ArrayList<String>()                 // the line that opened each enclosing block
            f.readLines().forEachIndexed { i, raw ->
                val code = strip.replace(raw, "\"\"")
                val m = call.find(code)
                if (m != null && "fun runTask(" !in code && "// cancellable" !in raw) {
                    val before = code.substring(0, m.range.first)
                    val e = m.groupValues[1]
                    val at = seen.getOrPut(depth) { HashMap() }
                    if (e in at && "->" !in before && !elseWord.containsMatchIn(before)) found += "$path:${at[e]!! + 1}/${i + 1} $e"
                    at[e] = i
                    val opener = if (loop.containsMatchIn(before)) code else openers.lastOrNull { loop.containsMatchIn(it) }
                    val vars = opener?.let { o -> loopVar.findAll(o).flatMap { it.groupValues.drop(1) }.flatMap { it.split(',') }.map { it.trim() }.toSet() }
                    if ((e == "player" || e == "p") && vars != null && e !in vars) found += "$path:${i + 1} $e in a loop"
                }
                for (ch in code) when (ch) {
                    '{' -> { depth++; openers += code }
                    '}' -> { seen.keys.filter { it >= depth }.forEach { seen.remove(it) }; depth--; if (openers.isNotEmpty()) openers.removeAt(openers.size - 1) }
                }
            }
        }
        assertEquals(emptyList<String>(), found, "make them runWorldTasks, or mark why the later may stop the earlier")
    }
}
