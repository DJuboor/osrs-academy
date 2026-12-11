package content.skill.construction

import content.skill.construction.HouseManager
import content.skill.construction.Room
import core.api.sendMessage
import core.game.dialogue.DialogueInterpreter
import core.game.dialogue.DialoguePlugin
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.plugin.Initializable

/**
 * OSRS's room moving and rotating in building mode: a built room turned a quarter at a time, or picked up and put
 * down at another door space on its floor, with everything built in it kept and nothing paid or earned. A room's
 * door space (BuildOptionPlugin) offers Rotate clockwise, Rotate anticlockwise, Move and Remove ([RoomOptionsDialogue]).
 *
 * A change is refused when it would cut a room off: every room reachable from the house's way in before (on the
 * ground floor its portal's garden, on the other floors and in the dungeon a room with stairs) must be reachable after,
 * through doors that meet. A room with stairs can't be moved or turned (its stairs line up with the floor above or
 * below), nor can one supporting a room above, and a room upstairs needs a room under its new place.
 */
object RoomMover {
    /** The room picked up with Move, as [plane, x, y], until it is put down at a door space. */
    const val MOVING = "con:moving"

    private val ORDER = arrayOf(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)

    /** The room at [z], [x], [y] turned to the next way, clockwise or not, that keeps the house joined up. */
    @JvmStatic fun rotate(player: Player, z: Int, x: Int, y: Int, clockwise: Boolean): Boolean {
        val reason = turn(player, z, x, y, clockwise) ?: return true
        sendMessage(player, reason)
        return false
    }

    /** As [rotate], with why the room couldn't be turned (null: it was) in place of the message. */
    @JvmStatic fun turn(player: Player, z: Int, x: Int, y: Int, clockwise: Boolean): String? {
        val house = player.houseManager
        val room = house.rooms[z][x][y]
        if (room == null || room.properties.isRoof) return "There is no room there."
        val start = ORDER.indexOf(room.rotation)
        var reason: String? = null
        for (step in 1..3) {
            val to = ORDER[Math.floorMod(start + if (clockwise) step else -step, 4)]
            reason = refusal(house, z, x, y, x, y, to)
            if (reason == null) {
                room.rotation = to
                rebuild(player, z, x, y, x, y)
                return null
            }
        }
        return reason ?: "That room can't be turned."
    }

    /** Move: the room at [z], [x], [y] picked up, to go where the next empty door space he builds at leads. */
    @JvmStatic fun pickUp(player: Player, z: Int, x: Int, y: Int) {
        val house = player.houseManager
        val room = house.rooms[z][x][y] ?: return
        refusal(house, z, x, y, -1, -1, room.rotation)?.let { sendMessage(player, it); return }
        player.setAttribute(MOVING, intArrayOf(z, x, y))
        sendMessage(player, "Choose an empty door space on this floor to move the ${room.properties.getName()} to.")
    }

    /** The picked-up room put down at [nx], [ny] on [z], turned the first way from its own that fits: true if it went. */
    @JvmStatic fun putDown(player: Player, z: Int, nx: Int, ny: Int): Boolean {
        val from = player.getAttribute<IntArray?>(MOVING, null) ?: return false
        player.removeAttribute(MOVING)
        val room = player.houseManager.rooms[from[0]][from[1]][from[2]]
        if (room == null || room.properties.isRoof) return false
        if (from[0] != z) {
            sendMessage(player, "A room can only be moved within its own floor.")
            return true
        }
        sendMessage(player, move(player, z, from[1], from[2], nx, ny) ?: "You move the ${room.properties.getName()}.")
        return true
    }

    /** The room at [z], [x], [y] moved to [nx], [ny], turned as [fit] says; why it couldn't be (null: it was). */
    @JvmStatic fun move(player: Player, z: Int, x: Int, y: Int, nx: Int, ny: Int): String? {
        val house = player.houseManager
        val room = house.rooms[z][x][y]
        if (room == null || room.properties.isRoof) return "There is no room there."
        val (to, reason) = fit(house, z, x, y, nx, ny, player)
        if (to == null) return reason
        room.rotation = to
        house.rooms[z][nx][ny] = room
        house.rooms[z][x][y] = null
        if (z < 2) { // its roof goes with it
            val roof = house.rooms[z + 1][x][y]
            if (roof != null && roof.properties.isRoof) {
                house.rooms[z + 1][x][y] = null
                house.rooms[z + 1][nx][ny] = roof
            }
        }
        rebuild(player, z, x, y, nx, ny)
        return null
    }

