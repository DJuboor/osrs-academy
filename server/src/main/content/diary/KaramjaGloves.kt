package content.diary

import core.api.inEquipment
import core.api.sendMessage
import core.api.teleport
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.world.map.Location
import org.rs09.consts.Items

/**
 * Karamja gloves 3 (2009): the gem mine under Shilo Village is theirs. Worn, they let you down its ladder; activated or
 * operated, they take you into the mine by its ladder up to the village.
 */
object KaramjaGloves {
    val GEM_MINE: Location = Location(2838, 9387, 0)

    @JvmStatic fun mayEnterGemMine(player: Player): Boolean {
        if (inEquipment(player, Items.KARAMJA_GLOVES_3_11140)) return true
        sendMessage(player, "Only those wearing the Karamja gloves of the hard Karamja diary may enter this mine.")
        return false
    }
}

class KaramjaGlovesListener : InteractionListener {
    override fun defineListeners() {
        on(Items.KARAMJA_GLOVES_3_11140, IntType.ITEM, "activate", "operate") { player, _ ->
            if (teleport(player, KaramjaGloves.GEM_MINE, core.game.node.entity.player.link.TeleportManager.TeleportType.NORMAL)) sendMessage(player, "The gloves take you to the gem mine under Shilo Village.")
            return@on true
        }
    }
}
