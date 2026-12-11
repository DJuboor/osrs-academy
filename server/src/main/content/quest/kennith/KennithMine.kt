package content.quest.kennith

import content.data.Quests
import content.data.skill.SkillingTool
import content.quest.kennith.KennithsConcerns.Companion.ATTR_CRACK
import content.quest.kennith.KennithsConcerns.Companion.ATTR_LAIR_SEEN
import content.quest.kennith.KennithsConcerns.Companion.ATTR_ROCK3
import content.quest.kennith.KennithsConcerns.Companion.ATTR_VENTS2
import content.quest.kennith.KennithsConcerns.Companion.ATTR_VENTS3
import content.quest.kennith.KennithsConcerns.Companion.CAVERN_THREE
import content.quest.kennith.KennithsConcerns.Companion.CAVERN_TWO
import content.quest.kennith.KennithsConcerns.Companion.COMPLETE
import content.quest.kennith.KennithsConcerns.Companion.FIND_KENNITH
import content.quest.kennith.KennithsConcerns.Companion.FIND_TRAIN
import content.quest.kennith.KennithsConcerns.Companion.IN_MINES
import content.quest.kennith.KennithsConcerns.Companion.LEVER_PULLED
import content.quest.kennith.KennithsConcerns.Companion.RUBIUM
import content.quest.kennith.KennithsConcerns.Companion.setStage
import content.quest.kennith.KennithsConcerns.Companion.stage
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import kotlin.math.abs

/**
 * The mines under Witchaven: region 10572 copied for each player, so the villagers, the vents and Kennith are yours
 * alone. Tiles here are the region's own (2624-2687, 4864-4927) and [at] moves them into the copy.
 *
 * The map's rooms: plane 0 holds the entry chamber (2628-2636, 4886-4894: wooden door to the first cavern, metal door
 * to the tunnel), the first cavern (2628-2644, 4910-4924, the weak wall at x 2645) and the U-shaped tunnel with the
 * lever (2659-2683, 4885-4906); plane 1 holds Kent and Caroline's chamber and the second cavern; plane 2 Clive and
 * Katherine's chamber and the third cavern. Doors between them are this map's own doors 29775-29778, read by tile.
 *
 * Not in the cache's map, so placed by the walkthrough's descriptions (tiles guessed): the minecarts (29740) and steam
 * vents (29741), and the villagers' posts and turns.
 */
object KennithMine {
    const val REGION = 10572
    private const val SRC_X = 2624
    private const val SRC_Y = 4864

    enum class Room { ENTRY, CAVERN_ONE, TUNNEL, KENT, CAVERN_TWO, CAVERN_THREE, PARENTS_B, LAIR, NONE }

    // Arrivals (source tiles)
    val ENTRY_IN = Location.create(2629, 4888, 0)
    val ENTRY_BY_WOODEN = Location.create(2636, 4892, 0)
    val ENTRY_BY_METAL = Location.create(2636, 4888, 0)
    val CAVERN_ONE_IN = Location.create(2629, 4923, 0)
    val CAVERN_ONE_BY_CRACK = Location.create(2644, 4919, 0)
    val TUNNEL_BY_HOLE = Location.create(2681, 4900, 0)
    val TUNNEL_BY_METAL = Location.create(2660, 4902, 0)
    val TUNNEL_BY_DOOR = Location.create(2681, 4896, 0)
    val KENT_IN = Location.create(2629, 4887, 1)
    val KENT_BY_EAST = Location.create(2636, 4888, 1)
    val CAVERN_TWO_IN = Location.create(2629, 4923, 1)
    val CAVERN_TWO_BY_EAST = Location.create(2644, 4911, 1)
    val CAVERN_THREE_IN = Location.create(2629, 4923, 2)
    val CAVERN_THREE_BY_EAST = Location.create(2644, 4917, 2)
    val PARENTS_IN = Location.create(2629, 4891, 2)
    val SHRINE_OUT = Location.create(2699, 9688, 0)

    /** Steam vents (guessed tiles): the second cavern's four round the centre pillar, the third's N, W, S, E. */
    val VENTS_TWO = listOf(Location.create(2636, 4921, 1), Location.create(2631, 4917, 1), Location.create(2636, 4913, 1), Location.create(2641, 4917, 1))
    val VENTS_THREE = listOf(Location.create(2638, 4923, 2), Location.create(2631, 4917, 2), Location.create(2638, 4911, 2), Location.create(2642, 4917, 2))
    /** Minecarts at the track ends of the map's cart rails (29771-29773). */
    val CARTS = listOf(
        Location.create(2637, 4915, 0), Location.create(2637, 4918, 0), Location.create(2637, 4921, 0),
        Location.create(2636, 4922, 1), Location.create(2643, 4916, 1), Location.create(2636, 4911, 1), Location.create(2630, 4916, 1),
        Location.create(2643, 4914, 2), Location.create(2631, 4920, 2)
    )

    /** One post of a villager: stand on [x],[y], look [face] for [ticks]. */
    data class Post(val x: Int, val y: Int, val face: Direction, val ticks: Int)
    data class Watch(val room: Room, val npcId: Int, val z: Int, val posts: List<Post>)
    private const val NPCs7165 = 7165
    private const val NPCs7166 = 7166
    private const val NPCs7167 = 7167

