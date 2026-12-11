package content.skill.construction

import content.skill.construction.Decoration
import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.world.map.RegionManager

/** The dining room's bell-pulls: ringing one calls the owner's servant to their side, as in 530. */
class BellPullListener : InteractionListener {
    override fun defineListeners() {
        val pulls = intArrayOf(Decoration.ROPE_PULL.objectId, Decoration.BELL_PULL.objectId, Decoration.FANCY_BELL_PULL.objectId)
        on(pulls, IntType.SCENERY, "ring") { player, _ ->
            ring(player)
            return@on true
        }
    }

    companion object {
        fun ring(player: Player) {
            val house = player.houseManager
            if (!house.isInHouse(player)) {
                sendMessage(player, "Only the owner of the house can summon its servant.")
                return
            }
            val servant = house.servant
            if (servant == null || !servant.isActive) {
                sendMessage(player, "The house has no servant.")
                return
            }
            if (servant.isInvisible) {
                sendMessage(player, "Your servant is still out on an errand.")
                return
            }
            servant.pulseManager.clear()
            servant.properties.teleportLocation = RegionManager.getSpawnLocation(player, servant) ?: player.location
            player.dialogueInterpreter.open(servant.id, servant)
        }
    }
}
