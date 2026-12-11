package content.quest.eyesofglouphrie

import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import org.rs09.consts.Items

/**
 * Oaknock's transcription of Crystal Singing for Beginners, found in his workshop's drawers: what tells a player the
 * singing bowl can sing a crystal seed into shape. The 2009 wiki has no copy of Oaknock's text, only that it is "quite
 * similar" to the elves' own Crystal Singing for Beginners (the Crystal of Seren); this is that text.
 */
class HandwrittenBook : InteractionListener {
    companion object {
        const val BOOK = Items.A_HANDWRITTEN_BOOK_9627
        const val TITLE = "Crystal Singing for Beginners"
        val TEXT = listOf(
            "Preface:",
            "This book is written to preserve the knowledge of crystal singing. It is by no means meant to cover the advanced concepts required to carry out a chant.",
            "Chapter 1:",
            "What is a Crystal seed?",
            "As you may know all crystal equipment is grown from a crystal seed. You may not know that all crystal seeds come from the same place; the ancestral home of Seren.",
            "Reading the Cerddi tells us that crystal seed is sentient, although no-one has ever been able to converse with any crystal consciousness other than that of Seren. One of the ways we can see this consciousness in action is in the way that crystal equipment, when first used, becomes aligned with that person.",
            "Chapter 2:",
            "Crystal chanting",
            "As far as we can tell there have always been those with the ability to chant crystal, these tend to be from the Ithell family, but it has been known for these 'Crystal Chanters' to be born to other families. The thing that makes these 'Crystal Chanters' special is their ability to vocalise perfect pitches beyond that which humans can hear.",
            "The idea behind chanting is quite simple; different pitches can change the shape and size of any facet of the seed. This allows a practiced Chanter to make any number of shapes. It is also possible for particularly gifted individuals to imbue powers into these objects. The only problem with this process is that it is very costly and time consuming. The process can, however, be made more economical: the better the Chanter knows the person for whom they are creating items, the easier it is to make.",
            "Chapter 3:",
            "Crystal properties",
            "Although crystal seeds are highly convenient they do have some drawbacks, the foremost being their brittleness. This will mean that any equipment made from a crystal seed will get weaker as it takes damage until eventually it reverts back to its original form, which can be reused to create any new crystal equipment. Unfortunately it is not possible to repair any Crystal items; it will need to return to seed before it can be made whole again.",
            "Crystal Seed is one of our most valuable assets but with the loss of the 'World Gate' in the 2nd age access to this resource has been lost. Luckily there is no known way to destroy a crystal seed."
        )

        val PAGES: Array<PageSet> by lazy {
            val lines = ArrayList<String>()
            lines.add("(trans. Oaknock)")
            lines.add("")
            for (p in TEXT) {
                var current = ""
                for (word in p.split(" ")) {
                    if (current.isNotEmpty() && current.length + 1 + word.length > 26) { lines.add(current); current = word }
                    else current = if (current.isEmpty()) word else "$current $word"
                }
                lines.add(current)
                lines.add("")
            }
            lines.chunked(22).map { set ->
                val left = Page(*set.take(11).mapIndexed { i, l -> BookLine(l, 55 + i) }.toTypedArray())
                val right = Page(*set.drop(11).mapIndexed { i, l -> BookLine(l, 66 + i) }.toTypedArray())
                PageSet(left, right)
            }.toTypedArray()
        }

        fun read(player: core.game.node.entity.player.Player) {
            BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49) { reader, _, _ ->
                BookInterface.pageSetup(reader, BookInterface.FANCY_BOOK_3_49, TITLE, PAGES)
                true
            }
        }
    }

    override fun defineListeners() {
        on(BOOK, IntType.ITEM, "read") { player, _ ->
            read(player)
            return@on true
        }
        on(EyesOfGlouphrie.DRAWERS, IntType.SCENERY, "search") { player, _ ->
            if (EyesOfGlouphrie.stage(player) < EyesOfGlouphrie.STARTED || hasAnItem(player, BOOK, checkPOH = true).exists()) {
                sendMessage(player, "You search the drawers but find nothing of interest.")
            } else {
                addItemOrDrop(player, BOOK)
                sendMessage(player, "You search the drawers and find a handwritten book.")
            }
            return@on true
        }
    }
}