    /**
     * The villagers' rounds. In the first cavern three work at the minecarts and turn their backs in turn, two watch
     * the east wall; in the second four carry ore between the carts and the centre pillar; in the third two work the
     * carts, one walks round the north-east pillar and one guards the door.
     */
    val WATCHES = listOf(
        Watch(Room.CAVERN_ONE, NPCs7165, 0, listOf(Post(2634, 4915, Direction.EAST, 6), Post(2634, 4915, Direction.WEST, 9))),
        // the middle one turns with the other two: a turn against theirs kept one of them looking at the door all the
        // time, and no one could ever leave it unseen
        Watch(Room.CAVERN_ONE, NPCs7166, 0, listOf(Post(2634, 4918, Direction.EAST, 6), Post(2634, 4918, Direction.WEST, 9))),
        Watch(Room.CAVERN_ONE, NPCs7167, 0, listOf(Post(2634, 4921, Direction.EAST, 6), Post(2634, 4921, Direction.WEST, 9))),
        // he turns north from the east wall, not west: looking west and south in turn he left no way past him to the wall
        Watch(Room.CAVERN_ONE, NPCs7165, 0, listOf(Post(2643, 4923, Direction.SOUTH, 5), Post(2643, 4923, Direction.NORTH, 7))),
        Watch(Room.CAVERN_ONE, NPCs7166, 0, listOf(Post(2643, 4911, Direction.WEST, 7), Post(2643, 4911, Direction.NORTH, 5))),
        Watch(Room.CAVERN_TWO, NPCs7165, 1, listOf(Post(2636, 4920, Direction.NORTH, 6), Post(2636, 4918, Direction.SOUTH, 6))),
        Watch(Room.CAVERN_TWO, NPCs7166, 1, listOf(Post(2632, 4917, Direction.WEST, 6), Post(2634, 4917, Direction.EAST, 6))),
        Watch(Room.CAVERN_TWO, NPCs7167, 1, listOf(Post(2636, 4914, Direction.SOUTH, 6), Post(2636, 4916, Direction.NORTH, 6))),
        Watch(Room.CAVERN_TWO, NPCs7165, 1, listOf(Post(2640, 4917, Direction.EAST, 6), Post(2638, 4917, Direction.WEST, 6))),
        Watch(Room.CAVERN_THREE, NPCs7166, 2, listOf(Post(2642, 4915, Direction.NORTH, 7), Post(2642, 4915, Direction.SOUTH, 6))),
        Watch(Room.CAVERN_THREE, NPCs7167, 2, listOf(Post(2632, 4921, Direction.SOUTH, 7), Post(2632, 4921, Direction.NORTH, 6))),
        Watch(Room.CAVERN_THREE, NPCs7165, 2, listOf(Post(2641, 4924, Direction.EAST, 4), Post(2643, 4922, Direction.SOUTH, 4), Post(2641, 4920, Direction.WEST, 4), Post(2639, 4922, Direction.NORTH, 4))),
        Watch(Room.CAVERN_THREE, NPCs7166, 2, listOf(Post(2643, 4917, Direction.WEST, 8), Post(2643, 4917, Direction.EAST, 6)))
    )

    /** The villagers fall where they stand (human death animation, held). */
    private val COLLAPSE = Animation(836)
    /** Crouching behind a minecart. */
    private val CROUCH = Animation(4855)
    private val CLIMB = Animation(828)
    private const val SIGHT = 6
    private const val ATTR_CROUCH = "kennith:crouch"
    private const val ATTR_MINED = "kennith:mined"
    private const val LOGOUT = "kennith:mine"

    class Guard(val watch: Watch, val npc: NPC) { var post = 0; var wait = 0; var down = false }

    class Instance(val player: Player, val region: DynamicRegion) {
        val base: Location = region.baseLocation
        val npcs = ArrayList<NPC>()
        val guards = ArrayList<Guard>()
        var ezekial: NPC? = null
        var following = false
        var kennith: NPC? = null
        var kimberly: NPC? = null
        var kent: NPC? = null
        var pulse: Pulse? = null
    }

    private val instances = HashMap<String, Instance>()

    fun at(inst: Instance, src: Location): Location = inst.base.transform(src.x - SRC_X, src.y - SRC_Y, src.z)
    fun source(inst: Instance, loc: Location): Location = Location.create(loc.x - inst.base.x + SRC_X, loc.y - inst.base.y + SRC_Y, loc.z)

    fun instance(player: Player): Instance? = instances[player.username]?.takeIf { it.region.borders.insideBorder(player.location) }
    fun inMine(player: Player) = instance(player) != null

    /** Where the player stands, in the source map's tiles (null outside the mines). */
    fun here(player: Player, node: Node = player): Location? = instance(player)?.let { source(it, node.location) }

    fun room(player: Player): Room = here(player)?.let { roomAt(it) } ?: Room.NONE

    fun roomAt(l: Location): Room = when {
        l.z == 0 && l.x in 2627..2637 && l.y in 4884..4895 -> Room.ENTRY
        l.z == 0 && l.x in 2627..2645 && l.y in 4908..4926 -> Room.CAVERN_ONE
        l.z == 0 && l.x >= 2658 -> Room.TUNNEL
        l.z == 1 && l.y <= 4895 -> Room.KENT
        l.z == 1 -> Room.CAVERN_TWO
        l.z == 2 && l.y <= 4895 -> Room.PARENTS_B
        l.z == 2 -> Room.CAVERN_THREE
        else -> Room.NONE
    }
    /** Players whose entry chamber has become Kennith's lair. */
    private val lairPlayers = HashSet<String>()

