package content.quest.dreammentor

import core.api.sendDialogue
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player

/**
 * One step of a scripted conversation. Dream Mentor's dialogue is the transcript's text, laid out as data: a line by
 * the player ([Say] with [PLAYER]) or by an NPC id (with a title when the head should read other than the NPC's name,
 * as "Fallen Man" before Cyrisus gives his name), a message box, a menu, or something the quest does between lines.
 */
sealed class Step
class Say(val who: Int, val text: String, val title: String? = null) : Step()
class Box(val text: String) : Step()
class Choose(val title: String, val options: List<Pair<String, List<Step>>>) : Step()
class Do(val fn: (Player) -> Unit) : Step()
/** Steps chosen when the conversation reaches this point, from the state then. */
class Later(val fn: (Player) -> List<Step>) : Step()

const val PLAYER = -1

/** Plays a list of [Step]s: lines one per click, menus pushing the chosen option's steps, [Do] run in passing. */
class DreamTalk(steps: List<Step>) : DialogueFile() {
    private val stack = ArrayList<Pair<List<Step>, Int>>().apply { add(steps to 0) }
    private var menu: Choose? = null

    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        menu?.let { m ->
            menu = null
            val picked = m.options.getOrNull(buttonID - 1) ?: return end()
            stack.add(picked.second to 0)
        }
        while (true) {
            if (stack.isEmpty()) return end()
            val (list, i) = stack.last()
            if (i >= list.size) { stack.removeAt(stack.size - 1); continue }
            stack[stack.size - 1] = list to i + 1
            when (val s = list[i]) {
                is Say -> {
                    val text = name(p, s.text)
                    if (s.who == PLAYER) playerl(expression(text), text)
                    else if (s.title != null) npcl(s.who, s.title, expression(text), text)
                    else npcl(s.who, expression(text), text)
                    return
                }
                is Box -> { sendDialogue(p, name(p, s.text)); return }
                is Choose -> { menu = s; options(*s.options.map { it.first }.toTypedArray(), title = s.title); return }
                is Do -> s.fn(p)
                is Later -> stack.add(s.fn(p) to 0)
            }
        }
    }

    companion object {
        fun name(p: Player, text: String) = text.replace("[player name]", p.username.replaceFirstChar { it.uppercase() })
            .replace("[him/her]", if (p.appearance.isMale) "him" else "her")

        /** The transcript gives no faces: shouting for capitals, a question for a question mark. */
        fun expression(text: String): FacialExpression = when {
            text.split(" ").any { it.length >= 4 && it.any(Char::isLetter) && it == it.uppercase() } -> FacialExpression.ANGRY
            text.endsWith("?") -> FacialExpression.HALF_ASKING
            text.endsWith("!") -> FacialExpression.HAPPY
            else -> FacialExpression.NEUTRAL
        }

        fun open(player: Player, steps: List<Step>, npc: core.game.node.entity.npc.NPC? = null) {
            if (npc != null) core.game.dialogue.DialogueLabeller.open(player, DreamTalk(steps), npc)
            else core.api.openDialogue(player, DreamTalk(steps))
        }
    }
}

/** Builds steps with the speakers named once. */
class Script(private val npc: Int, private val title: String? = null) {
    val steps = ArrayList<Step>()
    fun p(vararg lines: String) = lines.forEach { steps.add(Say(PLAYER, it)) }
    fun n(vararg lines: String) = lines.forEach { steps.add(Say(npc, it, title)) }
    fun by(id: Int, vararg lines: String) = lines.forEach { steps.add(Say(id, it)) }
    fun box(vararg lines: String) = lines.forEach { steps.add(Box(it)) }
    fun act(fn: (Player) -> Unit) = steps.add(Do(fn))
    fun later(fn: (Player) -> List<Step>) = steps.add(Later(fn))
    fun choose(title: String, body: Menu.() -> Unit) = steps.add(Choose(title, Menu(npc, this.title).apply(body).options))
}

/** A menu's options, each with the steps it leads to. */
class Menu(private val npc: Int, private val title: String?) {
    val options = ArrayList<Pair<String, List<Step>>>()
    fun option(label: String, body: Script.() -> Unit) { options.add(label to Script(npc, title).apply(body).steps) }
}

fun script(npc: Int, title: String? = null, body: Script.() -> Unit): List<Step> = Script(npc, title).apply(body).steps
