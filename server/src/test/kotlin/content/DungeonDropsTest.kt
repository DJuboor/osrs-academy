package content

import TestUtils
import content.minigame.dungeoneering.*
import core.cache.def.impl.ItemDefinition
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** Dungeon monsters' and bosses' drops (DungeonDrops.kt): every item named is a dungeon obj, the uniques drop, a kill leaves them. */
class DungeonDropsTest {
    companion object { init { TestUtils.preTestSetup() } }

    private fun names(drops: List<Pair<Int, Int>>) = drops.map { ItemDefinition.forId(it.first).name }

    @Test fun every_drop_named_is_a_dungeon_obj_at_every_tier() {
        val monsters = Monsters.EVERY_FLOOR + Monsters.THEMED.values.flatten() + Monsters.SLAYER.map { it.name }
        val rnd = Random(3)
        for (name in monsters.distinct()) for (level in listOf(1, 40, 90, 140)) repeat(60) {
            for ((id, n) in DungeonDrops.roll(name, level, rnd)) {
                assertTrue(id in Dg.DUNGEON_OBJS, "$name: $id")
                assertTrue(n >= 1)
            }
        }
        for (name in DungeonDrops.BOSS.keys) for (level in listOf(1, 70, 200)) repeat(4) { DungeonDrops.boss(name, level, rnd) }
        assertTrue(Monsters.BOSS_NAMES.values.all { it in DungeonDrops.BOSS }, "every boss has its drop: ${Monsters.BOSS_NAMES.values - DungeonDrops.BOSS.keys}")
    }

    @Test fun the_uniques_drop_from_their_monsters() {
        val rnd = Random(5)
        fun all(name: String, level: Int) = (0 until 400).flatMap { names(DungeonDrops.roll(name, level, rnd)) }.toSet()
        assertTrue("Blood necklace" in all("Edimmu", 121))
        assertTrue("Seeker's charm" in all("Seeker", 70))
        assertTrue("Hexhunter bow" in all("Soulgazer", 105))
        assertTrue("Bones" in all("Forgotten warrior", 30))
        fun boss(name: String, level: Int) = (0 until 3000).flatMap { names(DungeonDrops.boss(name, level, rnd)) }.groupingBy { it }.eachCount()
        assertEquals("Novite maul", boss("Rammernaut", 1).maxBy { it.value }.key, "mostly the tier of its level")
        // each sagittarian piece a boss of ours drops, even from its weakest (their pages: each "only obtainable" from it)
        for ((b, piece) in listOf("Stomp" to "coif", "Icy Bones" to "vambraces", "Hobgoblin Geomancer" to "boots", "Sagittare" to "longbow",
                "Necrolord" to "chaps", "Hope devourer" to "body", "Skeletal archer" to "shortbow"))
            assertTrue("Sagittarian $piece" in boss(b, 1), b)
        assertTrue("Sagittarian arrows" in boss("Sagittare", 1), "and the arrows")
    }

    /** How many of each item a kill leaves on average, read back from the listed rates: "always", "1/24", "1/32 (2 rolls), 1/36". */
    private fun expected(line: DungeonDrops.Line): Double = line.rate.split(", ").sumOf { part ->
        val (n, d, times) = Regex("""(\d+)/(\d+)(?: \((\d+) rolls\))?""").matchEntire(part)?.destructured ?: return@sumOf 1.0
        n.toDouble() / d.toInt() * (times.toIntOrNull() ?: 1)
    }

    @Test fun the_listed_chances_and_amounts_are_the_rolled_ones() {
        val rnd = Random(11)
        val kills = 20_000
        fun check(name: String, level: Int, rolls: List<DungeonDrops.Roll>, kill: () -> List<Pair<Int, Int>>) {
            val lines = DungeonDrops.lines(rolls).associateBy { it.id }
            val fell = (0 until kills).flatMap { kill() }.groupBy({ it.first }, { it.second })
            assertEquals(emptySet<Int>(), fell.keys - lines.keys, "$name $level drops only what is listed")
            for ((id, line) in lines) {
                val want = expected(line) * kills; val got = fell[id].orEmpty()
                assertEquals(want, got.size.toDouble(), 5.5 * Math.sqrt(want) + 1, "$name $level: ${ItemDefinition.forId(id).name} at ${line.rate}")
                if (want > 200 && line.amount.matches(Regex("""\d+-\d+""")))
                    assertTrue(got.minOrNull()!! >= line.amount.substringBefore('-').toInt() && got.maxOrNull()!! <= line.amount.substringAfter('-').toInt(), "$name $level: $line")
                else if (line.amount == "1") assertTrue(got.all { it == 1 }, "$name $level: $line")
            }
        }
        for (name in listOf("Forgotten warrior", "Forgotten ranger", "Forgotten mage", "Icefiend", "Animated pickaxe", "Soulgazer", "Crawling hand", "Mysterious shade", "Iron dragon"))
            for (level in listOf(12, 90, 140)) check(name, level, DungeonDrops.rolls(name, level)) { DungeonDrops.roll(name, level, rnd) }
        for (name in listOf("Rammernaut", "Sagittare", "Unholy cursebearer"))
            for (level in listOf(12, 150)) check(name, level, DungeonDrops.bossRolls(name, level)) { DungeonDrops.boss(name, level, rnd) }
    }

