package content.skill.crafting

import core.api.*
import core.game.event.ResourceProducedEvent
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import org.rs09.consts.Animations
import core.game.node.item.Item
import org.rs09.consts.Items
import org.rs09.consts.Sounds

/**
 * Handles tick-based silver crafting logic.
 *
 * @author vddCore
 */
class SilverCraftingPulse(
    private val player: Player,
    private val product: SilverProduct,
    private val furnace: Scenery,
    private var amount: Int
) : Pulse() {
    override fun pulse(): Boolean {
        if (amount < 1) return true

        if (!inInventory(player, product.requiredItemId) || !platform.scaling.Batching.ready(player, Item(Items.SILVER_BAR_2355))) { // academy: a bar from noted ones
            return true
        }

        animate(player, Animations.HUMAN_FURNACE_SMELTING_3243)
        playAudioNearby(player, Sounds.FURNACE_2725)

        if (removeItem(player, Items.SILVER_BAR_2355, Container.INVENTORY) && addItem(player, product.producedItemId, product.amountProduced)) {
            val sets = 1 + platform.scaling.Batching.process(player, listOf(Item(Items.SILVER_BAR_2355)), product.producedItemId, product.amountProduced) // academy: a batch an action from a batch of bars
            rewardXP(player, Skills.CRAFTING, product.xpReward)
            content.skill.SkillingTasks.gathered(player, content.skill.Kind.MAKE, product.producedItemId, sets, null, product.xpReward) // academy: the Skilling master's task
            player.dispatch(
                ResourceProducedEvent(
                    product.producedItemId,
                    product.amountProduced,
                    furnace,
                    Items.SILVER_BAR_2355
                )
            )
        } else return true

        amount--
        delay = 5

        return false
    }
}