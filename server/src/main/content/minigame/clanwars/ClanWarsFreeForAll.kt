package content.minigame.clanwars

import core.api.LoginListener
import core.api.closeInterface
import core.api.getAttribute
import core.api.openInterface
import core.api.runTask
import core.api.setAttribute
import core.api.setVarbit
import core.game.component.Component
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.interaction.Option
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.map.zone.impl.MultiwayCombatZone

/**
 * The Challenge Hall's free-for-all portals (the 9 September 2008 update): the white portal (38698) to the safe arena,
 * where a death costs nothing and puts you back by its portal, and the red one (38699, after its warning, 793) to the
 * dangerous arena, where you lose your items as in the Wilderness and get no gravestone. Each arena's south strip, up
 * to the line of non-combat markers, is free of combat; its northern half is multi-way. The exit portal (38700) leads
 * back to the hall. The arenas' overlay (789) works out SAFE or DROPPED from where you stand.
 */
class ClanWarsFreeForAll : InteractionListener, InterfaceListener, LoginListener { // academy: login restores the arena overlay
    override fun defineListeners() {
        ZoneBuilder.configure(SAFE)
        ZoneBuilder.configure(DANGEROUS)
        on(SAFE_PORTAL, IntType.SCENERY, "enter") { player, _ -> SAFE.send(player); true }
        on(DANGEROUS_PORTAL, IntType.SCENERY, "enter") { player, _ ->
            if (getAttribute(player, NO_WARNING, false)) DANGEROUS.send(player) else openInterface(player, WARNING)
            true
        }
        on(EXIT_PORTAL, IntType.SCENERY, "leave") { player, node ->
            player.properties.teleportLocation = if (node.location.x > 2900) DANGEROUS_RETURN else SAFE_RETURN
            true
        }
    }

    /** academy:
     * A player saved inside an arena (a restart or a crash, which skip the logout's walk back to the hall) gets the
     * arena's overlay and attack option again: the login's window pane is drawn after the zone is entered and wiped
     * the "On death" box, so it is opened a tick later.
     */
    override fun login(player: Player) {
        val arena = listOf(SAFE, DANGEROUS).firstOrNull { it.arena.insideBorder(player) } ?: return
        runTask(player, 1) { arena.restore(player) }
    }

    override fun defineInterfaceListeners() {
        on(WARNING) { player, _, _, button, _, _ ->
            when (button) {
                GO_IN -> { closeInterface(player); DANGEROUS.send(player) }
                CANCEL -> closeInterface(player)
                TOGGLE -> {
                    val off = !getAttribute(player, NO_WARNING, false)
                    setAttribute(player, NO_WARNING, off)
                    setVarbit(player, 5279, if (off) 1 else 0)
                }
            }
            true
        }
    }

    /** One free-for-all arena: [arena] the whole of it, [line] the first row where fighting is allowed. */
    class Arena(val dangerous: Boolean, val arena: ZoneBorders, val line: Int, val arrival: ZoneBorders) :
        MapZone(if (dangerous) "clan wars ffa dangerous" else "clan wars ffa safe", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.GRAVES) {

        override fun configure() {
            register(arena)
            MultiwayCombatZone.getInstance().register(ZoneBorders(arena.southWestX, 5568, arena.northEastX, arena.northEastY))
        }

        fun send(player: Player) {
            player.properties.teleportLocation = arrival.randomWalkableLoc
        }

        fun fighting(l: Location) = l.y >= line

        override fun enter(e: Entity): Boolean {
            if (e is Player) restore(e) // academy: shared with login
            return super.enter(e)
        }

        /** academy: what being in the arena shows: the skull rules, the Attack option and the "On death" overlay. */
        fun restore(p: Player) {
            p.skullManager.isWilderness = true
            p.interaction.set(Option._P_ATTACK)
            p.interaction.remove(Option._P_ASSIST)
            p.interfaceManager.openOverlay(Component(OVERLAY))
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            if (e is Player) {
                e.skullManager.isWilderness = false
                e.interaction.remove(Option._P_ATTACK)
                e.interaction.set(Option._P_ASSIST)
                e.interfaceManager.closeOverlay()
                if (logout) e.location = if (dangerous) DANGEROUS_RETURN else SAFE_RETURN
                if (!dangerous) e.fullRestore() // academy: OSRS: by the portal or a teleport, hitpoints, prayer, stats and run energy are back and poison is cured
            }
            return super.leave(e, logout)
        }

        override fun continueAttack(e: Entity, target: Node, style: CombatStyle?, message: Boolean): Boolean {
            if (e is Player && target is Player) {
                if (!fighting(e.location) || !fighting(target.location)) {
                    if (message) e.sendMessage("You can't fight in the non-combat zone.")
                    return false
                }
            }
            return true
        }

        override fun death(e: Entity, killer: Entity?): Boolean {
            if (dangerous || e !is Player) return false
            // the safe arena: nothing lost, back by the portal
            e.properties.teleportLocation = arrival.randomWalkableLoc
            return true
        }
    }

    companion object {
        const val SAFE_PORTAL = 38698
        const val DANGEROUS_PORTAL = 38699
        const val EXIT_PORTAL = 38700
        const val WARNING = 793
        const val OVERLAY = 789
        const val GO_IN = 15
        const val CANCEL = 14
        const val TOGGLE = 9
        const val NO_WARNING = "/save:clanwars:ffa-no-warning"
        /** in the hall, beside each portal */
        val SAFE_RETURN: Location = Location.create(3267, 3691, 0)
        val DANGEROUS_RETURN: Location = Location.create(3273, 3691, 0)
        @JvmField val SAFE = Arena(false, ZoneBorders(2752, 5504, 2879, 5631), 5513, ZoneBorders(2810, 5510, 2819, 5511))
        @JvmField val DANGEROUS = Arena(true, ZoneBorders(2944, 5504, 3071, 5631), 5513, ZoneBorders(3002, 5510, 3011, 5511))
    }
}
