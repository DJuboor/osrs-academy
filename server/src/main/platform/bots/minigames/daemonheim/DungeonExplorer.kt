package platform.bots.minigames.daemonheim

import content.minigame.dungeoneering.CollapsingRoom
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.Door
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonListeners
import content.minigame.dungeoneering.FightRoom
import content.minigame.dungeoneering.FlipTilesPuzzle
import content.minigame.dungeoneering.FremennikCamp
import content.minigame.dungeoneering.GatherTool
import content.minigame.dungeoneering.LeverPuzzle
import content.minigame.dungeoneering.Monolith
import content.minigame.dungeoneering.PuzzleRoom
import content.minigame.dungeoneering.ReturnTheFlow
import content.minigame.dungeoneering.Side
import content.minigame.dungeoneering.SkillDoor
import content.minigame.dungeoneering.StartRoom
import content.minigame.dungeoneering.Supplies
import core.api.getDynLevel
import core.api.getStatLevel
import core.api.inInventory
import core.game.node.Node
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import platform.bots.minigames.MinigameBot

/**
 * What a companion does on a floor of its own accord, while nobody needs it ([DaemonheimBots] calls it to a boss, to a
 * fight going badly and to a door the leader tried first): it looks into rooms, fetches keys, opens the doors its keys, its
 * skills and a cleared room allow, brings a tool a door asks for from the start room, and works the puzzles below. Only
 * what the party can see counts: rooms already opened, keys lying in them. It never opens the boss's door, and it goes no
 * further from the person than its [leash]. Each job has as many hands as it needs ([Kind.hands]), so companions spread out.
 *
 * Puzzles it works: the fallen rocks, the Fremennik camp, the broken channels, the flip tiles, the monolith with someone
 * beside it, and the levers once a person is there to pull the first. The rest are left to people.
 */
internal object DungeonExplorer {
    enum class Kind(val hands: Int) { KEY(1), ROOM(2), DOOR(1), TOOL(1), PUZZLE(2) }

    /** A job in [room]: a door's or a tool's is for the room [beyond]. */
    class Goal(val kind: Kind, val room: Int, val beyond: Int = -1, val item: GroundItem? = null, val tries: Int = 12) {
        val id = "$kind $room $beyond"
    }

    private class State(val dungeon: Dungeon, var pause: Int) {
        var goal: Goal? = null
        var tried = 0
        /** Jobs given up, and until when. */
        val skip = HashMap<String, Int>()
    }

    private const val STATE = "dg:explore"
    /** Ticks at the start of a floor before a companion goes its own way, between two jobs, and before one given up is tried again (ours). */
    private val FIRST = 15..35
    private val PAUSE = 4..14
    private const val AGAIN = 200
    /** Rooms from the person a companion goes: the one who keeps them company, a lone one, and the rest (ours). */
    private const val CLOSE = 1
    private const val FAR = 3

    private val now get() = core.api.getWorldTicks()
    private fun state(bot: MinigameBot, d: Dungeon): State = (bot.memory[STATE] as? State)?.takeIf { it.dungeon === d } ?: State(d, now + FIRST.random()).also { bot.memory[STATE] = it }

    /** What [bot] is at, for the others and for tests. */
    fun goal(bot: MinigameBot): Goal? = (bot.memory[STATE] as? State)?.goal
    fun drop(bot: MinigameBot) { (bot.memory[STATE] as? State)?.goal = null }

    /** Rooms between [a] and [b] along the floor's tree. */
    fun hops(d: Dungeon, a: Int, b: Int): Int {
        val x = d.layout.pathTo(a); val y = d.layout.pathTo(b)
        val shared = x.zip(y).count { it.first == it.second }
        return x.size + y.size - 2 * shared
    }

    /** How far [p] may be from the person: with three companions or more, one of them stays close. */
    fun leash(d: Dungeon, p: Player): Int {
        val bots = d.players.filter { it.isArtificial }
        return if (bots.size == 1 || bots.size > 2 && bots.first() === p) CLOSE else FAR
    }