    /** The entry chamber is Kennith's lair once he has been found there. */
    fun roomOf(player: Player): Room {
        val r = room(player)
        return if (r == Room.ENTRY && player.username in lairPlayers) Room.LAIR else r
    }

    // ---- entering and leaving ----

    fun enter(player: Player, arrive: Location = ENTRY_IN) {
        if (player.familiarManager.hasFamiliar()) {
            sendDialogue(player, "This area might be dangerous! Put away your follower first.")
            return
        }
        val inst = instances[player.username] ?: create(player)
        teleport(player, at(inst, arrive))
        setAttribute(player, ATTR_MINED, 0)
        registerLogoutListener(player, LOGOUT) { p -> close(p); p.location = SHRINE_OUT }
        if (stage(player) >= LEVER_PULLED && stage(player) < FIND_KENNITH) ezekialFollows(player)
    }

    private fun create(player: Player): Instance {
        val inst = Instance(player, DynamicRegion.create(REGION))
        instances[player.username] = inst
        // Things the map lacks: minecarts and steam vents
        for (c in CARTS) addScenery(29740, at(inst, c), 0, 10)
        val v2 = getAttribute(player, ATTR_VENTS2, 0)
        val v3 = getAttribute(player, ATTR_VENTS3, 0)
        VENTS_TWO.forEachIndexed { i, l -> addScenery(if (v2 and (1 shl i) != 0) 29742 else 29741, at(inst, l), 0, 22) }
        VENTS_THREE.forEachIndexed { i, l -> addScenery(if (v3 and (1 shl i) != 0) 29742 else 29741, at(inst, l), 0, 22) }
        // What this account has already opened
        if (getAttribute(player, ATTR_CRACK, false)) swap(inst, Location.create(2645, 4919, 0), 29750)
        if (getAttribute(player, ATTR_ROCK3, false)) getScenery(at(inst, Location.create(2637, 4917, 2)))?.let { removeScenery(it) }
        // Villagers
        for (w in WATCHES) {
            val p = w.posts[0]
            val npc = spawn(inst, w.npcId, Location.create(p.x, p.y, w.z))
            val g = Guard(w, npc)
            if (solved(player, w.room)) collapse(g)
            inst.guards.add(g)
        }
        // People
        spawn(inst, KENT, Location.create(2632, 4890, 1))
        spawn(inst, CAROLINE, Location.create(2633, 4890, 1))
        spawn(inst, CLIVE, Location.create(2632, 4889, 2))
        spawn(inst, KATHERINE, Location.create(2634, 4889, 2))
        val s = stage(player)
        if (s == IN_MINES) inst.ezekial = spawn(inst, EZEKIAL, Location.create(2633, 4890, 0))
        if (s >= FIND_KENNITH && s < COMPLETE && getAttribute(player, ATTR_LAIR_SEEN, false)) {
            lairPlayers.add(player.username)
            inst.kennith = spawn(inst, KENNITH_LAIR, Location.create(2632, 4890, 0))
            inst.kimberly = spawn(inst, KIMBERLY_BUBBLE, Location.create(2632, 4892, 0))
            inst.ezekial = spawn(inst, EZEKIAL, Location.create(2635, 4889, 0))
        }
        inst.pulse = object : Pulse(1) {
            override fun pulse(): Boolean {
                if (!player.isActive || instances[player.username] !== inst) { cleanup(inst); return true }
                if (!inst.region.borders.insideBorder(player.location)) {
                    if (player.properties.teleportLocation == null) { close(player); return true }
                    return false
                }
                tick(inst)
                return false
            }
        }
        GameWorld.Pulser.submit(inst.pulse!!)
        return inst
    }

    private fun spawn(inst: Instance, id: Int, src: Location): NPC {
        val npc = NPC(id, at(inst, src))
        npc.setWalks(false)
        npc.setRespawn(false)
        npc.init()
        inst.npcs.add(npc)
        return npc
    }

    private fun swap(inst: Instance, src: Location, id: Int) {
        val s = getScenery(at(inst, src)) ?: return
        SceneryBuilder.replace(s, s.transform(id))
    }

    /** Leaves the mines (the copy goes when its owner is out of it). */
    fun close(player: Player) {
        val inst = instances.remove(player.username) ?: return
        lairPlayers.remove(player.username)
        clearLogoutListener(player, LOGOUT)
        cleanup(inst)
    }

    private fun cleanup(inst: Instance) {
        inst.pulse?.stop()
        for (n in inst.npcs) if (n.isActive) n.clear()
        inst.npcs.clear()
    }

    fun leave(player: Player) {
        combust(player)
        close(player)
        teleport(player, SHRINE_OUT)
    }

    // ---- the villagers ----

