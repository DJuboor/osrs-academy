package content.quest.ratcatchers

import content.data.Quests
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.plugin.Initializable
import core.plugin.Plugin
import core.tools.RandomFunction
import org.rs09.consts.NPCs

/**
 * Jimmy Dazzler's client's mansion, reached only by his directions: twelve guards on their rounds and the party's
 * guests. A guard who sees the player (in front of him, within four tiles, nothing in between) or a guest the player
 * walks up to sends the player back to the last of the three save points reached: the gates, the hedge in the middle
 * of the garden, the balcony at the top of the trellis (2009 walkthrough). The cat is never noticed.
 */
@Initializable
class Mansion : MapZone("Ratcatchers mansion", true), Plugin<Unit> {

    companion object {
        val GROUNDS = ZoneBorders(2821, 5061, 2874, 5120) // every plane
        val ARDOUGNE_RETURN = Location(2562, 3318, 0)
        private const val ATTR_SAVE = "/save:ratcatchers:mansion-save"
        private val SAVE_POINTS = arrayOf(Location(2847, 5066, 0), Location(2847, 5101, 0), Location(2848, 5104, 1))
        private val HEDGE = ZoneBorders(2845, 5099, 2849, 5103, 0, true)

        /** Each guard (530 ids 2962..2973, the OSRS spawn tiles in the same order) walks between two points. */
        internal val ROUNDS = arrayOf(
            Location(2849, 5087, 0) to Location(2849, 5080, 0), Location(2846, 5087, 0) to Location(2846, 5080, 0),
            Location(2840, 5067, 0) to Location(2834, 5067, 0), Location(2840, 5076, 0) to Location(2834, 5076, 0),
            Location(2826, 5100, 0) to Location(2826, 5090, 0), Location(2836, 5105, 0) to Location(2829, 5105, 0),
            Location(2856, 5067, 0) to Location(2862, 5067, 0), Location(2855, 5076, 0) to Location(2862, 5076, 0),
            Location(2869, 5100, 0) to Location(2869, 5090, 0), Location(2859, 5105, 0) to Location(2866, 5105, 0),
            // upstairs (see Ratcatchers' notes): the corridor's middle, and pacing in the hall, so no guard sees the balcony's
            // save point or the trellis top (the source has the checkpoint "on the balcony behind the wall")
            Location(2842, 5100, 1) to Location(2850, 5100, 1), Location(2846, 5093, 1) to Location(2848, 5093, 1))
        private val GUESTS = intArrayOf(NPCs.CERIL_CARNILLEAN_2953, NPCs.COUNCILLOR_HALGRIVE_2954, 2955, 2956, 2957, 2958, 2959, 2960, NPCs.ALI_MORRISANE_2961)

        /** The guards' idle talk (RS transcript, "Usual overhead dialogue of the guards"). */
        private val CHATTER = arrayOf("Can't wait for the weekend.", "These night shifts just go on and on.", "Wheres that relief guard?", "Why me?",
            "I'd kill for a kebab.", "10 green bottles sit.. *Whistles*", "Dum dum dum de dum Hey!", "Why isn't it 6 already?", "I miss Billy and Bob *sighs*",
            "Exciting new post he said.", "*Whistles*", "*sings* If I had 3 wil....", "I'm hungry.", "I need a new job.", "I am so bored")

        val guards = ArrayList<NPC>()
        /** Each guard's leg of his round: false walking to the second point, true back to the first. */
        private val legs = BooleanArray(ROUNDS.size)
        private var watching: Pulse? = null

        /** The player reached save point [n]; a later one is never lost to an earlier. */
        fun reached(player: Player, n: Int) { if (n == 0 || n > getAttribute(player, ATTR_SAVE, 0)) setAttribute(player, ATTR_SAVE, n) }

        private fun spawnGuards() {
            if (guards.isNotEmpty()) return
            legs.fill(false)
            ROUNDS.forEachIndexed { i, (a, _) ->
                guards.add(NPC(NPCs.GUARD_2962 + i, a).also { it.isRespawn = false; it.isWalks = false; it.setNeverWalks(true); it.init() })
            }
        }

        private fun sees(npc: NPC, player: Player, guard: Boolean): Boolean {
            if (npc.location.z != player.location.z || !npc.isActive) return false
            val d = npc.location.getDistance(player.location)
            if (!guard) return d <= 1.5
            if (d > 4.0) return false
            if (d > 1.5) {
                val dir = npc.direction
                val dx = player.location.x - npc.location.x
                val dy = player.location.y - npc.location.y
                if (dir.stepX * dx + dir.stepY * dy <= 0) return false
            }
            return hasLineOfSight(npc, player)
        }

        /** The party rats' tiles, in [Ratcatchers.MANSION_RAT]'s order: one upstairs north-west, two upstairs south-east, three below. */
        val RAT_SPOTS = arrayOf(Location(2832, 5098, 1), Location(2861, 5093, 1), Location(2858, 5087, 1),
            Location(2863, 5101, 0), Location(2857, 5091, 0), Location(2863, 5086, 0))
        private val TRELLIS_FOOT = Location(2844, 5106, 0)
        private val TRELLIS = Location(2844, 5105, 0)
        private val HOUSE = ZoneBorders(2850, 5084, 2868, 5103, 0, true)   // the rooms below the south-east room

        /** How far ahead the move looks: a runner's call and the walk after it take about this many ticks on a 100 ms world. */
        private const val AHEAD = 15

        /** Each round's two legs as walked (the watch pulse's "smart" walk): the start, then the pathfinder's tiles to the end. */
        private val walks = HashMap<Int, Pair<List<Location>, List<Location>>>()
        private fun walk(from: Location, to: Location): List<Location> = listOf(from) +
            core.game.world.map.path.Pathfinder.find(from, to, false, core.game.world.map.path.Pathfinder.SMART).points
                .map { Location(it.x, it.y, from.z) }.filter { it != from }.distinct()

        /**
         * Guard [i]'s tile and facing [t] ticks from now: he walks his round's legs a tile a tick, along the way the
         * pathfinder takes him (a round's straight line can cross a wall), with a tick's turn at each end. A guard on
         * neither leg stands where he is.
         */
        fun guardAt(i: Int, t: Int): Pair<Location, core.game.world.map.Direction> {
            val g = guards[i]
            var dir = g.direction
            val (a, b) = ROUNDS.getOrNull(i) ?: return g.location to dir
            val (out, back) = walks.getOrPut(i) { walk(a, b) to walk(b, a) }
            var leg = legs[i]
            fun line(l: Boolean) = if (l) back else out
            var k = line(leg).indexOf(g.location)
            if (k < 0) { leg = !leg; k = line(leg).indexOf(g.location) }
            if (k < 0) return g.location to dir
            repeat(t) {
                val ln = line(leg)
                if (k == ln.size - 1) { leg = !leg; k = 0 }
                else { dir = core.game.world.map.Direction.getLogicalDirection(ln[k], ln[k + 1]); k++ }
            }
            return line(leg)[k] to dir
        }

        /** A guard [t] ticks from now would see a player on [tile], by the game's own sight (the search checks the ticks around). */
        private fun seenAt(tile: Location, t: Int, fore: (Int, Int) -> Pair<Location, core.game.world.map.Direction> = ::guardAt,
                           guests: List<GuestFore> = guestsNow()): Boolean = guests.any { it.near(tile, t) } || guards.indices.any { i ->
            val g = guards[i]
            if (!g.isActive || g.location.z != tile.z) return@any false
            val (at, dir) = fore(i, t)
            val d = at.getDistance(tile)
            if (d > 4.0) return@any false
            // at a round's end he turns, and which way he faces there is the least sure: taken as every way
            val turning = ROUNDS.getOrNull(i)?.let { (a, b) -> at == a || at == b } ?: false
            if (d > 1.5 && !turning && dir.stepX * (tile.x - at.x) + dir.stepY * (tile.y - at.y) <= 0) return@any false
            core.game.world.map.path.Pathfinder.PROJECTILE.find(at, 1, tile, 1, 1, 0, 0, 0, false, core.game.world.map.RegionManager::getClippingFlag).isSuccessful
        }

        /**
         * Where a party guest could be [t] ticks from now, for one who notices a player beside him: along the walk he is on,
         * where it ends until his next walk is due (a guest rests at least five ticks between walks), and from then a tile
         * further each tick within his wander (five tiles about where he stands at the party). Taken as where he stood
         * now, a guest walked into the path the move had planned past him.
         */
        class GuestFore(private val g: NPC) {
            private val path = g.walkingQueue.queue.map { Location(it.x, it.y, g.location.z) }.filter { it != g.location }
            private val still = maxOf(path.size, g.nextWalk - GameWorld.ticks)
            fun near(tile: Location, t: Int): Boolean {
                if (g.location.z != tile.z) return false
                val at = if (t == 0 || path.isEmpty()) g.location else path[minOf(t, path.size) - 1]
                val d = at.getDistance(tile)
                if (d <= 2.5) return true
                if (t <= still) return false
                val s = g.properties.spawnLocation
                return d <= 2.5 + (t - still) && maxOf(Math.abs(tile.x - s.x), Math.abs(tile.y - s.y)) <= 7
            }
        }
        private fun guestsNow() = core.game.world.repository.Repository.npcs
            .filter { it != null && it.id in GUESTS && it.isActive && GROUNDS.insideBorder(it.location) }.map { GuestFore(it) }

        /** How far ahead the search plans, in ticks. */
        private const val HORIZON = 90
        /** Ticks a runner takes between one answer and its next call on a 100 ms world: a way's end must hold that long. */
        private const val BETWEEN_CALLS = 4

        private const val SHUT_DOOR = 10325
        /**
         * The house's doors, as the crossing each one closes (the door's tile and the tile through it, by its rotation: a
         * wall door stands on its tile's west, north, east or south edge), found once on the map while all are shut.
         */
        internal val DOORS: List<Pair<Location, Location>> by lazy {
            (GROUNDS.southWestX..GROUNDS.northEastX).flatMap { x -> (GROUNDS.southWestY..GROUNDS.northEastY).flatMap { y -> (0..1).mapNotNull { z ->
                getScenery(Location(x, y, z))?.takeIf { it.id == SHUT_DOOR && it.type == 0 }?.let { d ->
                    val (dx, dy) = when (d.rotation) { 0 -> -1 to 0; 1 -> 0 to 1; 2 -> 1 to 0; else -> 0 to -1 }
                    d.location to d.location.transform(dx, dy, 0)
                }
            } } }
        }
        /** The door a step from (x,y) to (nx,ny) goes through, or null. */
        private fun doorOf(x: Int, y: Int, nx: Int, ny: Int, z: Int) = DOORS.firstOrNull { (d, o) ->
            d.z == z && ((d.x == x && d.y == y && o.x == nx && o.y == ny) || (o.x == x && o.y == y && d.x == nx && d.y == ny)) }?.first

        /** One step from (x,y) by (dx,dy) with the engine's own masks (SmartPathfinder, size 1); through a door, shut or not. */
        private fun canStep(x: Int, y: Int, z: Int, dx: Int, dy: Int): Boolean {
            if (doorOf(x, y, x + dx, y + dy, z) != null) return true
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
         * The search through tile and tick: from [here] a tile a tick or a tick's wait, never on a tile a guard would see
         * then (nor at the tick the player would get there running, two tiles a tick), within the grounds. The way to
         * [dest], or to the tile nearest it the horizon reaches, as the tile for each tick from the next; empty when
         * staying put is best.
         */
        fun plan(here: Location, dest: Location, reach: Double = 0.0): List<Location> {
            val z = here.z
            val seen = HashMap<Long, Boolean>()
            fun key(x: Int, y: Int, t: Int) = (x.toLong() shl 32) or (y.toLong() shl 12) or t.toLong()
            // each guard's foresight and the guests' worked out once for the whole search
            val ahead = HashMap<Long, Pair<Location, core.game.world.map.Direction>>()
            fun fore(i: Int, t: Int) = ahead.getOrPut((i.toLong() shl 32) or t.toLong()) { guardAt(i, t) }
            val guests = guestsNow()
            fun seenOn(x: Int, y: Int, t: Int) = seen.getOrPut(key(x, y, t)) { seenAt(Location(x, y, z), t, ::fore, guests) }
            fun unseen(x: Int, y: Int, t: Int) = (maxOf(0, t - 1)..t).none { seenOn(x, y, it) }
            // where the way may end: a tile the player stays unseen on through the runner's next call
            fun holds(x: Int, y: Int, t: Int) = (t..t + BETWEEN_CALLS).none { seenOn(x, y, it) }
            val parent = HashMap<Long, Long>()
            var frontier = listOf(here.x to here.y)
            // a tile within [reach] of the goal (the cat's, for a rat) is the goal reached
            fun dist(x: Int, y: Int) = if (Location(x, y, z).getDistance(dest) <= reach) 0 else Math.max(Math.abs(x - dest.x), Math.abs(y - dest.y))
            var best = key(here.x, here.y, 0); var bestD = if (holds(here.x, here.y, 0)) dist(here.x, here.y) else Int.MAX_VALUE
            for (t in 0 until HORIZON) {
                val next = LinkedHashSet<Pair<Int, Int>>()
                for ((x, y) in frontier) for (dx in -1..1) for (dy in -1..1) {
                    val nx = x + dx; val ny = y + dy
                    if ((dx != 0 || dy != 0) && !canStep(x, y, z, dx, dy)) continue
                    if (!GROUNDS.insideBorder(nx, ny) || (nx to ny) in next || !unseen(nx, ny, t + 1)) continue
                    next += nx to ny
                    parent[key(nx, ny, t + 1)] = key(x, y, t)
                    val d = dist(nx, ny)
                    if (d < bestD && (d == 0 || holds(nx, ny, t + 1))) { bestD = d; best = key(nx, ny, t + 1) }
                }
                if (bestD == 0 || next.isEmpty()) break
                frontier = next.toList()
            }
            val way = ArrayList<Location>()
            var k = best
            while ((k and 0xfffL) != 0L) { way.add(0, Location((k shr 32).toInt(), ((k shr 12) and 0xfffff).toInt(), z)); k = parent[k] ?: break }
            return way
        }

        /**
         * Toward [dest] by the search's way: along it up to its first wait (at most eight tiles), to the last tile of that
         * stretch that stays unseen through the runner's next call; else a wait.
         */
        /** A way the search planned at tick [from] from [start]: [tiles] the player's tile at each tick after. */
        class Way(val from: Int, val start: Location, val tiles: List<Location>, val dest: Location)
        private const val ATTR_WAY = "ratcatchers:way"

        private fun sneak(player: Player, dest: Location, reach: Double = 0.0): Map<String, Any> {
            val here = player.location
            fun at(l: Location) = mapOf("name" to "the garden", "x" to l.x, "y" to l.y, "z" to l.z)
            // the way planned before, kept while the player is where it put him by now (a tick late at most): planned
            // afresh at each call, a prefix of one timing and then another went back and forth for ever
            val now = GameWorld.ticks
            val kept = getAttribute<Way?>(player, ATTR_WAY, null)?.takeIf { it.dest == dest }?.let { w ->
                val i = now - w.from
                (i downTo maxOf(0, i - 1)).firstOrNull { k -> k <= w.tiles.size && (if (k == 0) w.start else w.tiles[k - 1]) == here }?.let { w.tiles.drop(it) }
            }?.takeIf { it.isNotEmpty() }
            val way = kept ?: plan(here, dest, reach).also { setAttribute(player, ATTR_WAY, Way(now, here, it, dest)) }
            // a shut door the way goes through next: open it
            way.firstOrNull()?.let { n -> doorOf(here.x, here.y, n.x, n.y, here.z) }?.let { d ->
                val door = getScenery(d)
                if (door != null && door.id == SHUT_DOOR) return mapOf("action" to mapOf("option" to "Open"), "target" to mapOf("name" to door.name, "x" to d.x, "y" to d.y, "z" to d.z))
            }
            var stretch = 0
            while (stretch < way.size && way[stretch] != (if (stretch == 0) here else way[stretch - 1])) stretch++
            // the farthest tile of that stretch the runner's own walk (the pathfinder's, running two tiles a tick from now)
            // reaches unseen at every tile, ending where the player stays unseen until the next call: what is checked is the
            // walk that will be taken, not the one planned
            for (n in stretch downTo 1) {
                val walk = core.game.world.map.path.Pathfinder.find(here, way[n - 1], false, core.game.world.map.path.Pathfinder.SMART).points
                    .map { Location(it.x, it.y, here.z) }.filter { it != here }.distinct()
                if (walk.lastOrNull() != way[n - 1]) continue
                val clear = walk.withIndex().all { (j, tile) -> val t = (j + 2) / 2; (t - 1..t + 1).none { seenAt(tile, it) } }
                val arrive = (walk.size + 1) / 2
                if (clear && (arrive..arrive + BETWEEN_CALLS).none { seenAt(way[n - 1], it) })
                    return mapOf("action" to mapOf("travel" to true), "target" to at(way[n - 1]) + ("exact" to true))
            }
            // the way starts by waiting here: for as many ticks as it waits (a runner's own wait lasts until something happens)
            val waits = way.takeWhile { it == here }.size
            return mapOf("action" to mapOf("wait" to if (waits > 0) waits else true), "target" to at(here))
        }

        /**
         * The quest helper's mansion (puzzle ratcatchers-mansion): the cat sent after a party rat within its reach; else on
         * toward the next rat (up the trellis for those upstairs, down the south-east room's ladder for those below),
         * a few tiles at a time while no guard would see them. Null once all six are caught.
         */
        fun move(player: Player): Map<String, Any>? {
            val left = RAT_SPOTS.indices.filter { getVarbit(player, Ratcatchers.MANSION_RAT[it]) == 0 }
            if (left.isEmpty()) return null
            val here = player.location
            val rat = left.map { RAT_SPOTS[it] }.filter { it.z == here.z && (it.z == 1 || HOUSE.insideBorder(here) == HOUSE.insideBorder(it)) }.minByOrNull { it.getDistance(here) }
            val cat = player.familiarManager.familiar?.takeIf { it.isActive }
            if (rat != null && cat != null && rat.getDistance(here) <= 5)
                return mapOf("action" to mapOf("option" to "Interact-with"), "dialogue" to listOf("Chase vermin"),
                    "target" to mapOf("name" to cat.name, "x" to cat.location.x, "y" to cat.location.y, "z" to cat.location.z))
            if (rat != null) return sneak(player, rat, 5.0) // the cat's reach
            if (here.z == 0 && !HOUSE.insideBorder(here)) {   // in the garden: the rest are upstairs or below, by the trellis
                if (here.getDistance(TRELLIS_FOOT) <= 1.5) return mapOf("action" to mapOf("option" to "Climb-up"), "target" to mapOf("name" to "Trellis", "x" to TRELLIS.x, "y" to TRELLIS.y, "z" to 0))
                return sneak(player, TRELLIS_FOOT)
            }
            // in the house below with only the rooms upstairs left (its doors open from the garden): the way up nearest
            if (here.z == 0) {
                val up = (2830..2868).flatMap { x -> (5084..5103).mapNotNull { y -> getScenery(Location(x, y, 0)) } }
                    .filter { it.definition.options?.any { o -> o.equals("climb-up", true) } == true && it.name != "Trellis" }
                    .minByOrNull { it.location.getDistance(here) } ?: return null
                if (here.getDistance(up.location) <= 2.5) return mapOf("action" to mapOf("option" to "Climb-up"), "target" to mapOf("name" to up.name, "x" to up.location.x, "y" to up.location.y, "z" to 0))
                return sneak(player, up.location, 2.5)
            }
            // upstairs with only the rooms below left: the way down nearest them (the south-east room's ladder, as the
            // walkthrough's, both ends of which lead on through DeadEnds' twins; or a staircase)
            val below = left.map { RAT_SPOTS[it] }
            val down = (2830..2868).flatMap { x -> (5084..5103).mapNotNull { y -> getScenery(Location(x, y, 1)) } }
                .filter { it.definition.options?.any { o -> o.equals("climb-down", true) } == true && it.name != "Trellis top" }
                .minByOrNull { s -> below.minOf { it.getDistance(s.location) } } ?: return null
            if (here.getDistance(down.location) <= 2.5) return mapOf("action" to mapOf("option" to "Climb-down"), "target" to mapOf("name" to down.name, "x" to down.location.x, "y" to down.location.y, "z" to 1))
            return sneak(player, down.location, 2.5) // beside a staircase of more than one tile
        }

        /** Ticks after a save-point teleport in which no one spots the player (no source has the guards' real rounds,
         *  and the balcony's save point lies in the balcony guard's sight for part of his: caught there, caught again). */
        const val GRACE = 5
        private const val ATTR_GRACE = "ratcatchers:grace-until"
        fun graced(player: Player) = GameWorld.ticks < getAttribute(player, ATTR_GRACE, 0)

        fun spotted(player: Player, by: NPC, guard: Boolean) {
            if (!guard && by.id == NPCs.ALI_MORRISANE_2961 && isQuestComplete(player, Quests.THE_FEUD)) {
                if (!getAttribute(player, "ratcatchers:ali-winked", false)) {
                    setAttribute(player, "ratcatchers:ali-winked", true)
                    sendMessage(player, "Ali Morrisane spots you, gives you a knowing wink, and looks the other way.")
                }
                return
            }
            sendChat(by, if (guard) "Halt thief!" else "A Thief!")
            sendMessage(player, "You've been spotted and teleported a small distance away.")
            teleport(player, SAVE_POINTS[getAttribute(player, ATTR_SAVE, 0).coerceIn(0, 2)])
            setAttribute(player, ATTR_GRACE, GameWorld.ticks + 1 + GRACE) // the teleport lands next tick
        }

        private fun watch() {
            if (watching?.isRunning == true) return
            var tick = 0
            watching = object : Pulse(1) {
                override fun pulse(): Boolean {
                    tick++
                    val players = core.game.world.repository.Repository.players.filter { GROUNDS.insideBorder(it) }
                    if (players.isEmpty()) { watching = null; guards.forEach { it.clear() }; guards.clear(); return true }
                    // the rounds: walk to the far point, then back
                    guards.forEachIndexed { i, g ->
                        val target = if (legs[i]) ROUNDS[i].first else ROUNDS[i].second
                        if (g.location == target) { legs[i] = !legs[i] } else if (!g.walkingQueue.isMoving) forceWalk(g, target, "smart")
                    }
                    if (tick % 25 == 0 && guards.isNotEmpty()) sendChat(guards[RandomFunction.random(guards.size)], CHATTER.random())
                    for (p in players) {
                        if (p.locks.isMovementLocked || graced(p)) continue
                        if (HEDGE.insideBorder(p)) reached(p, 1)
                        val g = guards.firstOrNull { sees(it, p, true) }
                        if (g != null) { spotted(p, g, true); continue }
                        val guest = findLocalNPCs(p, GUESTS, 2).firstOrNull { sees(it, p, false) }
                        if (guest != null) spotted(p, guest, false)
                    }
                    return false
                }
            }
            GameWorld.Pulser.submit(watching!!)
        }
    }

    override fun configure() { register(GROUNDS) }

    override fun enter(e: Entity?): Boolean {
        if (e is Player) { spawnGuards(); watch() }
        return super.enter(e)
    }

    override fun newInstance(arg: Unit?): Plugin<Unit> {
        ZoneBuilder.configure(this)
        return this
    }

    override fun fireEvent(identifier: String?, vararg args: Any?): Any = Unit
}