    /**
     * [bot]'s next step at its own work from room [mine], the person in [his]: true if it has something to do, or stands a
     * moment before the next thing. [travel] takes it a room nearer another, or says there is no way.
     */
    fun act(bot: MinigameBot, d: Dungeon, mine: Int, his: Int, travel: (Int) -> Boolean): Boolean {
        val p = bot.player
        val s = state(bot, d)
        val leash = leash(d, p)
        fun open(within: Int) = goals(d, p, his, within).filter { (s.skip[it.id] ?: 0) <= now }
        // with nothing left nearer, a key the way on waits for is fetched from any distance
        val all = open(leash).ifEmpty { if (leash == FAR) open(Int.MAX_VALUE).filter { it.kind == Kind.KEY } else emptyList() }
        val had = s.goal
        var g = had?.let { h -> all.firstOrNull { it.id == h.id } }
        if (g == null) {
            if (had != null) { s.goal = null; s.pause = now + PAUSE.random() }
            if (now < s.pause) return hops(d, mine, his) <= leash || all.isNotEmpty()
            val taken = DaemonheimBots.bots.filter { it !== bot && Dungeon.of(it.player) === d }.mapNotNull { goal(it)?.id }
            g = all.filter { o -> taken.count { it == o.id } < hands(d, o) }.minByOrNull { hops(d, mine, it.room) * 10 + it.kind.ordinal } ?: return false
            s.tried = 0
        }
        s.goal = g
        bot.task = says(g)
        val done = if (mine != g.room) travel(g.room) else work(bot, d, g, s)
        if (!done || s.tried > g.tries) { s.skip[g.id] = now + AGAIN; s.goal = null; s.pause = now + PAUSE.random() }
        return true
    }

    private fun hands(d: Dungeon, g: Goal) = if (g.kind == Kind.PUZZLE) when (d.puzzles[g.room]) { is LeverPuzzle -> 4; is FlipTilesPuzzle -> 1; else -> 2 } else g.kind.hands

    private fun says(g: Goal) = when (g.kind) {
        Kind.KEY -> "collecting a party key"; Kind.ROOM -> "looking into a room"; Kind.DOOR -> "opening a door"
        Kind.TOOL -> "fetching a tool for a door"; Kind.PUZZLE -> "working on a puzzle"
    }

    /** Every job on the floor [p] could do now, no more than [leash] rooms from the person in [his]. */
    fun goals(d: Dungeon, p: Player, his: Int, leash: Int): List<Goal> {
        val out = ArrayList<Goal>()
        val opened = d.map.opened.filter { it != d.layout.boss && hops(d, it, his) <= leash }
        for (r in opened) {
            val puzzle = d.puzzles[r]
            if (r !in d.entered || d.guardians(r) > 0 || puzzle is FightRoom && !puzzle.solved && puzzle.monsters.any { puzzle.alive(it) }) out += Goal(Kind.ROOM, r)
            for (key in d.layout.doors.values) if (key is Door.Key && key.keyRoom == r && key.obj !in d.keys)
                lying(d, r) { it.id == key.obj }.firstOrNull()?.let { out += Goal(Kind.KEY, r, key.obj, it) }
            if (puzzle?.solved == false) {
                if (able(p, puzzle)) out += Goal(Kind.PUZZLE, r, tries = 80)
                continue // its doors on are shut until it is solved
            }
            for (c in d.layout.rooms) {
                if (d.layout.parent[c] != r || c in d.map.opened || c == d.layout.boss) continue
                val door = d.layout.doors.getValue(c)
                val opens = c in d.unlocked || when (door) {
                    is Door.Key -> door.obj in d.keys
                    is Door.Skill -> {
                        val kind = SkillDoor.of(door.skill)
                        val able = getDynLevel(p, door.skill) >= door.level && p.skills.lifepoints * 2 > p.skills.maximumLifepoints // failing hurts
                        if (able && kind?.hasTool(p) == false) tool(d, p, kind.tool!!)?.let { out += Goal(Kind.TOOL, d.layout.start, c, it) }
                        able && kind?.hasTool(p) != false
                    }
                    else -> d.guardians(r) == 0
                }
                if (opens) out += Goal(Kind.DOOR, r, c)
            }
        }
        return out
    }

