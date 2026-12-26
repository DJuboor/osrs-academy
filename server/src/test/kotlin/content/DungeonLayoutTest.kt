package content

import content.minigame.dungeoneering.Door
import content.minigame.dungeoneering.DungeonGenerator
import content.minigame.dungeoneering.DungeonLayout
import content.minigame.dungeoneering.LayoutRules
import content.minigame.dungeoneering.RoomRole
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Dungeoneering's floor plans: a tree of the asked size, the boss at its deepest leaf, and always solvable. */
class DungeonLayoutTest {
    private val sizes = listOf(
        LayoutRules(4, 4, 12, keyDoors = 3, guardianDoors = 2, skillDoors = 2, puzzles = 1, skills = listOf(8, 14), skillLevel = { _, r -> 1 + r.nextInt(40) }),
        LayoutRules(4, 8, 24, keyDoors = 6, guardianDoors = 4, skillDoors = 4, puzzles = 2, skills = listOf(8, 14), skillLevel = { _, r -> 1 + r.nextInt(40) }),
        LayoutRules(8, 8, 48, keyDoors = 10, guardianDoors = 6, skillDoors = 6, puzzles = 3, skills = listOf(8, 14), skillLevel = { _, r -> 1 + r.nextInt(40) }),
    )

    private fun each(test: (LayoutRules, DungeonLayout) -> Unit) {
        for (r in sizes) for (seed in 0L until 300L) test(r, DungeonGenerator.generate(r, seed))
    }

    @Test fun aTreeOfTheAskedSize() = each { r, d ->
        assertEquals(r.rooms, d.rooms.size)
        assertEquals(1, d.rooms.count { d.parent[it] < 0 })
        val start = d.sides(d.start)
        assertTrue(start.size >= 3 || (start.size == 2 && start.first().opposite !in start), "the start opens at a corner or more: $start")
        for (room in d.rooms) if (room != d.start) {
            val p = d.parent[room]
            assertTrue(p in d.rooms)
            assertEquals(1, kotlin.math.abs(d.x(room) - d.x(p)) + kotlin.math.abs(d.y(room) - d.y(p)), "linked rooms are neighbours")
        }
    }

    @Test fun theBossAtTheDeepestLeafBehindTheBossDoor() = each { _, d ->
        val depth = d.rooms.filter { it != d.start && d.rooms.none { c -> d.parent[c] == it } }.maxOf { d.pathTo(it).size }
        assertEquals(depth, d.criticalPath.size)
        assertEquals(RoomRole.BOSS, d.role[d.boss])
        assertEquals(Door.Boss, d.doors[d.boss])
        assertEquals(1, d.sides(d.boss).size)
    }

    @Test fun keysAreUniqueAndEveryRoomIsReachableWithoutSkills() = each { r, d ->
        val keys = d.doors.values.filterIsInstance<Door.Key>()
        assertEquals(r.keyDoors, keys.size)
        assertEquals(keys.size, keys.map { it.colour to it.shape }.toSet().size)
        // a party with no skill levels: it opens guardian doors, key doors whose key it holds, never skill doors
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
        assertTrue(d.boss in reached, "the boss is reached")
        assertEquals(keys.toSet(), held, "every key is found")
        val skillOnly = d.rooms.filter { it !in reached }
        assertTrue(skillOnly.all { room -> d.doorsTo(room).any { it is Door.Skill } }, "only skill doors keep rooms out")
    }

    @Test fun puzzlesOnTheCriticalPathFirst() = each { r, d ->
        val puzzles = d.rooms.filter { d.role[it] == RoomRole.PUZZLE }
        assertEquals(r.puzzles, puzzles.size)
        assertTrue(puzzles.none { it == d.start || it == d.boss })
        if (d.criticalPath.size - 2 >= r.puzzles) assertTrue(puzzles.all { it in d.criticalPath })
    }

    @Test fun guardianDoorsLeadOnlyOutOfMonsterRooms() = each { _, d ->
        // only a normal room spawns guardians (Dungeon.populate); a guardian door out of the start or a puzzle room guards nothing
        for (room in d.rooms) if (d.doors[room] == Door.Guardian) assertEquals(RoomRole.NORMAL, d.role[d.parent[room]], "the room before guardian door $room")
    }

    /** "One or two keys" a room (the wiki's Rooms page, 2010-04-26), the start room too, and about as many there as in any other. */
    @Test fun twoKeysARoomAtMostAndTheStartNoFullerThanTheRest() {
        for (r in sizes) {
            var atStart = 0; var pairs = 0; var pairsAtStart = 0; val floors = 1000
            for (seed in 0L until floors) {
                val d = DungeonGenerator.generate(r, seed)
                val held = d.doors.values.filterIsInstance<Door.Key>().groupingBy { it.keyRoom }.eachCount()
                assertTrue(held.values.all { it <= 2 }, "seed $seed: $held")
                assertTrue(d.boss !in held, "seed $seed: a key in the boss room")
                atStart += held[d.start] ?: 0; pairs += held.values.count { it == 2 }; if (held[d.start] == 2) pairsAtStart++
            }
            val even = r.keyDoors.toDouble() / (r.rooms - 1)
            assertTrue(atStart.toDouble() / floors in even * 0.6..even * 1.5, "keys in the start room: ${atStart.toDouble() / floors} a floor, evenly $even")
            assertTrue(pairs > 0 && pairsAtStart > 0, "no two keys in one room, or none in the start room")
        }
    }

    @Test fun aPuzzleRoomsDoorsOnTakeNoOtherLock() = each { _, d ->
        for (room in d.rooms) if (d.parent[room] >= 0 && d.role[d.parent[room]] == RoomRole.PUZZLE)
            assertTrue(d.doors[room] == Door.Open || d.doors[room] == Door.Boss, "${d.doors[room]} out of puzzle room ${d.parent[room]}")
    }

    @Test fun theSameSeedTheSameFloor() {
        val a = DungeonGenerator.generate(sizes[1], 42); val b = DungeonGenerator.generate(sizes[1], 42)
        assertEquals(a.rooms, b.rooms); assertEquals(a.doors, b.doors); assertEquals(a.boss, b.boss)
    }
}