    @Test fun a_monster_is_listed_with_the_drops_of_its_level() {
        val tables = DungeonDrops.tables()
        fun line(name: String, level: Int, item: String) = tables.single { Monsters.pick(name, level) in it.ids }.drops.filter { ItemDefinition.forId(it.id).name == item }.map { it.amount to it.rate }
        assertEquals(listOf("1" to "always"), line("Icefiend", 12, "Ashes"))
        assertEquals(listOf("1" to "1/10"), line("Icefiend", 12, "Frostbite dagger"), "one time in five, one of the two")
        assertEquals(listOf("10-100" to "1/12"), line("Icefiend", 12, "Coins"))
        assertEquals(listOf("10-900" to "1/12"), line("Icefiend", 128, "Coins"))
        assertEquals(listOf("1" to "1/32 (2 rolls), 1/36"), line("Forgotten warrior", 5, "Novite dagger"), "its own and the shared one")
        assertEquals(listOf("1" to "1/110"), line("Rammernaut", 88, "Primal maul"))
        assertEquals(listOf("1" to "10/11"), line("Rammernaut", 88, "Zephyrium maul"))
        assertEquals(listOf("1" to "1/12 (2 rolls)"), line("Forgotten mage", 113, "Ectoshoes"), "the eighth cloth, one word")
        assertEquals(emptyList<DungeonDrops.Line>(), tables.single { it.name == "Famished mage-eye" }.drops, "an eye leaves nothing")
        assertEquals(tables.flatMap { it.ids }.size, tables.flatMap { it.ids }.toSet().size, "each in one table")
        assertTrue(tables.flatMap { it.ids }.none { DgFamiliars.of(it) != null }, "a summoned familiar is nobody's kill")
        val met = Monsters.EVERY_FLOOR + Monsters.THEMED.values.flatten() + Monsters.SLAYER.map { it.name } + Monsters.BOSS_NAMES.values
        assertEquals(emptySet<String>(), met.toSet() - tables.map { it.name }, "every monster, Slayer creature and boss")
    }

    @Test fun a_killed_floor_monster_leaves_its_bones() {
        val p = TestUtils.getMockPlayer("dg-drops")
        var dungeon: Dungeon? = null
        try {
            p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
            val d = Dungeon(DungeonSettings(18, 1, DungeonSize.SMALL, 1), listOf(p), 4).also { it.start() }
            dungeon = d
            val start = d.layout.start
            val m = DungeonMonster(Monsters.pick("Brute", 30)!!, d.map.tile(start, 7, 7), d, start).also { it.init() }
            val at = m.location
            m.finalizeDeath(p)
            assertNotNull(GroundItemManager.get(DungeonDrops.id("Bones"), at, null), "a brute's bones")
        } finally { dungeon?.leave(p, false); p.close() }
    }

    private fun walks(from: Location, to: Location) = Pathfinder.find(from, to).let { it.isSuccessful && !it.isMoveNear }

