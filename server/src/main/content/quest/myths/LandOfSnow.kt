package content.quest.myths

import content.data.skill.SkillingTool
import content.quest.myths.MythsOfTheWhiteLands.Companion.ARRIVED
import content.quest.myths.MythsOfTheWhiteLands.Companion.ENCHANTED_STONES
import content.quest.myths.MythsOfTheWhiteLands.Companion.FAINTED
import content.quest.myths.MythsOfTheWhiteLands.Companion.GOT_STONES
import content.quest.myths.MythsOfTheWhiteLands.Companion.STONES
import content.quest.myths.MythsOfTheWhiteLands.Companion.STUDIED
import content.quest.myths.MythsOfTheWhiteLands.Companion.VB_CRAFT_WALL
import content.quest.myths.MythsOfTheWhiteLands.Companion.VB_NICHE_EAST
import content.quest.myths.MythsOfTheWhiteLands.Companion.VB_NICHE_WEST
import content.quest.myths.MythsOfTheWhiteLands.Companion.VB_STONES
import content.quest.myths.MythsOfTheWhiteLands.Companion.VB_TRIES
import content.quest.myths.MythsOfTheWhiteLands.Companion.VB_WC_WALL
import content.quest.myths.MythsOfTheWhiteLands.Companion.paintingSeen
import content.quest.myths.MythsOfTheWhiteLands.Companion.setStage
import content.quest.myths.MythsOfTheWhiteLands.Companion.stage
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.net.packet.out.ClearScenery
import core.net.packet.out.ConstructScenery
import core.net.packet.out.UpdateAreaPosition
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * The Land of Snow: the snowfield Isidor teleports to (map region 8282) and the six icy caverns plus the yeti's cave
 * under it (region 8025, seven 16-tile rooms). On the ice a step is a slide: the player keeps going the way the
 * first step pointed until something stops them, on the map's own collision. A slide that ends in a cavern's east
 * doorway carries on into the next cavern.
 *
 * The sixth cavern's two stone blocks and the yeti are this player's own (sent to that player's client only, never
 * placed in the world), so players never share a puzzle. The block start tiles are this build's: the wiki's 2009 and
 * current move lists for that cavern do not reproduce on this map's collision, and its images were not available
 * offline; [Room6.solve] finds the answer for whatever the blocks' state is, for quest_helper and travel.
 */
object LandOfSnow {
    val ARRIVAL = Location(2071, 5802, 0)       // south of the return portal; S, NE, E reaches the cave mouth
    val CAVE_MOUTH = Location(2093, 5795, 0)    // west of the Cave entrance (41665)
    val TOWER = Location(3106, 3163, 1)         // beside Isidor, in the Wizards' Tower's west room upstairs
    val LEDGE_WEST = Location(2001, 5726, 1)    // the sixth cavern's upper ledge, from the fifth cavern's crevice
    val LEDGE_EAST = Location(2014, 5726, 1)
    val ROOM5_CREVICE_SIDE = Location(1998, 5723, 0)
    val YETI_PLATFORM = Location(2018, 5723, 0) // the ice platform north-west of the yeti, by the painting and the pipe
    val YETI_SPOT = Location(2027, 5720, 0)
    val STONES_SPOT = Location(2029, 5717, 0)

    const val CAVES = 8025
    const val FIELD = 8282
    const val YETI_OBJECT = 41685
    const val BLOCK_OBJECT = 41640
    const val SLIDE_CYCLES_PER_TILE = 15

    /** A cavern: its 16x16 box, where its archway puts a player, its east doorway and where that leads. */
    class Room(val n: Int, val x: Int, val y: Int, val start: Location, val door: Location?, val moves: List<String>) {
        fun contains(l: Location) = l.z == 0 && l.x in x until x + 16 && l.y in y until y + 16
    }

