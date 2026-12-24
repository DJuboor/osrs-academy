package content.skill.slayer

import content.skill.magic.FireSpell
import content.skill.magic.IceSpells
import content.skill.skillcapes.MaxCape
import core.api.anyInEquipment
import core.api.applyPoison
import core.api.face
import core.api.getAttribute
import core.api.hasAnItem
import core.api.hasTimerActive
import core.api.registerTimer
import core.api.spawnTimer
import core.api.getSlayerTask
import core.api.lock
import core.api.removeAttribute
import core.api.sendMessage
import core.api.setAttribute
import core.api.submitWorldPulse
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.combat.InteractionType
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Animator
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * February 2010's strykewyrms. Each lies under a mound that drifts about; Investigate stomps on it (the stomp emote), and
 * a player on its task brings the wyrm bursting out two ticks later at full life, to turn on them two ticks after that;
 * off task the player stomps and thinks, and nothing comes up. Only a player on the task can fight one. A wyrm left out
 * of combat for 17 ticks burrows back into its mound, healed.
 *
 * Its fight, as the 2010-era servers' script has it: one swing in five, if the 3x3 round its target is clear (2010: a
 * rock or tree beside you stops it), it burrows, tunnels to the tile its target stood on and bursts up there, 30 to them
 * if they're still on it (the desert wyrm's sand bursts again a tick later; the jungle wyrm's poisons); otherwise one in
 * three, or whenever out of reach, its shot or spell, and else its bite. The jungle wyrm's bite poisons one time in five
 * and its spell one in three. Numbers are the 2010 wiki's / 10.
 *
 * The ice wyrms, as from 3 March 2010: a master assigns them only to a player who has finished The Tale of the Muspah
 * and owns a fire cape, or has bought the right for 2,000 Slayer points ([Capability.ICE_STRYKEWYRMS]). One in five of
 * their spells freezes for five ticks and stops the player's attack. A fire cape worn adds 4 to every hit on one, fire
 * spells hit them for half as much again (double with the cape), and the Ancient Magicks' ice spells heal them.
 */
class Strykewyrms : NPCBehavior(*MOUNDS, *WYRMS), InteractionListener {

    /** A kind of wyrm: its mound, the wyrm, its task, its bite and its shot or spell. */
    class Kind(val mound: Int, val task: Tasks, val melee: CombatSwingHandler, val distant: CombatSwingHandler, val digPoison: Int,
               val sandBurst: Boolean) {
        val wyrm get() = mound + 1
    }

    override fun defineListeners() {
        on(MOUNDS, IntType.NPC, "investigate") { player, node -> investigate(player, node as NPC); true }
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (self.id in MOUNDS || getAttribute(self, ATTR_BUSY, false)) return false
        if (attacker is Player && getSlayerTask(attacker) != kind(self.id)?.task) {
            if (shouldSendMessage) sendMessage(attacker, "You can only fight strykewyrms on a Slayer task.")
            return false
        }
        return true
    }

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler {
        val kind = kind(self.id) ?: return original
        if (getAttribute(self, ATTR_BUSY, false)) return HOLD
        val victim = self.properties.combatPulse.getVictim() ?: return original
        if (RandomFunction.random(5) == 0 && clearAround(victim.location)) return Dig(kind)
        val reach = CombatStyle.MELEE.swingHandler.canSwing(self, victim) == InteractionType.STILL_INTERACT
        return if (!reach || RandomFunction.random(3) == 0) kind.distant else kind.melee
    }

