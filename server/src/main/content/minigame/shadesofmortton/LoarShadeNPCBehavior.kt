package content.minigame.shadesofmortton

import content.data.Quests
import content.area.morytania.ShadeNPCBehavior
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.impl.Animator
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.NPCs

/**
 * Transformation and behavior logic for the Shades of Mort'ton
 */

// the shades you can fight
class LoarShadeNPCBehavior : NPCBehavior(NPCs.LOAR_SHADOW_1240, NPCs.LOAR_SHADE_1241) {

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        // transforms the shadow into a shade
        ShadeNPCBehavior.shadowToShade(self)

        super.beforeDamageReceived(self, attacker, state)
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (killer is Player) {
            // quest: Razmire's five shades
            val counts = mapOf(15 to "That's one Shade!", 20 to "That's two Shades!", 25 to "That's three Shades!", 30 to "That's four Shades!", 35 to "That's all five Shades!")
            val stage = getQuestStage(killer, Quests.SHADES_OF_MORTTON)
            counts[stage]?.let {
                setQuestStage(killer, Quests.SHADES_OF_MORTTON, stage + 5)
                sendMessage(killer, it)
            }
            // activity: 2% sanctity for a shade killed in the temple by someone rebuilding it
            MorttonTemple.shadeKilled(killer)
        }
        super.onDeathFinished(self, killer)
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        // transforms the shadows into shades
        ShadeNPCBehavior.shadowToShade(self)

        // shade attacks have a 1/20 chance to lower str by 1 on a successful hit
        if (RandomFunction.roll(20)) {
            adjustLevel(victim, Skills.STRENGTH, -1)
            animate(self, ShadeNPCBehavior.SHADE_DRAIN_ANIM, true)
            visualize(victim, Animation(ShadeNPCBehavior.SHADE_VICTIM_DRAIN_ANIM, Animator.Priority.HIGH), ShadeNPCBehavior.SHADE_DRAIN_GFX)
        }

        super.beforeAttackFinalized(self, victim, state)
    }
}
