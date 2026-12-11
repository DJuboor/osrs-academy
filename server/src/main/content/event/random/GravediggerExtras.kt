package content.event.random

import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import org.rs09.consts.Scenery

/** The graveyard's small replies from the 2009 article: an axe on its dead trees, anything but a coffin in a grave. */
class GravediggerExtras : InteractionListener {
    private val AXES = GravediggerAxes.IDS

    override fun defineListeners() {
        onUseWith(IntType.SCENERY, AXES, Scenery.DEAD_TREE_12732) { player, _, _ ->
            sendMessage(player, "You don't need any wood. What are you planning on doing, making them a fresh coffin?")
            return@onUseWith true
        }
        onUseAnyWith(IntType.SCENERY, Scenery.GRAVE_12721, Scenery.GRAVE_12722, Scenery.GRAVE_12723, Scenery.GRAVE_12724, Scenery.GRAVE_12725,
            Scenery.GRAVE_12726, Scenery.GRAVE_12727, Scenery.GRAVE_12728, Scenery.GRAVE_12729, Scenery.GRAVE_12730) { player, used, _ ->
            if (used.id in GravediggerNPC.COFFINS) return@onUseAnyWith false
            sendMessage(player, "Burying that here would be very silly.")
            return@onUseAnyWith true
        }
    }
}

object GravediggerAxes {
    val IDS = intArrayOf(
        org.rs09.consts.Items.BRONZE_AXE_1351, org.rs09.consts.Items.IRON_AXE_1349, org.rs09.consts.Items.STEEL_AXE_1353,
        org.rs09.consts.Items.BLACK_AXE_1361, org.rs09.consts.Items.MITHRIL_AXE_1355, org.rs09.consts.Items.ADAMANT_AXE_1357,
        org.rs09.consts.Items.RUNE_AXE_1359, org.rs09.consts.Items.DRAGON_AXE_6739
    )
}
