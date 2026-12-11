package content.quest.catapultconstruction

import content.quest.catapultconstruction.CatapultConstruction.Companion.BUILDING
import content.quest.catapultconstruction.CatapultConstruction.Companion.BUILT
import core.api.*
import core.cache.def.impl.DataMap
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items

/**
 * The catapult builder: interface 681 (the two sides of the frame, the tray of ten mahogany parts, the "Repairs
 * Complete" panel) with its control panel 683 in the side tab (move, rotate, flip side, restart).
 *
 * The cache's clientscripts move and turn a piece on the client the moment its button is pressed (procs 846 and 849,
 * 18 pixels a square, a quarter turn 512 units of yaw); the server keeps the same state in the quest's own varbits and
 * redraws the piece after every press, so what is saved is what the player sees. Per piece: square column and row
 * (4400/4401, then each piece four varbits on), quarter turns and side (0 the purple side, 1 the orange); a piece out
 * of play sits on the clientscripts' (7, 2), which proc 841 never draws. 4398 is the selected piece (10 none) and 4399
 * the side on view.
 *
 * The frame of each side is the squares the solution covers (the RuneScape wiki's two solution screenshots, measured
 * on the 18-pixel grid); a side is done when its pieces cover exactly those squares without overlapping, so any
 * arrangement that fills both frames repairs the catapult.
 */
