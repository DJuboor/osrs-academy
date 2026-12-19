package content.area.wilderness

import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction

class CorpAreaController : MapArea, TickListener {
    companion object {
        var activePlayers = ArrayList<Player>()
        var corpBeast: NPC? = null
        var borders = ZoneBorders(2974, 4369, 3007, 4400)
    }

    override fun defineAreaBorders(): Array<ZoneBorders> {
        return arrayOf(borders)
    }

    /** academy: an RL fight's death in the lair ends its episode with nothing dropped (platform.rl.Caves). */
    override fun canStartDeath(entity: Entity, killer: Entity): Boolean? = if (platform.rl.Caves.intercept(entity)) false else null

    override fun getRestrictions(): Array<ZoneRestriction> {
        return arrayOf(ZoneRestriction.GRAVES, ZoneRestriction.RANDOM_EVENTS)
    }

    override fun areaEnter(entity: Entity) {
        if (entity is Player) {
            activePlayers.add(entity)
            if(entity.familiarManager.hasFamiliar()) {
                entity.familiarManager.familiar.call()
            }
        }
        else if (entity is NPC && entity.behavior is CorporealBeastNPC) {
            corpBeast = entity
        }
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity is Player) {
            activePlayers.remove(entity)
        }
    }

    override fun tick() {
        if (activePlayers.size == 0) {
            corpBeast?.let {
                it.skills.lifepoints = it.skills.maximumLifepoints
                val behavior = it.behavior as CorporealBeastNPC
                if (behavior.darkEnergyCore != null) {
                    behavior.darkEnergyCore.clear()
                    behavior.darkEnergyCore = null
                }
            }
        }
    }
}
