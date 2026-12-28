package content.item

import content.data.consumables.Consumables
import core.api.delayAttack
import core.api.getUsedOption
import core.api.getWorldTicks
import core.api.stopExecuting
import core.game.interaction.Clocks
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.GameWorld

class ConsumableListener : InteractionListener {
    override fun defineListeners() {
        on(IntType.ITEM, "eat", "drink", handler = ::handleConsumable)
        on(content.minigame.theatreofblood.Supplies.BANDAGES, IntType.ITEM, "heal", handler = ::handleConsumable) // academy
    }

    private fun handleConsumable(player: Player, node: Node) : Boolean {
        val consumable = Consumables.getConsumableById(node.id) ?: return true

        val item = node as? Item ?: return true
        val food = getUsedOption(player) != "drink"
        val isIgnoreMainClock = consumable.isIgnoreMainClock

        val slot = item.slot
        val id = item.id
        val count = item.amount
        if (food) {
            if (isIgnoreMainClock && player.clocks[Clocks.NEXT_CONSUME] < GameWorld.ticks) {
                consumable.consumable.consume(item, player)
                player.clocks[Clocks.NEXT_CONSUME] = getWorldTicks() + 2
                player.clocks[Clocks.NEXT_EAT] = getWorldTicks() + 2
                delayAttack(player, 3)
            } else if (player.clocks[Clocks.NEXT_CONSUME] < getWorldTicks() && player.clocks[Clocks.NEXT_EAT] < getWorldTicks()) {
                consumable.consumable.consume(item, player)
                player.clocks[Clocks.NEXT_EAT] = getWorldTicks() + 2
                delayAttack(player, 3)
            }
        } else {
            if (isIgnoreMainClock && player.clocks[Clocks.NEXT_CONSUME] < getWorldTicks()) {
                consumable.consumable.consume(item, player)
                player.clocks[Clocks.NEXT_CONSUME] = getWorldTicks() + 1
                player.clocks[Clocks.NEXT_DRINK] = getWorldTicks() + 1
            } else if (player.clocks[Clocks.NEXT_CONSUME] < getWorldTicks() && player.clocks[Clocks.NEXT_DRINK] < getWorldTicks()) {
                consumable.consumable.consume(item, player)
                player.clocks[Clocks.NEXT_DRINK] = getWorldTicks() + 1
            }
        }

        if (!player.isArtificial && slot in 0 until player.inventory.capacity()) {
            val left = player.inventory[slot]
            if (left == null || left.id != id || left.amount < count) {
                val kind = consumable.consumable
                val portions = if (kind is core.game.consumable.Potion || kind is core.game.consumable.Cake) kind.ids.size else 1
                val full = if (portions > 1) kind.ids.first() else id
                player.packetDispatch.sendMessage("academy-supply:$full|$portions|" + if (food) "food" else "drink")
            }
        }
        return true
    }
}
