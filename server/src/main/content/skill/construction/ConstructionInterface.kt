package content.skill.construction

import content.skill.construction.WorkbenchListeners
import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.interaction.InterfaceListener
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.tools.Log
import org.rs09.consts.Components
import org.rs09.consts.Scenery as SceneryObj

/**
 * Handles three interfaces related to the Construction skill, namely those which allow a player to build decorations,
 * toggle building mode/expel guests, and select a room to add to the POH.
 * @author Bishop
 */

class ConstructionInterface : InterfaceListener {

    companion object {
        const val ATTRIBUTE_HOTSPOT                  = "con:hotspot"
        const val ATTRIBUTE_HOTSPOT_OBJ              = "con:hsobject"
        private const val DECO_BUTTON_BUILD          = 132
        private const val HOUSE_BUTTON_BUILDMODE_ON  = 14
        private const val HOUSE_BUTTON_BUILDMODE_OFF = 1
        private const val HOUSE_BUTTON_EXPEL_GUESTS  = 15
        private const val HOUSE_BUTTON_LEAVE_HOUSE   = 13

        // academy: the 530 room menu's 21 buttons in order. It has no dungeon pit, so its 21st button (the treasure room) took
        // the pit's ordinal, whose chunk is a roof with no doors: "There's no space to build this room" wherever you stood
        val MENU_ROOMS = RoomProperties.values().take(20) + RoomProperties.TREASURE_ROOM +
            listOf(RoomProperties.SUPERIOR_GARDEN, RoomProperties.ACHIEVEMENT_GALLERY, RoomProperties.MENAGERIE) // academy: server/tools/cache IF_COPIES' rows
        // academy: each room's button, in MENU_ROOMS' order: 160-180 for 530's, then the added rows' (server/tools/cache IF_COPIES)
        val MENU_BUTTONS = (160..180).toList() + listOf(193, 197, 201)

        // Register furniture here when it is only obtainable by upgrading, to send the correct rejection message.
        /** Whether [deco] can be built from the menu: an upgrade-only piece only by upgrading, except under
         *  free_construction (Express), where every tier is built outright (else the best version
         *  could not be built without building the lowest and upgrading). */
        fun buildable(deco: Decoration) = deco !in upgradeOnly || platform.scaling.Scaling.freeConstruction

        private val upgradeOnly = arrayOf(
            Decoration.WORKBENCH_WITH_VICE,
            Decoration.WORKBENCH_WITH_LATHE,
            Decoration.GILDED_PORTAL_NEXUS, // academy: the portal nexus's tiers are upgrades (content.skill.construction.PortalNexus)
            Decoration.CRYSTALLINE_PORTAL_NEXUS,
        )
    }

