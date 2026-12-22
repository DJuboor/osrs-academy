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
import core.game.world.GameWorld
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics

/**
 * One of a Jal monster's attacks: its [style], OSRS's max hit, the animation ([Inferno.seq] of OSRS's), the projectile
 * (a spotanim, -1 for none) and, for a hit the protection prayer is read for as it lands rather than as it goes out
 * ([lands]), the ticks it takes to land. OSRS reads most NPCs' prayers as the attack goes out: what the engine's swing does.
 */
data class JalAttack(val style: CombatStyle, val max: Int, val anim: Int, val projectile: Int = -1, val start: Int = -1,
                     val impact: Int = -1, val lands: Int = 0)

/**
 * A Jal monster's swing: [Jal.pick] chooses the attack as it goes out. One that fights with melee alone needs its target
 * beside it; any other swings from [range] tiles, edge to edge, once it sees its target ([Inferno.sees]), and from under it
 * never. OSRS's max hits stand in place of the level formula's, and accuracy and defence are the style's own rolls. A
 * [JalAttack.lands] attack is read for prayer as it lands, as JalTok-Jad's is.
 */
class JalSwing(val npc: NPC, val range: Int) : CombatSwingHandler(CombatStyle.RANGE) {
    var current: JalAttack? = null
    /** Jal-Ak's look at the player: the protection it saw prayed (null: none) while [scanned], and whether it had them in sight. */
    var scan: CombatStyle? = null
    var scanned = false
    private var saw = false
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
        if (a.lands > 0) return a.lands
        if (a.style == CombatStyle.MELEE) return 1
        // magic lands as OSRS's does (wiki, Hit delay): 1 + (1 + distance) / 3 ticks on, the distance edge to edge in tiles
        if (a.style == CombatStyle.MAGIC) return 1 + (1 + Inferno.gap(e, v)) / 3
        return 1 + (3 + Inferno.gap(e, v)) / 6 // and ranged 1 + (3 + distance) / 6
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
        val a = current ?: return
        entity.visualize(Animation(a.anim, Priority.HIGH), if (a.start >= 0) Graphics(a.start) else null)
        if (a.projectile >= 0 && victim != null) {
            val speed = if (a.lands > 0) a.lands * 30 - 30 else 10 + entity.location.getDistance(victim.location).toInt() * 5
            Projectile.create(entity, victim, a.projectile, 40, 36, 30, speed).send()
        }
    }

    /** A [JalAttack.lands] attack is formatted as it lands (prayer then); every other the engine's way, as it goes out. */
    override fun adjustBattleState(entity: Entity, victim: Entity, state: BattleState) {
        if ((current?.lands ?: 0) > 0) return
        super.adjustBattleState(entity, victim, state)
    }

    override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
        val a = current ?: return
        val v = victim ?: return
        val s = state ?: return
        var hit = s.estimatedHit
        if (a.lands > 0 && v.hasProtectionPrayer(a.style)) hit = 0
        if (hit > 0) hit = formatHit(v, hit)
        if (hit > -1) v.impactHandler.handleImpact(entity, hit, a.style, s)
        onHit?.invoke(npc, v, a, hit)
    }

    override fun visualizeImpact(entity: Entity?, victim: Entity?, state: BattleState?) {
        val a = current ?: return
        val v = victim ?: return
        v.visualize(v.properties.defenceAnimation, if (a.impact >= 0) Graphics(a.impact) else null)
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