    override fun tick(self: NPC): Boolean {
        if (self.id !in WYRMS || getAttribute(self, ATTR_BUSY, false) || self.isInvisible) return true
        if (self.properties.combatPulse.isAttacking || self.inCombat()) {
            setAttribute(self, ATTR_IDLE, 0)
            return true
        }
        val idle = getAttribute(self, ATTR_IDLE, 0) + 1
        setAttribute(self, ATTR_IDLE, idle)
        if (idle >= IDLE_BURROW) burrowBack(self)
        return true
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (self.id != ICE_MOUND + 1 || attacker !is Player) return
        val hit = state.estimatedHit
        if (state.spell is IceSpells) {
            if (hit > 0) self.skills.heal(hit)
            state.estimatedHit = 0
            return
        }
        if (hit <= 0) return
        val cape = wearsFireCape(attacker)
        val times = if (state.spell is FireSpell) (if (cape) 2.0 else 1.5) else 1.0
        state.estimatedHit = (hit * times).toInt() + (if (cape) FIRE_CAPE_BONUS else 0)
    }

    // The wyrm goes back to its mound only at respawn: the kill event follows onDeathFinished and counts by the dead npc's id.
    override fun onRespawn(self: NPC) {
        self.reTransform()
    }

    /** Killed as its mound, on the way down or tunnelling: the wyrm it was dies, for its drop and the task. */
    override fun onDeathStarted(self: NPC, killer: Entity) {
        val kind = kind(self.id) ?: return
        if (self.id != kind.mound) return
        self.transformWithHpCarryover(kind.wyrm)
        self.animator.forceAnimation(self.properties.deathAnimation)
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        removeAttribute(self, ATTR_BUSY)
        removeAttribute(self, ATTR_IDLE)
    }

