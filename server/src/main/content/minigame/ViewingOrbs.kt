package content.minigame

import content.minigame.bountyhunter.BountyHunterActivity
import content.minigame.bountyhunter.CraterType
import content.minigame.clanwars.ClanWarsActivityPlugin
import core.api.LogoutListener
import core.api.sendMessage
import core.api.utils.PlayerCamera
import core.game.component.Component
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders

/**
 * The viewing orbs, as 2009 had them: Look-into at the Fight Pits (interface 374) and Use / View at the Clan Wars
 * viewing rooms and the Bounty Hunter craters (interface 649), each with five viewpoints (centre and the four corners)
 * and Stop Viewing. The Fight Pit is inside the viewer's loaded map, so that orb only moves the camera; a war arena or a
 * crater is too far for that, so its orb carries the viewer there unseen (invisible, locked, the crater's zone told by
 * the `viewing_orb` attribute it already checks) and brings them back to the orb on Stop Viewing, logout, or when the
 * game moves them (a war ending, a pit fight starting).
 */
object ViewingOrbs {
    const val ATTR = "viewing_orb"
    const val PITS_ORB = 9391
    const val CLAN_WARS_ORB = 28194
    const val CLAN_WARS_ORB_2 = 38693
    val BOUNTY_ORBS = mapOf(28209 to CraterType.LOW_LEVEL, 28210 to CraterType.MID_LEVEL, 28211 to CraterType.HIGH_LEVEL)

    const val PITS_IFACE = 374
    const val ORB_IFACE = 649

    /** 374's buttons (cache dump): 5 Stop Viewing, 11 Centre, 12 North-West, 13 North-East, 14 South-East, 15 South-West. */
    private val PITS_BUTTONS = mapOf(11 to "c", 12 to "nw", 13 to "ne", 14 to "se", 15 to "sw")
    const val PITS_EXIT = 5

    /** 649's: 9 Stop viewing, 13 North-west, 16 North-east, 19 South-west, 22 South-east, 25 Centre. */
    private val ORB_BUTTONS = mapOf(25 to "c", 13 to "nw", 16 to "ne", 19 to "sw", 22 to "se")
    const val ORB_EXIT = 9

    /** The pit's floor (where TzhaarFightPitsPlugin puts fighters). */
    private val PIT = ZoneBorders(2383, 5133, 2413, 5167)

    class View(val origin: Location, val camera: Boolean, val points: Map<String, Location>) {
        var at: Location = origin
    }

    private fun points(box: ZoneBorders, inset: Int, z: Int): Map<String, Location> {
        val w = box.southWestX + inset; val e = box.northEastX - inset
        val s = box.southWestY + inset; val n = box.northEastY - inset
        return mapOf("c" to Location((w + e) / 2, (s + n) / 2, z), "nw" to Location(w, n, z), "ne" to Location(e, n, z),
            "se" to Location(e, s, z), "sw" to Location(w, s, z))
    }

    fun viewing(p: Player): View? = p.getAttribute<View>(ATTR, null)

    fun lookIntoPits(p: Player) = open(p, PITS_IFACE, View(p.location, true, points(PIT, 3, 0)))

    fun useClanWarsOrb(p: Player) {
        val war = p.zoneMonitor.zones.map { it.zone }.filterIsInstance<ClanWarsActivityPlugin>().firstOrNull()
        if (war == null || war.ended) { sendMessage(p, "There is no war to watch."); return }
        open(p, ORB_IFACE, View(p.location, false, points(war.box(war.settings.arena.copy), 12, 0)))
    }

    fun useBountyOrb(p: Player, crater: CraterType) = open(p, ORB_IFACE, View(p.location, false, craterPoints(crater)))

    private val craters = HashMap<CraterType, Map<String, Location>>()

    /** The crater's viewpoints: on its floor, each the open ground nearest its place in the square the crater stands in. */
    fun craterPoints(crater: CraterType): Map<String, Location> = craters.getOrPut(crater) {
        val floor = floor(crater)
        fun open(l: Location) = (-2..2).all { x -> (-2..2).all { y -> l.transform(x, y, 0) in floor } }
        val ground = floor.filter(::open)
        points(crater.zone, 40, 0).mapValues { (_, at) -> ground.minByOrNull { (it.x - at.x) * (it.x - at.x) + (it.y - at.y) * (it.y - at.y) } ?: at }
    }

