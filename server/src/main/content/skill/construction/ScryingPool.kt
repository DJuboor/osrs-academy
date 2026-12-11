package content.skill.construction

import content.skill.construction.HouseManager
import core.api.addDialogueAction
import core.api.clearLogoutListener
import core.api.registerLogoutListener
import core.api.sendDialogueOptions
import core.api.sendMessage
import core.api.submitWorldPulse
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion

/**
 * The portal chamber's scrying pool: look through one of the room's directed portals at the place it leads to. The
 * player is moved, unseen and rooted, into a copy of the destination's region for [VIEW_TICKS], with the camera theirs to
 * turn and zoom, then put back by the pool. Not a cutscene: the client dropped the connection (an NPE in an
 * IF_OPENSUB's onLoad scripts) as the cutscene version ended and reopened the tabs and fade overlays.
 */
object ScryingPool {
    /** Set while the owner is looking through the pool, so HouseZone keeps the house standing. */
    const val ATTRIBUTE_SCRYING = "con:scrying"

    /** [destinations]: each directed portal's place name and where it leads, in portal order. */
    @JvmStatic
    fun scry(player: Player, destinations: Map<String, Location>) {
        if (destinations.isEmpty()) {
            sendMessage(player, "None of the portals in this room have been directed anywhere yet.")
            return
        }
        val names = destinations.keys.toList()
        if (names.size == 1) {
            view(player, names[0], destinations.getValue(names[0]))
            return
        }
        sendDialogueOptions(player, "Scry which portal?", *names.toTypedArray())
        addDialogueAction(player) { p, button ->
            val name = names.getOrNull(button - 2) ?: return@addDialogueAction
            view(p, name, destinations.getValue(name))
        }
    }

    /** How long a look lasts. */
    const val VIEW_TICKS = 25

    /** An NPC whose one model (2214) is empty: worn as the player's appearance, it hides their own model in the view. */
    const val UNSEEN_NPC = 5948

    /** A look at [destination] ([name] for the message) from wherever the player stands; the portal nexus's Scry Mode (content.skill.construction.PortalNexus) too. */
    fun view(player: Player, name: String, destination: Location) {
        val house = player.getAttribute<HouseManager>("poh_entry", player.houseManager)
        val pool = player.location
        val copy = DynamicRegion.create(destination.regionId)
        sendMessage(player, "You gaze into the pool and see ${name.lowercase().replaceFirstChar { it.uppercase() }}.")
        player.setAttribute(ATTRIBUTE_SCRYING, true)
        player.lock(VIEW_TICKS + 2)
        player.walkingQueue.reset()
        player.appearance.transformNPC(UNSEEN_NPC)
        player.appearance.sync()
        player.properties.teleportLocation = copy.baseLocation.transform(destination.localX, destination.localY, destination.z)
        // logging out mid-view lands outside the house, as logging out in it does
        registerLogoutListener(player, "scrying") { p ->
            p.location = house.location.exitLocation
            restore(p)
        }
        submitWorldPulse(object : Pulse(VIEW_TICKS) {
            override fun pulse(): Boolean {
                if (!player.isActive || !player.getAttribute(ATTRIBUTE_SCRYING, false)) return true
                player.properties.teleportLocation = pool
                restore(player)
                clearLogoutListener(player, "scrying")
                return true
            }
        })
    }

    private fun restore(player: Player) {
        player.removeAttribute(ATTRIBUTE_SCRYING)
        player.appearance.transformNPC(-1)
        player.appearance.sync()
        player.unlock()
    }
}
