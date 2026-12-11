package core.game.world.update.flag

import core.net.packet.IoBuffer
import core.game.node.entity.Entity
import kotlin.reflect.*
import core.api.*
import core.tools.*

enum class EFlagType {
    Player,
    NPC;
    companion object {
        @JvmStatic fun of (e: Entity) : EFlagType {
            if (e is core.game.node.entity.player.Player) return Player
            else return NPC
        }
    }
}

open class EFlagProvider (val revision: Int, val type: EFlagType, val presenceFlag: Int, val ordinal: Int, val flag: EntityFlag) {
    /**
     * academy: true when [writeToDynamic] draws the flag relative to the observer it is given (UpdateMasks.writeShared). The
     * rule for every encoder: one whose bytes depend on who is watching sets this, or the block is encoded once and the
     * same bytes go to every observer (one player's view leaking to the rest).
     */
    open val perObserver = false
    open fun writeTo (buffer: IoBuffer, context: Any?) {}
    open fun writeToDynamic (buffer: IoBuffer, context: Any?, e: Entity) {
        writeTo (buffer, context)
    }

    fun logInvalidType (context: Any?, expected: KType) {
        logWithStack(this::class.java, Log.ERR, "Invalid context of type ${context?.let { it::class.java.simpleName } ?: "null"} passed to ${this::class.simpleName} flag which expects $expected.")
    }
}
