package content.quest.undergroundpass

import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import core.api.openDialogue
import core.api.sendDialogueOptions
import core.api.setAttribute
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.tools.START_DIALOGUE
import org.rs09.consts.Items

/**
 * The three readable books of Underground Pass: the Diary of Randas that Koftik shows you at the bridge, the Journal of
 * Randas picked up by the well, and Kardia's History of Iban from her chest (read by chapter). Page text is the 2008
 * video transcript. Reading any chapter of the history marks [UndergroundPass.ATTR_READ_HISTORY].
 */
object UndergroundPassBooks {
    private const val LEFT = 55
    private const val RIGHT = 66

    private fun page(first: Int, vararg lines: String) = Page(*lines.mapIndexed { i, line -> BookLine(line, first + i) }.toTypedArray())

    private val DIARY = arrayOf(
        PageSet(
            page(LEFT, "It began as a whisper in", "my ears. Dismissing the", "sounds as the whistling of", "the wind I steeled myself",
                "against the forces, and", "continued on my way.", "", "But the whispers became", "moans..."),
            page(RIGHT, "At once fearsome and", "enticing like the call of", "some beautiful siren.", "", "", "Join us!", "",
                "Our greatness lies within", "you, but only you Zamorak", "can unlock your", "potential...")
        )
    )

    private val JOURNAL = arrayOf(
        PageSet(
            page(LEFT, "I came to cleanse these", "mountain passes of the", "dark forces that dwell", "here. I knew my journey",
                "would be treacherous, so", "I deposited the Spheres of", "Light in some of these", "tunnels. These spheres",
                "are a beacon of safety", "for all who come. The", "spheres were created by"),
            page(RIGHT, "Saradominist mages.", "When held they boost our", "faith and courage. I still", "feel...", "",
                "Iban relentlessly tugging...", "", "at my weak soul......", "", "bringing out any innate")
        ),
        PageSet(
            page(LEFT, "goodness to one's heart,", "illuminating the dark", "caverns with the light of", "Saradomin, bringing fear",
                "and pain to all who", "embrace the dark side.", "My men are still repelled", "by 'Iban's will' - it seems",
                "as if their pure hearts bar", "them from entering", "Iban's realm. My turn"),
            page(RIGHT, "has come. I dare not", "admit it to my loyal men,", "but I fear for the welfare", "of my soul.")
        )
    )

    private val INTRODUCTION = arrayOf(
        PageSet(
            page(LEFT, "Introduction:", "", "Gather round, all ye", "followers of the dark arts.", "Read carefully the words",
                "that I hereby inscribe, as", "I detail the heady brew", "that is responsible for my", "greatest creation of in all",
                "my time on this world. I", "am Kardia, the most"),
            page(RIGHT, "wretched witch in the", "land; scorned by beauty,", "the world and its", "inhabitants, see what I",
                "created: The most", "fearsome and powerful", "force of darkness the like", "of which has never before",
                "been seen in this world,", "in human form...")
        )
    )

    private val IBAN = arrayOf(
        PageSet(
            page(LEFT, "The History of Iban:", "", "Iban was a Black Knight", "who had learned to fight", "under the great",
                "Daquarius, Lord of the", "Black Knights. Together", "they had taken on the", "might of the White and",
                "the blood of a hundred", "soldiers had been wiped"),
            page(RIGHT, "from the sword of Iban.", "Iban was not quite so", "different from those who", "tasted his blade: noble and",
                "educated, with a taste for", "the finer things available", "in life. But there was", "something that made him",
                "different: Ambition. This", "hunger for more went", "far past the realm of")
        ),
        PageSet(
            page(LEFT, "mere mortals, into the", "shadowy places of", "darkness and evil. Iban's", "ambition was almost",
                "godlike in its insatiability,", "but therein lay the", "essence of his darkness:", "at its most base Iban's",
                "fundamental desire was to", "control the hearts and", "minds of his fellow men,"),
            page(RIGHT, "to take them beyond the", "pale of mere allegiance,", "and corrupt them into a", "force for evil. A whole",
                "legion of these Soul- -less", "beings, their minds", "demented from the sheer", "power of darkness that",
                "channelled through them...", "Zombies, void of emotions,", "without feelings or cares,")
        ),
        PageSet(
            page(LEFT, "Servants to their wicked", "master even unto death...", "But dreams were all they", "ever were. As a mere",
                "mortal, heroic though he", "was, this ambition Iban", "was unable to achieve.", "Meeting his demise in the",
                "White Knights' now", "famous Dawn Ascent,", "Iban died with the bitter"),
            page(RIGHT, "taste of failure in his", "mouth. Little did he know", "that death was only just", "the beginning...\"")
        )
    )

    private val RESURRECTION = arrayOf(
        PageSet(
            page(LEFT, "\"Iban's resurrection:", "", "I knew of Iban's life,", "though of course I had", "not met him. Using the",
                "power of my dark", "practices, I vowed to", "resurrect the greatest of", "warriors. I would raise",
                "him again to fulfil the", "promise of his human life."),
            page(RIGHT, "To be a master...", "... of the undead...")
        )
    )

    private val FLESH = arrayOf(
        PageSet(
            page(LEFT, "Flesh:", "Taking a small doll with", "the likeness of Iban I", "smeared my effigy with", "the four elements that",
                "together bring existence", "into being. Essence of his", "darkness. At the battlefield", "where Iban lay, I had",
                "been able to steal a piece", "of Iban's cold flesh."),
            page(RIGHT, "Clasping some in my", "hand, I smeared it over", "the figure of Iban, and", "chanted his name with", "mighty incantation.")
        )
    )

