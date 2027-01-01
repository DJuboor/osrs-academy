package content.area.lumbridge

import core.ServerConstants
import core.api.getUsedOption
import core.api.openBankAccount
import core.api.sendMessage
import org.rs09.consts.Scenery
import core.game.interaction.InteractionListener
import core.game.interaction.IntType

/**
 * Handles the culino chest options.
 * @author Ceikry
 */
class CulinoChestListener : InteractionListener {
    companion object {
        private const val CULINO_CHEST = Scenery.CHEST_12309
    }

    override fun defineListeners() {
        on(CULINO_CHEST, IntType.SCENERY, "buy-items", "buy-food"){ player, _ ->
            if (CulinomancerShop.tier(player) == 0) { // academy: nothing to sell before Recipe for Disaster's first part (or 18 quest points)
                sendMessage(player, "The chest is locked.")
                return@on true
            }
            CulinomancerShop.openShop(player, food = getUsedOption(player).lowercase() == "buy-food")
            return@on true
        }

        on(CULINO_CHEST, IntType.SCENERY, "bank"){ player, _ ->
            if (ServerConstants.RFD_CHEST_NEEDS_QUEST && CulinomancerShop.tier(player) == 0) { // academy: no bank here either, as in OSRS
                sendMessage(player, "The chest is locked.")
                return@on true
            }
            openBankAccount(player)
            return@on true
        }
    }
}