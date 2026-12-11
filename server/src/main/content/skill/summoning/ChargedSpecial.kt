package content.skill.summoning

import content.skill.summoning.Familiar
import content.skill.summoning.FamiliarSpecial
import core.game.node.entity.Entity
import core.game.world.GameWorld

/**
 * The titans' charged specials (Steel of Legends, Iron Within): the next swing hits several times. Upstream set the
 * charge and waited for a swing that never came when the titan wasn't already fighting (a single-way zone, or before
 * the fight), so the charge stuck and every later cast said "already charging" without firing. Now the cast needs
 * the owner's fight (it costs nothing otherwise), sends the titan at that target at once, and a charge that hasn't
 * fired within [EXPIRY] ticks lapses.
 */
object ChargedSpecial {
    const val EXPIRY = 10
    private const val AT = "academy:charged-at"

    /** Whether a charge set earlier is still waiting for its swing. */
    @JvmStatic
    fun pending(f: Familiar, charged: Boolean): Boolean = charged && f.getAttribute(AT, 0) + EXPIRY > GameWorld.ticks

    /** The cast's target (the titan's own, the owner's opponent, or the one chosen), or null when it can't fire. */
    @JvmStatic
    fun target(f: Familiar, special: FamiliarSpecial): Entity? {
        val chosen = special.node as? Entity
        val target = f.properties.combatPulse.getVictim()
            ?: SummoningOrb.opponent(f.getOwner(), f)
            ?: chosen?.takeIf { it != f.getOwner() && it != f }
        if (target == null) {
            f.getOwner().packetDispatch.sendMessage("Your familiar cannot fight whilst you are not in combat.")
            return null
        }
        return if (f.canCombatSpecial(target)) target else null
    }

    /** Marks the charge and sends the titan at the target, so the charged swing comes next. */
    @JvmStatic
    fun charge(f: Familiar, target: Entity) {
        f.setAttribute(AT, GameWorld.ticks)
        f.properties.combatPulse.attack(target)
    }
}
