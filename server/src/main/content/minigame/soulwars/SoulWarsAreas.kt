package content.minigame.soulwars

import core.api.MapArea
import core.api.closeOverlay
import core.api.sendMessage
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import core.game.world.map.zone.impl.MultiwayCombatZone

/** The camp's two waiting rooms: in one, you wait for the next game in its team's cape. */
class SoulWarsWaitingArea : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> = SoulWarsTeam.values().map { it.waitingRoom }.toTypedArray()

    override fun getRestrictions(): Array<ZoneRestriction> = arrayOf(ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.TELEPORT, ZoneRestriction.CANNON)

    override fun areaEnter(entity: Entity) {
        val player = entity as? Player ?: return
        if (SoulWarsGame.teamOf(player) != null) return
        val team = SoulWarsTeam.values().first { it.waitingRoom.insideBorder(player.location) }
        SoulWarsGame.waiting.getValue(team).add(player)
        SoulWarsGame.wearCape(player, team)
        SoulWarsGame.refresh(player)
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        val player = entity as? Player ?: return
        if (SoulWarsGame.teamOf(player) != null) return // into the game
        SoulWarsGame.waiting.values.forEach { it.remove(player) }
        player.equipment.removeAll(intArrayOf(SoulWars.BLUE_CAPE, SoulWars.RED_CAPE))
        player.removeAttribute("sw:sent")
        closeOverlay(player)
    }
}

/**
 * The battlefield: multi-combat, the two teams against each other, nobody loses anything on death (they rise as ghosts
 * in a graveyard or their base). No teleporting out: the portals in the spawn rooms are the way.
 */
class SoulWarsGameArea : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> {
        MultiwayCombatZone.getInstance().register(SoulWars.BATTLEFIELD)
        return arrayOf(SoulWars.BATTLEFIELD)
    }

    override fun getRestrictions(): Array<ZoneRestriction> = arrayOf(ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.TELEPORT, ZoneRestriction.CANNON)

    override fun areaLeave(entity: Entity, logout: Boolean) {
        val player = entity as? Player ?: return
        if (!logout && SoulWarsGame.teamOf(player) != null && !SoulWars.BATTLEFIELD.insideBorder(player.location)) SoulWarsGame.leave(player)
    }

    override fun isPvpAllowed(entity: Entity, target: Node?, style: CombatStyle?, message: Boolean): Boolean? {
        val attacker = entity as? Player ?: return null
        val mine = SoulWarsGame.teamOf(attacker) ?: return false
        if (SoulWarsGame.isGhost(attacker)) {
            if (message) sendMessage(attacker, "You can't fight while you're a ghost.")
            return false
        }
        val victim = target as? Player ?: return null
        val theirs = SoulWarsGame.teamOf(victim) ?: return false
        if (mine == theirs) {
            if (message) sendMessage(attacker, "You can't attack your own team.")
            return false
        }
        if (SoulWarsGame.isGhost(victim)) return false
        return true
    }

    override fun canStartDeath(entity: Entity, killer: Entity): Boolean? {
        val player = entity as? Player ?: return null
        SoulWarsGame.died(player, killer)
        return null
    }
}

