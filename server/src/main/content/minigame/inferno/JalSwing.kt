package content.minigame.inferno

import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.InteractionType
import core.game.node.entity.combat.equipment.ArmourSet
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import platform.scaling.Scaling

/**
 * One of a Jal monster's attacks: its [style], OSRS's max hit, the animation ([Inferno.seq] of OSRS's) and its spotanims:
 * the [projectile] (-1 for none), those that [trail] it, the one on the monster as it [start]s, on its target as it falls
 * on them ([impact]) and on a target it [hurt]s. The projectile shows [leaves] ticks after the swing, as its animation
 * ends, and flies on [past] ticks after its hit. A hit lands by the style's distance ([lands]) and [late] ticks more, or
 * always [fixed] ticks on. A [told] attack (JalTok-Jad's ranged and magic) is read for the protection prayer
 * [Jal.JAD_READS] ticks after its swing; every other as it goes out, which the engine's swing does.
 */
data class JalAttack(val style: CombatStyle, val max: Int, val anim: Int, val projectile: Int = -1, val trail: List<Int> = emptyList(),
                     val start: Int = -1, val impact: Int = -1, val hurt: Int = -1, val leaves: Int = 1, val past: Int = 0,
                     val late: Int = 0, val fixed: Int = 0, val told: Boolean = false) {
    /** Ticks from the swing to its hit, its target [gap] tiles off edge to edge: magic 1 + (1 + gap) / 3 and ranged
     *  1 + (3 + gap) / 6 (OSRS wiki, Hit delay); a [told] one is thrown as it is read, and lands a tick on at the soonest. */
    fun lands(gap: Int): Int {
        if (fixed > 0) return fixed
        val flight = when (style) { CombatStyle.MAGIC -> 1 + (1 + gap) / 3; CombatStyle.RANGE -> 1 + (3 + gap) / 6; else -> 1 }
        return if (told) Scaling.realTicks(Jal.JAD_READS) + maxOf(1, flight - Jal.JAD_READS) else flight + late
    }

    /** The client cycles its projectile shows and ends on, [gap] tiles off: as its animation ends (30 a tick, whatever the
     *  world's), and [past] ticks after its hit. */
    fun flight(gap: Int): Pair<Int, Int> {
        val end = lands(gap) + past
        return minOf(leaves * 30, (end - 1) * Scaling.cyclesPerTick()) to end * Scaling.cyclesPerTick()
    }

    /** [e]'s attack on [v] as clients see it go out: its animation, its start and what it throws. */
    fun draw(e: Entity, v: Entity) {
        e.visualize(Animation(anim, Priority.HIGH), if (start >= 0) Graphics(start) else null)
        if (projectile < 0) return
        val (from, end) = flight(Inferno.gap(e, v))
        for ((k, id) in (listOf(projectile) + trail).withIndex()) {
            fun shot(side: Int) = Projectile.create(e, v, id, Jal.height(e.id), 36, from + k * TRAIL, end + k * TRAIL).also { if (side != 0) it.aside(side) }.send()
            if (id == Inferno.XIL_SPINES) { shot(-1); shot(1) } else shot(0)
        }
    }

    companion object {
        /** Client cycles between the parts of Jad's fireball. */
        const val TRAIL = 4
    }
}

/**
 * A Jal monster's swing: [Jal.pick] chooses the attack as it goes out. One that fights with melee alone needs its target
 * beside it; any other swings from [range] tiles, edge to edge, once it sees its target ([Inferno.sees]), and from under it
 * never. OSRS's max hits stand in place of the level formula's, and accuracy and defence are the style's own rolls.
 */
class JalSwing(val npc: NPC, val range: Int) : CombatSwingHandler(CombatStyle.RANGE) {
    var current: JalAttack? = null
    /** Jal-Ak's look at the player: the protection it saw prayed (null: none) while [scanned], and whether it had them in sight. */
    var scan: CombatStyle? = null
    var scanned = false
    private var saw = false
    /** Whether the last [JalAttack.told] attack met the right prayer as it was read. */
    private var met = false
    /** Called as a swing lands (a bat's drain, an ImKot's dig timer). */
    var onHit: ((NPC, Entity, JalAttack, Int) -> Unit)? = null

    private fun handler(style: CombatStyle) = style.swingHandler

    private fun adjacent(entity: Entity, victim: Entity) = CombatStyle.MELEE.swingHandler.canSwing(entity, victim) == InteractionType.STILL_INTERACT

