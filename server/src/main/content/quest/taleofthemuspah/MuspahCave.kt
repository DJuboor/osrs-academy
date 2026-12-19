package content.quest.taleofthemuspah

import content.quest.taleofthemuspah.TaleOfTheMuspah.Companion as Q
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import org.rs09.consts.Items
import platform.scaling.Scaling

/**
 * The Muspah's caves east of Rellekka, a copy for each player: the entry cave with its stream, and the pool with the
 * ice in the middle. Before the bridge the copy is of 575's square 13654; from [Q.BRIDGE] on it is of 13910, the same
 * caves with Erjolf's floating bridge out to the ice. Every position below is in 13654's frame; [Run.local] places it
 * in the copy whichever square that is (13910 is 13654 moved 64 tiles east).
 *
 * 575 spawned the ice around the frozen creature from its server, so the map holds none of it. The island in the
 * pool is 4x4 (3422-3425, 5543-5546): the 2x2 ice block stands in its middle and the twelve pillars (575's 42808-42831,
 * a still and a melting form each, three shapes) on the twelve tiles around it, three to a side. The fire rafts are
 * the 2009 wiki's table, judged per burst of rafts launched within a few ticks of each other: which streams are
 * open, which shore they were launched from, and how many.
 */
object MuspahCave {
    private const val SRC_X = 3392
    private const val SRC_Y = 5504
    private const val SQUARE_BEFORE = 13654
    private const val SQUARE_BRIDGED = 13910
    const val ATTR_RUN = "muspah-cave:run"
    private const val LOGOUT = "muspah-cave"
    const val ATTR_MELTED = "/save:muspah:melted"   // bits: north 1, east 2, south 4, west 8
    const val ATTR_MINED = "/save:muspah:mined"     // bits: the eight sapphire rocks
    private const val ALL_SIDES = 15

    private fun at(x: Int, y: Int) = Location.create(x, y, 0)

    /** On the mountain path, in front of the cave mouth (2737,3729). */
    val OUTSIDE: Location = at(2736, 3728)
    val ARRIVE = at(3421, 5512)
    val LEAVE_CAVE = at(3420, 5509)
    private val ERJOLF_ENTRY = at(3423, 5520)
    private val ERJOLF_POOL = at(3408, 5537)
    private val ERJOLF_BRIDGE = at(3420, 5537)
    private val ERJOLF_FLED = at(3421, 5512)
    /** The openings between the two caves: (where it is, where it lets you out). */
    private val OPENINGS = mapOf(at(3406, 5524) to at(3405, 5530), at(3406, 5529) to at(3406, 5523))
    /** The six pairs of flat rocks: each jumps to the other. */
    private val ROCK_PAIRS = listOf(
        at(3422, 5515) to at(3422, 5518), // the entry cave's stream
        at(3403, 5543) to at(3403, 5546), // the west stream
        at(3442, 5542) to at(3442, 5545), // the east stream
        at(3426, 5534) to at(3429, 5534), // the south stream
        at(3428, 5558) to at(3431, 5558), // the north stream
    )
    val ICE_BLOCK_TILE = at(3423, 5544)
    val BRIDGE_SHORE = at(3421, 5538)
    val BRIDGE_ISLAND = at(3422, 5543)
    private val SAPPHIRE_ROCKS = listOf(at(3412, 5533), at(3413, 5533), at(3410, 5532), at(3410, 5531), at(3401, 5533), at(3401, 5534), at(3401, 5535), at(3402, 5531))
    /** A raft joins the ones before it when it is launched this soon after the last of them. */
    private const val GATHER_TICKS = 6
    /** The pool's water, for where a raft goes in. */
    private val POOL = ZoneBorders(3414, 5537, 3437, 5556)

