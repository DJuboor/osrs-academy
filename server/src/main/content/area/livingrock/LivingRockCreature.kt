package content.area.livingrock

import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.InteractionType
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Animator
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.world.update.flag.context.Animation

/**
 * The Living Rock Creatures (2010): each leaves its remains where it falls, none fights a person in Farli's camp, and the
 * striker melees up close and throws a rock from further off.
 */
class LivingRockCreature : NPCBehavior(LivingRock.PROTECTOR, LivingRock.STRIKER, LivingRock.PATRIARCH) {
    private val strikerMelee = MultiSwingHandler(false, SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(11833, Animator.Priority.HIGH)))
    private val strikerThrow = MultiSwingHandler(false, SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(11834, Animator.Priority.HIGH),
        Projectile.create(null as Entity?, null, 2450, 40, 36, 41, 46, 15, 11)))

    override fun onDeathFinished(self: NPC, killer: Entity) = LivingRock.leaveRemains(self, killer)

    override fun canSelectTarget(self: NPC, target: Entity): Boolean = !LivingRock.CAMP.insideBorder(target.location)

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler {
        if (self.id != LivingRock.STRIKER) return original
        val victim = self.properties.combatPulse.getVictim() ?: return original
        return if (CombatStyle.MELEE.swingHandler.canSwing(self, victim) == InteractionType.STILL_INTERACT) strikerMelee else strikerThrow
    }
}
