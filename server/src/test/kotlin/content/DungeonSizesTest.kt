package content

import TestUtils
import content.minigame.dungeoneering.*
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * Floors of every size at every complexity (the 2010 wiki: 4 x 4 up to 16 rooms, 4 x 8 up to 32, 8 x 8 up to 64, large
 * for three or more): made to Floors.rules, each a connected floor whose boss and keys can be reached, every room with a
 * template that fits, and a floor of each size built and opened whole.
 */
class DungeonSizesTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

    @Test fun every_size_and_complexity_makes_a_floor_whose_boss_can_be_reached() {
        for (size in DungeonSize.values()) for (c in 1..6) for (seed in 0L until 100L) {
            val s = DungeonSettings(1, c, size, size.minParty)
            val rules = Floors.rules(s) { 60 }
            val d = DungeonGenerator.generate(rules, seed)
            val at = "$size complexity $c seed $seed"
            assertEquals(rules.rooms, d.rooms.size, at)
            assertTrue(d.rooms.size <= size.width * size.height, at)
            // every room hangs off the start, the boss at the end of the critical path
            for (room in d.rooms) assertEquals(d.start, d.pathTo(room).first(), "$at: room $room")
            assertEquals(d.boss, d.criticalPath.last(), at)
            assertEquals(RoomRole.BOSS, d.role[d.boss], at)
            // a party with no skills: guardian doors and keys it holds; it reaches the boss and every key
            val keys = d.doors.values.filterIsInstance<Door.Key>()
            assertEquals(rules.keyDoors, keys.size, at)
            val reached = HashSet<Int>().apply { add(d.start) }
            val held = HashSet<Door.Key>()
            var grew = true
            while (grew) {
                grew = false
                held += keys.filter { it.keyRoom in reached }
                for (room in d.rooms) if (room !in reached && d.parent[room] in reached) {
                    val door = d.doors.getValue(room)
                    if (door is Door.Skill || (door is Door.Key && door !in held)) continue
                    reached += room; grew = true
                }
            }
            assertTrue(d.boss in reached, "$at: the boss is out of reach")
            assertEquals(keys.toSet(), held, "$at: a key is out of reach")
            // a template for every room, as a floor plans it
            val boss = Dungeon.pickBoss(s.floor, seed)
            val templates = Rooms.all.filter { it.kind != RoomKind.PUZZLE || Puzzle.of(it) != null }.filter { it.kind != RoomKind.START || it.x == Floors.startColumn(c) }
            val plan = DungeonPlan.plan(d, Floors.theme(s.floor), templates, kotlin.random.Random(seed), boss?.let { Bosses.ROOMS[it] })
            assertEquals(d.rooms.toSet(), plan.keys, at)
        }
    }

    @Test fun the_wiki_s_room_counts_and_party_sizes() {
        // "Small - up to 16 rooms, Medium - up to 32 rooms, Large - up to 64 rooms"; "usually contains fewer rooms"
        for (size in DungeonSize.values()) for (c in 1..6) {
            val n = Floors.rules(DungeonSettings(1, c, size, size.minParty)) { 1 }.rooms
            assertTrue(n < size.width * size.height, "$size complexity $c: $n rooms")
        }
        // "When soloing, only small size and medium size dungeons are available. A party of 3 or more is needed for large size."
        assertEquals(listOf(DungeonSize.SMALL, DungeonSize.MEDIUM), Floors.sizes(1))
        assertEquals(DungeonSize.values().toList(), Floors.sizes(3))
    }

    @Test fun a_medium_and_a_large_floor_open_whole() {
        for (size in listOf(DungeonSize.MEDIUM, DungeonSize.LARGE)) for (seed in 1L..3L) {
            val p = TestUtils.getMockPlayer("dg-size-$size-$seed")
            var dungeon: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                val d = Dungeon(DungeonSettings(1, 6, size, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                // parents first, as a party opens them
                for (room in d.layout.rooms.sortedBy { d.layout.pathTo(it).size }) d.open(room)
                assertEquals(d.layout.rooms.toSet(), d.map.opened.toSet(), "$size seed $seed")
                assertNotNull(d.bossMonster, "$size seed $seed: no boss")
                TestUtils.advanceTicks(2, false)
            } finally { dungeon?.leave(p, false); p.close() }
        }
    }
}
