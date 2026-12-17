package tests

import ClientView
import MockPlayer
import TestUtils
import content.minigame.dungeoneering.Dg
import content.minigame.dungeoneering.Door
import content.minigame.dungeoneering.Dungeon
import content.minigame.dungeoneering.DungeonSettings
import content.minigame.dungeoneering.FloorEnd
import content.minigame.dungeoneering.Puzzle
import content.minigame.dungeoneering.Resource
import content.minigame.dungeoneering.Side
import content.minigame.dungeoneering.Supplies
import core.api.setAttribute
import core.game.global.action.DropListener
import core.game.global.action.PickupHandler
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import kotlin.random.Random

/**
 * A floor of Daemonheim played through as a party plays one, each member's client followed ([ClientView]): every door,
 * key, monster, drop, resource, puzzle, a death, a member leaving, the boss and the ladder out.
 */
class PartyFloor(name: String, val settings: DungeonSettings, size: Int, val seed: Long, val say: (String) -> Unit = {}) {
    val party = (0 until size).map { TestUtils.getMockPlayer("$name-$it") }
    private val rnd = Random(seed)
    private lateinit var d: Dungeon
    lateinit var views: List<ClientView>; private set

    private fun tick(n: Int = 1) = TestUtils.advanceTicks(n, false)
    private fun inside() = party.filter { Dungeon.of(it) === d }
    private var turn = 0
    /** The members take turns, so each one's acts are seen by the others. */
    private fun next(): MockPlayer = inside().let { it[turn++ % it.size] }

    fun play() {
        try {
            for (p in party) {
                p.inventory.clear(); p.equipment.clear(); p.inventory.add(Item(Dg.obj(Dungeon.RING_OF_KINSHIP)))
                for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
            }
            tick()
            views = party.map { ClientView.watch(it) }
            tick(2)
            d = Dungeon(settings, party, seed).also { it.start() }
            tick(3)
            for (p in party) for (tool in listOf("Primal pickaxe", "Primal hatchet", "Fly fishing rod", "Tinderbox", "Hammer", "Knife", "Vial"))
                Supplies.byName[tool]?.let { p.inventory.add(Item(it)) }
            for (p in party) p.inventory.add(Item(Supplies.byName.getValue("Feather"), 500))
            drops()
            clear(d.layout.start)
            val left = d.layout.rooms.filter { it != d.layout.start }.sortedBy { d.layout.pathTo(it).size }.toMutableList()
            while (left.isNotEmpty()) {
                // a room whose door the party can open now, a key door once its key is found
                val near = left.filter { d.layout.parent[it] in d.map.opened }
                val room = near.firstOrNull { r -> (d.layout.doors[r] as? Door.Key)?.let { it.obj in d.keys } != false } ?: near.first()
                left.remove(room)
                enter(room)
                clear(room)
            }
            boss()
            out()
        } finally {
            for (p in party) { Dungeon.of(p)?.leave(p, false) }
            party.forEach { it.close() }
            tick(2)
        }
    }

    /** Each member drops what he carries, some in one tick, and another takes it. */
    private fun drops() {
        for (p in inside()) {
            for (slot in 1..3) p.inventory[slot]?.let { setAttribute(p, "interact:option", "drop"); DropListener.drop(p, it) }
            tick(3)
            floorItems().forEach { take(it) }
            tick(2)
        }
    }

    private fun floorItems(room: Int = d.layout.start) = GroundItemManager.getItems().filter { g -> d.map.regions.any { it.id == g.location.regionId } && d.map.roomAt(g.location) == room }

    private fun take(g: GroundItem) {
        val p = next()
        walk(p, g.location)
        if (g.id in Door.Key.OBJS) { d.takeKey(p, g); return }
        if (p.inventory.freeSlots() < 2) p.inventory.toArray().filterNotNull().takeLast(8).forEach { p.inventory.remove(it) }
        p.removeAttribute("droppedItem:${g.id}")
        PickupHandler.take(p, g)
    }

    /** [p] walks to [l] if there is a way and it is near, else is put there. */
    private fun walk(p: Player, l: Location) {
        val path = if (p.location.withinDistance(l, 20)) Pathfinder.find(p, l) else null
        if (path != null && path.isSuccessful && !path.isMoveNear) {
            path.walk(p)
            repeat(20) { if (p.location != l && p.walkingQueue.hasPath()) tick() }
        }
        if (p.location != l) { p.properties.teleportLocation = l; tick() }
    }

    /** The party into [room] by its door: one opens it, all go through. */
    private fun enter(room: Int) {
        val from = d.layout.parent[room]
        val side = Side.values().first { d.layout.neighbour(from, it) == room }
        val opener = next()
        for (p in inside()) if (d.map.roomAt(p.location) != from) { p.properties.teleportLocation = d.front(from, side); tick() }
        repeat(12) {
            if (room !in d.map.opened) { d.door(from, side)?.let { door -> d.use(opener, from, side, door) }; tick() }
        }
        if (room !in d.map.opened) { say("forced $room: ${d.layout.doors[room]}"); d.unlocked += room; d.open(room); tick() }
        for (p in inside()) { d.door(from, side)?.let { d.use(p, from, side, it) }; if (rnd.nextBoolean()) tick() }
        tick(2)
    }

