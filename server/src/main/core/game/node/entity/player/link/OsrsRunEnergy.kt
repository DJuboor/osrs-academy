package core.game.node.entity.player.link

import core.ServerConstants
import core.api.LoginListener
import core.api.setVarp
import core.game.node.entity.player.Player
import kotlin.math.floor

/**
 * academy: OSRS's run energy (world.osrs_run_energy, [ServerConstants.OSRS_RUN_ENERGY]), as its wiki's Energy page has it
 * since Jagex's change of 8 January 2025. OSRS counts 10,000 units to a full bar; these are percent of it, a tick.
 */
object OsrsRunEnergy {
    /** 1 on such a world: the client's RunEnergyPlugin.OSRS_VARP. */
    const val VARP = 3595

    @JvmStatic val on: Boolean get() = ServerConstants.OSRS_RUN_ENERGY

    /** What a tick of running costs: more with weight up to 64 kg (below nothing is nothing), a third less at 100 Agility. */
    @JvmStatic fun drain(agility: Int, weight: Double): Double =
        floor(60 + 67 * weight.coerceIn(0.0, 64.0) / 64) * (1 - agility / 300.0) / 100

    /** What a tick without running gives back: more with every tenth Agility level. */
    @JvmStatic fun restore(agility: Int): Double = (agility / 10 + 15) / 100.0
}

/** Tells each client at login which rates its Run Energy plugin counts with. */
class OsrsRunEnergyLogin : LoginListener {
    override fun login(player: Player) = setVarp(player, OsrsRunEnergy.VARP, if (OsrsRunEnergy.on) 1 else 0)
}
