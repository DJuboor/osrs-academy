package content.quest.swansong

import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import core.game.node.entity.player.Player

/** Herman's book (7951), found on Herman's desk: a short life of Dionysius, the Wise Old Man. Text from the OSRS wiki
 *  transcript (archive/online/osrs/items/Transcript_Hermans_book.wikitext), word for word; ten pages, as the item's
 *  own interface shows. */
object HermansBook {
    private const val TITLE = "Dionysius"
    val PARAGRAPHS = listOf(
        "This world of Gielinor has always had its share of heroes throughout its history. Tales of the daring exploits of legendary figures such as Arrav, Camorra, Robert and Wally have held children spellbound for generations. But even in these modern times, the world still needs heroes. One such figure, standing protectively between civilisation and the forces of chaos, is that of Dionysius. The young Dionysius was educated in Varrock, where records tell us that he regularly attended the local Saradominist chapel. Local tradition has it that Dionysius led a band of young men to graffiti the Zamorakian temple in the south of the city, although doubtless such things have happened often in the busy city that is Varrock. It was expected that Dionysius would become a priest, but he seems to have had other plans..",
        "At the age of 15, the age at which children of that era completed their education, Dionysius is reported to have turned down a prestigious invitation to study on the holy island of Entrana. Instead he declared a wish to travel the world before settling to a permanent career.",
        "The path trodden by the young Dionysius is a winding one. The older dwarves living near Keldagrim remember a youth of that name travelling through their mines at that time. They claim that he gave them great assistance in defending the mines from a rogue tribe of trolls, eventually driving the trolls out of those mines completely.",
        "It is believed that the young Dionysius travelled amongst the mountain tribes after he left the dwarves. One tribe, now disbanded, used to tell of a strange mystical warrior named 'Deesus' - surely a corruption of 'Dionysius' - who helped defend their camp from the monsters that roam the northern lands. 'Deesus' was said to be an invincible warrior who wielded a powerful staff.",
        "Dionysius subsequently travelled across the seas to the tropical island of Karamja, where some of the oldest natives tell of how he brought with him strange herbs that increased their powers in combat. He is also remembered for venturing into the deep caves underneath that island, where very few dare to tread. One Karamjan family claims that a pale-skinned 'shaman' visited their village a few generations ago and told them to build a hut over the entrance to the caves and demand money from anyone wishing to enter; this 'shaman' may have been Dionysius.",
        "Even in the depths of the Kharidian desert, some still remember a stranger who lived with the tent-dwelling Bedabin tribe for a while, studying the great mysterious pyramid of the desert. No-one could make him speak of what he discovered about the pyramid or the desert bandits who live near it.",
        "By now an adult, Dionysius returned to the civilised lands and finally travelled to Entrana. Always a tough youth, he had now learnt great magical powers, and many on Entrana recall that they were in awe of his abilities, venturing fearlessly into the cave under that",
        "The rest of the pages seem to be missing.",
    )

    /** The 11-line book: 26 characters a line, left page lines 55 to 65, right 66 to 76; a paragraph starts a new line. */
    val PAGES: Array<PageSet> by lazy {
        val lines = ArrayList<String>()
        for (para in PARAGRAPHS) {
            var current = ""
            for (word in para.split(" ")) {
                if (current.isNotEmpty() && current.length + 1 + word.length > 26) { lines.add(current); current = word }
                else current = if (current.isEmpty()) word else "$current $word"
            }
            if (current.isNotEmpty()) lines.add(current)
            lines.add("")
        }
        lines.chunked(22).map { set ->
            val left = Page(*set.take(11).mapIndexed { i, l -> BookLine(l, 55 + i) }.toTypedArray())
            val right = Page(*set.drop(11).mapIndexed { i, l -> BookLine(l, 66 + i) }.toTypedArray())
            PageSet(left, right)
        }.toTypedArray()
    }

    fun read(player: Player) {
        BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49) { reader, _, _ ->
            BookInterface.pageSetup(reader, BookInterface.FANCY_BOOK_3_49, TITLE, PAGES)
            true
        }
    }
}
