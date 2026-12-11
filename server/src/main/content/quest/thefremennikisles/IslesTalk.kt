package content.quest.thefremennikisles

import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.appearance.Gender
import core.game.world.repository.Repository
import org.rs09.consts.NPCs

/** A node of the transcript as [IslesScript] holds it. */
sealed class N
/** A line spoken in a dialogue box. */
class S(val who: String, val text: String) : N()
/** A line spoken overhead. */
class O(val who: String, val text: String) : N()
/** A plain or item box. */
class B(val text: String) : N()
/** A game message. */
class M(val text: String) : N()
/** An action the transcript notes in braces ({{tact}}): "end", "previous", "opens=..." and the like. */
class A(val act: String) : N()
/** A branch taken when its condition (the transcript's own words) holds. */
class C(val cond: String, val body: List<N>) : N()
/** An options menu. */
class Sel(val title: String, val opts: List<Opt>) : N()
class Opt(val text: String, val body: List<N>)

/**
 * Plays transcript sections. Each section is a list of nodes; sections queued together play one after the other unless
 * one ends the conversation. Conditions and actions are the transcript's words, given meaning by [IslesRules].
 */
class IslesTalk(private val sections: List<List<N>>, private val rules: IslesRules = IslesRules()) : DialogueFile() {
    private class Frame(val nodes: List<N>, var i: Int = 0, val menu: Sel? = null)