    override fun defineInterfaceListeners() {
        /**
         * Handles the interface for selecting a decoration to build.
         */
        on(Components.POH_DECORATION_396) { player, _, _, buttonID, slot, _ ->
            when (buttonID) {
                DECO_BUTTON_BUILD -> {
                    val hotspot = getAttribute<Hotspot?>(player, ATTRIBUTE_HOTSPOT, null)
                    val hotspotObj = getAttribute<Scenery?>(player, ATTRIBUTE_HOTSPOT_OBJ, null)
                    val flatpackMode = getAttribute(player, WorkbenchListeners.ATTRIBUTE_FLATPACK_MODE, false)
                    if (!flatpackMode) {
                        closeInterface(player)
                    }
                    if ((hotspot == null || hotspotObj == null) && !flatpackMode) {
                        log(this.javaClass, Log.ERR, "Failed building decoration $hotspot : $hotspotObj")
                        return@on false
                    }
                    // Translates slot data to index data, as slots are not in order of level requirement in the interface, but decoration data is organized that way
                    val decoIndex = (if (slot % 2 != 0) 4 else 0) + (slot shr 1)
                    val buildHotspot = if (flatpackMode) {
                        getAttribute<BuildHotspot?>(player, WorkbenchListeners.ATTRIBUTE_WORKBENCH_SELECTION, null)?: return@on false
                    } else {
                        hotspot!!.hotspot
                    }
                    val menu = BuildingUtils.menu(player, buildHotspot) // academy: the chapel altar's seven of eight
                    if (decoIndex >= menu.size) {
                        return@on false
                    }
                    val deco = menu[decoIndex]
                    if (!flatpackMode && content.skill.construction.Tiers.pick(player, hotspotObj!!, deco)) return@on true // academy: a pool's, pet house's or jewellery box's Upgrade menu
                    if (!player.isAdmin) {
                        if (getDynLevel(player, Skills.CONSTRUCTION) + content.quest.eyesofglouphrie.CrystalSaw.bonus(player, deco.tools) < deco.level) { // academy: the crystal saw's three levels
                            closeInterface(player)
                            sendMessage(player, "You need to have a Construction level of ${deco.level} to build that.")
                            return@on true
                        }
                        if (!ZarosianAltar.mayBuild(player, deco)) return@on true // academy: The Temple at Senntisten first
                        if (!buildable(deco)) {
                            closeInterface(player)
                            sendMessage(player, "That can only be built by upgrading the previous piece of furniture.")
                            return@on true
                        }
                        if (!platform.scaling.Scaling.freeConstruction && !player.inventory.containsItems(*deco.items)) { // No clean ContentAPI substitute for this; academy: free_construction
                            closeInterface(player)
                            if (deco.items.none { platform.scaling.Batching.refuse(player, it.id) }) sendMessage(player, "You don't have the right materials.") // academy: planks held only as notes
                            return@on true
                        }
                        for (tool in deco.tools) {
                            if (tool == BuildingUtils.WATERING_CAN) {
                                var hasWaterInCan = false
                                for (i in 0..8) {
                                    if (inInventory(player, tool - i)) {
                                        hasWaterInCan = true
                                        break
                                    }
                                }
                                if (!hasWaterInCan) {
                                    sendMessage(player, "You need a watering can to plant this.")
                                    return@on true
                                }
                                continue
                            }
                            if (!inInventory(player, tool) && !content.quest.eyesofglouphrie.CrystalSaw.stands(player, tool)) { // academy: the crystal saw is a saw
                                closeInterface(player)
                                sendMessage(player, "You need a ${ItemDefinition.forId(tool).name} to build this.")
                                return@on true
                            }
                        }
                        content.quest.eyesofglouphrie.CrystalSaw.spend(player, deco.tools, deco.level) // academy: a build that needed the crystal saw's levels spends a charge
                        if (flatpackMode && WorkbenchListeners.getBenchLevel(getAttribute(player, WorkbenchListeners.ATTRIBUTE_WORKBENCH_ID, SceneryObj.WORKBENCH_13704)) < deco.level) {
                            closeInterface(player)
                            sendMessage(player, "You cannot make this with this workbench.") // TODO: Find authentic text
                            return@on true
                        }
                    }
                    if (flatpackMode) {
                        WorkbenchListeners.produceFlatpack(player, deco)
                    } else {
                        BuildingUtils.buildDecoration(player, hotspot, deco, hotspotObj)
                    }
                    return@on true
                }
                else -> return@on false
            }
        }

        /**
         * Handles the interface for managing building mode and POH guests.
         */
        on(Components.POH_HOUSE_OPTIONS_398) { player, _, _, buttonID, _, _ ->
            when (buttonID) {
                HOUSE_BUTTON_BUILDMODE_ON -> {
                    player.houseManager.toggleBuildingMode(player, true)
                    return@on true
                }
                HOUSE_BUTTON_BUILDMODE_OFF -> {
                    player.houseManager.toggleBuildingMode(player, false)
                    return@on true
                }
                HOUSE_BUTTON_EXPEL_GUESTS -> {
                    player.houseManager.expelGuests(player)
                    return@on true
                }
                HOUSE_BUTTON_LEAVE_HOUSE -> {
                    if (!player.houseManager.isInHouse(player)) {
                        sendMessage(player, "You can't do this outside of your house.")
                        return@on true
                    }
                    HouseManager.leave(player)
                    return@on true
                }
                else -> return@on content.skill.construction.HouseOptions.button(player, buttonID) // academy: OSRS's House Options' own buttons
            }
        }

        /**
         * Handles the interface for selecting a new room to add to a POH.
         */
        on(Components.POH_ROOMS_402) { player, _, _, buttonID, _, _ ->
            val index = MENU_BUTTONS.indexOf(buttonID) // academy: the added rooms' buttons follow on from 530's
            if (index > -1 && index < MENU_ROOMS.size) {
                if (HouseViewer.buildingAt(player) != null) HouseViewer.build(player, MENU_ROOMS[index]) // academy: the house viewer's Build room
                else player.dialogueInterpreter.open("con:room", MENU_ROOMS[index]) // ContentAPI impl won't work for this
            }
            return@on true
        }
    }
}