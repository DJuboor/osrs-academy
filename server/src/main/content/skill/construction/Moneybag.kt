package content.skill.construction

import content.skill.construction.Servant
import core.api.addDialogueAction
import core.api.addItem
import core.api.amountInInventory
import core.api.getAttribute
import core.api.removeItem
import core.api.sendDialogue
import core.api.sendDialogueOptions
import core.api.sendInputDialogue
import core.api.sendMessage
import core.api.setAttribute
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import org.rs09.consts.Items

/**
 * OSRS's servant's money bag, on the bedroom's corner (clock) space as OSRS's: it holds up to 3,000,000 coins, put in
 * 100 at a time, and the servant takes its wage from it every eight jobs. Every bag in the house holds the same coins
 * (the owner's, saved). Use opens it; coins used on it go in.
 */
object Moneybag {
    const val BAG = 42043
    const val MAX = 3_000_000
    private const val COINS = "/save:academy:poh-moneybag"

    fun coins(player: Player): Int = getAttribute(player, COINS, 0)

    /** Puts up to [amount] coins from the backpack in, rounded down to the hundred and capped at [MAX]; how many went in. */
    fun deposit(player: Player, amount: Int): Int {
        val n = minOf(amount, amountInInventory(player, Items.COINS_995), MAX - coins(player)) / 100 * 100
        if (n <= 0 || !removeItem(player, Item(Items.COINS_995, n))) return 0
        setAttribute(player, COINS, coins(player) + n)
        platform.live.EconomyWatch.passed(player, Items.COINS_995, -n.toLong())
        return n
    }

    fun withdraw(player: Player, amount: Int): Int {
        val n = minOf(amount, coins(player))
        if (n <= 0 || !addItem(player, Items.COINS_995, n)) return 0
        setAttribute(player, COINS, coins(player) - n)
        platform.live.EconomyWatch.passed(player, Items.COINS_995, n.toLong())
        return n
    }

    /**
     * Whether the servant may work: under eight unpaid jobs, or paid from the bag now. If neither, it leaves the
     * owner's service, as the hire dialogue has it do.
     */
    @JvmStatic fun wagesPaid(player: Player, servant: Servant): Boolean {
        if (servant.uses < 8) return true
        val wage = servant.type.cost
        if (coins(player) >= wage) {
            setAttribute(player, COINS, coins(player) - wage)
            platform.market.CoinFlow.outOf(player, "servants", wage.toLong())
            platform.live.EconomyWatch.passed(player, Items.COINS_995, wage.toLong()) // out of the bag to be paid
            servant.uses = 0
            sendMessage(player, "Your servant takes $wage coins from the money bag as wages.")
            return true
        }
        return false
    }

    /** The servant leaving for want of wages (HouseServantDialogue's own way). */
    fun dismiss(player: Player, servant: Servant) {
        sendMessage(player, "<col=CC0000>The servant has left your service due to a lack of payment.</col>")
        servant.item?.amount = 0
        servant.uses = 0
        servant.clear()
        servant.location = Location(0, 0)
        player.houseManager.servant = null
    }

    fun open(player: Player) {
        sendDialogueOptions(player, "The bag holds ${"%,d".format(coins(player))} coins.", "Deposit coins", "Withdraw coins", "Cancel")
        addDialogueAction(player) { p, button ->
            when (button) {
                2 -> sendInputDialogue(p, true, "How many coins? (100 at a time)") { value ->
                    val n = deposit(p, (value as? Int) ?: value.toString().toIntOrNull() ?: 0)
                    sendDialogue(p, if (n > 0) "You put ${"%,d".format(n)} coins in the bag." else "The bag takes coins 100 at a time, up to 3,000,000.")
                }
                3 -> sendInputDialogue(p, true, "How many coins?") { value ->
                    val n = withdraw(p, (value as? Int) ?: value.toString().toIntOrNull() ?: 0)
                    if (n > 0) sendDialogue(p, "You take ${"%,d".format(n)} coins from the bag.")
                }
            }
        }
    }
}

class MoneybagListener : InteractionListener {
    override fun defineListeners() {
        on(Moneybag.BAG, IntType.SCENERY, "use") { player, _ ->
            if (Poh.houseAt(player)?.let { Poh.isOwner(player, it) } != true) {
                sendMessage(player, "This isn't your money bag.")
                return@on true
            }
            Moneybag.open(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.COINS_995, Moneybag.BAG) { player, _, _ ->
            if (Poh.houseAt(player)?.let { Poh.isOwner(player, it) } != true) return@onUseWith false
            val n = Moneybag.deposit(player, amountInInventory(player, Items.COINS_995))
            sendMessage(player, if (n > 0) "You put ${"%,d".format(n)} coins in the bag; it holds ${"%,d".format(Moneybag.coins(player))}." else "The bag takes coins 100 at a time, up to 3,000,000.")
            return@onUseWith true
        }
    }
}
