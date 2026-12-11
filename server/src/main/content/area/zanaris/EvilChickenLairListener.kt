package content.area.zanaris

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.item.Item
import core.game.world.map.Location
import org.rs09.consts.Items
import org.rs09.consts.Scenery

class EvilChickenLairListener: InteractionListener {
    override fun defineListeners() {

        addClimbDest(Location.create(2441, 4381, 0), Location.create(2457, 4380, 0))
        addClimbDest(Location.create(2455, 4380, 0), Location.create(2441, 4381, 0))

        // the shrine (12093) and the lair's portal (12260) are Recipe for Disaster's (RfdSirAmikListeners)
        onUseWith(IntType.SCENERY, Items.ROPE_954, Scenery.TUNNEL_ENTRANCE_12253) { player, _, node ->
            if(removeItem(player, Item(Items.ROPE_954)))
                replaceScenery(node as core.game.node.scenery.Scenery, Scenery.TUNNEL_ENTRANCE_12254, platform.scaling.Scaling.waits(100)) // academy: shuts again after a wait for a person (wait_scale)
            return@onUseWith true
        }
    }
}
