package content.area.taverley

import core.api.*
import org.rs09.consts.Items
import org.rs09.consts.Scenery
import core.game.interaction.InteractionListener
import core.game.interaction.IntType

class TaverleyDungeonListeners : InteractionListener {

    val BD_GATE = Scenery.GATE_2623
    val JAIL_DOOR = Scenery.DOOR_31838

    override fun defineListeners() {

        on(BD_GATE, IntType.SCENERY, "open"){ player, node ->
            if(!content.quest.KeyRing.hasKey(player, Items.DUSTY_KEY_1590)){ // academy: or on the steel key ring
                sendMessage(player, "This gate seems to be locked.")
            } else {
                handleAutowalkDoor(player, node.asScenery())
            }
            return@on true
        }


        on(JAIL_DOOR, IntType.SCENERY, "open"){ player, node ->
            // both cells (Velrak's, door at y 9689, and the one north of it, at y 9695) have their door on its own tile's outer edge: a player on the door's row is inside
            if (player.location.y == node.location.y || inInventory(player, Items.JAIL_KEY_1591)) handleAutowalkDoor(player, node.asScenery())
            else sendMessage(player, "This door is locked.")

            return@on true
        }

    }
}