    private fun tick(inst: Instance) {
        val player = inst.player
        if (player.familiarManager.hasFamiliar()) {
            player.familiarManager.dismiss()
            sendDialogue(player, "This area is too dangerous for a familiar or pet - the villagers might eat it.")
        }
        val here = source(inst, player.location)
        val room = roomAt(here)
        for (g in inst.guards) {
            if (g.down) continue
            val post = g.watch.posts[g.post]
            val tile = at(inst, Location.create(post.x, post.y, g.watch.z))
            if (g.npc.location != tile) {
                if (!g.npc.walkingQueue.isMoving) forceWalk(g.npc, tile, "smart")
            } else if (g.wait-- <= 0) {
                g.post = (g.post + 1) % g.watch.posts.size
                val next = g.watch.posts[g.post]
                g.wait = next.ticks
                g.npc.faceLocation(at(inst, Location.create(next.x + next.face.stepX * 3, next.y + next.face.stepY * 3, g.watch.z)))
            }
            if (g.watch.room == room && !solved(player, room) && sees(inst, g, post.face, player)) {
                caught(player, g, room)
                return
            }
        }
        ezekialTick(inst)
    }

    private fun sees(inst: Instance, g: Guard, face: Direction, player: Player): Boolean {
        if (g.npc.location.z != player.location.z) return false
        val dx = player.location.x - g.npc.location.x
        val dy = player.location.y - g.npc.location.y
        val ahead = dx * face.stepX + dy * face.stepY
        if (ahead <= 0 || ahead > SIGHT) return false
        val side = abs(dx * face.stepY - dy * face.stepX)
        if (side > ahead) return false
        if (crouching(player)) return false
        if (player.properties.teleportLocation != null) return false
        return hasLineOfSight(g.npc, player)
    }

    private fun crouching(player: Player): Boolean {
        val at = getAttribute<Location?>(player, ATTR_CROUCH, null) ?: return false
        return at == player.location
    }

    private fun caught(player: Player, g: Guard, room: Room) {
        sendChat(g.npc, "!")
        lock(player, 2)
        val back = when (room) {
            Room.CAVERN_ONE -> ENTRY_BY_WOODEN
            Room.CAVERN_TWO -> KENT_BY_EAST
            Room.CAVERN_THREE -> CAVERN_TWO_BY_EAST
            else -> ENTRY_IN
        }
        val inst = instance(player) ?: return
        runTask(player, 1) {
            combust(player)
            teleport(player, at(inst, back))
            setAttribute(player, ATTR_MINED, 0)
            sendDialogue(player, "The villagers roughly drag you to the entrance and throw you out of the room.")
        }
    }

    private fun collapse(g: Guard) {
        g.down = true
        g.npc.walkingQueue.reset()
        g.npc.animate(COLLAPSE)
        // Hold the fall: the animation ends on the floor, and is replayed while the player is near.
        val npc = g.npc
        GameWorld.Pulser.submit(object : Pulse(4) {
            override fun pulse(): Boolean {
                if (!npc.isActive) return true
                npc.animate(COLLAPSE)
                return false
            }
        })
    }

    fun solved(player: Player, room: Room): Boolean = when (room) {
        Room.CAVERN_ONE -> stage(player) >= LEVER_PULLED
        Room.CAVERN_TWO -> getAttribute(player, ATTR_VENTS2, 0) == 0xF || stage(player) >= CAVERN_TWO
        Room.CAVERN_THREE -> getAttribute(player, ATTR_VENTS3, 0) == 0xF || stage(player) >= CAVERN_THREE
        else -> true
    }

    // ---- the quest helper's first cavern ----

    /** The weak section of the first cavern's east wall, and the tile to work it from. */
    val WEAK_WALL: Location = Location.create(2645, 4919, 0)
    private val WALL_STAND = Location.create(2644, 4919, 0)
    private val WOODEN_DOOR = Location.create(2637, 4892, 0)

    /** Guard [g]'s facing at tick [t] from now: the post he looks out from then (the tick pulse's turns, played forward). */
    fun faceAt(g: Guard, t: Int): Direction {
        var post = g.post; var wait = g.wait
        repeat(maxOf(0, t - 1)) {
            if (wait <= 0) { post = (post + 1) % g.watch.posts.size; wait = g.watch.posts[post].ticks } else wait--
        }
        return g.watch.posts[post].face
    }

    /** A villager of [room] would see an upright player on [tile] (a copy tile) at tick [t], or a tick either side of it. */
    private fun seenAt(inst: Instance, room: Room, tile: Location, t: Int): Boolean = inst.guards.any { g ->
        if (g.down || g.watch.room != room || g.npc.location.z != tile.z) return@any false
        val at = g.npc.location
        (maxOf(1, t - 1)..t + 1).any { tt ->
            val face = faceAt(g, tt)
            val dx = tile.x - at.x; val dy = tile.y - at.y
            val ahead = dx * face.stepX + dy * face.stepY
            ahead in 1..SIGHT && abs(dx * face.stepY - dy * face.stepX) <= ahead &&
                core.game.world.map.path.Pathfinder.PROJECTILE.find(at, 1, tile, 1, 1, 0, 0, 0, false, core.game.world.map.RegionManager::getClippingFlag).isSuccessful
        }
    }

    private fun unseen(inst: Instance, tile: Location, ticks: IntRange) = ticks.none { seenAt(inst, Room.CAVERN_ONE, tile, it) }

    /** How far ahead the search through tile and tick plans. */
    private const val HORIZON = 60
    /** The first cavern's turns repeat every 60 ticks (15 and 12): a tile unseen for one cycle is never seen. */
    private const val CYCLE = 60

