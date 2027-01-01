package content.event.random

import content.event.random.RandomEventNPC
import content.event.random.kidnapPlayer
import core.api.*
import core.api.utils.WeightBasedTable
import core.game.node.entity.npc.NPC
import core.game.world.map.Location
import org.rs09.consts.NPCs

class PiousPeteNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.PRIEST_3206) {
    // academy: what it asks where random events can be refused ([OptionalEvents])
    override val ask get() = EventAsk("Hello, @name! Could you come and help me with some candles?", "Okay, I'll help with your candles.", "Sorry, I'm busy.", OptionalEvents.PLEAS)

    override fun init() {
        super.init()
        if (!quiet) carryOff()
    }

    override fun carryOff() {
        // Supposed to be "I'm sorry to drag you away from your tasks, but I need a little help with something." but it's too goddamn long.
        sendChat("${player.username}! I need a little help with something.")
        face(player)
        kidnapPlayer(this, player, Location(1972, 5002, 0)) { player, _ ->
            CandlelightInterface.initCandlelight(player)
            openDialogue(player, PiousPeteStartingDialogueFile(), NPC(NPCs.PIOUS_PETE_3207))
        }
    }

    override fun talkTo(npc: NPC) {
        player.dialogueInterpreter.open(PiousPeteDialogueFile(),npc)
    }
}