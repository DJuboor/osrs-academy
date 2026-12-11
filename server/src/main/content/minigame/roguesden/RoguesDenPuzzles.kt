package content.minigame.roguesden

import core.api.openInterface
import core.api.runWorldTask
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.tools.RandomFunction

/**
 * The maze's two puzzle doors, on this cache's own interfaces: the gear door (interface 290, nine dials, components
 * 8-16, "Rotate clockwise" and "Rotate anti-clockwise") opens when every dial points up, and shows its three scrambling
 * turns as it opens; the mosaic door (interface 293, "Place piece" on components 3-6 for tiles 5568-5571, the
 * bottom-right one the right tile) shows only the tiles the player holds.
 */
object RoguesDenPuzzles {
    const val DIALS = 290
    const val FIRST_DIAL = 8
    const val MOSAIC = 293
    val MOSAIC_BUTTONS = mapOf(3 to 5568, 4 to 5569, 5 to 5570, 6 to 5571)

    /** The doors' own tiles; each opens toward the tile beyond (the gear door west, the mosaic door east). */
    val DIAL_DOOR = Location(3046, 5014, 1)
    val MOSAIC_DOOR = Location(3023, 5082, 1)

    /** The quarter turns that end on each direction (up, right, down, left), clockwise and anticlockwise. */
    private val CLOCKWISE_INTO = intArrayOf(2228, 2222, 2224, 2226)
    private val ANTICLOCKWISE_INTO = intArrayOf(2223, 2225, 2227, 2229)

    /** Flash powder by the two guard rooms and the four mosaic tiles, where they lie in the maze. */
    val GROUND_SPAWNS = listOf(
        Triple(RoguesDen.FLASH_POWDER, 5, Location(2969, 4999, 1)), Triple(RoguesDen.FLASH_POWDER, 5, Location(2970, 5000, 1)),
        Triple(RoguesDen.FLASH_POWDER, 5, Location(3009, 5063, 1)), Triple(RoguesDen.FLASH_POWDER, 5, Location(3009, 5070, 1)),
        Triple(5568, 1, Location(3018, 5080, 1)), Triple(5569, 1, Location(3011, 5082, 1)),
        Triple(5570, 1, Location(3013, 5090, 1)), Triple(5571, 1, Location(3018, 5086, 1)),
    )

    /** Three random turns that don't undo themselves, for a fresh door. */
    fun scramble(): List<Pair<Int, Boolean>> {
        while (true) {
            val turns = List(3) { RandomFunction.random(9) to (RandomFunction.random(2) == 0) }
            val dials = IntArray(9)
            turns.forEach { (i, cw) -> RoguesDen.turn(dials, i, cw) }
            if (dials.any { it != 0 }) return turns
        }
    }

    /** Opens the gear door; the first time in a run the dials start up and turn three times before the player's eyes. */
    fun openDials(player: Player) {
        val run = RoguesDen.run(player) ?: return
        openInterface(player, DIALS)
        val existing = run.dials
        if (existing != null) {
            existing.forEachIndexed { i, d -> player.packetDispatch.sendAnimationInterface(CLOCKWISE_INTO[d], DIALS, FIRST_DIAL + i) }
            return
        }
        val dials = IntArray(9)
        run.dials = dials
        for (i in 0 until 9) player.packetDispatch.sendAnimationInterface(CLOCKWISE_INTO[0], DIALS, FIRST_DIAL + i)
        scramble().forEachIndexed { n, (index, clockwise) ->
            runWorldTask(2 * (n + 1)) { apply(player, dials, index, clockwise) }
        }
    }

    /** Turns dial [index]; true once all nine point up. */
    fun rotate(player: Player, index: Int, clockwise: Boolean): Boolean {
        val dials = RoguesDen.run(player)?.dials ?: return false
        apply(player, dials, index, clockwise)
        return dials.all { it == 0 }
    }

    private fun apply(player: Player, dials: IntArray, index: Int, clockwise: Boolean) {
        val before = dials.copyOf()
        RoguesDen.turn(dials, index, clockwise)
        for (i in 0 until 9) {
            if (dials[i] == before[i]) continue
            val forward = (before[i] + 1) % 4 == dials[i]
            player.packetDispatch.sendAnimationInterface((if (forward) CLOCKWISE_INTO else ANTICLOCKWISE_INTO)[dials[i]], DIALS, FIRST_DIAL + i)
        }
    }

    /** Opens the mosaic, showing only the tiles the player holds. */
    fun openMosaic(player: Player) {
        openInterface(player, MOSAIC)
        for ((child, tile) in MOSAIC_BUTTONS) player.packetDispatch.sendInterfaceConfig(MOSAIC, child, player.inventory.getAmount(tile) == 0)
    }
}
