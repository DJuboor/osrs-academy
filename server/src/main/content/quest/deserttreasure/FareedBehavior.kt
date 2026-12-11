package content.quest.deserttreasure

import content.skill.magic.WaterSpell
import core.api.*
import core.game.container.impl.EquipmentContainer
import core.game.global.action.EquipHandler
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import org.rs09.consts.Items
import org.rs09.consts.NPCs

class FareedBehavior : NPCBehavior(NPCs.FAREED_1977) {
    private var disappearing = false

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player) {
            if (attacker == getAttribute<Player?>(self, "target", null)) {
                return true
            }
            sendMessage(attacker, "It's not after you...")
        }
        return false
    }

    override fun tick(self: NPC): Boolean {
        if (disappearing) {
            return true
        }
        val player: Player? = getAttribute<Player?>(self, "target", null)
        // academy: also when the player it hunts died or left (it lingered in its room until a relog cleared the attribute)
        if (player == null || !self.location.withinDistance(self.properties.spawnLocation, self.walkRadius) ||
            !player.isActive || player.skills.lifepoints <= 0 || !player.location.withinDistance(self.location, 30)) {
            if (player != null && !disappearing) {
                disappearing = true
                sendMessage(player, "Fareed has lost interest in you, and returned to his flames.")
                removeAttribute(player, DesertTreasure.attributeFareedInstance)
            }
            poofClear(self)
        }
        return true
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (state.style == CombatStyle.MAGIC && state.spell !is WaterSpell) {
            state.neutralizeHits()
        }
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (victim is Player) {
            if (!inEquipment(victim, Items.ICE_GLOVES_1580)) {
                val weapon = getItemFromEquipment(victim, EquipmentSlot.WEAPON)
                if (weapon != null) {
                    // into the pack, or with no room there onto the floor: never still wielded (the unequip refuses a full pack)
                    if (victim.inventory.getMaximumAdd(weapon) >= weapon.amount) EquipHandler.unequip(victim, EquipmentContainer.SLOT_WEAPON, weapon.id)
                    else if (removeItem(victim, weapon, Container.EQUIPMENT)) addItemOrDrop(victim, weapon.id, weapon.amount)
                    sendMessage(victim, "The heat from the warrior causes you to drop your weapon.")
                }
            }
        }
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (killer is Player) {
            addItemOrDrop(killer, Items.SMOKE_DIAMOND_4672)
            sendMessage(killer, "You take the Diamond of Smoke from the ashes of the warrior.")
            if (DesertTreasure.getSubStage(killer, DesertTreasure.attributeSmokeStage) == 1) {
                DesertTreasure.setSubStage(killer, DesertTreasure.attributeSmokeStage, 100)
                removeAttribute(killer, DesertTreasure.attributeFareedInstance)
            }
        }
    }
}