class CatapultBuilder : InterfaceListener {
    companion object {
        const val BUILDER = 681
        const val CONTROLS = 683

        private const val OP1 = 155
        private const val OP2 = 196

        const val VB_SELECTED = 4398
        const val VB_SIDE = 4399
        const val NONE = 10
        val VB_X = intArrayOf(4400, 4404, 4408, 4412, 4416, 4420, 4424, 4428, 4432, 4436)
        val VB_Y = intArrayOf(4401, 4405, 4409, 4413, 4417, 4421, 4425, 4431, 4433, 4437)
        val VB_TURN = intArrayOf(4402, 4407, 4410, 4414, 4418, 4422, 4426, 4429, 4434, 4438)
        val VB_PIECE_SIDE = intArrayOf(4403, 4406, 4411, 4415, 4419, 4423, 4427, 4430, 4435, 4439)
        const val OUT_X = 7
        const val OUT_Y = 2
        const val MAX_X = 15
        const val MAX_Y = 11
        private const val ATTR_SET = "/save:catcon:board"

        /** Each piece's footprint in squares, unturned (procs 853 and 854). */
        val W = intArrayOf(2, 3, 4, 5, 3, 4, 4, 3, 4, 3)
        val H = intArrayOf(1, 1, 1, 1, 2, 2, 2, 2, 2, 3)
        /** The squares each piece covers, unturned, as the tray shows it. */
        val SHAPES: Array<List<Pair<Int, Int>>> = arrayOf(
            listOf(0 to 0, 1 to 0),
            listOf(0 to 0, 1 to 0, 2 to 0),
            (0..3).map { it to 0 },
            (0..4).map { it to 0 },
            listOf(0 to 0, 1 to 0, 2 to 0, 1 to 1),
            listOf(0 to 0, 1 to 0, 2 to 0, 3 to 0, 1 to 1),
            listOf(0 to 0, 1 to 0, 2 to 0, 3 to 0, 2 to 1),
            listOf(0 to 0, 1 to 0, 2 to 0, 0 to 1),
            listOf(0 to 0, 1 to 0, 2 to 0, 3 to 0, 3 to 1),
            listOf(0 to 0, 1 to 0, 1 to 1, 1 to 2, 2 to 2),
        )

        /** One solution: piece, side, column, row, quarter turns anticlockwise. */
        val SOLUTION = arrayOf(
            intArrayOf(0, 0, 14, 8, 0), intArrayOf(1, 0, 5, 8, 0), intArrayOf(2, 0, 11, 3, 1), intArrayOf(4, 0, 11, 7, 3),
            intArrayOf(7, 0, 11, 6, 0), intArrayOf(8, 0, 8, 7, 2),
            intArrayOf(3, 1, 4, 3, 1), intArrayOf(5, 1, 5, 7, 1), intArrayOf(6, 1, 10, 7, 2), intArrayOf(9, 1, 7, 6, 0),
        )
        /** The squares each side's frame needs filled. */
        val FRAME: Array<Set<Pair<Int, Int>>> = Array(2) { side ->
            SOLUTION.filter { it[1] == side }.flatMap { cells(it[0], it[2], it[3], it[4]) }.toSet()
        }

        /** The squares piece [i] covers at column [x], row [y] after [turn] quarter turns (anticlockwise, about its centre). */
        fun cells(i: Int, x: Int, y: Int, turn: Int): List<Pair<Int, Int>> {
            var shape = SHAPES[i]
            repeat(turn and 3) { shape = shape.map { (cx, cy) -> cy to -cx } }
            val mx = shape.minOf { it.first }
            val my = shape.minOf { it.second }
            val odd = turn and 1 == 1
            val dx = if (odd) Math.floorDiv(W[i] - H[i] + 1, 2) else 0
            val dy = if (odd) Math.floorDiv(H[i] - W[i] + 1, 2) else 0
            return shape.map { (cx, cy) -> (cx - mx + x + dx) to (cy - my + y + dy) }
        }

        private fun comp(enum: Int, i: Int) = DataMap.get(enum).getInt(i) and 0xFFFF

        fun placed(p: Player, i: Int) = !(getVarbit(p, VB_X[i]) == OUT_X && getVarbit(p, VB_Y[i]) == OUT_Y)

        private fun set(p: Player, i: Int, x: Int, y: Int, turn: Int, side: Int) {
            setVarbit(p, VB_X[i], x, true)
            setVarbit(p, VB_Y[i], y, true)
            setVarbit(p, VB_TURN[i], turn and 3, true)
            setVarbit(p, VB_PIECE_SIDE[i], side, true)
        }

        fun reset(p: Player) {
            for (i in 0 until 10) set(p, i, OUT_X, OUT_Y, 0, 0)
            setVarbit(p, VB_SELECTED, NONE, true)
            setAttribute(p, ATTR_SET, true)
        }

        fun solved(p: Player): Boolean {
            if ((0 until 10).any { !placed(p, it) }) return false
            for (side in 0..1) {
                val covered = (0 until 10).filter { getVarbit(p, VB_PIECE_SIDE[it]) == side }
                    .flatMap { cells(it, getVarbit(p, VB_X[it]), getVarbit(p, VB_Y[it]), getVarbit(p, VB_TURN[it])) }
                if (covered.size != covered.toSet().size || covered.toSet() != FRAME[side]) return false
            }
            return true
        }

        fun open(p: Player) {
            if (!CatapultConstruction.hasAllParts(p)) return
            if (!getAttribute(p, ATTR_SET, false)) reset(p)
            CatapultConstruction.setStage(p, BUILDING)
            openInterface(p, BUILDER)
            openSingleTab(p, CONTROLS)
            setComponentVisibility(p, CONTROLS, 43, true)
            setComponentVisibility(p, BUILDER, 109, true)
            setVarbit(p, VB_SELECTED, NONE)
            draw(p)
        }

        /** Redraws the side on view: which pieces show (proc 841), then where each sits and how it is turned. */
        fun draw(p: Player) {
            val side = getVarbit(p, VB_SIDE)
            runcs2(p, 841, side)
            for (i in 0 until 10) {
                if (!placed(p, i) || getVarbit(p, VB_PIECE_SIDE[i]) != side) continue
                val turn = getVarbit(p, VB_TURN[i])
                val off = if ((W[i] - H[i]) % 2 != 0 && turn % 2 == 1) 9 else 0
                val px = 65 + 18 * getVarbit(p, VB_X[i]) + off
                val py = -2 + 18 * getVarbit(p, VB_Y[i]) + off
                for (e in intArrayOf(1354, 1355)) p.packetDispatch.sendRepositionOnInterface(BUILDER, comp(e, i), px, py)
                for (e in intArrayOf(1354, 1355, 1358)) p.packetDispatch.sendAngleOnInterface(BUILDER, comp(e, i), 3500, 512, turn * 512)
            }
            val sel = getVarbit(p, VB_SELECTED)
            if (sel != NONE && getVarbit(p, VB_PIECE_SIDE[sel]) == side) setComponentVisibility(p, BUILDER, comp(1355, sel), false)
        }

        private fun select(p: Player, i: Int, fromTray: Boolean) {
            val side = getVarbit(p, VB_SIDE)
            if (fromTray || !placed(p, i)) set(p, i, 0, 0, 0, side)
            setVarbit(p, VB_SELECTED, i)
            draw(p)
        }

        private fun remove(p: Player, i: Int) {
            set(p, i, OUT_X, OUT_Y, 0, 0)
            if (getVarbit(p, VB_SELECTED) == i) setVarbit(p, VB_SELECTED, NONE)
            draw(p)
        }

        private fun showSide(p: Player, side: Int) {
            setVarbit(p, VB_SIDE, side)
            setVarbit(p, VB_SELECTED, NONE)
            draw(p)
        }

        /** The control panel (683): true when the press belonged to the builder. */
        fun controls(p: Player, button: Int): Boolean {
            if (p.interfaceManager.opened?.id != BUILDER) return false
            val i = getVarbit(p, VB_SELECTED)
            when (button) {
                34, 35 -> if (i != NONE) setVarbit(p, VB_TURN[i], (getVarbit(p, VB_TURN[i]) + if (button == 34) 1 else 3) and 3, true)
                36 -> { showSide(p, 1 - getVarbit(p, VB_SIDE)); return true }
                37 -> { setComponentVisibility(p, CONTROLS, 43, false); return true }
                46 -> { reset(p); setComponentVisibility(p, CONTROLS, 43, true); draw(p); return true }
                47 -> { setComponentVisibility(p, CONTROLS, 43, true); return true }
                38 -> if (i != NONE) setVarbit(p, VB_Y[i], maxOf(0, getVarbit(p, VB_Y[i]) - 1), true)
                41 -> if (i != NONE) setVarbit(p, VB_Y[i], minOf(MAX_Y, getVarbit(p, VB_Y[i]) + 1), true)
                40 -> if (i != NONE) setVarbit(p, VB_X[i], maxOf(0, getVarbit(p, VB_X[i]) - 1), true)
                39 -> if (i != NONE) setVarbit(p, VB_X[i], minOf(MAX_X, getVarbit(p, VB_X[i]) + 1), true)
                else -> return true
            }
            draw(p)
            check(p)
            return true
        }

        private fun check(p: Player) {
            if (CatapultConstruction.stage(p) >= BUILT || !solved(p)) return
            if (!removeItem(p, Items.METAL_CATAPULT_PARTS_12596)) return
            CatapultConstruction.MAHOGANY_PARTS.forEach { removeItem(p, Item(it)) }
            CatapultConstruction.setStage(p, BUILT)
            setVarbit(p, VB_SELECTED, NONE)
            setComponentVisibility(p, BUILDER, 109, false)
            CatapultConstruction.unlockMeridian(p)
        }

        /**
         * For quest_helper: the clicks that take this player's board to the solution, side by side. A piece taken from
         * the tray starts unturned in the top left square of the side on view.
         */
        fun puzzleClicks(p: Player): List<Map<String, Any>>? {
            val stage = CatapultConstruction.stage(p)
            if (stage < CatapultConstruction.METAL_PARTS || stage >= BUILT) return null
            val out = ArrayList<Map<String, Any>>()
            fun click(iface: Int, comp: Int, option: String) { out += linkedMapOf<String, Any>("interface" to iface, "component" to comp, "option" to option) }
            for (side in 0..1) {
                click(BUILDER, if (side == 0) 122 else 118, if (side == 0) "Show-Left" else "Show-Right")
                for (s in SOLUTION.filter { it[1] == side }) {
                    val i = s[0]
                    val right = placed(p, i) && getVarbit(p, VB_PIECE_SIDE[i]) == side &&
                        cells(i, getVarbit(p, VB_X[i]), getVarbit(p, VB_Y[i]), getVarbit(p, VB_TURN[i])).toSet() == cells(i, s[2], s[3], s[4]).toSet()
                    if (right) continue
                    click(BUILDER, 61 + 5 * i, "Select-Piece")
                    repeat(s[4]) { click(CONTROLS, 34, "Rotate-Left") }
                    repeat(s[2]) { click(CONTROLS, 39, "Move-Right") }
                    repeat(s[3]) { click(CONTROLS, 41, "Move-Down") }
                }
            }
            return out
        }
    }

    override fun defineInterfaceListeners() {
        on(BUILDER) { player, _, opcode, button, _, _ ->
            when (button) {
                in 36..55 -> { val i = (button - 36) % 10; if (opcode == OP2) remove(player, i) else select(player, i, false) }
                in 61..106 -> if ((button - 61) % 5 == 0) {
                    val i = (button - 61) / 5
                    if (opcode == OP2) remove(player, i) else select(player, i, true)
                }
                118 -> showSide(player, 1)
                122 -> showSide(player, 0)
                6, 112 -> closeInterface(player)
            }
            return@on true
        }
        onClose(BUILDER) { player, _ ->
            if (player.interfaceManager.singleTab?.id == CONTROLS) player.interfaceManager.closeSingleTab()
            return@onClose true
        }
    }
}
