package content.minigame.barbassault

import content.minigame.barbassault.BarbAssault.Channel
import content.minigame.barbassault.BarbAssault.Role
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Sounds

/**
 * The Penance: who may hurt each, and how. Fighters and rangers take hits only from the attacker, and only in the
 * called style (a wrong one does nothing to them, 2 back to the attacker, and costs the team); runners and healers
 * can't be fought at all (bait and poisoned food, or the egg launcher); the queen is hurt only by omega eggs.
 */
class BAPenanceBehavior : NPCBehavior(*(BarbAssault.FIGHTERS + BarbAssault.RANGERS + BarbAssault.RUNNERS + BarbAssault.HEALERS
    + intArrayOf(BarbAssault.QUEEN, BarbAssault.QUEEN_SPAWN))) {

    override fun onCreation(self: NPC) {
        // the 530 animations of each creature (OSRS's numbering for the same models: BARBASSAULT_PENANCE_*)
        val (attack, defend, death) = when (Kind.of(self.id)) {
            Kind.FIGHTER -> Triple(5097, 5096, 5098)
            Kind.RANGER -> Triple(5396, 5395, 5397)
            Kind.HEALER -> Triple(5390, 5105, 5106)
            Kind.RUNNER -> Triple(-1, 5101, 5102)
            null -> if (self.id == BarbAssault.QUEEN) Triple(5411, 5408, 5412) else Triple(5092, 5091, 5093)
        }
        if (attack > 0) self.properties.attackAnimation = Animation(attack)
        self.properties.defenceAnimation = Animation(defend)
        self.properties.deathAnimation = Animation(death)
        if (Kind.of(self.id) == Kind.FIGHTER || self.id == BarbAssault.QUEEN_SPAWN) self.properties.attackStyle = WeaponInterface.AttackStyle(WeaponInterface.STYLE_CONTROLLED, WeaponInterface.BONUS_CRUSH)
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val p = attacker as? Player ?: return true
        val s = BASessions.of(self) ?: return true
        fun no(msg: String): Boolean { if (shouldSendMessage) sendMessage(p, msg); return false }
        return when {
            s.stunned(self) -> no("It's stunned: you can't harm it until it comes round.")
            self.id == BarbAssault.QUEEN_SPAWN -> true
            self.id == BarbAssault.QUEEN -> no("The Penance Queen can only be harmed by omega eggs from the egg launcher.")
            Kind.of(self.id) == Kind.RUNNER -> no("You can't attack a Penance runner. The defender lures them into the traps.")
            Kind.of(self.id) == Kind.HEALER -> no("Penance healers are killed with poisoned food. That's the healer's job.")
            s.role(p) != Role.ATTACKER -> no("Only the attacker can fight the Penance fighters and rangers.")
            else -> true
        }
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        val p = attacker as? Player ?: return
        val s = BASessions.of(self) ?: return
        val kind = Kind.of(self.id)
        if (kind != Kind.FIGHTER && kind != Kind.RANGER) return
        if (s.role(p) != Role.ATTACKER) return
        val used = styleUsed(p, state)
        if (used != s.correct[Channel.STYLE.ordinal]) {
            state.estimatedHit = 0
            if (state.secondaryHit > 0) state.secondaryHit = 0
            impact(p, 2)
            if (s.wave < 10) s.wrongAttacks++
            sendMessage(p, "<col=ff0000>That's the wrong attack style! Penalty!")
            return
        }
        if (state.estimatedHit >= 0) state.estimatedHit = state.estimatedHit + BarbAssault.attackBonus(BarbAssault.level(p, Role.ATTACKER))
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        when (Kind.of(self.id)) {
            Kind.RANGER -> {
                // a shot comes by here on its way and again as it lands: one landing for the two
                if (getAttribute<BattleState?>(self, LANDED, null) !== state) {
                    setAttribute(self, LANDED, state)
                    later(1) {
                        victim.graphics(Graphics(865, 96))
                        playGlobalAudio(victim.location, Sounds.PENANCE_RANGER_RANGE_HIT_679)
                    }
                }
            }
            else -> {}
        }
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val s = BASessions.of(self) ?: return
        s.died(self, killer)
        if (self.id == BarbAssault.QUEEN) s.queenKilled()
    }

    companion object {
        private const val LANDED = "ba:landed"
        /**
         * The style index (0 controlled/bronze/wind, 1 accurate/iron/water, 2 aggressive/steel/earth, 3
         * defensive/mithril/fire) of the hit [p] is landing, or -1 for anything else.
         */
        fun styleUsed(p: Player, state: BattleState?): Int {
            return when (state?.style ?: p.properties.combatPulse.style) {
                CombatStyle.MELEE -> when (p.properties.attackStyle?.style) {
                    WeaponInterface.STYLE_CONTROLLED -> 0
                    WeaponInterface.STYLE_ACCURATE -> 1
                    WeaponInterface.STYLE_AGGRESSIVE -> 2
                    WeaponInterface.STYLE_DEFENSIVE -> 3
                    else -> -1
                }
                CombatStyle.RANGE -> {
                    val ammo = state?.ammunition?.itemId ?: p.equipment.get(EquipmentContainer.SLOT_ARROWS)?.id ?: -1
                    BarbAssault.ARROWS.indexOf(ammo)
                }
                CombatStyle.MAGIC -> {
                    val runes = (state?.spell ?: p.properties.spell ?: p.properties.autocastSpell)?.castRunes?.map { it.id } ?: emptyList()
                    when {
                        554 in runes -> 3
                        557 in runes -> 2
                        555 in runes -> 1
                        556 in runes -> 0
                        else -> -1
                    }
                }
                else -> -1
            }
        }
    }
}
