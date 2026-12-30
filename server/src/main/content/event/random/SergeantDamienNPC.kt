package content.event.random

import core.game.node.entity.npc.NPC
import org.rs09.consts.NPCs
import content.event.random.RandomEventNPC
import content.event.random.kidnapPlayer
import core.api.*
import core.api.utils.WeightBasedTable

import core.game.world.map.Location

class SergeantDamienNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.SERGEANT_DAMIEN_2790) {
    // academy: what it asks where random events can be refused ([OptionalEvents])
    override val ask get() = EventAsk("Private @name, atten-SHUN! You've been recommended for my corps. Do you think you can be the best?", "Sir, yes sir!", "No thanks, I'm not interested.",
        listOf("Private @name, atten-SHUN!", "Stop day-dreaming, Private @name!", "Get your rear in gear, Private @name!", "I want you for my corps, Private @name!"))

    override fun init() {
        super.init()
        if (!quiet) carryOff()
    }

    override fun carryOff() {
        sendChat("${player.username}! Drop and give me 20!")
        face(player)
        kidnapPlayer(this, player, Location(3163, 4819, 0)) { player, _ ->
            player.interfaceManager.closeDefaultTabs()
            openDialogue(player, SeargentDamienDialogue(isCorrect = true, eventStart = true), NPCs.SERGEANT_DAMIEN_2790)
        }
    }

    override fun talkTo(npc: NPC) {
        openDialogue(player, SeargentDamienDialogue(), npc)
    }
}