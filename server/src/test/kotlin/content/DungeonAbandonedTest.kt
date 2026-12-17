package content

import TestUtils
import content.minigame.dungeoneering.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * Abandoned (floors 12-17 and 30-35): its floors plan from its own templates and reach its bosses, a floor opens whole
 * in its own look, every puzzle starts in its rooms, and the seeker sentinel, its puzzle in the icy pads' place.
 */
class DungeonAbandonedTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

    private fun templates(c: Int) = Rooms.all.filter { it.kind != RoomKind.PUZZLE || Puzzle.of(it) != null }.filter { it.kind != RoomKind.START || it.x == Floors.startColumn(c) }

    @Test fun abandoned_floors_plan_from_abandoned_rooms_and_reach_their_boss() {
        for (floor in listOf(12, 17, 30, 35)) for (size in DungeonSize.values()) for (c in 1..6) for (seed in 0L until 20L) {
            val at = "floor $floor $size complexity $c seed $seed"
            val d = DungeonGenerator.generate(Floors.rules(DungeonSettings(floor, c, size, size.minParty)) { 60 }, seed)
            assertEquals(d.boss, d.criticalPath.last(), at)
            val boss = Dungeon.pickBoss(floor, seed) ?: fail("$at: no boss")
            assertTrue(boss.theme == Theme.ABANDONED && boss.guards(floor), "$at: $boss")
            val plan = DungeonPlan.plan(d, Floors.theme(floor), templates(c), kotlin.random.Random(seed), Bosses.ROOMS[boss])
            assertEquals(d.rooms.toSet(), plan.keys, at)
            assertTrue(plan.values.all { it.template.theme == Theme.ABANDONED }, at)
            val room = plan.getValue(d.boss).template
            assertEquals(Bosses.ROOMS.getValue(boss), room.x to room.y, at)
        }
        // every Abandoned boss guards some floor and has a fight
        assertEquals(Boss.values().filter { it.theme == Theme.ABANDONED }.toSet(), (12..35).flatMap { Floors.bosses(it) }.filter { it.theme == Theme.ABANDONED }.toSet())
    }

    @Test fun an_abandoned_floor_opens_whole_in_its_own_look_with_its_boss() {
        for ((floor, seed) in listOf(12 to 1L, 33 to 2L)) {
            val p = TestUtils.getMockPlayer("dg-ab-floor-$floor")
            var dungeon: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                val d = Dungeon(DungeonSettings(floor, 6, DungeonSize.MEDIUM, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                assertEquals(Theme.ABANDONED, d.theme)
                for (room in d.layout.rooms.sortedBy { d.layout.pathTo(it).size }) d.open(room)
                assertEquals(d.layout.rooms.toSet(), d.map.opened.toSet(), "floor $floor")
                val boss = d.bossMonster ?: fail("floor $floor: no boss")
                assertEquals(Monsters.BOSS_NAMES.getValue(d.boss!!), boss.name)
                // the doors between rooms are Abandoned's
                val doors = d.layout.rooms.filter { it != d.layout.start }.mapNotNull { room ->
                    val side = Side.values().first { d.layout.neighbour(room, it) == d.layout.parent[room] }
                    d.doorAt(room, side).let { core.game.world.map.RegionManager.getObject(it.x, it.y, it.z, type = 10) }
                }
                assertTrue(doors.isNotEmpty())
                assertTrue(doors.all { Dg.themeOf(it.id) == Theme.ABANDONED.ordinal }, "floor $floor: ${doors.filter { Dg.themeOf(it.id) != 1 }.map { it.id }}")
                TestUtils.advanceTicks(2, false)
            } finally { dungeon?.leave(p, false); p.close() }
        }
    }

    @Test fun every_puzzle_starts_in_abandoned_s_rooms_with_its_locs_in_place() {
        val want = Puzzle.values().filter { it.theme == null || it.theme == Theme.ABANDONED }.toMutableSet()
        val missing = HashMap<Puzzle, String>()
        for (seed in 1L..60L) {
            if (want.isEmpty()) break
            val p = TestUtils.getMockPlayer("dg-ab-pz-$seed")
            var dungeon: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                for (s in 0 until 7) p.skills.setStaticLevel(s, 99); p.skills.updateCombatLevel() // the ramokee familiars keep to a strong party's floors
                val d = Dungeon(DungeonSettings(12, 6, DungeonSize.LARGE, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                for (room in d.layout.rooms.sortedBy { d.layout.pathTo(it).size }) {
                    val pz = Puzzle.of(d.plan.getValue(room).template)
                    if (pz == null || pz !in want) continue
                    d.open(room)
                    val r = d.puzzles[room] ?: continue
                    if (pz.locs.isNotEmpty() && r.locs(*pz.locs.toIntArray()).isEmpty()) missing[pz] = "seed $seed: none of ${pz.locs} in Abandoned's look"
                    else { want -= pz; missing -= pz }
                }
            } finally { dungeon?.leave(p, false); p.close() }
        }
        assertTrue(missing.isEmpty(), missing.toString())
        assertTrue(want.isEmpty(), "never met on floor 12: $want")
    }

    /** A floor-12 seeker sentinel room with the player in its way in. */
    private fun withSeeker(body: (Player, Dungeon, Int, SeekerSentinel) -> Unit) {
        for (seed in 1L..300L) {
            val p = TestUtils.getMockPlayer("dg-ab-seek-$seed")
            var dungeon: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                val d = Dungeon(DungeonSettings(12, 6, DungeonSize.LARGE, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                val room = d.layout.rooms.firstOrNull { Puzzle.of(d.plan.getValue(it).template) == Puzzle.SEEKER_SENTINEL } ?: continue
                p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 990
                d.open(room)
                p.location = d.map.tile(room, 7, 1); TestUtils.advanceTicks(1, false)
                val s = d.puzzles.getValue(room) as SeekerSentinel
                assertEquals(4, s.spawns.size)
                assertTrue(s.spawns.all { it.npc.name == "Seeker spawn" } && s.sentinel.name == "Seeker sentinel")
                body(p, d, room, s)
                return
            } finally { dungeon?.leave(p, false); p.close() }
        }
        fail<Unit>("no seed in 300 put a seeker sentinel room on floor 12")
    }

    @Test fun a_seeker_spawn_that_spots_you_hurts_you_and_puts_you_behind_a_stone_wall() = withSeeker { p, _, room, s ->
        val sp = s.spawns[0]
        val at = s.local(sp.npc.location)!!
        // two tiles in front of it, out of the alcoves
        p.location = s.tile(at.first + 2 * sp.facing.first, at.second + 2 * sp.facing.second)
        assertFalse(s.hidden(p))
        assertSame(sp, s.seenBy(p))
        val lp = p.skills.lifepoints
        s.spotted(p, sp)
        assertTrue(p.skills.lifepoints < lp)
        TestUtils.advanceTicks(2, false)
        assertTrue(s.hidden(p), "put in an alcove behind a stone wall: ${s.local(p.location)}")
    }

    @Test fun subduing_a_spawn_behind_its_back_and_reaching_the_far_door_solves_the_room() = withSeeker { p, d, room, s ->
        val sp = s.spawns[0]
        val at = s.local(sp.npc.location)!!
        p.location = s.tile(at.first - sp.facing.first, at.second - sp.facing.second)
        // the sentinel looks away from the player as well
        val c = s.local(s.sentinel.location)!!
        val pt = s.local(p.location)!!
        val away = listOf(0 to 1, 1 to 0, 0 to -1, -1 to 0).first { (fx, fy) -> (pt.first - c.first) * fx + (pt.second - c.second) * fy < 0 }
        s.face(sp, sp.facing, away)
        s.subdue(p, sp.npc)
        assertTrue(sp.subdued, "subdued from behind")
        assertEquals(Dg.npc(SeekerSentinel.SPAWN + 1), sp.npc.id)
        // facing the player, a subdue fails and spots them
        val sp2 = s.spawns[1]
        val at2 = s.local(sp2.npc.location)!!
        s.face(sp2, Integer.signum(pt.first - at2.first) to 0, away)
        if (s.local(p.location)!!.first != at2.first) {
            s.subdue(p, sp2.npc)
            assertFalse(sp2.subdued)
        }
        val far = d.plan.getValue(room).template.doors.first { it != Side.SOUTH }
        val (x, y) = SeekerSentinel.ALCOVES.getValue(far).first()
        p.location = s.tile(x, y)
        TestUtils.advanceTicks(2, false)
        assertTrue(s.solved, "at the far door")
    }
}
