package content.skill.slayer

import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player

class TurothBehavior : NPCBehavior(*Tasks.TUROTHS.ids.filter { it != 7800 && it != 1611 }.toIntArray()) { // academy: the mightiest turoth and its swarm are Smoking Kills' DungeonGuardianBehavior, which keeps this rule
    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (attacker is Player) {
            if (!SlayerUtils.hasBroadWeaponEquipped(attacker, state))
                state.neutralizeHits()
        }
    }
}