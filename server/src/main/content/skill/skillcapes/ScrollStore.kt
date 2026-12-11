package content.skill.skillcapes

import content.skill.summoning.SummoningScroll
import core.api.PersistPlayer
import core.api.sendInputDialogue
import core.api.sendMessage
import core.api.setInterfaceText
import core.game.component.CloseEvent
import core.game.component.Component
import core.game.container.access.InterfaceContainer
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.json.simple.JSONObject
import org.rs09.consts.Items

/**
 * The Summoning cape's scroll store, OSRS's seed box for summoning scrolls: every scroll type, up to [CAP] of each,
 * kept in the save. Fill (or a scroll used on the cape) deposits from the inventory; Check opens the beast of burden
 * interface (671, inventory side 665) over the store to withdraw or store scrolls.
 */
object ScrollStore {
    const val CAP = 1000
    const val PAGE = 30
    private const val ATTR = "academy:scroll-store"
    private const val OPEN = "academy:scroll-store:open"
    private const val PAGE_ATTR = "academy:scroll-store:page"
    private const val SAVE_KEY = "academyScrollStore"
    private const val BOB = 671
    private const val BOB_SIDE = 665
    /** The BoB's title, "Familiar Inventory" in the cache; put back on close (as the seed box does). */
    private const val TITLE = 14

    val SCROLLS: Set<Int> = SummoningScroll.values().map { it.itemId }.toSortedSet()

    /** The player's stored scrolls, id to count, in id order. */
    @JvmStatic
    fun of(player: Player): java.util.TreeMap<Int, Int> =
        player.getAttribute<java.util.TreeMap<Int, Int>>(ATTR, null) ?: java.util.TreeMap<Int, Int>().also { player.setAttribute(ATTR, it) }

    /** How many of [amount] scrolls [id] the store takes: any scroll, up to [CAP] of each. Adds them. */
    fun deposit(store: MutableMap<Int, Int>, id: Int, amount: Int): Int {
        if (id !in SCROLLS || amount <= 0) return 0
        val have = store[id] ?: 0
        val taken = minOf(amount, CAP - have)
        if (taken > 0) store[id] = have + taken
        return taken
    }

    /** Takes up to [amount] of scroll [id] out of the store; returns how many came out. */
    fun take(store: MutableMap<Int, Int>, id: Int, amount: Int): Int {
        if (amount <= 0) return 0
        val have = store[id] ?: return 0
        val out = minOf(amount, have)
        if (out >= have) store.remove(id) else store[id] = have - out
        return out
    }

    /** Whether the player has the cape whose store this is on them: a Summoning cape or a max cape, worn or carried. */
    private fun hasCape(player: Player): Boolean =
        (intArrayOf(Items.SUMMONING_CAPE_12169, Items.SUMMONING_CAPET_12170) + MaxCape.CAPES).any { player.equipment.contains(it, 1) || player.inventory.contains(it, 1) }

    /** Whether a familiar's special has a scroll [id] to use: in the backpack, or in the store of a cape worn or carried. */
    @JvmStatic
    fun hasScroll(player: Player, id: Int): Boolean = player.inventory.contains(id, 1) || (hasCape(player) && (of(player)[id] ?: 0) > 0)

    /** Uses up one scroll [id] for a special: the backpack's first, then the cape's store. */
    @JvmStatic
    fun useScroll(player: Player, id: Int) {
        if (player.inventory.remove(Item(id))) return
        if (hasCape(player) && take(of(player), id, 1) > 0) refresh(player)
    }

    /** Moves every scroll in the inventory into the store, up to the cap of each. */
    fun fill(player: Player) {
        val store = of(player)
        var moved = 0
        var full = false
        for (item in player.inventory.toArray().filterNotNull().filter { it.id in SCROLLS }) {
            val taken = deposit(store, item.id, item.amount)
            if (taken < item.amount) full = true
            if (taken > 0) {
                player.inventory.remove(Item(item.id, taken))
                moved += taken
            }
        }
        when {
            moved == 0 && !full -> sendMessage(player, "You have no summoning scrolls to store.")
            full -> sendMessage(player, "Your cape holds at most $CAP of each scroll.")
            else -> sendMessage(player, "You store $moved scroll${if (moved == 1) "" else "s"} in your cape.")
        }
        refresh(player)
    }

    /** Stores [amount] of the inventory scroll [id]. */
    fun store(player: Player, id: Int, amount: Int) {
        if (id !in SCROLLS) {
            sendMessage(player, "Your cape only holds summoning scrolls.")
            return
        }
        val taken = deposit(of(player), id, minOf(amount, player.inventory.getAmount(id)))
        if (taken > 0) player.inventory.remove(Item(id, taken))
        else sendMessage(player, "Your cape holds at most $CAP of each scroll.")
        refresh(player)
    }

