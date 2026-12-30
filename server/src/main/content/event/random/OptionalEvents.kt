package content.event.random

import core.api.closeDialogue
import core.api.getVarp
import core.api.openDialogue
import core.api.sendMessage
import core.api.setVarp
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.MovementPulse
import core.game.node.entity.impl.PulseType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.system.timer.impl.AntiMacro
import core.game.world.map.zone.ZoneRestriction

/**
 * academy: OSRS's optional random events (its update of September 2014; world.optional_random_events). An event that waits to be
 * spoken to leaves by itself after a minute, and its player can Dismiss it. The client puts Dismiss, an NPC's fifth
 * option, on the one NPC [VARP] names, so nobody else sees it and no NPC's definition changes; and Talk-to, its first,
 * where the NPC has none (Evil Bob, the pillory guard, the quiz master). An event that carried its player off at once
 * waits too, and asks ([EventAsk]). The events that fight are as they were.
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

    /** What OSRS's forester, old man and others call, and those who need help. */
    val CALLS = listOf("@name!", "Hello? @name?", "Talk to me, @name!", "@name? Are you there?", "I'd like to talk to you, @name!")
    val PLEAS = listOf("Hello, @name?", "Please help me, @name.", "I need your help, @name!", "Can I borrow you for a minute, @name?")
    val MEOWS = listOf("Mew!", "Yowl!", "Meeeow!", "Meeeeow!")

    /** The event may still take its player away from where they now stand; if not it loses interest and goes. An event
     *  could be led into a place it could not have come to, and be a way out of it. */
    fun mayTake(event: RandomEventNPC): Boolean {
        val p = event.player
        if (AntiMacro.getEventNpc(p) === event && !event.finalized && !RandomEventPlaces.blocked(p) &&
            !p.zoneMonitor.isRestricted(ZoneRestriction.RANDOM_EVENTS) && !p.skullManager.isWilderness) return true
        sendMessage(p, "${event.name} is no longer interested in you.")
        event.terminate()
        return false
    }

    /** A Talk-to on an event that asks: [player]'s own opens its question, anyone else's turns them down. False for any other NPC,
     *  and where events can't be refused; the people the same NPCs are in their own places answer as ever. */
    @JvmStatic fun talk(player: Player, npc: NPC, option: Int): Boolean {
        if (option != 0 || npc !is RandomEventNPC || !npc.quiet || npc.ask == null) return false
        if (npc.player !== player) { sendMessage(player, "${npc.name} doesn't seem interested in you."); return true }
        if (npc.finalized || player.locks.isInteractionLocked) return true
        player.pulseManager.run(object : MovementPulse(player, npc) {
            override fun pulse(): Boolean {
                if (!npc.finalized) { player.face(npc); openDialogue(player, EventAskDialogue(npc), npc) }
                return true
            }
        }, PulseType.STANDARD)
        return true
    }
}

/** An event's question, from the OSRS wiki's transcripts where they have one: [line], the answers [yes] and [no], and the [calls]
 *  overhead until it is answered; [title] over the answers, [refused] overhead at a no, [later] when its minute is up. */
class EventAsk(val line: String, val yes: String, val no: String, val calls: List<String>, val title: String? = null,
               val refused: String? = null, val later: String = "Maybe later.")

class EventAskDialogue(private val event: RandomEventNPC) : DialogueFile() {
    private val ask = event.ask!!
    private val cat get() = ask.title != null

    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> npcl(FacialExpression.NEUTRAL, ask.line.replace("@name", player!!.username)).also { stage++ }
            1 -> (if (cat) options(ask.yes, ask.no, title = ask.title!!) else options(ask.yes, ask.no)).also { stage++ }
            2 -> when {
                buttonID == 1 && cat -> take()
                buttonID == 1 -> playerl(FacialExpression.FRIENDLY, ask.yes).also { stage = 10 }
                cat -> dialogue("You leave the cat alone, and the cat leaves you alone.").also { stage = 20 }
                else -> playerl(FacialExpression.NEUTRAL, ask.no).also { stage = 20 }
            }
            10 -> take()
            20 -> {
                end()
                ask.refused?.let { event.sendChat(it) }
                event.terminate()
            }
        }
    }

    private fun take() {
        end()
        if (!OptionalEvents.mayTake(event)) return
        OptionalEvents.withdraw(event)
        event.ticksLeft = maxOf(event.ticksLeft, 19) // it doesn't go while it casts
        event.carryOff()
    }
}