    /** A hide lay where nobody could step. A kill's drops fall where the killer can walk, and a mastyx stands on free tiles. */
    @Test fun a_kill_nobody_can_walk_to_drops_at_the_killers_feet() {
        val p = TestUtils.getMockPlayer("dg-reach")
        var dungeon: Dungeon? = null
        try {
            var found = false
            for (seed in 1L..3L) {
                val d = Dungeon(DungeonSettings(1, 6, DungeonSize.MEDIUM, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                for (room in d.layout.rooms) {
                    d.open(room)
                    if (d.layout.role[room] != RoomRole.NORMAL) continue
                    for (m in RegionManager.getLocalNPCs(d.map.tile(room, 8, 8), 9).filterIsInstance<Mastyx>())
                        for (dx in 0 until m.size()) for (dy in 0 until m.size())
                            assertEquals(0, RegionManager.getClippingFlag(m.location.transform(dx, dy, 0)), "seed $seed room $room: a ${m.name} astride ${m.location.transform(dx, dy, 0)}")
                    if (found) continue
                    // a tile of the room with nothing on it that the room's floor does not lead to, and one that it does
                    val tiles = (1..14).flatMap { x -> (1..14).map { y -> d.map.tile(room, x, y) } }.filter { RegionManager.getClippingFlag(it) == 0 }
                    val stand = d.map.tile(room, 8, 1).takeIf { RegionManager.getClippingFlag(it) == 0 } ?: continue
                    val apart = tiles.firstOrNull { !walks(stand, it) && it.withinDistance(stand, 16) } ?: continue
                    found = true
                    p.location = stand
                    Mastyx(Dg.npc(Hunting.MASTYX), apart).also { it.init() }.finalizeDeath(p)
                    DungeonMonster(Monsters.pick("Brute", 30)!!, apart, d, room).also { it.init() }.finalizeDeath(p)
                    for (id in listOf(Dg.obj(Hunting.HIDE), Dg.obj(Hunting.BIG_BONES), DungeonDrops.id("Bones"))) {
                        assertNull(GroundItemManager.get(id, apart, p), "nothing lies out of reach at $apart")
                        assertNotNull(GroundItemManager.get(id, stand, p), "it lies at the killer's feet")
                    }
                }
                d.leave(p, false); dungeon = null
            }
            assertTrue(found, "no room had a free tile apart from its floor: the test reaches none")
        } finally { dungeon?.leave(p, false); p.close() }
    }

    @Test fun a_floor_s_key_lies_for_the_whole_party() {
        val p = TestUtils.getMockPlayer("dg-key-seen")
        var dungeon: Dungeon? = null
        try {
            p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
            val d = Dungeon(DungeonSettings(1, 1, DungeonSize.SMALL, 1), listOf(p), 4).also { it.start() }
            dungeon = d
            val k = d.layout.doors.values.filterIsInstance<Door.Key>().first()
            d.open(k.keyRoom)
            val key = GroundItemManager.get(k.obj, d.keyTile(k.keyRoom), null)
            assertNotNull(key, "the key isn't public (an untradeable obj with no dropper is seen by nobody)")
            assertFalse(key!!.isPrivate)
            assertFalse(Bosses.blocked(key.location), "the key lies in a wall")
            p.location = key.location
            core.game.global.action.PickupHandler.take(p, key)
            assertTrue(p.inventory.contains(k.obj, 1), "a party member takes it (\"You can't take that item!\")")
        } finally { dungeon?.leave(p, false); p.close() }
    }

    /** A room's key lies where the door the party came in by leads, in every room of seeded floors (a puzzle's frame, a pit's far side). */
    @Test fun a_rooms_key_lies_where_its_door_leads() {
        val p = TestUtils.getMockPlayer("dg-key-reach")
        val wrong = ArrayList<String>()
        var rooms = 0
        try {
            for (floor in listOf(1, 12, 18, 36, 48)) for (seed in 1L..4L) {
                val d = Dungeon(DungeonSettings(floor, 6, DungeonSize.MEDIUM, 1), listOf(p), seed)
                for (room in d.layout.rooms) {
                    if (d.layout.role[room] == RoomRole.BOSS) continue
                    d.open(room)
                    val from = Side.values().firstOrNull { d.layout.neighbour(room, it) == d.layout.parent[room] }?.let { d.front(room, it) } ?: d.home
                    val path = Pathfinder.find(from, d.keyTile(room))
                    rooms++
                    if (!path.isSuccessful || path.isMoveNear) d.plan.getValue(room).template.let { t -> wrong += "floor $floor seed $seed room $room (${t.kind} ${t.x},${t.y})" }
                }
                d.guards.values.flatten().forEach { it.clear() }; d.bossMonster?.clear()
            }
        } finally { p.close() }
        assertTrue(rooms > 200, "$rooms rooms")
        assertEquals(emptyList<String>(), wrong.take(30), "${wrong.size} keys out of reach")
    }

    @Test fun a_floor_s_bones_can_be_buried() {
        for (name in listOf("Bones", "Bat bones", "Big bones", "Dragon bones"))
            assertNotNull(content.skill.prayer.Bones.forId(DungeonDrops.id(name)), "$name can't be buried")
    }
}
