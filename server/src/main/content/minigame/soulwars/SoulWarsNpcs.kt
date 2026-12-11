package content.minigame.soulwars

import core.api.getStatLevel
import core.api.sendMessage
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.AbstractNPC
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.plugin.Initializable

/**
 * An avatar (the 2010 wiki): level 525, 10,000 life points (1,000 here), melee up to about 460 (46) that drains
 * prayer, aggressive inside its own pen and never out of it. Only the other team may attack it, and only with the
 * Slayer level [SoulWarsGame.avatarLevel] asks; it starts at 100.
 */
@Initializable
class SoulWarsAvatar(id: Int = 0, location: Location? = null) : AbstractNPC(id, location) {
    override fun construct(id: Int, location: Location, vararg objects: Any): AbstractNPC = SoulWarsAvatar(id, location)
    override fun getIds() = intArrayOf(SoulWars.AVATAR_OF_CREATION, SoulWars.AVATAR_OF_DESTRUCTION)

    private val team get() = SoulWarsTeam.ofAvatar(originalId)!!

    override fun init() {
        super.init()
        isRespawn = true
        isAggressive = false // chooses its own targets: the enemy in its pen
        walkRadius = 4
    }

    override fun isAttackable(entity: Entity, style: CombatStyle, message: Boolean): Boolean {
        val player = entity as? Player ?: return false
        val theirs = SoulWarsGame.teamOf(player) ?: return false
        if (theirs == team) {
            if (message) sendMessage(player, "You can't attack your own avatar.")
            return false
        }
        val need = SoulWarsGame.avatarLevel.getValue(team)
        if (getStatLevel(player, Skills.SLAYER) < need) {
            if (message) sendMessage(player, "You need a Slayer level of $need to attack the ${team.avatarName}.")
            return false
        }
        return super.isAttackable(entity, style, message)
    }

    override fun tick() {
        super.tick()
        if (!isActive) return
        // the wiki: it never leaves its enclosure; a foe who steps out of the pen is let go, not chased, and an avatar
        // drawn out of it walks back to its spot (anywhere in the pen it may stand and fight)
        properties.combatPulse.getVictim()?.let { if (!team.avatarPen.insideBorder(it.location)) properties.combatPulse.stop() }
        if (!team.avatarPen.insideBorder(location)) {
            properties.combatPulse.stop()
            if (!walkingQueue.isMoving) Pathfinder.find(this, properties.spawnLocation).let {
                if (it.isSuccessful && !it.isMoveNear) it.walk(this) else teleport(properties.spawnLocation) // no way back in on foot
            }
            return
        }
        if (properties.combatPulse.isAttacking) return
        val target = RegionManager.getLocalPlayers(location, 12).filter {
            team.avatarPen.insideBorder(it.location) && SoulWarsGame.teamOf(it) == team.other && !SoulWarsGame.isGhost(it)
        }.minByOrNull { it.location.getDistance(location) } ?: return
        attack(target)
    }

    /** Its blows drain prayer: a third of the hit (academy: the wiki gives no amount). */
    override fun sendImpact(state: BattleState) {
        super.sendImpact(state)
        val victim = state.victim as? Player ?: return
        if (state.estimatedHit > 0) victim.skills.decrementPrayerPoints(state.estimatedHit / 3.0)
    }

    override fun finalizeDeath(killer: Entity?) {
        SoulWarsGame.avatarDied(team)
        super.finalizeDeath(killer)
    }

    companion object {
        fun spawn(team: SoulWarsTeam): NPC = SoulWarsAvatar(team.avatar, team.avatarSpawn).also { it.init() }
    }
}

/**
 * The battlefield's jellies (Slayer 52, two soul fragments) and pyrefiends (Slayer 30, one fragment and a set of bones),
 * the 2010 wiki's. The drops are the killer's.
 */
@Initializable
class SoulWarsCreature(id: Int = 0, location: Location? = null) : AbstractNPC(id, location) {
    override fun construct(id: Int, location: Location, vararg objects: Any): AbstractNPC = SoulWarsCreature(id, location)
    override fun getIds() = intArrayOf(SoulWars.JELLY, SoulWars.PYREFIEND)

    private val slayer get() = if (originalId == SoulWars.JELLY) 52 else 30

    override fun init() {
        super.init()
        isRespawn = true
        walkRadius = 6
    }

    override fun isAttackable(entity: Entity, style: CombatStyle, message: Boolean): Boolean {
        val player = entity as? Player
        if (player != null && getStatLevel(player, Skills.SLAYER) < slayer) {
            if (message) sendMessage(player, "You need a Slayer level of $slayer to fight this creature.")
            return false
        }
        return super.isAttackable(entity, style, message)
    }

    override fun finalizeDeath(killer: Entity?) {
        val player = killer as? Player
        if (player != null && SoulWarsGame.teamOf(player) != null) {
            GroundItemManager.create(Item(SoulWars.SOUL_FRAGMENT, if (originalId == SoulWars.JELLY) 2 else 1), location, player)
            if (originalId == SoulWars.PYREFIEND) GroundItemManager.create(Item(SoulWars.BONES), location, player)
        }
        super.finalizeDeath(killer)
    }

    companion object {
        fun spawn(id: Int, at: Location): NPC = SoulWarsCreature(id, at).also { it.init() }
    }
}

/** A team's barricade: stands still, blocks its tile, and only the other team can knock it down (or blow it up). */
@Initializable
class SoulWarsBarricade(id: Int = 0, location: Location? = null) : AbstractNPC(id, location) {
    override fun construct(id: Int, location: Location, vararg objects: Any): AbstractNPC = SoulWarsBarricade(id, location)
    override fun getIds() = intArrayOf(SoulWars.BARRICADE_BLUE, SoulWars.BARRICADE_RED)

    override fun init() {
        super.init()
        isWalks = false
        isRespawn = false
        properties.isRetaliating = false
    }

    override fun shouldPreventStacking(mover: Entity): Boolean = true

    override fun isAttackable(entity: Entity, style: CombatStyle, message: Boolean): Boolean {
        val player = entity as? Player ?: return false
        val team = SoulWarsGame.teamOf(player) ?: return false
        if (team.barricade == originalId) {
            if (message) sendMessage(player, "You can't attack your own team's barricade.")
            return false
        }
        return super.isAttackable(entity, style, message)
    }

    override fun finalizeDeath(killer: Entity?) = destroy(this)

    companion object {
        fun spawn(team: SoulWarsTeam, at: Location): NPC = SoulWarsBarricade(team.barricade, at).also { it.init() }

        fun destroy(npc: NPC) {
            SoulWarsGame.barricades.values.forEach { it.remove(npc) }
            if (npc.isActive) npc.clear()
        }
    }
}
