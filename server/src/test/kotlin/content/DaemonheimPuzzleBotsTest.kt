package content

import TestUtils
import content.minigame.dungeoneering.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.MinigameBotsTicker
import platform.bots.minigames.daemonheim.DaemonheimBots
import platform.bots.minigames.daemonheim.DungeonWays

/**
 * Daemonheim's companions in its puzzle rooms: each puzzle worked beside a person who only looks on, then every door on walked
 * to and back. `-Dsweep=1` plays every template of every theme, `-Dsweep.puzzle=` those named; the gate one room of each puzzle.
 */
class DaemonheimPuzzleBotsTest {
    companion object {
        init {
            Sweep.boot()
            KinshipListeners().defineListeners(); DgSpellbook.Spells().defineListeners()
            ClassScanner.loadContentInterface(MinigameBotsTicker())
        }
        /** A person's part: the first lever, a pad before the statues; and rooms that are fights, as their bots' tests have them. */
        private val PEOPLES = setOf(Puzzle.LEVERS, Puzzle.FOLLOW_THE_LEADER, Puzzle.MONOLITH, Puzzle.GHOSTS, Puzzle.MERCENARY_LEADER, Puzzle.RAMOKEE_FAMILIARS)
        private val DEPTH = mapOf(Theme.FROZEN to 1, Theme.ABANDONED to 12, Theme.FURNISHED to 18, Theme.OCCULT to 36, Theme.WARPED to 48)
        const val LONG = 4000
        /** Puzzles of several trades, which companions share: with `-Dsweep.shared=1` each has only every third trade. */
        private val SHARED = setOf(Puzzle.COLOURED_RECESS, Puzzle.THREE_STATUE_WEAPON, Puzzle.TEN_STATUE_WEAPON, Puzzle.MAGICAL_CONSTRUCT, Puzzle.GRAPPLE_TIGHTROPE,
            Puzzle.WINCH_BRIDGE, Puzzle.UNHAPPY_GHOST, Puzzle.STATUE_BRIDGE, Puzzle.KEYSTONE_BRIDGE, Puzzle.POLTERGEIST, Puzzle.FREMENNIK_CAMP)
        private val shared = Integer.getInteger("sweep.shared", 0) > 0
    }

    @AfterEach fun off() { MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear(); DaemonheimBots.clear() }

    private fun settle(p: Player) {
        for (q in Repository.players.toList()) q?.let { RegionManager.forId(it.location.regionId).flagActive(); it.skills.lifepoints = it.skills.maximumLifepoints }
        TestUtils.advanceTicks(1, false)
        p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
    }

