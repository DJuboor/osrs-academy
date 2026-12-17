package content

import TestUtils
import content.minigame.dungeoneering.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * Furnished (floors 18-29): its floors plan from its own templates and reach its bosses, a floor opens whole in its own
 * look with its puzzle npcs in Furnished's, every puzzle starts in its rooms, its Slayer creatures live there, and the
 * sleeping guards, its puzzle in the icy pads' place.
 */
class DungeonFurnishedTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners(); SleepingGuardListeners().defineListeners() } }

    private fun templates(c: Int) = Rooms.all.filter { it.kind != RoomKind.PUZZLE || Puzzle.of(it) != null }.filter { it.kind != RoomKind.START || it.x == Floors.startColumn(c) }

    @Test fun furnished_floors_plan_from_furnished_rooms_and_reach_their_boss() {
        for (floor in listOf(18, 23, 29)) for (size in DungeonSize.values()) for (c in 1..6) for (seed in 0L until 20L) {
            val at = "floor $floor $size complexity $c seed $seed"
            val d = DungeonGenerator.generate(Floors.rules(DungeonSettings(floor, c, size, size.minParty)) { 60 }, seed)
            assertEquals(d.boss, d.criticalPath.last(), at)
            val boss = Dungeon.pickBoss(floor, seed) ?: fail("$at: no boss")
            assertTrue(boss.theme == Theme.FURNISHED && boss.guards(floor), "$at: $boss")
            val plan = DungeonPlan.plan(d, Floors.theme(floor), templates(c), kotlin.random.Random(seed), Bosses.ROOMS[boss])
            assertEquals(d.rooms.toSet(), plan.keys, at)
            assertTrue(plan.values.all { it.template.theme == Theme.FURNISHED }, at)
            val room = plan.getValue(d.boss).template
            assertEquals(Bosses.ROOMS.getValue(boss), room.x to room.y, at)
        }
        // every Furnished boss guards some floor and has a fight
        val furnished = Boss.values().filter { it.theme == Theme.FURNISHED }.toSet()
        assertEquals(furnished, (18..29).flatMap { Floors.bosses(it) }.filter { it.theme == Theme.FURNISHED }.toSet())
        assertTrue(furnished.all { it in Bosses.SPAWN && it in Monsters.BOSS_NAMES })
        assertEquals(Floors.DOOR_SKILLS.getValue(Theme.ABANDONED), Floors.DOOR_SKILLS.getValue(Theme.FURNISHED))
    }

    @Test fun a_furnished_floor_opens_whole_in_its_own_look_with_its_boss() {
        for ((floor, seed) in listOf(18 to 1L, 27 to 2L)) {
            val p = TestUtils.getMockPlayer("dg-fu-floor-$floor")
            var dungeon: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                val d = Dungeon(DungeonSettings(floor, 6, DungeonSize.MEDIUM, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                assertEquals(Theme.FURNISHED, d.theme)
                for (room in d.layout.rooms.sortedBy { d.layout.pathTo(it).size }) d.open(room)
                assertEquals(d.layout.rooms.toSet(), d.map.opened.toSet(), "floor $floor")
                val boss = d.bossMonster ?: fail("floor $floor: no boss")
                assertEquals(Monsters.BOSS_NAMES.getValue(d.boss!!), boss.name)
                val doors = d.layout.rooms.filter { it != d.layout.start }.mapNotNull { room ->
                    val side = Side.values().first { d.layout.neighbour(room, it) == d.layout.parent[room] }
                    d.doorAt(room, side).let { core.game.world.map.RegionManager.getObject(it.x, it.y, it.z, type = 10) }
                }
                assertTrue(doors.isNotEmpty())
                assertTrue(doors.all { Dg.themeOf(it.id) == Theme.FURNISHED.ordinal }, "floor $floor: ${doors.filter { Dg.themeOf(it.id) != 2 }.map { it.id }}")
                TestUtils.advanceTicks(2, false)
            } finally { dungeon?.leave(p, false); p.close() }
        }
    }

    @Test fun every_puzzle_starts_in_furnished_s_rooms_with_its_locs_in_place() {
        val want = Puzzle.values().filter { it.theme == null || it.theme == Theme.FURNISHED }.toMutableSet()
        val missing = HashMap<Puzzle, String>()
        for (seed in 1L..60L) {
            if (want.isEmpty()) break
            val p = TestUtils.getMockPlayer("dg-fu-pz-$seed")
            var dungeon: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                for (s in 0 until 7) p.skills.setStaticLevel(s, 99); p.skills.updateCombatLevel() // the ramokee familiars keep to a strong party's floors
                val d = Dungeon(DungeonSettings(18, 6, DungeonSize.LARGE, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                for (room in d.layout.rooms.sortedBy { d.layout.pathTo(it).size }) {
                    val pz = Puzzle.of(d.plan.getValue(room).template)
                    if (pz == null || pz !in want) continue
                    d.open(room)
                    val r = d.puzzles[room] ?: continue
                    if (pz.locs.isNotEmpty() && r.locs(*pz.locs.toIntArray()).isEmpty()) missing[pz] = "seed $seed: none of ${pz.locs} in Furnished's look"
                    else { want -= pz; missing -= pz }
                }
            } finally { dungeon?.leave(p, false); p.close() }
        }
        assertTrue(missing.isEmpty(), missing.toString())
        assertTrue(want.isEmpty(), "never met on floor 18: $want")
    }

    @Test fun puzzle_npcs_take_the_floor_s_look() {
        assertEquals(Dg.npc(10950), Dg.npc(SlidingStatues.STILL[0], Theme.FURNISHED))
        assertEquals(Dg.npc(10958), Dg.npc(SlidingStatues.PUSHED[0], Theme.ABANDONED))
        assertEquals(Dg.npc(Monolith.ASLEEP + 2), Dg.npc(Monolith.ASLEEP, Theme.FURNISHED))
        assertEquals(Dg.npc634(12971), Dg.npc(Monolith.ASLEEP, Theme.WARPED), "Warped's own, 634's")
        assertEquals(Dg.npc(SeekerSentinel.SENTINEL), Dg.npc(SeekerSentinel.SENTINEL, Theme.FURNISHED), "one look only")
        assertTrue(Dg.npc(FollowTheLeader.STATUE + 1) in Dg.npcs(listOf(FollowTheLeader.STATUE)))
    }

    @Test fun slayer_creatures_live_on_furnished_floors_for_those_with_the_level() {
        val rnd = kotlin.random.Random(7)
        val none = (0 until 400).flatMap { Monsters.room(Theme.FURNISHED, 90, true, rnd, slayer = 1) }.map { core.cache.def.impl.NPCDefinition.forId(it).name }.toSet()
        assertTrue(none.none { n -> Monsters.SLAYER.any { it.name == n } }, "no Slayer level, no Slayer creatures: $none")
        val all = (0 until 2000).flatMap { Monsters.room(Theme.FURNISHED, 90, true, rnd, slayer = 99) }.map { core.cache.def.impl.NPCDefinition.forId(it).name }.toSet()
        assertTrue(Monsters.SLAYER.all { it.name in all }, "every one at 99: ${Monsters.SLAYER.map { it.name } - all}")
        val frozen = (0 until 400).flatMap { Monsters.room(Theme.FROZEN, 90, true, rnd, slayer = 99) }.map { core.cache.def.impl.NPCDefinition.forId(it).name }.toSet()
        assertTrue(frozen.none { n -> Monsters.SLAYER.any { it.name == n } }, "none on Frozen")
        // one has to have the level to hurt one
        val edimmu = Monsters.pick("Edimmu", 1)!!
        val m = DungeonMonster(edimmu, core.game.world.map.Location(3200, 3200, 0))
        val p = TestUtils.getMockPlayer("dg-fu-slayer")
        try {
            p.skills.setStaticLevel(Skills.SLAYER, 89)
            assertFalse(m.isAttackable(p, core.game.node.entity.combat.CombatStyle.MELEE, false))
            p.skills.setStaticLevel(Skills.SLAYER, 90)
            assertEquals(90, Monsters.slayerLevel(edimmu))
        } finally { p.close() }
    }

    /** A floor-18 sleeping guards room with the player in its way in. */
    private fun withGuards(body: (Player, Dungeon, Int, SleepingGuards) -> Unit) {
        for (seed in 1L..300L) {
            val p = TestUtils.getMockPlayer("dg-fu-guard-$seed")
            var dungeon: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                val d = Dungeon(DungeonSettings(18, 6, DungeonSize.LARGE, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                val room = d.layout.rooms.firstOrNull { Puzzle.of(d.plan.getValue(it).template) == Puzzle.SLEEPING_GUARDS } ?: continue
                p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 990
                d.open(room)
                p.location = d.map.tile(room, 7, 1); TestUtils.advanceTicks(1, false)
                val s = d.puzzles.getValue(room) as SleepingGuards
                assertEquals(4, s.guards.size)
                assertTrue(s.guards.all { it.npc.name == "Guard" })
                assertTrue(s.bottles.isNotEmpty(), "the room's bottles")
                body(p, d, room, s)
                return
            } finally { dungeon?.leave(p, false); p.close() }
        }
        fail<Unit>("no seed in 300 put a sleeping guards room on floor 18")
    }

    @Test fun a_door_tried_without_a_key_wakes_the_guards() = withGuards { p, _, _, s ->
        assertTrue(s.tryDoor(p))
        assertFalse(s.solved)
        assertTrue(s.awake, "a door tried with no key wakes them")
    }

    @Test fun a_key_taken_quietly_unlocks_the_room() = withGuards { p, _, _, s ->
        p.skills.setLevel(Skills.THIEVING, 250)
        s.takeKey(p, s.guards[0].npc)
        assertFalse(s.awake)
        assertTrue(p.inventory.contains(Dg.obj(SleepingGuards.KEY), 1))
        s.tryDoor(p)
        assertTrue(s.solved)
    }

    @Test fun running_over_a_bottle_wakes_the_brutes_and_one_killed_drops_its_key() = withGuards { p, _, _, s ->
        p.settings.setRunToggled(true)
        val bottle = s.bottles.first()
        s.step(p, p.location, bottle)
        assertTrue(s.awake)
        assertTrue(s.guards.all { it.npc.name == "Brute" }, "they wake as brutes")
        val g = s.guards[0].npc
        g.finalizeDeath(p)
        TestUtils.advanceTicks(2, false)
        assertTrue(GroundItemManager.getItems().any { it.id == Dg.obj(SleepingGuards.KEY) && s.dungeon.map.roomAt(it.location) == s.room }, "its key where it fell, or at the feet of one who can't get there")
    }
}
