package content.skill.construction

import core.api.runTask
import core.api.sendMessage
import core.game.component.Component
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Direction
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * OSRS's House Viewer (its interface 422) on 530's unused 772, which this client's AcademyHouseViewer draws: a floor of the
 * house as OSRS's room icons on an 8 x 8 grid, north up, with the Dungeon, Ground and Upstairs tabs. A room is
 * selected with a click and moved by dragging it to an empty space, or with Move and a click on the space; Rotate and
 * the two arrows turn it, Delete removes it (RemovalDialogue's question), Build room on an empty space adds one
 * (530's room list, then [build]), and the portal icon takes him back to his portal. House Options' Viewer opens it,
 * in his house.
 *
 * Every change is the chat menu's (RoomMover, RoomOptionsDialogue): made at once, the house built again around him,
 * everything in the room kept and nothing paid; and it needs building mode, as the door spaces do. Better than OSRS:
 * while a room is dragged every space shows whether it would go there and, when not, why (the world works out each
 * room's answer for every space, [data]); the room shows the way it would face there and which of its doors would meet
 * a neighbour's; and the panel counts the room's furniture spaces built.
 *
 * The client sends ops on the window's components: a room's cell ([ROOM] + x * 8 + y) Select, Rotate clockwise, Rotate
 * anticlockwise, Move, Remove; an empty cell ([SPACE] + x * 8 + y) Move here, which moves the selected room (a drag
 * is a Select where it starts and a Move here where it ends), and Build room. Everything the window shows comes back as one text ([DATA]).
 */
object HouseViewer {
    const val IFACE = 772
    // the components the client handles or fills in (the client's AcademyHouseViewer)
    const val CLOSE = 1
    const val DATA = 2
    const val DUNGEON = 3
    const val GROUND = 4
    const val UPSTAIRS = 5
    const val MOVE = 6
    const val ROTATE = 7
    const val DELETE = 8
    const val TURN_ANTICLOCKWISE = 9
    const val TURN_CLOCKWISE = 10
    const val CANCEL = 11
    const val DONE = 12
    const val PORTAL = 13
    const val ROOM = 20 // 20..83: a room's cell, x * 8 + y
    const val SPACE = 84 // 84..147: an empty cell
    const val VIEW = 148 // the shown floor's rooms as built ([views])

    // the IF button packets of ops 1-5, as the world gets them
    const val OP1 = 155
    const val OP2 = 196
    const val OP3 = 124
    const val OP4 = 199
    const val OP5 = 234

    private const val FLOOR = "con:viewer-floor"
    private const val SELECTED = "con:viewer-selected"
    private const val MOVING = "con:viewer-moving"
    private const val STATUS = "con:viewer-status"
    private const val BUILD_AT = "con:viewer-build"
    private const val SENT_VIEWS = "con:viewer-views" // the [views] text the window has: sent again only when it changes

    private val TURNS = arrayOf(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)

    /** OSRS's house viewer icon for each room (its sprites 1368-1392); a room without one is drawn plain (-1). */
    private val SPRITES = mapOf(
        RoomProperties.PARLOUR to 1368, RoomProperties.GARDEN to 1369, RoomProperties.KITCHEN to 1370,
        RoomProperties.DINING_ROOM to 1371, RoomProperties.BEDROOM to 1372, RoomProperties.GAMES_ROOM to 1373,
        RoomProperties.SKILL_HALL to 1374, RoomProperties.SKILL_HALL_2 to 1374, RoomProperties.QUEST_HALL to 1375,
        RoomProperties.QUEST_HALL_2 to 1375, RoomProperties.CHAPEL to 1376, RoomProperties.WORKSHOP to 1377,
        RoomProperties.STUDY_ROOM to 1378, RoomProperties.PORTAL_CHAMBER to 1379, RoomProperties.THRONE_ROOM to 1380,
        RoomProperties.OUBILETTE to 1381, RoomProperties.DUNGEON_CORRIDOR to 1382, RoomProperties.DUNGEON_JUNCTION to 1383,
        RoomProperties.DUNGEON_STAIRS to 1384, RoomProperties.TREASURE_ROOM to 1385, RoomProperties.FORMAL_GARDEN to 1386,
        RoomProperties.COMBAT_ROOM to 1387, RoomProperties.COSTUME_ROOM to 1388, RoomProperties.MENAGERIE to 1390,
        RoomProperties.SUPERIOR_GARDEN to 1391, RoomProperties.ACHIEVEMENT_GALLERY to 1392,
    )

    /** House Options' Viewer: the window on the floor he stands on. */
    @JvmStatic fun open(player: Player) {
        val house = player.houseManager
        if (!house.isInHouse(player)) {
            sendMessage(player, "You need to be in your house to use the house viewer.")
            return
        }
        show(player, if (HouseManager.isInDungeon(player)) 3 else minOf(player.location.z, 1), -1, null)
    }

    /** The window open on floor [z], [cell] selected (-1: none), [status] its line (null: what to do next). */
    private fun show(player: Player, z: Int, cell: Int, status: String?) {
        player.setAttribute(FLOOR, z)
        player.setAttribute(SELECTED, cell)
        player.removeAttribute(MOVING)
        if (status == null) player.removeAttribute(STATUS) else player.setAttribute(STATUS, status)
        player.removeAttribute(SENT_VIEWS) // a window opened afresh has none
        player.interfaceManager.open(Component(IFACE))
        send(player)
    }

    // ---- Build room: an empty cell's op 2 ----

    /** 530's room list (402) for a room to go at [cell] on the shown floor; closed without a choice, back to the window. */
    private fun chooseRoom(player: Player, cell: Int) {
        val house = player.houseManager
        val z = floor(player)
        buildRefusal(player, null, z, cell / 8, cell % 8)?.let { fail(player, it); send(player); return }
        player.interfaceManager.open(Component(Components.POH_ROOMS_402))?.setCloseEvent { p, _ ->
            if (p.getAttribute<IntArray?>(BUILD_AT, null) != null) {
                p.removeAttribute(BUILD_AT)
                runTask(p, 1) { if (house.isInHouse(p)) show(p, z, -1, null) }
            }
            true
        }
        player.setAttribute(BUILD_AT, intArrayOf(z, cell / 8, cell % 8))
    }

    /** Where the room chosen from 530's room list goes, when the house viewer opened the list (null: a door space did). */
    @JvmStatic fun buildingAt(player: Player): IntArray? = player.getAttribute<IntArray?>(BUILD_AT, null)

    /**
     * The room chosen from the list built where Build room was chosen: turned the first way, north then clockwise, that
     * joins it to the house, and paid for as at a door space (BuildRoomDialogue); the window shows it selected.
     */
    @JvmStatic fun build(player: Player, props: RoomProperties) {
        val at = buildingAt(player) ?: return
        player.removeAttribute(BUILD_AT)
        val (z, x, y) = at.toList()
        val house = player.houseManager
        val room = Room.create(player, props)
        var reason = buildRefusal(player, props, z, x, y)
        var turn: Direction? = null
        if (reason == null) {
            house.rooms[z][x][y] = room
            turn = TURNS.firstOrNull { RoomMover.joins(house, z, x, y, it) }
            house.rooms[z][x][y] = null
            if (turn == null) reason = "The room wouldn't join up with your house there."
        }
        if (reason != null || turn == null) {
            sendMessage(player, reason!!)
            show(player, z, -1, reason)
            return
        }
        if (!platform.scaling.Scaling.freeConstruction) player.inventory.remove(Item(Items.COINS_995, props.cost))
        room.rotation = turn
        BuildingUtils.buildRoom(player, room, z, x, y, room.getExits(turn), true)
        show(player, z, x * 8 + y, "You build the ${name(room).lowercase()}.")
    }

    /**
     * Why [props] can't be built at [x], [y] on [z] (as BuildRoomDialogue and the door spaces refuse), or null; with no
     * room yet ([props] null) what any room there needs.
     */
    private fun buildRefusal(player: Player, props: RoomProperties?, z: Int, x: Int, y: Int): String? {
        val house = player.houseManager
        val there = house.rooms[z][x][y]
        val below = if (z in 1..2) house.rooms[z - 1][x][y] else null
        val bounds = house.boundaries
        val max = house.getMaximumDimension(player)
        val wide = maxOf(bounds.x + bounds.width - 1, x) - minOf(bounds.x, x) + 1
        val deep = maxOf(bounds.y + bounds.height - 1, y) - minOf(bounds.y, y) + 1
        return when {
            !building(player) -> "You need to be in building mode in your house to change it."
            there != null && !there.properties.isRoof -> "There's already a room there."
            house.roomAmount >= house.getMaximumRooms(player) -> "You currently have the maximum amount of rooms available."
            z in 1..2 && (below == null || below.properties.isRoof || below.properties.isLand) -> "You need a room under it to put a room there."
            z == 0 && ((wide > max && wide > bounds.width) || (deep > max && deep > bounds.height)) -> "Your house would be too large."
            props == null -> null
            player.skills.getStaticLevel(Skills.CONSTRUCTION) < props.level -> "You need a Construction level of ${props.level} to build this room."
            !platform.scaling.Scaling.freeConstruction && !player.inventory.contains(Items.COINS_995, props.cost) -> "You need ${"%,d".format(props.cost)} coins to build this room."
            props == RoomProperties.ACHIEVEMENT_GALLERY && AchievementGallery.has(house) -> "You can only have one achievement gallery in your house."
            z == 3 && props.isLand -> "You can't build this room inside your dungeon."
            z != 3 && props.isDungeon -> "You can only build this room in your dungeon."
            props.isLand && z != 0 -> "A garden can only be on the ground floor."
            else -> null
        }
    }

    /** The house changed under the open window (a room removed by RemovalDialogue): shown again. */
    @JvmStatic fun refresh(player: Player) {
        if (!player.interfaceManager.hasMainComponent(IFACE)) return
        player.removeAttribute(STATUS) // the line before the question is stale: back to what to do next
        send(player)
    }

    private fun send(player: Player) {
        player.packetDispatch.sendString(data(player), IFACE, DATA)
        val views = views(player)
        if (views == player.getAttribute<String?>(SENT_VIEWS, null)) return
        player.setAttribute(SENT_VIEWS, views)
        player.packetDispatch.sendString(views, IFACE, VIEW)
    }

    private fun floor(player: Player) = player.getAttribute(FLOOR, 0)

    private fun selected(player: Player): Int {
        val cell = player.getAttribute(SELECTED, -1)
        return if (cell >= 0 && player.houseManager.hasRoomAt(floor(player), cell / 8, cell % 8)) cell else -1
    }

    /**
     * The window's text, '|' between its fields: the floor (0, 1, or 3 for the dungeon); building mode (1 or 0); the
     * rooms built and the most allowed ("n/max"); the selected cell (-1: none); Move chosen (1 or 0); the panel's
     * line; the reasons a room can't go somewhere, '~' between them; and the floor's rooms, ';' between them, each
     * "cell,sprite,turn,exits,name,built,spaces,fits": its OSRS icon, its way (0-3, north to west clockwise), its
     * doors unturned (east, south, west, north as 1 or 0), its furniture spaces built of all, and for each cell (x * 8
     * + y) the way it would face moved there ('0'-'3'), why it can't ('a' + its reason's index) or '.' for its own; and
     * the cells the map shows ([area]).
     */
    @JvmStatic fun data(player: Player): String {
        val house = player.houseManager
        val z = floor(player)
        val building = building(player)
        val reasons = LinkedHashMap<String, Int>()
        val rooms = ArrayList<String>()
        for (x in 0 until 8) for (y in 0 until 8) {
            val room = house.rooms[z][x][y] ?: continue
            if (room.properties.isRoof) continue
            val fits = StringBuilder(64)
            for (nx in 0 until 8) for (ny in 0 until 8) {
                if (nx == x && ny == y) { fits.append('.'); continue }
                val (to, why) = RoomMover.fit(house, z, x, y, nx, ny, player)
                fits.append(if (to != null) '0' + to.toInteger() else 'a' + reasons.getOrPut(why!!) { reasons.size })
            }
            val exits = room.properties.exits.joinToString("") { if (it) "1" else "0" }
            val spaces = room.hotspots.map { it.hotspot }.filter { it != BuildHotspot.WINDOW && it != BuildHotspot.CHAPEL_WINDOW }
                .groupBy { BuildHotspot.getLinkedHotspots(it)?.get(0) ?: it }
            val built = spaces.values.count { kinds -> room.hotspots.any { it.hotspot in kinds && it.decorationIndex > -1 } }
            rooms += listOf(x * 8 + y, SPRITES[room.properties] ?: -1, room.rotation.toInteger(), exits, name(room),
                built, spaces.size, fits).joinToString(",")
        }
        val cell = selected(player)
        val moving = cell >= 0 && player.getAttribute(MOVING, false)
        val line = player.getAttribute<String?>(STATUS, null) ?: when {
            !building -> "Turn on building mode to change your house."
            cell < 0 -> "Select a room on the map, or drag one to move it."
            moving -> "Choose a space to move the ${name(house.rooms[z][cell / 8][cell % 8]).lowercase()} to."
            else -> "Drag the room to move it, or use the options to edit the room."
        }
        return listOf(z, if (building) 1 else 0, "${house.roomAmount}/${house.getMaximumRooms(player)}", cell,
            if (moving) 1 else 0, line, reasons.keys.joinToString("~"), rooms.joinToString(";"), area(house)).joinToString("|")
    }

    /**
     * The cells the map shows, as OSRS's shows only where the house can be, so the rooms draw large: every floor's
     * rooms and one cell round them (anywhere a room could be moved or built joins one), made square and kept on the
     * 8 x 8: "x,y,n", its south-west cell and its side.
     */
    @JvmStatic fun area(house: HouseManager): String {
        var x0 = 8; var y0 = 8; var x1 = -1; var y1 = -1
        for (z in 0..3) for (x in 0 until 8) for (y in 0 until 8) {
            val room = house.rooms[z][x][y] ?: continue
            if (room.properties.isRoof) continue
            x0 = minOf(x0, x); y0 = minOf(y0, y); x1 = maxOf(x1, x); y1 = maxOf(y1, y)
        }
        if (x1 < 0) return "0,0,8"
        x0 = maxOf(0, x0 - 1); y0 = maxOf(0, y0 - 1); x1 = minOf(7, x1 + 1); y1 = minOf(7, y1 + 1)
        val n = maxOf(x1 - x0, y1 - y0) + 1
        val x = (x0 - (n - (x1 - x0 + 1)) / 2).coerceIn(0, 8 - n)
        val y = (y0 - (n - (y1 - y0 + 1)) / 2).coerceIn(0, 8 - n)
        return "$x,$y,$n"
    }

    /**
     * The shown floor's rooms as they stand built, for the client to draw from above (the client's AcademyHouseViewer): ';'
     * between rooms, each "cell:x,y,z,turn:locs". x, y, z is the south-west tile of the chunk its floor is copied from
     * (in the cache's map), turned [turn] quarters clockwise as the house turns it; locs are what stands in the room
     * now, ' ' between them, each "id.p" with p = (x * 8 + y) << 7 | shape << 2 | rotation, x, y its south-west tile
     * in the room. Left out: a furniture space with nothing built (building mode's placeholder: the panel counts
     * those) and roofs, which would hide the room from above.
     */
    @JvmStatic fun views(player: Player): String {
        val house = player.houseManager
        val z = floor(player)
        val region = (if (z == 3) house.dungeonRegion else house.houseRegion) ?: return ""
        val plane = if (z == 3) 0 else z
        val out = ArrayList<String>()
        for (x in 0 until 8) for (y in 0 until 8) {
            val room = house.rooms[z][x][y] ?: continue
            if (room.properties.isRoof) continue
            val chunk = region.chunks[x][y][plane] ?: continue
            val locs = ArrayList<String>()
            for (lx in 0 until 8) for (ly in 0 until 8) for (o in chunk.getObjects(lx, ly)) {
                if (o == null || !o.isActive || !o.isRenderable || o.type in 12..21) continue
                val spot = BuildHotspot.forId(o.id, house.style)
                if (spot != null && spot != BuildHotspot.WINDOW && spot != BuildHotspot.CHAPEL_WINDOW) continue
                locs += "${o.id}.${(lx * 8 + ly) shl 7 or (o.type shl 2) or (o.rotation and 3)}"
            }
            val base = room.chunk.base
            out += "${x * 8 + y}:${base.x},${base.y},${base.z},${room.rotation.toInteger()}:${locs.joinToString(" ")}"
        }
        return out.joinToString(";")
    }

    private fun name(room: Room) = room.properties.getName().trim().replaceFirstChar { it.uppercase() }

    /** A click on the window: [opcode] the IF button packet (its op). */
    @JvmStatic fun click(player: Player, button: Int, opcode: Int) {
        val house = player.houseManager
        when (button) {
            CLOSE, DONE -> { player.interfaceManager.close(); return }
            DUNGEON, GROUND, UPSTAIRS -> {
                player.setAttribute(FLOOR, when (button) { DUNGEON -> 3; GROUND -> 0; else -> 1 })
                player.removeAttribute(SELECTED)
                player.removeAttribute(MOVING)
                player.removeAttribute(STATUS)
            }
            CANCEL -> {
                player.removeAttribute(SELECTED)
                player.removeAttribute(MOVING)
                player.removeAttribute(STATUS)
            }
            PORTAL -> {
                if (!house.isInHouse(player)) return
                player.properties.teleportLocation = house.enterLocation
                player.setAttribute(FLOOR, 0)
                player.removeAttribute(SELECTED)
                player.removeAttribute(MOVING)
                player.setAttribute(STATUS, "You return to your house's portal.")
            }
            in ROOM until ROOM + 64 -> {
                val cell = button - ROOM
                player.setAttribute(SELECTED, cell)
                player.removeAttribute(MOVING)
                player.removeAttribute(STATUS)
                when (opcode) {
                    OP2, OP3 -> edit(player) { turn(player, cell, opcode == OP2) }
                    OP4 -> startMove(player)
                    OP5 -> { remove(player, cell); return }
                }
            }
            in SPACE until SPACE + 64 -> {
                if (opcode == OP2) { chooseRoom(player, button - SPACE); return }
                val from = selected(player)
                if (from < 0) return
                val to = button - SPACE
                edit(player) {
                    RoomMover.move(player, floor(player), from / 8, from % 8, to / 8, to % 8)?.let { fail(player, it) } ?: run {
                        player.setAttribute(SELECTED, to)
                        player.removeAttribute(MOVING)
                        player.setAttribute(STATUS, "You move the ${name(house.rooms[floor(player)][to / 8][to % 8]).lowercase()}.")
                    }
                }
            }
            MOVE -> if (selected(player) >= 0) startMove(player)
            ROTATE, TURN_CLOCKWISE, TURN_ANTICLOCKWISE -> {
                val cell = selected(player)
                if (cell >= 0) edit(player) { turn(player, cell, button != TURN_ANTICLOCKWISE) }
            }
            DELETE -> {
                val cell = selected(player)
                if (cell >= 0) { remove(player, cell); return }
            }
            else -> return
        }
        send(player)
    }

    /** A change, made only in building mode in his own house (as the door spaces it stands in for). */
    private fun edit(player: Player, change: () -> Unit) {
        if (!building(player)) fail(player, "You need to be in building mode in your house to change it.")
        else change()
    }

    /** Whether he is in his house in building mode, or on his way into its rebuild (a change sends him there next tick). */
    private fun building(player: Player): Boolean {
        val house = player.houseManager
        if (!house.isBuildingMode) return false
        if (house.isInHouse(player)) return true
        val to = player.properties.teleportLocation?.regionId ?: return false
        return to == house.houseRegion?.id || to == house.dungeonRegion?.id
    }

    private fun fail(player: Player, reason: String) {
        player.setAttribute(STATUS, reason)
        sendMessage(player, reason)
    }

    private fun turn(player: Player, cell: Int, clockwise: Boolean) {
        val z = floor(player)
        RoomMover.turn(player, z, cell / 8, cell % 8, clockwise)?.let { fail(player, it); return }
        player.setAttribute(STATUS, "You turn the ${name(player.houseManager.rooms[z][cell / 8][cell % 8]).lowercase()}.")
    }

    private fun startMove(player: Player) {
        val cell = selected(player)
        val z = floor(player)
        val room = player.houseManager.rooms[z][cell / 8][cell % 8]
        RoomMover.refusal(player.houseManager, z, cell / 8, cell % 8, -1, -1, room.rotation)?.let { fail(player, it); return }
        player.setAttribute(MOVING, true)
    }

    /** Delete: RemovalDialogue's question, as the door space's Remove; it shows the window again after ([refresh]). */
    private fun remove(player: Player, cell: Int) {
        edit(player) { player.dialogueInterpreter.open("con:remove", "room", intArrayOf(cell / 8, cell % 8), floor(player)) }
        send(player)
    }
}

class HouseViewerListener : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(HouseViewer.IFACE) { player, _, opcode, button, _, _ ->
            HouseViewer.click(player, button, opcode)
            true
        }
    }
}
