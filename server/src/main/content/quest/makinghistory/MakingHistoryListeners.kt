package content.quest.makinghistory

import content.data.Quests
import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import content.quest.makinghistory.MakingHistory.Companion.CHEST
import content.quest.makinghistory.MakingHistory.Companion.COMPLETE
import content.quest.makinghistory.MakingHistory.Companion.JOURNAL
import content.quest.makinghistory.MakingHistory.Companion.KEY
import content.quest.makinghistory.MakingHistory.Companion.LETTER_TO_JORRAL
import content.quest.makinghistory.MakingHistory.Companion.LETTER_TO_KING
import content.quest.makinghistory.MakingHistory.Companion.SCROLL
import content.quest.makinghistory.MakingHistory.Companion.STARTED
import content.quest.makinghistory.MakingHistory.Companion.TRADER_CHEST
import content.quest.makinghistory.MakingHistory.Companion.TRADER_DONE
import content.quest.makinghistory.MakingHistory.Companion.TRADER_JOURNAL
import content.quest.makinghistory.MakingHistory.Companion.TRADER_KEY
import content.quest.makinghistory.MakingHistory.Companion.WARRIOR_ANSWERED
import core.api.*
import core.game.activity.Cutscene
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import org.rs09.consts.Items
import org.rs09.consts.Jingles
import org.rs09.consts.NPCs
import kotlin.math.abs
import kotlin.math.max

/**
 * Making History's clicks: talk-to for its people (Erin, Blanin and Dron fall back to their own dialogue plugins when
 * the quest has nothing to say), the enchanted key, the chest, the journal and scroll, and the outpost museum's
 * displays and bookcase. King Lathas belongs to Underground Pass's listener, which asks [answer] first; digging with
 * the key is asked by DigSpadeHandler through [EnchantedKey.dig].
 */
class MakingHistoryListeners : InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(NPCs.JORRAL_2932, NPCs.JORRAL_8007), IntType.NPC, "talk-to") { player, node ->
            if (content.quest.meetinghistory.MeetingHistoryListeners.answer(player, node as NPC)) return@on true // academy: Meeting History's Jorral
            if (content.quest.slugmenace.SlugMenace.answer(player, node)) return@on true // the Slug Menace's door transcription
            openDialogue(player, JorralDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.SILVER_MERCHANT_569, IntType.NPC, "talk-to") { player, node ->
            if (MakingHistory.stage(player) >= STARTED) openDialogue(player, ErinDialogue(), node as NPC)
            else openDialogue(player, NPCs.SILVER_MERCHANT_569, node as NPC)
            return@on true
        }
        on(NPCs.BLANIN_2940, IntType.NPC, "talk-to") { player, node ->
            val stage = MakingHistory.stage(player)
            when {
                stage == STARTED && MakingHistory.warrior(player) < WARRIOR_ANSWERED -> openDialogue(player, BlaninQuestDialogue(), node as NPC)
                stage >= COMPLETE -> openDialogue(player, BlaninAfterDialogue(), node as NPC)
                else -> openDialogue(player, NPCs.BLANIN_2940, node as NPC)
            }
            return@on true
        }
        on(NPCs.DRON_2939, IntType.NPC, "talk-to") { player, node ->
            if (MakingHistory.stage(player) == STARTED) openDialogue(player, DronQuestDialogue(), node as NPC)
            else openDialogue(player, NPCs.DRON_2939, node as NPC)
            return@on true
        }
        // the wrappers (2933, 2936) show Melina and Droalak until varbits 1387/1388 say they have passed on
        on(intArrayOf(MELINA_WRAPPER, NPCs.MELINA_2935), IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, MelinaDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(DROALAK_WRAPPER, NPCs.DROALAK_2938), IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, DroalakDialogue(), node as NPC)
            return@on true
        }

        on(KEY, IntType.ITEM, "feel") { player, _ ->
            EnchantedKey.feel(player)
            return@on true
        }
        onUseWith(IntType.ITEM, KEY, CHEST) { player, _, _ ->
            if (removeItem(player, CHEST)) {
                addItemOrDrop(player, JOURNAL)
                if (MakingHistory.trader(player) < TRADER_JOURNAL) MakingHistory.setTrader(player, TRADER_JOURNAL)
                sendDialogue(player, "You look in the chest and find a journal, and then you throw away the chest.")
            }
            return@onUseWith true
        }
        on(JOURNAL, IntType.ITEM, "read") { player, _ ->
            Books.read(player, "Journal", Books.JOURNAL)
            return@on true
        }
        on(SCROLL, IntType.ITEM, "read") { player, _ ->
            openInterface(player, Books.BLANK_SCROLL)
            Books.SCROLL_TEXT.forEachIndexed { i, line -> setInterfaceText(player, line, Books.BLANK_SCROLL, i + 1) }
            return@on true
        }

        // the museum: each display is a wrapper loc drawn from varbit 1390 once the quest is done
        on(intArrayOf(10266, 10267), IntType.SCENERY, "study") { player, _ ->
            sendDialogue(player, "Inside the case is a giant shield, the plate reads: 'This shield comes from the Fourth age when people were fighting to become more settled and less nomadic'.")
            return@on true
        }
        on(intArrayOf(10268, 10269, 10270, 10271), IntType.SCENERY, "study") { player, node ->
            openDialogue(player, DisplayCase(node.location.z == 0))
            return@on true
        }
        on(intArrayOf(10272, 10273), IntType.SCENERY, "study") { player, _ ->
            openDialogue(player, Bookcase())
            return@on true
        }
    }

    companion object {
        /** The cache's varbit wrappers (consts names these 2933 "Jorral" and 2936 "Melina"; dump.npc shows them as the ghosts'). */
        const val MELINA_WRAPPER = 2933
        const val DROALAK_WRAPPER = 2936

        /**
         * King Lathas, asked by Underground Pass's talk-to handler before its own dialogues: true when one of this
         * quest's letters is between him and Jorral.
         */
        @JvmStatic
        fun answer(player: Player, npc: NPC): Boolean {
            val stage = MakingHistory.stage(player)
            if (stage != LETTER_TO_KING && stage != LETTER_TO_JORRAL) return false
            openDialogue(player, LathasDialogue(), npc)
            return true
        }
    }
}