    enum class Side(val bit: Int, val pillars: List<Location>, val rest: List<Location>) {
        NORTH(1, listOf(at(3422, 5546), at(3423, 5546), at(3424, 5546)), listOf(at(3423, 5547), at(3424, 5547), at(3422, 5547), at(3425, 5547), at(3423, 5548))),
        EAST(2, listOf(at(3425, 5546), at(3425, 5545), at(3425, 5544)), listOf(at(3426, 5545), at(3426, 5544), at(3426, 5546), at(3426, 5543), at(3427, 5545))),
        SOUTH(4, listOf(at(3425, 5543), at(3424, 5543), at(3423, 5543)), listOf(at(3423, 5542), at(3424, 5542), at(3422, 5542), at(3425, 5542), at(3424, 5541))),
        WEST(8, listOf(at(3422, 5543), at(3422, 5544), at(3422, 5545)), listOf(at(3421, 5545), at(3421, 5544), at(3421, 5546), at(3421, 5543), at(3420, 5545)));
        /** The still pillar's id at [i]: the melting one is the next. */
        fun pillar(i: Int) = MuspahIds.ICE_PILLAR_FIRST + 2 * (ordinal * 3 + i)
    }

    /** The streams out of the pool: the blocked stream's and the mound's places, and the water a raft leaves by. */
    enum class Stream(val blocked: Location, val blockedRot: Int, val mound: Location, val moundRot: Int, val mound575: Int, val outflow: Location) {
        EAST(at(3444, 5543), 2, at(3444, 5546), 2, MuspahIds.MOUND_EAST, at(3443, 5543)),
        WEST(at(3400, 5544), 0, at(3401, 5541), 2, MuspahIds.MOUND_WEST, at(3401, 5544)),
        SOUTH(at(3427, 5531), 3, at(3430, 5532), 1, MuspahIds.MOUND_SOUTH, at(3427, 5532)),
    }

    /** The shores a burst of rafts can be launched from. */
    enum class Shore { NORTH_WEST, WEST, SOUTH, SOUTH_EAST, NORTH_EAST }

    class Raft(val npc: NPC, val shore: Shore, val tick: Int)

    /** One visit: the player's own copy of the caves. */
    class Run(val base: Location, val square: Int) {
        var erjolf: NPC? = null
        var creature: NPC? = null
        val blocked = HashSet<Stream>()
        val burst = ArrayList<Raft>()
        fun local(x: Int, y: Int): Location = base.transform(x - SRC_X, y - SRC_Y, 0)
        fun local(src: Location): Location = local(src.x, src.y)
        fun source(loc: Location): Location = Location.create(loc.x - base.x + SRC_X, loc.y - base.y + SRC_Y, loc.z)
    }

    fun current(player: Player): Run? = getAttribute<Run?>(player, ATTR_RUN, null)
    fun melted(player: Player) = getAttribute(player, ATTR_MELTED, 0)

    private var zoneConfigured = false

    // ---- going in and out ----

    /** The cave mouth on the mountain, or Erjolf leading the way in when the quest starts; [at] where in the caves. */
    fun enter(player: Player, follow: Boolean = false, at: Location = ARRIVE) {
        val stage = Q.stage(player)
        if (stage == 0) { sendMessage(player, "You should speak to the boy outside first."); return }
        val run = build(player)
        teleport(player, run.local(at))
        if (follow) {
            run.erjolf?.let { e ->
                e.teleport(run.local(ERJOLF_ENTRY))
                sendChat(e, "Hey, over here!")
                runTask(player, 2) {
                    sendNPCDialogue(player, MuspahIds.ERJOLF, "Hey, over here! Jump across the stream to reach me. The flat rock is a good jumping point.")
                }
            }
        }
    }

    private fun build(player: Player): Run {
        end(player)
        val stage = Q.stage(player)
        val square = if (stage >= Q.BRIDGE) SQUARE_BRIDGED else SQUARE_BEFORE
        val region = DynamicRegion.create(square)
        if (!zoneConfigured) { ZoneBuilder.configure(CaveZone); zoneConfigured = true }
        CaveZone.registerRegion(region.id)
        val run = Run(region.baseLocation, square)
        setAttribute(player, ATTR_RUN, run)
        registerLogoutListener(player, LOGOUT) { p -> end(p); p.location = OUTSIDE }
        dress(player, run)
        return run
    }

    /** Leaves the caves for the mountain path. */
    fun leave(player: Player) {
        end(player)
        teleport(player, OUTSIDE)
    }

    fun end(player: Player) {
        val run = current(player) ?: return
        removeAttribute(player, ATTR_RUN)
        clearLogoutListener(player, LOGOUT)
        run.erjolf?.let { if (it.isActive) it.clear() }
        run.creature?.let { if (it.isActive) it.clear() }
        run.burst.forEach { if (it.npc.isActive) it.npc.clear() }
        run.burst.clear()
    }

