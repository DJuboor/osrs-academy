package content.item.tier90

import core.api.getAttribute
import core.api.removeAttribute
import core.api.sendMessage
import core.api.setAttribute
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.MeleeSwingHandler
import core.game.node.entity.impl.Animator
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.plugin.Initializable
import core.plugin.Plugin

/**
 * The staff of light (RuneScape, February 2010; the ice strykewyrms' drop, who are not in this world): 75 Attack and
 * 75 Magic, a staff that autocasts as a slayer's staff does (Magic Dart), saves a combat spell's runes one cast in eight
 * and adds 15% to its magic damage (MagicSpell and CombatSwingHandler.getFormattedHit, which knew the staff by an id
 * 530's cache lacks), and does not degrade. Its special, Power of Light, takes the whole bar at the bar's click, needs
 * no target and for a minute halves the melee damage its wielder takes; taking a hit without the staff in hand ends it.
 * For that minute a tall ring of light (2013's spot model) stands round the wielder while the staff is in hand.
 */
@Initializable
class StaffOfLight : MeleeSwingHandler(), Plugin<Any> {
    override fun newInstance(arg: Any?): Plugin<Any> {
        CombatStyle.MELEE.swingHandler.register(Tier90.STAFF_OF_LIGHT, this)
        return this
    }

    override fun fireEvent(identifier: String, vararg args: Any): Any = if (identifier == "instant_spec") true else Unit

    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        val player = entity as? Player ?: return -1
        if (!player.settings.drainSpecial(100)) return -1
        player.visualize(ANIMATION, GRAPHIC)
        setAttribute(player, ATTRIBUTE, GameWorld.ticks + DURATION)
        setAttribute(player, RING_AT, GameWorld.ticks + RING_EVERY)
        sendMessage(player, "The power of light fills you, and shields you from harm.")
        GameWorld.Pulser.submit(Ring(player))
        return -1
    }

    /**
     * The ring of light stays round its wielder while Power of Light lasts: a spot plays its seq once, so it is sent
     * again before the seq ends (and after a hit's flash), only while the staff is in hand, and cleared at the end.
     */
    private class Ring(val player: Player) : Pulse(1, player) {
        var shown = true

        override fun pulse(): Boolean {
            val on = active(player) && player.equipment.getNew(EquipmentContainer.SLOT_WEAPON).id == Tier90.STAFF_OF_LIGHT
            if (!on) {
                if (shown) player.graphics(Animator.RESET_G)
                shown = false
                return !active(player)
            }
            if (!shown || GameWorld.ticks >= getAttribute(player, RING_AT, 0)) {
                player.graphics(GRAPHIC)
                setAttribute(player, RING_AT, GameWorld.ticks + RING_EVERY)
                shown = true
            }
            return false
        }
    }

    companion object {
        const val ATTRIBUTE = "staff-of-light:until"
        /** A minute. */
        const val DURATION = 100
        /** The tick the ring is sent again: its seq (11363) runs 3.6 s, so every 5 ticks keeps it up without a gap. */
        private const val RING_AT = "staff-of-light:ring-at"
        private const val RING_EVERY = 5
        private val ANIMATION = Animation(Tier90.LIGHT_SPECIAL, Priority.HIGH)
        private val GRAPHIC = Graphics(Tier90.LIGHT_GLOW)

        fun active(player: Player): Boolean = getAttribute(player, ATTRIBUTE, 0) > GameWorld.ticks

        /** A melee hit on [player] under Power of Light, halved; a hit taken without the staff in hand ends it. */
        @JvmStatic fun shield(player: Player, style: CombatStyle?, hit: Int): Int {
            if (!active(player)) return hit
            if (player.equipment.getNew(EquipmentContainer.SLOT_WEAPON).id != Tier90.STAFF_OF_LIGHT) {
                removeAttribute(player, ATTRIBUTE)
                return hit
            }
            if (style != CombatStyle.MELEE) return hit
            player.graphics(Graphics(Tier90.LIGHT_GLOW_HIT))
            setAttribute(player, RING_AT, GameWorld.ticks + 2) // the ring again once the hit's flash has played
            return hit / 2
        }

        /** It autocasts as a slayer's staff does. */
        @JvmStatic fun slayerStaff(player: Player): Boolean {
            val weapon = player.equipment.getNew(EquipmentContainer.SLOT_WEAPON)
            return weapon.id == Tier90.STAFF_OF_LIGHT || weapon.name.equals("Slayer's staff", true)
        }
    }
}
