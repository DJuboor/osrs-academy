package content.skill.crafting

import core.api.*
import core.game.event.ResourceProducedEvent
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import core.game.node.item.Item
import org.rs09.consts.Items
import org.rs09.consts.Sounds

class GlassCraftingPulse(
        private val player: Player,
        private val product: GlassProduct,
        private var amount: Int
) : Pulse() {

    override fun pulse(): Boolean {
        if (amount < 1) return true

        if (!inInventory(player, Items.GLASSBLOWING_PIPE_1785) || !platform.scaling.Batching.ready(player, Item(Items.MOLTEN_GLASS_1775))) { // academy: glass from noted
            return true
        }

        //Animation is updated on 2 June 2009 - https://runescape.wiki/w/Update:Patch_Notes_(2_June_2009)
        animate(player, 884)
        playAudioNearby(player, Sounds.GLASSBLOWING_2724)
        if (product.producedItemId in intArrayOf(Items.UNPOWERED_ORB_567, Items.OIL_LAMP_4525)) {
            sendMessage(player, "You make an ${product.name.lowercase().replace("_", " ")}.")

        } else sendMessage(player, "You make a ${product.name.lowercase().replace("_", " ")}.")

        if (removeItem(player, Items.MOLTEN_GLASS_1775)) {
            addItem(player, product.producedItemId, product.amount)
            val sets = 1 + platform.scaling.Batching.process(player, listOf(Item(Items.MOLTEN_GLASS_1775)), product.producedItemId, product.amount) // academy: a batch an action from a batch of glass
            rewardXP(player, Skills.CRAFTING, product.experience)
            content.skill.SkillingTasks.gathered(player, content.skill.Kind.MAKE, product.producedItemId, sets, null, product.experience) // academy: the Skilling master's task
            player.dispatch(ResourceProducedEvent(product.producedItemId, product.amount, player))

        } else return true

        amount--
        delay = 3

        return false
    }
}