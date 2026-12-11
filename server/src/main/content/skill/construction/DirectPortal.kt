package content.skill.construction

import core.api.sendMessage
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.scenery.Scenery
import core.game.world.map.Direction

/**
 * Direct on a portal chamber's portals and portal frames themselves (server/tools/cache gives them the option): the
 * focus's Direct-portal for that one portal, so a chamber whose centrepiece is the portal nexus (which has no option
 * slot left for it) can still point its portals. In building mode, as 530's; the destinations, runes and quest checks
 * are PortalChamberPlugin's.
 */
class DirectPortal : InteractionListener {
    companion object {
        /** The portals (each destination in teak, mahogany and marble) and the three empty frames. */
        val PORTALS = (13615..13638).toList().toIntArray()
    }

    /** Which of its room's portal hotspots (1-3) a built portal stands on, its place turned back by the room's rotation as HouseManager.getHotspot does. */
    private fun portalOf(player: core.game.node.entity.player.Player, portal: Scenery): Int? {
        val room = player.houseManager.getRoom(portal.location) ?: return null
        var x = portal.location.chunkOffsetX
        var y = portal.location.chunkOffsetY
        when (room.rotation) {
            Direction.WEST -> { val t = y; y = 7 - x; x = t }
            Direction.EAST -> { val t = x; x = 7 - y; y = t }
            Direction.SOUTH -> { x = 7 - x; y = 7 - y }
            else -> Unit
        }
        return room.hotspots.firstOrNull { h -> h.hotspot.name.startsWith("PORTAL") && (h.chunkX == x || h.chunkX2 == x) && (h.chunkY == y || h.chunkY2 == y) }
            ?.hotspot?.name?.removePrefix("PORTAL")?.toIntOrNull()
    }

    /** Opens the focus's destination choice for [portal]'s hotspot. */
    fun direct(player: core.game.node.entity.player.Player, portal: Scenery) {
        if (!player.houseManager.isBuildingMode) {
            sendMessage(player, "You can currently only do this in building mode.")
            return
        }
        player.setAttribute("con:dp-id", portalOf(player, portal) ?: return)
        player.dialogueInterpreter.open(394857)
    }

    override fun defineListeners() {
        on(PORTALS, IntType.SCENERY, "direct") { player, node ->
            direct(player, node as Scenery)
            return@on true
        }
    }
}
