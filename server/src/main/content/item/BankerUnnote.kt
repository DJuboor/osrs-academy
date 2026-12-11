package content.item

import core.api.freeSlots
import core.api.sendMessage
import core.game.node.entity.player.Player
import core.game.node.item.Item

/** OSRS: a noted item used on a banker comes back unnoted, as many as the backpack has room for. */
object BankerUnnote {
    fun unnote(player: Player, used: Item): Boolean {
        if (used.definition.isUnnoted) return false
        val unnoted = used.noteChange
        val have = player.inventory.getAmount(used.id)
        val room = freeSlots(player)
        // Turning in the whole stack frees the note's own slot too.
        val amount = when {
            Item(unnoted).definition.isStackable || have <= room + 1 -> have
            else -> room
        }
        if (amount <= 0) {
            sendMessage(player, "You don't have enough inventory space.")
            return true
        }
        if (player.inventory.remove(Item(used.id, amount))) player.inventory.add(Item(unnoted, amount))
        return true
    }
}