/** The three objects in each large display, read one after another. */
class DisplayCase(private val groundFloor: Boolean) : MakingHistoryScript() {
    override fun script() {
        if (groundFloor) {
            box("Inside the case are three items, the first is a helmet, and its card reads: 'The helm worn by Wally in his defeat of Delrith the Demon 150 years ago.'")
            box("Next is a battle axe, its card reads: 'The axe of Arrav, left behind by accident before he journeyed on his quest for the shield to save the people of Avarrocka.'")
            box("Lastly are a pair of old boots, their card reads: 'These boots were worn by Randas before he was corrupted by Zamorak`s promises of glory.'")
        } else {
            box("Inside the case are three items. The first is a flag of Saradomin, and its card reads: 'This flag was held high by an incoming Saradominist force that did battle in the outpost 98 years after the start of the Fifth age. Its good condition is a testament to the importance of such items to warriors of those times.'")
            box("Next is an iron mace and its card reads: 'The mace comes from the Fourth Age. A time when people were first mining metals and putting them to use. Historians suspect this was one of the first uses for the metal.'")
            box("The last object is a flag of Zamorak and its card reads: 'The symbol of Zamorak has made its mark on many items, but none so important as the flag borne into battle. This flag was not only carried into battle, but also had pride of place at the top of this outpost in the years known as the Dread Years of Tragedy.'")
        }
    }
}

/** Jorral's bookcase: three books to read, none to take. */
class Bookcase : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        choose("Select an option",
            "The History of the Outpost" to { finally { Books.read(p, "The History of the Outpost", Books.history(p)) } },
            "The Times of Lathas" to {
                box("You pick up a new looking book: 'The Times of Lathas'. You skim over the heavy book. It talks about the heritage of the line of kings who carry the name Ardignas. They only came into power 68 years ago, but in which time there have been five kings, the current being King Lathas.")
            },
            "The Mysterious Adventurer" to { finally { Books.read(p, "The Mysterious Adventurer", Books.adventurer(p)) } })
    }
}

