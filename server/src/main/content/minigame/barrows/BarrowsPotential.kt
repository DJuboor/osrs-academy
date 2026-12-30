package content.minigame.barrows

import core.ServerConstants
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.tools.RandomFunction
import org.rs09.consts.Items
import kotlin.math.min

/**
 * academy: OSRS's reward potential (world.osrs_barrows_chest, ServerConstants.OSRS_BARROWS_CHEST), as the OSRS wiki's
 * Chest (Barrows) page and its calculator give it: the combat levels of all the player killed this run, brothers
 * included, up to [LEVELS_MAX], and 2 more a brother, 1,012 at most. A roll of the chest that gives no brother's piece draws
 * a number from 1 to the potential, and the number says what it gives and how much ([loot]): coins from 1, mind runes
 * from 381, chaos from 506, death from 631, blood from 756, bolt racks from 881, key halves from 1,006 and the dragon med
 * helm at 1,012. A chest with nothing killed gives nothing.
 */
object BarrowsPotential {
    const val LEVELS_MAX = 1000
    const val MAX = LEVELS_MAX + 2 * 6
    /** The combat levels of the tunnels' own monsters killed this run; the brothers' come from the brothers marked killed. */
    private const val LEVELS = "barrow:levels"
    private val BROTHER_LEVELS = intArrayOf(98, 115, 115, 98, 115, 115) // Ahrim, Dharok, Guthan, Karil, Torag, Verac

    @JvmStatic fun on() = ServerConstants.OSRS_BARROWS_CHEST

    /** A monster of the tunnels fell to [player] (counted with the switch off too, so a run under way counts when it goes on). */
    @JvmStatic fun killed(player: Player, npc: NPC) {
        if (npc is BarrowBrother) return
        val levels = player.getAttribute(LEVELS, 0) + npc.definition.combatLevel
        player.setAttribute("/save:$LEVELS", min(LEVELS_MAX, levels))
    }

    /** The run is over. */
    @JvmStatic fun reset(player: Player) = player.removeAttribute(LEVELS)

    /** [player]'s reward potential, 0 (nothing killed) to [MAX]. */
    @JvmStatic fun of(player: Player): Int {
        val slain = player.savedData.activityData.barrowBrothers
        val brothers = slain.indices.filter { slain[it] }
        return min(LEVELS_MAX, player.getAttribute(LEVELS, 0) + brothers.sumOf { BROTHER_LEVELS[it] }) + 2 * brothers.size
    }

    /** What one roll gives at [potential]. */
    fun roll(potential: Int): Item = loot(RandomFunction.random(1, potential + 1))

    /** What the number [n] drawn, 1 to [MAX], gives. */
    fun loot(n: Int): Item {
        val at = n - 1
        return when {
            n <= 380 -> Item(Items.COINS_995, 2 + at * 772 / 379) // 2 to 774 (the wiki's log of 128,000 chests)
            n <= 505 -> Item(Items.MIND_RUNE_558, at * 2 / 3)
            n <= 630 -> Item(Items.CHAOS_RUNE_562, at * 2 / 9)
            n <= 755 -> Item(Items.DEATH_RUNE_560, at / 9)
            n <= 880 -> Item(Items.BLOOD_RUNE_565, at / 20)
            n <= 1005 -> Item(Items.BOLT_RACK_4740, at / 25)
            n <= 1008 -> Item(Items.LOOP_HALF_OF_A_KEY_987, 1)
            n <= 1011 -> Item(Items.TOOTH_HALF_OF_A_KEY_985, 1)
            else -> Item(Items.DRAGON_MED_HELM_1149, 1)
        }
    }
}
