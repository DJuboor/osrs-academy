package content

import TestUtils
import content.minigame.dungeoneering.*
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * Warped (floors 48-60): its floors plan from its own templates and reach its bosses, a floor opens whole in its own
 * look with its boss, every puzzle starts in its rooms, its monsters in Warped's looks, its puzzle npcs, a reborn
 * mage's warriors, the portal maze, and its bosses' drops (the Hope devourer's Sagittarian body).
 */
class DungeonWarpedTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

    private fun templates(c: Int) = Rooms.all.filter { it.kind != RoomKind.PUZZLE || Puzzle.of(it) != null }.filter { it.kind != RoomKind.START || it.x == Floors.startColumn(c) }

    @Test fun warped_floors_plan_from_warped_rooms_and_reach_their_boss() {
        for (floor in listOf(48, 54, 60)) for (size in DungeonSize.values()) for (c in 1..6) for (seed in 0L until 20L) {
            val at = "floor $floor $size complexity $c seed $seed"
            val d = DungeonGenerator.generate(Floors.rules(DungeonSettings(floor, c, size, size.minParty)) { 60 }, seed)
            assertEquals(d.boss, d.criticalPath.last(), at)
            val boss = Dungeon.pickBoss(floor, seed) ?: fail("$at: no boss")
            assertTrue(boss.theme == Theme.WARPED && boss.guards(floor), "$at: $boss")
            val plan = DungeonPlan.plan(d, Floors.theme(floor), templates(c), kotlin.random.Random(seed), Bosses.ROOMS[boss])
            assertEquals(d.rooms.toSet(), plan.keys, at)
            assertTrue(plan.values.all { it.template.theme == Theme.WARPED }, at)
            val room = plan.getValue(d.boss).template
            assertEquals(Bosses.ROOMS.getValue(boss), room.x to room.y, at)
        }
        val warped = Boss.values().filter { it.theme == Theme.WARPED }.toSet()
        assertEquals(warped, (48..60).flatMap { Floors.bosses(it) }.filter { it.theme == Theme.WARPED }.toSet())
        assertTrue(warped.all { it in Bosses.SPAWN && it in Monsters.BOSS_NAMES && Monsters.pick(Monsters.BOSS_NAMES.getValue(it), 100) != null })
        assertEquals(Floors.DOOR_SKILLS.getValue(Theme.ABANDONED), Floors.DOOR_SKILLS.getValue(Theme.WARPED))
    }

    @Test fun a_warped_floor_opens_whole_in_its_own_look_with_its_boss() {
        for ((floor, seed) in listOf(48 to 1L, 60 to 2L)) {
            val p = TestUtils.getMockPlayer("dg-wp-floor-$floor")
            var dungeon: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                val d = Dungeon(DungeonSettings(floor, 6, DungeonSize.MEDIUM, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                assertEquals(Theme.WARPED, d.theme)
                for (room in d.layout.rooms.sortedBy { d.layout.pathTo(it).size }) d.open(room)
                assertEquals(d.layout.rooms.toSet(), d.map.opened.toSet(), "floor $floor")
                val boss = d.bossMonster ?: fail("floor $floor: no boss")
                assertEquals(Monsters.BOSS_NAMES.getValue(d.boss!!), boss.name.trim())
                val doors = d.layout.rooms.filter { it != d.layout.start }.mapNotNull { room ->
                    val side = Side.values().first { d.layout.neighbour(room, it) == d.layout.parent[room] }
                    d.doorAt(room, side).let { core.game.world.map.RegionManager.getObject(it.x, it.y, it.z, type = 10) }
                }
                assertTrue(doors.isNotEmpty())
                assertTrue(doors.all { Dg.themeOf(it.id) == Theme.WARPED.ordinal }, "floor $floor: ${doors.filter { Dg.themeOf(it.id) != 4 }.map { it.id }}")
                TestUtils.advanceTicks(2, false)
            } finally { dungeon?.leave(p, false); p.close() }
        }
    }

    @Test fun every_puzzle_starts_in_warped_s_rooms_with_its_locs_in_place() {
        val want = Puzzle.values().filter { it.theme == null || it.theme == Theme.WARPED }.toMutableSet()
        val missing = HashMap<Puzzle, String>()
        for (seed in 1L..80L) {
            if (want.isEmpty()) break
            val p = TestUtils.getMockPlayer("dg-wp-pz-$seed")
            var dungeon: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                for (s in 0 until 7) p.skills.setStaticLevel(s, 99); p.skills.updateCombatLevel() // the ramokee familiars keep to a strong party's floors
                val d = Dungeon(DungeonSettings(48, 6, DungeonSize.LARGE, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                for (room in d.layout.rooms.sortedBy { d.layout.pathTo(it).size }) {
                    val pz = Puzzle.of(d.plan.getValue(room).template)
                    if (pz == null || pz !in want) continue
                    d.open(room)
                    val r = d.puzzles[room] ?: continue
                    if (pz.locs.isNotEmpty() && r.locs(*pz.locs.toIntArray()).isEmpty()) missing[pz] = "seed $seed: none of ${pz.locs} in Warped's look"
                    else { want -= pz; missing -= pz }
                }
            } finally { dungeon?.leave(p, false); p.close() }
        }
        assertTrue(missing.isEmpty(), missing.toString())
        assertTrue(want.isEmpty(), "never met on floor 48: $want")
    }

    @Test fun warped_s_monsters_and_puzzle_npcs() {
        val rnd = kotlin.random.Random(3)
        val ids = (0 until 600).flatMap { Monsters.room(Theme.WARPED, 120, true, rnd) }
        val met = ids.map { core.cache.def.impl.NPCDefinition.forId(it).name }.toSet()
        assertTrue(Monsters.THEMED.getValue(Theme.WARPED).all { it in met }, "every Warped monster met: ${Monsters.THEMED.getValue(Theme.WARPED) - met}")
        // Warped's guard dogs, brutes and giant rats are its own looks, 634's
        val own = ids.filter { core.cache.def.impl.NPCDefinition.forId(it).name in setOf("Guard dog", "Brute", "Giant rat") }
        assertTrue(own.isNotEmpty() && own.all { Dg.id634(it) != null }, "Warped's own looks: ${own.distinct()}")
        assertEquals(Dg.npc634(12971), Dg.npc(Monolith.ASLEEP, Theme.WARPED), "634's own monolith")
        assertEquals(Dg.npc634(12952), Dg.npc(SlidingStatues.STILL[0], Theme.WARPED), "634's own sliding statues")
        assertEquals(Dg.npc(FollowTheLeader.STATUE, Theme.OCCULT), Dg.npc(FollowTheLeader.STATUE, Theme.WARPED), "Occult's")
        assertEquals(Dg.npc(StoneWeapons.UNARMED[0]), Dg.npc(StoneWeapons.UNARMED[0], Theme.WARPED), "Frozen's")
        assertEquals(12963, SlidingTiles.blocks(Theme.WARPED)[0])
    }

    @Test fun a_reborn_mage_raises_reborn_warriors_as_it_fights() {
        val p = TestUtils.getMockPlayer("dg-wp-reborn")
        var dungeon: Dungeon? = null
        try {
            p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
            val d = Dungeon(DungeonSettings(48, 6, DungeonSize.SMALL, 1), listOf(p), 1L).also { it.start() }
            dungeon = d
            val at = d.map.tile(d.layout.start, 7, 7)
            p.location = at.transform(0, 3, 0)
            val mage = DungeonMonster(Monsters.pick("Reborn mage", 100)!!, at, d, d.layout.start).also { it.init() }
            mage.attack(p)
            TestUtils.advanceTicks(150, false)
            val warriors = core.game.world.repository.Repository.npcs.filter { it.isActive && it.name == "Reborn warrior" && it.location.withinDistance(at, 8) }
            assertTrue(warriors.isNotEmpty(), "no reborn warrior raised in 150 ticks")
            assertTrue(warriors.size <= 2, "two at a time: ${warriors.size}")
            mage.clear(); warriors.forEach { it.clear() }
        } finally { dungeon?.leave(p, false); p.close() }
    }

    @Test fun the_portal_maze_hurts_till_the_centre_where_a_pad_held_unlocks_the_doors() {
        for (seed in 1L..300L) {
            val p = TestUtils.getMockPlayer("dg-wp-maze-$seed")
            var dungeon: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                p.skills.setStaticLevel(core.game.node.entity.skill.Skills.HITPOINTS, 99); p.skills.lifepoints = 990
                val d = Dungeon(DungeonSettings(48, 6, DungeonSize.LARGE, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                val room = d.layout.rooms.firstOrNull { Puzzle.of(d.plan.getValue(it).template) == Puzzle.PORTAL_MAZE } ?: continue
                d.open(room)
                val m = d.puzzles.getValue(room) as PortalMaze
                assertEquals(23, m.portals.size, "11 outside, 12 between rooms")
                assertEquals(listOf(7 to 7), m.pads, "one pad for a dungeon set for one")
                assertEquals(1, m.locs(PortalMaze.PAD).size, "the other pads taken up")
                assertEquals(1, m.portals.count { it.to == PortalMaze.CENTRE }, "one way to the centre")
                assertTrue((m.hops(-1) ?: 0) >= 3, "three portals in at least")
                // the wiki (Dungeoneering puzzles, Portal maze): the damage is "inside the maze", its eight rooms; the
                // way in, where the gatestone is left "in front of the three starting portals", is outside them
                p.properties.teleportLocation = m.middle(PortalMaze.ENTRY); TestUtils.advanceTicks(10, false)
                assertEquals(990, p.skills.lifepoints, "the way in does not hurt")
                p.properties.teleportLocation = m.middle(0); TestUtils.advanceTicks(10, false)
                assertTrue(p.skills.lifepoints < 990, "hurt in the maze")
                p.properties.teleportLocation = m.middle(PortalMaze.ENTRY); TestUtils.advanceTicks(1, false)
                // through the portals the shortest way to the centre
                repeat(8) {
                    val at = m.local(p.location)!!.let { m.cell(it.first, it.second) }
                    if (at == PortalMaze.CENTRE) return@repeat
                    val next = m.portals.filter { at in it.sides || (at == PortalMaze.ENTRY && -1 in it.sides) }.minBy { m.hops(it.to) ?: 99 }
                    m.use(p, m.locs(*PortalMaze.PORTALS.toIntArray()).first { m.local(it.location) == next.at }, "enter")
                    TestUtils.advanceTicks(1, false)
                }
                assertEquals(m.middle(PortalMaze.CENTRE), p.location, "reached the centre")
                p.skills.lifepoints = 990
                TestUtils.advanceTicks(3, false)
                assertFalse(m.solved, "not yet: the pad is held a few seconds")
                TestUtils.advanceTicks(3, false)
                assertTrue(m.solved, "the pad held unlocks the doors")
                assertEquals(990, p.skills.lifepoints, "the centre does not hurt")
                m.use(p, m.locs(PortalMaze.INNER).first(), "enter")
                TestUtils.advanceTicks(1, false)
                assertEquals(m.middle(PortalMaze.ENTRY), p.location, "solved, every portal leads out")
                return
            } finally { dungeon?.leave(p, false); p.close() }
        }
        fail<Unit>("no seed in 300 put a portal maze on floor 48")
    }

    @Test fun warped_bosses_drop_their_pieces_the_hope_devourer_the_sagittarian_body() {
        val rnd = kotlin.random.Random(7)
        fun rolls(name: String, level: Int) = (0 until 3000).map { DungeonDrops.boss(name, level, rnd).single().first }.groupingBy { it }.eachCount()
        assertTrue(DungeonDrops.id("Sagittarian body") in rolls("Hope devourer", 1), "the Hope devourer's sagittarian body, even from its weakest")
        assertEquals(DungeonDrops.id("Novite 2h sword"), rolls("Kal'Ger the Warmonger", 3).maxBy { it.value }.key, "mostly the tier of its level")
        for (b in Boss.values().filter { it.theme == Theme.WARPED }) assertTrue(Monsters.BOSS_NAMES.getValue(b) in DungeonDrops.BOSS, "$b")
    }

    /**
     * Our client draws a tile's ground decoration only where the tile has a floor (SceneGraph's draw of a tile with no
     * underlay or overlay skips it); 601's draws it anyway. Kal'Ger's lava is a decoration on floorless tiles (601's
     * 56038), so it drew black where the wiki's shot of his room shows it glowing.
     */
    @Test fun every_rooms_ground_decorations_stand_on_a_floor_the_client_draws() {
        val index = core.cache.Cache.getIndexes()[5]
        val bare = ArrayList<String>()
        for ((rx, ry) in Rooms.all.map { (it.x shr 6) to (it.y shr 6) }.distinct()) {
            val floor = Array(4) { Array(64) { BooleanArray(64) } }
            val m = java.nio.ByteBuffer.wrap(index.cacheFile.getContainerUnpackedData(index.getArchiveId("m${rx}_$ry")))
            for (z in 0 until 4) for (x in 0 until 64) for (y in 0 until 64) while (true) {
                val v = m.get().toInt() and 0xff
                if (v == 0) break
                if (v == 1) { m.get(); break }
                if (v <= 49) { if (m.get().toInt() != 0) floor[z][x][y] = true } else if (v > 81) floor[z][x][y] = true
            }
            val b = java.nio.ByteBuffer.wrap(index.getFileData(index.getArchiveId("l${rx}_$ry"), 0, core.game.system.config.XteaParser.getRegionXTEA((rx shl 8) or ry)))
            var id = -1
            while (true) {
                val d = core.cache.misc.buffer.ByteBufferUtils.getBigSmart(b)
                if (d == 0) break
                id += d; var at = 0
                while (true) {
                    val o = core.cache.misc.buffer.ByteBufferUtils.getSmart(b)
                    if (o == 0) break
                    at += o - 1
                    val type = (b.get().toInt() and 0xff) shr 2
                    val (z, x, y) = Triple(at shr 12, at shr 6 and 63, at and 63)
                    if (type == 22 && !floor[z][x][y]) bare += "loc $id at ${rx * 64 + x},${ry * 64 + y},$z"
                }
            }
        }
        assertEquals(emptyList<String>(), bare)
    }
}
