package content.quest.toweroflife

import core.api.*
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player

/**
 * The three machines' interfaces (this cache's 510 pressure machine, 511 pipe machine, 509 cage). The interfaces have no
 * client scripts of their own, so the server keeps each puzzle's state (in the cache's own TOL varbits where it has
 * them) and redraws the components. The rules are the OSRS wiki's walkthroughs: the pressure machine's balls plug a
 * hole when a valve turned left brings them onto it, and only with its route's lever set; the pipe machine's five
 * pieces lock in at their places; the cage's twelve missing bars take a horizontal or vertical bar of the right length.
 * [puzzleClicks] gives the next control to press, for quest_helper and the agents.
 */
class TowerOfLifePuzzles : InterfaceListener {

    companion object {
        const val CAGE_IFACE = 509
        const val PRESSURE_IFACE = 510
        const val PIPE_IFACE = 511

        // ---- pressure machine (510) ----
        /** Each valve's Turn left / Turn right buttons. */
        val VALVE_LEFT = intArrayOf(82, 84, 86, 89)
        val VALVE_RIGHT = intArrayOf(83, 85, 87, 88)
        const val LEFT_LEVER = 118
        const val LEFT_LEVER_DOWN = 160
        const val RIGHT_LEVER = 119
        const val RIGHT_LEVER_DOWN = 161
        const val START = 3
        const val FULL = 7
        /** Where each pipe's hole is, in valve turns from 0 (the walkthrough: left twice, left twice, right twice and back one, right three times and back one). */
        val HOLE = intArrayOf(1, 1, 4, 5)
        /** The lever each pipe's route needs: left lever up, left down, right up, right down. */
        private fun leverOk(p: Player, i: Int) = when (i) {
            0 -> getVarbit(p, TowerOfLife.VB_LEVER1) == 0
            1 -> getVarbit(p, TowerOfLife.VB_LEVER1) == 1
            2 -> getVarbit(p, TowerOfLife.VB_LEVER2) == 0
            else -> getVarbit(p, TowerOfLife.VB_LEVER2) == 1
        }
        // Drawn parts: lever layers (up, down), the leaking holes, the plugged holes, the full pipes and the balls
        private val LEVER_LAYERS = arrayOf(intArrayOf(24, 94), intArrayOf(25, 95))
        private val LEAK_LAYERS = intArrayOf(75, 76, 77, 78)
        private val LEAK_MODELS = intArrayOf(151, 152, 153, 154)
        private val PLUG_LAYERS = intArrayOf(92, 90, 93, 91)
        private val FULL_LAYERS = intArrayOf(6, 17, 66, 18)
        private val BALLS = intArrayOf(114, 115, 116, 117)
        private val BALL_LAYERS = intArrayOf(19, 20, 21, 23)
        private val BALL_BASE = arrayOf(intArrayOf(5, 249), intArrayOf(57, 254), intArrayOf(161, 265), intArrayOf(221, 269))

        private fun level(p: Player, i: Int) = getVarbit(p, TowerOfLife.VB_PRES_LEVEL[i])
        private fun solved(p: Player, i: Int) = getVarbit(p, TowerOfLife.VB_PRES_SOLVED1 + i) == 1

        // ---- pipe machine (511) ----
        val PIECES = intArrayOf(4, 5, 6, 7, 8)
        const val ROTATE = 10
        const val MOVE_LEFT = 29
        const val MOVE_RIGHT = 31
        const val MOVE_UP = 33
        const val MOVE_DOWN = 35
        const val STEP = 10
        /** The pieces' starting places and sizes, and the slots in the machine (layer 3 at 66,16) they lock into. */
        private val PIECE_START = arrayOf(intArrayOf(380, 147, 124, 175), intArrayOf(356, 12, 49, 107), intArrayOf(318, 231, 50, 93), intArrayOf(445, 60, 70, 70), intArrayOf(327, 169, 54, 59))
        private val SLOTS = arrayOf(intArrayOf(73, 23, 55, 43), intArrayOf(135, 23, 55, 43), intArrayOf(195, 23, 55, 43), intArrayOf(256, 23, 55, 43), intArrayOf(162, 229, 56, 46))
        /** The largest piece (the wiki: the only one to rotate) starts turned twice. */
        private const val TURNING = 0
        private fun target(i: Int): IntArray {
            val s = SLOTS[i]; val pc = PIECE_START[i]
            return intArrayOf(s[0] + s[2] / 2 - pc[2] / 2, s[1] + s[3] / 2 - pc[3] / 2)
        }
        private fun locked(p: Player, i: Int) = getVarbit(p, TowerOfLife.VB_PIPE_PIECE1 + i) == 1
        private fun pos(p: Player, i: Int): IntArray =
            getAttribute<IntArray?>(p, "tol:pipe-pos-$i", null) ?: intArrayOf(PIECE_START[i][0], PIECE_START[i][1]).also { setAttribute(p, "tol:pipe-pos-$i", it) }
        private fun rotation(p: Player) = getAttribute(p, "tol:pipe-rot", 2)

        // ---- cage (509) ----
        /** The four sides as the rotate buttons turn them, each its layer and its three missing bars (component, horizontal, length). */
        class Bar(val component: Int, val horizontal: Boolean, val length: Int)
        val SIDES = listOf(
            5 to listOf(Bar(42, true, 2), Bar(41, true, 3), Bar(40, false, 2)),
            6 to listOf(Bar(46, true, 2), Bar(44, false, 2), Bar(45, false, 4)),
            7 to listOf(Bar(48, true, 4), Bar(49, false, 2), Bar(50, false, 3)),
            4 to listOf(Bar(36, true, 2), Bar(37, true, 2), Bar(38, false, 2)),
        )
        const val ROTATE_LEFT = 9
        const val ROTATE_RIGHT = 11
        const val PLACE = 13
        const val HORIZONTAL = 19
        const val VERTICAL = 21
        const val LONGER = 27
        const val SHORTER = 25
        const val LENGTH_TEXT = 30
        private const val ATTR_BARS = "/save:tol:cage-bars"
        private fun bars(p: Player) = getAttribute(p, ATTR_BARS, 0)
        private fun fixed(p: Player, side: Int, bar: Int) = (bars(p) and (1 shl (side * 3 + bar))) != 0
        private fun side(p: Player) = getAttribute(p, "tol:cage-side", 0)
        private fun orientation(p: Player) = getAttribute<Boolean?>(p, "tol:cage-horizontal", null)
        private fun length(p: Player) = getAttribute(p, "tol:cage-length", 1)

        fun open(player: Player, iface: Int) {
            openInterface(player, iface)
            when (iface) {
                PRESSURE_IFACE -> {
                    if (!getAttribute(player, "/save:tol:pres-init", false)) {
                        for (i in 0..3) setVarbit(player, TowerOfLife.VB_PRES_LEVEL[i], START, true)
                        setAttribute(player, "/save:tol:pres-init", true)
                    }
                    drawPressure(player)
                }
                PIPE_IFACE -> drawPipes(player)
                CAGE_IFACE -> drawCage(player)
            }
        }

        // ---- pressure machine ----
        fun turn(p: Player, i: Int, dir: Int) {
            if (!leverOk(p, i)) { sendMessage(p, "Nothing happens."); return }
            val vb = TowerOfLife.VB_PRES_LEVEL[i]
            val now = (level(p, i) + dir).coerceIn(0, FULL)
            setVarbit(p, vb, now, true)
            if (!solved(p, i) && dir < 0 && now == HOLE[i]) {
                setVarbit(p, TowerOfLife.VB_PRES_SOLVED1 + i, 1, true)
                setVarbit(p, vb, 0, true)
                sendMessage(p, "Pipe ${i + 1}: The leak is blocked!")
            }
            drawPressure(p)
            if ((0..3).all { solved(p, it) && level(p, it) == FULL }) {
                closeInterface(p)
                setVarbit(p, TowerOfLife.VB_PRES_PROG, 2, true)
                TowerOfLifeListeners.machineWorking(p, false)
            }
        }

        fun lever(p: Player, which: Int) {
            val vb = if (which == 0) TowerOfLife.VB_LEVER1 else TowerOfLife.VB_LEVER2
            setVarbit(p, vb, 1 - getVarbit(p, vb), true)
            drawPressure(p)
        }

        private fun drawPressure(p: Player) {
            for (l in 0..1) {
                val down = getVarbit(p, if (l == 0) TowerOfLife.VB_LEVER1 else TowerOfLife.VB_LEVER2) == 1
                setComponentVisibility(p, PRESSURE_IFACE, LEVER_LAYERS[l][0], down)
                setComponentVisibility(p, PRESSURE_IFACE, LEVER_LAYERS[l][1], !down)
            }
            for (i in 0..3) {
                val plugged = solved(p, i)
                val leaking = !plugged && level(p, i) > HOLE[i]
                setComponentVisibility(p, PRESSURE_IFACE, LEAK_LAYERS[i], !leaking)
                if (leaking) sendAnimationOnInterface(p, TolAnim.INTERFACE_LEAK, PRESSURE_IFACE, LEAK_MODELS[i])
                setComponentVisibility(p, PRESSURE_IFACE, PLUG_LAYERS[i], !plugged)
                setComponentVisibility(p, PRESSURE_IFACE, FULL_LAYERS[i], !(plugged && level(p, i) == FULL))
                setComponentVisibility(p, PRESSURE_IFACE, BALL_LAYERS[i], plugged)
                if (!plugged) p.packetDispatch.sendRepositionOnInterface(PRESSURE_IFACE, BALLS[i], BALL_BASE[i][0], BALL_BASE[i][1] - (level(p, i) - START) * 8)
            }
        }

        // ---- pipe machine ----
        fun select(p: Player, i: Int) {
            if (locked(p, i)) return
            setAttribute(p, "tol:pipe-sel", i)
        }

        fun move(p: Player, dx: Int, dy: Int) {
            val i = getAttribute(p, "tol:pipe-sel", -1)
            if (i < 0 || locked(p, i)) return
            val at = pos(p, i)
            at[0] += dx * STEP; at[1] += dy * STEP
            settle(p, i)
        }

        fun rotate(p: Player) {
            val i = getAttribute(p, "tol:pipe-sel", -1)
            if (i != TURNING || locked(p, i)) return
            setAttribute(p, "tol:pipe-rot", (rotation(p) + 1) % 4)
            settle(p, i)
        }

        /** Locks a piece that is within a step of its place and the right way round. */
        private fun settle(p: Player, i: Int) {
            val at = pos(p, i); val t = target(i)
            if (Math.abs(at[0] - t[0]) < STEP && Math.abs(at[1] - t[1]) < STEP && (i != TURNING || rotation(p) == 0)) {
                at[0] = t[0]; at[1] = t[1]
                setVarbit(p, TowerOfLife.VB_PIPE_PIECE1 + i, 1, true)
                removeAttribute(p, "tol:pipe-sel")
            }
            drawPipes(p)
            if (PIECES.indices.all { locked(p, it) }) {
                closeInterface(p)
                setVarbit(p, TowerOfLife.VB_PIPE_PROG, 2, true)
                TowerOfLifeListeners.machineWorking(p, false)
            }
        }

        private fun drawPipes(p: Player) {
            for (i in PIECES.indices) {
                val at = if (locked(p, i)) target(i) else pos(p, i)
                p.packetDispatch.sendRepositionOnInterface(PIPE_IFACE, PIECES[i], at[0], at[1])
            }
            p.packetDispatch.sendAngleOnInterface(PIPE_IFACE, PIECES[TURNING], 1050, 0, rotation(p) * 512)
        }

        // ---- cage ----
        fun place(p: Player) {
            val horizontal = orientation(p) ?: return
            val s = side(p)
            val bars = SIDES[s].second
            val j = bars.indices.firstOrNull { !fixed(p, s, it) && bars[it].horizontal == horizontal && bars[it].length == length(p) }
            removeAttribute(p, "tol:cage-horizontal")
            if (j != null) {
                setAttribute(p, ATTR_BARS, bars(p) or (1 shl (s * 3 + j)))
                sendMessage(p, "You fix the part of the cage!")
            }
            drawCage(p)
            if (SIDES.indices.all { si -> SIDES[si].second.indices.all { fixed(p, si, it) } }) {
                sendMessage(p, "It's complete!")
                closeInterface(p)
                setVarbit(p, TowerOfLife.VB_CAGE_PROG, 2, true)
                setVarbit(p, TowerOfLife.VB_CAGE_STATE, 1, true)
                TowerOfLifeListeners.machineWorking(p, true)
            }
        }

        private fun drawCage(p: Player) {
            val s = side(p)
            for ((si, sd) in SIDES.withIndex()) {
                setComponentVisibility(p, CAGE_IFACE, sd.first, si != s)
                for ((j, b) in sd.second.withIndex()) setComponentVisibility(p, CAGE_IFACE, b.component, !fixed(p, si, j))
            }
            setComponentVisibility(p, CAGE_IFACE, 20, orientation(p) != true)
            setComponentVisibility(p, CAGE_IFACE, 22, orientation(p) != false)
            setInterfaceText(p, length(p).toString(), CAGE_IFACE, LENGTH_TEXT)
        }

        /**
         * The next control to press in an open machine, for quest_helper's `puzzle` steps ("tol-pressure", "tol-pipe",
         * "tol-cage"): the server knows each answer, so an agent is walked through it a click at a time.
         */
        fun puzzleClicks(p: Player, kind: String): List<Map<String, Any>>? {
            fun click(iface: Int, component: Int, option: String) = listOf(linkedMapOf<String, Any>("interface" to iface, "component" to component, "option" to option))
            when (kind) {
                "tol-pressure" -> {
                    for (i in 0..3) {
                        if (solved(p, i) && level(p, i) == FULL) continue
                        if (!leverOk(p, i)) return if (i < 2) click(PRESSURE_IFACE, LEFT_LEVER, "Pull left lever") else click(PRESSURE_IFACE, RIGHT_LEVER, "Pull right lever")
                        val left = !solved(p, i) && level(p, i) > HOLE[i]
                        return if (left) click(PRESSURE_IFACE, VALVE_LEFT[i], "Turn left") else click(PRESSURE_IFACE, VALVE_RIGHT[i], "Turn right")
                    }
                }
                "tol-pipe" -> {
                    for (i in PIECES.indices) {
                        if (locked(p, i)) continue
                        // the whole way for this piece at once: a piece is many steps of 10 from its slot (the largest about 50)
                        val out = ArrayList<Map<String, Any>>()
                        if (getAttribute(p, "tol:pipe-sel", -1) != i) out += click(PIPE_IFACE, PIECES[i], "Select")
                        if (i == TURNING) repeat((4 - rotation(p)) % 4) { out += click(PIPE_IFACE, ROTATE, "Rotate") }
                        val at = pos(p, i); val t = target(i)
                        val dx = (t[0] - at[0]) / STEP; val dy = (t[1] - at[1]) / STEP
                        repeat(Math.abs(dx)) { out += click(PIPE_IFACE, if (dx < 0) MOVE_LEFT else MOVE_RIGHT, if (dx < 0) "Move left" else "Move right") }
                        repeat(Math.abs(dy)) { out += click(PIPE_IFACE, if (dy < 0) MOVE_UP else MOVE_DOWN, if (dy < 0) "Move up" else "Move down") }
                        return out.ifEmpty { click(PIPE_IFACE, MOVE_DOWN, "Move down") }
                    }
                }
                "tol-cage" -> {
                    val s = side(p)
                    val bars = SIDES[s].second
                    val j = bars.indices.firstOrNull { !fixed(p, s, it) } ?: return click(CAGE_IFACE, ROTATE_RIGHT, "Rotate Right")
                    val b = bars[j]
                    // the whole bar at once (its way round, its length, then in), as the pipe machine's pieces are
                    val out = ArrayList<Map<String, Any>>()
                    if (orientation(p) != b.horizontal) out += click(CAGE_IFACE, if (b.horizontal) HORIZONTAL else VERTICAL, "Select")
                    repeat(Math.abs(length(p) - b.length)) { out += if (length(p) < b.length) click(CAGE_IFACE, LONGER, "Increase length") else click(CAGE_IFACE, SHORTER, "Decrease length") }
                    out += click(CAGE_IFACE, PLACE, "Confirm")
                    return out
                }
            }
            return null
        }
        /** A control pressed in one of the machines (the interfaces' buttons, and the tests and agents through them). */
        fun press(player: Player, iface: Int, button: Int) {
            when (iface) {
                PRESSURE_IFACE -> {
                    val l = VALVE_LEFT.indexOf(button); val r = VALVE_RIGHT.indexOf(button)
                    when {
                        l >= 0 -> turn(player, l, -1)
                        r >= 0 -> turn(player, r, 1)
                        button == LEFT_LEVER || button == LEFT_LEVER_DOWN -> lever(player, 0)
                        button == RIGHT_LEVER || button == RIGHT_LEVER_DOWN -> lever(player, 1)
                    }
                }
                PIPE_IFACE -> when (button) {
                    in PIECES -> select(player, PIECES.indexOf(button))
                    MOVE_LEFT -> move(player, -1, 0)
                    MOVE_RIGHT -> move(player, 1, 0)
                    MOVE_UP -> move(player, 0, -1)
                    MOVE_DOWN -> move(player, 0, 1)
                    ROTATE -> rotate(player)
                }
                CAGE_IFACE -> {
                    when (button) {
                        HORIZONTAL -> setAttribute(player, "tol:cage-horizontal", true)
                        VERTICAL -> setAttribute(player, "tol:cage-horizontal", false)
                        LONGER -> setAttribute(player, "tol:cage-length", (length(player) + 1).coerceAtMost(5))
                        SHORTER -> setAttribute(player, "tol:cage-length", (length(player) - 1).coerceAtLeast(1))
                        ROTATE_LEFT -> setAttribute(player, "tol:cage-side", (side(player) + 3) % 4)
                        ROTATE_RIGHT -> setAttribute(player, "tol:cage-side", (side(player) + 1) % 4)
                        PLACE -> { place(player); return }
                    }
                    drawCage(player)
                }
            }
        }
    }

    override fun defineInterfaceListeners() {
        for (iface in intArrayOf(PRESSURE_IFACE, PIPE_IFACE, CAGE_IFACE)) on(iface) { player, _, _, button, _, _ -> press(player, iface, button); true }
    }
}