    val ROOMS = listOf(
        Room(1, 1984, 5696, Location(1985, 5702, 0), Location(1999, 5702, 0), listOf("NE", "E", "N", "SE")),
        Room(2, 2000, 5696, Location(2001, 5702, 0), Location(2015, 5702, 0), listOf("E", "SW", "E", "N", "E")),
        Room(3, 2016, 5696, Location(2017, 5702, 0), Location(2031, 5702, 0), listOf("N", "SE", "N", "E", "S", "E")),
        Room(4, 2032, 5696, Location(2033, 5702, 0), Location(2047, 5702, 0), listOf("NE", "N", "E", "N", "SE", "SW", "E")),
        Room(5, 1984, 5712, Location(1985, 5718, 0), Location(1999, 5719, 0), listOf("E", "NW", "E", "SW", "E")),
        Room(6, 2000, 5712, Location(2001, 5719, 0), Location(2015, 5719, 0), emptyList()),
        Room(7, 2016, 5712, Location(2017, 5719, 0), null, emptyList()),
    )
    /** The fifth cavern's way to its crevice, from its east doorway (where the sixth cavern's archway puts you). */
    val ROOM5_EAST = Location(1999, 5719, 0)
    val ROOM5_TO_CREVICE = listOf("N", "W", "N", "E")
    val FIELD_MOVES = listOf("S", "NE", "E")

    fun room(l: Location): Room? = ROOMS.firstOrNull { it.contains(l) }
    fun room(n: Int): Room = ROOMS[n - 1]

    /** Tiles that are not ice: the platforms. */
    private fun platform(l: Location) = l.x in 2017..2018 && l.y in 5722..5726 || l.x in 2040..2043 && l.y in 5698..5699

    fun onIce(l: Location): Boolean {
        if (l.z != 0) return false
        if (l.regionId == FIELD) return true
        return l.regionId == CAVES && room(l) != null && !platform(l)
    }

    // ---- sliding ----------------------------------------------------------------------------------------------

    fun canStep(z: Int, x: Int, y: Int, dx: Int, dy: Int): Boolean =
        Direction.getDirection(dx, dy).canMoveFrom(z, x, y) { zz, xx, yy -> RegionManager.getClippingFlag(zz, xx, yy) }

    /** Where a slide from [from] in (dx, dy) stops, with [blocked] tiles (this player's stone blocks) in the way. */
    fun slideEnd(from: Location, dx: Int, dy: Int, blocked: Collection<Location> = emptyList()): Location {
        var x = from.x
        var y = from.y
        var n = 0
        while (n < 40 && canStep(from.z, x, y, dx, dy) && blocked.none { it.x == x + dx && it.y == y + dy }) { x += dx; y += dy; n++ }
        return Location(x, y, from.z)
    }

    /** For the travel planner: where this player's step from (x, y, z) in (dx, dy) slides to, as [slide] moves it. */
    fun slideFor(player: Player, x: Int, y: Int, z: Int, dx: Int, dy: Int): Location {
        val from = Location(x, y, z)
        val room6 = room(from)?.n == 6
        if (room6 && Room6.blockAt(player, Location(x + dx, y + dy, 0)) >= 0) return from // a push, not a slide
        return slideEnd(from, dx, dy, if (room6) Room6.blocks(player) else emptyList())
    }

    fun delta(dir: String): Pair<Int, Int> = Pair(
        (if ('E' in dir) 1 else 0) - (if ('W' in dir) 1 else 0),
        (if ('N' in dir) 1 else 0) - (if ('S' in dir) 1 else 0))

    /** A step on the ice became a slide in its direction (from [LandOfSnowZone.move]). */
    fun slide(player: Player, dx: Int, dy: Int) {
        val from = player.location
        val room = room(from)
        if (room?.n == 6) {
            val ahead = Location(from.x + dx, from.y + dy, 0)
            val i = Room6.blockAt(player, ahead)
            if (i >= 0) { if (dx == 0 || dy == 0) Room6.push(player, i, dx, dy); return }
        }
        val end = slideEnd(from, dx, dy, if (room?.n == 6) Room6.blocks(player) else emptyList())
        if (end == from) return
        val tiles = maxOf(Math.abs(end.x - from.x), Math.abs(end.y - from.y))
        // forceMove calls back before it sets the player down on [end]: the doorway is looked at the tick after
        forceMove(player, from, end, 0, tiles * SLIDE_CYCLES_PER_TILE, Direction.getDirection(dx, dy), -1) { runTask(player, 1) { arrived(player, dx) } }
    }

