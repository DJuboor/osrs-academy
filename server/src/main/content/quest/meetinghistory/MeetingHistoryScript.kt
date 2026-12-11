package content.quest.meetinghistory

import core.api.splitLines
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.tools.END_DIALOGUE

/**
 * A conversation written in order, as Making History's script is, with one addition: a line can be spoken by another
 * NPC than the one talked to ([by]), for the family's scenes where Roger answers for his baby or Jack for Snowy.
 * Lines, boxes, actions and option menus queue up as [script] runs; each menu's branch is built when it is chosen.
 */
abstract class MeetingHistoryScript : DialogueFile() {
    private sealed class Step {
        class Npc(val head: Int, val text: String, val expr: FacialExpression) : Step()
        class Me(val text: String, val expr: FacialExpression) : Step()
        class Box(val text: String) : Step()
        class Act(val run: () -> Unit) : Step()
        class Later(val build: () -> Unit) : Step()
        class Choose(val title: String, val opts: List<Pair<String, () -> Unit>>) : Step()
        class Finally(val run: () -> Unit) : Step()
    }

    private val steps = ArrayDeque<Step>()
    private var sink: MutableList<Step>? = null
    private var choosing: List<Pair<String, () -> Unit>>? = null
    private var built = false

    abstract fun script()

    private fun add(s: Step) { (sink ?: steps).add(s) }

    fun says(text: String, expr: FacialExpression = FacialExpression.NEUTRAL) = add(Step.Npc(-1, text, expr))
    fun by(head: Int, text: String, expr: FacialExpression = FacialExpression.NEUTRAL) = add(Step.Npc(head, text, expr))
    fun me(text: String, expr: FacialExpression = FacialExpression.NEUTRAL) = add(Step.Me(text, expr))
    fun box(text: String) = add(Step.Box(text))
    fun act(run: () -> Unit) = add(Step.Act(run))
    fun later(build: () -> Unit) = add(Step.Later(build))
    fun choose(title: String, vararg opts: Pair<String, () -> Unit>) = add(Step.Choose(title, opts.toList()))
    /** Closes the conversation, then runs [run] (a cutscene, a walk, another conversation). */
    fun finally(run: () -> Unit) = add(Step.Finally(run))

    private fun prepend(build: () -> Unit) {
        val tmp = mutableListOf<Step>()
        val outer = sink
        sink = tmp
        build()
        sink = outer
        for (s in tmp.asReversed()) steps.addFirst(s)
    }

    private fun boxes(text: String): List<Array<String>> = splitLines(text).toList().chunked(4).map { it.toTypedArray() }

    override fun handle(componentID: Int, buttonID: Int) {
        if (!built) { built = true; script() }
        choosing?.let { opts ->
            choosing = null
            val pick = opts.getOrNull(buttonID - 1) ?: return close()
            prepend(pick.second)
        }
        while (true) {
            val s = steps.removeFirstOrNull() ?: return close()
            when (s) {
                is Step.Npc -> {
                    val parts = boxes(s.text)
                    for (p in parts.drop(1).asReversed()) steps.addFirst(Step.Npc(s.head, p.joinToString(" "), s.expr))
                    if (s.head >= 0) npc(s.head, s.expr, *parts[0]) else npc(s.expr, *parts[0])
                    return
                }
                is Step.Me -> {
                    val parts = boxes(s.text)
                    for (p in parts.drop(1).asReversed()) steps.addFirst(Step.Me(p.joinToString(" "), s.expr))
                    player(s.expr, *parts[0])
                    return
                }
                is Step.Box -> {
                    val parts = boxes(s.text)
                    for (p in parts.drop(1).asReversed()) steps.addFirst(Step.Box(p.joinToString(" ")))
                    dialogue(*parts[0])
                    return
                }
                is Step.Act -> s.run()
                is Step.Later -> prepend(s.build)
                is Step.Choose -> {
                    choosing = s.opts
                    options(*s.opts.map { it.first }.toTypedArray(), title = s.title)
                    return
                }
                is Step.Finally -> {
                    steps.clear()
                    close()
                    s.run()
                    return
                }
            }
        }
    }

    private fun close() {
        stage = END_DIALOGUE
        end()
    }
}
