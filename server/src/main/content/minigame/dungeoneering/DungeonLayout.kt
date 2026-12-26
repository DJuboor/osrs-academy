package content.minigame.dungeoneering

import kotlin.random.Random

/** A side of a room, clockwise from north: a room template's doors and a layout's links are named by these. */
enum class Side(val dx: Int, val dy: Int) {
    NORTH(0, 1), EAST(1, 0), SOUTH(0, -1), WEST(-1, 0);

    val opposite: Side get() = values()[(ordinal + 2) % 4]

    /** This side after a room is turned [turns] quarter turns clockwise (DynamicRegion's chunk rotation). */
    fun turned(turns: Int): Side = values()[(ordinal + turns) % 4]
}

/** What a room is for in a dungeon. */
enum class RoomRole { START, NORMAL, PUZZLE, BOSS }

/** What stands in a doorway between two rooms, on the side of the room nearer the start. */
sealed interface Door {
    /** An open doorway. */
    object Open : Door

    /**
     * Locked: opened with the key of [colour] and [shape] (each 0-7, in 601's obj order: [COLOURS], [SHAPES]), found in
     * [keyRoom].
     */
    data class Key(val colour: Int, val shape: Int, val keyRoom: Int) : Door {
        /** The key's obj: 601's (from 18202, two apart: each has a noted id, colour by colour) plus 1400, as Rs601.kt ports it. */
        val obj: Int get() = 19602 + 2 * (colour * 8 + shape)
        val name: String get() = "${COLOURS[colour]} ${SHAPES[shape].lowercase()} key"

        companion object {
            /** Every key's obj. */
            val OBJS = IntArray(64) { 19602 + 2 * it }
            val COLOURS = listOf("Orange", "Silver", "Yellow", "Green", "Blue", "Purple", "Crimson", "Gold")
            val SHAPES = listOf("Triangle", "Diamond", "Rectangle", "Pentagon", "Corner", "Crescent", "Wedge", "Shield")
        }
    }

    /** Opens once every monster of the room before it is dead. */
    object Guardian : Door

    /** Opened by [skill] (a Skills id) at [level]. */
    data class Skill(val skill: Int, val level: Int) : Door

    /** The boss room's door. */
    object Boss : Door
}

/**
 * A dungeon's floor plan: rooms on a [width] x [height] grid, linked as a tree from [start]; the tree's path from the
 * start to the boss room is the critical path. Room [i] is cell (i % width, i / width). [parent] is each room's room
 * nearer the start (-1 for the start), [doors] what bars the way into each room from its parent (Open for the start).
 */
class DungeonLayout(
    val width: Int,
    val height: Int,
    val start: Int,
    val boss: Int,
    val rooms: List<Int>,
    val parent: IntArray,
    val role: Map<Int, RoomRole>,
    val doors: Map<Int, Door>,
) {
    fun x(room: Int) = room % width
    fun y(room: Int) = room / width
    fun at(x: Int, y: Int) = y * width + x

    /** The room through [side] of [room], or -1 off the grid. */
    fun neighbour(room: Int, side: Side): Int {
        val nx = x(room) + side.dx; val ny = y(room) + side.dy
        return if (nx in 0 until width && ny in 0 until height) at(nx, ny) else -1
    }

    /** The sides of [room] that lead to a linked room. */
    fun sides(room: Int): Set<Side> = Side.values().filter { s ->
        val n = neighbour(room, s)
        n >= 0 && n in role && (parent[n] == room || parent[room] == n)
    }.toSet()

    /** The rooms from the start to [room], both included. */
    fun pathTo(room: Int): List<Int> = generateSequence(room) { r -> parent[r].takeIf { it >= 0 } }.toList().reversed()

    val criticalPath: List<Int> get() = pathTo(boss)

    /** The doors on the way from the start into [room], nearest the start first. */
    fun doorsTo(room: Int): List<Door> = pathTo(room).drop(1).map { doors.getValue(it) }
}

