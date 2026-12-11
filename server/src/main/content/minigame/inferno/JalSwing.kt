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
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import kotlin.math.ceil

/**
 * One of a Jal monster's attacks: its [style], OSRS's max hit, the animation ([Inferno.seq] of OSRS's), the projectile
 * (a spotanim, -1 for none) and, for a hit the protection prayer is read for as it lands rather than as it goes out
 * ([lands]), the ticks it takes to land. OSRS reads most NPCs' prayers as the attack goes out: what the engine's swing does.
 */
data class JalAttack(val style: CombatStyle, val max: Int, val anim: Int, val projectile: Int = -1, val start: Int = -1,
                     val impact: Int = -1, val lands: Int = 0)

/**
 * A Jal monster's swing: [pick] chooses the attack each time (its [range] in tiles for the ranged and magic ones, a
 * melee only from beside its target), OSRS's max hits stand in place of the level formula's, and accuracy and defence are
 * the style's own rolls. A [JalAttack.lands] attack is read for prayer as it lands, as JalTok-Jad's is.
 */
class JalSwing(val npc: NPC, val range: Int, val pick: (NPC, Entity) -> JalAttack?) : CombatSwingHandler(CombatStyle.RANGE) {
    var current: JalAttack? = null
    /** Called after a swing goes out (a bat's drain, the blob's switch). */
    var onHit: ((NPC, Entity, JalAttack, Int) -> Unit)? = null

    private fun handler(style: CombatStyle) = style.swingHandler

    private fun adjacent(entity: Entity, victim: Entity) = CombatStyle.MELEE.swingHandler.canSwing(entity, victim) == InteractionType.STILL_INTERACT

    override fun canSwing(entity: Entity, victim: Entity): InteractionType? {
        val next = pick(npc, victim) ?: return InteractionType.NO_INTERACT
        if (next.style == CombatStyle.MELEE) return CombatStyle.MELEE.swingHandler.canSwing(entity, victim)
        if (!isProjectileClipped(entity, victim, false)) return InteractionType.NO_INTERACT
        if (!victim.centerLocation.withinDistance(entity.centerLocation, getCombatDistance(entity, victim, range))) return InteractionType.NO_INTERACT
        entity.walkingQueue.reset()
        return InteractionType.STILL_INTERACT
    }

    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        val e = entity ?: return 1
        val v = victim ?: return 1
        val s = state ?: return 1
        var a = pick(npc, v) ?: return 1
        if (a.style == CombatStyle.MELEE && !adjacent(e, v)) a = pick(npc, v)?.takeIf { it.style != CombatStyle.MELEE } ?: return 1
        aim(e, a)
        type = a.style
        s.style = a.style
        s.maximumHit = a.max
        s.estimatedHit = if (handler(a.style).isAccurateImpact(e, v, a.style)) rollHit(a.max) else 0
        if (a.lands > 0) return a.lands
        if (a.style == CombatStyle.MELEE) return 1
        // magic lands as OSRS's does (wiki, Hit delay): 1 + (1 + distance) / 3 ticks on, the distance edge to edge in tiles
        if (a.style == CombatStyle.MAGIC) return 1 + (1 + gap(e, v)) / 3
        return 1 + ceil(e.location.getDistance(v.location) * 0.3).toInt()
    }

    /** Tiles from [a]'s nearest edge to [b]'s (1 beside it, 0 overlapping), as OSRS counts distance. */
    private fun gap(a: Entity, b: Entity): Int {
        val dx = maxOf(a.location.x - (b.location.x + b.size() - 1), b.location.x - (a.location.x + a.size() - 1), 0)
        val dy = maxOf(a.location.y - (b.location.y + b.size() - 1), b.location.y - (a.location.y + a.size() - 1), 0)
        return maxOf(dx, dy)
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
