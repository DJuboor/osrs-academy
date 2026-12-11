package content.diary

import core.api.addItem
import core.api.removeItem
import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import org.rs09.consts.Items

/** Small pieces of 2009 content the diaries need that the world lacked. */
class DiaryContent : InteractionListener {
    override fun defineListeners() {
        // Karamja's spider on a stick: a spider carcass skewered on a skewer stick or an arrow shaft, then cooked
        onUseWith(IntType.ITEM, Items.SPIDER_CARCASS_6291, Items.SKEWER_STICK_6305, Items.ARROW_SHAFT_52) { player, _, with ->
            val product = if (with.id == Items.SKEWER_STICK_6305) Items.SPIDER_ON_STICK_6293 else Items.SPIDER_ON_SHAFT_6295
            if (removeItem(player, Items.SPIDER_CARCASS_6291) && removeItem(player, with.id)) {
                addItem(player, product)
                sendMessage(player, "You pierce the spider carcass with the ${if (with.id == Items.ARROW_SHAFT_52) "arrow shaft" else "skewer stick"}.")
            }
            return@onUseWith true
        }
    }
}
