package content.minigame.dungeoneering

import core.api.*
import core.game.interaction.MovementPulse
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.net.packet.PacketRepository
import core.net.packet.context.PlayerContext
import core.net.packet.out.ClearMinimapFlag
import kotlin.random.Random

/**
 * Daemonheim's puzzle rooms (the wiki's Dungeoneering/puzzles, 2011-01-04 capture; README). Each puzzle has its own
 * column of template rooms, one for each set of doorways ([chunkX], the template's x / 8: rs601_cache.py's puzzle
 * squares, a fan server's table for which is which); the doorway on the template's south is the way in, the others
 * are "challenge doors" ([door]) that stay locked until the puzzle is solved. [locs] are the 601 locs a player works.
 */
enum class Puzzle(val chunkX: Int, val door: Int, val locs: List<Int>, val make: (Dungeon, Int) -> PuzzleRoom, val theme: Theme? = null) {
    ICY_PADS(22, 49335, emptyList(), ::IcyPadPuzzle, Theme.FROZEN),
    // Abandoned's in the icy pads' place (its template door is Abandoned's own)
    SEEKER_SENTINEL(22, 49337, emptyList(), ::SeekerSentinel, Theme.ABANDONED),
    // Furnished's (its template door, 49306, is Furnished's own)
    SLEEPING_GUARDS(22, 49306, emptyList(), ::SleepingGuards, Theme.FURNISHED),
    // Occult's (its template door, 54418, is Occult's own)
    COLOURED_BOOKCASES(22, 54418, ColouredBookcases.ROTATING, ::ColouredBookcases, Theme.OCCULT),
    // Warped's (its template door, 32370, is Warped's own)
    PORTAL_MAZE(22, 32370, PortalMaze.PORTALS, ::PortalMaze, Theme.WARPED),
    FLIP_TILES(24, 49644, listOf(FlipTilesPuzzle.BLACK, FlipTilesPuzzle.WHITE), ::FlipTilesPuzzle),
    LEVERS(38, 49387, listOf(LeverPuzzle.SWITCH), ::LeverPuzzle),
    TOXIN_MAZE(20, 49336, listOf(ToxinMaze.SWITCH, ToxinMaze.BARRIER, ToxinMaze.ENTRANCE, ToxinMaze.CHEST), ::ToxinMaze),
    CRYSTAL(12, 49504, CrystalPuzzle.LODESTONE_OFF, ::CrystalPuzzle),
    SLIDING_STATUES(42, 49375, emptyList(), ::SlidingStatues),
    // the template's challenge doors are the plain door
    SUSPICIOUS_GROOVES(34, Dungeon.PLAIN_DOOR, SuspiciousGrooves.GROOVES + SuspiciousGrooves.SPIKED, ::SuspiciousGrooves),
    FREMENNIK_CAMP(26, 49516, FremennikCamp.JOBS.map { it.crate }, ::FremennikCamp),
    FISHING_FERRET(32, 49564, listOf(FishingFerret.SPOT), ::FishingFerret),
    SLIDING_TILES(76, 54317, emptyList(), ::SlidingTiles),
    COLOURED_RECESS(68, 56080, listOf(ColouredRecess.SHELVES), ::ColouredRecess),
    MONOLITH(8, 49462, emptyList(), ::Monolith),
    COLLAPSING_ROOM(10, Dungeon.PLAIN_DOOR, CollapsingRoom.SMALL + CollapsingRoom.LARGE + CollapsingRoom.STRUT, ::CollapsingRoom),
    GHOSTS(14, Dungeon.GUARDIAN_DOOR, emptyList(), ::GhostsPuzzle),
    THREE_STATUE_WEAPON(16, 49650, listOf(StoneWeapons.WALL), ::ThreeStatueWeapon),
    FOLLOW_THE_LEADER(18, 49378, emptyList(), ::FollowTheLeader),
    TEN_STATUE_WEAPON(28, 49625, listOf(StoneWeapons.WALL), ::TenStatueWeapon),
    LODESTONE_POWER(30, 49574, listOf(LodestonePower.GAP, LodestonePower.LODESTONE), ::LodestonePower),
    AGILITY_MAZE(36, Dungeon.PLAIN_DOOR, listOf(AgilityMaze.GROOVES, AgilityMaze.DOOR), ::AgilityMaze),
    HUNTER_FERRET(44, 49577, listOf(HunterFerret.BRANCHES, HunterFerret.TRAP, HunterFerret.SPRUNG), ::HunterFerret),
    MAGICAL_CONSTRUCT(46, Dungeon.PLAIN_DOOR, listOf(MagicalConstruct.CRATE), ::MagicalConstruct),
    GRAPPLE_TIGHTROPE(56, Dungeon.PLAIN_DOOR, HookRoom.LOCS + GrappleTightrope.CHASM + GrappleTightrope.ROPE_LOC, ::GrappleTightrope),
    PONDSKATERS(58, 53987, emptyList(), ::Pondskaters),
    UNHAPPY_GHOST(60, 55478, listOf(UnhappyGhost.PILLAR, UnhappyGhost.POT, UnhappyGhost.BOX, UnhappyGhost.COFFIN, UnhappyGhost.COFFIN_OPEN), ::UnhappyGhost),
    PLANK_BRIDGE(62, Dungeon.PLAIN_DOOR, listOf(PlankBridge.BRIDGE, PlankBridge.CRATE), ::PlankBridge),
    STATUE_BRIDGE(64, Dungeon.PLAIN_DOOR, listOf(StatueBridge.ROCK, StatueBridge.BROKEN), ::StatueBridge),
    RETURN_THE_FLOW(66, 54106, listOf(ReturnTheFlow.PILLAR_BROKEN, ReturnTheFlow.RUBBLE, ReturnTheFlow.RUBBLE_FLOW), ::ReturnTheFlow),
    WINCH_BRIDGE(70, Dungeon.PLAIN_DOOR, HookRoom.LOCS + WinchBridge.BRIDGE + WinchBridge.WINCH, ::WinchBridge),
    MERCENARY_LEADER(72, Dungeon.GUARDIAN_DOOR, emptyList(), ::MercenaryLeader),
    RAMOKEE_FAMILIARS(74, Dungeon.GUARDIAN_DOOR, emptyList(), ::RamokeeFamiliars),
    COLOURED_FERRETS(78, 54360, emptyList(), ::ColouredFerrets),
    HOARDSTALKER(48, 49606, listOf(Hoardstalker.LOCKED_DOOR, Hoardstalker.CHEST, Hoardstalker.FOOD_BARREL), ::Hoardstalker),
    FLOWER_ROOTS(50, 56528, FlowerRoots.LOCS, ::FlowerRoots),
    POLTERGEIST(52, 54070, listOf(Poltergeist.SARCOPHAGUS, Poltergeist.PATCH, Poltergeist.CENSER, Poltergeist.CENSER_FULL), ::Poltergeist),
    KEYSTONE_BRIDGE(54, Dungeon.PLAIN_DOOR, listOf(KeystoneBridge.ROCK, KeystoneBridge.BRIDGE), ::KeystoneBridge);