    /** Withdraws up to [amount] of scroll [id] into the inventory. */
    fun withdraw(player: Player, id: Int, amount: Int) {
        if (!player.inventory.contains(id, 1) && player.inventory.freeSlots() == 0) {
            sendMessage(player, "You don't have enough inventory space.")
            return
        }
        val out = take(of(player), id, amount)
        if (out > 0) player.inventory.add(Item(id, out))
        refresh(player)
    }

    fun check(player: Player) {
        if (of(player).isEmpty()) sendMessage(player, "Your cape holds no scrolls.")
        player.setAttribute(PAGE_ATTR, 0)
        player.setAttribute(OPEN, true)
        player.interfaceManager.open(Component(BOB)).setCloseEvent(CloseEvent { p, _ ->
            p.interfaceManager.closeSingleTab()
            p.removeAttribute(OPEN)
            setInterfaceText(p, "Familiar Inventory", BOB, TITLE)
            true
        })
        setInterfaceText(player, "Summoning cape", BOB, TITLE)
        player.interfaceManager.openSingleTab(Component(BOB_SIDE))
        refresh(player)
    }

    /** One page of the store as the interface shows it: [PAGE] slots, the last a More while more pages follow. */
    fun page(store: Map<Int, Int>, page: Int): List<Item?> {
        val all = store.map { (id, n) -> Item(id, n) }
        val paged = all.size > PAGE
        val per = if (paged) PAGE - 1 else PAGE
        val pages = (all.size + per - 1) / per
        val shown = all.drop((page.coerceIn(0, maxOf(pages - 1, 0))) * per).take(per)
        return List(PAGE) { i -> shown.getOrNull(i) ?: if (paged && i == PAGE - 1) Item(Items.MORE_10165) else null }
    }

    private fun refresh(player: Player) {
        if (!player.getAttribute(OPEN, false)) return
        InterfaceContainer.generateItems(player, player.inventory.toArray(), arrayOf("Examine", "Store-X", "Store-All", "Store-10", "Store-5", "Store-1"), BOB_SIDE, 0, 7, 4, 93)
        InterfaceContainer.generateItems(player, page(of(player), player.getAttribute(PAGE_ATTR, 0)).toTypedArray(), arrayOf("Examine", "Withdraw-X", "Withdraw-All", "Withdraw-10", "Withdraw-5", "Withdraw-1"), BOB, 27, 5, 6, 30)
    }

    fun isOpen(player: Player): Boolean = player.getAttribute(OPEN, false)

    /** A click on the beast of burden interface (671) or its store side (665) while it shows the store; false if it doesn't. */
    fun click(player: Player, iface: Int, opcode: Int, button: Int, slot: Int): Boolean {
        if (!isOpen(player)) return false
        val withdrawing = iface == BOB
        if (withdrawing && button == 29) { // "Take BoB": withdraw everything that fits
            for (id in of(player).keys.toList()) withdraw(player, id, Int.MAX_VALUE)
            return true
        }
        val item = if (withdrawing) page(of(player), player.getAttribute(PAGE_ATTR, 0)).getOrNull(slot)
                   else player.inventory.get(slot)
        item ?: return true
        if (withdrawing && item.id == Items.MORE_10165) {
            val pages = (of(player).size + PAGE - 2) / (PAGE - 1)
            player.setAttribute(PAGE_ATTR, (player.getAttribute(PAGE_ATTR, 0) + 1) % pages)
            refresh(player)
            return true
        }
        fun move(amount: Int) = if (withdrawing) withdraw(player, item.id, amount) else store(player, item.id, amount)
        when (opcode) {
            155 -> move(1)
            196 -> move(5)
            124 -> move(10)
            199 -> move(Int.MAX_VALUE)
            234 -> sendInputDialogue(player, true, "Enter the amount:") { value -> move(value as Int) }
            168 -> sendMessage(player, item.definition.examine)
        }
        return true
    }

    /** The beast of burden interface's clicks while it shows the store; with no store open they fall to BurdenInterfacePlugin. */
    class Interface : InterfaceListener {
        override fun defineInterfaceListeners() {
            for (iface in intArrayOf(BOB, BOB_SIDE)) on(iface) { player, _, opcode, button, slot, _ -> click(player, iface, opcode, button, slot) }
        }
    }

    class Save : PersistPlayer {
        override fun savePlayer(player: Player, save: JSONObject) {
            val store = of(player)
            if (store.isEmpty()) return
            save[SAVE_KEY] = JSONObject().also { o -> store.forEach { (id, n) -> o[id.toString()] = n } }
        }

        override fun parsePlayer(player: Player, data: JSONObject) {
            val saved = data[SAVE_KEY] as? JSONObject ?: return
            val store = of(player)
            for ((id, n) in saved) store[id.toString().toInt()] = n.toString().toInt()
        }
    }
}