    private val frames = ArrayList<Frame>()
    private val pages = ArrayDeque<Pair<String, Array<String>>>()
    private var showing: Sel? = null
    private var started = false
    private var finished = false

    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        if (!started) {
            started = true
            rules.talk = this
            removeAttribute(p, FremennikIsles.ATTR_WRONG)
            for (s in sections.reversed()) frames.add(Frame(s))
        } else if (showing != null) {
            val sel = showing!!
            showing = null
            choose(p, sel, buttonID - 1)
        }
        advance(p)
    }

    /** Puts a section of nodes to play next, ahead of whatever was queued. */
    fun push(nodes: List<N>) { frames.add(Frame(nodes)) }

    /** What is still to be said, section by section (the current one first). */
    fun rest(): List<N> = frames.reversed().flatMap { it.nodes.drop(it.i) }

    /** Drops everything still queued: the conversation ends after what is on screen. */
    fun stop() { frames.clear(); pages.clear() }

    private fun choose(p: Player, sel: Sel, index: Int) {
        val opt = sel.opts.getOrNull(index) ?: return
        rules.chose(p, npc, opt.text)
        if (opt.body.isEmpty()) {
            // a wrong answer: the transcript leaves its branch empty and goes on with the questions as for the right one
            val right = sel.opts.firstOrNull { it.body.isNotEmpty() } ?: return
            setAttribute(p, FremennikIsles.ATTR_WRONG, true)
            val rest = if ((right.body.firstOrNull() as? S)?.who == "Player") right.body.drop(1) else right.body
            frames.add(Frame(rest, 0, sel))
            frames.add(Frame(listOf(S("Player", opt.text))))
            return
        }
        frames.add(Frame(opt.body, 0, sel))
    }

    private fun advance(p: Player) {
        while (true) {
            if (pages.isNotEmpty()) { showPage(p, pages.removeFirst()); return }
            val f = frames.lastOrNull()
            if (f == null) { finish(); return }
            if (f.i >= f.nodes.size) { frames.removeAt(frames.size - 1); continue }
            val n = f.nodes[f.i++]
            when (n) {
                is S -> { rules.said(p, npc, n.who, n.text); say(p, n.who, rules.fill(p, n.text)); if (pages.isNotEmpty()) { showPage(p, pages.removeFirst()); return } }
                is B -> { rules.box(p, npc, n.text); if (finished) return; sendDialogueLinesBox(p, rules.fill(p, n.text)); return }
                is M -> if (rules.message(p, npc, n.text)) sendMessage(p, rules.fill(p, n.text)) else if (finished) return
                is O -> {
                    val who = if (n.who == "Player") p else rules.speaker(p, npc, n.who)
                    if (who != null) sendChat(who, rules.fill(p, n.text))
                }
                is C -> {
                    if (n.cond.startsWith("Inputting") && rules.amount == null) { f.i--; ask(p); return }
                    if (rules.cond(p, npc, n.cond)) frames.add(Frame(n.body))
                }
                is Sel -> { showing = n; options(*n.opts.map { rules.fill(p, it.text) }.toTypedArray(), title = n.title); return }
                is A -> when (n.act) {
                    "end" -> { finish(); return }
                    "continue", "(Show options below)", "(Continues above)" -> {}
                    "previous" -> { if (back(false)) return }
                    "initial" -> { if (back(true)) return }
                    else -> if (!rules.act(p, npc, n.act, this)) return
                }
            }
        }
    }

    /** Back to the menu this branch came from ("previous"), or the first menu of the conversation ("initial"). */
    private fun back(first: Boolean): Boolean {
        var idx = -1
        for (i in frames.indices.reversed()) if (frames[i].menu != null) { idx = i; if (!first) break }
        if (idx < 0) return false
        val sel = frames[idx].menu!!
        while (frames.size > idx) frames.removeAt(frames.size - 1)
        showing = sel
        options(*sel.opts.map { rules.fill(player!!, it.text) }.toTypedArray(), title = sel.title)
        return true
    }

    /** The tax collector's count: the rest of the conversation goes on once the amount is typed. */
    private fun ask(p: Player) {
        val rest = frames.reversed().map { it.nodes.drop(it.i) }
        val who = npc
        frames.clear()
        finished = true
        end()
        sendInputDialogue(p, true, "Enter amount:") { value ->
            rules.amount = (value as? Int) ?: value.toString().toIntOrNull() ?: 0
            if (who != null) openDialogue(p, IslesTalk(rest, rules), who) else openDialogue(p, IslesTalk(rest, rules))
        }
    }

    /** Shows a menu that is not part of this conversation's own sections (the transcript's "above"). */
    fun show(sel: Sel) {
        showing = sel
        options(*sel.opts.map { rules.fill(player!!, it.text) }.toTypedArray(), title = sel.title)
    }

    private fun finish() {
        if (finished) return
        finished = true
        frames.clear()
        end()
        rules.done(player!!, this)
    }

    private fun say(p: Player, who: String, text: String) {
        val lines = splitLines(text).toList().chunked(4).map { it.toTypedArray() }
        val id = if (who == "Player") -1 else rules.speakerId(npc, who)
        for (page in lines) pages.addLast(Pair(if (who == "Player") "Player" else id.toString(), page))
    }

    private fun showPage(p: Player, page: Pair<String, Array<String>>) {
        val expr = expression(page.second.joinToString(" "))
        if (page.first == "Player") { player(expr, *page.second); return }
        val id = page.first.toInt()
        if (npc != null && npc!!.id == id) npc(expr, *page.second) else npc(id, expr, *page.second)
    }

    private fun sendDialogueLinesBox(p: Player, text: String) {
        val lines = splitLines(text)
        interpreter!!.sendDialogue(*lines)
    }

    /** The transcript does not give chat heads; read them off the line itself. */
    private fun expression(text: String): FacialExpression = when {
        text.contains("HA HA") || text.startsWith("Ha!") || text.contains("Haha") -> FacialExpression.LAUGH
        text.contains("!!!") || text.startsWith("MEE") || text.contains("Outrageous") || text.contains("Bah!") || text.contains("Guards!") -> FacialExpression.ANGRY
        text.contains("*sigh*") || text.contains("Groan") || text.contains("depressing") -> FacialExpression.SAD
        text.endsWith("?") -> FacialExpression.ASKING
        text.startsWith("Hmm") || text.startsWith("Err") || text.endsWith("...") -> FacialExpression.THINKING
        text.endsWith("!") -> FacialExpression.HAPPY
        else -> FacialExpression.NEUTRAL
    }
}

/**
 * What the transcript's conditions, actions and speakers mean on this world. [IslesDialogues] gives the quest-specific
 * conditions and hooks; here are the ones that only read the player.
 */
