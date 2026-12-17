package content.quest.whileguthixsleeps

import core.ServerConstants
import core.api.openDialogue
import core.api.sendDialogue
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import java.io.File

/**
 * One item of the quest's transcript. [kind]: L a line ([a] the speaker, [b] the words), B a message box, S an option
 * menu ([b] its title), O an option ([a] its condition, [b] its label), A an action ("end", "previous", or a note),
 * C a condition, Q a stage direction, M a part the transcript lacks.
 */
class WgsItem(val depth: Int, val kind: Char, val a: String, val b: String, val anchor: String = "")

/**
 * The quest's dialogue, word for word, read from the wiki transcripts in `data/academy/transcripts/`: the OSRS transcript
 * (complete; keyed by its headings, "The Crux Eqal/Talking to Ivy Sophista") and the 2008 RuneScape one under the
 * prefix "RS:" for what the OSRS rework changed (Radimus Erkle's start, the chasm's keys and doors, the dolmens, the
 * Stone of Jas and the 2009 rewards). A bold line in the RuneScape transcript ("'''Searching the bed chest") opens a
 * section under its heading; a bare line there is a message box. Built on King's Ransom's Transcript, with deeper
 * headings and two files.
 */
object WgsTranscript {
    val sections: Map<String, List<WgsItem>> by lazy {
        val out = LinkedHashMap<String, MutableList<WgsItem>>()
        load("while_guthix_sleeps.wikitext", "", out)
        load("while_guthix_sleeps_rs.wikitext", "RS:", out)
        out
    }

    /** Another quest's transcripts in the same form, each under its prefix (The Curse of Arrav, The Temple at Senntisten). */
    fun read(vararg files: Pair<String, String>): Map<String, List<WgsItem>> {
        val out = LinkedHashMap<String, MutableList<WgsItem>>()
        for ((name, prefix) in files) load(name, prefix, out)
        return out
    }

    private fun file(name: String): File {
        val configs = File(ServerConstants.CONFIG_PATH ?: "data/configs/")
        return File(configs.absoluteFile.parentFile ?: File("data"), "academy/transcripts/$name")
    }

    private fun clean(text: String) = text
        .replace(Regex("\\{\\{sic}}"), "")
        .replace(Regex("\\{\\{(?:RSFont|Colour|Color)\\|([^}]*)}}")) { m -> m.groupValues[1].split("|").last { !it.contains(Regex("^[a-z]+=")) }.replace(Regex("^\\d+="), "") }
        .replace(Regex("\\[\\[(?:[^|\\]]*\\|)?([^\\]]*)]]"), "$1")
        .replace("<br>", " ").replace("''", "").replace(Regex("\\s+"), " ").trim()

