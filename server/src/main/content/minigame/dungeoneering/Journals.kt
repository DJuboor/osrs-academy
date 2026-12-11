package content.minigame.dungeoneering

import content.diary.DiaryJournal
import core.ServerConstants
import core.api.*
import core.game.component.Component
import core.game.global.action.PickupHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import core.tools.RandomFunction
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File

/**
 * Daemonheim's journals (Dungeoneering journals, 2011-10): 601's 42, found in the dungeons and kept once picked up, never
 * dropped again after that; read from the book's Read, or again at any time from the Dungeoneering tutor (2011: "previously
 * accessed through the Ring of kinship", whose Open journal 634's Customise replaced in ours). Where each is found:
 *  - Mysterious chronicles (Bilrach's): part n at the exit ladder once the boss of floor 2n-1 or 2n is dead, 1 in 4
 *    (the later page: "1/4 per floor"); 601 has parts 1-18, floors 1-36;
 *  - Marmaros and Thok's letters: 1 in 1,000 from any monster that is not the boss, for the whole party, part 1 on floors
 *    1-5, 2 on 6-11, 3 on 12-14, 4 on 15-17, 5 on 18-22 and 6 on 23-29;
 *  - the Behemoth, Stalker and Kal'gerion notes and the others: at the exit ladder, from the boss each describes. Ours:
 *    1 in 4, as a chronicle (no source gives their chance).
 * Divine skinweaver's journal is the Skeletal Horde's, a boss this world lacks, so no one finds it yet. Each member who
 * has not kept a journal gets their own copy, which only they see. The texts are the RuneScape Wiki's transcripts
 * (server/data/dungeoneering/journals.json), read on the journal scroll (275), as the tasks are; the tutor's list is
 * 601's Dungeon Journal (948, our 1172), a box of books for each series, each book shown once kept.
 */
object Journals {
    const val IFACE = 1172
    private const val ATTR = "/save:dg:journals"
    const val CHANCE = 4
    const val LETTER_CHANCE = 1000

    /** A box of 948: its title, its first slot layer and how many, the first book (one per slot, last slot's first), its journals. */
    enum class Series(val title: String, val titleComp: Int, val firstSlot: Int, val slots: Int, val firstBook: Int, val ids: List<Int>) {
        CHRONICLES("Mysterious chronicles", 225, 227, 32, 259, (17108..17125).toList()),
        LETTERS("Marmaros and Thok", 205, 207, 6, 213, (17144..17149).toList()),
        BEHEMOTH("Behemoth notes", 188, 190, 5, 195, listOf(17128, 17134, 17137)),
        STALKER("Stalker notes", 171, 173, 5, 178, listOf(17130, 17141, 17142)),
        KALGERION("Kal'gerion notes", 154, 156, 5, 161, listOf(17131, 17138, 17143)),
        MISC("Misc.", 107, 109, 15, 124, listOf(17126, 17127, 17129, 17132, 17133, 17135, 17136, 17139, 17140));

        /** The book (with its Read) in the slot of this series' [i]th journal; its part number's text is the next. */
        fun book(i: Int) = firstBook + 2 * (slots - 1 - i)
    }

    val ALL: IntArray = Series.values().flatMap { it.ids }.toIntArray()

    /** The journal of the boss each describes (the later page's sources). */
    val BOSS = mapOf(
        Boss.GLUTTONOUS_BEHEMOTH to 17128, Boss.BULWARK_BEAST to 17134, Boss.STOMP to 17137,
        Boss.PLANE_FREEZER_LAKHRAHNAZ to 17130, Boss.NIGHT_GAZER_KHIGHORAHK to 17141, Boss.SHADOW_FORGER_IHLAKHIZAN to 17142,
        Boss.TOKASH_THE_BLOODCHILLER to 17131, Boss.HARLAKK_THE_RIFTSPLITTER to 17138, Boss.BALLAK_THE_PUMMELLER to 17143,
        Boss.ASTEA_FROSTWEB to 17126, Boss.ICY_BONES to 17127, Boss.LUMINESCENT_ICEFIEND to 17129,
        Boss.HOBGOBLIN_GEOMANCER to 17133, Boss.UNHOLY_CURSEBEARER to 17135, Boss.RAMMERNAUT to 17136,
        Boss.LEXICUS_RUNEWRIGHT to 17139, Boss.SAGITTARE to 17140,
    )

    /** The chronicle of [floor]: part n on floors 2n-1 and 2n. */
    fun chronicle(floor: Int): Int? = Series.CHRONICLES.ids.getOrNull((floor - 1) / 2)

