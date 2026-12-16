package content.skill.crafting

import core.api.*
import core.game.event.ResourceProducedEvent
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import core.game.node.item.Item
import org.rs09.consts.Items

class GlassMakePulse(
        private val player: Player,
        private val product: Int,
        private var amount: Int
) : Pulse() {

    override fun pulse(): Boolean {
        if (amount < 1) return true

        if (!platform.scaling.Batching.ready(player, Item(Items.SODA_ASH_1781), Item(Items.BUCKET_OF_SAND_1783))) { // academy: a set from noted ones
            return true
        }

        animate(player, 3243)
        //Audio unknown (2725?)
        sendMessage(player, "You heat the sand and soda ash in the furnace to make glass.")

        if (removeItem(player, Items.SODA_ASH_1781) && removeItem(player, Items.BUCKET_OF_SAND_1783)) {
            addItem(player, Items.BUCKET_1925)
            addItem(player, Items.MOLTEN_GLASS_1775)
            // academy: a batch an action from a batch of sets, a bucket back for each
            platform.scaling.Batching.give(player, Items.BUCKET_1925, platform.scaling.Batching.process(player, listOf(Item(Items.SODA_ASH_1781), Item(Items.BUCKET_OF_SAND_1783)), Items.MOLTEN_GLASS_1775, 1))
            rewardXP(player, Skills.CRAFTING, 20.0)
            player.dispatch(ResourceProducedEvent(product, amount, player))

        } else return true

        amount--
        delay = 2

        return false
    }
}