    /** Builds the copy again (the bridge appears), keeping the player where they stand. */
    fun rebuild(player: Player) {
        val run = current(player) ?: return
        val at = run.source(player.location)
        val next = build(player)
        teleport(player, next.local(at))
    }

    /** The copy as the quest has left it: streams open, ice as melted, the block, Erjolf and the creature. */
    private fun dress(player: Player, run: Run) {
        val stage = Q.stage(player)
        for (s in Stream.values()) getScenery(run.local(s.blocked))?.let { removeScenery(it) }
        val mined = getAttribute(player, ATTR_MINED, 0)
        SAPPHIRE_ROCKS.forEachIndexed { i, src ->
            if (mined and (1 shl i) == 0) return@forEachIndexed
            val rock = getScenery(run.local(src)) ?: return@forEachIndexed
            val empty = MuspahIds.EMPTY_ROCKS[MuspahIds.SAPPHIRE_ROCKS.indexOf(rock.id).coerceAtLeast(0)]
            removeScenery(rock)
            addScenery(empty, run.local(src), rock.rotation, rock.type)
        }
        if (run.square == SQUARE_BEFORE) {
            val m = melted(player)
            for (side in Side.values()) if (m and side.bit == 0) side.pillars.forEachIndexed { i, src -> addScenery(side.pillar(i), run.local(src), 0, 10) }
        }
        val block = when {
            stage < Q.MELTED -> MuspahIds.ICE_BLOCK
            stage < Q.BRIDGE -> MuspahIds.ICE_BLOCK_LOOK
            stage < Q.BORED -> MuspahIds.ICE_BLOCK_BORE
            stage < Q.AWAKE -> MuspahIds.ICE_BLOCK_ENCHANT
            else -> -1
        }
        if (block != -1) {
            addScenery(block, run.local(ICE_BLOCK_TILE), 0, 10)
            run.creature = spawn(MuspahIds.MUSPAH_FROZEN, run.local(ICE_BLOCK_TILE))
        } else if (stage < Q.UNDER_SITE) {
            run.creature = spawn(if (stage >= Q.JHALLAN) MuspahIds.JHALLAN_LARGE else MuspahIds.MUSPAH, run.local(ICE_BLOCK_TILE))
        }
        if (stage < Q.AWAKE) {
            val where = when {
                stage < Q.TAUGHT -> ERJOLF_POOL
                stage >= Q.BRIDGE -> ERJOLF_BRIDGE
                else -> ERJOLF_POOL
            }
            run.erjolf = spawn(MuspahIds.ERJOLF, run.local(where))
        }
        if (run.square == SQUARE_BRIDGED && stage >= Q.COMPLETE) content.skill.slayer.IceStrykewyrmCave.open(run::local)
    }

    private fun spawn(id: Int, at: Location): NPC {
        val npc = NPC.create(id, at)
        npc.isRespawn = false
        npc.isWalks = false
        npc.isNeverWalks = true
        npc.init()
        return npc
    }

    // ---- getting about ----

    fun jump(player: Player, rock: Scenery) {
        val run = current(player) ?: return
        val src = run.source(rock.location)
        val pair = ROCK_PAIRS.firstOrNull { it.first == src || it.second == src } ?: return
        val to = if (pair.first == src) pair.second else pair.first
        lock(player, 3)
        forceMove(player, player.location, run.local(to), 0, 40, null, 741) {
            if (pair == ROCK_PAIRS[0] && Q.stage(player) == Q.FOLLOWED) {
                val e = run.erjolf ?: return@forceMove
                sendNPCDialogue(player, MuspahIds.ERJOLF, "Come on, we're nearly there.")
                e.walkingQueue.reset()
                e.walkingQueue.addPath(run.local(3406, 5523).x, run.local(3406, 5523).y)
                runTask(e, 8) { e.teleport(run.local(ERJOLF_POOL)) }
            }
        }
    }

    fun opening(player: Player, opening: Scenery) {
        val run = current(player) ?: return
        val to = OPENINGS[run.source(opening.location)] ?: return
        teleport(player, run.local(to))
    }

    // ---- driftwood, rafts and the streams ----

