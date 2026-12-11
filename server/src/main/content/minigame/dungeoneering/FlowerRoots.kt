package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location

/**
 * Flower roots: a big flower whose roots fill the room, small flowers on them barring the way. Every flower turns red,
 * yellow, blue and purple in turn, the big one faster; chop only the small flowers of the big one's colour (Woodcutting
 * and a hatchet; another colour hurts), reach the big flower and uproot it (Farming) (wiki). The plants' ids, their
 * colour order (blue, purple, red, yellow), the turns (the big flower every 6 ticks, the small every 12) and the hurt
 * (three twentieths of life points) are a fan server's.
 */
class FlowerRoots(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    /** A flower: its kind (0 the big one, 1-4 the small) and colour, where it stands. */
    class Plant(val kind: Int, var colour: Int, val at: Location)

    val plants = ArrayList<Plant>()
    lateinit var big: Plant; private set
    private var turn = 0

    override fun start() {
        for (kind in PLANTS.indices) for (colour in 0..3) for (s in locs(PLANTS[kind][colour][0])) plants += Plant(kind, colour, s.location)
        big = plants.first { it.kind == 0 }
        GameWorld.Pulser.submit(object : Pulse(TURN) {
            override fun pulse(): Boolean {
                if (solved) return true
                val odd = turn++ % 2 == 1
                for (pl in plants.filter { it.kind == 0 || odd }) recolour(pl)
                return false
            }
        })
    }

    /** [pl] turns to its next colour: its turning loc, then the new colour's own once the turn has played. */
    private fun recolour(pl: Plant) {
        val s = at(pl) ?: return
        SceneryBuilder.replace(s, s.transform(loc(PLANTS[pl.kind][pl.colour][1])))
        pl.colour = (pl.colour + 1) % 4
        val c = pl.colour
        GameWorld.Pulser.submit(object : Pulse(TURNING) {
            override fun pulse(): Boolean {
                if (pl in plants && pl.colour == c) at(pl)?.let { SceneryBuilder.replace(it, it.transform(loc(PLANTS[pl.kind][c][0]))) }
                return true
            }
        })
    }

    private fun at(pl: Plant): Scenery? =
        PLANTS[pl.kind].flatMap { it.toList() }.firstNotNullOfOrNull { core.game.world.map.RegionManager.getObject(pl.at.x, pl.at.y, pl.at.z, loc(it)) }

    override fun use(p: Player, s: Scenery, option: String) {
        val pl = plants.firstOrNull { it.at == s.location } ?: return
        if (pl.kind == 0) uproot(p) else chop(p, pl, s)
    }

    private fun chop(p: Player, pl: Plant, s: Scenery) {
        if (pl.colour != big.colour) {
            sendMessage(p, "The flower lashes out as you swing at it.")
            impact(p, p.skills.maximumLifepoints * 3 / 20)
            return
        }
        if (!can(p, Skills.WOODCUTTING, "chop down this plant")) return
        val t = GatherTool.HATCHET.best(p) ?: run { sendMessage(p, "You need a hatchet you can use to chop this."); return }
        animate(p, Dg.seq(GatherTool.HATCHET.seq601 + t))
        lock(p, 2)
        xp(p, Skills.WOODCUTTING)
        plants.remove(pl)
        SceneryBuilder.remove(s)
    }

    private fun uproot(p: Player) {
        if (!can(p, Skills.FARMING, "uproot this plant")) return
        animate(p, UPROOT)
        lock(p, 2)
        xp(p, Skills.FARMING)
        for (pl in plants) at(pl)?.let { SceneryBuilder.remove(it) }
        plants.clear()
        locs(*LEAVES).forEach { SceneryBuilder.remove(it) }
        solve()
    }

    companion object {
        /** 634's flowers: each kind (the big one, then the four small), each colour (blue, purple, red, yellow), steady and turning. */
        val PLANTS = arrayOf(
            arrayOf(intArrayOf(35507, 35520), intArrayOf(35523, 35525), intArrayOf(35562, 35568), intArrayOf(35569, 35576)),
            arrayOf(intArrayOf(35577, 35588), intArrayOf(35602, 35604), intArrayOf(35606, 35609), intArrayOf(35611, 35613)),
            arrayOf(intArrayOf(35616, 35625), intArrayOf(35655, 35685), intArrayOf(35689, 35708), intArrayOf(35709, 35712)),
            arrayOf(intArrayOf(35715, 35718), intArrayOf(35719, 35720), intArrayOf(35734, 35739), intArrayOf(35778, 35780)),
            arrayOf(intArrayOf(35799, 35800), intArrayOf(35804, 35808), intArrayOf(35809, 35812), intArrayOf(35830, 35835)))
        /** The leaves over the room's doorways, gone once it is solved. */
        val LEAVES = intArrayOf(35838, 35839, 35842, 35847, 35849)
        val LOCS: List<Int> = PLANTS.flatMap { k -> k.flatMap { it.toList() } }
        const val TURN = 6
        const val TURNING = 3
        private const val UPROOT = 2282
    }
}
