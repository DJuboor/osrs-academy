package content.quest.kingsransom

import core.ServerConstants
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
class TItem(val depth: Int, val kind: Char, val a: String, val b: String)

/**
 * The quest's dialogue, word for word: the OSRS wiki transcript (`data/academy/transcripts/kings_ransom.wikitext`) read
 * into sections keyed by its headings ("Strange things are afoot/Talking to Gossip"). Nothing is rewritten in code:
 * [TranscriptDialogue] plays a section and the quest's hooks attach what each line does.
 */
object Transcript {
    val sections: Map<String, List<TItem>> by lazy { load() }

    private fun file(): File {
        val configs = File(ServerConstants.CONFIG_PATH ?: "data/configs/")
        return File(configs.absoluteFile.parentFile ?: File("data"), "academy/transcripts/kings_ransom.wikitext")
    }

    private fun clean(text: String) = text.replace("{{sic}}", "").replace("''", "").trim()

    private fun load(): Map<String, List<TItem>> {
        val out = LinkedHashMap<String, MutableList<TItem>>()
        val path = arrayOf("", "", "")
        var current: MutableList<TItem>? = null
        val line = Regex("^'''(.+?):'''\\s*(.*)$")
        for (raw in file().readLines()) {
            val text = raw.trim()
            val heading = Regex("^(={2,4})\\s*(.+?)\\s*=+$").find(text)
            if (heading != null) {
                val level = heading.groupValues[1].length - 2
                path[level] = heading.groupValues[2]
                for (i in level + 1..2) path[i] = ""
                current = out.getOrPut(path.filter { it.isNotEmpty() }.joinToString("/")) { ArrayList() }
                continue
            }
            if (!text.startsWith("*") || current == null) continue
            val depth = text.takeWhile { it == '*' }.length
            val body = text.drop(depth).trim()
            val spoken = line.find(body)
            if (spoken != null) {
                current.add(TItem(depth, 'L', spoken.groupValues[1], clean(spoken.groupValues[2])))
            } else if (body.startsWith("{{")) {
                val parts = body.removePrefix("{{").substringBeforeLast("}}").split("|")
                val last = clean(parts.last())
                current.add(when (parts[0].lowercase()) {
                    "tselect" -> TItem(depth, 'S', "", last)
                    "topt" -> TItem(depth, 'O', parts.firstOrNull { it.startsWith("cond=") }?.substring(5) ?: "", last)
                    "tbox" -> TItem(depth, 'B', "", last)
                    "tact" -> TItem(depth, 'A', "", last)
                    "tcond" -> TItem(depth, 'C', "", last)
                    "qact" -> TItem(depth, 'Q', "", last)
                    else -> TItem(depth, 'M', "", "")
                })
            }
        }
        return out
    }

    /** The first message box of a section: the one-line responses of doors, tables and ladders. */
    fun box(key: String): String = sections[key]?.firstOrNull { it.kind == 'B' }?.b ?: ""

    fun name(player: Player, text: String) = text.replace("[player name]", player.username.replaceFirstChar { it.uppercase() })

    fun expression(text: String): FacialExpression = when {
        text.split(" ").any { it.length >= 4 && it.any(Char::isLetter) && it == it.uppercase() } -> FacialExpression.ANGRY
        text.endsWith("?") -> FacialExpression.HALF_ASKING
        else -> FacialExpression.NEUTRAL
    }
}

/** What a quest attaches to its transcript. */
interface TranscriptHooks {
    /** The NPC id whose head speaks for a transcript name. */
    fun speaker(name: String): Int
    fun visible(player: Player, key: String, label: String, cond: String): Boolean = true
    fun cond(player: Player, key: String, text: String): Boolean = false
    /** Every line, box, stage direction and note as it is reached. Set [TranscriptDialogue.after] to follow on. */
    fun event(dialogue: TranscriptDialogue, text: String) {}
    /** An option was picked: return what to do instead of its transcript body, or null to play the body. */
    fun chosen(player: Player, key: String, label: String): (() -> Unit)? = null
    fun ended(player: Player, key: String) {}
}

/**
 * Plays one section of the transcript: lines in order, option menus with the bodies under each option, "previous"
 * back to the menu, conditions asked of the hooks. [from] starts at the first item containing that text (an option's
 * label starts in its body); [until] stops before the first item containing that text.
 */
class TranscriptDialogue(val key: String, val hooks: TranscriptHooks, val from: String? = null, val until: String? = null) : DialogueFile() {
    private val items = Transcript.sections[key] ?: emptyList()
    private var pc = 0
    private val menus = ArrayList<Int>()
    private var menu = -1
    private var shown: List<Int> = emptyList()
    private var started = false
    var after: (() -> Unit)? = null
    val who: Player get() = player!!

    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        if (!started) {
            started = true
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

    private fun run(p: Player) {
        while (true) {
            if (pc >= items.size) return finish(p)
            val item = items[pc]
            if (until != null && item.b.contains(until)) return finish(p)
            when (item.kind) {
                'L' -> {
                    pc++
                    hooks.event(this, item.b)
                    val text = Transcript.name(p, item.b)
                    if (item.a == "Player") playerl(Transcript.expression(text), text)
                    else npcl(hooks.speaker(item.a), Transcript.expression(text), text)
                    return
                }
                'B' -> { pc++; hooks.event(this, item.b); sendDialogue(p, Transcript.name(p, item.b)); return }
                'Q' -> { pc++; hooks.event(this, item.b) }
                'M' -> pc++
                'C' -> {
                    val deeper = pc + 1 < items.size && items[pc + 1].depth > item.depth
                    pc++
                    if (!hooks.cond(p, key, item.b)) {
                        while (pc < items.size && (if (deeper) items[pc].depth > item.depth else items[pc].depth >= item.depth && items[pc].kind != 'O')) pc++
                    }
                }
                'A' -> when (item.b) {
                    "end" -> return finish(p)
                    "previous" -> pc = menus.lastOrNull() ?: return finish(p)
                    else -> { pc++; hooks.event(this, item.b) }
                }
                'O' -> return finish(p)
                'S' -> {
                    var j = pc + 1
                    while (j < items.size && items[j].kind == 'M') j++
                    if (j >= items.size || items[j].kind != 'O') { pc++; continue }
                    val optionDepth = items[j].depth
                    val floor = minOf(optionDepth, item.depth)
                    val options = ArrayList<Int>()
                    while (j < items.size && items[j].depth >= floor) {
                        if (items[j].kind == 'O' && items[j].depth == optionDepth && hooks.visible(p, key, items[j].b, items[j].a)) options.add(j)
                        j++
                    }
                    if (options.isEmpty()) return finish(p)
                    if (menus.lastOrNull() != pc) menus.add(pc)
                    menu = pc
                    shown = options.take(5)
                    options(*shown.map { items[it].b }.toTypedArray(), title = item.b)
                    return
                }
                else -> pc++
            }
        }
    }
}
