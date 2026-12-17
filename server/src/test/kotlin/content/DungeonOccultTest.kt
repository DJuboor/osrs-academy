package content

import TestUtils
import content.minigame.dungeoneering.*
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * Occult (floors 36-47): its floors plan from its own templates and reach its bosses, a floor opens whole in its own
 * look with its boss, every puzzle starts in its rooms, its monsters and puzzle npcs, and the coloured bookcases, its
 * puzzle in the icy pads' place.
 */
class DungeonOccultTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

    private fun templates(c: Int) = Rooms.all.filter { it.kind != RoomKind.PUZZLE || Puzzle.of(it) != null }.filter { it.kind != RoomKind.START || it.x == Floors.startColumn(c) }

    @Test fun occult_floors_plan_from_occult_rooms_and_reach_their_boss() {
        for (floor in listOf(36, 42, 47)) for (size in DungeonSize.values()) for (c in 1..6) for (seed in 0L until 20L) {
            val at = "floor $floor $size complexity $c seed $seed"
            val d = DungeonGenerator.generate(Floors.rules(DungeonSettings(floor, c, size, size.minParty)) { 60 }, seed)
            assertEquals(d.boss, d.criticalPath.last(), at)
            val boss = Dungeon.pickBoss(floor, seed) ?: fail("$at: no boss")
            assertTrue(boss.theme == Theme.OCCULT && boss.guards(floor), "$at: $boss")
            val plan = DungeonPlan.plan(d, Floors.theme(floor), templates(c), kotlin.random.Random(seed), Bosses.ROOMS[boss])
            assertEquals(d.rooms.toSet(), plan.keys, at)
            assertTrue(plan.values.all { it.template.theme == Theme.OCCULT }, at)
            val room = plan.getValue(d.boss).template
            assertEquals(Bosses.ROOMS.getValue(boss), room.x to room.y, at)
        }
        val occult = Boss.values().filter { it.theme == Theme.OCCULT }.toSet()
        assertEquals(occult, (36..47).flatMap { Floors.bosses(it) }.filter { it.theme == Theme.OCCULT }.toSet())
        assertTrue(occult.all { it in Bosses.SPAWN && it in Monsters.BOSS_NAMES && Monsters.pick(Monsters.BOSS_NAMES.getValue(it), 100) != null })
        assertEquals(Floors.DOOR_SKILLS.getValue(Theme.ABANDONED), Floors.DOOR_SKILLS.getValue(Theme.OCCULT))
    }

    @Test fun an_occult_floor_opens_whole_in_its_own_look_with_its_boss() {
        for ((floor, seed) in listOf(36 to 1L, 45 to 2L)) {
            val p = TestUtils.getMockPlayer("dg-oc-floor-$floor")
            var dungeon: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                val d = Dungeon(DungeonSettings(floor, 6, DungeonSize.MEDIUM, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                assertEquals(Theme.OCCULT, d.theme)
                for (room in d.layout.rooms.sortedBy { d.layout.pathTo(it).size }) d.open(room)
                assertEquals(d.layout.rooms.toSet(), d.map.opened.toSet(), "floor $floor")
                val boss = d.bossMonster ?: fail("floor $floor: no boss")
                assertEquals(Monsters.BOSS_NAMES.getValue(d.boss!!), boss.name.trim())
                val doors = d.layout.rooms.filter { it != d.layout.start }.mapNotNull { room ->
                    val side = Side.values().first { d.layout.neighbour(room, it) == d.layout.parent[room] }
                    d.doorAt(room, side).let { core.game.world.map.RegionManager.getObject(it.x, it.y, it.z, type = 10) }
                }
                assertTrue(doors.isNotEmpty())
                assertTrue(doors.all { Dg.themeOf(it.id) == Theme.OCCULT.ordinal }, "floor $floor: ${doors.filter { Dg.themeOf(it.id) != 3 }.map { it.id }}")
                TestUtils.advanceTicks(2, false)
            } finally { dungeon?.leave(p, false); p.close() }
        }
    }

    @Test fun every_puzzle_starts_in_occult_s_rooms_with_its_locs_in_place() {
        val want = Puzzle.values().filter { it.theme == null || it.theme == Theme.OCCULT }.toMutableSet()
        val missing = HashMap<Puzzle, String>()
        for (seed in 1L..80L) {
            if (want.isEmpty()) break
            val p = TestUtils.getMockPlayer("dg-oc-pz-$seed")
            var dungeon: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                for (s in 0 until 7) p.skills.setStaticLevel(s, 99); p.skills.updateCombatLevel() // the ramokee familiars keep to a strong party's floors
                val d = Dungeon(DungeonSettings(36, 6, DungeonSize.LARGE, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                for (room in d.layout.rooms.sortedBy { d.layout.pathTo(it).size }) {
                    val pz = Puzzle.of(d.plan.getValue(room).template)
                    if (pz == null || pz !in want) continue
                    d.open(room)
                    val r = d.puzzles[room] ?: continue
                    if (pz.locs.isNotEmpty() && r.locs(*pz.locs.toIntArray()).isEmpty()) missing[pz] = "seed $seed: none of ${pz.locs} in Occult's look"
                    else { want -= pz; missing -= pz }
                }
            } finally { dungeon?.leave(p, false); p.close() }
        }
        assertTrue(missing.isEmpty(), missing.toString())
        assertTrue(want.isEmpty(), "never met on floor 36: $want")
    }

    /** The start room's group gatestone portal is 634's 7528, which 601 has as Keldagrim's fermenting vat. */
    @Test fun the_occult_start_room_s_portal_is_the_group_gatestone_portal() {
        val def = core.cache.def.impl.SceneryDefinition.forId(Dg.loc(53124, Theme.OCCULT))
        assertEquals("Group gatestone portal", def.name)
        assertTrue(def.options.any { it?.equals("Enter", true) == true }, def.options.toList().toString())
    }

    @Test fun occult_s_monsters_and_puzzle_npcs() {
        val rnd = kotlin.random.Random(3)
        val met = (0 until 600).flatMap { Monsters.room(Theme.OCCULT, 120, true, rnd) }.map { core.cache.def.impl.NPCDefinition.forId(it).name }.toSet()
        assertTrue(Monsters.THEMED.getValue(Theme.OCCULT).all { it in met }, "every Occult monster met: ${Monsters.THEMED.getValue(Theme.OCCULT) - met}")
        assertEquals(Dg.npc634(12175), Dg.npc(Monolith.ASLEEP, Theme.OCCULT), "634's own monolith")
        assertEquals(Dg.npc(SlidingStatues.STILL[0], Theme.FURNISHED), Dg.npc(SlidingStatues.STILL[0], Theme.OCCULT), "Furnished's models")
        assertEquals(Dg.npc(StoneWeapons.UNARMED[0]), Dg.npc(StoneWeapons.UNARMED[0], Theme.OCCULT), "Frozen's")
        assertTrue(Dg.npc634(12176) in Dg.npcs(listOf(Monolith.AWAKE)))
    }

    /** A floor-36 coloured bookcases room, opened, with the player in its way in. */
    private fun withBookcases(body: (Player, Dungeon, ColouredBookcases) -> Unit) {
        for (seed in 1L..300L) {
            val p = TestUtils.getMockPlayer("dg-oc-books-$seed")
            var dungeon: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                val d = Dungeon(DungeonSettings(36, 6, DungeonSize.LARGE, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                val room = d.layout.rooms.firstOrNull { Puzzle.of(d.plan.getValue(it).template) == Puzzle.COLOURED_BOOKCASES } ?: continue
                d.open(room)
                p.location = d.map.tile(room, 7, 1); TestUtils.advanceTicks(1, false)
                body(p, d, d.puzzles.getValue(room) as ColouredBookcases)
                return
            } finally { dungeon?.leave(p, false); p.close() }
        }
        fail<Unit>("no seed in 300 put a coloured bookcases room on floor 36")
    }

    @Test fun coloured_bookcases_are_solved_by_turning_each_book_home() = withBookcases { p, _, b ->
        assertEquals(4, b.cases.size)
        assertEquals(setOf(0, 1, 2, 3), b.colour.toSet(), "a wall bookcase of each colour, one a row")
        assertTrue((0..3).none { b.home(it) }, "no book starts home")
        val wall = b.locs(*ColouredBookcases.WALLS.toIntArray()).first()
        assertTrue(ColouredBookcases.examine(wall.id)!!.contains(ColouredBookcases.COLOURS[ColouredBookcases.WALLS.indexOf(Dg.loc601(wall.id))]))
        // a player's way through: set the bookcases so the next book not home flies toward its own, a case at a time
        fun case(k: Int) = b.locs(*ColouredBookcases.ROTATING.toIntArray()).first { b.local(it.location) == b.cases[k] }
        fun face(k: Int, north: Boolean) { if (b.north[k] != north) b.use(p, case(k), "rotate") }
        var moves = 0
        while (!b.solved && moves++ < 200) {
            val c = (0..3).first { !b.home(it) }
            val from = b.book[c]; val to = b.colour.indexOf(c)
            // the pair from -> next step faces each other; every other case turned away (north for the top, south below)
            val next = if (to > from) from + 1 else from - 1
            val lo = minOf(from, next)
            for (k in 0..3) face(k, when (k) { lo -> true; lo + 1 -> false; else -> k < lo })
            b.fly()
        }
        assertTrue(b.solved, "solved in $moves flights: books ${b.book.toList()} colours ${b.colour.toList()}")
    }
}
