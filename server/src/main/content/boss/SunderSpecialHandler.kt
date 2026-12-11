package content.boss

import core.game.container.impl.EquipmentContainer
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.MeleeSwingHandler
import core.game.node.entity.combat.equipment.Weapon
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.plugin.Initializable
import core.plugin.Plugin
import core.tools.RandomFunction

/**
 * The Barrelchest anchor's special attack, Sunder, from the 2009 wiki: half the special bar, twice the
 * chance to hit and a tenth more damage, and a hit lowers the target's Attack, Defence, Ranged or Magic (one, at
 * random) by a tenth of the damage.
 */
@Initializable
class SunderSpecialHandler : MeleeSwingHandler(), Plugin<Any> {
    override fun newInstance(arg: Any?): Plugin<Any> {
        CombatStyle.MELEE.swingHandler.register(ANCHOR, this)
        return this
    }

    override fun fireEvent(identifier: String, vararg args: Any): Any = Unit

    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        val player = entity as? Player ?: return -1
        if (victim == null || state == null) return -1
        if (!player.settings.drainSpecial(SPECIAL_ENERGY)) return -1
        state.style = CombatStyle.MELEE
        state.weapon = Weapon(player.equipment[EquipmentContainer.SLOT_WEAPON])
        var hit = 0
        if (isAccurateImpact(entity, victim, CombatStyle.MELEE, ACCURACY, 1.0)) {
            val max = calculateHit(entity, victim, DAMAGE)
            state.maximumHit = max
            hit = RandomFunction.random(max + 1)
            sunder(victim, hit, DRAINED[RandomFunction.random(DRAINED.size)])
        }
        state.estimatedHit = hit
        return 1
    }

    override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
        entity.visualize(ANIMATION, GRAPHIC)
    }

    companion object {
        const val ANCHOR = 10887
        const val SPECIAL_ENERGY = 50
        const val ACCURACY = 2.0
        const val DAMAGE = 1.1
        val DRAINED = intArrayOf(Skills.ATTACK, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)
        private val ANIMATION = Animation(5870, Priority.HIGH)
        private val GRAPHIC = Graphics(1027)

        /** Lowers [skill] of [victim] by a tenth of [hit], never below zero. Returns the levels taken. */
        @JvmStatic fun sunder(victim: Entity, hit: Int, skill: Int): Int {
            val drain = hit / 10
            if (drain <= 0) return 0
            victim.skills.updateLevel(skill, -drain, 0)
            if (victim is Player) victim.packetDispatch.sendMessage("You have been drained.")
            return drain
        }
    }
}
