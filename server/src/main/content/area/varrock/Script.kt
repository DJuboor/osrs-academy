package content.area.varrock

import core.api.sendDialogue
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player

/**
 * A conversation built once, when it opens, from the player's state at that moment: lines, boxes, actions and
 * choices that splice in their branch. The museum's and Rogue Trader's transcripts are written as these.
 */
sealed class Step
class Say(val npcId: Int, val text: String, val expr: FacialExpression = FacialExpression.NEUTRAL) : Step()
class Box(val text: String) : Step()
class Act(val run: (Player) -> Unit) : Step()
class Choose(val title: String, val options: List<Pair<String, () -> List<Step>>>) : Step()
/** Runs [then] and splices its steps in at this point; for branches decided by something an earlier step did. */
class Later(val then: (Player) -> List<Step>) : Step()

const val PLAYER = -1

/** Lines written "P|text" (player), "N|text" (the speaker) or "M|text" (a box), with @name and @sir filled in. */
fun lines(player: Player, npcId: Int, raw: List<String>): List<Step> = raw.map {
    val text = fill(player, it.substring(2))
    when (it[0]) {
        'P' -> Say(PLAYER, text)
        'N' -> Say(npcId, text)
        else -> Box(text)
    }
}

fun fill(player: Player, text: String): String {
    val female = player.appearance?.isMale == false
    return text.replace("@name", player.username.replaceFirstChar { it.uppercase() })
        .replace("@sir", if (female) "madam" else "sir")
        .replace("[lad/lass]", if (female) "lass" else "lad")
}

class Script(steps: List<Step>) : DialogueFile() {
    private val queue = ArrayDeque(steps)
    private var choosing: Choose? = null

    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        choosing?.let { c ->
            choosing = null
            val picked = c.options.getOrNull(buttonID - 1) ?: return end()
            picked.second().asReversed().forEach { queue.addFirst(it) }
        }
        while (true) {
            val step = queue.removeFirstOrNull() ?: return end()
            when (step) {
                is Act -> step.run(p)
                is Later -> step.then(p).asReversed().forEach { queue.addFirst(it) }
                is Say -> {
                    if (step.npcId == PLAYER) playerl(step.expr, step.text) else npcl(step.npcId, step.expr, step.text)
                    stage++
                    return
                }
                is Box -> { sendDialogue(p, step.text); stage++; return }
                is Choose -> {
                    if (step.options.size == 1) { step.options[0].second().asReversed().forEach { queue.addFirst(it) }; continue }
                    choosing = step
                    options(*step.options.map { it.first }.toTypedArray(), title = step.title)
                    stage++
                    return
                }
            }
        }
    }
}