/**
 * The rules a layout is made to: [width] x [height] cells of which [rooms] are used, [keyDoors], [guardianDoors] and
 * [skillDoors] doors of each kind and [puzzles] puzzle rooms. A skill door takes one of [skills] and [skillLevel] gives
 * the level it asks for that skill; Floors.rules makes these for a party.
 */
data class LayoutRules(
    val width: Int,
    val height: Int,
    val rooms: Int,
    val keyDoors: Int,
    val guardianDoors: Int,
    val skillDoors: Int,
    val puzzles: Int,
    val skills: List<Int> = emptyList(),
    val skillLevel: (Int, Random) -> Int = { _, _ -> 1 },
) {
    init {
        require(width >= 2 && height >= 2 && rooms in 3..width * height) { "rooms $rooms on a $width x $height grid" }
    }
}

/**
 * Makes floor plans: a random tree grown from the start room over [LayoutRules.rooms] cells, the boss room at the
 * leaf farthest from the start (so the critical path is long), then doors laid on the tree's links. Every key lies in a
 * room the party can reach before the door it opens, and no two key doors share a colour and shape. Deterministic in
 * the seed, so a party's floor can be rebuilt and a test can name one.
 */
object DungeonGenerator {
    /** The keys in use: 8 colours by 8 shapes but the gold shield key, the last, taken out soon after launch. */
    const val KEYS = 63

    fun generate(rules: LayoutRules, seed: Long): DungeonLayout {
        val rnd = Random(seed)
        val w = rules.width; val h = rules.height
        val parent = IntArray(w * h) { -1 }
        val inTree = LinkedHashSet<Int>()
        val start = rnd.nextInt(w * h)
        inTree += start
        // the start room opens on two sides at a corner, or more: the start rooms come with doorways SW, NSW or NESW
        val frontier = ArrayList<Int>().apply { add(start) }
        val first = Side.values().filter { step(start, it, w, h) >= 0 }.shuffled(rnd).first()
        val second = Side.values().filter { it != first && it != first.opposite && step(start, it, w, h) >= 0 }.shuffled(rnd).first()
        for (s in listOf(first, second).take(rules.rooms - 1)) {
            val to = step(start, s, w, h)
            parent[to] = start; inTree += to; frontier += to
        }
        // grow: a random tree cell with a free neighbour, linked to that neighbour; favouring recent cells makes corridors
        while (inTree.size < rules.rooms) {
            val i = if (rnd.nextInt(3) == 0) rnd.nextInt(frontier.size) else frontier.size - 1
            val from = frontier[i]
            val free = Side.values().map { s -> step(from, s, w, h) }.filter { it >= 0 && it !in inTree }
            if (free.isEmpty()) { frontier.removeAt(i); continue }
            val to = free[rnd.nextInt(free.size)]
            parent[to] = from; inTree += to; frontier += to
        }
        val rooms = inTree.toList()
        fun depth(r: Int): Int { var d = 0; var c = r; while (parent[c] >= 0) { c = parent[c]; d++ }; return d }
        val children = rooms.groupBy { parent[it] }
        val leaves = rooms.filter { it != start && children[it].isNullOrEmpty() }
        val boss = leaves.maxWith(compareBy<Int> { depth(it) }.thenBy { it })
        val role = rooms.associateWith { RoomRole.NORMAL }.toMutableMap()
        role[start] = RoomRole.START; role[boss] = RoomRole.BOSS

        val doors = HashMap<Int, Door>()
        rooms.forEach { doors[it] = Door.Open }
        doors[boss] = Door.Boss
        // the links that may take a door: any but the boss room's own
        val links = rooms.filter { it != start && it != boss }.shuffled(rnd).toMutableList()

        // puzzle rooms: on the critical path where there are enough, else anywhere but the start and boss rooms
        val critical = generateSequence(boss) { parent[it].takeIf { p -> p >= 0 } }.toList().reversed()
        val puzzleAt = (critical.filter { role[it] == RoomRole.NORMAL }.shuffled(rnd) + links).distinct().take(rules.puzzles)
        puzzleAt.forEach { role[it] = RoomRole.PUZZLE }

        val used = HashSet<Int>()
        fun take(n: Int, make: (Int) -> Door?) {
            var left = n
            val it = links.iterator()
            while (left > 0 && it.hasNext()) {
                val r = it.next()
                // a puzzle room's doors on are its puzzle's own and take no other lock (every puzzle template has its own door in
                // each doorway but the way in; a fan server's rooms the same)
                if (r in used || role[parent[r]] == RoomRole.PUZZLE) continue
                val d = make(r) ?: continue
                doors[r] = d; used += r; it.remove(); left--
            }
        }
        // key doors: the key in a room reachable without this door or any later key door, so it never locks itself in
        val keys = (0 until KEYS).shuffled(rnd).iterator()
        take(rules.keyDoors) { r -> keyRoom(r, rooms, parent, doors, rnd)?.let { k -> keys.next().let { Door.Key(it / 8, it % 8, k) } } }
        // a guardian door leads out of a room with guardians: only a normal room has monsters (Dungeon.populate)
        take(rules.guardianDoors) { r -> Door.Guardian.takeIf { role[parent[r]] == RoomRole.NORMAL } }
        // skill doors only before side rooms: a party without the level must still reach every key and the boss
        val keyRooms = doors.values.filterIsInstance<Door.Key>().map { it.keyRoom }.toSet()
        fun under(r: Int, top: Int): Boolean { var c = r; while (c >= 0) { if (c == top) return true; c = parent[c] }; return false }
        if (rules.skills.isNotEmpty()) take(rules.skillDoors) { r ->
            if (critical.any { under(it, r) } || keyRooms.any { under(it, r) }) null
            else rules.skills[rnd.nextInt(rules.skills.size)].let { s -> Door.Skill(s, rules.skillLevel(s, rnd)) }
        }
        return DungeonLayout(w, h, start, boss, rooms, parent, role, doors)
    }

