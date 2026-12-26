package content.skill.fletching

import core.api.*
import core.game.dialogue.SkillDialogueHandler
import core.game.interaction.Clocks
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items

/**
 * Hunting bolts for the hunters' crossbow: a chisel on a kebbit spike (level 32) or a long kebbit spike (level 42)
 * makes six bolts, as in 2009 (OSRS later raised it to twelve). Leon in Yanille still makes them for a fee.
 */
class KebbitBoltListener : InteractionListener {

    enum class HuntingBolt(val spike: Int, val bolts: Int, val level: Int, val xp: Double) {
        KEBBIT(Items.KEBBIT_SPIKE_10105, Items.KEBBIT_BOLTS_10158, 32, 5.8),
        LONG_KEBBIT(Items.LONG_KEBBIT_SPIKE_10107, Items.LONG_KEBBIT_BOLTS_10159, 42, 7.9);

        companion object {
            fun forSpike(id: Int) = values().firstOrNull { it.spike == id }
        }
    }

    override fun defineListeners() {
        onUseWith(IntType.ITEM, Items.CHISEL_1755, *HuntingBolt.values().map { it.spike }.toIntArray()) { player, _, spike ->
            val bolt = HuntingBolt.forSpike(spike.id) ?: return@onUseWith false
            object : SkillDialogueHandler(player, SkillDialogue.ONE_OPTION, Item(bolt.bolts, PER_SPIKE)) {
                override fun create(amount: Int, index: Int) {
                    if (!canFletch(player, bolt)) return
                    fletch(player, bolt, amount)
                }

                override fun getAll(index: Int): Int = platform.scaling.Batching.held(player, bolt.spike) // academy: noted ones too

                // academy: the Make-X menu greys what can't be made
                override fun recipeOf(index: Int) = content.skill.MakeX.Recipe(Skills.FLETCHING, bolt.level, listOf(Item(bolt.spike)))
            }.open()
            return@onUseWith true
        }
    }

    companion object {
        const val PER_SPIKE = 6
        const val ANIMATION = 5244 // the hunting-bolt fletch (OSRS HUMAN_FLETCHING_HUNTINGBOLTS)
        const val DELAY = 3

        fun canFletch(player: Player, bolt: HuntingBolt): Boolean {
            if (getDynLevel(player, Skills.FLETCHING) < bolt.level) {
                sendDialogue(player, "You need a Fletching level of ${bolt.level} or above to do that.")
                return false
            }
            if (!hasSpaceFor(player, Item(bolt.bolts, PER_SPIKE))) {
                sendDialogue(player, "You do not have enough inventory space.")
                return false
            }
            return true
        }

        fun fletch(player: Player, bolt: HuntingBolt, amount: Int) = SpikeFletch(player, bolt, amount).invoke()
    }

    /** One spike into six bolts per action; stops when out of spikes, space or the level (a boost wearing off). */
    private class SpikeFletch(private val player: Player, private val bolt: HuntingBolt, private val amount: Int) {
        fun invoke() {
            queueScript(player, 0, maker = this) { stage ->
                if (!clockReady(player, Clocks.SKILLING)) return@queueScript keepRunning(player)
                if (!inInventory(player, Items.CHISEL_1755) || !canFletch(player, bolt)) return@queueScript stopExecuting(player)
                if (!platform.scaling.Batching.ready(player, Item(bolt.spike)) || !removeItem(player, Item(bolt.spike))) return@queueScript stopExecuting(player)
                animate(player, ANIMATION)
                addItem(player, bolt.bolts, PER_SPIKE)
                platform.scaling.Batching.process(player, listOf(Item(bolt.spike)), bolt.bolts, PER_SPIKE) // academy: a batch an action from a batch of spikes
                rewardXP(player, Skills.FLETCHING, bolt.xp)
                sendMessage(player, "You fletch $PER_SPIKE ${getItemName(bolt.bolts).lowercase()}.")
                if (stage >= amount - 1 || platform.scaling.Batching.held(player, bolt.spike) < 1) return@queueScript stopExecuting(player)
                return@queueScript delayClock(player, Clocks.SKILLING, DELAY, true)
            }
        }
    }
}
