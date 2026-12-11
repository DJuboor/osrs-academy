package content.activity.courtcases

import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import core.ServerConstants
import core.api.*
import core.game.node.entity.player.Player
import java.io.File

/**
 * A case's papers, word for word from the RuneScape Wiki (`court_cases/documents.wikitext`, one section a paper:
 * "<case>/Court summons", "<case>/Case report 2"): read in a book, a fingerprint report on the fingerprint match. The
 * filing cabinet hands out the reports a case has, and a viewing orb and magnifying glass for a crime scene.
 */
object CourtDocuments {
    val papers: Map<String, String> by lazy {
        val f = File(File(ServerConstants.CONFIG_PATH ?: "data/configs/").absoluteFile.parentFile ?: File("data"), "academy/transcripts/court_cases/documents.wikitext")
        if (!f.exists()) return@lazy emptyMap()
        val out = LinkedHashMap<String, String>()
        var key: String? = null
        val body = StringBuilder()
        fun flush() { key?.let { out[it] = body.toString() }; body.setLength(0) }
        for (line in f.readLines()) {
            val h = Regex("^==([^=].*?)==\\s*$").find(line)
            if (h != null) { flush(); key = h.groupValues[1].trim(); continue }
            body.append(line).append('\n')
        }
        flush()
        out
    }

    private val PAPER = mapOf(CourtCases.SUMMONS to "Court summons", CourtCases.REPORT_1 to "Case report 1",
        CourtCases.REPORT_2 to "Case report 2", CourtCases.REPORT_3 to "Case report 3")

    fun has(case: CourtCase, item: Int) = papers.containsKey("${case.title}/${PAPER[item]}")

    /** The filing cabinet's papers for the active case, those not already carried. */
    fun give(player: Player) {
        val case = CourtCases.active(player) ?: return
        val ids = listOf(CourtCases.REPORT_1, CourtCases.REPORT_2, CourtCases.REPORT_3).filter { has(case, it) } +
            (if (case.orb) listOf(CourtCases.ORB, CourtCases.GLASS) else emptyList())
        for (id in ids) if (!inInventory(player, id) && !inBank(player, id)) addItemOrDrop(player, id)
    }

    /** A paper as plain lines: the wiki's markup gone, a picture's caption kept. */
    fun text(raw: String): List<String> = raw
        .replace(Regex("\\[\\[File:[^]]*\\|([^|\\]]*)]]"), "")
        .replace(Regex("\\{\\{RSFont\\|(?:[^|}]*=[^|}]*\\|)*([^}]*)}}"), "$1")
        .replace(Regex("\\[\\[(?:[^|\\]]*\\|)?([^\\]]*)]]"), "$1")
        .replace(Regex("<br\\s*/?>"), "\n").replace("'''", "").replace("''", "")
        .lines().map { it.trim() }.dropWhile { it.isEmpty() }.dropLastWhile { it.isEmpty() }

    fun read(player: Player, item: Int) {
        val case = (if (item == CourtCases.SUMMONS) CourtCases.summoned(player) else CourtCases.current(player))
        if (case == null) {
            if (item == CourtCases.SUMMONS) sendMessage(player, "The summons is blank: you have no case to work on.")
            else {
                for (id in CourtCases.DOCUMENTS) while (removeItem(player, id)) Unit
                CourtTalk.section(null, CourtTalk.NO_CASE_REPORT)?.let { CourtTalk.play(player, it, CourtCases.CLERK) }
            }
            return
        }
        if (item == CourtCases.REPORT_1 && case.prints != null) return CourtInterfaces.fingerprints(player, null) {
            sendMessage(player, if (getAttribute(player, CourtCases.MATCHED, 0) == 1) "You have discovered a matching fingerprint." else "You fail to identify a matching fingerprint.")
        }
        val raw = papers["${case.title}/${PAPER[item]}"] ?: return sendMessage(player, "There is nothing written on it.")
        book(player, PAPER.getValue(item), text(raw))
        val days = CourtCases.daysLeft(player)
        if (item == CourtCases.SUMMONS && days > 0) sendMessage(player, "The court can hear this case in $days day${if (days == 1) "" else "s"}.")
    }

    /** [lines] in the fancy book, wrapped to its width, fifteen to a page. */
    fun book(player: Player, title: String, lines: List<String>) {
        val wrapped = lines.flatMap { if (it.isEmpty()) listOf("") else wrap(it, 34) }
        val ids = BookInterface.FANCY_BOOK_26_LINE_IDS
        val pages = wrapped.chunked(15).map { chunk -> chunk.mapIndexed { i, s -> s to i } }
        val sets = pages.chunked(2).map { pair ->
            PageSet(*pair.mapIndexed { side, page -> Page(*page.map { (s, i) -> BookLine(s, ids[3 + side * 15 + i]) }.toTypedArray()) }.toTypedArray())
        }.toTypedArray()
        BookInterface.openBook(player, BookInterface.FANCY_BOOK_26) { p, _, _ ->
            BookInterface.pageSetup(p, BookInterface.FANCY_BOOK_26, title, sets)
            true
        }
    }

    private fun wrap(text: String, width: Int): List<String> {
        val out = ArrayList<String>()
        var line = StringBuilder()
        for (word in text.split(' ').filter { it.isNotEmpty() }) {
            if (line.isNotEmpty() && line.length + 1 + word.length > width) { out.add(line.toString()); line = StringBuilder() }
            if (line.isNotEmpty()) line.append(' ')
            line.append(word)
        }
        if (line.isNotEmpty()) out.add(line.toString())
        return out
    }

    /** The clerk's record of cases: each case, done or not. */
    fun history(player: Player) {
        sendMessage(player, "Cases completed: ${CourtCases.doneCount(player)} of ${CourtCases.CASES.size}.")
        for (c in CourtCases.CASES) sendMessage(player, (if (CourtCases.done(player, c)) "<col=00aa00>" else "<col=aa0000>") + c.title)
    }
}
