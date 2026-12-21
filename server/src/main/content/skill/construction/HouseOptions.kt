package content.skill.construction

import content.skill.construction.BuildHotspotType
import content.skill.construction.HouseManager
import content.skill.construction.BellPullListener
import core.api.sendMessage
import core.api.sendString
import core.api.setVarp
import core.game.global.action.DoorActionHandler
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.system.config.DoorConfigLoader
import core.game.world.map.Location
import java.util.WeakHashMap

/**
 * OSRS's House Options (Settings > House Options), on 530's house options tab (398), which this client's AcademyHouseOptions
 * draws as OSRS's panel: the Viewer (HouseViewer), building mode, Teleport inside, render doors, expel guests, leave house, call servant,
 * rearrange rooms (the room he stands in turned or moved, [RoomOptionsDialogue]), and the room count and house value. The panel's buttons follow 398's 24 components (530's own, ConstructionInterface's,
 * still work for a client without the panel).
 *
 * The client reads [VARP]: [BUILD] while the player stands in his house in building mode (it also puts Build and
 * Remove first on the house's hotspots and furniture), [TELEPORT_INSIDE], the doors setting at [DOORS_SHIFT] and
 * [HANDLED] (the world runs the panel).
 */
object HouseOptions {
    const val VARP = 3418
    const val BUILD = 1
    const val TELEPORT_INSIDE = 2
    const val DOORS_SHIFT = 2
    const val HANDLED = 16
    const val DOORS_CLOSED = 0
    const val DOORS_OPEN = 1
    const val DOORS_OFF = 2

    const val IFACE = 398
    const val TELEPORT_ON = 30
    const val TELEPORT_OFF = 31
    const val DOORS_CLOSED_BUTTON = 32
    const val DOORS_OPEN_BUTTON = 33
    const val DOORS_OFF_BUTTON = 34
    const val CALL_SERVANT = 35
    const val ROOMS_TEXT = 36
    const val VALUE_TEXT = 37
    const val BUILD_ON = 38
    const val BUILD_OFF = 39
    const val EXPEL = 40
    const val LEAVE = 41
    const val CLOSE = 42
    const val REARRANGE = 43
    const val VIEWER = 44

    private const val TELEPORT_OUTSIDE = "poh:teleport-outside"
    private const val DOORS = "poh:doors"

    /** The doors setting each loaded house was built with: its owner's, as he last entered. */
    private val houseDoors = WeakHashMap<HouseManager, Int>()

    @JvmStatic fun teleportsInside(player: Player) = !player.getAttribute(TELEPORT_OUTSIDE, false)

    @JvmStatic fun doors(player: Player) = player.getAttribute(DOORS, DOORS_CLOSED)

    @JvmStatic fun doors(house: HouseManager) = synchronized(houseDoors) { houseDoors[house] ?: DOORS_CLOSED }

    /** The varp and texts the panel shows; [build] whether he is in his house in building mode. */
    @JvmStatic fun sync(player: Player, build: Boolean = inBuildMode(player)) {
        var v = HANDLED or (doors(player) shl DOORS_SHIFT)
        if (build) v = v or BUILD
        if (teleportsInside(player)) v = v or TELEPORT_INSIDE
        setVarp(player, VARP, v)
        val house = player.houseManager
        HouseLastTeleport.send(player)
        core.game.world.GameWorld.Pulser.submit(object : core.game.system.task.Pulse(2, player) { // and once he stands in the house, whose nexus it is
            override fun pulse(): Boolean { HouseLastTeleport.send(player); return true }
        })
        sendString(player, "Number of rooms: ${house.roomAmount}", IFACE, ROOMS_TEXT)
        sendString(player, "House value: ${"%,d".format(value(house))} coins", IFACE, VALUE_TEXT)
    }

    private fun inBuildMode(player: Player) = player.houseManager.isBuildingMode && player.houseManager.isInHouse(player)

    /** The Options tab's House Options button. */
    @JvmStatic fun open(player: Player) = sync(player)

    /** HouseManager.preEnter: the house about to be built takes its owner's doors setting. */
    @JvmStatic fun entering(player: Player, house: HouseManager) {
        if (player.houseManager === house) synchronized(houseDoors) { houseDoors[house] = doors(player) }
    }

    /** HouseManager.construct: with the doors set to open, every door of the built house opened. */
    @JvmStatic fun built(house: HouseManager) {
        if (house.isBuildingMode || doors(house) != DOORS_OPEN) return
        val region = house.houseRegion ?: return
        val ids = setOf(house.style.doorId, house.style.secondDoorId)
        val done = HashSet<Scenery>()
        for (z in 0 until 3) for (cx in 0 until 8) for (cy in 0 until 8) {
            val chunk = region.chunks[cx][cy][z] ?: continue
            for (x in 0 until 8) for (y in 0 until 8) for (door in chunk.getObjects(x, y).filterNotNull().filter { it.id in ids }) {
                if (door in done) continue
                val config = DoorConfigLoader.forId(door.id) ?: continue
                val second = DoorActionHandler.getSecondDoor(door, null)?.takeIf { it.id in ids && it !in done }
                done.add(door)
                if (second != null) done.add(second)
                val secondReplace = second?.let { DoorConfigLoader.forId(it.id)?.replaceId } ?: -1
                DoorActionHandler.open(door, second, config.replaceId, secondReplace, true, -1, false)
            }
        }
    }

