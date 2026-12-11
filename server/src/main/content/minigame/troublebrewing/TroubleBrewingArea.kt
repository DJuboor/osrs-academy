package content.minigame.troublebrewing

import core.api.MapArea
import core.api.getRegionBorders
import core.api.sendMessage
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import core.game.world.map.zone.ZoneType

/**
 * The walled-off end of Mos Le'Harmless the two stills share. The island's code forbids attacking the other crew
 * (only their property may burn), nobody brings a follower or a cannon, only the tools carried count, and dying here
 * is safe: you wake at your own still with everything you held. A burnt bridge can't be crossed until it is repaired.
 */
class TroubleBrewingArea : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> {
        return arrayOf(getRegionBorders(15150))
    }

    override fun getRestrictions(): Array<ZoneRestriction> =
        arrayOf(ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.FOLLOWERS, ZoneRestriction.CANNON, ZoneRestriction.TOOLBELT, ZoneRestriction.TELEPORT)

    override fun areaEnter(entity: Entity) {
        zone.zoneType = ZoneType.TROUBLE_BREWING.id
        super.areaEnter(entity)
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        val p = entity as? Player ?: return
        if (TroubleBrewing.teamOf(p) != null && !logout && !TroubleBrewing.GAME_AREA.insideBorder(p.location)) TroubleBrewing.leave(p, toLobby = false)
    }

    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        val p = entity as? Player ?: return
        if (TroubleBrewing.bridgeBlocked(location)) {
            p.walkingQueue.reset()
            p.properties.teleportLocation = lastLocation
            sendMessage(p, "The bridge has been burned. You'll have to repair it or find another way round.")
        }
    }

    override fun isPvpAllowed(entity: Entity, target: Node?, style: CombatStyle?, message: Boolean): Boolean? {
        if (target is Player && message && entity is Player) sendMessage(entity, "The code of the island forbids attacking the other crew.")
        return if (target is Player) false else null
    }

    override fun canStartDeath(entity: Entity, killer: Entity): Boolean? {
        val p = entity as? Player ?: return null
        if (TroubleBrewing.teamOf(p) == null) return null
        TroubleBrewing.respawn(p)
        return false
    }
}
