package content.minigame.castlewars

import core.api.sendMessage
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.AbstractNPC
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.plugin.Initializable

/** A barricade: an NPC that stands still, blocks the tile, and only the other team can knock down. */
@Initializable
class CastleWarsBarricade(id: Int = 0, location: Location? = null) : AbstractNPC(id, location) {
    override fun construct(id: Int, location: Location, vararg objects: Any): AbstractNPC = CastleWarsBarricade(id, location)

    override fun getIds(): IntArray = CastleWars.barricades

    override fun init() {
        super.init()
        isWalks = false
        isRespawn = false
        properties.isRetaliating = false
    }

    override fun shouldPreventStacking(mover: Entity): Boolean = true

    override fun isAttackable(entity: Entity, style: CombatStyle, message: Boolean): Boolean {
        val player = entity as? Player ?: return false
        val team = CastleWarsGame.teamOf(player) ?: return false
        if (team.barricade == originalId || (id == CastleWars.burningBarricade && team.barricade == originalId)) {
            if (message) sendMessage(player, "You can't attack your own team's barricade.")
            return false
        }
        return super.isAttackable(entity, style, message)
    }

    override fun finalizeDeath(killer: Entity?) {
        CastleWarsListeners.destroyBarricade(this)
    }

    companion object {
        fun spawn(team: CastleWarsTeam, location: Location): NPC {
            val barricade = CastleWarsBarricade(team.barricade, location)
            barricade.init()
            return barricade
        }
    }
}