    /** Whether a floor whose monsters are of [level] can have it: the ramokee familiars (51 at their weakest) and the mercenary leader
     *  come no further over their floor than a room's monsters do ([Monsters.room]). */
    fun fits(level: Int): Boolean = when (this) {
        RAMOKEE_FAMILIARS -> RamokeeFamiliars.KINDS
        MERCENARY_LEADER -> listOf(MercenaryLeader.LEADERS)
        else -> emptyList()
    }.all { ids -> ids.minOf { core.cache.def.impl.NPCDefinition.forId(Dg.npc634(it)).combatLevel } <= level * 9 / 4 }

    companion object {
        /** Every option a puzzle's locs have. */
        val OPTIONS = arrayOf("pull", "imbue", "force", "go-through", "open", "power-up", "step-onto", "cook-fish", "smith-battleaxes", "fletch-bows", "fish", "take-bottle",
            "repair", "destroy", "mine", "jump-over", "unlock", "chop", "take", "retrieve", "plunder", "smith", "grapple", "walk-the", "operate",
            "take-from", "bless-remains", "fill", "fix", "raid", "jump", "pick-up", "dismantle", "search", "harvest", "read", "inspect",
            "light", "uproot", "rotate", "enter", "investigate")

        /** Two of Frozen's grapple rooms that cannot be done as 634 has them: one's hook heads lie across the chasm, the other's wheel faces the wall. */
        private val BROKEN = setOf(448 to 4288, 448 to 4256)

        /** The puzzle a template room is built for, or null if it is none we have. */
        fun of(t: RoomTemplate): Puzzle? = if (t.kind != RoomKind.PUZZLE || (t.x to t.y) in BROKEN) null else values().firstOrNull { it.chunkX == t.x / 8 && (it.theme == null || it.theme == t.theme) }
    }
}

