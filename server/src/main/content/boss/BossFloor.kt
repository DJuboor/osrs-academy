package content.boss

import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.communication.CommunicationInfo
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.repository.Repository
import kotlin.math.roundToInt

/**
 * What the team-instanced bosses (the Kalphite King, Rise of the Six) share: how a danger on the floor reads, the one call
 * every hit they roll outside the combat pulse goes through, and who counts as one team.
 */

/** A danger on the floor: [tile] and every tile within [radius] of it (Chebyshev), landing at tick [lands] for up to [max]. */
data class Mark(val tile: Location, val radius: Int, val lands: Int, val max: Int) {
    fun covers(l: Location) = l.z == tile.z && maxOf(kotlin.math.abs(l.x - tile.x), kotlin.math.abs(l.y - tile.y)) <= radius
}

/** One hit a boss rolls at a player outside the combat pulse: who, by what [style] (null: typeless), how much, in how many ticks, out of what max. */
fun interface BossHitListener {
    fun hit(npc: NPC, player: Player, style: CombatStyle?, damage: Int, delay: Int, max: Int)
}

/**
 * A team boss's hitpoints where its players attack [speed] times as fast as in 2009 (platform.scaling.Scaling.attackSpeed):
 * [n], its number at 2009's speed, as many times over, so that a kill takes the ticks and the food it would there. Every
 * amount of his own hitpoints goes by it (the levels his fight turns at, his heals, the damage that frees a player).
 */
fun hitpoints(n: Int, speed: Double): Int = (n * speed).roundToInt()

/** [npc] with [most] hitpoints at the most, [now] of them left. */
fun hitpoints(npc: NPC, most: Int, now: Int = most) {
    npc.skills.setStaticLevel(Skills.HITPOINTS, most)
    npc.skills.lifepoints = now
}

object BossHits {
    /** Who hears of every such hit (the RL platform's seats); none by default. */
    @JvmField val listeners = ArrayList<BossHitListener>()

    /** Lands [damage] on [p] from [npc] in [delay] ticks, telling the listeners first. */
    fun strike(npc: NPC, p: Player, style: CombatStyle?, damage: Int, delay: Int, max: Int, splat: HitsplatType = HitsplatType.NORMAL) {
        for (l in listeners) l.hit(npc, p, style, damage, delay, max)
        p.impactHandler.manualHit(npc, damage, splat, delay)
    }
}

/**
 * Where a death in a team's boss instance leaves its grave (and bones), as 2013's: the King's in the hive's graveyard,
 * the shared room outside his lair; the Six's in the graveyard of the team's own dungeon, which moves its graves to the
 * well when the instance ends (RiseOfTheSix.Fight.end); a private boss instance's outside its room's way in
 * (content.boss.instances). Null outside one. An RL seat's instance takes its deaths safe.
 */
fun graveOutside(p: Player): Location? =
    content.boss.kalphiteking.KalphiteKing.lair(p)?.let { content.boss.kalphiteking.KalphiteKing.GRAVEYARD }
        ?: content.minigame.riseofthesix.RiseOfTheSix.fight(p)?.graveAt()
        ?: content.boss.instances.BossInstances.of(p)?.room?.outside
        ?: content.boss.early.Lair.of(p)?.lair?.outside

/** Where a grave standing at [at] is saved, to stand again after a restart: one in a Six's graveyard by the well, as the instance is gone then. */
fun graveSaved(at: Location): Location = if (content.minigame.riseofthesix.RiseOfTheSix.inGraveyard(at)) content.minigame.riseofthesix.RiseOfTheSix.OUTSIDE else at

/**
 * An ended instance's copies given back (as HouseManager.release gives back a house's): on the first tick no player stands
 * in any of [regionIds], [first] runs (what must outlive the copies moves out of them), then each copy is freed
 * (DynamicRegion.release), its area free for the next instance. Until then the copies stand, linked or not.
 */
fun release(regionIds: Collection<Int>, first: () -> Unit = {}) {
    val copies = regionIds.mapNotNull { RegionManager.regionCache[it] as? DynamicRegion }
    GameWorld.Pulser.submit(object : Pulse(1) {
        override fun pulse(): Boolean {
            if (Repository.players.any { p -> copies.any { it.id == p.location.regionId } }) return false
            first()
            for (r in copies) r.release()
            return true
        }
    })
}

/** Whether [a] and [b] fight as one team: the same clan chat channel (not Global, which everyone is in), or each on the other's friends list. */
fun sameTeam(a: Player, b: Player): Boolean {
    if (a === b) return true
    val ca = a.communication.clan
    if (ca != null && !ca.isDefault && ca === b.communication.clan) return true
    return CommunicationInfo.hasContact(a, b.name) && CommunicationInfo.hasContact(b, a.name)
}
