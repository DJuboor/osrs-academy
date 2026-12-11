package content.quest.curseofarrav

import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import core.ServerConstants
import core.api.setAttribute
import core.game.node.entity.player.Player
import java.io.File

/**
 * The readable items of The Curse of Arrav and The Temple at Senntisten (the four tablets, Zemouregal's notes, the
 * battered letter, the ancient hymnal): their text is the RuneScape Wiki's transcripts, kept in
 * `data/academy/transcripts/mahjarrat_books.wikitext` one `==Title==` section each, laid out here on the 11-line book.
 */
object MahjarratBooks {
    private const val WIDTH = 30
    private val LEFT = 55..65
    private val RIGHT = 66..76

    val TEXT: Map<String, List<String>> by lazy {
        val configs = File(ServerConstants.CONFIG_PATH ?: "data/configs/")
        val file = File(configs.absoluteFile.parentFile ?: File("data"), "academy/transcripts/mahjarrat_books.wikitext")
        val out = LinkedHashMap<String, MutableList<String>>()
        var current: MutableList<String>? = null
        for (raw in file.readLines()) {
            val line = raw.trim()
            if (line.startsWith("<!--") || line.isEmpty()) continue
            val h = Regex("^==(.*)==$").find(line)
            if (h != null) { current = out.getOrPut(h.groupValues[1].trim()) { mutableListOf() }; continue }
            current?.add(line)
        }
        out
    }

    /** A paragraph broken into lines of at most [WIDTH] characters (a colour tag counts for nothing). */
    fun wrap(paragraph: String): List<String> {
        val colour = Regex("^<col=[0-9a-fA-F]+>").find(paragraph)?.value ?: ""
        val words = paragraph.removePrefix(colour).split(' ').filter { it.isNotEmpty() }
        val lines = mutableListOf<String>()
        var cur = StringBuilder()
        for (w in words) {
            if (cur.isNotEmpty() && cur.length + 1 + w.length > WIDTH) { lines.add(cur.toString()); cur = StringBuilder() }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(w)
        }
        if (cur.isNotEmpty()) lines.add(cur.toString())
        return lines.map { colour + it }
    }

    /** The book's pages: paragraphs wrapped, a blank line between them, two pages a spread. */
    fun pages(title: String): Array<PageSet> {
        val lines = TEXT[title].orEmpty().flatMapIndexed { i, p -> (if (i > 0) listOf("") else emptyList()) + wrap(p) }
        val per = LEFT.count()
        val chunks = lines.chunked(per)
        return chunks.chunked(2).map { spread ->
            val left = Page(*spread[0].mapIndexed { i, s -> BookLine(s, LEFT.first + i) }.toTypedArray())
            val right = Page(*spread.getOrElse(1) { emptyList() }.mapIndexed { i, s -> BookLine(s, RIGHT.first + i) }.toTypedArray())
            PageSet(left, right)
        }.toTypedArray()
    }

    fun read(player: Player, title: String) {
        val contents = pages(title)
        val show = { p: Player, _: Int, _: Int -> BookInterface.pageSetup(p, BookInterface.FANCY_BOOK_3_49, title, contents); true }
        setAttribute(player, BookInterface.CALLBACK_ATTRIBUTE, show)
        setAttribute(player, BookInterface.CURRENT_PAGE_ATTRIBUTE, 0)
        show(player, 0, 0)
    }
}
