package content.minigame.dungeoneering

import core.api.*
import core.game.event.EventHook
import core.game.event.InteractionEvent
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.HintIconManager
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.RegionZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import kotlin.math.sign
import kotlin.random.Random
import org.rs09.consts.Sounds

/**
 * One floor of Daemonheim in play: its layout, the rooms the party has found ([DungeonMap.open]), the doors it has
 * opened. Rooms are built as a door into them is first opened; a locked door stands on the side of the room nearer the
 * start, the room beyond showing a plain door back (README: the 2010 wiki's Doors and Keys pages).
 */
class Dungeon(val settings: DungeonSettings, party: List<Player>, val seed: Long = Random.nextLong(),
              /** The floor's boss, one its floor may have: it chooses the boss room (Bosses.ROOMS); the fixture picks it. */
              val boss: Boss? = pickBoss(settings.floor, seed)) {
    val theme = Floors.theme(settings.floor)
    val players = party.toMutableList()
    val layout = DungeonGenerator.generate(Floors.rules(settings) { s -> best(party, s) }, seed)
    /** The level a floor's monsters are made to: [Monsters.level] of the party's best combat level. */
    val monsterLevel = Monsters.level(party.maxOf { it.properties.currentCombatLevel }, settings)
    // a puzzle room is one of the puzzles we have (Puzzle), its guards no stronger than the floor's
    val plan = DungeonPlan.plan(layout, theme, Rooms.all.filter { it.kind != RoomKind.PUZZLE || Puzzle.of(it)?.fits(monsterLevel) == true }.filter { it.kind != RoomKind.START || it.x == Floors.startColumn(settings.complexity) }, Random(seed), boss?.let { Bosses.ROOMS[it] })
    val map = DungeonMap.build(layout, plan)
    /** Rooms whose door from their parent is open: every plain door's, and each locked one once opened. */
    val unlocked = HashSet<Int>().apply { if (!settings.hard) addAll(layout.rooms.filter { layout.doors[it] == Door.Open }) }
    /** The Smuggler's shop on this floor, if he sells anything at its complexity. */
    val smuggler = Smuggler.shops(settings.complexity)
    /** The puzzle of each opened puzzle room. */
    val puzzles = HashMap<Int, PuzzleRoom>()
    /**
     * The keys the party holds, their objs in the order found: a key taken goes to the party, not a pack, and any member
     * opens its door (11 April 2012's key bag: "As long as someone in your party's picked up a key, all members of the
     * party can access it"; 2010's keys were carried).
     */
    val keys = LinkedHashSet<Int>()
    /** Rooms a member has stepped into (the map draws the others it has opened darker). */
    val entered = hashSetOf(layout.start)
    /** The floor's rocks, trees, textiles, fishing spots and chests (Resources.kt). */
    val resources = Resources(this)
    val borders: ZoneBorders = map.regions[0].borders
    private val zone = Floor()

    fun start() {
        map.regions.forEach { it.regionZones.add(RegionZone(zone, borders)) }
        // the whole floor is multi-combat, as 2010's was (the wiki's Multicombat area page lists "the entirety of the dungeons of
        // Daemonheim" among its former areas); the region's release takes it off again (DynamicRegion.flagInactive)
        map.regions.forEach { if (!it.isMulticombat) it.toggleMulticombat() }
        open(layout.start)
        players.forEach { enter(it) }
        Supplies.lay(this)
        BloodNecklace.start(this)
        DaemonheimTasks.start(this)
        FloorMusic.start(this) // 2010's battle, calm and boss music
        startedAt = GameWorld.ticks
    }

    /** The start room's middle, where the party comes in and wakes after a death. */
    val home: Location get() = map.tile(layout.start, 7, 7)

    /** [p] into this floor as it runs, at its start room with a kit: the dev fixture's second member ([DungeonFixture.join]). */
    fun join(p: Player) { if (p !in players) { players += p; enter(p) } }

    private fun enter(p: Player) {
        closeInterface(p) // a member taken along may have a bank open
        setAttribute(p, ATTR, this)
        setAttribute(p, INSIDE, true)
        registerLogoutListener(p, LOGOUT) { leave(it, true) }
        p.hook(InteractionEvent::class.java, clickHook)
        p.properties.teleportLocation = home
        Supplies.give(p, settings)
        Binds.give(p)
        SlayerUniques.clear(p)
        SlayerUniques.tellConcealed(p)
        DgSpellbook.enter(this, p)
        DaemonheimTasks.started(p)
        DungeonKeyBag.open(p, this)
        sendMessage(p, "Welcome to Daemonheim: floor ${settings.floor}, complexity ${settings.complexity}.")
    }

    fun leave(p: Player, logout: Boolean) {
        if (!players.remove(p)) return
        if (help?.helper === p || help?.leader === p) finishHelp()
        if (!logout) clearLogoutListener(p, LOGOUT)
        bossMonster?.fight?.left(p)
        removeAttribute(p, ATTR)
        removeAttribute(p, INSIDE)
        p.unhook(clickHook)
        p.pulseManager.clear()
        SlayerUniques.clear(p)
        DgSpellbook.leave(p)
        DgFamiliars.leave(p)
        DungeonKeyBag.close(p)
        FloorMusic.left(p)
        arrows.remove(p.name)?.let { HintIconManager.removeHintIcon(p, it) }
        // what a puzzle still needs stays with the party, where its bearer stood
        val needed = needed()
        if (players.isNotEmpty()) for (i in p.inventory.toArray()) if (i != null && i.id in needed) DungeonDrops.place(i.id, i.amount, if (map.roomAt(p.location) != null) p.location else home)
        stripDungeonItems(p)
        // out of Daemonheim's floor with hitpoints and prayer full, as the game sends a player out
        p.skills.lifepoints = p.skills.maximumLifepoints
        p.skills.rechargePrayerPoints()
        core.game.node.entity.combat.DeathTask.keepSafe(p, OUTSIDE)
        if (logout) p.location = OUTSIDE else p.properties.teleportLocation = OUTSIDE
        // the last one out: the floor's copies go, with its monsters and ground items, once no one stands in them
        if (players.isEmpty()) content.boss.release(map.regions.map { it.id })
    }

    private val keyTiles = HashMap<Int, List<Location>>()

    /**
     * Where [room]'s key lies, or its [n]th from 0, each on a tile of its own: the open tiles nearest its middle, as some rooms
     * have a wall or a table there, that the door the party comes in by leads to: a puzzle's frame, statues or pit can shut the
     * middle off. Chosen once, with the room and its puzzle built.
     */
    fun keyTile(room: Int, n: Int = 0): Location = keyTiles.getOrPut(room) {
        val wayIn = layout.parent[room].takeIf { it >= 0 }?.let { parent -> Side.values().firstOrNull { layout.neighbour(room, it) == parent } }
            ?: return@getOrPut nearest(room, 7, 8).filter { !Bosses.beset(it) }
        val from = front(room, wayIn)
        val keys = layout.doors.values.count { it is Door.Key && it.keyRoom == room }.coerceAtLeast(1)
        nearest(room, 7, 8).asSequence().filter { l -> !Bosses.beset(l) && Pathfinder.find(from, l).let { it.isSuccessful && !it.isMoveNear } }.take(keys).toList()
    }.let { it.getOrNull(n) ?: it.firstOrNull() } ?: openTile(room, 7, 8)

    /** [room]'s tiles inside its walls, nearest template tile ([x], [y]) first. */
    private fun nearest(room: Int, x: Int, y: Int): List<Location> =
        (1..14).flatMap { tx -> (1..14).map { ty -> tx to ty } }.sortedBy { (tx, ty) -> (tx - x) * (tx - x) + (ty - y) * (ty - y) }
            .map { (tx, ty) -> map.tile(room, tx, ty) }

    /** [room]'s tile ([x], [y]), or the open tile nearest it: a template's wall, table, pillar or pit can sit on a fixed tile. */
    private fun openTile(room: Int, x: Int, y: Int): Location = nearest(room, x, y).firstOrNull { !Bosses.beset(it) } ?: map.tile(room, x, y)

    /** [room]'s tiles that can be walked to from the door the party comes in by, as it is built: not a closet behind a shut door. */
    private val reach = HashMap<Int, Set<Location>>()
    private fun reach(room: Int): Set<Location> = reach.getOrPut(room) {
        val way = Side.values().firstOrNull { layout.parent[room] >= 0 && layout.neighbour(room, it) == layout.parent[room] } ?: return@getOrPut emptySet()
        val b = map.roomBase(room); val seen = linkedSetOf(front(room, way)); val next = ArrayDeque(seen)
        while (next.isNotEmpty()) { val l = next.removeFirst()
            for (d in listOf(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) { val to = l.transform(d)
                if (to.x - b.x in 1..14 && to.y - b.y in 1..14 && d.canMove(to) && seen.add(to)) next += to } }
        seen
    }
    private val standing = HashMap<Int, HashSet<Location>>()

    /** Whether one of [size] tiles a side can stand on [l]: every tile open to the party and no other monster's, or a dragon wakes astride a wall. */
    fun stands(room: Int, l: Location, size: Int): Boolean = footprint(l, size).all { it in reach(room) && !Bosses.beset(it) && it !in standing[room].orEmpty() }
    /** The tile nearest template tile ([x], [y]) where one of [size] can stand, or null. */
    private fun place(room: Int, x: Int, y: Int, size: Int): Location? = nearest(room, x, y).firstOrNull { stands(room, it, size) }
    fun stand(room: Int, l: Location, size: Int) { standing.getOrPut(room) { HashSet() } += footprint(l, size) }

    private fun footprint(l: Location, size: Int): List<Location> = (0 until size).flatMap { dx -> (0 until size).map { dy -> l.transform(dx, dy, 0) } }

    /** Builds [room] if it is new, with its locked doors to rooms beyond, and redraws the floor for the party. */
    fun open(room: Int) {
        if (!map.open(room)) return
        if (room == layout.boss) bossDoor(room)
        for (child in layout.rooms.filter { layout.parent[it] == room }) if (child !in unlocked) lock(room, child)
        populate(room)
        resources.place(room)
        if (layout.role[room] == RoomRole.PUZZLE) Puzzle.of(plan.getValue(room).template)?.make?.invoke(this, room)?.let { puzzles[room] = it; it.start() }
        // a key lies in the room it was made for, until picked up (it does not fade); placed with the puzzle standing
        layout.doors.values.filterIsInstance<Door.Key>().filter { it.keyRoom == room }.forEachIndexed { i, d -> DungeonDrops.place(d.obj, 1, keyTile(room, i)) }
        players.forEach { it.updateSceneGraph(false) }
        DungeonMapView.refresh(this)
    }

    /** 601's loc [id601] (Frozen's) in the floor's theme, as ours. */
    fun loc(id601: Int): Int = Dg.loc(id601, theme)

    /** What the floor's unsolved puzzles gave out once and still need. */
    fun needed(): List<Int> = puzzles.values.filter { !it.solved }.flatMap { it.once }

    /** The puzzle of the room [l] is in, if any. */
    fun puzzleAt(l: Location): PuzzleRoom? = map.roomAt(l)?.let { puzzles[it] }

    /** The template's plain door in [room]'s doorway on [side], where every door kind stands (601's 1 x 2 door locs). */
    /**
     * The boss room's own doorway to the room it is entered from gets the floor's plain door, the one every other room
     * shows from inside, in place of whatever the template stands there (a boss door, or none): from inside, the way
     * back out looked like a black gap in the wall.
     */
    private fun bossDoor(room: Int) {
        val parent = layout.parent.getOrNull(room)?.takeIf { it >= 0 } ?: return
        val side = Side.values().firstOrNull { layout.neighbour(room, it) == parent } ?: return
        val door = Scenery(loc(PLAIN_DOOR), doorAt(room, side), 10, rotation(side))
        val there = door(room, side)
        if (there != null) SceneryBuilder.replace(there, door) else SceneryBuilder.add(door)
    }

    fun doorAt(room: Int, side: Side): Location {
        val rot = rotation(side)
        val (x, y) = DungeonMap.turnSized(0, 7, 1, 2, rot)
        return map.roomBase(room).transform(x, y, 0)
    }

    /** The door standing in [room]'s doorway on [side]: its centrepiece, not the Barricade (601's doorway mark) on its tile. */
    fun door(room: Int, side: Side): Scenery? = doorAt(room, side).let { RegionManager.getObject(it.x, it.y, it.z, -1, 10) }

    /** The tile in front of [room]'s door on [side], inside the room, where a key door's lock and an obstacle stand. */
    fun front(room: Int, side: Side): Location {
        val (x, y) = DungeonMap.turnSized(1, 7, 1, 2, rotation(side))
        return map.roomBase(room).transform(x, y, 0)
    }

    /** What stands in front of [room]'s door on [side] (a key door's lock, a skill door's obstacle): the centrepiece, not the floor's decoration on its tile. */
    private fun obstacle(room: Int, side: Side): Scenery? = front(room, side).let { RegionManager.getObject(it.x, it.y, it.z, -1, 10) }

    private fun lock(room: Int, child: Int) {
        val side = Side.values().first { layout.neighbour(room, it) == child }
        val at = doorAt(room, side)
        val door = door(room, side) ?: return
        val rot = rotation(side)
        when (val d = layout.doors.getValue(child)) {
            is Door.Key -> {
                SceneryBuilder.replace(door, Scenery(loc(KEY_DOORS + d.colour * 8 + d.shape), at, 10, rot))
                SceneryBuilder.add(Scenery(loc(KEY_LOCKS + d.colour * 8 + d.shape), front(room, side), 10, rot))
            }
            Door.Guardian -> SceneryBuilder.replace(door, Scenery(loc(GUARDIAN_DOOR), at, 10, rot))
            Door.Boss -> SceneryBuilder.replace(door, Scenery(loc(BOSS_DOOR), at, 10, rot))
            // a door with an opened state is replaced; an obstacle stands in front of the plain door, as a key's lock
            is Door.Skill -> SkillDoor.of(d.skill)?.let {
                if (it.opened != null) SceneryBuilder.replace(door, Scenery(loc(it.closed), at, 10, rot))
                else SceneryBuilder.add(Scenery(loc(it.closed), front(room, side), 10, rot))
            }
            Door.Open -> {}
        }
    }

    /** The doorway [l] stands in or in front of, as its room and the side it opens on, or null if none. */
    fun doorway(l: Location): Pair<Int, Side>? {
        val room = map.roomAt(l) ?: return null
        val b = map.roomBase(room)
        val x = l.x - b.x; val y = l.y - b.y
        val side = when {
            x <= 1 && y in 6..9 -> Side.WEST; x >= 14 && y in 6..9 -> Side.EAST
            y <= 1 && x in 6..9 -> Side.SOUTH; y >= 14 && x in 6..9 -> Side.NORTH
            else -> return null
        }
        return room to side
    }

    /**
     * A door clicked in [room] on [side]: locked, the party opens it as its kind asks (a key, the room's guardians
     * dead, a skill); open, the first click shows the room beyond and the next goes through (2010's Doors). [clicked] is
     * the tick of the click: one made before [p] could see the room another member was showing takes nobody into it.
     */
    fun use(p: Player, room: Int, side: Side, door: Scenery, clicked: Int = GameWorld.ticks) {
        val beyond = layout.neighbour(room, side)
        if (beyond < 0 || beyond !in layout.rooms) return
        val inward = layout.parent[beyond] == room
        // a puzzle room's doors on are shut until its puzzle is solved (2010's puzzle doors)
        if (inward && puzzles[room]?.solved == false) {
            if (puzzles[room]?.tryDoor(p) != true) sendMessage(p, "The door is locked. You can't see any obvious keyhole or mechanism.")
            return
        }
        // a skill door still moving; the room beyond shows once it is done: the scene drawn again would cut it short
        if (GameWorld.ticks < (moving[beyond] ?: 0)) return
        if (inward && beyond !in unlocked && !unlock(p, room, beyond, door)) return
        if (GameWorld.ticks < (moving[beyond] ?: 0)) return
        if (beyond !in map.opened) { open(beyond); shown[beyond] = Shown(p, GameWorld.ticks); return }
        if (shown[beyond]?.let { it.by !== p && clicked <= it.tick + SEEN_TICKS } == true) return
        pass(p, room, side, beyond)
    }

    /** The tick by which the skill door before a room has done moving, opened or failed. */
    private val moving = HashMap<Int, Int>()

    /** Who showed each room by its door, and when. */
    private class Shown(val by: Player, val tick: Int)
    private val shown = HashMap<Int, Shown>()

    /** The tick each member last clicked an object, by name: a door is used only once walked to. */
    private val clicks = HashMap<String, Int>()
    private val clickHook = object : EventHook<InteractionEvent> {
        override fun process(entity: Entity, event: InteractionEvent) {
            if (entity is Player && event.target is Scenery) clicks[entity.name] = GameWorld.ticks
        }
    }

    /** The tick [p] clicked the object they are now at. */
    fun clickedAt(p: Player): Int = clicks[p.name] ?: GameWorld.ticks

    /** [p] takes the key [item]: it goes to the party's keys (the 2012 message). */
    fun takeKey(p: Player, item: GroundItem) {
        if (!GroundItemManager.getItems().contains(item)) return
        GroundItemManager.destroy(item)
        keys += item.id
        playAudio(p, Sounds.PICK2_2582)
        players.forEach { sendMessage(it, "<col=8B4513>Your party found a key: ${getItemName(item.id)}.") }
        DungeonMapView.refresh(this)
        DungeonKeyBag.refresh(this)
    }

    /** Trying a locked door signals one available companion. No route may go through an unopened room. */
    internal class Help(val leader: Player, val helper: Player, val room: Int, val beyond: Int,
                       var destination: Int, val key: GroundItem?, val until: Int, val tool: GroundItem? = null) {
        var collected = false
    }

    private var help: Help? = null

    /** A borrowed tool goes back to the party where the helper finishes, including on cancellation. */
    private fun finishHelp() {
        val h = help ?: return
        help = null
        val tool = h.tool ?: return
        if (!h.collected || players.isEmpty()) return
        val p = h.helper
        if (p.inventory.remove(core.game.node.item.Item(tool.id))) {
            DungeonDrops.place(tool.id, 1, p.location.takeIf { map.roomAt(it) != null } ?: home)
        }
    }

    internal fun collectTool(p: Player, h: Help) {
        val tool = h.tool ?: return
        if (helpFor(p) !== h || h.collected || !p.location.withinMaxnormDistance(tool.location, 1) ||
            p.inventory.freeSlots() == 0 || p.inventory.contains(tool.id, 1)) return
        core.game.global.action.PickupHandler.take(p, tool)
        if (!p.inventory.contains(tool.id, 1)) return
        h.collected = true
        h.destination = h.room
    }

    internal fun helpFor(p: Player): Help? {
        val h = help ?: return null
        if (GameWorld.ticks >= h.until || h.beyond in unlocked || h.leader !in players || h.helper !in players ||
            map.roomAt(h.leader.location) != h.room ||
            h.tool?.let { if (h.collected) !h.helper.inventory.contains(it.id, 1) else it.isRemoved || !it.isActive } == true ||
            h.key?.let { it.id in keys || !GroundItemManager.getItems().contains(it) } == true) {
            finishHelp()
            return null
        }
        return h.takeIf { it.helper === p }
    }

    private fun askForHelp(p: Player, room: Int, beyond: Int, door: Door) {
        if (p.isArtificial || !Parties.isLeader(p) || map.roomAt(p.location) != room) return
        help?.let { if (helpFor(it.helper) != null) return }
        val available = players.filter { it.isArtificial && map.roomAt(it.location) == room && !it.inCombat() }
        if (available.isEmpty()) return
        val until = GameWorld.ticks + 120
        when (door) {
            is Door.Key -> {
                // Keys exist on the ground only in rooms the party has already revealed.
                if (door.keyRoom !in map.opened || layout.pathTo(door.keyRoom).any { it !in map.opened }) return
                val n = layout.doors.values.filterIsInstance<Door.Key>().filter { it.keyRoom == door.keyRoom }.indexOf(door)
                if (n < 0) return
                val tile = keyTile(door.keyRoom, n)
                val helper = available.first()
                val key = GroundItemManager.get(door.obj, tile, helper) ?: return
                help = Help(p, helper, room, beyond, door.keyRoom, key, until)
                sendMessage(p, "${helper.username} is heading for the ${door.name.lowercase()}.")
            }
            is Door.Skill -> {
                val skill = SkillDoor.of(door.skill) ?: return
                val capable = available.filter { getDynLevel(it, door.skill) >= door.level }
                val equipped = capable.firstOrNull { skill.hasTool(it) }
                if (equipped != null) {
                    help = Help(p, equipped, room, beyond, room, null, until)
                    sendMessage(p, "${equipped.username} will try the obstacle.")
                    return
                }
                val name = skill.tool ?: return
                val runner = capable.firstOrNull { it.inventory.freeSlots() > 0 } ?: return
                if (layout.pathTo(room).any { it !in map.opened }) return
                // Only search the party's shared side tables, never private drops or unexplored rooms.
                for ((x, y) in StartRoom.SIDE) {
                    val at = map.tile(layout.start, x, y)
                    val tool = RegionManager.peekRegionChunk(at)?.items?.firstOrNull {
                        it.location == at && it.forceVisible && it.isActive && !it.isRemoved &&
                            it.amount == 1 && it.name.lowercase().endsWith(name)
                    } ?: continue
                    help = Help(p, runner, room, beyond, layout.start, null, until, tool)
                    sendMessage(p, "${runner.username} will bring the ${tool.name.lowercase()} from the start room.")
                    return
                }
            }
            else -> return
        }
    }

    internal fun tryObstacle(p: Player, h: Help) {
        if (helpFor(p) !== h || h.key != null || map.roomAt(p.location) != h.room) return
        val side = Side.values().first { layout.neighbour(h.room, it) == h.beyond }
        if (!p.location.withinMaxnormDistance(front(h.room, side), 1)) return
        val door = door(h.room, side) ?: return
        if (h.tool != null && !h.collected) return
        try { use(p, h.room, side, door) } finally { finishHelp() }
    }

    private fun unlock(p: Player, room: Int, beyond: Int, door: Scenery): Boolean {
        when (val d = layout.doors.getValue(beyond)) {
            is Door.Key -> {
                if (!keys.remove(d.obj)) {
                    sendMessage(p, "This door needs the ${d.name.lowercase()}.")
                    askForHelp(p, room, beyond, d)
                    return false
                }
                DungeonMapView.refresh(this)
                DungeonKeyBag.refresh(this)
                sendMessage(p, "You unlock the door.")
                val side = Side.values().first { layout.neighbour(room, it) == beyond }
                obstacle(room, side)?.let { SceneryBuilder.remove(it) }
                SceneryBuilder.replace(door, door.transform(loc(PLAIN_DOOR)))
            }
            Door.Guardian -> {
                if (guardians(room) > 0) { sendMessage(p, "The door won't open until all the room's guardians are dead."); return false }
            }
            is Door.Skill -> {
                val side = Side.values().first { layout.neighbour(room, it) == beyond }
                val obstacle = if (SkillDoor.of(d.skill)?.opened != null) door else obstacle(room, side)
                var ticks = 0
                if (obstacle != null && !SkillDoor.open(p, d, obstacle) { ticks = it; moving[beyond] = GameWorld.ticks + it }) {
                    askForHelp(p, room, beyond, d)
                    return false
                }
                if (ticks > 0) runWorldTask(ticks) { if (players.isNotEmpty() && beyond !in map.opened) { open(beyond); shown[beyond] = Shown(p, GameWorld.ticks) } }
            }
            // hard mode: every door holds until the room's monsters are dead (2013's message)
            Door.Open -> if (settings.hard && guardians(room) > 0) { sendMessage(p, "The door won't unlock until all the guardians in the room have been slain."); return false }
            Door.Boss -> {}
        }
        unlocked += beyond
        return true
    }

    private val rnd = Random(seed xor 0x5eed)

    /** [room]'s monsters, as it is first opened: a normal room's, guardians where a guardian door leads on. */
    private fun populate(room: Int) {
        if (layout.role[room] == RoomRole.BOSS) {
            val boss = boss ?: return
            // a boss is the floor's level and half again (ours)
            // the skeletal horde's skinweaver has no combat level: she is the one of her; Flesh-Spoiler's core has his name, and he comes whole
            val id = (when (boss) {
                Boss.DIVINE_SKINWEAVER -> Dg.npc(SkeletalHorde.SKINWEAVER)
                Boss.FLESH_SPOILER_HAASGHENAHK -> FleshSpoiler.whole(monsterLevel * 3 / 2)
                else -> Monsters.pick(Monsters.BOSS_NAMES.getValue(boss), monsterLevel * 3 / 2)
            }) ?: return
            val (x, y) = Bosses.SPAWN[boss] ?: (7 to 7)
            val size = core.cache.def.impl.NPCDefinition.forId(id).size
            val (tx, ty) = DungeonMap.turnSized(x, y, size, size, plan.getValue(room).turns)
            // its own spot, or the nearest with room for it: some templates' walls reach into it once turned
            val spot = map.roomBase(room).transform(tx, ty, 0)
            val at = if (boss in Bosses.OVER_PIT || footprint(spot, size).none { if (boss in Bosses.BY_WALL) Bosses.blocked(it) else Bosses.beset(it) }) spot else place(room, x, y, size) ?: spot
            bossMonster = DungeonMonster(id, at, this, room, boss = true).also { it.fight = Bosses.fight(boss, it); it.init() }
            return
        }
        if (room == layout.start) Smuggler.spawn(this)
        if (layout.role[room] != RoomRole.NORMAL) return
        val guardian = settings.hard || layout.rooms.any { layout.parent[it] == room && layout.doors[it] == Door.Guardian }
        // the Slayer creatures are the people's: none comes that only a companion could hurt
        val hunters = players.filter { !it.isArtificial }.ifEmpty { players }
        for ((i, picked) in Monsters.room(theme, monsterLevel, guardian, rnd, hunters.maxOf { it.skills.getStaticLevel(core.game.node.entity.skill.Skills.SLAYER) }, players.size).withIndex()) {
            val def = core.cache.def.impl.NPCDefinition.forId(picked)
            val x = 4 + 3 * (i % 3); val y = 4 + 4 * (i / 3)
            // one too big for what the room has free gives its place to a forgotten warrior of its level
            val (id, l) = place(room, x, y, def.size)?.let { picked to it } ?: ((Monsters.pick("Forgotten warrior", def.combatLevel) ?: picked) to (place(room, x, y, 1) ?: openTile(room, x, y)))
            stand(room, l, core.cache.def.impl.NPCDefinition.forId(id).size)
            val m = DungeonMonster(id, l, this, room)
            m.init()
            monsters++
            guards.getOrPut(room) { ArrayList() } += m
        }
    }

    /** The monster the party has marked (its Mark option), and each member's arrow over it, by name. */
    var marked: core.game.node.entity.npc.NPC? = null; private set
    private val arrows = HashMap<String, Int>()

    /** Puts every member's arrow over [n], or takes it away from the one already marked (ours: 2010's had a mark's look from scripts we lack). */
    fun mark(n: core.game.node.entity.npc.NPC?) {
        for (p in players) arrows.remove(p.name)?.let { HintIconManager.removeHintIcon(p, it) }
        marked = n.takeIf { it !== marked }?.also { m -> for (p in players) arrows[p.name] = HintIconManager.registerHintIcon(p, m) }
    }

    /** The boss, once its room is open. */
    var bossMonster: DungeonMonster? = null; private set

    /** Monsters still guarding [room] (its guardian door opens at none). */
    fun guardians(room: Int): Int = guards[room]?.count { it.isActive && it.skills.lifepoints > 0 } ?: 0
    val guards = HashMap<Int, MutableList<core.game.node.entity.npc.NPC>>()

    /** Through the doorway: one step inside the room beyond, by the same tile of the doorway. */
    private fun pass(p: Player, room: Int, side: Side, beyond: Int) {
        val from = map.roomBase(room); val to = map.roomBase(beyond)
        val dx = p.location.x - from.x; val dy = p.location.y - from.y
        val l = when (side) {
            Side.NORTH -> to.transform(dx.coerceIn(7, 8), 1, 0)
            Side.SOUTH -> to.transform(dx.coerceIn(7, 8), 14, 0)
            Side.EAST -> to.transform(1, dy.coerceIn(7, 8), 0)
            Side.WEST -> to.transform(14, dy.coerceIn(7, 8), 0)
        }
        p.properties.teleportLocation = l
        Titles.entered(this, p, beyond)
        if (entered.add(beyond)) DungeonMapView.refresh(this)
    }

    /**
     * Daemonheim's rules for the party inside: no teleports out but by the ladder, a death wakes you in the start room.
     * Followers are kept out at the door ([canEnter]), so the floor shows the familiars summoned inside (DgFamiliars).
     */
    private inner class Floor : MapZone("daemonheim floor", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON, ZoneRestriction.TOOLBELT) {
        override fun leave(e: Entity, logout: Boolean): Boolean {
            val p = e as? Player ?: return true
            if (p in players && !borders.insideBorder(p.location)) this@Dungeon.leave(p, logout)
            return true
        }

        // a puzzle room's own steps: the icy pressure pad room's ice (a step there is a slide), the agility maze's obstacles;
        // Lakhrahnaz's ice
        override fun move(e: Entity, from: Location, to: Location): Boolean {
            val p = e as? Player ?: return true
            return puzzleAt(from)?.step(p, from, to) ?: (bossMonster?.fight as? Lakhrahnaz)?.step(p, from, to) ?: true
        }

        override fun teleport(e: Entity, type: Int, node: core.game.node.Node?): Boolean {
            if (e is Player && e in players && type != -1) { sendMessage(e, "You can't teleport out of Daemonheim."); return false }
            return true
        }

        override fun death(e: Entity, killer: Entity): Boolean {
            val p = e as? Player ?: return false
            if (p !in players) return false
            if (!DaemonheimTasks.freeDeath(p)) deaths[p.name] = (deaths[p.name] ?: 0) + 1
            DgSpellbook.died(p)
            p.properties.teleportLocation = home
            sendMessage(p, "You wake in the start room, your items kept.") // after the engine's "Oh dear, you are dead!"
            return true
        }
    }

    /** The tick the floor began. */
    var startedAt = 0
    /** Deaths by player name: each costs XP at the floor's end. */
    val deaths = HashMap<String, Int>()
    /** Prayer points the floor's altars have given back, by player name ([DungeonAltars]). */
    val prayed = HashMap<String, Int>()
    /** Monsters met in opened rooms, and those killed: the end screen's level mod. */
    var monsters = 0; var killed = 0
    /** The boss is dead and its room's ladder stands. */
    var cleared = false

    /** The boss died in [room]: the exit ladder rises in its far wall, where the room's Strange wall stands (2010: "a ladder ... appears on the wall"). */
    fun bossKilled() {
        if (cleared) return
        cleared = true
        DaemonheimTasks.bossKilled(this)
        val far = Side.values().firstOrNull { layout.neighbour(layout.boss, it) == layout.parent[layout.boss] }?.opposite ?: Side.NORTH
        val base = map.roomBase(layout.boss)
        val (fx, fy) = DungeonMap.turnSized(0, 7, 1, 1, rotation(far))
        // on the room's Strange wall nearest that spot: templates put it a tile either way of the middle
        val strange = (0 until 16).flatMap { sx -> (0 until 16).map { sy -> base.transform(sx, sy, 0) } }.mapNotNull { l ->
            RegionManager.getRegionChunk(l).getObjects(l.chunkOffsetX, l.chunkOffsetY).firstOrNull { it != null && it.isRenderable && it.location == l && it.name == "Strange wall" }
        }.minByOrNull { kotlin.math.abs(it.location.x - base.x - fx) + kotlin.math.abs(it.location.y - base.y - fy) }
        val (x, y) = strange?.let { it.location.x - base.x to it.location.y - base.y } ?: (fx to fy)
        // turned as that wall is (the ladder is its model): half a turn from a door on the same side
        SceneryBuilder.add(Scenery(loc(LADDER), base.transform(x, y, 0), 10, strange?.rotation ?: rotation(far.opposite)))
        // the journals fall on the tile before the ladder, a step towards the room's middle
        Journals.bossDrops(this, map.roomBase(layout.boss).transform(x + (7 - x).sign, y + (7 - y).sign, 0))
        players.forEach { sendMessage(it, "The boss is dead: a ladder out of the dungeon has appeared.") }
    }

    /**
     * End-dungeon on a ladder at [l]: the boss room's, once the boss is dead, puts [p]'s vote to end the floor
     * ([FloorEnd]); the start room's leaves it unfinished (2011: "very little Dungeoneering experience").
     */
    fun ladder(p: Player, l: Location) = FloorEnd.ladder(this, p, l)

    /** [p]'s XP and tokens for the floor, and their progress if they [finished] it ([FloorEnd.reward]). */
    fun reward(p: Player, finished: Boolean): FloorXp = FloorEnd.reward(this, p, finished)

    /** The party's size when the floor began: difficulty is set against it. */
    val partySize = party.size
    /** Players who made a Summoning pouch on this floor (complexity 5 to 6). */
    val pouches = HashSet<String>()

    companion object {
        const val ATTR = "dg:dungeon"
        private const val LOGOUT = "dg-dungeon"
        /** Saved while a player is on a floor: the world's shutdown saves him there, before any logout runs. */
        private const val INSIDE = "/save:dg:inside"
        /** Where a party comes out: Daemonheim's entrance (DaemonheimEntrance's return tile). */
        val OUTSIDE: Location = Location.create(3445, 3730, 0)

        /** Ticks after a room is shown in which the rest of the party's clicks were still made at its shut door (ours: the redraw and the way there and back). */
        const val SEEN_TICKS = 2

        // 601's locs (Rs601.kt's FROZEN_LOCS); Frozen's of each family
        const val PLAIN_DOOR = 50342
        const val GUARDIAN_DOOR = 50346
        const val BOSS_DOOR = 50350
        const val KEY_DOORS = 50353
        const val KEY_LOCKS = 50208
        const val LADDER = 49696
        /** The start room's ladder out. */
        const val EXIT = 51156

        fun of(p: Player): Dungeon? = p.getAttribute(ATTR, null)
        /** Those of [party] a person plays: all of it where nobody does. */
        fun people(party: List<Player>): List<Player> = party.filter { !it.isArtificial }.ifEmpty { party }
        /** The best level in [skill] a floor asks its [party] for: the people's in a trade, so no companion's puts a door past them; the combat ones' companions open doors by, and wear and wield by. */
        fun best(party: List<Player>, skill: Int): Int =
            (if (skill <= core.game.node.entity.skill.Skills.MAGIC) party else people(party)).maxOfOrNull { getStatLevel(it, skill) } ?: 1
        /** The boss of a floor [floor] made from [seed]. */
        fun pickBoss(floor: Int, seed: Long): Boss? = Floors.bosses(floor).filter { it in Monsters.BOSS_NAMES }.randomOrNull(Random(seed xor 0xb055))

        /** A doorway's object rotation: 601's door locs face west unturned, a quarter turn clockwise per side after. */
        fun rotation(side: Side): Int = (side.ordinal + 1) and 3

        /**
         * A player leaves with nothing of the dungeon's: they came in with the ring of kinship alone (2010: "Only a Ring
         * of kinship ... may be carried in", [canEnter]), so all else they carry was found inside.
         */
        fun stripDungeonItems(p: Player) {
            for (c in listOf(p.inventory, p.equipment)) for (item in c.toArray()) {
                if (item != null && !KinshipClasses.isRing(item.id)) c.remove(item)
            }
        }

        /** Null if [p] may go in, else why not: anything carried or worn but the ring, or a follower. */
        fun canEnter(p: Player): String? = platform.live.Update.refusal("dungeon floors") ?: when {
            (p.inventory.toArray() + p.equipment.toArray()).any { it != null && !KinshipClasses.isRing(it.id) } ->
                "You must bank everything but your ring of kinship before entering Daemonheim."
            p.familiarManager.hasFamiliar() || p.familiarManager.hasPet() -> "You can't take a follower into Daemonheim."
            else -> null
        }
        const val RING_OF_KINSHIP = 15707

        /**
         * [g], which [p] is dropping, before it lands: on a floor it is the party's at once and lies there as the floor's
         * own items do (DungeonDrops.place), as a party shares its supplies by dropping them (2013).
         */
        @JvmStatic fun dropping(p: Player, g: core.game.node.item.GroundItem) {
            if (of(p) == null) return
            g.forceVisible = true
            g.setDecayTime(1_000_000)
        }

        /** One of the objs only a floor holds (601's 15708-18329): never carried outside Daemonheim. */
        fun isFloorItem(id: Int): Boolean = id in Dg.obj(RING_OF_KINSHIP + 1)..Dg.obj(18329)
    }

    /**
     * A player saved on a floor that the world's restart has since lost wakes at the entrance with only his ring. One
     * saved on a floor before that flag was kept wakes wherever the off-map check sends him: a floor's items still go.
     */
    class Restart : core.api.LoginListener {
        override fun login(player: Player) {
            if (of(player) != null) return
            DgSpellbook.leave(player) // the floor's spellbook goes with the floor (a ship mid-floor left it open at the Grand Exchange)
            if (!getAttribute(player, INSIDE, false)) {
                for (c in listOf(player.inventory, player.equipment)) for (item in c.toArray()) {
                    if (item != null && isFloorItem(item.id)) c.remove(item)
                }
                return
            }
            removeAttribute(player, INSIDE)
            stripDungeonItems(player)
            player.properties.teleportLocation = OUTSIDE
        }
    }
}