    /** The swing that starts the tunnelling special; nothing lands from it. */
    private class Dig(val kind: Kind) : CombatSwingHandler(CombatStyle.MELEE) {
        override fun canSwing(entity: Entity, victim: Entity): InteractionType = InteractionType.STILL_INTERACT
        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            dig(entity as NPC, victim ?: return -1, kind)
            return -1
        }
        override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {}
        override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {}
        override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {}
        override fun calculateAccuracy(entity: Entity?): Int = 0
        override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = 0
        override fun calculateDefence(victim: Entity?, attacker: Entity?): Int = 0
        override fun getSetMultiplier(e: Entity?, skillId: Int): Double = 1.0
    }

    /** A wyrm's bite or shot: its one attack, with what it does on landing. */
    private class Attack(attack: SwitchAttack, val onImpact: (NPC, Entity) -> Unit = { _, _ -> }) : MultiSwingHandler(false, attack) {
        override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
            super.impact(entity, victim, state)
            if (entity is NPC && victim != null) onImpact(entity, victim)
        }
    }

    companion object {
        const val ICE_MOUND = 8970
        const val DESERT_MOUND = 8972
        const val JUNGLE_MOUND = 8974
        const val STOMP = 4278
        const val THINK = 857
        const val ATTACK = 11850
        const val SPELL = 11853
        const val EMERGE = 11854
        const val BURROW = 11855
        const val BURROW_TICKS = 3 // 601's burrow (seq 12796) runs 1.8 s: the mound takes over once it has played
        const val DIG_HIT = 30
        const val IDLE_BURROW = 17
        const val FIRE_CAPE_BONUS = 4
        const val FREEZE_TICKS = 5
        private const val ICE_BARRAGE_HIT = 369
        private const val ATTR_BUSY = "academy:strykewyrm-busy"
        private const val ATTR_IDLE = "academy:strykewyrm-idle"

        private fun shot(gfx: Int) = Projectile.create(null as Entity?, null, gfx, 41, 16, 41, 46, 16, 11)

        val KINDS = listOf(
            Kind(DESERT_MOUND, Tasks.DESERT_STRYKEWYRMS,
                Attack(SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(ATTACK, Animator.Priority.HIGH)).setMaximumHit(12)),
                Attack(SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(SPELL, Animator.Priority.HIGH), shot(2471)).setMaximumHit(12)),
                digPoison = 0, sandBurst = true),
            Kind(JUNGLE_MOUND, Tasks.JUNGLE_STRYKEWYRMS,
                Attack(SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(ATTACK, Animator.Priority.HIGH)).setMaximumHit(9)) { npc, victim ->
                    if (RandomFunction.random(5) == 0) { victim.graphics(Graphics(2470)); applyPoison(victim, npc, 25) }
                },
                Attack(SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(SPELL, Animator.Priority.HIGH), null, Graphics(2474), shot(2473)).setMaximumHit(9)) { npc, victim ->
                    if (RandomFunction.random(3) == 0) applyPoison(victim, npc, 45)
                },
                digPoison = 45, sandBurst = false),
            Kind(ICE_MOUND, Tasks.ICE_STRYKEWYRMS,
                Attack(SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(ATTACK, Animator.Priority.HIGH)).setMaximumHit(17)),
                Attack(SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(SPELL, Animator.Priority.HIGH), null, null, shot(2475)).setMaximumHit(17)) { _, victim ->
                    if (RandomFunction.random(5) == 0) freeze(victim) else victim.graphics(Graphics(2476))
                },
                digPoison = 0, sandBurst = false),
        )
        val MOUNDS = KINDS.map { it.mound }.toIntArray()
        val WYRMS = KINDS.map { it.wyrm }.toIntArray()

        fun kind(id: Int): Kind? = KINDS.firstOrNull { it.mound == id || it.wyrm == id }

        private val FIRE_CAPES = arrayOf(Items.FIRE_CAPE_6570, *MaxCape.FIRE_COLOURS.values.toTypedArray())

        fun wearsFireCape(player: Player) = anyInEquipment(player, *FIRE_CAPES.toIntArray())

        /** 2010's rule for the ice wyrms' task: the Muspah's tale done, and a fire cape owned or the right bought. */
        @JvmStatic fun mayAssignIce(player: Player): Boolean =
            hasAnItem(player, FIRE_CAPES, true).exists() || Capability.ICE_STRYKEWYRMS.has(player)

        /** The ice wyrm's freezing spell: held still, Ice Barrage's look, and the attack it was making stopped. */
        fun freeze(victim: Entity) {
            if (hasTimerActive(victim, "frozen") || hasTimerActive(victim, "frozen:immunity")) return
            victim.graphics(Graphics(ICE_BARRAGE_HIT))
            registerTimer(victim, spawnTimer("frozen", FREEZE_TICKS, true))
            if (victim is Player) victim.properties.combatPulse.stop()
        }

        /** While a wyrm surfaces, tunnels or burrows, it neither swings nor can be fought. */
        private val HOLD = object : CombatSwingHandler(CombatStyle.MELEE) {
            override fun canSwing(entity: Entity, victim: Entity): InteractionType = InteractionType.STILL_INTERACT
            override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int = -1
            override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {}
            override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {}
            override fun calculateAccuracy(entity: Entity?): Int = 0
            override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = 0
            override fun calculateDefence(victim: Entity?, attacker: Entity?): Int = 0
            override fun getSetMultiplier(e: Entity?, skillId: Int): Double = 1.0
        }

        /** Investigate: the stomp, then on task the wyrm (two ticks) and its attack (two more); off task, a think. */
        fun investigate(player: Player, mound: NPC) {
            val kind = kind(mound.id) ?: return
            if (mound.id != kind.mound || getAttribute(mound, ATTR_BUSY, false)) return
            lock(player, 2)
            face(player, mound)
            player.animate(Animation(STOMP))
            val onTask = getSlayerTask(player) == kind.task
            if (onTask) setAttribute(mound, ATTR_BUSY, true)
            submitWorldPulse(object : Pulse(2) {
                var surfaced = false
                override fun pulse(): Boolean {
                    if (!onTask) { player.animate(Animation(THINK)); return true }
                    if (!surfaced) {
                        surfaced = true
                        mound.walkingQueue.reset()
                        mound.transform(kind.wyrm)
                        mound.fullRestore()
                        mound.animate(Animation(EMERGE, Animator.Priority.VERY_HIGH))
                        return false
                    }
                    removeAttribute(mound, ATTR_BUSY)
                    setAttribute(mound, ATTR_IDLE, 0)
                    if (player.isActive) mound.attack(player)
                    return true
                }
            })
        }

        /** The 3x3 round [centre] has nothing in the way. */
        fun clearAround(centre: Location): Boolean =
            (-1..1).all { dx -> (-1..1).all { dy -> !RegionManager.isClipped(centre.transform(dx, dy, 0)) } }

        /**
         * The tunnelling special: burrows (three ticks), tunnels as its mound to the tile [victim] stood on (centred, the
         * wyrm three wide), bursts up, and hits them if they're still on it.
         */
        fun dig(wyrm: NPC, victim: Entity, kind: Kind) {
            val target = victim.location
            val dest = target.transform(-1, -1, 0)
            setAttribute(wyrm, ATTR_BUSY, true)
            wyrm.animate(Animation(BURROW, Animator.Priority.VERY_HIGH))
            submitWorldPulse(object : Pulse(1) {
                var ticks = 0
                override fun pulse(): Boolean {
                    if (DeathTask.isDead(wyrm) || wyrm.isInvisible) return true // onDeathFinished clears ATTR_BUSY
                    ticks++
                    when {
                        ticks == BURROW_TICKS -> {
                            wyrm.properties.combatPulse.stop()
                            wyrm.transformWithHpCarryover(kind.mound)
                            Pathfinder.find(wyrm, dest, true, Pathfinder.SMART).walk(wyrm)
                        }
                        ticks > BURROW_TICKS && (wyrm.location == dest || !wyrm.walkingQueue.isMoving || ticks > 14) -> {
                            emerge(wyrm, victim, kind)
                            return true
                        }
                    }
                    return false
                }
            })
        }

        private fun emerge(wyrm: NPC, victim: Entity, kind: Kind) {
            wyrm.walkingQueue.reset()
            wyrm.transformWithHpCarryover(kind.wyrm)
            wyrm.animate(Animation(EMERGE, Animator.Priority.VERY_HIGH))
            fun under() = victim.isActive && victim.location.withinMaxnormDistance(wyrm.location.transform(1, 1, 0), 1)
            if (under()) {
                victim.impactHandler.manualHit(wyrm, DIG_HIT, ImpactHandler.HitsplatType.NORMAL)
                if (kind.digPoison > 0) applyPoison(victim, wyrm, kind.digPoison)
            }
            submitWorldPulse(object : Pulse(1) {
                override fun pulse(): Boolean {
                    if (kind.sandBurst && under()) {
                        victim.graphics(Graphics(2472))
                        victim.impactHandler.manualHit(wyrm, DIG_HIT, ImpactHandler.HitsplatType.NORMAL)
                    }
                    removeAttribute(wyrm, ATTR_BUSY)
                    setAttribute(wyrm, ATTR_IDLE, 0)
                    if (victim.isActive && !wyrm.isInvisible) {
                        wyrm.attack(victim)
                        wyrm.properties.combatPulse.setNextAttack(3)
                    }
                    return true
                }
            })
        }

        /** Left alone, the wyrm burrows back into its mound, healed. */
        fun burrowBack(wyrm: NPC) {
            val kind = kind(wyrm.id) ?: return
            setAttribute(wyrm, ATTR_BUSY, true)
            wyrm.animate(Animation(BURROW, Animator.Priority.VERY_HIGH))
            submitWorldPulse(object : Pulse(BURROW_TICKS) {
                override fun pulse(): Boolean {
                    if (wyrm.id == kind.wyrm) wyrm.reTransform()
                    wyrm.fullRestore()
                    removeAttribute(wyrm, ATTR_BUSY)
                    setAttribute(wyrm, ATTR_IDLE, 0)
                    return true
                }
            })
        }
    }
}
