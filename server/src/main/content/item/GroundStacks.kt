package content.item

import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager

/**
 * Build 530 sends a ground stack's size in 16 bits (ConstructGroundItem), so the client shows 65,535 for anything
 * bigger. Examining the item says what the pile in view really holds.
 */
object GroundStacks {
    /** The line for the biggest pile of [id] over 65,535 that [player] can see, or null. */
    @JvmStatic fun examine(player: Player, id: Int): String? {
        val pile = GroundItemManager.getItems().filter {
            it.id == id && it.amount > 65535 && !it.isRemoved && it.location.z == player.location.z &&
                it.location.withinDistance(player.location, 15) && (!it.isPrivate || it.droppedBy(player))
        }.maxByOrNull { it.amount } ?: return null
        return "The pile on the ground holds ${"%,d".format(java.util.Locale.US, pile.amount)}."
    }
}
