package content.item.tier90

import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.combat.MeleeSwingHandler
import core.game.node.entity.combat.equipment.Weapon
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.tools.RandomFunction
import core.game.world.update.flag.context.Animation

/**
 * A drygore with an off-hand drygore (Player.getSwingHandler asks [swingHandler] first): one swing of both hands at the
 * main hand's speed and one max hit on the wielder's bonuses (the off-hand's attack and strength are in them), split two
 * to one: each hand makes its own accuracy roll and its own damage roll, the main hand's to two thirds of the max, the
 * off-hand's to the third left, so a swing averages and tops out as one roll would but comes up empty far less often
 * (one roll gives runs of zeros between rare hits; two full rolls would max 90 a swing at whip speed).
 * The main hand's splat always shows; the off-hand's shows only when it hits for something, so a miss is one zero.
 *
 * The main hand's splat lands as any melee hit does, the off-hand's a tick later: the dual swing is OSRS's dual
 * macuahuitl's, whose second hand strikes 21 client cycles (0.42 s) after the first and whose second hit OSRS lands
 * "spaced 1 game tick apart"; RuneScape's off-hand made an auto-attack of its own, apart from the main hand's. A pair
 * of rapiers stabs a hand after the other, as OSRS's earthbound tecpatl do (the dual swing is two overhead chops).
 */
object DualWield : MeleeSwingHandler() {
    private val SWING = Animation(Tier90.DUAL_ATTACK)
    private val STAB = Animation(Tier90.DUAL_STAB)

    @JvmStatic fun swingHandler(player: Player, weaponId: Int, style: CombatStyle): CombatSwingHandler? {
        if (style != CombatStyle.MELEE || weaponId !in Tier90.MAIN_HANDS) return null
        val offHand = player.equipment.get(5)?.id ?: return null
        return if (offHand in Tier90.OFF_HANDS) DualWield else null
    }

    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        state!!.style = CombatStyle.MELEE
        if (entity is Player) state.weapon = Weapon(entity.equipment[3])
        val max = calculateHit(entity, victim, 1.0)
        state.maximumHit = max
        state.estimatedHit = hand(entity, victim, max - max / 3)
        state.secondaryHit = hand(entity, victim, max / 3)
        if (victim != null) capAtSwing(entity, victim, state) // capped as every swing is
        if (state.secondaryHit == 0) state.secondaryHit = -1
        return 1
    }

    private fun hand(entity: Entity?, victim: Entity?, max: Int) =
        if (isAccurateImpact(entity, victim, CombatStyle.MELEE)) RandomFunction.random(max + 1) else 0

    override fun impact(entity: Entity?, victim: Entity?, state: BattleState?) {
        val target = victim ?: return
        if (state!!.estimatedHit > -1) target.impactHandler.handleImpact(entity, state.estimatedHit, CombatStyle.MELEE, state)
        val offHand = state.secondaryHit
        if (offHand < 0) return
        GameWorld.Pulser.submit(object : Pulse(1, entity, target) {
            override fun pulse(): Boolean {
                if (!DeathTask.isDead(target)) platform.rl.Rolls.with(entity) { target.impactHandler.handleImpact(entity, offHand, CombatStyle.MELEE, state) } // a pair's own rolls, as CombatPulse's
                return true
            }
        })
    }

    override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
        val rapier = (entity as? Player)?.equipment?.get(3)?.id == Tier90.RAPIER
        entity.animate(if (rapier) STAB else SWING)
    }
}