/** The texts of the quest's books and scroll (the OSRS wiki's transcripts of each). */
object Books {
    const val BLANK_SCROLL = 222
    private const val WIDTH = 30

    val SCROLL_TEXT = listOf(
        "Timeline of the Ardougne Outpost",
        "",
        "Start of Fifth age: Outpost built",
        "+ 65 Years: 'The Dreaded Years of Tragedy'",
        "+ 68 Years: 'The Great Battle'",
        "+ 71 Years: Survivors of battle start a new line",
        "of kings of Ardougne and the Equal Trade Market.",
    )

    val JOURNAL = listOf(
        "---1st Bennath",
        "My life is full of changes at the moment. I've met a great and powerful follower of Zamorak, whom has offered me the chance to join him and others in the quest for ultimate power and desolation of others. This is just the opportunity I've been looking for! I move into the old outpost (North of Ardougne) at the end of this week.",
        "I can hardly wait!",
        "---15th Bennath",
        "Been here a few days now. I'm overwhelmed on just how evil the other 8 are. I suppose this is amplified by living in such a small building.",
        "---20th Bennath",
        "Started causing havoc to the people of Ardougne today. We poisoned the water supply with a strange concoction which caused everyone to break out in boils! Very funny. The others have been stealthily setting fire to some people and laughing at their conclusion of spontaneous combustion.",
        "I think I shall have to come up with something more evil for tomorrow.",
        "---32nd Bennath",
        "Following my genius plan to make all the children invisible, the city is now in total chaos as the kids test their freedom by putting adults into a panic.",
        "Honestly, some of the tricks the kids play are better than anything I could invent.",
        "---20th Raktuber",
        "Sadly things have calmed down in the city, and they've started to realise that we're the cause of all the tragedy. Luckily, the people don't have enough power to get past our defences, and even if they did, they would wish they hadn't thought of such an attack.",
        "---28th Raktuber",
        "We have been told to 'beware for your days are numbered' by the people of Ardougne. It seems the city has asked for some external help, which will be upon us some time soon. I'm sure we will eliminate such a threat though.",
    )

    fun history(player: Player) = listOf(
        "Approximately 140 years after the establishment of the outpost, a great traveller, known only as ${player.username} unravelled the history of the outpost.",
        "It transpires that the outpost was first established to protect the nearby city of Ardougne from threats, spotting them before they had the chance to reach the city. There followed a long period without war during which the outpost was abandoned as a pointless project. Various people visited the outpost for various reasons, but none left any particular mark on history. The first and most important mark wasn't until 65 years after the establishment of the outpost, when a group of Zamorak followers moved in.",
        "The Zamorakians' only purpose seemed to be the disruption of the nearby city of Ardougne, over the years now known as the 'The Dreaded Years of Tragedy'.",
        "The leader of the Zamorak followers had once had a great friend. However, when they were still young they had both fallen apart in a disagreement over religion. One decided that Saradomin was the god for him, and the other chose Zamorak. It just so happened that when the City of Ardougne called for help to rid them of these Zamorakians, that the incoming force were Saradominists led by the other ex-friend. This in-turn led to a battle simply known as 'The Great Battle', perhaps because little was known about its activity with it being a small battle in terms of numbers, (although not in power, we suspect).",
        "The battle produced two survivors - the two ex- friends, both being the most powerful mages. It is said that they settled their differences on the grounds of the friendship they had lost, as well as the loss of life and time.",
        "Settling for the neutral god Guthix, the two went about their ways to spread equality among the people. One of the friends became king, to listen to people's views and ensure a fair and equal life for everyone, whilst the other friend founded the market place, allowing people to trade their skills and wares under equal rights and opportunities.",
    )

