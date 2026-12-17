package content.quest.legacyofseergaze

import content.quest.legacyofseergaze.LegacyOfSeergaze.Companion as Q
import core.api.*
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MeleeSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.combat.equipment.Weapon
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.plugin.Initializable
import core.plugin.Plugin
import core.tools.RandomFunction

/**
 * Legacy of Seergaze's fights: the two Zamorakian bodyguards who pray against whatever hurts them, and the Vyrewatch,
 * whose sense of imminent danger turns every blow aside except the Ivandis flail's.
 */
object SeergazeCombat {
    const val ZAROMARK = 7644          // 7644-7647 one weapon, 7648-7651 the other; +1/+2/+3 protect melee/missiles/magic
    const val FISTANDANTILUS = 7654    // 7654-7661 the same
    val GUARD_IDS = (7644..7651).toList().plus(7654..7661).toIntArray()

    const val CUTSCENE_VYRE_A = 7684   // the ambush's Vyrewatch flying in (no options)
    const val CUTSCENE_VYRE_B = 7685
    const val AMBUSH_VYRE_A = 7682     // the same two to fight, which no blow can hurt
    const val AMBUSH_VYRE_B = 7683
    const val VYRE_ATTACK_ANIM = 7435  // npc_configs' Vyrewatch melee
    const val ENERGY_GFX = 1576        // guessed: no spot animation in this cache is named for the quest
    const val EXPLOSION_GFX = 1577     // guessed

    internal fun guardBase(guard: NPC) = if (guard.id >= FISTANDANTILUS) FISTANDANTILUS else ZAROMARK
    /** What a bodyguard prays against: -1 nothing, 0 melee, 1 missiles, 2 magic. */
    internal fun prayer(guard: NPC) = (guard.id - guardBase(guard)) % 4 - 1

    /**
     * The Vyrewatch this quest governs: its own (7682, 7683, 7691-7706) and the later forms (7606-7635). Meiyerditch's
     * tithe-takers (4805-4852) are The Darkness of Hallowvale's behaviour; on merge it should let [wieldsFlail] through.
     */
    val VYREWATCH: IntArray = ((7606..7609) + (7614..7635) + listOf(AMBUSH_VYRE_A, AMBUSH_VYRE_B) + (7691..7706)).toIntArray()
    val ALL_VYREWATCH: IntArray = (listOf(4805, 4806, 4807, 4808) + (4813..4844) + (4849..4852)).toIntArray() + VYREWATCH

    const val FLAIL_MAX_ON_VYRE = 25
    const val KILLS_PER_BONUS = 50

    fun wieldsFlail(player: Player): Boolean = (player.equipment[EquipmentContainer.SLOT_WEAPON]?.id ?: -1) in Q.FLAILS

    /**
     * A blow on a Vyrewatch: true when it is the Ivandis flail's (capped at [FLAIL_MAX_ON_VYRE]); any other blow is
     * zeroed. Public so The Darkness of Hallowvale's Meiyerditch Vyrewatch (4805-4852) can call it from their own
     * behaviour on merge, one line, instead of a second behaviour on the same ids.
     */
    @JvmStatic fun flailBlow(self: NPC, attacker: Entity, state: BattleState): Boolean {
        val flail = attacker is Player && wieldsFlail(attacker) && state.style == CombatStyle.MELEE &&
            self.id != AMBUSH_VYRE_A && self.id != AMBUSH_VYRE_B
        if (!flail) {
            if (state.estimatedHit > 0) state.estimatedHit = 0
            if (state.secondaryHit > 0) state.secondaryHit = 0
            return false
        }
        if (state.estimatedHit > FLAIL_MAX_ON_VYRE) state.estimatedHit = FLAIL_MAX_ON_VYRE
        return true
    }

    /** A Vyrewatch killed: the flail's kill leaves a corpse and uses a charge; no other kill leaves anything. */
    @JvmStatic fun flailKill(killer: Entity, drops: ArrayList<Item>) {
        drops.clear()
        if (killer !is Player || !wieldsFlail(killer)) return
        drops.add(Item(Q.VYRE_CORPSE))
        setAttribute(killer, Q.ATTR_KILLS, getAttribute(killer, Q.ATTR_KILLS, 0) + 1)
        useCharge(killer)
    }

    /** One charge used: (30) becomes (29), and the last becomes flail dust. */
    fun useCharge(player: Player) {
        val weapon = player.equipment[EquipmentContainer.SLOT_WEAPON] ?: return
        if (weapon.id !in Q.FLAILS) return
        if (weapon.id == Q.FLAIL_1) {
            player.equipment.replace(Item(Q.FLAIL_DUST), EquipmentContainer.SLOT_WEAPON)
            sendMessage(player, "Your Ivandis flail crumbles to dust.")
        } else {
            player.equipment.replace(Item(weapon.id + 1), EquipmentContainer.SLOT_WEAPON)
        }
    }
}

