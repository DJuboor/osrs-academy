package content.quest.darknessofhallowvale

import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import core.game.node.entity.player.Player

/**
 * Mauritys Guile's message from behind the fireplace tile, as the OSRS wiki's item transcript has it
 * (archive/online/osrs/transcripts-items/Transcript_Message_(fireplace).wikitext), laid out in the two-page book.
 */
object HallowvaleBooks {
    private const val WIDTH = 27
    private val LEFT = 55..66
    private val RIGHT = 67..76

    private val FIREPLACE_TEXT = listOf(
        "To the hopeful reader:",
        "I am compelled to commit my experience to paper, perhaps to ease my conscience at the crimes I have committed against my fellow man. Perhaps I also hope that in some way these details may help in the struggle against the vyres.",
        "My unbearable duty, upon the value of my family's lives, was to assist in an underground laboratory. Each day I aided the stinking vyres with their diabolical experiments. They claim that the research will aid us, but I am aware of the true and darker purpose.",
        "Against our will, we tinkered and toiled with compounds. We experimented, researched and recorded. But to what aim? It became clear to me that it was not to our aid, but to our efficiency in producing more blood! The tithes do not come fast enough for them and they're always hungry for more. Ever more mouths to feed as countless more vyres are created means the need for more human blood is never-ending.",
        "As the farmer feeds livestock to fatten our food so too the vyres seek to fatten our blood. However, this was not to be the end of the laboratory and its purpose. There was a second part for the place to play and whatever it was, it did not go well. Just today, the whole laboratory was closed down. All outward manner of its appearance has been disguised to hide its former purpose, and all my fellows associated with it have now disappeared.",
        "With such haste and secrecy did this come about that I dare to think some rare and dangerous thing has been discovered there. Something that may put fear into the hearts of the vyres, if indeed a heart should beat for them at all.",
        "I know they search for me, so I have hidden away. They will not rest until I am caught though. What they don't know is that I have the means to access that place again, hidden in depictions of statuesque evil. If I get chance I shall return, and learn what I can to pass on to my brothers in arms.",
        "However, if my eyes are not the last to read this message, then I beg you, dear reader, to do what you can to discover the secrets of that laboratory. If you can, use them to incite the destruction of the vyres.",
        "The laboratory lies in the northeast of Meiyerditch. You'll find it south of the mines, north of Trakerel's Fish Shop and east of the Skull in a Chest Inn. Myreque prevail!",
        "-Mauritys Guile",
    )

    /** Word-wraps the paragraphs (a blank line between them) into book lines. */
    fun wrap(paragraphs: List<String>, width: Int = WIDTH): List<String> {
        val out = ArrayList<String>()
        for ((i, p) in paragraphs.withIndex()) {
            if (i > 0) out.add("")
            var line = StringBuilder()
            for (word in p.split(' ')) {
                if (line.isNotEmpty() && line.length + 1 + word.length > width) { out.add(line.toString()); line = StringBuilder() }
                if (line.isNotEmpty()) line.append(' ')
                line.append(word)
            }
            if (line.isNotEmpty()) out.add(line.toString())
        }
        return out
    }

    private fun pages(lines: List<String>): Array<PageSet> {
        val per = LEFT.count() + RIGHT.count()
        return lines.chunked(per).map { chunk ->
            val left = chunk.take(LEFT.count()).mapIndexed { i, s -> BookLine(s, LEFT.first + i) }
            val right = chunk.drop(LEFT.count()).mapIndexed { i, s -> BookLine(s, RIGHT.first + i) }
            PageSet(Page(*left.toTypedArray()), Page(*right.toTypedArray()))
        }.toTypedArray()
    }

    val FIREPLACE_MESSAGE: Array<PageSet> by lazy { pages(wrap(FIREPLACE_TEXT)) }

    fun readFireplaceMessage(player: Player) {
        BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49) { p, _, _ ->
            BookInterface.pageSetup(p, BookInterface.FANCY_BOOK_3_49, "Message", FIREPLACE_MESSAGE)
            true
        }
    }
}
