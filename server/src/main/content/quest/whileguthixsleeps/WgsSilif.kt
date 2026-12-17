package content.quest.whileguthixsleeps

import content.quest.whileguthixsleeps.WhileGuthixSleeps.Companion as Q
import core.api.*
import core.game.interaction.DestinationFlag
import core.game.interaction.MovementPulse
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders

/**
 * Silif out of his cell, in elite black armour: he goes where the player goes in the catacombs and stays by the maps
 * in the Dark Squall's rooms. A player who leaves the catacombs finds him back in his cell.
 */
class WgsSilif private constructor(private val owner: Player, at: Location) : NPC(W.SILIF_ARMOUR, at) {
    companion object {
        private const val KEY = "wgs:silif"
        private val CATACOMBS = arrayOf(ZoneBorders(2985, 9915, 3071, 10112, 1), ZoneBorders(2985, 9915, 3071, 10112, 2))

        fun of(p: Player): WgsSilif? = getAttribute<WgsSilif?>(p, KEY, null)?.takeIf { it.isActive }

        fun lead(p: Player) {
            if (of(p) != null) return
            val silif = WgsSilif(p, p.location)
            silif.isRespawn = false
            setAttribute(p, KEY, silif)
            silif.init()
            silif.follow()
        }

        /** Back in the Dark Squall's rooms, where Silif was left reading. */
        fun atTheMaps(p: Player) { if (Q.stage(p) == Q.CATACOMBS && Q.flag(p, "silif-map") != 0) lead(p) }
    }

    private fun follow() {
        pulseManager.run(object : MovementPulse(this, owner, DestinationFlag.FOLLOW_ENTITY) {
            override fun pulse(): Boolean = false
        })
    }

    override fun tick() {
        super.tick()
        val inside = owner.isActive && CATACOMBS.any { it.insideBorder(owner.location) }
        if (!inside || Q.stage(owner) != Q.CATACOMBS) {
            if (owner.isActive && Q.stage(owner) == Q.CATACOMBS) sendMessage(owner, "Silif returns to his cell.")
            clear()
            return
        }
        if (Q.flag(owner, "silif-map") != 0) {
            if (location != W.SQUALL_MAPS) { pulseManager.clear(); properties.teleportLocation = W.SQUALL_MAPS }
        } else if (location.z != owner.location.z || !location.withinDistance(owner.location, 12)) {
            properties.teleportLocation = owner.location
            follow()
        }
    }
}

/**
 * The elite black knights, and the dark warriors, rangers and mages with them, take a player in their armour or the
 * Dark Squall's robes for one of theirs. While the quest needs their armour, the first three knights to fall each
 * leave a piece of it.
 */
class EliteBlackKnightBehavior : NPCBehavior(*W.ELITE_KNIGHTS, *W.ELITE_DARK) {
    override fun canSelectTarget(self: NPC, target: Entity): Boolean =
        target !is Player || !(WgsTalk.wearingElite(target) || WgsTalk.wearingSquall(target))

    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        if (self.id !in W.ELITE_KNIGHTS || killer !is Player || Q.stage(killer) != Q.CATACOMBS) return
        val piece = W.ELITE.firstOrNull { Q.flag(killer, "knight-$it") == 0 } ?: return
        Q.setFlag(killer, "knight-$piece")
        drops.add(Item(piece))
    }
}