/** Fistandantilus and Zaromark Sliver: once hit, each prays against the style that last hurt him (never Necromancy, which 2009 lacks). */
class BodyguardBehavior : NPCBehavior(*SeergazeCombat.GUARD_IDS) {
    private val melee = MultiSwingHandler(SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(390)))
    private val range = MultiSwingHandler(SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(426)))

    private fun base(self: NPC) = SeergazeCombat.guardBase(self)
    private fun prayer(self: NPC) = SeergazeCombat.prayer(self)
    private fun variant(self: NPC) = (self.id - base(self)) / 4

    private fun styleIndex(style: CombatStyle?) = when (style) { CombatStyle.MELEE -> 0; CombatStyle.RANGE -> 1; CombatStyle.MAGIC -> 2; else -> -1 }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && !SeergazeScenes.owned(self, attacker)) {
            if (shouldSendMessage) sendMessage(attacker, "He's busy fighting someone else.")
            return false
        }
        if (SeergazeScenes.kneeling(self)) {
            if (shouldSendMessage && attacker is Player) sendMessage(attacker, "He's out of the fight!") // written here
            return false
        }
        return true
    }

    override fun canSelectTarget(self: NPC, target: Entity): Boolean =
        target is Player && SeergazeScenes.owned(self, target) && !SeergazeScenes.kneeling(self)

    /** A beaten bodyguard stays down on one knee; poison draws a cry the first time it takes. */
    override fun tick(self: NPC): Boolean {
        if (SeergazeScenes.kneeling(self) && getWorldTicks() % 4 == 0) self.animate(SeergazeScenes.KNEEL)
        if (isPoisoned(self)) {
            if (!getAttribute(self, "seergaze:poisoned", false)) {
                setAttribute(self, "seergaze:poisoned", true)
                sendChat(self, "Gack! Poison!")
            }
        } else removeAttribute(self, "seergaze:poisoned")
        return true
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        val protected = prayer(self)
        if (protected >= 0 && protected == styleIndex(state.style)) {
            state.estimatedHit = 0
            if (state.secondaryHit > 0) state.secondaryHit = 0
        }
        // never killed: a bodyguard near death teleports out of the fight
        val lp = self.skills.lifepoints
        val hit = maxOf(state.estimatedHit, 0) + maxOf(state.secondaryHit, 0)
        if (hit >= lp) {
            state.estimatedHit = maxOf(lp - 1, 0)
            if (state.secondaryHit > 0) state.secondaryHit = 0
        }
    }

    override fun afterDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (attacker !is Player) return
        if (SeergazeScenes.kneeling(self)) return
        if (self.skills.lifepoints <= maxOf(1, self.skills.maximumLifepoints / 10)) {
            SeergazeScenes.guardDefeated(attacker, self)
            return
        }
        // they pray only once hit, then turn their prayer to whatever style last hurt them
        val style = styleIndex(state.style)
        if (style < 0 || style == prayer(self)) return
        self.transformWithHpCarryover(base(self) + variant(self) * 4 + style + 1)
    }

    /** Poison and recoil land outside a blow: a bodyguard one of them finishes is beaten too. */
    override fun onDeathStarted(self: NPC, killer: Entity) {
        if (SeergazeScenes.kneeling(self)) return
        SeergazeScenes.ownerOf(self)?.let { SeergazeScenes.guardDefeated(it, self) }
    }

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler {
        val victim = self.properties.combatPulse.getVictim() ?: return original
        val adjacent = victim.location.getDistance(self.location) < 2
        if (self.id >= SeergazeCombat.FISTANDANTILUS) return if (adjacent && RandomFunction.random(2) == 0) melee else original
        return if (adjacent) melee else range
    }

}

/** The Vyrewatch: only the Ivandis flail's unpredictable swing gets through, and only it leaves a corpse. */
class VyrewatchBehavior : NPCBehavior(*SeergazeCombat.VYREWATCH) {
    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        SeergazeCombat.flailBlow(self, attacker, state)
    }

    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        SeergazeCombat.flailKill(killer, drops)
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if ((self.id == SeergazeCombat.AMBUSH_VYRE_A || self.id == SeergazeCombat.AMBUSH_VYRE_B) && attacker is Player)
            return SeergazeScenes.owned(self, attacker)
        return true
    }

}

/**
 * The Ivandis flail's special, Retainer: a blow that holds a vampyre in place when it is at half its life or less.
 * Energy cost and hold time are guesses (the 2009 wiki names the special and its effect only).
 */
@Initializable
class RetainerSpecialHandler : MeleeSwingHandler(), Plugin<Any> {
    override fun newInstance(arg: Any?): Plugin<Any> {
        for (id in LegacyOfSeergaze.FLAILS) CombatStyle.MELEE.swingHandler.register(id, this)
        return this
    }

    override fun fireEvent(identifier: String, vararg args: Any): Any = Unit

    override fun visualize(entity: Entity, victim: Entity?, state: BattleState?) {
        entity.visualize(ANIMATION, GRAPHIC)
    }

    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        val player = entity as? Player ?: return -1
        if (victim == null || state == null) return -1
        if (!player.settings.drainSpecial(SPECIAL_ENERGY)) return -1
        state.style = CombatStyle.MELEE
        state.weapon = Weapon(player.equipment[EquipmentContainer.SLOT_WEAPON])
        var hit = 0
        if (isAccurateImpact(entity, victim, CombatStyle.MELEE)) {
            val max = calculateHit(entity, victim, 1.0)
            state.maximumHit = max
            hit = RandomFunction.random(max + 1)
        }
        state.estimatedHit = hit
        if (victim is NPC && victim.id in SeergazeCombat.ALL_VYREWATCH &&
            victim.skills.lifepoints - hit <= victim.skills.maximumLifepoints / 2) {
            victim.walkingQueue.reset()
            victim.locks.lockMovement(HOLD_TICKS)
            setAttribute(victim, "seergaze:held-until", getWorldTicks() + HOLD_TICKS)
            sendMessage(player, "The flail's chain holds the Vyrewatch in place!")
            SeergazeCombat.useCharge(player)
        }
        return 1
    }

    companion object {
        private const val SPECIAL_ENERGY = 50
        private const val HOLD_TICKS = 30
        private val ANIMATION = Animation(9097, Priority.HIGH)
        private val GRAPHIC = Graphics(-1)
    }
}
