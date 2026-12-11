package content.area.varrock

import core.api.*
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import org.rs09.consts.Components
import org.rs09.consts.NPCs
import org.rs09.consts.Sounds

class MuseumInterfaceListener : InterfaceListener {
    override fun defineInterfaceListeners() {
        onOpen(Components.VM_MUSEUM_MAP_527) { player, _ ->
            showMapFloor(player, getAttribute(player, "iface:527:floor", "main"))
            removeAttribute(player, "iface:527:floor")
            return@onOpen true
        }

        on(Components.VM_MUSEUM_MAP_527) { player, _, _, buttonID, _, _ ->
            showMapFloor(player, when (buttonID) {
                in mapButtonsToBasement -> "basement"
                in mapButtonsToMainFloor -> "main"
                in mapButtonsToSecondFloor -> "second"
                in mapButtonsToTopFloor -> "top"
                else -> return@on true
            })
            return@on true
        }

        // academy: the Natural History quiz (533) is content.area.varrock.NaturalHistoryListener
    }
    companion object {
        private const val NATURAL_HISTORY_EXAM_533 = 533

        private val mapButtonsToBasement = intArrayOf(41, 186)
        private val mapButtonsToMainFloor = intArrayOf(117, 120, 187, 188)
        private val mapButtonsToSecondFloor = intArrayOf(42, 44, 152, 153)
        private val mapButtonsToTopFloor = intArrayOf(42, 44, 118, 119)

        private fun showMapFloor(player: Player, floor: String) {
            when (floor) {
                "basement" -> {
                    setComponentVisibility(player, Components.VM_MUSEUM_MAP_527, 2, true)
                    setComponentVisibility(player, Components.VM_MUSEUM_MAP_527, 7, false)
                }
                "main" -> {
                    setComponentVisibility(player, Components.VM_MUSEUM_MAP_527, 3, true)
                    setComponentVisibility(player, Components.VM_MUSEUM_MAP_527, 7, true)
                    setComponentVisibility(player, Components.VM_MUSEUM_MAP_527, 2, false)
                }
                "second" -> {
                    setComponentVisibility(player, Components.VM_MUSEUM_MAP_527, 2, true)
                    setComponentVisibility(player, Components.VM_MUSEUM_MAP_527, 5, true)
                    setComponentVisibility(player, Components.VM_MUSEUM_MAP_527, 3, false)
                }
                "top" -> {
                    setComponentVisibility(player, Components.VM_MUSEUM_MAP_527, 3, true)
                    setComponentVisibility(player, Components.VM_MUSEUM_MAP_527, 5, false)
                }
            }
        }
    }
}