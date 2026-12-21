package content.skill.construction

import core.api.sendMessage
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery

/**
 * "Last-destination (Edgeville)" on the menus of a house's portal nexus and jewellery box: the place each last sent the
 * player to, while the house they stand in still offers it. Both use every option the cache has room for, so it takes
 * the place of Remove, which works only in building mode: the client (AcademyHouseTeleport) names it from varp [VARP].
 */
object HouseLastTeleport {
    /** The nexus destination's id in the low byte, and above it 1 + the box's place in [PLACES]; 0 for none, and for both in building mode. */
    const val VARP = 3570

    /** Every place a jewellery box can hold, in the ornate box's order (the client's names for them). */
    val PLACES: List<String> by lazy { JewelleryBox.held(JewelleryBox.ORNATE).map { it.name } }

    fun value(player: Player): Int {
        if (Poh.houseAt(player)?.isBuildingMode == true) return 0
        val nexus = PortalNexus.last(player, PortalNexus.CRYSTALLINE)?.id ?: 0
        val box = JewelleryBox.last(player, JewelleryBox.ORNATE)?.let { PLACES.indexOf(it.name) + 1 } ?: 0
        return nexus or (box shl 8)
    }

    fun send(player: Player) = setVarp(player, VARP, value(player))

    /** Remove outside building mode ([BuildOptionPlugin]): the nexus' or box's last destination; false for any other furniture. */
    @JvmStatic fun travel(player: Player, furniture: Scenery): Boolean {
        val id = furniture.id
        when (id) {
            in JewelleryBox.BOXES -> JewelleryBox.last(player, id)?.let { JewelleryBox.teleport(player, it); return true }
            PortalNexus.MARBLE, PortalNexus.GILDED, PortalNexus.CRYSTALLINE -> PortalNexus.last(player, id)?.let { PortalNexus.teleport(player, it); return true }
            else -> return false
        }
        if (value(player) == 0) return false
        sendMessage(player, "Your last destination isn't one this offers.")
        return true
    }
}
