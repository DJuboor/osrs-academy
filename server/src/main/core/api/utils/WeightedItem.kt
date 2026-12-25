package core.api.utils

import core.game.node.item.Item
import core.tools.RandomFunction

class WeightedItem(var id: Int, var minAmt: Int, var maxAmt: Int, var weight: Double, var guaranteed: Boolean = false) {
    fun getItem(): Item {
        return Item(id, amount())
    }

    /** From the least to the most, both given. One amount draws nothing: a fight replayed from its seed goes on as it did. */
    fun amount(): Int = if (minAmt == maxAmt) minAmt else RandomFunction.random(minAmt, maxAmt + 1)
}