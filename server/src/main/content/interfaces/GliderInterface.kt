package content.interfaces

import core.api.submitWorldPulse
import content.travel.GliderPulse
import content.travel.Gliders
import core.game.interaction.InterfaceListener
import org.rs09.consts.Components

class GliderInterface : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(Components.GLIDERMAP_138) { player, _, _, button, _, _ ->
            val glider = Gliders.forId(button) ?: return@on true
            // academy: the Feldip Hills strip opens with One Small Favour
            if (glider == Gliders.LEMANTOLLY_UNDRI && !content.quest.onesmallfavour.OneSmallFavour.unlocked(player)) {
                core.api.sendMessage(player, "The Feldip Hills landing strip isn't finished. Gnormadium Avlafrim is still working on its lights.")
                return@on true
            }
            submitWorldPulse(GliderPulse(1, player, glider))
            return@on true
        }
    }
}