    /** Room.placeDoors: the id a door hotspot becomes, after the doors setting (off: no door, an open doorway). */
    @JvmStatic fun door(house: HouseManager, id: Int): Int {
        val isDoor = id == house.style.doorId || id == house.style.secondDoorId
        return if (isDoor && doors(house) == DOORS_OFF) -1 else id
    }

    /** HouseZone's leave: out of his house, building mode no longer shows (unless he is only moving into its rebuild). */
    @JvmStatic fun left(player: Player, house: HouseManager) {
        val dest = player.properties.teleportLocation
        if (dest != null && (dest.regionId == house.houseRegion?.id || dest.regionId == house.dungeonRegion?.id)) return
        sync(player, false)
    }

    /** The exit portal's Build mode and the panel's On and Off: building mode switched, for the owner in his house. */
    @JvmStatic fun toggleBuildMode(player: Player) {
        val house = player.houseManager
        if (!house.isInHouse(player)) {
            sendMessage(player, "Only the owner of the house can change its building mode.")
            return
        }
        house.toggleBuildingMode(player, !house.isBuildingMode)
    }

    /** A click on one of the panel's own buttons (398's are ConstructionInterface's): true if it was one. */
    @JvmStatic fun button(player: Player, button: Int): Boolean {
        when (button) {
            TELEPORT_ON, TELEPORT_OFF -> {
                if (button == TELEPORT_ON) player.removeAttribute(TELEPORT_OUTSIDE) else player.setAttribute("/save:$TELEPORT_OUTSIDE", true)
                sendMessage(player, if (button == TELEPORT_ON) "Teleports to your house will take you inside." else "Teleports to your house will take you to its portal.")
            }
            DOORS_CLOSED_BUTTON, DOORS_OPEN_BUTTON, DOORS_OFF_BUTTON -> {
                val mode = button - DOORS_CLOSED_BUTTON
                if (mode == DOORS_CLOSED) player.removeAttribute(DOORS) else player.setAttribute("/save:$DOORS", mode)
                val house = player.houseManager
                if (house.isInHouse(player) && doors(house) != mode) {
                    // the house built again around him with the new doors; guests would be left in the old one
                    house.expelGuests(player)
                    entering(player, house)
                    house.reload(player, house.isBuildingMode)
                }
            }
            CALL_SERVANT -> BellPullListener.ring(player)
            REARRANGE -> {
                rearrange(player)
                return true
            }
            VIEWER -> {
                HouseViewer.open(player)
                return true
            }
            BUILD_ON, BUILD_OFF -> player.houseManager.toggleBuildingMode(player, button == BUILD_ON)
            EXPEL -> player.houseManager.expelGuests(player)
            LEAVE -> {
                // a guest too: HouseManager.leave goes by the house he entered
                if (player.houseManager.isInHouse(player) || Poh.houseAt(player) != null) HouseManager.leave(player) else sendMessage(player, "You can't do this outside of a house.")
            }
            CLOSE -> {
                player.interfaceManager.closeSingleTab()
                return true
            }
            else -> return false
        }
        sync(player)
        return true
    }

    /** Rearrange rooms: the room he stands in, in his house in building mode, offered to turn or move. */
    @JvmStatic fun rearrange(player: Player) {
        val house = player.houseManager
        if (!house.isBuildingMode || !house.isInHouse(player)) {
            sendMessage(player, "You need to be in building mode in your house to rearrange its rooms.")
            return
        }
        val z = if (HouseManager.isInDungeon(player)) 3 else player.location.z
        if (!house.hasRoomAt(z, player.location.chunkX, player.location.chunkY)) {
            sendMessage(player, "Stand in the room you want to rearrange.")
            return
        }
        player.dialogueInterpreter.open("con:roomopts", intArrayOf(player.location.chunkX, player.location.chunkY), false)
    }

    // ---- house teleports: Teleport inside off lands at the house's portal, outside ----

    /**
     * Where a house teleport (the spell, the tablet, the Construction cape) lands: in the house, which this builds
     * (as before), or with Teleport inside off at the portal of the house's town, the house left unbuilt.
     */
    @JvmStatic fun teleportTarget(player: Player): Location? {
        val house = player.houseManager
        if (!teleportsInside(player)) return house.location.exitLocation
        house.preEnter(player, false)
        return house.enterLocation
    }

    /** After the teleport was sent: what entering the house does (the servant, the varps, the music), if it went in. */
    @JvmStatic fun arrived(player: Player) {
        if (teleportsInside(player)) player.houseManager.postEnter(player, false)
    }

    // ---- the house's value ----

    /** What the house is worth: its rooms' prices and the materials of everything built in them. */
    @JvmStatic fun value(house: HouseManager): Long {
        var total = 0L
        for (plane in house.rooms) for (column in plane) for (room in column) {
            if (room == null || room.properties.isRoof) continue
            total += room.properties.cost
            val counted = HashSet<Any>()
            for (spot in room.hotspots) {
                val index = spot.decorationIndex
                if (index < 0 || index >= spot.hotspot.decorations.size) continue
                // a recursive or linked set (a rug's tiles, a cage's sides) is one piece of furniture
                val type = spot.hotspot.type
                if ((type == BuildHotspotType.RECURSIVE || type == BuildHotspotType.LINKED || type == BuildHotspotType.CREST) && !counted.add(spot.hotspot.decorations[index])) continue
                for (item in spot.hotspot.decorations[index].items) total += item.definition.value.toLong() * item.amount
            }
        }
        return total
    }
}