    fun takeDriftwood(player: Player) {
        if (Q.stage(player) >= Q.MELTED) { sendMessage(player, "You have no more need of driftwood."); return }
        if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough inventory space."); return }
        animate(player, 832)
        addItem(player, MuspahIds.DRIFTWOOD)
        sendMessage(player, "You take a piece of driftwood.")
    }

    fun makeRaft(player: Player) {
        if (!inInventory(player, Items.KNIFE_946)) { sendMessage(player, "You need a knife to make a fire raft."); return }
        if (!removeItem(player, MuspahIds.DRIFTWOOD)) return
        animate(player, 1248)
        addItem(player, MuspahIds.FIRE_RAFT_ITEM)
        sendMessage(player, "You carve the driftwood into a fire raft.")
    }

    /** Erjolf's showing: a raft lit and pushed off from where he stands. */
    fun demoRaft(player: Player, erjolf: NPC) {
        val run = current(player) ?: return
        animate(erjolf, 733)
        val start = waterBeside(erjolf.location) ?: return
        val raft = spawn(MuspahIds.FIRE_RAFT_LIT, start)
        drift(raft, run.local(Stream.SOUTH.outflow)) { if (raft.isActive) raft.clear() }
    }

    fun launch(player: Player) {
        val run = current(player)
        if (run == null || Q.stage(player) < Q.TAUGHT) { sendMessage(player, "You can't launch that here."); return }
        if (Q.stage(player) >= Q.MELTED) { sendMessage(player, "Now that you've melted the ice you discard your fire rafts and driftwood."); discard(player); return }
        if (!inInventory(player, Items.TINDERBOX_590)) { sendMessage(player, "You need a tinderbox to light the raft."); return }
        val start = waterBeside(player.location) { POOL.insideBorder(run.source(it)) }
        if (start == null) { sendMessage(player, "You need to be at the edge of the pool to launch a fire raft."); return }
        if (!removeItem(player, MuspahIds.FIRE_RAFT_ITEM)) return
        animate(player, 733)
        val raft = spawn(MuspahIds.FIRE_RAFT_LIT, start)
        val tick = core.game.world.GameWorld.ticks
        val shore = shoreOf(run.source(player.location))
        val gather = Scaling.waits(GATHER_TICKS)
        run.burst.lastOrNull()?.let { if (tick - it.tick > gather || it.shore != shore) settle(player, run) }
        run.burst += Raft(raft, shore, tick)
        // drift towards the ice while the burst gathers; [settle] decides where it ends
        drift(raft, approach(run, shore)) {}
        // on the world's clock: a later click or another action must not leave a burst unsettled (the check drops a stale one)
        runWorldTask(gather + 1) { if (run.burst.isNotEmpty() && run.burst.last().tick == tick && current(player) === run) settle(player, run) }
    }

    private fun discard(player: Player) {
        for (id in intArrayOf(MuspahIds.DRIFTWOOD, MuspahIds.FIRE_RAFT_ITEM)) {
            val n = amountInInventory(player, id)
            if (n > 0) removeItem(player, Item(id, n))
        }
    }

    /** A clipped tile next to [at] that is [pool]: where a raft goes in. */
    private fun waterBeside(at: Location, pool: (Location) -> Boolean = { true }): Location? {
        val dirs = listOf(0 to 1, 1 to 0, 0 to -1, -1 to 0, 1 to 1, -1 to 1, 1 to -1, -1 to -1)
        return dirs.map { (dx, dy) -> at.transform(dx, dy, 0) }.firstOrNull { RegionManager.isClipped(it) && pool(it) }
    }

    fun shoreOf(src: Location): Shore = when {
        src.x <= 3415 && src.y >= 5546 -> Shore.NORTH_WEST
        src.y >= 5554 && src.x < 3429 -> Shore.NORTH_WEST
        src.x <= 3415 -> Shore.WEST
        src.x >= 3432 && src.y <= 5542 -> Shore.SOUTH_EAST
        src.x >= 3429 && src.y >= 5543 -> Shore.NORTH_EAST
        else -> Shore.SOUTH
    }

    /** Where a raft from [shore] first drifts: the water short of the ice on its side. */
    private fun approach(run: Run, shore: Shore): Location = run.local(when (shore) {
        Shore.NORTH_WEST -> at(3419, 5550)
        Shore.WEST -> at(3418, 5544)
        Shore.SOUTH -> at(3424, 5539)
        Shore.SOUTH_EAST -> at(3429, 5540)
        Shore.NORTH_EAST -> at(3429, 5549)
    })