    /**
     * The way the room at [z], [x], [y] would face put down at [nx], [ny] (the first from its own, clockwise, that
     * fits) or, when none does, why not.
     */
    @JvmStatic fun fit(house: HouseManager, z: Int, x: Int, y: Int, nx: Int, ny: Int, player: Player?): Pair<Direction?, String?> {
        val room = house.rooms[z][x][y] ?: return null to "There is no room there."
        val start = ORDER.indexOf(room.rotation)
        var reason: String? = null
        for (step in 0..3) {
            val to = ORDER[(start + step) % 4]
            reason = refusal(house, z, x, y, nx, ny, to, player) ?: return to to null
        }
        return null to (reason ?: "The room doesn't fit there.")
    }

    /** The house built again around him; standing in the room that moved, he moves with it. */
    private fun rebuild(player: Player, z: Int, x: Int, y: Int, nx: Int, ny: Int) {
        val inIt = player.location.chunkX == x && player.location.chunkY == y &&
            (if (z == 3) HouseManager.isInDungeon(player) else !HouseManager.isInDungeon(player) && player.location.z == z)
        player.houseManager.reload(player, true)
        if (inIt && (nx != x || ny != y)) {
            player.properties.teleportLocation = player.properties.teleportLocation.transform((nx - x) * 8, (ny - y) * 8, 0)
        }
    }

    /**
     * Why the room at [z], [x], [y] can't stand at [nx], [ny] turned to [to] (nx -1: why it can't be picked up at
     * all), or null if it can.
     */
    @JvmStatic fun refusal(house: HouseManager, z: Int, x: Int, y: Int, nx: Int, ny: Int, to: Direction, player: Player? = null): String? {
        val rooms = house.rooms
        val room = rooms[z][x][y] ?: return "There is no room there."
        val stairs = room.stairs
        if (stairs != null && stairs.decorationIndex > -1) return "You can't move or turn a room with stairs in it; remove them first."
        val moving = nx != x || ny != y
        if (!moving) return if (joinedUp(house, z, x, y, x, y, to)) null else "Turned that way, the room would cut part of your house off."
        if (z < 2 && rooms[z + 1][x][y]?.properties?.isRoof == false) return "You can't move a room supporting another room."
        if (nx < 0) return null
        if (nx > 7 || ny > 7) return "There's no space for the room there."
        val there = rooms[z][nx][ny]
        if (there != null && !there.properties.isRoof) return "There's already a room there."
        if (z < 2 && rooms[z + 1][nx][ny]?.properties?.isRoof == false) return "There's no space for the room there."
        if (z in 1..2) {
            val below = rooms[z - 1][nx][ny]
            if (below == null || below.properties.isRoof || below.properties.isLand) return "You need a room under it to put a room there."
        }
        if (z == 0 && player != null && tooWide(house, x, y, nx, ny, house.getMaximumDimension(player))) return "Your house would be too large."
        if (!joinedUp(house, z, x, y, nx, ny, to)) return "The room wouldn't join up with your house there."
        return null
    }

    /** Whether the ground floor, with the room at x, y moved to nx, ny, grows past [max] rooms across where it wasn't already. */
    private fun tooWide(house: HouseManager, x: Int, y: Int, nx: Int, ny: Int, max: Int): Boolean {
        fun span(move: Boolean): IntArray {
            var x0 = 8; var y0 = 8; var x1 = -1; var y1 = -1
            for (cx in 0 until 8) for (cy in 0 until 8) {
                val here = when {
                    move && cx == x && cy == y -> false
                    move && cx == nx && cy == ny -> true
                    else -> house.rooms[0][cx][cy] != null
                }
                if (here) { x0 = minOf(x0, cx); y0 = minOf(y0, cy); x1 = maxOf(x1, cx); y1 = maxOf(y1, cy) }
            }
            return intArrayOf(x1 - x0 + 1, y1 - y0 + 1)
        }
        val before = span(false)
        val after = span(true)
        return (after[0] > max && after[0] > before[0]) || (after[1] > max && after[1] > before[1])
    }

    /** Whether the room at [z], [x], [y], turned [to], is joined to the house's ways in. */
    @JvmStatic fun joins(house: HouseManager, z: Int, x: Int, y: Int, to: Direction): Boolean =
        reachable(house.rooms[z], z, house.rooms[z][x][y]!! to to)[x][y]