open class IslesRules {
    var talk: IslesTalk? = null

    private val SPEAKERS: Map<String, Int> = mapOf(
        "Mord Gunnars" to NPCs.MORD_GUNNARS_5481, "Mord" to NPCs.MORD_GUNNARS_5481,
        "Maria Gunnars" to NPCs.MARIA_GUNNARS_5508, "Maria" to NPCs.MARIA_GUNNARS_5508, "Maira Gunnars" to NPCs.MARIA_GUNNARS_5508,
        "King Sorvott IV" to NPCs.KING_GJUKI_SORVOTT_IV_5478, "Hrafn" to NPCs.HRH_HRAFN_5479,
        "Thorkel Silkbeard" to NPCs.THORKEL_SILKBEARD_5480, "Guard" to NPCs.GUARD_5491,
        "Keepa Kettilon" to NPCs.KEEPA_KETTILON_5487, "Vanligga Gastfrihet" to NPCs.VANLIGGA_GASTFRIHET_5495,
        "Brendt" to NPCs.BRENDT_5501, "Grundt" to NPCs.GRUNDT_5502, "Flosi Dalksson" to NPCs.FLOSI_DALKSSON_5484,
        "Skuli Myrka" to NPCs.SKULI_MYRKA_5486, "Raum Urda-Stein" to NPCs.RAUM_URDA_STEIN_5485, "Hring Hring" to NPCs.HRING_HRING_5483,
        "Eric" to NPCs.ERIC_5499, "Magnus Gram" to NPCs.MAGNUS_GRAM_5488,
        "Mawnis Burowgar" to NPCs.MAWNIS_BUROWGAR_5504, "Fridleif Shieldson" to NPCs.FRIDLEIF_SHIELDSON_5505, "Fridleif" to NPCs.FRIDLEIF_SHIELDSON_5505,
        "Thakkrad Sigmundson" to NPCs.THAKKRAD_SIGMUNDSON_5506, "Kjedelig Uppsen" to NPCs.KJEDELIG_UPPSEN_5518,
        "Trogen Konungarde" to NPCs.TROGEN_KONUNGARDE_5519, "Slug Hemligssen" to NPCs.SLUG_HEMLIGSSEN_5520,
        "Honour guard" to NPCs.HONOUR_GUARD_5514, "Honourguard" to NPCs.HONOUR_GUARD_5514,
        "Bork Sigmundson" to NPCs.BORK_SIGMUNDSON_5477, "Ice Troll King" to NPCs.ICE_TROLL_KING_5472,
    )

    /** Who says a line: the NPC being talked to when the transcript names it (or names it among "A/B/C"), else by name. */
    fun speakerId(npc: NPC?, speaker: String): Int {
        val who = fillSpeaker(npc, speaker)
        val names = who.split("/").map { it.trim() }
        if (npc != null && (who == "[Merchant]" || names.any { it.equals(npc.name, true) || SPEAKERS[it] == npc.id })) return npc.id
        // "Fridleif Shieldson/Thakkrad Sigmundson" heard while talking to a third person: the first one named
        return SPEAKERS[names[0]] ?: npc?.id ?: NPCs.KING_GJUKI_SORVOTT_IV_5478
    }

    /** The NPC standing nearest the player who speaks [who]'s overhead line. */
    fun speaker(player: Player, npc: NPC?, who: String): NPC? {
        val id = speakerId(npc, who)
        if (npc != null && npc.id == id) return npc
        return findLocalNPC(player, id) ?: Repository.findNPC(id)
    }

    /** The transcript's bracketed variables: the Fremennik name, the player's sex, the ore the King asked for. */
    fun fill(player: Player, text: String): String {
        val male = player.appearance.gender == Gender.MALE
        val kind = FremennikIsles.oreKind(player)
        return Regex("\\[([^\\]]+)]").replace(text) { m ->
            val inner = m.groupValues[1]
            when {
                inner.equals("Fremennik name", true) || inner.equals("Fremmenik name", true) -> FremennikIsles.fremennikName(player)
                inner == "player name" -> player.username
                inner == "amount" -> FremennikIsles.oreReward(kind).toString()
                inner == "number" -> "some"
                // the transcript lists the counts low to high but the ores the other way: eight tin, seven coal, six mithril
                inner == "six/seven/eight" -> arrayOf("eight", "seven", "six")[kind]
                inner.contains("/") -> {
                    val parts = inner.split("/")
                    if (parts.size == 3) parts[kind] else if (male) parts[0] else parts[1]
                }
                else -> m.value
            }
        }
    }

