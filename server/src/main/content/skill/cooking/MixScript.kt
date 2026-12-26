package content.skill.cooking

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items

class MixScript(
    private val player: Player,
    private val used: Item,
    private val with: Item,
    private val product: Int,
    private val sets: Int,
    private val level: Int,
    private val experience: Double,
    private val message: String,
    private val failMessage: String
) {

    companion object {
        /** The mix no batch is made of: sliced by the batch, a mushroom potato made of bought mushrooms earns more than the
         *  money-making guide's Cooking (EconomyLoopsTest). */
        const val ONE_AT_A_TIME = Items.SLICED_MUSHROOMS_7080
    }

    private val delay = 2

    fun invoke() {
        queueScript(player, delay, maker = this) { stage -> Int
            if (getDynLevel(player, Skills.COOKING) < level) {
                sendDialogue(player, failMessage)
                return@queueScript stopExecuting(player)
            }

            if (!mix()) return@queueScript stopExecuting(player)

            if (stage >= sets - 1) {
                return@queueScript stopExecuting(player)
            }

            return@queueScript delayScript(player, delay)
        }
    }

    /** academy: one action: its own set, from noted ones where it is short, then a batch from a batch of sets; false when a set is not there. */
    fun mix(): Boolean {
        if (!platform.scaling.Batching.ready(player, used, with) || !removeItem(player, used) || !removeItem(player, with)) return false
        sendMessage(player, message)
        rewardXP(player, Skills.COOKING, experience)
        addItem(player, product)
        val containers = listOf(used.id, with.id).mapNotNull(::containerOf)
        for (container in containers) addItem(player, container)
        if (product != ONE_AT_A_TIME) platform.scaling.Batching.processBatch(player, listOf(used, with), product, 1, byproduct = containers.firstOrNull() ?: -1)
        return true
    }
}

/** What [ingredient] was carried in, given back when it is mixed. */
private fun containerOf(ingredient: Int): Int? = when (ingredient) {
    Items.BUCKET_OF_WATER_1929, Items.COMPOST_6032 -> Items.BUCKET_1925
    Items.FRIED_MUSHROOMS_7082 -> Items.BOWL_1923
    else -> null
}