    /** One step from (x,y) by (dx,dy) with the engine's own masks (SmartPathfinder, size 1). */
    private fun canStep(x: Int, y: Int, z: Int, dx: Int, dy: Int): Boolean {
        fun f(ax: Int, ay: Int, m: Int) = core.game.world.map.RegionManager.getClippingFlag(z, ax, ay) and m == 0
        val nx = x + dx; val ny = y + dy
        return when {
            dx == 0 && dy == -1 -> f(nx, ny, 0x12c0102)
            dx == -1 && dy == 0 -> f(nx, ny, 0x12c0108)
            dx == 0 && dy == 1 -> f(nx, ny, 0x12c0120)
            dx == 1 && dy == 0 -> f(nx, ny, 0x12c0180)
            dx == -1 && dy == -1 -> f(nx, ny, 0x12c010e) && f(nx, y, 0x12c0108) && f(x, ny, 0x12c0102)
            dx == -1 && dy == 1 -> f(nx, ny, 0x12c0138) && f(nx, y, 0x12c0108) && f(x, ny, 0x12c0120)
            dx == 1 && dy == -1 -> f(nx, ny, 0x12c0183) && f(nx, y, 0x12c0180) && f(x, ny, 0x12c0102)
            dx == 1 && dy == 1 -> f(nx, ny, 0x12c01e0) && f(nx, y, 0x12c0180) && f(x, ny, 0x12c0120)
            else -> false
        }
    }

    /**
     * The search through tile and tick in the first cavern: from [here] a tile a tick or a tick's wait, never on a tile
     * a villager would see then (nor at the tick a runner would get there running, two tiles a tick). The way to [dest],
     * or to the tile nearest it the horizon reaches, as the tile for each tick from the next; empty when staying is best.
     */
    fun plan(inst: Instance, here: Location, dest: Location): List<Location> {
        val z = here.z
        val seen = HashMap<Long, Boolean>()
        fun key(x: Int, y: Int, t: Int) = (x.toLong() shl 32) or (y.toLong() shl 12) or t.toLong()
        fun clear(x: Int, y: Int, t: Int) = ((t + 1) / 2..t).none { tt -> seen.getOrPut(key(x, y, tt)) { seenAt(inst, Room.CAVERN_ONE, Location(x, y, z), tt) } }
        val safe = HashMap<Pair<Int, Int>, Boolean>()
        fun safeToWait(x: Int, y: Int) = safe.getOrPut(x to y) { Location(x, y, z).let { l -> cartBy(inst, l) != null || unseen(inst, l, 0 until CYCLE) } }
        val parent = HashMap<Long, Long>()
        var frontier = listOf(here.x to here.y)
        // the way ends only where it can be left standing: the wall, or a tile safe to wait on
        var best = key(here.x, here.y, 0); var bestD = if (safeToWait(here.x, here.y)) maxOf(abs(here.x - dest.x), abs(here.y - dest.y)) else Int.MAX_VALUE
        for (t in 0 until HORIZON) {
            val next = LinkedHashSet<Pair<Int, Int>>()
            for ((x, y) in frontier) for (dx in -1..1) for (dy in -1..1) {
                val nx = x + dx; val ny = y + dy
                if (dx == 0 && dy == 0 && !safeToWait(x, y)) continue
                if ((dx != 0 || dy != 0) && !canStep(x, y, z, dx, dy)) continue
                if (roomAt(source(inst, Location(nx, ny, z))) != Room.CAVERN_ONE || (nx to ny) in next || !clear(nx, ny, t + 1)) continue
                next += nx to ny
                parent[key(nx, ny, t + 1)] = key(x, y, t)
                val d = maxOf(abs(nx - dest.x), abs(ny - dest.y))
                if (d < bestD && (d == 0 || safeToWait(nx, ny))) { bestD = d; best = key(nx, ny, t + 1) }
            }
            if (bestD == 0 || next.isEmpty()) break
            frontier = next.toList()
        }
        val way = ArrayList<Location>()
        var k = best
        while ((k and 0xfffL) != 0L) { way.add(0, Location((k shr 32).toInt(), ((k shr 12) and 0xfffff).toInt(), z)); k = parent[k] ?: break }
        return way
    }

    /** The cart beside [tile] a player could crouch behind there (copy tiles), or null. */
    private fun cartBy(inst: Instance, tile: Location): Location? = CARTS.filter { it.z == 0 }.map { at(inst, it) }
        .firstOrNull { abs(it.x - tile.x) + abs(it.y - tile.y) == 1 }

