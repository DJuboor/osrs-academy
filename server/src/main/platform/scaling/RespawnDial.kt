package platform.scaling

import core.api.LoginListener
import core.api.setVarp
import core.game.node.entity.player.Player
import kotlin.math.roundToInt

/**
 * The preset's respawn dial, sent at login for this client's Woodcutting and Mining respawn timers (their
 * RESPAWN_DIAL_VARP): the dial in hundredths, so 2x is 200. The preset changes only at a restart, so login is enough.
 */
class RespawnDial : LoginListener {
    override fun login(player: Player) {
        setVarp(player, VARP, (Preset.double("respawn") * 100).roundToInt())
    }

    companion object {
        const val VARP = 3457
    }
}
