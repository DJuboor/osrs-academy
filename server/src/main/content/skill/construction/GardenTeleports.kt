package content.skill.construction

import content.interfaces.FairyRingInterface
import content.travel.GnomeSpiritTreeTeleportDialogue
import core.api.openDialogue
import core.api.openInterface
import core.api.teleport
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager.TeleportType
import core.game.world.map.Location
import content.travel.FairyRingLastDestination
import org.rs09.consts.NPCs

/**
 * OSRS's superior garden teleports on its teleport space (Decoration's SPIRIT_TREE, FAIRY_RING and
 * SPIRIT_TREE_FAIRY_RING, each its own entry in the space's menu; locs and icons are server/tools/cache's). The tree travels as the gnomes' spirit trees do; the ring goes to Zanaris, dials a code
 * (as Zanaris' ring) or repeats the last code, with the rings' own checks; the combined piece does both.
 */
object GardenTeleports {
    const val SPIRIT_TREE = 42025
    const val FAIRY_RING = 42026
    const val COMBINED = 42027

    fun travelByTree(player: Player) = openDialogue(player, GnomeSpiritTreeTeleportDialogue(), NPC(NPCs.SPIRIT_TREE_3636))

    /** The rings' own check: the Godfather's permission and, where the world asks for it, a staff of fairy magic. */
    private fun fairyMagic(player: Player): Boolean = content.area.zanaris.FairyMagic.check(player)

    fun zanaris(player: Player) {
        if (fairyMagic(player)) teleport(player, Location.create(2412, 4434, 0), TeleportType.FAIRY_RING)
    }

    fun configure(player: Player) {
        if (fairyMagic(player)) openInterface(player, FairyRingInterface.RINGS_IFACE)
    }
}

class GardenTeleportsListener : InteractionListener {
    override fun defineListeners() {
        on(intArrayOf(GardenTeleports.SPIRIT_TREE), IntType.SCENERY, "travel") { player, _ -> GardenTeleports.travelByTree(player); true }
        on(intArrayOf(GardenTeleports.COMBINED), IntType.SCENERY, "tree") { player, _ -> GardenTeleports.travelByTree(player); true }
        on(intArrayOf(GardenTeleports.FAIRY_RING), IntType.SCENERY, "zanaris") { player, _ -> GardenTeleports.zanaris(player); true }
        on(intArrayOf(GardenTeleports.COMBINED), IntType.SCENERY, "ring-zanaris") { player, _ -> GardenTeleports.zanaris(player); true }
        on(intArrayOf(GardenTeleports.FAIRY_RING), IntType.SCENERY, "configure") { player, _ -> GardenTeleports.configure(player); true }
        on(intArrayOf(GardenTeleports.COMBINED), IntType.SCENERY, "ring-configure") { player, _ -> GardenTeleports.configure(player); true }
        on(intArrayOf(GardenTeleports.FAIRY_RING, GardenTeleports.COMBINED), IntType.SCENERY, "last-destination") { player, _ ->
            FairyRingLastDestination.travel(player)
            true
        }
    }
}
