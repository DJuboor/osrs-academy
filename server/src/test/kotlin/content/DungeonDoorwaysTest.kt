package content

import TestUtils
import content.minigame.dungeoneering.Bosses
import content.minigame.dungeoneering.Dg
import platform.bots.minigames.daemonheim.DaemonheimBots
import content.minigame.dungeoneering.Door
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonGenerator
import content.minigame.dungeoneering.DungeonLayout
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.DungeonMap
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.DungeonSize
import content.minigame.dungeoneering.Floors
import content.minigame.dungeoneering.Moves
import content.minigame.dungeoneering.Puzzle
import content.minigame.dungeoneering.PuzzleRoom
import content.minigame.dungeoneering.RoomKind
import content.minigame.dungeoneering.RoomRole
import content.minigame.dungeoneering.Rooms
import content.minigame.dungeoneering.Side
import content.minigame.dungeoneering.SkillDoor
import core.api.getStatLevel
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionChunk
import core.game.world.map.RegionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.Test

/** Every link of a floor's layout is a door on both sides, and every kind of door opens by its option. */
class DungeonDoorwaysTest {
    companion object { init { TestUtils.preTestSetup(); DungeonListeners().defineListeners() } }

    /** The doors on tile ([x], [y]) of [chunk]: centrepieces offering a door's option, not the doorway's Barricade or a wall. */
    private fun doors(chunk: RegionChunk, x: Int, y: Int): List<Scenery> = chunk.getObjects(x, y).filterNotNull()
        .filter { it.type == 10 && it.definition.options.any { o -> o?.lowercase() in DungeonListeners.DOOR_OPTIONS } }
    private fun doors(l: Location): List<Scenery> = doors(RegionManager.getRegionChunk(l), l.chunkOffsetX, l.chunkOffsetY)