    private val DEEDS = listOf(
        Quests.DEMON_SLAYER to "Confronting the demon Delrith with the sword, Silverlight",
        Quests.THE_RESTLESS_GHOST to "Returning the skull of a ghost so that he may rest in peace",
        Quests.COOKS_ASSISTANT to "Collecting ingredients for the chef in Lumbridge to make a cake",
        Quests.CREATURE_OF_FENKENSTRAIN to "Helping Dr Fenkenstrain create a monster",
        Quests.BETWEEN_A_ROCK to "Being launched from a cannon wearing a gold helm just to help an old dwarf",
        Quests.BIOHAZARD to "Meddling with Mourner's soup in West Ardougne",
        Quests.SHEEP_SHEARER to "Shearing many sheep to help Farmer Fred",
        Quests.BLACK_KNIGHTS_FORTRESS to "Sabotaging the plans of the black knights with just a cabbage!",
        Quests.ERNEST_THE_CHICKEN to "Turning a chicken called Ernest into a man",
        Quests.FISHING_CONTEST to "Participating in the fishing contest at Hemenster and winning first prize",
        Quests.GERTRUDES_CAT to "Searching for a lost cat and returning its kitten",
    )

    /** The deeds listed are the ones this player has done (the book is "an incomplete list of your exploits"). */
    fun adventurer(player: Player): List<String> {
        val who = if (player.isMale) "He has" else "She has"
        val done = DEEDS.filter { isQuestComplete(player, it.first) }.map { it.second }
        return listOf(
            "Word is spreading of a brave and intelligent adventurer who goes by the name '${player.username}', $who talked to a great many people, helping solve problems and improving their lives.",
            "The list of achievements include:",
        ) + done.flatMap { listOf(it, "-----") } + listOf(
            "The list goes on, so we can see that this ${player.username} is destined for great things for which Gielinor should be truly grateful!",
        )
    }

    private fun wrap(paragraph: String): List<String> {
        if (paragraph.isEmpty()) return listOf("")
        val out = ArrayList<String>()
        val line = StringBuilder()
        for (word in paragraph.split(" ")) {
            if (line.isNotEmpty() && line.length + 1 + word.length > WIDTH) { out.add(line.toString()); line.setLength(0) }
            if (line.isNotEmpty()) line.append(' ')
            line.append(word)
        }
        if (line.isNotEmpty()) out.add(line.toString())
        return out
    }

    /** Paragraphs wrapped to the book's width, a blank line between them, eleven lines a page and two pages a spread. */
    fun pages(paragraphs: List<String>): Array<PageSet> {
        val lines = paragraphs.flatMapIndexed { i, para -> if (i == 0) wrap(para) else listOf("") + wrap(para) }
        return lines.chunked(22).map { spread ->
            PageSet(
                Page(*spread.take(11).mapIndexed { i, l -> BookLine(l, 55 + i) }.toTypedArray()),
                Page(*spread.drop(11).mapIndexed { i, l -> BookLine(l, 66 + i) }.toTypedArray()),
            )
        }.toTypedArray()
    }

    fun read(player: Player, title: String, paragraphs: List<String>) {
        val book = pages(paragraphs)
        BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49) { reader, _, _ ->
            BookInterface.pageSetup(reader, BookInterface.FANCY_BOOK_3_49, title, book)
            true
        }
    }
}

/**
 * The enchanted key. During the quest it leads to Erin's great grandfather's chest north of Castle Wars, with the
 * transcript's five temperatures; once the quest is done it leads to eleven buried treasures (the first south of
 * Rellekka, the other ten in an order of the player's own) with the eight temperatures of the miniquest, and
 * dissolves after the last. Distance is counted in steps, diagonals included, ignoring obstacles.
 */
object EnchantedKey {
    val QUEST_SPOT = Location(2442, 3140, 0)

    class Site(val area: String, val location: Location, vararg val loot: Item)