    /**
     * The quest helper's first cavern (puzzle kennith-cavern), as copy tiles: through the entry chamber's wooden door;
     * in the cavern, on toward the weak wall as far as the villagers' coming turns allow, crouching behind a minecart to
     * wait; at the wall, prospect, mine and enter it only while the turns leave time for it; in the tunnel, the lever.
     * Null outside the mines or past the stage.
     */
    fun cavernMove(player: Player): Map<String, Any>? {
        val inst = instance(player) ?: return null
        if (stage(player) != IN_MINES) return null
        val here = player.location
        fun tile(name: String, l: Location) = linkedMapOf<String, Any>("name" to name, "x" to l.x, "y" to l.y, "z" to l.z)
        fun option(o: String, name: String, l: Location) = mapOf("action" to mapOf("option" to o), "target" to tile(name, l))
        fun go(l: Location) = mapOf("action" to mapOf("travel" to true), "target" to tile("the cavern", l) + ("exact" to true))
        val wait = mapOf("action" to mapOf("wait" to true), "target" to tile("the cavern", here))
        when (roomAt(source(inst, here))) {
            Room.ENTRY -> return at(inst, WOODEN_DOOR).let { option("Open", getScenery(it)?.name ?: "Door", it) }
            Room.TUNNEL -> {
                val lever = (2658..2684).flatMap { x -> (4884..4907).mapNotNull { y -> getScenery(at(inst, Location.create(x, y, 0))) } }
                    .firstOrNull { it.id == 29744 } ?: return null
                return option("Use", lever.name, lever.location)
            }
            Room.CAVERN_ONE -> {}
            else -> return null
        }
        val wallAt = at(inst, WEAK_WALL); val stand = at(inst, WALL_STAND)
        val wall = getScenery(wallAt) ?: return null
        // at the wall: its next action, while the turns leave time for it (a catch mid-swing loses the swing)
        if (here == stand) {
            // the north-east watcher looks north 7 ticks in 12, 5 of them unseen with the margin: a swing (3 ticks) fits in 4
            val (o, needs) = when (wall.id) { 29749 -> "Mine" to 4; 29750 -> "Enter" to 2; else -> "Prospect" to 2 }
            if (unseen(inst, here, 1..needs)) return option(o, wall.name, wallAt)
        }
        // on toward the wall by the search's way (tile and tick), which waits only where a wait is safe (a runner's wait
        // lasts until something happens): crouched behind a cart, or on a tile no villager ever sees. Along the way to
        // its first wait or the wall; on a cart's tile whose way starts with a wait, crouch first. The longest clear
        // straight stretch it took before, and the waits on open tiles after it, never got there.
        val crouched = getAttribute<Location?>(player, ATTR_CROUCH, null) == here
        val way = plan(inst, here, stand)
        var stretch = 0
        while (stretch < way.size && way[stretch] != (if (stretch == 0) here else way[stretch - 1])) stretch++
        if (stretch > 0) return go(way[stretch - 1])
        if (!crouched && cartBy(inst, here) != null) return option("Crouch", "Minecart", cartBy(inst, here)!!)
        return wait
    }

    // ---- Ezekial ----

    fun ezekialFollows(player: Player) {
        val inst = instance(player) ?: instances[player.username] ?: return
        val e = inst.ezekial?.takeIf { it.isActive } ?: spawn(inst, EZEKIAL, source(inst, player.location)).also { inst.ezekial = it }
        if (!e.location.withinDistance(player.location, 3)) teleport(e, player.location)
        inst.following = true
    }

    /** Ezekial stays with Clive and Katherine. */
    fun ezekialStays(player: Player) { instance(player)?.following = false }

    private fun ezekialTick(inst: Instance) {
        val e = inst.ezekial ?: return
        if (!inst.following || !e.isActive) return
        val p = inst.player
        if (e.location.z != p.location.z || !e.location.withinDistance(p.location, 12)) { e.properties.teleportLocation = p.location; return }
        if (!e.location.withinDistance(p.location, 2) && !e.walkingQueue.isMoving) forceWalk(e, p.location, "smart")
    }

    /** Ezekial walks up and looks through the next door, then comes back. */
    fun peek(player: Player, npc: NPC) {
        val inst = instance(player) ?: return
        val door = when (roomOf(player)) {
            Room.ENTRY -> Location.create(2636, 4892, 0)
            Room.KENT -> Location.create(2636, 4888, 1)
            Room.CAVERN_THREE -> Location.create(2630, 4923, 2)
            else -> return
        }
        val from = npc.location
        forceWalk(npc, at(inst, door), "smart")
        runTask(npc, 4) { forceWalk(npc, from, "smart") }
    }

    // ---- objects ----

    /** A door of the mines, by its tile. */
    fun door(player: Player, node: Node): Boolean {
        val inst = instance(player) ?: return false
        val d = source(inst, node.location)
        val s = stage(player)
        val to: Location? = when {
            d.z == 0 && d.x == 2628 && d.y == 4888 -> { leave(player); return true }
            d.z == 0 && d.x == 2637 && d.y == 4892 -> CAVERN_ONE_IN
            d.z == 0 && d.x == 2637 && d.y == 4888 -> if (s >= LEVER_PULLED) TUNNEL_BY_METAL else null
            d.z == 0 && d.x == 2628 && d.y == 4923 -> ENTRY_BY_WOODEN
            d.z == 0 && d.x == 2659 && d.y == 4902 -> if (s >= LEVER_PULLED) ENTRY_BY_METAL else null
            d.z == 0 && d.x == 2682 && d.y == 4896 -> KENT_IN
            d.z == 1 && d.x == 2628 -> if (d.y < 4900) TUNNEL_BY_DOOR else KENT_BY_EAST
            d.z == 1 && d.x == 2637 -> CAVERN_TWO_IN
            d.z == 1 && d.x == 2645 -> if (solved(player, Room.CAVERN_TWO)) CAVERN_THREE_IN else { sendMessage(player, "The villagers would see you go through."); return true }
            d.z == 2 && d.x == 2628 && d.y > 4900 -> CAVERN_TWO_BY_EAST
            d.z == 2 && d.x == 2645 -> if (solved(player, Room.CAVERN_THREE)) PARENTS_IN else { sendMessage(player, "The villagers would see you go through."); return true }
            d.z == 2 && d.x == 2628 -> CAVERN_THREE_BY_EAST
            else -> null
        }
        if (to == null) { sendMessage(player, "The door is locked."); return true }
        val leaving = roomOf(player)
        if (leaving == Room.CAVERN_TWO || leaving == Room.CAVERN_THREE) combust(player)
        teleport(player, at(inst, to))
        setAttribute(player, ATTR_MINED, 0)
        removeAttribute(player, ATTR_CROUCH)
        // Behind the metal door, once Clive and Katherine have sent you: Kennith
        if (d.z == 0 && d.x == 2659 && s >= FIND_KENNITH && s < COMPLETE) lair(player, inst)
        return true
    }