    /** After a slide: a doorway leads on; the yeti cave's west side leads back to the sixth cavern. */
    private fun arrived(player: Player, dx: Int) {
        val here = player.location
        val room = room(here) ?: return
        if (room.n == 7) {
            if (dx < 0 && here.x <= 2017 && here.y == 5719) teleport(player, Location(2014, 5719, 0))
            return
        }
        if (here != room.door) return
        when (room.n) {
            4 -> enterRoom(player, room(5))
            6 -> Yeti.enter(player)
            else -> enterRoom(player, room(room.n + 1))
        }
    }

    fun enterRoom(player: Player, room: Room, at: Location = room.start) {
        teleport(player, at)
        if (room.n == 6) Room6.reset(player)
    }

    // ---- what the player sees that no one else does -------------------------------------------------------------

    fun show(player: Player, id: Int, at: Location, rotation: Int = 0, clear: Boolean = false) {
        val s = Scenery(id, at, 10, rotation)
        val buffer = UpdateAreaPosition.getChunkUpdateBuffer(player, RegionManager.getRegionChunk(at).currentBase)
        if (clear) ClearScenery.write(buffer, s) else ConstructScenery.write(buffer, s)
        player.session.write(buffer)
    }

    // ---- the sixth cavern's stone blocks ----------------------------------------------------------------------

    object Room6 {
        val START = listOf(Location(2005, 5714, 0), Location(2008, 5716, 0))
        val NICHE_X = intArrayOf(2005, 2008)
        const val NICHE_Y = 5725
        private val ATTR = arrayOf("/save:myths:block0", "/save:myths:block1")
        const val ATTR_LOOSE = "/save:myths:blocks-loose"

        fun placed(player: Player, i: Int) = getVarbit(player, if (i == 0) VB_NICHE_WEST else VB_NICHE_EAST) == 1
        fun bothPlaced(player: Player) = placed(player, 0) && placed(player, 1)

        private fun pos(player: Player, i: Int): Location? {
            if (placed(player, i)) return null
            val v = getAttribute(player, ATTR[i], -1)
            return if (v < 0) START[i] else Location(v / 10000, v % 10000, 0)
        }

        fun blocks(player: Player): List<Location> = (0..1).mapNotNull { pos(player, it) }
        fun blockAt(player: Player, l: Location) = (0..1).firstOrNull { pos(player, it) == l } ?: -1

        /** Back to their start tiles, as a relog puts them; blocks already in a niche stay there. */
        fun reset(player: Player) {
            for (i in 0..1) if (!placed(player, i)) {
                pos(player, i)?.let { show(player, BLOCK_OBJECT, it, clear = true) }
                removeAttribute(player, ATTR[i])
                show(player, BLOCK_OBJECT, START[i])
            }
        }

        fun push(player: Player, i: Int, dx: Int, dy: Int) {
            if (!getAttribute(player, ATTR_LOOSE, false)) {
                sendMessage(player, "The block is frozen solid to the ice.")
                return
            }
            val from = pos(player, i) ?: return
            val other = pos(player, 1 - i)
            var x = from.x
            var y = from.y
            var into = -1
            while (canStep(0, x, y, dx, dy) && !(other != null && other.x == x + dx && other.y == y + dy)) {
                x += dx; y += dy
                if (dy == 1 && y == NICHE_Y && x in NICHE_X) {
                    // a filled niche stops the block below it
                    if (placed(player, NICHE_X.indexOf(x))) y -= 1 else into = NICHE_X.indexOf(x)
                    break
                }
            }
            if (x == from.x && y == from.y) {
                sendMessage(player, "The block won't move any further that way.")
                return
            }
            show(player, BLOCK_OBJECT, from, clear = true)
            if (into >= 0) {
                // block i fills niche [into]; the niche shows the block itself (its morph, 41664). Blocks are tracked
                // by niche index, so the one still loose takes the other index
                if (into != i) {
                    val o = pos(player, into)
                    if (o != null) setAttribute(player, ATTR[i], o.x * 10000 + o.y) else removeAttribute(player, ATTR[i])
                    removeAttribute(player, ATTR[into])
                } else removeAttribute(player, ATTR[i])
                setVarbit(player, if (into == 0) VB_NICHE_WEST else VB_NICHE_EAST, 1, true)
                sendMessage(player, "The block slides into the niche in the ledge.")
                return
            }
            setAttribute(player, ATTR[i], x * 10000 + y)
            show(player, BLOCK_OBJECT, Location(x, y, 0))
        }