    /** The OSRS wiki's sites and loot; ores and essence noted. */
    val SITES = listOf(
        Site("South of Rellekka", Location(2716, 3606, 0), Item(Items.STEEL_ARROW_886, 20), Item(Items.MITHRIL_ORE_448, 10), Item(Items.LAW_RUNE_563, 15)),
        Site("South of Ardougne", Location(2621, 3239, 0), Item(Items.PURE_ESSENCE_7937, 36), Item(Items.IRON_ORE_441, 15), Item(Items.FIRE_RUNE_554, 30)),
        Site("North of West Ardougne", Location(2417, 3382, 0), Item(Items.PURE_ESSENCE_7937, 40), Item(Items.IRON_ARROWTIPS_40, 20), Item(Items.FIRE_RUNE_554, 20)),
        Site("Gnome Stronghold", Location(2448, 3443, 0), Item(Items.PURE_ESSENCE_7937, 39), Item(Items.IRON_ARROWTIPS_40, 20), Item(Items.WATER_RUNE_555, 30)),
        Site("Body Altar", Location(3033, 3437, 0), Item(Items.MITHRIL_ORE_448, 10), Item(Items.IRON_ORE_441, 15), Item(Items.EARTH_RUNE_557, 45)),
        Site("Falador", Location(2972, 3304, 0), Item(Items.EARTH_RUNE_557, 15), Item(Items.IRON_ARROW_884, 20), Item(Items.SARADOMIN_MJOLNIR_6762, 1)),
        Site("Mudskipper Point", Location(3016, 3166, 0), Item(Items.IRON_ORE_441, 15), Item(Items.MITHRIL_ARROW_888, 20), Item(Items.DEATH_RUNE_560, 15)),
        Site("Lumbridge Swamp", Location(3161, 3176, 0), Item(Items.PURE_ESSENCE_7937, 29), Item(Items.MIND_RUNE_558, 20), Item(Items.STEEL_ARROW_886, 20)),
        Site("Al Kharid", Location(3291, 3220, 0), Item(Items.PURE_ESSENCE_7937, 40), Item(Items.MITHRIL_ORE_448, 10), Item(Items.ZAMORAK_MJOLNIR_6764, 1)),
        Site("South-east Varrock mine", Location(3299, 3349, 0), Item(Items.PURE_ESSENCE_7937, 40), Item(Items.IRON_ORE_441, 15), Item(Items.GUTHIX_MJOLNIR_6760, 1)),
        Site("Grand Exchange", Location(3160, 3490, 0), Item(Items.PURE_ESSENCE_7937, 39), Item(Items.MITHRIL_ARROW_888, 10), Item(Items.LAW_RUNE_563, 15)),
    )

    const val ATTR_ORDER = "/save:makinghistory:key-order"
    const val ATTR_FOUND = "/save:makinghistory:key-found"
    const val ATTR_DISSOLVED = "/save:makinghistory:key-dissolved"
    /** The last reading's distance, until logout or a find (not saved: "since last logging on"). */
    private const val ATTR_LAST = "makinghistory:key-last"

    fun found(player: Player) = getAttribute(player, ATTR_FOUND, 0)
    fun dissolved(player: Player) = getAttribute(player, ATTR_DISSOLVED, false)

    private fun order(player: Player): List<Int> {
        val saved = getAttribute(player, ATTR_ORDER, "")
        if (saved.isNotEmpty()) return saved.split(",").map { it.toInt() }
        val made = listOf(0) + (1 until SITES.size).shuffled()
        setAttribute(player, ATTR_ORDER, made.joinToString(","))
        return made
    }

    /** The treasure the key points at now, or null when there is none (quest not done, or all found). */
    fun currentSite(player: Player): Site? {
        if (MakingHistory.stage(player) < COMPLETE || dissolved(player)) return null
        val n = found(player)
        return if (n < SITES.size) SITES[order(player)[n]] else null
    }

