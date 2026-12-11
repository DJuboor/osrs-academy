package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.update.flag.context.Graphics

/**
 * Fishing ferret: a ferret on an island of tiles and holes; fish vile fish from the spot, cook them on the fire and
 * throw them onto tiles to lead the ferret to the pressure plate without it falling down a hole (wiki,
 * Dungeoneering/puzzles: Fishing, Cooking and Ranged). Ours (a fan server's): the island is the template's seven by
 * seven tiles and holes, set differently in each template; the plate and the ferret take two opposite corners; the
 * ferret goes to the fish in the order thrown, eats each, a step a tick, straight on the diagonal and then along; a
 * hole on the way drops it back to its corner and the fish on the island are lost. Fishing takes a fly fishing rod
 * and a feather, cooking the fire, throwing the room's Ranged level.
 */
class FishingFerret(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "You hear a click as the ferret steps on the pressure plate. All the doors in the room are now unlocked."
    lateinit var ferret: NPC
    /** Template tiles: the ferret's corner, where it is, and the plate's. */
    lateinit var start: Pair<Int, Int>
    lateinit var at: Pair<Int, Int>
    lateinit var plate: Pair<Int, Int>
    /** The fish on the island, in the order thrown, and where. */
    val fish = ArrayList<Pair<GroundItem, Pair<Int, Int>>>()
    /** The island's template tiles, and those of them that are holes. */
    lateinit var island: Set<Pair<Int, Int>>
    lateinit var holes: Set<Pair<Int, Int>>

    override fun start() {
        val placed = (0 until 16).flatMap { x -> (0 until 16).map { y -> x to y } }.associateWith { t ->
            val l = tile(t.first, t.second)
            (HOLES + TILE).firstOrNull { core.game.world.map.RegionManager.getObject(l.x, l.y, l.z, loc(it)) != null }
        }.filterValues { it != null }
        island = placed.keys
        val (x0, x1) = island.minOf { it.first } to island.maxOf { it.first }
        val (y0, y1) = island.minOf { it.second } to island.maxOf { it.second }
        val corners = if (rnd.nextBoolean()) listOf(x0 to y0, x1 to y1) else listOf(x1 to y0, x0 to y1)
        val flip = rnd.nextBoolean()
        start = if (flip) corners[1] else corners[0]
        plate = if (flip) corners[0] else corners[1]
        at = start
        holes = placed.filterValues { it != TILE }.keys - start - plate
        hole(plate)?.let { SceneryBuilder.replace(it, Scenery(loc(PLATE), it.location, it.type, it.rotation)) }
        hole(start)?.let { SceneryBuilder.replace(it, Scenery(loc(TILE), it.location, it.type, it.rotation)) }
        ferret = NPC(Dg.npc(FERRET), tile(start.first, start.second))
        ferret.isWalks = false
        ferret.isNeverWalks = true
        ferret.init()
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean { tick(); return solved || !ferret.isActive }
        })
    }

    private fun hole(t: Pair<Int, Int>): Scenery? {
        val l = tile(t.first, t.second)
        return HOLES.firstNotNullOfOrNull { core.game.world.map.RegionManager.getObject(l.x, l.y, l.z, loc(it)) }
    }

    /** A tick of the ferret: on the plate it solves the room; else it eats the fish it stands on or steps toward the next. */
    fun tick() {
        if (at == plate) { solve(); fish.forEach { removeGroundItem(it.first) }; fish.clear(); return }
        val (item, to) = fish.firstOrNull() ?: return
        if (at == to) { removeGroundItem(item); fish.removeAt(0); return }
        at = at.first + Integer.signum(to.first - at.first) to at.second + Integer.signum(to.second - at.second)
        val l = tile(at.first, at.second)
        ferret.walkingQueue.reset()
        ferret.walkingQueue.addPath(l.x, l.y)
        if (at in holes) {
            animate(ferret, Dg.seq(FALL))
            fish.forEach { removeGroundItem(it.first) }; fish.clear()
            at = start
            runTask(ferret, 1) { ferret.walkingQueue.reset(); ferret.properties.teleportLocation = tile(start.first, start.second) }
        }
    }

    /** [p] fishes the spot. */
    override fun use(p: Player, s: Scenery, option: String) {
        val need = level(Skills.FISHING)
        if (getStatLevel(p, Skills.FISHING) < need) { sendMessage(p, "You need a Fishing level of $need to catch a raw vile fish."); return }
        val feather = Supplies.byName.getValue("Feather")
        if (!inInventory(p, Supplies.byName.getValue("Fly fishing rod")) || !inInventory(p, feather)) {
            sendMessage(p, "You need a fly fishing rod and feathers to fish here."); return
        }
        animate(p, FISH_ANIM)
        removeItem(p, feather)
        addItemOrDrop(p, Supplies.byName.getValue("Raw vile fish"))
        xp(p, Skills.FISHING)
    }

    /** [p] cooks a raw vile fish on the fire. */
    fun cook(p: Player) {
        val need = level(Skills.COOKING)
        if (getStatLevel(p, Skills.COOKING) < need) { sendMessage(p, "You need a Cooking level of $need to cook a raw vile fish."); return }
        if (!removeItem(p, Supplies.byName.getValue("Raw vile fish"))) return
        animate(p, COOK_ANIM)
        addItemOrDrop(p, Supplies.byName.getValue("Vile fish"))
        xp(p, Skills.COOKING)
    }

    /** [p] throws a vile fish onto the island tile [s] stands on. */
    fun throwFish(p: Player, s: Scenery) {
        if (solved) { sendMessage(p, "I know it smells, but littering is wrong!"); return }
        val need = level(Skills.RANGE)
        if (getStatLevel(p, Skills.RANGE) < need) { sendMessage(p, "You need a Ranged level of $need to throw a vile fish."); return }
        val t = island.firstOrNull { tile(it.first, it.second) == s.location } ?: return
        val id = Supplies.byName.getValue("Vile fish")
        if (!removeItem(p, id)) return
        animate(p, Dg.seq(THROW)); p.graphics(Graphics(Dg.spot(THROW_SPOT)))
        face(p, s)
        spawnProjectile(p.location, s.location, Dg.spot(FLYING), 32, 0, 25, 15, 0)
        sendMessage(p, "You throw the fish.")
        sendGraphics(Dg.spot(LANDED), s.location)
        fish += produceGroundItem(null, id, 1, s.location) to t
    }

    companion object {
        const val FERRET = 11007
        const val TILE = 49546
        const val PLATE = 49555
        val HOLES = listOf(49549, 49552)
        const val SPOT = 49561
        const val FIRE = 49940
        // 601's objs: the listeners know them before Supplies reads the cache
        const val RAW_VILE_FISH = 17374
        const val VILE_FISH = 17375
        private const val FISH_ANIM = 622
        private const val COOK_ANIM = 897
        // a fan server's: the throw, its spots, the ferret falling
        const val THROW = 13325
        const val THROW_SPOT = 2521
        const val FLYING = 2522
        const val LANDED = 2523
        const val FALL = 13797
    }
}