    /** The Marmaros and Thok letter of [floor]. */
    fun letter(floor: Int): Int? = when (floor) {
        in 1..5 -> 17144; in 6..11 -> 17145; in 12..14 -> 17146; in 15..17 -> 17147; in 18..22 -> 17148; in 23..29 -> 17149; else -> null
    }

    val TEXTS: Map<Int, List<String>> by lazy {
        (File(ServerConstants.DATA_PATH, "dungeoneering/journals.json").reader().use { JSONParser().parse(it) } as JSONArray).associate {
            val o = it as JSONObject
            (o["id"] as Number).toInt() to (o["text"] as JSONArray).map { l -> l.toString() }
        }
    }

    fun kept(p: Player): Set<Int> = p.getAttribute(ATTR, "").split(',').mapNotNull { it.toIntOrNull() }.toSet()

    fun keep(p: Player, id: Int) {
        if (id in kept(p)) return
        p.setAttribute(ATTR, (kept(p) + id).sorted().joinToString(","))
        sendMessage(p, "The journal is recorded: the Dungeoneering tutor can show it to you again at any time.")
    }

    /** [p]'s own copy of [id] at [at], unless they have kept it or carry it. */
    fun drop(p: Player, id: Int, at: Location) {
        if (id in kept(p) || p.inventory.containsItem(Item(id))) return
        GroundItemManager.create(GroundItem(Item(id), at, 1_000_000, p))
    }

    /** The boss of [d] is dead and its ladder stands at [ladder]: a chronicle, and the boss's own journal, 1 in [CHANCE] each. */
    fun bossDrops(d: Dungeon, ladder: Location) {
        for (id in listOfNotNull(chronicle(d.settings.floor), BOSS[d.boss])) {
            if (RandomFunction.random(CHANCE) == 0) d.players.forEach { drop(it, id, ladder) }
        }
    }

    /** A monster of [d] other than the boss died at [at]: the floor's letter, 1 in [LETTER_CHANCE]. */
    fun killed(d: Dungeon, at: Location) {
        val id = letter(d.settings.floor) ?: return
        if (RandomFunction.random(LETTER_CHANCE) == 0) d.players.forEach { drop(it, id, at) }
    }

    fun read(p: Player, id: Int) {
        p.interfaceManager.open(Component(DiaryJournal.JOURNAL)) ?: return
        val lines = TEXTS[id].orEmpty().map { if (it.isEmpty()) "" else "l|$it" }.take(DiaryJournal.LINES)
        sendString(p, "<col=8A0808>${getItemName(id)}", DiaryJournal.JOURNAL, DiaryJournal.TITLE)
        sendString(p, "", DiaryJournal.JOURNAL, DiaryJournal.LINE - 1)
        for (i in 0 until DiaryJournal.LINES) sendString(p, lines.getOrElse(i) { "" }, DiaryJournal.JOURNAL, DiaryJournal.LINE + i)
        sendString(p, lines.size.toString(), DiaryJournal.JOURNAL, DiaryJournal.WRAP)
    }

    /** The tutor's list: each series' title once one of it is kept ("?????" until then, as 601's), and each kept book. */
    fun open(p: Player) {
        p.interfaceManager.open(Component(IFACE)) ?: return
        val have = kept(p)
        for (s in Series.values()) {
            if (s != Series.MISC) sendString(p, if (s.ids.any { it in have }) s.title else "?????", IFACE, s.titleComp)
            for (slot in 0 until s.slots) {
                val id = s.ids.getOrNull(slot)
                setComponentVisibility(p, IFACE, s.firstSlot + slot, id == null || id !in have)
                if (id != null) sendString(p, (slot + 1).toString(), IFACE, s.book(slot) + 1)
            }
        }
    }

    fun click(p: Player, button: Int) {
        val id = Series.values().firstNotNullOfOrNull { s -> s.ids.indices.firstOrNull { s.book(it) == button }?.let { s.ids[it] } } ?: return
        if (id in kept(p)) read(p, id)
    }
}

class JournalListeners : InteractionListener, InterfaceListener {
    override fun defineListeners() {
        on(Journals.ALL, IntType.ITEM, "read") { player, node -> Journals.read(player, node.id); true }
        on(Journals.ALL, IntType.GROUNDITEM, "take") { player, node ->
            PickupHandler.take(player, node as GroundItem)
            if (player.inventory.containsItem(Item(node.id))) Journals.keep(player, node.id)
            true
        }
    }

    override fun defineInterfaceListeners() {
        on(Journals.IFACE) { player, _, _, button, _, _ -> Journals.click(player, button); true }
    }
}
