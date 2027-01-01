package content.item

import core.api.playGlobalAudio
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.MeleeSwingHandler
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.plugin.Initializable
import core.plugin.Plugin
import core.tools.RandomFunction
import org.rs09.consts.Sounds

/**
 * The brine sabre's special, Liquefy, which works under water alone: twice the accuracy, and a quarter of the damage onto
 * Attack, Strength and Defence, to 3 and a tenth over their levels (OSRS's, for 75% of the bar).
 */
@Initializable
class LiquefySpecialHandler : MeleeSwingHandler(), Plugin<Any> {
    companion object {
        const val SPECIAL_ENERGY = 75
        private val ANIMATION = Animation(6118, Priority.HIGH)
        private val GRAPHIC = Graphics(1048)

        /** Where players walk under water: the sea bed off Mudskipper Point and the tunnel under Harmony Island. */
        private val WATERS = listOf(ZoneBorders(2944, 9472, 3007, 9535, 1, false), ZoneBorders(3777, 9242, 3835, 9267, 1, false))

        @JvmStatic fun underwater(entity: Entity): Boolean = WATERS.any { it.insideBorder(entity.location) }
    }

    override fun newInstance(arg: Any?): Plugin<Any> {
        CombatStyle.MELEE.swingHandler.register(11037, this)
        return this
    }

    override fun fireEvent(identifier: String?, vararg args: Any?): Any = Unit

    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        val player = entity as? Player ?: return -1
        if (victim == null || state == null) return -1
        if (!underwater(player)) {
            player.sendMessage("You need to be underwater to use this special attack.")
            player.settings.isSpecialToggled = false
            return super.swing(entity, victim, state)
        }
        if (!player.settings.drainSpecial(SPECIAL_ENERGY)) return -1
        state.style = CombatStyle.MELEE
        var hit = 0
        if (isAccurateImpact(player, victim, CombatStyle.MELEE, 2.0, 1.0)) hit = RandomFunction.random(calculateHit(player, victim, 1.0) + 1)
        state.estimatedHit = hit
        capAtSwing(player, victim, state)
        val gain = state.estimatedHit / 4
        if (gain > 0) for (skill in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE)) {
            val level = player.skills.getStaticLevel(skill)
            player.skills.updateLevel(skill, gain, level + 3 + level / 10)
        }
        return 1
    }

    override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
        if (underwater(entity)) {
            playGlobalAudio(entity.location, Sounds.BRAIN_SPECIAL_BRINE_SABER_3473)
            entity.visualize(ANIMATION, GRAPHIC)
        } else super.visualize(entity, victim, state)
    }
}