    override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
        if (Jal.meleeOnly(npc.id)) return CombatStyle.MELEE.swingHandler.canSwing(entity, victim)
        val sees = Inferno.sees(victim, npc) && Inferno.gap(npc, victim) <= range
        if (npc.id == Inferno.AK) look(victim, sees)
        if (!sees) return if (scanned) InteractionType.MOVE_INTERACT else InteractionType.NO_INTERACT
        entity.walkingQueue.reset()
        return InteractionType.STILL_INTERACT
    }

    /** Jal-Ak looks at the player's overhead when they come into sight and when its last look is spent, and attacks by what it
     *  saw [Jal.SCAN] ticks on, out of sight by then or not. */
    private fun look(victim: Entity, sees: Boolean) {
        val pulse = npc.properties.combatPulse
        if (sees && (!saw || !scanned && pulse.getNextAttack() <= GameWorld.ticks)) {
            scan = (victim as? Player)?.let { Inferno.overhead(it) }
            scanned = true
            pulse.setNextAttack(Jal.SCAN)
        }
        saw = sees
    }

    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        val e = entity ?: return 1
        val v = victim ?: return 1
        val s = state ?: return 1
        if (Inferno.run(npc)?.raise(npc) == true) return -1 // in place of its attack
        if (Jal.meleeOnly(npc.id) && !adjacent(e, v)) return -1 // not beside its target yet: it swings once it is
        val a = Jal.pick(npc, v) ?: return 1
        scanned = false
        aim(e, a)
        type = a.style
        s.style = a.style
        s.maximumHit = a.max
        s.estimatedHit = if (npc.id == Inferno.NIB || handler(a.style).isAccurateImpact(e, v, a.style)) rollHit(a.max) else 0 // a Jal-Nib never misses
        if (a.told) GameWorld.Pulser.submit(object : Pulse(Scaling.realTicks(Jal.JAD_READS), e, v) {
            override fun pulse(): Boolean {
                met = v.hasProtectionPrayer(a.style)
                if (a.impact >= 0 && v.skills.lifepoints > 0) v.graphics(Graphics(a.impact))
                return true
            }
        })
        return a.lands(Inferno.gap(e, v))
    }

    /**
     * Readies [a] from [e]: its accuracy from the monster's bonus for that style and against the player's defence bonus
     * for it, as OSRS rolls them (the engine reads an NPC's ranged attack with its melee bonus and the player's melee
     * defence); a melee from its own type ([Jal.meleeType]).
     */
    fun aim(e: Entity, a: JalAttack) {
        current = a
        val bonus = when (a.style) {
            CombatStyle.MAGIC -> WeaponInterface.BONUS_MAGIC
            CombatStyle.RANGE -> WeaponInterface.BONUS_RANGE
            else -> Jal.meleeType(npc.id)
        }
        e.properties.attackStyle = WeaponInterface.AttackStyle(WeaponInterface.STYLE_CONTROLLED, bonus)
    }

    override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
        current?.draw(entity, victim ?: return)
    }

    /** A [JalAttack.told] attack is formatted as it lands; every other the engine's way, as it goes out. */
    override fun adjustBattleState(entity: Entity, victim: Entity, state: BattleState) {
        if (current?.told == true) return
        super.adjustBattleState(entity, victim, state)
    }

    override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
        val v = victim ?: return
        val s = state ?: return
        val a = Jal.attack(npc.id, s.style ?: return) ?: return // the swing's own: another may have gone out since
        var hit = s.estimatedHit
        if (a.told && met) hit = 0
        if (hit > 0) hit = formatHit(v, hit)
        if (hit > -1) v.impactHandler.handleImpact(entity, hit, a.style, s)
        if (hit > 0 && a.hurt >= 0) v.graphics(Graphics(a.hurt, 96))
        onHit?.invoke(npc, v, a, hit)
    }

    override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {
        victim?.animate(victim.properties.defenceAnimation)
    }

    override fun calculateAccuracy(entity: Entity?): Int = handler(current?.style ?: CombatStyle.MELEE).calculateAccuracy(entity)
    override fun calculateHit(entity: Entity?, victim: Entity?, modifier: Double): Int = current?.max ?: 0
    override fun calculateDefence(victim: Entity?, attacker: Entity?): Int = handler(current?.style ?: CombatStyle.MELEE).calculateDefence(victim, attacker)
    override fun getSetMultiplier(e: Entity?, skillId: Int): Double = handler(current?.style ?: CombatStyle.MELEE).getSetMultiplier(e, skillId)
    override fun getArmourSet(e: Entity?): ArmourSet? = null

    companion object {
        /** Whether [p] prays against [style] now. */
        fun protects(p: Entity, style: CombatStyle) = p is Player && p.hasProtectionPrayer(style)
    }
}
