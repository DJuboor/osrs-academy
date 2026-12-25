package content

import MockPlayer
import TestUtils
import content.minigame.dungeoneering.*
import core.cache.def.impl.NPCDefinition
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * Rules every floor of Daemonheim keeps, checked on floors of every theme, depth, complexity, size and party: its monsters
 * and bosses are of the level it asks for, what stands in its rooms stands where a player can use it, every option
 * shown does something. The gate takes a floor of each theme; `MVN_ARGS=-Dsweep=1 deploy/ship/host-test.sh DungeonSweepTest` all.
 */
class DungeonSweepTest {
    companion object {
        init { Sweep.boot() }
        /** Shown and not built: the portal's Construction hotspots (19 July 2010). */
        private val UNBUILT = setOf(53124 to "Replace")
        /** Two of 634's Occult rooms have a wheel and an obelisk boxed in by their own walls. */
        private val BOXED = setOf(592 to 3072, 512 to 3072)
        /** The furnaces behind the wall of Kal'Ger's room, for show. */
        private val KALGERS_FORGE = 56031..56036
    }

    private fun party(n: Int, tag: String, level: Int) = (1..n).map { i ->
        TestUtils.getMockPlayer("sweep-$tag-$i").also { p ->
            p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
            for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, if (s == Skills.HITPOINTS) maxOf(10, level) else level); p.skills.setLevel(s, level) }
            p.skills.updateCombatLevel()
        }
    }

    private fun reaches(from: Location, to: Node) = Pathfinder.find(from, to).let { it.isSuccessful && !it.isMoveNear }

    @Test fun every_floor_keeps_its_rules() {
        val broken = Broken("dungeon-sweep")
        val started = System.currentTimeMillis()
        var floors = 0; var i = 0
        val depths = if (Sweep.full > 0) (1..60).toList() else listOf(1, 12, 18, 36, 48)
        for (floor in depths) for (c in if (Sweep.full > 0) listOf(1, 2, 3, 4, 5, 6) else listOf(6)) for (n in if (Sweep.full > 0) listOf(1, 3, 5) else listOf(1)) {
            for (size in Floors.sizes(n)) {
                if (if (Sweep.full == 0) size != DungeonSize.SMALL else !Sweep.takes(i++)) continue
                // a party at the floor's own level, at the least and at the most
                val level = listOf(1, (2 * floor - 1).coerceAtMost(99), 99)[(floor + c + n + size.ordinal) % 3]
                val ps = party(n, "$floor-$c-$n-$size", level)
                val d = Dungeon(DungeonSettings(floor, c, size, n), ps, floor * 1000L + c * 100 + n * 10 + size.ordinal)
                try {
                    d.start()
                    for (room in d.layout.rooms.sortedBy { d.layout.pathTo(it).size }) d.open(room)
                    check(d, broken, "floor $floor c$c $size party $n level $level")
                } catch (e: Throwable) {
                    broken.add("a floor that cannot be made: ${e.javaClass.simpleName} ${e.message?.take(80)} at ${e.stackTrace.firstOrNull { "dungeoneering" in it.className }}", "floor $floor c$c $size party $n level $level")
                } finally {
                    d.players.toList().forEach { d.leave(it, false) }
                    TestUtils.advanceTicks(5, false) // off the floor, which is then let go
                    ps.forEach { it.close() }
                }
                floors++
                if (floors % 50 == 0) { broken.write(); println("SWEEP $floors floors, ${(System.currentTimeMillis() - started) / floors} ms each") }
            }
        }
        broken.write()
        assertTrue(broken.empty) { "$floors floors:\n$broken" }
    }

    private fun check(d: Dungeon, broken: Broken, at: String) {
        for (room in d.layout.rooms) {
            val t = d.plan.getValue(room).template
            val where = "$at room $room (${d.layout.role[room]} ${Puzzle.of(t) ?: ""} ${t.x},${t.y})"
            val base = d.map.roomBase(room)
            val tiles = (0 until 16).flatMap { x -> (0 until 16).map { y -> base.transform(x, y, 0) } }
            val sides = Side.values().filter { it in d.layout.sides(room) }
            val wayIn = sides.firstOrNull { d.layout.neighbour(room, it) == d.layout.parent[room] } ?: sides.first()
            // a skill's obstacle stands before its door: the door is reached once it is cleared
            val barred = sides.filter { s -> d.layout.neighbour(room, s).let { d.layout.parent[it] == room && (d.layout.doors[it] as? Door.Skill)?.let { k -> SkillDoor.of(k.skill)?.opened == null } == true } }.map { d.doorAt(room, it) }
            val from = if (room == d.layout.start) d.home else d.front(room, wayIn)
            fun rel(l: Location) = "${l.x - base.x},${l.y - base.y}"
            val npcs = RegionManager.getLocalNPCs(base.transform(8, 8, 0), 16).filter { d.map.roomAt(it.location) == room }
            val puzzle = d.puzzles[room]

            // levels
            for (m in npcs.filterIsInstance<DungeonMonster>()) {
                val level = m.definition.combatLevel
                // a boss and what it calls are the nearest 601 has (Monsters.pick), a few of them none near a first floor's
                if (d.layout.role[room] != RoomRole.BOSS && puzzle !is SleepingGuards /* walked past */) broken.check(level <= d.monsterLevel * 9 / 4 + 3, "a monster far over its floor: ${m.name.trim()}") { "$where level $level for ${d.monsterLevel}" }
                broken.check(m.skills.maximumLifepoints > 0 || "Attack" !in Sweep.options(m.definition.options), "no life points: ${m.name.trim()}") { where }
            }

            // what stands where
            val feet = HashMap<Location, NPC>()
            for (n in npcs) {
                val size = n.size()
                for (dx in 0 until size) for (dy in 0 until size) {
                    val l = n.location.transform(dx, dy, 0)
                    feet.put(l, n)?.let { broken.add("two npcs on one tile: ${it.name} and ${n.name}", "$where ${rel(l)}") }
                    if (puzzle == null && !n.name.startsWith("Famished") /* the World-gorger's eyes, set in its walls */) broken.check(!Bosses.blocked(l), "an npc in a wall or pit: ${n.name}") { "$where ${rel(l)}" }
                    broken.check(d.map.roomAt(l) == room, "an npc out of its room: ${n.name}") { "$where ${rel(l)}" }
                }
                if (puzzle == null && n.name !in listOf("Necrolord", "Warped sphere")) broken.check(reaches(from, n), "an npc nobody can walk to: ${n.name}") { "$where ${rel(n.location)}" }
                for (o in Sweep.options(n.definition.options)) broken.check(Sweep.answered(n, o), "npc option that does nothing: ${n.name} (${n.id}) $o") { where }
            }
            // the closets' doors open, for what is in them
            tiles.mapNotNull { l -> RegionManager.getRegionChunk(l).getObjects(l.chunkOffsetX, l.chunkOffsetY).firstOrNull { it != null && it.isRenderable && it.location == l && Dg.loc601(it.id) == DungeonListeners.INNER_DOOR } }
                .forEach { DungeonListeners.swing(it) }
            if (puzzle !is Hoardstalker && puzzle !is ToxinMaze /* behind its barrier */) for (l in tiles) for (g in RegionManager.getRegionChunk(l).items.filter { it.location == l }) {
                broken.check(l == from || reaches(from, g), "an item nobody can walk to: ${g.name}") { "$where ${rel(l)}" }
            }
            val seen = HashSet<Scenery>()
            for (l in tiles) for (s in RegionManager.getRegionChunk(l).getObjects(l.chunkOffsetX, l.chunkOffsetY)) {
                if (s == null || !s.isRenderable || s.location != l || !seen.add(s)) continue
                val options = Sweep.options(s.definition.options).filter { (Dg.loc601(s.id) to it) !in UNBUILT }
                if (Dg.loc601(s.id) in KALGERS_FORGE) continue
                for (o in options) broken.check(Sweep.answered(s, o), "loc option that does nothing: ${s.name} (601's ${Dg.loc601(s.id)}) $o") { where }
                if (options.isNotEmpty() && puzzle == null && l !in barred && (t.x to t.y) !in BOXED) broken.check(reaches(from, s), "a loc nobody can walk to: ${s.name} (601's ${Dg.loc601(s.id)}) ${options.first()}") { "$where ${rel(l)} type ${s.type} rot ${s.rotation}" }
            }
        }
    }

    /** Every step of every monster and boss: life points, an attack animation, a hit that fits its level; each boss at the first floor it guards. */
    @Test fun every_monster_can_fight() {
        val broken = Broken("dungeon-monsters"); val out = StringBuilder()
        // (the guards asleep wake as brutes)
        for ((name, steps) in Monsters.byName - "Guard") for ((id, level) in steps) {
            val n = NPC(id); n.location = Location.create(3200, 3200, 0); n.initConfig()
            broken.check(n.skills.maximumLifepoints > 0, "no life points: $name") { "$id level $level" }
            broken.check((0..2).any { (n.definition.getCombatAnimation(it)?.id ?: 0) > 0 }, "no attack animation: $name") { "$id level $level" }
            broken.check((n.definition.getCombatAnimation(4)?.id ?: 0) > 0, "no death animation: $name") { "$id level $level" }
            val lp = n.skills.maximumLifepoints
            // (the Necrolord's minions have next to none: 12.5 at level 25, the wiki 2011; Lexicus's tomes one life point, 2010-05 to 2012-07)
            if (name != "Skeletal minion" && !name.startsWith("Tome of ")) broken.check(lp in level / 3..level * 4 + 20, "life points far from its level: $name") { "$id level $level: $lp" }
        }
        for (b in Boss.values()) for (c in listOf(1, 6)) for (best in listOf(3, 40, 138)) {
            val m = Monsters.level(best, DungeonSettings(b.firstFloor, c, DungeonSize.SMALL, 1))
            val id = Monsters.pick(Monsters.BOSS_NAMES.getValue(b), m * 3 / 2) ?: continue
            out.append("$b floor ${b.firstFloor} c$c best $best: asks ${m * 3 / 2}, is ${NPCDefinition.forId(id).combatLevel}\n")
        }
        java.io.File("target/dungeon-bosses.txt").writeText(out.toString())
        for ((n, s) in Monsters.byName.toSortedMap()) out.append("$n: ${s.map { it.second }}\n")
        java.io.File("target/dungeon-bosses.txt").writeText(out.toString())
        broken.write()
        assertTrue(broken.empty) { broken.toString() }
    }
}