    /** Everything there is to do in [room]: its puzzle, its monsters and their loot, its resources; now and then a death. */
    private fun clear(room: Int) {
        for (p in inside()) if (d.map.roomAt(p.location) != room) { p.properties.teleportLocation = d.keyTile(room); tick() }
        d.puzzles[room]?.let { puzzle ->
            val kind = Puzzle.of(d.plan.getValue(room).template)!!
            val locs = Dg.locs(kind.locs).toSet()
            for (s in scenery(room).filter { it.id in locs }.take(12)) {
                val option = s.definition.options?.firstOrNull { it != null && it != "null" }?.lowercase()?.replace(' ', '-') ?: continue
                puzzle.use(next(), s, option)
                tick(2)
            }
            tick(4)
            puzzle.solve()
            tick(2)
            say("puzzle $kind")
        }
        for (g in floorItems(room)) take(g)
        if (inside().size > 1 && rnd.nextInt(4) == 0) die(next())
        if (room != d.layout.boss) for (npc in d.guards[room].orEmpty().toList()) kill(npc)
        tick(2)
        for (g in floorItems(room)) take(g)
        resources(room)
        tick(2)
    }

    private fun scenery(room: Int) = d.map.roomBase(room).let { b -> (0 until 16).flatMap { x -> (0 until 16).flatMap { y ->
        val l = b.transform(x, y, 0); RegionManager.getRegionChunk(l).getObjects(l.chunkOffsetX, l.chunkOffsetY).filterNotNull() } } }

    private fun kill(npc: NPC) {
        val p = next()
        if (rnd.nextBoolean()) { npc.properties.combatPulse.attack(p); tick(3) }
        npc.impactHandler.disabledTicks = 0
        npc.impactHandler.manualHit(p, npc.skills.lifepoints, HitsplatType.NORMAL)
        repeat(12) { if (npc.isActive) tick() }
    }

    private fun die(p: Player) {
        p.impactHandler.disabledTicks = 0
        p.impactHandler.manualHit(p, p.skills.lifepoints, HitsplatType.NORMAL)
        tick(TestUtils.PLAYER_DEATH_TICKS)
        p.skills.lifepoints = p.skills.maximumLifepoints
    }

    /** One of each resource of the room worked until it is spent. */
    private fun resources(room: Int) {
        for (s in scenery(room)) {
            val (kind, _) = Resource.of(s.id) ?: continue
            val p = next()
            val beside = listOf(0 to 1, 1 to 0, 0 to -1, -1 to 0).map { (x, y) -> s.location.transform(x, y, 0) }.firstOrNull { RegionManager.getClippingFlag(it) == 0 } ?: continue
            walk(p, beside)
            if (kind == Resource.CHEST) content.minigame.dungeoneering.ResourceListeners().openChest(p, s)
            else {
                p.inventory.toArray().filterNotNull().filter { it.id == kind.product(0) }.forEach { p.inventory.remove(it) }
                TestUtils.simulateInteraction(p, s, 0)
                repeat(120) { if (RegionManager.getObject(s.location.x, s.location.y, s.location.z, s.id) != null && p.scripts.getActiveScript() != null) tick() }
                say("$kind ${if (RegionManager.getObject(s.location.x, s.location.y, s.location.z, s.id) == null) "spent" else "left"}")
                for (i in p.inventory.toArray().filterNotNull()) if (i.id == Resource.of(s.id)!!.let { (k, t) -> k.product(t) }) p.inventory.remove(i)
            }
            tick(2)
        }
    }

    private fun boss() {
        if (d.layout.boss !in d.map.opened) return
        for (p in inside()) { p.properties.teleportLocation = d.map.tile(d.layout.boss, 7, 2) }
        tick(10)
        repeat(8) { d.bossMonster?.takeIf { it.isActive }?.let { kill(it) } }
        if (!d.cleared) { say("boss ${d.boss} ended by hand"); d.bossKilled() }
        tick(3)
        for (g in floorItems(d.layout.boss)) take(g)
        tick(2)
    }

    /** One member leaves by the start room's way, the rest by the boss's ladder. */
    private fun out() {
        if (inside().size > 1) { d.leave(inside().last(), false); tick(3) }
        val at = scenery(d.layout.boss).first { it.id == d.loc(Dungeon.LADDER) }.location
        for (p in inside()) { d.ladder(p, at); tick() }
        for (p in inside()) FloorEnd.choose(p, FloorEnd.LEAVE)
        tick(4)
    }
}