/** A puzzle room in play: its doors on (but the way in) open once [solved]. */
abstract class PuzzleRoom(val dungeon: Dungeon, val room: Int) {
    var solved = false; private set
    open val solvedMessage = "You hear a clunk as the doors unlock."
    protected val rnd = Random(dungeon.seed xor room.toLong() * 31)

    /** The room is built: set the puzzle up. */
    abstract fun start()

    /** [p] works one of the puzzle's locs with [option] (Puzzle.locs; a puzzle with none has nothing to work). */
    open fun use(p: Player, s: Scenery, option: String) {}

    /** The objs the room gives once and cannot be solved without: one who leaves the floor with any leaves it there ([Dungeon.leave]). */
    open val once: List<Int> get() = emptyList()

    /** What the room shows only as an animation or a graphic, in words, for an agent (DungeonMapView.read); null if nothing. */
    open fun seen(): Map<String, Any?>? = null

    fun solve() {
        if (solved) return
        solved = true
        party().forEach { sendMessage(it, solvedMessage) }
    }

    /** The party members in this room. */
    fun party(): List<Player> = dungeon.players.filter { dungeon.map.roomAt(it.location) == room }

    /** A template tile of the room (0-15, as the template has it), where it stands once turned. */
    fun tile(x: Int, y: Int) = dungeon.map.tile(room, x, y)

    /** The template tile of [l] in this room, or null. */
    fun local(l: Location): Pair<Int, Int>? {
        for (x in 0 until 16) for (y in 0 until 16) if (tile(x, y) == l) return x to y
        return null
    }

    /** 601's loc [id601] (Frozen's) in the floor's theme, as ours. */
    fun loc(id601: Int): Int = Dg.loc(id601, dungeon.theme)

    /**
     * The room's locs of any of [ids] (601's, or 634's for one 601 lacks), west to east and south to north as the template
     * has them; in any theme's look, as some template rooms hold another theme's twin (Occult's censers).
     */
    fun locs(vararg ids: Int): List<Scenery> {
        val ours = Dg.locs(ids.toList()).toList()
        return (0 until 16).flatMap { x -> (0 until 16).flatMap { y ->
            val l = tile(x, y); ours.mapNotNull { RegionManager.getObject(l.x, l.y, l.z, it) }.filter { it.location == l }
        } }
    }

    /**
     * Puts loc [id] (1 x 1) on template tile ([x], [y]) as [type], turned [rot] quarter turns as the template would have it,
     * over whatever of that type stood there.
     */
    fun place(id: Int, x: Int, y: Int, type: Int, rot: Int) {
        val l = tile(x, y)
        RegionManager.getObject(l.x, l.y, l.z, type = type)?.let { if (it.location == l) SceneryBuilder.remove(it) }
        SceneryBuilder.add(Scenery(loc(id), l, type, (rot + dungeon.plan.getValue(room).turns) and 3))
    }

    /** [p] tries a challenge door before the room is solved: true if the puzzle answered it. */
    open fun tryDoor(p: Player): Boolean = false

    /** [p] steps from [from] to [to] in the room: false stops the step (the zone's move). */
    open fun step(p: Player, from: Location, to: Location): Boolean = true