    private fun step(cell: Int, s: Side, w: Int, h: Int): Int {
        val x = cell % w + s.dx; val y = cell / w + s.dy
        return if (x in 0 until w && y in 0 until h) y * w + x else -1
    }

    /**
     * A room for the key of a door into [door]: one the party reaches through no key door (counting this one as
     * locked), other than [door]'s own subtree. Null when there is none.
     */
    private fun keyRoom(door: Int, rooms: List<Int>, parent: IntArray, doors: Map<Int, Door>, rnd: Random): Int? {
        fun under(r: Int, top: Int): Boolean { var c = r; while (c >= 0) { if (c == top) return true; c = parent[c] }; return false }
        fun open(r: Int): Boolean { var c = r; while (parent[c] >= 0) { if (doors[c] is Door.Key || doors[c] == Door.Boss) return false; c = parent[c] }; return true }
        fun keys(r: Int) = doors.values.count { it is Door.Key && it.keyRoom == r }
        val ok = rooms.filter { !under(it, door) && open(it) }
        // "one or two keys" a room (Rooms page, 2010-07); where every room in reach has two, a room behind other key
        // doors (2010's floors had keys behind keys) while a party starting with none still finds every key, and a
        // third key only where neither is left
        val free = ok.filter { keys(it) < 2 }
            .ifEmpty { rooms.filter { keys(it) < 2 && !under(it, door) && doors[it] != Door.Boss && solvable(rooms, parent, doors + (door to Door.Key(0, 0, it))) } }
            .ifEmpty { ok }
        return if (free.isEmpty()) null else free[rnd.nextInt(free.size)]
    }

    /** Whether a party with no keys, from the root, finds every key and opens every key door of [doors] (skill doors aside). */
    fun solvable(rooms: List<Int>, parent: IntArray, doors: Map<Int, Door>): Boolean {
        val reached = HashSet(rooms.filter { parent[it] < 0 })
        var grew = true
        while (grew) {
            grew = false
            for (room in rooms) if (room !in reached && parent[room] in reached) {
                val d = doors[room]
                if (d is Door.Skill || (d is Door.Key && d.keyRoom !in reached)) continue
                reached += room; grew = true
            }
        }
        return doors.filterValues { it is Door.Key }.keys.all { it in reached }
    }
}
