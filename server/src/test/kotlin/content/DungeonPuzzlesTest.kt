package content

import TestUtils
import content.minigame.dungeoneering.ColouredRecess
import content.minigame.dungeoneering.CrystalPuzzle
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.Door
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.FishingFerret
import content.minigame.dungeoneering.FlipTilesPuzzle
import content.minigame.dungeoneering.FremennikCamp
import content.minigame.dungeoneering.IceSlide
import content.minigame.dungeoneering.IcyPadPuzzle
import content.minigame.dungeoneering.LeverPuzzle
import content.minigame.dungeoneering.LodestonePower
import content.minigame.dungeoneering.Puzzle
import content.minigame.dungeoneering.Side
import content.minigame.dungeoneering.SlidingStatues
import content.minigame.dungeoneering.SlidingTiles
import content.minigame.dungeoneering.SuspiciousGrooves
import content.minigame.dungeoneering.Smuggler
import content.minigame.dungeoneering.Supplies
import content.minigame.dungeoneering.ToxinMaze
import content.minigame.dungeoneering.ToxinMazeGraph
import core.api.getScenery
import core.api.inInventory
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.net.packet.PacketProcessor
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.random.Random

/** Puzzle rooms: their doors on stay shut until the puzzle is solved; each puzzle solves as the wiki has it. */
class DungeonPuzzlesTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners(); DungeonListeners().defineDestinationOverrides() } }

    /** A floor (complexity 3, the first with puzzles) with a [puzzle] room, the player standing in it with the room opened; seeds are tried until one has it. */
    private fun withPuzzle(puzzle: Puzzle, body: (Player, Dungeon, Int) -> Unit) {
        for (seed in 1L..400L) {
            val p = TestUtils.getMockPlayer("dg-pz-${puzzle.name}-$seed")
            var dungeon: Dungeon? = null
            // left even when the body fails, as a played floor is
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                val d = Dungeon(DungeonSettings(1, 3, DungeonSize.SMALL, 1), listOf(p), seed).also { it.start() }
                dungeon = d
                TestUtils.advanceTicks(2, false)
                val room = d.layout.rooms.firstOrNull { Puzzle.of(d.plan.getValue(it).template) == puzzle && d.layout.rooms.any { c -> open(d, it, c) } }
                    ?: continue
                d.open(room)
                p.skills.setStaticLevel(Skills.HITPOINTS, 99); p.skills.lifepoints = 99
                p.properties.teleportLocation = d.map.tile(room, 7, 3); TestUtils.advanceTicks(1, false)
                body(p, d, room)
                return
            } finally { dungeon?.leave(p, false); p.close() }
        }
        fail<Unit>("no seed in 400 put a ${puzzle.name} room with a room beyond it")
    }

    /** [child] is reached from [room] through a door with no lock of its own. */
    private fun open(d: Dungeon, room: Int, child: Int) = d.layout.parent[child] == room && d.layout.doors[child] == Door.Open

    /** The puzzle room's first unlocked door on, and the room beyond it. */
    private fun onward(d: Dungeon, room: Int): Pair<Side, Int> {
        val side = Side.values().first { val n = d.layout.neighbour(room, it); n >= 0 && n in d.layout.rooms && open(d, room, n) }
        return side to d.layout.neighbour(room, side)
    }

    private fun tryDoor(p: Player, d: Dungeon, room: Int, side: Side) {
        val at = d.doorAt(room, side)
        val door = getScenery(at) ?: fail("no door at $at (room $room's $side, ${d.plan.getValue(room)}); near it: " +
            (-1..1).flatMap { dx -> (-1..1).mapNotNull { dy -> getScenery(at.transform(dx, dy, 0))?.let { "${it.id}@${it.location}" } } })
        d.use(p, room, side, door)
    }

    private fun switches(d: Dungeon, room: Int, id: Int): List<Scenery> = (0 until 16).flatMap { x -> (0 until 16).mapNotNull { y ->
        val l = d.map.tile(room, x, y); RegionManager.getObject(l.x, l.y, l.z, Dg.loc(id))
    } }

    @Test fun levers_must_all_be_down_in_time() = withPuzzle(Puzzle.LEVERS) { p, d, room ->
        val (side, beyond) = onward(d, room)
        tryDoor(p, d, room, side)
        assertFalse(beyond in d.map.opened, "the door on opened before the puzzle was solved")
        val puzzle = d.puzzles.getValue(room) as LeverPuzzle
        assertEquals(5, switches(d, room, LeverPuzzle.SWITCH).size)
        // four pulled, then time runs out: all five back up, and the gas hurts
        switches(d, room, LeverPuzzle.SWITCH).take(4).forEach { puzzle.use(p, it, "pull") }
        assertEquals(1, switches(d, room, LeverPuzzle.SWITCH).size)
        TestUtils.advanceTicks(30, false)
        assertEquals(5, switches(d, room, LeverPuzzle.SWITCH).size)
        assertTrue(p.skills.lifepoints < 99)
        assertFalse(puzzle.solved)
        // all five in time
        switches(d, room, LeverPuzzle.SWITCH).forEach { puzzle.use(p, it, "pull") }
        assertTrue(puzzle.solved)
        assertEquals(5, switches(d, room, LeverPuzzle.SWITCH_DOWN).size)
        tryDoor(p, d, room, side)
        assertTrue(beyond in d.map.opened)
    }

    @Test fun flip_tiles_imbue_a_cross_force_one_and_solve_in_one_colour() = withPuzzle(Puzzle.FLIP_TILES) { p, d, room ->
        p.skills.setStaticLevel(Skills.RUNECRAFTING, 99); p.skills.setLevel(Skills.RUNECRAFTING, 99)
        p.skills.setStaticLevel(Skills.STRENGTH, 99); p.skills.setLevel(Skills.STRENGTH, 99)
        val puzzle = d.puzzles.getValue(room) as FlipTilesPuzzle
        assertFalse(puzzle.solved)
        fun tileAt(x: Int, y: Int): Scenery { val l = d.map.tile(room, 5 + x, 5 + y); return RegionManager.getObject(l.x, l.y, l.z, type = 22)!! }
        assertEquals(25, (0 until 25).count { tileAt(it / 5, it % 5).id in listOf(Dg.loc(FlipTilesPuzzle.WHITE), Dg.loc(FlipTilesPuzzle.BLACK)) })
        // imbuing the middle flips it and the four beside it
        val before = Array(5) { puzzle.white[it].clone() }
        puzzle.use(p, tileAt(2, 2), "imbue")
        val changed = (0 until 25).filter { before[it / 5][it % 5] != puzzle.white[it / 5][it % 5] }.map { it / 5 to it % 5 }
        assertEquals(setOf(2 to 2, 1 to 2, 3 to 2, 2 to 1, 2 to 3), changed.toSet())
        TestUtils.advanceTicks(3, false)
        assertEquals(Dg.loc(if (puzzle.white[2][1]) FlipTilesPuzzle.WHITE else FlipTilesPuzzle.BLACK), tileAt(2, 1).id)
        // all but one tile white: forcing that one solves it, and hurts
        for (row in puzzle.white) row.fill(true)
        puzzle.white[4][0] = false
        val (side, beyond) = onward(d, room)
        tryDoor(p, d, room, side)
        assertFalse(beyond in d.map.opened)
        val life = p.skills.lifepoints
        puzzle.use(p, tileAt(4, 0), "force")
        assertTrue(puzzle.solved)
        TestUtils.advanceTicks(2, false)
        assertTrue(p.skills.lifepoints < life)
        tryDoor(p, d, room, side)
        assertTrue(beyond in d.map.opened)
    }

    @Test fun icy_pads_slide_you_and_all_four_landed_on_solve_it() = withPuzzle(Puzzle.ICY_PADS) { p, d, room ->
        val puzzle = d.puzzles.getValue(room) as IcyPadPuzzle
        assertEquals(4, puzzle.pads.size)
        assertEquals(4, (0 until 4).count { k ->
            val (x, y) = puzzle.pads[k]; val l = d.map.tile(room, x, y)
            // a loc drawn as a type it has no shape for cannot be seen
            RegionManager.getObject(l.x, l.y, l.z, Dg.loc(IcyPadPuzzle.PAD_UP + k))?.let { it.type == 10 } == true
        })
        // the template's snow: the four corners, and two tiles before each doorway
        assertEquals(4 + 2 * d.plan.getValue(room).template.doors.size, puzzle.snow.size)
        val (side, beyond) = onward(d, room)
        var at = IcyPadPuzzle.ENTRIES[0]
        p.properties.teleportLocation = d.map.tile(room, at.first, at.second); TestUtils.advanceTicks(1, false)
        // to each pad by the room's own slides: one step on the ice carries you to where the slide ends
        for (pad in puzzle.pads) {
            val parents = puzzle.reach(listOf(at))
            val route = generateSequence(pad) { parents[it] }.toList().reversed()
            for ((a, b) in route.zipWithNext()) {
                val dx = Integer.signum(b.first - a.first); val dy = Integer.signum(b.second - a.second)
                assertTrue(puzzle.step(p, d.map.tile(room, a.first, a.second), d.map.tile(room, a.first + dx, a.second + dy)), "the step starts a slide")
                TestUtils.advanceTicks(16, false)
                assertEquals(d.map.tile(room, b.first, b.second), p.location, "slid from $a toward ($dx, $dy)")
            }
            at = pad
            if (!puzzle.solved) { tryDoor(p, d, room, side); assertFalse(beyond in d.map.opened) }
        }
        assertTrue(puzzle.down.all { it })
        assertTrue(puzzle.solved)
        tryDoor(p, d, room, side)
        assertTrue(beyond in d.map.opened)
        assertEquals(4, (0 until 4).count { k ->
            val (x, y) = puzzle.pads[k]; val l = d.map.tile(room, x, y)
            RegionManager.getObject(l.x, l.y, l.z, Dg.loc(IcyPadPuzzle.PAD_DOWN + k))?.let { it.type == 10 } == true
        })
    }

    /** One click a tile away takes them on to the slide's end at a run, arms out all the way and not after, solved or not. */
    @Test fun a_step_on_the_ice_is_a_slide_in_the_ice_stance() = withPuzzle(Puzzle.ICY_PADS) { p, d, room ->
        val puzzle = d.puzzles.getValue(room) as IcyPadPuzzle
        fun long(from: Collection<Pair<Int, Int>>) = puzzle.reach(from).keys.flatMap { a ->
            (-1..1).flatMap { dx -> (-1..1).map { dy -> Triple(a, dx to dy, if (dx == 0 && dy == 0) a else puzzle.slide(a.first, a.second, dx, dy)) } }
        }.maxByOrNull { (a, _, b) -> maxOf(Math.abs(a.first - b.first), Math.abs(a.second - b.second)) }!!
        fun slide() {
            val (a, way, b) = long(IcyPadPuzzle.ENTRIES)
            val length = maxOf(Math.abs(a.first - b.first), Math.abs(a.second - b.second))
            assertTrue(length >= 5, "the longest slide is $length")
            p.properties.teleportLocation = d.map.tile(room, a.first, a.second); TestUtils.advanceTicks(1, false)
            val next = d.map.tile(room, a.first + way.first, a.second + way.second)
            p.walkingQueue.reset(false); p.walkingQueue.addPath(next.x, next.y)
            var ticks = 0; var stance = 0
            while (p.location != d.map.tile(room, b.first, b.second) && ticks < 20) {
                TestUtils.advanceTicks(1, false); ticks++
                if (p.getAttribute("render-anim-override", -1) == IceSlide.STANCE) stance++
            }
            assertTrue(ticks <= length / 2 + 2, "$length tiles in $ticks ticks")
            assertTrue(stance >= ticks - 1, "in the stance $stance of $ticks ticks")
            TestUtils.advanceTicks(2, false)
            assertFalse(IceSlide.sliding(p))
            assertEquals(-1, p.getAttribute("render-anim-override", -1))
        }
        slide()
        puzzle.solve()
        slide()
    }

    /** One click is one slide: the walk does not find its way on from where the slide ends, nor does one clicked on the way. */
    @Test fun one_click_on_the_ice_is_one_slide() = withPuzzle(Puzzle.ICY_PADS) { p, d, room ->
        val puzzle = d.puzzles.getValue(room) as IcyPadPuzzle
        for (solved in listOf(false, true)) {
            if (solved) puzzle.solve()
            var tried = 0
            for (a in puzzle.reach(IcyPadPuzzle.ENTRIES).keys.toList()) for ((dx, dy) in listOf(1 to 0, 0 to 1, -1 to 0, 0 to -1, 1 to 1, -1 to -1)) {
                val b = puzzle.slide(a.first, a.second, dx, dy)
                val length = maxOf(Math.abs(a.first - b.first), Math.abs(a.second - b.second))
                // a click past where the slide ends
                val goal = b.first + dx to b.second + dy
                if (length < 3 || goal.first !in 1..14 || goal.second !in 1..14 || goal in puzzle.obstacles) continue
                p.properties.teleportLocation = d.map.tile(room, a.first, a.second); TestUtils.advanceTicks(1, false)
                val to = d.map.tile(room, goal.first, goal.second)
                p.pulseManager.run(PacketProcessor.Walk(p, to, true))
                TestUtils.advanceTicks(1, false)
                if (tried % 2 == 0 && IceSlide.sliding(p)) p.pulseManager.run(PacketProcessor.Walk(p, to, true))
                TestUtils.advanceTicks(12, false)
                // the path to the goal may start another way; wherever it went, it was one slide from [a]
                val ends = (-1..1).flatMap { x -> (-1..1).map { y -> x to y } }.filter { it != 0 to 0 }.map { (x, y) -> puzzle.slide(a.first, a.second, x, y) }.map { (x, y) -> d.map.tile(room, x, y) }
                assertTrue(p.location in ends, "from $a to $goal: stopped at ${p.location}, not one of $ends")
                assertFalse(IceSlide.sliding(p))
                if (++tried == 8) break
            }
            assertTrue(tried > 0)
        }
    }

    /** Sliding along a wall ends on the snow, and every doorway can be come to by sliding. */
    @Test fun snow_stops_a_slide_and_every_doorway_can_be_reached() = withPuzzle(Puzzle.ICY_PADS) { _, _, room ->
        assertTrue(room >= 0)
        for (seed in 1L..150L) {
            val p = TestUtils.getMockPlayer("dg-ice-$seed")
            var d: Dungeon? = null
            try {
                val floor = Dungeon(DungeonSettings(1, 6, DungeonSize.SMALL, 1), listOf(p), seed).also { it.start() }
                d = floor
                for (r in floor.layout.rooms.filter { Puzzle.of(floor.plan.getValue(it).template) == Puzzle.ICY_PADS }) {
                    floor.open(r)
                    val puzzle = floor.puzzles.getValue(r) as IcyPadPuzzle
                    val stops = puzzle.reach(IcyPadPuzzle.ENTRIES).keys
                    for (side in Side.values().filter { s -> floor.layout.neighbour(r, s).let { it >= 0 && it in floor.layout.rooms && it in floor.layout.rooms && s in floor.layout.sides(r) } }) {
                        val front = floor.front(r, side)
                        assertTrue(stops.any { (x, y) -> floor.map.tile(r, x, y).let { it.getDistance(front) <= 1.0 } }, "seed $seed: no slide ends at the $side door")
                    }
                    for (s in puzzle.snow) for (dx in -1..1) for (dy in -1..1) {
                        val from = s.first - dx to s.second - dy
                        if ((dx != 0 || dy != 0) && from.first in 1..14 && from.second in 1..14 && from !in puzzle.obstacles)
                            assertEquals(s, puzzle.slide(from.first, from.second, dx, dy))
                    }
                }
            } finally { d?.leave(p, false); p.close() }
        }
    }

    @Test fun every_toxin_maze_has_one_way_through_to_the_centre_and_the_other_doors() {
        for (seed in 1L..300L) {
            val m = ToxinMazeGraph.walk(ToxinMazeGraph.build(), Random(seed))
            val reach = ToxinMazeGraph.reachable(m)
            assertTrue(m.centre.any { it.outer in reach }, "seed $seed: the centre is shut off")
            assertTrue(reach.containsAll(m.exits), "seed $seed: a door is shut off")
            assertEquals(15, m.cons.count { it.blocked }, "seed $seed")
        }
    }

    private fun loc(d: Dungeon, room: Int, x: Int, y: Int, id: Int): Scenery { val l = d.map.tile(room, x, y); return RegionManager.getObject(l.x, l.y, l.z, Dg.loc(id))!! }

    /** The one [id] in [room], wherever its template set it. */
    private fun find(d: Dungeon, room: Int, id: Int): Scenery = (0 until 16).flatMap { x -> (0 until 16).map { y -> x to y } }.firstNotNullOf { (x, y) ->
        val l = d.map.tile(room, x, y); RegionManager.getObject(l.x, l.y, l.z, Dg.loc(id))
    }

    private fun obstacles(d: Dungeon, room: Int, puzzle: ToxinMaze) = puzzle.blocked.count { (x, y) ->
        val l = d.map.tile(room, x, y); ToxinMaze.OBSTACLES.any { RegionManager.getObject(l.x, l.y, l.z, Dg.loc(it)) != null }
    }

    @Test fun toxin_maze_switch_opens_the_doors_and_the_chest_pays_in_time() = withPuzzle(Puzzle.TOXIN_MAZE) { p, d, room ->
        val puzzle = d.puzzles.getValue(room) as ToxinMaze
        assertEquals(15, obstacles(d, room, puzzle))
        // the barrier in from the south: shut until the switch is pulled, then through it a step north
        p.properties.teleportLocation = d.map.tile(room, 8, 1); TestUtils.advanceTicks(1, false)
        puzzle.use(p, loc(d, room, 8, 1, ToxinMaze.ENTRANCE), "go-through")
        TestUtils.advanceTicks(3, false)
        assertEquals(d.map.tile(room, 8, 1), p.location)
        val (side, beyond) = onward(d, room)
        tryDoor(p, d, room, side)
        assertFalse(beyond in d.map.opened)
        puzzle.use(p, loc(d, room, 6, 1, ToxinMaze.SWITCH), "pull")
        assertTrue(puzzle.solved)
        loc(d, room, 6, 1, ToxinMaze.SWITCH_DOWN)
        puzzle.use(p, loc(d, room, 8, 1, ToxinMaze.ENTRANCE), "go-through")
        TestUtils.advanceTicks(4, false)
        assertEquals(d.map.tile(room, 8, 2), p.location)
        // the chest in time pays, and the maze's obstacles go
        puzzle.use(p, loc(d, room, 8, 8, ToxinMaze.CHEST), "open")
        assertTrue(p.inventory.getAmount(Smuggler.COINS) > 0)
        loc(d, room, 8, 8, ToxinMaze.CHEST_OPEN)
        assertEquals(0, obstacles(d, room, puzzle))
        tryDoor(p, d, room, side)
        assertTrue(beyond in d.map.opened)
    }

    @Test fun crystal_lights_stopped_on_the_large_crystal_stay_and_all_four_solve_it() = withPuzzle(Puzzle.CRYSTAL) { p, d, room ->
        val puzzle = d.puzzles.getValue(room) as CrystalPuzzle
        p.skills.setStaticLevel(Skills.MAGIC, 99); p.skills.setLevel(Skills.MAGIC, 99)
        val off = d.map.tile(room, 4, 4)
        p.location = off
        for (c in 0 until 4) if (!puzzle.active[c]) puzzle.use(p, loc(d, room, 10 + c, 1 + c, CrystalPuzzle.LODESTONE_OFF[c]), "power-up")
        assertTrue(puzzle.active.all { it })
        val (side, beyond) = onward(d, room)
        // a light passes the middle unless its pad is held as it gets there; held then, it stays
        for (c in 0 until 4) {
            var ticks = 0
            while (!puzzle.held[c]) {
                assertTrue(++ticks < 40, "colour $c was never held")
                p.location = if (puzzle.light[c] == CrystalPuzzle.CENTRE) d.map.tile(room, CrystalPuzzle.PLATE[c].first, CrystalPuzzle.PLATE[c].second) else off
                TestUtils.advanceTicks(1, false)
            }
            p.location = off
            if (c < 3) { TestUtils.advanceTicks(6, false); assertEquals(CrystalPuzzle.CENTRE, puzzle.light[c]); assertFalse(puzzle.solved); tryDoor(p, d, room, side); assertFalse(beyond in d.map.opened) }
        }
        TestUtils.advanceTicks(1, false)
        assertTrue(puzzle.solved)
        loc(d, room, 7, 8, CrystalPuzzle.LARGE_ON)
        tryDoor(p, d, room, side)
        assertTrue(beyond in d.map.opened)
    }

    @Test fun sliding_statues_pushed_to_match_the_fixed_ones_solve_it() = withPuzzle(Puzzle.SLIDING_STATUES) { p, d, room ->
        val puzzle = d.puzzles.getValue(room) as SlidingStatues
        assertEquals(8, puzzle.npcs.count { it.isActive })
        val (side, beyond) = onward(d, room)
        fun target(i: Int) = puzzle.fixed[i].first to puzzle.fixed[i].second - 7
        // each square's two statues pushed by the fewest pushes (a search over both statues' tiles), from the side away
        // from where each goes, never onto or from the other statue's tile
        val dirs = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        for (first in listOf(0, 2)) {
            val square = SlidingStatues.MOVABLE[first / 2]
            fun inSquare(t: Pair<Int, Int>) = t.first in square.first until square.first + 5 && t.second in square.second until square.second + 5
            val start = puzzle.movable[first] to puzzle.movable[first + 1]
            val goal = target(first) to target(first + 1)
            val prev = HashMap<Pair<Pair<Int, Int>, Pair<Int, Int>>, Pair<Pair<Pair<Int, Int>, Pair<Int, Int>>, Pair<Int, Pair<Int, Int>>>?>()
            prev[start] = null
            val queue = ArrayDeque(listOf(start))
            while (queue.isNotEmpty() && goal !in prev) {
                val at = queue.removeFirst()
                for (k in 0..1) for (dir in dirs) {
                    val me = if (k == 0) at.first else at.second; val other = if (k == 0) at.second else at.first
                    val to = me.first + dir.first to me.second + dir.second; val stand = me.first - dir.first to me.second - dir.second
                    if (!inSquare(to) || to == other || stand == other) continue
                    val next = if (k == 0) to to other else other to to
                    if (next !in prev) { prev[next] = at to (first + k to dir); queue.addLast(next) }
                }
            }
            assertTrue(goal in prev, "square ${first / 2} cannot be solved")
            val pushes = generateSequence(goal) { prev[it]?.first }.mapNotNull { prev[it]?.second }.toList().reversed()
            for ((i, dir) in pushes) {
                val (x, y) = puzzle.movable[i]
                p.location = d.map.tile(room, x - dir.first, y - dir.second)
                if (!puzzle.solved) { tryDoor(p, d, room, side); assertFalse(beyond in d.map.opened) }
                puzzle.push(p, puzzle.npcs[4 + i])
                TestUtils.advanceTicks(2, false)
                assertEquals(x + dir.first to y + dir.second, puzzle.movable[i], "statue $i pushed")
                assertEquals(d.map.tile(room, puzzle.movable[i].first, puzzle.movable[i].second), puzzle.npcs[4 + i].location)
            }
        }
        assertTrue(puzzle.solved)
        tryDoor(p, d, room, side)
        assertTrue(beyond in d.map.opened)
    }

    /** Investigate tells a trapped set from a safe one, or fails and can be tried again (2011's puzzle page), unhurt. */
    @Test fun suspicious_grooves_investigate_tells_safe_from_trapped_or_fails() = withPuzzle(Puzzle.SUSPICIOUS_GROOVES) { p, d, room ->
        val puzzle = d.puzzles.getValue(room) as SuspiciousGrooves
        val wrong = (puzzle.safe[0] + 1) % 4
        p.location = d.map.tile(room, 6 + wrong, 2)
        val lp = p.skills.lifepoints
        val trapped = loc(d, room, 6 + wrong, 3, SuspiciousGrooves.GROOVES[wrong])
        val safe = loc(d, room, 6 + puzzle.safe[0], 3, SuspiciousGrooves.GROOVES[puzzle.safe[0]])
        assertTrue("trap" in puzzle.investigate(p, SuspiciousGrooves.GROOVES[wrong], safe = false, roll = 0))
        assertTrue("safe" in puzzle.investigate(p, SuspiciousGrooves.GROOVES[puzzle.safe[0]], safe = true, roll = 0))
        assertTrue("can't tell" in puzzle.investigate(p, SuspiciousGrooves.GROOVES[wrong], safe = false, roll = 99))
        // the option itself reaches the puzzle (it said "Nothing interesting happens." before) and moves no one
        val at = p.location
        puzzle.use(p, trapped, "investigate"); puzzle.use(p, safe, "investigate")
        assertTrue("investigate" in Puzzle.OPTIONS)
        assertEquals(lp, p.skills.lifepoints, "investigating hurts nobody")
        assertEquals(at, p.location)
        assertEquals(listOf(25, 74, 95), listOf(0, 99, 200).map { SuspiciousGrooves.chance(it) })
    }

    @Test fun suspicious_grooves_spike_a_wrong_step_and_the_safe_line_solves_it() = withPuzzle(Puzzle.SUSPICIOUS_GROOVES) { p, d, room ->
        val puzzle = d.puzzles.getValue(room) as SuspiciousGrooves
        val (side, beyond) = onward(d, room)
        for (r in 0 until 3) {
            val y = 3 + 2 * r
            // a wrong groove springs, hurts and leaves you where you stood; sprung, it hurts again
            val wrong = (puzzle.safe[r] + 1) % 4
            val stand = d.map.tile(room, 6 + wrong, y - 1)
            p.location = stand
            val before = p.skills.lifepoints
            puzzle.use(p, loc(d, room, 6 + wrong, y, SuspiciousGrooves.GROOVES[4 * r + wrong]), "step-onto")
            TestUtils.advanceTicks(2, false)
            assertTrue(p.skills.lifepoints < before, "row $r's wrong grooves did not hurt")
            assertEquals(stand, p.location)
            val sprung = loc(d, room, 6 + wrong, y, SuspiciousGrooves.SPIKED[4 * r + wrong])
            p.skills.heal(99)
            val healed = p.skills.lifepoints
            puzzle.use(p, sprung, "step-onto")
            TestUtils.advanceTicks(2, false)
            assertTrue(p.skills.lifepoints < healed)
            p.skills.heal(99)
            tryDoor(p, d, room, side); assertFalse(beyond in d.map.opened)
            // the safe ones take you onto them, unhurt
            p.location = d.map.tile(room, 6 + puzzle.safe[r], y - 1)
            val whole = p.skills.lifepoints
            puzzle.use(p, loc(d, room, 6 + puzzle.safe[r], y, SuspiciousGrooves.GROOVES[4 * r + puzzle.safe[r]]), "step-onto")
            TestUtils.advanceTicks(4, false)
            assertEquals(d.map.tile(room, 6 + puzzle.safe[r], y), p.location)
            assertEquals(whole, p.skills.lifepoints)
        }
        assertTrue(puzzle.solved)
        tryDoor(p, d, room, side)
        assertTrue(beyond in d.map.opened)
    }

    @Test fun fremennik_camp_crates_done_with_the_scouts_tools_solve_it() = withPuzzle(Puzzle.FREMENNIK_CAMP) { p, d, room ->
        val puzzle = d.puzzles.getValue(room) as FremennikCamp
        assertEquals(d.map.tile(room, 8, 5), puzzle.scout.location)
        for (s in listOf(Skills.COOKING, Skills.SMITHING, Skills.FLETCHING)) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        val (side, beyond) = onward(d, room)
        val bars = FremennikCamp.JOBS[1]
        p.location = d.map.tile(room, 5, 9)
        // the floor's supplies hold a hammer from complexity 3: without it, the scout's are needed
        for (tool in listOf("Hammer", "Knife")) p.inventory.remove(Item(Supplies.byName.getValue(tool), p.inventory.getAmount(Supplies.byName.getValue(tool))))
        puzzle.use(p, find(d, room, bars.crate), "smith-battleaxes")
        assertEquals(0, puzzle.done, "smithed without a hammer")
        puzzle.talk(p)
        assertTrue(inInventory(p, Supplies.byName.getValue("Hammer")) && inInventory(p, Supplies.byName.getValue("Knife")))
        for (job in FremennikCamp.JOBS) {
            assertFalse(puzzle.solved); tryDoor(p, d, room, side); assertFalse(beyond in d.map.opened)
            val crate = find(d, room, job.crate)
            puzzle.use(p, crate, "")
            crate.location.let { assertNotNull(RegionManager.getObject(it.x, it.y, it.z, Dg.loc(job.full))) }
        }
        assertTrue(puzzle.solved)
        tryDoor(p, d, room, side)
        assertTrue(beyond in d.map.opened)
    }

    @Test fun fishing_ferret_led_round_the_holes_to_the_plate_solves_it() = withPuzzle(Puzzle.FISHING_FERRET) { p, d, room ->
        val puzzle = d.puzzles.getValue(room) as FishingFerret
        for (s in listOf(Skills.FISHING, Skills.COOKING, Skills.RANGE)) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        val (side, beyond) = onward(d, room)
        fun hole(t: Pair<Int, Int>) = t in puzzle.holes
        fun target(t: Pair<Int, Int>) = if (t == puzzle.plate) FishingFerret.PLATE else FishingFerret.TILE
        val vile = Supplies.byName.getValue("Vile fish")
        // fished with a rod and a feather, cooked on the fire
        p.inventory.add(Item(Supplies.byName.getValue("Fly fishing rod")), Item(Supplies.byName.getValue("Feather"), 5))
        puzzle.use(p, find(d, room, FishingFerret.SPOT), "fish")
        assertTrue(inInventory(p, Supplies.byName.getValue("Raw vile fish")))
        puzzle.cook(p)
        assertTrue(inInventory(p, vile))
        // a fish past a hole drops the ferret back to its corner
        assertEquals(49, puzzle.island.size)
        val past = puzzle.island.first { t ->
            !hole(t) && t != puzzle.start && generateSequence(puzzle.start) { a -> if (a == t) null else a.first + Integer.signum(t.first - a.first) to a.second + Integer.signum(t.second - a.second) }.any { hole(it) }
        }
        puzzle.throwFish(p, loc(d, room, past.first, past.second, target(past)))
        assertNotNull(core.game.node.item.GroundItemManager.get(vile, d.map.tile(room, past.first, past.second), p), "the fish is seen where it landed")
        TestUtils.advanceTicks(16, false)
        assertEquals(puzzle.start, puzzle.at)
        assertTrue(puzzle.fish.isEmpty())
        // a fish on each step of a way round the holes leads it onto the plate
        val prev = HashMap<Pair<Int, Int>, Pair<Int, Int>>(); val queue = ArrayDeque(listOf(puzzle.start)); prev[puzzle.start] = puzzle.start
        while (queue.isNotEmpty()) {
            val a = queue.removeFirst()
            for (dx in -1..1) for (dy in -1..1) {
                val b = a.first + dx to a.second + dy
                if (b in puzzle.island && !hole(b) && b !in prev) { prev[b] = a; queue += b }
            }
        }
        val way = generateSequence(puzzle.plate) { if (it == puzzle.start) null else prev.getValue(it) }.toList().reversed().drop(1)
        p.inventory.add(Item(vile, way.size))
        for (t in way) { assertFalse(puzzle.solved); puzzle.throwFish(p, loc(d, room, t.first, t.second, target(t))) }
        tryDoor(p, d, room, side); assertFalse(beyond in d.map.opened)
        TestUtils.advanceTicks(4 * way.size + 4, false)
        assertTrue(puzzle.solved)
        assertEquals(d.map.tile(room, puzzle.plate.first, puzzle.plate.second), puzzle.ferret.location)
        tryDoor(p, d, room, side)
        assertTrue(beyond in d.map.opened)
    }

    /** The frame's rim is walled off, so a block is moved from outside it, by its Move option, where the player stands. */
    @Test fun a_sliding_tile_is_moved_by_its_option_from_outside_the_frame() = withPuzzle(Puzzle.SLIDING_TILES) { p, d, room ->
        val puzzle = d.puzzles.getValue(room) as SlidingTiles
        val at = p.location
        val left = puzzle.walk.size
        TestUtils.simulateInteraction(p, puzzle.slots[puzzle.walk.last()]!!, 0)
        TestUtils.advanceTicks(5, false)
        assertEquals(left - 1, puzzle.walk.size, "the next block back did not move")
        assertEquals(at, p.location)
    }

    @Test fun sliding_tiles_only_undo_the_shuffle_and_back_in_order_solve_it() = withPuzzle(Puzzle.SLIDING_TILES) { p, d, room ->
        val puzzle = d.puzzles.getValue(room) as SlidingTiles
        assertEquals(8, puzzle.slots.count { it != null })
        assertTrue(puzzle.walk.isNotEmpty())
        val (side, beyond) = onward(d, room)
        // a block that isn't the next back hurts and stays
        val wrong = puzzle.slots.withIndex().first { (s, n) -> n != null && s != puzzle.walk.last() }
        val before = p.skills.lifepoints
        puzzle.move(p, wrong.value!!)
        TestUtils.advanceTicks(2, false)
        assertTrue(p.skills.lifepoints < before)
        assertSame(wrong.value, puzzle.slots[wrong.index])
        p.skills.heal(99)
        while (!puzzle.solved) {
            tryDoor(p, d, room, side); assertFalse(beyond in d.map.opened)
            val s = puzzle.walk.last()
            val n = puzzle.slots[s]!!
            puzzle.move(p, n)
            TestUtils.advanceTicks(3, false)
            assertEquals(puzzle.at(puzzle.slots.indexOf(n)), n.location)
        }
        // back in order: blocks 1-8 from the north-west, the gap south-east
        for (s in 0 until 8) assertEquals(Dg.npc634(SlidingTiles.BLOCKS[s]), puzzle.slots[s]!!.id)
        assertNull(puzzle.slots[8])
        tryDoor(p, d, room, side)
        assertTrue(beyond in d.map.opened)
    }

    @Test fun coloured_recess_blocks_moved_onto_their_recesses_and_coloured_solve_it() = withPuzzle(Puzzle.COLOURED_RECESS) { p, d, room ->
        val puzzle = d.puzzles.getValue(room) as ColouredRecess
        for (s in listOf(Skills.STRENGTH, Skills.HERBLORE)) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        assertEquals(4, puzzle.blocks.size)
        val (side, beyond) = onward(d, room)
        fun at(x: Int, y: Int) = d.map.tile(room, x, y)
        fun local(l: core.game.world.map.Location) = (0 until 16).flatMap { x -> (0 until 16).map { y -> x to y } }.first { at(it.first, it.second) == l }
        // the shelves give the vial asked for, unless one goes off
        var tries = 0
        while (!inInventory(p, Dg.obj634(ColouredRecess.VIALS[0]))) { assertTrue(++tries < 50); puzzle.takeVial(p, 0); p.skills.heal(99) }
        for (b in 0 until 4) {
            val n = puzzle.blocks[b]
            fun free(t: Pair<Int, Int>) = t.first in 0..15 && t.second in 0..15 && (at(t.first, t.second) == n.location || !RegionManager.isClipped(at(t.first, t.second)))
            val goal = ColouredRecess.RECESSES[b]
            // the moves that take this block to its recess, the others standing still: (stand, push?)
            val prev = HashMap<Pair<Int, Int>, Triple<Pair<Int, Int>, Pair<Int, Int>, Boolean>?>(); val queue = ArrayDeque(listOf(local(n.location)))
            prev[queue.first()] = null
            while (queue.isNotEmpty() && goal !in prev) {
                val c = queue.removeFirst()
                for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) for (push in listOf(true, false)) {
                    val stand = if (push) c.first - dx to c.second - dy else c.first + dx to c.second + dy
                    val to = if (push) c.first + dx to c.second + dy else stand
                    val after = if (push) c else stand.first + dx to stand.second + dy
                    if (to.first !in 4..11 || to.second !in 4..11 || to in prev || !free(stand) || !free(to) || !free(after)) continue
                    prev[to] = Triple(c, stand, push); queue += to
                }
            }
            val steps = generateSequence(goal) { prev.getValue(it)?.first }.toList().reversed().drop(1).map { prev.getValue(it)!! }
            // the last block is coloured first: its last step on to its recess solves the room
            fun colour() { p.inventory.add(Item(Dg.obj634(ColouredRecess.VIALS[b]))); puzzle.colour(p, n, b) }
            if (b == 3) { assertTrue(steps.isNotEmpty()); colour() }
            for ((_, stand, push) in steps) {
                p.location = at(stand.first, stand.second)
                puzzle.move(p, n, push)
                TestUtils.advanceTicks(2, false)
            }
            assertEquals(at(goal.first, goal.second), n.location, "block $b never reached its recess")
            if (b < 3) { tryDoor(p, d, room, side); assertFalse(beyond in d.map.opened); colour() }
            assertEquals(b, puzzle.colour[b])
        }
        assertTrue(puzzle.solved)
        tryDoor(p, d, room, side)
        assertTrue(beyond in d.map.opened)
    }

    @Test fun toxin_maze_out_of_time_hurts_and_the_chest_is_empty() = withPuzzle(Puzzle.TOXIN_MAZE) { p, d, room ->
        val puzzle = d.puzzles.getValue(room) as ToxinMaze
        puzzle.use(p, loc(d, room, 6, 1, ToxinMaze.SWITCH), "pull")
        TestUtils.advanceTicks(ToxinMaze.TIME - 2, false)
        assertEquals(99, p.skills.lifepoints)
        TestUtils.advanceTicks(12, false)
        assertTrue(p.skills.lifepoints < 99, "the toxin did not hurt")
        puzzle.use(p, loc(d, room, 8, 8, ToxinMaze.CHEST), "open")
        assertEquals(0, p.inventory.getAmount(Smuggler.COINS))
        val life = p.skills.lifepoints
        TestUtils.advanceTicks(12, false)
        assertEquals(life, p.skills.lifepoints, "the toxin went on after the chest was opened")
    }

    /**
     * Every theme's lodestone pit (an Occult one among them): from the power crystal, walking and jumping the gaps
     * as LodestonePower.jump lands, a player reaches the lodestone.
     */
    @Test fun every_themes_lodestone_pit_is_crossed_from_the_crystal_to_the_lodestone() {
        for (floor in listOf(1, 12, 18, 36, 48)) {
            val seen = HashSet<content.minigame.dungeoneering.RoomTemplate>()
            for (seed in 1L..150L) {
                val p = TestUtils.getMockPlayer("dg-lp-$floor-$seed")
                var dungeon: Dungeon? = null
                try {
                    p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                    val d = Dungeon(DungeonSettings(floor, 6, DungeonSize.LARGE, 1), listOf(p), seed).also { it.start() }
                    dungeon = d
                    TestUtils.advanceTicks(2, false)
                    // every lodestone template of the theme (one a set of doorways)
                    for (room in d.layout.rooms.filter { Puzzle.of(d.plan.getValue(it).template) == Puzzle.LODESTONE_POWER }) {
                        if (!seen.add(d.plan.getValue(room).template)) continue
                        d.open(room)
                        val r = d.puzzles.getValue(room) as LodestonePower
                        val gaps = r.locs(LodestonePower.GAP).map { it.location }.toSet()
                        val stone = r.locs(LodestonePower.LODESTONE).single()
                        val tiles = (0 until 16).flatMap { x -> (0 until 16).map { y -> r.tile(x, y) } }
                        fun walked(from: Location): Set<Location> = tiles.filter { t ->
                            t == from || core.game.world.map.path.Pathfinder.find(from, t).let { it.isSuccessful && !it.isMoveNear }
                        }.toSet()
                        val reached = HashSet(walked(r.tile(LodestonePower.CRYSTAL_AT.first, LodestonePower.CRYSTAL_AT.second)))
                        var grew = true
                        while (grew) {
                            grew = false
                            for (t in reached.toList()) for ((dx, dy) in listOf(0 to 1, 1 to 0, 0 to -1, -1 to 0)) {
                                if (t.transform(dx, dy, 0) !in gaps) continue
                                val to = t.transform(2 * dx, 2 * dy, 0)
                                if (to in reached || RegionManager.getClippingFlag(to) and 0x200100 != 0) continue
                                reached += walked(to); grew = true
                            }
                        }
                        val near = reached.any { t -> t.x in stone.location.x - 1..stone.location.x + stone.sizeX && t.y in stone.location.y - 1..stone.location.y + stone.sizeY }
                        val grid = (15 downTo 0).joinToString("\n") { y -> (0 until 16).joinToString("") { x ->
                            val t = r.tile(x, y)
                            when {
                                t in gaps -> "G"; t == stone.location -> "L"; t in reached -> "o"
                                RegionManager.getClippingFlag(t) and 0x200100 != 0 -> "x"
                                else -> "."
                            }
                        } }
                        assertTrue(near, "floor $floor (${d.theme}) seed $seed, ${d.plan.getValue(room).template}: the lodestone is out of reach\n$grid")
                    }
                } finally { dungeon?.leave(p, false); p.close() }
            }
            assertTrue(seen.isNotEmpty(), "no seed in 150 put a lodestone room on floor $floor")
        }
    }
}