    private fun steps(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))

    fun feel(player: Player) {
        if (MakingHistory.stage(player) < COMPLETE) {
            when (MakingHistory.trader(player)) {
                TRADER_CHEST -> return sendMessage(player, "You already have the chest")
                TRADER_JOURNAL -> return sendMessage(player, "You already have the journal")
                TRADER_DONE -> return sendMessage(player, "You've already delivered the journal")
            }
            val d = steps(player.location, QUEST_SPOT)
            if (d <= 1) return sendMessage(player, "The key is steaming. It must be right below your feet.")
            val base = when {
                d <= 50 -> "Ouch! It's burning hot"
                d <= 100 -> "It's hot"
                d <= 150 -> "It's warm"
                d <= 200 -> "It's cold"
                else -> "It's freezing"
            }
            return sendMessage(player, base + compare(player, d, null))
        }
        val site = currentSite(player) ?: return sendMessage(player, "You already have the journal")
        val d = steps(player.location, site.location)
        if (d <= 4) return sendMessage(player, "The key is steaming")
        val base = when {
            d <= 30 -> "Ouch! It's burning hot"
            d <= 60 -> "It's very hot"
            d <= 100 -> "It's hot"
            d <= 400 -> "It's warm"
            d <= 700 -> "It's cold"
            d <= 1000 -> "It's very cold"
            else -> "It's freezing"
        }
        // academy: the miniquest page names the third reading "Same temperature as last time"; its joining words are a guess
        sendMessage(player, base + compare(player, d, " and the same temperature as last time"))
    }

    private fun compare(player: Player, d: Int, same: String?): String {
        val last = getAttribute(player, ATTR_LAST, -1)
        setAttribute(player, ATTR_LAST, d)
        return when {
            last < 0 -> ""
            d > last -> " but colder than last time"
            d < last -> " and warmer than last time"
            else -> same ?: ""
        }
    }

    /** Asked by DigSpadeHandler for every dig: true when the key's chest or treasure was here. */
    @JvmStatic
    fun dig(player: Player): Boolean {
        if (!inInventory(player, KEY) && !inInventory(player, 13591)) return false // academy: Meeting History's key is the same key
        if (MakingHistory.stage(player) == STARTED && MakingHistory.trader(player) == TRADER_KEY) {
            if (steps(player.location, QUEST_SPOT) > 1) return false
            addItemOrDrop(player, CHEST)
            MakingHistory.setTrader(player, TRADER_CHEST)
            sendDialogue(player, "You use the spade and find a chest. Wonder what's inside?")
            return true
        }
        val site = currentSite(player) ?: return false
        if (steps(player.location, site.location) > 4) return false
        for (item in site.loot) addItemOrDrop(player, item.id, item.amount)
        val n = found(player) + 1
        setAttribute(player, ATTR_FOUND, n)
        removeAttribute(player, ATTR_LAST)
        // academy: the find and the dissolving are not in a local transcript; these messages are written for them
        sendMessage(player, "You dig and find some treasure!")
        if (n >= SITES.size) {
            removeItem(player, KEY)
            setAttribute(player, ATTR_DISSOLVED, true)
            sendMessage(player, "The enchanted key dissolves in your hand: it has served its purpose.")
        }
        return true
    }
}

/** "Tell me more.": the camera circles the outpost while the narration tells its purpose; Jorral then asks. */
class OutpostCutscene(player: Player, private val jorral: NPC?) : Cutscene(player) {
    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        loadRegion(9780)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                fadeToBlack()
                timedUpdate(4)
            }
            1 -> {
                teleport(player, 5, 11)
                playJingle(player, Jingles.OUTPOST_CUTSCENE_141)
                moveCamera(5, 8, 700, 100)
                rotateCamera(5, 18, 300, 100)
                fadeFromBlack()
                dialogueUpdate("With many occupants over the years...")
            }
            2 -> {
                moveCamera(0, 18, 800, 3)
                rotateCamera(5, 18, 400, 3)
                dialogueUpdate("...the building has seen much action.")
            }
            3 -> {
                moveCamera(5, 27, 900, 3)
                rotateCamera(5, 18, 500, 3)
                dialogueUpdate("It started life as an outpost...")
            }
            4 -> {
                moveCamera(5, 18, 1600, 3)
                rotateCamera(5, 40, 600, 3)
                dialogueUpdate("... its sole purpose being to see invading armies...")
            }
            5 -> {
                moveCamera(5, 18, 1600, 3)
                rotateCamera(60, 2, 600, 3)
                dialogueUpdate("... before they saw the city of Ardougne.")
            }
            6 -> end {
                val npc = jorral ?: findLocalNPC(player, NPCs.JORRAL_2932)
                openDialogue(player, JorralDialogue(afterCutscene = true), npc ?: return@end)
            }
        }
    }
}