    /** [p] has the room's level in [skill] to [verb]; told what is needed if not. */
    fun can(p: Player, skill: Int, verb: String): Boolean {
        val need = level(skill)
        if (maxOf(getDynLevel(p, skill), getStatLevel(p, skill)) >= need) return true
        sendMessage(p, "You need a ${Skills.SKILL_NAME[skill].lowercase()} level of $need to $verb.")
        return false
    }

    /**
     * A try that can fail, where the wiki has one fail ("a hilarious accident" and the like): ours, 30% at the room's
     * level, 3% less for each level over it.
     */
    fun succeeds(p: Player, skill: Int): Boolean = Random.nextInt(100) >= (30 - 3 * (getDynLevel(p, skill) - level(skill))).coerceAtLeast(0)

    /** [p] carries the floor's [tool] (Supplies' name); told if not, as needed to [verb]. */
    fun has(p: Player, tool: String, verb: String): Boolean {
        if (inInventory(p, Supplies.byName.getValue(tool))) return true
        sendMessage(p, "You need a ${tool.lowercase()} to $verb.")
        return false
    }

    /** [p] carries a pickaxe they can use; told if not. Its tier's mining seq plays. */
    fun pickaxe(p: Player): Boolean {
        val t = GatherTool.PICKAXE.best(p) ?: run { sendMessage(p, "You need a pickaxe you can use to mine this."); return false }
        animate(p, Dg.seq(GatherTool.PICKAXE.seq601 + t))
        return true
    }

    private val levels = HashMap<Int, Int>()

    /** The way to the boss or to a key goes through this room: its puzzle is never past the party. */
    private val onTheWay = room in dungeon.layout.criticalPath ||
        dungeon.layout.doors.values.any { it is Door.Key && it.keyRoom != room && room in dungeon.layout.pathTo(it.keyRoom) }

    /**
     * The level a skill action of the room asks (ours: the wiki gives none): on the way to the boss or a key, the party's
     * best level less up to 10, and never over the best of those still on the floor, so the way on is never shut; off it, 30
     * to 105 (99 in Prayer, which no potion raises). The people's best: a companion works few of the puzzles, and none by a combat level.
     */
    fun level(skill: Int): Int {
        val best = Dungeon.best(Dungeon.people(dungeon.players), skill)
        val asked = levels.getOrPut(skill) { if (onTheWay) maxOf(1, best - rnd.nextInt(11)) else minOf(rnd.nextInt(30, 106), if (skill == Skills.PRAYER) 99 else 105) }
        return if (onTheWay) minOf(asked, best) else asked
    }

    private val xpGiven = HashMap<Int, Int>()

    /** XP for a skill action of the room, its first four times (ours: the level x 5 + 10). */
    fun xp(p: Player, skill: Int) {
        val n = xpGiven[skill] ?: 0
        if (n >= 4) return
        xpGiven[skill] = n + 1
        SharedXp.reward(p, skill, level(skill) * 5.0 + 10, level(skill))
    }
}

/**
 * Levers: five switches; from the first pulled, all five must be down before time runs out, or they toggle back off
 * and gas hurts those in the room (wiki). Ours (a fan server's): the time, (6 - d) + 23 / d ticks alone or (6 - d) +
 * 20 / d in a party, d the floor's difficulty capped at the party's size; the gas takes 30% of max life points.
 */
class LeverPuzzle(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "As the last lever is pulled, you hear a click. All the doors in the room are now unlocked."
    private val pulled = ArrayList<Scenery>()
    private var deadline = -1

    override fun start() {}

    override fun use(p: Player, s: Scenery, option: String) {
        p.animate(Animation(PULL))
        if (solved) { sendMessage(p, "The lever doesn't seem to respond."); return }
        if (deadline < 0) {
            val size = dungeon.players.size
            val d = minOf(dungeon.settings.difficulty, size).coerceAtLeast(1)
            deadline = GameWorld.ticks + (6 - d) + (if (size == 1) 23 else 20) / d
            GameWorld.Pulser.submit(object : Pulse(1) {
                override fun pulse(): Boolean {
                    if (solved) return true
                    if (GameWorld.ticks < deadline) return false
                    reset()
                    return true
                }
            })
        }
        val down = Scenery(loc(SWITCH_DOWN), s.location, s.type, s.rotation)
        SceneryBuilder.replace(s, down)
        pulled += down
        if (pulled.size == 5) solve()
    }

    private fun reset() {
        pulled.forEach { SceneryBuilder.replace(it, Scenery(loc(SWITCH), it.location, it.type, it.rotation)) }
        pulled.clear()
        deadline = -1
        for (p in party()) {
            sendMessage(p, "You hear a loud noise and all the switches toggle back off.")
            p.animate(Animation(GASSED))
            impact(p, p.skills.maximumLifepoints * 3 / 10)
        }
    }

    companion object {
        const val SWITCH = 49381
        const val SWITCH_DOWN = 49384
        private const val PULL = 3611
        private val GASSED get() = Dg.seq(13694)
    }
}

