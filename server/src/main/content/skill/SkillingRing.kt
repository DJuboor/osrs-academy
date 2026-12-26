package content.skill

import content.data.EnchantedJewellery
import content.item.ItemOps
import content.system.CollectionLog
import core.api.addItemOrDrop
import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.impl.PulseType
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.tools.RandomFunction

/**
 * The gatherer's ring (objs [RINGS], [ETERNAL], new in server/tools/cache Edits.kt NEW_OBJS): the ring of slaying for skilling
 * tasks, bought with skilling points or made as one is (JewelleryCrafting.GATHERERS_RING: the gatherer's gem and a gold bar at a
 * furnace, with Ring bling and Crafting 75). Its Teleport goes to the Skilling master (EnchantedJewellery.GATHERERS_RING: 8 charges,
 * then it turns back into the gatherer's gem); Check and Get new task are the gem's. The harvest gem ([GEM]), Rich pickings'
 * own drop as the eternal gem is the superiors', makes the eternal one the same way, whose teleports use no charge.
 */
object SkillingRing {
    /** (8) to (1). */
    val RINGS = (14725..14732).toList().toIntArray()
    const val ETERNAL = 14733
    const val GEM = 14734
    /** A spent bountiful node or used bumper haul brings a harvest gem 1 in this many times. */
    const val GEM_ONE_IN = 100

    fun teleport(player: Player, ring: Item) {
        val eternal = ring.id == ETERNAL
        if (eternal && platform.scaling.Power.off(player, "The ring")) return
        player.pulseManager.clear(PulseType.STANDARD)
        // the eternal ring goes as a full one that is not replaced
        EnchantedJewellery.GATHERERS_RING.attemptTeleport(player, if (eternal) Item(RINGS[0]) else ring, 0, !eternal, ItemOps.isWorn(player, ring))
    }

    /** Rich pickings paid out (RichPickings.reward): 1 in [oneIn] a harvest gem. */
    fun rollGem(player: Player, oneIn: Int = GEM_ONE_IN) {
        if (!RandomFunction.roll(oneIn)) return
        sendMessage(player, "<col=ffaa00>Something glints among your rich pickings: a harvest gem!</col>")
        addItemOrDrop(player, GEM)
        CollectionLog.obtain(player, GEM)
    }

    class Listener : InteractionListener {
        override fun defineListeners() {
            val all = RINGS + ETERNAL
            on(all, IntType.ITEM, "teleport") { player, node -> teleport(player, node.asItem()); true }
            on(all, IntType.ITEM, "check") { player, _ -> sendMessage(player, SkillingTasks.progress(player)); true }
            on(all, IntType.ITEM, "get new task") { player, _ -> Satchel.newTask(player); true }
        }
    }
}
