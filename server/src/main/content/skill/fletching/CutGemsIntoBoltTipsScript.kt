package content.skill.fletching

import core.api.*
import core.game.interaction.Clocks
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item

/**
 * Represents the queue script for cutting gems into bolt tips
 * @author Ceikry
 * @param player the player.
 * @param gemBoltCraftInfo represents the crafting info for the gem we're cutting.
 * @param left the amount to make.
 */
class CutGemsIntoBoltTipsScript(
    private val player: Player,
    private val gemBoltCraftInfo: GemBoltsCraftInfo,
    private var left: Int
) {

    private val initialDelay = 1
    private val craftDelay = 5
    private val animationDelay = 6

    private var craftingFinished = false

    private fun invokeAnimationLoop() {
        queueScript(player, 0, maker = this) {
            if (craftingFinished) {
                return@queueScript stopExecuting(player)
            }
            animate(player, gemBoltCraftInfo.gemCutAnimationId)
            return@queueScript delayScript(player, animationDelay)
        }
    }

    private fun invokeCraftLoop() {
        queueScript(player, 0, maker = this) {
            if (!clockReady(player, Clocks.SKILLING)) return@queueScript keepRunning(player)

            if (getDynLevel(player, Skills.FLETCHING) < gemBoltCraftInfo.level) {
                craftingFinished = true
                GemBoltListeners.sendGemTipCutLevelCheckFailDialog(player, gemBoltCraftInfo.level)
                return@queueScript stopExecuting(player) // Check each iteration since dynLevel can change (status effects ending, skill assist session end...)
            }

            val amountOfTipsToCraft = gemBoltCraftInfo.tipsPerGem

            platform.scaling.Batching.ready(player, Item(gemBoltCraftInfo.gemItemId)) // academy: a gem from noted ones
            if (removeItem(player, Item(gemBoltCraftInfo.gemItemId))) {
                addItem(player, gemBoltCraftInfo.tipItemId, amountOfTipsToCraft)
                platform.scaling.Batching.process(player, listOf(Item(gemBoltCraftInfo.gemItemId)), gemBoltCraftInfo.tipItemId, amountOfTipsToCraft) // academy: a batch an action from a batch of gems
                rewardXP(player, Skills.FLETCHING, gemBoltCraftInfo.experience)
            } else {
                craftingFinished = true
                return@queueScript stopExecuting(player)
            }

            if (--left <= 0) {
                craftingFinished = true
                return@queueScript stopExecuting(player)
            }

            return@queueScript delayClock(player, Clocks.SKILLING, craftDelay, true)
        }
    }

    fun invoke() {
        queueScript(player, initialDelay, maker = this) {
            if (!craftingFinished) { // academy: the last may be made already when it goes on on the next server (platform.relay.Doing)
                invokeAnimationLoop()
                invokeCraftLoop()
            }
            return@queueScript stopExecuting(player)
        }
    }
}