    private fun lair(player: Player, inst: Instance) {
        lairPlayers.add(player.username)
        if (inst.kennith?.isActive != true) inst.kennith = spawn(inst, KENNITH_LAIR, Location.create(2632, 4890, 0))
        if (getAttribute(player, ATTR_LAIR_SEEN, false)) {
            if (inst.kimberly?.isActive != true) inst.kimberly = spawn(inst, KIMBERLY_BUBBLE, Location.create(2632, 4892, 0))
            if (inst.ezekial?.isActive != true) inst.ezekial = spawn(inst, EZEKIAL, Location.create(2635, 4889, 0))
        }
    }

    fun crouch(player: Player, node: Node): Boolean {
        animate(player, CROUCH)
        setAttribute(player, ATTR_CROUCH, player.location)
        sendMessage(player, "You crouch behind the minecart.")
        return true
    }

    fun prospectWall(player: Player, node: Node): Boolean {
        val inst = instance(player) ?: return false
        if (node.id == 29747) { sendDialogue(player, "This rock doesn't seem to have any weaknesses."); return true }
        sendDialogue(player, "There seems to be a small crack in this rock; it is weak enough to break through.")
        if (node.id == 29748) swap(inst, source(inst, node.location), 29749)
        return true
    }

    fun mineWall(player: Player, node: Node): Boolean {
        val inst = instance(player) ?: return false
        val tool = SkillingTool.getPickaxe(player)
        if (tool == null) { sendMessage(player, "You need a pickaxe to break through this wall."); return true }
        lock(player, 3)
        animate(player, tool.animation)
        runTask(player, 3) {
            swap(inst, source(inst, node.location), 29750)
            setAttribute(player, ATTR_CRACK, true)
            sendMessage(player, "You knock a hole in the weak wall.")
        }
        return true
    }

    fun enterHole(player: Player, node: Node): Boolean {
        val inst = instance(player) ?: return false
        val h = source(inst, node.location)
        animate(player, CLIMB)
        teleport(player, at(inst, if (h.x >= 2658) CAVERN_ONE_BY_CRACK else TUNNEL_BY_HOLE))
        removeAttribute(player, ATTR_CROUCH)
        return true
    }

    fun lever(player: Player, node: Node): Boolean {
        val inst = instance(player) ?: return false
        animate(player, Animation(2140))
        if (stage(player) != IN_MINES) { sendMessage(player, "Nothing happens."); return true }
        inst.ezekial?.let { if (it.isActive) it.clear() }
        inst.ezekial = spawn(inst, EZEKIAL, TUNNEL_BY_METAL)
        setStage(player, LEVER_PULLED)
        inst.following = true
        sendDialogue(player, "You hear a distinctive click and the door unlocks. Ezekial Lovecraft opens the door and steps through to join you.")
        runTask(player, 1) {
            sendNPCDialogue(player, EZEKIAL, "Thank you for letting me through. Now, let's move on to the next area - we need to find out what the sea slugs are up to.")
        }
        return true
    }

    fun breakRocks(player: Player, node: Node): Boolean {
        val tool = SkillingTool.getPickaxe(player)
        if (tool == null) { sendMessage(player, "You need a pickaxe to break these rocks."); return true }
        lock(player, 3)
        animate(player, tool.animation)
        runTask(player, 3) {
            (node as? Scenery)?.let { removeScenery(it) }
            setAttribute(player, ATTR_ROCK3, true)
        }
        return true
    }

    /** MiningListener asks here first: true when the quest owns this swing at the rubium. */
    @JvmStatic
    fun mineRubium(player: Player, node: Node): Boolean {
        val inst = instance(player) ?: return false
        if (stage(player) >= COMPLETE) return false
        val tool = SkillingTool.getPickaxe(player)
        if (tool == null) { sendMessage(player, "You need a pickaxe to mine this rock."); return true }
        if (!hasLevelDyn(player, core.game.node.entity.skill.Skills.MINING, 46)) { sendMessage(player, "You need a Mining level of 46 to mine this rock."); return true }
        val mined = getAttribute(player, ATTR_MINED, 0)
        val room = roomOf(player)
        val filled = Integer.bitCount(getAttribute(player, if (room == Room.CAVERN_THREE) ATTR_VENTS3 else ATTR_VENTS2, 0))
        if (mined + filled >= 4 || solved(player, room)) {
            sendDialogue(player, "You don't seem to be able to extract the rubium from this rock.")
            return true
        }
        lock(player, 3)
        animate(player, tool.animation)
        runTask(player, 3) {
            if (instance(player) !== inst) return@runTask
            addItemOrDrop(player, RUBIUM)
            rewardXP(player, core.game.node.entity.skill.Skills.MINING, 17.5)
            setAttribute(player, ATTR_MINED, mined + 1)
            val n = amountInInventory(player, RUBIUM)
            sendMessage(player, "You now have $n rubium.")
            sendDialogue(player, "You now have $n rubium.")
        }
        return true
    }

