package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder

/**
 * Return the flow: four pillars round a central fountain, some broken, and rubble blocking the channels; mend the pillars
 * (Construction) and mine the rubble (Mining) so all four flow into the fountain (wiki). Ours, a fan server's port: each
 * pillar is broken at 1 in 2; each pillar's channel to the fountain is laid at random in its quarter, a straight first
 * piece blocked by rubble at 1 in 2; a channel flows from its pillar once the pillar stands, up to the first rubble; the
 * fountain flows when every broken pillar is mended and every rubble mined. Mining takes a pickaxe, mending a hammer.
 */
class ReturnTheFlow(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "Water flows into the fountain, and you hear a click. All the doors in the room are now unlocked."
    /** Pillars broken and rubble standing: the room's tasks left. */
    var tasks = 0; private set
    val flows = ArrayList<Flow>()
    private val endY = 1 + rnd.nextInt(2)

    override fun start() {
        // the template's own rubble round the fountain goes; the channels bring their own
        for (s in locs(RUBBLE)) if (local(s.location)!!.let { (x, y) -> x in 5..10 && y in 5..10 }) SceneryBuilder.remove(s)
        val ccw = rnd.nextBoolean()
        var ptr = if (ccw) 1 else 0
        for (i in 0 until 4) {
            val (px, py) = PILLARS[ptr]
            val broken = rnd.nextBoolean()
            if (broken) tasks++
            place(if (broken) PILLAR_BROKEN else PILLAR, px, py, 10, (if (ccw) 1 + i else 3 + i) and 3)
            val flow = Flow(px, py)
            if (ccw) flow.mirror()
            var dry = broken
            for (n in flow.pieces()) {
                when (i) {
                    1 -> { val t = n.x; n.x = 1 + n.y; n.y = 4 - t }
                    2 -> { n.y = 3 - n.y; n.x = 5 - n.x }
                    3 -> { val t = n.x; n.x = 4 - n.y; n.y = t - 1 }
                }
                n.rotation += i
                place(if (n.corner) (if (dry || n.blocked) CORNER else CORNER_FLOW) else (if (dry || n.blocked) STRAIGHT else STRAIGHT_FLOW), 5 + n.x, 6 + n.y, 22, n.rotation)
                if (n.blocked) {
                    place(if (dry) RUBBLE else RUBBLE_FLOW, 5 + n.x, 6 + n.y, 10, n.rotation)
                    dry = true
                }
            }
            flows += flow
            ptr = (ptr + 1) and 3
        }
        if (tasks == 0) finish()
    }

    override fun use(p: Player, s: Scenery, option: String) {
        val id = Dg.loc601(s.id)
        val at = local(s.location) ?: return
        if (id == PILLAR_BROKEN) {
            if (!can(p, Skills.CONSTRUCTION, "repair this pillar") || !has(p, "Hammer", "repair this pillar")) return
            val flow = flows.firstOrNull { it.pillar == at } ?: return
            animate(p, MEND)
            xp(p, Skills.CONSTRUCTION)
            SceneryBuilder.replace(s, s.transform(loc(PILLAR_MENDED)))
            flowFrom(flow.start)
            advance()
        } else if (id == RUBBLE || id == RUBBLE_FLOW) {
            val n = flows.firstNotNullOfOrNull { f -> f.pieces().firstOrNull { 5 + it.x == at.first && 6 + it.y == at.second } } ?: return
            if (!n.blocked || !can(p, Skills.MINING, "mine this rubble") || !pickaxe(p)) return
            xp(p, Skills.MINING)
            n.blocked = false
            SceneryBuilder.replace(s, s.transform(loc(if (id == RUBBLE) RUBBLE_CLEARED else RUBBLE_CLEARED_FLOW)))
            if (id == RUBBLE_FLOW) flowFrom(n)
            advance()
        }
    }

    /** Water runs down a channel from [from] to the first rubble, which it soaks. */
    private fun flowFrom(from: FlowPiece) {
        var n: FlowPiece = from
        while (n.next != null) {
            if (!n.corner && n.blocked) { place(RUBBLE_FLOW, 5 + n.x, 6 + n.y, 10, n.rotation); return }
            place(if (n.corner) CORNER_FLOW else STRAIGHT_FLOW, 5 + n.x, 6 + n.y, 22, n.rotation)
            n = n.next!!
        }
    }

    private fun advance() { if (--tasks == 0) finish() }

    private fun finish() {
        locs(PEDESTAL).forEach { SceneryBuilder.replace(it, it.transform(loc(PEDESTAL_FLOW))) }
        solve()
    }

    /** A piece of channel, in its quarter's tiles (5 + x, 6 + y): its turn, whether it turns a corner or holds rubble. */
    class FlowPiece(var x: Int, var y: Int, val fromDir: Int) {
        var next: FlowPiece? = null
        var rotation = 0
        var blocked = false
        var corner = false
    }

    /** One pillar's channel to the fountain: a random way through a two by three grid, then east into the fountain. */
    inner class Flow(px: Int, py: Int) {
        val pillar = px to py
        private val used = Array(2) { BooleanArray(3) }
        private var hasRock = false
        private var curr: FlowPiece? = null
        val start = piece(0, 0, false, 0, NORTH, false)

        init {
            while (curr!!.x != SIZE_X || curr!!.y != endY) {
                val c = curr!!
                if (rnd.nextBoolean()) {
                    if (c.x == SIZE_X && !used[c.x - 1][c.y]) { move(WEST); continue }
                    if (c.x == 0 && !used[SIZE_X][c.y]) { move(EAST); continue }
                }
                if (c.y == SIZE_Y) { if (!used[c.x][c.y - 1]) move(SOUTH) else move(EAST) } else move(NORTH)
            }
            move(EAST)
        }

        /** The pieces laid (all but the last, which is the fountain's). */
        fun pieces(): List<FlowPiece> = generateSequence(start) { it.next }.filter { it.next != null }.toList()

        private fun piece(x: Int, y: Int, corner: Boolean, rotation: Int, dir: Int, blocked: Boolean): FlowPiece {
            val n = FlowPiece(x, y, dir)
            curr?.let { c ->
                c.corner = corner
                if (!hasRock) {
                    hasRock = true
                    c.blocked = blocked
                    if (blocked) tasks++
                }
                c.next = n
                c.rotation = rotation
            }
            curr = n
            return n
        }

        private fun move(dir: Int) {
            val c = curr!!
            used[c.x][c.y] = true
            when {
                c.fromDir == NORTH && dir == NORTH -> piece(c.x, c.y + 1, false, 1, dir, rnd.nextBoolean())
                c.fromDir == EAST && dir == EAST -> piece(c.x + 1, c.y, false, 2, dir, rnd.nextBoolean())
                c.fromDir == NORTH && dir == EAST -> piece(c.x + 1, c.y, true, 3, dir, false)
                c.fromDir == SOUTH && dir == EAST -> piece(c.x + 1, c.y, true, 2, dir, false)
                c.fromDir == NORTH && dir == WEST -> piece(c.x - 1, c.y, true, 0, dir, false)
                c.fromDir == EAST && dir == SOUTH -> piece(c.x, c.y - 1, true, 0, dir, false)
                c.fromDir == EAST && dir == NORTH -> piece(c.x, c.y + 1, true, 1, dir, false)
                c.fromDir == WEST && dir == NORTH -> piece(c.x, c.y + 1, true, 2, dir, false)
                else -> error("return the flow: no channel piece from ${c.fromDir} to $dir")
            }
        }

        /** The channel laid the other way round (a counter-clockwise room). */
        fun mirror() {
            for (n in pieces()) {
                n.y = SIZE_Y - n.y + 1
                if (n.corner) n.rotation = 1 - n.rotation
                else if (n.rotation == 1) n.rotation += 2
            }
        }
    }

    companion object {
        /** Frozen's (634's ids): the fountain dry and flowing, a pillar broken and mended, rubble and channel pieces. */
        const val PEDESTAL = 54110; const val PEDESTAL_FLOW = 54114
        const val PILLAR = 54118; const val PILLAR_BROKEN = 54122; const val PILLAR_MENDED = 54126
        const val RUBBLE = 54130; const val RUBBLE_CLEARED = 54134; const val RUBBLE_FLOW = 54138; const val RUBBLE_CLEARED_FLOW = 54142
        const val STRAIGHT = 54146; const val STRAIGHT_FLOW = 54150; const val CORNER = 54154; const val CORNER_FLOW = 54158
        val PILLARS = listOf(5 to 5, 5 to 10, 10 to 10, 10 to 5)
        private const val NORTH = 0; private const val EAST = 1; private const val SOUTH = 2; private const val WEST = 3
        private const val SIZE_X = 1; private const val SIZE_Y = 2
        private const val MEND = 898
    }
}
