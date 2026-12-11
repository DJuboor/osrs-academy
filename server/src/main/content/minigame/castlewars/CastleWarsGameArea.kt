package content.minigame.castlewars

import core.api.MapArea
import core.api.sendMessage
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import core.game.world.map.zone.ZoneType
import core.game.world.map.zone.impl.MultiwayCombatZone

/**
 * The arena: both castles on every floor and the tunnels under it. Only the two teams fight here, across teams, in
 * multi-combat, and nobody loses anything on death (they respawn in their own castle). The toolbelt sits the game out:
 * the rocks take a pickaxe carried in or the bronze one from the tables, the barricades a real tinderbox.
 */
class CastleWarsGameArea : MapArea {
    companion object {
        val borders = arrayOf(
            ZoneBorders(2368, 3072, 2431, 3135),           // the arena, every plane
            ZoneBorders(2366, 9481, 2432, 9534, 0, true),   // the tunnels (the waiting rooms inside this box are their own area)
        )
    }

    override fun defineAreaBorders(): Array<ZoneBorders> {
        // Castle Wars is multi-combat and NPCs (barricades) block the way, which is what the multiway zone does.
        for (border in borders) MultiwayCombatZone.getInstance().register(border)
        return borders
    }

    override fun getRestrictions(): Array<ZoneRestriction> = arrayOf(ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.TELEPORT, ZoneRestriction.CANNON, ZoneRestriction.TOOLBELT)

    override fun areaEnter(entity: Entity) {
        val player = entity as? Player ?: return
        zone.zoneType = ZoneType.CASTLE_WARS.id
        val team = CastleWarsGame.teamOf(player)
        if (team == null) {
            // Nobody wanders in: the portals are the only way, so anyone else here is staff or a test fixture.
            return
        }
        CastleWarsGame.enterArena(player, team)
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        val player = entity as? Player ?: return
        if (CastleWarsGame.teamOf(player) != null && borders.none { it.insideBorder(player.location) }) CastleWarsGame.leave(player)
    }

    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        (entity as? Player)?.let { CastleWarsGame.step(it, location) }
    }

    override fun isPvpAllowed(entity: Entity, target: Node?, style: CombatStyle?, message: Boolean): Boolean? {
        val attacker = entity as? Player ?: return null
        val victim = target as? Player ?: return null
        val mine = CastleWarsGame.teamOf(attacker) ?: return false
        val theirs = CastleWarsGame.teamOf(victim) ?: return false
        if (mine == theirs) {
            if (message) sendMessage(attacker, "You can't attack your own team.")
            return false
        }
        return true
    }

    override fun canStartDeath(entity: Entity, killer: Entity): Boolean? {
        val player = entity as? Player ?: return null
        CastleWarsGame.carrying(player)?.let { CastleWarsGame.dropFlag(player, it) }
        return null
    }
}