    /** Whether every room reachable before the room at x, y goes to nx, ny turned [to] is reachable after (the room too). */
    private fun joinedUp(house: HouseManager, z: Int, x: Int, y: Int, nx: Int, ny: Int, to: Direction): Boolean {
        val plane = house.rooms[z]
        val before = reachable(plane, z, null)
        val after = Array(8) { cx -> Array(8) { cy -> plane[cx][cy] } }
        val room = after[x][y]!!
        after[x][y] = null
        after[nx][ny] = room
        val reached = reachable(after, z, room to to)
        for (cx in 0 until 8) for (cy in 0 until 8) {
            if (!before[cx][cy]) continue
            val (ax, ay) = if (cx == x && cy == y) nx to ny else cx to cy
            if (!reached[ax][ay]) return false
        }
        return true
    }

    /** The rooms of [plane] joined to its ways in through doors that meet; [turned] a room taken as turned to its direction. */
    private fun reachable(plane: Array<Array<Room?>>, z: Int, turned: Pair<Room, Direction>?): Array<BooleanArray> {
        val seen = Array(8) { BooleanArray(8) }
        val queue = ArrayDeque<IntArray>()
        fun exits(r: Room) = if (turned != null && r === turned.first) r.getExits(turned.second) else r.exits
        for (cx in 0 until 8) for (cy in 0 until 8) {
            val r = plane[cx][cy] ?: continue
            if (r.properties.isRoof || !wayIn(r, z)) continue
            seen[cx][cy] = true
            queue.add(intArrayOf(cx, cy))
        }
        // exits: 0 east, 1 south, 2 west, 3 north (Room.getExits)
        val steps = arrayOf(intArrayOf(1, 0, 0, 2), intArrayOf(0, -1, 1, 3), intArrayOf(-1, 0, 2, 0), intArrayOf(0, 1, 3, 1))
        while (queue.isNotEmpty()) {
            val (cx, cy) = queue.removeFirst()
            val r = plane[cx][cy]!!
            for ((dx, dy, out, back) in steps) {
                val ox = cx + dx
                val oy = cy + dy
                if (ox !in 0..7 || oy !in 0..7 || seen[ox][oy]) continue
                val other = plane[ox][oy] ?: continue
                if (other.properties.isRoof || !exits(r)[out] || !exits(other)[back]) continue
                seen[ox][oy] = true
                queue.add(intArrayOf(ox, oy))
            }
        }
        return seen
    }

    /** A way into a floor: the ground floor's portal (a garden's first hotspot), elsewhere built stairs. */
    private fun wayIn(room: Room, z: Int): Boolean {
        if (z == 0) return room.properties.isLand && room.hotspots.isNotEmpty() && room.hotspots[0].decorationIndex == 0
        val stairs = room.stairs
        return stairs != null && stairs.decorationIndex > -1
    }
}

/**
 * A built room's door space: Rotate clockwise, Rotate anticlockwise, Move, Remove (RemovalDialogue) or Cancel; from
 * House Options' Rearrange (the room he stands in), the same without Remove.
 */
@Initializable
class RoomOptionsDialogue : DialoguePlugin {
    private var pos = IntArray(2)
    private var plane = 0
    /** Remove offered: not from House Options' Rearrange, which opens this for the room he stands in. */
    private var removable = true

    constructor() : super()
    constructor(player: Player?) : super(player)

    override fun newInstance(player: Player?): DialoguePlugin = RoomOptionsDialogue(player)

    override fun open(vararg args: Any?): Boolean {
        pos = args[0] as IntArray
        plane = if (HouseManager.isInDungeon(player)) 3 else player.location.z
        removable = args.getOrNull(1) as? Boolean ?: true
        if (removable) options("Rotate clockwise", "Rotate anticlockwise", "Move", "Remove", "Cancel")
        else options("Rotate clockwise", "Rotate anticlockwise", "Move", "Cancel")
        return true
    }

    override fun handle(interfaceId: Int, buttonId: Int): Boolean {
        end()
        when (buttonId) {
            1, 2 -> RoomMover.rotate(player, plane, pos[0], pos[1], buttonId == 1)
            3 -> RoomMover.pickUp(player, plane, pos[0], pos[1])
            4 -> if (removable) player.dialogueInterpreter.open("con:remove", "room", pos)
        }
        return true
    }

    override fun getIds(): IntArray = intArrayOf(DialogueInterpreter.getDialogueKey("con:roomopts"))
}
