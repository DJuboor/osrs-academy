package content.item

import core.api.addItem
import core.api.inInventory
import core.api.removeItemsIfPlayerHasEnough
import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.item.Item

/**
 * The Omniring (obj 15663, new in server/tools/cache Edits.kt): the Dagannoth Kings' four rings
 * combined, any one used on another while all four are carried. It has the four OSRS imbued rings' bonuses at once:
 * +8 slash (warrior), +8 strength and crush defence (berserker), +8 ranged attack and defence (archers), +8 magic
 * attack and defence (seers), and +8 slash defence (warrior). Untradeable, worn in the ring slot.
 */
object Omniring {
    const val ID = 15663
    val RINGS = intArrayOf(6731, 6733, 6735, 6737) // seers, archers, warrior, berserker

    class Listener : InteractionListener {
        override fun defineListeners() {
            onUseWith(IntType.ITEM, RINGS, *RINGS) { player, _, _ ->
                if (!RINGS.all { inInventory(player, it) }) {
                    sendMessage(player, "You need all four of the Dagannoth Kings' rings to make the Omniring: seers, archers, warrior and berserker.")
                    return@onUseWith true
                }
                if (removeItemsIfPlayerHasEnough(player, *RINGS.map { Item(it) }.toTypedArray())) {
                    addItem(player, ID)
                    sendMessage(player, "The four rings fuse into the Omniring.")
                }
                return@onUseWith true
            }
        }
    }
}