        /**
         * The moves that put both blocks in their niches from the player's tile and this player's blocks, breadth
         * first over the live collision ("push N" is a push; the rest are slides), or empty when already done.
         */
        fun solve(player: Player, from: Location = player.location): List<Pair<String, Location>> {
            val dirs = listOf("N", "S", "E", "W", "NE", "SE", "NW", "SW")
            data class S(val p: Location, val b: List<Location?>)
            val start = S(from, listOf(pos(player, 0), pos(player, 1)))
            if (start.b.all { it == null }) return emptyList()
            val prev = HashMap<S, Pair<S, Pair<String, Location>>?>()
            prev[start] = null
            val queue = ArrayDeque<S>()
            queue.add(start)
            var found: S? = null
            while (queue.isNotEmpty() && found == null && prev.size < 200000) {
                val c = queue.removeFirst()
                for (d in dirs) {
                    val (dx, dy) = delta(d)
                    val ahead = Location(c.p.x + dx, c.p.y + dy, 0)
                    val bi = c.b.indexOfFirst { it == ahead }
                    val next: S
                    val label: String
                    if (bi >= 0) {
                        if (dx != 0 && dy != 0) continue
                        val other = c.b[1 - bi]
                        var x = ahead.x; var y = ahead.y; var moved = false; var done = false
                        while (canStep(0, x, y, dx, dy) && !(other != null && other.x == x + dx && other.y == y + dy)) {
                            x += dx; y += dy; moved = true
                            if (dy == 1 && y == NICHE_Y && x in NICHE_X) { done = true; break }
                        }
                        if (!moved) continue
                        val nb = c.b.toMutableList()
                        nb[bi] = if (done) null else Location(x, y, 0)
                        next = S(c.p, nb)
                        label = "push $d"
                    } else {
                        val end = slideEnd(c.p, dx, dy, c.b.filterNotNull())
                        if (end == c.p) continue
                        next = S(end, c.b)
                        label = d
                    }
                    if (prev.containsKey(next)) continue
                    prev[next] = Pair(c, Pair(label, next.p))
                    if (next.b.all { it == null }) { found = next; break }
                    queue.add(next)
                }
            }
            val out = ArrayList<Pair<String, Location>>()
            var k = found ?: return emptyList()
            while (true) { val p = prev[k] ?: break; out.add(0, p.second); k = p.first }
            return out
        }
    }

    // ---- the yeti -----------------------------------------------------------------------------------------------

    object Yeti {
        const val ATTR_TRIES_SHOWN = "myths:yeti-hint"

        /** The yeti's cave from the sixth cavern's doorway: its scream throws a player back until it is knocked out. */
        fun enter(player: Player) {
            teleport(player, room(7).start)
            show(player, YETI_OBJECT, YETI_SPOT)
            if (stage(player) >= FAINTED) return
            lock(player, 4)
            setAttribute(player, Room6.ATTR_LOOSE, true)
            val tries = minOf(getVarbit(player, VB_TRIES) + 1, 7)
            setVarbit(player, VB_TRIES, tries, true)
            sendMessage(player, "The yeti screams! The noise blasts you back across the ice.")
            runTask(player, 2) {
                LandOfSnow.enterRoom(player, room(6), room(6).start)
                sendMessage(player, "The scream has shaken the stone blocks loose.")
                if (tries >= 3 && !Room6.bothPlaced(player)) sendMessage(player, "Perhaps you could push the loose blocks into the niches along the north wall.")
            }
        }