    private fun skilled(p: Player, level: Int) { for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, level); p.skills.setLevel(s, level) }; p.skills.updateCombatLevel() }

    @Test fun companions_work_every_puzzle_and_cross_its_room() {
        val only = System.getProperty("sweep.puzzle")?.split(',')
        val all = Rooms.all.filter { it.kind == RoomKind.PUZZLE && Puzzle.of(it) != null && Puzzle.of(it) !in PEOPLES && (only == null || Puzzle.of(it)!!.name in only) && (!shared || Puzzle.of(it) in SHARED) }
        val rooms = if (Sweep.full > 0) all.filterIndexed { i, _ -> Sweep.takes(i) } else all.filter { it.doors.size == 4 }.groupBy { Puzzle.of(it) }.values.map { l -> l[l.size / 2] }
        val broken = ArrayList<String>()
        for ((i, t) in rooms.withIndex()) play(t, i, broken)
        assertTrue(broken.isEmpty()) { "${broken.size} of ${rooms.size} rooms:\n${broken.joinToString("\n")}" }
    }

    private fun entry(l: DungeonLayout, r: Int) = Side.values().first { l.neighbour(r, it) == l.parent[r] }

    fun play(t: RoomTemplate, i: Int, broken: MutableList<String>) {
        val z = Puzzle.of(t)!!
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys + listOf("bh_crowd", "clanwars_crowd", "tb")) MinigameBots.countOverride[k] = 0
        val p = TestUtils.getMockPlayer("dgpz-$i")
        p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
        skilled(p, 80)
        p.location = Location.create(3449, 3732, 0)
        val bots = (0 until 3).map { DaemonheimBots.spawn(p.location.transform(it - 1, 1, 0)) }
        bots.forEach { skilled(it.player, 80) }
        if (shared) bots.forEachIndexed { k, b -> for (skill in listOf(Skills.PRAYER, Skills.MAGIC) + (7 until Skills.NUM_SKILLS)) if (skill % 3 != k && skill != Skills.AGILITY) { b.player.skills.setStaticLevel(skill, 1); b.player.skills.setLevel(skill, 1) } }
        val s = DungeonSettings(DEPTH.getValue(t.theme), 6, DungeonSize.SMALL, 4)
        var d: Dungeon? = null
        val name = "$z ${t.theme} ${t.x},${t.y} ${t.doors.joinToString("") { it.name.take(1) }}"
        try {
            for (seed in i * 50L until i * 50L + 4000) {
                val layout = DungeonGenerator.generate(Floors.rules(s) { 80 }, seed)
                val room = layout.rooms.firstOrNull { r -> layout.role[r] == RoomRole.PUZZLE && layout.pathTo(r).none { it != r && layout.role[it] == RoomRole.PUZZLE } /* their bridges would stand unbuilt on the way to the Smuggler */ && t.turnsFor(layout.sides(r), entry(layout, r)) != null } ?: continue
                d = Dungeon(s, listOf(p) + bots.map { it.player }, seed)
                @Suppress("UNCHECKED_CAST")
                (d.plan as MutableMap<Int, Placed>)[room] = Placed(t, t.turnsFor(layout.sides(room), entry(layout, room))!!)
                break
            }
            val floor = d ?: run { broken += "$name: no floor for it"; return }
            val room = floor.layout.rooms.first { floor.plan.getValue(it).template === t }
            floor.start(); repeat(3) { settle(p) }
            for (r in floor.layout.pathTo(room)) if (r != floor.layout.start) { floor.unlocked += r; floor.open(r); floor.entered += r; if (r != room) floor.puzzles[r]?.solve(); floor.guards[r].orEmpty().toList().forEach { it.clear() } }
            val puzzle = floor.puzzles.getValue(room)
            val home = floor.front(room, entry(floor.layout, room))
            p.location = home; bots.forEach { it.player.location = home; it.player.walkingQueue.reset() }
            // the maze's pads ask for everyone
            (puzzle as? PortalMaze)?.let { m -> p.location = puzzle.tile(m.pads[0].first, m.pads[0].second) }
            var n = 0; val seen = LinkedHashSet<String>()
            while (!puzzle.solved && n++ < LONG) { settle(p); bots.forEach { b -> seen += "${b.task}@${puzzle.local(b.player.location)}" } }
            if (!puzzle.solved) { broken += "$name: not solved: ${bots.map { b -> "${b.task} in ${floor.map.roomAt(b.player.location)} at ${puzzle.local(b.player.location)} ${b.player.inventory.toArray().filterNotNull().map { it.name }}" }} ${seen.toList().takeLast(12)}"; return }
            println("DGPZ $name solved in $n")
            if (shared) return // a bridge may be made by one and crossed by another's skill
            if (!cross(p, bots[0], bots, floor, room, home, name, broken)) return
        } catch (e: Throwable) { broken += "$name: $e at ${e.stackTrace.filter { "daemonheim" in it.className || "dungeoneering" in it.className || "PuzzleBots" in it.className }.take(4)}" }
        finally {
            bots.forEach { b -> d?.let { if (b.player in it.players) it.leave(b.player, false) }; DaemonheimBots.despawn(b) }
            d?.let { if (p in it.players) it.leave(p, false) }; Parties.leave(p); p.close()
        }
    }

    /** [bot] to each door on of the solved room, and back to the way in. */
    private fun cross(p: Player, bot: MinigameBot, bots: List<MinigameBot>, d: Dungeon, room: Int, home: Location, name: String, broken: MutableList<String>): Boolean {
        fun goes(to: Location, near: Int): Boolean {
            repeat(1200) {
                bots.forEach { it.nextAct = core.api.getWorldTicks() + 50 }
                settle(p)
                if (bot.busy()) return@repeat
                if (DungeonWays.there(bot, d, room, to, near)) return true
                DungeonWays.go(bot, d, room, to)
            }
            return false
        }
        val puzzle = d.puzzles.getValue(room)
        repeat(20) { bots.forEach { it.nextAct = core.api.getWorldTicks() + 50 }; settle(p) } // whatever it was at is over
        bot.player.location = home; bot.player.walkingQueue.reset(); settle(p)
        for (side in Side.values()) {
            val beyond = d.layout.neighbour(room, side)
            if (beyond < 0 || beyond !in d.layout.rooms || d.layout.parent[beyond] != room) continue
            for ((to, what) in listOf(d.front(room, side) to "the door $side", home to "the way in from $side")) {
                if (!goes(to, 1)) { broken += "$name: no way to $what from ${puzzle.local(bot.player.location)} to ${puzzle.local(to)}"; return false }
            }
        }
        return true
    }
}
