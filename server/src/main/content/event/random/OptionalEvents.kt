package content.event.random

import core.api.closeDialogue
import core.api.getVarp
import core.api.setVarp
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.timer.impl.AntiMacro

/**
 * academy: OSRS's optional random events (its update of September 2014; world.optional_random_events). An event that waits to be
 * spoken to leaves by itself after a minute, and its player can Dismiss it. The client puts Dismiss, an NPC's fifth
 * option, on the one NPC [VARP] names, so nobody else sees it and no NPC's definition changes. The events that fight
 * and those that carry the player off at once are as they were.
 */
object OptionalEvents {
    /** The index of the player's own event that can be dismissed, 0 with none (the client's AcademyMenu.EVENT_VARP). */
    const val VARP = 3987
    /** Dismiss's place among an NPC's options, counted from 0; none of the events' NPCs has one there. */
    const val OPTION = 4

    fun offer(event: RandomEventNPC) = setVarp(event.player, VARP, event.index)

    fun withdraw(event: RandomEventNPC) {
        if (getVarp(event.player, VARP) == event.index) setVarp(event.player, VARP, 0)
    }

    /** [player] has a conversation or a window open. */
    fun answering(player: Player): Boolean = player.dialogueInterpreter.dialogue != null || player.interfaceManager.isOpened

    /** The client's Dismiss on [npc]; false for anything that isn't [player]'s own event, there to be dismissed. */
    @JvmStatic fun dismiss(player: Player, npc: NPC, option: Int): Boolean {
        if (option != OPTION) return false
        val event = AntiMacro.getEventNpc(player) ?: return false
        if (event !== npc || !event.quiet || event.finalized) return false
        if (player.locks.isInteractionLocked) return true
        closeDialogue(player)
        event.terminate()
        return true
    }
}