    fun vent(player: Player, node: Node): Boolean {
        val inst = instance(player) ?: return false
        val v = source(inst, node.location)
        val three = v.z == 2
        val list = if (three) VENTS_THREE else VENTS_TWO
        val idx = list.indexOf(Location.create(v.x, v.y, v.z))
        if (idx < 0) return false
        if (!inInventory(player, RUBIUM)) { sendMessage(player, "Steam rises from the vent."); return true }
        val key = if (three) ATTR_VENTS3 else ATTR_VENTS2
        val bits = getAttribute(player, key, 0)
        if (bits and (1 shl idx) != 0) return true
        removeItem(player, RUBIUM)
        val now = bits or (1 shl idx)
        setAttribute(player, key, now)
        swap(inst, v, 29742)
        when {
            now == 0xF -> {
                sendDialogue(player, "The temperature in the room becomes so great that the villagers collapse.")
                for (g in inst.guards) if (g.watch.room == (if (three) Room.CAVERN_THREE else Room.CAVERN_TWO)) collapse(g)
                setStage(player, if (three) CAVERN_THREE else CAVERN_TWO)
            }
            bits == 0 -> sendMessage(player, "You drop a piece of rubium into the steam vent and it immediately starts burning, increasing the temperature of the room.")
            else -> sendMessage(player, "The temperature in the room continues to increase.")
        }
        return true
    }

    /** Rubium carried out of a cavern burns up (during the quest). */
    fun combust(player: Player) {
        if (stage(player) >= COMPLETE) return
        val n = amountInInventory(player, RUBIUM)
        if (n <= 0) return
        removeItem(player, core.game.node.item.Item(RUBIUM, n))
        impact(player, RandomFunction.random(1, 4))
        sendDialogue(player, "Your rubium suddenly combusts! It was probably destabilised by all that sneaking about and subtle changes in air pressure.")
        runTask(player, 2) { sendPlayerDialogue(player, "Ouch! That burns!") }
    }

    // ---- Kennith ----

    fun revealPowers(player: Player) {
        val k = instance(player)?.kennith ?: return
        k.animate(Animation(1818))
        k.graphics(Graphics(1577))
    }

    fun trapKimberly(player: Player) {
        val inst = instance(player) ?: return
        if (inst.kimberly?.isActive != true) inst.kimberly = spawn(inst, KIMBERLY_BUBBLE, Location.create(2632, 4892, 0))
        inst.kimberly?.graphics(Graphics(1576))
        inst.ezekial?.let { if (it.isActive) it.clear() }
        inst.ezekial = spawn(inst, EZEKIAL, ENTRY_BY_METAL)
        inst.following = false
        forceWalk(inst.ezekial!!, at(inst, Location.create(2635, 4889, 0)), "smart")
    }

    fun revealDone(player: Player) {
        setAttribute(player, ATTR_LAIR_SEEN, true)
        if (getVarbit(player, KennithsConcerns.VB_TRAIN) == 0) setVarbit(player, KennithsConcerns.VB_TRAIN, RandomFunction.random(1, 4), true)
        setStage(player, FIND_TRAIN)
    }

    /** Talking to Kennith once he has Kimberly: he electrocutes you. */
    fun zap(player: Player) {
        val k = instance(player)?.kennith ?: return
        k.animate(Animation(1818))
        player.graphics(Graphics(1577))
        impact(player, RandomFunction.random(1, 4))
        sendMessage(player, "Kennith casts a spell and electrocutes you!")
    }

    fun throwTrain(player: Player) {
        val inst = instance(player) ?: return
        animate(player, Animation(385))
        removeItem(player, KennithsConcerns.TRAIN)
        inst.kennith?.transform(KENNITH_TRAIN)
    }

    fun kimberlyLeaves(player: Player) {
        val inst = instance(player) ?: return
        val k = inst.kimberly ?: return
        forceWalk(k, at(inst, ENTRY_BY_WOODEN), "smart")
        runTask(k, 4) { if (k.isActive) k.clear() }
    }

    fun kentArrives(player: Player) {
        val inst = instance(player) ?: return
        inst.kent = spawn(inst, KENT, ENTRY_BY_WOODEN)
        forceWalk(inst.kent!!, at(inst, Location.create(2633, 4889, 0)), "smart")
    }

    fun familyLeaves(player: Player) {
        val inst = instance(player) ?: return
        inst.kent?.let { if (it.isActive) it.clear() }
        inst.kennith?.let { if (it.isActive) it.clear() }
        inst.ezekial?.let { forceWalk(it, player.location, "smart") }
    }

    fun finish(player: Player) {
        lairPlayers.remove(player.username)
        if (!KennithsConcerns.complete(player)) finishQuest(player, Quests.KENNITHS_CONCERNS)
    }

    fun openTrain(player: Player, npc: NPC): Boolean {
        if (stage(player) != FIND_TRAIN || !inInventory(player, KennithsConcerns.TRAIN)) return false
        DialogueLabeller.open(player, TrainEndingDialogue(), npc)
        return true
    }
}
