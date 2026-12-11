package content.system

import core.api.getAttribute
import core.api.sendMessage
import core.api.sendString
import core.api.setAttribute
import core.cache.def.impl.ItemDefinition
import core.game.component.Component
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player

/**
 * The collection log's window, OSRS's layout drawn by the academy client on 530's unused 764 (tutorial2_minimap tutorial,
 * whose own components are dropped) as the client's AcademyCollectionLog: the tabs along the top, the tab's categories down
 * the left, and the chosen category's name, obtained count, kill or completion counts and items on the right. It opens
 * from the button the academy client adds to the quest tab (274:[QUEST_BUTTON]), left of the Achievement Diary swap.
 *
 * The world sends the tab and category chosen and the texts; the client lays out the lists and the grid from them:
 *  - [CATS]: the tab's categories, "name|state" joined by ";", state 0 none obtained, 1 some, 2 all;
 *  - [STATE]: "tab,category";
 *  - [ITEMS]: the category's items, "id:count" joined by ",";
 *  - [SOURCES]: where the category names them (Slayer), each item's sources, "id:Monster / Monster" joined by ";",
 *    which the client shows after the item's name on its hover and menu.
 */
object CollectionLogInterface {
    const val IFACE = 764
    const val CLOSE = 0
    const val TAB = 1 // 1..4
    const val TITLE = 5
    const val CATS = 6
    const val STATE = 7
    const val NAME = 8
    const val OBTAINED = 9
    const val COUNTERS = 10
    const val ITEMS = 11
    const val SOURCES = 12
    const val CAT = 20 // 20..79
    const val MAX_CATS = 60
    const val CELL = 80 // 80..279
    const val MAX_CELLS = 200
    /** The button the academy client adds to the quest tab (274's components end at 165). */
    const val QUEST_TAB = 274
    const val QUEST_BUTTON = 166

    private const val TAB_ATTR = "academy:collection-log:tab"
    private const val CAT_ATTR = "academy:collection-log:cat"

    fun open(player: Player) {
        player.interfaceManager.open(Component(IFACE))
        CollectionLog.claimRewards(player) // a reward earned before the rewards existed
        refresh(player)
    }

    fun tab(player: Player): Int = getAttribute(player, TAB_ATTR, 0)

    fun category(player: Player): CollectionLog.Category =
        CollectionLog.tab(tab(player)).let { it[getAttribute(player, CAT_ATTR, 0).coerceIn(0, it.size - 1)] }

    /** "Obtained: 3/10", the number red with none, yellow with some, green with all, as OSRS's. */
    fun obtainedText(have: Int, of: Int): String {
        val col = when (have) { 0 -> "ff0000"; of -> "0dc10d"; else -> "ffff00" }
        return "Obtained: <col=$col>$have/$of</col>"
    }

    fun state(player: Player, c: CollectionLog.Category): Int {
        val have = c.items.count { CollectionLog.count(player, it) > 0 }
        return when (have) { 0 -> 0; c.items.size -> 2; else -> 1 }
    }

    fun refresh(player: Player) {
        val (have, of) = CollectionLog.total(player)
        sendString(player, "Collection Log - $have/$of", IFACE, TITLE)
        val cats = CollectionLog.tab(tab(player))
        sendString(player, cats.joinToString(";") { "${it.name}|${state(player, it)}" }, IFACE, CATS)
        val c = category(player)
        sendString(player, "${tab(player)},${cats.indexOf(c)}", IFACE, STATE)
        sendString(player, c.name, IFACE, NAME)
        sendString(player, obtainedText(c.items.count { CollectionLog.count(player, it) > 0 }, c.items.size), IFACE, OBTAINED)
        sendString(player, c.counters.mapNotNull { CollectionLog.counter(player, it) }
            .joinToString("<br>") { (label, n) -> "$label: <col=ffffff>${String.format("%,d", n)}</col>" }, IFACE, COUNTERS)
        sendString(player, c.sources.entries.joinToString(";") { (id, names) -> "$id:${names.joinToString(" / ")}" }, IFACE, SOURCES)
        sendString(player, c.items.joinToString(",") { "$it:${CollectionLog.count(player, it)}" }, IFACE, ITEMS)
    }

    fun click(player: Player, button: Int) {
        when (button) {
            CLOSE -> player.interfaceManager.close()
            in TAB until TAB + CollectionLog.TABS.size -> {
                setAttribute(player, TAB_ATTR, button - TAB)
                setAttribute(player, CAT_ATTR, 0)
                refresh(player)
            }
            in CAT until CAT + MAX_CATS -> {
                if (button - CAT >= CollectionLog.tab(tab(player)).size) return
                setAttribute(player, CAT_ATTR, button - CAT)
                refresh(player)
            }
            in CELL until CELL + MAX_CELLS -> {
                val category = category(player)
                val item = category.items.getOrNull(button - CELL) ?: return
                val n = CollectionLog.count(player, item)
                val name = ItemDefinition.forId(item).name
                val from = category.sources[item]?.let { " Dropped by: ${it.joinToString(", ")}." } ?: ""
                sendMessage(player, (if (n > 0) "$name: obtained ${String.format("%,d", n)}." else "$name: not yet obtained.") + from)
            }
        }
    }

    class Listener : InterfaceListener {
        override fun defineInterfaceListeners() {
            on(IFACE) { player, _, _, button, _, _ ->
                click(player, button)
                true
            }
        }
    }
}
