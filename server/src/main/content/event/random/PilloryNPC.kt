package content.event.random

import content.event.random.RandomEventNPC
import content.event.random.kidnapPlayer
import core.api.*
import core.api.utils.WeightBasedTable
import core.game.component.Component.setUnclosable
import core.game.node.entity.npc.NPC
import org.rs09.consts.NPCs

class PilloryNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.PILLORY_GUARD_2791) {
    // academy: what it asks where random events can be refused ([OptionalEvents])
    override val ask get() = EventAsk("You're under arrest! I've come to lock you up.", "Okay, guv, I'll come quietly.", "I'm not coming.",
        listOf("@name, you're under arrest!", "I've come to arrest you, @name!", "Come and be locked up, @name!", "Report to me for punishment, @name!"), refused = "Hmmph!")

    override fun init() {
        super.init()
        if (!quiet) carryOff()
    }

    override fun carryOff() {
        sendChat("${player.username}, you're under arrest!")
        face(player)
        kidnapPlayer(this, player, PilloryInterface.LOCATIONS.random()) { player, _ ->
            PilloryInterface.initPillory(player)
            setUnclosable(player, player.dialogueInterpreter.sendPlainMessage(true, "", "Solve the pillory puzzle to be returned to where you came from."))
        }
    }

    override fun talkTo(npc: NPC) {
        sendMessage(player, "He isn't interested in talking to you.")
    }
}