package platform.scaling

import core.api.LoginListener
import core.api.TickListener
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.world.GameWorld
import core.game.world.repository.Repository
import kotlin.math.roundToInt

/**
 * What this client's Woodcutting and Mining respawn timers work a respawn out from (their RESPAWN_DIAL_VARP and
 * ONLINE_VARP): the preset's respawn dial in hundredths, so 2x is 200, sent at login (the preset changes only at a
 * restart); and how many are online, the bots too, as a tree's or rock's respawn counts them (WoodcuttingNode,
 * MiningNode), sent again every half minute.
 */
class RespawnDial : LoginListener, TickListener {
    override fun login(player: Player) {
        setVarp(player, VARP, (Preset.double("respawn") * 100).roundToInt())
        setVarp(player, ONLINE_VARP, Repository.players.size)
    }

    override fun tick() {
        if (GameWorld.ticks % 50 != 0) return
        for (p in Repository.players) if (!p.isArtificial) setVarp(p, ONLINE_VARP, Repository.players.size)
    }

    companion object {
        const val VARP = 3457
        const val ONLINE_VARP = 3459
    }
}