    private fun lying(d: Dungeon, room: Int, which: (GroundItem) -> Boolean): List<GroundItem> =
        GroundItemManager.getItems().filter { which(it) && it.isActive && !it.isRemoved && d.map.roomAt(it.location) == room }

    /** A tool of the start room's side tables, laid there for the party: nothing anyone dropped. */
    private fun tool(d: Dungeon, p: Player, name: String): GroundItem? {
        if (p.inventory.freeSlots() == 0) return null
        val tables = StartRoom.SIDE.map { (x, y) -> d.map.tile(d.layout.start, x, y) }
        return lying(d, d.layout.start) { it.location in tables && it.forceVisible && it.name.lowercase().endsWith(name) }.firstOrNull()
    }

    /** One step at [g] in its room; false when there is nothing more it can do there. */
    private fun work(bot: MinigameBot, d: Dungeon, g: Goal, s: State): Boolean {
        val p = bot.player
        when (g.kind) {
            Kind.ROOM -> return false // stood in it with nothing left to fight that it can get at
            Kind.KEY, Kind.TOOL -> {
                val item = g.item ?: return false
                s.tried++
                if (bot.near(item.location, 1)) bot.pickUp(item) else bot.walkTo(item.location)
            }
            Kind.DOOR -> {
                val side = Side.values().first { d.layout.neighbour(g.room, it) == g.beyond }
                val front = d.front(g.room, side)
                s.tried++
                if (!bot.near(front, 2)) { bot.walkTo(front); return true }
                // what bars the way stands before the door: a key's lock, an obstacle
                val (door, option) = listOfNotNull(RegionManager.getObject(front.x, front.y, front.z, -1, 10), d.door(g.room, side))
                    .firstNotNullOfOrNull { o -> o.definition.options.firstOrNull { it != null && it.lowercase() in DungeonListeners.DOOR_OPTIONS }?.let { o to it.lowercase() } } ?: return false
                return bot.interact(door, option)
            }
            Kind.PUZZLE -> {
                val z = d.puzzles[g.room] ?: return false
                if (z is LeverPuzzle) return levers(bot, d, z, s)
                s.tried++
                val (node, option) = next(p, z) ?: return false
                bot.closeInterfaces()
                bot.acted(LOOK.random())
                return bot.interact(node, option)
            }
        }
        return true
    }
    /** Ticks a companion looks at a puzzle between two moves, over its own reaction (ours). */
    private val LOOK = 1..4

    // ---- the puzzles ----

    private fun level(p: Player, z: PuzzleRoom, skill: Int) = maxOf(getDynLevel(p, skill), getStatLevel(p, skill)) >= z.level(skill)
    private fun has(p: Player, name: String) = inInventory(p, Supplies.byName.getValue(name))

    private fun able(p: Player, z: PuzzleRoom): Boolean = when (z) {
        is LeverPuzzle -> z.party().any { !it.isArtificial }
        is Monolith -> !z.charging && z.party().count { it !== p } > 0
        is FlipTilesPuzzle, is FremennikCamp, is CollapsingRoom, is ReturnTheFlow -> next(p, z) != null
        else -> false
    }