/**
 * Flip tiles: a five by five grid of black and white tiles; "Imbue" (Runecrafting) flips a tile and those beside it
 * north, east, south and west, "Force" (Strength) flips that one alone and hurts; all one colour solves it (wiki). Ours:
 * the grid starts from one colour with random imbues, so it can always be solved by imbuing; Force takes a fifth of
 * max life points (a fan server's).
 */
class FlipTilesPuzzle(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "You hear a click as the last tile flips. All the doors in the room are now unlocked."
    /** Each tile white, by grid x then y (template tiles 5-9 each way, where 601's grid lies in every door set). */
    val white = Array(5) { BooleanArray(5) }

    override fun start() {
        val first = rnd.nextBoolean()
        for (row in white) row.fill(first)
        repeat(6 + rnd.nextInt(6)) { flip(rnd.nextInt(5), rnd.nextInt(5), true) }
        if (done()) flip(2, 2, true)
        for (x in 0 until 5) for (y in 0 until 5) place(x, y)
    }

    /** Lays a tile as its colour, over the template's plain floor tile or the one there. */
    private fun place(x: Int, y: Int) {
        val l = tile(5 + x, 5 + y)
        val tile = Scenery(loc(if (white[x][y]) WHITE else BLACK), l, 22, 0)
        val old = RegionManager.getObject(l.x, l.y, l.z, type = 22)
        if (old != null) SceneryBuilder.replace(old, tile) else SceneryBuilder.add(tile)
    }

    /** Grid x, y of a tile's location, or null. */
    private fun at(s: Scenery): Pair<Int, Int>? {
        for (x in 0 until 5) for (y in 0 until 5) if (tile(5 + x, 5 + y) == s.location) return x to y
        return null
    }

    private fun flip(x: Int, y: Int, around: Boolean) {
        val cells = if (around) listOf(x to y, x - 1 to y, x + 1 to y, x to y - 1, x to y + 1) else listOf(x to y)
        for ((cx, cy) in cells) if (cx in 0..4 && cy in 0..4) white[cx][cy] = !white[cx][cy]
    }

    private fun done() = white.all { row -> row.all { it == white[0][0] } }

    override fun use(p: Player, s: Scenery, option: String) {
        val (x, y) = at(s) ?: return
        val imbue = option.equals("imbue", true)
        val skill = if (imbue) Skills.RUNECRAFTING else Skills.STRENGTH
        if (!can(p, skill, "${option.lowercase()} the tile")) return
        lock(p, 2)
        if (imbue) p.animate(Animation(IMBUE)) else {
            p.animate(Animation(Dg.seq(FORCE)))
            sendMessage(p, "You force the tile without changing adjacent tiles, and the released energy harms you.")
            impact(p, p.skills.maximumLifepoints / 5)
        }
        xp(p, skill)
        val before = Array(5) { white[it].clone() }
        flip(x, y, imbue)
        val flipped = (0 until 25).map { it / 5 to it % 5 }.filter { (cx, cy) -> before[cx][cy] != white[cx][cy] }
        // each flips in place, then stands as its new colour a tick on
        for ((cx, cy) in flipped) {
            val l = tile(5 + cx, 5 + cy)
            RegionManager.getObject(l.x, l.y, l.z, type = 22)?.let { animateScenery(it, Dg.seq(if (white[cx][cy]) TO_WHITE else TO_BLACK)) }
        }
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean { flipped.forEach { (cx, cy) -> place(cx, cy) }; return true }
        })
        if (done()) solve()
    }

    companion object {
        const val BLACK = 49638
        const val WHITE = 49642
        private const val IMBUE = 7660
        private const val FORCE = 13695
        // 601's flips: the fan server's yellow-to-green and green-to-yellow, 601's white and black
        private const val TO_BLACK = 13781
        private const val TO_WHITE = 13782
    }
}

