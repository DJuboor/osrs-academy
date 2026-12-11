package content.skill.construction

import content.data.EnchantedJewellery
import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager.TeleportType

/**
 * OSRS's mounted digsite pendant on the achievement gallery's amulet space (Decoration's MOUNTED_DIGSITE_PENDANT; its loc
 * and icon are server/tools/cache's): Digsite teleports to the pendant's one 530 destination, unlimited.
 */
object MountedDigsitePendant {
    const val LOC = 42031

    fun teleport(player: Player) {
        if (player.isTeleBlocked) sendMessage(player, "A magical force prevents you from teleporting.")
        else player.teleporter.send(EnchantedJewellery.DIGSITE_PENDANT.locations[0], TeleportType.NORMAL)
    }
}

class MountedDigsitePendantListener : InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(MountedDigsitePendant.LOC), IntType.SCENERY, "digsite") { player, _ -> MountedDigsitePendant.teleport(player); true }
    }
}
