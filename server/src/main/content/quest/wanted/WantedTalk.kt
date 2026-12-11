package content.quest.wanted

import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player

/** A node of the transcript as [WantedScript] holds it. */
sealed class N
/** A line spoken in a dialogue box. */
class S(val who: String, val text: String) : N()
/** A line spoken overhead. */
class O(val text: String) : N()
/** A plain box, or an item box when the transcript shows the item's picture. */
class B(val text: String, val pic: String? = null) : N()
/** A game message. */
class M(val text: String) : N()
/** An action the transcript notes: {{tact}} words ("end", "other", "above"...) or "q:" + a {{qact}} narration. */
class A(val act: String) : N()
/** A branch taken when its condition (the transcript's own words) holds. */
class C(val cond: String, val body: List<N>) : N()
/** An options menu. */
class Sel(val title: String, val opts: List<Opt>) : N()
class Opt(val text: String, val body: List<N>)

/**
 * Plays Wanted! transcript sections (verbatim, from [WantedScript]) one after another. Conditions, actions, item boxes
 * and who speaks are given meaning by [WantedRules]; [npc] is the NPC talked to, or null over the Commorb.
 */
class WantedTalk(private val sections: List<List<N>>, private val scene: WantedRules.Scene? = null) : DialogueFile() {
    private class Frame(val nodes: List<N>, var i: Int = 0, val menu: Sel? = null)

    private val frames = ArrayList<Frame>()
    private val pages = ArrayDeque<Pair<Int, Array<String>>>()
    private var showing: Sel? = null
    private var started = false
    private var finished = false
    private var lastMenu: Sel? = null

    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        if (!started) {
            started = true
            for (s in sections.reversed()) frames.add(Frame(s))
        } else if (showing != null) {
            val sel = showing!!
            showing = null
            choose(p, sel, buttonID - 1)
        }
        advance(p)
    }

    private fun choose(p: Player, sel: Sel, index: Int) {
        val opt = sel.opts.getOrNull(index) ?: return
        WantedRules.chose(p, npc, opt.text)
        val only = (opt.body.singleOrNull() as? A)?.act
        val body = if (only == "above" || only == "below") WantedRules.redirect(p, npc, opt.text, only) ?: opt.body
            // a branch of the option that is only "below" (the observation records, inside the castle): the same redirect
            else opt.body.map { n ->
                val act = ((n as? C)?.body?.singleOrNull() as? A)?.act
                if (n is C && (act == "above" || act == "below")) WantedRules.redirect(p, npc, opt.text, act)?.let { C(n.cond, it) } ?: n else n
            }
        frames.add(Frame(body, 0, sel))
    }

    private fun advance(p: Player) {
        while (true) {
            if (pages.isNotEmpty()) { showPage(pages.removeFirst()); return }
            val f = frames.lastOrNull()
            if (f == null) { finish(); return }
            if (f.i >= f.nodes.size) { frames.removeAt(frames.size - 1); continue }
            val n = f.nodes[f.i++]
            when (n) {
                is S -> {
                    if (!WantedRules.said(p, npc, n.who, n.text, this)) { finish(); return }
                    say(p, n.who, WantedRules.fill(p, n.text))
                }
                is B -> {
                    val item = WantedRules.box(p, n.text, n.pic)
                    val text = WantedRules.fill(p, n.text)
                    if (item != null) sendItemDialogue(p, item, text) else interpreter!!.sendDialogue(*splitLines(text))
                    return
                }
                is M -> sendMessage(p, WantedRules.fill(p, n.text))
                is O -> WantedRules.overhead(p, scene, n.text)
                is C -> if (WantedRules.cond(p, npc, n.cond)) frames.add(Frame(n.body))
                is Sel -> { show(p, n); return }
                is A -> when (n.act) {
                    "end" -> { finish(); return }
                    "continue", "continues" -> {}
                    "other", "previous", "above", "below" -> { if (back()) return }
                    else -> if (!WantedRules.act(p, npc, n.act, scene, this)) return
                }
            }
        }
    }

    private fun show(p: Player, sel: Sel) {
        showing = sel
        lastMenu = sel
        options(*sel.opts.map { WantedRules.fill(p, it.text) }.toTypedArray(), title = sel.title)
    }

    /** Back to the menu this branch came from (the transcript's "other": pick another option). */
    private fun back(): Boolean {
        var idx = -1
        for (i in frames.indices.reversed()) if (frames[i].menu != null) { idx = i; break }
        if (idx < 0) return false
        val sel = frames[idx].menu!!
        while (frames.size > idx) frames.removeAt(frames.size - 1)
        show(player!!, sel)
        return true
    }

    /** Puts nodes to play next, ahead of whatever is queued (a scene's next part). */
    fun push(nodes: List<N>) { frames.add(Frame(nodes)) }

    /** Ends the conversation after what is on screen. */
    fun stop() { frames.clear(); pages.clear() }

    private fun finish() {
        if (finished) return
        finished = true
        frames.clear()
        end()
        WantedRules.done(player!!, npc, scene)
    }

    /** A scene closed before its last line (walked off, an Attack click) still leads on: Solus's fight follows his scene. */
    override fun end() {
        super.end()
        if (scene != null && !finished) finish()
    }

    private fun say(p: Player, who: String, text: String) {
        val id = if (who == "Player") -1 else WantedRules.speakerId(npc, who)
        for (page in splitLines(text).toList().chunked(4)) pages.addLast(Pair(id, page.toTypedArray()))
    }

    private fun showPage(page: Pair<Int, Array<String>>) {
        val expr = expression(page.second.joinToString(" "))
        if (page.first == -1) { player(expr, *page.second); return }
        if (npc != null && npc!!.id == page.first) npc(expr, *page.second) else npc(page.first, expr, *page.second)
    }

    /** The transcript does not give chat heads; read them off the line itself. */
    private fun expression(text: String): FacialExpression = when {
        text.contains("Haw Haw") || text.contains("HA HA") || text.contains("Haha") -> FacialExpression.LAUGH
        text.contains("!!!") || text.contains("DIE") || text.contains("meddlesome") || text.startsWith("Argh") -> FacialExpression.ANGRY
        text.contains("*cough*") || text.contains("Aaaaawwwww") -> FacialExpression.SAD
        text.endsWith("?") -> FacialExpression.ASKING
        text.startsWith("Hmm") || text.startsWith("Um") || text.startsWith("Er") || text.endsWith("...") -> FacialExpression.THINKING
        text.endsWith("!") -> FacialExpression.HAPPY
        else -> FacialExpression.NEUTRAL
    }
}