    open fun cond(player: Player, npc: NPC?, cond: String): Boolean = when (cond) {
        "With free inventory space:", "With open inventory space:" -> freeSlots(player) > 0
        "Without free inventory space:", "With a full inventory:" -> freeSlots(player) == 0
        "With the full jester outfit equipped:" -> FremennikIsles.wearingJester(player)
        "Without the full jester outfit equipped:" -> !FremennikIsles.wearingJester(player)
        "If all of the correct options were picked:", "If all the correct options were picked:" -> !getAttribute(player, FremennikIsles.ATTR_WRONG, false)
        "If any of the incorrect options were picked:" -> getAttribute(player, FremennikIsles.ATTR_WRONG, false)
        "With at least 5000 coins in your inventory:" -> inInventory(player, org.rs09.consts.Items.COINS_995, 5000)
        "Without 5000 coins in your inventory:" -> !inInventory(player, org.rs09.consts.Items.COINS_995, 5000)
        else -> false
    }

    /** A typed amount, for the conditions that compare one. */
    open var amount: Int? = null

    /** A name the transcript gives that, here, is whoever is being talked to. */
    open fun fillSpeaker(npc: NPC?, who: String): String = who

    /** A line is about to be said. */
    open fun said(player: Player, npc: NPC?, who: String, text: String) {}

    /** A box is about to show: the narration of something happening ("X hands you ..."). */
    open fun box(player: Player, npc: NPC?, text: String) {}

    /** A game message is due: returns false when it is not to be sent (or something else was done in its place). */
    open fun message(player: Player, npc: NPC?, text: String): Boolean = true

    /** An option was picked. */
    open fun chose(player: Player, npc: NPC?, text: String) {}

    /** An action: returns true when the conversation goes on with the next node. */
    open fun act(player: Player, npc: NPC?, act: String, talk: IslesTalk): Boolean = true

    /** The conversation is over. */
    open fun done(player: Player, talk: IslesTalk) {}
}

/**
 * Lines of [IslesScript] said outside a conversation, as the transcript has them: a game message, a box, or a line
 * overhead. [i] counts the section's lines, or those of its branch headed [cond].
 */
object IslesLines {
    private fun node(section: List<N>, i: Int, cond: String?): N {
        val nodes = if (cond == null) section else section.filterIsInstance<C>().first { it.cond == cond }.body
        return nodes[i]
    }

    /** The line's words, its bracketed variables filled in for [player]. */
    @JvmStatic @JvmOverloads fun text(player: Player, section: List<N>, i: Int = 0, cond: String? = null): String =
        IslesRules().fill(player, when (val n = node(section, i, cond)) {
            is M -> n.text; is B -> n.text; is O -> n.text; is S -> n.text
            else -> throw IllegalArgumentException("not a line: $n")
        })

    /** Says the line: a message, a box, or overhead (by the player, or by [by] or the nearest of who the transcript names). */
    @JvmStatic @JvmOverloads fun say(player: Player, section: List<N>, i: Int = 0, cond: String? = null, by: core.game.node.entity.Entity? = null) {
        val text = text(player, section, i, cond)
        when (val n = node(section, i, cond)) {
            is B -> sendDialogueLines(player, *splitLines(text))
            is O -> (by ?: if (n.who == "Player") player else IslesRules().speaker(player, null, n.who))?.let { sendChat(it, text) }
            else -> sendMessage(player, text)
        }
    }

    /** A section that is only the transcript's "the same as above": the earlier one it points back to. */
    @JvmStatic fun above(section: List<N>, earlier: List<N>): List<N> =
        if (section.size == 1 && (section[0] as? A)?.act == "above") earlier else section
}