/**
 * Icy pressure pad (Frozen only): the floor is a sheet of ice with four pads; a step slides you on, in any of eight
 * directions, until you land on a pad, come within a tile of an obstacle, reach snow or meet a wall; land on all four (wiki,
 * Dungeoneering/puzzles). The snow is the template's, in the corners and before each door: a live game's bot of 2011 stops
 * on it, and makes for it once the pads are down, so the ice stays slippery then too. The pads and obstacles are not in the
 * template, so ours: each floor's layout is drawn at random (6 to 10 of 601's barrels, chairs and crates) and kept only
 * when, sliding, every pad and doorway can be reached from wherever one can stop; a pad stays down once landed on; the
 * party's bots keep their feet once the puzzle is solved, as they cannot plan a slide.
 */
class IcyPadPuzzle(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "As the last pad sinks into the ice, you hear a click. All the doors in the room are now unlocked."
    /** Obstacles and pads by template tile (1-14 each way: the floor inside the walls). */
    val obstacles = HashSet<Pair<Int, Int>>()
    val pads = ArrayList<Pair<Int, Int>>()
    val down = BooleanArray(4)
    /** The template's snow, which stops a slide. */
    val snow = HashSet<Pair<Int, Int>>()

    override fun start() {
        locs(*SNOW).mapNotNullTo(snow) { local(it.location) }
        do layout() while (!fair())
        for (o in obstacles) SceneryBuilder.add(Scenery(loc(OBSTACLES[rnd.nextInt(OBSTACLES.size)]), tile(o.first, o.second), 10, rnd.nextInt(4)))
        pads.forEachIndexed { k, (x, y) -> SceneryBuilder.add(Scenery(loc(PAD_UP + k), tile(x, y), PAD_TYPE, 0)) }
    }

    private fun layout() {
        obstacles.clear(); pads.clear()
        val free = (1..14).flatMap { x -> (1..14).map { y -> x to y } }.filter { it !in KEEP_CLEAR }.shuffled(rnd).toMutableList()
        repeat(6 + rnd.nextInt(5)) { obstacles += free.removeAt(0) }
        free.removeAll { near(it.first, it.second) }
        repeat(4) { pads += free.removeAt(0) }
    }

    /** From the way in, all four pads and every doorway can be reached, and from anywhere one can stop, the way in again. */
    private fun fair(): Boolean {
        val stops = reach(ENTRIES)
        if (!stops.keys.containsAll(pads)) return false
        if (DOORWAYS.any { mats -> mats.any { it in snow } && mats.none { it in stops } }) return false
        // back from the way in over the slides found
        val back = HashMap<Pair<Int, Int>, MutableList<Pair<Int, Int>>>()
        for (a in stops.keys) for (t in moves(a)) back.getOrPut(t) { ArrayList() } += a
        val home = HashSet(ENTRIES); val queue = ArrayDeque(ENTRIES)
        while (queue.isNotEmpty()) for (a in back[queue.removeFirst()].orEmpty()) if (home.add(a)) queue += a
        return home.containsAll(stops.keys)
    }

    private fun near(x: Int, y: Int) = obstacles.any { (ox, oy) -> kotlin.math.abs(ox - x) <= 1 && kotlin.math.abs(oy - y) <= 1 }

    /** Where a slide from ([x], [y]) one way ends, in template tiles. */
    fun slide(x: Int, y: Int, dx: Int, dy: Int): Pair<Int, Int> {
        var cx = x; var cy = y
        while (true) {
            val nx = cx + dx; val ny = cy + dy
            if (nx !in 1..14 || ny !in 1..14 || (nx to ny) in obstacles) break
            cx = nx; cy = ny
            if ((cx to cy) in pads || (cx to cy) in snow || near(cx, cy)) break
        }
        return cx to cy
    }

    /** Where the eight slides from [at] end. */
    private fun moves(at: Pair<Int, Int>) = (-1..1).flatMap { dx -> (-1..1).mapNotNull { dy -> if (dx == 0 && dy == 0) null else slide(at.first, at.second, dx, dy) } }

    /** Every tile one can stop on from [from], each with the tile slid from to reach it first. */
    fun reach(from: Collection<Pair<Int, Int>>): Map<Pair<Int, Int>, Pair<Int, Int>?> {
        val seen = LinkedHashMap<Pair<Int, Int>, Pair<Int, Int>?>().apply { from.forEach { put(it, null) } }
        val queue = ArrayDeque(from)
        while (queue.isNotEmpty()) {
            val at = queue.removeFirst()
            for (to in moves(at)) if (to !in seen) { seen[to] = at; queue += to }
        }
        return seen
    }

    /**
     * [p] steps from [from] to [to] on the ice: the step becomes a slide (IceSlide), its pad going down where they stop.
     * One click is one slide: a walk that would find its way on from where it ended, or that was clicked during it, is over.
     */
    override fun step(p: Player, from: Location, to: Location): Boolean {
        if (solved && p.isArtificial) return true
        val (x, y) = local(from)?.takeIf { (x, y) -> x in 1..14 && y in 1..14 } ?: return true
        val next = local(to) ?: return true
        if (!IceSlide.sliding(p)) {
            val walk = p.pulseManager.current?.takeIf { it is MovementPulse && it.isRunning }
            if (walk != null && p.getAttribute<Any?>(SLID, null) === walk) {
                walk.stop(); p.walkingQueue.reset()
                PacketRepository.send(ClearMinimapFlag::class.java, PlayerContext(p))
                return false
            }
            had(p, walk)
        }
        // the slide in the template's own axes: a turned room's east is not the world's
        val dx = (next.first - x).coerceIn(-1, 1); val dy = (next.second - y).coerceIn(-1, 1)
        return IceSlide.step(p, from, to, { _, _ -> slide(x, y, dx, dy).let { tile(it.first, it.second) } }) { at ->
            had(p, p.pulseManager.current)
            local(at)?.let { land(it) }
        }
    }

    /** [walk] has had its slide. */
    private fun had(p: Player, walk: Pulse?) = if (walk == null) p.removeAttribute(SLID) else p.setAttribute(SLID, walk)

    /** Someone stopped on [at]: a pad there goes down. */
    fun land(at: Pair<Int, Int>) {
        val k = pads.indexOf(at)
        if (k < 0 || down[k]) return
        down[k] = true
        val l = tile(at.first, at.second)
        RegionManager.getObject(l.x, l.y, l.z, loc(PAD_UP + k))?.let { SceneryBuilder.replace(it, Scenery(loc(PAD_DOWN + k), l, PAD_TYPE, 0)) }
        if (down.all { it }) solve()
    }

    companion object {
        /** The walk whose slide a player has had. */
        private const val SLID = "dg:slid"
        /** Four pads, each with its own up and down loc; their one shape is a centrepiece, and as any other type they cannot be seen. */
        const val PAD_UP = 49320
        const val PAD_DOWN = 49324
        const val PAD_TYPE = 10
        /** The snow before the doors (two looks) and in the corners. */
        val SNOW = intArrayOf(49332, 49333, 49334)
        val OBSTACLES = listOf(49328, 49329, 49330)
        /** The way in: the two tiles before the template's south door. */
        val ENTRIES = listOf(7 to 1, 8 to 1)
        /** The two tiles before each doorway. */
        private val DOORWAYS = listOf(ENTRIES, listOf(7 to 14, 8 to 14), listOf(1 to 7, 1 to 8), listOf(14 to 7, 14 to 8))
        /** The tiles before each doorway and the corners stay clear. */
        private val KEEP_CLEAR = (DOORWAYS.flatten() + listOf(1 to 1, 1 to 14, 14 to 1, 14 to 14)).toSet()
    }
}
