package content.quest.curseofarrav

import content.interfaces.BookInterface
import content.interfaces.wrapWords
import content.interfaces.bookPages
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

    /** A paragraph broken into lines of at most 30 characters (a colour tag counts for nothing). */
    fun wrap(paragraph: String): List<String> {
        val colour = Regex("^<col=[0-9a-fA-F]+>").find(paragraph)?.value ?: ""
        return wrapWords(paragraph.removePrefix(colour).split(' ').filter { it.isNotEmpty() }.joinToString(" "), 30).map { colour + it }
    }

    /** The book's pages: paragraphs wrapped, a blank line between them, two pages a spread. */
    fun pages(title: String): Array<PageSet> =
        bookPages(TEXT[title].orEmpty().flatMapIndexed { i, p -> (if (i > 0) listOf("") else emptyList()) + wrap(p) })

    fun read(player: Player, title: String) {
        val contents = pages(title)
        val show = { p: Player, _: Int, _: Int -> BookInterface.pageSetup(p, BookInterface.FANCY_BOOK_3_49, title, contents); true }
        setAttribute(player, BookInterface.CALLBACK_ATTRIBUTE, show)
        setAttribute(player, BookInterface.CURRENT_PAGE_ATTRIBUTE, 0)
        show(player, 0, 0)
    }
}