    /** Which side a burst of [n] rafts from [shore] melts with [open] streams, by the 2009 wiki's table; null if none. */
    fun sideFor(open: Set<Stream>, shore: Shore, n: Int): Side? = when {
        open == setOf(Stream.SOUTH) && shore == Shore.NORTH_WEST && n >= 5 -> Side.EAST
        open == setOf(Stream.SOUTH) && shore == Shore.NORTH_WEST && n >= 3 -> Side.NORTH
        open == setOf(Stream.WEST) && shore == Shore.SOUTH_EAST && n >= 4 -> Side.SOUTH
        open == setOf(Stream.EAST) && shore == Shore.WEST && n >= 2 -> Side.WEST
        else -> null
    }

    /** The burst has come to rest: it melts a side, or the current carries it off. */
    private fun settle(player: Player, run: Run) {
        val rafts = ArrayList(run.burst); run.burst.clear()
        if (rafts.isEmpty()) return
        val open = Stream.values().filter { it !in run.blocked }.toSet()
        val side = sideFor(open, rafts[0].shore, rafts.size)
        if (side != null && melted(player) and side.bit == 0) {
            rafts.forEachIndexed { i, r -> drift(r.npc, run.local(side.rest[i % side.rest.size])) {} }
            runTask(player, 4) { melt(player, run, side); rafts.forEach { if (it.npc.isActive) it.npc.clear() } }
            return
        }
        val out = open.firstOrNull()
        for (r in rafts) {
            if (out == null) runTask(r.npc, 4) { if (r.npc.isActive) r.npc.clear() } // nowhere to go: it burns out
            else drift(r.npc, run.local(out.outflow)) { if (r.npc.isActive) r.npc.clear() }
        }
        sendMessage(player, if (out == null) "The fire rafts burn out before they reach the ice." else "The current carries the fire rafts away from the ice.")
    }

    private fun melt(player: Player, run: Run, side: Side) {
        val now = melted(player) or side.bit
        setAttribute(player, ATTR_MELTED, now)
        side.pillars.forEachIndexed { i, src ->
            val at = run.local(src)
            getScenery(at)?.let { removeScenery(it) }
            val melting = addScenery(side.pillar(i) + 1, at, 0, 10)
            runWorldTask(3) { if (melting.isActive) removeScenery(melting) }
        }
        sendMessage(player, "The fire rafts melt the ice on the ${side.name.lowercase()} side.")
        if (now == ALL_SIDES) {
            discard(player)
            sendMessage(player, "Now that you've melted the ice you discard your fire rafts and driftwood.")
            Q.setStage(player, Q.MELTED)
            getScenery(run.local(ICE_BLOCK_TILE))?.let { removeScenery(it) }
            addScenery(MuspahIds.ICE_BLOCK_LOOK, run.local(ICE_BLOCK_TILE), 0, 10)
            sendNPCDialogue(player, MuspahIds.ERJOLF, erjolfMelted(player))
        }
    }

    /** Walks [npc] over the water to [to] (the queue takes no account of clipping), then [done]. */
    private fun drift(npc: NPC, to: Location, done: () -> Unit) {
        npc.walkingQueue.reset()
        npc.walkingQueue.addPath(to.x, to.y)
        val steps = maxOf(Math.abs(to.x - npc.location.x), Math.abs(to.y - npc.location.y))
        runWorldTask(steps + 1) { done() }
    }

    fun blockStream(player: Player, mound: Scenery) {
        val run = current(player) ?: return
        val stream = Stream.values().firstOrNull { run.local(it.mound) == mound.location } ?: return
        if (!inInventory(player, Items.SPADE_952)) { sendMessage(player, "You need a spade to shift the snow."); return }
        animate(player, 830)
        removeScenery(mound)
        addScenery(MuspahIds.BLOCKED_STREAM, run.local(stream.blocked), stream.blockedRot, 10)
        run.blocked += stream
        sendMessage(player, "You shovel snow into the stream, blocking it.")
    }

