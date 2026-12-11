package content.travel

import content.interfaces.FairyRing
import content.interfaces.FairyRingInterface
import core.api.Event
import core.api.LoginListener
import core.api.getAttribute
import core.api.sendMessage
import core.api.setAttribute
import core.api.setVarp
import core.api.teleport
import core.game.event.EventHook
import core.game.event.FairyRingDialEvent
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager.TeleportType
import core.game.system.task.Pulse
import core.game.world.GameWorld

/**
 * OSRS's "Last-destination (XYZ)" on fairy rings: once a code has taken the player somewhere, any fairy ring (and
 * Zanaris' main ring) offers it as the left click, Use keeping 530's own. The ring's option is "Last-destination" in
 * the cache (server/tools/cache Edits.kt); the academy client shows the code from varp [VARP] and hides the option until there
 * is one. The code is kept in the save.
 */
object FairyRingLastDestination {
    /** 0 for none, else 1 + the code's dial positions (A-D, I-L, P-S as 0-3): left + 4 * middle + 16 * right. */
    const val VARP = 3434
    private const val LAST = "/save:academy:fairy-ring-last"

    /** The rings that take the option: every ring FairyRingPlugin's Use sends to Zanaris, and Zanaris' main ring. */
    val RINGS = intArrayOf(12095, 14058, 14061, 14064, 14067, 14070, 14073, 14076, 14079, 14082, 14085, 14088, 14091,
        14094, 14097, 14100, 14103, 14106, 14109, 14112, 14115, 14118, 14121, 14124, 14127, 14130, 14133, 14136, 14139,
        14142, 14145, 14148, 14151, 14154, 14157, 14160, 16181, 16184, 23047, 27325, 37727, 12128)

    fun last(player: Player): FairyRing? = getAttribute(player, LAST, "").let { code -> FairyRing.values().firstOrNull { it.name == code } }

    fun varpValue(ring: FairyRing?): Int {
        if (ring == null) return 0
        val c = ring.name.lowercase()
        return 1 + "abcd".indexOf(c[0]) + 4 * "ijkl".indexOf(c[1]) + 16 * "pqrs".indexOf(c[2])
    }

    fun send(player: Player) = setVarp(player, VARP, varpValue(last(player)))

    /** A dial that took the player to its ring (FairyRingInterface marks those in the travel log first). */
    fun dialled(player: Player, ring: FairyRing) {
        if (ring.tile == null || !player.savedData.globalData.hasTravelLog(ring.ordinal)) return
        setAttribute(player, LAST, ring.name)
        send(player)
    }

    /** The option: as dialling the code at Zanaris' ring, with the ring's own checks (FairyRingPlugin's and the code's). */
    fun travel(player: Player) {
        val ring = last(player)
        if (ring?.tile == null) {
            sendMessage(player, "You haven't travelled by fairy ring yet.")
            return
        }
        if (!content.area.zanaris.FairyMagic.check(player)) return
        if (!ring.checkAccess(player)) return
        player.dispatch(FairyRingDialEvent(ring))
        teleport(player, ring.tile!!, TeleportType.FAIRY_RING)
    }

    class Listener : InteractionListener {
        override fun defineListeners() {
            on(RINGS, IntType.SCENERY, "last-destination") { player, _ -> travel(player); true }
        }
    }

    /** Hooks the dial event and sends the code a tick after login, once the save's attributes are in. */
    class Login : LoginListener {
        override fun login(player: Player) {
            player.hook(Event.FairyRingDialed, object : EventHook<FairyRingDialEvent> {
                override fun process(entity: Entity, event: FairyRingDialEvent) = dialled(entity as Player, event.fairyRing)
            })
            GameWorld.Pulser.submit(object : Pulse(1) {
                override fun pulse(): Boolean {
                    send(player)
                    return true
                }
            })
        }
    }
}