    private fun load(name: String, prefix: String, out: LinkedHashMap<String, MutableList<WgsItem>>) {
        val f = file(name)
        if (!f.exists()) return
        val path = arrayOf("", "", "", "", "")
        var current: MutableList<WgsItem>? = null
        val line = Regex("^'''(.+?):'''\\s*(.*)$")
        // a speaker in bold without the colon ("'''Judge''' Very well.") speaks too
        val bare = Regex("^'''([^':]+)'''\\s+(\\S.*)$")
        val heading = Regex("^(={2,5})\\s*(.+?)\\s*=+\\s*$")
        fun open(): MutableList<WgsItem> = out.getOrPut(prefix + path.filter { it.isNotEmpty() }.joinToString("/")) { ArrayList() }
        val anchorTag = Regex("\\{\\{[Aa]nchor\\|([^}]*)}}")
        for (raw in f.readLines()) {
            // an {{Anchor}} names the item it sits on, for an action's jump ("{{Tact|other|tunnel-options}}")
            val anchor = anchorTag.find(raw)?.groupValues?.get(1)?.trim() ?: ""
            val text = raw.replace(anchorTag, "").trim()
            val h = heading.find(text)
            if (h != null) {
                val level = h.groupValues[1].length - 2
                path[level] = clean(h.groupValues[2].replace(Regex("\\{\\{Anchor[^}]*}}"), ""))
                for (i in level + 1..4) path[i] = ""
                current = open()
                continue
            }
            if (text.startsWith("'''") && !text.startsWith("''''")) {
                // a bold line in the RuneScape transcript names the case that follows: a section one level down
                val deepest = path.indexOfLast { it.isNotEmpty() }
                val level = if (deepest < 4) deepest + 1 else 4
                path[level] = clean(text.removePrefix("'''").removeSuffix("'''"))
                current = open()
                path[level] = ""
                continue
            }
            if (!text.startsWith("*") || current == null) continue
            val depth = text.takeWhile { it == '*' }.length
            val body = text.drop(depth).trim()
            val spoken = line.find(body) ?: bare.find(body)
            if (spoken != null) {
                current.add(WgsItem(depth, 'L', clean(spoken.groupValues[1]), clean(spoken.groupValues[2]), anchor))
            } else if (body.startsWith("{{") && !body.startsWith("{{RSFont") && !body.startsWith("{{Colour")) {
                val parts = body.removePrefix("{{").substringBeforeLast("}}").split("|")
                val last = clean(parts.last().replace(Regex("^(pic\\d?|receives|removes)=.*"), ""))
                val jump = parts.size >= 3 && parts[1].trim().lowercase() in JUMPS
                if (jump && parts[0].lowercase() == "tact") current.add(WgsItem(depth, 'A', parts[2].trim(), parts[1].trim().lowercase()))
                else current.add(when (parts[0].lowercase()) {
                    "tselect" -> WgsItem(depth, 'S', "", last, anchor)
                    "topt" -> WgsItem(depth, 'O', parts.firstOrNull { it.startsWith("cond=") }?.substring(5) ?: "", last, anchor)
                    "tbox" -> WgsItem(depth, 'B', "", clean(parts.filterNot { it.contains("=") }.drop(1).joinToString("|")))
                    "tact" -> WgsItem(depth, 'A', "", last)
                    "tcond" -> WgsItem(depth, 'C', "", last, anchor)
                    "qact" -> WgsItem(depth, 'Q', "", last)
                    else -> WgsItem(depth, 'M', "", "")
                })
            } else if (body.startsWith("''Note:")) {
                current.add(WgsItem(depth, 'M', "", "")) // the wiki editors' note to the reader, never said in the game
            } else if (body.isNotEmpty()) {
                current.add(WgsItem(depth, 'B', "", clean(body), anchor))
            }
        }
    }

    /** An action naming an anchor ("{{Tact|above|tunnels-ritual}}") jumps to it when its section has it. */
    private val JUMPS = setOf("above", "above2", "other", "continue", "continuea", "below")

    /** The first message box of a section: the one-line responses of doors, chests and statues. */
    fun box(key: String): String = sections[key]?.firstOrNull { it.kind == 'B' && it.b.isNotEmpty() }?.b ?: ""

    /** Every message box of a section, in order. */
    fun boxes(key: String): List<String> = sections[key]?.filter { it.kind == 'B' && it.b.isNotEmpty() }?.map { it.b } ?: emptyList()

    private val NAMED = Regex("""\[[Pp]layer name]|\bPlayer(?=[,;!?.])""")
    private val EITHER = Regex("""\[([A-Za-z']+)/([A-Za-z']+)]""")

    /** The transcript's "Player," and "[he/she]" as this player's name and sex. */
    fun name(player: Player, text: String): String {
        val name = Regex.escapeReplacement(player.username.replaceFirstChar { it.uppercase() })
        return text.replace(NAMED, name).replace(EITHER) { it.groupValues[if (player.isMale) 1 else 2] }
    }

    fun expression(text: String): FacialExpression = when {
        text.split(" ").any { it.length >= 4 && it.any(Char::isLetter) && it == it.uppercase() } -> FacialExpression.ANGRY
        text.endsWith("?") -> FacialExpression.HALF_ASKING
        text.endsWith("!") -> FacialExpression.AMAZED
        else -> FacialExpression.NEUTRAL
    }
}

