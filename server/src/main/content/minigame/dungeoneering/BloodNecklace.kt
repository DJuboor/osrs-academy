package content.minigame.dungeoneering

import core.api.EquipmentSlot
import core.api.getStatLevel
import core.api.heal
import core.api.submitWorldPulse
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import core.game.world.map.RegionManager

/**
 * The blood necklace (an Edimmu's drop, 2010-2011): every 15 seconds it hits each monster standing next to its wearer
 * that is fighting a player, and heals the wearer by what it dealt (the 2011 wiki: "dealing 40 (or less depending on
 * Combat/Constitution level) damage to all enemies directly adjacent ... any damage dealt this way will heal the player
 * by the same amount"). 530's hits are a tenth of 2011's life points, so 4, scaled down by Hitpoints below 91 (2012:
 * "doing maximum damage at 91 Constitution").
 */
object BloodNecklace {
    /** Ours, and its (b) copy: 601's 17291 and 15834. */
    val IDS = setOf(Dg.obj(17291), Dg.obj(15834))
    const val TICKS = 25
    const val MAX = 4

    /** Runs for [d] while anyone is on the floor. */
    fun start(d: Dungeon) = submitWorldPulse(object : Pulse(TICKS) {
        override fun pulse(): Boolean {
            if (d.players.isEmpty()) return true
            d.players.toList().forEach { pulse(it) }
            return false
        }
    })

    /** One go of the necklace [p] wears, if any: the life points it took. */
    fun pulse(p: Player): Int {
        if (p.equipment[EquipmentSlot.NECK.ordinal]?.id !in IDS || p.skills.lifepoints <= 0) return 0
        val hit = maxOf(1, MAX * minOf(getStatLevel(p, Skills.HITPOINTS), 91) / 91)
        var took = 0
        for (npc in RegionManager.getLocalNPCs(p.location, 6)) {
            if (!adjacent(p, npc) || npc.properties.combatPulse.getVictim() !is Player || npc.skills.lifepoints <= 0) continue
            val dealt = minOf(hit, npc.skills.lifepoints)
            npc.impactHandler.manualHit(p, dealt, ImpactHandler.HitsplatType.NORMAL)
            took += dealt
        }
        if (took > 0) heal(p, took)
        return took
    }

    /** [p] stands on a tile touching [npc]'s, diagonals too. */
    private fun adjacent(p: Player, npc: NPC): Boolean {
        val dx = p.location.x - npc.location.x; val dy = p.location.y - npc.location.y
        return p.location.z == npc.location.z && dx in -1..npc.size() && dy in -1..npc.size() &&
            !(dx in 0 until npc.size() && dy in 0 until npc.size())
    }
}
