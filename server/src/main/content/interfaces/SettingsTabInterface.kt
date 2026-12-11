package content.interfaces

import core.api.*
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.link.IronmanMode
import org.rs09.consts.Components

class SettingsTabInterface : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(Components.OPTIONS_261) { player, _, _, buttonID, _, _ ->
            when (buttonID) {
                RUN -> if (!content.area.tutisland.TutorialStage.runLocked(player)) player.settings.toggleRun() // academy: not before the tutorial teaches it
                CHAT_EFFECTS -> player.settings.toggleChatEffects()
                SPLIT_PM -> player.settings.toggleSplitPrivateChat()
                MOUSE -> player.settings.toggleMouseButton()
                AID -> restrictForIronman(player, IronmanMode.STANDARD) { player.settings.toggleAcceptAid() }
                HOUSE -> { content.skill.construction.HouseOptions.open(player); openSingleTab(player, Components.POH_HOUSE_OPTIONS_398) } // academy: OSRS's House Options' state
                GRAPHICS -> openInterface(player, Components.GRAPHICS_OPTIONS_742)
                AUDIO -> openInterface(player, Components.SOUND_OPTIONS_743)
                RANDOM_EVENTS -> core.game.system.timer.impl.AntiMacro.toggleOptIn(player) // academy: All Settings' toggle on a world whose random events are off
                content.item.VialSmash.BUTTON -> content.item.VialSmash.toggle(player) // academy: All Settings' Vial smashing
            }
            return@on true
        }
    }

    companion object {
        const val RUN = 3
        const val CHAT_EFFECTS = 4
        const val SPLIT_PM = 5
        const val MOUSE = 6
        const val AID = 7
        const val HOUSE = 8
        const val GRAPHICS = 16
        const val AUDIO = 18
        const val RANDOM_EVENTS = 100 // academy: sent by the academy client's All Settings, no component of the cache's tab
    }
}