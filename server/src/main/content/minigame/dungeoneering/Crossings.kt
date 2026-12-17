package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.map.RegionManager

/**
 * Lodestone power: a pit of stepping stones and gaps between the way in and an unpowered lodestone; carry the power
 * crystal over, jumping the gaps (Agility), while a guardian sphere closes in, and unlock the lodestone with it (wiki).
 * Ours: the sphere comes once someone first jumps, four rows ahead of them, and after every jump moves a step toward
 * the jumper; on them, it hurts (three tenths of life points) and throws them back to the near side. A failed jump
 * hurts and leaves you where you stood.
 */
class LodestonePower(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "The lodestone hums with power, and you hear a click. All the doors in the room are now unlocked."
    var sphere: NPC? = null; private set
    /** The sphere's template tile. */
    var sphereAt = 0 to 0; private set

    override val once get() = listOf(Dg.obj(CRYSTAL))

    override fun start() {
        DungeonDrops.place(Dg.obj(CRYSTAL), 1, tile(CRYSTAL_AT.first, CRYSTAL_AT.second))
    }

    override fun use(p: Player, s: Scenery, option: String) {
        when (Dg.loc601(s.id)) {
            GAP -> jump(p, s)
            LODESTONE -> {
                if (!removeItem(p, Dg.obj(CRYSTAL))) { sendMessage(p, "The lodestone needs a power crystal to unlock it."); return }
                animate(p, HookRoom.TAKE)
                SceneryBuilder.replace(s, s.transform(loc(LIT)))
                solve()
            }
        }
    }

    fun jump(p: Player, s: Scenery) {
        val dx = s.location.x - p.location.x; val dy = s.location.y - p.location.y
        if (kotlin.math.abs(dx) + kotlin.math.abs(dy) != 1) { sendMessage(p, "You need to stand beside the gap to jump it."); return }
        val to = s.location.transform(dx, dy, 0)
        // a loc or blocked floor there (the pit's platforms carry floor decoration, which is no bar)
        if (RegionManager.getClippingFlag(to) and 0x200100 != 0) { sendMessage(p, "There is nowhere to land."); return }
        if (!can(p, Skills.AGILITY, "jump the gap")) return
        if (!succeeds(p, Skills.AGILITY)) {
            sendMessage(p, "You slip as you jump, and scramble back.")
            impact(p, p.skills.maximumLifepoints / 10)
            return
        }
        xp(p, Skills.AGILITY)
        forceMove(p, p.location, to, 0, 45, null, PlankBridge.JUMP)
        landed(p, local(to) ?: return)
    }

    /** After [p]'s jump to template tile [at]: the sphere comes, or steps toward them. */
    fun landed(p: Player, at: Pair<Int, Int>) {
        val n = sphere
        if (n == null) {
            sphereAt = at.first to minOf(at.second + 4, 9)
            sphere = NPC(Dg.npc(SPHERE), tile(sphereAt.first, sphereAt.second)).also { it.isWalks = false; it.isNeverWalks = true; it.init() }
            return
        }
        sphereAt = sphereAt.first + Integer.signum(at.first - sphereAt.first) to sphereAt.second + Integer.signum(at.second - sphereAt.second)
        n.properties.teleportLocation = tile(sphereAt.first, sphereAt.second)
        if (sphereAt == at) {
            sendMessage(p, "The guardian sphere blasts you back across the pit!")
            impact(p, p.skills.maximumLifepoints * 3 / 10)
            runTask(p, 2) { p.properties.teleportLocation = tile(CRYSTAL_AT.first, CRYSTAL_AT.second) }
        }
    }

    companion object {
        /** 601's: the gap, the lodestone (Unlock) and lit; the guardian sphere; the power crystal and where it lies. */
        const val GAP = 49567; const val LODESTONE = 49570; const val LIT = 49573
        const val SPHERE = 11009
        const val CRYSTAL = 17376
        val CRYSTAL_AT = 7 to 2
    }
}

/**
 * Agility maze: a run of traps (suspicious grooves, a wall of wires, a pendulum, spinning blades) between the way in and
 * a door that opens from behind (wiki: "make your way through the obstacles"). The template fences the wires' and the
 * pendulum's tiles off, so one who gets past is carried over them. Ours: each trap stepped into asks an
 * Agility roll, a failure hurting (a tenth of life points) and stopping you; once one party member has passed all four
 * the room is solved and its door opens.
 */
class AgilityMaze(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "You make it through the maze, and you hear a click. All the doors in the room are now unlocked."
    /** The traps each player has passed. */
    val passed = HashMap<Player, HashSet<Int>>()

    override fun start() {}

    private fun inside(s: Scenery, l: Location) = l.x in s.location.x until s.location.x + s.sizeX && l.y in s.location.y until s.location.y + s.sizeY

    override fun step(p: Player, from: Location, to: Location): Boolean {
        val trap = locs(*TRAPS.toIntArray()).firstOrNull { inside(it, to) && !inside(it, from) } ?: return true
        val id = Dg.loc601(trap.id)!!
        if (!pass(p, id)) return false
        if (id == BLADES) return true
        p.pulseManager.clear(); p.walkingQueue.reset() // the walk that brought them would go on, back into it
        forceMove(p, from, over(trap, from), 0, 60)
        return false
    }

    /** The open tile past trap [s], straight across from [from] or the nearest to that. */
    private fun over(s: Scenery, from: Location): Location {
        val l = s.location; val w = s.sizeX; val h = s.sizeY
        val (far, side) = when {
            from.x < l.x -> from.transform(w + l.x - from.x, 0, 0) to (0 until h).map { Location.create(l.x + w, l.y + it, l.z) }
            from.x >= l.x + w -> from.transform(l.x - 1 - from.x, 0, 0) to (0 until h).map { Location.create(l.x - 1, l.y + it, l.z) }
            from.y < l.y -> from.transform(0, h + l.y - from.y, 0) to (0 until w).map { Location.create(l.x + it, l.y + h, l.z) }
            else -> from.transform(0, l.y - 1 - from.y, 0) to (0 until w).map { Location.create(l.x + it, l.y - 1, l.z) }
        }
        return side.filter { RegionManager.getClippingFlag(it) and 0x100 == 0 }.minByOrNull { it.getDistance(far) } ?: far
    }

    /** [p] tries trap [id]: false if they fail it. */
    fun pass(p: Player, id: Int): Boolean {
        if (!can(p, Skills.AGILITY, "get past the trap")) return false
        if (!succeeds(p, Skills.AGILITY)) {
            sendMessage(p, "The trap catches you!")
            impact(p, p.skills.maximumLifepoints / 10)
            return false
        }
        xp(p, Skills.AGILITY)
        val mine = passed.getOrPut(p) { HashSet() }
        mine += id
        if (mine.size == TRAPS.size + 1) solve()
        return true
    }

    override fun use(p: Player, s: Scenery, option: String) {
        when (Dg.loc601(s.id)) {
            GROOVES -> if (pass(p, GROOVES)) forceMove(p, p.location, s.location, 0, 30)
            DOOR -> {
                if (!solved) { sendMessage(p, "The door is locked from the other side."); return }
                locs(DOOR).forEach { SceneryBuilder.remove(it) } // the NS and NSW rooms' door is two wall pieces
            }
        }
    }

    companion object {
        /** 601's wall of wires, pendulum and spinning blades (walked into), the grooves (634's, stepped onto), the door. */
        val TRAPS = listOf(49656, 49659, 49662)
        /** The one walked through: the template fences off the others' tiles. */
        private const val BLADES = 49662
        const val GROOVES = 49665
        const val DOOR = 49693
    }
}
