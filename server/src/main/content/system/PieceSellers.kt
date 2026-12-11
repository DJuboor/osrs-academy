package content.system

import core.ServerConstants
import core.api.addDialogueAction
import core.api.addItem
import core.api.amountInInventory
import core.api.freeSlots
import core.api.removeItem
import core.api.sendDialogueOptions
import core.api.sendMessage
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.item.Item
import content.system.CollectionLog
import org.rs09.consts.Items

/**
 * Rewards whose own source this world lacks, sold a piece at a time for coins by the person 2009 ties them to
 * from a list in the chatbox after their dialogue: Thessalia sells the random event costumes for
 * [COSTUME_PRICE] a piece on a world whose random events are off ([costumesOnSale]); 2009's Thessalia swapped the frog
 * token for the frog mask and royal clothes. Each price is a sink: nothing here alchs, sells or trades for as much.
 */
object PieceSellers {
    const val COSTUME_PRICE = 25_000

    /** Mime, camo, lederhosen, the frog mask and royal clothes, the zombie outfit. */
    val COSTUMES: List<Pair<Int, Int>> = listOf(3057, 3058, 3059, 3060, 3061, 6654, 6655, 6656, 6180, 6181, 6182,
        6188, 6184, 6185, 6186, 6187, 7592, 7593, 7594, 7595, 7596).map { it to COSTUME_PRICE }

    @JvmStatic fun costumesOnSale(): Boolean = !ServerConstants.RANDOM_EVENTS

    private const val PER_PAGE = 4

    /** Lists [stock] from [page], four to a page, and sells the one chosen. */
    @JvmStatic @JvmOverloads
    fun open(player: Player, stock: List<Pair<Int, Int>>, page: Int = 0) {
        val pages = (stock.size + PER_PAGE - 1) / PER_PAGE
        val shown = stock.drop(page * PER_PAGE).take(PER_PAGE)
        val options = shown.map { (id, price) -> "${ItemDefinition.forId(id).name} (${"%,d".format(price)} coins)" } +
            if (pages > 1) listOf("More...") else listOf("Never mind.")
        sendDialogueOptions(player, "Buy which piece?", *options.toTypedArray())
        addDialogueAction(player) { p, button ->
            val choice = button - 2 // the first option's button is 2
            when {
                choice in shown.indices -> sell(p, shown[choice].first, shown[choice].second)
                choice == shown.size && pages > 1 -> open(p, stock, (page + 1) % pages)
            }
        }
    }

    /** Sells one [item] for [price] coins from the pack. True when sold. */
    @JvmStatic
    fun sell(player: Player, item: Int, price: Int): Boolean {
        val name = ItemDefinition.forId(item).name.lowercase()
        if (amountInInventory(player, Items.COINS_995) < price) {
            sendMessage(player, "You need ${"%,d".format(price)} coins for the $name.")
            return false
        }
        if (freeSlots(player) < 1 && amountInInventory(player, Items.COINS_995) != price) {
            sendMessage(player, "You don't have room for the $name.")
            return false
        }
        if (!removeItem(player, Item(Items.COINS_995, price))) return false
        addItem(player, item)
        CollectionLog.obtain(player, item)
        sendMessage(player, "You buy the $name for ${"%,d".format(price)} coins.")
        return true
    }
}