    /** What [p] clicks next in [z], and how; null when nothing in it is for them. */
    private fun next(p: Player, z: PuzzleRoom): Pair<Node, String>? = when (z) {
        is Monolith -> z.monolith to "activate"
        is FlipTilesPuzzle -> if (!level(p, z, Skills.RUNECRAFTING)) null else presses(z.white)?.firstOrNull()?.let { (x, y) ->
            z.tile(5 + x, 5 + y).let { l -> RegionManager.getObject(l.x, l.y, l.z, type = 22) }?.let { it to "imbue" }
        }
        is FremennikCamp -> FremennikCamp.JOBS.filter { level(p, z, it.skill) }.firstNotNullOfOrNull { job -> z.locs(job.crate).firstOrNull()?.let { job to it } }?.let { (job, crate) ->
            if (job.tool == null || has(p, job.tool)) click(crate) else if (p.inventory.freeSlots() > 0) z.scout to "talk-to" else null
        }
        is CollapsingRoom -> nearest(p, if (level(p, z, Skills.CONSTRUCTION) && has(p, "Hammer")) z.locs(CollapsingRoom.STRUT) else emptyList())
            ?: nearest(p, if (mines(p, z)) z.locs(*(CollapsingRoom.SMALL + CollapsingRoom.LARGE).toIntArray()) else emptyList())
        is ReturnTheFlow -> nearest(p, (if (level(p, z, Skills.CONSTRUCTION) && has(p, "Hammer")) z.locs(ReturnTheFlow.PILLAR_BROKEN) else emptyList()) +
            (if (mines(p, z)) z.locs(ReturnTheFlow.RUBBLE, ReturnTheFlow.RUBBLE_FLOW) else emptyList()))
        else -> null
    }

    private fun mines(p: Player, z: PuzzleRoom) = level(p, z, Skills.MINING) && GatherTool.PICKAXE.best(p) != null
    private fun click(s: Scenery): Pair<Node, String>? = s.definition.options.firstOrNull { it != null && it != "null" }?.let { s to it.lowercase() }

    /** The nearest of [all] there is a way to. */
    private fun nearest(p: Player, all: List<Scenery>): Pair<Node, String>? = all.sortedBy { it.location.getDistance(p.location) }
        .firstOrNull { s -> Pathfinder.find(p.location, s).let { it.isSuccessful && !it.isMoveNear } }?.let(::click)

    /** Each companion by a lever of its own; once a person has pulled the first, all of them. */
    private fun levers(bot: MinigameBot, d: Dungeon, z: LeverPuzzle, s: State): Boolean {
        val up = z.locs(LeverPuzzle.SWITCH)
        val person = z.party().firstOrNull { !it.isArtificial } ?: return false
        val hands = z.party().filter { it.isArtificial }
        // the lever nearest the person is theirs
        val mine = up.sortedByDescending { it.location.getDistance(person.location) }.let { it.getOrNull(hands.indexOf(bot.player)) ?: it.firstOrNull() } ?: return false
        s.tried++
        if (z.locs(LeverPuzzle.SWITCH_DOWN).isEmpty()) {
            bot.task = "standing by a lever"
            if (!bot.near(mine.location, 1)) bot.walkTo(mine.location)
            bot.nextAct = now + 1 // eyes on the first lever
            return true
        }
        bot.nextAct = now + 1
        return bot.interact(up.minByOrNull { it.location.getDistance(bot.player.location) }!!, "pull")
    }

    /** The fewest tiles to imbue for one colour all over: the first row's presses set the rest. Null if imbuing alone can't. */
    internal fun presses(white: Array<BooleanArray>): List<Pair<Int, Int>>? {
        fun mask(i: Int): Int { val x = i / 5; val y = i % 5
            return listOf(x to y, x - 1 to y, x + 1 to y, x to y - 1, x to y + 1).filter { it.first in 0..4 && it.second in 0..4 }.fold(0) { m, (a, b) -> m or (1 shl (a * 5 + b)) } }
        val grid = (0 until 25).fold(0) { m, i -> if (white[i / 5][i % 5]) m or (1 shl i) else m }
        var best: List<Int>? = null
        for (want in listOf(0, (1 shl 25) - 1)) for (first in 0 until 32) {
            var g = grid xor want; val pressed = ArrayList<Int>()
            for (i in 0 until 25) if (if (i < 5) first shr i and 1 == 1 else g shr (i - 5) and 1 == 1) { g = g xor mask(i); pressed += i }
            if (g == 0 && pressed.size < (best?.size ?: 99)) best = pressed
        }
        return best?.map { it / 5 to it % 5 }
    }
}