    /** Every clear tile that can be walked to from where the crater's players arrive. */
    private fun floor(crater: CraterType): Set<Location> {
        val box = crater.zone
        val seen = HashSet<Location>(); val next = ArrayDeque<Location>()
        fun add(l: Location) { if (box.insideBorder(l) && l !in seen && RegionManager.getClippingFlag(l) == 0) { seen += l; next += l } }
        BountyHunterActivity.arrivals(crater).forEach(::add)
        while (next.isNotEmpty()) next.removeFirst().let { l -> add(l.transform(1, 0, 0)); add(l.transform(-1, 0, 0)); add(l.transform(0, 1, 0)); add(l.transform(0, -1, 0)) }
        return seen
    }

    private fun open(p: Player, iface: Int, view: View) {
        if (viewing(p) != null) return
        p.walkingQueue.reset()
        p.setAttribute(ATTR, view)
        p.locks.lockMovement(Int.MAX_VALUE / 2)
        p.interfaceManager.removeTabs(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13)
        p.interfaceManager.openTab(3, Component(iface))
        p.interfaceManager.setViewedTab(3)
        if (!view.camera) p.isInvisible = true
        show(p, "c")
        // the game can move a viewer (a fight starting, a war ending): then the view ends where they were put
        GameWorld.Pulser.submit(object : Pulse(1, p) {
            override fun pulse(): Boolean {
                val v = viewing(p) ?: return true
                if (!p.isActive) return true
                if (p.location != v.at && p.properties.teleportLocation == null) { close(p, back = false); return true }
                return false
            }
        })
    }

    fun show(p: Player, key: String) {
        val v = viewing(p) ?: return
        val to = v.points[key] ?: return
        if (v.camera) {
            val cam = PlayerCamera(p)
            cam.setPosition(to.x, to.y - 6, 1400)
            cam.rotateTo(to.x, to.y, 0, 100)
        } else {
            v.at = to
            p.properties.teleportLocation = to
        }
    }

    fun close(p: Player, back: Boolean = true) {
        val v = viewing(p) ?: return
        p.removeAttribute(ATTR)
        if (v.camera) PlayerCamera(p).reset()
        else {
            p.isInvisible = false
            if (back) p.properties.teleportLocation = v.origin
        }
        p.locks.unlockMovement()
        p.interfaceManager.restoreTabs()
    }

    /** Logging out mid-view: back at the orb, seen, so the save holds the orb's tile. */
    fun logout(p: Player) {
        val v = viewing(p) ?: return
        p.removeAttribute(ATTR)
        p.isInvisible = false
        if (!v.camera) p.location = v.origin
    }

    fun button(p: Player, iface: Int, button: Int): Boolean {
        if (viewing(p) == null) return false
        val exit = if (iface == PITS_IFACE) PITS_EXIT else ORB_EXIT
        if (button == exit) { close(p); return true }
        val key = (if (iface == PITS_IFACE) PITS_BUTTONS else ORB_BUTTONS)[button] ?: return true
        show(p, key)
        return true
    }
}

class ViewingOrbListeners : InteractionListener, InterfaceListener {
    override fun defineListeners() {
        on(ViewingOrbs.PITS_ORB, IntType.SCENERY, "look-into") { player, _ ->
            ViewingOrbs.lookIntoPits(player); true
        }
        on(intArrayOf(ViewingOrbs.CLAN_WARS_ORB, ViewingOrbs.CLAN_WARS_ORB_2), IntType.SCENERY, "use") { player, _ ->
            ViewingOrbs.useClanWarsOrb(player); true
        }
        on(ViewingOrbs.BOUNTY_ORBS.keys.toIntArray(), IntType.SCENERY, "view") { player, node ->
            ViewingOrbs.useBountyOrb(player, ViewingOrbs.BOUNTY_ORBS.getValue(node.id)); true
        }
    }

    override fun defineInterfaceListeners() {
        on(ViewingOrbs.PITS_IFACE) { player, _, _, buttonID, _, _ -> ViewingOrbs.button(player, ViewingOrbs.PITS_IFACE, buttonID) }
        on(ViewingOrbs.ORB_IFACE) { player, _, _, buttonID, _, _ -> ViewingOrbs.button(player, ViewingOrbs.ORB_IFACE, buttonID) }
    }
}

class ViewingOrbLogout : LogoutListener {
    override fun logout(player: Player) = ViewingOrbs.logout(player)
}
