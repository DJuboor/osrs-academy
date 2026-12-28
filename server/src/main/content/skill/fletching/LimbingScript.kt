package content.skill.fletching

import core.api.*
import core.game.interaction.Clocks
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item

/**
 * The queue script for attaching limbs.
 * @author Ceikry
 * @param player The player
 * @param unfinishedCrossbowCraftInfo info about the unfinished (unstrung) crossbow we're crafting
 * @param amount to create
 */
class LimbingScript(
    private val player: Player,
    private val unfinishedCrossbowCraftInfo: UnfinishedCrossbowCraftInfo,
    private val amount: Int
) {

    private val initialDelay = 1
    private val subsequentDelay = 6

    fun invoke() {
        queueScript(player, initialDelay, maker = this) { stage ->
            if (!clockReady(player, Clocks.SKILLING)) return@queueScript keepRunning(player)

            if (getDynLevel(player, Skills.FLETCHING) < unfinishedCrossbowCraftInfo.level) {
                LimbingListener.sendLevelCheckFailDialog(player, unfinishedCrossbowCraftInfo.level)
                return@queueScript stopExecuting(player) // Check each iteration since dynLevel can change (status effects ending, skill assist session end...)
            }

            if (
                platform.scaling.Batching.ready(player, Item(unfinishedCrossbowCraftInfo.stockItemId), Item(unfinishedCrossbowCraftInfo.limbItemId)) && // academy: a set from noted ones
                removeItemsIfPlayerHasEnough(
                    player,
                    Item(unfinishedCrossbowCraftInfo.stockItemId),
                    Item(unfinishedCrossbowCraftInfo.limbItemId)
                )
            ) {
                addItem(player, unfinishedCrossbowCraftInfo.unstrungCrossbowItemId, 1)
                val sets = 1 + platform.scaling.Batching.process(player, listOf(Item(unfinishedCrossbowCraftInfo.stockItemId), Item(unfinishedCrossbowCraftInfo.limbItemId)), unfinishedCrossbowCraftInfo.unstrungCrossbowItemId, 1) // academy: a batch an action from a batch of sets
                rewardXP(player, Skills.FLETCHING, unfinishedCrossbowCraftInfo.experience)
                content.skill.SkillingTasks.gathered(player, content.skill.Kind.FLETCH, unfinishedCrossbowCraftInfo.unstrungCrossbowItemId, sets, null, unfinishedCrossbowCraftInfo.experience) // academy: the Skilling master's task
                sendMessage(player, "You attach the metal limbs to the stock.")
                animate(player, unfinishedCrossbowCraftInfo.animation)
            } else {
                return@queueScript stopExecuting(player)
            }

            if (stage >= amount - 1) {
                return@queueScript stopExecuting(player)
            }

            return@queueScript delayClock(player, Clocks.SKILLING, subsequentDelay, true)
        }
    }
}