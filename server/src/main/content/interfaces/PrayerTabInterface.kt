package content.interfaces

import core.game.interaction.InterfaceListener
import core.game.node.entity.player.link.prayer.PrayerType
import content.skill.prayer.QuickPrayers // academy
import org.rs09.consts.Components

class PrayerTabInterface : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(Components.PRAYER_271) { player, _, _, buttonID, _, _ ->
            if (buttonID == content.skill.prayer.AncientCurses.BUTTON_STATS) return@on true.also { content.skill.prayer.AncientCurses.toggleStatBar(player) } // academy
            val prayer = PrayerType.get(buttonID) ?: return@on true
            if (QuickPrayers.inSetup(player)) return@on QuickPrayers.select(player, prayer) // academy: quick-prayer setup chooses instead
            return@on player.prayer.toggle(prayer)
        }
    }
}