package content.event.random

import content.event.random.RandomEventNPC
import content.event.random.kidnapPlayer
import core.api.*
import org.rs09.consts.NPCs
import core.api.utils.WeightBasedTable
import core.game.node.entity.npc.NPC
import core.game.world.map.Location

class MysteriousOldManNPC(var type: String = "", override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.MYSTERIOUS_OLD_MAN_410) {
    // academy: what it asks where random events can be refused ([OptionalEvents])
    override val ask get() = EventAsk("Hey, @name, the teacher wants you to come to school for a test.", "Sure, I fancy an exam.", "I don't want to.", // OSRS's dunce asks this
        listOf("Surprise exam, @name!", "Come to school, @name!", "You're getting tested, @name!", "The teacher wants you, @name!"))

    override fun init() {
        super.init()
        if (!quiet) carryOff()
    }

    override fun carryOff() {
        sendChat("Surprise exam, ${player.username}!")
        face(player)
        kidnapPlayer(this, player, Location(1886, 5025, 0)) { _, _ ->
            /* nothing needed */
        }
    }

    override fun talkTo(npc: NPC) {
        sendMessage(player, "He isn't interested in talking to you.")
    }
}
