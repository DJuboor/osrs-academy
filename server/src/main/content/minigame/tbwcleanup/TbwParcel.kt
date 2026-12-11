package content.minigame.tbwcleanup

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * Rionasta's Tai Bwo Wannai Parcel Service: the deposit box, sending to the bank for 10 trading sticks an item (a
 * stack counts as one item). No currency travels: not coins, not trading sticks. The deposit box's own listener asks
 * [handle] first; anywhere outside the village the flag is dropped and the box is the ordinary one.
 */
object TbwParcel {
    private const val ATTR = "tbwcu:parcel"
    const val FEE = 10
    private const val TITLE = 12
    private const val OP_ONE = 155
    private const val OP_FIVE = 196
    private const val OP_TEN = 124
    private const val OP_ALL = 199
    private const val OP_X = 234

    fun open(player: Player) {
        openDepositBox(player)
        setAttribute(player, ATTR, true)
        setInterfaceText(player, "Tai Bwo Wannai Parcel Service", Components.BANK_DEPOSIT_BOX_11, TITLE)
    }

    private fun active(player: Player): Boolean {
        if (!getAttribute(player, ATTR, false)) return false
        if (!inBorders(player, TbwCleanup.VILLAGE)) { removeAttribute(player, ATTR); return false }
        return true
    }

    /** Called first by the deposit box's menu. True when the parcel service took the click. */
    @JvmStatic
    fun handle(player: Player, slot: Int, opcode: Int): Boolean {
        if (!active(player)) return false
        when (opcode) {
            OP_ONE -> send(player, slot, 1)
            OP_FIVE -> send(player, slot, 5)
            OP_TEN -> send(player, slot, 10)
            OP_ALL -> send(player, slot, Int.MAX_VALUE)
            OP_X -> sendInputDialogue(player, true, "Enter amount:") { value -> send(player, slot, (value as? Int) ?: value.toString().toIntOrNull() ?: 0) }
            else -> return false
        }
        return true
    }

    /** The deposit box's beast-of-burden button: the parcel service doesn't carry a familiar's load. */
    @JvmStatic
    fun refusesFamiliar(player: Player): Boolean {
        if (!active(player)) return false
        sendMessage(player, "Rionasta can only send items from your inventory.")
        return true
    }

    private fun send(player: Player, slot: Int, wanted: Int) {
        val item = player.inventory.get(slot) ?: return
        if (item.id == Items.TRADING_STICKS_6306 || item.id == Items.COINS_995) {
            sendMessage(player, "Rionasta won't send currency to your bank.")
            return
        }
        val sticks = amountInInventory(player, Items.TRADING_STICKS_6306)
        if (sticks < FEE) {
            sendMessage(player, "It costs at least 10 trading sticks to use this service. Sorry but you don't have enough.")
            return
        }
        val stackable = item.definition.isStackable
        var count = minOf(wanted, player.inventory.getAmount(item.id))
        if (!stackable) count = minOf(count, sticks / FEE)
        if (count < 1) return
        val before = player.inventory.getAmount(item.id)
        player.bank.addItem(slot, count)
        val moved = before - player.inventory.getAmount(item.id)
        if (moved > 0) removeItem(player, Item(Items.TRADING_STICKS_6306, if (stackable) FEE else FEE * moved))
        player.bank.refreshDepositBoxInterface()
        animate(player, 834)
    }
}