        fun shout(player: Player) {
            if (stage(player) < STUDIED) {
                sendMessage(player, "Nothing interesting happens.")
                return
            }
            lock(player, 3)
            sendChat(player, "Hey! Heeeeeeeeey!")
            runTask(player, 2) {
                if (stage(player) < FAINTED) setStage(player, FAINTED)
                sendMessage(player, "The yeti becomes unconscious.")
            }
        }
    }

    // ---- quest_helper and travel -------------------------------------------------------------------------------

    /** Every tile the answer's slides cross, for this player (the sixth cavern's from its start tile). */
    fun safe(player: Player): Set<Location> {
        // the planner asks once per area per plan: the answer only changes when this player's blocks move
        val key = Room6.blocks(player).joinToString()
        val cached = getAttribute<Pair<String, Set<Location>>?>(player, "myths:safe", null)
        if (cached != null && cached.first == key) return cached.second
        val out = LinkedHashSet<Location>()
        fun walk(from: Location, moves: List<String>, blocked: List<Location> = emptyList()) {
            var at = from
            out.add(at)
            for (m in moves) {
                val (dx, dy) = delta(m)
                val end = slideEnd(at, dx, dy, blocked)
                var x = at.x; var y = at.y
                while (x != end.x || y != end.y) { x += dx; y += dy; out.add(Location(x, y, at.z)) }
                at = end
            }
        }
        walk(ARRIVAL, FIELD_MOVES)
        for (r in ROOMS) if (r.moves.isNotEmpty()) walk(r.start, r.moves)
        walk(ROOM5_EAST, ROOM5_TO_CREVICE)
        walk(room(6).start, listOf("E"))
        walk(room(7).start, listOf("E"))
        for ((_, at) in Room6.solve(player, room(6).start)) out.add(at)
        setAttribute(player, "myths:safe", Pair(key, out as Set<Location>))
        return out
    }
}

/** The ice and the caverns' rules. */
object LandOfSnowZone : MapZone("Land of Snow", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
    override fun configure() {
        registerRegion(LandOfSnow.CAVES)
        registerRegion(LandOfSnow.FIELD)
    }

    override fun move(e: Entity, from: Location, to: Location): Boolean {
        val player = e as? Player ?: return true
        if (from.z == 1 && to.z == 1 && to.y == 5726 && (to.x == 2005 && getVarbit(player, VB_NICHE_WEST) == 0 || to.x == 2008 && getVarbit(player, VB_NICHE_EAST) == 0)) {
            sendMessage(player, "There's a gap in the ledge here.")
            return false
        }
        if (!LandOfSnow.onIce(from)) return true
        val dx = Integer.signum(to.x - from.x)
        val dy = Integer.signum(to.y - from.y)
        if (dx == 0 && dy == 0) return true
        LandOfSnow.slide(player, dx, dy)
        return false
    }

    /** "If you try to teleport outta here without it being enchanted, at best it won't let you." */
    override fun teleport(e: Entity, type: Int, node: Node?): Boolean {
        val player = e as? Player ?: return true
        if (type != -1 && inInventory(player, STONES)) {
            sendMessage(player, "The stones are too cold to teleport with.")
            return false
        }
        return true
    }
}

class LandOfSnowListeners : InteractionListener {
    /** Objects on the ice are used from where the player stands: nobody walks on the ice. */
    private val ICE_OBJECTS = intArrayOf(41665, 41681, 41671, 41667, 41669, 41672, 41675, 41678, 41679, 41682, 41683, 41684, 41748, 41676, 41677)

    private fun near(player: Player, node: Node, range: Int = 4): Boolean {
        if (player.location.z == node.location.z && player.location.getDistance(node.location) <= range + 1) return true
        sendMessage(player, "You can't reach that from here.")
        return false
    }

    override fun defineDestinationOverrides() {
        for (id in ICE_OBJECTS) setDest(IntType.SCENERY, id) { e, _ -> e.location }
    }

