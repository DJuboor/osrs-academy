package content.interfaces

import core.api.getAttribute
import core.api.removeAttribute
import core.api.setAttribute
import core.api.setVarp
import core.game.node.entity.player.Player

/**
 * A bank tab's icon: 530 draws a tab as its first item; a player can choose any item
 * the tab holds instead. Right-click a tab, Change icon: the bank presets' picker opens over the grid
 * ([BankPresets.VARP_PICKER] = [PICKER] + the tab) with First slot, the default, then the tab's items (the client's
 * AcademyBankPresets). The choice is kept as the item, not the tab's number, so it moves with its tab when tabs are
 * collapsed or dragged: a tab shows the first chosen item it holds, else its first slot. A chosen item gone from the
 * bank (withdrawn with no placeholder left) is forgotten.
 *
 * To the client: [VARP_ICON] + tab - 1 for tabs 1 to [TABS], the icon's item + 1, or 0 for the first slot.
 */
object BankTabIcons {
    const val VARP_ICON = 3502 // 3502..3509
    const val TABS = 8
    /** The picker choosing for bank tab t holds PICKER + t (a preset's is 1-6). */
    const val PICKER = 100
    /** The picker's First slot. */
    const val FIRST_SLOT = BankPresets.PICK_ITEM - 1
    private const val KEY = "/save:academy:bank-tab-icons"

    /** Every icon chosen, by the player or a sort. */
    fun chosen(player: Player): MutableSet<Int> =
        getAttribute(player, KEY, "").split(',').mapNotNull { it.toIntOrNull() }.toMutableSet()

    private fun keep(player: Player, ids: Set<Int>) {
        if (ids.isEmpty()) removeAttribute(player, KEY) else setAttribute(player, KEY, ids.joinToString(","))
    }

    /** [ids] are the chosen icons from now on, and no others. */
    fun choose(player: Player, ids: Set<Int>) { keep(player, ids); send(player) }

    /** The ids in bank tab [tab]'s slots, in order (a placeholder's too). */
    fun items(player: Player, tab: Int): List<Int> {
        val bank = player.bank
        val from = bank.tabStartSlot[tab]
        return (from until from + bank.getItemsInTab(tab)).mapNotNull { bank.get(it)?.id }
    }

    /** Tab [tab]'s chosen icon, or -1 for its first slot. */
    fun icon(player: Player, tab: Int): Int {
        val ids = chosen(player)
        return items(player, tab).firstOrNull { it in ids } ?: -1
    }

    /** The icons to the client, as the bank changes; a chosen item no longer in the bank is forgotten. */
    @JvmStatic fun send(player: Player) {
        val ids = chosen(player)
        if (ids.isNotEmpty() && ids.retainAll(player.bank.toArray().mapNotNull { it?.id }.toSet())) keep(player, ids)
        for (tab in 1..TABS) {
            val v = if (ids.isEmpty()) 0 else icon(player, tab) + 1
            setVarp(player, VARP_ICON + tab - 1, v) // every time: a client keeps the last login's varps, and this login's may not have been sent yet
        }
    }

    /**
     * The icons a sort gives its tabs ([icons]: a bank tab to an item), where the tab holds the item and the player chose none there; the ones the sort
     * before gave ([was]) go. Which were given.
     */
    fun suggest(player: Player, was: Set<Int>, icons: Map<Int, Int>): Set<Int> {
        val ids = chosen(player)
        ids.removeAll(was)
        val given = icons.filter { (tab, item) -> items(player, tab).let { held -> item in held && held.none(ids::contains) } }.values.toSet()
        keep(player, ids + given)
        send(player)
        return given
    }

    /** A tab's Change icon: the picker over the grid, for a tab that holds something. */
    @JvmStatic fun open(player: Player, tab: Int) {
        if (tab in 1..TABS && player.bank.getItemsInTab(tab) > 0) {
            setVarp(player, BankPresets.VARP_PREVIEW, 0)
            setVarp(player, BankPresets.VARP_PICKER, PICKER + tab)
        }
    }

    /** The picker's [choice] for tab [tab]: [FIRST_SLOT], or [BankPresets.PICK_ITEM] + an item the tab holds. */
    fun pick(player: Player, tab: Int, choice: Int) {
        val held = items(player, tab)
        val item = choice - BankPresets.PICK_ITEM
        if (choice != FIRST_SLOT && item !in held) return
        val ids = chosen(player)
        ids.removeAll(held.toSet())
        if (choice != FIRST_SLOT) ids += item
        keep(player, ids)
        setVarp(player, BankPresets.VARP_PICKER, 0)
        send(player)
    }
}