    /**
     * Each template a floor uses has a door on each doorway rooms.json gives it and none on
     * the others (start rooms given SW with S alone), and each door answers its option.
     */
    @Test fun everyTemplatesDoorwaysAreItsDoors() {
        val wrong = ArrayList<String>()
        for (t in Rooms.all.filter { it.kind != RoomKind.PUZZLE || Puzzle.of(it) != null }) {
            val src = RegionManager.forId(((t.x shr 6) shl 8) or (t.y shr 6))
            Region.load(src, true)
            for (side in Side.values()) {
                val (x, y) = DungeonMap.turnSized(0, 7, 1, 2, Dungeon.rotation(side))
                val rx = (t.x and 63) + x; val ry = (t.y and 63) + y
                val found = doors(src.chunks[rx shr 3][ry shr 3][0], rx and 7, ry and 7)
                val name = "${t.theme} ${t.kind} ${t.x},${t.y} (${t.doors.joinToString("")}) $side"
                if (found.isNotEmpty() != (side in t.doors)) wrong += "$name: ${if (found.isEmpty()) "no door" else "a door"}"
                for (d in found) if (d.definition.options.none { it != null && InteractionListeners.get(d.id, IntType.SCENERY.ordinal, it.lowercase()) != null })
                    wrong += "$name: ${d.name} ${d.id} answers none of ${d.definition.options.filterNotNull()}"
            }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    /** On seeded floors of every live theme and size, every link of the layout is one door on each side once its rooms are built. */
    @Test fun everyLinkIsADoorOnBothSides() {
        val p = TestUtils.getMockPlayer("dg-doorways")
        val wrong = ArrayList<String>()
        var links = 0
        try {
            // complexity 1 most, its start rooms the bare column; 6 with every door kind
            val floors = listOf(DungeonSize.SMALL to 1..3, DungeonSize.MEDIUM to 1..3, DungeonSize.LARGE to 1..1)
                .flatMap { (size, seeds) -> seeds.map { Triple(size, 1, it.toLong()) } } + Triple(DungeonSize.MEDIUM, 6, 1L)
            for (floor in listOf(1, 12, 18, 36, 48)) for ((size, complexity, seed) in floors) {
                val d = Dungeon(DungeonSettings(floor, complexity, size, 1), listOf(p), seed)
                for (room in d.layout.rooms) runCatching { d.open(room) }.exceptionOrNull()?.let { e ->
                    val t = d.plan.getValue(room).template
                    wrong += "floor $floor $size c$complexity seed $seed room $room (${t.kind} ${t.x},${t.y}): $e"
                }
                for (room in d.layout.rooms) for (side in Side.values()) {
                    val linked = side in d.layout.sides(room)
                    if (linked) links++
                    val n = doors(d.doorAt(room, side)).size
                    if (n != (if (linked) 1 else 0)) {
                        val t = d.plan.getValue(room).template
                        wrong += "floor $floor $size c$complexity seed $seed room $room $side: ${if (linked) "a link with $n doors" else "a door to no room"} (template ${t.x},${t.y} ${t.kind} ${t.doors.joinToString("")} turned ${d.plan.getValue(room).turns})"
                    }
                }
                d.guards.values.flatten().forEach { it.clear() }; d.bossMonster?.clear()
            }
        } finally { p.close() }
        assertTrue(links > 500, "$links links")
        assertEquals(emptyList<String>(), wrong.take(30), "${wrong.size} wrong")
    }

    /**
     * A floor with a door of [kind] (complexity 6 has every kind), the player in the room before it: the door, or its lock
     * or obstacle in front, clicked by its cache option opens the room beyond once [ready] has the player able to.
     */
    private fun opens(tag: String, kind: (Door?) -> Boolean, ready: (Player, Dungeon, Int, Int) -> Unit = { _, _, _, _ -> }) {
        for (seed in 1L..60L) {
            val p = TestUtils.getMockPlayer("dg-$tag-$seed")
            var d: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                val floor = Dungeon(DungeonSettings(1, 6, DungeonSize.MEDIUM, 1), listOf(p), seed).also { it.start() }
                d = floor
                TestUtils.advanceTicks(2, false)
                val beyond = floor.layout.rooms.firstOrNull { it != floor.layout.start && kind(floor.layout.doors[it]) } ?: continue
                val room = floor.layout.parent[beyond]
                val side = Side.values().first { floor.layout.neighbour(room, it) == beyond }
                floor.open(room)
                p.properties.teleportLocation = floor.keyTile(room); TestUtils.advanceTicks(1, false)
                ready(p, floor, room, beyond)
                val front = doors(floor.front(room, side)).firstOrNull() // a key door's lock, a skill door's obstacle
                val target: Scenery = front ?: floor.door(room, side)!!
                val option = target.definition.options.first { it != null }
                assertTrue(InteractionListeners.run(target.id, IntType.SCENERY, option, p, target), "${target.name} ${target.id} '$option' has no handler")
                TestUtils.advanceTicks(20, false)
                if (front != null && beyond !in floor.map.opened) { // the obstacle cleared, the door behind it
                    val door = floor.door(room, side)!!
                    InteractionListeners.run(door.id, IntType.SCENERY, door.definition.options.first { it != null }, p, door)
                    TestUtils.advanceTicks(20, false)
                }
                assertTrue(beyond in floor.map.opened, "${target.name} '$option' left room $beyond shut")
                return
            } finally { d?.leave(p, false); p.close() }
        }
        fail<Unit>("no seed in 60 has a $tag door off a room past the start")
    }

    /**
     * Two members before a plain door to a room nobody has seen, the second in the room's middle if [far];
     * [play] gets the opener, the other, a click on the door and whether one is in the room beyond.
     */
    private fun pair(tag: String, far: Boolean, play: (Player, Player, (Player) -> Unit, (Player) -> Boolean, () -> Boolean) -> Unit) {
        TestUtils.getMockPlayer("dg-$tag-a").use { a -> TestUtils.getMockPlayer("dg-$tag-b").use { b ->
            val floor = Dungeon(DungeonSettings(1, 1, DungeonSize.SMALL, 2), listOf(a, b), 1L).also { it.start() }
            try {
                TestUtils.advanceTicks(2, false)
                val room = floor.layout.start
                val beyond = floor.layout.rooms.first { floor.layout.parent[it] == room && floor.layout.doors[it] == Door.Open }
                val side = Side.values().first { floor.layout.neighbour(room, it) == beyond }
                val front = floor.front(room, side)
                a.properties.teleportLocation = front
                b.properties.teleportLocation = if (far) floor.keyTile(room) else front
                TestUtils.advanceTicks(2, false)
                if (far) assertTrue(b.location.getDistance(front) > 3, "the second member starts at the door")
                val door = floor.door(room, side)!!
                val option = door.definition.options.first { it != null }
                play(a, b, { assertTrue(InteractionListeners.run(door.id, IntType.SCENERY, option, it, door)) },
                    { floor.map.roomAt(it.location) == beyond }, { beyond in floor.map.opened })
            } finally { floor.leave(b, false); floor.leave(a, false) }
        } }
    }

    /** Both click the shut door at once: the first shows the room, and the second goes in only by a click of their own after it. */
    @Test fun aRoomShownByAnotherTakesASecondClick() = pair("race", far = false) { a, b, click, inside, open ->
        click(a); click(b)
        TestUtils.advanceTicks(5, false)
        assertTrue(open(), "the door stayed shut")
        assertFalse(inside(a), "the opener went in on the click that showed the room")
        assertFalse(inside(b), "the second member was taken into the room by a click on its shut door")
        click(b); TestUtils.advanceTicks(5, false)
        assertTrue(inside(b), "a new click does not go in")
        click(a); TestUtils.advanceTicks(5, false)
        assertTrue(inside(a), "the opener's next click does not go in")
    }

    /** The same for a member still walking to the door as it is opened. */
    @Test fun aRoomShownWhileWalkingToItsDoorTakesAnotherClick() = pair("walk", far = true) { a, b, click, inside, open ->
        click(b); click(a)
        TestUtils.advanceTicks(1, false)
        assertTrue(open(), "the door stayed shut")
        TestUtils.advanceTicks(15, false)
        assertFalse(inside(b), "the walk to the shut door went on into the room")
        click(b); TestUtils.advanceTicks(5, false)
        assertTrue(inside(b), "a new click does not go in")
    }

    /** A click sent before the opened room could be seen counts as one on the shut door; the opener's own next click goes in. */
    @Test fun aClickBeforeTheRoomIsSeenDoesNotGoIn() = pair("late", far = false) { a, b, click, inside, open ->
        click(a)
        for (i in 1..5) { if (open()) break; TestUtils.advanceTicks(1, false) }
        assertTrue(open(), "the door stayed shut")
        click(a); click(b)
        TestUtils.advanceTicks(5, false)
        assertTrue(inside(a), "the opener's next click does not go in")
        assertFalse(inside(b), "a click made as the room was shown went in")
    }

    @Test fun aPlainDoorOpens() = opens("plain", { it == Door.Open })

    @Test fun aCompanionOnlyFetchesKeysThePartyHasRevealed() {
        TestUtils.getMockPlayer("dg-lead").use { p ->
            TestUtils.getMockPlayer("dg-scout", isBot = true).use { bot ->
                for (seed in 1L..20L) {
                    val floor = Dungeon(DungeonSettings(1, 6, DungeonSize.MEDIUM, 2), listOf(p, bot), seed)
                    floor.start()
                    try {
                        TestUtils.advanceTicks(2, false)
                        val beyond = floor.layout.rooms.firstOrNull {
                            val lock = floor.layout.doors[it] as? Door.Key
                            lock != null && lock.keyRoom != floor.layout.start && lock.keyRoom != floor.layout.parent[it]
                        } ?: continue
                        val key = floor.layout.doors.getValue(beyond) as Door.Key
                        val room = floor.layout.parent[beyond]
                        val side = Side.values().first { floor.layout.neighbour(room, it) == beyond }
                        floor.open(room)
                        if (floor.puzzles[room]?.solved == false) continue
                        p.location = floor.keyTile(room)
                        bot.location = p.location
                        val door = requireNotNull(floor.door(room, side))
                        floor.use(p, room, side, door)
                        assertNull(floor.helpFor(bot))
                        assertFalse(key.keyRoom in floor.map.opened)
                        floor.layout.pathTo(key.keyRoom).forEach { floor.open(it) }
                        floor.use(p, room, side, door)
                        val h = requireNotNull(floor.helpFor(bot))
                        assertEquals(key.keyRoom, h.destination)
                        val item = requireNotNull(h.key)
                        assertEquals(key.obj, item.id)
                        assertTrue(floor.keys.isEmpty())
                        bot.location = item.location
                        floor.takeKey(bot, item)
                        assertNull(floor.helpFor(bot))
                        assertTrue(key.obj in floor.keys)
                        assertFalse(beyond in floor.map.opened)
                        return
                    } finally { floor.leave(bot, false); floor.leave(p, false) }
                }
                fail<Unit>("No separate key room in the fixtures")
            }
        }
    }

    @Test fun aKeyDoorOpensWithThePartysKey() = opens("key", { it is Door.Key }) { _, d, _, beyond -> d.keys += (d.layout.doors.getValue(beyond) as Door.Key).obj }

    @Test fun aGuardianDoorOpensWithItsGuardiansDead() = opens("guardian", { it == Door.Guardian }) { _, d, room, _ ->
        d.guards[room]?.forEach { it.skills.lifepoints = 0 }
    }

    @Test fun aSkillDoorOpensAtItsLevel() = opens("skill", { it is Door.Skill && SkillDoor.of(it.skill) != null }) { p, _, _, _ ->
        for (s in 0 until 25) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        for (tool in listOf(1265, 1351, 590, 2347, 946, 229)) p.inventory.add(Item(tool)) // pickaxe, hatchet, tinderbox, hammer, knife, vial
    }

    /** The dice told: 0 fails a door of one's own level, 99 never does. */
    private class Dice(val roll: Int) : kotlin.random.Random() { override fun nextBits(bitCount: Int) = 0; override fun nextInt(until: Int) = roll }

    /** Every skill door, tried by a player on either of its tiles: what it plays is in the cache; failed, it stands and hurts; opened, it is open or gone once it has played. */
    @Test fun everySkillDoorPlaysItsOwnOpeningAndFailure() {
        val p = TestUtils.getMockPlayer("dg-moves")
        val floor = Dungeon(DungeonSettings(60, 6, DungeonSize.MEDIUM, 1), listOf(p), 5L).also { it.start() }
        try {
            TestUtils.advanceTicks(2, false)
            for (s in 0 until 25) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
            for (tool in listOf(1265, 1351, 590, 2347, 946, 229)) p.inventory.add(Item(tool))
            // before a tile with nothing on it
            val at = (3..12).flatMap { x -> (3..12).map { y -> floor.map.tile(floor.layout.start, x, y) } }.first { l ->
                (-1..0).all { dx -> (0..1).all { dy -> RegionManager.getObject(l.x + dx, l.y + dy, l.z, -1, 10) == null && !Bosses.blocked(l.transform(dx, dy, 0)) } } }
            fun there() = RegionManager.getObject(at.x - 1, at.y, at.z, -1, 10)
            for (kind in SkillDoor.values()) for (failed in listOf(true, false)) {
                val m = kind.moves
                for (id in listOf(m.open, m.fail, m.doorOpen, m.doorFail).filter { it != -1 }) assertTrue(Moves.ticks(Moves.seq(id)) in 1..8, "$kind seq $id takes ${Moves.ticks(Moves.seq(id))}")
                for (id in listOf(m.spot, m.failSpot).filter { it != -1 }) assertTrue(Moves.spot(id) >= 0)
                val obstacle = Scenery(Dg.loc(kind.closed), at.transform(-1, 0, 0), 10, 0)
                core.game.node.scenery.SceneryBuilder.add(obstacle)
                p.properties.teleportLocation = at; TestUtils.advanceTicks(1, false)
                p.skills.lifepoints = 99
                var ticks = 0
                val xp = p.skills.getExperience(kind.skill)
                assertEquals(!failed, SkillDoor.open(p, Door.Skill(kind.skill, 99), obstacle, Dice(if (failed) 0 else 99)) { ticks = it })
                assertTrue(ticks in 2..8, "$kind takes $ticks")
                assertTrue(p.locks.isMovementLocked, "$kind: not held")
                TestUtils.advanceTicks(ticks - 1, false)
                assertEquals(obstacle.id, there()?.id, "$kind went before it had played")
                TestUtils.advanceTicks(3, false)
                assertFalse(p.locks.isMovementLocked, "$kind: still held")
                if (failed) {
                    assertTrue(p.skills.lifepoints in (if (kind == SkillDoor.DARK_SPIRIT) 60..70 else 85..95), "$kind left ${p.skills.lifepoints}")
                    assertEquals(obstacle.id, there()?.id, "$kind failed and gone")
                    core.game.node.scenery.SceneryBuilder.remove(obstacle)
                } else {
                    assertTrue(p.skills.getExperience(kind.skill) > xp || kind.skill == Skills.PRAYER || p.skills.getExperience(kind.skill) >= 200_000_000, "$kind gave no XP")
                    val now = there()
                    assertEquals(kind.opened?.let { Dg.loc(it) }, now?.id, "$kind opened")
                    now?.let { core.game.node.scenery.SceneryBuilder.remove(it) }
                }
            }
        } finally { floor.leave(p, false); p.close() }
    }

    /** The bar of a door is taken towards the door's middle, whichever of its two tiles the player stands before. */
    @Test fun theBarIsTakenAtTheMiddleOfTheDoor() {
        val o = core.game.world.map.Location.create(3200, 3200, 0)
        val bar = Dg.loc(SkillDoor.BARRED_DOOR.closed)
        for (rot in 0..3) {
            val door = Scenery(bar, o, 10, rot)
            val upright = rot and 1 == 0 // two tiles north and south, or east and west
            for (n in 0..1) for (back in listOf(false, true)) {
                val at = if (upright) o.transform(if (back) -1 else 1, n, 0) else o.transform(n, if (back) -1 else 1, 0)
                val (dx, dy) = SkillDoor.facing(at, door)
                assertEquals(if (upright) (if (back) 1 else -1) to 0 else 0 to (if (back) 1 else -1), dx to dy, "rotation $rot from $at")
                val other = if (upright) 0 to (if (n == 0) 1 else -1) else (if (n == 0) 1 else -1) to 0
                assertEquals(other == (-dy to dx), SkillDoor.middleOnLeft(at, door, dx, dy), "rotation $rot from $at")
            }
        }
    }

    /** A dark spirit: examined, it tells the level; failed, it stays and takes a third of your life; exorcised, it is gone before the room beyond shows. */
    @Test fun aDarkSpiritIsExorcised() {
        val spirit = SkillDoor.DARK_SPIRIT
        for (seed in 1L..300L) {
            val p = TestUtils.getMockPlayer("dg-spirit-$seed")
            var d: Dungeon? = null
            try {
                val floor = Dungeon(DungeonSettings(1, 6, DungeonSize.MEDIUM, 1), listOf(p), seed).also { it.start() }
                d = floor
                val beyond = floor.layout.rooms.firstOrNull { (floor.layout.doors[it] as? Door.Skill)?.skill == spirit.skill } ?: continue
                val door = floor.layout.doors.getValue(beyond) as Door.Skill
                val room = floor.layout.parent[beyond]
                val side = Side.values().first { floor.layout.neighbour(room, it) == beyond }
                floor.open(room)
                TestUtils.advanceTicks(2, false)
                p.properties.teleportLocation = floor.keyTile(room); TestUtils.advanceTicks(1, false)
                val front = doors(floor.front(room, side)).single()
                assertEquals("A dark spirit is blocking your path. (Prayer level ${door.level})", SkillDoor.examine(p, front.id))
                p.skills.setStaticLevel(spirit.skill, 99); p.skills.setLevel(spirit.skill, 99)
                p.skills.setStaticLevel(3, 90); p.skills.lifepoints = 90
                val own = Door.Skill(spirit.skill, 99)
                assertFalse(SkillDoor.open(p, own, front, Dice(0)))
                TestUtils.advanceTicks(3, false)
                assertTrue(p.skills.lifepoints in 58..62, "a third of 90 lost: ${p.skills.lifepoints} left")
                assertEquals(front, doors(floor.front(room, side)).single())
                val option = front.definition.options.first { it != null }
                assertEquals("Exorcise", option)
                val xp = p.skills.getExperience(spirit.skill)
                for (i in 1..20) { // it can fail at its level
                    p.skills.lifepoints = 90
                    if (beyond !in floor.unlocked) InteractionListeners.run(front.id, IntType.SCENERY, option, p, front)
                    TestUtils.advanceTicks(1, false)
                    if (beyond in floor.unlocked && beyond !in floor.map.opened) assertTrue(p.skills.getExperience(spirit.skill) > xp)
                    TestUtils.advanceTicks(6, false)
                    if (beyond in floor.map.opened) break
                }
                assertTrue(beyond in floor.map.opened, "the room beyond never showed")
                assertEquals(emptyList<Scenery>(), doors(floor.front(room, side)), "the spirit is still there")
                return
            } finally { d?.leave(p, false); p.close() }
        }
        fail<Unit>("no seed in 300 has a dark spirit")
    }

    @Test fun aCompanionReturnsTheSharedToolWhenTheLeaderLeaves() = toolTrip(cancel = true)

    @Test fun aCompanionBringsTheSharedToolAndUsesItAtTheDoor() = toolTrip(cancel = false)

    private fun toolTrip(cancel: Boolean) {
        TestUtils.getMockPlayer("dg-tools").use { p ->
            TestUtils.getMockPlayer("dg-runner", isBot = true).use { runner ->
                for (seed in 1L..40L) {
                    val d = Dungeon(DungeonSettings(1, 6, DungeonSize.MEDIUM, 2), listOf(p, runner), seed)
                    d.start()
                    try {
                        TestUtils.advanceTicks(2, false)
                        val beyond = d.layout.rooms.firstOrNull {
                            val lock = d.layout.doors[it] as? Door.Skill
                            lock != null && SkillDoor.of(lock.skill)?.tool in listOf("pickaxe", "hatchet")
                        } ?: continue
                        val room = d.layout.parent[beyond]
                        val side = Side.values().first { d.layout.neighbour(room, it) == beyond }
                        d.layout.pathTo(room).forEach { d.open(it) }
                        if (d.puzzles[room]?.solved == false) continue
                        p.location = d.front(room, side)
                        runner.location = p.location
                        p.inventory.clear()
                        runner.inventory.clear()
                        val skill = (d.layout.doors.getValue(beyond) as Door.Skill).skill
                        runner.skills.setStaticLevel(skill, 120)
                        runner.skills.setLevel(skill, 120)
                        d.use(p, room, side, requireNotNull(d.door(room, side)))
                        val h = requireNotNull(d.helpFor(runner)) { "no errand for seed $seed" }
                        val tool = requireNotNull(h.tool)
                        assertEquals(d.layout.start, h.destination)
                        assertFalse(runner.inventory.contains(tool.id, 1))
                        runner.location = tool.location.transform(0, -1, 0)
                        d.collectTool(runner, h)
                        assertTrue(runner.inventory.contains(tool.id, 1))
                        assertEquals(room, h.destination)
                        runner.location = p.location
                        if (cancel) d.leave(p, false) else { d.tryObstacle(runner, h); TestUtils.advanceTicks(10, false) }
                        assertNull(d.helpFor(runner))
                        assertFalse(runner.inventory.contains(tool.id, 1))
                        val back = core.game.node.item.GroundItemManager.get(tool.id, runner.location, runner)
                        assertTrue(back != null && back.forceVisible)
                        assertEquals(!cancel, beyond in d.map.opened)
                        return
                    } finally {
                        d.leave(runner, false)
                        d.leave(p, false)
                    }
                }
                error("No tool door on the test floors")
            }
        }
    }

    @Test fun companionsWaitBesideTheLeaderAtTheBossDoor() {
        TestUtils.getMockPlayer("dg-rally").use { leader ->
            TestUtils.getMockPlayer("dg-left", isBot = true).use { left ->
                TestUtils.getMockPlayer("dg-right", isBot = true).use { right ->
                    val d = Dungeon(DungeonSettings(1, 1, DungeonSize.SMALL, 3), listOf(leader, left, right), 17L)
                    d.start()
                    try {
                        TestUtils.advanceTicks(2, false)
                        val room = d.layout.parent[d.layout.boss]
                        d.layout.pathTo(room).forEach { d.open(it) }
                        val side = Side.values().first { d.layout.neighbour(room, it) == d.layout.boss }
                        for (p in d.players) p.location = d.map.roomBase(room).transform(7, 7, 0)
                        assertNull(DaemonheimBots.regroupTile(d, leader, left))
                        leader.location = d.front(room, side)
                        val a = requireNotNull(DaemonheimBots.regroupTile(d, leader, left))
                        val b = requireNotNull(DaemonheimBots.regroupTile(d, leader, right))
                        assertTrue(a != b && a != leader.location && b != leader.location)
                        assertEquals(room, d.map.roomAt(a))
                        assertEquals(room, d.map.roomAt(b))
                        assertFalse(d.layout.boss in d.map.opened)
                        d.open(d.layout.boss)
                        assertNull(DaemonheimBots.regroupTile(d, leader, right))
                    } finally { d.leave(right, false); d.leave(left, false); d.leave(leader, false) }
                }
            }
        }
    }

    /**
     * Whatever the companions' levels, on floors of every theme and size: nothing on the way to the boss or a key asks a skill
     * the people there lack (no skill door stands on it, and no puzzle on it is past them), and no trade door is made to a
     * companion's level.
     */
    @Test fun noCompanionsLevelShutsAFloorToItsPeople() {
        TestUtils.getMockPlayer("dg-weak").use { p -> TestUtils.getMockPlayer("dg-strong", isBot = true).use { bot ->
            for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 20 + s); bot.skills.setStaticLevel(s, 99) }
            val party = listOf(p, bot)
            var doors = 0; var puzzles = 0
            fun onTheWay(l: DungeonLayout) = l.criticalPath.toSet() + l.doors.values.filterIsInstance<Door.Key>().flatMap { l.pathTo(it.keyRoom) }
            for (floor in listOf(1, 12, 18, 36, 48)) for (size in DungeonSize.values()) for (seed in 0L until 200L) {
                val l = DungeonGenerator.generate(Floors.rules(DungeonSettings(floor, 6, size, 2)) { Dungeon.best(party, it) }, seed)
                assertTrue(onTheWay(l).none { l.doors[it] is Door.Skill }, "floor $floor $size $seed")
                for (d in l.doors.values) if (d is Door.Skill) {
                    doors++
                    val opener = if (d.skill <= Skills.MAGIC) bot else p
                    assertTrue(d.level <= getStatLevel(opener, d.skill) + 20, "$d")
                }
            }
            for (seed in 1L..12L) {
                val d = Dungeon(DungeonSettings(1, 6, DungeonSize.MEDIUM, 2), party, seed)
                try {
                    val way = onTheWay(d.layout)
                    for (room in d.layout.rooms) if (d.layout.role[room] == RoomRole.PUZZLE && room in way) {
                        puzzles++
                        val z = object : PuzzleRoom(d, room) { override val solvedMessage = ""; override fun start() {} }
                        for (s in 0 until Skills.NUM_SKILLS) assertTrue(z.level(s) <= getStatLevel(p, s), "a puzzle asks ${z.level(s)} ${Skills.SKILL_NAME[s]} of one with ${getStatLevel(p, s)}")
                    }
                } finally { d.leave(bot, false); d.leave(p, false) }
            }
            assertTrue(doors > 1000 && puzzles > 12, "$doors doors, $puzzles puzzles")
        } }
    }

    @Test fun theBossDoorOpens() = opens("boss", { it == Door.Boss })

    /** Seen in game on floor 60: burning flammable debris took away the floor's decoration on its tile and left the debris. */
    @Test fun aSkillDoorsObstacleGoesNotTheFloorUnderIt() {
        for (seed in 1L..60L) {
            val p = TestUtils.getMockPlayer("dg-under-$seed")
            var d: Dungeon? = null
            try {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                val floor = Dungeon(DungeonSettings(60, 6, DungeonSize.MEDIUM, 1), listOf(p), seed).also { it.start() }
                d = floor
                TestUtils.advanceTicks(2, false)
                for (beyond in floor.layout.rooms.filter { it != floor.layout.start }) {
                    val door = floor.layout.doors[beyond] as? Door.Skill ?: continue
                    if (SkillDoor.of(door.skill)?.opened != null) continue // these turn the door itself
                    val room = floor.layout.parent[beyond]
                    val side = Side.values().first { floor.layout.neighbour(room, it) == beyond }
                    floor.open(room)
                    val at = floor.front(room, side)
                    val under = RegionManager.getObject(at) ?: continue
                    if (under.type == 10) continue // nothing beneath the obstacle here
                    val obstacle = doors(at).single()
                    for (s in 0 until 25) { p.skills.setStaticLevel(s, 120); p.skills.setLevel(s, 120) }
                    for (tool in listOf(1265, 1351, 590, 2347, 946, 229)) p.inventory.add(Item(tool))
                    p.properties.teleportLocation = floor.keyTile(room); TestUtils.advanceTicks(1, false)
                    val option = obstacle.definition.options.first { it != null }
                    InteractionListeners.run(obstacle.id, IntType.SCENERY, option, p, obstacle)
                    TestUtils.advanceTicks(20, false)
                    assertEquals(emptyList<Scenery>(), doors(at), "${obstacle.name} cleared")
                    assertEquals(under, RegionManager.getObject(at.x, at.y, at.z, under.id, under.type), "the ${under.type} beneath it kept")
                    return
                }
            } finally { d?.leave(p, false); p.close() }
        }
        fail<Unit>("no seed in 60 has a skill door's obstacle over a floor decoration")
    }
}
