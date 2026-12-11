package platform.scaling

import core.api.sendMessage
import core.game.node.entity.player.Player

/**
 * The qol_power dial (rule Q2; server/data/academy/presets.json): on in every preset, Authentic included, because the
 * academy's power is what makes every length of game bearable. It is an off switch for the operator of
 * a world of their own (qol_power = false under [world], or the World panel). Off, the world plays as 2009: no overloads, no superior slayer monsters
 * or their items, no auto-collecting container tiers, no bone or charm conversion, a Max cape with a trimmed
 * skillcape's stats and no functions, rune the top defender, no cape ring of life or spellbook swap, no master
 * gardener's water and supercompost, no Slayer auto-finish. Each feature asks here at its one entry point; an item
 * from a world with power stays the player's and does nothing ([INERT]).
 */
object Power {
    /** Ends the examine of an item that does nothing here. */
    const val INERT = "It has no power in this world."

    @JvmStatic val on: Boolean get() = Preset.dials["qol_power"] != false

    /** [examine], with [INERT] after it where power is off. */
    @JvmStatic fun examine(examine: String): String = if (on) examine else "$examine $INERT"

    /** True, and [player] told that [what] ("Your cape") does nothing here, where power is off. */
    @JvmStatic fun off(player: Player, what: String): Boolean {
        if (on) return false
        sendMessage(player, "$what has no power in this world.")
        return true
    }
}