/** What the quest attaches to its transcript. */
interface WgsHooks {
    /** The NPC id whose head speaks for a transcript name. */
    fun speaker(name: String): Int
    fun visible(player: Player, key: String, label: String, cond: String): Boolean = true
    fun cond(player: Player, key: String, text: String): Boolean = false
    /** Every line, box, stage direction and note as it is reached. Set [WgsDialogue.after] to follow on. */
    fun event(dialogue: WgsDialogue, text: String) {}
    /** An option was picked: return what to do instead of its transcript body, or null to play the body. */
    fun chosen(player: Player, key: String, label: String): (() -> Unit)? = null
    fun ended(player: Player, key: String) {}
    /** Whether a spoken line is said: one of a set of alternatives the transcript lists under one condition. */
    fun shows(player: Player, key: String, text: String): Boolean = true
    /** The words as said: a book's placeholders filled ("[Prosecution/Defence]" in Court Cases). */
    fun text(player: Player, text: String): String = text
}

/**
 * Plays one section of the transcript: lines in order, option menus with the bodies under each option, "previous",
 * "other" and "initial" back to the menu, conditions asked of the hooks. [from] starts at the first item containing
 * that text (an option's label starts in its body); [until] stops before the first item containing that text.
 */
class WgsDialogue(val key: String, val hooks: WgsHooks, val from: String? = null, val until: String? = null,
    book: Map<String, List<WgsItem>>? = null, val at: String? = null) : DialogueFile() {
    private val book = book ?: WgsTranscript.sections
    /** Jumps across sections only in the other quests' books: While Guthix Sleeps' transcript was written to stay within its own. */
    private val across = book != null
    private val items = this.book[key] ?: emptyList()
    private var pc = 0
    private val menus = ArrayList<Int>()
    private var menu = -1
    private var shown: List<Int> = emptyList()
    private var started = false
    var after: (() -> Unit)? = null
    /** Set by [jump]: the dialogue ends at the action that called it and [after] plays on. */
    private var stop = false
    /** Which conditions held, by item, for an "Otherwise" closing a run of them (Court Cases). */
    private val held = HashMap<Int, Boolean>()
    val who: Player get() = player!!

    /** From a hook: end here and play [next] instead of the rest of this section. */
    fun jump(next: () -> Unit) { after = next; stop = true }

    /** Whether a condition before [at], in the run of conditions and their bodies at its depth that it closes, held. */
    private fun chainHeld(at: Int): Boolean {
        val d = items[at].depth
        var i = at - 1
        while (i >= 0 && items[i].depth >= d) {
            if (items[i].depth == d) { if (items[i].kind != 'C') break; if (held[i] == true) return true }
            i--
        }
        return false
    }

    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        if (!started) {
            started = true
            if (at != null) {
                val i = items.indexOfFirst { it.anchor == at }
                if (i >= 0) pc = if (items[i].kind == 'O') i + 1 else i
            }
            if (from != null) {
                val i = items.indexOfFirst { it.b.contains(from) }
                pc = if (i < 0) items.size else if (items[i].kind == 'O') i + 1 else i
            }
        } else if (shown.isNotEmpty()) {
            val picked = shown.getOrNull(buttonID - 1)
            shown = emptyList()
            if (picked == null) return finish(p)
            while (menus.isNotEmpty() && menus.last() != menu) menus.removeAt(menus.size - 1)
            val instead = hooks.chosen(p, key, items[picked].b)
            if (instead != null) { after = instead; return finish(p) }
            pc = picked + 1
        }
        run(p)
    }

    private fun finish(p: Player) {
        end()
        hooks.ended(p, key)
        after?.invoke()
    }

    /** The section holding an anchor, or the section a heading names. */
    private fun elsewhere(target: String): String? = if (!across) null else
        book.entries.firstOrNull { (k, v) -> k != key && v.any { it.anchor == target } }?.key
            ?: book.keys.firstOrNull { it != key && (it == target || it.endsWith("/$target") || it.substringAfter(":") == target) }

    private fun run(p: Player) {
        while (true) {
            if (pc >= items.size) return finish(p)
            val item = items[pc]
            if (until != null && item.b.contains(until)) return finish(p)
            when (item.kind) {
                'L' -> {
                    pc++
                    if (!hooks.shows(p, key, item.b)) continue
                    hooks.event(this, item.b)
                    val text = hooks.text(p, WgsTranscript.name(p, item.b))
                    if (item.a == "Player") playerl(WgsTranscript.expression(text), text)
                    else npcl(hooks.speaker(item.a), WgsTranscript.expression(text), text)
                    return
                }
                'B' -> { pc++; hooks.event(this, item.b); sendDialogue(p, WgsTranscript.name(p, item.b)); return }
                'Q' -> { pc++; hooks.event(this, item.b); if (stop) return finish(p) }
                'M' -> pc++
                'C' -> {
                    val deeper = pc + 1 < items.size && items[pc + 1].depth > item.depth
                    val at = pc
                    pc++
                    // "Otherwise" holds when no condition of the run it closes did (no other book has one)
                    val ok = if (item.b.startsWith("Otherwise")) !chainHeld(at) else hooks.cond(p, key, item.b)
                    held[at] = ok
                    if (!ok) {
                        while (pc < items.size && (if (deeper) items[pc].depth > item.depth else items[pc].depth >= item.depth && items[pc].kind != 'O' && items[pc].kind != 'C')) pc++
                    }
                }
                'A' -> if (item.a.isNotEmpty() && items.any { it.anchor == item.a }) {
                    // a jump to an anchor: an option's anchor plays its body, any other item plays from itself
                    val to = items.indexOfFirst { it.anchor == item.a }
                    pc = if (items[to].kind == 'O') to + 1 else to
                } else if (item.a.isNotEmpty() && elsewhere(item.a) != null) {
                    // an anchor or a heading in another section of the same book: that section plays on from it
                    val there = elsewhere(item.a)!!
                    val npc = this.npc
                    after = { openDialogue(p, WgsDialogue(there, hooks, book = book, at = item.a), npc ?: p) }
                    return finish(p)
                } else when (item.b) {
                    "end" -> return finish(p)
                    "previous", "other", "above" -> pc = menus.lastOrNull() ?: return finish(p)
                    "previous2" -> pc = menus.getOrNull(menus.size - 2) ?: menus.firstOrNull() ?: return finish(p)
                    "initial" -> pc = menus.firstOrNull() ?: return finish(p)
                    else -> { pc++; hooks.event(this, item.b); if (stop) return finish(p) }
                }
                'O' -> return finish(p)
                'S' -> {
                    var j = pc + 1
                    while (j < items.size && items[j].kind == 'M') j++
                    if (j >= items.size || items[j].kind != 'O') { pc++; continue }
                    val optionDepth = items[j].depth
                    // the menu ends at the first item shallower than its options: a line at the menu's own depth starts
                    // what follows it, and the options of a later menu at that depth are not this one's
                    val floor = optionDepth
                    val options = ArrayList<Int>()
                    while (j < items.size && items[j].depth >= floor) {
                        if (items[j].kind == 'O' && items[j].depth == optionDepth && hooks.visible(p, key, items[j].b, items[j].a)) options.add(j)
                        j++
                    }
                    if (options.isEmpty()) return finish(p)
                    if (options.size == 1) {
                        // a menu of one is no menu (the options interface has no one-line form and nothing opened:
                        // Ivy Sophista with her two non-quest options hidden): its option is taken
                        val instead = hooks.chosen(p, key, items[options[0]].b)
                        if (instead != null) { after = instead; return finish(p) }
                        pc = options[0] + 1
                        continue
                    }
                    if (menus.lastOrNull() != pc) menus.add(pc)
                    menu = pc
                    shown = options.take(5)
                    options(*shown.map { items[it].b }.toTypedArray(), title = item.b.ifEmpty { "Select an Option" })
                    return
                }
                else -> pc++
            }
        }
    }
}