    fun unblockStream(player: Player, blocked: Scenery) {
        val run = current(player) ?: return
        val stream = Stream.values().firstOrNull { run.local(it.blocked) == blocked.location } ?: return
        if (!inInventory(player, Items.SPADE_952)) { sendMessage(player, "You need a spade to shift the snow."); return }
        animate(player, 830)
        removeScenery(blocked)
        addScenery(stream.mound575, run.local(stream.mound), stream.moundRot, 10)
        run.blocked -= stream
        sendMessage(player, "You shovel the snow out of the stream, and the water flows again.")
    }

    // ---- the next move, for the quest helper ----

    /** The caves' parts, each walked within: the entry cave either side of its stream, the pool's four shores, the ice. */
    private enum class Part { ENTRY_SOUTH, ENTRY_NORTH, SOUTH_WEST, NORTH_WEST, NORTH_EAST, SOUTH_EAST, ICE }

    private fun partOf(src: Location): Part = when {
        src.y <= 5516 -> Part.ENTRY_SOUTH
        src.y <= 5524 -> Part.ENTRY_NORTH
        src.x in 3421..3426 && src.y in 5542..5547 -> Part.ICE
        src.x >= 3429 -> if (src.y <= 5542) Part.SOUTH_EAST else Part.NORTH_EAST
        else -> if (src.y <= 5543) Part.SOUTH_WEST else Part.NORTH_WEST
    }

    /** The ways from one part to another: from, to, the thing at its tile and its option. */
    private class Way(val from: Part, val to: Part, val at: Location, val option: String)

    private val WAYS: List<Way> = listOf(
        Triple(Part.ENTRY_SOUTH, Part.ENTRY_NORTH, ROCK_PAIRS[0]), Triple(Part.SOUTH_WEST, Part.NORTH_WEST, ROCK_PAIRS[1]),
        Triple(Part.SOUTH_EAST, Part.NORTH_EAST, ROCK_PAIRS[2]), Triple(Part.SOUTH_WEST, Part.SOUTH_EAST, ROCK_PAIRS[3]),
        Triple(Part.NORTH_WEST, Part.NORTH_EAST, ROCK_PAIRS[4]),
    ).flatMap { (a, b, rocks) -> listOf(Way(a, b, rocks.first, "Jump"), Way(b, a, rocks.second, "Jump")) } + listOf(
        Way(Part.ENTRY_NORTH, Part.SOUTH_WEST, at(3406, 5524), "Enter"), Way(Part.SOUTH_WEST, Part.ENTRY_NORTH, at(3406, 5529), "Enter"),
        Way(Part.SOUTH_WEST, Part.ICE, at(3421, 5539), "Cross"), Way(Part.ICE, Part.SOUTH_WEST, at(3421, 5542), "Cross"),
    )

    private fun tile(name: String, l: Location) = mapOf("name" to name, "x" to l.x, "y" to l.y, "z" to l.z)
    private fun option(name: String, l: Location, option: String) = mapOf("action" to mapOf("option" to option), "target" to tile(name, l))
    private fun clicks(n: Int, click: Map<String, Any>) = mapOf("clicks" to List(n) { click })

    /** The first step on the way to [to] through the copy, null when the player is in that part. */
    private fun towards(player: Player, run: Run, to: Part): Map<String, Any>? {
        val here = partOf(run.source(player.location))
        if (here == to) return null
        val first = HashMap<Part, Way>()
        val queue = ArrayDeque(listOf(here))
        while (queue.isNotEmpty()) {
            val part = queue.removeFirst()
            for (w in WAYS) if (w.from == part && w.to != here && w.to !in first) {
                if (w.option == "Cross" && run.square != SQUARE_BRIDGED) continue
                first[w.to] = first[part] ?: w
                queue.add(w.to)
            }
        }
        val way = first[to] ?: return null
        val at = run.local(way.at)
        return option(getScenery(at)?.name ?: return null, at, way.option)
    }

    /** The way to what the step does in the caves: in at the mouth, to the pool, over the bridge; null once there. */
    fun wayIn(player: Player): Map<String, Any>? {
        val run = current(player) ?: return option("Cave opening", MuspahListeners.CAVE_MOUTH, "Enter")
        val atIce = Q.stage(player) in Q.BRIDGE until Q.JHALLAN
        return towards(player, run, if (atIce) Part.ICE else Part.SOUTH_WEST)
    }

