package content.event.random

import core.game.node.entity.npc.NPC
import org.rs09.consts.NPCs
import content.event.random.RandomEventNPC
import content.event.random.kidnapPlayer
import core.api.*
import core.api.utils.WeightBasedTable

import core.game.world.map.Location

class SergeantDamienNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.SERGEANT_DAMIEN_2790) {
    override fun init() {
        super.init()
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