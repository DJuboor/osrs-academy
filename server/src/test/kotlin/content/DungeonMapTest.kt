package content

import TestUtils
import content.minigame.dungeoneering.Door
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonDrops
import content.minigame.dungeoneering.DungeonKeyBag
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.DungeonMapView
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.Side
import core.api.getScenery
import core.cache.def.impl.IfaceDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/** The floor's map and the party's keys: one member takes a key, another opens its door across the floor. */
class DungeonMapTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

    /** A two-player floor with a key door off the start room. */
    private fun withKeyDoor(tag: String, body: (Player, Player, Dungeon, Int) -> Unit) {
        for (seed in 1L..60L) {
            val ps = (1..2).map { TestUtils.getMockPlayer("dgm-$tag-$seed-$it").also { p -> p.inventory.clear(); p.equipment.clear() } }
            try {
                val d = Dungeon(DungeonSettings(1, 1, DungeonSize.SMALL, 2), ps, seed).also { it.start() }
                TestUtils.advanceTicks(2, false)
                val child = d.layout.rooms.firstOrNull { d.layout.parent[it] == d.layout.start && d.layout.doors[it] is Door.Key } ?: continue
                body(ps[0], ps[1], d, child)
                return
            } finally { ps.forEach { Dungeon.of(it)?.leave(it, false); it.close() } }
        }
        fail<Unit>("no seed in 60 put a key door by the start room")
    }

    @Test fun a_key_one_takes_opens_its_door_for_another() = withKeyDoor("keys") { a, b, d, child ->
        val key = d.layout.doors[child] as Door.Key
        val g = DungeonDrops.place(key.obj, 1, a.location)
        InteractionListeners.run(key.obj, IntType.GROUNDITEM, "take", a, g)
        TestUtils.advanceTicks(3, false)
        assertTrue(key.obj in d.keys, "the party's")
        for (p in listOf(a, b)) assertEquals(DungeonKeyBag.IFACE, p.interfaceManager.overlay?.id, "on every member's screen")
        assertFalse(a.inventory.contains(key.obj, 1), "not the taker's pack")
        val side = Side.values().first { d.layout.neighbour(d.layout.start, it) == child }
        d.use(b, d.layout.start, side, getScenery(d.doorAt(d.layout.start, side))!!)
        assertTrue(child in d.map.opened, "the other member opened it")
        assertFalse(key.obj in d.keys)
    }

    @Test fun the_map_draws_open_rooms_and_unknown_neighbours() = withKeyDoor("map") { a, _, d, child ->
        assertTrue(DungeonMapView.open(a))
        assertEquals(DungeonMapView.IFACE, a.interfaceManager.opened?.id)
        val start = DungeonMapView.drawn(d, d.layout.start)!!
        val sides = d.layout.sides(d.layout.start).joinToString("") { it.name.take(1) }
        assertEquals(2810 + SHAPES.indexOf(SHAPES.first { it.toSet() == sides.toSet() }),
            IfaceDefinition.forId(DungeonMapView.IFACE, start).spriteId, "the start room's shape, entered")
        val unknown = DungeonMapView.drawn(d, child)!!
        assertTrue(IfaceDefinition.forId(DungeonMapView.IFACE, unknown).spriteId in listOf(2806, 2807, 2808, 2809), "a ? beyond the key door")
        d.layout.rooms.firstOrNull { r -> r !in d.map.opened && d.layout.sides(r).none { d.layout.neighbour(r, it) in d.map.opened } }
            ?.let { assertNull(DungeonMapView.drawn(d, it), "a room no open room borders is not drawn") }
        d.keys += (d.layout.doors[child] as Door.Key).obj
        val side = Side.values().first { d.layout.neighbour(d.layout.start, it) == child }
        d.use(a, d.layout.start, side, getScenery(d.doorAt(d.layout.start, side))!!)
        assertTrue(IfaceDefinition.forId(DungeonMapView.IFACE, DungeonMapView.drawn(d, child)!!).spriteId in 2791..2805, "drawn once opened, darker till entered")
    }

    /** An agent reads the map as text: the start room with its key door, the key's name, and it once the party holds it. */
    @Test fun an_agent_reads_the_map_as_text() = withKeyDoor("read") { a, _, d, child ->
        val side = Side.values().first { d.layout.neighbour(d.layout.start, it) == child }.name.lowercase()
        val key = d.layout.doors[child] as Door.Key
        fun start(): Map<*, *> = (DungeonMapView.read(d, a)["rooms"] as List<*>).map { it as Map<*, *> }.single { it["start"] == true }
        assertEquals("locked: needs the ${key.name.lowercase()}", (start()["doors"] as Map<*, *>)[side])
        assertEquals(d.map.tile(d.layout.start, 7, 7).let { listOf(it.x, it.y) }, DungeonMapView.read(d, a)["room"])
        d.keys += key.obj
        assertEquals("locked: needs the ${key.name.lowercase()} (the party has it)", (start()["doors"] as Map<*, *>)[side])
        assertEquals(listOf(key.name), DungeonMapView.read(d, a)["keys"])
    }

    /**
     * A tile a player can walk to on a floor is floor to the engine, in every theme: a drop on it is picked up standing on
     * it, and code that asks for a free tile (isTeleportPermitted, isClipped) finds it.
     */
    @Test fun a_tile_walked_to_is_floor() {
        for (floor in listOf(1, 12, 18, 36, 48)) {
            val p = TestUtils.getMockPlayer("dgm-floor-$floor")
            try {
                val d = Dungeon(DungeonSettings(floor, 6, DungeonSize.SMALL, 1), listOf(p), 5L).also { it.start() }
                for (room in d.layout.rooms) d.open(room)
                var walked = 0
                for (room in d.layout.rooms) {
                    val side = Side.values().first { d.layout.neighbour(room, it).let { n -> n >= 0 && n in d.layout.rooms && (d.layout.parent[n] == room || d.layout.parent[room] == n) } }
                    val seen = hashSetOf(d.front(room, side)); val queue = ArrayDeque(seen)
                    while (queue.isNotEmpty()) for (dir in listOf(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
                        val at = queue.first()
                        val to = at.transform(dir.stepX, dir.stepY, 0)
                        if (d.map.roomAt(to) == room && to !in seen && dir.canMove(to)) { seen += to; queue += to }
                        if (dir == Direction.WEST) queue.removeFirst()
                    }
                    walked += seen.size
                    val template = d.map.plan.getValue(room).template
                    assertEquals(emptyList<Any>(), seen.filter { !RegionManager.isLandscape(it) }.map { it.x - d.map.roomBase(room).x to it.y - d.map.roomBase(room).y },
                        "floor $floor room $room, template ${template.x}, ${template.y}: tiles walked to and no floor")
                }
                assertTrue(walked > 500, "floor $floor: only $walked tiles walked")
            } finally { Dungeon.of(p)?.leave(p, false); p.close() }
        }
    }

    /** 601's room shapes in its sprite order, from 2791 (the cache tool's MAP_SHAPES). */
    private val SHAPES = listOf("S", "W", "N", "E", "SW", "NW", "NE", "ES", "NSW", "NEW", "NES", "ESW", "NESW", "NS", "EW")
}