    /** The way back to the mountain path, null outside. */
    fun wayOut(player: Player): Map<String, Any>? {
        val run = current(player) ?: return null
        return towards(player, run, Part.ENTRY_SOUTH) ?: option("Cave opening", run.local(LEAVE_CAVE), "Leave-cave")
    }

    /** How a side is melted: the one stream left open, the rafts to launch together, and from where. */
    private class Recipe(val side: Side, val open: Stream, val rafts: Int, val from: Location)

    private val RECIPES = listOf(
        Recipe(Side.WEST, Stream.EAST, 2, at(3414, 5543)), Recipe(Side.SOUTH, Stream.WEST, 4, at(3434, 5542)),
        Recipe(Side.EAST, Stream.SOUTH, 5, at(3413, 5549)), Recipe(Side.NORTH, Stream.SOUTH, 3, at(3413, 5549)),
    )

    /**
     * The next move in melting the ice: driftwood for the next side's rafts, carved, the streams blocked and opened for
     * it, then the rafts launched together from its shore.
     */
    fun raftMove(player: Player): Map<String, Any>? {
        val run = current(player) ?: return wayIn(player)
        val recipe = RECIPES.firstOrNull { melted(player) and it.side.bit == 0 } ?: return null
        val rafts = amountInInventory(player, MuspahIds.FIRE_RAFT_ITEM)
        val wood = amountInInventory(player, MuspahIds.DRIFTWOOD)
        if (rafts + wood < recipe.rafts) {
            val pile = run.local(3411, 5541)
            return towards(player, run, Part.SOUTH_WEST)
                ?: clicks(recipe.rafts - rafts - wood, mapOf("object" to "Driftwood", "x" to pile.x, "y" to pile.y, "z" to pile.z, "option" to "Take"))
        }
        if (rafts < recipe.rafts) return clicks(recipe.rafts - rafts, mapOf("item" to "Driftwood", "option" to "Make-fireraft"))
        for (s in Stream.values()) {
            val block = s != recipe.open
            if (block == (s in run.blocked)) continue
            towards(player, run, partOf(s.mound))?.let { return it }
            val at = run.local(if (block) s.mound else s.blocked)
            return option(getScenery(at)?.name ?: return null, at, if (block) "Block-stream" else "Unblock-stream")
        }
        return towards(player, run, partOf(recipe.from))
            ?: (mapOf("target" to tile("the shore", run.local(recipe.from)) + ("exact" to true)) + clicks(recipe.rafts, mapOf("item" to "Fire raft", "option" to "Launch")))
    }

    // ---- sapphires and the ice block ----

    fun mine(player: Player, rock: Scenery) {
        val run = current(player) ?: return
        val i = SAPPHIRE_ROCKS.indexOf(run.source(rock.location))
        if (i < 0) return
        val pick = content.data.skill.SkillingTool.getPickaxe(player)
        if (pick == null) { sendMessage(player, "You need a pickaxe to mine this rock."); return }
        if (freeSlots(player) == 0) { sendMessage(player, "Your inventory is too full to hold any more gems."); return }
        lock(player, 3)
        animate(player, pick.animation)
        runTask(player, 3) {
            setAttribute(player, ATTR_MINED, getAttribute(player, ATTR_MINED, 0) or (1 shl i))
            addItem(player, Items.UNCUT_SAPPHIRE_1623)
            sendMessage(player, "You manage to mine an uncut sapphire.")
            val empty = MuspahIds.EMPTY_ROCKS[MuspahIds.SAPPHIRE_ROCKS.indexOf(rock.id).coerceAtLeast(0)]
            removeScenery(rock)
            addScenery(empty, rock.location, rock.rotation, rock.type)
        }
    }

    fun crossBridge(player: Player, toIsland: Boolean) {
        val run = current(player) ?: return
        teleport(player, run.local(if (toIsland) BRIDGE_ISLAND else BRIDGE_SHORE))
    }

    fun lookAtIce(player: Player) {
        sendMessage(player, "You study the creature, trying to remember every detail.")
    }