    private val BLOOD = arrayOf(
        PageSet(
            page(LEFT, "Blood:", "I also needed blood, the", "giver of life force. By", "now Iban's body was but", "a hardened vessel, the",
                "blood drained empty. But", "these caverns are home", "to the giant spider, a", "venomous creature",
                "known to feed on the", "warm blood of humans. I"),
            page(RIGHT, "found and killed one of", "these foul beasts, and", "wiped the blood from its", "vile body onto the effigy",
                "of Iban that I had", "fashioned.")
        )
    )

    private val SHADOW = arrayOf(
        PageSet(
            page(LEFT, "Shadow:", "Then came the hard part,", "recreating the parts of a", "man that cannot be seen", "or touched: Those",
                "intangible things the", "essence of life itself.", "Using mystical forces and", "under terrible strain, I",
                "performed the ancient", "ritual of Incantia, an"),
            page(RIGHT, "undertaking so dark, and", "so powerful, that the life", "was nearly stolen from", "my body. When I",
                "recovered, I saw three", "Demons summoned,", "standing in a triangle,", "their energy focused on",
                "the doll of Iban. These", "Demons were the keepers", "of Iban's shadow, forever")
        ),
        PageSet(
            page(LEFT, "bound to him...")
        )
    )

    private val CONSCIENCE = arrayOf(
        PageSet(
            page(LEFT, "Conscience:", "Finally, I had to make", "that most unique thing,", "that one element that", "separates man from all",
                "other beasts - his", "Conscience. A zombie has", "no mind: a creature", "borne of bloodlust,",
                "destruction. But for all", "Iban's life he chose to"),
            page(RIGHT, "take the path of darkness,", "the road to evil. Driven", "by this unholy ambition,", "his potential grew and",
                "now I could harness the", "residue of his existence,", "that remained trapped in", "the dark places, to the",
                "fullest.", "Locked inside an old", "wooden cage sat a")
        ),
        PageSet(
            page(LEFT, "beautiful white dove. A", "symbol of peace, freedom", "and hope, but also", "oblivious to the darkness",
                "of the world, like a", "newborn child. Taking the", "dove with me, I cradled", "the thing in my arms",
                "stroking its soft downy", "feathers. I looked into the", "eyes of the bird, and"),
            page(RIGHT, "gently placed a kiss upon", "its fragile head, I then", "strangled the bird, taking", "its life between my callous",
                "fingers. Truly this bird", "would be the conscience", "of Iban: Innocence", "corrupted by evil...",
                "Taking crushed bones", "from the dove's body, I", "cast my mind's eye onto")
        ),
        PageSet(
            page(LEFT, "The body of Iban. My", "ritual was complete, soon", "he would come again", "renewed with life. I,",
                "Kardia, had done the", "unimaginable: Iban was", "resurrected, the most", "powerful evil to take",
                "human form. I alone", "knew that the same", "process that I had used"),
            page(RIGHT, "to resurrect the soul of", "Iban could be used to", "destroy that very same", "evil. But now I was tired,",
                "as I closed my eyes, I", "was contented by the", "thought of the evil to be", "unleashed...")
        )
    )

    private fun open(player: Player, title: String, contents: Array<PageSet>) {
        BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49) { p, _, _ ->
            BookInterface.pageSetup(p, BookInterface.FANCY_BOOK_3_49, title, contents)
            true
        }
    }

    fun diaryOfRandas(player: Player) = open(player, "The Diary of Randas", DIARY)
    fun journalOfRandas(player: Player) = open(player, "The Journal of Randas", JOURNAL)

    /** Opens one chapter of Kardia's history and marks it read. */
    fun historyOfIban(player: Player, chapter: String = "introduction") {
        setAttribute(player, UndergroundPass.ATTR_READ_HISTORY, true)
        when (chapter) {
            "iban" -> open(player, "The History of Iban", IBAN)
            "resurrection" -> open(player, "Iban's resurrection", RESURRECTION)
            "flesh" -> open(player, "The 4 Elements: Flesh", FLESH)
            "blood" -> open(player, "The 4 Elements: Blood", BLOOD)
            "shadow" -> open(player, "The 4 Elements: Shadow", SHADOW)
            "conscience" -> open(player, "The 4 Elements: Conscience", CONSCIENCE)
            else -> open(player, "Introduction", INTRODUCTION)
        }
    }
}

class UndergroundPassBookListeners : InteractionListener {
    override fun defineListeners() {
        on(Items.OLD_JOURNAL_1493, IntType.ITEM, "read") { player, _ ->
            UndergroundPassBooks.journalOfRandas(player)
            return@on true
        }
        on(Items.HISTORY_OF_IBAN_1494, IntType.ITEM, "read") { player, _ ->
            openDialogue(player, HistoryOfIbanChapters())
            return@on true
        }
    }
}

/** The chapter choice of the History of Iban; the chosen chapter opens as the book. */
class HistoryOfIbanChapters : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            START_DIALOGUE -> sendDialogueOptions(player!!, "Pick a chapter...", "Introduction.", "Iban.", "The Resurrection.", "The Four Elements.").also { stage++ }
            1 -> when (buttonID) {
                1 -> UndergroundPassBooks.historyOfIban(player!!, "introduction").also { end() }
                2 -> UndergroundPassBooks.historyOfIban(player!!, "iban").also { end() }
                3 -> UndergroundPassBooks.historyOfIban(player!!, "resurrection").also { end() }
                4 -> sendDialogueOptions(player!!, "The 4 Elements", "Flesh.", "Blood.", "Shadow.", "Conscience.").also { stage++ }
            }
            2 -> {
                UndergroundPassBooks.historyOfIban(player!!, arrayOf("flesh", "blood", "shadow", "conscience")[buttonID - 1])
                end()
            }
        }
    }
}