    override fun defineListeners() {
        ZoneBuilder.configure(LandOfSnowZone)

        on(41681, IntType.SCENERY, "exit") { player, node ->
            if (!near(player, node)) return@on true
            if (inInventory(player, STONES)) { sendMessage(player, "The stones are too cold to teleport with."); return@on true }
            teleport(player, LandOfSnow.TOWER)
            return@on true
        }

        on(41665, IntType.SCENERY, "squeeze-through") { player, node ->
            if (!near(player, node)) return@on true
            lock(player, 2)
            runTask(player, 1) { LandOfSnow.enterRoom(player, LandOfSnow.room(1)) }
            return@on true
        }

        on(41671, IntType.SCENERY, "exit-room") { player, node ->
            val room = LandOfSnow.room(node.location) ?: return@on true
            if (LandOfSnow.room(player.location) != room) { sendMessage(player, "You can't reach that from here."); return@on true }
            // the sixth cavern's archway leads back into the fifth, at its east doorway
            if (room.n == 6) LandOfSnow.enterRoom(player, LandOfSnow.room(5), LandOfSnow.ROOM5_EAST)
            else LandOfSnow.enterRoom(player, room)
            return@on true
        }

        on(41671, IntType.SCENERY, "exit-cave") { player, node ->
            val room = LandOfSnow.room(node.location) ?: return@on true
            if (LandOfSnow.room(player.location) != room) { sendMessage(player, "You can't reach that from here."); return@on true }
            teleport(player, LandOfSnow.CAVE_MOUTH)
            if (stage(player) == GOT_STONES && inInventory(player, STONES)) runTask(player, 1) { SnowImps.meet(player) }
            return@on true
        }

        on(intArrayOf(41667, 41668, 41669, 41670), IntType.SCENERY, "squeeze-through") { player, node ->
            val l = node.location
            val to = when {
                node.id == 41667 -> LandOfSnow.LEDGE_WEST
                node.id == 41668 -> LandOfSnow.ROOM5_CREVICE_SIDE
                node.id == 41670 -> LandOfSnow.YETI_PLATFORM
                node.id == 41669 && l.x == 2016 -> LandOfSnow.LEDGE_EAST
                else -> null
            } ?: return@on true
            if (node.id == 41667 || node.id == 41669) { if (!near(player, node)) return@on true }
            lock(player, 2)
            runTask(player, 1) {
                teleport(player, to)
                if (node.id == 41670) LandOfSnow.show(player, LandOfSnow.YETI_OBJECT, LandOfSnow.YETI_SPOT)
            }
            return@on true
        }

        // the cave painting beside the yeti: it shows how to knock the yeti out
        on(41672, IntType.SCENERY, "study") { player, node ->
            if (!near(player, node)) return@on true
            sendMessage(player, "The painting shows a figure shouting down a pipe, and a yeti falling over.")
            paintingSeen(player, 0)
            if (stage(player) in ARRIVED until STUDIED) setStage(player, STUDIED)
            return@on true
        }

        on(intArrayOf(41678, 41679), IntType.SCENERY, "shout-in") { player, node ->
            if (!near(player, node)) return@on true
            LandOfSnow.Yeti.shout(player)
            return@on true
        }

        on(intArrayOf(41682, 41683), IntType.SCENERY, "pick-up") { player, node ->
            if (!near(player, node)) return@on true
            if (stage(player) < FAINTED) { sendMessage(player, "You'd better not, while the yeti's awake."); return@on true }
            if (inInventory(player, STONES) || inInventory(player, ENCHANTED_STONES)) { sendMessage(player, "You already have the stones."); return@on true }
            if (!addItem(player, STONES)) { sendMessage(player, "You don't have enough inventory space."); return@on true }
            setVarbit(player, VB_STONES, 1, true)
            sendMessage(player, "You pick up the stones.")
            if (stage(player) < GOT_STONES) setStage(player, GOT_STONES)
            return@on true
        }

        // the fourth cavern's roots and the painting on the raised platform: 10,000 Agility experience (55 Agility)
        on(41684, IntType.SCENERY, "climb") { player, node ->
            if (!near(player, node)) return@on true
            if (getAttribute(player, "myths:on-roots", false)) {
                removeAttribute(player, "myths:on-roots")
                LandOfSnow.enterRoom(player, LandOfSnow.room(4))
                return@on true
            }
            if (!hasLevelDyn(player, Skills.AGILITY, 55)) { sendMessage(player, "You need an Agility level of 55 to climb these roots."); return@on true }
            lock(player, 2)
            setAttribute(player, "myths:on-roots", true)
            runTask(player, 1) { teleport(player, Location(2042, 5698, 0)) }
            return@on true
        }

        on(41675, IntType.SCENERY, "study") { player, node ->
            if (!near(player, node, 2)) return@on true
            if (!getAttribute(player, "myths:on-roots", false)) { sendMessage(player, "You can't reach that from here."); return@on true }
            sendMessage(player, "The painting shows a figure climbing roots to a high ledge.")
            paintingSeen(player, 1)
            if (!getAttribute(player, "/save:myths:agility-done", false)) {
                setAttribute(player, "/save:myths:agility-done", true)
                rewardXP(player, Skills.AGILITY, 10000.0)
            }
            return@on true
        }

        // the walls hiding paintings: 2,000 Crafting (30, hammer and chisel) and 20,000 Woodcutting (80, an axe)
        on(intArrayOf(41748, 41676), IntType.SCENERY, "clear") { player, node ->
            if (!near(player, node)) return@on true
            if (!canClear(player)) return@on true
            if (!hasLevelDyn(player, Skills.CRAFTING, 30)) { sendMessage(player, "You need a Crafting level of 30 to clear this wall."); return@on true }
            if (!inInventory(player, Items.HAMMER_2347) || !inInventory(player, Items.CHISEL_1755)) { sendMessage(player, "You need a hammer and chisel to clear this wall."); return@on true }
            setVarbit(player, VB_CRAFT_WALL, 1, true)
            rewardXP(player, Skills.CRAFTING, 2000.0)
            sendMessage(player, "You chip the ice away from the wall, revealing a painting.")
            return@on true
        }
        on(intArrayOf(41747, 41673), IntType.SCENERY, "clear") { player, _ ->
            if (!canClear(player)) return@on true
            if (!hasLevelDyn(player, Skills.WOODCUTTING, 80)) { sendMessage(player, "You need a Woodcutting level of 80 to clear these roots."); return@on true }
            if (SkillingTool.getHatchet(player) == null) { sendMessage(player, "You need an axe to clear these roots."); return@on true }
            setVarbit(player, VB_WC_WALL, 1, true)
            rewardXP(player, Skills.WOODCUTTING, 20000.0)
            sendMessage(player, "You cut the roots away from the wall, revealing a painting.")
            return@on true
        }
        on(intArrayOf(41748, 41677), IntType.SCENERY, "study") { player, node ->
            if (!near(player, node)) return@on true
            sendMessage(player, "The painting shows figures sliding across the ice.")
            paintingSeen(player, 2)
            return@on true
        }
        on(intArrayOf(41747, 41674), IntType.SCENERY, "study") { player, _ ->
            sendMessage(player, "The painting shows two blocks pushed into a ledge, and a figure crossing it.")
            paintingSeen(player, 3)
            return@on true
        }
    }

    /** "If trying to clear the wall before the last room." */
    private fun canClear(player: Player): Boolean {
        if (stage(player) >= FAINTED) return true
        sendPlayerDialogue(player, "This must be the hidden knowledge Explorer Jack was talking about. I should probably focus on getting the stones to Explorer Jack first, though.")
        return false
    }
}

/** The three snow imps waiting outside the cave for the player with the stones. */
object SnowImps {
    private val SPOTS = listOf(Location(2091, 5797, 0), Location(2090, 5793, 0), Location(2089, 5796, 0))
    private val IDS = intArrayOf(NPCs.MARVIN_8512, NPCs.MARIUS_8513, NPCs.BENNY_8514)

    fun meet(player: Player) {
        val imps = IDS.mapIndexed { i, id ->
            NPC.create(id, SPOTS[i]).also { it.setWalks(false); it.setRespawn(false); it.init(); face(it, player) }
        }
        runWorldTask(120) { imps.forEach { if (it.isActive) it.clear() } }
        DialogueLabeller.open(player, SnowImpsDialogue(), imps[2])
    }
}