    fun bore(player: Player, onJhallan: NPC? = null) {
        if (amountInInventory(player, Items.SAPPHIRE_1607) < 4) {
            sendDialogue(player, if (onJhallan != null) "You need four cut Sapphires before you can bore in to the ice." else "You need four cut sapphires before you can bore in to the ice.")
            return
        }
        if (!inInventory(player, Items.KNIFE_946)) { sendMessage(player, "You need a knife to bore the sapphires into the ice."); return }
        removeItem(player, Item(Items.SAPPHIRE_1607, 4))
        animate(player, 1248)
        if (onJhallan != null) {
            sendMessage(player, "You place a sapphire at each of Jhallan's corners.")
            onJhallan.transform(MuspahIds.JHALLAN_ENCHANT)
            Q.setStage(player, Q.RESTING)
            setAttribute(player, "/save:muspah:jhallan-bored", true)
            return
        }
        sendMessage(player, "You place a sapphire on each side of the ice block.")
        Q.setStage(player, Q.BORED)
        val run = current(player) ?: return
        getScenery(run.local(ICE_BLOCK_TILE))?.let { removeScenery(it) }
        addScenery(MuspahIds.ICE_BLOCK_ENCHANT, run.local(ICE_BLOCK_TILE), 0, 10)
    }

    /** Enchant Sapphire on the four gems: four water and four cosmic runes, or four enchant tablets. */
    fun payForEnchant(player: Player): Boolean {
        if (amountInInventory(player, Items.ENCHANT_SAPPHIRE_8016) >= 4) return removeItem(player, Item(Items.ENCHANT_SAPPHIRE_8016, 4))
        if (amountInInventory(player, Items.WATER_RUNE_555) < 4 || amountInInventory(player, Items.COSMIC_RUNE_564) < 4) {
            sendDialogue(player, "To enchant the jewels in the ice you need 4 water runes and 4 cosmic runes.")
            return false
        }
        return removeItem(player, Item(Items.WATER_RUNE_555, 4)) && removeItem(player, Item(Items.COSMIC_RUNE_564, 4))
    }

    /** The ice melts away from the creature and it stirs; Erjolf comes to take his trophy and runs. */
    fun enchant(player: Player) {
        val run = current(player) ?: return
        if (!payForEnchant(player)) return
        visualize(player, 719, 114)
        lock(player, 6)
        getScenery(run.local(ICE_BLOCK_TILE))?.let { removeScenery(it) }
        val melting = addScenery(MuspahIds.ICE_BLOCK_MELT, run.local(ICE_BLOCK_TILE), 0, 10)
        addItem(player, Items.SAPPHIRE_1607, 4) // the gems fall free of the melted ice
        runTask(player, 4) {
            if (melting.isActive) removeScenery(melting)
            core.game.dialogue.DialogueLabeller.open(player, AwakeningScene(), run.erjolf ?: return@runTask)
        }
    }

    /** Erjolf crosses the bridge, tries to cut his trophy and flees. */
    fun erjolfCrosses(player: Player) {
        val run = current(player) ?: return
        val e = run.erjolf ?: return
        e.walkingQueue.reset()
        e.walkingQueue.addPath(run.local(BRIDGE_SHORE).x, run.local(BRIDGE_SHORE).y)
        runTask(e, 3) { e.teleport(run.local(3422, 5543)); face(e, run.creature ?: e) }
    }

    fun erjolfCuts(player: Player) {
        val run = current(player) ?: return
        run.erjolf?.let { animate(it, 451) }
        run.creature?.let { it.transform(MuspahIds.MUSPAH); animate(it, -1) }
    }

    fun erjolfFlees(player: Player) {
        val run = current(player) ?: return
        val e = run.erjolf ?: return
        e.teleport(run.local(BRIDGE_SHORE))
        e.walkingQueue.reset()
        e.walkingQueue.addPath(run.local(ERJOLF_FLED).x, run.local(ERJOLF_FLED).y)
        runWorldTask(12) { if (e.isActive) e.clear(); run.erjolf = null }
        Q.setStage(player, Q.AWAKE)
    }

    /** The Muspah remembers itself: Jhallan. */
    fun transform(player: Player, muspah: NPC) {
        muspah.transform(MuspahIds.JHALLAN_LARGE)
    }

    /** The caves, every copy of them: leaving by any road ends the visit. */
    object CaveZone : MapZone("muspah cave", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun leave(e: Entity, logout: Boolean): Boolean {
            val player = e as? Player ?: return true
            val run = current(player) ?: return true
            if (!logout) runTask(player, 1) { if (current(player) === run && player.location.regionId != run.base.regionId) end(player) }
            return true
        }
    }
}
