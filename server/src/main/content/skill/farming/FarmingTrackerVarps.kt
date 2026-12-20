package content.skill.farming

import core.api.LoginListener
import core.api.TickListener
import core.api.getTimer
import core.api.getVarp
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.world.GameWorld
import core.game.world.repository.Repository
import platform.scaling.Preset
import kotlin.math.roundToInt

/**
 * What this client's Time Tracking plugin (its farming tracker) needs that the patches' varbits don't show: the
 * preset's farming_growth dial in hundredths (GROWTH, sent at login: the preset changes only at a restart), and each
 * patch's compost and gardener's protection (CARE on: three bits a patch, ten patches a varp, in FarmingPatch's order:
 * the compost type's ordinal in the low two, protectionPaid in the third), looked at every ten ticks and sent when
 * changed. Players only; bots get none.
 */
class FarmingTrackerVarps : LoginListener, TickListener {
    override fun login(player: Player) {
        if (player.isArtificial) return
        setVarp(player, GROWTH, (Preset.double("farming_growth") * 100).roundToInt())
        sendCare(player, true)
    }

    override fun tick() {
        if (GameWorld.ticks % 10 != 0) return
        for (p in Repository.players) if (!p.isArtificial) sendCare(p, false)
    }

    companion object {
        const val GROWTH = 3460
        const val CARE = 3470
        const val PATCHES_PER_VARP = 10
        val CARE_VARPS = (FarmingPatch.values().size + PATCHES_PER_VARP - 1) / PATCHES_PER_VARP

        /** A patch's three bits: compost in the low two (CompostType ordinal), protection paid in the third. */
        @JvmStatic
        fun careBits(patch: Patch): Int = (patch.compost.ordinal and 3) or (if (patch.protectionPaid) 4 else 0)

        /** The CARE varps' values for a player's patches (a patch never touched counts as nothing). */
        @JvmStatic
        fun careValues(patches: Collection<Patch>): IntArray {
            val values = IntArray(CARE_VARPS)
            for (patch in patches) {
                val i = patch.patch.ordinal
                values[i / PATCHES_PER_VARP] = values[i / PATCHES_PER_VARP] or (careBits(patch) shl ((i % PATCHES_PER_VARP) * 3))
            }
            return values
        }

        /** The CARE varps, each where it changed (all of them at login: the client may still hold another account's). */
        private fun sendCare(player: Player, all: Boolean) {
            val crops = getTimer<CropGrowth>(player)
            val values = careValues(crops?.getPatches() ?: emptyList())
            for (v in values.indices) {
                if (all || getVarp(player, CARE + v) != values[v]) setVarp(player, CARE + v, values[v])
            }
        }
    }
}
